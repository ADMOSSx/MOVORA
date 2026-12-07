package com.admoss.movora.sharing

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.admoss.movora.core.bench.BenchConfig
import com.admoss.movora.core.bench.BenchPhase
import com.admoss.movora.core.bench.BenchRun
import com.admoss.movora.core.manifest.ManifestFile
import com.admoss.movora.core.manifest.TransferManifest
import com.admoss.movora.core.platform.Role
import com.admoss.movora.core.security.BouncyCastleCertProvider
import com.admoss.movora.core.security.TlsContexts
import com.admoss.movora.core.security.TokenGate
import com.admoss.movora.core.storage.FinalizeOutcome
import com.admoss.movora.core.storage.JournalStore
import com.admoss.movora.core.storage.StorageMode
import com.admoss.movora.core.transfer.SessionState
import com.admoss.movora.core.transfer.SpeedMeter
import com.admoss.movora.core.transfer.TransferListener
import com.admoss.movora.core.transfer.TransferReceiver
import com.admoss.movora.core.transfer.TransferSettings
import com.admoss.movora.core.transfer.TransferSender
import com.admoss.movora.core.transfer.FileJournal
import com.admoss.movora.core.wire.QrFormatException
import com.admoss.movora.core.wire.QrPayload
import com.admoss.movora.core.wire.QrPayloadCodec
import com.admoss.movora.data.MovoraDatabase
import com.admoss.movora.data.SettingsStore
import com.admoss.movora.data.saf.ChannelSource
import com.admoss.movora.data.saf.ReceiveStorage
import com.admoss.movora.library.LibraryCommitSink
import com.admoss.movora.library.LibraryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.SecureRandom
import javax.net.ssl.SSLServerSocket

/**
 * Owns one transfer at a time and wires the platform pieces (hotspot, network join, SAF storage, notifications' state)
 * to the engine in :core. The screens only observe [ui] and call start/cancel. The service keeps the process alive.
 * Everything here that touches Android is untested until run on devices.
 */
class TransferCoordinator(
    context: Context,
    private val db: MovoraDatabase,
    private val settings: SettingsStore,
    private val repo: LibraryRepository,
) {
    private sealed interface Request {
        class Send(val manifest: TransferManifest, val sources: Map<String, Uri>, val title: String) : Request
        class Receive(val payload: QrPayload) : Request
    }

    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessions = TransferSessionStore(db)
    private val hashCache = HashCacheStore(db)
    private val _ui = MutableStateFlow(TransferUiState())
    val ui: StateFlow<TransferUiState> = _ui.asStateFlow()

    @Volatile private var request: Request? = null
    @Volatile private var lastRequest: Request? = null
    @Volatile private var job: Job? = null
    @Volatile private var sender: TransferSender? = null
    @Volatile private var receiver: TransferReceiver? = null
    @Volatile private var joiner: PeerNetworkJoiner? = null
    @Volatile private var cancelled = false
    @Volatile private var pauseMessage: String? = null
    private var meter = SpeedMeter()
    private val log = TransferLog(app)
    @Volatile private var runStreams = TransferSettings.DEFAULT_STREAMS
    @Volatile private var runChunk = TransferSettings.DEFAULT_CHUNK_BYTES
    @Volatile private var runMode = StorageMode.DIRECT
    @Volatile private var transferStartMs = 0L
    @Volatile private var transferEndMs = 0L
    @Volatile private var startDoneBytes = 0L
    @Volatile private var sessionBytesOverride = -1L

    private fun nowMs() = System.nanoTime() / 1_000_000

    // ---- entry points used by the screens

    /** Starts sending [manifest]; [sources] maps each manifest file id to its content Uri. False when busy. */
    fun startSend(manifest: TransferManifest, sources: Map<String, Uri>, title: String): Boolean =
        begin(Request.Send(manifest, sources, title), Role.SENDER)

    /** Starts receiving from the pairing text (the QR content). False when busy or the text is not a MOVORA code. */
    fun startReceive(pairingText: String): Boolean {
        val payload = try {
            QrPayloadCodec.decode(pairingText)
        } catch (e: QrFormatException) {
            _ui.update { it.copy(role = Role.RECEIVER, state = SessionState.FAILED, message = "That is not a MOVORA pairing code.") }
            return false
        }
        return begin(Request.Receive(payload), Role.RECEIVER)
    }

    fun cancel() {
        cancelled = true
        sender?.abort()
        receiver?.abort()
        joiner?.release()
    }

    /** Pauses without cancelling (for example when Android caps a long foreground service). */
    fun pause(message: String) {
        pauseMessage = message
        sender?.abort()
        receiver?.abort()
    }

    /** Starts the last transfer again (the sender needs a fresh hotspot and QR code; the receiver scans again). */
    fun retry(): Boolean {
        val r = lastRequest ?: return false
        return begin(r, if (r is Request.Send) Role.SENDER else Role.RECEIVER)
    }

    /** True when [retry] has something to start again. */
    val canRetry: Boolean get() = lastRequest != null

    /** Forgets a finished transfer so the screens return to their idle state. */
    fun clear() {
        if (!_ui.value.active) _ui.value = TransferUiState()
    }

    // ---- service hook

    internal fun run(onFinished: () -> Unit) {
        val r = request
        if (r == null) {
            onFinished()
            return
        }
        job = scope.launch {
            val poller = launch { pollSpeed() }
            try {
                when (r) {
                    is Request.Send -> runSend(r)
                    is Request.Receive -> runReceive(r)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                fail("Unexpected error: ${e.message ?: e::class.simpleName}")
            } finally {
                poller.cancel()
                finish()
                withContext(NonCancellable + Dispatchers.Main) { onFinished() }
            }
        }
    }

    private fun begin(r: Request, role: Role): Boolean {
        synchronized(this) {
            if (_ui.value.active) return false
            request = r
            lastRequest = r
            cancelled = false
            pauseMessage = null
            meter = SpeedMeter()
            transferStartMs = 0L; transferEndMs = 0L; startDoneBytes = 0L; sessionBytesOverride = -1L
            _ui.value = TransferUiState(active = true, role = role, message = if (role == Role.SENDER) "Starting the hotspot…" else "Joining the sender's network…")
        }
        return try {
            app.startForegroundService(Intent(app, TransferService::class.java).setAction(TransferService.ACTION_RUN))
            true
        } catch (e: Exception) {
            fail("Android would not start the sharing service: ${e.message}")
            _ui.update { it.copy(active = false) }
            false
        }
    }

    // ---- sending

    private suspend fun runSend(r: Request.Send) {
        val m = r.manifest
        _ui.value = TransferUiState(
            active = true, role = Role.SENDER, sessionId = m.sessionId, title = r.title, totalBytes = m.files.sumOf { it.sizeBytes },
            files = m.files.map { FileProgress(it.fileId, it.relativePath.substringAfterLast('/'), it.sizeBytes, FileStatus.WAITING) },
            message = "Starting the hotspot…",
        )
        sessions.begin(m.sessionId, Role.SENDER, r.title, _ui.value.totalBytes)

        val hotspot = LocalOnlyHotspotProvider(app)
        val link = hotspot.start()
        if (link !is LinkResult.Up) {
            when (link) {
                is LinkResult.NotReady -> _ui.update { it.copy(notReady = link.reason, state = SessionState.FAILED, message = AdviceText.forNotReady(link.reason)) }
                is LinkResult.Failed -> fail(AdviceText.forAdvice(link.advice, link.detail))
                is LinkResult.Up -> Unit
            }
            return
        }
        hotspot.onStopped = { sender?.abort() }

        val cert = BouncyCastleCertProvider().create()
        val server = TlsContexts.server(cert).serverSocketFactory.createServerSocket(0, 50) as SSLServerSocket
        val token = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val payload = QrPayload(
            QrPayloadCodec.SUPPORTED_VERSION, link.ssid, link.password, link.security, server.localPort, token,
            cert.spkiSha256, NetworkHints.hotspotAddressHint(),
        )
        _ui.update { it.copy(pairingText = QrPayloadCodec.encode(payload), band = link.band, message = null) }

        val senderStreams = settings.streamCount.first()
        val senderChunk = settings.chunkSizeBytes.first()
        runStreams = senderStreams
        runChunk = senderChunk
        runMode = settings.storageMode.first()?.let { runCatching { StorageMode.valueOf(it) }.getOrNull() } ?: StorageMode.DIRECT
        val opened = HashMap<String, ChannelSource>()
        val s = TransferSender(
            m,
            { id -> synchronized(opened) { opened.getOrPut(id) { ChannelSource.open(app, r.sources.getValue(id)) } } },
            { id -> hashCache.cached(r.sources.getValue(id)) },
            BaseListener(),
            senderStreams,
            senderChunk,
        )
        sender = s
        try {
            s.serve(server, TokenGate(token))
        } finally {
            runCatching { server.close() }
            synchronized(opened) { opened.values.forEach { it.close() } }
            sessionBytesOverride = s.bytesSent.get()
            hotspot.stop()
            sender = null
        }
    }

    // ---- receiving

    private suspend fun runReceive(r: Request.Receive) {
        val p = r.payload
        val folder = settings.storageFolderUri.first()
        val mode = settings.storageMode.first()?.let { runCatching { StorageMode.valueOf(it) }.getOrNull() }
        if (folder == null || mode == null || mode == StorageMode.REJECTED) {
            fail("Choose your MOVORA library folder first (Settings).")
            return
        }
        val treeUri = Uri.parse(folder)
        runMode = mode
        runStreams = settings.streamCount.first()
        val j = PeerNetworkJoiner(app).also { joiner = it }
        j.onLost = { receiver?.abort() }
        val joined = j.join(p)
        if (joined !is JoinResult.Joined) {
            fail("Could not join the other phone's network. Check that it still shows the code, and accept the connection prompt.")
            j.release()
            return
        }

        val staging = File(app.filesDir, "incoming")
        val storage = try {
            ReceiveStorage(app, treeUri, mode, staging)
        } catch (e: Exception) {
            fail("The library folder cannot be used: ${e.message}")
            j.release()
            return
        }
        var manifest: TransferManifest? = null
        var journals: JournalStore? = null
        var commit: LibraryCommitSink? = null
        val lazyJournals = object : JournalStore {
            override fun save(j: FileJournal) = journals!!.save(j)
            override fun load(fileId: String): FileJournal? = journals!!.load(fileId)
        }

        val listener = object : BaseListener() {
            override fun onFileVerified(fileId: String) {
                val m = manifest ?: return
                val file: ManifestFile = m.files.firstOrNull { it.fileId == fileId } ?: return
                val journal = journals?.load(fileId) ?: return
                val outcome = storage.finalizer(m.sessionId, file, lazyJournals, commit!!)(journal, emptyMap())
                when (outcome) {
                    is FinalizeOutcome.Committed, FinalizeOutcome.DuplicateDiscarded -> setFile(fileId, FileStatus.VERIFIED)
                    is FinalizeOutcome.Failed -> {
                        setFile(fileId, FileStatus.FAILED)
                        _ui.update { it.copy(message = "${file.relativePath.substringAfterLast('/')}: ${outcome.reason}") }
                    }
                }
            }
        }
        val rcv = TransferReceiver(
            sinks = { f -> storage.sinkFactory(manifest!!.sessionId)(f) },
            journals = lazyJournals,
            freeBytes = { FreeSpace.availableBytes(app, treeUri, mode, staging) ?: (Long.MAX_VALUE / 4) },
            listener = listener,
            streams = settings.streamCount.first(),
            connect = { host, port -> joined.connect(host, port) },
            onManifestDecoded = { m ->
                manifest = m
                journals = storage.journalStore(m.sessionId)
                commit = LibraryCommitSink(storage.docs, m)
                _ui.update {
                    it.copy(
                        sessionId = m.sessionId, title = titleOf(m), totalBytes = m.files.sumOf { f -> f.sizeBytes }, message = null,
                        files = m.files.map { f -> FileProgress(f.fileId, f.relativePath.substringAfterLast('/'), f.sizeBytes, FileStatus.WAITING) },
                    )
                }
                scope.launch { sessions.begin(m.sessionId, Role.RECEIVER, titleOf(m), m.files.sumOf { f -> f.sizeBytes }) }
            },
        )
        receiver = rcv
        try {
            rcv.run(joined.host, p.port, TlsContexts.client(p.certSpkiSha256), p.token)
        } finally {
            rcv.chunkSizeBytes.takeIf { it > 0 }?.let { runChunk = it.toLong() }
            receiver = null
            j.release()
            try {
                repo.rebuildFromFolder(treeUri) // show what arrived, even after an interruption
            } catch (e: Exception) {
                _ui.update { it.copy(message = it.message ?: "Received files could not be added to the library yet: ${e.message}") }
            }
        }
    }

    private fun titleOf(m: TransferManifest): String = when {
        m.series.size == 1 && m.movies.isEmpty() -> m.series.single().title
        m.series.isEmpty() && m.movies.size == 1 -> m.movies.single().title
        else -> "${m.series.size + m.movies.size} titles"
    }

    // ---- shared plumbing

    private open inner class BaseListener : TransferListener {
        private var lastDone = 0L

        override fun onState(s: SessionState) {
            if (s == SessionState.TRANSFERRING && transferStartMs == 0L) {
                transferStartMs = nowMs()
                startDoneBytes = _ui.value.doneBytes
            }
            if ((s == SessionState.VERIFYING || s == SessionState.COMPLETE) && transferEndMs == 0L && transferStartMs != 0L) transferEndMs = nowMs()
            _ui.update { it.copy(state = s, pairingText = if (s == SessionState.WAITING) it.pairingText else null) }
            persist()
        }

        override fun onBytes(total: Long, done: Long) {
            meter.record(maxOf(0L, done - lastDone), nowMs())
            lastDone = done
            _ui.update { it.copy(totalBytes = total, doneBytes = done) }
        }

        override fun onFileVerified(fileId: String) = setFile(fileId, FileStatus.VERIFIED)
        override fun onFileChanged(fileId: String) = setFile(fileId, FileStatus.CHANGED)
        override fun onError(message: String) { _ui.update { it.copy(message = message) } }
    }

    private fun setFile(fileId: String, status: FileStatus) {
        _ui.update { s -> s.copy(files = s.files.map { if (it.fileId == fileId) it.copy(status = status) else it }) }
    }

    private fun persist() {
        val s = _ui.value
        val id = s.sessionId ?: return
        scope.launch { sessions.update(id, s.state, s.doneBytes) }
    }

    /** Sender progress comes from its own counters; both roles publish the measured speed twice a second. */
    private suspend fun pollSpeed() {
        var lastSent = 0L
        while (currentCoroutineContext().isActive) {
            val s = sender
            if (s != null) {
                val sent = s.bytesSent.get()
                meter.record(maxOf(0L, sent - lastSent), nowMs())
                lastSent = sent
                _ui.update { it.copy(doneBytes = sent) }
            }
            _ui.update { it.copy(bytesPerSecond = meter.bytesPerSecond(nowMs())) }
            delay(500)
        }
    }

    private fun fail(message: String) {
        _ui.update { it.copy(state = SessionState.FAILED, message = message) }
    }

    private fun finish() {
        _ui.update { s ->
            val state = when {
                cancelled -> SessionState.CANCELLED
                s.state.isTerminal || s.state == SessionState.INTERRUPTED -> s.state
                else -> SessionState.INTERRUPTED
            }
            s.copy(active = false, state = state, bytesPerSecond = 0.0, pairingText = null, message = pauseMessage ?: s.message)
        }
        recordRun()
        request = null
        job = null
        persist()
    }

    /** Logs the measured speed of a completed transfer (time from the first byte to the last, excluding verification). */
    private fun recordRun() {
        val s = _ui.value
        if (s.state != SessionState.COMPLETE || transferStartMs == 0L) return
        val end = if (transferEndMs > 0) transferEndMs else nowMs()
        val bytes = if (sessionBytesOverride >= 0) sessionBytesOverride else (s.doneBytes - startDoneBytes).coerceAtLeast(0)
        val screenOn = app.getSystemService(android.os.PowerManager::class.java).isInteractive
        val config = BenchConfig(BenchPhase.FULL_PIPELINE, runStreams, runChunk, "default", runMode)
        runCatching { log.append(BenchRun(config, s.role?.name ?: "", s.band, screenOn, bytes, end - transferStartMs)) }
    }
}

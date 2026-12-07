package com.admoss.movora.sharing

import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import com.admoss.movora.core.bench.DiagnosticItem
import com.admoss.movora.core.bench.DiagnosticStatus
import com.admoss.movora.core.platform.Role
import com.admoss.movora.core.security.BouncyCastleCertProvider
import com.admoss.movora.core.security.TlsContexts
import com.admoss.movora.core.storage.ProbeEvaluator
import com.admoss.movora.core.storage.StorageMode
import com.admoss.movora.core.transfer.TransferMath
import com.admoss.movora.data.SettingsStore
import com.admoss.movora.data.saf.StorageProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetAddress
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

/** The checks behind the Sharing diagnostics screen. Each returns plain findings; nothing here changes any setting. */
class SharingDiagnostics(private val context: Context, private val settings: SettingsStore) {
    suspend fun run(): List<DiagnosticItem> = withContext(Dispatchers.IO) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val out = ArrayList<DiagnosticItem>()
        fun add(name: String, status: DiagnosticStatus, detail: String) { out += DiagnosticItem(name, status, detail) }

        add("Device", DiagnosticStatus.INFO, "${Build.MANUFACTURER} ${Build.MODEL}")
        add("Android", DiagnosticStatus.INFO, "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")

        val hasWifi = context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)
        add("Wi-Fi hardware", if (hasWifi) DiagnosticStatus.OK else DiagnosticStatus.FAIL, if (hasWifi) "present" else "this device has no Wi-Fi")
        if (hasWifi) {
            add("Wi-Fi switch", if (wifi.isWifiEnabled) DiagnosticStatus.OK else DiagnosticStatus.FAIL, if (wifi.isWifiEnabled) "on" else "turn Wi-Fi on before sharing")
            add("5 GHz support", if (wifi.is5GHzBandSupported) DiagnosticStatus.OK else DiagnosticStatus.WARN,
                if (wifi.is5GHzBandSupported) "supported" else "not supported, so sharing may be slower")
            if (Build.VERSION.SDK_INT >= 30) {
                add("Wi-Fi + hotspot at once", DiagnosticStatus.INFO,
                    if (wifi.isStaApConcurrencySupported) "your Wi-Fi can stay connected while sharing" else "your own Wi-Fi may disconnect while sharing")
            }
        }

        for (role in Role.values()) {
            val missing = Permissions.blocking(context, role).map { it.permission.substringAfterLast('.') }
            add("Permissions (${role.name.lowercase()})", if (missing.isEmpty()) DiagnosticStatus.OK else DiagnosticStatus.WARN, if (missing.isEmpty()) "granted" else "not yet granted: ${missing.joinToString()}")
        }
        val locationOk = Permissions.locationSwitchOk(context, Role.SENDER)
        add("Location switch", if (locationOk) DiagnosticStatus.OK else DiagnosticStatus.FAIL, if (locationOk) "fine for this Android version" else "turn Location on (Android 12 and older need it to start a hotspot)")
        val hasCamera = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        add("Camera", if (hasCamera) DiagnosticStatus.OK else DiagnosticStatus.WARN, if (hasCamera) "available for scanning" else "none: use the typed pairing text")

        val folder = settings.storageFolderUri.first()
        if (folder == null) {
            add("Library folder", DiagnosticStatus.FAIL, "not chosen yet")
        } else {
            val uri = android.net.Uri.parse(folder)
            val probe = StorageProbe(context).run(uri)
            val mode = ProbeEvaluator.evaluate(probe)
            add("Library folder mode", when (mode) { StorageMode.DIRECT -> DiagnosticStatus.OK; StorageMode.STAGED -> DiagnosticStatus.WARN; StorageMode.REJECTED -> DiagnosticStatus.FAIL },
                when (mode) { StorageMode.DIRECT -> "fast mode"; StorageMode.STAGED -> "compatible mode (one extra copy per file)"; StorageMode.REJECTED -> "this folder cannot receive files" })
            add("Folder details", DiagnosticStatus.INFO,
                "create=${probe.canCreate} write=${probe.canWriteBack} delete=${probe.canDelete} rename=${probe.renameVerifiedByListing} " +
                    "randomWrite=${probe.randomAccessOk} nameKept=${probe.nameKept} collision=${probe.collision}")
            val free = FreeSpace.availableBytes(context, uri, mode.takeIf { it != StorageMode.REJECTED } ?: StorageMode.STAGED, File(context.filesDir, "incoming"))
            add("Free space", if (free == null) DiagnosticStatus.WARN else DiagnosticStatus.INFO, free?.let { "${TransferMath.bytesText(it)} free" } ?: "the platform does not report it for this folder")
        }

        out += tlsCheck()
        add("Hotspot start", DiagnosticStatus.SKIPPED, "press \"Test hotspot\" to try it")
        add("Joining another phone", DiagnosticStatus.SKIPPED, "needs a second phone: do a real transfer")
        out
    }

    private fun tlsCheck(): DiagnosticItem = try {
        val cert = BouncyCastleCertProvider().create()
        val server = TlsContexts.server(cert).serverSocketFactory.createServerSocket(0, 1, InetAddress.getLoopbackAddress()) as SSLServerSocket
        var summary = ""
        val started = System.nanoTime()
        val t = thread(isDaemon = true) {
            runCatching { (server.accept() as SSLSocket).use { TlsContexts.harden(it); it.startHandshake(); it.inputStream.read() } }
        }
        TlsContexts.client(cert.spkiSha256).socketFactory.createSocket(InetAddress.getLoopbackAddress(), server.localPort).use { raw ->
            val c = raw as SSLSocket
            TlsContexts.harden(c)
            c.startHandshake()
            summary = "${c.session.protocol} with ${c.session.cipherSuite} in ${(System.nanoTime() - started) / 1_000_000} ms"
            c.outputStream.write(1)
        }
        server.close()
        t.join(2000)
        DiagnosticItem("Secure connection (TLS 1.3)", DiagnosticStatus.OK, summary)
    } catch (e: Exception) {
        DiagnosticItem("Secure connection (TLS 1.3)", DiagnosticStatus.FAIL, e.message ?: e::class.simpleName.orEmpty())
    }

    /** Starts the hotspot, reports what happened, and stops it again. */
    suspend fun testHotspot(): DiagnosticItem {
        val provider = LocalOnlyHotspotProvider(context)
        return try {
            when (val r = provider.start()) {
                is LinkResult.Up -> DiagnosticItem("Hotspot start", DiagnosticStatus.OK, "started (${r.security}${r.band?.let { ", $it" } ?: ""}); network name ${r.ssid}")
                is LinkResult.NotReady -> DiagnosticItem("Hotspot start", DiagnosticStatus.FAIL, AdviceText.forNotReady(r.reason))
                is LinkResult.Failed -> DiagnosticItem("Hotspot start", DiagnosticStatus.FAIL, AdviceText.forAdvice(r.advice, r.detail))
            }
        } finally {
            provider.stop()
        }
    }
}

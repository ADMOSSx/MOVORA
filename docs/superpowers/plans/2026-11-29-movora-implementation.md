# MOVORA Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (native execution, as the user chose) to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build MOVORA, a premium Android media library, player and direct phone-to-phone TLS sharing app, delivered as one ZIP repository that GitHub Actions builds into a debug APK.

**Architecture:** A pure-Kotlin/JVM `:core` module holds every testable rule (parsing, manifest, chunking, TLS pinning, resume, finalization, transfer engine). Android modules (`:data`, `:library`, `:player`, `:sharing`, `:app`) are thin adapters around it. Android-only behavior that cannot be unit-tested is kept small and listed as untested in the final report.

**Tech Stack:** Kotlin 2.4.10, Jetpack Compose (BOM `2026.11.01`), Material 3, Room, DataStore, Media3 1.10.x, ZXing + CameraX, BouncyCastle (`bcpkix`), AGP 9.5.x, Gradle 9.6.0, JDK 17, JUnit 5.

**Spec:** `docs/superpowers/specs/2026-11-29-movora-design.md` (Revision 3, approved). Executors read it alongside this plan.

## Global Constraints

- Package root `com.admoss.movora`; `minSdk 29`, `targetSdk 36`, `compileSdk 37.1` (release 37 with minor API level 1); fallback BOM `2026.04.01` with `compileSdk 36` if CI cannot install the 37.1 platform.
- AGP 9.5.x, Gradle 9.6.0, JDK 17, build-tools 36.0.0, Kotlin 2.4.10, Compose BOM `androidx.compose:compose-bom:2026.11.01`, Media3 1.10.x. Other versions (KSP, Room, DataStore, CameraX, ZXing, BouncyCastle) live only in `gradle/libs.versions.toml`, resolved at Task 1; none invented.
- Branding: name MOVORA, tagline "YOUR MEDIA. YOUR WORLD.", developer ADMOSS, github.com/ADMOSSx.
- Visual direction: dark by default, optional light; surface `#0D0D12`, accent `#FFB547`; system fonts only; no remote images.
- Transfer is **TLS 1.3 only**, ephemeral ECDSA P-256 certificate, receiver pins the certificate's public-key SHA-256; one-time 128-bit token sent inside TLS, single use, lockout after 3 failures.
- Defaults to benchmark, never promise: 4 MiB chunks, 2 TLS streams. Only measured MB/s is shown; ETA is labeled "estimated"; no "up to X" speed text anywhere.
- One link provider only: `LocalOnlyHotspotProvider`. No router/same-network sharing.
- Foreground service type `connectedDevice` only (never combined with `dataSync`); not sticky.
- Storage: user-selected SAF folder; no storage permissions; no `MANAGE_EXTERNAL_STORAGE`.
- No online metadata in v1.
- Permission list exactly as spec §8.2a, including `CHANGE_WIFI_STATE`, `ACCESS_FINE_LOCATION` with `maxSdkVersion="32"`, `NEARBY_WIFI_DEVICES` with `neverForLocation`.
- Never claim a build or test passed that did not run. Sandbox has no Android SDK or Gradle access; only the JVM harness (Task 1) and Python checks run there.

## Review Focus

1. **Huge and degenerate files:** a file of 4 GiB or more, a zero-byte file, a file smaller than one chunk, and a size that is not a multiple of the chunk size must plan, send and verify correctly (Long arithmetic, short last chunk). Pinned in Task 4 and Task 11.
2. **Phones with wrong clocks:** a certificate whose dates are far outside the receiver's clock must still be accepted if the pinned key matches, and rejected if it does not. Pinned in Task 6.
3. **Misbehaving stream:** duplicate chunks, out-of-order chunks across the 2 streams, a corrupted chunk, and a peer vanishing mid-chunk must not corrupt a file or hang the transfer. Pinned in Task 11.
4. **Unusual episode names:** multi-episode files (`S01E01-E02`), season 0 specials, `1x02` style, Arabic/Unicode titles, files with no season info, and a year in the title. Pinned in Task 2.
5. **Gaps, duplicates and collisions:** missing episode numbers, two files claiming the same episode, and an incoming name that already exists in the receiver's folder must neither lose data nor overwrite a user file. Pinned in Task 2 and Task 9.

---

## File Structure

```
settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/libs.versions.toml
gradlew, gradlew.bat, gradle/wrapper/{gradle-wrapper.jar,gradle-wrapper.properties}
.github/workflows/android.yml
scripts/{check_manifest.py,test_check_manifest.py,test_workflow.py,core-test.sh,shim/}
README.md, docs/benchmarks/TEMPLATE.md
core/   (pure JVM)   src/main/kotlin/com/admoss/movora/core/
    parse/EpisodeNameParser.kt, LibraryGrouper.kt
    manifest/TransferManifest.kt, MiniJson.kt, ManifestJson.kt, ManifestValidator.kt, NameSanitizer.kt, SeriesSidecar.kt
    chunk/ChunkPlanner.kt, Sha256.kt
    wire/Frame.kt, FrameCodec.kt, QrPayload.kt
    security/EphemeralCert.kt, BouncyCastleCertProvider.kt, PinnedTrustManager.kt, TlsContexts.kt, TokenGate.kt
    cache/HashCacheRules.kt
    transfer/ChunkTracker.kt, FileJournal.kt, TransferStateMachine.kt, SpeedMeter.kt,
             ChunkIo.kt, TransferSender.kt, TransferReceiver.kt
    storage/ProbeEvaluator.kt, FinalizationMachine.kt
    platform/HotspotErrorMapper.kt, PermissionPlanner.kt
    player/PlaybackPolicies.kt
    bench/BenchmarkPlan.kt, BenchmarkCsv.kt
    (tests mirror under core/src/test/kotlin/com/admoss/movora/core/)
data/     MovoraDatabase.kt, entities/, dao/, SettingsStore.kt, StorageProbe.kt, SafFileStore.kt, SafJournalStore.kt
library/  LibraryScanner.kt, LibraryRepository.kt, SidecarStore.kt
player/   PlayerController.kt
sharing/  Permissions.kt, LocalOnlyHotspotProvider.kt, PeerNetworkJoiner.kt, TransferService.kt, TransferSessionStore.kt
app/      MainActivity.kt, navigation/, ui/theme/, ui/screens/, ui/components/, AndroidManifest.xml
```

**Test commands.** Sandbox: `scripts/core-test.sh [TestClass]` (JVM harness). CI: `./gradlew :core:test --tests <class>`. Tasks 12 onward are Android code: their tests are the extracted pure logic in `:core` plus `assembleDebug`, lint and the manifest check in CI; instrumented tests are compiled in CI but **not run**.

---

## Milestone M0 — Skeleton

### Task 1: Repository, toolchain, CI and sandbox harness

**Files:**
- Create: all Gradle files, module `build.gradle.kts` stubs, `app/src/main/AndroidManifest.xml`, `.github/workflows/android.yml`, `scripts/*`, `.gitignore`
- Test: `scripts/test_check_manifest.py`, `scripts/test_workflow.py`

**Interfaces:**
- Produces: `scripts/check_manifest.py <manifest.xml>` exit 0 only if every spec §8.2a permission is present with the right attributes and no forbidden one (storage, background location, coarse location) appears; `scripts/core-test.sh [TestClass]` compiles `core/src/main` + `core/src/test` and runs tests; the CI workflow.

- [ ] **Step 1: Write failing checks.** `test_check_manifest.py`: the real manifest passes; a copy missing `CHANGE_WIFI_STATE` fails; a copy adding `READ_EXTERNAL_STORAGE` fails; `ACCESS_FINE_LOCATION` without `maxSdkVersion="32"` fails. `test_workflow.py` (parses YAML): triggers on push to `main`; JDK 17; steps include `:core:test` before `assembleDebug`; an `upload-artifact` step uploads the debug APK; an SDK step runs the SDK manager list to find the 37.1 platform.
- [ ] **Step 2: Run** `python3 -m pytest scripts -q`. Expected: FAIL (files missing).
- [ ] **Step 3: Create the skeleton.** `git init`; `settings.gradle.kts` includes `:core :data :library :player :sharing :app`; `core` is Kotlin JVM with JUnit 5; Android modules use AGP 9.5.x with `compileSdk { version = release(37) { minorApiLevel = 1 } }`, `minSdk 29`, `targetSdk 36`; wrapper pointing at Gradle 9.6.0 with the jar fetched from Gradle's GitHub repository and its SHA-256 recorded in `gradle/wrapper/README.md`. Manifest declares the §8.2a permissions, `android.hardware.wifi` required, camera not required, and `TransferService` with `foregroundServiceType="connectedDevice"`. Implement `check_manifest.py` and the workflow (ubuntu, Temurin 17, Gradle cache, license acceptance, platform lookup that fails with a message naming the fallback, `:core:test`, `check_manifest.py` on the merged manifest, lint, `assembleDebug`, upload artifact `movora-debug-apk`).
- [ ] **Step 4: Build the sandbox harness.** `scripts/core-test.sh` installs JDK 17 and the Kotlin compiler (from JetBrains' GitHub release) if reachable; compiles `core` excluding `BouncyCastleCertProvider.kt`; uses a small shim (`scripts/shim/`) that supplies the `org.junit.jupiter.api.Test` annotation and a reflection runner, with assertions from `kotlin.test`. Verify with a throwaway `SmokeTest` that passes, then delete it. If the compiler cannot be fetched, the script exits with "core tests NOT RUN" and the final report says so.
- [ ] **Step 5: Run** `python3 -m pytest scripts -q`. Expected: PASS. Commit: `git add -A && git commit -m "chore: project skeleton, CI, manifest check, sandbox harness"`

---

## Milestone M1 — `:core`

### Task 2: Episode name parsing and library grouping

**Files:**
- Create: `core/.../parse/EpisodeNameParser.kt`, `core/.../parse/LibraryGrouper.kt`
- Test: `core/src/test/.../parse/EpisodeNameParserTest.kt`, `LibraryGrouperTest.kt`

**Interfaces:**
- Produces:
  - `data class ParsedName(val title: String, val season: Int?, val episodes: List<Int>, val year: Int?)`
  - `object EpisodeNameParser { fun parse(fileName: String, parentFolder: String? = null): ParsedName }`
  - `data class ScannedFile(val relativePath: String, val sizeBytes: Long)`
  - `data class EpisodeEntry(val season: Int, val episode: Int, val file: ScannedFile, val duplicateOf: ScannedFile?)`
  - `data class SeriesGroup(val title: String, val seasons: Map<Int, List<EpisodeEntry>>, val missing: Map<Int, List<Int>>)`
  - `data class GroupedLibrary(val movies: List<ScannedFile>, val series: List<SeriesGroup>)`
  - `object LibraryGrouper { fun group(files: List<ScannedFile>): GroupedLibrary }`

- [ ] **Step 1: Write failing tests** with these assertions: `"Better.Call.Saul.S02E05.1080p.mkv"` → title "Better Call Saul", season 2, episodes [5]; `"show 1x02.mkv"` → season 1, [2]; `"Show.S01E01-E02.mkv"` → episodes [1, 2]; `"Show.S00E03.mkv"` → season 0; `"مسلسل.S01E04.mkv"` keeps the Arabic title; `"Movie.Name.2019.1080p.mkv"` → season null, year 2019, title "Movie Name"; `"Season 3/04 - Title.mkv"` with parent folder "Season 3" → season 3, [4]. Grouper: episodes ordered by season then episode; S01 with episodes 1,2,4 reports missing `{1: [3]}`; two files for S01E02 yield one entry (the larger file) whose `duplicateOf` points at the smaller, and neither file is dropped from the result; a no-season file goes to `movies`.
- [ ] **Step 2: Run** `scripts/core-test.sh EpisodeNameParserTest` — Expected: FAIL (not defined).
- [ ] **Step 3: Implement** both objects to the signatures above. Parser: ordered regexes (SxxEyy with optional range, NxM, folder-derived season), then clean separators and strip quality/codec tokens; never drop non-ASCII letters.
- [ ] **Step 4: Run** both test classes — Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): episode name parser and library grouper`

### Task 3: Manifest model, JSON, validation and name sanitizing

**Files:**
- Create: `manifest/TransferManifest.kt`, `MiniJson.kt`, `ManifestJson.kt`, `ManifestValidator.kt`, `NameSanitizer.kt`, `SeriesSidecar.kt`
- Test: `ManifestJsonTest.kt`, `ManifestValidatorTest.kt`, `NameSanitizerTest.kt`, `SeriesSidecarTest.kt`

**Interfaces:**
- Produces:
  - `enum class FileRole { VIDEO, SUBTITLE, POSTER }`
  - `data class ManifestFile(val fileId: String, val relativePath: String, val sizeBytes: Long, val sha256: String, val role: FileRole)`
  - `data class ManifestEpisode(val season: Int, val episode: Int, val title: String?, val videoFileId: String, val subtitleFileIds: List<String>)`
  - `data class ManifestSeries(val title: String, val posterFileId: String?, val overview: String?, val episodes: List<ManifestEpisode>)`
  - `data class ManifestMovie(val title: String, val videoFileId: String, val posterFileId: String?, val subtitleFileIds: List<String>)`
  - `data class TransferManifest(val sessionId: String, val version: Int, val files: List<ManifestFile>, val series: List<ManifestSeries>, val movies: List<ManifestMovie>)`
  - `object MiniJson { fun parse(text: String): Any?; fun write(value: Any?): String }` (maps, lists, strings, longs, booleans, null; no dependency)
  - `object ManifestJson { fun encode(m: TransferManifest): String; fun decode(text: String): TransferManifest }`
  - `data class ManifestLimits(val maxFiles: Int = 5000, val maxTotalBytes: Long = Long.MAX_VALUE, val maxPathLength: Int = 255)`
  - `sealed interface ManifestVerdict { object Ok : ManifestVerdict; data class Rejected(val reason: String) : ManifestVerdict }`
  - `object ManifestValidator { fun validate(m: TransferManifest, freeBytes: Long, limits: ManifestLimits = ManifestLimits()): ManifestVerdict }`
  - `object NameSanitizer { fun sanitize(name: String): String }`
  - `object SeriesSidecar { fun encode(series: ManifestSeries, files: List<ManifestFile>): String; fun decode(text: String): Pair<ManifestSeries, List<ManifestFile>> }`

- [ ] **Step 1: Write failing tests:** manifest with Arabic title and a 5 GiB file round-trips equal through `encode`/`decode`; validator rejects `relativePath = "../evil.mkv"`, `"a/../../b"`, an absolute path, a path with a NUL, a path over 255 chars, duplicate `fileId`, a `videoFileId` that is not in `files`, and total size greater than `freeBytes`; accepts a normal two-season manifest; `NameSanitizer.sanitize("A:B*C?.mkv")` returns `"A_B_C_.mkv"` and never returns an empty string or `".."`; sidecar round-trips.
- [ ] **Step 2: Run** `scripts/core-test.sh ManifestValidatorTest` — Expected: FAIL.
- [ ] **Step 3: Implement** the types and objects above. Validator checks every file path by splitting on `/` and rejecting empty, `.`, `..` segments and any character in the illegal set.
- [ ] **Step 4: Run** the four test classes — Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): manifest model, JSON, validation, sanitizing`

### Task 4: Chunk planning and SHA-256

**Files:**
- Create: `chunk/ChunkPlanner.kt`, `chunk/Sha256.kt`
- Test: `ChunkPlannerTest.kt`, `Sha256Test.kt`

**Interfaces:**
- Produces:
  - `const val DEFAULT_CHUNK_SIZE: Long = 4L * 1024 * 1024`
  - `data class ChunkRange(val index: Int, val offset: Long, val length: Int)`
  - `object ChunkPlanner { fun chunkCount(sizeBytes: Long, chunkSize: Long = DEFAULT_CHUNK_SIZE): Int; fun plan(sizeBytes: Long, chunkSize: Long = DEFAULT_CHUNK_SIZE): List<ChunkRange> }`
  - `object Sha256 { fun hex(bytes: ByteArray, off: Int = 0, len: Int = bytes.size): String; fun newDigest(): java.security.MessageDigest; fun toHex(bytes: ByteArray): String }`

- [ ] **Step 1: Write failing tests:** `plan(0)` is empty and `chunkCount(0)` is 0; a 1-byte file is one chunk of length 1; exactly 8 MiB is two chunks of 4 MiB; 8 MiB + 1 gives a last chunk of length 1; for `sizeBytes = 5L * 1024 * 1024 * 1024` the last range's `offset + length` equals the size and no offset is negative; `Sha256.hex("abc".toByteArray())` equals `ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad`.
- [ ] **Step 2: Run** `scripts/core-test.sh ChunkPlannerTest` — Expected: FAIL.
- [ ] **Step 3: Implement.** Offsets are `Long` throughout; `chunkCount` throws if the count would exceed `Int.MAX_VALUE`.
- [ ] **Step 4: Run** both — Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): chunk planner and SHA-256`

### Task 5: Frame codec and QR payload

**Files:**
- Create: `wire/Frame.kt`, `wire/FrameCodec.kt`, `wire/QrPayload.kt`
- Test: `FrameCodecTest.kt`, `QrPayloadTest.kt`

**Interfaces:**
- Consumes: `ManifestJson` is not needed; `Manifest` frame carries the JSON string.
- Produces:
  - `sealed interface Frame` with: `Hello(version: Int)`, `AuthToken(token: ByteArray)`, `StreamJoin(streamToken: ByteArray)`, `Manifest(json: String)`, `Have(fileId: String, bitmap: ByteArray)`, `ChunkTable(fileId: String, hashes: List<String>)`, `Chunk(fileId: String, index: Int, data: ByteArray)`, `ChunkRequest(fileId: String, index: Int)`, `FileDone(fileId: String, sha256: String)`, `FileChanged(fileId: String)`, `AllDone`, `Heartbeat`, `Error(code: String, message: String)`
  - `object FrameCodec { const val MAX_FRAME_BYTES: Int = 9 * 1024 * 1024; fun write(out: OutputStream, frame: Frame); fun read(input: InputStream): Frame }`
  - `data class QrPayload(val version: Int, val ssid: String, val password: String, val security: String, val port: Int, val token: ByteArray, val certSpkiSha256: ByteArray, val addressHint: String?)` and `object QrPayloadCodec { fun encode(p: QrPayload): String; fun decode(text: String): QrPayload }`

- [ ] **Step 1: Write failing tests:** every frame type round-trips through a `ByteArrayOutputStream`; a `Chunk` of 4 MiB round-trips; a stream declaring a length over `MAX_FRAME_BYTES` throws `ProtocolException` without allocating it; a truncated stream throws `EOFException`; an unknown type byte throws `ProtocolException`; QR round-trip keeps a 16-byte token and 32-byte fingerprint; `decode` rejects an unknown `version` and a payload with a token that is not 16 bytes.
- [ ] **Step 2: Run** `scripts/core-test.sh FrameCodecTest` — Expected: FAIL.
- [ ] **Step 3: Implement** big-endian length-prefixed frames with a one-byte type; QR text is URL-safe Base64 of a compact binary form, prefixed `MOVORA1:`.
- [ ] **Step 4: Run** both — Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): frame codec and QR payload`

### Task 6: TLS 1.3 pinning and token gate

**Files:**
- Create: `security/EphemeralCert.kt`, `BouncyCastleCertProvider.kt`, `PinnedTrustManager.kt`, `TlsContexts.kt`, `TokenGate.kt`
- Test: `PinnedTrustManagerTest.kt`, `TlsHandshakeTest.kt`, `TokenGateTest.kt`; fixtures `core/src/test/resources/{certA.p12,certB.p12}` generated with the JDK's `keytool` (password `test`), plus `scripts/make-fixtures.sh`

**Interfaces:**
- Produces:
  - `class EphemeralCert(val chain: Array<java.security.cert.X509Certificate>, val privateKey: java.security.PrivateKey) { val spkiSha256: ByteArray }`
  - `interface EphemeralCertProvider { fun create(): EphemeralCert }` and `class BouncyCastleCertProvider : EphemeralCertProvider` (P-256 key, self-signed, not-before backdated one day, not-after 7 days)
  - `class PinnedTrustManager(private val pinnedSpkiSha256: ByteArray) : javax.net.ssl.X509TrustManager` (checks only the key hash, never the dates)
  - `object TlsContexts { fun server(cert: EphemeralCert): SSLContext; fun client(pinnedSpkiSha256: ByteArray): SSLContext; fun harden(socket: SSLSocket) }` (TLS 1.3 only)
  - `sealed interface TokenResult { object Accepted; object Rejected; object LockedOut }` and `class TokenGate(expected: ByteArray, maxFailures: Int = 3) { fun verify(candidate: ByteArray): TokenResult }`

- [ ] **Step 1: Write failing tests:** pinning accepts `certA` when pinned to `certA`'s hash and rejects it when pinned to `certB`'s (throws `CertificateException`); **a certificate whose validity ended in 2001 is still accepted when the pin matches** (Review Focus 2); a loopback TLS 1.3 handshake between `TlsContexts.server(certA)` and `TlsContexts.client(hashA)` completes and `session.protocol == "TLSv1.3"`; a client forced to `TLSv1.2` fails the handshake; a client pinned to the wrong hash fails; `TokenGate`: correct token → `Accepted` once, a second correct use → `Rejected`; three wrong tokens → `LockedOut`, and then even the correct token → `LockedOut`; comparison uses `MessageDigest.isEqual`.
- [ ] **Step 2: Run** `scripts/core-test.sh TlsHandshakeTest` — Expected: FAIL.
- [ ] **Step 3: Implement** the types. `TlsContexts` uses `SSLContext.getInstance("TLSv1.3")` and sets enabled protocols to `["TLSv1.3"]`. `BouncyCastleCertProvider` is compiled and tested only in CI; the sandbox harness uses fixtures.
- [ ] **Step 4: Run** the three test classes — Expected: PASS (sandbox) and, in CI, an extra `BouncyCastleCertProviderTest` that checks `create()` yields a P-256 cert whose `spkiSha256` is 32 bytes and which a loopback handshake accepts.
- [ ] **Step 5: Commit** `feat(core): TLS 1.3 pinning and token gate`

### Task 7: Hash cache rules

**Files:**
- Create: `cache/HashCacheRules.kt`
- Test: `HashCacheRulesTest.kt`

**Interfaces:**
- Produces:
  - `const val HASH_ALGORITHM_VERSION: Int = 1`
  - `data class SourceIdentity(val uri: String, val sizeBytes: Long, val lastModifiedMs: Long, val headTailFingerprint: String)`
  - `data class CachedHash(val identity: SourceIdentity, val chunkSize: Long, val algorithmVersion: Int, val fileSha256: String, val chunkSha256: List<String>)`
  - `sealed interface ChunkCheck { object Match : ChunkCheck; data class SourceChanged(val index: Int) : ChunkCheck }`
  - `object HashCacheRules { fun isValid(entry: CachedHash, current: SourceIdentity, chunkSize: Long): Boolean; fun fingerprint(first64KiB: ByteArray, last64KiB: ByteArray): String; fun checkChunk(table: List<String>, index: Int, actualHex: String): ChunkCheck }`

- [ ] **Step 1: Write failing tests:** identical identity → valid; changed size → invalid; changed modified time → invalid; **same size and time but different head/tail fingerprint → invalid**; different chunk size → invalid; different `algorithmVersion` → invalid; `checkChunk` returns `SourceChanged(3)` when chunk 3's hash differs and `Match` otherwise.
- [ ] **Step 2: Run** `scripts/core-test.sh HashCacheRulesTest` — Expected: FAIL.
- [ ] **Step 3: Implement** `fingerprint` as SHA-256 over `first64KiB + last64KiB` (shorter files use whatever bytes exist).
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): hash cache validation rules`

### Task 8: Chunk tracking, journal and session state machine

**Files:**
- Create: `transfer/ChunkTracker.kt`, `FileJournal.kt`, `TransferStateMachine.kt`, `SpeedMeter.kt`
- Test: `ChunkTrackerTest.kt`, `FileJournalTest.kt`, `TransferStateMachineTest.kt`, `SpeedMeterTest.kt`

**Interfaces:**
- Produces:
  - `class ChunkTracker(val chunkCount: Int) { fun markComplete(i: Int); fun isComplete(i: Int): Boolean; fun missing(): List<Int>; fun toBitmap(): ByteArray; companion object { fun fromBitmap(bytes: ByteArray, chunkCount: Int): ChunkTracker } }`
  - `enum class FileState { RECEIVING, VERIFYING, FINALIZING, COPYING, COMMITTED, FAILED }`
  - `data class FileJournal(val fileId: String, val sizeBytes: Long, val fileSha256: String, val chunkSize: Long, val chunkSha256: List<String>, val completedBitmap: ByteArray, val state: FileState, val finalName: String?, val sourceIdentityKey: String)` and `object JournalJson { fun encode(j: FileJournal): String; fun decode(text: String): FileJournal }` (includes a checksum; a corrupted text throws `CorruptJournalException`)
  - `enum class SessionState { PREPARING, WAITING, CONNECTED, TRANSFERRING, PAUSED, INTERRUPTED, VERIFYING, COMPLETE, FAILED, CANCELLED }`, `sealed interface TransferEvent` with `HotspotReady`, `PeerConnected`, `BytesFlowing`, `UserPause`, `UserResume`, `LinkLost`, `AllBytesReceived`, `AllVerified`, `Failure(reason: String)`, `UserCancel`, `class TransferStateMachine(initial: SessionState = SessionState.PREPARING) { val state: SessionState; fun apply(e: TransferEvent): SessionState; companion object { fun recoverAfterRestart(persisted: SessionState): SessionState } }`
  - `class SpeedMeter(private val windowMs: Long = 2000) { fun record(bytes: Long, nowMs: Long); fun bytesPerSecond(nowMs: Long): Double }`

- [ ] **Step 1: Write failing tests:** tracker bitmap round-trips for 0, 1, 8, 9 and 10240 chunks and `missing()` is exact; out-of-range index throws; journal round-trips and a one-character corruption throws `CorruptJournalException`; state machine: `link lost` during TRANSFERRING → INTERRUPTED (not FAILED), `cancel` from any non-terminal state → CANCELLED, terminal states ignore further events, `recoverAfterRestart(TRANSFERRING) == INTERRUPTED`, `recoverAfterRestart(COMPLETE) == COMPLETE`; speed meter: 10 MB recorded at t=0 and 10 MB at t=1000 measured at t=1500 gives 10 MB/s (window 2 s), and returns 0.0 after 5 s of silence.
- [ ] **Step 2: Run** `scripts/core-test.sh TransferStateMachineTest` — Expected: FAIL.
- [ ] **Step 3: Implement** the four types; the state machine encodes the legal transitions from spec §8.6.
- [ ] **Step 4: Run** the four classes — Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): chunk tracker, journal, state machine, speed meter`

### Task 9: Storage probe evaluator and safe finalization

**Files:**
- Create: `storage/ProbeEvaluator.kt`, `storage/FinalizationMachine.kt`
- Test: `ProbeEvaluatorTest.kt`, `FinalizationMachineTest.kt`

**Interfaces:**
- Consumes: `FileJournal`, `FileState` (Task 8).
- Produces:
  - `enum class CollisionBehavior { FAILS, AUTO_RENAMES, OVERWRITES, UNKNOWN }`, `enum class StorageMode { DIRECT, STAGED, REJECTED }`
  - `data class ProbeObservations(val canCreate: Boolean, val canWriteBack: Boolean, val canDelete: Boolean, val flagRename: Boolean, val nameKept: Boolean, val randomAccessOk: Boolean, val renameOk: Boolean, val renameVerifiedByListing: Boolean, val collision: CollisionBehavior)`
  - `object ProbeEvaluator { fun evaluate(o: ProbeObservations): StorageMode }`
  - `interface FinalizationStorage { fun listNames(): Set<String>; fun sizeOf(name: String): Long?; fun rename(from: String, to: String): Boolean; fun delete(name: String): Boolean; fun sha256Of(name: String): String }`
  - `interface CommitSink { fun commit(journal: FileJournal, actualName: String) }`, `interface JournalStore { fun save(j: FileJournal); fun load(fileId: String): FileJournal? }`
  - `sealed interface FinalizeOutcome { data class Committed(val name: String) : FinalizeOutcome; object DuplicateDiscarded : FinalizeOutcome; data class Failed(val reason: String) : FinalizeOutcome }`
  - `class FinalizationMachine(storage: FinalizationStorage, journals: JournalStore, commit: CommitSink) { fun finalize(j: FileJournal, existingLibrary: Map<String, String>): FinalizeOutcome; fun recover(j: FileJournal): FinalizeOutcome }` (`existingLibrary` maps name to recorded SHA-256)

- [ ] **Step 1: Write failing tests:** evaluator: all-pass → DIRECT; `renameOk = false` → STAGED; provider that changed the name (`nameKept = false`) → STAGED; non-seekable (`randomAccessOk = false`) → STAGED; rename returns nothing but listing verifies (`renameVerifiedByListing = true`) → still DIRECT; `canCreate = false` → REJECTED; `OVERWRITES` collision does not change the mode. Finalization with an in-memory fake storage: success path ends `Committed`, the `.part` is gone and the journal reaches COMMITTED; **hash mismatch → `Failed`, no rename attempted**; an existing different file named `S01E01.mkv` yields `S01E01 (1).mkv` and the existing file's bytes are untouched (Review Focus 5); an existing file with the same name and same hash → `DuplicateDiscarded` and the `.part` deleted; provider that renames to a different name is accepted and that actual name is committed; a fake that "crashes" (throws) after each of the seven steps, then `recover` yields `Committed` or a clean restart, never a committed name whose size is wrong.
- [ ] **Step 2: Run** `scripts/core-test.sh FinalizationMachineTest` — Expected: FAIL.
- [ ] **Step 3: Implement** the evaluator per spec §8.5 results and the machine per the seven steps; every state change is saved to `JournalStore` before the next action.
- [ ] **Step 4: Run** both — Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): storage probe evaluator and safe finalization`

### Task 10: Platform error mapping and permission planning

**Files:**
- Create: `platform/HotspotErrorMapper.kt`, `platform/PermissionPlanner.kt`
- Test: `HotspotErrorMapperTest.kt`, `PermissionPlannerTest.kt`

**Interfaces:**
- Produces:
  - `enum class HotspotAdvice { RETRY_THEN_TOGGLE_WIFI, RETRY_THEN_DIAGNOSTICS, TURN_OFF_TETHERING, POLICY_BLOCKED, UNKNOWN }`, `object HotspotErrorMapper { fun map(reason: Int): HotspotAdvice }` (platform reasons: 1 no channel, 2 generic, 3 incompatible mode, 4 tethering disallowed)
  - `enum class Role { SENDER, RECEIVER }`, `data class PermissionRequirement(val permission: String, val runtime: Boolean)`, `object PermissionPlanner { fun runtimeNeeded(role: Role, sdkInt: Int): List<PermissionRequirement>; fun needsLocationServiceOn(role: Role, sdkInt: Int): Boolean }`

- [ ] **Step 1: Write failing tests:** reasons 1–4 map to the four advices and 99 → `UNKNOWN`; sender on SDK 32 needs `ACCESS_FINE_LOCATION` and location service on; sender on SDK 33 needs `NEARBY_WIFI_DEVICES` and no location; receiver on SDK 33 needs `NEARBY_WIFI_DEVICES` and `CAMERA`; receiver on SDK 32 needs `CAMERA` only; `POST_NOTIFICATIONS` appears only from SDK 33 and is marked optional by its own test name.
- [ ] **Step 2: Run** `scripts/core-test.sh PermissionPlannerTest` — Expected: FAIL.
- [ ] **Step 3: Implement** both objects.
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): hotspot error mapping and permission planning`

### Task 11: Transfer engine over TLS sockets

**Files:**
- Create: `transfer/ChunkIo.kt`, `TransferSender.kt`, `TransferReceiver.kt`
- Test: `TransferEngineTest.kt` (loopback, real TLS 1.3, real sockets)

**Interfaces:**
- Consumes: `FrameCodec`/`Frame` (Task 5), `TlsContexts`/`TokenGate`/`EphemeralCert` (Task 6), `HashCacheRules` (Task 7), `ChunkTracker`/`FileJournal`/`SpeedMeter` (Task 8), `ChunkPlanner`/`Sha256` (Task 4), `ManifestValidator` (Task 3).
- Produces:
  - `interface ChunkSource { fun length(): Long; fun read(offset: Long, buf: ByteArray, len: Int): Int; fun identity(): SourceIdentity }`
  - `interface ChunkSink { fun write(offset: Long, buf: ByteArray, len: Int); fun flush(); fun readBack(offset: Long, buf: ByteArray, len: Int): Int }`
  - `interface TransferListener { fun onState(s: SessionState); fun onBytes(total: Long, done: Long); fun onFileVerified(fileId: String); fun onFileChanged(fileId: String); fun onError(message: String) }`
  - `class TransferSender(manifest: TransferManifest, sources: (String) -> ChunkSource, hashCache: (String) -> CachedHash?, listener: TransferListener, streams: Int = 2) { fun serve(server: javax.net.ssl.SSLServerSocket, gate: TokenGate) }`
  - `class TransferReceiver(sinks: (ManifestFile) -> ChunkSink, journals: JournalStore, freeBytes: () -> Long, listener: TransferListener, streams: Int = 2) { fun run(host: String, port: Int, tls: SSLContext, token: ByteArray) }`

- [ ] **Step 1: Write failing tests** using in-memory sources/sinks and loopback sockets: (a) three files (0 bytes, 1 byte, 9 MiB + 3 bytes) arrive byte-identical with matching SHA-256 and every `onFileVerified` fires; (b) wrong token → receiver gets `Error`, no file data flows, and after three wrong tokens the listener refuses; (c) a client restricted to TLS 1.2 cannot connect; (d) the connection is dropped after 3 chunks, a new session with the same manifest resumes and **the sender transmits only the missing chunks** (assert sent-byte count); (e) a chunk flipped in transit by a test sink hook fails its hash and is re-requested once, ending correct; (f) duplicate and out-of-order `Chunk` frames never corrupt the output; (g) the source mutates mid-send → `onFileChanged` fires, that file is not marked verified; (h) a manifest whose total size exceeds `freeBytes()` is refused before any data; (i) idle for the watchdog interval → state INTERRUPTED. Add a size-only test: a synthetic 5 GiB `ChunkSource` that returns zeros is planned and its last chunk offset is correct without allocating the file (Review Focus 1, 3).
- [ ] **Step 2: Run** `scripts/core-test.sh TransferEngineTest` — Expected: FAIL.
- [ ] **Step 3: Implement** the sender and receiver. Sender: one control stream (`Hello` → `AuthToken` check → `Manifest` → receiver `Have`), a `ChunkTable` per file taken from a valid cache entry or hashed on demand, then `streams` data connections that authenticate with a session-bound `StreamJoin`; every chunk is hashed on the fly against the table and a mismatch aborts that file with `FileChanged`. Receiver: validates the manifest, verifies each chunk, flushes before recording completion in the journal, then checks the whole-file SHA-256 by `readBack`.
- [ ] **Step 4: Run** `TransferEngineTest` — Expected: PASS (all nine plus the size test).
- [ ] **Step 5: Commit** `feat(core): TLS transfer engine with resume and verification`

---

## Milestone M2 — Data and library (Android)

### Task 12: Room, DataStore and playback policies

**Files:**
- Create: `core/.../player/PlaybackPolicies.kt`, `data/MovoraDatabase.kt`, `data/entities/*.kt`, `data/dao/*.kt`, `data/SettingsStore.kt`
- Test: `PlaybackPoliciesTest.kt` (JVM); `data/src/androidTest/.../DaoTest.kt` (compiled in CI, **not run**)

**Interfaces:**
- Produces (core): `object PlaybackPolicies { fun resumePositionMs(positionMs: Long, durationMs: Long): Long; fun isFinished(positionMs: Long, durationMs: Long): Boolean; fun nextEpisode(current: Pair<Int, Int>, available: List<Pair<Int, Int>>): Pair<Int, Int>? }`
- Produces (data): entities `SeriesEntity, SeasonEntity, MediaItemEntity, SubtitleTrackEntity, CollectionEntity, CollectionItemEntity, PlaybackProgressEntity, FavoriteEntity, FileHashCacheEntity, TransferSessionEntity, TransferFileEntity, TransferChunkEntity`; `MovoraDatabase`; `SettingsStore` with `theme: Flow<ThemeMode>`, `storageFolderUri: Flow<String?>`, `streamCount: Flow<Int>`, `chunkSizeBytes: Flow<Long>`.

- [ ] **Step 1: Write failing tests (JVM):** resume returns 0 when under 10 s in or when within the last 90 s (treated as finished); `nextEpisode((1,3), [(1,1),(1,2),(1,3),(1,5),(2,1)])` is `(1,5)`; after the last episode of the last season it returns null; skipping gaps is intended.
- [ ] **Step 2: Run** `scripts/core-test.sh PlaybackPoliciesTest` — Expected: FAIL.
- [ ] **Step 3: Implement** `PlaybackPolicies`, then the Room schema (schema export on) and DAOs for library queries (Continue Watching ordered by last-watched, Favorites, collections), plus DataStore.
- [ ] **Step 4: Run** `PlaybackPoliciesTest` — Expected: PASS. CI: `assembleDebug` and `assembleDebugAndroidTest` compile.
- [ ] **Step 5: Commit** `feat(data): Room schema, settings store, playback policies`

### Task 13: SAF storage layer and storage probe

**Files:**
- Create: `data/StorageProbe.kt`, `data/SafFileStore.kt`, `data/SafJournalStore.kt`

**Interfaces:**
- Consumes: `ProbeObservations`, `ProbeEvaluator`, `StorageMode` (Task 9); `ChunkSource`, `ChunkSink` (Task 11); `FinalizationStorage`, `JournalStore` (Task 9).
- Produces: `class StorageProbe(context: Context) { fun run(treeUri: Uri): ProbeObservations }` (the seven checks of spec §8.5, sweeping `.movora/probe/` first and always cleaning up); `class SafFileStore(context: Context, treeUri: Uri, mode: StorageMode)` implementing `FinalizationStorage` and providing `sinkFor(file: ManifestFile): ChunkSink` and `sourceFor(uri: Uri): ChunkSource`; `class SafJournalStore(...) : JournalStore` (write-then-rename where supported, else checksummed rewrite).

- [ ] **Step 1: Write the Android-only verification up front.** Because this cannot run here, add `androidTest/StorageProbeInstrumentedTest.kt` (create/rename/delete on a temp tree) and make CI compile it. The decision logic stays covered by Task 9's tests.
- [ ] **Step 2: Confirm the pure tests still pass:** `scripts/core-test.sh ProbeEvaluatorTest` — Expected: PASS.
- [ ] **Step 3: Implement** the three classes. Use `DocumentsContract` for listing and rename (never `DocumentFile.listFiles` in hot paths), a read-write file descriptor channel for positional I/O, a flush before reporting a chunk durable, and the returned document address (or a re-query by name) after rename.
- [ ] **Step 4: Run** CI `assembleDebug` and `assembleDebugAndroidTest` — Expected: compile. **Not run on a device.**
- [ ] **Step 5: Commit** `feat(data): SAF file store, journal store and storage probe`

### Task 14: Library scanning, sidecars and repository

**Files:**
- Create: `library/LibraryScanner.kt`, `library/SidecarStore.kt`, `library/LibraryRepository.kt`

**Interfaces:**
- Consumes: `EpisodeNameParser`, `LibraryGrouper` (Task 2); `SeriesSidecar` (Task 3); DAOs (Task 12); `SafFileStore` (Task 13).
- Produces: `class LibraryScanner { suspend fun scan(treeUri: Uri): GroupedLibrary }`; `class SidecarStore { suspend fun read(seriesFolder: DocumentFile): Pair<ManifestSeries, List<ManifestFile>>?; suspend fun write(...) }`; `class LibraryRepository { fun movies(): Flow<List<MediaItem>>; fun shows(): Flow<List<SeriesWithSeasons>>; fun continueWatching(): Flow<List<MediaItem>>; fun favorites(): Flow<List<MediaItem>>; suspend fun rebuildFromFolder(treeUri: Uri); suspend fun createCollection(name: String); suspend fun addToCollection(collectionId: Long, mediaId: Long); suspend fun moveEpisode(mediaId: Long, season: Int, episode: Int) }`

- [ ] **Step 1: Extend the grouping tests** in `LibraryGrouperTest` for sidecar precedence: when a `series.json` exists its order and titles win over filename parsing (test on the pure merge function `LibraryGrouper.mergeWithSidecar(group, sidecar)` added here with signature `fun mergeWithSidecar(group: SeriesGroup, sidecar: ManifestSeries): SeriesGroup`).
- [ ] **Step 2: Run** `scripts/core-test.sh LibraryGrouperTest` — Expected: FAIL (merge not defined).
- [ ] **Step 3: Implement** `mergeWithSidecar`, then the Android scanner, sidecar store and repository; a reinstall test case in the README manual checklist (pick the same folder → identical library).
- [ ] **Step 4: Run** `LibraryGrouperTest` — Expected: PASS; CI compile for the rest.
- [ ] **Step 5: Commit** `feat(library): scanner, sidecars and repository`

---

## Milestone M3 — Player

### Task 15: Media3 player controller

**Files:**
- Create: `player/PlayerController.kt`

**Interfaces:**
- Consumes: `PlaybackPolicies` (Task 12), `LibraryRepository` (Task 14).
- Produces: `class PlayerController(context: Context, repo: LibraryRepository) { val state: StateFlow<PlayerUiState>; fun play(mediaId: Long); fun setSpeed(speed: Float); fun selectAudio(trackId: String); fun selectSubtitle(trackId: String?); fun release() }` with speeds 0.5 to 2.0, external `.srt`/`.vtt` from the chosen folder, progress saved every 5 s and on pause, and a 5-second auto-next countdown using `PlaybackPolicies.nextEpisode`.

- [ ] **Step 1: Confirm pure policies** — `scripts/core-test.sh PlaybackPoliciesTest` — Expected: PASS.
- [ ] **Step 2: Implement** `PlayerController` over `ExoPlayer` with a default track selector and remembered track preferences in `SettingsStore`.
- [ ] **Step 3: Run** CI `assembleDebug` and lint — Expected: compile, no lint errors. **Playback is untested until a device run.**
- [ ] **Step 4: Commit** `feat(player): Media3 controller with resume, tracks, speed, auto-next`

---

## Milestone M4 — Sharing (Android)

### Task 16: Hotspot provider, peer join and permission flow

**Files:**
- Create: `sharing/Permissions.kt`, `sharing/LocalOnlyHotspotProvider.kt`, `sharing/PeerNetworkJoiner.kt`

**Interfaces:**
- Consumes: `HotspotErrorMapper`, `PermissionPlanner`, `Role` (Task 10); `QrPayload` (Task 5).
- Produces: `interface LinkProvider { suspend fun start(): LinkResult }`; `sealed interface LinkResult { data class Up(val ssid: String, val password: String, val security: String, val band: String?) : LinkResult; data class Failed(val advice: HotspotAdvice, val detail: String) : LinkResult }`; `class LocalOnlyHotspotProvider(context: Context) : LinkProvider { fun stop() }` (15 s timeout, reservation closed on stop or loss); `class PeerNetworkJoiner(context: Context) { suspend fun join(p: QrPayload): JoinResult; fun release() }` with a 30 s timeout, the `NetworkCallback` kept registered for the session, sockets from the granted network's socket factory, gateway from link properties then the QR address hint, 3 connect attempts of 5 s.

- [ ] **Step 1: Confirm the pure parts** — `scripts/core-test.sh HotspotErrorMapperTest` and `PermissionPlannerTest` — Expected: PASS.
- [ ] **Step 2: Implement** the three files per spec §8.2, including the manual-entry backup (SSID, password and code typed in) and the diagnostics report fields.
- [ ] **Step 3: Run** CI `assembleDebug`, lint and `check_manifest.py` — Expected: pass. **Hotspot and join are untested until devices.**
- [ ] **Step 4: Commit** `feat(sharing): LocalOnlyHotspot provider, peer join, permissions`

### Task 17: Foreground transfer service and recovery

**Files:**
- Create: `sharing/TransferService.kt`, `sharing/TransferSessionStore.kt`

**Interfaces:**
- Consumes: `TransferSender`/`TransferReceiver`/`TransferListener` (Task 11), `TransferStateMachine`/`SpeedMeter` (Task 8), providers (Task 16), stores (Task 13).
- Produces: `class TransferService : Service` declared `connectedDevice`, `START_NOT_STICKY`, holding the hotspot reservation or network callback, a partial wake lock and a best-effort Wi-Fi lock, with Pause and Cancel notification actions, throttled progress, `onTimeout` handling that saves state and posts "Paused — tap to resume", and `TransferSessionStore` persisting sessions so `TransferStateMachine.recoverAfterRestart` runs at app start.

- [ ] **Step 1: Confirm state machine tests** — `scripts/core-test.sh TransferStateMachineTest` — Expected: PASS.
- [ ] **Step 2: Implement** the service and store; sender Resume creates a fresh hotspot and QR bound to the same `sessionId`.
- [ ] **Step 3: Run** CI `assembleDebug`, lint, `check_manifest.py` — Expected: pass. **Service behavior is untested until devices.**
- [ ] **Step 4: Commit** `feat(sharing): connectedDevice transfer service with recovery`

---

## Milestone M5 — Interface

### Task 18: Theme, navigation and library screens

**Files:**
- Create: `app/MainActivity.kt`, `app/navigation/MovoraNavHost.kt`, `app/ui/theme/{Color,Theme,Type}.kt`, `app/ui/components/{PosterCard,SectionRow}.kt`, `app/ui/screens/{Onboarding,Home,Library,SeriesDetail,Collections,Settings}Screen.kt`

**Interfaces:**
- Consumes: `LibraryRepository` (Task 14), `SettingsStore` (Task 12), `StorageProbe` (Task 13).
- Produces: `@Composable fun MovoraTheme(mode: ThemeMode, content: @Composable () -> Unit)` using `#0D0D12` and `#FFB547`; screens per spec §11 with edge-to-edge insets, back-handler navigation, adaptive layout at 600 dp or wider; onboarding that runs the probe and shows DIRECT, STAGED or the rejection message.

- [ ] **Step 1: Write ViewModel-level tests where logic exists** (`LibraryViewModelTest` for tab filtering and Continue Watching ordering) — Expected before implementation: FAIL in CI.
- [ ] **Step 2: Implement** the theme, navigation and screens with the design direction: poster grids, rounded cards, subtle motion, light theme option; branding "MOVORA" with tagline on onboarding and About (ADMOSS, github.com/ADMOSSx).
- [ ] **Step 3: Run** CI `:app:testDebugUnitTest`, lint, `assembleDebug` — Expected: pass.
- [ ] **Step 4: Commit** `feat(app): theme, navigation, library screens`

### Task 19: Share, Send, Receive, Transfer and Player screens

**Files:**
- Create: `app/ui/screens/{ShareSheet,Send,Receive,Transfer,Player}Screen.kt`, `app/ui/components/{QrImage,ProgressRing}.kt`

**Interfaces:**
- Consumes: `TransferService` (Task 17), `PlayerController` (Task 15), `QrPayloadCodec` (Task 5), `PermissionPlanner` (Task 10).
- Produces: the Share sheet (Entire series, One season, Selected episodes, plus single/multiple movies and collections), a Send screen with QR and the manual name/password/code backup, a Receive screen with ZXing + CameraX scanning and manual entry, a Transfer screen showing measured MB/s, progress ring, bytes, "estimated" time, band when exposed, per-file verified state, Pause and Cancel, and the player UI with track and speed sheets.

- [ ] **Step 1: Write failing tests** for the pure selection logic: `ShareSelection.toFileIds(...)` (add in `core/.../manifest/ShareSelection.kt` as `object ShareSelection { fun toFileIds(series: ManifestSeries, scope: ShareScope): List<String> }` with `sealed interface ShareScope { object Entire; data class Season(val n: Int); data class Episodes(val ids: Set<Pair<Int, Int>>) }`) — entire series returns every episode file and subtitle in season/episode order; one season returns only that season; selected episodes preserve order; poster id always included.
- [ ] **Step 2: Run** `scripts/core-test.sh ShareSelectionTest` — Expected: FAIL, then implement and re-run: PASS.
- [ ] **Step 3: Implement** the screens; no screen text states a speed number except the live measured value.
- [ ] **Step 4: Run** CI `assembleDebug`, lint, `check_manifest.py` — Expected: pass.
- [ ] **Step 5: Commit** `feat(app): share, send, receive, transfer and player screens`

### Task 20: Diagnostics and benchmark

**Files:**
- Create: `core/.../bench/BenchmarkPlan.kt`, `core/.../bench/BenchmarkCsv.kt`, `app/ui/screens/{Diagnostics,Benchmark}Screen.kt`, `docs/benchmarks/TEMPLATE.md`
- Test: `BenchmarkPlanTest.kt`, `BenchmarkCsvTest.kt`

**Interfaces:**
- Produces: `enum class BenchPhase { NETWORK_ONLY, SENDER_DISK_READ, RECEIVER_DISK_WRITE, FULL_PIPELINE }`, `data class BenchRun(val phase: BenchPhase, val streams: Int, val chunkBytes: Long, val tlsSuite: String, val storageMode: StorageMode, val screenOn: Boolean, val bytes: Long, val millis: Long)`, `object BenchmarkPlan { fun sweep(): List<BenchRun> }` (streams 1/2/4 × chunks 1/4/8 MiB × available suites), `object BenchmarkCsv { fun encode(device: String, androidVersion: String, runs: List<BenchRun>): String }`.

- [ ] **Step 1: Write failing tests:** `sweep()` covers every phase and the 3 × 3 combinations without duplicates; CSV has a header, one row per run, escapes commas in the device name, and computes MB/s as bytes / millis with no division error when `millis = 0` (empty cell).
- [ ] **Step 2: Run** `scripts/core-test.sh BenchmarkPlanTest` — Expected: FAIL.
- [ ] **Step 3: Implement** the two objects, then the Diagnostics screen (Wi-Fi feature, hotspot start, reported band, receiver join, loopback TLS handshake, copyable report) and the Benchmark screen with export.
- [ ] **Step 4: Run** both test classes — Expected: PASS; CI compile for screens.
- [ ] **Step 5: Commit** `feat: diagnostics and benchmark tools`

---

## Milestone M6 — Delivery

### Task 21: README, final verification and ZIP

**Files:**
- Create: `README.md`; Modify: `docs/benchmarks/TEMPLATE.md` if needed
- Output: `movora-repo.zip`

**Interfaces:**
- Consumes: everything above.

- [ ] **Step 1: Write the README:** install (download the debug APK from the Actions run), GitHub setup (create repo under ADMOSSx, push to `main`), how sharing works, the security model (TLS 1.3, pinned key, one-time token, QR as bearer secret), the permission table, storage modes, the fallback instructions (BOM `2026.04.01` with `compileSdk 36`), the manual device checklist (hotspot, join, resume after Wi-Fi off, reinstall rebuild, SAF folder types), and the spec's §15 limitations verbatim. Include no speed claims; link `docs/benchmarks/TEMPLATE.md`.
- [ ] **Step 2: Run every available check** and record exact results: `python3 -m pytest scripts -q`; `scripts/core-test.sh` (all `:core` tests, or "NOT RUN" with the reason); YAML parse of the workflow; a grep that no forbidden speed phrase or storage permission is present.
- [ ] **Step 3: Self-check the repository tree** against the File Structure section; list any file that is a stub.
- [ ] **Step 4: Create the ZIP** of the repository (excluding `.git` build output) and present it with the report: what ran, what did not run (Android compile, instrumented tests, hotspot, join, camera, SAF providers, service, player, real speeds), and "build not verified until the first GitHub Actions run".
- [ ] **Step 5: Commit** `docs: README and benchmark template`

---

## Self-review notes

- **Spec coverage:** §8.1 flow → Tasks 19; §8.2/8.2a → Tasks 10, 16, 1; §8.3 → Task 6; §8.4 → Tasks 3, 5, 7, 11; §8.5 → Tasks 9, 13; §8.6 → Tasks 8, 17; §8.7 → Tasks 3, 14; §8.8 and §12 → Tasks 20, 19; §9 → Tasks 12, 15; §10 → every task's tests; §11 → Tasks 18, 19; §13 → Tasks 1, 21; §15 → Task 21.
- **Honest gaps:** Tasks 12–20 Android code cannot be run here; their pure logic is tested in `:core`, the rest is compile, lint and manifest-checked in CI only.

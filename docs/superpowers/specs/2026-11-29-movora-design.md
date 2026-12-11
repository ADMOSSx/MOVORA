# MOVORA — Design Specification

*YOUR MEDIA. YOUR WORLD.* · Developer: ADMOSS · github.com/ADMOSSx
Status: **REVISION 3 (final technical corrections) — awaiting approval. No application code has been written.**
Date: 2026-11-29

**Revision 3 changes:** foreground-service type re-evaluated against `connectedDevice` and user-initiated data transfer jobs; `connectedDevice` chosen (§8.6) · toolchain re-verified with the exact Compose BOM and the `compileSdk 37.1` requirement (§6) · SAF probe extended to rename support and safe finalization of partial files (§8.5) · complete LocalOnlyHotspot permission list including `CHANGE_WIFI_STATE` (§8.2a).

**Revision 2 changes (retained):** TLS 1.3 for the transfer (§8.3) · Wi-Fi failure handling, network binding and unsupported devices (§8.2) · SAF staging and resume (§8.5) · foreground service and recovery (§8.6) · same-router fallback removed (§4, §8) · no guaranteed speeds, benchmark plan (§8.8, §12) · hash cache cannot go stale (§8.4). Branding, features, module architecture and visual direction are unchanged.

---

## 1. Intent

MOVORA is a premium, cinematic Android app for personal media. Its reason to exist is one moment: a user has a whole TV series organized in MOVORA, taps **Share**, and a friend taps **Receive**. The phones connect directly over Wi-Fi with no router and no internet, and the friend ends up with the same series, already organized and ready to watch. Existing sharing apps deliver a messy pile of files that the receiver sorts by hand. MOVORA removes that problem.

Priorities, in the user's order:

1. Extremely fast offline sharing
2. Perfect preservation of media organization
3. Beautiful, easy media library
4. Excellent built-in video player
5. Reliability and simplicity

When a decision is a trade-off, the earlier priority wins. Where speed meets security, the user has decided: **the transfer is always TLS 1.3 encrypted and authenticated**, and speed is then optimized and measured inside that.

## 2. Goals, non-goals, anti-goals

**Goals**
- Send a movie, several movies, a collection, a whole series, one season, or selected episodes, phone to phone.
- The receiver's library matches the sender's: season order, episode order, posters, metadata, subtitles.
- Original files transferred byte for byte, verified with SHA-256, resumable after interruption.
- Live measured MB/s, progress, ETA and connected Wi-Fi band shown during transfer.
- A cinematic Material 3 interface, dark by default, optional light theme.

**Non-goals (v1)**
- iOS, desktop, simultaneous multi-receiver sending.
- Streaming or casting, DRM, transcoding, cloud sync, accounts.
- Online metadata scraping (C3).
- Wi-Fi Direct transport (interface reserved, not built).
- **Sharing over an existing router / same Wi-Fi network (removed from MVP).**

**Anti-goals (failure even if it technically works)**
- Receiver has to organize anything manually.
- Any video re-encoding or quality loss.
- Any internet or cloud server involvement in sharing.
- Unencrypted or unauthenticated transfer.
- Advertising a speed the app has not measured.
- Claiming something works that was never built or tested.

## 3. Constraints

- The user is on the free Claude plan with no Android Studio. All real builds happen in **GitHub Actions**.
- The authoring sandbox has no Android SDK and cannot reach Google Maven or the Gradle servers. **A real Android build cannot be run during authoring.** The first real build is the first CI run.
- The sandbox can install a JDK 17 and (to be confirmed at plan time) a Kotlin compiler from GitHub releases, so **pure-JVM logic, including TLS 1.3 pinning, can be compiled and tested for real** (§10).
- Hotspot, Wi-Fi speed, camera/QR, SAF providers, foreground-service behavior and the player cannot be exercised without real phones. They stay **unverified until the user tests on devices**.

## 4. Approaches considered

**Transport:** Nearby Connections (simple, no band/stream control, needs Play Services) · **own Wi-Fi link + TCP (chosen by user)** · both behind one interface.

**Link creation:** **LocalOnlyHotspot (chosen)** — system-generated SSID/password, predictable, API 26+ — versus a Wi-Fi Direct group, which can request 5 GHz but has more vendor quirks and stale-group failures. A `LinkProvider` interface is kept so a Wi-Fi Direct provider can be added later. **The MVP ships exactly one provider: `LocalOnlyHotspotProvider`.** The previously proposed same-network provider is removed.

**Transport security:** TLS 1.3 (chosen by user in review) versus hotspot WPA2 + app-level HMAC (rejected: it authenticated the peer but did not give authenticated encryption of the data stream).

## 5. Decisions

**Made by the user:** option B (hotspot + QR + TCP, chunking, resume, SHA-256); user-selected storage folder; Kotlin, Compose, Material 3, Room, DataStore, Media3; dark default theme; ZIP repo with GitHub Actions debug APK; TLS 1.3 for transfer; target API 36 with a modern stable toolchain; no same-router fallback; no guaranteed speed claims; no stale hash caches.

**Made by me:** everything else, flagged in §6 as C1–C13.

## 6. Toolchain and builder's calls

**Verified against official Android/Gradle pages and release notes on 2026-11-29:**

| Item | Value | Verified fact |
|---|---|---|
| Android Gradle Plugin | **9.5.x** (9.5.1 is the latest patch on the release-notes page; the newest 9.5 patch is resolved at plan time) | AGP 9.5 is the current stable line (October 2026). Requires Gradle ≥ 9.6.0, JDK 17, build-tools 36.0.0 |
| Gradle | **9.6.0** | The minimum and default for AGP 9.5 |
| JDK | **17** (Temurin) in CI | Minimum and default for AGP 9.5 |
| SDK build-tools | **36.0.0** | Minimum and default for AGP 9.5 |
| Compose BOM | **`androidx.compose:compose-bom:2026.11.01`** (Compose 1.13.0, Material 3 1.5.0) | Stable since 18 Nov 2026. **Requires Kotlin 2.2 or newer and `compileSdk 37.1`** |
| Kotlin | **2.4.10** | Satisfies Compose's "2.2 or newer"; it is the version shown in AGP 9.5's official plugin example. AGP 9 uses built-in Kotlin |
| Media3 | **1.10.x** | Released March 2026 |

**Platform levels:** `minSdk 29` · **`targetSdk 36`** (your requirement) · **`compileSdk 37.1`**, written in the Gradle DSL as release 37 with minor API level 1. `compileSdk` only decides which APIs the code compiles against; the app still *behaves* as an API 36 app. Newer libraries cannot be built with a lower `compileSdk`, which is why the two differ.

**Fallback (decided now so a CI failure has a known path):** if the CI image cannot provide the 37.1 platform, use BOM `2026.04.01` (Compose 1.11, the last release I verified as built for `compileSdk 36`) with `compileSdk 36`. AGP 9.5 supports both.

**Still resolved at plan time (not guessed here):** exact KSP, Room, DataStore, CameraX, ZXing and BouncyCastle versions, all recorded in `gradle/libs.versions.toml`.
**Known friction:** AGP 9's built-in Kotlin interacts with KSP/Room. A project migrating in November 2026 reported needing the property `android.disallowKotlinSourceSets=false`. This is a third-party report, so it is a first-build thing to verify, not an assumption.

| # | Call | Reason |
|---|------|--------|
| C1 | Package `com.admoss.movora`; `minSdk 29`, `targetSdk 36`, `compileSdk 37.1` | API 36 target requested; minSdk 29 gives TLS 1.3 by default and `WifiNetworkSpecifier` |
| C2 | Toolchain table above. CI installs the platform and build-tools explicitly and **looks up the exact platform package name with the SDK manager's list command instead of assuming it** (minor platforms are named differently), with licenses accepted | Requirement 8: correct SDK/JDK/Gradle |
| C3 | **No online metadata in v1.** Automatic organization from filenames (`S01E02`, `1x02`, "Season 1" folders) plus manual edit; posters from picked images or a video frame | Offline-first; scraping needs internet and an API key |
| C4 | QR scanning with ZXing + CameraX (no Play Services); manual code entry as backup | Keeps option B's no-Google dependency |
| C5 | System fonts, no remote images | Everything works offline |
| C6 | Starting transfer parameters: 4 MiB chunks, 2 TLS streams, tunable | **Starting points only; benchmarks decide defaults (§12)** |
| C7 | Replaced by §8.3 (TLS 1.3) | User decision |
| C8 | Gradle wrapper jar fetched from Gradle's GitHub repository at setup and its checksum recorded; the Gradle 9.6.0 distribution is downloaded by CI | Wrapper needs a binary jar; the authoring sandbox cannot reach the Gradle servers |
| C9 | Ephemeral certificates generated with BouncyCastle (`bcpkix`) inside `:core` | Pure JVM, so testable; if unreachable from the sandbox, tests use fixture certificates and CI exercises the generator |
| C10 | Storage mode chosen by the probe of §8.5 | SAF providers differ |
| C11 | **Foreground service type `connectedDevice`** (not `dataSync`); user-initiated data transfer jobs rejected for the MVP | Re-evaluated in §8.6 |
| C12 | Hash cache policy of §8.4 | No stale hashes |
| C13 | Permission list of §8.2a, checked in CI by a merged-manifest check | Requirement: all hotspot permissions declared |

## 7. Architecture

Gradle modules (single APK), unchanged:

- `:core` — **pure Kotlin/JVM, no Android dependency**: filename parser, manifest model + JSON, chunk planner, SHA-256, frame codec, **TLS context/pinning logic**, certificate generation, token handshake, resume state machine, transfer state machine, hash-cache validation rules, speed meter, QR payload codec, error-code mapping tables.
- `:data` — Room, DataStore, SAF access, storage probe.
- `:library` — scanning, series/season/episode grouping, collections, favorites, continue watching.
- `:player` — Media3 ExoPlayer wrapper and state.
- `:sharing` — Android side: `LocalOnlyHotspotProvider`, receiver join, sockets, foreground service, transfer engine.
- `:app` — Compose UI, navigation, theme, wiring.

Direction: `app → sharing, player, library → data → core`. `:core` depends on nothing.

**Data model (Room):** `Series`, `Season`, `MediaItem` (movie/episode), `SubtitleTrack`, `Collection`, `CollectionItem`, `PlaybackProgress`, `Favorite`, `FileHashCache`, `TransferSession`, `TransferFile`, `TransferChunk`.

**Storage layout (uninstall-safe):**

```
<chosen folder>/MOVORA/<Series>/Season 01/S01E01 - Title.mkv
<chosen folder>/MOVORA/<Series>/poster.jpg
<chosen folder>/MOVORA/<Series>/.movora/series.json      ← sidecar manifest
<chosen folder>/MOVORA/.movora/incoming/<sessionId>/     ← partial files + journals
<chosen folder>/MOVORA/.movora/probe/                  ← temporary storage-probe files (swept at start)
```

Reinstalling and choosing the same folder rebuilds the library from sidecars; hand-added files are organized by the filename parser.

**Platform compliance for target 36:** edge-to-edge is enforced (all screens handle system insets), predictive back is default (navigation uses the back-handler APIs), and large-screen/foldable resizing is not opt-out-able (layouts adapt at ≥ 600 dp). No native libraries are bundled, so 16 KB page-size devices are not a concern.

## 8. Sharing design

### 8.1 Flow

**Send:** open a series/movie/collection → Share → *Entire series / One season / Selected episodes* → app prepares hashes (usually already cached) → starts hotspot → shows QR and "Waiting for friend…".
**Receive:** Receive → scan QR → one system approval to join the temporary network → connected → preview of what is coming → accept → transfer.
**Manual backup (still direct hotspot, no router):** the Send screen can also show the network name, password and a short code; the Receive screen accepts them typed in. Used when the camera or QR fails.

### 8.2 Link establishment and failure handling

**Sender (`LocalOnlyHotspotProvider`)**
- *Preflight:* Wi-Fi hardware present; Wi-Fi switched on; required permission granted (`NEARBY_WIFI_DEVICES` on Android 13+, location permission and location service on Android 12 and below); no tethering already running. Each failed check produces a specific, actionable message instead of a generic error.
- *Start:* `startLocalOnlyHotspot` with a 15 s timeout. The reservation is held by the foreground service and closed on cancel, completion, service stop, or hotspot-stopped callback.
- *Failure mapping:* the four platform failure reasons map to user text — no free channel (retry once, then ask to turn Wi-Fi off/on), generic failure (retry once, then show diagnostics), incompatible mode (ask the user to turn off hotspot/tethering), tethering disallowed (device policy or carrier block: explain, link to diagnostics).
- *Credentials:* read from the reservation (`SoftApConfiguration` on API 30+, `WifiConfiguration` on API 29), including security type, so the QR reflects WPA2 or WPA3 correctly.
- *Side effect disclosed:* on some devices the sender's own Wi-Fi connection drops while the hotspot is up.

**Receiver**
- Build a `WifiNetworkSpecifier` from the QR and `requestNetwork` with a 30 s timeout (includes the user's approval prompt).
- *Callbacks:* available → proceed; unavailable → "Connection refused or network not found", offer retry and manual entry; lost → transfer goes to INTERRUPTED, not failed.
- **The `NetworkCallback` stays registered for the whole session** — unregistering releases the connection.
- **Network binding:** sockets are created from the granted `Network`'s own socket factory, **not** by binding the whole process. Other app traffic is untouched.
- *Sender address:* derived from the joined network's link properties (default gateway / DHCP server); the QR carries an optional address hint as a fallback. Connect timeout 5 s, 3 attempts.
- *Side effect disclosed:* on devices without Wi-Fi concurrency, the receiver's normal Wi-Fi disconnects during the transfer and is restored afterwards.

**Unsupported or hostile devices**
- A **Sharing diagnostics** screen (Settings) checks: Wi-Fi feature, hotspot start, reported band, receiver join, loopback TLS handshake. It produces a copyable report.
- If hotspot sharing cannot work on a device, MOVORA says so plainly and tells the user why; it does not silently degrade to a router path (removed from MVP).
- Retries are bounded; an idle watchdog (heartbeat every few seconds, 15 s silence = dead link) moves the session to INTERRUPTED.

**Android 17 note:** apps targeting API 37 must hold a new local-network permission (`ACCESS_LOCAL_NETWORK`). At target 36 this is opt-in, and `NEARBY_WIFI_DEVICES` covers hotspot use. The permission layer is written so that adding the new permission is the only change needed when MOVORA later targets 37.

### 8.2a Manifest permissions and runtime requests

Official guidance verified: a local-only hotspot needs `NEARBY_WIFI_DEVICES` on Android 13+ and `ACCESS_FINE_LOCATION` on older versions; a connected-device foreground service needs `CHANGE_NETWORK_STATE` or `CHANGE_WIFI_STATE` declared. `CHANGE_WIFI_STATE` is also required to start the hotspot (per the platform API reference; the CI check below catches any omission).

| Permission | Type | Used for | Notes |
|---|---|---|---|
| `INTERNET` | normal | Opening and accepting TCP sockets on the local link | No internet is used; sockets still need it |
| `ACCESS_NETWORK_STATE` | normal | Reading the joined network's link properties | Receiver |
| `ACCESS_WIFI_STATE` | normal | Wi-Fi on/off check, hotspot configuration | Both |
| **`CHANGE_WIFI_STATE`** | normal | **Starting the local-only hotspot**; also satisfies the `connectedDevice` prerequisite | Sender (declared on both) |
| `CHANGE_NETWORK_STATE` | normal | `requestNetwork` to join the sender's hotspot; also satisfies the `connectedDevice` prerequisite | Receiver (declared on both) |
| `NEARBY_WIFI_DEVICES` | runtime, API 33+ | Hotspot start (sender) and Android 16 local-network access (both) | Declared with `neverForLocation`, because MOVORA derives no location from Wi-Fi; the flag is omitted only if that ever changes |
| `ACCESS_FINE_LOCATION` | runtime, **`maxSdkVersion="32"`** | Hotspot start on Android 12 and below | The system Location switch must also be on there |
| `ACCESS_COARSE_LOCATION` | runtime, **`maxSdkVersion="32"`** | Must be requested together with fine location on Android 12 | Sender |
| `FOREGROUND_SERVICE` | normal | Foreground service | Both |
| **`FOREGROUND_SERVICE_CONNECTED_DEVICE`** | normal | Service type `connectedDevice` | Both |
| `POST_NOTIFICATIONS` | runtime, API 33+ | Transfer notification | Optional; transfer runs without it |
| `CAMERA` | runtime | QR scanning | Receiver; camera feature declared **not required** |
| `WAKE_LOCK` | normal | CPU wake lock and Wi-Fi lock during transfer | Both |

**Not requested:** storage permissions (the chosen folder uses SAF), background location, battery-optimization exemption. The Wi-Fi hardware feature is declared **required**, since the app cannot work without it.

**Runtime flow:** each permission is requested at the moment of use with a one-line reason; a denial shows what will not work; a permanent denial links to the app's settings page. Declined notifications never block a transfer.
**CI check (C13):** a script prints the merged manifest's permissions and fails the build if any permission in this table is missing or if a forbidden one appears. Android Lint's missing-permission check also runs.
**Android 17:** when MOVORA later targets API 37, `ACCESS_LOCAL_NETWORK` is added to this table; nothing else changes.

### 8.3 Security: TLS 1.3

- **Protocol:** TLS 1.3 only, on both sides. No fallback to older versions. Android 10+ (our minSdk) provides it by default.
- **Server identity:** the sender generates an **ephemeral ECDSA P-256 key and self-signed certificate per session**, kept in memory only, short-lived.
- **Pinning:** the QR carries the **SHA-256 fingerprint of the certificate's public key**. The receiver uses a custom trust manager that accepts only the certificate matching that fingerprint. It is never "trust all certificates".
- **Client authentication:** inside the TLS channel the receiver sends the QR's one-time 128-bit token; the sender compares it in constant time, accepts it once, and closes the listener after three failures (a new QR is then required). Extra data streams join the already authenticated session with a session-bound stream token issued over the control stream.
- **Cipher suites:** the platform's TLS 1.3 suites (AES-GCM, ChaCha20-Poly1305). Which is faster on a given phone is measured, not assumed (§12).
- **Retained:** per-chunk and whole-file SHA-256 stay, because they drive resume and end-to-end verification at rest, not because TLS is weak in transit.
- **Honest limits:** whoever photographs or reads the QR holds the same one-time capability as the friend, so the QR is shown only while waiting and is invalidated on first successful connect. TLS costs CPU; on weak phones it may reduce throughput. MOVORA has no unencrypted "fast mode".

### 8.4 Protocol and hash-cache integrity

**Frames (inside TLS):** `HELLO` → `MANIFEST` (series, seasons, episodes in order, posters, subtitles, sizes, per-file SHA-256, per-file identity) → receiver `HAVE` (verified chunks) → per file `CHUNK_TABLE` (SHA-256 per chunk) → `CHUNK(fileId, index, bytes)` → `FILE_DONE` → `ALL_DONE`. Heartbeats on idle.

**Manifest validation (receiver treats the peer as untrusted):** file names sanitized, no path separators or `..`, size and count limits, total size checked against free space before accepting.

**Hash cache — it must never be trusted blindly.**
1. **Cache key and validation:** entries store source identity, size, last-modified time, a fingerprint of the first and last 64 KiB, chunk size and algorithm version. The entry is valid only if all still match. Modified-time alone is not trusted.
2. **Checked twice:** when the user taps Share, and again immediately before each file is sent. A mismatch discards the entry and rehashes (the UI shows "Preparing…").
3. **Authoritative at send time:** while sending, the sender hashes every chunk it actually reads and compares it with the chunk table. A mismatch means the source changed mid-send: that file is stopped, marked "changed during transfer", and offered for resend.
4. **End-to-end:** the receiver verifies each chunk on arrival and the **whole file's SHA-256** against the manifest after completion.
5. **Resume across versions:** the journal stores the file identity; if the manifest's identity differs on resume, the old partial data for that file is discarded.
6. Hashing runs in the background after import so Share is usually instant.

### 8.5 SAF storage probe, staging, resume and safe finalization

**Storage probe** runs when the folder is chosen, again when its permission or volume changes, and as a quick one-file version at the start of every transfer. It works in `.movora/probe/` (swept at start in case an earlier probe was killed) and tests, in order:

1. **Provider flags** for the folder and a probe file: writable, deletable, **renamable** (`FLAG_SUPPORTS_RENAME`), and whether move is supported.
2. **Create** `probe.part` as a generic binary file.
3. **Name fidelity:** the provider must keep the exact requested name (some providers append an extension based on file type).
4. **Random-access write:** open read-write, write at a non-zero offset, read it back, pre-size the file, flush to storage. A provider that gives a non-seekable stream fails here.
5. **Rename:** rename `probe.part` to `probe.mkv`. Record whether the call returns the new document address (it may differ from the old one) or nothing. Then verify by listing the folder that the old name is gone, the new name is exact, and the size and content are unchanged.
6. **Rename collision behavior:** with `probe.mkv` present, rename a second `.part` onto it and record whether the provider fails, auto-renames or overwrites. **Finalization never relies on overwrite;** the result is recorded for diagnostics.
7. **Delete** both probe files and verify they are gone.

**Result:**
- **DIRECT mode** only if steps 1–7 all pass. Rename support is **required** for DIRECT, because it is the finalization step.
- **STAGED mode** if any random-access or rename step fails but the folder still accepts create, write and delete.
- **Folder rejected** (user must pick another) if even create/write/delete fails.

**DIRECT mode:** chunks are written into `<name>.part` in the destination folder with positional writes.
**STAGED mode:** chunks land in app-private storage; each file is copied into the chosen folder only after it has fully verified (final name created from a complete, verified source), then the staging copy is deleted. This costs an extra write pass, so it is the fallback, not the default.

**Free space:** checked against the manifest before acceptance (volume free space where the platform exposes it, a clear warning where it does not) and per file in STAGED mode.

**Crash-safe resume:** write chunk → verify SHA-256 → flush to storage → *then* record the chunk as complete in the journal and Room. A chunk is never marked complete before it is durable. The journal (`.movora/incoming/<sessionId>/`, itself replaced by write-then-rename where supported, else rewritten whole with a checksum) holds file id, expected size, whole-file hash, chunk size, chunk table, completed bitmap and file state, so it survives reinstalling MOVORA. On resume the receiver checks the `.part` size, re-verifies the last few completed chunks, and sends `HAVE`; any chunk that fails its hash is re-requested alone.

**Safe finalization (DIRECT mode), each step idempotent and journaled:**

1. All chunks verified; close the write handle after a final flush.
2. Whole-file SHA-256 over a fresh read-back handle must equal the manifest hash.
3. Journal state → `FINALIZING` with the chosen final name. The name is sanitized and checked against the folder listing: if a file with that name already exists and the library records the same size and hash, the incoming copy is discarded as a duplicate; otherwise a numbered unique name is chosen. Existing user files are never overwritten.
4. **Rename** `.part` → final name.
5. **Verify the rename:** a rename that returns nothing is not trusted either way; the folder listing decides. The final name must exist, the `.part` must be gone, and the size must equal the expected size. If the provider changed the name, the actual name and document address are accepted and recorded as they are.
6. **Commit point:** write the series sidecar entry, then mark the file verified in Room, then delete the journal entry. Only committed files appear as playable in the library.
7. **Recovery after a crash or kill** at any step: on start, every `FINALIZING` journal is reconciled. If the final-named file exists with the right size, its hash is re-checked and the commit is completed. If only the `.part` exists, finalization restarts at step 2. Stray `.part` files with no journal are listed for the user to delete, never silently deleted.

**Safe finalization (STAGED mode):** the final file is created only from a fully verified staging file; the journal state is `COPYING`. If MOVORA dies mid-copy, recovery deletes the incomplete final file and copies again from the intact staging file, then commits as in step 6.

**Folder permission or volume loss:** if the folder permission is revoked or an SD card/USB volume disappears, the transfer pauses as INTERRUPTED, explains why, and resumes once the user re-picks or reconnects the folder (the probe re-runs).

### 8.6 Foreground service, long-running transfers and recovery

**Service type re-evaluation.** Three options were checked against the current official documentation:

| | `dataSync` foreground service | **`connectedDevice` foreground service** | User-initiated data transfer (UIDT) job |
|---|---|---|---|
| What the docs describe | Data transfer such as backup, import/export, fetch, and transfer between a device and the cloud | Interaction with external devices that need a Bluetooth, NFC, IR, USB **or network connection** | Long user-started transfers run by the job scheduler, typically downloads from a remote server |
| Time limit | On Android 15+, 6 hours per 24 hours in the background; after that the service must stop, and a new one cannot start until the user opens the app | The documented timeout currently covers only `dataSync` and media-processing services, so **none documented** | Not a fixed cap, but the system and the user can stop the job |
| Fit for MOVORA | Describes cloud-style transfers, not a live peer link | **Matches:** the service owns a direct link to another phone | Poor: see below |
| Start prerequisites | None | Declare `CHANGE_NETWORK_STATE` or `CHANGE_WIFI_STATE` (we declare both anyway) | Scheduled while the app is visible; Android 14+ only; no Jetpack library |

**Why UIDT is rejected for the MVP:** the job's network requirement is a request the scheduler must be able to satisfy, and the official example describes an internet-connected network. MOVORA's link is an app-requested local-only hotspot, and the sender must also keep the hotspot reservation and the listening socket alive. I found no documentation confirming a job can run on that kind of network, and it would need a second code path for API 29–33. It stays a possible later option, not a dependency.

**Decision:** one foreground service of type **`connectedDevice` only**. It is deliberately *not* combined with `dataSync`, because adding that type would bring its 6-hour limit back. A defensive timeout handler is still implemented (saves state, stops cleanly, posts "Paused — tap to resume"), so the design is correct even if the platform later extends limits to this type.
**Honest caveats:** the documentation does not name peer-to-peer file sharing as an example of `connectedDevice`, so this is a judgment from the type's description; it must be tested on real Android 14, 15 and 16 devices. If a store review or a device rejects it, the documented fallback is `dataSync` with the same timeout handler; resume is chunk-level, so nothing is lost.

**Service behavior:**
- Started from the visible screen after the user taps Send or Receive; the type and permissions are declared as in §8.2a.
- Notification permission on Android 13+ is requested with a rationale; if denied, the transfer still runs and the app says the status notification is hidden.
- **Session states:** PREPARING → WAITING → CONNECTED → TRANSFERRING → PAUSED / INTERRUPTED → VERIFYING → COMPLETE / FAILED / CANCELLED, persisted in Room.
- **Recovery:** the service is not sticky. On app start, non-terminal sessions become INTERRUPTED. The sender taps Resume → new hotspot and QR bound to the same session id; the receiver scans → manifest identity compared → `HAVE` exchange → continue. A new QR is always required because a hotspot reservation cannot outlive the process.
- A partial CPU wake lock and a best-effort Wi-Fi lock are held while transferring. Screen-off and battery-saver effects on speed are measured (§12), not assumed. MOVORA does not ask for a battery-optimization exemption.
- Notification shows throttled progress, measured speed, Pause and Cancel.

### 8.7 Receiver rebuild

The manifest arrives first, so the series, seasons and episode order appear in the library immediately as "incoming". Each episode becomes playable only after its whole-file hash verifies.

### 8.8 Speed claims policy

- The app shows only **measured** live MB/s (rolling window) and labels ETA as "estimated".
- No "up to X MB/s", no speed comparison to other apps, in the UI, store text or README, unless backed by a measurement that names the devices, Android versions, band, storage mode and parameters.
- Previous speed estimates given in chat are withdrawn; none are promised.

## 9. Library and player

**Library:** Movies and Shows tabs, poster grid, series detail with season tabs and ordered episodes, user collections, automatic organization plus manual edit/move, Continue Watching, Favorites, search.

**Player (Media3 ExoPlayer):** subtitle track selection (embedded and external `.srt/.vtt` from the chosen folder), audio track selection, speed 0.5×–2×, resume position, automatic next episode with a short countdown, gesture seek/volume/brightness, remembered track preferences.

## 10. Test strategy (TDD)

Tests precede implementation for all `:core` behavior: filename parser, manifest round-trip and validation (hostile names, oversize), chunk planner, SHA-256, frame codec, **TLS 1.3 handshake with pinning (accepts matching fingerprint, rejects wrong one, rejects TLS 1.2)**, **token handshake (single use, lockout after three failures)**, **hash-cache validation (size/mtime/fingerprint change invalidates; send-time mismatch detected)**, resume and journal logic (crash between write and record), transfer state machine, platform-error mapping tables, speed meter, QR payload, and now:

- **Storage-probe evaluator:** pure logic that takes the probe's observations (flags, name fidelity, random-access result, rename result, collision behavior, delete result) and returns DIRECT, STAGED or REJECTED. Tested with a table of provider behaviors, including a provider that renames to a different name, one whose rename returns nothing, and one that overwrites on collision.
- **Finalization state machine and recovery:** a simulated storage that "crashes" after each of the seven finalization steps; recovery must reach a committed file or a clean restart, never a playable partial file, never an overwritten user file.
- **Merged-manifest check script:** the permission list of §8.2a.

- **Run for real in the sandbox:** `:core` compiled and tested on a real JVM, if the toolchain download works; otherwise reported as not run.
- **Run in CI:** `:core:test`, merged-manifest check, lint, then `assembleDebug`.
- **Never testable without phones:** hotspot, join, camera, the real SAF probe against real providers, foreground-service behavior, player, real speeds.

## 11. UI/UX design (unchanged direction)

Cinematic, near-black `#0D0D12` surfaces, warm amber accent `#FFB547`, soft gradients over backdrops, large posters, rounded cards, subtle motion, optional light theme. Screens: Onboarding (pick folder) · Home · Library · Series detail · Collections · Player · Share sheet · Send (QR) · Receive (scanner) · Transfer · Settings (theme, folder, streams, Sharing diagnostics, Benchmark, About ADMOSS).

```
HOME                                 TRANSFER (numbers shown are placeholders)
┌──────────────────────────┐         ┌──────────────────────────┐
│ MOVORA            🔍  ⚙  │         │ Receiving Better Call Saul│
│ ▓▓▓ Continue Watching ▓▓▓│         │        ◜ NN% ◝           │
│ [S03E05 ▬▬▬▬▬▬░░ 62%]    │         │  — MB/s measured · band  │
│ Favorites                │         │  X / Y GB · est. time    │
│ [▭][▭][▭][▭] →           │         │ S02E04 ✓ verified        │
│ Recently added           │         │ S02E05 ▬▬░               │
│ [▭][▭][▭][▭] →           │         │ [Pause]        [Cancel]  │
│ Home Library Share  You  │         └──────────────────────────┘
└──────────────────────────┘
```

## 12. Performance benchmarking

A **Benchmark** screen (Settings → Diagnostics) runs on two real phones and separates the bottleneck:
1. Network only (memory to memory over TLS)
2. Sender disk read only
3. Receiver disk write only (DIRECT vs STAGED)
4. Full pipeline

It sweeps streams (1/2/4), chunk size (1/4/8 MiB) and TLS suite, and records device models, Android versions, band and link speed if exposed, storage mode, screen on/off, and results to a CSV/JSON the user can export. **Defaults in C6 are changed to whatever measures best.** A `docs/benchmarks/` template is included for you to fill with real results; the README quotes only filled-in measurements.

## 13. Delivery

Single ZIP: full repo, Gradle wrapper (Gradle 9.6.0), `README.md` (install, build via Actions, GitHub setup, how sharing works, security model, permissions, honest limitations), `.github/workflows/android.yml`:

- ubuntu runner, JDK 17 (Temurin), Gradle caching;
- explicit SDK step: accept licenses, install build-tools 36.0.0 and the `compileSdk 37.1` platform, whose exact package name is looked up from the SDK manager's list output rather than assumed; if it cannot be found, the job fails with a message pointing to the documented fallback (BOM `2026.04.01`, `compileSdk 36`);
- `:core:test`, merged-manifest check, lint, then `assembleDebug` on push to `main`;
- APK uploaded with `actions/upload-artifact`.

**Stages:** M0 skeleton + CI · M1 `:core` with tests (TLS, hash cache, probe evaluator, finalization) · M2 data + library + storage probe · M3 player · M4 sharing (hotspot, join, TLS transport, `connectedDevice` service, resume) · M5 UI polish + benchmark/diagnostics screens · M6 README + ZIP. A progress checklist is kept at each stage.

## 14. What is left to the builder

Exact Compose layouts and animation tuning, wording of error messages, dependency patch versions, notification copy, and minor UX details inside the screens above.

## 15. Remaining limitations (to repeat in the README and final report)

1. Nothing Android-specific has been compiled or run until the first CI build; hotspot, join, SAF probe, foreground service and player are untested until real-device testing.
2. Hotspot sharing depends on the phone: some devices, carriers or work policies block LocalOnlyHotspot, and some drop their own Wi-Fi while it runs. There is no router fallback in the MVP.
3. Speed is device-, band- and storage-dependent and TLS adds CPU cost. No speed is promised; defaults will be tuned from your benchmarks.
4. STAGED storage mode costs an extra copy pass; DIRECT mode needs a folder provider that supports random writes **and** rename. Some providers (cloud-backed folders, certain SD/USB setups) will fall back to STAGED or be rejected.
5. `connectedDevice` has no documented time limit today, but the documentation does not name file sharing as an example of it. It must be proven on real Android 14/15/16 phones; the fallback is `dataSync` with timeout handling, and OEM battery managers may still kill any foreground service.
6. A QR code is a bearer secret for its short lifetime; whoever can read it can pair.
7. Compose 1.13 requires `compileSdk 37.1`; if CI cannot install that platform, the documented fallback is BOM `2026.04.01` with `compileSdk 36`.
8. AGP 9 built-in Kotlin with KSP/Room must be confirmed in the first build (a property workaround has been reported by a third party).
9. The LocalOnlyHotspot permission list is verified against official guidance plus the platform reference; the CI manifest check and real-device testing are the final proof.
10. Posters and metadata are offline-only in v1.

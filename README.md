# MOVORA

**YOUR MEDIA. YOUR WORLD.** — Developer: **ADMOSS** · https://github.com/ADMOSSx

MOVORA is an Android app for your own movies and series: a cinematic library, a Media3 video player, and direct
phone-to-phone sharing that sends a whole series and delivers it to the other phone **already organized**: seasons, episodes, posters and
subtitles in the right place. Sharing uses a private Wi-Fi hotspot between the two phones. No internet, no router, no cloud.

> ## Status: written, not yet built or run on a phone
> This repository was produced without an Android SDK, so **the Android app has never been compiled or run**, by anyone.
> What *was* run for real: the 350+ unit tests of the pure-Kotlin `:core` module (parsing, manifest, chunking, hashing, TLS 1.3 pinning,
> resume, safe finalization, and the whole transfer engine over real TLS sockets), and the CI/manifest scripts.
> Everything that touches Android (screens, hotspot, camera, storage access, foreground service, player, database) is
> **untested**. Expect to fix compile errors in the first CI run and device-specific problems afterwards. See
> [Known limitations](#known-limitations) and the [first-run checklist](#first-run-checklist).

## Get the APK (GitHub Actions)

1. Create an empty repository, for example `https://github.com/ADMOSSx/MOVORA`.
2. From this folder (it is already a git repository on branch `main`):
   ```bash
   git remote add origin https://github.com/ADMOSSx/MOVORA.git
   git push -u origin main
   ```
3. Open the repository's **Actions** tab → **Android CI**. A push to `main` starts it; you can also press *Run workflow*.
4. When it finishes, open the run and download the artifact **movora-debug-apk**. Unzip it and install `app-debug.apk` on a phone
   (allow "install unknown apps" for your browser or file manager).

The workflow installs the Android platform and build tools itself, runs the core tests, checks the merged manifest's permissions,
runs lint, builds the debug APK and uploads it. **If it fails, the failing step names the problem**; the most likely first
failures are listed under [If the first build fails](#if-the-first-build-fails).

## Build it yourself (optional)

Requirements: JDK 17, and the Android SDK with build-tools 36.0.0 and the platform named in `app/build.gradle.kts` (API 37.1).
```bash
./gradlew :core:test           # the pure-Kotlin tests
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
```

## How sharing works

**Sender:** open a series, movie or collection → **Share** → choose *Entire series*, *One season* or *Selected episodes* → MOVORA
prepares the files (computes hashes; cached for next time), starts a private hotspot and shows a QR code.
**Receiver:** **Share → Receive** → scan the code → accept the system's one-tap prompt to join the other phone's temporary network.
The phones connect directly and the transfer starts. The receiver's library fills in with the same seasons and episode order,
posters and subtitles, and each episode becomes playable once its file has been verified.

Under the hood: the manifest (series → seasons → episodes, with every file's size and SHA-256) is sent first; files then travel as
4 MiB chunks (tunable) over several parallel TLS 1.3 connections; every chunk is checked against its hash before it is written
and recorded as complete only after it is flushed to storage; each finished file is checked again end to end and then
renamed into place. **Files are sent exactly as they are: no compression, no re-encoding, no quality loss.**

**Interrupted transfers resume.** Received progress is saved in your library folder. Scan a new QR code (the receiver) or share
the same selection again (the sender) and only the missing chunks are sent. Sender-side resume after the app was killed needs the
same selection shared again.

## Security model

- **TLS 1.3 only**, with an ephemeral per-session certificate. The QR code carries the SHA-256 of its public key and the receiver
  accepts *only* that key (certificate dates are deliberately ignored because phone clocks differ).
- A **one-time 128-bit token** from the QR code is sent inside the TLS channel; it works once, and three wrong tries lock the sender.
- The hotspot itself is WPA2/WPA3 protected. Nothing leaves the two phones: no accounts, no analytics, no servers.
- **The QR code is a bearer secret** while it is shown: whoever can read it can pair. It is shown only while waiting and is
  invalidated by the first successful connection.
- The receiver treats the sender as untrusted: file paths are validated (no `..`, no absolute or hidden paths), names are
  sanitized, sizes are checked against free space, and a chunk that fails its hash is never written.
- There is no unencrypted "fast mode". TLS costs some processor time; on slow phones this may reduce speed.

**If the camera cannot scan:** the Send screen can show the **full pairing text** (a long code, about 200 characters, shown in
groups of four) to type on the other phone. It is long because it has to carry the certificate pin and the one-time token; a short
code could not authenticate the sender.

## Your library folder

On first run you choose a folder. MOVORA reads your videos from it and saves received media in `MOVORA/` inside it, so **received
media survives uninstalling MOVORA**. Each series folder has a `.movora/series.json` file; choosing the same folder after a
reinstall rebuilds the library exactly (seasons, episode numbers, titles). Partial downloads and resume data live in
`MOVORA/.movora/`.

MOVORA tests the folder when you choose it:
- **Fast mode:** the folder supports writing in place and renaming, so received files are written straight into it.
- **Compatible mode:** otherwise files are received into app storage and copied in after verification (one extra copy per file).
- A folder that cannot create and delete files is rejected.

## Permissions

| Permission | Why |
|---|---|
| `NEARBY_WIFI_DEVICES` (Android 13+) / `ACCESS_FINE_LOCATION` (Android 12 and older) | Start the private hotspot. MOVORA derives no location from Wi-Fi. |
| `CHANGE_WIFI_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_NETWORK_STATE`, `ACCESS_NETWORK_STATE`, `INTERNET` | Start the hotspot, join the sender's network, open local sockets (no internet is used). |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` | Keep a transfer running with a notification. |
| `POST_NOTIFICATIONS` | Show that notification (optional; transfers run without it). |
| `CAMERA` | Scan the QR code. |
| `WAKE_LOCK` | Keep the processor awake during a transfer. |

No storage permissions are requested; the library folder is accessed through Android's folder picker. CI fails if the merged
manifest lacks one of these or gains a storage, coarse-location, background-location, battery-optimization or `dataSync` permission.

## Speed

**No speed is promised.** Transfer speed depends on both phones, the Wi-Fi band the hotspot gets, the storage, and the encryption work.
MOVORA shows only measured speed during a transfer (the time left is labelled as an estimate). **Settings → Benchmark** measures
storage write/read and TLS 1.3 speed on one phone, and logs every completed transfer's measured speed so you can compare
settings and export a CSV. Defaults (2 streams, 4 MiB chunks) are starting points; record results in
[`docs/benchmarks/TEMPLATE.md`](docs/benchmarks/TEMPLATE.md) and change defaults only from them.

## First-run checklist

Do these on real phones, in this order, and report what fails:
1. CI builds and the APK installs. (Fix compile errors if any; see below.)
2. Choose a library folder: does it say Fast or Compatible mode? Does the library show your videos?
3. Settings → Sharing diagnostics on both phones: copy the report.
4. Play a video: subtitles, audio tracks, speed, resume, next episode.
5. Share a small series phone to phone; check season/episode order, posters, subtitles, then play on the receiver.
6. Turn the receiver's Wi-Fi off mid-transfer, reconnect and scan again: it should resume, not restart.
7. Settings → Benchmark: storage and encryption tests; send the test file with different stream/chunk settings.
8. Uninstall and reinstall MOVORA, choose the same folder: the received series should reappear unchanged.

## If the first build fails

- **"No android-37 platform found"** (SDK step): use the documented fallback. In `gradle/libs.versions.toml` set
  `composeBom = "2026.04.01"`, and in `app`, `data`, `library`, `player` and `sharing` `build.gradle.kts` change the `compileSdk` block to
  `compileSdk { version = release(36) }`.
- **`kspDebugKotlin` fails** (Room with AGP 9 built-in Kotlin): add `android.disallowKotlinSourceSets=false` to `gradle.properties`
  (reported by a third-party project; not verified here).
- **"Could not resolve …"**: three versions in `gradle/libs.versions.toml` are marked `[unverified]` (coroutines, JUnit, ZXing).
- **Lint or compile errors in Compose/Media3/Material3 code:** the UI and platform code was written from API knowledge without a
  compiler; expect a handful of small mismatches.
- Per-module lint has `MissingPermission` and `NotificationPermission` switched off, because per-module lint cannot see the app manifest;
  permissions are checked by `scripts/check_manifest.py` instead.

## Known limitations

1. **Nothing Android-specific has been compiled or run** until the first CI build; hotspot, join, SAF probe, foreground service, camera and player are untested until real-device testing.
2. Hotspot sharing depends on the phone: some devices, carriers or work profiles block local-only hotspots, and some phones drop their own Wi-Fi while it runs. There is **no router fallback**.
3. Speed is device-, band- and storage-dependent and TLS adds processor cost. No speed is promised.
4. Compatible mode costs an extra copy per file; fast mode needs a folder provider that supports random writes **and** rename.
5. The foreground service uses type `connectedDevice`, which has no documented time limit today but is not documented for file sharing either; it must be proven on real Android 14/15/16 phones. OEM battery managers may still stop it.
6. A QR code is a bearer secret for the short time it is shown. The camera-less fallback is the long pairing text, not a short code.
7. Compose 1.13 needs `compileSdk 37.1`; the documented fallback is above.
8. AGP 9's built-in Kotlin with KSP/Room must be confirmed in the first build.
9. Posters and metadata are offline-only: posters come from images beside the videos or a frame from the video; titles and episode names come from file names or from a received series' sidecar. Movies carry no metadata beyond the file name.
10. Sender-side resume after the app was killed requires sharing the same selection again. The sender's progress after a resume counts only bytes sent that session.
11. A re-received file that already exists in the library gets a numbered name instead of being detected as a duplicate.
12. Free space of the chosen folder is best-effort; if the platform does not report it, MOVORA assumes there is enough.
13. The player has no picture-in-picture, casting or external audio tracks; some containers (AVI, WMV) may not play.
14. If a storage provider *renames files to a different name* and the app crashes exactly between the rename and recording it, that one file is left behind and reported, never deleted.

## Project layout

| Module | What it is | Tested here |
|---|---|---|
| `:core` | Pure Kotlin/JVM rules: name parsing, manifest and validation, chunking, hashing, TLS 1.3 pinning, token gate, resume journals, safe finalization, the transfer engine, share planning, benchmark and diagnostics logic | Yes (JVM, including real TLS sockets) |
| `:data` | Room database, DataStore settings, Storage Access Framework layer and folder probe | No |
| `:library` | Folder scanner, sidecars, library repository | No |
| `:player` | Media3 player controller | No |
| `:sharing` | Hotspot, network join, foreground service, transfer coordinator, diagnostics | No |
| `:app` | Compose UI and navigation | No |

Design and plan: [`docs/superpowers/specs/2026-11-29-movora-design.md`](docs/superpowers/specs/2026-11-29-movora-design.md),
[`docs/superpowers/plans/2026-11-29-movora-implementation.md`](docs/superpowers/plans/2026-11-29-movora-implementation.md).

## Versions

AGP 9.5.1, Gradle 9.6.0, JDK 17, Kotlin 2.4.10, KSP 2.3.10, Compose BOM 2026.11.01, Media3 1.10.0, Room 2.8.5, DataStore 1.2.1,
CameraX 1.7.0, BouncyCastle 1.86, `minSdk 29`, `targetSdk 36`, `compileSdk 37.1`. Marked `[verified]` or `[unverified]` in
`gradle/libs.versions.toml`.

## License

No license file has been added yet. Until ADMOSS chooses one, all rights are reserved.
"# MOVORA" 

# Build notes: what was verified, and where the build deviates from the approved plan

## What actually ran (in the authoring sandbox)

| Check | Result |
|---|---|
| `:core` unit tests on a real JVM (Kotlin 2.4.10 compiler, JDK 17), including 18 transfer-engine tests over real TLS 1.3 loopback sockets | 354 passed, 0 failed (also re-run from a fresh `git clone`) |
| Engine tests repeated 6 times in a row | no flaky failures |
| Mutation checks (a safeguard was deliberately broken to prove a test notices): TLS pin check, TLS-1.3-only rule, pre-rename hash check, recovery hash check, receiver chunk-hash check, sender on-the-fly hash check | each made the matching tests fail |
| Python checks: manifest permission rules (6 cases) and CI workflow structure (6 cases) | 12 passed |
| Syntax screen of all Android Kotlin with `kotlinc` | no syntax errors; type errors are expected because the Android SDK, Compose, Room and Media3 were not available |

## What did NOT run anywhere

Gradle, the Android compile, lint, the APK build, the BouncyCastle certificate generator and its test (Maven Central was unreachable),
any instrumented or on-device test, the hotspot, joining another phone, the camera/QR scan, the storage folder probe and
SAF storage layer, the foreground service, the Room database and DataStore, the Compose UI, the Media3 player, and every real
transfer speed. **The first GitHub Actions run is the first real build.**

## Deviations from the approved plan (all recorded as they were made)

- Added `StagedFinalizer` (crash-safe copy-in for compatible mode): the spec required it, the plan had no task for it.
- `Frame.Hello` carries the sender's chunk size; `TransferReceiver` has `onManifestDecoded` (session id is only known from the manifest) and exposes `chunkSizeBytes`.
- Manifest validation also rejects unsafe session/file ids, wrong-role references, duplicate episodes and paths, and hidden (dot) segments, because those become folder and journal names.
- Journals use two alternating slot files with a checksum (not write-then-rename), which survive a torn write on providers that cannot rename.
- `mergeWithSidecar` was replaced by `groupWithSidecars` / `fromSidecar` (a merge over an already-grouped series cannot recover files whose names do not parse).
- `ShareSelection.toFileIds` was replaced by `ShareSelection.select` + `ManifestPlanner` (scope applied before hashing; deterministic session id so re-sharing resumes).
- No per-chunk database table (`TransferChunkEntity`) and no instrumented DAO tests; no ViewModels (so no ViewModel tests).
- Added core helpers needed by the integration, each test-first: `TransferSettings`, `TransferMath`, `StorageVolumes`, `TrackLabels`, `PairingText`, `SidecarBuilder`, `BenchRunJson`, `DiagnosticsReport`.
- **Spec gap found:** the spec promised a manual "short code" fallback. A short code cannot carry the certificate pin, so the fallback is the full pairing text (about 200 characters). The spec document itself was not edited.
- The Benchmark screen does not auto-run a 72-configuration sweep (not orchestrable blind between two phones); it provides local tests, a real send-a-test-file flow, automatic logging of every completed transfer, CSV export and a checklist.
- Per-module lint has `MissingPermission` and `NotificationPermission` disabled; permissions are checked by `scripts/check_manifest.py` on the merged manifest instead.

## Known inefficiency to revisit after benchmarking

Each received file is hashed once end to end by the engine and once more by the finalization step before renaming (two read passes).
They overlap with the transfer of later files, but the last file pays both.

## Unverified library versions

Verified from official pages: AGP 9.5.1, Gradle 9.6.0, Compose BOM 2026.11.01, Media3 1.10.0, Room 2.8.5, DataStore 1.2.1, CameraX 1.7.0,
Lifecycle 2.11.1, Navigation 2.10.2, Activity 1.13.0, KSP 2.3.10, BouncyCastle 1.86. Not verified (from memory): coroutines 1.10.2,
JUnit 5.13.4, ZXing core 3.5.3.

<div align="center">

<img src="docs/assets/movora-banner.svg" alt="MOVORA — Your Media. Your World." width="100%"/>

<br/>

[![Android CI](https://github.com/ADMOSSx/MOVORA/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/ADMOSSx/MOVORA/actions/workflows/android.yml)
[![Platform](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)](https://www.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.10-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![License](https://img.shields.io/badge/license-not%20selected-lightgrey)](#license)

### YOUR MEDIA. YOUR WORLD.

**Your movies. Your shows. Your library. One place.**

A personal Android media library built around a simple idea: your collection should stay yours — organized, portable, and ready to enjoy.

[Get the APK](#get-movora) · [How it works](#how-it-works) · [Report a bug](https://github.com/ADMOSSx/MOVORA/issues)

</div>

---

## ✦ What is MOVORA?

MOVORA brings your personal movie and TV collection into one library, with a built-in player and direct phone-to-phone sharing.

It is designed to preserve the way your media is organized. Share a whole show, a season, or selected episodes — and keep the folder structure, episode order, subtitles, and available artwork together.

## ✦ Made for your collection

| | Feature | What it does |
|---|---|---|
| <img src="https://img.shields.io/badge/01-111827?style=flat-square" alt="01"/> | **Personal library** | Browse your own movies and shows from a folder you choose. |
| <img src="https://img.shields.io/badge/02-111827?style=flat-square" alt="02"/> | **Organized shows** | Keep series, seasons, episodes, and supporting files together. |
| <img src="https://img.shields.io/badge/03-111827?style=flat-square" alt="03"/> | **Built-in player** | Play your media with Android Media3. |
| <img src="https://img.shields.io/badge/04-111827?style=flat-square" alt="04"/> | **Direct sharing** | Transfer media between nearby Android phones without cloud storage or a router. |
| <img src="https://img.shields.io/badge/05-111827?style=flat-square" alt="05"/> | **Offline-first covers** | Extract an embedded video cover, or choose an image and save it with your library. |

## ✦ Your posters. No API keys. No subscriptions.

MOVORA does not require a TMDB account, poster API key, paid API, or a MOVORA server to add artwork.

1. **Try the video first.** MOVORA checks whether the imported video already contains embedded artwork.
2. **Search if needed.** If no cover is found, open an image search for the movie or show title.
3. **Choose your image.** Download the image you want, then select it from your device.
4. **Keep it offline.** MOVORA saves the cover in your library folder, so it remains available without an internet connection.

You stay in control of which image gets saved. Web image search requires an internet connection; embedded and manually saved covers do not.

## ✦ How sharing works

MOVORA is designed for direct phone-to-phone transfers. No cloud upload, account, or home router is part of the sharing flow.

```mermaid
flowchart LR
    A["📱 Sender"] --> B["Choose movie / show"]
    B --> C["Create secure pairing"]
    C --> D["Scan QR or enter code"]
    D --> E["📲 Receiver joins"]
    E --> F["Verified direct transfer"]
    F --> G["Organized library"]
```

**Sender**
- Choose an entire show, one season, selected episodes, a movie, or a collection.
- MOVORA prepares the transfer and displays a pairing QR code.

**Receiver**
- Open Receive and scan the QR code (or enter the pairing text).
- Accept the Android network-join prompt.
- Receive the files into the chosen library folder.

### Built to protect your files

- TLS 1.3 encrypted connections with a per-session certificate fingerprint.
- One-time pairing token carried inside the encrypted connection.
- SHA-256 verification for chunks and completed files.
- Interrupted transfers can resume by pairing again.
- Files are transferred as-is — no re-encoding and no quality reduction.

## ✦ Get MOVORA

You can download a debug APK from the project's GitHub Actions:

1. Open [**Android CI**](https://github.com/ADMOSSx/MOVORA/actions/workflows/android.yml).
2. Select the latest successful run on the branch you want.
3. Scroll to **Artifacts** and download `movora-debug-apk`.
4. Extract the ZIP and install `app-debug.apk` on your Android phone. You may need to allow your browser or file manager to install apps.

> Debug builds are for testing. Only install APKs from a repository and workflow you trust.

## ✦ Build from source

**Requirements**
- JDK 17
- Android SDK and the platform/build-tools versions configured by the project

```bash
# Run the pure Kotlin unit tests
./gradlew :core:test

# Build the debug APK
./gradlew assembleDebug
```

The APK is generated at:

```
app/build/outputs/apk/debug/app-debug.apk
```

## ✦ Under the hood

| Module | Responsibility |
|---|---|
| `:app` | Compose UI and navigation |
| `:core` | Parsing, transfer protocol, hashing, TLS pinning, resume logic, and validation |
| `:data` | Room database, DataStore, and Android storage access |
| `:library` | Library scanning, organization, and sidecar metadata |
| `:player` | Media3 playback |
| `:sharing` | Hotspot, network joining, foreground transfer service, and coordination |

**Stack:** Kotlin · Jetpack Compose · Material 3 · Media3 · Room · DataStore · CameraX · Gradle

## ✦ Project status

MOVORA is under active development. The Android CI workflow builds the debug APK and runs the automated checks, but real-device testing is still important — especially for hotspot compatibility, long transfers, storage providers, and playback across different phones.

If something breaks, please [open an issue](https://github.com/ADMOSSx/MOVORA/issues) and include:
- Your Android version and phone model.
- The steps that caused the problem.
- The relevant error or CI log (remove personal information first).

## ✦ Roadmap

- [x] Personal media library foundation
- [x] Organized show import
- [x] Offline poster selection workflow
- [x] Android CI debug APK workflow
- [ ] Broader real-device sharing tests
- [ ] More playback and library polish

## ✦ About

**MOVORA**  
*YOUR MEDIA. YOUR WORLD.*

Made with care by **ADMOSS**.

- GitHub: [@ADMOSSx](https://github.com/ADMOSSx)
- Repository: [ADMOSSx/MOVORA](https://github.com/ADMOSSx/MOVORA)

## License

No license has been selected yet. Until a license is added, all rights are reserved.

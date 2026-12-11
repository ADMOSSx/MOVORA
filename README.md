<div align="center">

<img src="docs/assets/movora-banner.svg" alt="MOVORA — Your Media. Your World." width="100%"/>

<br/>

[![Android CI](https://github.com/ADMOSSx/MOVORA/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/ADMOSSx/MOVORA/actions/workflows/android.yml)
[![Android](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)](https://www.android.com/)
[![Kotlin](https://img.shields.io/badge/Built%20with-Kotlin-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)

### YOUR MEDIA. YOUR WORLD.

**Your movies. Your shows. Your library. One place.**

A personal Android media library built around a simple idea: your collection should stay yours — organized, portable, and ready to enjoy.

[Get MOVORA](#get-movora) · [Explore features](#-made-for-your-collection) · [How sharing works](#-how-sharing-works) · [Report a bug](https://github.com/ADMOSSx/MOVORA/issues)

</div>

---

## ✦ The MOVORA experience

MOVORA brings your personal movie and TV collection into one library, with a built-in player and direct phone-to-phone sharing.

It is designed to preserve the way your media is organized. Share a whole show, a season, or selected episodes — and keep the folder structure, episode order, subtitles, and available artwork together.

## ✦ Made for your collection

| | Feature | What it brings |
|:--:|---|---|
| 🎬 | **Personal library** | Browse your own movies and shows from a folder you choose. |
| 📂 | **Organized shows** | Keep series, seasons, episodes, and supporting files together. |
| ▶️ | **Built-in player** | Play your media with Android Media3. |
| ⚡ | **Direct sharing** | Transfer media between nearby Android phones without cloud storage or a router. |
| 🖼️ | **Offline-first covers** | Extract embedded artwork or choose an image and save it with your library. |

## ✦ Your posters. No API keys. No subscriptions.

MOVORA does not require a TMDB account, poster API key, paid API, or a MOVORA server to add artwork.

<div align="center">

| 01 · EXTRACT | 02 · SEARCH | 03 · SAVE |
|:---:|:---:|:---:|
| <img src="https://img.shields.io/badge/Embedded%20cover-Check-7F52FF?style=for-the-badge" alt="Check embedded cover"/> | <img src="https://img.shields.io/badge/Web%20images-Optional-168B9A?style=for-the-badge" alt="Optional web search"/> | <img src="https://img.shields.io/badge/Your%20library-Offline-238636?style=for-the-badge" alt="Saved offline"/> |
| MOVORA checks the video for artwork. | If none is found, search by title. | Pick an image and keep it locally. |

</div>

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

**On the sender**
- Choose an entire show, one season, selected episodes, a movie, or a collection.
- MOVORA prepares the transfer and displays a pairing QR code.

**On the receiver**
- Open Receive and scan the QR code (or enter the pairing text).
- Accept the Android network-join prompt.
- Receive the files into the chosen library folder.

### Security is part of the design

- **TLS 1.3** encrypted connections with a per-session certificate fingerprint.
- **One-time pairing token** carried inside the encrypted connection.
- **SHA-256 verification** for chunks and completed files.
- **Resume support** for interrupted transfers by pairing again.
- **Original quality:** files are transferred as-is, with no re-encoding.

## ✦ Get MOVORA

Download a debug APK from GitHub Actions:

1. Open [**Android CI**](https://github.com/ADMOSSx/MOVORA/actions/workflows/android.yml).
2. Select the latest successful run.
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

Your APK will be generated here:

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

<div align="center">

**Kotlin** · **Jetpack Compose** · **Material 3** · **Media3** · **Room** · **DataStore** · **CameraX**

</div>

## ✦ Project status

MOVORA is under active development. The Android CI workflow builds the debug APK and runs automated checks. Real-device testing is still important — especially for hotspot compatibility, long transfers, storage providers, and playback across different phones.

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

<div align="center">

**MOVORA**  
*YOUR MEDIA. YOUR WORLD.*

Created by **ADMOSS**

[GitHub Profile](https://github.com/ADMOSSx) · [Source Code](https://github.com/ADMOSSx/MOVORA) · [Issues](https://github.com/ADMOSSx/MOVORA/issues)

</div>

## License

No license has been selected yet. Until a license is added, all rights are reserved.

# Kuro Library 2.0

<p align="center">
  <strong>A digital library and multimedia hub for Android.</strong>
  <br>
  Read, organize, translate, stream and download books, manga, music and videos in one place.
</p>

<p align="center">
  <a href="https://github.com/sebasdiamont/Kuro-2.0/releases/latest">
    <img src="https://img.shields.io/github/v/release/sebasdiamont/Kuro-2.0?style=flat-square&color=8b5cf6" alt="Latest Release">
  </a>
  <a href="https://github.com/sebasdiamont/Kuro-2.0">
    <img src="https://img.shields.io/github/stars/sebasdiamont/Kuro-2.0?style=flat-square" alt="Stars">
  </a>
  <a href="https://github.com/sebasdiamont/Kuro-2.0">
    <img src="https://img.shields.io/github/last-commit/sebasdiamont/Kuro-2.0?style=flat-square" alt="Last Commit">
  </a>
  <img src="https://img.shields.io/badge/Platform-Android_8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
</p>

---

## Download

<p align="center">
  <a href="https://github.com/sebasdiamont/Kuro-2.0/releases/latest">
    <img src="https://img.shields.io/badge/Download-APK-8b5cf6?style=for-the-badge&logo=android&logoColor=white" alt="Download APK">
  </a>
  <a href="https://github.com/sebasdiamont/Kuro-2.0/releases">
    <img src="https://img.shields.io/badge/All-Releases-24292f?style=for-the-badge&logo=github" alt="All Releases">
  </a>
</p>

Download the latest APK from the [Releases](https://github.com/sebasdiamont/Kuro-2.0/releases/latest) page.

> [!IMPORTANT]
> **Update notice:** If you are switching between different signing keys or build types, you may need to uninstall the previous version of Kuro Library before installing a new APK. Uninstalling the app deletes locally stored books, settings, and vault data—back up important files beforehand.

---

## Features

### Library & Organization
- **Personal Library, Series & Collections:** Manage books, web novels, manga, and local documents with reading progress, bookmarks, history, and custom series/collections.
- **Encrypted Private Vault:** Dedicated hidden vault for sensitive items protected with local encryption.
- **Backup & Offline Storage:** Export and restore local backups, plus full offline access to downloaded and imported media.

### Universal Reader & Translation
- **Multi-Format Support:** Read `EPUB`, `PDF`, `CBZ`, `CBR`, `CB7`, `ZIP`, `RAR`, `7Z`, `DOCX`, `DOC`, `ODT`, `RTF`, `FB2`, `HTML`, `TXT`, `Markdown`, and image folders.
- **Customizable Reader:** Dark interface, adjustable typography, reading directions (vertical/webtoon, LTR, RTL), and **Audiobook TTS** narration with background playback.
- **Manga Overlay Translator:** On-device OCR (Latin, Japanese, Korean, and Chinese via ML Kit) with blended, blurred, and solid-box translated text overlays aligned over original speech bubbles.
- **Book & Chapter Translator:** Translate novel chapters and documents using configurable translation providers.

### Web Browser & Background Downloader
- **Integrated Web Browser:** Multi-tab browsing with ad filtering, bookmarks, browsing history, and direct media/chapter detection.
- **Web Novel & Multi-Chapter Manga Creator:** Capture chapters from the web into clean `EPUB`, `DOCX`, or `CBZ` files, with per-image checkpointing and foreground-service protection to resume massive downloads without starting from zero.
- **Video & Media Extractor:** Background video downloads with foreground notifications and DASH audio/video muxing.

### Music, Video & Local AI
- **Kuro Music:** Stream and download audio tracks, view synced lyrics, and listen offline with background playback controls (`Media3` + `NewPipeExtractor`).
- **Video Player & Editor:** Built-in video player with subtitle (`SRT`) support, waveform preview, trimming/GL effects, and animated GIF export.
- **On-Device AI Image Generator:** Local diffusion image generation (`ONNX Runtime`) with hardware profiling and downloadable model management.

---

## Screenshots

<!-- Add screenshots here -->

---

## Tech Stack

| Component | Technology |
| --- | --- |
| **Language** | Kotlin |
| **UI & Design** | Jetpack Compose & Material 3 |
| **Platform** | Android (`minSdk 26` · `targetSdk 36` · `arm64-v8a`) |
| **Storage & Persistence** | Room Database, DataStore Preferences, DocumentFile |
| **Media & Extraction** | Media3 (ExoPlayer / Transformer / Session), NewPipeExtractor, `youtubedl-android` |
| **AI & Translation** | ML Kit (OCR, Language ID, On-Device Translation), ONNX Runtime |
| **Archives & Networking** | OkHttp, Commons Compress, XZ, Junrar |
| **CI / CD** | GitHub Actions |

---

## Build

APK builds are automated using GitHub Actions.

[![Build APK](https://github.com/sebasdiamont/Kuro-2.0/actions/workflows/build-apk.yml/badge.svg)](https://github.com/sebasdiamont/Kuro-2.0/actions/workflows/build-apk.yml)

To download an automated build:

1. Open [Actions](https://github.com/sebasdiamont/Kuro-2.0/actions/workflows/build-apk.yml).
2. Select a successful workflow run.
3. Download the `Kuro-Library-Debug-APK` (or `Kuro-Library-Release-APK`) artifact.

---

## Installation

1. Download the APK from the [Releases](https://github.com/sebasdiamont/Kuro-2.0/releases) page (or from GitHub Actions artifacts).
2. If updating across incompatible signatures, back up your important files and uninstall the previous version.
3. Open the downloaded `.apk` file on your Android device.
4. Allow installation from the selected source if Android requests permission.
5. Complete the installation.

---

## Repository

- **Source code:** [GitHub Repository](https://github.com/sebasdiamont/Kuro-2.0)
- **Releases:** [Download](https://github.com/sebasdiamont/Kuro-2.0/releases)
- **Issues:** [Report a bug](https://github.com/sebasdiamont/Kuro-2.0/issues)
- **Builds:** [GitHub Actions](https://github.com/sebasdiamont/Kuro-2.0/actions)

---

## Disclaimer

Kuro Library is an independent project and is not affiliated with or endorsed by Wattpad, Webnovel, Google, or any other third-party platform.

Users are responsible for complying with applicable copyright laws and the terms of service of external platforms.

---

<p align="center">
  <sub>Kuro Library 2.0 · Independent Android Project</sub>
</p>

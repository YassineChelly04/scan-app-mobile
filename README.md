<div align="center">

<img src="docs/assets/logo.svg" width="120" alt="Scanni logo"/>

# Scanni

**Paper to searchable PDF in three taps. No account, no cloud.**

[![Android CI](https://github.com/YassineChelly04/scan-app-mobile/actions/workflows/android-ci.yml/badge.svg)](https://github.com/YassineChelly04/scan-app-mobile/actions/workflows/android-ci.yml)
[![Latest release](https://img.shields.io/github/v/release/YassineChelly04/scan-app-mobile?label=download&color=0B4A3D)](https://github.com/YassineChelly04/scan-app-mobile/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/100%25-Kotlin%20%2B%20Compose-7F52FF?logo=kotlin&logoColor=white)

</div>

Point your camera at a page: Scanni finds the edges live, captures automatically
when you hold steady, perspective-corrects the page, cleans it up with smart
filters, reads the text on-device, and exports **searchable PDFs**. Everything
stays on your phone — no accounts, no cloud.

## Download

Grab the latest APK from the
[**Releases page**](https://github.com/YassineChelly04/scan-app-mobile/releases/latest)
and install it on your phone (Android 8.0+). Releases ship **per-architecture**
APKs — pick `…-arm64-v8a.apk` for almost any phone from 2017 on (~60 MB), or
the `…-universal.apk` fallback if unsure. OCR models, fonts and vision
libraries are bundled, so everything works fully offline.

## Features

**Capture**
- Finds the page live, also with a finger on it, a folded corner or a shadow
- Takes the photo by itself when the page is still, sharp and fully in view, and
  waits for the next page instead of taking the same one twice
- Page, Whiteboard, Card and Photo modes; volume keys work as a shutter
- Import from the gallery without any storage permission

**Get the page right**
- Straightens the page to its real proportions, even when shot at an angle
- Crop by hand with a magnifier, snapping, Find edges and Undo
- Filters shown on your own page: Original, Clean, Grayscale, B&W, Whiteboard, Photo
- Rotate, retake, reorder and delete, before saving. Edit again later: the original
  photo is always kept

**Read and find**
- Text recognition on the phone: Latin scripts (ML Kit) and Arabic (Tesseract)
- Search every word of every scan

**Organise and send**
- Coloured folders, selection, delete with Undo
- Searchable PDF, also for several documents at once; or images, or plain text
- English and Arabic, right to left throughout; light and dark

## Build & run

```bash
./gradlew :app:assembleDebug      # build the APK
./gradlew :app:testDebugUnitTest  # run the unit tests
```

Requirements: JDK 17+, Android SDK 35. Min SDK 26 (Android 8.0).
Dependencies resolve from Google Maven, Maven Central, and JitPack
(Tesseract4Android only).

Release builds (`:app:assembleRelease`) are signed with the keystore committed
at `signing/release.keystore` so CI releases and local builds install over each
other. Because that key is public, an APK signature proves nothing about
origin — only download Scanni from this repository's Releases page.

## Project layout

```
app/src/main/java/com/scanni/app/
├── core/        Pure logic: quad geometry, stabilizer, crop math, FTS query,
│                PDF layout — fully unit-tested, zero Android dependencies
├── domain/      Models, repository contracts, use cases, scan session
├── data/        Room DB (FTS4 index), DataStore settings, file store
├── vision/      Page detection (network + edge refiner), frame analyser, filters
├── ocr/         ML Kit (Latin) + Tesseract (Arabic) engines, WorkManager job
├── export/      Searchable PDF writer (PdfBox), share/clipboard actions
├── di/          Hand-wired AppGraph (no DI framework)
└── ui/          Compose screens: library, scanner, review, document,
                 edit page, settings + shared components & theme
```

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the full design — data
flow, the detection pipeline, the searchable-PDF technique, and the reasoning
behind each major decision.

The repo also ships five UI/UX engineering skills under `.claude/skills/`
(design language, motion, stateful screens, touch ergonomics, camera UX) that
govern all front-end work.

## Privacy

Scanni has exactly one permission: the camera. Scans, recognized text and the
search index never leave the device.

## Credits

- Page corner network: [DocCornerNet](docs/research/scanner-engineering.md) (MIT).
  Its training data includes sets published for research use.
- Fonts: Kufam and Readex Pro (SIL Open Font License), Noto Sans Arabic.
- Full licence texts are in the app under Settings, Open-source licences.

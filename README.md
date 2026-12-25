<div align="center">

<img src="docs/assets/banner.png" alt="Scanni: the library, the scanner finding the edges of a page of notes, and a finished document"/>

### Point, hold still, share the PDF.

[![Latest release](https://img.shields.io/github/v/release/YassineChelly04/scan-app-mobile?label=download&color=B8005F&style=flat-square)](https://github.com/YassineChelly04/scan-app-mobile/releases/latest)
[![Android CI](https://img.shields.io/github/actions/workflow/status/YassineChelly04/scan-app-mobile/android-ci.yml?branch=main&label=build&color=0B4A3D&style=flat-square)](https://github.com/YassineChelly04/scan-app-mobile/actions/workflows/android-ci.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-0B4A3D?style=flat-square)
![Kotlin and Compose](https://img.shields.io/badge/Kotlin-Compose-0B4A3D?style=flat-square)

[**Download the app**](https://github.com/YassineChelly04/scan-app-mobile/releases/latest) · [What is new in 2.0](docs/releases/v2.0.0.md) · [How it works](docs/ARCHITECTURE.md)

</div>

Scanni finds the page, takes the photo when you hold still, straightens and cleans
it, reads the text and gives you a searchable PDF. No account, no cloud, no ads.

<table>
<tr>
<td width="25%"><img src="docs/assets/screens/crop.png" alt="Crop screen with corner and edge handles on a photographed page"/></td>
<td width="25%"><img src="docs/assets/screens/text.png" alt="Recognised text of a page, dark theme"/></td>
<td width="25%"><img src="docs/assets/screens/library-dark.png" alt="Library with coloured folders, dark theme"/></td>
<td width="25%"><img src="docs/assets/screens/library-arabic.png" alt="Library in Arabic, right to left"/></td>
</tr>
<tr>
<td align="center"><b>Exact crops</b><br>Edges found for you, easy to adjust</td>
<td align="center"><b>Text you can copy</b><br>Read on the phone itself</td>
<td align="center"><b>Folders by colour</b><br>Light and dark</td>
<td align="center"><b>English and Arabic</b><br>Right to left throughout</td>
</tr>
</table>

<sub>Every document and person shown is invented.</sub>

## Install

1. Open the [latest release](https://github.com/YassineChelly04/scan-app-mobile/releases/latest) on your phone.
2. Download the file ending in `arm64-v8a.apk`. It fits almost every phone since 2017.
   Not sure? Take `universal.apk`.
3. Open it and tap Install. It updates Scanni 1.x and keeps your documents.

Everything is included, so scanning and reading text work without a connection.

## What it does

| | |
|---|---|
| **Capture** | Live edges, also with a finger on the page or a shadow across it. Takes the photo by itself and waits for the next page. Modes for pages, whiteboards, cards and photos. Volume keys work as a shutter. |
| **Correct** | Real paper proportions, even at an angle. Magnifier, snapping corners and undo while cropping. Five clean-up filters shown on your own page. The original photo is always kept. |
| **Read** | Text recognition in Latin scripts and Arabic. Search every word of every scan. |
| **Organise** | Coloured folders, several documents at once, and undo after deleting. |
| **Send** | Searchable PDF, images or plain text. |

### Page detection, measured

On 420 generated scenes with fingers, shadows, clutter, folded corners and low light:

| | 1.x | 2.0 |
|---|---:|---:|
| Good crops | 28% | **73%** |
| Good crops, nothing in the way | 53% | **96%** |
| Confident but wrong | 20% | **1%** |

It is weakest when part of the page is outside the picture or a corner is folded.
The test runs with the unit tests; see `DetectorBenchmarkTest`.

## Build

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

The camera is the only permission Scanni asks you for. Your scans, their text and the
search index stay on the phone and are left out of cloud backups. Google's ML Kit
library, which reads Latin text on the device, may send Google anonymous usage
statistics; it does not send your pages.

## Credits

- Page corner network: [DocCornerNet](docs/research/scanner-engineering.md) (MIT).
  Its training data includes sets published for research use.
- Fonts: Kufam and Readex Pro (SIL Open Font License), Noto Sans Arabic.
- Full licence texts are in the app under Settings, Open-source licences.

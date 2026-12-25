# Scanni Architecture

Scanni is a single-module Compose app with strict internal layering. The rule
that organizes everything: **logic that can be pure, is pure** — the geometry,
text and layout math live in `core/` with zero Android imports and full unit
coverage, while Android-coupled code (camera, OpenCV, Room, WorkManager) stays
behind small interfaces.

```
┌─────────────────────────── ui/ ───────────────────────────┐
│  Compose screens + ViewModels (StateFlow in, events out)  │
└──────────────┬────────────────────────────┬───────────────┘
               │ domain/usecase             │ observes
┌──────────────▼──────────────┐  ┌──────────▼──────────────┐
│ domain/  models, contracts, │  │ data/  Room + FTS4,     │
│ ScanSession, use cases      │  │ DataStore, PageFileStore│
└──────┬───────────┬──────────┘  └─────────────────────────┘
       │           │
┌──────▼─────┐ ┌───▼──────────────┐   ┌────────────────────┐
│ vision/    │ │ ocr/  ML Kit +   │   │ export/  PdfBox    │
│ OpenCV     │ │ Tesseract + Work │   │ searchable PDFs    │
└────────────┘ └──────────────────┘   └────────────────────┘
        all pure math delegated to core/ (unit-tested)
```

## The scan pipeline

1. **Live detection**: `CameraFrameAnalyzer` receives 960x720 RGBA frames, turns
   them upright and calls `DocumentDetector.detectLive`:
   - `DocCornerNet` (1.8 MB ONNX network, run by OpenCV DNN) locates the page. It
     knows what a page looks like, so fingers, folds and larger rectangles behind
     the page do not confuse it.
   - `QuadRefiner` (pure Kotlin) fits a straight line to the visible paper edge on
     each side and rebuilds the corners from where the lines meet.
   - `ContourDetector` (classic edges and contours) is used when the network finds
     nothing or cannot be loaded.
   - The result has a confidence. Below `Detection.SURE` nothing is automatic.
2. **Stabilising**: `QuadStabilizer` (pure) smooths the outline with a One Euro
   filter, survives short dropouts, measures stillness in real time instead of
   frames, and refuses to take the same page twice.
3. **Capture**: `ScannerViewModel` fires when the page is locked, sharp, bright
   enough and fully in view. The shutter is free again once the file is saved.
   `PageIntake` then finds the exact outline on the full photo in the background.
4. **Review**: `PageRenders` makes screen-size previews and filter samples through
   `OpenCvPageEnhancer`. It decodes only the resolution the crop needs, restores
   the true paper proportions (`PageAspect`, from the camera perspective and the
   lens data in the photo) and keeps the last flattened pages in memory, so changing
   a filter does not reopen the photo.
5. **Crop by hand**: `CropGeometry` (pure) guards against crossed or mirrored
   shapes. Corners move relative to the finger; edges move only across themselves.
6. **Save**: `SaveScanUseCase` renders the final pages, copies the originals, writes
   the rows and queues OCR. If anything fails the session is untouched and the user
   can try again.

### Measuring detection

`DetectorBenchmarkTest` runs the detector on 420 generated scenes (five kinds of
document, four surfaces, seven kinds of trouble) and 24 without a page. It writes
`app/build/reports/detector/benchmark.txt` and fails if accuracy drops. Generated
scenes are for comparing versions; they do not replace trying real paper.

| | 1.x contours | 2.0 live |
|---|---|---|
| Crop usable as is | 28% | 73% |
| ... with nothing in the way | 53% | 96% |
| Sure, but clearly wrong | 20% | 1% |
| Found a page where there was none | 0% | 0% |

## Filters (`OpenCvPageEnhancer`)

Clean, Grayscale, B&W and Whiteboard first flatten the lighting by dividing by an
estimate of the paper itself, so shadows go and ink keeps its colour. B&W uses
Sauvola thresholding. If OpenCV cannot be loaded the app falls back to simple colour
filters without straightening.

## OCR

`OcrWorker` (WorkManager, unique per document, newest request wins) runs
`RunOcrUseCase`: pick engine by settings, or by the script chosen in "Read text again" — **ML Kit Text Recognition v2**
(Latin) or **Tesseract 5** via Tesseract4Android (Arabic; `ara.traineddata`
ships in assets and is copied to app storage on first use). Both produce
`OcrResult(text, words[])` where each word carries a normalized bounding box.
Text is stored on the page row *and* mirrored into an FTS4 table
(`page_fts`, doc/page ids `notIndexed`) for instant full-text search with
`snippet()` highlights. WorkManager is manually initialized so the worker gets
its dependencies from `AppGraph` (no reflection construction).

## Searchable PDFs

`SearchablePdfWriter` (PdfBox-Android) embeds each processed JPEG without
recompression (`JPEGFactory`), sizes pages full-bleed to the image aspect within
A4 bounds, then draws every OCR word with `RenderingMode.NEITHER` (invisible)
at its box — font size from box height, horizontal text-matrix scale matching
box width (`core/export/PdfLayout`, unit-tested). Words Helvetica can't encode
fall back to an embedded Noto Sans Arabic subset, so Arabic PDFs are searchable
too.

## Data

- **Room**: `folders ← documents ← pages` with cascading deletes + `page_fts`
  (FTS4). Page rows store the quad (compact string encoding), rotation, filter,
  OCR status/text/words-JSON and a `revision` counter for cache busting.
- **Files**: `PageFileStore` owns `files/documents/<doc>/<page>_{original,
  processed,thumb}.jpg`, the scan-session cache, render-preview cache, and
  24h-pruned export cache. Database rows and files are deleted together.
- **Settings**: DataStore preferences (theme, wallpaper colours, auto-capture, start
  with the camera, OCR script).
- **Deleting**: `PendingDeletes` hides documents at once and removes them six seconds
  later, so Undo needs no copy and a crash loses nothing.
- **Migrations** are mandatory and tested (`MigrationTest`).

## Why no DI framework / multi-module split

`AppGraph` is ~80 lines of lazy singletons; ViewModels get constructor-injected
via a tiny `graphViewModel` helper. At this size, Hilt would add build
complexity and annotation processing for zero practical gain — the graph is
readable in one screen and trivially fake-able in tests. Same logic for staying
single-module: package boundaries are enforced by review, and the pure `core/`
layer is the part that benefits from isolation, which it gets by having no
Android imports (verified by compiling it standalone in CI-less environments).

## Testing

Everything in `core/` is tested on the JVM without Android. Room, saving, undo and
the 1.x database upgrade run under Robolectric. The detector runs on desktop OpenCV.

## UI/UX skills

Front-end work follows five repo skills in `.claude/skills/`:
`scanni-design-language` (colour, type, shape), `scanni-motion`
(durations and haptics), `scanni-stateful-screens` (empty/loading/
progress/error/success for every surface), `scanni-touch-ergonomics`
(48dp targets, reach zones, RTL, insets), `scanni-camera-ux` (overlay
legibility, guidance copy, auto-capture etiquette).

The full design, mockups and the research behind the detector are in
[design/DESIGN.md](design/DESIGN.md) and
[research/scanner-engineering.md](research/scanner-engineering.md).

# Scanner engineering: detection, capture, crop, enhancement, performance

Researched 25 December 2026 against the code as it stood that day. Three labels are used:

- **Source**: stated by the linked page.
- **Measured**: run by me on a desktop PC (Windows, Python, OpenCV **4.10.0**, the app's version). Not measured on a phone.
- **Inference**: my engineering judgement. Unlabelled parameters in the change list are inferences and need tuning on a device.

## 1. Decisions

| Question | Decision |
|---|---|
| Detection | Hybrid: small corner network finds the page, classic CV refines the edges to sub-pixel, current contour detector stays as fallback |
| Model | **DocCornerNet LEAN**, 1.82 MB ONNX, MIT, 224x224, runs in the OpenCV DNN module already bundled. **Training-data caveat in 3.3: decide on it before shipping** |
| New runtime (LiteRT/ONNX Runtime) | No. ONNX Runtime would add about 7 MB per ABI |
| ML Kit Document Scanner | Skip as the main path. Not worth an option in this release |
| Tracking | One Euro filter per corner, outlier gate, velocity-based steadiness, 600 ms lock, page-change gate |
| Capture | `MINIMIZE_LATENCY`, JPEG 95, analysis pinned near 960x720; no ViewPort |
| Aspect ratio | Zhang & He, with fallback for near-parallel sides |
| Order | Do P0 items 1 to 7 first; they fix wrong results, not just speed |

## 2. Review of the current code

### Your list

| Your point | Verdict |
|---|---|
| Fixed Canny, exactly four points | Confirmed. Measured: a finger across an edge left 70% of test frames with no quad |
| Area x squareness lets a desk win | Confirmed. Measured: with a larger rectangle behind the page it chose the wrong one in effectively every frame (median IoU 0.32) |
| Luma only fails on light desks | Partly. Luma is adequate if the detector is good: the refiner and network coped with light-on-light. Colour helps, but is not the root cause |
| Rotate before downscale, Mats per frame | Confirmed, but second-order. Resize first, then rotate, and reuse Mats |
| Analysis resolution left to default | Default target is 640x480 (Source: [CameraX](https://developer.android.com/media/camera/camerax/analyze)). Fine for the network, low for edge refinement |
| EMA 0.45 | Confirmed, and worse than stated: see A and B below |
| Still ignores the live quad, no refinement | Confirmed |
| Longer of opposite edges | Confirmed. Measured on A4 with up to 29 degrees tilt per axis: median aspect error 8.3%, 90th percentile 17.7% |
| Downscale before warp | Confirmed. A card filling 25% of the long side keeps only about 650 px of `FULL_SIZE` 2600 |
| Each filter re-decodes | Confirmed: six full decodes and warps for six chips, in both `ReviewViewModel` and `EditPageViewModel` |

### Additional problems found

**A. The steady test is far too loose.** `steadyMaxDelta = 0.012` is per frame. While moving, an EMA advances by the same step as its input, so at 30 fps a pan of about 0.36 frame-widths per second counts as "steady". It also depends on frame rate.

**B. Smoothing depends on frame rate.** Alpha 0.45 equals a cutoff of about 3.9 Hz at 30 fps but 1.3 Hz at 10 fps, so slow phones get much more lag.

**C. Auto-capture will photograph the same page again.** `rearm()` clears the lock only. If the phone stays still, the stabilizer locks after 1.1 s, stays locked, and `onDetection` fires as soon as the 2 s cooldown ends. Nothing checks that the page changed.

**D. Filters look different at preview and full size.** `estimateBackground` uses a fixed 15 px kernel at quarter scale, so it covers a different share of the page at 220, 1400 and 2600 px. The chip and the saved page do not match.

**E. AUTO removes colour.** Dividing each channel by its own background neutralises any large coloured area. Dropbox reports the same colour shift when channels are handled independently ([Source](https://dropbox.tech/machine-learning/fast-document-rectification-and-enhancement)).

**F. Cancelled renders keep running.** `render()` never calls `ensureActive()`, so rapid edits queue full decodes.

**G. Every camera frame recomposes the scanner.** `ScannerScreen` reads `uiState`, which contains the quad, at the top, and passes it down.

**H. OpenCV 4.10.0 is not 16 KB-page aligned.** Measured from the Maven AAR: 64-bit LOAD segments are `0x1000`. In 4.12.0 (arm64) and 4.14.0 (64-bit) they are `0x4000`. Google says apps that are not rebuilt [won't work on 16 KB devices in future Android releases](https://developer.android.com/guide/practices/page-sizes). The Play deadline (1 February 2027) does not apply to GitHub releases, but the device problem does.

## 3. Detection

### 3.1 What professional scanners do

| Product | What is published |
|---|---|
| Dropbox (2016) | Canny failed because it favoured text over page borders. Learned edge map, Hough lines, intersections, quads scored by edge probability along the perimeter. 8 to 10 fps; users corrected it 60% less often than Apple's detector. [Source](https://dropbox.tech/machine-learning/fast-and-accurate-document-detection-for-scanning) |
| Genius Scan | Canny + Hough (2010), then MobileNetV2 at **96x96** predicting corners with a **classic refinement step** (2020): correct detection 51% to 75%. Synthetic data and a second refining network (2024): 85%. [Source](https://blog.thegrizzlylabs.com/2024/10/document-detection.html) |
| Scanner Pro | Classic, then segmentation, then a MobileNet corner network. Light model live, heavier one after capture. Kalman filter fused with motion sensors. [Source](https://readdle.com/blog/scanner-pro-border-detection) |
| Apple VisionKit | Uses an ML document request on devices with a Neural Engine. Apple says the older rectangle detector struggles with obscured corners and folds. [Source](https://developer.apple.com/videos/play/wwdc2021/10041/) |
| Adobe | A [patent](https://patents.google.com/patent/US10970847) rates quads from a CNN and from image heuristics together, trained partly on synthetic white-on-white pages. Whether this ships in Adobe Scan is not stated |
| Google | Models are delivered by Play services; the architecture is not published |
| Microsoft Lens, CamScanner, Scanbot | I found no published detection internals. Lens has been [retired](https://support.microsoft.com/en-us/office/microsoft-lens-for-android-ec124207-0049-4201-afaf-b5874a8e6f2b) (removed from stores 9 February 2026; new scans ended 9 March 2026) |

The two vendors that published their history both moved from classic CV to a corner network. Genius Scan states why it kept refinement: the network was robust but slightly imprecise, the classic method the reverse.

### 3.2 Benchmark: SmartDoc 2015, Challenge 1

Mean Jaccard index. Background 05 has strong occlusion. Sources: [competition paper](https://marcalr.github.io/pdfs/ICDAR15e.pdf), [LDRNet](https://arxiv.org/abs/2206.02136).

| Method | Type | Overall | Background 05 |
|---|---|---|---|
| HU-PageScan (8.9 M parameters) | Segmentation | 0.9923 | not given |
| LDRNet-1.4 (about 10 MB) | Corner regression | 0.9849 | not extracted reliably |
| LRDE | Classic + tracking | 0.9716 | 0.8613 |
| ISPL-CVML | Classic + tracking | 0.9658 | 0.8555 |
| SmartEngines | LSD segments + Kalman | 0.9548 | 0.6884 |
| NetEase | Classic | 0.8820 | 0.2218 |
| A2iA run 2 | Canny contours, squareness (closest to ours) | 0.8090 | 0.1892 |

LSD/Hough is a real improvement over contours, but good classic results also relied on temporal tracking. DocAligner's authors warn that [many models fit SmartDoc and generalise poorly](https://github.com/DocsaidLab/DocAligner).

### 3.3 Candidate models

| Model | Licence | File | Input | OpenCV DNN 4.10 |
|---|---|---|---|---|
| **[DocCornerNet LEAN](https://github.com/marquaye/scanic/tree/main/scripts/ml-spike/model)** | MIT | 1,823,651 bytes | 224x224 RGB, NHWC | **Measured: loads and runs** |
| [DocAligner lcnet100](https://github.com/DocsaidLab/DocAligner) | Apache-2.0 | 4,767,987 bytes | 256x256 RGB, NCHW | **Measured: fails to load** (Relu parse error) |
| [KennethTM corner detector](https://huggingface.co/spaces/KennethTM/document_corner_detector) | MIT | 14,354,041 bytes | 224x224 | Not tested |
| [LDRNet](https://github.com/niuwagege/LDRNet) | MIT | about 10 MB (paper, 1.4 variant) | | Not tested |

**LEAN contract**

```
file    doccornernet_lean.onnx
url     https://raw.githubusercontent.com/marquaye/scanic/main/scripts/ml-spike/model/doccornernet_lean.onnx
sha256  4882f465e4fc57b6b1ade4d50efe0f245fd73e5bb294f74f2d97256ca4fcf48c
input   "image"        [1,224,224,3] float32, RGB, (x/255 - mean)/std
        mean .485 .456 .406   std .229 .224 .225
        stretched to 224x224, no letterbox
output  "coords"       [1,8]  x,y in 0..1, order TL TR BR BL
        "score_logit"  [1,1]  sigmoid = P(document)
```

The author reports 456 K parameters, median corner error 2.3 px at 224, IoU 0.892 on 200 test images, and advises [against quantising](https://github.com/marquaye/scanic/blob/main/scripts/ml-spike/model/doccornernet_lean_MODEL_CARD.md).

**Caveats**

1. **Training data.** Code and weights are published as MIT, but [DocCornerDataset](https://huggingface.co/datasets/mapo80/DocCornerDataset) is licensed "other". It includes MIDV and SmartDoc, listed as "Research use", and Roboflow sets with "Various" licences. Whether that restricts the weights is unsettled, and I am not giving a legal opinion. For a free GitHub app I judge the risk low but not zero. Clean alternative: retrain with the MIT code on synthetic pages plus your own photos.
2. **Validation leakage.** The dataset card says many validation images have a related image in training. Do not rely on the 0.986 validation IoU.
3. Keep both MIT notices (scanic and DocCornerNet-CoordClass) in the app's licence screen.

### 3.4 Prototype results (Measured)

420 synthetic frames (60 per case, 960x1280) with known corners: a perspective A4 page on generated backgrounds. This is a stress test for comparing methods, **not** a real-world accuracy claim.

| Case | Current: median IoU / share above 0.95 | Network | Network + refinement |
|---|---|---|---|
| Plain | 0.937 / 22% | 0.979 / 100% | **0.993 / 100%** |
| Landscape | 0.939 / 18% | 0.983 / 100% | **0.992 / 100%** |
| White on light desk | 0.707 / 0% | 0.963 / **90%** | **0.994** / 80% |
| Finger over an edge | no quad in 70% | 0.980 / 100% | **0.992 / 100%** |
| Folded corner | 0.925 / 3% | 0.924 / 2% | **0.955 / 52%** |
| Page partly out of frame | 0.710 / 0% | 0.939 / 22% | **0.990 / 58%** |
| Larger rectangle behind | 0.324 / 0% | 0.985 / 100% | **0.991 / 100%** |

- Mean corner error, plain case: 16.3 px current, 5.1 px network, 1.7 px refined.
- Refinement is not always better: on white-on-light it lowered the share above 0.95 from 90% to 80%. It **must** have the acceptance test in P0-2.
- The network placed good quads on all six sample images I viewed: four photos (three receipts, one hand-held ID card) and two AI-generated scenes.
- A blank grey frame scored a logit of -1.0 (P = 0.27); the sample images scored about 1.0. A 0.6 threshold is a reasonable start.
- Desktop time per frame: current 5.6 ms, network 13.2 ms with preprocessing, refinement 15.6 ms in unoptimised NumPy. Phone time is unknown.

## 4. ML Kit Document Scanner

Source: [overview](https://developers.google.com/ml-kit/vision/doc-scanner), [Android guide](https://developers.google.com/ml-kit/vision/doc-scanner/android), [announcement](https://android-developers.googleblog.com/2024/02/ml-kit-document-scanner-api.html).

- Offers auto-capture, edge detection, crop, filters, shadow and stain removal; about 300 KB added; no camera permission.
- Runs on the device, but the UI, logic and models are downloaded by Play services, so first use can need a network.
- It is a complete Google screen. You control only page limit, gallery import and one of three modes.
- API 21+, 1.7 GB RAM; otherwise `MlKitException` `UNSUPPORTED`.

**Skip.** It replaces the screen you are redesigning, breaks the offline promise on first use and excludes phones without Play services. If the training-data question rules out LEAN, it could become an optional "Google scanner" import button.

## 5. Tracking, capture and crop findings

- **One Euro** is a low-pass filter whose cutoff rises with speed. Its [authors' tuning order](https://gery.casiez.net/1euro/): set beta to 0, lower the minimum cutoff until jitter goes, then raise beta until fast-motion lag goes. It has two parameters and no motion model, so I prefer it to Kalman here. Kalman pays off mainly with gyroscope fusion, as in Scanner Pro.
- **Timing.** One Scanbot reference gives a default auto-snap delay of [about 2 s, range 0 to 3 s](https://docs.scanbot.io/document-scanner-sdk/cordova/features/document-scanner/document-scanner-ui/). Its acceptance checks cover [size, angle, brightness and aspect ratio](https://api-docs.scanbot.io/document-scanner-sdk/android/v8.0.1/-android%20-scanbot%20-s-d-k/io.scanbot.sdk.documentscanner/-document-scanner-parameters/index.html). 600 ms is my choice, workable only with the stricter motion and blur gates.
- **Capture mode.** `MINIMIZE_LATENCY` defaults to JPEG quality 95 and `MAXIMIZE_QUALITY` to 100 ([Source](https://developer.android.com/reference/androidx/camera/core/ImageCapture)).
- **Zero shutter lag** is experimental, needs device support, and is [disabled when flash is not off](https://developer.android.com/media/camera/camerax/take-photo/zsl). It returns a buffered frame, which may predate your steadiness gate. Skip it for v1.
- **ViewPort** aligns crop rects across use cases, but saving to file then [crops the image and adds latency](https://developer.android.com/reference/androidx/camera/core/ImageCapture). Cropping also moves the optical centre that section 6 relies on and removes page area outside the preview. Keep 4:3 for all three use cases and the existing `OverlayTransform`.
- **Crop UX.** Adobe Scan documents draggable handles, an [Auto-Detect button that toggles to the full image](https://www.adobe.com/devnet-docs/adobescan/android/en/scan.html), and the hint "No document found. Capture manually". It also keeps the original so crops can be redone. I found no published specification for magnifier size or snapping in these apps.

## 6. Aspect ratio from a perspective quad

[Zhang & He, "Whiteboard scanning and image enhancement"](https://www.microsoft.com/en-us/research/wp-content/uploads/2016/11/Digital-Signal-Processing.pdf), equations 11 to 21 and 31. Assumes square pixels and the principal point at the image centre.

**Corner order is TL, TR, BL, BR, not our TL, TR, BR, BL.** Subtract the image centre, divide by `S = max(imageW, imageH)` for stability, and append 1:

```
m1=TL  m2=TR  m3=BL  m4=BR            (x, y, 1)
k2 = ((m1 x m4) . m3) / ((m2 x m4) . m3)
k3 = ((m1 x m4) . m2) / ((m3 x m4) . m2)
n2 = k2*m2 - m1
n3 = k3*m3 - m1
f2 = -(n2.x*n3.x + n2.y*n3.y) / (n2.z*n3.z)          // focal length squared, units of S
w/h = sqrt( ((n2.x^2+n2.y^2)/f2 + n2.z^2) / ((n3.x^2+n3.y^2)/f2 + n3.z^2) )
```

**Degenerate cases**

| Condition | Action |
|---|---|
| `n2.z` or `n3.z` near 0 (a pair of sides parallel in the image) | `f2` is undefined. Use a known focal length in the `w/h` formula |
| Both near 0 (head-on) | `w/h = sqrt((n2.x^2+n2.y^2)/(n3.x^2+n3.y^2))`, equation 31. The general formula with any sensible focal length gives the same answer |
| `f2 <= 0`, or `f/S` outside 0.5 to 2.5 | Corner noise or a cropped import. Use the known focal length |
| Denominator of k2 or k3 near 0 | Three corners in line. Reject the quad |
| Result outside 0.1 to 10, or more than 1.6x away from the simple edge ratio | Use the mean-of-opposite-edges ratio |

**Known focal length:** `f/S = f35 / 43.27 * sqrt(W^2+H^2) / S`, with `f35` from EXIF `FocalLengthIn35mmFilm`; default `f/S = 0.78` (roughly a 27 mm equivalent on 4:3).

**Prefer the known focal length whenever EXIF has it.** Measured with 1.5 px corner noise: median error 0.4% with a focal length 5% off, 0.5% solving for f, against 8.3% for the current method.

**Output size** (the paper's rule): `Wm = max(top, bottom)`, `Hm = max(left, right)`, `r = w/h`. If `Wm/Hm >= r` use `W = Wm, H = Wm/r`; otherwise `H = Hm, W = Hm*r`. Then cap to `maxDimension`.

Optional: snap within 2% to 1.414 (A-series), 1.294 (Letter) or 1.586 (ID-1 card). Do not snap receipts.

## 7. Enhancement

- Dropbox models the output as input x slowly varying gain + offset, [solves it at low resolution and applies it at full resolution](https://dropbox.tech/machine-learning/fast-document-rectification-and-enhancement), keeping original hue and saturation.
- [NICK paper](https://helios2.mi.parisdescartes.fr/~vincent/articles/DRR_nick_binarization_09.pdf): k = -0.1 for OCR, -0.2 for least noise; reported better OCR than Niblack, Sauvola, Wolf and Feng on its test set. Sauvola is `T = m*(1 + k*(s/R - 1))`, k about 0.2, R = 128.
- `niBlackThreshold` lives in opencv_contrib (`ximgproc`), which the official Android artifact does not include. Build it from `boxFilter`.
- **Measured** at 12 MP on desktop: AUTO 216 ms now, 60 ms with the recipe below; B&W 166 ms now, 77 ms. On the one real photo I compared, the new versions had less halo and speckle and kept colour. Staying within 1 s on a phone is plausible but unproven.

## 8. Prioritised change list

### P0: correctness

**1. Corner network** | new `vision/DocCornerNet.kt`, `assets/doccornernet_lean.onnx`, `vision/OpenCvDocumentDetector.kt`

```kotlin
val net = Dnn.readNetFromONNX(MatOfByte(*assetBytes))     // load off the main thread
// rgb: 224x224 CV_32FC3, normalised
val blob = rgb.reshape(1, intArrayOf(1, 224, 224, 3))
net.setInput(blob)   // naming the input fails: "Requested blob not found"
net.forward(outs, listOf("coords", "score_logit"))
```

- Live: accept at P >= 0.6 to start tracking, drop below 0.4. Below that, run the current contour detector.
- `Net` is not safe to share between threads. Use one instance for the analyzer and one for stills, or a lock.
- The network needs colour. Build it from the YUV planes: resize Y to 224x224, resize U and V to 224x224, merge, `COLOR_YUV2RGB`. Respect row and pixel stride. CameraX RGBA output is simpler but converts every full frame.
- Benefit: section 3.4. Cost: 1.82 MB. Risk: phone latency and the licence caveat. Check the `reshape` call on a device first; I tested an equivalent array in Python, not the Java binding.

**2. Edge refinement** | new `vision/QuadRefiner.kt`

```
input: image (Lab or gray, blurred 5x5), coarse quad
R = 0.025 * longSide
for each side a->b:
  48 stations at t = 0.06..0.94 (skips rounded and folded corners)
  each station: sample the normal from -R to +R in 1 px steps
    g = |I(o+2) - I(o-2)| summed over channels; cap at 60; zero below 6 or outside the image
  try end offsets (o0,o1) in [-R,R], step 2:
    score = sum of g along that line * exp(-((o0^2+o1^2)/2) / (2*(0.7R)^2))
  take the best line; at each station take the peak within +/-3 px, with parabolic sub-pixel fit
  support = stations with a peak / 48
  support >= 0.4 -> fitLine(DIST_HUBER); otherwise keep the coarse side
corners = intersections of adjacent lines
```

- **Accept only if** the quad is convex, no corner moved more than 1.5R, and summed edge strength along the refined perimeter exceeds that of the coarse one by at least 10%. My prototype lacked this last rule, which is the likely fix for its low-contrast regressions.
- Bulk-read the samples into a `FloatArray`; never call `Mat.get(x,y)` per pixel.
- Live: about 720 px long side. Still: about 1600 px, then a second pass with R = 6 px at full decode size.
- Benefit: error about 3x smaller, true corners rebuilt behind folds and fingers. Risk: snapping to a printed frame inside the page; the distance weighting limits it.

**3. Use the live quad for the still** | `ScannerViewModel.kt` (`buildPage`)

- Candidates: network on the still, live locked quad, contour detector. Refine each, then pick by `0.5*support + 0.3*P + 0.2*IoU(live)`.
- If they disagree (IoU below 0.8) or support is below 0.4, save the page with its best quad and mark it "check crop" for review. Never silently use `Quad.FULL` when a live quad existed.
- Store the confidence in `CapturedPage`.

**4. Correct aspect ratio** | new `core/geometry/PerspectiveAspect.kt`, `vision/OpenCvPageEnhancer.kt` (`warp`)

- Section 6. Pure Kotlin, easy to unit test. Pass the uncropped image size and EXIF focal length. Negligible cost.

**5. Warp at source resolution** | `OpenCvPageEnhancer.render`, `ImageIo.kt`

- Choose `inSampleSize` from the **quad's** long side: the largest power of two for which `quadLongSide / sample >= maxDimension`. Then warp straight to the final size.
- Cap decoded pixels at about 16 MP. A 50 MP ARGB bitmap needs 200 MB; for small quads in large photos use `BitmapRegionDecoder` on the quad's bounding box, mapping through EXIF rotation.
- When shrinking by more than about 1.5x, warp larger and finish with `INTER_AREA` to avoid aliased text.
- Benefit: sharper cards and receipts, better OCR. Cost: more memory per render, so allow one full-size render at a time.

**6. Tracker** | `core/geometry/QuadStabilizer.kt`

```
per coordinate, dt from timestamps:
  dx = lowpass((x - xPrev)/dt, cutoff 1.0 Hz)
  fc = 1.2 + 12 * |dx|                    // Hz; dx in frame-widths per second
  a  = 1 / (1 + 1/(2*pi*fc*dt));  x = a*x + (1-a)*xPrev

gate:   raw corner jump > 0.08 -> hold; accept as a new page after 3 consistent frames
steady: max corner speed < 0.06 /s, from raw quads over a 250 ms window
        reset only above 0.10 /s (hysteresis)
lock:   600 ms steady + item 8 checks;  lost grace: 350 ms
```

- Use `ImageInfo.timestamp`, not arrival time. Also reset if the corner order flips. Update the existing stabilizer tests.
- Benefit: fixes findings A and B; about 500 ms faster capture. Risk: thresholds need device tuning.

**7. Stop duplicate captures** | `ScannerViewModel.kt`

- After a capture, disarm auto-capture until one of these: no document for 400 ms, IoU with the captured quad below 0.6, or a changed page (mean absolute difference above about 12/255 between 32x32 gray thumbnails warped from the quad). The last one catches turning a page without moving the phone. The manual shutter always works.

### P1: capture quality, speed, UX

**8. Quality gates before auto-capture** | `CameraFrameAnalyzer.kt`

- Sharpness: Laplacian variance on the quad region at a fixed 256 px, compared with its own recent maximum; require 60% or more. An absolute threshold fails on blank pages.
- Exposure: median luma in the quad 60 to 245. Below 60, hint "Turn on the light".
- Geometry: quad area above the mode's minimum, no corner within 1% of the frame edge. Otherwise "Move back" or "Move closer".
- Emit an enum such as `CaptureHint` so the UI shows one short message at a time.

**9. Camera configuration** | `ScannerCameraController.kt`

- Analysis: `ResolutionStrategy(Size(960, 720), FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)` plus the 4:3 strategy. If P95 analysis time exceeds 60 ms, use 640x480.
- Capture: `CAPTURE_MODE_MINIMIZE_LATENCY`, `setJpegQuality(95)`. Compare text sharpness with the old mode on your phone.
- On first stable detection, and when the quad centre moves more than 0.15, call `startFocusAndMetering` at the centre with AF|AE and a 3 s auto-cancel. Not every frame. Use `SurfaceOrientedMeteringPointFactory(width, height, imageAnalysis)`, whose coordinates are those of the unrotated analysis buffer.
- Update `targetRotation` from an `OrientationEventListener`, or pages scanned over a table can be saved sideways.
- Offer off/torch; default off. Flash causes glare on glossy paper.
- `setAvailableCamerasLimiter(DEFAULT_BACK_CAMERA)` [reduces camera start-up latency](https://developer.android.com/media/camera/camerax/configuration).

**10. Analyzer allocations** | `CameraFrameAnalyzer.kt`, `OpenCvDocumentDetector.kt`

- Resize, then rotate. Keep `work`, `blurred`, `binary`, the kernel and the network input as fields owned by the analysis thread.

**11. Cache the warped page** | `PageProcessor.kt`, `OpenCvPageEnhancer.kt`, both ViewModels

- Split `render` into `rectify(path, quad, maxDim)` and `enhance(mat, filter)`.
- `LruCache` of rectified pages at 1400 px, keyed `path|quad|maxDim`, three entries, about 8 MB each as RGBA. Release on eviction and `onTrimMemory`; guard against releasing a Mat in use.
- Chips: shrink the cached page once and run six filters. Six decodes become none.
- Rotate only when displaying or exporting; it should not trigger a re-render.
- Call `ensureActive()` between stages, and limit parallel renders to two previews and one full-size.

**12. AUTO and shadow removal** | `OpenCvPageEnhancer.kt`

```
small  = resize(gray, long side 512, AREA)
bg     = GaussianBlur(morphClose(small, 25x25), 21x21); bg = max(bg, 24)
paper  = per-channel median of small RGB where gray >= 0.9*bg    // one white balance per page
out_c  = divide(c, resize(bg), 240 * mean(paper)/paper_c)        // same gain map for all channels
out    = LUT(out): 20 -> 0, 235 -> 255, linear between
sharpen: unsharp sigma 1.0, amount 0.3, on the final size only
```

- Limit the white-balance factors to 0.8 to 1.25 so coloured paper keeps its tint. I measured the recipe without the white-balance and sharpening lines; its result had a slight warm cast, which is why the balance step is there.
- If more than 35% of pixels are far from the paper colour, treat the page as a photo and blend the gain toward 1.
- Working at a fixed 512 px also fixes finding D.

**13. Black and white** | `OpenCvPageEnhancer.kt`

```
y  = divide(gray, resize(bg), 245)
q  = resize(y, 1/4, AREA) as float
m  = boxFilter(q, 15x15);  v = sqrBoxFilter(q, 15x15);  s = sqrt(max(v - m*m, 0))
T  = m * (1 + 0.2*(s/128 - 1))                 // Sauvola
out = y > resize(T)                            // full resolution
```

- Window about 1/65 of the long side. Remove isolated specks under about 6 px with `connectedComponentsWithStats` if needed.
- Run OCR on the AUTO or gray image, not on B&W: today OCR reads `processedPath`, whichever filter was chosen.

**14. Per-frame recomposition** | `ScannerScreen.kt`, `ScannerViewModel.kt`

- Expose detection as its own flow; keep `ScannerUiState` for slow state.
- Pass `() -> Quad?` and read it only inside `Canvas`/`drawBehind`. Compose then [skips composition and layout](https://developer.android.com/develop/ui/compose/performance/bestpractices). Reuse one `Path`.
- Same for the shutter ring; use `derivedStateOf` for the hint.

**15. Crop editor** | `CropEditor.kt`, `CropGeometry.kt`

- **Relative dragging.** A corner currently jumps to the finger. Keep the touch-down offset and apply deltas.
- Touch radius 28 dp to 36 dp; draw edge handles as short bars, which show their direction.
- Edge handles should slide the side along its normal, with its corners travelling along the adjacent sides. The present translation skews the quad.
- Loupe: fixed in the top corner opposite the finger, 120 dp, 3x, drawn from a `BitmapRegionDecoder` crop so it shows real pixels; draw both quad edges in it. Show it for edge handles too.
- Snap to **lines**: run `QuadRefiner` locally on release and animate up to 2% of the image. A second drag within 1.5 s disables snapping. Haptic on engage only.
- One button toggling Auto and Full page, plus Undo/Reset. Add TalkBack custom actions for nudging corners.
- Only pages marked "check crop" should ask for attention; do not open the editor after every capture.

### P2: packaging and start-up

**16. OpenCV upgrade** | `libs.versions.toml`

- 4.12.0 or later in the 4.x line for 16 KB pages. arm64 library, compressed: 8.35 MB (4.10.0), 9.34 MB (4.12.0), 9.77 MB (4.14.0).
- Re-run the model afterwards; I tested it on 4.10.0 only. Avoid 5.x now. Tesseract and other native libraries need the same check, which I did not do.

**17. Trim OpenCV** (optional, later)

- A custom build with `core,imgproc,dnn,java` would be smaller. I have no verified figure. If the network is rejected, dropping `dnn` should save most. Per-ABI splits already do the easy part.

**18. Start-up** | `ScanniApplication.kt`, new `baselineprofile` module

- `VisionRuntime.init()` loads a 21 MB library on the main thread in `onCreate`. Load it, then warm the network with one dummy inference, on a background thread, exposing a `Deferred`. Call sites that check `isAvailable` must await it, or an early import would lose its crop.
- Baseline Profiles give [about 30% faster execution from first launch](https://developer.android.com/topic/performance/baselineprofiles/overview). For installs outside Play, the same page warns that the benefit may wait for background optimisation, likely overnight. Add `androidx.profileinstaller`; expect less than Play apps get.

## 9. Device test plan

1. Log P50 and P95 for network, refinement and total. Target total below 50 ms; if exceeded, run the network every second frame and refine in between.
2. Photograph 40 scenes: white on white, finger, fold, receipt, card, open laptop beside the page, page out of frame, shadow. Mark corners by hand and compare current with new.
3. A4 at four tilts: output ratio within 2% of 1.414.
4. Hold the phone still for 10 s after a capture: exactly one page.
5. Shutter-to-ready time for both capture modes.
6. Memory while saving 20 pages.

## 10. Not verified

- Any speed on a phone, and the exact Java call sequence for the network.
- Real-world accuracy of LEAN beyond six sample images and synthetic frames.
- Legal effect of the training-data licences on the weights.
- Detection internals of Microsoft Lens, Google, CamScanner and Scanbot, and whether Adobe ships its patented method.
- LEAN on OpenCV 4.12 or later; size of a trimmed OpenCV build; 16 KB alignment of the app's other native libraries.
- Whether ML Kit's scanner works offline after its first download. The docs say it runs on the device but do not state this.

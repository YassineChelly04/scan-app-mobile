# Scanni 2.0 design

Spec for the v2.0.0 redesign. Measurements are dp and sp at 412 x 915 unless stated. Mockups are in `mockups/` (HTML plus 2x PNG); where a mockup and this file differ, this file wins.

Contents: 1 Critique · 2 Research · 3 Direction · 4 Tokens · 5 Icons and logo · 6 Components · 7 Screens · 8 Flow and tap counts · 9 Copy · 10 Build notes · 11 Open points

---

## 1. Critique of the current app

Read from the code, not from a running build.

**First impression.** A competent Material template: off-white surface, one mid blue, white rounded cards with a shadow, pill chips, a round halo behind the empty-state icon, a gradient app icon with viewfinder brackets and a glowing scan line. Nothing in it belongs to scanning paper, and nothing would look out of place in another app.

### Usability

| Finding | Where | Severity | Fix in 2.0 |
|---|---|---|---|
| Closing the scanner deletes every captured page with no question | `ScanniNavHost`, `ScannerRoute.onClose` clears the session | Critical | Ask when there is at least one page (7.3) |
| System Back leaves the scanner without clearing, so old pages turn up in the next scan | `ScannerScreen` has no `BackHandler` | Critical | Close button and Back do the same thing |
| A PDF shared before text recognition finishes is silently not searchable, though the sheet promises "Searchable" | `SearchablePdfWriter` skips empty words; export never checks `ocrStatus` | Critical | Wait with progress, or let the user share without text (6.12) |
| Dragging thumbnails in Arabic moves the page the wrong way | `ReviewScreen.ThumbnailStrip` uses `dragOffsetX` without mirroring it | Critical | Negate the shift in RTL |
| Six taps from opening the app to the Android share sheet | see section 8 | Moderate | Three taps |
| Naming is a blocking dialog although a name is already generated | `ReviewScreen` save dialog | Moderate | Title is edited in place, never required |
| No Retake. A blurred page must be deleted, then recaptured at the end, then dragged back | Review | Moderate | Retake replaces the page in position |
| A filter applies to one page only, so ten pages need ten changes | Review | Moderate | "Use for all pages" |
| Auto-capture can only be turned off in Settings, when the trouble happens in the camera | Settings | Moderate | Toggle in the camera's top bar |
| "Captured" appears when the page locks, before any photo exists, and also with auto-capture off | `DetectionHint` | Moderate | Text follows the capture, not the lock |
| Folder rename and delete are hidden behind a second tap on the selected chip | `FolderBar` | Moderate | Visible menu in the folder's header |
| A failed save says "Export failed" | `ReviewEvent.SaveFailed` | Minor | Its own message, with retry |
| Preview is cropped to fill the screen, so the photo contains more than the user saw | `FILL_CENTER` on a full-screen view | Moderate | 3:4 preview, shown whole |

### Visual hierarchy

- The eye lands on the blue floating button, which is right. After that every card weighs the same.
- Thumbnails are cropped to 3:4. A receipt, an ID card and a whiteboard all look like the same grey page, so the most useful clue for finding a document is thrown away.
- In Review the main action (Save) is a small button in the top corner, the hardest place to reach.

### Consistency

| Element | Problem |
|---|---|
| Corners | 8, 10, 12, 13, 16, 20, 28 and full circles are all in use |
| Colour | Blue is primary, tertiary, secondary container and surface tint, so it means nothing in particular |
| Type | The scale asks for weight 800, which the bundled font does not have. The code calls the font "interim" |
| Labels | Uppercase tracked blue labels in Settings. Uppercase does nothing in Arabic and tracking breaks its joined letters |

### Accessibility

- Secondary text `#9AA0A6` on `#F6F4F0` is **2.40:1**, and 2.64:1 on white. It fails 4.5:1 and is used for every date, page count and hint.
- White labels on a 45% black pill depend on whatever the camera sees behind them.
- Filter thumbnails do not announce which one is selected.
- Tracking and locked differ mainly by colour.

### Keep

Six filters with real previews, non-destructive edits, corner snapping with a haptic, the loupe idea, the smoothed page outline, undo-friendly originals on disk, and a properly translated Arabic interface.

---

## 2. Research

| Product | What it does | What we take |
|---|---|---|
| Google Drive scanner | Auto and manual capture in the viewfinder, and a pause control beside the shutter in the 2026 version. Skips duplicates, replaces blurry frames. [Workspace](https://workspaceupdates.googleblog.com/2023/11/updates-to-google-drive-scanner-on-android-and-ios.html), [9to5Google](https://9to5google.com/2026/05/29/google-drive-document-scanner-wide/) | Auto/Manual lives in the camera |
| Apple Notes | Auto by default, shutter or volume key for manual, drag corners, Keep Scan. [Apple](https://support.apple.com/108963) | Volume keys fire the shutter. No forced check after each page |
| Adobe Scan | Book mode with a divider placed on the binding and two pages out; ID card mode that asks for the second side; magnifier on a held corner; Auto-detect and whole-image crop. [Docs](https://www.adobe.com/devnet-docs/adobescan/android/en/scan.html) | Book and two-sided ID flows. We drop the account and the cloud save |
| Genius Scan | Argues detection must be live so people can move the phone or page; lists clutter, tilt, small and distant pages as the hard cases; its version 6 offers a retake when a page is deleted. [Detection](https://blog.thegrizzlylabs.com/2024/10/document-detection.html), [v6](https://blog.thegrizzlylabs.com/2021/02/genius-scan-6) | Live outline as the main feedback; retake in place; advice about contrast in the empty state |
| Microsoft Lens | Liked for being quick, free, needing no account, and for its modes; disliked for having no folders ([Capterra](https://www.capterra.com/p/193405/Microsoft-Office-Lens/reviews/)). Being retired: scanning ended in March 2026, and OneDrive cannot save scans locally ([Windows Central](https://www.windowscentral.com/software-apps/microsoft-lens-is-dead-microsoft-wants-you-on-onedrive-but-it-doesnt-let-you-save-scans-locally)) | Few, plain modes. Folders become the most visible part of the library. "Stays on this phone" is said where it matters |
| Halide | "Other camera apps looked like flight simulators." Controls stay put to build muscle memory. One accent colour, used rarely. A test showed colour alone did not make a button's state clear. [Apple](https://developer.apple.com/news/?id=x6bv1a36) | Camera controls never move or swap. One colour means "found". Every state also has a word or shape |

Expert advice on dialogs: Nielsen Norman Group says to keep confirmations for dangerous actions and to offer undo where possible ([article](https://www.nngroup.com/articles/confirmation-dialog/)). So deleting a page or document acts at once with Undo, and a dialog is used only when unsaved pages would be lost.

Limits: these are product pages, documentation, reviews and one designer interview, read for this project. No user testing was done, and the competing apps were not run side by side.

---

## 3. Direction: print and stationery, at desk scale

**The idea.** Not "paper texture". The objects around a scanned page: coloured card folders with cut index tabs, a green cutting mat, a marker pen, white sheets of different sizes on a desk.

**Why not the other two.** "Precise instrument" leads to black screens, thin lines and small monospaced labels, which is Halide's territory and a current cliché. "Bold graphic" alone has no link to documents. Stationery gives strong flat colour a reason to exist: a folder is yellow so you can find it.

**Not**: cream paper, serif headlines, terracotta, near-black with an acid accent, uppercase micro-labels, gradients, glass, glows, shadows on cards.

**Five rules**

1. **Magenta means "Scanni found this".** Page outline, crop frame, search match. Never a button, selection, link or error. The single exception is the lifted corner in the logo and on the main button, which is the brand mark.
2. **Paper has square corners and its own shape.** A receipt stays long and an ID card stays wide. Scans are never cropped or rounded.
3. **Folders are colour.** Opening a folder colours the whole header.
4. **The camera controls sit beside the picture, not on it.**
5. **One cut corner per screen**, bottom end, on the main action only. Folder tabs have their own smaller cut at the top end.

---

## 4. Tokens

### 4.1 Colour, Material 3 roles

| Role | Light | Dark |
|---|---|---|
| primary | `#0B4A3D` | `#8ED3BC` |
| onPrimary | `#FFFFFF` | `#05332A` |
| primaryContainer | `#B9DDD0` | `#1B5A4B` |
| onPrimaryContainer | `#06342B` | `#CDEBDF` |
| secondary | `#44524C` | `#A8B7B0` |
| onSecondary | `#FFFFFF` | `#0F1614` |
| secondaryContainer | `#DCE2DF` | `#1D2824` |
| onSecondaryContainer | `#14211D` | `#E3EAE7` |
| tertiary (found) | `#B8005F` | `#FF7DB6` |
| onTertiary | `#FFFFFF` | `#4A0028` |
| tertiaryContainer (search match) | `#FFC9E0` | `#7D0046` |
| onTertiaryContainer | `#560030` | `#FFD0E4` |
| error | `#A3310F` | `#FFB49C` |
| onError | `#FFFFFF` | `#5A1A05` |
| errorContainer | `#FAD7CB` | `#7A2A10` |
| onErrorContainer | `#4C1404` | `#FFDBCF` |
| background, surface, surfaceDim | `#E6EAE8` | `#0F1614` |
| surfaceBright | `#FFFFFF` | `#313F39` |
| surfaceContainerLowest (fields) | `#FFFFFF` | `#090E0C` |
| surfaceContainerLow (sheets, dialogs) | `#F2F4F3` | `#17201D` |
| surfaceContainer (quiet buttons) | `#DCE2DF` | `#1D2824` |
| surfaceContainerHigh (placeholders) | `#D2D9D6` | `#26332E` |
| surfaceContainerHighest, surfaceVariant (pressed) | `#C6CFCB` | `#313F39` |
| onBackground, onSurface | `#14211D` | `#E3EAE7` |
| onSurfaceVariant | `#44524C` | `#A8B7B0` |
| outline | `#66756E` | `#7C8D85` |
| outlineVariant | `#BAC4BF` | `#34423C` |
| inverseSurface | `#14211D` | `#E3EAE7` |
| inverseOnSurface | `#E6EAE8` | `#0F1614` |
| inversePrimary | `#8ED3BC` | `#0B4A3D` |
| scrim | `#060E0B` at 56% | same |
| surfaceTint | = surface, so elevation never tints | same |

`outlineVariant` is for decoration only. Anything that shows where a control is uses `outline`.

### 4.2 Fixed colours, outside the scheme

These do not change with the theme or with wallpaper colours. Put them in a `ScanniColors` object.

| Token | Value | Use |
|---|---|---|
| `headerAll` / on | `#0B4A3D` / `#FFFFFF` | Library header for All, both themes |
| `tabAll` / on | `#2C6B5C` / `#FFFFFF` | The All tab while another folder is open |
| `markCornerOnDark` | `#FF5CA6` | Logo corner on green |
| `cameraInk` | `#0E1412` | Scanner and crop background |
| `found` | `#FF2E93` | Page outline and crop frame over a photo |
| `foundCasing` | `#0E1412` at 60% | Wider line under `found` and under white |

| Folder colour | Light | Text | Dark | Text |
|---|---|---|---|---|
| yellow | `#F2C230` | `#14211D` | `#6A5200` | `#F4F7F5` |
| sky | `#8EC5E8` | `#14211D` | `#1F506E` | `#F4F7F5` |
| pink | `#F0A3BE` | `#14211D` | `#74324C` | `#F4F7F5` |
| green | `#A5CF8B` | `#14211D` | `#37581F` | `#F4F7F5` |
| orange | `#F29A5C` | `#14211D` | `#7A3D12` | `#F4F7F5` |
| grey | `#B9BFC9` | `#14211D` | `#454D58` | `#F4F7F5` |

Give folders colours in this order as they are created and store the index with the folder. Without a database change, use `(id.hashCode() and Int.MAX_VALUE) % 6`; it is stable, but two folders may match.

The scanner and crop screens always use the dark scheme with `background = cameraInk`.

### 4.3 Contrast, calculated (WCAG 2.x)

| Pair | Light | Dark |
|---|---|---|
| onSurface on surface | 13.67 | 15.01 |
| onSurface on highest | 10.43 | 9.04 |
| onSurfaceVariant on surface | 6.77 | 8.79 |
| onSurfaceVariant on low / highest | 7.43 / 5.16 | 7.98 / 5.30 |
| onPrimary on primary | 10.19 | 8.06 |
| onPrimaryContainer on its container | 9.33 | 6.34 |
| primary as text on surface / low | 8.39 / 9.22 | 10.65 / 9.67 |
| error on surface / low | 5.76 / 6.33 | 10.71 / 9.72 |
| onError on error | 6.99 | 7.74 |
| onTertiaryContainer on its container | 10.21 | 7.85 |
| outline on surface (needs 3) | 3.99 | 5.24 |
| folder text, worst case | 7.55 (orange) | 6.90 (yellow) |
| inverse surface pair | 13.67 | 15.01 |

White on `headerAll` is 10.19 and on `tabAll` 6.24. On `cameraInk`: white 18.63, `#A8B7B0` 8.93, `#8ED3BC` 10.82, outline 5.33.

Two limits: do not set `error` or `tertiary` as text on `surfaceContainerHighest` in light (4.39 and 4.12). Disabled controls are exempt from the 4.5 rule but use 45% text, not less.

**Outline over real surfaces.** Contrast ratio only measures lightness, so colour distance (CIE76 ΔE) is shown as well.

| Surface | `found` ratio | `found` ΔE | casing ratio |
|---|---|---|---|
| White paper | 3.46 | 91 | 18.6 |
| Aged paper `#E8E4DA` | 2.73 | 88 | n/a |
| Light wood `#B98F5E` | 1.18 | 79 | 6.3 |
| Dark wood `#4A2F1F` | 3.53 | 81 | 1.5 |
| Black desk `#1A1A1A` | 5.03 | 94 | n/a |

Magenta is far in hue from paper, wood and dark desks, but on light wood its lightness is nearly equal. **The dark casing is therefore required, not decoration.** The casing figures are for solid ink; at 60% they are lower.

### 4.4 Type

| File | Family | Weight | Size |
|---|---|---|---|
| `kufam_bold.ttf` | Kufam | 700 | 125 KB |
| `readex_pro_regular.ttf` | Readex Pro | 400 | 77 KB |
| `readex_pro_semibold.ttf` | Readex Pro | 600 | 78 KB |

Both are under the SIL Open Font License. In both, Latin and Arabic were drawn as one family, so Arabic is not a substitute font. Kufam has angular, inscription-like letters that echo the cut corners. Readex Pro is wide and plain, made for easy reading. The files were cut from the Google Fonts variable versions and reduced to Latin, Latin Extended and Arabic.

- **Kufam**: screen titles, section headings, the camera status line, counters. Its digits have equal width, so counters do not jump.
- **Readex Pro**: everything else, including document titles, which are the user's own words. Its digits are *not* equal width; do not use it for a number that changes while visible.

| Role | Font | Size / line | Used for |
|---|---|---|---|
| headlineLarge | Kufam 700 | 28 / 36 | Empty and permission titles |
| headlineMedium | Kufam 700 | 24 / 32 | App and folder name in the library |
| headlineSmall | Kufam 700 | 20 / 28 | Bar titles, dialogs, sheets, camera status |
| titleLarge | Kufam 700 | 18 / 24 | Scan button, text sheet title |
| titleMedium | Kufam 700 | 16 / 24 | Section headings |
| titleSmall | Kufam 700 | 13 / 18 | Page numbers, tab counts |
| bodyLarge | Readex 400 | 16 / 24 | Setting names, dialog text. Recognised text uses 16 / 26 |
| bodyMedium | Readex 400 | 14 / 22 | General text, mode names |
| bodySmall | Readex 400 | 13 / 18 | Dates, page counts, descriptions |
| labelLarge | Readex 600 | 16 / 20 | Buttons, document title in a bar, list titles |
| labelMedium | Readex 600 | 14 / 20 | Folder tabs, titles in the grid |
| labelSmall | Readex 600 | 13 / 18 | Icon labels |

Filter names are Readex 12 / 20, the only use of 12. A 16 line clips the dots under Arabic ي. Map displayLarge, displayMedium and displaySmall to headlineLarge.

**Tracking is 0 everywhere.** Do not add letter spacing or uppercase: tracking separates joined Arabic letters. Set `fontFeatureSettings = "'calt' 0, 'tnum'"` on Kufam styles, which turns off a decorative Arabic substitution. Set `includeFontPadding = false` and `LineHeightStyle(Alignment.Center, Trim.None)`.

All text is in sp. At 200% font size: grid titles take two lines, icon labels one line with an ellipsis, bars grow from a minimum height instead of clipping.

### 4.5 Space, corners, lines, elevation

- **Space**: 4, 8, 12, 16, 20, 24, 32. Screen edge 16; 20 for text-only rows and the camera; 24 for empty and permission screens.
- **Corners**: 0 for scans, tabs, checks and progress bars. 4 for buttons, fields, switches and menus. 8 for dialogs, the top of sheets and the shutter. Circles only for radio buttons.
- `Shapes(extraSmall = 4, small = 4, medium = 4, large = 8, extraLarge = 8)`.
- **Cuts**: main button 18 at bottom end. Folder tab 12 at top end. `CutCornerShape` follows layout direction; `AbsoluteCutCornerShape` does not.
- **Lines**: 1 hairline (`outlineVariant`), 1.5 control outline (`outline`), 3 selection, 4 selection in the library grid.
- **Elevation**: 0 everywhere, except 8 on sheets, dialogs and menus. Depth between bars and content comes from a hairline.

### 4.6 Motion

| Token | ms | Easing | Use |
|---|---|---|---|
| press | 90 | linear | Colour change on press |
| quick | 160 | `cubic(0.2, 0, 0, 1)` | Selection, toggles, status text |
| move | 240 | `cubic(0.2, 0, 0, 1)` | Header colour, screen change, sheets |
| land | 320 | `cubic(0.3, 0, 0, 1)` | Captured page to the stack |
| exit | 160 | `cubic(0.4, 0, 1, 1)` | Anything leaving |

Screen change: 24 dp slide plus fade, mirrored in RTL. No springs, no overshoot, no looping animation except an indeterminate bar.

**The one memorable moment: capture.** While the page is still, a magenta line is drawn round its edge from the top start corner. When it closes, the photo is taken: the page fills with magenta at 12% for 80 ms, then the straightened page shrinks into the stack over `land`, and the count goes up. This replaces the white full-screen flash.

If animations are turned off in Android: no slides and no page flight. The outline still fills, because it is information.

### 4.7 Haptics

| Event | Constant (fallback) |
|---|---|
| Photo taken | `CONFIRM`, API 30 (`LONG_PRESS`) |
| Selection or reorder starts | `LONG_PRESS` |
| Dragged page passes a slot | `CLOCK_TICK` |
| Corner snaps to a found edge | `CLOCK_TICK` |
| Something failed | `REJECT`, API 30 (`LONG_PRESS`) |

Nothing on lock. Today lock and capture both buzz, which feels like two photos.

---

## 5. Icons and logo

**Icons.** Material Icons, **Sharp** set (Apache 2.0), via `Icons.Sharp` and `Icons.AutoMirrored.Sharp`, already in `material-icons-extended`. 24 dp; 20 inside buttons with text; 18 beside a title. Do not mix with Rounded. An icon stands alone only for Back, Close, More, Settings, Search, light and import, each with a description. Everything else has a word.

| Use | Icon | Use | Icon |
|---|---|---|---|
| Import | AddPhotoAlternate, PhotoLibrary (camera) | Crop | Crop |
| Auto on / off | MotionPhotosAuto / MotionPhotosOff | Rotate | RotateRight |
| Light on / off | FlashlightOn / FlashlightOff | Retake | PhotoCamera |
| Find edges | AutoFixHigh | Whole photo | Fullscreen |
| Add page | AddAPhoto | Text | Notes (mirrored) |
| Share | IosShare | Save PDF | SaveAlt |
| Move | DriveFileMove (mirrored) | Scan | `ic_mark_24` |

**Logo.** A sheet of paper with two slots cut into it. The slots are lines of text and turn the sheet into an S. The top start corner is trimmed, and the bottom end corner is the page being lifted: the corner Scanni found. The cut at the top start is what makes it read as S instead of 5.

| File in `logo/` | Use |
|---|---|
| `scanni-logo.svg` | Master, mark on green |
| `scanni-mark.svg` | Mark alone for light backgrounds |
| `ic_launcher_background.svg`, `_foreground.svg`, `_monochrome.svg` | Adaptive icon, 108 x 108 |
| `ic_mark_24.svg` | In-app glyph on whole pixels: library header, Scan button, Settings |
| `check-24/48/192.png` | Renders used to check it |

The furthest point of the mark is 32.7 units from the centre, inside the 33-unit safe radius. Only `M`, `L`, `H`, `V` and `Z` commands are used, so paths copy straight into vector drawables. The themed icon separates the corner by a gap, not by colour. At 24 px the S is clear and the corner is only a hint. The mark is **not** mirrored in Arabic.

Splash: background `#0B4A3D`, icon = foreground, both themes.

---

## 6. Components

Common states unless stated. **Pressed**: next container step, `press`. **Focused** (keyboard): 3 dp `onSurface` ring, 3 dp away. **Disabled**: container `onSurface` 12%, text `onSurface` 45%. All targets are at least 48 x 48 with 8 between different actions. See `28-states-light` and `29-states-dark`.

### 6.1 Main button
56 high, corner 4, `primary`. Label labelLarge; icon 22 with a 10 gap. Bottom end cut 18, with a 14 dp `tertiary` triangle in the removed corner, leaving a gap.
Pressed: 88% primary over onPrimary. Working: label says what is happening ("Saving page 2 of 3"), 6 dp bar inside the bottom edge (`primaryContainer` on `outlineVariant`), cut removed, taps ignored. The bar colours are decorative; the label carries the state.

### 6.2 Quiet button
56 high, corner 4, `surfaceContainer`. In the camera and crop screens: no fill, 1.5 outline. Used for Save, Cancel, Edit. Selected (Text): `primaryContainer`.

### 6.3 Text button
48 high, labelLarge in `primary`, 16 side padding. Destructive uses `error`.

### 6.4 Folder tab
44 visible, 48 touch (4 extends upward). 18 side padding, 4 between tabs, top end cut 12. Name labelMedium; count titleSmall, 7 after the name.
Unselected: folder colour. Selected: `surface` with `onSurface`, so it joins the content below. Name limited to 140 dp, then ellipsis. The last item is a 48-wide New folder icon in the header's text colour. Long press opens Rename and Delete.

### 6.5 Document in the grid
Image area 184 high, scan aligned bottom start, at its own proportions within `min(column width - 12, 168)` x 176, `ContentScale.Fit`. 1 dp `outlineVariant` border, corner 0, no shadow, no card.
More than one page: up to two white sheets behind, each moved 3 right and 3 up, 1 dp `outline` border. In RTL they stay on the right, because it is the same stack of paper.
Title labelMedium, one line, 10 below. Detail bodySmall.
Selected: 4 dp `primary` outline and a 28 dp square `primary` check at the bottom start, 8 in.
No image: `surfaceContainerHigh` block, 118 x 168. The whole cell is the target.

### 6.6 Search field
48 high, corner 4, `surfaceContainerLowest`, no outline, 16 text, icon 24. Matches use `tertiaryContainer` behind `onTertiaryContainer`, 2 side padding.

### 6.7 Page outline (camera)
Drawn in this order:
1. Casing: 7 dp, `foundCasing`, whole outline.
2. White: 2 dp, whole outline.
3. Progress: 4 dp `found`, length = `steadyProgress` of the outline.
4. Corners: 12 dp squares, white, 1.5 casing.

Locked: whole outline `found` 4 dp, corners `found`, fill `found` 12%. Miter joins, butt caps.
Progress starts at the top left corner and runs clockwise. In RTL it starts top right and runs anticlockwise. Use `PathMeasure.getSegment`. Positions come straight from `QuadStabilizer`; do not animate them again.

### 6.8 Shutter
112 x 72, corner 8, white, with a 2 dp `cameraInk` line 3 in from the edge. Pressed: scale 0.94, `press`. Capturing: stays at 0.94, no spinner. The shape is a sheet on its side, and it is wider than a round button.

### 6.9 Page stack (camera)
54 x 72. Empty: 1.5 dashed `outline`. With pages: last page, 1 dp white border, count on a white 26 dp square overlapping the top end by 10, titleSmall in ink. Tap opens Review at that page. It never moves or changes role.

### 6.10 Crop handles
Corner 18 dp square, white, 2 dp casing; `found` while dragged; touch radius 28. Edge handle 32 x 8 bar, white, turned to match the edge; touch radius 24. Frame 3 dp `found` over 7 dp casing. Outside is `cameraInk` at 62%.
**Loupe**: 144 square, 3 dp white border, 1.5 dp ink outside it, 2.4x zoom, 12 from the top corner on the *opposite side* from the finger. It changes side when the finger crosses the middle. It shows the frame lines and a 22 dp white cross. A fixed place is easier to watch than one that follows the finger.

### 6.11 Filter strip
Images 64 x 52, 10 apart, name centred 6 below. Items are at least 64 wide and grow with the name. Selected: 3 dp `primary` outline, name in 600. Leave 4 dp above so the outline is not clipped. `Role.RadioButton` with a selected state.

### 6.12 Export card
If the text is not ready when Share is tapped, a sheet appears: "Reading page 2 of 3", "The PDF will be searchable when this finishes.", a 6 dp bar, and the text button "Share now without text". When reading ends it goes straight to the share sheet. If the text is ready, this never appears.

### 6.13 Undo bar
56 high, 16 from the sides and 12 above the bottom bar, `inverseSurface`, corner 4. Undo is a 48 target in labelLarge. Stays 6 seconds, or longer if Android's accessibility timeout says so. Keep the files until it closes.

### 6.14 Dialog
340 max, `surfaceContainerLow`, corner 8, padding 24. Title headlineSmall, text bodyLarge. Buttons stacked, full width, 48 high, safe choice first and filled. Text fields: 56 high, 1.5 `outline`, 2 dp `primary` when focused, 2 dp `error` with a message below when wrong.

### 6.15 Sheet
`surfaceContainerLow`, top corners 8, 40 x 4 square handle in a 20 dp zone. Rows at least 64: icon 24, 20 gap, labelLarge title, bodySmall detail.

### 6.16 Switch, radio, segments, checkbox
Switch: 52 x 30, corner 4, square 18 thumb with corner 2. Off: 2 dp `outline`. On: `primary` with `onPrimary` thumb. Radio: 22 circle, 2 dp `outline`; on: 7 dp `primary` ring. Segments: 48 high, 1.5 `outline`, selected `primary`. Checkbox: 20, corner 2. In every case the whole row is the target, and the row carries the role.

---

## 7. Screens

### 7.1 Library: `01` to `05`, `26`

| Part | Height | Notes |
|---|---|---|
| Header colour starts at the top edge | | Runs under the status bar |
| Title row | 56 | Mark 26 and name on All; folder name and More in a folder; Settings at the end |
| Search | 48 | 16 at the sides |
| Tabs | 12 gap + 44 | Scrolls sideways, starts at 16 |
| Content | rest | 2 columns, `GridCells.Adaptive(156)`, gaps 16 across and 20 down |
| Bottom bar | 12 + 56 + inset | 1 dp top line, `surface`. Import 56 x 56, gap 8, Scan fills the rest |

Status bar icons: light on green and on all dark-theme folder colours; dark on light-theme folder colours.

Group by date: This week, Earlier in [month], then month names. Headings titleMedium, 16 above (24 after a group), 8 below. Sort by `createdAt`, newest first. The header scrolls away except for the tabs, and returns on scroll up.

Changing folder: header colour over `move`, grid crossfade over `quick`.

**Selection** (`05`): long press. Header becomes `surfaceContainerHighest`: Close, "2 selected", Select all, and "3 pages in total" where search was. The bottom bar becomes Share PDFs, Move, Delete. Delete acts at once with Undo.

**Empty** (`06`): header without search or tabs if there are no folders. Left-aligned text low on the screen, near the button, with a dashed page partly outlined in magenta. **Empty folder**: "Nothing in Rent yet", "Scan something, or move documents here." A scan started inside a folder is saved to that folder.

**Loading**: nothing for 150 ms, then placeholder blocks without shimmer. **Load error**: "The library could not be opened", with Try again.

### 7.2 Search: `07`
Opens when the field is tapped; title and tabs collapse and the keyboard opens. Rows: 56-wide page image at its own shape, title labelLarge, "Page 1 of 2, in Rent", and two lines of text with matches marked. Tapping opens the document at that page if the page is known. `SearchHit` has no page number today; until it does, show the date line instead.
Nothing found: see copy. Before typing: the library stays visible under the field.

### 7.3 Scanner: `08` to `15`, `30`

| Part | Height | Notes |
|---|---|---|
| Status bar | inset | `cameraInk` |
| Top bar | 56 | Close, space, Auto, Import, Light |
| Preview | width x 4/3 | 549 at 412 wide. Camera output set to 4:3 |
| Status line | 56 | headlineSmall, one message; one action at the end if needed |
| Modes | 48 | Text, 12 side padding, 3 dp `primary` line under the selected one. Scrolls if needed |
| Shutter row | at least 88 | Three columns: stack, shutter, Done (104 x 56) |
| Navigation bar | inset | |

Nothing sits over the preview except the outline and, for ID cards, the saved front.

**Short screens** (`30`): if less than 88 is left for the shutter row, shrink the top bar to 48 and the status line to 40, then crop the preview to the space left (centre crop). When a page corner falls outside the visible part, say "Move back a little" and do not auto-capture.
**Landscape**: preview on the start side, controls in a 240 column at the end.

| State | Outline | Status line |
|---|---|---|
| Searching | none | Point at a page |
| Searching for more than 5 s | none | No edges found. Tap the button to scan anyway |
| Tracking | white, magenta filling | Hold still |
| Locked, auto off | magenta | Ready |
| Capturing | magenta with fill | Got it (900 ms, after the file is saved) |
| Corner outside the view | white | Move back a little |
| Low light | white if found | Too dark to read, with "Light on" |
| Photo mode | none | Tap the button |
| Capture failed | none | That one did not save. Try again |
| Camera in use or missing | black preview | The camera is busy. Close other camera apps |

Low light: average brightness below about 50 of 255 for 8 frames in a row, cleared above 65. These numbers need tuning on real phones. No auto-capture in this state; the shutter still works. While the light is on, its button is white with an ink icon.

Announce the status line with `liveRegion = Polite`, at most once a second. Volume keys take a photo.

**Modes**

| Mode | Behaviour |
|---|---|
| Page (default) | A4, notes and receipts. Any proportion. Replaces Document |
| Book | One photo, two pages. Dashed white line with casing at the detected fold, otherwise the middle. In RTL the right page is first. Crop shows the fold as a fifth handle |
| ID card | Front, then "Now the back" with the front shown (120 x 76). Skip saves the front only. Both sides go on one A4 page at real size, 85.6 x 54 mm, 20 mm apart |
| Whiteboard | Whiteboard filter |
| Photo | No detection, no filter |

Book and ID card need new processing. **If either is not ready, leave it out. Do not show a mode that does nothing.** Without the two-sided flow, keep today's card detection and call it "Card".

**Leaving** with pages, by Close or Back: the dialog in `27`. With no pages: leave at once.
**No permission** (`15`): text low on the screen, Allow camera, and Use a photo instead. After a permanent refusal the button reads "Open settings". Ask Android for permission on first entry, as today.

### 7.4 Crop: `16`
Title only at the top. Photo at the camera preview's size and place, so the move from camera to crop does not jump. For another shape of photo, fit it inside with 16 at the sides. Tools (80 high): Find edges, Whole photo, Rotate, Undo. Then Cancel (128) and Use this crop.

- Find edges, working: icon replaced by a 20 dp progress ring, label unchanged. Nothing found: "No edges found. Drag the corners by hand."
- Invalid shape (crossed or tiny): frame turns white and Use this crop is disabled.
- Undo is disabled until something changes. Back equals Cancel.
- TalkBack: each corner is adjustable in 1% steps, with a description such as "Top left corner".

### 7.5 Review: `17` to `19`

| Part | Height |
|---|---|
| Top bar: Back, name with pencil, More | 56 |
| Page, next one showing by about 58 | rest |
| Page strip: 44 x 60 with numbers, then Add page | 82 |
| Crop, Rotate, Retake, Delete | 6 + 56 + 6 |
| Filters | 4 + 52 + 6 + 20 |
| Use for all pages | 48, hidden for one page |
| Save (112) and Share PDF | 12 + 56 + inset |

- **Name**: suggested automatically. Tap to edit in place with all text selected. An emptied name returns to the suggestion.
- **Save**: saves and opens the document. **Share PDF**: saves, then opens the share sheet over the document. Both are one tap.
- **Retake**: camera opens with "Retaking page 2" as the first status. The next photo replaces the page and returns here. The stack and Done are hidden.
- **Reorder**: long press lifts to 1.08 and others make room. TalkBack actions: Move earlier, Move later.
- **Use for all pages**: when ticked, the current filter goes to every page and stays linked until unticked.
- **Delete**: immediate, with Undo. Deleting the last page returns to the camera.
- **Back** returns to the camera and keeps the pages. More holds "Throw away this scan".
- **Page still processing**: show the original photo, with a 6 dp indeterminate bar along its bottom edge. Never a blank page or a spinner on top.
- **Save failed**: message in place of the filters: "Not saved. Your pages are still here." with Try again. If storage is full, say so.
- Below 700 dp height: hide filter thumbnails and keep names as a 48 dp row.

### 7.6 Document: `20` to `22`
Top bar 56: Back, name (labelLarge) over date, pages and folder (bodySmall), More with Rename, Move, Read text again, Delete. Pages scroll vertically, 24 at the sides, 16 between. "1 of 2" sits at the bottom end (`inverseSurface`, titleSmall) and hides 1.5 s after scrolling stops. Pinch and double tap zoom to 4x. This replaces the Pages and Text tabs.

Bottom bar: Text 92, Edit 92, Share PDF with a 48-wide "More ways to share" part. Edit opens the page most in view.

**Text sheet** (`21`): not modal, 42% high, above the bottom bar, draggable to full height. The page stays visible, and the text follows the page. Selectable. Direction is set per paragraph, so Arabic and Latin both read correctly.

| Text state | Shows |
|---|---|
| Waiting or reading | "Reading page 2 of 3" and a 6 dp bar |
| Failed | "Page 2 could not be read" and Try again |
| No text | "There is no text on this page" |
| Wrong script likely | Nothing automatic. "Read text again" asks: Latin or Arabic |

**Send or save sheet** (`22`): Share PDF, Save PDF to this phone, Share as images, Copy all text. After saving: undo-bar style message "PDF saved", with Open.

### 7.7 Edit page: `23`
Review layout without the strip and name. Title "Edit page 1", detail "The original photo is kept", and Reset, enabled after a change. Retake opens the camera for this page. Bottom: Cancel and Save changes. Leaving with changes asks "Leave without saving changes?".

### 7.8 Settings: `24`, `25`
Rows on the background, no cards. Headings titleMedium, 20 above. Rows at least 64, 20 at the sides. Order: Scanning, Text language, Appearance, about.

- **Start with the camera** (new, off): opens the scanner at launch. Back goes to the library.
- **Use wallpaper colours**: Android 12 and later, off by default. Changes primary, secondary and surface roles only. Tertiary, folder colours, the green header and the camera keep Scanni's values. Correct `onSurfaceVariant` if a wallpaper gives less than 4.5:1.

---

## 8. From opening the app to a finished PDF

Auto-capture on, one page, automatic name, system pickers counted as one tap.

| Goal | Today | 2.0 |
|---|---|---|
| Saved in Scanni | Scan, Review, Save, Save = **4** | Scan, Done, Save = **3** |
| PDF in Android's share sheet | + Export, PDF document = **6** | Scan, Done, Share PDF = **3** |
| PDF file on the phone | Scan, Review, Save, Save, Export, Save PDF to device, Save = **7** | Scan, Done, Save, More ways to share, Save PDF to this phone, Save = **6** |

"Start with the camera", or a launcher shortcut named Scan, removes one more, so sharing takes **2**. Extra pages cost nothing in either version. If auto-capture is off, add one per page.

The saving comes from three changes: no naming dialog, sharing directly from Review, and PDF as the button instead of a choice in a list.

---

## 9. Copy

British spelling in English ("colours"); change it if the store listing is American. Buttons say what happens. Errors say what happened, then what to do.

### New and changed strings

| Key | English | Arabic |
|---|---|---|
| library_search_hint | Search titles and text | ابحث في العناوين والنصوص |
| library_empty_title | Scan your first page | امسح صفحتك الأولى |
| library_empty_body | Lay it flat on something darker than the paper. Scanni finds the edges, straightens the page and reads the text, all on this phone. | ضع الورقة على سطح أغمق منها. يجد سكاني الحواف ويعدّل الصفحة ويقرأ النص، وكل ذلك على هذا الهاتف. |
| library_folder_empty_title | Nothing in %1$s yet | لا شيء في «%1$s» بعد |
| library_folder_empty_body | Scan something, or move documents here. | امسح شيئًا أو انقل مستندات إلى هنا. |
| library_no_results | Nothing contains “%1$s” | لا نتائج لـ «%1$s» |
| library_no_results_body | Check the spelling, or search one word at a time. Text is searchable only after Scanni has read the page. | تحقّق من الكتابة أو ابحث بكلمة واحدة. لا يظهر النص في البحث إلا بعد أن يقرأ سكاني الصفحة. |
| library_group_week | This week | هذا الأسبوع |
| library_group_month | Earlier in %1$s | سابقًا في %1$s |
| library_select_all | Select all | تحديد الكل |
| library_import | Import photos | استيراد صور |
| library_share_pdfs | Share PDFs | مشاركة ملفات PDF |
| library_load_failed | The library could not be opened | تعذّر فتح المكتبة |
| folder_name_taken | You already have a folder called %1$s. | لديك مجلد باسم «%1$s» بالفعل. |
| action_undo | Undo | تراجع |
| action_retry | Try again | إعادة المحاولة |
| undo_page_deleted | Page %1$d deleted | حُذفت الصفحة %1$d |
| scanner_mode_document | Page | صفحة |
| scanner_mode_book | Book | كتاب |
| scanner_mode_card | ID card | بطاقة |
| scanner_auto / scanner_manual | Auto / Manual | تلقائي / يدوي |
| scanner_hint_searching | Point at a page | وجّه الهاتف نحو صفحة |
| scanner_hint_not_found | No edges found. Tap the button to scan anyway | لم نجد الحواف. اضغط الزر للمسح |
| scanner_hint_hold_steady | Hold still | ثبّت الهاتف |
| scanner_hint_ready | Ready | جاهز |
| scanner_hint_captured | Got it | تم الالتقاط |
| scanner_hint_move_back | Move back a little | ابتعد قليلًا |
| scanner_hint_dark | Too dark to read | الإضاءة ضعيفة |
| scanner_light_on | Light on | تشغيل الضوء |
| scanner_hint_photo | Tap the button | اضغط الزر |
| scanner_hint_failed | That one did not save. Try again | لم تُحفظ الصورة. حاول مجددًا |
| scanner_hint_busy | The camera is busy. Close other camera apps | الكاميرا مشغولة. أغلق التطبيقات الأخرى التي تستخدمها |
| scanner_hint_card_back | Now the back | والآن الوجه الخلفي |
| scanner_card_front_saved | Front saved | حُفظ الوجه الأمامي |
| scanner_skip | Skip | تخطٍّ |
| scanner_hint_retaking | Retaking page %1$d | إعادة التقاط الصفحة %1$d |
| scanner_permission_title | Scanni needs the camera to scan | يحتاج سكاني إلى الكاميرا للمسح |
| scanner_permission_body | Photos stay on this phone. Scanni has no account and never uploads your pages. | تبقى الصور على هذا الهاتف. لا حساب في سكاني ولا يرفع صفحاتك أبدًا. |
| scanner_permission_settings | Open settings | فتح الإعدادات |
| scanner_use_photo | Use a photo instead | استخدام صورة بدلًا من ذلك |
| scan_leave_body | They have not been saved yet. | لم تُحفظ بعد. |
| scan_leave_keep | Keep the pages | الاحتفاظ بالصفحات |
| scan_leave_discard | Throw away | تجاهل |
| review_discard_menu | Throw away this scan | تجاهل هذا المسح |
| review_action_retake | Retake | إعادة الالتقاط |
| review_share_pdf | Share PDF | مشاركة PDF |
| review_saving_page | Saving page %1$d of %2$d | حفظ الصفحة %1$d من %2$d |
| review_save_failed | Not saved. Your pages are still here. | لم يُحفظ المستند. صفحاتك ما زالت هنا. |
| review_storage_full | Not enough space on this phone. | لا توجد مساحة كافية على هذا الهاتف. |
| review_processing | Straightening the page | جارٍ تعديل الصفحة |
| filter_auto | Clean | نقي |
| crop_title | Drag the corners to the page | اسحب الزوايا إلى حواف الصفحة |
| crop_detect | Find edges | كشف الحواف |
| crop_full_page | Whole photo | الصورة كاملة |
| crop_apply | Use this crop | اعتماد القص |
| crop_none_found | No edges found. Drag the corners by hand. | لم نجد الحواف. اسحب الزوايا بيدك. |
| document_page_of | %1$d of %2$d | %1$d من %2$d |
| document_text_title | Text on page %1$d | نص الصفحة %1$d |
| document_text_pending | Reading page %1$d of %2$d | قراءة الصفحة %1$d من %2$d |
| document_text_failed | Page %1$d could not be read | تعذّرت قراءة الصفحة %1$d |
| document_text_failed_body | The page itself is safe. Try again, or retake it in better light. | الصفحة نفسها محفوظة. حاول مجددًا أو أعد التقاطها في إضاءة أفضل. |
| document_text_empty | There is no text on this page | لا يوجد نص في هذه الصفحة |
| document_text_rerun | Read text again | إعادة قراءة النص |
| document_more_share | More ways to share | طرق أخرى للمشاركة |
| document_export | Send or save | إرسال أو حفظ |
| document_export_save_pdf | Save PDF to this phone | حفظ PDF على هذا الهاتف |
| document_export_save_pdf_desc | Choose a folder | اختر مجلدًا |
| document_export_images | Share as images | مشاركة كصور |
| document_pdf_saved | PDF saved | حُفظ ملف PDF |
| document_export_failed | The PDF could not be made. Try again. | تعذّر إنشاء ملف PDF. حاول مجددًا. |
| export_waiting_body | The PDF will be searchable when this finishes. | سيصبح النص في PDF قابلًا للبحث عند الانتهاء. |
| export_without_text | Share now without text | المشاركة الآن دون نص |
| edit_page_title | Edit page %1$d | تحرير الصفحة %1$d |
| edit_page_subtitle | The original photo is kept | الصورة الأصلية محفوظة |
| edit_reset | Reset | إعادة الضبط |
| edit_save | Save changes | حفظ التغييرات |
| edit_leave_title | Leave without saving changes? | الخروج دون حفظ التغييرات؟ |
| settings_auto_capture | Capture automatically | الالتقاط التلقائي |
| settings_auto_capture_desc | Takes the photo when the page is still | يلتقط الصورة عند ثبات الصفحة |
| settings_start_camera | Start with the camera | البدء بالكاميرا |
| settings_start_camera_desc | Open straight to scanning, not the library | فتح المسح مباشرة بدل المكتبة |
| settings_section_ocr | Text language | لغة النص |
| settings_ocr_latin | Latin alphabet | الأبجدية اللاتينية |
| settings_theme_system | System | النظام |
| settings_dynamic_color | Use wallpaper colours | استخدام ألوان الخلفية |
| settings_dynamic_color_desc | Buttons and backgrounds follow your wallpaper | تتبع الأزرار والخلفيات ألوان خلفية شاشتك |
| settings_about_blurb | Everything stays on this phone. No account, no cloud. | كل شيء يبقى على هذا الهاتف. لا حساب ولا سحابة. |

Unlisted strings stay as they are.

### Plurals

Arabic needs all six forms. Shown as one / two / few / many / other; `zero` uses the `other` text.

| Key | English one / other | Arabic |
|---|---|---|
| library_page_count | %d page / %d pages | صفحة واحدة / صفحتان / %d صفحات / %d صفحة / %d صفحة |
| library_result_count | %d document / %d documents | مستند واحد / مستندان / %d مستندات / %d مستندًا / %d مستند |
| scan_leave_title | Throw away %d page? / Throw away %d pages? | تجاهل صفحة واحدة؟ / تجاهل صفحتين؟ / تجاهل %d صفحات؟ / تجاهل %d صفحة؟ / تجاهل %d صفحة؟ |
| review_filter_all | other: Use for all %d pages | two: تطبيق على الصفحتين · few: تطبيق على كل الصفحات (%d) · many and other: same as few |
| undo_documents_deleted | %d document deleted / %d documents deleted | حُذف مستند واحد / حُذف مستندان / حُذفت %d مستندات / حُذف %d مستندًا / حُذف %d مستند |

Dates and digits come from the device locale (`DateFormat.getBestDateTimePattern`), not a fixed pattern. The Arabic mockups show Moroccan month names and Western digits.

---

## 10. Build notes

```kotlin
val Kufam = FontFamily(Font(R.font.kufam_bold, FontWeight.Bold))
val Readex = FontFamily(
    Font(R.font.readex_pro_regular, FontWeight.Normal),
    Font(R.font.readex_pro_semibold, FontWeight.SemiBold),
)
val MainActionShape = CutCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomEnd = 18.dp, bottomStart = 0.dp)
val FolderTabShape  = CutCornerShape(topStart = 0.dp, topEnd = 12.dp, bottomEnd = 0.dp, bottomStart = 0.dp)

// Page outline progress. Corners are TL, TR, BR, BL.
val order = if (rtl) listOf(1, 0, 3, 2) else listOf(0, 1, 2, 3)
val measure = PathMeasure().apply { setPath(path, forceClosed = true) }
val done = Path()
measure.getSegment(0f, measure.length * steadyProgress, done, startWithMoveTo = true)
```

- The main button's cut has square top corners. A 4 dp radius on the others needs a custom `GenericShape`; square is acceptable.
- Main button: draw the triangle in a parent `Box`, since the clipped button cannot draw outside its shape.
- Order: theme and fonts, logo, library, scanner, review, document, crop, settings. The four critical bugs in section 1 do not depend on the visual work.
- Needs new logic: retake in place, filter for all, undo with delayed file deletion, export that waits for text, brightness from the analyser, start with camera, folder colour, share several PDFs, the Book and ID card flows.
- `.claude/skills/scanni-design-language`, `-camera-ux` and `-motion` describe the old look (pills, tertiary = success, white flash, shutter ring) and should be updated.

**Check on a phone**: outline on a white desk in daylight; 200% font size; TalkBack through one scan; Arabic page reorder; Back with unsaved pages; three-button navigation; a 360 x 640 screen.

---

## 11. Open points

1. **Arabic copy** is written to final standard but has not been read by a native speaker. Kufam's Arabic headings are stylised, and their legibility deserves the same check.
2. **Persian and extra letters**: Readex Pro lacks پ, چ and گ. Android substitutes a system font. Kufam has them.
3. **Low-light thresholds** and the 5-second hint delay are starting values.
4. The outline colours were checked by calculation and on rendered scenes, not through a real camera.
5. Book mode, landscape, the empty folder and the move-to-folder sheet are specified here but have no mockup.
6. Colour names of folders are not shown in the interface; the folder name always carries the meaning.

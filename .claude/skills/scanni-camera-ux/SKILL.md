---
name: scanni-camera-ux
description: Camera-first UX rules for Scanni's scanner screen — outline legibility, status line, auto-capture etiquette, control layout. Use when touching anything in ui/scanner or the live detection overlay so capturing stays fast, calm and trustworthy.
---

# Scanni camera UX

Full spec: `docs/design/DESIGN.md` 6.7 to 6.10 and 7.3.

## Layout

- `cameraInk` everywhere outside the picture. The preview is 3:4 at full width,
  the same shape as the photo, so what you see is what is saved.
- Nothing sits on the picture except the page outline. Close, Auto, Import and
  Light are above it; status line, modes and shutter are below.
- Controls keep their size on short phones. The picture gives way.

## Outline (`OutlineOverlay`)

- Dark casing under everything: magenta or white alone disappears on light wood.
- White while tracking. Magenta (`ScanniColors.found`) runs round the edge as the
  page stays still and closes when the photo is taken.
- Positions come from `QuadStabilizer`, already smoothed. Do not animate them.
- Read the outline state only in the draw phase; it changes every frame.

## Status line

- One message, one place, at most one action ("Light on").
- Say what to do, not what the software does: "Move back a little".
- It is a polite live region, so TalkBack users get the same guidance.

## Automatic capture

- Fires only when the page is still, sharp, bright enough, fully in view and the
  detector is sure (`Detection.isSure`). When unsure, show "Ready" and wait.
- The same page is never taken twice: `markCaptured` waits for a different page.
- The shutter and the volume keys always work, whatever the detector thinks.
- One haptic per saved photo. No white flash, no haptic on lock.
- The next page can be captured as soon as the file is saved. Anything slower
  belongs in `PageIntake`, in the background.

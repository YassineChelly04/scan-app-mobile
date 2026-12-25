---
name: scanni-motion
description: Motion, animation and haptic feedback rules for Scanni's Compose UI. Use when adding or changing any UI interaction, transition, list mutation or camera feedback so the app feels alive but never sluggish.
---

# Scanni motion and feedback

Motion shows what just happened. It is never decoration and never makes people wait.

## Durations

Only the specs in `ui/theme/Motion.kt`: `press` 90 ms, `quick` 160, `move` 240,
`land` 320, `exit` 160. No springs, no overshoot, nothing longer.

## Where it is used

- `press`: buttons, shutter, checkbox.
- `quick`: small swaps, items changing place in the page strip.
- `move`: header colour when the folder changes, text panel, navigation in.
- `land`: the captured page shrinking onto the stack. The one memorable moment.
- `exit`: anything leaving.
- Lists use `Modifier.animateItem()`.
- The live page outline is already smoothed by `QuadStabilizer`. Never add to it.

## Haptics

- Photo saved: `CONFIRM`, once.
- Long press that starts selecting or reordering: `LongPress`.
- A crop corner reaching the detected corner: `TextHandleMove`.
- Nothing on ordinary taps, scrolling or page lock.

## Don'ts

- No loops except progress that has no known end.
- No blank or spinner over a page: keep the last picture until the next is ready.
- No delays before an action takes effect.

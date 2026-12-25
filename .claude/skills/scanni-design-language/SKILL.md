---
name: scanni-design-language
description: Scanni's visual design system — print and stationery look, colour roles, type, shape and layout rules. Use whenever creating or modifying any Compose UI in this repo so screens stay coherent and recognisably Scanni.
---

# Scanni design language

Print and stationery: a green cutting mat, coloured card folders, white sheets,
one magenta marker. Full spec, contrast values and mockups: `docs/design/`.

## Colour

- Use `MaterialTheme.colorScheme` roles. Fixed colours live in `ScanniColors`,
  never in a screen.
- `primary` (green): the main action and selection.
- `tertiary` and `ScanniColors.found` (magenta): "Scanni found this", meaning the
  page outline, search matches, check the crop. Never a button or a selection.
- Folder colours identify a folder and always appear with its name.
- Camera and crop screens use `CameraTheme`, dark in both themes.
- Wallpaper colours are optional and never change magenta, red or folders.

## Type

- Kufam Bold for titles, section headings, status and counters. Readex Pro for
  everything else, including names people typed.
- Use `MaterialTheme.typography`. No letter spacing: it breaks joined Arabic.
- No all-caps labels, no text smaller than 12 sp.

## Shape and layout

- 4 dp corners on controls, 8 dp on sheets and dialogs, square paper. No pills.
- Scans keep their own proportions. Never crop one into a card.
- No cards around rows, no shadows in the page. Separate with space, then a line.
- Main actions sit at the bottom in `BottomBar`, one `MainButton` per screen.
- Icons are `Icons.Sharp`, with a word unless everyone knows the symbol.

## Shared parts (`ui/common`)

`MainButton`, `QuietButton`, `TextAction`, `IconAction`, `ToolAction`,
`BottomBar`, `UndoBar`, `KeepOrLoseDialog`, `NameDialog`, `Sheet`, `SheetRow`,
`FilterStrip`, `PageImage`, `MoveSheet`. Extend these before adding another.

## Behaviour

- Deleting acts at once and offers Undo. Ask first only when work would be lost
  for good, with the safe choice first and filled.
- Buttons say what happens ("Share PDF"). Errors say what happened, then what to do.

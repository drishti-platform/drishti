<!--
  Drishti Elements

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY.

  This file is the proprietary property of Ashutosh Sinha.
  Copying, use, modification or distribution of this file, via any medium,
  is not permitted except with the express prior written permission of the
  copyright holder.

  See the LICENSE file in the root of this repository.
-->
# Accessibility and keyboard

The components are built to be used without a mouse and with a screen reader. This page says what they do for you, what is left to you, and
how to check. The statement of what has been tested in which browsers is in the [policy](../POLICY.md).

## What the components do

- Real elements first: buttons are `<button>`, fields have labels, tables are tables.
- One Tab stop per composite (a grid, a list, a tab row); arrows move inside it.
- Dialogs and drawers keep focus inside while open and give it back when closed.
- Changes a sighted reader sees at a glance (a filter removed, a page turned) are announced through a polite live region.
- Colour is never the only sign: bars, diffs and statuses carry words or marks too.
- Themes are built for readable contrast, forced-colours mode is honoured, and animation stops under `prefers-reduced-motion`.

## What you must do

- **Name every control.** Set `label` (or `aria-label`) on inputs, grids, tab rows and lists. A grid without one uses its `title`.
- **Give a host element a height** so scrolling areas stay in view at 200% zoom.
- **Keep contrast** if you override colour tokens (4.5:1 for text).
- **Say errors in words.** Forms do; your own messages should.
- **Do not take keys away.** If you add page shortcuts, register them with the [key registry](../api/drishti-keys.md), which refuses two claims of one chord.

## Grid keys

| Keys | What they do |
|---|---|
| Arrows, Ctrl+Arrows | one cell; to the edge |
| Home, End, Ctrl+Home, Ctrl+End | first or last column; first or last cell |
| Page Up, Page Down | a page of rows |
| Tab, Shift+Tab | next or previous cell |
| Shift+Arrows | stretch the selected range |
| Space, Shift+Space, Ctrl+A | toggle the row or open a group; select the row; select all |
| Right, Left on a group row | open, close (Shift+Right opens everything below) |
| Enter, F2 | edit a cell, or open a group, link or explanation |
| Escape | clear the range, or leave editing |
| Ctrl+C, Ctrl+Z | copy; undo the last edit |
| Alt+Down, Alt+Up | open, close the row's detail panel |

## Input keys

| Component | Keys |
|---|---|
| Button, switch | Enter, Space |
| Select | Down, Up, Enter, Space open; type to jump; Enter picks; Escape closes |
| Multi-select, combobox | arrows move; Enter picks; Escape closes |
| Date | arrows move by day and week; Page Up/Down by month (Shift: year); Home/End week; Enter picks |
| Tree picker, navigator list | Up/Down move; Right/Left open and close; Enter picks |
| Tabs | arrows move; Home/End first and last; with `manual`, Enter opens |
| Split pane | arrows resize; Home/End smallest and largest; Enter restores |

## Check your page

1. Unplug the mouse: reach and operate everything with Tab, the arrows, Enter and Escape, and see where focus is.
2. Turn on a screen reader and listen to the name of each control.
3. Zoom to 200% and try a forced-colours (high contrast) setting.
4. The gallery runs a keyboard and ARIA smoke check on every example and shows the result beside it; compare your page with the example you copied.

A smoke check finds missing names and roles. It does not replace testing with the assistive technology your readers use.

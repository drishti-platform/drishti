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
# Keyboard and accessibility

```example a11y-roving
```

The grid is a single tab stop with the ARIA grid role; the keys are the same in every layout:

| Keys | What they do |
|---|---|
| Arrows, Ctrl+Arrows | one cell; to the edge |
| Home, End, Ctrl+Home, Ctrl+End | first or last column; first or last cell |
| PageUp, PageDown | a page of rows |
| Tab, Shift+Tab | next or previous cell |
| Shift+Arrows | stretch the selected range |
| Space, Shift+Space, Ctrl+A | toggle the row (or open a group); select the row; select all |
| Right, Left on a group row | open, close (Shift+Right opens everything below) |
| Enter, F2 | edit an editable cell, or open a group, a link or an explanation |
| Escape | clear the range, or leave editing |
| Ctrl+C, Ctrl+Z | copy the range or cell; undo the last edit |
| Alt+Down, Alt+Up | open or close the row's detail panel |

- `label` names the grid for a screen reader (default: its `title`).
- Every label the grid shows goes through the words hook, so a page can give it another language; `dir: 'rtl'` lays it out right to left.
- `findInGrid: true` adds Ctrl+F to find text among the rows shown.
- What has been tested, and how, is stated in [POLICY.md](../POLICY.md#browsers); the accessibility statement of the components is in
  `docs/ACCESSIBILITY.md`, and the further inputs in `docs/api/drishti-inputs-more.md`.

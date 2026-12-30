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
# Themes and look

```example theme-contrast
```

```js
Drishti.theme.set('light');                       // one of the themes in themes/drishti-themes.json
Drishti.theme.themes();                           // [{ name, scheme }]
```

- Elements owns the theme switch: a page includes `themes/drishti-theme-boot.js` in its head for the first paint and calls `Drishti.theme.set`;
  it never writes `data-theme` itself ([Theming](../topics/theming.md)).
- Every colour, space and radius is a design token (`--d-accent` and the others): override a token after the token sheet to brand all
  components at once.
- One grid's own look: the `theme` option (`spacing`, `fontSize`, `rowLine`, `columnLine`, `stripe`, `hover`, `accent` and more),
  `density` and `rowHeight`.
- A cell's look from its data: `cellRules: [{ when, class }]` and `rowRules`, `cellClass`, `cellStyle` (colour, background, weight), `chips`
  for a status word, `conditionalFormats` for colour scales and data bars.

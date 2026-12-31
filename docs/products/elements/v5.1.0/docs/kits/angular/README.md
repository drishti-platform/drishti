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
# Angular starter

The desk picker and the grid of trades as a standalone Angular component ([app.component.ts](src/app.component.ts)) with the Angular kit's
typed directives: each Elements tag takes its attributes and properties as inputs and its events as outputs, with no `CUSTOM_ELEMENTS_SCHEMA`.

1. `python3 tools/elements/cli.py pack --libs grid-view,inputs-core --out src/assets/drishti`, and load the two files in `index.html`
   (`<link rel="stylesheet" href="assets/drishti/drishti-elements.css">`, `<script src="assets/drishti/drishti-elements.js"></script>`).
2. `npm install ./drishti-elements-<version>.tgz` beside the application's own Angular (16 and later).
3. Import the directives a component uses from `@drishti/elements/kits/angular` (or `DRISHTI_ELEMENTS`, all of them); with strict templates
   every binding is checked against the element's types ([KITS.md](../../KITS.md#angular)).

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
# Vue 3 starter

The React starter's page in Vue 3 with TypeScript: a desk picker and a grid of trades, bound through the Vue kit.

1. `python3 tools/elements/cli.py pack --libs grid-view,inputs-core --out public/drishti`
2. `npm install ./drishti-elements-<version>.tgz vue`
3. Build and serve with the application's own tool; [index.html](index.html) loads the packed file, [src/main.ts](src/main.ts) registers the kit's
   components and [src/App.ts](src/App.ts) is the page (a render function, so it needs no template compiler; the same page in a template is in
   [KITS.md](../../KITS.md#vue-3)).

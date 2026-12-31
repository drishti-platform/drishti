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
# Svelte starter

The desk picker and the grid of trades as a Svelte 5 component, with the Svelte kit's typed components ([App.svelte](src/App.svelte)).
Each component binds its element by the binding rules ([KITS.md](../../KITS.md#the-binding-rules)); a Svelte 4 page uses the kit's action on
the tag instead ([KITS.md](../../KITS.md#svelte)).

1. `python3 tools/elements/cli.py pack --libs grid-view,inputs-core --out public/drishti`, and load the two files in the page.
2. `npm install ./drishti-elements-<version>.tgz` beside the application's own `svelte` (5 and later).
3. Build with the application's own Svelte tool: its bundler plugin compiles the kit's components (the entry's `svelte` export condition).
   `svelte-check` checks every prop against the types of `@drishti/elements/kits/svelte`.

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
# React starter

A desk picker and a grid of trades in React with TypeScript, bound through the React kit. The page loads the elements from the packed file and
imports only the kit.

1. Make the packed file beside the page (from the release tree or this repository):
   `python3 tools/elements/cli.py pack --libs grid-view,inputs-core --out public/drishti`
2. Install the package from the release zip and the application's own React:
   `npm install ./drishti-elements-<version>.tgz react react-dom` (with `@types/react` and `@types/react-dom` for TypeScript).
3. Build and serve with the application's own tool; [index.html](index.html) loads the packed file, [src/main.tsx](src/main.tsx) starts
   React and [src/App.tsx](src/App.tsx) is the page.

The types come from `@drishti/elements/kits/react`: each component's props, its element type for the ref, and `HTMLElementTagNameMap`.

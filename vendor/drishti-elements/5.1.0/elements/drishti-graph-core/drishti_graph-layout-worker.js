/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY.
 *
 * This file is the proprietary property of Ashutosh Sinha.
 * Copying, use, modification or distribution of this file, via any medium,
 * is not permitted except with the express prior written permission of the
 * copyright holder.
 *
 * See the LICENSE file in the root of this repository.
 */
/* The graph's layout worker (a module worker): runs the layouts off the page's thread, so a large graph does not freeze the screen. The
   same functions the page uses without a worker (solveLayout of src/drishti_graph-layout-solve.js, which imports the layouts and nothing
   else). Messages in: {id, name, nodes, edges, options} or, from the page, {id, name, options, wire} (typed arrays, transferred); out: {id, ok, positions: [[id, x, y]...], frames} or {id, ok: false, error}.
   Started by LayoutClient (src/drishti_graph-layout-client.js). A page's policy needs worker-src 'self'. */
import { solveLayout } from './src/drishti_graph-layout-solve.js';

self.onmessage = (e) => {
  const m = e.data;
  try { const r = solveLayout(m); self.postMessage(r, r.xy ? [r.xy.buffer] : []); } catch (err) { self.postMessage({ id: m.id, ok: false, error: String((err && err.message) || err) }); }
};

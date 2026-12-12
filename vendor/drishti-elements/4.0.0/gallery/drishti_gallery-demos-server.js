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
/* The gallery's demo of the server-side row model, second form (drishti-grid-server): a source of made-up trades answers blocks as a server would (grouped
   by desk, by currency), the model keeps each block as a frame, reads a small level whole, and carries select-all as "all except". */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const DESKS = ['Rates', 'FX', 'Credit', 'Equities'], CCYS = ['USD', 'EUR', 'GBP'];
  const ROWS = Array.from({ length: 240 }, (_, i) => ({ id: 'T-' + (1000 + i), desk: DESKS[i % 4], ccy: CCYS[Math.floor(i / 4) % 3], qty: (i * 37) % 500 }));
  const fn = (spec) => Object.assign({ kind: 'function', ag: false, keys: [], events: [], sutra: () => null, types: [] }, spec);

  demos.push(fn({
    id: 'server-blocks', library: 'drishti-grid-server', title: 'Server-side rows as frame slices', about: 'drishti_server-blocks.js',
    summary: 'Blocks held as frames, a small level read whole and sorted here, select-all carried as "all except": deselect two rows and the state says "all except 2" while most rows are not loaded.',
    extra: [{ name: 'fullBelow', control: { kind: 'select', values: ['0', '100', '2000'] }, desc: 'The most rows a level may have to be read whole (0: every level stays partial).' }],
    values: { fullBelow: '2000' }, examples: [{ title: 'Small levels read whole', values: {} }, { title: 'Every level partial', values: { fullBelow: '0' } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, h = ctx.h, S = ctx.E.grid_server, G = ctx.E.grid_model;
      const m = new S.BlockServerRowModel({ datasource: G.memoryDatasource(ROWS), blockSize: 50, fullBelow: +values.fullBelow });
      const box = h(doc, 'div', { class: 'demo-server-blocks' }, [h(doc, 'p', { text: 'Loading...' })]);
      host.appendChild(box);
      const ready = m.ensureRange(0, 59).then(() => {
        m.selectAll();
        m.setSelected(ROWS[3].id, false);
        m.setSelected(ROWS[200].id, false);
        const s = m.selectionState();
        box.replaceChildren(h(doc, 'p', { text: 'Selection: ' + s.label + ' (' + s.count + ' of ' + m.rowCount() + ' rows). The first level is ' + (m.isFull([]) ? 'read whole.' : 'partial: ' + m.cacheStats().blocks + ' blocks held.') }));
      });
      return { target: box, element: box, ready: ready, destroy: () => box.remove() };
    },
    code: () => ({ js: "import { memoryDatasource } from '/elements/drishti-grid-model/src/drishti_index.js';\nimport { BlockServerRowModel } from '/elements/drishti-grid-server/src/drishti_index.js';\n\nconst model = new BlockServerRowModel({ datasource: serverSideSource('/api/v1/pivot/blocks', { source: 'trade' }), blockSize: 100, fullBelow: 2000 });\nmodel.selectAll();\nmodel.setSelected('T-1003', false);\nmodel.selectionState().label;   // 'all except 1'" })
  }));
}(typeof window !== 'undefined' ? window : globalThis));

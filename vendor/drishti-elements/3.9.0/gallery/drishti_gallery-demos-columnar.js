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
/* The gallery's demos of the columnar libraries: the column vectors and their kernels (drishti-data-core: the bytes a table of text and numbers
   takes by column, a filter as a bitmap, a sort as an index) and a grid whose rows are held by column (drishti-grid-columnar: no object per row).
   The rows are made up by a seeded generator, the same on every load. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  const DESKS = ['Rates', 'FX', 'Credit', 'Equities', 'Commodities'], CCYS = ['USD', 'EUR', 'GBP', 'JPY', 'CHF'], STATUS = ['live', 'pending', 'matured'];
  const rng = (seed) => () => { seed = (seed + 0x6d2b79f5) | 0; let t = Math.imul(seed ^ (seed >>> 15), 1 | seed); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };

  /** The made-up rows as a ColumnTable of the library (columns written one by one: the rows are never made as objects). */
  function table(E, n) {
    const r = rng(20261205), D = E.data_core, id = new Array(n), desk = new Array(n), ccy = new Array(n), status = new Array(n), mtm = new Float64Array(n), qty = new Float64Array(n);
    for (let i = 0; i < n; i++) {
      id[i] = 'T-' + (100000 + i); desk[i] = DESKS[Math.floor(r() * DESKS.length)]; ccy[i] = CCYS[Math.floor(r() * CCYS.length)]; status[i] = STATUS[Math.floor(r() * STATUS.length)];
      mtm[i] = Math.round((r() - 0.45) * 2000000) / 100; qty[i] = Math.floor(r() * 500) * 10;
    }
    return new D.ColumnTable(['id', 'desk', 'ccy', 'status', 'mtm', 'qty'], [D.vectorOf((i) => id[i], n), D.vectorOf((i) => desk[i], n), D.vectorOf((i) => ccy[i], n), D.vectorOf((i) => status[i], n),
      new D.NumberVector(mtm), new D.NumberVector(qty)]);
  }
  const kb = (b) => (b / 1024 >= 1024 ? (b / 1048576).toFixed(1) + ' MB' : Math.round(b / 1024) + ' KB');
  const COLUMNS = [{ field: 'id', header: 'Trade', width: 110 }, { field: 'desk', header: 'Desk', width: 110 }, { field: 'ccy', header: 'Ccy', width: 70 }, { field: 'status', header: 'Status', width: 90 },
    { field: 'mtm', header: 'MTM', type: 'number', width: 110, aggFunc: 'sum' }, { field: 'qty', header: 'Qty', type: 'number', width: 90, aggFunc: 'sum' }];

  const fn = (spec) => Object.assign({ kind: 'function', ag: false, keys: [], events: [], sutra: () => null, types: [] }, spec);

  demos.push(fn({
    id: 'columnar-data', library: 'drishti-data', typesFrom: 'drishti-data-core', title: 'Column vectors and kernels', about: 'drishti_kernels.js',
    summary: 'A table held by column: numbers as a typed array, words as one code per row into the list of distinct words. A filter is a bitmap (a word column is tested once per distinct word, not once per row) and a sort is an index over one typed key per column; the data is never moved. The page shows what each column holds and what a filter and a sort found.',
    extra: [{ name: 'rows', control: { kind: 'select', values: ['10000', '100000', '1000000'] }, desc: 'Made-up trades held by column.' },
      { name: 'desk', control: { kind: 'select', values: DESKS }, desc: 'The desk the filter keeps.' }],
    values: { rows: '100000', desk: 'Rates' }, examples: [{ title: '100,000 rows, the Rates desk', values: {} }, { title: 'A million rows', values: { rows: '1000000', desk: 'FX' } }],
    mount: function (host, values, ctx) {
      const E = ctx.E, D = E.data_core, doc = host.ownerDocument, h = ctx.h, n = +values.rows || 100000;
      const t = ctx.memo('columnar:' + n, () => table(E, n));
      const t0 = performance.now(), bits = D.columnBits(t.vector('desk'), (v) => v === values.desk), kept = bits.toIndex(), t1 = performance.now();
      const keys = D.sortKeyOf(t.vector('mtm'), (a, b) => a - b), order = D.sortIndex(kept.slice(), [keys], [-1]), t2 = performance.now();
      const rows = t.names.map((name) => { const v = t.vector(name); return h(doc, 'tr', {}, [h(doc, 'td', { text: name }), h(doc, 'td', { text: v.kind }), h(doc, 'td', { text: v.kind === 'text' ? String(v.dict.length) + ' distinct words' : '' }), h(doc, 'td', { text: kb(v.bytes()) })]); });
      const box = h(doc, 'div', { attrs: { role: 'group', 'aria-label': 'Columnar kernels' } }, [
        h(doc, 'p', { text: n.toLocaleString('en') + ' rows held by column: ' + kb(t.bytes()) + ' in all, no object per row.' }),
        h(doc, 'table', { attrs: { 'aria-label': 'The columns' } }, [h(doc, 'thead', {}, [h(doc, 'tr', {}, ['Column', 'Vector', 'Words', 'Bytes'].map((x) => h(doc, 'th', { text: x, attrs: { scope: 'col' } })))]), h(doc, 'tbody', {}, rows)]),
        h(doc, 'p', { text: 'Filter desk = ' + values.desk + ': ' + kept.length.toLocaleString('en') + ' rows, as a bitmap of ' + kb(bits.words.byteLength) + ', in ' + (t1 - t0).toFixed(1) + ' ms.' }),
        h(doc, 'p', { text: 'Sorted by MTM, largest first: the best row is ' + t.value('id', order[0]) + ' (' + t.value('mtm', order[0]) + '), in ' + (t2 - t1).toFixed(1) + ' ms.' })]);
      host.appendChild(box);
      return { target: box, element: box, ready: Promise.resolve(), destroy: () => box.remove() };
    },
    code: (values) => ({ js: "import { ColumnTable, columnBits, sortKeyOf, sortIndex } from '/elements/drishti-data-core/src/drishti_index.js';\n\nconst table = ColumnTable.fromRows(rows);        // or ColumnTable.fromFrame(frame) for an Arrow frame\nconst bits = columnBits(table.vector('desk'), (v) => v === '" + values.desk + "');\nconst kept = bits.toIndex();                     // the numbers of the rows that pass\nconst keys = sortKeyOf(table.vector('mtm'), (a, b) => a - b);\nconst order = sortIndex(kept.slice(), [keys], [-1]);   // the rows, largest first; the data is not moved", element: '<!-- a function of drishti-data-columnar: no element -->' })
  }));

  demos.push(fn({
    id: 'columnar-rows', library: 'drishti-grid-columnar', title: 'Columnar row model', about: 'drishti_columnar-rows.js',
    summary: 'The grid over rows held by column (rowModel: \'columnar\' with a table): sorting, filtering and groups give the answers of the client model on the same rows, and the grid draws a small view of each row in sight, never a million objects.',
    extra: [{ name: 'rows', control: { kind: 'select', values: ['10000', '100000', '1000000'] }, desc: 'Made-up trades held by column.' }],
    values: { rows: '100000' }, examples: [{ title: '100,000 rows', values: {} }, { title: 'A million rows', values: { rows: '1000000' } }],
    mount: function (host, values, ctx) {
      const E = ctx.E, doc = host.ownerDocument, h = ctx.h, n = +values.rows || 100000;
      const t = ctx.memo('columnar:' + n, () => table(E, n));
      const note = h(doc, 'p', { text: n.toLocaleString('en') + ' rows, ' + kb(t.bytes()) + ' held by column.' });
      const g = doc.createElement('drishti-grid');
      g.style.height = '420px';
      host.append(note, g);
      g.options = { columns: COLUMNS, rowModel: 'columnar', table: t, idField: 'id', title: 'Trades (held by column)', layout: 'terminal', density: 'compact', checkboxes: false };
      return { target: g, element: g, ready: Promise.resolve(), destroy: () => { g.grid.destroy(); g.remove(); note.remove(); } };
    },
    code: () => ({ js: "import { ColumnTable } from '/elements/drishti-data-core/src/drishti_index.js';\nimport '/elements/drishti-grid-columnar/src/drishti_index.js';   // registers the row model \"columnar\"\n\nconst table = ColumnTable.fromRows(rows);   // or ColumnTable.fromFrame(frame) for an Arrow frame\ngrid.options = { columns, rowModel: 'columnar', table, idField: 'id' };", element: '<drishti-grid></drishti-grid>' })
  }));
}(typeof window !== 'undefined' ? window : globalThis));

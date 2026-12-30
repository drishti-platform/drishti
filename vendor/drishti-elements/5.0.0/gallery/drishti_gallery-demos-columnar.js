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
/* The gallery's demos of the columnar data and row model (drishti-data-core, drishti-grid-columnar). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const dataset = (name, spec) => GAL.dataset && GAL.dataset(name, spec);

  dataset('columnar-trades', { words: '100,000 invented trades held by column (your own ColumnTable or an Arrow frame)',
    make: (G) => {
      const D = G.E.data_core, n = 100000, desks = ['Rates', 'FX', 'Credit', 'Equities', 'Commodities'], ccys = ['USD', 'EUR', 'GBP', 'JPY', 'CHF'];
      let seed = 20261205;
      const next = () => { seed = (seed * 16807) % 2147483647; return seed / 2147483647; };
      const id = new Array(n), desk = new Array(n), ccy = new Array(n), mtm = new Float64Array(n);
      for (let i = 0; i < n; i++) { id[i] = 'T-' + (100000 + i); desk[i] = desks[Math.floor(next() * 5)]; ccy[i] = ccys[Math.floor(next() * 5)]; mtm[i] = Math.round((next() - 0.45) * 2000000) / 100; }
      return new D.ColumnTable(['id', 'desk', 'ccy', 'mtm'], [D.vectorOf((i) => id[i], n), D.vectorOf((i) => desk[i], n), D.vectorOf((i) => ccy[i], n), new D.NumberVector(mtm)]);
    } });

  demos.push({ id: 'columnar-data', library: 'drishti-data-core', title: 'Column vectors and kernels', about: 'drishti_kernels.js', types: [],
    summary: 'A table held by column: numbers as a typed array, words as one code per row. A filter is a bitmap and a sort is an index over one typed key per column; the data is never moved.',
    examples: [{ id: 'columnar-kernels', title: 'Filter and sort 100,000 rows', words: 'Keep one desk, sort it by MTM and read the best row.', height: 240,
      data: ['columnar-trades'], component: 'drishti-data-core#ColumnTable',
      create: function (host, data) {
        const D = Drishti.elements.data_core;
        const table = data.columnarTrades;
        const kept = D.columnBits(table.vector('desk'), function (v) { return v === 'Rates'; }).toIndex();
        const keys = D.sortKeyOf(table.vector('mtm'), function (a, b) { return a - b; });
        const order = D.sortIndex(kept.slice(), [keys], [-1]);
        const out = document.createElement('p');
        out.textContent = kept.length.toLocaleString('en') + ' Rates trades; the largest MTM is ' + table.value('mtm', order[0]) + ' on ' + table.value('id', order[0]);
        host.appendChild(out);
        return { destroy: function () { out.remove(); } };
      } }] });

  demos.push({ id: 'columnar-rows', library: 'drishti-grid-columnar', title: 'Columnar row model', about: 'drishti_columnar-rows.js', types: [],
    summary: 'The grid over rows held by column (rowModel \'columnar\'): sorting, filtering and groups give the same answers as for plain objects, and only the rows in sight are ever made.',
    examples: [{ id: 'columnar-grid', title: 'A grid over 100,000 rows', words: 'Give rowModel \'columnar\' a table and the field that names a row. Give the grid a height, so that only the rows in sight are drawn.', height: 460, data: ['columnar-trades'],
      component: 'drishti-grid-view#Grid',
      create: function (host, data) {
        const box = document.createElement('div');
        box.style.height = '440px';
        host.appendChild(box);
        const grid = new Drishti.elements.grid_view.Grid(box, { rowModel: 'columnar', table: data.columnarTrades, idField: 'id', title: 'Trades (held by column)', layout: 'terminal', density: 'compact',
          columns: [{ field: 'id', header: 'Trade', width: 120 }, { field: 'desk', header: 'Desk' }, { field: 'ccy', header: 'Ccy' }, { field: 'mtm', header: 'MTM', type: 'number', agg: 'sum' }] });
        return { destroy: function () { grid.destroy(); box.remove(); } };
      } }] });
}(typeof window !== 'undefined' ? window : globalThis));

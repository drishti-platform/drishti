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
/* The gallery's demos of the grid's parts, one descriptor per example: the engine without a page, master-detail rows, formulas, charts
   of the grid's own rows, find and unsaved edits, paging, other languages, the workbook writer and live updates from a feed. The trades
   are invented and seeded, so every load draws the same. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const dataset = (name, spec) => GAL.dataset && GAL.dataset(name, spec);

  dataset('swap-trades', { words: '400 invented interest-rate swaps (trade, desk, book, counterparty, currency, notional, rate, MTM, legs)',
    make: () => {
      const desks = ['Rates', 'Credit', 'FX'], ccys = ['USD', 'EUR', 'GBP', 'JPY'];
      const parties = ['Northwind Bank', 'Harbour Capital', 'Cedar Partners', 'Fjord Holdings', 'Granite Bank', 'Lantern Capital'];
      let seed = 7;
      const next = () => { seed = (seed * 16807) % 2147483647; return seed / 2147483647; };
      return Array.from({ length: 400 }, (x, i) => {
        const notional = Math.round(1 + next() * 49) * 1000000, rate = Math.round((2 + next() * 3) * 1000) / 1000;
        return { id: 'SW-' + (10200 + i), desk: desks[i % 3], book: desks[i % 3] + ' ' + (1 + i % 4), counterparty: parties[Math.floor(next() * parties.length)],
          currency: ccys[Math.floor(next() * ccys.length)], notional: notional, rate: rate, mtm: Math.round((next() - 0.45) * notional * 0.03),
          legs: [{ leg: 'Fixed', frequency: '6M', dayCount: '30/360', accrued: Math.round(notional * rate / 200) },
            { leg: 'Floating', frequency: '3M', dayCount: 'ACT/360', accrued: -Math.round(notional * rate / 210) }] };
      });
    } });
  dataset('trade-id', { words: 'a stable row id: edits, live updates and selection follow it',
    make: () => (row) => row.id });

  const COLUMNS = [{ field: 'id', header: 'Trade', width: 130, pinned: 'left' }, { field: 'desk', header: 'Desk', width: 90 }, { field: 'counterparty', header: 'Counterparty', width: 160 },
    { field: 'currency', header: 'Ccy', width: 70 }, { field: 'notional', header: 'Notional', type: 'number', format: 'amount0', width: 140 },
    { field: 'rate', header: 'Rate %', type: 'number', format: { decimals: 3 }, width: 90 }, { field: 'mtm', header: 'MTM', type: 'number', format: 'amount0', width: 120 }];

  demos.push({
    id: 'grid-model', library: 'drishti-grid-model', title: 'The grid engine without a page', summary: 'Sorting, filtering, grouping, totals and export with no table on screen: the same engine the grid draws.',
    about: 'drishti_grid.js', types: [],
    examples: [{ id: 'grid-model-totals', title: 'MTM by desk, computed with no grid drawn', words: 'createGridModel holds the rows; the text below is its own CSV export of the grouped view.', height: 320,
      data: ['swap-trades', 'trade-id'], component: 'drishti-grid-model#GridModel',
      create: function (host, data) {
        const model = Drishti.elements.grid_model.createGridModel({ rows: data.swapTrades, getRowId: data.tradeId,
          columns: [{ field: 'desk', header: 'Desk' }, { field: 'notional', header: 'Notional', type: 'number', agg: 'sum' }, { field: 'mtm', header: 'MTM', type: 'number', agg: 'sum' }] });
        model.setRowGroups(['desk']);
        model.setFilterModel({ notional: { type: 'number', op: 'gte', value: 20000000 } });
        const pre = document.createElement('pre');
        pre.textContent = model.exportCsv({ formatted: true });
        host.appendChild(pre);
        return { destroy: function () { pre.remove(); } };
      } }]
  });

  demos.push({
    id: 'grid-detail', library: 'drishti-grid-detail', title: 'Master-detail rows', summary: 'A row opens to show its own rows: here a swap\'s two legs in a nested grid. Alt+Down opens it, Alt+Up closes it.',
    about: 'drishti_grid-detail.js', types: [],
    examples: [{ id: 'grid-detail-legs', title: 'A swap and its legs', words: 'The detail option takes a nested grid, a render function or a load promise.', height: 440,
      data: ['swap-trades', 'trade-id'],
      element: { tag: 'drishti-grid', props: { options: { columns: COLUMNS, rows: { $data: 'swap-trades' }, getRowId: { $data: 'trade-id' },
        detail: { grid: { columns: [{ field: 'leg', header: 'Leg' }, { field: 'frequency', header: 'Pays' }, { field: 'dayCount', header: 'Day count' },
          { field: 'accrued', header: 'Accrued', type: 'number', format: 'amount0' }], rows: function (row) { return row.legs; } }, height: 'auto' } } } } }]
  });

  demos.push({
    id: 'grid-formula', library: 'drishti-grid-formula', title: 'Calculated columns', summary: 'A column written as a formula of the row\'s other columns, with its result shown and exported like any figure.',
    about: 'drishti_formula.js', types: [],
    examples: [{ id: 'grid-formula-coupon', title: 'Yearly coupon from notional and rate', words: 'Calculated in the browser and never editable. A risk figure your server owns belongs in the data, not in a formula.', height: 400,
      data: ['swap-trades', 'trade-id'],
      element: { tag: 'drishti-grid', props: { options: { rows: { $data: 'swap-trades' }, getRowId: { $data: 'trade-id' },
        columns: [{ field: 'id', header: 'Trade' }, { field: 'notional', header: 'Notional', type: 'number', format: 'amount0', width: 140 },
          { field: 'rate', header: 'Rate %', type: 'number', format: { decimals: 3 } }, { field: 'coupon', header: 'Yearly coupon', type: 'number', format: 'amount0', formula: 'notional * rate / 100', width: 150 }] } } } }]
  });

  demos.push({
    id: 'grid-charts', library: 'drishti-grid-charts', title: 'Charts of the grid\'s own rows', summary: 'A chart docked beside the grid that follows the pivot or the selected range, and can filter the grid back.',
    about: 'drishti_chart-dock.js', types: [],
    examples: [{ id: 'grid-charts-pivot', title: 'MTM by desk and currency', words: 'F7 also opens the chart from the keyboard.', height: 520,
      data: ['swap-trades', 'trade-id'],
      element: { tag: 'drishti-grid', props: { options: { columns: COLUMNS, rows: { $data: 'swap-trades' }, getRowId: { $data: 'trade-id' }, pivot: { rows: ['desk'], columns: ['currency'], values: [{ colId: 'mtm', agg: 'sum' }] },
        charts: { open: 'pivot', dock: 'bottom' } } } } }]
  });

  demos.push({
    id: 'grid-tools', library: 'drishti-grid-tools', title: 'Find in the grid and unsaved changes', summary: 'Ctrl+F finds text among the rows shown; batch editing keeps edits marked until the reader saves or discards them.',
    about: 'drishti_tools-find.js', types: [],
    examples: [{ id: 'grid-tools-batch', title: 'Edit, review, then save', words: 'Edit a rate: the cell is marked and a bar offers Save changes and Discard. writeBack receives the edits when the reader saves.', height: 440,
      data: ['swap-trades', 'trade-id'],
      element: { tag: 'drishti-grid', props: { options: { rows: { $data: 'swap-trades' }, getRowId: { $data: 'trade-id' }, findInGrid: true,
        columns: [{ field: 'id', header: 'Trade' }, { field: 'counterparty', header: 'Counterparty', width: 160 }, { field: 'notional', header: 'Notional', type: 'number', format: 'amount0', width: 140 },
          { field: 'rate', header: 'Rate %', type: 'number', format: { decimals: 3 }, editable: true }],
        editing: { batch: true, writeBack: function (tx) { console.log('save', tx); return Promise.resolve({ ok: true }); } } } } } }]
  });

  demos.push({
    id: 'grid-window', library: 'drishti-grid-window', title: 'Paging', summary: 'Any row model shown a page at a time, with first, previous, next and last on the status bar and a choice of page size.',
    about: 'drishti_paged-rows.js', types: [],
    examples: [{ id: 'grid-window-pages', title: '400 trades, 50 to a page', words: 'PageDown on the last row of a page opens the next one.', height: 460,
      data: ['swap-trades', 'trade-id'],
      element: { tag: 'drishti-grid', props: { options: { columns: COLUMNS, rows: { $data: 'swap-trades' }, getRowId: { $data: 'trade-id' }, pagination: { pageSize: 50, sizes: [25, 50, 100] } } } } }]
  });

  demos.push({
    id: 'grid-words', library: 'drishti-grid-words', title: 'Another language, right to left', summary: 'Every label of the grid goes through the word table: sample French and Arabic tables to start from, and a pseudo language that shows which words a table still lacks.',
    about: 'drishti_locales.js', types: [],
    examples: [{ id: 'grid-words-french', title: 'The grid with the sample French table', words: 'use() sets the language of the whole page; set it back with use(\'en\').', height: 420,
      data: ['swap-trades', 'trade-id'], component: 'drishti-grid-view#Grid',
      create: function (host, data) {
        let grid = null, gone = false;
        Drishti.elements.load('drishti-grid-words').then(function () {
          if (gone) { return; }
          Drishti.elements.grid_words.use('fr');
          grid = new Drishti.elements.grid_view.Grid(host, { rows: data.swapTrades, getRowId: data.tradeId, sidePanel: true,
            columns: [{ field: 'id', header: 'Opération', width: 130 }, { field: 'desk', header: 'Bureau' }, { field: 'notional', header: 'Nominal', type: 'number', format: 'amount0' }] });
        });
        return { destroy: function () { gone = true; if (grid) { grid.destroy(); } Drishti.elements.grid_words.use('en'); } };
      } }]
  });

  demos.push({
    id: 'grid-xlsx', library: 'drishti-grid-xlsx', title: 'The workbook writer', summary: 'A real .xlsx file written in the page with no dependency: number formats and column names as you give them.',
    about: 'drishti_xlsx.js', types: [],
    examples: [{ id: 'grid-xlsx-download', title: 'Download a workbook of 400 trades', words: 'The grid\'s Export menu uses this writer; call toXlsx yourself when there is no grid.', height: 240,
      data: ['swap-trades'], component: 'drishti-grid-xlsx#toXlsx',
      create: function (host, data) {
        const button = document.createElement('drishti-button');
        button.setAttribute('label', 'Download trades.xlsx');
        button.setAttribute('variant', 'primary');
        button.addEventListener('drishti:click', function () {
          const columns = [{ header: 'Trade', type: 'text' }, { header: 'Desk', type: 'text' }, { header: 'Notional', type: 'number', format: 'amount0' }];
          const rows = data.swapTrades.map(function (t) { return [t.id, t.desk, t.notional]; });
          const bytes = Drishti.elements.grid_xlsx.toXlsx({ columns: columns, rows: rows }, { sheetName: 'Trades' });
          Drishti.elements.values.download(document, 'trades.xlsx', bytes, 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet');
        });
        host.appendChild(button);
        return { destroy: function () { button.remove(); } };
      } }]
  });

  demos.push({
    id: 'grid-live', library: 'drishti-grid-live', title: 'Live result set', summary: 'A blotter fed by your server: a snapshot, then changes merged by key and version, with a pause button, a record panel and subtotals.',
    about: 'drishti_live-set.js', types: ['LiveSetOptions'],
    examples: [{ id: 'grid-live-static', title: 'The same screen over a fixed set of rows', words: 'With rows and no api the component shows the set without a feed: useful while the server side is being built.', height: 460,
      data: ['swap-trades'], component: 'drishti-grid-live#LiveSetGrid',
      create: function (host, data) {
        const live = new Drishti.elements.grid_live.LiveSetGrid(host, { rows: data.swapTrades.slice(0, 120), keyField: 'id',
          spec: { title: 'Swaps', columns: [{ field: 'id', label: 'Trade' }, { field: 'desk', label: 'Desk' }, { field: 'counterparty', label: 'Counterparty' },
            { field: 'notional', label: 'Notional', type: 'number' }, { field: 'mtm', label: 'MTM', type: 'number' }] } });
        live.start();
        return { destroy: function () { live.destroy(); } };
      } }]
  });
})(typeof window !== 'undefined' ? window : globalThis);

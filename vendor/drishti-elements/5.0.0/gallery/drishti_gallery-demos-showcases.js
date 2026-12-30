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
/* Two showcases built from the grid and the filter bar: an editable trade blotter and a pivot analysis. All data is invented. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const dataset = (name, spec) => GAL.dataset && GAL.dataset(name, spec);

  const DESKS = ['Rates', 'Credit', 'FX', 'Commodities'];
  const PRODUCTS = { Rates: ['IR swap', 'Swaption', 'Gilt'], Credit: ['CDS index', 'Corporate bond'], FX: ['FX forward', 'FX option'], Commodities: ['Power swap', 'Oil future'] };
  const NAMES = ['Northwind Bank', 'Blue Harbor Capital', 'Cedarline Partners', 'Ironpeak Holdings', 'Solstice Re', 'Marlow & Kent', 'Quartzfield Trust', 'Vantor Energy'];
  const STATUS = ['Confirmed', 'Confirmed', 'Confirmed', 'Pending', 'Amended', 'Breached'];
  const PEOPLE = ['A. Rao', 'M. Chen', 'J. Smith', 'L. Duval', 'P. Okafor'];
  dataset('blotter-trades', { words: '1,200 invented trades with desk, product, counterparty, status, notional, MTM and day P&L (your trade feed)', make: () => {
    let seed = 7;
    const next = () => { seed = (seed * 48271) % 2147483647; return seed / 2147483647; };
    const pick = (list) => list[Math.floor(next() * list.length)];
    const rows = [];
    for (let i = 1; i <= 1200; i++) {
      const desk = pick(DESKS);
      rows.push({ ID: 'TR-' + String(100000 + i), DESK: desk, PRODUCT: pick(PRODUCTS[desk]), CPTY: pick(NAMES), TRADER: pick(PEOPLE), CCY: pick(['USD', 'EUR', 'GBP', 'JPY', 'CHF']),
        STATUS: pick(STATUS), NOTIONAL: Math.round(1 + next() * 60) * 1000000, MTM: Math.round((next() - 0.47) * 4200000), PNL: Math.round((next() - 0.49) * 260000),
        MATURITY: (2027 + Math.floor(next() * 12)) + '-' + String(1 + Math.floor(next() * 12)).padStart(2, '0') + '-15' });
    }
    return rows;
  } });
  dataset('blotter-columns', { words: 'the blotter columns: money columns add up, the status is a toned chip, price fields are editable (your column definitions)', make: () => [
    { field: 'ID', header: 'Trade', pinned: 'left', width: 130 }, { field: 'CPTY', header: 'Counterparty', width: 160 }, { field: 'PRODUCT', header: 'Product', width: 110 },
    { field: 'STATUS', header: 'Status', width: 110, editable: true, editor: 'select', loadOptions: () => ['Confirmed', 'Pending', 'Amended', 'Breached'], chips: { Confirmed: 'good', Pending: 'warn', Amended: 'info', Breached: 'bad' } },
    { field: 'NOTIONAL', header: 'Notional', type: 'number', agg: 'sum', format: 'compact', editable: true, width: 100 },
    { field: 'MTM', header: 'MTM', type: 'number', agg: 'sum', format: 'compact', width: 100 }, { field: 'PNL', header: 'Day P&L', type: 'number', agg: 'sum', format: 'compact', width: 100 },
    { field: 'CCY', header: 'Ccy', width: 70 }, { field: 'DESK', header: 'Desk', width: 120 }, { field: 'TRADER', header: 'Trader', width: 100 }, { field: 'MATURITY', header: 'Maturity', type: 'date' }] });
  dataset('blotter-fields', { words: 'what a reader can filter the blotter by (your columns and their members)', make: () => [
    { id: 'DESK', label: 'Desk', type: 'set', options: DESKS }, { id: 'STATUS', label: 'Status', type: 'set', options: ['Confirmed', 'Pending', 'Amended', 'Breached'] },
    { id: 'CPTY', label: 'Counterparty', type: 'set', options: NAMES }, { id: 'MTM', label: 'MTM', type: 'number' }] });

  demos.push({ id: 'showcase-blotter', library: 'drishti-grid-view', title: 'Editable trade blotter', tags: ['showcase'],
    summary: 'A desk\'s blotter: filter chips, grouping by desk with totals, a status you can change, notional you can edit, day P&L ticking, and Excel export.',
    examples: [{ id: 'showcase-blotter-live', title: 'Trade blotter', words: 'Edit a status or a notional, filter with the chips, group by dragging a heading. Your server gets each edit in writeBack.', height: 720,
      data: ['blotter-trades', 'blotter-columns', 'blotter-fields', 'row-id'], component: 'drishti-grid-view#Grid',
      create: function (host, data) {
        let made = null;
        const ready = Drishti.elements.load(['drishti-inputs-filters', 'drishti-grid-live']).then(function () {
          made = (function () {
            const rows = data.blotterTrades.map(function (r) { return Object.assign({}, r); });
            const bus = Drishti.elements.kernel.createBus();
            const barHost = document.createElement('div');
            const gridHost = document.createElement('div');
            const note = document.createElement('p');
            note.setAttribute('role', 'status');
            gridHost.style.height = '620px';
            host.appendChild(barHost);
            host.appendChild(gridHost);
            host.appendChild(note);
            const bar = new Drishti.elements.inputs_filters.FilterBar(barHost, { label: 'Blotter filters', fields: data.blotterFields, bus: bus });
            const grid = new Drishti.elements.grid_view.Grid(gridHost, { columns: data.blotterColumns, rows: rows, getRowId: data.getRowId, title: 'Trade blotter', density: 'compact', layout: 'wells',
              groupWell: true, headingDrag: true, openLevels: -1, groupFooters: false, grandTotalAt: 'bottom', checkboxes: true,
              live: { flashMs: 900, asyncWaitMs: 80 },
              editing: { undoLimit: 50, writeBack: function (tx) { note.textContent = 'Sent to your server: ' + JSON.stringify(tx).slice(0, 120); return Promise.resolve({ status: 'applied' }); } } });
            const off = grid.followFilters(bus);
            grid.model.setRowGroups(['DESK']);
            const feed = Drishti.elements.grid_live.manualFeed();
            grid.connectLive(feed);
            let turn = 0;
            const timer = setInterval(function () {
              const update = [];
              for (let i = 0; i < 4; i++) {
                const row = rows[(turn * 37 + i * 211) % rows.length];
                row.PNL += (turn + i) % 3 === 0 ? -9000 : 7000;
                row.MTM += (turn + i) % 3 === 0 ? -15000 : 11000;
                update.push(Object.assign({}, row));
              }
              turn += 1;
              feed.push({ type: 'transaction', update: update });
            }, 800);
            return { destroy: function () { clearInterval(timer); off(); grid.destroy(); bar.destroy(); barHost.remove(); gridHost.remove(); note.remove(); } };
          }());
        });
        return { ready: ready, destroy: function () { if (made) { made.destroy(); } } };
      } }] });

  demos.push({ id: 'showcase-pivot', library: 'drishti-grid-view', title: 'Pivot analysis', tags: ['showcase'],
    summary: 'Where the money is: desks and products down, currencies across, MTM and day P&L with a colour scale, the reader rearranges the fields.',
    examples: [{ id: 'showcase-pivot-mtm', title: 'Desk and product by currency', words: 'Change the rows, columns and values with the chips above the grid; export the result to Excel.', height: 700,
      data: ['blotter-trades', 'blotter-columns', 'row-id'], component: 'drishti-grid-view#Grid',
      create: function (host, data) {
        const gridHost = document.createElement('div');
        gridHost.style.height = '660px';
        host.appendChild(gridHost);
        const grid = new Drishti.elements.grid_view.Grid(gridHost, { columns: data.blotterColumns, rows: data.blotterTrades, getRowId: data.getRowId, title: 'MTM and day P&L by currency', density: 'compact',
          openLevels: -1, pivot: { rows: ['DESK', 'PRODUCT'], columns: ['CCY'], values: [{ colId: 'MTM', agg: 'sum' }, { colId: 'PNL', agg: 'sum' }] },
          conditionalFormats: [{ column: 'MTM', measure: 'MTM', type: 'colourScale' }, { column: 'PNL', measure: 'Day P&L', type: 'dataBar' }] });
        grid.runAction('expand-all');
        return { destroy: function () { grid.destroy(); gridHost.remove(); } };
      } }] });
}(typeof window !== 'undefined' ? window : globalThis));

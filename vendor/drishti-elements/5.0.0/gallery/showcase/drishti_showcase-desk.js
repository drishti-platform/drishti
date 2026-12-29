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
/* The showcase "Trades by currency": the reporting-currency picker and the trades grid, two gallery examples over the same 231 synthetic
   trades; picking a currency shows that currency's trades. The smallest showcase: it shows how one is composed (panels by example id, a
   layout of named areas, a wire that joins them). */
Drishti.gallery.showcase({
  id: 'desk',
  title: 'Trades by currency',
  summary: 'Pick a currency: the grid shows its trades, over one set of synthetic trades.',
  words: 'Two gallery examples composed: the select (example select) and the grid (example grid). The wire listens to the picker and gives the grid the trades of the currency picked.',
  layout: { columns: 'minmax(0, 1fr)', rows: 'auto 1fr', areas: ['picker', 'trades'] },
  panels: [
    { area: 'picker', title: 'Reporting currency', example: 'select', height: 90 },
    { area: 'trades', title: 'Trades', example: 'grid', height: 460 }
  ],
  wire: function (els, data) {
    els.picker.addEventListener('drishti:change', (e) => {
      const ccy = e.detail && e.detail.value;
      els.trades.grid.setRows(ccy ? data.trades.filter((t) => t.CCY === ccy) : data.trades);
    });
  }
});

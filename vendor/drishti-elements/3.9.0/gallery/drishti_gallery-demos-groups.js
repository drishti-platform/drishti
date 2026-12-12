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
/* The gallery's demo of the group display (drishti-grid-groups): a grid of trades grouped by desk and book, with sticky group rows (the group rows above the
   first row in view stay under the headings) and a pinned bottom row (a total the stand-in server gave; the grid sums nothing for it). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const ROWS = [];
  ['Rates', 'FX', 'Credit'].forEach((d, i) => { for (let b = 1; b <= 4; b++) { for (let t = 1; t <= 20; t++) { ROWS.push({ id: d + b + '-' + t, desk: d, book: d + ' book ' + b, mtm: (i + 1) * 100 + b * 10 + t }); } } });
  const COLUMNS = [{ field: 'desk', header: 'Desk', enableRowGroup: true, width: 110 }, { field: 'book', header: 'Book', enableRowGroup: true, width: 130 }, { field: 'id', header: 'Trade', width: 110 },
    { field: 'mtm', header: 'MTM', type: 'number', aggFunc: 'sum', enableValue: true, width: 100 }];
  const fn = (spec) => Object.assign({ kind: 'function', ag: false, keys: [], events: [], sutra: () => null, types: [] }, spec);

  demos.push(fn({
    id: 'grid-groups', library: 'drishti-grid-groups', title: 'Sticky group rows and a pinned total', about: 'drishti_sticky.js',
    summary: 'Scroll into a book: its desk and book rows stay under the headings, and a click on one goes to its group. The pinned bottom row is the stand-in server\'s total (the grid never sums it).',
    extra: [{ name: 'stickyGroups', control: { kind: 'select', values: ['on', 'off'] }, desc: 'Keep the group rows above the first row in view under the headings.' }],
    values: { stickyGroups: 'on' }, examples: [{ title: 'Sticky group rows', values: {} }, { title: 'Without them', values: { stickyGroups: 'off' } }],
    mount: function (host, values, ctx) {
      const g = host.ownerDocument.createElement('drishti-grid');
      g.style.height = '320px';
      host.appendChild(g);
      g.options = { columns: COLUMNS, rows: ROWS, getRowId: (r) => r.id, title: 'Trades by desk and book', layout: 'terminal', density: 'compact', checkboxes: false,
        stickyGroups: values.stickyGroups !== 'off', pinnedBottomRows: [{ desk: 'All desks', mtm: 98765 }] };
      g.grid.model.setRowGroups(['desk', 'book']);
      g.grid.model.rowModel.expandToLevel(2);
      return { target: g, element: g, ready: Promise.resolve(), destroy: () => { g.grid.destroy(); g.remove(); } };
    },
    code: () => ({ js: "import { defineGridElement } from '/elements/drishti-grid-view/src/drishti_index.js';   // defines <drishti-grid> (called once)\n\nconst grid = document.createElement('drishti-grid');\ndocument.body.appendChild(grid);\ngrid.options = {\n  columns, rows,\n  stickyGroups: true,                              // loads drishti-grid-groups on first use\n  pinnedBottomRows: [{ desk: 'All desks', mtm: serverTotal }],   // the server's figure\n};\ngrid.grid.model.setRowGroups(['desk', 'book']);\ngrid.grid.model.rowModel.expandToLevel(2);" })
  }));
}(typeof window !== 'undefined' ? window : globalThis));

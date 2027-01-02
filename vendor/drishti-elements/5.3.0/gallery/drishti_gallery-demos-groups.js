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
/* The gallery's demo of the grid's sticky group rows (drishti-grid-groups). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const dataset = (name, spec) => GAL.dataset && GAL.dataset(name, spec);

  dataset('book-trades', { words: '240 invented trades in three desks of four books',
    make: () => ['Rates', 'FX', 'Credit'].flatMap((desk, i) => Array.from({ length: 80 }, (x, t) => { const book = 1 + Math.floor(t / 20); return { id: desk + book + '-' + (1 + t % 20), desk: desk, book: desk + ' book ' + book, mtm: (i + 1) * 100 + book * 10 + (t % 20) }; })) });

  demos.push({ id: 'grid-groups', library: 'drishti-grid-groups', title: 'Sticky group rows and a pinned total', about: 'drishti_sticky.js', types: [],
    summary: 'Scroll into a book: its desk and book rows stay under the headings, and a click on one goes to its group. The pinned bottom row is your server\'s total (the grid never sums it).',
    examples: [
      { id: 'groups-sticky', title: 'Sticky group rows and a server total', words: 'stickyGroups keeps the open groups in view; the bottom row is a figure you supply.', height: 420, data: ['book-trades'],
        element: { tag: 'drishti-grid', props: { options: { rows: { $data: 'book-trades' }, getRowId: function (row) { return row.id; }, title: 'Trades by desk and book', stickyGroups: true,
          pinnedBottomRows: [{ desk: 'All desks', mtm: 98765 }],
          columns: [{ field: 'desk', header: 'Desk', canGroup: true }, { field: 'book', header: 'Book', canGroup: true }, { field: 'id', header: 'Trade' }, { field: 'mtm', header: 'MTM', type: 'number', agg: 'sum' }] } } },
        after: function (el) {
          el.grid.model.setRowGroups(['desk', 'book']);
          el.grid.model.rowModel.expandToLevel(2);
        } }
    ] });
}(typeof window !== 'undefined' ? window : globalThis));

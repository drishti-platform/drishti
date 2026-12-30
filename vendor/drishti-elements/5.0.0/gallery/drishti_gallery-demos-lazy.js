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
/* The gallery's demos of the grid's parts that load on first use: fill handle, clipboard, export, headings and the side panel chrome. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const dataset = (name, spec) => GAL.dataset && GAL.dataset(name, spec);

  dataset('lazy-trades', { words: '24 invented trades (id, desk, qty, day, note) to select, drag and paste',
    make: () => Array.from({ length: 24 }, (x, i) => ({ id: 'T' + (i + 1), desk: ['Rates', 'FX', 'Credit'][i % 3], qty: (i + 1) * 10, day: '2026-01-' + String(i + 1).padStart(2, '0'), note: 'trade ' + (i + 1) })) });
  dataset('lazy-columns', { words: 'editable desk, quantity, day and note columns beside the trade id',
    make: () => [{ field: 'id', header: 'Trade', width: 90 }, { field: 'desk', header: 'Desk', editable: true, width: 100 }, { field: 'qty', header: 'Qty', type: 'number', editable: true, width: 90 },
      { field: 'day', header: 'Day', editable: true, width: 110 }, { field: 'note', header: 'Note', editable: true, width: 140 }] });
  dataset('lazy-row-id', { words: 'a stable row id (your key)', make: () => (row) => row.id });

  const lazyGrid = (options) => ({ tag: 'drishti-grid', props: { options: Object.assign({ columns: { $data: 'lazy-columns' }, rows: { $data: 'lazy-trades' }, getRowId: { $data: 'lazy-row-id' },
    layout: 'terminal', density: 'compact', checkboxes: false }, options) } });
  const NEEDS = ['lazy-columns', 'lazy-trades', 'lazy-row-id'];

  demos.push({ id: 'grid-fill', library: 'drishti-grid-fill', title: 'The fill handle', about: 'drishti_series.js', types: [],
    summary: 'Select cells and drag the handle at the corner of the range: the cells continue as a series (10, 20 gives 30, 40; a date steps by its difference). Ctrl+D and Ctrl+R copy the first row or column through the range, as one undo step.',
    examples: [
      { id: 'fill-handle', title: 'Drag to continue a series', words: 'Select two Qty or Day cells, then drag the corner handle down.', data: NEEDS, element: lazyGrid({ fillHandle: true }) },
      { id: 'fill-handle-off', title: 'Without the handle', words: 'fillHandle is off by default.', data: NEEDS, element: lazyGrid({ fillHandle: false }) }
    ] });

  demos.push({ id: 'grid-clipboard', library: 'drishti-grid-clipboard', title: 'Clipboard: cut, repeat-paste, spreadsheet tables', about: 'drishti_html.js', types: [],
    summary: 'Ctrl+X cuts (the editable cells empty as one undo step), Ctrl+C and Ctrl+V copy. A block pasted into a larger range repeats over it; a table copied from a spreadsheet keeps its types.',
    examples: [
      { id: 'clipboard-copy-paste', title: 'Copy, cut and paste', words: 'Select cells, copy them, select a larger range and paste.', data: NEEDS, element: lazyGrid({ clipboard: {} }) },
      { id: 'clipboard-masked', title: 'A column that never leaves the page', words: 'processCellForClipboard decides what each cell gives away; here the Note column gives only the word "(masked)".', data: NEEDS,
        element: lazyGrid({ clipboard: { processCellForClipboard: function (p) { return p.columnId === 'note' ? '(masked)' : p.text; } } }) }
    ] });

  demos.push({ id: 'grid-export', library: 'drishti-grid-export', title: 'Workbook and CSV export', about: 'drishti_workbook.js', types: [],
    summary: 'The Export menu writes the grid as a styled workbook (title row, group headings, a totals row of formulas, list validation) or as CSV with the quoting, line ending and decimal mark you choose.',
    examples: [{ id: 'export-menu', title: 'Export what you see', words: 'Press Export, or call grid.grid.model.exportWorkbook() in code; the export part loads at that moment.', data: NEEDS, element: lazyGrid({ title: 'Trades' }) }] });

  demos.push({ id: 'grid-headings', library: 'drishti-grid-headings', title: 'Headings: drag, pin zones, group well, locks', about: 'drishti_plan.js', types: [],
    summary: 'Drag a heading to move it, to an edge to pin it, or onto the bar above the grid to group by it. Alt+Shift+Left or Right moves the focused column, Alt+Shift+Home and End pin it, Alt+Shift+Down unpins.',
    examples: [
      { id: 'headings-group-well', title: 'Group by dragging a heading', words: 'Drop the Desk heading on the bar above the grid.', data: NEEDS, element: lazyGrid({ headingDrag: true, groupWell: true }) },
      { id: 'headings-locks', title: 'Columns that stay put', words: 'fixedPlace keeps a column where it is, fixedPin keeps its pin, movable: false stops dragging.', data: ['lazy-trades', 'lazy-row-id'],
        element: { tag: 'drishti-grid', props: { options: { rows: { $data: 'lazy-trades' }, getRowId: { $data: 'lazy-row-id' }, headingDrag: true, layout: 'terminal',
          columns: [{ field: 'id', header: 'Trade', pinned: 'left', fixedPin: true, fixedPlace: true }, { field: 'desk', header: 'Desk' }, { field: 'qty', header: 'Qty', type: 'number' }, { field: 'note', header: 'Note', movable: false }] } } } }
    ] });

  demos.push({ id: 'grid-chrome', library: 'drishti-grid-chrome', title: 'Side panel, status items, menus, tooltips and notes', about: 'drishti_sidebar.js', types: [],
    summary: 'Tabs at the right edge open Columns, Filters and a pane of your own; under the grid are status items; rows drag by a grip; cells carry tooltips and notes; the menus take your items.',
    examples: [
      { id: 'chrome-side-panel', title: 'Side panel, status bar and notes', words: 'Open the tabs on the right; hover a Qty above 100; right-click a cell to add a note.', height: 420, data: ['lazy-trades', 'lazy-row-id'],
        element: { tag: 'drishti-grid', props: { options: { rows: { $data: 'lazy-trades' }, getRowId: { $data: 'lazy-row-id' }, layout: 'terminal', rowDrag: true,
          columns: [{ field: 'id', header: 'Trade' }, { field: 'desk', header: 'Desk' }, { field: 'qty', header: 'Qty', type: 'number', tooltip: function (value) { return value > 100 ? 'Large' : null; } }, { field: 'note', header: 'Note' }],
          sidePanel: { panes: ['columns', 'filters', { id: 'help', label: 'Help', icon: '?', render: function (el) { el.textContent = 'Your own words go here.'; } }] },
          statusItems: ['rows', 'selected', 'filtered'], cellNotes: { T1: { qty: 'Check the size' } },
          menuItems: { cell: [{ label: 'Open the trade', run: function () { console.log('open'); } }] } } } } }
    ] });
}(typeof window !== 'undefined' ? window : globalThis));

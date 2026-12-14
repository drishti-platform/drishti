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
/* The gallery's demos of the grid's lazy parts that have no page of their own: the fill handle (drishti-grid-fill), the clipboard's HTML form and cut
   (drishti-grid-clipboard) and the workbook export (drishti-grid-export) the headings' drag (drishti-grid-headings) and the chrome (drishti-grid-chrome). Each part loads on first use; the grids here are the ordinary <drishti-grid>. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const ROWS = [];
  for (let i = 1; i <= 12; i++) { ROWS.push({ id: 'T' + i, desk: ['Rates', 'FX', 'Credit'][i % 3], qty: i * 10, day: '2026-01-' + String(i).padStart(2, '0'), note: 'trade ' + i }); }
  const COLUMNS = [{ field: 'id', header: 'Trade', width: 80 }, { field: 'desk', header: 'Desk', editable: true, width: 100 }, { field: 'qty', header: 'Qty', type: 'number', editable: true, width: 90 },
    { field: 'day', header: 'Day', editable: true, width: 110 }, { field: 'note', header: 'Note', editable: true, width: 120 }];
  const fn = (spec) => Object.assign({ kind: 'function', ag: false, keys: [], events: [], sutra: () => null, types: [] }, spec);
  const mountGrid = (extra) => function (host, values) {
    const g = host.ownerDocument.createElement('drishti-grid');
    g.style.height = '300px';
    host.appendChild(g);
    g.options = Object.assign({ columns: COLUMNS, rows: ROWS.map((r) => Object.assign({}, r)), getRowId: (r) => r.id, layout: 'terminal', density: 'compact', checkboxes: false }, extra(values));
    return { target: g, element: g, ready: Promise.resolve(), destroy: () => { g.grid.destroy(); g.remove(); } };
  };
  const code = (opts) => () => ({ js: "import { defineGridElement } from '/elements/drishti-grid-view/src/drishti_index.js';   // defines <drishti-grid> (called once)\n\nconst grid = document.createElement('drishti-grid');\ndocument.body.appendChild(grid);\ngrid.options = {\n  columns, rows,\n" + opts + "\n};" });

  demos.push(fn({
    id: 'grid-fill', library: 'drishti-grid-fill', title: 'The fill handle', about: 'drishti_series.js',
    summary: 'Select cells of the Qty or Day column and drag the handle at the corner of the range: the cells continue as a series (10, 20 gives 30, 40; a date steps by its difference). Ctrl+D and Ctrl+R copy the first row or column through the range. One undo step.',
    extra: [{ name: 'fillHandle', control: { kind: 'select', values: ['on', 'off'] }, desc: 'Show the fill handle on a selected range (loads drishti-grid-fill on first use).' }],
    values: { fillHandle: 'on' }, examples: [{ title: 'With the handle', values: {} }, { title: 'Without it', values: { fillHandle: 'off' } }],
    mount: mountGrid((v) => ({ fillHandle: v.fillHandle !== 'off' })),
    code: code('  fillHandle: true,                                // loads drishti-grid-fill on first use')
  }));

  demos.push(fn({
    id: 'grid-clipboard', library: 'drishti-grid-clipboard', title: 'Clipboard: cut, repeat-paste, spreadsheet tables', about: 'drishti_html.js',
    summary: 'Select cells and press Ctrl+X to cut (the editable cells empty as one undo step), Ctrl+C and Ctrl+V to copy. A block pasted into a larger range repeats over it; a table copied from a spreadsheet keeps its types.',
    extra: [{ name: 'masked', control: { kind: 'select', values: ['off', 'on'] }, desc: 'Mask the Note column: a masked cell is copied as its words, never its value.' }],
    values: { masked: 'off' }, examples: [{ title: 'Plain', values: {} }, { title: 'A masked column', values: { masked: 'on' } }],
    mount: mountGrid((v) => ({ clipboard: { processCellForClipboard: v.masked === 'on' ? (p) => (p.columnId === 'note' ? '(masked)' : p.text) : undefined } })),
    code: code("  clipboard: { processCellForClipboard: (p) => p.text },   // each text on its way out; processCellFromClipboard on its way in")
  }));

  demos.push(fn({
    id: 'grid-export', library: 'drishti-grid-export', title: 'Workbook and CSV export', about: 'drishti_workbook.js',
    summary: 'The grid\'s Export menu (the column menu button, or the context menu) writes the grid as a styled workbook, with a title row, group headings, a totals row of formulas and a list validation, or as CSV with the quoting, line ending and decimal mark you choose.',
    extra: [], values: {}, examples: [{ title: 'The Export menu', values: {} }],
    mount: mountGrid(() => ({ title: 'Trades' })),
    code: code("  title: 'Trades',\n};\nconst bytes = await grid.grid.model.exportWorkbook({ header: true, totals: true });   // the part loads here")
  }));
  demos.push(fn({
    id: 'grid-headings', library: 'drishti-grid-headings', title: 'Headings: drag, pin zones, group well, locks', about: 'drishti_plan.js',
    summary: 'Drag a heading to another place; drag it to an edge to pin it left or right; drop it on the bar above the grid to group the rows by it. Trade stays where it is (lockPosition), Desk keeps its pin (lockPinned). Alt+Shift+Left or Right moves the focused cell\'s column, Alt+Shift+Home and End pin it, Alt+Shift+Down unpins it. Shift+click a second heading to see the sort order numbers.',
    extra: [{ name: 'groupWell', control: { kind: 'select', values: ['on', 'off'] }, desc: 'Show the group well above the grid (a heading dropped on it groups the rows).' }],
    values: { groupWell: 'on' }, examples: [{ title: 'With the group well', values: {} }, { title: 'Without it', values: { groupWell: 'off' } }],
    mount: mountGrid((v) => ({ headingDrag: true, groupWell: v.groupWell !== 'off', columns: COLUMNS.map((c) => (c.field === 'id' ? Object.assign({ lockPosition: true }, c) : c.field === 'desk' ? Object.assign({ lockPinned: true }, c) : c)) })),
    code: code("  headingDrag: true,                               // loads drishti-grid-headings on first use\n  groupWell: true,                                 // the bar above the grid\n  // a column: { field: 'id', lockPosition: true }, { field: 'desk', lockPinned: true }, { field: 'note', movable: false }")
  }));
  demos.push(fn({
    id: 'grid-chrome', library: 'drishti-grid-chrome', title: 'Side bar, status panels, menus, overlays, tooltips and notes', about: 'drishti_sidebar.js',
    summary: 'The tabs at the right edge open Columns (search, show or hide, pin, Size to fit, Autosize all), Filters (each active filter in words) and a host pane. Under the grid are status panels. Drag a row by its grip to put it elsewhere (Ctrl+Alt+Up and Down move the focused row). Hover Qty over 150 for its tooltip; right-click a cell for the host\'s item and "Add a note" (a corner mark shows a note); the column menu has a submenu of the host\'s own items.',
    extra: [{ name: 'sideBar', control: { kind: 'select', values: ['on', 'off'] }, desc: 'Show the side bar (loads drishti-grid-chrome on first use).' }],
    values: { sideBar: 'on' }, examples: [{ title: 'With the side bar', values: {} }, { title: 'Without it', values: { sideBar: 'off' } }],
    mount: mountGrid((v) => ({ sideBar: v.sideBar !== 'off' ? { panes: ['columns', 'filters', { id: 'host', label: 'Help', icon: '?', render: (el) => { el.textContent = 'The host draws what it likes here.'; } }] } : undefined,
      statusPanels: ['rows', 'selected', 'filtered'], cellNotes: { T1: { qty: 'Check the size' } }, rowDrag: true,
      menuItems: { column: [{ label: 'More', items: [{ label: 'Say the column', run: (c) => { /* the host's action */ void c; } }] }], cell: [{ label: 'Host action', run: () => {} }] },
      columns: COLUMNS.map((c) => (c.field === 'qty' ? Object.assign({ tooltip: (val) => (val > 60 ? 'Large' : null) }, c) : c)) })),
    code: code("  sideBar: true,                                   // Columns, Filters and the host's panes; loads drishti-grid-chrome on first use\n  statusPanels: ['rows', 'selected', 'filtered'],\n  cellNotes: true,\n  rowDrag: true,                                   // a grip on each row: reorder, between grids, a drop zone\n  menuItems: { column: [{ label: 'More', items: [{ label: 'Do it', run: (ctx) => {} }] }] },\n  overlay: 'loading',                               // or grid.setOverlay('error', { text })")
  }));
}(typeof window !== 'undefined' ? window : globalThis));

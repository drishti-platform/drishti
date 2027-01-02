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
/* drishti-grid as a person sees it: new Grid(element, options) draws the engine's model (drishti_grid.js) in one of three layouts
  : 'wells' (A: the ribbon of wells above the grid, Explain in a drawer that follows the selection; the default),
   'panel' (B: the side tool panel, Explain as a card at the cell) and 'terminal' (C: the command line, the lane of wells, Explain in a
   split pane, the function keys; the default of VaR screens). The density (comfortable, compact, terminal) is separate. Below 640 px a
   grid keeps its first column pinned and scrolls across; a pivot shows one value column with a measure switcher. The chrome (toolbar,
   status bar, command line, keys) is drishti_grid-shell.js; menus, keys and actions drishti_grid-actions.js. */
import { announce, need, provided, tg } from '../../drishti-kernel/src/drishti_index.js';
import { GridModel, parseTsv } from '../../drishti-grid-model/src/drishti_index.js';
import { LAYOUTS, DENSITIES, themeStyle, renamedOptions, renamedColumn, renamedMethod } from '../../drishti-grid-model/src/drishti_index.js';
import { GridBody } from './drishti_grid-body.js';
import { WellsView } from './drishti_grid-wells-ui.js';
import { Menu, Notes } from './drishti_grid-dom.js';
import { FlashTracker, PHONE_WIDTH, VIEW_EVENTS } from './drishti_grid-ui.js';
import { GridBase } from './drishti_grid-base.js';
import { buildShell, renderChrome, renderStatus, renderExplainArea } from './drishti_grid-shell.js';
import { directionOf, tr } from './drishti_grid-words.js';
import { onKey, openColumnMenu, openCellMenu, runAction } from './drishti_grid-actions.js';
import { CellEditor } from './drishti_grid-editors.js';

let seq = 0;

/**
 * A value of a pivot's wells.
 * @typedef {Object} GridPivotValue
 * @property {string} colId the column
 * @property {string} [agg] how it is aggregated (default: the column's)
 */

/**
 * A filter of a pivot's wells.
 * @typedef {Object} GridPivotFilter
 * @property {string} colId the column
 * @property {?import('../../drishti-values/src/drishti_index.js').ColumnFilter} [filter] what it keeps (null: nothing yet)
 */

/**
 * The wells a grid starts as a pivot with.
 * @typedef {Object} GridPivotStart
 * @property {string[]} [rows]
 * @property {string[]} [columns]
 * @property {GridPivotValue[]} [values]
 * @property {GridPivotFilter[]} [filters]
 */

/**
 * The order of a pivot dimension's members.
 * @typedef {Object} GridPivotSort
 * @property {string} by the value column they are ordered by
 * @property {boolean} [desc]
 */

/**
 * The first n members of a pivot dimension.
 * @typedef {Object} GridPivotTop
 * @property {number} n how many
 * @property {string} [by] the value column they are ranked by
 */

/**
 * A pivot's members kept by their figure.
 * @typedef {Object} GridPivotValueFilter
 * @property {string} dim the dimension
 * @property {string} op the comparison
 * @property {string} [by] the value column tested
 * @property {(string|number|boolean|null)} [value]
 * @property {(string|number|boolean|null)} [valueTo]
 */

/**
 * How deep a pivot is open at the start.
 * @typedef {Object} GridPivotExpand
 * @property {number} [rows]
 * @property {number} [columns]
 */

/**
 * The pivot view's other parts at the start.
 * @typedef {Object} GridPivotParts
 * @property {Object<string, GridPivotSort>} [sort] by dimension
 * @property {Object<string, GridPivotTop>} [top] by dimension
 * @property {('below'|'above')} [subtotals]
 * @property {GridPivotValueFilter[]} [valueFilters]
 * @property {GridPivotExpand} [expandTo]
 * @property {('top'|'bottom'|'none')} [grandTotalAt]
 * @property {boolean} [columnTotals]
 */

/**
 * Rows by page.
 * @typedef {Object} GridPagination
 * @property {number} [pageSize=100] rows on a page
 * @property {number[]} [sizes] the page sizes offered
 * @property {number} [page=0] the page shown at the start (0 is the first)
 */

/**
 * A page's functions for what is copied and pasted.
 * @typedef {Object} GridClipboard
 * @property {function(Object): string} [processCellForClipboard] changes each copied text
 * @property {function(Object): *} [processCellFromClipboard] changes each pasted value
 */

/**
 * Cell editing.
 * @typedef {Object} GridEditing
 * @property {function(Object): Promise<Object>} [writeBack] writes a transaction
 * @property {boolean} [fourEyes]
 * @property {number} [undoLimit]
 * @property {boolean} [batch] edits are kept as unsaved changes until saved
 */

/**
 * A pane of the host's own in the side panel.
 * @typedef {Object} GridHostPane
 * @property {string} id
 * @property {string} label
 * @property {function(HTMLElement, Object): void} render
 */

/**
 * The side panel.
 * @typedef {Object} GridSidePanel
 * @property {Array<('columns'|'filters'|GridHostPane)>} [panes] the panes, in order
 * @property {string} [open] the pane open at the start
 */

/**
 * A status line item of the host's own.
 * @typedef {Object} GridStatusItem
 * @property {string} id
 * @property {('left'|'right')} [align]
 * @property {function(Object): string} text
 */

/**
 * A message over the rows.
 * @typedef {Object} GridOverlay
 * @property {('loading'|'error'|'custom')} [kind='custom']
 * @property {string} [text] the words shown
 * @property {function(HTMLElement): void} [render] draws the host's own content (kind 'custom')
 */

/**
 * Rows dragged by a grip.
 * @typedef {Object} GridRowDrag
 * @property {string} [group] grids of one group take each other's rows
 * @property {boolean} [multi=true] the selected rows go together
 * @property {('move'|'copy')} [mode]
 * @property {boolean} [managed=true] the part changes the grid's own rows
 * @property {boolean} [accept] false: rows of another grid are refused
 * @property {(HTMLElement|string)} [dropZone] the host's own drop target
 * @property {function(Object): void} [onDrop]
 * @property {function(Object): boolean} [canDrop]
 */

/**
 * Charts of the grid.
 * @typedef {Object} GridCharts
 * @property {('range'|'pivot')} [open] what is charted at the start
 * @property {('right'|'bottom')} [dock]
 * @property {boolean} [crossFilter] a click on a mark of a pivot chart filters the grid
 * @property {Object} [choice] the host's chart choice object
 */

/**
 * @typedef {Object} GridViewOptions
 * Everything GridModel takes (columns, rows or datasource, serverPivot, explain, clientAggregation, live ...), and:
 * @extends {import('../../drishti-grid-model/src/drishti_index.js').GridOptions}
 * @property {('wells'|'panel'|'terminal')} [layout='wells'] the arrangement (VaR screens: terminal)
 * @property {('comfortable'|'compact'|'terminal')} [density='compact'] row height and spacing: comfortable, compact or terminal
 * @property {string} [title] the toolbar's title
 * @property {string} [subtitle] words after it (the source, the date)
 * @property {string} [label] the grid's name for a screen reader (default: the title)
 * @property {GridPivotStart} [pivot] start as a pivot of these wells
 * @property {GridPivotParts} [pivotOptions] the view's other parts at the start (sort, top, valueFilters, subtotals)
 * @property {(boolean|GridPagination)} [pagination] rows by page (the lazy part drishti-grid-window): true, or the page's size, the sizes and the page
 * @property {GridClipboard} [clipboard] the page's functions for copied and pasted cells
 * @property {boolean} [pinTotals=true] the pivot's grand total columns pinned on the right
 * @property {boolean} [grandColumn=true] the pivot's grand total column (the total of each row across the column members)
 * @property {boolean} [columnGroupTotals=true] the total column of each open pivot column group
 * @property {import('./drishti_grid-ui.js').ConditionalFormat[]} [conditionalFormats] colour scales and data bars
 * @property {boolean} [checkboxes=true] row checkboxes (when rows may be selected)
 * @property {Object<string, function(Object): Object>} [editors] the host's own cell editors by name (a column names one in `editor`): the factory gets {host, value, row, column, label, initial, commit, cancel} and answers {getValue, focus?, destroy?, error?}
 * @property {function(Object): (Promise<Object[]>|Object[])} [drillThrough] the rows behind a cell (default: the rows in the page that
 *   match the cell's members)
 * @property {function(string): (Promise<Array<{text: string, count: number}>>|Array)} [members] a field's members for its filter (default:
 *   the rows in the page)
 * @property {number} [phoneWidth=640] below this width the grid is drawn for a phone
 * @property {(boolean|number)} [autoHeight] the host as tall as its rows (a number: up to that many, default 40, then it scrolls), wrapped
 *   rows counted at their own height: a short table on a page needs no hand-set height
 * @property {number} [fitRows] the host as tall as its rows, up to this many (then it scrolls): a screen's small table
 * @property {Object[]} [pinnedTopRows] rows kept under the headings as the others scroll (a spreadsheet's header rows): drawn by the
 *   columns' formats, classes and renderers, not sorted, filtered or counted; a click is pinnedCellClicked
 * @property {Object[]} [pinnedBottomRows] rows kept under the body as the others scroll (a grand total the server computed, a footer note): drawn as
 *   pinnedTopRows are, in the same columns, not sorted, filtered or counted; a click is pinnedCellClicked with where 'bottom'
 * @property {function(Object): *} [exportServer] the host's function that makes the workbook on its server (every row): it gets the state and the shown columns
 *   (GridModel.exportOnServer) and answers with the bytes; the menu's styled workbook uses it when it is given
 * @property {string} [exportTitle] the title row of the styled workbook (merged across the columns)
 * @property {boolean} [stickyGroups] a grouped grid keeps the group rows above the first row in view under the headings (one per level; the grid's own
 *   rows, no figure computed; a click scrolls to the group): the part drishti-grid-groups is loaded on first use
 * @property {boolean} [groupFooters] a footer row closes each open group (client rows): the group's own figures under its rows, its first cell "Total" and the
 *   member; nothing is summed again (the figures are the group row's). A footer is not selectable
 * @property {string} [groupFooterLabel='Total'] the word before the member in a footer's first cell
 * @property {('first'|'wide')} [groupDisplay='first'] how a group row is drawn: 'first' (its member and count in the first column, the figures in their
 *   columns) or 'wide' (its member and count over the whole width, no figure cells: with groupFooters or a grand row the figures stay in view)
 * @property {('top'|'bottom')} [grandTotalAt] where the grand row sits, pinned above or below the rows; its figures come from grandTotal (the
 *   host's) or, with server rows, from the top level's answer, never from the grid's own sums
 * @property {Object<string, (string|number|boolean|null)>} [grandTotal] the grand row's figures by column field (a missing first-column value is grandTotalLabel)
 * @property {string} [grandTotalLabel='Total'] the grand row's first cell when its figures leave it empty
 * @property {boolean} [fillHandle] a handle at the corner of the selected range drags the cells on as a series (numbers by their step, dates by days) or a
 *   copy, four ways, and Ctrl+D / Ctrl+R copy the first row or column through the range; one undo step; the part drishti-grid-fill is loaded on first use
 * @property {boolean} [rowNumbers] a narrow pinned column of row numbers (the place of each row in the view): a click selects the row's cells, Shift+click
 *   takes the rows down to it, a drag down takes the rows between; a group row shows none
 * @property {boolean} [rangeHandle] a handle at the corner of the selected range, dragged over cells to stretch the range there (no cell is changed);
 *   with fillHandle the one handle fills instead; the part drishti-grid-fill is loaded on first use
 * @property {string[]} [columnGroupsClosed] the column groups that start closed (a column's `group` with showWhen columns; the heading has a toggle; the
 *   model's columns.setGroupOpen(name, open) does the same by code; kept in the state)
 * @property {boolean} [headingDrag] a column heading is dragged (mouse, pen) to another place, into a pin zone at an edge (pin left, pin right) or onto the group well;
 *   Alt+Shift+Left/Right moves the focused cell's column, Alt+Shift+Home / End pins it left / right, Alt+Shift+Down unpins it. A column keeps its place with
 *   `fixedPlace`, its pin with `fixedPin`, and `movable: false` makes its heading undraggable; the part drishti-grid-headings is loaded on first use
 * @property {boolean} [groupWell] a bar above the grid with a chip per row group: a heading dropped on it groups the rows by that column, a chip's button takes it off
 * @property {(boolean|GridSidePanel)} [sidePanel] a panel along the grid's right edge with panes: Columns (show, hide and pin each column, search, Autosize all, Size to fit),
 *   Filters (each active filter in words, cleared one by one) and the host's own (`panes: ['columns', 'filters', {id, label, render(el, ctx)}]`; `open` names the one open at the start);
 *   the part drishti-grid-chrome is loaded on first use
 * @property {Array<('rows'|'selected'|'filtered'|GridStatusItem)>} [statusItems] what the status line under the grid shows, in order: 'rows', 'selected', 'filtered', or an item of
 *   the host's own, `{id, align: 'left'|'right', text(ctx)}` (ctx: the grid and its model)
 * @property {{column: Array, cell: Array}} [menuItems] the host's own items of the column menu and the cell menu: `{label, icon, key, run(ctx), disabled(ctx), visible(ctx), why, items: [...]}` (disabled and visible: a value or a function of the menu's context; an item whose visible answers false is left out); an item with `items` opens a submenu
 * @property {(boolean|Object<string, Object<string, string>>)} [cellNotes] notes on cells (true, or the notes `{rowId: {colId: text}}`): a corner mark, the note as the cell's tooltip, "Add or edit a note" in the cell menu; setNote, getNotes
 * @property {boolean} [pinRows] "Pin the row to the top" and "Pin the row to the bottom" in the cell menu (the row's data joins pinnedTopRows or pinnedBottomRows), "Unpin the row" on a pinned row; pinRow(rowId, 'top'|'bottom'|null) does the same by code
 * @property {('loading'|'error'|'custom'|GridOverlay)} [overlay] a message over the rows: 'loading', 'error' or 'custom' with `{text, render(el)}`; setOverlay(kind, o) changes it, setOverlay(null) takes it away
 * @property {Object[]} [alignWith] other grids to keep in step with this one, both ways: column widths, places, pins and visibility, and the
 *   horizontal scroll (the lazy part drishti-grid-tools; alignGrids does the same after the grids exist)
 * @property {(boolean|GridRowDrag)} [rowDrag] a grip at the left of each row: a row (or the selected rows) is dragged to another place in the grid, to another grid of the same
 *   `group`, onto the host's `dropZone` (an element or selector) or, in a tree of rows that name their parent (`parentIdField`), onto the middle of a row to become its
 *   child; Ctrl+Alt+Up and Down move the focused row. Options: `group`, `multi` (default on), `mode` 'move'|'copy', `managed` (default on: the part changes the grid's own
 *   rows), `accept` false, `onDrop({rows, ids, zone})`, `canDrop({rows, target, where, to})`; the events rowsMoved and rowsDropped; the part drishti-grid-chrome is loaded on first use
 * @property {number} [headingLines=1] the lines (1 to 4) a column heading's text may take: longer text wraps instead of being cut with an ellipsis
 * @property {function(Object, number): ?number} [getRowHeight] the height (px, 16 to 160) of a list row by its record and place; nothing: the density's. The
 *   scroll stays exact (client rows, up to 100,000)
 * @property {Array<{when: (import('../../drishti-grid-model/src/drishti_index.js').DataRule|Function), height: number}>} [rowHeightRules] the same as data: the first rule that holds gives the row's height; a
 *   rule is {field, op, value}, a list (all hold), {any: [...]} or {not: rule}
 * @property {(function(Object, number): ?string|{when: (import('../../drishti-grid-model/src/drishti_index.js').DataRule|Function), text: string})} [fullWidthRow] a row drawn as one cell over the whole width
 *   (a note, a section line): a function giving its text (or nothing for an ordinary row), or {when: rule, text: field}; a list of records
 * @property {GridEditing} [editing] cell editing: writeBack(transaction), fourEyes, undoLimit, and batch: true (E27) to keep edits as unsaved changes (dirty marks, a bar with
 *   Save changes and Discard, what the rules refuse listed; GridModel.editing.commitBatch(rowIds), discardBatch(rowIds), batchEdits(), batchProblems() do the same by code)
 * @property {boolean} [filterRow] a row of filter inputs under the headings, one for each column: text is a contains filter ("=x" equals, "!x" not contains,
 *   "^x" starts, "x$" ends), a number or date ">5" "<=5" "=5" "!=5" "5..10", "blank" and "!blank"; a column with a filter shows a mark in its heading, a
 *   × clears all; a list of records only (not a pivot)
 * @property {boolean} [advancedFilter] a toolbar button for the advanced filter: a condition over several columns with AND, OR and NOT, built from rows or
 *   written as text (Desk = 'RATES' AND (Qty > 5 OR Qty < -5)); GridModel.setAdvancedFilter does the same by code; for the rows in the page
 * @property {boolean} [findInGrid] Ctrl+F in the grid opens a find bar over the rows shown: matches marked, Enter and Shift+Enter walk them
 * @property {function(Object): ?string} [getRowClass] more classes for a leaf's row from its data
 * @property {function(Object): ?Object<string, *>} [getRowData] data-* attributes for a leaf's row ({key: 'A-1'}: data-key)
 * @property {Array<{id: string, title: string, levels: Array<{field: string, label: string}>}>} [hierarchies] the source's hierarchies (the
 *   server's catalogue): one item of the pickers each, its levels side by side in Rows or Columns with a level stepper
 * @property {Array<{id: string, label: string, needs: ?string}>} [showAs] the show-as forms the server computes (none: no Show value as)
 * @property {import('./drishti_grid-views.js').ViewsHook} [views] the View picker in front of the compact line (C): ready-made, my and
 *   shared views, Save view as…
 * @property {boolean} [customize=true] Customize › (and \) between the compact line and the panes
 * @property {boolean} [ribbon=true] false: the wells ribbon (Rows, Columns, Filters, Values) is not shown until Customize › (a list of records)
 * @property {boolean} [pivotToggle=true] false: no Pivot toggle in the toolbar (the host has its own way to the Pivot)
 * @property {HTMLElement[]} [toolbarItems] the host's own controls, drawn in the toolbar after the title (one toolbar, not two)
 * @property {boolean} [quietStatus=false] true: the status bar keeps the selection's figures and drops the row count the host shows itself
 * @property {function(Object, Object): {items: Array<Object>, run: function(string): void}} [valueOptions] a per-cell measure's options in
 *   its value menu (the VaR lens: horizon, confidence, scenario set)
 * @property {Array<{name: string, label: string}>} [customFunctions] the custom functions the server has enabled, offered as ƒ in the value menus
 * @property {function({formula: string, field: Object, value: Object, done: function(string, string): void}): void} [formulaEditor] the
 *   host's formula editor for Custom ƒ… (default: a text field; the server checks the formula when it answers)
 * @property {(boolean|GridCharts)} [charts] charts of the grid: a chart docked beside
 *   (dock right) or under (bottom) the grid, of its last range or its pivot, with a settings pane; with crossFilter a click on a mark of a pivot chart
 *   filters the grid; open docks one at once, else grid.charts.open('range' | 'pivot') does; the part drishti-grid-charts is loaded on first use
 * @property {GridModel} [model] draw this model rather than make one
 * @property {boolean} [chrome=true] false: the grid alone, without its layout's chrome (no command line, toolbar, wells, function keys,
 *   status bar or Explain drawer): a panel inside a page that has its own (the keys, menus and Explain hook still work)
 */

/**
 * The grid, drawn: a layout around the engine's model, with the plain JavaScript API every host uses (the web component wraps it).
 */
export class Grid extends GridBase {
  /**
   * @param {HTMLElement} host the element the grid fills
   * @param {GridViewOptions} options
   */
  constructor(host, options) {
    super();
    if (!host || !host.ownerDocument) { throw new Error('a grid needs an element to fill'); }
    const o = this.o = renamedOptions(Object.assign({}, options));        // earlier spellings (5.0.0) moved to their new names
    if (Array.isArray(o.columns)) { o.columns = o.columns.map(renamedColumn); }
    this.host = host;
    this.doc = host.ownerDocument;
    /** @type {boolean} the grid reads right to left (E37): the option dir 'rtl', or 'auto' (the default) when the page or an ancestor says dir=rtl; columns, pins, scroll and the resize handle mirror */
    this.rtl = directionOf(host, o.dir) === 'rtl';
    this.uid = 'dg' + (++seq);
    this.model = o.model || new GridModel(o);
    this.model.setEventTarget(host);
    this.formats = (o.conditionalFormats || []).slice();
    this.ui = { pinTotals: o.pinTotals !== false, hidden: new Set(), widths: {}, grandColumn: o.grandColumn !== false, groupTotals: o.columnGroupTotals !== false,
      phoneMeasure: null, fieldsOpen: false };
    this.flash = new FlashTracker({ flashMs: (o.live && o.live.flashMs) || 1000 });
    this.draft = null;
    this.draftDirty = false;
    this.ex = null;
    this.exOpen = false;
    this.phone = false;
    this.listeners = [];
    this.menu = new Menu(this.doc, { onClose: () => {} });
    host.classList.add('dg');
    host.setAttribute('data-layout', this.model.layout);
    host.setAttribute('data-density', this.model.density);
    if (o.chrome === false) { host.setAttribute('data-chrome', 'none'); }
    this.paintTheme();
    this.notes = new Notes(host, this.uid);
    this.wells = new WellsView(this);
    this.body = new GridBody(this);
    this.editor = new CellEditor(this);
    buildShell(this);
    this.wire();
    if (o.findInGrid) { this.tool('find', (p) => { this.find = p.attachFind(this); this.body.schedule(); }); }
    if (o.editing && o.editing.batch) { this.tool('batch', (p) => { this.batch = p.attachBatch(this); this.body.schedule(); }); }
    if (o.fillHandle || o.rangeHandle) { need('grid.fill', 'fill').then((p) => p.attach(this), () => {}); /* silent: a page without the part keeps the grid as it was */ }
    if (o.charts) { need('grid.charts', 'charts').then((p) => p.attach(this, o.charts), () => {}); }          // E30, E31: a chart docked beside or under the grid
    if (o.headingDrag || o.groupWell) { need('grid.headings', 'headings').then((p) => p.attach(this), () => {}); }
    if (o.sidePanel) { need('grid.chrome', 'sidebar').then((p) => p.attach(this), () => {}); }
    if ((o.columns || []).some((c) => c.rowSpan !== undefined && c.rowSpan !== null)) { this.tool('spans', (p) => p.attach(this)); }
    if (o.alignWith && o.alignWith.length) { this.tool('align', (p) => p.alignGrids([this].concat(o.alignWith))); }
    if (o.rowDrag) { need('grid.chrome', 'rowdrag').then((p) => p.attach(this), () => {}); }
    if (o.statusItems || o.menuItems || o.cellNotes || o.pinRows || o.overlay || (o.columns || []).some((c) => c.tooltip || c.tooltipField || c.headerTooltip)) { need('grid.chrome', 'extras').then((p) => p.attach(this), () => {}); }
    if (o.pivotOptions) { this.model.pivotExtra = Object.assign({}, renamedOptions(o.pivotOptions)); }
    if (o.pivot) { this.model.wells.setState(o.pivot); this.model.setPivotMode(true); }
    host.addEventListener('keydown', (e) => this.wells.hostKey(e));      // R C V F, Shift+V, \, Alt+arrows: the wells' keys
    this.watchSize();
    this.refresh();
  }

  /**
   * Runs a function now and after every new shell (a layout change draws the regions again): for the regions a lazy part adds.
   * @param {function(Object, Object): void} fn called with the grid and its regions
   * @returns {void}
   */
  onShell(fn) { (this.shellHooks = this.shellHooks || []).push(fn); fn(this, this.regions); }

  /**
   * Runs a function with an optional tool of drishti-grid-tools (find, batch, setfilter, advanced): now when the part is loaded, else when it has loaded.
   * @param {string} name
   * @param {function(Object): void} fn
   * @returns {void}
   */
  tool(name, fn) {
    const have = provided('grid.tools', name);
    if (have) { fn(have); } else { need('grid.tools', name).then(fn, () => {}); }
  }

  /** @private the model's events */
  wire() {
    const m = this.model;
    const on = (name, fn) => this.listeners.push(m.on(name, fn));
    on('changed', (p) => {
      if (p.what === 'columns' || p.what === 'pivot' || p.what === 'state') { this._disp = null; }
      if (p.what === 'rows' || p.what === 'pivot' || p.what === 'columns') { this.body.collapseLists(); this.body.invalidate(); }
      if (p.what === 'pivot' || p.what === 'state') { this.chromeSoon(); }
      if (p.what === 'state') {
        this.host.setAttribute('data-layout', m.layout);
        this.host.setAttribute('data-density', m.density);
        this.paintTheme();
      }
      this.body.schedule();
      this.statusSoon();
    });
    on('rowsChanged', () => { this.flash.arm(); this.body.invalidate(); this.body.schedule(); });
    on('serverTotalsUpdated', () => { this.flash.arm(); this.body.invalidate(); this.body.schedule(); });
    on('refused', (p) => this.say(p.words));
    on('pivotError', (p) => this.say('The pivot could not be computed: {why}', { why: p.error && p.error.message ? p.error.message : p.error }));
    on('sortChanged', (p) => announce(p.sortModel.length ? tg('Sorted by {columns}', { columns: p.sortModel.map((s) => tg(s.sort === 'asc' ? '{name} ascending' : '{name} descending', { name: this.headerOf(s.colId) })).join(', ') }) : tg('Sort cleared')));
    on('filterChanged', () => announce(tg('Filter changed: {n} rows', { n: m.rowCount() })));
    on('pivotChanged', (p) => { announce(tg('Pivot: {n} rows', { n: p.rows })); this.flash.reset(); });
    this.body.scroller.addEventListener('keydown', (e) => onKey(this, e));
    this.body.scroller.addEventListener('paste', (e) => {
      if (e.target.closest && e.target.closest('.dg-editor')) { return; }
      const cd = e.clipboardData, html = cd ? cd.getData('text/html') : '', t = cd ? cd.getData('text/plain') : '';
      if (!html && !t) { return; }
      e.preventDefault();
      // a spreadsheet's HTML table keeps its cells apart, whatever the text form did: read by the part drishti-grid-clipboard (loaded on first use)
      const part = html ? provided('grid.clipboard', 'html') : null;
      if (html && !part) { need('grid.clipboard', 'html').then((p) => this.pasteRows(p.parseHtmlTable(html), t), () => this.pasteText(t)); return; }
      this.pasteRows(part ? part.parseHtmlTable(html) : null, t);
    });
    this.body.scroller.addEventListener('cut', (e) => {
      if (e.target.closest && e.target.closest('.dg-editor')) { return; }
      e.preventDefault();
      runAction(this, 'cut');
    });
    on('changed', (p) => { if (p.what === 'edit') { this.body.invalidate(); this.body.schedule(); } });
  }

  /** @private follows the element's width: a phone below phoneWidth */
  watchSize() {
    const win = this.doc.defaultView;
    const check = () => {
      const w = this.host.clientWidth || win.innerWidth;
      const phone = w > 0 && w < (this.o.phoneWidth || PHONE_WIDTH);
      if (phone !== this.phone) {
        this.phone = phone;
        this.host.toggleAttribute('data-phone', phone);
        this._disp = null;
        this.emitView('phoneChanged', { phone: phone, width: w });
        this.refresh();
      } else if (w !== this.lastWidth && this.model.columns.all().some((c) => c.flex > 0)) { this._disp = null; this.body.schedule(); }   // flex columns follow the width
      else { this.body.schedule(); }
      this.lastWidth = w;
    };
    if (win.ResizeObserver) { this.ro = new win.ResizeObserver(check); this.ro.observe(this.host); }
    else { this.onResize = check; win.addEventListener('resize', check); }
    check();
  }

  /** @private */
  chromeSoon() {
    if (this.chromeFrame) { return; }
    this.chromeFrame = this.doc.defaultView.requestAnimationFrame(() => { this.chromeFrame = 0; this.renderChrome(); });
  }

  /** @private */
  statusSoon() {
    if (this.statusFrame) { return; }
    this.statusFrame = this.doc.defaultView.requestAnimationFrame(() => { this.statusFrame = 0; renderStatus(this); });
  }

  /**
   * Draws everything again now (the chrome and the rows in view).
   * @returns {void}
   */
  refresh() { this._disp = null; this.body.invalidate(); this.renderChrome(); this.body.render(); renderStatus(this); }

  /**
   * Draws the chrome again: toolbar, wells, command line, function keys, status bar and the Explain area.
   * @returns {void}
   */
  renderChrome() { renderChrome(this); }

  // ---- focus, ranges, Explain ----------------------------------------------------------------------------------------------------------
  /**
   * The focus moved (a click or a key): the rows drawn again, the status bar, and Explain following the selection where it is open.
   * @param {boolean} scroll scroll the focus into view
   * @returns {void}
   */
  afterFocus(scroll) {
    if (scroll) { this.body.scrollToFocus(); }
    this.body.schedule();
    this.statusSoon();
    const f = this.model.navigator.focus;
    if (f && this.exOpen && this.o.explain && this.model.layout !== 'panel') {
      // the cell already explained (a click explains it and focuses it): never drawn again, so what the reader does in it stays
      if (this.ex && !this.ex.error && this.ex.row === f.row && this.ex.col === f.col) { return; }
      const win = this.doc.defaultView;
      win.clearTimeout(this.exTimer);
      // the follow is dropped when Explain closed meanwhile (Escape right after a move): a closed drawer stays closed
      this.exTimer = win.setTimeout(() => { this.exTimer = 0; if (this.exOpen) { this.explain(f.row, f.col); } }, 120);
    } else if (this.exOpen && this.model.layout === 'panel') { this.closeExplain(); }
  }

  /**
   * A drag across cells ended.
   * @returns {void}
   */
  afterRange() { this.body.schedule(); renderStatus(this); }

  /**
   * Says a row's new open state to a screen reader.
   * @param {number} r
   * @returns {void}
   */
  announceRow(r) {
    const x = this.model.rowAt(r);
    if (!x) { return; }
    const open = x.kind === 'pivot' ? x.entry.expanded : x.expanded;
    announce(tg(open ? 'Expanded {name}' : 'Collapsed {name}', { name: x.kind === 'pivot' ? x.entry.label : x.value }));
  }

  /**
   * Explains a cell through the Explain hook, in the layout's place for it (drawer, card or split pane).
   * @param {number} r
   * @param {number} c
   * @returns {Promise<*>}
   */
  explain(r, c) {
    if (!this.o.explain) { this.say('This grid has no Explain hook'); return Promise.resolve(null); }
    const ex = this.ex = { row: r, col: c, loading: true, result: null, error: null };
    this.exOpen = true;
    renderExplainArea(this);
    return this.model.explain(r, c).then((res) => {
      if (this.ex !== ex) { return res; }
      ex.loading = false;
      ex.result = res;
      renderExplainArea(this);
      const ctx = this.model.cellContext(r, c);
      this.emitView('explainShown', { context: ctx, result: res });
      announce(tg('Explain: {what}', { what: res && res.title ? res.title + ' ' + (res.value || '') : (ctx ? ctx.header + ' ' + ctx.text : '') }));
      return res;
    }, (err) => { if (this.ex === ex) { ex.loading = false; ex.error = err; renderExplainArea(this); } return null; });
  }

  /**
   * Explains the focused cell.
   * @returns {Promise<*>}
   */
  explainFocused() { const f = this.model.navigator.focus; return f ? this.explain(f.row, f.col) : Promise.resolve(null); }

  /**
   * Closes Explain.
   * @returns {void}
   */
  closeExplain() {
    if (this.exTimer) { this.doc.defaultView.clearTimeout(this.exTimer); this.exTimer = 0; }   // a pending follow never opens it again
    this.ex = null;
    this.exOpen = false;
    renderExplainArea(this);
  }

  /**
   * Says something at the grid's foot (a live region), in the page's language.
   * @param {string} text the sentence, an entry of the grid's word table; with vars its places are written as {name}
   * @param {Object<string, *>=} vars the values for the places of text
   * @returns {void}
   */
  say(text, vars) { this.notes.say(vars ? tg(text, vars) : tr(text)); }          // a sentence built from values: one entry with places (vars)

  /**
   * Opens the column menu of a shown column.
   * @param {number} c
   * @param {Element} anchor
   * @returns {void}
   */
  openColumnMenu(c, anchor) { openColumnMenu(this, c, anchor); }

  /**
   * Opens the context menu of a cell.
   * @param {number} r
   * @param {number} c
   * @param {{x: number, y: number}} at
   * @returns {void}
   */
  openCellMenu(r, c, at) { openCellMenu(this, r, c, at); }

  /**
   * Runs one of the view's actions by id (a toolbar button, a function key, a menu item): explain, copy, copy-headers, export-csv,
   * export-xlsx, chart, drill, group, pin-totals, expand-all, collapse-all, toggle-pivot, save-view, ...
   * @param {string} id
   * @param {Object} [arg]
   * @returns {*}
   */
  runAction(id, arg) { return runAction(this, id, arg); }

  // ---- editing (drishti_grid-edit.js, drishti_grid-editors.js) ------------------------------------------------------------------------
  /**
   * Starts editing a cell (Enter, F2, a double click or typing do it); a checkbox turns at once.
   * @param {number} r
   * @param {number} c
   * @param {{initial: string}} [o] a typed character that replaces the value
   * @returns {boolean} whether editing started
   */
  startEditing(r, c, o) { return this.editor.start(r, c, o); }

  /**
   * Stops editing: saves the value (cancel false) or leaves the cell as it was.
   * @param {boolean} [cancel]
   * @returns {Promise<boolean>} whether a value was saved
   */
  stopEditing(cancel) { if (cancel) { this.editor.cancel(); return Promise.resolve(false); } return this.editor.commit(null); }

  /**
   * Takes the last edit transaction back.
   * @returns {Promise<?Object>}
   */
  undo() { return this.model.editing.undo().then((tx) => { if (tx) { this.say(tx.edits.length === 1 ? 'Undone: {n} cell' : 'Undone: {n} cells', { n: tx.edits.length }); } else { this.say('Nothing to undo'); } return tx; }, (e) => { this.say('Not undone: {why}', { why: e.message }); return null; }); }

  /**
   * Does the last undone edit transaction again.
   * @returns {Promise<?Object>}
   */
  redo() { return this.model.editing.redo().then((tx) => { if (tx) { this.say(tx.edits.length === 1 ? 'Redone: {n} cell' : 'Redone: {n} cells', { n: tx.edits.length }); } else { this.say('Nothing to redo'); } return tx; }, (e) => { this.say('Not redone: {why}', { why: e.message }); return null; }); }

  /**
   * Pastes tab-separated text (from Excel) at the focus, or fills the selected range with one value; one transaction.
   * @param {string} text
   * @returns {Promise<Object>} {transaction, pasted, skipped, problems}
   */
  pasteText(text) { return this.pasteRows(null, text); }

  /**
   * Pastes cells (the rows read from an HTML table, else the tab-separated text) at the focus or over the selected ranges; one transaction.
   * @param {?string[][]} rows
   * @param {string} text used when rows is null
   * @returns {Promise<Object>} {transaction, pasted, skipped, problems}
   */
  pasteRows(rows, text) {
    const m = this.model, f = m.navigator.focus, gs = m.selection.ranges;
    if (!f && !gs.length) { this.say('Pick a cell to paste into'); return Promise.resolve({ transaction: null, pasted: 0, skipped: 0, problems: [] }); }
    const ats = gs.map((g) => ({ r: Math.min(g.r1, g.r2), c: Math.min(g.c1, g.c2), r2: Math.max(g.r1, g.r2), c2: Math.max(g.c1, g.c2) })), at = ats.length > 1 ? ats : ats.length ? ats[0] : { r: f.row, c: f.col };
    return m.editing.pasteBlock(rows || parseTsv(text), at).then((res) => {
      const words = 'Pasted ' + res.pasted + (res.pasted === 1 ? ' cell' : ' cells') + (res.skipped ? '; ' + res.skipped + ' cannot be edited' : '') + (res.problems.length ? '; ' + res.problems.length + ' not valid: ' + res.problems[0].message : '');
      this.say(words);
      return res;
    }, (e) => { this.say('Not pasted: {why}', { why: e.message }); return { transaction: null, pasted: 0, skipped: 0, problems: [{ message: e.message }] }; });
  }

  /**
   * A four-eyes proposal of an edit was decided: approved keeps the values, rejected puts them back.
   * @param {string} proposalId
   * @param {('approved'|'rejected')} decision
   * @returns {boolean}
   */
  resolveProposal(proposalId, decision) { const ok = this.model.editing.resolveProposal(proposalId, decision); if (ok) { this.say(decision === 'approved' ? 'Proposal {id} approved' : decision === 'rejected' ? 'Proposal {id} rejected' : 'Proposal {id}: {decision}', { id: proposalId, decision }); } return ok; }

  /**
   * Follows a filter bar's filter model on a bus (GridModel.followFilters).
   * @param {Object} bus drishti-core's EventBus
   * @param {{channel: string, source: string}} [o]
   * @returns {function(): void} stops following
   */
  followFilters(bus, o) { const off = this.model.followFilters(bus, o); this.listeners.push(off); return off; }

  // ---- the public API ---------------------------------------------------------------------------------------------------------------------
  /**
   * Changes the layout: 'wells', 'panel' or 'terminal'.
   * @param {('wells'|'panel'|'terminal')} layout
   * @returns {void}
   */
  setLayout(layout) {
    if (LAYOUTS.indexOf(layout) < 0) { throw new Error('no layout ' + layout + ' (' + LAYOUTS.join(', ') + ')'); }
    this.model.setLayout(layout);
    this.closeExplain();
    buildShell(this);
    this.refresh();
    this.emitView('layoutChanged', { layout: layout });
  }

  /** @private this grid's theme parameters as custom properties on its own element (the ones no longer set are taken off) */
  paintTheme() {
    const want = themeStyle(this.model.theme), st = this.host.style;
    (this.themed || []).forEach((p) => { if (!(p in want)) { st.removeProperty(p); } });
    Object.keys(want).forEach((p) => st.setProperty(p, want[p]));
    this.themed = Object.keys(want);
  }

  /**
   * Sets theme parameters of this grid only, with no reload (spacing, headSpacing, fontSize, rowLine, columnLine, stripe, hover, headBackground,
   * accent; null clears one). Throws on a name or a value that is not allowed.
   * @param {Object<string, (string|number|null)>} params
   * @returns {void}
   */
  setTheme(params) { this.model.setTheme(params); this.body.invalidate(); this.refresh(); }

  /**
   * Sets a row height of any size (16 to 160 px) in place of the density's; null goes back to the density's.
   * @param {?number} px
   * @returns {void}
   */
  setRowHeight(px) { this.model.setRowHeight(px); this.body.invalidate(); this.refresh(); }

  /**
   * Changes the density: 'comfortable', 'compact' or 'terminal'.
   * @param {('comfortable'|'compact'|'terminal')} density
   * @returns {void}
   */
  setDensity(density) {
    if (!DENSITIES[density]) { throw new Error('no density ' + density); }
    this.model.setDensity(density);
    this.refresh();
    this.emitView('densityChanged', { density: density });
  }

  /**
   * Turns the pivot on or off.
   * @param {boolean} on
   * @returns {Promise<void>}
   */
  setPivotMode(on) { this.closeExplain(); this.model.navigator.setFocus(null); this.model.selection.clearRanges(); return this.model.setPivotMode(on).then(() => this.renderChrome()); }

  /**
   * Sets the wells and turns the pivot on.
   * @param {{rows: string[], columns: string[], values: Array<{colId: string, agg: string}>, filters: Array}} wells
   * @returns {Promise<void>}
   */
  setPivot(wells) { this.model.wells.setState(wells); return this.setPivotMode(true); }

  /**
   * Replaces the conditional formats.
   * @param {import('./drishti_grid-ui.js').ConditionalFormat[]} rules
   * @returns {void}
   */
  setConditionalFormats(rules) { this.formats = (rules || []).slice(); this.body.invalidate(); this.body.schedule(); }

  /**
   * Replaces the rows (client-side).
   * @param {Object[]} rows
   * @returns {void}
   */
  setRows(rows) { this.model.rowModel.setRows(rows); if (this.model.pivotMode) { this.model.runPivot(); } this.flash.reset(); }

  /**
   * Adds, changes and removes rows by id at once; the figures that changed flash.
   * @param {{add: Object[], update: Object[], remove: string[]}} changes
   * @returns {Object} what changed
   */
  applyChanges(changes) { return this.model.applyChanges(changes); }

  /**
   * Gathers changes with the others of the next few milliseconds and applies them together (a live feed).
   * @param {{add: Object[], update: Object[], remove: string[]}} changes
   * @returns {Promise<Object>} what the batch changed
   */
  queueChanges(changes) { return this.model.queueChanges(changes); }

  /**
   * The earlier spelling of applyChanges (until 6.0.0).
   * @deprecated use applyChanges
   * @param {{add: Object[], update: Object[], remove: string[]}} tx
   * @returns {Object}
   */
  applyTransaction(tx) { return this[renamedMethod('applyTransaction')](tx); }

  /**
   * The earlier spelling of queueChanges (until 6.0.0).
   * @deprecated use queueChanges
   * @param {{add: Object[], update: Object[], remove: string[]}} tx
   * @returns {Promise<Object>}
   */
  applyTransactionAsync(tx) { return this[renamedMethod('applyTransactionAsync')](tx); }

  /**
   * Connects a live feed (drishti_live.js).
   * @param {{subscribe: function(function(Object): void): function(): void}} feed
   * @returns {function(): void} disconnects
   */
  connectLive(feed) { const off = this.model.connectLive(feed); this.live = true; this.renderChrome(); return () => { off(); this.live = false; this.renderChrome(); }; }

  /**
   * A cell's element by its place (the grid may sit in a shadow root, where the document does not look).
   * @param {number} r
   * @param {number} c
   * @returns {?HTMLElement}
   */
  cellEl(r, c) { const root = this.body.scroller.getRootNode(), id = this.uid + '-r' + r + '-c' + c; return root && root.getElementById ? root.getElementById(id) : this.doc.getElementById(id); }

  /**
   * Puts the focus on a cell (and the range there) and scrolls it into view.
   * @param {number} r
   * @param {number} c
   * @returns {void}
   */
  focusCell(r, c) { this.model.cellClicked(r, c, {}); this.afterFocus(true); this.body.scroller.focus({ preventScroll: true }); }

  /**
   * Everything a person set, to keep and give back: the model's state and the view's (pinned totals, hidden columns, widths, formats).
   * @returns {Object}
   */
  getState() {
    return Object.assign(this.model.getState(), { view: { pinTotals: this.ui.pinTotals, hidden: Array.from(this.ui.hidden), widths: Object.assign({}, this.ui.widths),
      grandColumn: this.ui.grandColumn, groupTotals: this.ui.groupTotals, formats: this.formats.slice() },
      scroll: { top: this.body.scroller.scrollTop, left: this.body.scroller.scrollLeft },
      details: Array.from(this.body.openDetails).map((r) => this.model.idAt(r)).filter((id) => id !== null) });
  }

  /**
   * Gives back a kept state.
   * @param {Object} s
   * @returns {Promise<void>}
   */
  setState(s) {
    if (s.view) {
      this.ui.pinTotals = s.view.pinTotals !== false;
      this.ui.hidden = new Set(s.view.hidden || []);
      this.ui.widths = Object.assign({}, s.view.widths);
      this.ui.grandColumn = s.view.grandColumn !== false;
      this.ui.groupTotals = s.view.groupTotals !== false;
      if (s.view.formats) { this.formats = s.view.formats.slice(); }
    }
    const layout = s.layout && s.layout !== this.model.layout ? s.layout : null;
    return this.model.setState(s).then(() => {
      if (layout) { buildShell(this); }
      this.refresh();
      (s.details || []).forEach((id) => { const r = this.model.rowModel.indexOfId(id); if (r >= 0) { this.body.setDetail(r, true); } });
      if (s.scroll) { this.body.render(); this.body.scroller.scrollTop = +s.scroll.top || 0; this.body.scroller.scrollLeft = +s.scroll.left || 0; this.body.schedule(true); }
    });
  }

  /**
   * Listens to a grid event (GRID_EVENTS) or a view event (VIEW_EVENTS).
   * @param {string} name
   * @param {function(Object, string): void} fn
   * @returns {function(): void} stops listening
   */
  on(name, fn) { return this.model.on(name, fn); }

  /**
   * Emits a view event on the grid's bus and as a DOM event on the element (drishti:<kebab-name>).
   * @param {string} name one of VIEW_EVENTS
   * @param {Object} [detail]
   * @returns {void}
   */
  emitView(name, detail) {
    if (VIEW_EVENTS.indexOf(name) < 0) { throw new Error('not a view event: ' + name); }
    this.model.events.emit(name, detail || {});
    const ev = 'drishti:' + name.replace(/[A-Z]/g, (ch) => '-' + ch.toLowerCase());
    this.host.dispatchEvent(new this.doc.defaultView.CustomEvent(ev, { detail: detail || {}, bubbles: true, composed: true }));
  }

  /**
   * Takes the grid out of its element: listeners, menus, notes.
   * @returns {void}
   */
  destroy() {
    this.editor.cancel();
    this.listeners.forEach((off) => off());
    this.body.destroy();
    this.menu.close();
    this.notes.destroy();
    if (this.ro) { this.ro.disconnect(); }
    if (this.onResize) { this.doc.defaultView.removeEventListener('resize', this.onResize); }
    this.model.setEventTarget(null);
    this.host.textContent = '';
    this.host.classList.remove('dg');
  }
}

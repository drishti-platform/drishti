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
/* The grid model: the one object a layout draws. Columns, a row model (client-side rows in the page, or server-side blocks), the pivot
   (wells, open state, the answer: computed in the browser for rows in the page, asked of the server for the rest, non-additive totals
   always the server's), selection, keyboard focus, the viewport, export, copy and the Explain hook. It knows nothing of the DOM or of
   the layout: wells, panel and terminal are shells over the same state (getState carries the layout's name only to give it back). */
import { EventBus, need } from '../../drishti-kernel/src/drishti_index.js';
import { ColumnModel, getValue, formatValue, restrictedWords } from './drishti_columns.js';
import { Viewport } from './drishti_viewport.js';
import { SelectionModel, rangeStats, toTsv, rangeCells } from './drishti_selection.js';
import { GridNavigator } from './drishti_keyboard.js';
import { WellsModel } from './drishti_wells.js';
import { PivotState, memberText } from './drishti_pivot.js';
import { resultColumns, cellValue } from './drishti_pivot-answer.js';
import { GridLive } from './drishti_grid-live.js';
import { GridEditing } from './drishti_grid-edit.js';
import { GridModelBase, LAYOUTS, DENSITIES } from './drishti_grid-model-base.js';
import { renamedOptions, renamedColumn, renamedEvent, renamedMethod } from './drishti_renamed.js';
import { parseAdvanced, formatAdvanced, compileAdvanced } from './drishti_advanced-filter.js';
import { rowModelFor } from './drishti_row-model.js';
import { rowHeightOf, themeStyle } from './drishti_grid-look.js';
import { cycleSort } from '../../drishti-values/src/drishti_index.js';
import { filterTopic } from '../../drishti-kernel/src/drishti_index.js';

/**
 * A cell's context (cellContext): what Explain, the rows behind a cell and their events carry. Every key is optional and the object stays open
 * (a host may add its own); the keys named here are typed.
 * @typedef {Object} GridCellContext
 * @property {number} [row] the row in the view
 * @property {number} [col] the column in the view
 * @property {string} [columnId] the column's id
 * @property {string} [header] the column's header
 * @property {*} [value] the cell's value
 * @property {string} [text] the cell's text as shown
 * @property {boolean} [additive] whether the figure adds up
 * @property {*} [kind] the row's kind: 'pivot', 'group' or 'leaf'
 * @property {Object<string, string>} [coords] a pivot cell: its coordinates, field to member
 * @property {string[]} [path] a group row: the members of its path, as text (a number or a blank member as the grid shows it)
 * @property {*} [measure] a pivot cell: its measure
 * @property {*} [members] a pivot cell: its members
 * @property {*} [rowId] a leaf (or a tree group) row: its id
 * @property {*} [data] a leaf (or a tree group) row: its record
 * @property {*} [view] a pivot cell: the pivot's view
 */

/**
 * @typedef {Object} GridOptions
 * @property {import('./drishti_columns.js').ColumnDef[]} columns
 * @property {Object[]} [rows] client-side rows
 * @property {import('./drishti_server-rows.js').Datasource} [datasource] server-side rows (instead of rows)
 * @property {function(Object, number): string} [getRowId]
 * @property {('wells'|'panel'|'terminal')} [layout='wells']
 * @property {('comfortable'|'compact'|'terminal')} [density='compact']
 * @property {number} [rowHeight] a row height of any size, 16 to 160 px, in place of the density's
 * @property {Object<string, (string|number)>} [theme] this grid's theme parameters (spacing, headSpacing, fontSize, rowLine, columnLine, stripe, hover, headBackground, accent): each sets one CSS custom property on this grid only; changed with setTheme, no reload
 * @property {Array<{when: (Function|import('./drishti_grid-look.js').DataRule), class: string}>} [rowRules] classes a leaf row takes when its rule holds, in order: `when` is
 *   a function of the row and its place, or a data rule ({field, op, value}, a list for all, {any: [...]}, {not: rule}); a column's cellRules
 *   does the same for its cells
 * @property {function({view: Object}, AbortSignal, Object[]): Promise<Object>} [serverPivot] asks a server pivot (the body of the host's pivot query; the third argument: the rows in the page, for an inline pivot); needed for a pivot of server-side rows, for the non-additive
 *   totals of a local pivot, and for every pivot when clientAggregation is false
 * @property {boolean} [clientAggregation=true] false: the browser computes no figure (a server's policy): group
 *   figures and every pivot are the server's
 * @property {function(Object): Promise<*>} [explain] the Explain hook: given a cell's context, the explanation (a layout shows it)
 * @property {('single'|'multiple'|'none')} [rowSelection='multiple']
 * @property {number} [blockSize] server-side rows per request
 * @property {function({groupBy: string[], groups: Array<{path: string[], columns: string[]}>}): Promise<Array<{path: string[], values: Object}>>} [serverGroupTotals]
 *   the server's figures of row groups for their non-additive columns (VaR, ES), asked when grouping and again after updates (debounced)
 * @property {{asyncWaitMs: number, flashMs: number, serverDebounceMs: number}} [live] the live data's timings (drishti_grid-live.js)
 * @property {{writeBack: function(Object): Promise<Object>, fourEyes: boolean, undoLimit: number}} [editing] cell editing
 *   (drishti_grid-edit.js): the server's write-back hook (each edit transaction; it answers applied, refused or proposed), four eyes
 * @property {string} [locale] how typed and pasted numbers are read (de-DE: 1.250,5)
 * @property {Array<(string|{name: string, label: string})>} [serverFuncs] aggregations only the server computes (median, var_samp,
 *   stddev_samp), offered in the wells and menus beside the browser's; a value with one is always asked of the server
 * @property {string[]} [valueFuncs] the browser's aggregations offered in the wells and menus (default: every one of VALUE_FUNCS; a server
 *   pivot offers those its server knows)
 * @property {function(Object): ?(string|Object|function(*, Object): string)} [pivotFormat] a pivot measure's format, given the answer's
 *   measure ({label, id, kind, unit, showAs}); default: its value column's
 * @property {boolean} [cellFormulas] a cell whose supplied value is text that begins with "=" is a formula of its row (E39: spreadsheet-style arithmetic over the row's
 *   other columns, NOTIONAL@T7 for another row's; #DIV/0! and the like are values); the part drishti-grid-formula is loaded on first use. A column with `formula` is calculated
 * @property {{render: function(Object, Document): (Node|string|Promise), load: function(Object, Document): Promise, grid: (Object|function(Object): Object), height: (number|string), maxHeight: number, isMaster: function(Object): boolean}} [detail]
 *   master-detail rows: a leaf row opens a detail panel under it. The content is render (the row and the document to a Node or text, or a promise of them), load (a promise
 *   of a Node or text: the panel says Loading until it lands), or grid (a nested grid, {columns, rows: a function of the row | field: the row's own array, default
 *   "children", maxHeight, options}, its rows at once or by promise); height in pixels (default 160) or "auto" (the content's height, up to maxHeight, 480);
 *   isMaster: which rows have one, default all. The twisty in the first cell, Alt+Down opens (again: moves into the panel) and Alt+Up closes the focused row's
 *   (inside the panel, Escape or Alt+Up goes back to the row); a sort, a filter or a new answer closes them
 * @property {function(Object): ?{cls: string, title: string, style: Object<string, string>, before: Node, content: Node, after: (string|Node)}} [decorateCell]
 *   a host's marks on a cell, given its context (cellContext with value and text): classes (a comment, a change since a date), a hover
 *   note, colours (color, background-color, font-weight, font-style: a conditional format), a node before the figure (an icon), a node
 *   in its place (a link holding the same text), and a node or words after it (a sparkline, a delta); it shows, it never changes a figure
 * @property {boolean} [treeData=false] the rows make a tree by their paths (getTreePath): nodes open and close, a node no row names carries
 *   its figures as a group (the server's when clientAggregation is false); the first shown column holds the node's key. With a
 *   datasource, the server answers the tree a level at a time (hasChildren, getTreeKey)
 * @property {function(Object): string[]} [getTreePath] tree data: the keys from the top of the tree down to the row, as a list
 * @property {(function(Object): *)|string} [getParentId] tree data: rows that name their parent (the parent's row id; none for a top row) instead of a path: a function of the row, or `parentIdField` the field
 * @property {(function(Object): string)|string} [getTreeLabel] tree data with getParentId: the words the tree column shows for a node (default: its id); `treeLabelField` the field
 * @property {('ancestors'|'descendants')} [treeFilterMode='ancestors'] tree data: a row that passes the filters keeps the nodes above it; 'descendants' keeps what is below it as well
 * @property {boolean} [treeRollup=false] tree data: a node that has a row and children shows the figures of its own row and everything below it (default: its own row's)
 * @property {function(Object): boolean} [hasChildren] tree data read from a datasource: true when a row the server sent has rows under it; the
 *   tree column shows it as a node, and opening it asks the datasource for the next level (groupKeys: the node's path)
 * @property {function(Object): string} [getTreeKey] tree data read from a datasource: the row's own key at its level, shown in the tree
 *   column; a node's path is the keys of the nodes above it followed by this one
 * @property {number} [openLevels=0] how many levels of groups and tree nodes start open (0: none; -1: every level)
 */

/** @private E12: the row-number column (option rowNumbers): pinned left, the view position of each row, a handle that selects the row's cells */
function rowNumberColumn() {
  return { id: '__rownum', field: '__rownum', header: '#', rowNumber: true, system: true, pinned: 'left', width: 48, minWidth: 36, sortable: false, filterable: false,
    resizable: false, canGroup: false, canPivot: false, canAggregate: false, agg: null, additive: false, type: 'text' };
}

/**
 * The grid model.
 */
export class GridModel extends GridModelBase {
  /** @param {GridOptions} o */
  constructor(o) {
    super();
    if (!o || !o.columns) { throw new Error('a grid needs columns'); }
    o = renamedOptions(o);                                                 // earlier spellings (5.0.0) moved to their new names
    if (o.columns.some((c) => renamedColumn(c) !== c)) { o = Object.assign({}, o, { columns: o.columns.map(renamedColumn) }); }
    this.o = o;
    /** @type {EventBus} changed {what}: rows, columns, selection, focus, pivot, state; pivotError {error} */
    this.events = new EventBus();
    ['on', 'once', 'off'].forEach((k) => { const f = this.events[k].bind(this.events); this.events[k] = (name, fn) => f(renamedEvent(name), fn); });   // an event's earlier name
    this.columns = new ColumnModel(o.rowNumbers ? [rowNumberColumn()].concat(o.columns) : o.columns);
    if (Array.isArray(o.columnGroupsClosed)) { this.columns.setClosedGroups(o.columnGroupsClosed); }
    this.layout = LAYOUTS.indexOf(o.layout) >= 0 ? o.layout : 'wells';
    this.density = DENSITIES[o.density] ? o.density : 'compact';
    /** @type {?number} a row height of any size in px (E38), or null: the density's */
    this.rowHeightPx = rowHeightOf(o.rowHeight);
    /** @type {Object<string, (string|number)>} this grid's theme parameters (E38) */
    this.theme = o.theme ? Object.assign({}, o.theme) : {};
    themeStyle(this.theme);
    this.rowModel = rowModelFor(o, this.columns);
    if (this.wantsFormulas()) { this.askFormulas(); }       // E39: the lazy part makes the calculated columns work, then the grid draws again
    this.serverSide = !!o.datasource;
    this.viewport = new Viewport({ rowHeight: this.rowHeightPx || DENSITIES[this.density] });
    this.selection = new SelectionModel({ mode: o.rowSelection });
    this.wells = new WellsModel(this.columns);
    this.wells.serverFuncs = (o.serverFuncs || []).map((f) => (typeof f === 'string' ? { name: f, label: f } : { name: f.name, label: f.label || f.name }));
    this.wells.allowedFuncs = o.valueFuncs ? o.valueFuncs.slice() : null;
    this.wells.setHierarchies(o.hierarchies); this.showAs = (o.showAs || []).slice();   // one item per hierarchy; the forms of Show value as
    this.pivotState = new PivotState();
    this.pivotMode = false;
    this.pivotExtra = {};
    this.answer = null;
    this.sortModel = [];
    this.filterModel = {};
    this.navigator = new GridNavigator({
      rowCount: () => this.rowCount(), edgeOf: (r, c, dr, dc) => this.edgeOf(r, c, dr, dc), columnCount: () => this.shownColumns().length,
      pageSize: () => Math.max(1, Math.floor(this.viewport.height / this.viewport.rowHeight) - 1),
      isGroup: (r) => { const x = this.rowAt(r); return !!x && (x.kind === 'group' || (x.kind === 'pivot' && x.entry.expandable)); },
      isExpanded: (r) => { const x = this.rowAt(r); return !!x && (x.kind === 'group' ? x.expanded : x.kind === 'pivot' ? !!x.entry.expanded : false); },
      explain: !!o.explain, detailEnabled: () => this.detailEnabled(),
      pageTurn: (dir, row) => (this.rowModel.pageTurn ? this.rowModel.pageTurn(dir, row) : null)         // a pager turns the page at the edge of one
    });
    /** @type {GridLive} the typed events and the live data */
    this.live = new GridLive(this, o.live);
    /** @type {GridEditing} cell editing: transactions, undo and redo, paste, write-back and four eyes */
    this.editing = new GridEditing(this, Object.assign({ locale: o.locale }, o.editing));
    this.rowModel.events.on('rowsChanged', (p) => { this.viewport.setRowCount(this.rowCount()); this.events.emit('changed', { what: 'rows', reason: p.reason }); });
    this.rowModel.events.on('blockLoaded', (p) => this.live.emit('blockLoaded', p));
    this.rowModel.events.on('loadFailed', (p) => this.live.emit('blockFailed', p));
    const colEvent = { order: 'columnMoved', width: 'columnResized', pinned: 'columnPinned', visible: 'columnVisibilityChanged' };
    this.columns.events.on('changed', (p) => {
      if (p.what === 'columns' && !this.formulaAsk && this.wantsFormulas()) { this.askFormulas(); }
      this.events.emit('changed', { what: 'columns' });
      if (colEvent[p.what]) { const c = this.columns.get(p.id); this.live.emit(colEvent[p.what], { colId: p.id, width: c && c.width, pinned: c && c.pinned, visible: c && !c.hidden }); }
    });
    this.selection.events.on('changed', (p) => {
      this.events.emit('changed', { what: 'selection', which: p.what });
      if (p.what === 'rows') { this.live.emit('selectionChanged', { ids: this.selection.selectedIds() }); } else { this.live.emit('rangeChanged', { ranges: this.selection.ranges.slice() }); }
    });
    this.wells.events.on('changed', () => { if (this.pivotMode) { this.runPivot(); } });
    this.viewport.setRowCount(this.rowCount());
  }

  /** @private loads drishti-grid-formula (on the page; in Node it is imported) and attaches it to the columns as they are now */
  askFormulas() {
    if (!this.formulaAsk) {
      this.formulaAsk = need('grid.formula', 'formula').then((p) => { this.formulaPart = p; p.attach(this); }, () => {});
      this.columns.events.on('changed', (e) => { if (e && e.what === 'columns' && this.formulaPart && this.wantsFormulas()) { this.formulaPart.attach(this); } });
    }
    return this.formulaAsk;
  }

  /** @private whether any column has a formula, or cell formulas are on */
  wantsFormulas() { return !!(this.o.cellFormulas || this.columns.all().some((c) => c.formula)); }

  /**
   * Which row model the grid holds and why: {requested, name, reason} (shown in the grid's about).
   * @returns {{requested: string, name: string, reason: string}}
   */
  get rowModelChoice() { return this.rowModel.choice || { requested: 'default', name: 'client', reason: 'the default' }; }

  // ---- rows and columns as shown -----------------------------------------------------------------------------------------------------
  /**
   * How many rows are shown (groups and pivot rows included).
   * @returns {number}
   */
  rowCount() {
    if (this.pivotMode) { return this.answer ? this.pivotRows().length : 0; }
    return this.rowModel.rowCount();
  }

  /** @private the pivot's shown rows: every entry (a header row too: it carries the group's label) */
  pivotRows() { return this.answer ? this.answer.rows : []; }

  /**
   * The row at a display index: a leaf or group of the row model, or a pivot entry ({kind: 'pivot', entry}).
   * @param {number} i
   * @returns {?Object}
   */
  rowAt(i) {
    if (this.pivotMode) { const e = this.pivotRows()[i]; return e ? { kind: 'pivot', id: 'pivot:' + e.kind + ':' + e.key, depth: Math.max(0, (e.depth || 0) - 1), entry: e } : null; }
    return this.rowModel.rowAt(i);
  }

  /**
   * The shown columns: in grid mode the visible columns (pinned first); in pivot mode the row heading column, then the pivot's result
   * columns (one per column member, total and value).
   * @returns {Object[]}
   */
  shownColumns() {
    if (!this.pivotMode) { return this.columns.visible(); }
    if (this._pivotCols) { return this._pivotCols; }
    const a = this.answer;
    const dims = a ? a.rowDimensions : [];
    const head = { id: '__rows', header: dims.map((d) => { const c = this.columns.get(d); return c ? c.header : d; }).join(' › ') || 'Total', type: 'text', pinned: 'left', width: this.headWidth(), additive: true, rowHeader: true };
    const rc = a ? resultColumns(a) : [];
    const byLabel = {};
    (a ? a.measures || [] : []).forEach((x) => { byLabel[x.label] = x; });
    this._pivotCols = [head].concat(rc.map((r) => ({ id: r.id, header: r.headerPath.join(' › '), headerPath: r.headerPath, type: 'number', width: 120,
      colKey: r.colKey, measure: r.measure, kind: r.kind, additive: !r.server, format: this.measureFormat(r.measure, byLabel[r.measure]),
      approximate: !!byLabel[r.measure] && byLabel[r.measure].exact === false })));
    return this._pivotCols;
  }

  /** @private a measure's format: the host's pivotFormat for the answer's measure, else its column's */
  measureFormat(label, measure) {
    if (this.o.pivotFormat && measure) { const f = this.o.pivotFormat(measure); if (f) { return f; } }
    const labels = this.wells.toView().values.map((x) => x.as), i = labels.indexOf(label);
    const v = i >= 0 ? this.wells.state.values[i] : null;
    const c = v ? this.columns.get(v.colId) : null;
    return c && c.format ? c.format : 'amount0';
  }

  /**
   * A cell's raw value (a group's figure; a pivot cell's figure).
   * @param {number} r display row
   * @param {number} c shown column
   * @returns {*}
   */
  cellValue(r, c) {
    const row = this.rowAt(r), col = this.shownColumns()[c];
    if (!row || !col) { return undefined; }
    if (col.rowNumber) { return row.kind === 'leaf' || row.kind === 'pivot' || row.tree ? r + 1 : null; }          // E12: the row's place in the view
    if (row.kind === 'pivot') {
      if (col.rowHeader) { return row.entry.label; }
      if (row.entry.kind === 'header') { return null; }
      return cellValue(this.answer, row.entry.key, col.colKey, col.measure).value;
    }
    if (row.tree && c === 0) { return row.treeKey; }
    if (row.kind === 'group' || row.kind === 'footer') {
      if (c === 0) { return row.value; }
      if (row.tree && row.row && !row.aggregates) { return getValue(row.row, col); }      // a rolled-up node (treeRollup) shows its figures
      const agg = row.aggregates || (row.row || {});
      return agg[col.id] !== undefined ? agg[col.id] : null;
    }
    if (row.kind === 'loading') { return undefined; }
    return getValue(row.row, col);
  }

  /**
   * A cell's text as shown (formatted; a group's first cell its member and count; a pending figure "…").
   * @param {number} r
   * @param {number} c
   * @returns {string}
   */
  cellText(r, c) {
    const row = this.rowAt(r), col = this.shownColumns()[c];
    if (!row || !col) { return ''; }
    if (row.kind === 'loading') { return c === 0 ? '…' : ''; }
    const v = this.cellValue(r, c);
    if (row.kind === 'group' && c === 0) { return (v === null || v === undefined ? '(blank)' : String(v)) + (row.count !== undefined ? ' (' + row.count + ')' : ''); }
    if (row.kind === 'footer' && c === 0) { return (row.label ? row.label + ' ' : '') + (v === null || v === undefined ? '(blank)' : String(v)); }
    if ((row.kind === 'group' || row.kind === 'footer') && row.pendingServer && row.pendingServer.indexOf(col.id) >= 0) { return '…'; }
    if (row.kind === 'pivot') {
      if (col.rowHeader) { return String(v); }
      if (row.entry.kind === 'header') { return ''; }
      const cell = this.answer.cells[row.entry.key + '|' + col.colKey];
      if (cell && cell.texts && cell.texts[col.measure] !== undefined && cell.texts[col.measure] !== null) { return String(cell.texts[col.measure]); }
      const cv = cellValue(this.answer, row.entry.key, col.colKey, col.measure);
      if (cv.value === null && cv.note) { return '…'; }
      if (cv.value === null || cv.value === undefined) { return ''; }
      return (col.approximate ? '≈ ' : '') + (typeof cv.value === 'string' ? cv.value : formatValue(cv.value, col));
    }
    return formatValue(v, col, row.row);
  }

  // ---- sorting, filtering, grouping ----------------------------------------------------------------------------------------------------
  /**
   * Sorts by a sort model.
   * @param {Array<{colId: string, sort: string}>} model
   * @returns {void}
   */
  setSortModel(model) { this.sortModel = this.allowed('sort', model || [], (s) => s.colId);
    this.rowModel.setSortModel(this.sortModel); this.live.emit('sortChanged', { sortModel: this.sortModel.slice() }); }

  /**
   * What a restricted column is refused: the entries of a sort, filter or group request that name one are dropped, and one `refused` event
   * says so in words ({what, columns, words}); a call that names nothing restricted passes unchanged.
   * @param {('sort'|'filter'|'group')} what
   * @param {Array} list the request's entries
   * @param {function(*): string} idOf the entry's column id
   * @returns {Array} the entries left
   */
  allowed(what, list, idOf) {
    const shut = list.map(idOf).map((id) => this.columns.get(id)).filter((c) => c && c.restricted);
    if (!shut.length) { return list.slice(); }
    this.refuse(what, shut);
    return list.filter((e) => !shut.some((c) => c.id === idOf(e)));
  }

  /**
   * A restricted column asked to sort, filter or group: refused, in words, on the `refused` event (the view says it).
   * @param {('sort'|'filter'|'group')} what
   * @param {Object|Object[]} cols the normalized column or columns
   * @returns {void}
   */
  refuse(what, cols) {
    cols = (Array.isArray(cols) ? cols : [cols]).filter(Boolean);
    this.live.emit('refused', { what: what, columns: cols.map((c) => c.id), words: cols.map((c) => restrictedWords(c, what)).join(' ') });
  }

  /**
   * A header click: none, ascending, descending (Shift: adds to the sort).
   * @param {string} colId
   * @param {boolean} [multi]
   * @returns {Array<{colId: string, sort: string}>} the new model
   */
  toggleSort(colId, multi) { const m = cycleSort(this.sortModel, colId, multi); this.setSortModel(m); return m; }

  /**
   * Filters by a filter model.
   * @param {Object<string, Object>} model
   * @returns {void}
   */
  setFilterModel(model) {
    const keep = Object.keys(model || {}).filter((k) => !(this.columns.get(k) || {}).restricted);
    if (keep.length !== Object.keys(model || {}).length) { this.refuse('filter', Object.keys(model).filter((k) => keep.indexOf(k) < 0).map((k) => this.columns.get(k))); }
    this.filterModel = {};
    keep.forEach((k) => { this.filterModel[k] = model[k]; });
    this.rowModel.setFilterModel(this.filterModel);
    this.live.emit('filterChanged', { filterModel: Object.assign({}, this.filterModel) });
    if (this.pivotMode) { this.runPivot(); }
  }

  /**
   * Filters by words across the shown columns.
   * @param {string} q
   * @returns {void}
   */
  setQuickFilter(q) { this.rowModel.setQuickFilter(q); this.live.emit('filterChanged', { quickFilter: q || '' }); }

  /**
   * Sets the advanced filter (E25): a condition over several columns with AND, OR and NOT, as text (`Desk = 'RATES' AND (Qty > 5 OR Qty < -5)`) or a tree
   * ({join, conditions} / {not, condition} / {column, op, value}); null or an empty text clears it. It narrows the rows beside the column filters.
   * @param {(string|Object|null)} input
   * @returns {{ok: boolean, error: ?string, text: string}} a text that is not a filter changes nothing and says why
   */
  setAdvancedFilter(input) {
    if (!this.rowModel.setAdvancedTest) { return { ok: false, error: 'the advanced filter is for the rows in the page', text: this.advancedText() }; }
    let tree;
    try {
      tree = typeof input === 'string' ? parseAdvanced(input, this.columns) : input || null;
      const test = compileAdvanced(tree, this.columns, (r, c) => this.rowModel.value(r, c));
      this.advanced = tree;
      this.rowModel.setAdvancedTest(test);
    } catch (e) { return { ok: false, error: e.message, text: this.advancedText() }; }
    this.live.emit('filterChanged', { advancedFilter: this.advancedText() });
    if (this.pivotMode) { this.runPivot(); }
    return { ok: true, error: null, text: this.advancedText() };
  }

  /** The advanced filter's tree (a copy), or null. @returns {?Object} */
  getAdvancedFilter() { return this.advanced ? JSON.parse(JSON.stringify(this.advanced)) : null; }

  /** The advanced filter as text ('' for none). @returns {string} */
  advancedText() { return this.advanced ? formatAdvanced(this.advanced, this.columns) : ''; }

  /**
   * The cells of the rows shown whose text has the words (case and accents ignored), in reading order: what a find in the grid walks.
   * @param {string} text
   * @param {number} [limit=100000]
   * @returns {Array<{row: number, col: number}>}
   */
  findCells(text, limit) {
    const fold = (z) => String(z).normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase(), q = fold(String(text || '').trim());
    if (!q) { return []; }
    const R = this.rowCount(), C = this.shownColumns().length, out = [], max = limit || 100000;
    for (let r = 0; r < R && out.length < max; r++) {
      for (let c = 0; c < C && out.length < max; c++) { if (fold(this.cellText(r, c)).indexOf(q) >= 0) { out.push({ row: r, col: c }); } }
    }
    return out;
  }

  /**
   * Follows a filter bar (drishti-inputs) or any page part that emits the filter model on a bus under the topic 'ui.filter.<channel>': each payload's
   * filters on this grid's columns (by id or field) become its filter model, and its quick filter the grid's; filters on fields this
   * grid has not are left out.
   * @param {EventBus} bus drishti-core's bus (the page's shared bus, or the filter bar's)
   * @param {{channel: string, source: string}} [o] channel default 'default' (the filter channel's name, not the topic); source: follow only the bar of this id; also coordinator (a drishti-linked LinkCoordinator, heard instead of the bus)
   * @returns {function(): void} stops following
   */
  followFilters(bus, o) {
    o = o || {};
    const on = o.coordinator ? (f) => o.coordinator.onFilterModel(o.channel || 'default', f) : (f) => bus.on(filterTopic(o.channel), f);
    return on((p) => {
      if (!p || (o.source && p.source !== o.source)) { return; }
      const known = {};
      Object.keys(p.model || {}).forEach((k) => { const c = this.columns.get(k) || this.columns.all().find((x) => x.field === k); if (c) { known[c.id] = p.model[k]; } });
      this.rowModel.setQuickFilter(p.quickFilter || '');
      this.setFilterModel(known);
    });
  }

  /**
   * Groups rows (grid mode).
   * @param {string[]} colIds
   * @returns {void}
   */
  setRowGroups(colIds) {
    colIds = this.allowed('group', colIds || [], (id) => id);
    if (this.serverSide) { this.rowModel.setGrouping({ rowGroupCols: colIds, valueCols: this.columns.all().filter((c) => c.canAggregate).map((c) => ({ colId: c.id, agg: c.agg, aggFunc: c.agg })) }); }   // the datasource request keeps its own key
    else {
      this.rowModel.setGroupBy(colIds);
      const want = this.rowModel.serverGroupColumns();
      if (want.length && this.o.serverGroupTotals) { want.forEach((x) => this.live.staleGroups.set(x.path.join('\u001f'), x.path)); this.live.askServer(); }
    }
    this.live.emit('groupChanged', { rowGroups: (colIds || []).slice() });
  }

  /**
   * Opens or closes the group at a display row (a row group or a pivot row).
   * @param {number} r
   * @param {boolean} [open]
   * @returns {Promise<void>}
   */
  toggleRow(r, open) {
    const x = this.rowAt(r);
    if (!x) { return Promise.resolve(); }
    if (x.kind === 'pivot' && x.entry.expandable) {
      const now = open === undefined ? !x.entry.expanded : open;
      this.live.emit(now ? 'rowExpanded' : 'rowCollapsed', { path: x.entry.path, pivot: true });
      return this.togglePivotNode('rows', x.entry.path, open);
    }
    if (x.kind === 'group') {
      const path = x.path || x.keys, now = open === undefined ? !x.expanded : open;
      this.rowModel.setExpanded(path, open);
      this.live.emit(now ? 'rowExpanded' : 'rowCollapsed', { path: path, pivot: false });
    }
    return Promise.resolve();
  }

  // ---- selection, focus, keys ----------------------------------------------------------------------------------------------------------
  /**
   * The id of a display row: a leaf's id, a pivot row's (pivot:<kind>:<key>, so the rows of a pivot may be selected too); null for a
   * group, a pivot's heading line or a placeholder.
   * @param {number} r
   * @returns {?string}
   */
  idAt(r) { const x = this.rowAt(r); return !x ? null : x.kind === 'leaf' ? x.id : x.kind === 'pivot' && x.entry.kind !== 'header' ? x.id : null; }

  /**
   * A key press on the grid: moves the focus, changes the selection and runs the action the layout needs no part in; returns what the
   * layout does (copy text to the clipboard, start an edit, show an Explain).
   * @param {KeyboardEvent} e
   * @returns {{handled: boolean, action: ?string, focus: ?Object, copy: ?string}}
   */
  /**
   * Whether the grid has master-detail rows (GridOptions.detail).
   * @returns {boolean}
   */
  detailEnabled() { const d = this.o && this.o.detail; return !!(d && (typeof d.render === 'function' || typeof d.load === 'function' || d.grid)); }

  /**
   * A key press on the grid: moves the focus, changes the selection and runs the action the layout needs no part in
   * layout does (copy text to the clipboard, start an edit, show an Explain).
   * @param {KeyboardEvent} e
   * @returns {{handled: boolean, action: ?string, focus: ?Object, copy: ?string}}
   */
  key(e) {
    const before = this.navigator.focus ? Object.assign({}, this.navigator.focus) : null;
    const k = this.navigator.handleKey(e), f = this.navigator.focus;
    const out = { handled: k.handled, action: k.action, focus: f, copy: null };
    if (k.focus) {
      if (k.action === 'extend-range') {
        if (!this.selection.rangeAnchor && before) { this.selection.startRange(before.row, before.col); }
        this.selection.extendRange(f.row, f.col);
      } else { this.selection.startRange(f.row, f.col); }
      this.viewport.scrollToRow(f.row);
      this.events.emit('changed', { what: 'focus' });
      this.live.emit('focusChanged', { row: f.row, col: f.col });
    }
    if (!f) { return out; }
    switch (k.action) {
      case 'copy': out.copy = this.copy(); break;
      case 'select-all': this.selectAll(); break;
      case 'select-column': this.selectColumn(f.col); break;
      case 'select-row': this.selection.clickRow(f.row, (i) => this.idAt(i), { ctrl: true }); break;
      case 'toggle-row': this.selection.clickRow(f.row, (i) => this.idAt(i), { ctrl: true }); break;
      case 'expand': this.toggleRow(f.row, true); break;
      case 'collapse': this.toggleRow(f.row, false); break;
      case 'clear': this.selection.clearRanges(); break;
      default: break;
    }
    return out;
  }

  /**
   * Where Ctrl+Arrow goes from a cell, in the direction (dr, dc), as a spreadsheet does: from a filled cell with a filled neighbour to the last filled
   * cell of the run; otherwise to the next filled cell; otherwise to the edge of the grid.
   * @param {number} r
   * @param {number} c
   * @param {number} dr -1, 0 or 1
   * @param {number} dc -1, 0 or 1
   * @returns {{row: number, col: number}}
   */
  edgeOf(r, c, dr, dc) {
    const R = this.rowCount(), C = this.shownColumns().length;
    const inside = (i, j) => i >= 0 && i < R && j >= 0 && j < C;
    const filled = (i, j) => { const v = this.cellValue(i, j); return v !== null && v !== undefined && v !== ''; };
    let i = r, j = c;
    if (!inside(i + dr, j + dc)) { return { row: r, col: c }; }
    const run = filled(i, j) && filled(i + dr, j + dc);
    i += dr; j += dc;
    if (run) { while (inside(i + dr, j + dc) && filled(i + dr, j + dc)) { i += dr; j += dc; } return { row: i, col: j }; }
    while (inside(i, j) && !filled(i, j)) { i += dr; j += dc; }
    return inside(i, j) ? { row: i, col: j } : { row: Math.max(0, Math.min(R - 1, i - dr)), col: Math.max(0, Math.min(C - 1, j - dc)) };
  }

  /**
   * Selects a whole column as a cell range (every row, the shown column c); Ctrl adds it to the ranges already selected.
   * @param {number} c
   * @param {{ctrl: boolean}} [mods]
   * @returns {?CellRange}
   */
  selectColumn(c, mods) {
    const R = this.rowCount();
    if (!R || c < 0 || c >= this.shownColumns().length) { return null; }
    return this.selectRange(0, c, R - 1, c, mods);
  }

  /**
   * Selects a whole row as a cell range (every shown column of the display row r); Ctrl adds it. It is the cells, not the row's selection by id.
   * @param {number} r
   * @param {{ctrl: boolean}} [mods]
   * @returns {?CellRange}
   */
  selectRowCells(r, mods) {
    const cols = this.shownColumns(), C = cols.length, first = cols.length && cols[0].rowNumber ? 1 : 0;   // the row-number column is the handle, not a cell of the range
    if (C <= first || r < 0 || r >= this.rowCount()) { return null; }
    return this.selectRange(r, first, r, C - 1, mods);
  }

  /**
   * Selects a rectangle of cells (display rows by shown columns), clamped to the grid; Ctrl adds it to the ranges already selected. The focus goes to its
   * first cell and rangeAnchor to its first corner, so Shift+arrows stretch it.
   * @param {number} r1
   * @param {number} c1
   * @param {number} r2
   * @param {number} c2
   * @param {{ctrl: boolean}} [mods]
   * @returns {?CellRange} the range as selected
   */
  selectRange(r1, c1, r2, c2, mods) {
    const R = this.rowCount(), C = this.shownColumns().length;
    if (!R || !C) { return null; }
    const cl = (v, n) => Math.max(0, Math.min(n - 1, v));
    const a = cl(r1, R), b = cl(c1, C), x = cl(r2, R), y = cl(c2, C);
    this.navigator.setFocus(a, b);
    this.selection.startRange(a, b, mods);
    this.selection.extendRange(x, y);
    this.events.emit('changed', { what: 'focus' });
    return Object.assign({}, this.selection.ranges[this.selection.ranges.length - 1]);
  }

  /**
   * The cell ranges selected, as copies ({r1, c1, r2, c2}, display rows by shown columns).
   * @returns {CellRange[]}
   */
  getRanges() { return this.selection.ranges.map((q) => Object.assign({}, q)); }

  /**
   * Selects every row that passes the filters (client-side), or clears.
   * @returns {void}
   */
  selectAll() {
    if (this.serverSide || this.pivotMode) { this.selection.startRange(0, 0); this.selection.extendRange(this.rowCount() - 1, this.shownColumns().length - 1); return; }
    const rm = this.rowModel, ids = [];
    for (let i = 0; i < rm.view.length; i++) { ids.push(rm.getRowId(rm.rowOf(rm.view[i]), rm.view[i])); }
    this.selection.selectAll(ids);
  }

  /**
   * The cells to copy as rows of text: the ranges (each under the previous), else the focused cell; numbers raw, so Excel reads them as
   * numbers; a masked cell as its mask words (never the value); the grid's clipboard.processCellForClipboard may change each text.
   * @param {{headers: boolean}} [o]
   * @returns {string[][]}
   */
  copyBlock(o) {
    let ranges = this.selection.ranges;
    if (!ranges.length && this.navigator.focus) { const f = this.navigator.focus; ranges = [{ r1: f.row, r2: f.row, c1: f.col, c2: f.col }]; }
    const cols = this.shownColumns(), proc = this.o && this.o.clipboard && this.o.clipboard.processCellForClipboard;
    return rangeCells(ranges, (r, c) => {
      const v = this.cellValue(r, c), t = typeof v === 'number' ? String(v) : this.cellText(r, c);
      return proc ? String(proc({ row: r, col: c, columnId: cols[c].id, value: v, text: t })) : t;
    }, o && o.headers ? { headers: (j) => cols[j].header } : null);
  }

  /**
   * The selected cells as TSV (the ranges, else the focused cell): numbers raw, so Excel reads them as numbers.
   * @param {{headers: boolean}} [o]
   * @returns {string}
   */
  copy(o) { return toTsv(this.copyBlock(o)); }

  /**
   * The figures of the selected range for the status line (count, sum, average, min, max; a non-additive column warns instead of summing).
   * @returns {Object}
   */
  rangeStats() {
    const cols = this.shownColumns();
    return rangeStats(this.selection.ranges, (r, c) => this.cellValue(r, c), (j) => cols[j]);
  }

  // ---- Explain ---------------------------------------------------------------------------------------------------------------------------
  /**
   * A cell's context for Explain: the row (or a pivot cell's coordinates), the column or measure, the value, and whether the figure is
   * additive.
   * @param {number} r
   * @param {number} c
   * @returns {?GridCellContext}
   */
  cellContext(r, c) {
    const row = this.rowAt(r), col = this.shownColumns()[c];
    if (!row || !col) { return null; }
    const ctx = { row: r, col: c, columnId: col.id, header: col.header, value: this.cellValue(r, c), text: this.cellText(r, c), additive: col.additive !== false, kind: row.kind };
    if (row.kind === 'pivot') {
      const cell = this.answer.cells[row.entry.key + '|' + col.colKey];
      Object.assign(ctx, { measure: col.measure, coords: cell ? cell.coords : row.entry.coords, members: cell ? cell.members : 0, note: cell && cell.notes ? cell.notes[col.measure] || null : null, view: this.pivotView() });
    } else if (row.kind === 'group') { Object.assign(ctx, { path: (row.path || row.keys || []).map((k) => memberText(k)), field: row.field }, row.tree && row.row ? { rowId: row.id, data: row.row } : {}); }
    else { Object.assign(ctx, { rowId: row.id, data: row.row }); }
    return ctx;
  }

  /**
   * Explains a cell through the grid's Explain hook (rejects when the grid has none).
   * @param {number} r
   * @param {number} c
   * @returns {Promise<*>}
   */
  explain(r, c) {
    if (!this.o.explain) { return Promise.reject(new Error('this grid has no Explain hook')); }
    const ctx = this.cellContext(r, c);
    if (!ctx) { return Promise.reject(new Error('no cell at ' + r + ', ' + c)); }
    this.live.emit('explainOpened', ctx);
    return Promise.resolve(this.o.explain(ctx));
  }

  // ---- events and live data (drishti_grid-live.js) -----------------------------------------------------------------------------------
  /**
   * Listens to a typed event (GRID_EVENTS) or to changed.
   * @param {string} name
   * @param {function(Object, string): void} fn
   * @returns {function(): void} stops listening
   */
  on(name, fn) { return this.events.on(name, fn); }

  /**
   * The element the grid's events are dispatched on as DOM CustomEvents (drishti:cell-clicked ...): the web component's host.
   * @param {?EventTarget} el
   * @returns {void}
   */
  setEventTarget(el) { this.live.target = el; }

  /**
   * A click on a cell (a layout calls it): focus, the range, the row's selection, and cellClicked.
   * @param {number} r
   * @param {number} c
   * @param {{ctrl: boolean, shift: boolean}} [mods]
   * @returns {void}
   */
  cellClicked(r, c, mods) {
    const m = mods || {};
    this.navigator.setFocus(r, c);
    if (m.shift) { this.selection.extendRange(r, c); } else { this.selection.startRange(r, c, m); }
    this.selection.clickRow(r, (i) => this.idAt(i), m);
    this.live.emit('cellClicked', Object.assign(this.cellContext(r, c) || {}, { mods: m }));
  }

  /**
   * A double click on a cell: cellDoubleClicked (a layout starts an edit or opens a group).
   * @param {number} r
   * @param {number} c
   * @returns {void}
   */
  cellDoubleClicked(r, c) { this.live.emit('cellDoubleClicked', this.cellContext(r, c) || {}); }

  /**
   * An edit: a leaf's value of an editable column set, validated, as an edit transaction (rows updated by id, cellValueChanged and
   * editTransaction told, kept for undo); the write-back hook, when there is one, hears it.
   * @param {number} r
   * @param {number} c
   * @param {*} value
   * @returns {boolean} whether the value was set (false: the cell may not be edited, or the value is not valid)
   */
  setCellValue(r, c, value) {
    const p = this.editing.plan([{ r: r, c: c, value: value }]);
    if (p.problems.length) { return false; }
    this.editing.apply(p.edits, 'api').catch(() => {});   // silent: a refused write-back is reported by the transaction's own refused event
    return true;
  }

  /**
   * Adds, changes and removes rows by id at once (rows held in the page); the rowsChanged event says what changed, cell by cell.
   * @param {{add: Object[], update: Object[], remove: string[]}} changes
   * @returns {{added: number, updated: number, removed: number, changes: Array}}
   */
  applyChanges(changes) { return this.live.apply(changes); }

  /**
   * Gathers changes with the others of the next few milliseconds and applies them together: a live feed's thousands of updates a second
   * become one refresh.
   * @param {{add: Object[], update: Object[], remove: string[]}} changes
   * @returns {Promise<Object>} what the batch changed
   */
  queueChanges(changes) { return this.live.applyAsync(changes); }

  /**
   * The earlier spelling of applyChanges (until 6.0.0).
   * @deprecated use applyChanges
   * @param {{add: Object[], update: Object[], remove: string[]}} tx
   * @returns {{added: number, updated: number, removed: number, changes: Array}}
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
   * Applies the gathered changes now.
   * @returns {?Object}
   */
  flushTransactions() { return this.live.flush(); }

  /**
   * A cell's flash after a live change: up, down or null.
   * @param {string} rowId
   * @param {string} colId
   * @returns {?string}
   */
  flashOf(rowId, colId) { return this.live.flashOf(rowId, colId); }

  /**
   * Connects a live feed (drishti_live.js: Server-Sent Events, a WebSocket, or drishti-data's live sources).
   * @param {{subscribe: function(function(Object): void): function(): void}} feed
   * @returns {function(): void} disconnects
   */
  connectLive(feed) { return this.live.connect(feed); }
}

/**
 * A new grid model.
 * @param {GridOptions} o
 * @returns {GridModel}
 * @example const g = createGridModel({columns: [{field: 'DESK'}, {field: 'PNL', type: 'number', format: 'amount0'}], rows: data});
 */
export function createGridModel(o) { return new GridModel(o); }

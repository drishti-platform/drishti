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
/* The grid model's pivot, export and kept state (GridModel, drishti_grid.js, extends this): the pivot computed in the browser for rows in
   the page or asked of the server, a server's "data changed" notice, the table to export (CSV, xlsx), the layout, the density, and the
   state a person keeps with a view. Every member works on the GridModel's own fields (columns, row model, wells, the answer). */
import { toCsv, aggFunc } from '../../drishti-values/src/drishti_index.js';
import { getValue } from './drishti_columns.js';
import { PivotState, pivotLocal, serverRequest } from './drishti_pivot.js';
import { pivotApplyUpdates, mergeAnswer, applyValueFilters } from './drishti_pivot-answer.js';
import { sortPivotRows, placeColumnTotals } from './drishti_pivot-order.js';
import { rowHeightOf, themeStyle } from './drishti_grid-look.js';
import { need } from '../../drishti-kernel/src/drishti_index.js';
import { renamedValue, renamedOptions } from './drishti_renamed.js';

/** The media type of an Excel workbook (the file the grid's exports hand out). */
export const XLSX_TYPE = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';

/** The layouts a grid is drawn in (the visual shell; the model is the same). */
export const LAYOUTS = Object.freeze(['wells', 'panel', 'terminal']);
/** The densities, with their row heights in px. */
export const DENSITIES = Object.freeze({ comfortable: 36, compact: 28, terminal: 22 });

/**
 * Puts a pivot answer's grand total row where a view asks (its pivotOptions' grandTotalAt): 'top', 'bottom', or 'none' (left out);
 * anything else keeps the answer's own place (with the subtotals: below them at the bottom, above them at the top).
 * @param {?Object} answer a pivot answer (its rows changed in place)
 * @param {('top'|'bottom'|'none')} [where]
 * @returns {void}
 */
export function placeGrandRow(answer, where) {
  if (!answer || !answer.rows || ['top', 'bottom', 'none'].indexOf(where) < 0) { return; }
  const grand = answer.rows.filter((r) => r.kind === 'grand'), rest = answer.rows.filter((r) => r.kind !== 'grand');
  answer.rows = where === 'none' ? rest : where === 'top' ? grand.concat(rest) : rest.concat(grand);
}

/** The pivot, the export and the kept state of a grid model; GridModel adds the rest (rows, columns, selection, keys, editing). */
export class GridModelBase {
  // ---- the pivot -----------------------------------------------------------------------------------------------------------------------
  /**
   * Turns pivot mode on or off; on, the wells' view is computed (or asked).
   * @param {boolean} on
   * @returns {Promise<void>}
   */
  setPivotMode(on) {
    this.pivotMode = !!on;
    this._pivotCols = null;
    this.events.emit('changed', { what: 'pivot' });
    return on ? this.runPivot() : Promise.resolve();
  }

  /**
   * Sets the view's other parts (sort per level, top N, subtotals above or below, value filters, source, provider options).
   * @param {Object} extra
   * @returns {Promise<void>}
   */
  setPivotOptions(extra) { this.pivotExtra = Object.assign({}, this.pivotExtra, renamedOptions(extra)); return this.pivotMode ? this.runPivot() : Promise.resolve(); }

  /**
   * The pivot view now: the wells, the grid's member filters, the open state and the options.
   * @returns {Object}
   */
  pivotView() {
    const v = this.wells.toView(this.pivotExtra);
    Object.keys(this.filterModel).forEach((k) => {
      const f = this.filterModel[k], c = this.columns.get(k), field = c ? c.field : k;
      if (f && f.type === 'set' && f.values) { v.filters[field] = { in: f.values.map(String), notIn: [] }; }
      else if (f && f.type === 'set' && f.excluded) { v.filters[field] = { in: [], notIn: f.excluded.map(String) }; }
    });
    return Object.assign(v, this.pivotState.toView(this.answer));
  }

  /**
   * Computes the pivot: in the browser for client-side rows (the non-additive measures then asked of the server, when serverPivot is
   * given), else asked of the server. A value filter is applied either way.
   * @returns {Promise<void>}
   */
  runPivot() {
    const view = this.pivotView();
    this._pivotCols = null;
    if (!view.values.length) { this.answer = null; this.viewport.setRowCount(0); this.events.emit('changed', { what: 'pivot' }); return Promise.resolve(); }
    if (this.pivotAbort) { this.pivotAbort.abort(); }
    const ctl = typeof AbortController !== 'undefined' ? new AbortController() : null;
    this.pivotAbort = ctl;
    const done = (a) => {
      if (ctl && ctl.signal.aborted) { return; }
      placeGrandRow(a, this.pivotExtra.grandTotalAt);
      placeColumnTotals(a, this.pivotExtra.columnTotals);
      sortPivotRows(a, view.sort);                                 // the order by one column of the pivot (a heading's click), on any answer
      this.answer = a;
      this._pivotCols = null;
      this.viewport.setRowCount(this.rowCount());
      this.events.emit('changed', { what: 'pivot' });
      this.live.emit('pivotChanged', { view: view, rows: a ? a.rows.length : 0 });
    };
    const fail = (e) => { if (!(ctl && ctl.signal.aborted)) { this.events.emit('pivotError', { error: e }); } };
    if (this.serverSide || this.o.clientAggregation === false) {
      if (!this.o.serverPivot) { return Promise.reject(new Error(this.serverSide ? 'a pivot of server-side rows needs serverPivot' : 'clientAggregation is off: a pivot needs serverPivot')); }
      return this.o.serverPivot(serverRequest(view), ctl && ctl.signal, this.serverSide ? null : this.rowModel.rowsForServer()).then((a) => { applyValueFilters(a, view.valueFilters); done(a); }, fail);
    }
    const byField = {};
    this.columns.all().forEach((c) => { byField[c.field] = c; });
    const nonAdditive = this.columns.all().filter((c) => c.additive === false).map((c) => c.field);
    const asked = this.rowModel.pivotAsync ? this.rowModel.pivotAsync(view, { state: this.pivotState, nonAdditive: nonAdditive }) : null;     // E11: a columnar model pivots in the data worker
    if (asked && !asked.then) { return this.finishLocalPivot(asked, view, ctl, done, fail); }
    if (asked) { return asked.then((a) => this.finishLocalPivot(a, view, ctl, done, fail), fail); }
    const rows = this.rowModel.filteredRows();
    const a = pivotLocal(rows, view, { state: this.pivotState, column: (f) => byField[f] || null, value: (r, f) => (byField[f] ? getValue(r, byField[f]) : r[f]) });
    return this.finishLocalPivot(a, view, ctl, done, fail);
  }

  /** @private a local pivot's answer is shown, and the figures a server owns asked */
  finishLocalPivot(a, view, ctl, done, fail) {
    if (ctl && ctl.signal.aborted) { return Promise.resolve(); }
    done(a);
    if (a.pending.length && this.o.serverPivot) {
      const only = Array.from(new Set(a.pending.map((p) => p.measure)));
      this.asking = (this.asking || 0) + 1;                      // figures asked of the server and not yet answered: the grid is not finished
      const answered = () => { if (--this.asking === 0) { this.events.emit('changed', { what: 'pivot' }); } };   // the last answer, of whatever kind, draws the grid once more
      return this.o.serverPivot(serverRequest(view, { only: only }), ctl && ctl.signal, this.rowModel.rowsForServer()).then((s) => {
        if (this.answer === a) { mergeAnswer(a, s); sortPivotRows(a, view.sort); this.events.emit('changed', { what: 'pivot' }); }
        answered();
      }, (e) => { fail(e); answered(); });
    }
    return Promise.resolve();
  }

  /**
   * Shows a pivot answer the host fetched itself (a progressive answer's first, approximate one; a live patch; an answer a page holds),
   * in the server's PivotAnswer shape. A request in flight is left alone when `o.keepAsking` (a progressive answer's exact one follows).
   * With `o.patched` only figures moved: they flash, the open state and the columns stay.
   * @param {Object} answer
   * @param {{patched: boolean, keepAsking: boolean}} [o]
   * @returns {void}
   */
  showAnswer(answer, o) {
    o = o || {};
    if (this.pivotAbort && !o.keepAsking && !o.patched) { this.pivotAbort.abort(); this.pivotAbort = null; }
    this.pivotMode = true;
    this.answer = answer;
    this._pivotCols = null;
    this.viewport.setRowCount(this.rowCount());
    if (o.patched) { this.live.emit('serverTotalsUpdated', { pivotCells: Object.keys(answer.cells || {}).length }); }
    this.events.emit('changed', { what: 'pivot' });
    if (!o.patched) { this.live.emit('pivotChanged', { view: this.pivotView(), rows: answer ? answer.rows.length : 0 }); }
  }

  /**
   * Sets the pivot's open state from a view (its expanded nodes and expandTo), without computing: a saved view given back.
   * @param {{expanded: Array, expandTo: Object}} view
   * @returns {void}
   */
  setOpenState(view) { this.pivotState = new PivotState(view || {}); }

  /**
   * Opens or closes a pivot row or column group, and computes again.
   * @param {('rows'|'columns')} axis
   * @param {Array<Array<string>>} path the node's (dimension, value) pairs
   * @param {boolean} [open]
   * @returns {Promise<void>}
   */
  togglePivotNode(axis, path, open) { this.pivotState.toggle(axis, path, open); return this.runPivot(); }

  /**
   * Opens every pivot node of an axis to a level.
   * @param {('rows'|'columns')} axis
   * @param {number} level
   * @returns {Promise<void>}
   */
  expandPivotTo(axis, level) { this.pivotState.expandToLevel(axis, level); return this.runPivot(); }

  /**
   * A server's "data changed" notice: server-side rows are asked again (all, a level, blocks, or the blocks holding some rows); a
   * server pivot is computed again.
   * @param {{purge: boolean, keys: string[], blocks: number[], rows: string[]}} notice
   * @returns {string} what was done
   */
  dataChanged(notice) {
    if (this.pivotMode && (this.serverSide || this.o.clientAggregation === false)) { this.runPivot(); return 'pivot'; }
    if (!this.serverSide) { return 'nothing'; }
    return this.rowModel.dataChanged(notice);
  }

  /**
   * Changes the local pivot's figures for changed rows by difference (false: compute it again).
   * @param {Array<{old: Object, value: Object}>} pairs
   * @returns {boolean}
   */
  applyPivotUpdates(pairs) {
    if (!this.answer) { return false; }
    return pivotApplyUpdates(this.answer, pairs).applied;
  }

  /**
   * Asks the server again for the pivot's non-additive measures (every cell), and puts the figures in.
   * @returns {Promise<number>} how many figures came in
   */
  refreshServerMeasures() {
    const a = this.answer;
    if (!a || !this.o.serverPivot) { return Promise.resolve(0); }
    const labels = a.measures.filter((m) => m.server).map((m) => m.label);
    if (!labels.length) { return Promise.resolve(0); }
    const view = this.pivotView();
    return this.o.serverPivot(serverRequest(view, { only: labels }), undefined, this.serverSide ? null : this.rowModel.rowsForServer()).then((s) => {
      if (this.answer !== a) { return 0; }
      a.pending = [];
      Object.keys(a.cells).forEach((k) => { const [row, column] = k.split('|'); labels.forEach((l) => a.pending.push({ row: row, column: column, coords: a.cells[k].coords, measure: l })); });
      const n = mergeAnswer(a, s);
      this.events.emit('changed', { what: 'pivot' });
      return n;
    });
  }

  // ---- export --------------------------------------------------------------------------------------------------------------------------
  /**
   * The grid as shown, as a table to export: shown columns; in grid mode every filtered row (or the groups and their rows), in pivot
   * mode the pivot's rows, with outline levels.
   * @returns {import('./drishti_export.js').ExportTable}
   */
  toTable() {
    const cols = this.shownColumns();
    const rows = [], levels = [], bold = [];
    const n = this.serverSide ? Math.min(this.rowCount(), 1048575) : this.rowCount();
    for (let i = 0; i < n; i++) {
      const x = this.rowAt(i);
      if (!x || x.kind === 'loading') { continue; }
      rows.push(cols.map((c, j) => {
        const v = this.cellValue(i, j);
        return x.kind === 'pivot' && c.rowHeader ? ' '.repeat(Math.max(0, (x.entry.depth || 1) - 1)) + v : v;
      }));
      levels.push(x.kind === 'pivot' ? Math.max(0, (x.entry.depth || 0) - 1) : x.depth || 0);
      bold.push(x.kind === 'group' || (x.kind === 'pivot' && (x.entry.kind === 'total' || x.entry.kind === 'grand' || x.entry.kind === 'header')));
    }
    return { columns: cols.map((c) => ({ header: c.header, type: c.type, format: c.format, width: c.width })), rows: rows, levels: levels, bold: bold };
  }

  /**
   * CSV text of the grid as shown.
   * @param {{formatted: boolean}} [o]
   * @returns {string}
   */
  exportCsv(o) { return toCsv(this.toTable(), o); }

  /**
   * An Excel workbook of the grid as shown.
   * The first writer (one sheet, stored) of the lazy part drishti-grid-xlsx, loaded on first use.
   * @param {{sheetName: string}} [o]
   * @returns {Promise<Uint8Array>}
   */
  async exportXlsx(o) { return (await need('grid.xlsx', 'plain')).toXlsx(this.toTable(), o); }

  /**
   * A workbook of the grid as shown, with the second writer (the lazy part drishti-grid-export, loaded on first use): the grid's own sheet
   * with its styles, a title, merged group headings, formulas, a totals row, list validation and deflate, and any more sheets.
   * @param {{sheetName: string, title: string, groups: Array, totals: (boolean|Object), more: Array<Object>, deflate: boolean, borders: boolean}} [o]
   *   `more` are further ExportTables (each with a name) written after the grid's sheet; `deflate` (default true) compresses
   * @returns {Promise<Uint8Array>}
   */
  async exportWorkbook(o) {
    o = o || {};
    const part = await need('grid.export', 'workbook');
    const t = Object.assign(this.toTable(), { name: o.sheetName || 'Data' });
    ['title', 'groups', 'totals', 'rowStyles', 'freeze'].forEach((k) => { if (o[k] !== undefined) { t[k] = o[k]; } });
    const sheets = [t].concat(o.more || []);
    return o.deflate === false ? part.toWorkbook(sheets, o) : part.toWorkbookDeflated(sheets, o);
  }

  /**
   * The grid as shown as a PDF (the lazy part drishti-grid-export, loaded on first use): paper, orientation, margins, fit to the page's width or a scale, the heading row
   * on every page, a title, a header and a footer with {page} {pages} {title} {date}.
   * @param {{paper: string, orientation: string, margins: (number|Object), fit: (string|number), fontSize: number, repeatHeader: boolean, gridlines: boolean, title: string, header: Object, footer: Object, zebra: boolean, dir: string}} [o]
   * @returns {Promise<Uint8Array>}
   */
  async exportPdf(o) { return (await need('grid.export', 'workbook')).toPdf(this.toTable(), o); }

  /**
   * The page layout a print or PDF of the grid would have: {pages, scale, widths, ...} (drishti-grid-export's layout).
   * @param {Object} [o] as exportPdf
   * @returns {Promise<Object>}
   */
  async printLayout(o) { return (await need('grid.export', 'workbook')).layout(this.toTable(), o); }

  /**
   * The print document of the grid as shown (an HTML document with @page, a repeated heading row and rows that do not split), or, with `dialog`, the browser's print dialog.
   * @param {Object} [o] as exportPdf; dialog: true prints it
   * @returns {Promise<(string|{pages: number})>}
   */
  async printGrid(o) { const part = await need('grid.export', 'workbook'); return o && o.dialog ? part.printTable(this.toTable(), o) : part.printHtml(this.toTable(), o); }

  /**
   * CSV of the grid as shown, with the options of drishti-grid-export (separator, quote all, line ending, decimal comma, no heading).
   * @param {Object} [o] see toCsvWith
   * @returns {Promise<string>}
   */
  async exportCsvWith(o) { return (await need('grid.export', 'workbook')).toCsvWith(this.toTable(), o); }

  /**
   * The file the host's server makes of what the grid shows (every row, not the rows in the page): the hook gets the state and the shown columns.
   * @param {function(Object): *} hook
   * @param {{format: ('xlsx'|'csv'), sheetName: string}} [o]
   * @returns {Promise<(string|Uint8Array|Blob)>}
   */
  async exportOnServer(hook, o) { return (await need('grid.export', 'workbook')).serverExport(this, hook, o); }

  // ---- state -----------------------------------------------------------------------------------------------------------------------------
  /**
   * Sets the density (the row height follows).
   * @param {('comfortable'|'compact'|'terminal')} d
   * @returns {void}
   */
  setDensity(d) {
    if (!DENSITIES[d]) { throw new Error('no density ' + d + ' (' + Object.keys(DENSITIES).join(', ') + ')'); }
    this.density = d;
    this.viewport.rowHeight = this.rowHeightPx || DENSITIES[d];
    this.events.emit('changed', { what: 'state' });
  }

  /**
   * Sets a row height of any size (16 to 160 px) in place of the density's, or null to go back to the density's (grid parity E38).
   * @param {?number} px
   * @returns {void}
   */
  setRowHeight(px) {
    this.rowHeightPx = rowHeightOf(px);
    this.viewport.rowHeight = this.rowHeightPx || DENSITIES[this.density];
    this.events.emit('changed', { what: 'state' });
  }

  /**
   * Sets theme parameters of this grid only (see THEME_PARAMETERS): the ones given change, a value of null or '' clears one. Throws on a problem.
   * @param {Object<string, (string|number|null)>} params
   * @returns {void}
   */
  setTheme(params) {
    themeStyle(params);
    const next = Object.assign({}, this.theme, params);
    Object.keys(next).forEach((k) => { if (next[k] === null || next[k] === undefined || next[k] === '') { delete next[k]; } });
    this.theme = next;
    this.events.emit('changed', { what: 'state' });
  }

  /**
   * Sets the layout's name (the shell draws it; nothing in the model changes).
   * @param {('wells'|'panel'|'terminal')} l
   * @returns {void}
   */
  setLayout(l) {
    if (LAYOUTS.indexOf(l) < 0) { throw new Error('no layout ' + l + ' (' + LAYOUTS.join(', ') + ')'); }
    this.layout = l;
    this.events.emit('changed', { what: 'state' });
  }

  /**
   * One figure of a column over some of the rows the grid holds, computed from those rows' own values (never from other figures): the rows that pass the
   * filters (the default) or the selected rows. A weighted average takes the column's aggWeight. Rows the browser does not hold (a server model) give null.
   * @param {string} colId
   * @param {string} [func] a function of drishti-values (default: the column's own agg)
   * @param {('filtered'|'selected')} [scope]
   * @returns {*} the figure, or null when the browser holds no rows or does not compute the function
   */
  aggregateOver(colId, func, scope) {
    const c = this.columns.get(colId), rm = this.rowModel, f = aggFunc(func || (c && c.agg));
    if (!c || !f) { return null; }
    const rows = scope === 'selected' ? this.selection.selectedIds().map((id) => rm.getRowById && rm.getRowById(id)).filter((r) => r) : rm.filteredRows && rm.filteredRows();
    if (!rows) { return null; }
    const w = f.weighted ? (c.aggWeight ? this.columns.get(c.aggWeight) : null) : null;
    if (f.weighted && !w) { return null; }
    let st = f.init();
    rows.forEach((r) => { st = f.add(st, f.weighted ? [getValue(r, c), getValue(r, w)] : getValue(r, c)); });
    return f.result(st);
  }

  /**
   * Everything a person set, to keep with a view or a link: columns, sort, filters, wells, pivot mode and open state, layout, density.
   * @returns {Object}
   */
  getState() {
    const rm = this.rowModel, grouped = rm.getOpen && rm.groupBy && rm.groupBy.length;
    return { version: 2, groupBy: grouped ? rm.groupBy.slice() : [], open: grouped ? rm.getOpen() : null, selected: this.selection.selectedIds(),
      ranges: this.selection.ranges.map((r) => ({ r1: r.r1, c1: r.c1, r2: r.r2, c2: r.c2 })), columns: this.columns.getState(), closedGroups: this.columns.getClosedGroups(), sort: this.sortModel.slice(), filters: JSON.parse(JSON.stringify(this.filterModel)), wells: this.wells.getState(),
      paging: rm.pager && rm.getPaging ? rm.getPaging() : null, pivot: this.pivotMode, pivotView: this.pivotMode ? this.pivotView() : null, pivotOptions: Object.assign({}, this.pivotExtra), layout: this.layout, density: this.density,
      rowHeight: this.rowHeightPx, theme: Object.assign({}, this.theme) };
  }

  /**
   * Gives back a kept state.
   * @param {Object} s
   * @returns {Promise<void>}
   */
  setState(s) {
    if (s.columns) { this.columns.setState(s.columns); }
    if (s.closedGroups) { this.columns.setClosedGroups(s.closedGroups); }
    if (s.layout) { this.setLayout(s.layout); }
    if (s.density) { this.setDensity(s.density); }
    if (s.rowHeight !== undefined) { this.setRowHeight(s.rowHeight); }
    if (s.theme) { this.theme = {}; this.setTheme(s.theme); }
    if (s.sort) { this.setSortModel(s.sort); }
    if (s.groupBy && s.groupBy.length && this.rowModel.setOpen) { this.setRowGroups(s.groupBy); }
    if (s.open && this.rowModel.setOpen) { this.rowModel.setOpen(s.open); }
    if (Array.isArray(s.selected)) { this.selection.selectAll(s.selected); }
    if (Array.isArray(s.ranges)) { this.selection.ranges = s.ranges.map((r) => ({ r1: r.r1, c1: r.c1, r2: r.r2, c2: r.c2 })); }
    if (s.filters) { this.filterModel = Object.assign({}, s.filters); this.rowModel.setFilterModel(this.filterModel); }
    if (s.wells) { const w = JSON.parse(JSON.stringify(s.wells)); w.values = (w.values || []).map(renamedValue); this.wells.state = w; }   // a view saved before 5.0.0 reads the same
    if (s.pivotOptions) { this.pivotExtra = Object.assign({}, renamedOptions(s.pivotOptions)); }   // the earlier spelling of grandTotalAt in a view saved before 5.0.0
    if (s.pivotView) { this.pivotState = new PivotState(s.pivotView); }
    const paging = s.paging && this.rowModel.setPaging ? s.paging : null;
    return this.setPivotMode(!!s.pivot).then(() => { if (paging) { this.rowModel.setPaging(paging); } });      // after the rows are in place: the page of the kept state
  }

  /**
   * The pivot's row-header column wide enough for its labels (indented by depth), 220 px at least and 460 at most: full row labels
   * (POS-BOOK-RATES-3~CORP-BOND-ALLY-4.25-2031), a longer one ends with … and its full path in its tooltip.
   * @returns {number} px
   */
  headWidth() {
    let w = 220;
    ((this.answer && this.answer.rows) || []).forEach((r) => { w = Math.max(w, 34 + (r.depth || 0) * 16 + String(r.label || '').length * 7.2); });
    return Math.min(460, Math.round(w));
  }
}

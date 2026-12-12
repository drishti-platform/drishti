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
/* Editing, the model (tested in Node): which cells may change (a leaf row, a column with editable true or a function of the row; never a
   pivot, a group or a figure the server computes), text read as a value by the column's type (numbers in the grid's locale with
   grouping, a true minus, brackets for a negative, k, m and bn, percentages; dates; yes and no; a select's options), validation in
   words (required, min, max, the options, the column's own validate), and every change as one edit transaction: the cells with their
   old and new values, applied by row id (rows re-sorted and re-filtered in place, totals by difference), told as cellValueChanged per
   cell and editTransaction once, kept for undo and redo. A paste from Excel (tab-separated text, quoted cells, a single value filling a
   range) and Delete over a range are transactions too. With a write-back hook the server hears each transaction: applied, refused
   (put back), or proposed for a second person (four eyes: the cells are marked until the proposal is approved or rejected). With a propose
   hook (a live table's edit, drishti_live-edit.js) the row is never changed here: the hook sends the change, the cells carry its mark
   (sending, queued, held, applied, invalid) and the new value shows when the table's own patch arrives. */

/**
 * One cell's change.
 * @typedef {Object} CellEdit
 * @property {string} rowId
 * @property {string} colId
 * @property {string} field
 * @property {*} old
 * @property {*} value
 */

/**
 * An edit transaction.
 * @typedef {Object} EditTransaction
 * @property {number} id
 * @property {('edit'|'paste'|'clear'|'undo'|'redo'|'api')} source
 * @property {CellEdit[]} edits
 * @property {('applied'|'proposed'|'refused'|'pending')} status
 * @property {?string} proposalId the four-eyes proposal, when one was made
 */

import { parseNumberText } from '../../drishti-values/src/drishti_index.js';
import { asOption } from '../../drishti-kernel/src/drishti_index.js';

/** The editors a column may name; a column without one gets its type's. 'code' is a formula: drishti-inputs' one-line CodeEditor (the
 *  column's codeMode, default Rachana, and its complete hook) when that library is on the page, else text. */
export const EDITORS = Object.freeze(['text', 'number', 'date', 'select', 'checkbox', 'code', 'largeText', 'datetime']);
/* largeText: several lines in a larger box (Enter is a new line, Ctrl+Enter saves); datetime: a date and a time to the minute (YYYY-MM-DDTHH:mm). */

/**
 * A column's editor: its editor, else checkbox for a boolean, date for a date, number for a number, select when it has options, text.
 * @param {Object} col a normalized column
 * @returns {string}
 */
export function editorOf(col) {
  if (col.editor && EDITORS.indexOf(col.editor) >= 0) { return col.editor; }
  if (col.type === 'boolean') { return 'checkbox'; }
  if (col.type === 'date') { return 'date'; }
  if (col.options || col.loadOptions) { return 'select'; }
  if (col.type === 'number') { return 'number'; }
  return 'text';
}

/** @private an option's value and label */
const opt = asOption;

/**
 * Text read as a column's value: {value} or {error} in words.
 * @param {Object} col
 * @param {string} text
 * @param {{locale: string}} [o]
 * @returns {{value: *, error: ?string}}
 */
export function parseCellText(col, text, o) {
  const t = String(text === null || text === undefined ? '' : text).trim(), ed = editorOf(col), L = col.header;
  if (col.parse) { try { return { value: col.parse(t), error: null }; } catch (e) { return { value: undefined, error: e.message }; } }
  if (!t) { return { value: null, error: null }; }
  if (col.hasCellFormulas && t.charAt(0) === '=') { return { value: t, error: null }; }       // E39: a formula is typed as it is and kept as text; the cell shows its figure
  if (ed === 'number') { const v = parseNumberText(t, o && o.locale); return v === null ? { value: undefined, error: L + ': "' + t + '" is not a number (write 1,250,000, 1.25m or −5k)' } : { value: v, error: null }; }
  if (ed === 'checkbox') {
    if (/^(true|yes|y|1|x|✓|☑)$/i.test(t)) { return { value: true, error: null }; }
    if (/^(false|no|n|0|☐)$/i.test(t)) { return { value: false, error: null }; }
    return { value: undefined, error: L + ': "' + t + '" is not yes or no' };
  }
  if (ed === 'date') {
    let m = /^(\d{4})-(\d{1,2})-(\d{1,2})/.exec(t), y, mo, d;
    if (m) { y = +m[1]; mo = +m[2]; d = +m[3]; }
    else if ((m = /^(\d{1,2})[/.](\d{1,2})[/.](\d{4})$/.exec(t))) { const dmy = !(o && o.locale && /^en-US/.test(o.locale)); y = +m[3]; mo = dmy ? +m[2] : +m[1]; d = dmy ? +m[1] : +m[2]; }
    else if ((m = /^(\d{1,2})\s+([A-Za-z]{3})[a-z]*\s+(\d{4})$/.exec(t))) { y = +m[3]; mo = 'janfebmaraprmayjunjulaugsepoctnovdec'.indexOf(m[2].toLowerCase()) / 3 + 1; d = +m[1]; }
    const ok = y && mo >= 1 && mo <= 12 && d >= 1 && d <= new Date(Date.UTC(y, mo, 0)).getUTCDate();
    return ok ? { value: String(y).padStart(4, '0') + '-' + String(mo).padStart(2, '0') + '-' + String(d).padStart(2, '0'), error: null } : { value: undefined, error: L + ': "' + t + '" is not a date (write 2026-11-06 or 6 Nov 2026)' };
  }
  if (ed === 'datetime') {
    const m = /^(\d{4})-(\d{1,2})-(\d{1,2})[T ]+(\d{1,2}):(\d{2})(?::(\d{2}))?$/.exec(t), y = m && +m[1], mo = m && +m[2], d = m && +m[3], hh = m && +m[4], mi = m && +m[5], ss = m && m[6] ? +m[6] : 0;
    const ok = m && mo >= 1 && mo <= 12 && d >= 1 && d <= new Date(Date.UTC(y, mo, 0)).getUTCDate() && hh <= 23 && mi <= 59 && ss <= 59;
    const two = (n) => String(n).padStart(2, '0');
    return ok ? { value: String(y).padStart(4, '0') + '-' + two(mo) + '-' + two(d) + 'T' + two(hh) + ':' + two(mi) + (m[6] ? ':' + two(ss) : ''), error: null }
      : { value: undefined, error: L + ': "' + t + '" is not a date and time (write 2026-11-06 14:30)' };
  }
  if (ed === 'largeText') { return { value: String(text).replace(/\r\n?/g, '\n').replace(/^\s+|\s+$/g, ''), error: null }; }
  if (ed === 'select') {
    const opts = (col.options || []).map(opt), hit = opts.find((x) => x.label.toLowerCase() === t.toLowerCase() || String(x.value).toLowerCase() === t.toLowerCase());
    return hit ? { value: hit.value, error: null } : { value: undefined, error: L + ': "' + t + '" is not one of ' + opts.map((x) => x.label).slice(0, 8).join(', ') + (opts.length > 8 ? ', …' : '') };
  }
  return { value: t, error: null };
}

/**
 * A value's problem in words for a column, or null: required, min, max, maxLength, options, and the column's validate(value, row)
 * (which answers a message, true or null for fine, false for "is not valid").
 * @param {Object} col
 * @param {*} v
 * @param {Object} row the row as it would be
 * @returns {?string}
 */
export function validateCell(col, v, row) {
  const L = col.header, blank = v === null || v === undefined || v === '';
  if (blank) { return col.required ? L + ' is required' : null; }
  if (typeof v === 'number') {
    if (col.min !== undefined && v < col.min) { return L + ' must be at least ' + col.min; }
    if (col.max !== undefined && v > col.max) { return L + ' must be at most ' + col.max; }
  }
  if (typeof v === 'string' && col.maxLength && v.length > col.maxLength) { return L + ' may have at most ' + col.maxLength + ' characters'; }
  if (col.options && !col.loadOptions && editorOf(col) === 'select' && !(col.options.map(opt).some((x) => x.value === v))) { return L + ' must be one of the options'; }
  if (col.validate) {
    const r = col.validate(v, row);
    if (typeof r === 'string' && r) { return r; }
    if (r === false) { return L + ' is not valid'; }
  }
  return null;
}

/**
 * Tab-separated text (what Excel and the grid copy) as rows of cells: quoted cells may hold tabs, new lines and doubled quotes; a
 * final line break is not an empty row.
 * @param {string} text
 * @returns {string[][]}
 */
export function parseTsv(text) {
  const s = String(text || '').replace(/\r\n?/g, '\n'), rows = [];
  let row = [], cell = '', i = 0, quoted = false, start = true;
  while (i < s.length) {
    const ch = s[i];
    if (quoted) {
      if (ch === '"' && s[i + 1] === '"') { cell += '"'; i += 2; continue; }
      if (ch === '"') { quoted = false; i++; continue; }
      cell += ch; i++; continue;
    }
    if (ch === '"' && start) { quoted = true; start = false; i++; continue; }
    if (ch === '\t') { row.push(cell); cell = ''; start = true; i++; continue; }
    if (ch === '\n') { row.push(cell); rows.push(row); row = []; cell = ''; start = true; i++; continue; }
    cell += ch; start = false; i++;
  }
  if (cell !== '' || row.length) { row.push(cell); rows.push(row); }
  return rows;
}

/** @private the marks that keep a cell from being edited again (a change not settled) */
const HOLDS = ['proposed', 'sending', 'queued', 'held', 'applied', 'staged'];

/** @private a row as a plain object (rows read from Arrow are views) */
function plain(row) { return row && typeof row.toObject === 'function' ? row.toObject() : Object.assign({}, row); }

/**
 * The editing of a grid model: what may change, transactions, undo and redo, paste, write-back and four eyes.
 */
export class GridEditing {
  /**
   * @param {Object} grid the GridModel
   * @param {{writeBack: function(EditTransaction): Promise<{status: string, proposalId: string, message: string}>, fourEyes: boolean,
   *   locale: string, undoLimit: number}} [o] writeBack: the server hears each transaction (applied, refused, or proposed); fourEyes: every
   *   transaction is a proposal until resolveProposal; undoLimit default 100
   */
  constructor(grid, o) {
    this.grid = grid;
    this.o = Object.assign({ undoLimit: 100 }, o);
    this.undoStack = [];
    this.redoStack = [];
    this.seq = 0;
    this.marks = new Map();
    this.notes = new Map();
    this.proposals = new Map();
    /** @private (E27, batch mode) cell key to what the cell held before the first unsaved change */
    this.original = new Map();
  }

  /**
   * A cell's mark and its words (a live edit's states); a cell with a pending mark is not edited again until it is cleared.
   * @param {string} rowId
   * @param {string} colId
   * @param {?string} mark sending, queued, held, applied, staged, invalid (null clears)
   * @param {string} [note]
   * @returns {void}
   */
  setMark(rowId, colId, mark, note) {
    const k = rowId + '\u001f' + colId;
    if (mark) { this.marks.set(k, mark); if (note) { this.notes.set(k, note); } else { this.notes.delete(k); } } else { this.marks.delete(k); this.notes.delete(k); }
    this.grid.events.emit('changed', { what: 'edit' });
  }

  /**
   * A cell's words for its mark, or null.
   * @param {string} rowId
   * @param {string} colId
   * @returns {?string}
   */
  noteOf(rowId, colId) { return this.notes.get(rowId + '\u001f' + colId) || null; }

  /**
   * Whether a shown cell may be edited.
   * @param {number} r
   * @param {number} c
   * @returns {boolean}
   */
  canEdit(r, c) {
    const g = this.grid, x = g.rowAt(r), col = g.shownColumns()[c];
    if (!x || x.kind !== 'leaf' || !col || g.pivotMode || g.serverSide || (col.valueGetter && !col.hasCellFormulas) || col.rowHeader) { return false; }
    if (HOLDS.indexOf(this.marks.get(x.id + '\u001f' + col.id)) >= 0) { return false; }
    return typeof col.editable === 'function' ? !!col.editable(x.row, { rowId: x.id, colId: col.id, field: col.field, value: x.row[col.field] }) : !!col.editable;   // the rule sees the row and which cell
  }

  /**
   * A cell's mark: edited (changed here), proposed (waiting for a second person), or null.
   * @param {string} rowId
   * @param {string} colId
   * @returns {?string}
   */
  markOf(rowId, colId) { return this.marks.get(rowId + '\u001f' + colId) || null; }

  /**
   * The edits of shown cells as a transaction's cells, validated: {edits, problems}.
   * @param {Array<{r: number, c: number, value: *}>} cells
   * @returns {{edits: CellEdit[], problems: Array<{r: number, c: number, message: string}>}}
   */
  plan(cells) {
    const g = this.grid, edits = [], problems = [], next = new Map();
    cells.forEach((x) => {
      if (!this.canEdit(x.r, x.c)) { problems.push({ r: x.r, c: x.c, message: 'This cell cannot be edited' }); return; }
      const row = g.rowAt(x.r), col = g.shownColumns()[x.c];
      const base = next.get(row.id) || plain(row.row);
      base[col.field] = x.value;
      const why = validateCell(col, x.value, base);
      if (why) { problems.push({ r: x.r, c: x.c, message: why }); return; }
      next.set(row.id, base);
      const old = row.row[col.field];
      if (old === x.value || (old === undefined && x.value === null)) { return; }
      edits.push({ rowId: row.id, colId: col.id, field: col.field, old: old === undefined ? null : old, value: x.value });
    });
    return { edits: edits, problems: problems };
  }

  /**
   * Applies cell edits as one transaction (validated first: any problem refuses them all), tells the write-back hook.
   * @param {Array<{r: number, c: number, value: *}>} cells
   * @param {string} [source='edit']
   * @returns {Promise<EditTransaction>} rejects with .problems when a cell is not valid, or the server's refusal
   */
  commit(cells, source) {
    const p = this.plan(cells);
    if (p.problems.length) { const e = new Error(p.problems[0].message); e.problems = p.problems; return Promise.reject(e); }
    return this.apply(p.edits, source || 'edit');
  }

  /**
   * Applies prepared edits (by row and column id) as one transaction.
   * @param {CellEdit[]} edits
   * @param {string} source
   * @returns {Promise<EditTransaction>}
   */
  apply(edits, source) {
    const g = this.grid;
    if (!edits.length) { return Promise.resolve({ id: 0, source: source, edits: [], status: 'applied', proposalId: null }); }
    const tx = { id: ++this.seq, source: source, edits: edits, status: 'pending', proposalId: null };
    if (this.o.batch && !this.o.propose) { return Promise.resolve(this.stage(tx, source)); }
    if (this.o.propose && source !== 'undo' && source !== 'redo') {            // a live table: the hook sends it, the row stays as it is
      return Promise.resolve().then(() => this.o.propose(this.describe(tx))).then(() => tx);
    }
    this.write(edits, 'value');
    edits.forEach((e) => this.marks.set(e.rowId + '\u001f' + e.colId, this.o.fourEyes ? 'proposed' : 'edited'));
    if (source !== 'undo' && source !== 'redo') { this.undoStack.push(tx); if (this.undoStack.length > this.o.undoLimit) { this.undoStack.shift(); } this.redoStack = []; }
    edits.forEach((e) => g.live.emit('cellValueChanged', { rowId: e.rowId, colId: e.colId, old: e.old, value: e.value, source: source, transaction: tx.id }));
    return this.send(tx);
  }

  /** @private tells the write-back hook (or settles without one) and gives the transaction its status; a refusal puts the old values back */
  send(tx) {
    const g = this.grid, edits = tx.edits;
    const settle = (res) => {
      res = res || {};
      if (res.status === 'refused') { return this.refuse(tx, res.message || 'The server refused the change'); }
      if (res.status === 'proposed' || this.o.fourEyes) {
        tx.status = 'proposed';
        tx.proposalId = res.proposalId || ('P-' + tx.id);
        this.proposals.set(tx.proposalId, tx);
        edits.forEach((e) => this.marks.set(e.rowId + '\u001f' + e.colId, 'proposed'));
      } else { tx.status = 'applied'; }
      g.live.emit('editTransaction', this.describe(tx));
      g.events.emit('changed', { what: 'edit' });
      return tx;
    };
    if (!this.o.writeBack) { return Promise.resolve(settle({ status: this.o.fourEyes ? 'proposed' : 'applied' })); }
    return Promise.resolve().then(() => this.o.writeBack(this.describe(tx))).then(settle, (err) => this.refuse(tx, err && err.message ? err.message : String(err)));
  }

  // ---- batch mode (E27) -------------------------------------------------------------------------------------------------------------------
  /** @private a batch-mode edit: the rows show the value at once, the cell is marked dirty, and nothing is sent until commitBatch */
  stage(tx, source) {
    const g = this.grid, same = (a, b) => a === b || ((a === null || a === undefined) && (b === null || b === undefined));
    this.write(tx.edits, 'value');
    tx.edits.forEach((e) => {
      const k = e.rowId + '\u001f' + e.colId;
      if (!this.original.has(k)) { this.original.set(k, { rowId: e.rowId, colId: e.colId, field: e.field, old: e.old }); }
      if (same(this.original.get(k).old, e.value)) { this.original.delete(k); this.marks.delete(k); this.notes.delete(k); }
      else { this.marks.set(k, 'dirty'); this.notes.set(k, 'Not saved yet'); }
    });
    tx.status = 'staged';
    tx.batch = true;
    if (source !== 'undo' && source !== 'redo') { this.undoStack.push(tx); if (this.undoStack.length > this.o.undoLimit) { this.undoStack.shift(); } this.redoStack = []; }
    tx.edits.forEach((e) => g.live.emit('cellValueChanged', { rowId: e.rowId, colId: e.colId, old: e.old, value: e.value, source: source, transaction: tx.id }));
    g.events.emit('changed', { what: 'edit' });
    return tx;
  }

  /** @private the unsaved edits of the given rows (all when none are named), each as what it was and what it is now */
  pendingOf(rowIds) {
    const g = this.grid, out = [], rows = new Map();
    this.original.forEach((o) => {
      if (rowIds && rowIds.indexOf(o.rowId) < 0) { return; }
      let row = rows.get(o.rowId);
      if (!row) { try { row = plain(g.rowModel.getRowById(o.rowId)); } catch (e) { row = null; } rows.set(o.rowId, row); }
      if (row) { out.push({ rowId: o.rowId, colId: o.colId, field: o.field, old: o.old, value: row[o.field] === undefined ? null : row[o.field] }); }
    });
    return out;
  }

  /** @private the staged transactions touching these rows leave the undo and redo lists (they are settled, or gone) */
  dropStaged(rowIds) {
    const touches = (t) => t.batch && (!rowIds || t.edits.some((e) => rowIds.indexOf(e.rowId) >= 0));
    this.undoStack = this.undoStack.filter((t) => !touches(t));
    this.redoStack = this.redoStack.filter((t) => !touches(t));
  }

  /**
   * Whether edits are kept as unsaved changes until commitBatch (the option editing.batch).
   * @returns {boolean}
   */
  isBatch() { return !!this.o.batch; }

  /**
   * The unsaved changes: one per cell, from what it held to what it holds now.
   * @param {string[]} [rowIds] only these rows
   * @returns {CellEdit[]}
   */
  batchEdits(rowIds) { return this.pendingOf(rowIds); }

  /**
   * The rows with unsaved changes.
   * @returns {string[]}
   */
  dirtyRows() { const seen = new Set(); this.original.forEach((o) => seen.add(o.rowId)); return Array.from(seen); }

  /**
   * What is wrong with the unsaved changes, in words: {rowId, colId, field, message} per cell the column's rules refuse in its row as it is now.
   * @param {string[]} [rowIds]
   * @returns {Array<{rowId: *, colId: string, field: string, message: string}>}
   */
  batchProblems(rowIds) {
    const g = this.grid, out = [];
    this.pendingOf(rowIds).forEach((e) => {
      const col = g.columns.get(e.colId), row = plain(g.rowModel.getRowById(e.rowId));
      const why = col ? validateCell(col, e.value, row) : null;
      if (why) { out.push({ rowId: e.rowId, colId: e.colId, field: e.field, message: why }); }
    });
    return out;
  }

  /**
   * Sends the unsaved changes as one transaction (source batch) to the write-back hook, validated first: a problem sends nothing.
   * @param {string[]} [rowIds] only these rows (one row's changes: a row save)
   * @returns {Promise<EditTransaction>} rejects with .problems, or the server's refusal (the old values come back)
   */
  commitBatch(rowIds) {
    const problems = this.batchProblems(rowIds);
    if (problems.length) { const e = new Error(problems[0].message); e.problems = problems; return Promise.reject(e); }
    const edits = this.pendingOf(rowIds);
    if (!edits.length) { return Promise.resolve({ id: 0, source: 'batch', edits: [], status: 'applied', proposalId: null }); }
    const tx = { id: ++this.seq, source: 'batch', edits: edits, status: 'pending', proposalId: null };
    const rows = rowIds || null;
    this.original.forEach((o, k) => { if (!rows || rows.indexOf(o.rowId) >= 0) { this.original.delete(k); } });
    this.dropStaged(rows);
    edits.forEach((e) => { const k = e.rowId + '\u001f' + e.colId; this.marks.set(k, this.o.fourEyes ? 'proposed' : 'edited'); this.notes.delete(k); });
    this.undoStack.push(tx);
    return Promise.resolve().then(() => this.send(tx));
  }

  /**
   * Puts the old values back and forgets the unsaved changes.
   * @param {string[]} [rowIds] only these rows
   * @returns {number} how many cells went back
   */
  discardBatch(rowIds) {
    const edits = this.pendingOf(rowIds);
    if (!edits.length) { return 0; }
    this.write(edits, 'old');
    edits.forEach((e) => { const k = e.rowId + '\u001f' + e.colId; this.original.delete(k); this.marks.delete(k); this.notes.delete(k); });
    this.dropStaged(rowIds || null);
    this.grid.live.emit('batchDiscarded', { cells: edits.length });
    this.grid.events.emit('changed', { what: 'edit' });
    return edits.length;
  }

  /** @private the server said no: the old values back, the transaction off the undo stack */
  refuse(tx, message) {
    this.write(tx.edits, 'old');
    tx.edits.forEach((e) => this.marks.delete(e.rowId + '\u001f' + e.colId));
    this.undoStack = this.undoStack.filter((t) => t !== tx);
    tx.status = 'refused';
    tx.message = message;
    this.grid.live.emit('editTransaction', this.describe(tx));
    this.grid.events.emit('changed', { what: 'edit' });
    const e = new Error(message);
    e.transaction = tx;
    throw e;
  }

  /** @private the edits' values (or old values) into the rows, one update per row */
  write(edits, which) {
    const g = this.grid, rows = new Map();
    edits.forEach((e) => {
      const cur = rows.get(e.rowId) || plain(g.rowModel.getRowById(e.rowId));
      cur[e.field] = e[which];
      rows.set(e.rowId, cur);
    });
    g.live.apply({ update: Array.from(rows.values()) });
  }

  /** @private a transaction as listeners and the server see it */
  describe(tx) { return { id: tx.id, source: tx.source, status: tx.status, proposalId: tx.proposalId, message: tx.message || null, edits: tx.edits.map((e) => Object.assign({}, e)) }; }

  /**
   * Takes the last transaction back (a new transaction, source undo).
   * @returns {Promise<?EditTransaction>}
   */
  undo() {
    const tx = this.undoStack.pop();
    if (!tx) { return Promise.resolve(null); }
    this.redoStack.push(tx);
    const back = tx.edits.slice().reverse().map((e) => Object.assign({}, e, { old: e.value, value: e.old }));
    return this.apply(back, 'undo').then((t) => { back.forEach((e) => { if (this.marks.get(e.rowId + '\u001f' + e.colId) === 'edited') { this.marks.delete(e.rowId + '\u001f' + e.colId); } }); this.grid.live.emit('editUndone', { transaction: tx.id }); return t; });
  }

  /**
   * Does the last undone transaction again.
   * @returns {Promise<?EditTransaction>}
   */
  redo() {
    const tx = this.redoStack.pop();
    if (!tx) { return Promise.resolve(null); }
    this.undoStack.push(tx);
    return this.apply(tx.edits.map((e) => Object.assign({}, e)), 'redo').then((t) => { this.grid.live.emit('editRedone', { transaction: tx.id }); return t; });
  }

  /**
   * Whether there is something to undo and to redo.
   * @returns {{undo: number, redo: number}}
   */
  history() { return { undo: this.undoStack.length, redo: this.redoStack.length }; }

  /**
   * A four-eyes proposal decided: approved keeps the values (marked edited), rejected puts the old ones back.
   * @param {string} proposalId
   * @param {('approved'|'rejected')} decision
   * @returns {boolean} whether there was such a proposal
   */
  resolveProposal(proposalId, decision) {
    const tx = this.proposals.get(proposalId);
    if (!tx) { return false; }
    this.proposals.delete(proposalId);
    if (decision === 'rejected') { this.write(tx.edits, 'old'); tx.edits.forEach((e) => this.marks.delete(e.rowId + '\u001f' + e.colId)); this.undoStack = this.undoStack.filter((t) => t !== tx); }
    else { tx.edits.forEach((e) => this.marks.set(e.rowId + '\u001f' + e.colId, 'edited')); }
    tx.status = decision === 'rejected' ? 'rejected' : 'applied';
    this.grid.live.emit('proposalResolved', { proposalId: proposalId, decision: decision, transaction: this.describe(tx) });
    this.grid.events.emit('changed', { what: 'edit' });
    return true;
  }

  /**
   * Pasted text (tab-separated) from a cell down and right; one value over a larger range fills it. Cells that cannot be edited are
   * skipped; values that do not read or are not valid are left out and listed. One transaction.
   * @param {string} text
   * @param {{r: number, c: number, r2: number, c2: number}} at the focus or the range (r2, c2: its far corner)
   * @returns {Promise<{transaction: ?EditTransaction, pasted: number, skipped: number, problems: Array<{r: number, c: number, message: string}>}>}
   */
  paste(text, at) { return this.pasteBlock(parseTsv(text), at); }

  /**
   * A block of cell text (rows of cells, as read from tab-separated text or an HTML table) pasted from a cell down and right; a block smaller
   * than the range is repeated over it. Several ranges: the block lands in each, a cell once. The grid's clipboard.processCellFromClipboard
   * may change each text. Cells that cannot be edited are skipped; values that do not read or are not valid are left out and listed. One
   * transaction.
   * @param {string[][]} grid
   * @param {Object} at one range {r, c, r2, c2} (its first cell and far corner) or an array of them
   * @returns {Promise<Object>} {transaction, pasted, skipped, problems}
   */
  pasteBlock(grid, at) {
    const g = this.grid, R = g.rowCount(), C = g.shownColumns().length, cells = [], problems = [];
    if (!grid.length) { return Promise.resolve({ transaction: null, pasted: 0, skipped: 0, problems: [] }); }
    const bw = Math.max.apply(null, grid.map((x) => x.length)), proc = g.o && g.o.clipboard && g.o.clipboard.processCellFromClipboard, seen = new Set();
    let skipped = 0;
    (Array.isArray(at) ? at : [at]).forEach((a) => {
      const h = a.r2 === undefined ? 1 : a.r2 - a.r + 1, w = a.c2 === undefined ? 1 : a.c2 - a.c + 1;
      const sh = { rows: Math.max(grid.length, h), cols: Math.max(bw, w) };
      sh.repeat = sh.rows > grid.length || sh.cols > bw;      // a block smaller than the range is repeated over it
      for (let i = 0; i < sh.rows && a.r + i < R; i++) {
        for (let j = 0; j < sh.cols && a.c + j < C; j++) {
          let text1 = sh.repeat ? (grid[i % grid.length] || [])[j % bw] : (grid[i] || [])[j];
          if (text1 === undefined) { continue; }
          const r = a.r + i, c = a.c + j, key = r + ':' + c;
          if (seen.has(key)) { continue; }
          seen.add(key);
          if (!this.canEdit(r, c)) { skipped++; continue; }
          if (proc) { text1 = String(proc({ row: r, col: c, columnId: g.shownColumns()[c].id, value: text1 })); }
          const p = parseCellText(g.shownColumns()[c], text1, { locale: this.o.locale });
          if (p.error) { problems.push({ r: r, c: c, message: p.error }); continue; }
          cells.push({ r: r, c: c, value: p.value });
        }
      }
    });
    const plan = this.plan(cells);
    plan.problems.forEach((x) => problems.push(x));
    return this.apply(plan.edits, 'paste').then((tx) => ({ transaction: tx.edits.length ? tx : null, pasted: plan.edits.length, skipped: skipped, problems: problems }));
  }

  /**
   * Empties the editable cells of a range (Delete); a required cell is left as it is and listed.
   * @param {{r1: number, c1: number, r2: number, c2: number}} range
   * @returns {Promise<{transaction: ?EditTransaction, problems: Array}>}
   */
  clear(range) { return this.clearRanges([range], 'clear'); }

  /**
   * Empties the editable cells of several ranges as one transaction (a cut: the copy is made first, by the view); a required cell is
   * left as it is and listed.
   * @param {Object[]} ranges {r1, c1, r2, c2} each
   * @param {string} [source] the transaction's source (default clear)
   * @returns {Promise<Object>} {transaction, problems}
   */
  clearRanges(ranges, source) {
    const cells = [], seen = new Set();
    ranges.forEach((q) => {
      for (let r = Math.min(q.r1, q.r2); r <= Math.max(q.r1, q.r2); r++) {
        for (let c = Math.min(q.c1, q.c2); c <= Math.max(q.c1, q.c2); c++) { if (!seen.has(r + ':' + c) && this.canEdit(r, c)) { seen.add(r + ':' + c); cells.push({ r: r, c: c, value: null }); } }
      }
    });
    const plan = this.plan(cells);
    return this.apply(plan.edits, source || 'clear').then((tx) => ({ transaction: tx.edits.length ? tx : null, problems: plan.problems }));
  }
}

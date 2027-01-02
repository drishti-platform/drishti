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
/* The columnar row model: a grid's rows held by column (typed arrays, dictionary-encoded words), never as one object per row. It is the client row
   model with the rows' storage swapped: the data's row number stands for a row (the model's `rows` is only the numbers 0..n-1), a value is read
   from its column's vector, and the three steps that cost a million rows an object each are done by the kernels of drishti-data over the vectors,
   the same functions a worker runs: the filter (a bitmap per column, a word column tested once per distinct word, the bitmaps anded), the sort keys
   (a number's own value, a word's rank) and the ids (found only when asked). Groups, aggregates, open state, ids and events are the client model's,
   so the answers equal its answers on the same data. The row the grid draws is a view: a small object over the columns, made for the rows in view. */
import { ClientRowModel, getValue, memberText, SEP, renamedOptions } from '../../drishti-grid-model/src/drishti_index.js';
import { provide, staticUrl } from '../../drishti-kernel/src/drishti_index.js';
import { compareValues, rowFilter, searchWords, aggFunc, isBlank } from '../../drishti-values/src/drishti_index.js';
import { ColumnTable, columnBits, sortKeyOf, BitSet, queryable, runQuery, DataWorker, TableStream } from '../../drishti-data-core/src/drishti_index.js';
import { pivotColumnar } from './drishti_columnar-pivot.js';

/** @private a column's vector, or null when the column is not read straight from one (a value getter, a restricted column, a field that is not there) */
function vectorFor(table, col) {
  if (col.valueGetter || col.restricted) { return null; }
  return table.vector(col.field) || null;
}

/** From this many rows a table is queried in the data worker when the page has one (the option workerRows changes it). */
const WORKER_ROWS = 100000;
/** The worker file of this library: the data worker with the pivot operation registered. */
export const PIVOT_WORKER = 'elements/drishti-grid-columnar/drishti_pivot-worker.js';
let TABLES = 0;

/**
 * The columnar row model.
 *
 * Filter, sort, group and aggregate are the query kernels of drishti-data-core (runQuery), run in the data worker for a large table and on the
 * page's thread for a small one or when there is no worker: the same function, so the same answers either way. A request in the worker is
 * answered later, and a newer request supersedes it (an answer of a superseded request is never drawn); until it lands the rows shown are the
 * last answer's. `idle()` is a promise that settles when no request is waiting, and `ensureRange` waits for it. A worker that fails is given up and
 * the page's thread answers. The option `worker` is false (never), true (whenever the page has a Worker) or a DataWorker (shared with others);
 * by default a table of workerRows (100,000) or more uses one.
 */
export class ColumnarRowModel extends ClientRowModel {
  /**
   * @param {{columns: Object, table: ColumnTable, frame: Object, rows: Object[], getRowId: function(Object, number): string, idField: string,
   *   openLevels: number, clientAggregation: boolean}} o the data as a ColumnTable, as a frame of drishti-data (typed arrays kept, words
   *   encoded), or as row objects (copied by column, then dropped); idField names the column that identifies a row
   */
  constructor(o) {
    o = renamedOptions(o || {});                                       // the earlier spellings of the grid's options, said once
    if (o.treeData) { throw new Error('the columnar row model has no tree data: use the client row model'); }
    const table = o.table || (o.frame ? ColumnTable.fromFrame(o.frame) : ColumnTable.fromRows(o.rows || []));
    const ident = new Uint32Array(table.length);
    for (let i = 0; i < ident.length; i++) { ident[i] = i; }
    super(Object.assign({}, o, { rows: ident, treeData: false, table: table }));
    this.capabilities = Object.freeze(Object.assign({}, this.capabilities, { tree: false, live: 'here', write: 'here' }));
  }

  /**
   * Sets the table before the first refresh; ids come from idField or getRowId, else the row's number.
   * @protected
   * @param {Object} o the options as given
   * @returns {void}
   */
  init(o) {
    this.table = o.table;
    const user = o.getRowId, field = o.idField;
    this.idField = field;
    this.getRowId = (r, i) => {
      if (field) {                                                              // the column is read from the table now (a transaction makes a new one)
        if (typeof r === 'number') { const v = this.table.vector(field).get(r); return v === null || v === undefined ? String(i) : String(v); }
        const w = r ? r[field] : undefined;
        return w === null || w === undefined ? String(i) : String(w);
      }
      const row = typeof r === 'number' ? this.table.rowView(r) : r;
      if (user) { return user(row, i); }
      return row && row.id !== undefined && row.id !== null ? String(row.id) : String(i);
    };
    this.idsBuilt = null;
    this.seq = 0;                                  // the newest query's number: an answer of an older one is dropped
    this.inflight = null;                          // the promise of the query being answered (idle() waits for it)
    this.engine = { option: o.worker, rows: o.workerRows || WORKER_ROWS, dw: null, key: 'table-' + (++TABLES), sent: null, own: false };
  }

  /**
   * The ids, found when asked (a million strings are not held for a grid that never looks one up).
   * @returns {Map<string, number>}
   */
  get idIndex() {
    if (!this.idsBuilt) {
      const m = new Map();
      for (let i = 0; i < this.rows.length; i++) { m.set(this.getRowId(i, i), i); }
      this.idsBuilt = m;
    }
    return this.idsBuilt;
  }

  set idIndex(m) { this.idsBuilt = m; }

  /**
   * Forgets the ids found so far (they are found again when one is asked).
   * @protected
   * @returns {void}
   */
  reindexIds() { this.idsBuilt = null; }

  /**
   * The row's view (a small object over the columns, made now, not kept).
   * @protected
   * @param {number} i
   * @returns {Object}
   */
  rowOf(i) { return this.table.rowView(i); }

  /**
   * A row's value in a column: from its vector (the row is its number here); a value getter reads the row's view.
   * @protected
   * @param {(number|Object)} row the row's number (or a view)
   * @param {Object} col
   * @returns {*}
   */
  value(row, col) {
    if (typeof row !== 'number') { return getValue(row, col); }
    const vec = vectorFor(this.table, col);
    return vec ? vec.get(row) : getValue(this.table.rowView(row), col);
  }

  /**
   * The rows that pass the filters: a bitmap per filtered column, anded; the quick filter, which reads every shown column, on what is left.
   * @protected
   * @returns {Uint32Array}
   */
  matching() {
    const n = this.rows.length, model = this.filterModel || {};
    const ids = Object.keys(model).filter((k) => model[k]);
    let bits = null, generic = null;
    ids.forEach((id) => {
      const col = this.columns.get(id);
      if (!col) { throw new Error('a filter on ' + id + ', which is not a column'); }
      const vec = vectorFor(this.table, col);
      if (vec) {
        const keep = rowFilter({ [id]: model[id] }, '', [col], (v) => v);                                      // the value itself stands for the row
        const mask = columnBits(vec, keep);
        bits = bits ? bits.and(mask) : mask;
      } else { generic = generic || {}; generic[id] = model[id]; }
    });
    let idx = (bits || new BitSet(n, true)).toIndex();
    const quick = this.quickFilter;
    if (generic || searchWords(quick).length) {
      const test = rowFilter(generic || {}, quick, quick ? this.columns.visible() : this.columns.all(), (r, c) => this.value(r, c));
      if (test) {
        let k = 0;
        for (let i = 0; i < idx.length; i++) { if (test(idx[i])) { idx[k++] = idx[i]; } }
        idx = idx.slice(0, k);
      }
    }
    return idx;
  }

  /**
   * One typed key per row: a number column's values, a text column's words ranked once; anything else the client model's way.
   * @protected
   * @param {Uint32Array} idx the rows to order
   * @param {Object} col
   * @returns {Float64Array}
   */
  sortKeys(idx, col) {
    const vec = vectorFor(this.table, col);
    if (vec && (vec.kind === 'number' || vec.kind === 'text' || vec.kind === 'boolean') && (col.type === 'number') === (vec.kind === 'number')) {
      return sortKeyOf(vec, compareValues);
    }
    return super.sortKeys(idx, col);
  }

  /**
   * The query as a plain specification for the kernels, or null when a column it needs is not read straight from a vector of numbers, words or
   * booleans (a value getter, a column's own comparator, a restricted column, a mixed column): then the client model's own way answers.
   * @protected
   * @returns {?Object}
   */
  querySpec() {
    if (this.treeData) { return null; }
    const table = this.table, model = this.filterModel || {}, spec = { filters: [], quick: '', quickFields: [], sort: [], group: null };
    const vec = (col) => { const v = vectorFor(table, col); return queryable(v) ? v : null; };
    for (const id of Object.keys(model).filter((k) => model[k])) {
      const col = this.columns.get(id);
      if (!col) { throw new Error('a filter on ' + id + ', which is not a column'); }
      if (!vec(col)) { return null; }
      spec.filters.push({ id: id, field: col.field, filter: model[id] });
    }
    if (searchWords(this.quickFilter).length) {
      spec.quick = this.quickFilter;
      for (const col of this.columns.visible()) { if (!vec(col)) { return null; } spec.quickFields.push({ id: col.id, field: col.field }); }
    }
    for (const s of (this.sortModel || []).filter((x) => this.columns.get(x.colId))) {
      const col = this.columns.get(s.colId), v = vec(col);
      if (col.comparator || !v || (col.type === 'number') !== (v.kind === 'number')) { return null; }
      spec.sort.push({ field: col.field, dir: s.sort === 'desc' ? -1 : 1 });
    }
    if (this.groupBy.length) {
      const by = [];
      for (const id of this.groupBy) { const col = this.columns.get(id); if (!col) { throw new Error('no column ' + id + ' to group by'); } if (!vec(col)) { return null; } by.push({ id: id, field: col.field }); }
      const values = [];
      for (const col of this.columns.all().filter((c) => c.agg && c.type === 'number' && this.groupBy.indexOf(c.id) < 0)) {
        if (col.additive === false || !aggFunc(col.agg) || !this.clientAggregation) { continue; }          // the server's figure: none here
        if (!vec(col) || aggFunc(col.agg).members) { return null; }          // (a median, a percentile, a weighted average: from the members, in the client's own groups)
        values.push({ id: col.id, field: col.field, func: col.agg });
      }
      spec.group = { by: by, values: values };
    }
    return spec;
  }

  /**
   * The data worker this model queries through, when the table is large enough (or the option says so) and the page has one; null otherwise.
   * @protected
   * @returns {?DataWorker}
   */
  dataWorker() {
    const e = this.engine, opt = e.option;
    if (e.dw) { return e.dw.usesWorker() ? e.dw : null; }
    if (opt === false || (opt === undefined && (this.table.length < e.rows || typeof Worker === 'undefined'))) { return null; }
    if (opt && typeof opt === 'object') { e.dw = opt; }
    else { e.dw = new DataWorker({ worker: opt !== false, url: staticUrl(PIVOT_WORKER) }); e.own = true; }          // the data worker with the pivot beside the kernels
    return e.dw.usesWorker() ? e.dw : null;
  }

  /**
   * Filters, sorts, groups and flattens again: in the worker (answered later) or on the page.
   * @param {string} [reason]
   * @returns {void}
   */
  refresh(reason) {
    if (reason && typeof reason === 'object') { reason = 'refresh'; }
    const spec = this.querySpec(), seq = ++this.seq;
    this.inflight = null;
    if (!spec) { super.refresh(reason); return; }
    if (!spec.filters.length && !spec.quick && !spec.sort.length && !spec.group) {            // nothing to compute: every row, in the data's order
      this.apply({ view: this.rows instanceof Uint32Array ? this.rows : Uint32Array.from(this.rows), groups: null }, spec, reason);
      return;
    }
    const dw = this.dataWorker();
    if (!dw) { this.apply(runQuery(this.table, spec), spec, reason); return; }
    this.events.emit('loading', { reason: reason || 'refresh', busy: true });
    const e = this.engine;
    if (e.sent !== this.table) { e.sent = this.table; e.ready = dw.putTable(e.key, this.table); }
    if (e.last) { dw.cancelQuery(e.last); }
    const run = e.ready.then(() => { const q = dw.query(e.key, spec); e.last = q; return q; }).then((answer) => {
      if (seq !== this.seq || answer.cancelled) { return; }                          // superseded: never drawn
      this.inflight = null;
      this.apply(answer, spec, reason);
    }, (err) => {
      if (seq !== this.seq) { return; }
      e.dw = null; e.option = false; dw.destroy();                                   // the worker failed: the page's thread answers from now on
      this.inflight = null;
      this.apply(runQuery(this.table, spec), spec, reason);
      void err;
    });
    this.inflight = run;
  }

  /**
   * E11: the pivot of the rows that pass the filters, in the data worker for a large table (else on the page's thread); null when the view
   * reads a field the kernels cannot (the grid then computes it from row views).
   * @param {Object} view a PivotView
   * @param {{state: Object, nonAdditive: string[]}} o the open state and the fields that are not additive
   * @returns {(Object|Promise<Object>|null)} the answer when the page's thread made it, a promise for the worker's, null when not eligible
   */
  pivotAsync(view, o) { return pivotColumnar(this, view, o); }

  /**
   * A promise that settles when no request is waiting for its answer (the rows shown are then the newest request's).
   * @returns {Promise<void>}
   */
  idle() {
    const wait = () => { const p = this.inflight; return p ? p.then(wait) : Promise.resolve(); };
    return wait();
  }

  /**
   * The rows of a range are in when no request is waiting: the contract's ensureRange.
   * @returns {Promise<void>}
   */
  ensureRange() { return this.idle(); }

  /** @private takes an answer of the kernels: the view, the groups, the display */
  apply(answer, spec, reason) {
    this.view = answer.view;
    this.groupNodes = [];
    this.groupRoot = null;
    this.groupByKey = new Map();
    if (answer.groups) { this.groupsFrom(answer.groups, spec.group); }
    this.flatten();
    this.events.emit('rowsChanged', { reason: reason || 'refresh' });
  }

  /** @private the group nodes of the client model's shape, made from the kernel's arrays (no row is read) */
  groupsFrom(a, group) {
    const cols = this.groupBy.map((id) => this.columns.get(id)), nodes = this.groupNodes, root = { path: [], children: [], byKey: new Map(), rows: [] };
    const valueCols = this.columns.all().filter((c) => c.agg && c.type === 'number' && this.groupBy.indexOf(c.id) < 0);
    for (let k = 0; k < a.count; k++) {
      const up = a.parent[k] < 0 ? root : nodes[a.parent[k]], v = a.value[k], t = memberText(v);
      const g = { id: k, path: up.path.concat([t]), depth: a.level[k], field: cols[a.level[k]].id, value: isBlank(v) ? null : v, children: [], byKey: new Map(),
        rows: a.rows.subarray(a.start[k], a.start[k] + a.own[k]), count: a.counts[k], aggregates: {}, states: {}, serverCols: [] };
      nodes.push(g);
      this.groupByKey.set(g.path.join(SEP), g);
      up.byKey.set(t, g);
      up.children.push(g);
      valueCols.forEach((c) => {
        const ag = a.aggregates[c.id];
        if (ag) { g.states[c.id] = ag.states[k]; g.aggregates[c.id] = ag.results[k]; } else { g.aggregates[c.id] = null; g.serverCols.push(c.id); }
      });
      g.pendingServer = g.serverCols.slice();
    }
    this.groupRoot = root;
    this.sortGroups(root, valueCols);
    void group;
  }

  /**
   * The table grew at its end (rows are only added, the rows already here keep their numbers): the rows shown stay valid while the answer for the longer
   * table is found, so a grid that is scrolled, sorted or filtered while an Arrow stream loads does not jump.
   * @param {ColumnTable} table the longer table
   * @returns {void}
   */
  grow(table) {
    const old = this.table.length;
    if (table.length < old) { this.setTable(table); return; }
    this.table = table;
    const ident = new Uint32Array(table.length);
    for (let i = 0; i < ident.length; i++) { ident[i] = i; }
    this.rows = ident;
    this.idsBuilt = null;
    this.engine.sent = null;
    this.refresh('rows');
  }

  /**
   * Fills the model from an Arrow IPC stream as it arrives: the first batch makes the first rows, the row count grows with the rest (see TableStream).
   * Emits `loading` {rows, batches, final} with every table and returns the final table. Scrolling, sorting and filtering work meanwhile.
   * @param {(Response|ReadableStream|ArrayBuffer|Uint8Array)} source
   * @param {{Arrow: Object, first: number, grow: number}} o Arrow JS and the TableStream's options
   * @returns {Promise<ColumnTable>}
   */
  stream(source, o) {
    let first = true;
    return new TableStream(Object.assign({}, o, { onTable: (table, info) => {
      if (first) { first = false; this.setTable(table); } else { this.grow(table); }
      this.events.emit('loading', { rows: info.rows, batches: info.batches, final: info.final, busy: !info.final });
    } })).read(source);
  }

  /**
   * Adds, updates (by id) and removes (by id) rows, with the client model's result. The columns are made again from the rows as they are
   * after the change (a cost of the row count, once per transaction: a feed of many small changes belongs to the window model or to a
   * grid with `rowModel: 'client'`); the sort, the filter and the groups then apply to the new table as they did to the old one.
   * @param {{add: Object[], update: Object[], remove: Array<(Object|string)>}} t
   * @returns {{added: number, updated: number, removed: number, changes: Array<{id: string, cells: Object}>, staleGroups: string[][]}}
   */
  applyTransaction(t) {
    const names = this.table.names.slice(), n = this.table.length, objs = new Array(n), at = new Map();
    for (let i = 0; i < n; i++) {
      const v = this.table.rowView(i), o = {};
      for (let k = 0; k < names.length; k++) { o[names[k]] = v[names[k]]; }
      objs[i] = o;
      at.set(this.getRowId(i, i), i);
    }
    const idOf = (r) => this.getRowId(r, -1);
    let added = 0, updated = 0, removed = 0;
    const changes = [];
    (t.update || []).forEach((r) => {
      const id = idOf(r), i = at.get(id);
      if (i === undefined) { return; }
      const before = objs[i];
      objs[i] = r;
      Object.keys(r).forEach((k) => { if (names.indexOf(k) < 0) { names.push(k); } });
      updated++;
      const cells = this.changesOf(before, r);
      if (Object.keys(cells).length) { changes.push({ id: id, cells: cells }); }
    });
    let rows = objs;
    if (t.remove && t.remove.length) {
      const gone = new Set(t.remove.map((r) => (typeof r === 'string' ? r : idOf(r))));
      rows = objs.filter((r, i) => !gone.has(idOf(r)));
      removed = objs.length - rows.length;
    }
    (t.add || []).forEach((r) => { rows.push(r); added++; Object.keys(r).forEach((k) => { if (names.indexOf(k) < 0) { names.push(k); } }); });
    if (!added && !removed && !updated) { return { added: 0, updated: 0, removed: 0, changes: changes, staleGroups: [] }; }
    this.table = ColumnTable.fromRows(rows, names);
    const ident = new Uint32Array(rows.length);
    for (let i = 0; i < ident.length; i++) { ident[i] = i; }
    this.rows = ident;
    this.seq++;
    if (this.engine) { this.engine.sent = null; }
    this.reindexIds();
    this.refresh('transaction');
    return { added: added, updated: updated, removed: removed, changes: changes, staleGroups: this.groupNodes ? this.groupNodes.map((g) => g.path) : [] };
  }

  /**
   * Ends the worker this model started (a shared one is left to its owner) and forgets the table in it.
   * @returns {void}
   */
  destroy() {
    const e = this.engine;
    this.seq++;
    if (e.dw) { e.dw.dropTable(e.key); if (e.own) { e.dw.destroy(); } e.dw = null; }
  }

  /**
   * The bytes the columns hold.
   * @returns {number}
   */
  bytes() { return this.table.bytes(); }

  /**
   * The rows that pass the filters as plain objects of their own fields (a row of this model is a view over the columns: its fields are on its
   * prototype, so a host's `Object.assign({}, row)` or spread would get nothing).
   * @returns {Object[]}
   */
  rowsForServer() {
    const names = this.table.names, out = this.filteredRows();
    for (let i = 0; i < out.length; i++) { const v = out[i], o = {}; for (let k = 0; k < names.length; k++) { o[names[k]] = v[names[k]]; } out[i] = o; }
    return out;
  }

  /**
   * Replaces every row. Row objects (what a page, a feed and the AG adapter hand over) are copied by column into a new table; the row numbers
   * of the model's own steps (a Uint32Array into the table held) are taken as they are.
   * @param {Object[]|Uint32Array} rows
   * @returns {void}
   */
  setRows(rows) {
    if (rows instanceof Uint32Array) { super.setRows(rows); return; }
    this.setTable(ColumnTable.fromRows(rows || []));
  }

  /**
   * Replaces the data.
   * @param {ColumnTable} table
   * @returns {void}
   */
  setTable(table) {
    this.table = table;
    this.seq++;
    this.view = new Uint32Array(0);
    this.display = null;
    if (this.engine) { this.engine.sent = null; }
    const ident = new Uint32Array(table.length);
    for (let i = 0; i < ident.length; i++) { ident[i] = i; }
    this.setRows(ident);
  }
}

provide('grid.rowModel', 'columnar', {
  name: 'columnar',
  title: 'The rows held by column (typed arrays, dictionary-encoded words)',
  priority: 20,
  match: (o) => !!(o.table || o.frame) || (!o.datasource && !o.treeData && !o.rowModel),    // the default for rows in the page (owner 12-06); rowModel: 'client' keeps plain rows
  create: (o, columns) => new ColumnarRowModel({ columns: columns, treeData: o.treeData, getTreePath: o.getTreePath, table: o.table, frame: o.frame, rows: o.rows, idField: o.idField, getRowId: o.getRowId,
    clientAggregation: o.clientAggregation, openLevels: o.openLevels, groupFooters: o.groupFooters, groupFooterLabel: o.groupFooterLabel, worker: o.worker, workerRows: o.workerRows })
}, { replace: true });

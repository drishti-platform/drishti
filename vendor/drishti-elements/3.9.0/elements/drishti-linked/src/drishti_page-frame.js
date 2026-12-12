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
/* One PageFrame per page: the one owner of the columns a page's panels show. A data entry's answer is kept by column (a ColumnTable: Arrow buffers
   in place, dictionary codes for text, masked cells as MaskedVector), keyed by (entry, query, as-of). A panel asks the frame for a VIEW: a row-index
   vector over the shared columns that passes the filters the link coordinator gave it; row objects are made only when a caller asks for one row. Two
   panels on one entry share one table. The frame filters, hides and counts the rows it HOLDS and adds nothing up: every figure comes from the server
   in an answer (see the coordinator). Caps are honest: an entry over its cap, or a page over its budget, is windowed and marked partial, never cut
   silently. The frame lives in the page: dispose() on sign-out or a change of identity. */
import { ColumnTable } from '../../drishti-data-core/src/drishti_index.js';
import { marksOf, withMarks } from './drishti_marks.js';
import { bitsOf, treeKey, pruneTree } from './drishti_contexts.js';

/** The proposed caps (C1 and the owner's decision of 2026-12-11): rows and bytes per entry, bytes per page. */
export const LIMITS = { entryRows: 1000000, entryBytes: 64 * 1048576, pageBytes: 256 * 1048576 };

const MAX_SLOTS_PER_ENTRY = 2;

/** @private an answer's table as a ColumnTable */
function tableOf(a) {
  if (a.table instanceof ColumnTable) { return a.table; }
  if (a.table && a.table.cols && a.table.names) { return ColumnTable.fromFrame(a.table); }          // a DataFrame
  if (Array.isArray(a.rows)) { return ColumnTable.fromRows(a.rows, a.names); }
  if (!a.table && !a.rows) { return null; }
  throw new Error('an answer holds its table as a ColumnTable, a DataFrame or rows');
}

/** @private the key of a slot: entry, query and as-of */
export function slotKey(name, query, asOf) {
  return name + '|' + (query ? treeKey(query.filter) + '|' + JSON.stringify(query.sort || null) + '|' + JSON.stringify(query.columns || null) : '') + '|' + JSON.stringify(asOf === undefined ? 'live' : asOf);
}

/** What the frame holds of one answer. */
class Slot {
  constructor(key, name, request) { this.key = key; this.name = name; this.request = request; this.table = null; this.marks = marksOf(null); this.mode = 'held'; this.bytes = 0; this.used = 0; this.visible = 0; this.evicted = false; }
}

/** A panel's window over an entry's columns. */
export class FrameView {
  /**
   * @param {PageFrame} frame
   * @param {string} name the entry
   * @param {{columns: ?string[], detail: ?string, id: ?string}} [o]
   */
  constructor(frame, name, o) {
    o = o || {};
    this.frame = frame; this.entry = name; this.id = o.id || null; this.columns = o.columns || null; this.detail = o.detail || 'auto';
    this._filter = null; this._highlight = null; this._fk = ''; this._hk = '';
    this._idx = null; this._hl = null; this._refused = []; this._on = []; this._dead = false;
  }

  /** @returns {?Object} the ColumnTable behind the view (null before the first answer, or when the frame could not hold it) */
  get table() { const s = this.frame.slotOf(this.entry); return s ? s.table : null; }
  /** @returns {Object} the marks of the answer behind the view */
  get marks() { const s = this.frame.slotOf(this.entry); return s ? s.marks : marksOf(null); }
  /** @returns {string} held (every row is here, the frame filters) or windowed (pages; the server filters) */
  get mode() { const s = this.frame.slotOf(this.entry); return s ? s.mode : 'held'; }
  /** @returns {{field: string, code: string}[]} the filter leaves this view dropped, each alone (masked-column, or unknown-column: another entry's field) */
  get refused() { return this._refused.slice(); }
  /** @returns {number} how many rows pass the filter among the rows held (rows in hand: for a count to SHOW, see heldCount) */
  get length() { return this.indices().length; }
  /**
   * The count of rows that may be shown as a count: only when the frame holds every row of the entry (not partial, not windowed, not let go). Otherwise
   * null, and the count is the server's.
   * @returns {?number}
   */
  get heldCount() { const s = this.frame.slotOf(this.entry); return s && s.table && s.mode === 'held' && !s.marks.partial ? this.length : null; }

  /**
   * Sets the filter (hide) and the highlight (mark) of this view. The change event fires when either differs from before.
   * @param {{filter: ?Object, highlight: ?Object}} f trees
   * @returns {boolean} whether anything changed
   */
  setFilter(f) {
    const fk = treeKey(f && f.filter), hk = treeKey(f && f.highlight);
    if (fk === this._fk && hk === this._hk) { return false; }
    this._filter = (f && f.filter) || null; this._highlight = (f && f.highlight) || null; this._fk = fk; this._hk = hk;
    this._idx = null; this._hl = null; this._refused = [];
    this._fire('filter');
    return true;
  }

  /** @returns {?Object} the filter tree this view was given (the server is asked with it too) */
  get filter() { return this._filter; }
  /** @returns {?Object} the highlight tree this view was given */
  get highlight() { return this._highlight; }

  /**
   * The rows held that pass the filter, in the table's order. A windowed entry is not filtered here (the server filters it).
   * @returns {Uint32Array}
   */
  indices() {
    if (this._idx) { return this._idx; }
    const s = this.frame.slotOf(this.entry);
    if (!s || !s.table) { return (this._idx = new Uint32Array(0)); }
    this.frame._touch(s);
    let bits = null;
    if (this._filter && s.mode === 'held') { bits = this._bits(s.table, this._filter); }
    const n = s.visible;
    if (!bits) { const all = new Uint32Array(n); for (let i = 0; i < n; i++) { all[i] = i; } return (this._idx = all); }
    const out = bits.toIndex();
    return (this._idx = n < s.table.length ? out.filter((i) => i < n) : out);
  }

  /**
   * The rows held that pass the highlight (a bitmap), or null when nothing is highlighted.
   * @returns {?Object} a BitSet
   */
  highlighted() {
    if (this._hl !== null) { return this._hl || null; }
    const s = this.frame.slotOf(this.entry);
    if (!this._highlight || !s || !s.table || s.mode !== 'held') { this._hl = false; return null; }
    const b = this._bits(s.table, this._highlight);
    this._hl = b || false;
    return b;
  }

  /** @private */
  _bits(table, tree) {
    const p = pruneTree(tree, (f) => { const v = table.vector(f); return !v ? 'unknown-column' : v.kind === 'masked' ? 'masked-column' : null; });
    p.dropped.forEach((d) => { if (!this._refused.some((r) => r.field === d.field && r.code === d.code)) { this._refused.push(d); } });
    return p.tree ? bitsOf(table, p.tree) : null;
  }

  /**
   * One row as a small object reading the columns (made when asked; nothing else makes row objects).
   * @param {number} i the row number in the table
   * @returns {?Object}
   */
  row(i) { const t = this.table; return t ? t.rowView(i) : null; }

  /**
   * The rows that pass, as views over the columns (no row is copied: a view reads its cells when asked).
   * @returns {Object[]}
   */
  rows() { const t = this.table; return t ? Array.from(this.indices(), (i) => t.rowView(i)) : []; }

  /**
   * Listens to changes: `change` {reason: filter | data | marks, length}.
   * @param {string} type only 'change'
   * @param {function(Object): void} fn
   * @returns {function(): void} stops listening
   */
  on(type, fn) {
    if (type !== 'change') { throw new Error('a frame view has one event: change'); }
    this._on.push(fn);
    return () => { this._on = this._on.filter((x) => x !== fn); };
  }

  /** @private */
  _fire(reason) { if (this._dead) { return; } const e = { reason: reason, length: this.length }; this._on.slice().forEach((fn) => fn(e)); }
  /** @private the frame says its data changed */
  _data(reason) { this._idx = null; this._hl = null; this._refused = []; this._fire(reason || 'data'); }

  /**
   * Lets go of the view.
   * @returns {void}
   */
  dispose() { this._dead = true; this._on = []; this.frame._drop(this); }
}

/**
 * The one owner of the columns a page's panels show.
 */
export class PageFrame {
  /**
   * @param {{limits: ?Object, reader: ?function(Object): Promise<Object>}} [o] limits: override of LIMITS; reader: ({entry, query, asOf, signal}) answers an entry (the host's adapter)
   */
  constructor(o) {
    o = o || {};
    this.limits = Object.assign({}, LIMITS, o.limits || {});
    this.reader = o.reader || null;
    this._entries = new Map(); this._slots = new Map(); this._current = new Map(); this._views = new Set(); this._tick = 0; this._dead = false;
  }

  /**
   * Declares a data entry of the page.
   * @param {string} name
   * @param {{key: ?string[], cap: ?number, detail: ?string, asOf: ?string, capabilities: ?Object, fields: ?string[], masked: ?string[]}} [spec] key: the key columns; cap: the entry's row cap; asOf: follow | fixed | a date; capabilities: {asOf: false} for a table that cannot answer as-of; fields, masked: the columns the entry has and the ones masked for this reader, when known before any rows are held (else the held table says)
   * @returns {PageFrame} this
   */
  declare(name, spec) { this._entries.set(name, Object.assign({ key: [], cap: null, detail: 'auto', asOf: null, capabilities: null, fields: null, masked: null }, spec || {})); return this; }

  /**
   * The columns of an entry as far as the frame knows: from the table it holds, else from what was declared. Null when unknown (a host table not yet read):
   * a filter on it is then sent and the server's refusal is the drop.
   * @param {string} name
   * @returns {?{names: Set<string>, masked: Set<string>}}
   */
  columnsOf(name) {
    const s = this.slotOf(name), spec = this._entries.get(name);
    if (s && s.table) { const t = s.table; return { names: new Set(t.names), masked: new Set(t.names.filter((n) => t.vector(n).kind === 'masked')) }; }
    if (spec && spec.fields) { return { names: new Set(spec.fields), masked: new Set(spec.masked || []) }; }
    return null;
  }
  /**
   * What was declared for an entry.
   * @param {string} name
   * @returns {?Object} what was declared
   */
  entry(name) { return this._entries.get(name) || null; }
  /**
   * The declared entries.
   * @returns {string[]} the declared entries
   */
  entries() { return Array.from(this._entries.keys()); }

  /**
   * Keeps an answer. The entry's current slot becomes this one.
   * @param {string} name
   * @param {{query: ?Object, asOf: *}} request what was asked (the key of the slot)
   * @param {Object} answer {table | rows, names?, version, partial, cap, rowsSeen, thinned, rule, historical, stale, liveOnly}
   * @returns {Object} the slot's marks
   */
  ingest(name, request, answer) {
    if (this._dead) { return marksOf(null); }
    const spec = this._entries.get(name) || this.declare(name).entry(name);
    request = request || {};
    const key = slotKey(name, request.query, request.asOf), slot = new Slot(key, name, request);
    const table = answer ? tableOf(answer) : null;
    let m = marksOf(answer);
    const cap = Math.min(spec.cap || Infinity, this.limits.entryRows);
    if (table) {
      slot.bytes = table.bytes();
      slot.visible = Math.min(table.length, cap);
      if (slot.bytes > this.limits.entryBytes) { slot.table = null; slot.visible = 0; slot.mode = 'windowed'; m = withMarks(m, { partial: true, cap: 0, rowsSeen: m.rowsSeen === null ? table.length : m.rowsSeen, cut: null, why: null }); }
      else {
        slot.table = table;
        if (table.length > cap || m.partial) { slot.mode = 'windowed'; m = withMarks(m, { partial: true, cap: Math.min(cap, table.length), rowsSeen: m.rowsSeen === null ? table.length : m.rowsSeen, cut: table.length > cap ? null : m.cut, why: table.length > cap ? null : m.why }); }
      }
    }
    slot.marks = m;
    this._slots.set(key, slot);
    this._current.set(name, key);
    this._trim(name, key);
    this._budget(key);
    this._touch(slot);
    this._views.forEach((v) => { if (v.entry === name) { v._data('data'); } });
    return slot.marks;
  }

  /** @private older slots of one entry go (the current and the one before it stay) */
  _trim(name, keep) {
    const mine = Array.from(this._slots.values()).filter((s) => s.name === name && s.key !== keep).sort((a, b) => b.used - a.used);
    mine.slice(MAX_SLOTS_PER_ENTRY - 1).forEach((s) => this._slots.delete(s.key));
  }

  /** @private the page's byte budget: the least recently used slot nobody views is let go (its marks stay: partial, evicted) */
  _budget(keep) {
    const total = () => Array.from(this._slots.values()).reduce((n, s) => n + (s.table ? s.bytes : 0), 0);
    if (total() <= this.limits.pageBytes) { return; }
    const viewed = new Set(Array.from(this._views).map((v) => v.entry));
    const order = Array.from(this._slots.values()).filter((s) => s.table && s.key !== keep).sort((a, b) => a.used - b.used);
    for (const s of order) {
      if (total() <= this.limits.pageBytes) { break; }
      if (this._current.get(s.name) === s.key && viewed.has(s.name)) { continue; }
      s.table = null; s.evicted = true; s.mode = 'windowed'; s.marks = withMarks(s.marks, { partial: true });
    }
    const k = this._slots.get(keep);
    if (k && k.table && total() > this.limits.pageBytes) { k.table = null; k.evicted = true; k.mode = 'windowed'; k.visible = 0; k.marks = withMarks(k.marks, { partial: true, cap: 0 }); }
  }

  /** @private */
  _touch(s) { s.used = ++this._tick; }

  /**
   * The slot an entry now shows.
   * @param {string} name
   * @returns {?Object} the slot: {table, marks, mode, bytes, request}
   */
  slotOf(name) { const k = this._current.get(name); return k ? this._slots.get(k) || null : null; }

  /**
   * Whether the frame already holds the answer of this request (a cache hit, no read).
   * @param {string} name
   * @param {{query: ?Object, asOf: *}} request
   * @returns {boolean}
   */
  has(name, request) { const s = this._slots.get(slotKey(name, request && request.query, request && request.asOf)); return !!s && !!s.table; }

  /**
   * Makes the held answer of an earlier request the entry's current one again (stepping back to a date already read).
   * @param {string} name
   * @param {{query: ?Object, asOf: *}} request
   * @returns {boolean} whether it was held
   */
  restore(name, request) {
    const k = slotKey(name, request && request.query, request && request.asOf);
    if (!this.has(name, request)) { return false; }
    this._current.set(name, k);
    this._views.forEach((v) => { if (v.entry === name) { v._data('data'); } });
    return true;
  }

  /**
   * Sets one entry's marks (the coordinator marks an answer stale).
   * @param {string} name
   * @param {Object} change fields of the marks to change
   * @returns {void}
   */
  mark(name, change) {
    const s = this.slotOf(name);
    if (!s) { return; }
    s.marks = withMarks(s.marks, change);
    this._views.forEach((v) => { if (v.entry === name) { v._fire('marks'); } });
  }

  /**
   * A view over an entry for one panel.
   * @param {string} name
   * @param {{columns: ?string[], detail: ?string, id: ?string}} [o]
   * @returns {FrameView}
   */
  view(name, o) { const v = new FrameView(this, name, o); this._views.add(v); return v; }

  /** @private */
  _drop(v) { this._views.delete(v); }

  /**
   * The {epoch, seq} of each entry's answer, by entry: the snapshot a brush reads.
   * @returns {Object} the versions by entry
   */
  snapshot() {
    const out = {};
    this._current.forEach((k, name) => { const s = this._slots.get(k); if (s && s.marks.version) { out[name] = s.marks.version; } });
    return out;
  }

  /**
   * The bytes of column buffers held.
   * @returns {number} the bytes
   */
  bytes() { return Array.from(this._slots.values()).reduce((n, s) => n + (s.table ? s.bytes : 0), 0); }

  /**
   * Drops everything (sign-out, a change of identity): the frame holds only what this reader may see.
   * @returns {void}
   */
  dispose() { this._dead = true; this._slots.clear(); this._current.clear(); this._entries.clear(); this._views.forEach((v) => { v._dead = true; v._on = []; }); this._views.clear(); }
}

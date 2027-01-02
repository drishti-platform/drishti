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
/* Run compare, the engine: two runs (two lists of spans) laid side by side on one shared time axis, aligned row by row by a matching the host gives
   (pairs: [{a, b, change}]) or that matchById derives. Pure data, no DOM. Each run keeps its own SpansModel (its times rebased to its own first start, so
   a run that started on another day lines up with the other), the shared window (zoom and pan) is one SpansModel's, and the layout of a row is
   SpansModel.layout: nothing of a span's time, tone, figure or bar is computed twice. A change is a word (same, changed, moved, added, removed, or the host's
   own); it is drawn by its tone (a tone word, never a colour), a mark and the word. Figures of a pair carry their delta; a restricted figure makes its delta
   restricted. Unpaired spans are never dropped: they are appended as added or removed. */
import { isMasked } from '../../drishti-values/src/drishti_index.js';
import { SpansModel, spanTime } from '../../drishti-tree-spans/src/drishti_index.js';

/** The changes the compare knows. A host may use other words (they get the tone given in changeTones, else muted). */
export const CHANGES = Object.freeze(['same', 'changed', 'moved', 'added', 'removed']);

/** The default tone of each change (tone words of the spans: good, warn, bad, info, muted). */
export const CHANGE_TONES = Object.freeze({ same: 'muted', changed: 'warn', moved: 'info', added: 'good', removed: 'bad' });

/** The word of each change (a change is never told by its tone alone). */
export const CHANGE_WORDS = Object.freeze({ same: 'Same', changed: 'Changed', moved: 'Moved', added: 'Added', removed: 'Removed' });

/** The mark of each change, drawn beside its word. */
export const CHANGE_MARKS = Object.freeze({ same: '=', changed: '≠', moved: '↔', added: '+', removed: '−' });

/**
 * One pair of the matching.
 * @typedef {Object} ComparePair
 * @property {?string} a the id of the span in run A (none: the span is only in B)
 * @property {?string} b the id of the span in run B (none: only in A)
 * @property {string} [change] the host's word (default: derived by the model)
 */

/**
 * The options of the compare model.
 * @typedef {Object} CompareModelOptions
 * @property {Object[]} a the spans of run A
 * @property {Object[]} b the spans of run B
 * @property {ComparePair[]} [pairs] the rows in order; default: matchById(a, b)
 * @property {Object[]} [measures] the figures carried beside each span; each shows A, B and its change
 * @property {function(): number} [now] the clock open spans grow to (in the unit of the times, the same for both runs)
 * @property {Object<string, string>} [tones] status word to tone, as for Spans
 * @property {Object<string, string>} [changeTones] change word to tone, added to CHANGE_TONES
 * @property {number} [tolerance=0] a duration that differs by no more than this is not a change when the model derives the change
 * @property {boolean} [changesOnly=false] only the rows that changed
 */

/** @private the rows of a run with every time moved by -off (the run's own first start becomes 0) */
function rebase(rows, off) {
  const t = (v) => spanTime(v) - off;
  return (rows || []).map((r) => Object.assign({}, r, { start: t(r.start), end: r.end === null || r.end === undefined || r.end === '' ? null : t(r.end),
    markers: (r.markers || []).map((m) => Object.assign({}, m, { at: t(m.at) })) }));
}

/**
 * The matching of two runs by span id: a span with the same id in both is a pair; the order is run A's trace order, a span only in B follows the span its
 * parent is paired with. A span that is in both runs under another parent is still one pair (the model calls it moved).
 * @param {Object[]} a spans of run A
 * @param {Object[]} b spans of run B
 * @returns {ComparePair[]}
 */
export function matchById(a, b) {
  const A = new SpansModel({ rows: a, openDepth: -1, now: () => 0 }), B = new SpansModel({ rows: b, openDepth: -1, now: () => 0 }), seen = new Set(), pairs = [];
  const only = (s) => { if (seen.has(s.id)) { return; } seen.add(s.id); pairs.push({ a: null, b: s.id }); s.kids.forEach((k) => { if (!A.span(k.id)) { only(k); } }); };
  const both = (s) => {
    const o = B.span(s.id);
    if (o) { seen.add(o.id); }
    pairs.push({ a: s.id, b: o ? o.id : null });
    s.kids.forEach(both);
    if (o) { o.kids.forEach((k) => { if (!A.span(k.id)) { only(k); } }); }
  };
  A.roots.forEach(both);
  B.roots.forEach((r) => { if (!A.span(r.id)) { only(r); } });
  return pairs;
}

/**
 * The compare's state: aligned rows with their changes and deltas, the shared window, the filter, and the layout of a row.
 */
export class CompareModel {
  /** @param {CompareModelOptions} o */
  constructor(o) {
    this.o = Object.assign({}, o, { tolerance: Number(o.tolerance) > 0 ? Number(o.tolerance) : 0 });
    const now = typeof o.now === 'function' ? o.now : () => Date.now();
    const raw = (rows) => new SpansModel({ rows: rows, openDepth: -1, now: now });
    this.offA = raw(o.a).extent()[0]; this.offB = raw(o.b).extent()[0];
    const mk = (rows, off) => new SpansModel({ rows: rebase(rows, off), openDepth: -1, now: () => now() - off, tones: o.tones, measures: o.measures });
    this.A = mk(o.a, this.offA); this.B = mk(o.b, this.offB);
    this.measures = this.A.measures;
    this.tones = Object.assign({}, CHANGE_TONES, o.changeTones || {});
    this.changesOnly = !!o.changesOnly;
    this.listeners = new Set();
    this.unknown = 0;
    this.unpaired = { a: 0, b: 0 };
    this.rows = [];
    this.build(o.pairs || matchById(o.a, o.b));
    const len = Math.max(this.A.extent()[1], this.B.extent()[1]);
    this.axis = new SpansModel({ rows: [{ id: 'axis', start: 0, end: len > 0 ? len : 1 }] });   // the shared window (zoom, pan, timeAt) is this one model's
  }

  /** @private */
  depth(m, s) { let n = 0; for (let p = s.parent && m.span(s.parent); p; p = p.parent && m.span(p.parent)) { n++; } return n; }

  /** @private the change of a pair the host did not name: only in one run, in another place, or different in time, status or label */
  derive(a, b) {
    if (!a) { return 'added'; }
    if (!b) { return 'removed'; }
    if (a.parent !== b.parent) { return 'moved'; }
    const dur = Math.abs(this.B.duration(b) - this.A.duration(a)), start = Math.abs(b.start - a.start);
    if (dur > this.o.tolerance || start > this.o.tolerance || a.status !== b.status || (!isMasked(a.label) && !isMasked(b.label) && String(a.label) !== String(b.label))) { return 'changed'; }
    return 'same';
  }

  /** @private the figure of a span (a restricted value stays restricted), and the delta of two */
  delta(x, y) {
    if (isMasked(x)) { return x; }
    if (isMasked(y)) { return y; }
    return typeof x === 'number' && typeof y === 'number' ? y - x : null;
  }

  /** @private the rows from the pairs; spans no pair names are appended */
  build(pairs) {
    const usedA = new Set(), usedB = new Set(), rows = [];
    const add = (p) => {
      const a = p.a === null || p.a === undefined ? null : this.A.span(p.a), b = p.b === null || p.b === undefined ? null : this.B.span(p.b);
      if ((p.a !== null && p.a !== undefined && !a) || (p.b !== null && p.b !== undefined && !b)) { this.unknown++; }
      if (!a && !b) { return; }
      if (a) { usedA.add(a.id); }
      if (b) { usedB.add(b.id); }
      const change = typeof p.change === 'string' && p.change ? p.change : this.derive(a, b);
      const figures = this.measures.map((m) => {
        const x = a ? this.A.figure(a.id, m.field).value : null, y = b ? this.B.figure(b.id, m.field).value : null;
        return { field: m.field, label: m.label, a: x, b: y, delta: a && b ? this.delta(x, y) : null, additive: m.additive !== false };
      });
      rows.push({ key: 'r' + rows.length, a: a, b: b, change: change, tone: this.tones[change] || 'muted', mark: CHANGE_MARKS[change] || '•', word: CHANGE_WORDS[change] || change,
        depth: this.depth(b ? this.B : this.A, b || a), figures: figures,
        dur: a && b ? this.B.duration(b) - this.A.duration(a) : null, start: a && b ? b.start - a.start : null });
    };
    pairs.forEach(add);
    this.A.all().forEach((s) => { if (!usedA.has(s.id)) { this.unpaired.a++; add({ a: s.id, b: null }); } });
    this.B.all().forEach((s) => { if (!usedB.has(s.id)) { this.unpaired.b++; add({ a: null, b: s.id }); } });
    this.rows = rows;
  }

  /** Listens to every change (the filter, the window). @param {function(Object): void} fn @returns {function(): void} stops it */
  onChange(fn) { this.listeners.add(fn); return () => this.listeners.delete(fn); }

  /** @private */
  changed(what) { this.listeners.forEach((f) => f(what)); }

  /** One row by key, or null. @param {string} key @returns {?Object} */
  row(key) { return this.rows.find((r) => r.key === key) || null; }

  /** The rows shown: all, or only those that changed. @returns {Object[]} */
  visible() { return this.changesOnly ? this.rows.filter((r) => r.change !== 'same') : this.rows; }

  /** The rows that changed. @returns {Object[]} */
  changes() { return this.rows.filter((r) => r.change !== 'same'); }

  /** Counts of the rows by change word. @returns {Object<string, number>} */
  counts() { const c = {}; this.rows.forEach((r) => { c[r.change] = (c[r.change] || 0) + 1; }); return c; }

  /** Turns the "changes only" filter on or off. @param {boolean} [on] default: toggles @returns {boolean} the state now */
  setChangesOnly(on) { const next = on === undefined ? !this.changesOnly : !!on; if (next !== this.changesOnly) { this.changesOnly = next; this.changed({ changesOnly: next }); } return this.changesOnly; }

  /**
   * The next row that changed after (dir 1) or before (dir -1) a row of the shown ones (none given: from the start or the end). No wrap: null at the end.
   * @param {?string} key @param {number} dir 1 or -1 @returns {?Object}
   */
  step(key, dir) {
    const list = this.visible(), at = key === null || key === undefined ? (dir > 0 ? -1 : list.length) : list.findIndex((r) => r.key === key);
    for (let i = at + dir; i >= 0 && i < list.length; i += dir) { if (list[i].change !== 'same') { return list[i]; } }
    return null;
  }

  /** The window shared by both runs, as offsets from each run's first start. @returns {[number, number]} */
  window() { return this.axis.window(); }

  /** Zooms both runs about a time. @param {number} factor @param {number} [about] @returns {[number, number]} */
  zoom(factor, about) { const w = this.axis.zoom(factor, about); this.changed({ window: true }); return w; }

  /** Moves both runs by a time. @param {number} dt @returns {[number, number]} */
  pan(dt) { const w = this.axis.pan(dt); this.changed({ window: true }); return w; }

  /** Shows all of the time again (or a window). @param {number} [t0] @param {number} [t1] @returns {[number, number]} */
  setWindow(t0, t1) { const w = this.axis.setWindow(t0, t1); this.changed({ window: true }); return w; }

  /** The time under a pixel. @param {number} x @param {number} width @returns {number} */
  timeAt(x, width) { return this.axis.timeAt(x, width); }

  /**
   * The bars of a row on a side, as SpansModel lays them out (pixels, clipped to the shared window); null for a side the row does not have.
   * @param {Object} row @param {('a'|'b')} side @param {number} width @param {number} y the row's index in the list drawn
   * @returns {?Object}
   */
  bar(row, side, width, y) {
    const m = side === 'a' ? this.A : this.B, s = row[side];
    if (!s) { return null; }
    m.win = this.axis.window();
    return m.layout([{ span: s, depth: 0 }], width, y).bars[0];
  }

  /**
   * Every pair as a table, the text alternative of the drawing: both labels, the change, start and duration in each run (offsets from its first start), the
   * delta, both statuses and per figure A, B and the delta. Restricted values stay restricted (the caller writes them).
   * @returns {{head: string[], rows: Array<Array<*>>}}
   */
  table() {
    const head = ['Span in A', 'Span in B', 'Change', 'Start A', 'Start B', 'Duration A', 'Duration B', 'Duration change', 'Status A', 'Status B'];
    this.measures.forEach((m) => { head.push(m.label + ' A', m.label + ' B', m.label + ' change'); });
    const rows = this.rows.map((r) => [r.a ? r.a.label : null, r.b ? r.b.label : null, r.word, r.a ? r.a.start : null, r.b ? r.b.start : null, r.a ? this.A.duration(r.a) : null,
      r.b ? this.B.duration(r.b) : null, r.dur, r.a ? r.a.status : '', r.b ? r.b.status : ''].concat(...r.figures.map((f) => [f.a, f.b, f.delta])));
    return { head: head, rows: rows };
  }
}

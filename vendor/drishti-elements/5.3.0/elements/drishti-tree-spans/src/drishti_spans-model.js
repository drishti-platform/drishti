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
/* Spans: the one time-axis component's engine. A span is a row {id, parent, label, kind, start, end, status} on a shared axis. The same
   rows are drawn three ways by configuration, never by a second implementation: mode "tree" (a trace: parents above children, the
   parent's bar usually covering its children's), mode "gantt" (the tree, plus dependencies: after: [ids], each drawn as a link from the
   end of the span it waits for), mode "timeline" (the parents ignored: a flat list in start order). A span with no end is open: it grows
   to the clock's now until it ends. Rows carry markers ({at, label, tone}) and figures ({field: value}); a figure is additive (a parent
   without its own shows the sum of its children) or not (never summed, marked ◆). A time is a number (the host's unit, milliseconds
   unless options.unit says otherwise) or a date text. Everything here is pure: no DOM, no timers; the view asks for the layout. */
import { isMasked } from '../../drishti-values/src/drishti_index.js';

/** The modes of one spans component. */
export const SPAN_MODES = Object.freeze(['tree', 'gantt', 'timeline']);

/** The tones a span's status may be drawn in (a status word maps to one through options.tones). */
export const SPAN_TONES = Object.freeze(['good', 'warn', 'bad', 'info', 'muted']);

const DEFAULT_TONES = Object.freeze({ ok: 'good', done: 'good', success: 'good', warn: 'warn', warning: 'warn', error: 'bad', failed: 'bad', fail: 'bad', running: 'info', open: 'info' });

/**
 * One span.
 * @typedef {Object} Span
 * @property {string} id a unique name for the span
 * @property {?string} [parent] the id of the span it is under (mode tree and gantt)
 * @property {(string|import('../../drishti-values/src/drishti_index.js').RestrictedValue)} label its words (a restricted value draws the restricted chip)
 * @property {string} [kind] what it is (a call, a load, a task); the kind is the host's word
 * @property {(number|string)} start a number in the host's unit or a date text
 * @property {?(number|string)} [end] when it ended; none: the span is open and grows to now
 * @property {string} [status] a word the host maps to a tone (options.tones)
 * @property {string[]} [after] the ids this span waits for (a dependency; drawn in mode gantt)
 * @property {Array<{at: (number|string), label: string, tone: string}>} [markers] points in time on the span (a log line, an error)
 * @property {Object<string, (string|number|boolean|null|import('../../drishti-values/src/drishti_index.js').RestrictedValue)>} [values] its figures by field name (a restricted value allowed)
 */

/**
 * A figure of a span.
 * @typedef {Object} SpanMeasure
 * @property {string} field the key in span.values
 * @property {string} [label] the column heading
 * @property {boolean} [additive=true] false: never summed, marked with a lozenge, empty on a parent that has none of its own
 * @property {function(*): string} [format] a figure as text
 */

/**
 * The options of the spans model.
 * @typedef {Object} SpansModelOptions
 * @property {Span[]} rows the spans
 * @property {('tree'|'gantt'|'timeline')} [mode='tree'] how the spans are arranged
 * @property {SpanMeasure[]} [measures] the figures shown beside each span
 * @property {function(): number} [now] the clock open spans grow to (default: Date.now; a number in the host's unit)
 * @property {Object<string, string>} [tones] status word to tone, added to the defaults
 * @property {number} [openDepth=1] spans open down to this depth at the start (-1: all)
 */

/**
 * A time as a number: a number stays, a date text is read (milliseconds since the epoch), anything else is NaN.
 * @param {*} v
 * @returns {number}
 */
export function spanTime(v) {
  if (typeof v === 'number') { return v; }
  if (typeof v === 'string' && v.trim() !== '') { return /^-?\d+(\.\d+)?$/.test(v.trim()) ? Number(v) : Date.parse(v); }
  return NaN;
}

/**
 * The steps of a shared axis: round ticks (1, 2 or 5 times a power of ten) inside a window.
 * @param {number} t0 window start
 * @param {number} t1 window end
 * @param {number} [count=6] about how many ticks
 * @returns {number[]}
 */
export function axisTicks(t0, t1, count) {
  const span = t1 - t0, want = count > 1 ? count : 6;
  if (!(span > 0) || !isFinite(span)) { return [t0]; }
  const raw = span / want, p = Math.pow(10, Math.floor(Math.log10(raw))), f = raw / p;
  const step = (f < 1.5 ? 1 : f < 3.5 ? 2 : f < 7.5 ? 5 : 10) * p;
  const out = [];
  for (let t = Math.ceil(t0 / step) * step; t <= t1 + step * 1e-9; t += step) { out.push(Math.round(t / step) * step); }
  return out;
}

/**
 * The spans' state: rows, open state, window (zoom and pan), the cut line, and the layout of a window as pure data.
 */
export class SpansModel {
  /** @param {SpansModelOptions} o */
  constructor(o) {
    this.o = Object.assign({ mode: 'tree', openDepth: 1, rows: [], measures: [] }, o);
    this.mode = SPAN_MODES.indexOf(this.o.mode) >= 0 ? this.o.mode : 'tree';
    this.now = typeof this.o.now === 'function' ? this.o.now : () => Date.now();
    this.tones = Object.assign({}, DEFAULT_TONES, this.o.tones || {});
    this.measures = (this.o.measures || []).map((m) => Object.assign({ additive: true }, m, { label: m.label || m.field }));
    this.spans = new Map();
    this.openSet = new Set();
    this.closedSet = new Set();
    this.win = null;               // the window the user set (zoom, pan); null: all of it
    this.cut = null;               // the cut line's time
    this.listeners = new Set();
    this.version = 0;
    this.load(this.o.rows);
    this.expandTo(this.o.openDepth);
  }

  /** @private */
  load(rows) {
    this.spans.clear();
    (rows || []).forEach((r) => this.put(r));
    this.link();
  }

  /** @private the span as kept: times read, markers sorted, an unknown parent a root */
  put(r) {
    if (!r || r.id === undefined || r.id === null) { throw new Error('a span needs an id'); }
    const id = String(r.id), start = spanTime(r.start), open = r.end === null || r.end === undefined || r.end === '';
    const end = open ? NaN : spanTime(r.end);
    const s = { id: id, parent: r.parent === undefined || r.parent === null || r.parent === '' ? null : String(r.parent), label: r.label === undefined || r.label === null ? id : r.label,
      kind: r.kind || '', start: start, end: end, open: open, status: r.status || '', tone: this.tones[String(r.status || '').toLowerCase()] || null, after: (r.after || []).map(String),
      markers: (r.markers || []).map((m) => ({ at: spanTime(m.at), label: String(m.label || ''), tone: m.tone || '' })).filter((m) => isFinite(m.at)).sort((a, b) => a.at - b.at),
      values: r.values || {}, kids: [] };
    this.spans.set(id, s);
    return s;
  }

  /** @private children lists, roots, and a parent that is its own descendant cut */
  link() {
    this.roots = [];
    this.spans.forEach((s) => { s.kids = []; });
    this.spans.forEach((s) => {
      const p = this.mode !== 'timeline' && s.parent && this.spans.get(s.parent);
      if (p && !this.under(p, s.id)) { p.kids.push(s); } else { this.roots.push(s); }
    });
    const by = (a, b) => (a.start - b.start) || (this.endOf(b) - this.endOf(a)) || (a.id < b.id ? -1 : 1);   // earlier first, then the longer, then by id
    this.roots.sort(by);
    this.spans.forEach((s) => s.kids.sort(by));
    this.version++;
  }

  /** @private whether id is s or above it (so a loop of parents is cut) */
  under(s, id) { for (let x = s, n = 0; x && n < 1e5; x = x.parent && this.spans.get(x.parent), n++) { if (x.id === id) { return true; } } return false; }

  /** Every span, in start order (the longer first on a tie). @returns {Object[]} */
  all() { return Array.from(this.spans.values()).sort((a, b) => (a.start - b.start) || (this.endOf(b) - this.endOf(a)) || (a.id < b.id ? -1 : 1)); }

  /** One span by id, or null. @param {string} id @returns {?Object} */
  span(id) { return this.spans.get(String(id)) || null; }

  /** The end of a span: its own, or now while it is open. @param {Object} s @returns {number} */
  endOf(s) { return s.open ? Math.max(s.start, this.now()) : s.end; }

  /** The span's duration in the host's unit. @param {Object} s @returns {number} */
  duration(s) { return this.endOf(s) - s.start; }

  /** Whether any span is open (the view then asks again as time passes). @returns {boolean} */
  hasOpen() { let o = false; this.spans.forEach((s) => { if (s.open) { o = true; } }); return o; }

  /** Listens to every change (a transaction, open, window, cut, mode). @param {function(Object): void} fn @returns {function(): void} stops it */
  onChange(fn) { this.listeners.add(fn); return () => this.listeners.delete(fn); }

  /** @private */
  changed(what) { this.version++; this.listeners.forEach((f) => f(what)); }

  /**
   * Adds, updates and removes spans in one go (a live trace). An update merges the given fields; removing a span removes its children.
   * @param {{add: Span[], update: Span[], remove: string[]}} t
   * @returns {{added: number, updated: number, removed: number}}
   */
  applyTransaction(t) {
    t = t || {};
    let added = 0, updated = 0, removed = 0;
    (t.add || []).forEach((r) => { this.put(r); added++; });
    (t.update || []).forEach((r) => {
      const old = this.spans.get(String(r.id));
      if (!old) { this.put(r); added++; return; }
      const merged = Object.assign({}, { id: old.id, parent: old.parent, label: old.label, kind: old.kind, start: old.start, end: old.open ? null : old.end, status: old.status,
        after: old.after, markers: old.markers, values: old.values }, r);
      this.put(merged); updated++;
    });
    const gone = new Set((t.remove || []).map(String));
    this.link();
    const drop = (s) => { s.kids.forEach(drop); if (this.spans.delete(s.id)) { removed++; } };
    gone.forEach((id) => { const s = this.spans.get(id); if (s) { drop(s); } });
    if (removed) { this.link(); }
    this.changed({ added: added, updated: updated, removed: removed });
    return { added: added, updated: updated, removed: removed };
  }

  /** Changes the mode: the same rows drawn another way. @param {('tree'|'gantt'|'timeline')} mode @returns {string} the mode now */
  setMode(mode) {
    if (SPAN_MODES.indexOf(mode) >= 0 && mode !== this.mode) { this.mode = mode; this.link(); this.changed({ mode: mode }); }
    return this.mode;
  }

  /** Whether a span is open to show its children. @param {string} id @returns {boolean} */
  isOpen(id) { return this.openSet.has(id) && !this.closedSet.has(id); }

  /** Opens or closes a span. @param {string} id @param {boolean} [open] default: toggles @returns {boolean} the new state */
  toggle(id, open) {
    const s = this.spans.get(id);
    if (!s || !s.kids.length) { return false; }
    const next = open === undefined ? !this.isOpen(id) : !!open;
    if (next) { this.openSet.add(id); this.closedSet.delete(id); } else { this.closedSet.add(id); this.openSet.delete(id); }
    this.changed({ open: id });
    return next;
  }

  /** Opens every span down to a depth. @param {number} depth 0: none, -1 or Infinity: all @returns {void} */
  expandTo(depth) {
    const lim = depth < 0 || depth === Infinity ? Infinity : depth;
    this.openSet.clear(); this.closedSet.clear();
    const walk = (s, d) => { if (d < lim && s.kids.length) { this.openSet.add(s.id); s.kids.forEach((k) => walk(k, d + 1)); } };
    this.roots.forEach((r) => walk(r, 0));
    this.changed({ open: '*' });
  }

  /** Opens the ancestors of a span so it shows. @param {string} id @returns {void} */
  reveal(id) { for (let s = this.spans.get(id), p = s && s.parent && this.spans.get(s.parent); p; p = p.parent && this.spans.get(p.parent)) { this.openSet.add(p.id); this.closedSet.delete(p.id); } }

  /** The rows shown, top to bottom: each with its depth and whether it has children and is open. @returns {Array<{span: Object, depth: number, kids: number, open: boolean}>} */
  visible() {
    const out = [];
    const walk = (s, d) => { const open = s.kids.length > 0 && this.isOpen(s.id); out.push({ span: s, depth: d, kids: s.kids.length, open: open }); if (open) { s.kids.forEach((k) => walk(k, d + 1)); } };
    this.roots.forEach((r) => walk(r, 0));
    return out;
  }

  /** The time all spans cover (open ones to now). @returns {[number, number]} */
  extent() {
    let a = Infinity, b = -Infinity;
    this.spans.forEach((s) => { if (isFinite(s.start)) { a = Math.min(a, s.start); b = Math.max(b, isFinite(this.endOf(s)) ? this.endOf(s) : s.start); s.markers.forEach((m) => { a = Math.min(a, m.at); b = Math.max(b, m.at); }); } });
    return a === Infinity ? [0, 1] : [a, b > a ? b : a + 1];
  }

  /** The window shown: the one set by zoom and pan, else all of it. @returns {[number, number]} */
  window() { return this.win ? this.win.slice() : this.extent(); }

  /**
   * Zooms the window about a time. @param {number} factor above 1 zooms in, below 1 out @param {number} [about] a time (default: the middle)
   * @returns {[number, number]} the window
   */
  zoom(factor, about) {
    const [a, b] = this.window(), [e0, e1] = this.extent();
    const at = about === undefined || !isFinite(about) ? (a + b) / 2 : Math.min(b, Math.max(a, about));
    const len = Math.min((b - a) / Math.max(factor, 1e-9), (e1 - e0) * 1.1), min = Math.max((e1 - e0) / 1e6, 1e-6);
    const w = Math.max(len, min), f = b > a ? (at - a) / (b - a) : 0.5;
    this.win = [at - w * f, at + w * (1 - f)];
    if (w >= (e1 - e0)) { this.win = null; }
    this.changed({ window: true });
    return this.window();
  }

  /** Moves the window by a time (positive: later), kept within the spans' extent. @param {number} dt @returns {[number, number]} */
  pan(dt) {
    const [a, b] = this.window(), [e0, e1] = this.extent(), len = b - a;
    if (!this.win) { return [a, b]; }
    let n = a + dt;
    n = Math.max(e0 - len * 0.1, Math.min(e1 + len * 0.1 - len, n));
    this.win = [n, n + len];
    this.changed({ window: true });
    return this.window();
  }

  /** Shows a given window (or all: no arguments). @param {number} [t0] @param {number} [t1] @returns {[number, number]} */
  setWindow(t0, t1) { this.win = isFinite(t0) && isFinite(t1) && t1 > t0 ? [t0, t1] : null; this.changed({ window: true }); return this.window(); }

  /** Puts the cut line at a time (null: removes it). @param {?number} t @returns {?number} */
  setCut(t) { this.cut = t === null || t === undefined || !isFinite(t) ? null : t; this.changed({ cut: this.cut }); return this.cut; }

  /** The spans running at the cut line (start at or before it, end after it). @returns {Object[]} */
  atCut() { return this.cut === null ? [] : this.all().filter((s) => s.start <= this.cut && this.endOf(s) >= this.cut); }

  /**
   * A figure of a span: its own, or (additive, none of its own) the sum of its children's; a non-additive one is never summed. A restricted
   * value makes a sum restricted.
   * @param {string} id @param {string} field
   * @returns {{value: *, own: boolean, additive: boolean}}
   */
  figure(id, field) {
    const m = this.measures.find((x) => x.field === field) || { additive: true }, s = this.spans.get(id);
    if (!s) { return { value: null, own: false, additive: m.additive !== false }; }
    const v = s.values[field];
    if (v !== undefined && v !== null) { return { value: v, own: true, additive: m.additive !== false }; }
    if (m.additive === false || !s.kids.length) { return { value: null, own: false, additive: m.additive !== false }; }
    let sum = 0, any = false, masked = null;
    s.kids.forEach((k) => { const f = this.figure(k.id, field).value; if (isMasked(f)) { masked = f; } else if (typeof f === 'number') { sum += f; any = true; } });
    return { value: masked || (any ? sum : null), own: false, additive: true };
  }

  /**
   * The layout of the visible rows in a window, as pure data: a bar per row (x and width in pixels, clipped to the window), markers, and
   * in mode gantt the links from the end of what a span waits for to its start.
   * @param {Array<{span: Object, depth: number}>} rows from visible(), or a slice of it
   * @param {number} width pixels the axis is wide
   * @param {number} [first=0] the index of rows[0] in the whole list (its y)
   * @returns {{t0: number, t1: number, bars: Object[], links: Object[], cutX: ?number}}
   */
  layout(rows, width, first) {
    const [t0, t1] = this.window(), k = width / (t1 - t0 || 1), at = (t) => (t - t0) * k, y0 = first || 0;
    const index = new Map();
    rows.forEach((r, i) => index.set(r.span.id, y0 + i));
    const bars = rows.map((r, i) => {
      const s = r.span, e = this.endOf(s), x1 = at(s.start), x2 = at(e);
      const hidden = !isFinite(x1) || !isFinite(x2) || x2 < 0 || x1 > width;
      const x = Math.max(0, x1), w = Math.max(hidden ? 0 : 3, Math.min(width, x2) - x);
      return { id: s.id, row: y0 + i, x: x, w: w, hidden: hidden, clipLeft: x1 < 0, clipRight: x2 > width, open: s.open, tone: s.tone, kind: s.kind,
        markers: s.markers.filter((m) => m.at >= t0 && m.at <= t1).map((m) => ({ x: at(m.at), label: m.label, tone: m.tone, at: m.at })) };
    });
    const links = [];
    if (this.mode === 'gantt') {
      rows.forEach((r, i) => r.span.after.forEach((from) => {
        const f = this.spans.get(from);
        if (f && index.has(from)) { links.push({ from: from, to: r.span.id, x1: at(this.endOf(f)), y1: index.get(from), x2: at(r.span.start), y2: y0 + i }); }
      }));
    }
    return { t0: t0, t1: t1, bars: bars, links: links, cutX: this.cut === null ? null : at(this.cut) };
  }

  /** The time under a pixel of the axis. @param {number} x @param {number} width @returns {number} */
  timeAt(x, width) { const [t0, t1] = this.window(); return t0 + (x / (width || 1)) * (t1 - t0); }

  /**
   * Every span as a table, the text alternative of the drawing: path, kind, start and end as offsets from the first start, duration, status,
   * one column per figure. A restricted value stays restricted (the caller writes it).
   * @returns {{head: string[], rows: Array<Array<*>>}}
   */
  table() {
    const origin = this.extent()[0];
    const path = (s) => { const p = []; for (let x = s; x; x = x.parent && this.spans.get(x.parent)) { p.unshift(x.label); } return p; };
    const rows = [];
    const walk = (s) => { rows.push([path(s), s.kind, s.start - origin, s.open ? null : s.end - origin, this.duration(s), s.status, s.after.join(' '),
      s.markers.length].concat(this.measures.map((m) => this.figure(s.id, m.field).value))); s.kids.forEach(walk); };
    this.roots.forEach(walk);
    return { head: ['Span', 'Kind', 'Start', 'End', 'Duration', 'Status', 'After', 'Markers'].concat(this.measures.map((m) => m.label + (m.additive === false ? ' ◆' : ''))), rows: rows };
  }
}

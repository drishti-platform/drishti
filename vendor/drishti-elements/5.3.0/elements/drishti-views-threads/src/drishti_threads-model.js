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
/* The threads model: messages grouped by thread, in order by time then arrival, the open and closed threads, the provisional (streaming)
   message's life, the host's counts and the windowing of a very long list. Pure: no document. A count is the host's when it gave one; else
   the messages held, said to be "loaded" (the model never presents a part as the whole). */
import { isMasked } from '../../drishti-values/src/drishti_index.js';
import { asText as text } from '../../drishti-kernel/src/drishti_index.js';

/** The estimated height of a message and of a thread's heading, in pixels (a measured height replaces the estimate). */
export const THREAD_ROW = Object.freeze({ message: 96, head: 40 });

/**
 * The time of a message as a number: a number is itself, a Date its time, a string its parsed date; anything else is NaN (sorted last).
 * @param {*} at
 * @returns {number}
 */
export function timeOf(at) {
  if (typeof at === 'number') { return at; }
  if (at instanceof Date) { return at.getTime(); }
  if (typeof at === 'string' && at) { return Date.parse(at); }
  return NaN;
}

/**
 * One message of a thread, as the component holds it.
 * @typedef {Object} ThreadMessage
 * @property {string} id a unique name for the message
 * @property {string} [thread] the thread it belongs to (absent: the one unnamed thread)
 * @property {(string|import('../../drishti-values/src/drishti_index.js').RestrictedValue)} author text, or a restricted value
 * @property {string} [role] the author's role, in the host's words
 * @property {(number|string|Date)} at when it was written
 * @property {(string|import('../../drishti-values/src/drishti_index.js').RestrictedValue)} body text (untrusted), or a restricted value
 * @property {string} [state] a host word, a key of `states`
 * @property {string[]} [labels] short words shown on the message
 * @property {string} [link] where the message leads
 */


function norm(m, seq) {
  const t = timeOf(m.at);
  return { id: text(m.id), thread: isMasked(m.thread) ? '' : text(m.thread), author: m.author, role: m.role === undefined || m.role === null ? '' : text(m.role), at: m.at, t: t,
    body: m.body, state: m.state === undefined || m.state === null ? '' : text(m.state), labels: Array.isArray(m.labels) ? m.labels.slice() : [], link: m.link === undefined || m.link === null ? null : m.link,
    provisional: m.provisional === true, seq: seq, raw: m };
}

const byTime = (a, b) => { const x = Number.isNaN(a.t), y = Number.isNaN(b.t); if (x !== y) { return x ? 1 : -1; } return (x ? 0 : a.t - b.t) || a.seq - b.seq; };

/** The threads' data: messages, threads, open state, counts, windows. */
export class ThreadsModel {
  /**
   * @param {{messages: ThreadMessage[], open?: ('all'|'last'|string[]), counts?: (Object<string, number>|function(string): ?number), threadTitle?: function(string): string}} o
   */
  constructor(o) {
    o = o || {};
    this.byId = new Map(); this.seq = 0; this.listeners = new Set();
    this.mode = Array.isArray(o.open) || o.open === 'last' ? o.open : 'all';
    this.explicit = new Map(); this.counts = o.counts || null; this.titleOf = typeof o.threadTitle === 'function' ? o.threadTitle : null;
    this.heights = new Map(); this.cache = null;
    (Array.isArray(o.messages) ? o.messages : []).forEach((m) => { if (m && m.id !== undefined) { this.byId.set(text(m.id), norm(m, this.seq++)); } });
  }

  /** @param {function(): void} fn called after every change @returns {function(): void} */
  onChange(fn) { this.listeners.add(fn); return () => this.listeners.delete(fn); }

  /** @private */
  changed() { this.cache = null; this.listeners.forEach((f) => f()); }

  /** @returns {number} the messages held */
  get size() { return this.byId.size; }

  /** @param {string} id @returns {?Object} the message held (a copy of its fields) */
  get(id) { return this.byId.get(text(id)) || null; }

  /**
   * Adds, replaces and removes messages (a row of an update that is not held is added).
   * @param {{add?: ThreadMessage[], update?: ThreadMessage[], remove?: string[]}} t
   * @returns {void}
   */
  applyTransaction(t) {
    t = t || {};
    (t.add || []).concat(t.update || []).forEach((m) => {
      if (!m || m.id === undefined) { return; }
      const id = text(m.id), was = this.byId.get(id);
      this.byId.set(id, norm(Object.assign({}, was ? was.raw : {}, m), was ? was.seq : this.seq++));
    });
    (t.remove || []).forEach((id) => { this.byId.delete(text(id)); this.heights.delete(text(id)); });
    this.changed();
  }

  /** @param {string} id @param {boolean} open @returns {void} */
  setOpen(id, open) { this.explicit.set(text(id), open !== false); this.changed(); }

  /** @param {string} id @returns {boolean} whether the thread is open */
  isOpen(id) {
    if (this.explicit.has(id)) { return this.explicit.get(id); }
    if (Array.isArray(this.mode)) { return this.mode.map(text).indexOf(id) >= 0; }
    if (this.mode === 'last') { const g = this.groups(); return g.length > 0 && g[g.length - 1].id === id; }
    return true;
  }

  /**
   * The threads in order of their first message, each with its messages in order of time then arrival, the count to show and whether it is
   * the host's.
   * @returns {Array<{id: string, title: string, messages: Object[], count: number, loaded: boolean, open: boolean}>}
   */
  groups() {
    if (this.cache) { return this.cache.groups; }
    const by = new Map();
    this.byId.forEach((m) => { if (!by.has(m.thread)) { by.set(m.thread, []); } by.get(m.thread).push(m); });
    const groups = Array.from(by.entries()).map(([id, list]) => { list.sort(byTime); return { id: id, list: list }; });
    groups.sort((a, b) => byTime(a.list[0], b.list[0]));
    const out = groups.map((g) => {
      const given = this.counts ? (typeof this.counts === 'function' ? this.counts(g.id) : this.counts[g.id]) : undefined, host = typeof given === 'number' && given >= 0;
      return { id: g.id, title: this.titleOf ? text(this.titleOf(g.id)) : g.id, messages: g.list, count: host ? given : g.list.length, loaded: !host, open: false };
    });
    this.cache = { groups: out, flat: null };
    out.forEach((g) => { g.open = this.isOpen(g.id); });
    return out;
  }

  /**
   * The rows to draw top to bottom: a heading per thread and, for an open thread, its messages.
   * @returns {Array<{type: ('head'|'message'), key: string, group: Object, message?: Object, index?: number}>}
   */
  items() {
    this.groups();
    if (!this.cache.flat) {
      const flat = [];
      this.cache.groups.forEach((g) => {
        g.open = this.isOpen(g.id);
        flat.push({ type: 'head', key: 'h:' + g.id, group: g });
        if (g.open) { g.messages.forEach((m, i) => flat.push({ type: 'message', key: m.id, group: g, message: m, index: i })); }
      });
      this.cache.flat = flat; this.cache.offsets = null; this.cache.idx = null;
    }
    return this.cache.flat;
  }

  /** @private row key to index in items(), made once per list */
  index() {
    const flat = this.items();
    if (!this.cache.idx) { const m = new Map(); for (let i = 0; i < flat.length; i++) { m.set(flat[i].key, i); } this.cache.idx = m; }
    return this.cache.idx;
  }

  /** @param {string} key a message id or "h:<thread>" @param {number} px the height measured @returns {boolean} whether it changed */
  setHeight(key, px) {
    if (!(px > 0) || this.heights.get(key) === px) { return false; }
    this.heights.set(key, px);
    if (this.cache) { this.cache.offsets = null; }
    return true;
  }

  /** @private the top of every row (and the total at the end); measured heights are looked up only for the rows measured */
  offsets() {
    const flat = this.items();
    if (!this.cache.offsets) {
      const n = flat.length, o = new Float64Array(n + 1), est = new Float64Array(n), idx = this.index();
      for (let i = 0; i < n; i++) { est[i] = THREAD_ROW[flat[i].type]; }
      this.heights.forEach((px, key) => { const i = idx.get(key); if (i !== undefined) { est[i] = px; } });
      for (let i = 0; i < n; i++) { o[i + 1] = o[i] + est[i]; }
      this.cache.offsets = o;
    }
    return this.cache.offsets;
  }

  /**
   * The rows in view: the index range to draw (a little beyond the edges) and the space above and below it.
   * @param {number} top the scroll position @param {number} height the view's height @param {number} [overscan=3] rows beyond each edge
   * @returns {{start: number, end: number, before: number, after: number, total: number}}
   */
  window(top, height, overscan) {
    const o = this.offsets(), n = o.length - 1, extra = overscan === undefined ? 3 : overscan;
    let lo = 0, hi = n;
    while (lo < hi) { const mid = (lo + hi) >> 1; if (o[mid + 1] <= top) { lo = mid + 1; } else { hi = mid; } }
    let end = lo;
    while (end < n && o[end] < top + height) { end++; }
    const start = Math.max(0, lo - extra), stop = Math.min(n, end + extra);
    return { start: start, end: stop, before: o[start], after: o[n] - o[stop], total: o[n] };
  }

  /** @param {string} key @returns {number} the top of a row (-1 when it is not drawn: a closed thread) */
  topOf(key) { const i = this.index().get(key); return i === undefined ? -1 : this.offsets()[i]; }

  /** @param {string} key @returns {number} the row's index in items(), or -1 */
  indexOf(key) { const i = this.index().get(key); return i === undefined ? -1 : i; }

  /**
   * A provisional message (streaming): it holds no words yet.
   * @param {string} id @param {{author: *, role?: string, thread?: string, at?: *}} meta
   * @returns {void}
   */
  begin(id, meta) {
    const m = norm({ id: id, thread: meta.thread, author: meta.author, role: meta.role, at: meta.at === undefined ? Date.now() : meta.at, body: '', provisional: true }, this.seq++);
    this.byId.set(m.id, m);
    this.changed();
  }

  /** @param {string} id @param {string} words added to the end of the provisional message @returns {boolean} whether it is one */
  append(id, words) { const m = this.byId.get(text(id)); if (!m || !m.provisional) { return false; } m.body = text(m.body) + text(words); return true; }

  /** @param {string} id @param {{ref?: string, body?: string}} [o] the message becomes a normal one (under a new id, with another body, when given) @returns {boolean} */
  commit(id, o) {
    const m = this.byId.get(text(id));
    if (!m || !m.provisional) { return false; }
    o = o || {};
    m.provisional = false;
    if (o.body !== undefined) { m.body = o.body; }
    if (o.ref !== undefined && text(o.ref) !== m.id) { this.byId.delete(m.id); m.id = text(o.ref); this.byId.set(m.id, m); }
    m.raw = Object.assign({}, m.raw, { id: m.id, body: m.body, provisional: false });
    this.changed();
    return true;
  }

  /** @param {string} id @returns {boolean} whether a provisional message was removed (nothing of it stays) */
  abort(id) {
    const m = this.byId.get(text(id));
    if (!m || !m.provisional) { return false; }
    this.byId.delete(m.id); this.heights.delete(m.id);
    this.changed();
    return true;
  }

  /**
   * The messages as table rows: Thread, Time, Author, Role, State, Message.
   * @returns {string[][]}
   */
  table() {
    const out = [];
    this.groups().forEach((g) => g.messages.forEach((m) => out.push([g.title, text(m.at), isMasked(m.author) ? null : text(m.author), m.role, m.state, isMasked(m.body) ? null : text(m.body)])));
    return out;
  }
}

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
/* The sequence diagram's engine: participants (lifelines), events (arrows between two lifelines, or one on itself), statuses drawn by
   line style and end glyph (never colour alone), activation bars the host marks with kinds, a group folding into one lifeline, and an
   axis that is ordinal (equal steps in time order) or time (proportional, never overlapping). Pure: no DOM, no timers. The view asks for
   the layout of a window only, so 500 participants by 20,000 events make a screenful of nodes. Time and ticks are spans' (spanTime and
   axisTicks): this file has no second parser. Every word of a kind or a status is the host's data. */
import { spanTime, axisTicks, SPAN_TONES } from '../../drishti-tree-spans/src/drishti_index.js';
import { isMasked, maskLabel } from '../../drishti-values/src/drishti_index.js';
import { LINE_STYLES, LINE_ENDS } from '../../drishti-kernel/src/drishti_index.js';

const LINES = LINE_STYLES;
const ENDS = LINE_ENDS;
const GLYPHS = Object.freeze(['arrow', 'open', 'dot', 'square', 'none']);
const SCALE_MIN = 0.4, SCALE_MAX = 8;

/**
 * One lifeline as laid out.
 * @typedef {Object} SequenceLifeline
 * @property {string} id the participant's id, or "group:<name>" for a folded group
 * @property {number} x its centre in pixels
 * @property {string} label the words at the head of the line
 * @property {boolean} folded a group drawn as one lifeline
 * @property {?string} group the group the participant is in
 * @property {number} badge events inside a folded group (between its own members)
 */
/**
 * One event row as laid out.
 * @typedef {Object} SequenceRow
 * @property {string} id the event's id
 * @property {number} y top of its row in pixels
 * @property {number} fromX where the arrow starts, in pixels
 * @property {number} toX where the arrow ends, in pixels
 * @property {boolean} self an arrow on its own lifeline
 * @property {string} line 'solid', 'dashed' or 'dotted'
 * @property {string} end 'arrow', 'cross' or 'none'
 * @property {string} glyph the arrow head of the kind ('arrow', 'open', 'dot', 'square', 'none')
 * @property {?string} tone the colour word of the arrow, or null
 * @property {*} label a text or a restricted value
 * @property {boolean} critical one of the events listed as critical
 * @property {boolean} selected the picked event
 * @property {boolean} broken the time axis was pushed down here to keep two events apart
 */

/** The pure state of a sequence diagram. */
export class SequenceModel {
  /** @param {import('./drishti_sequence.js').SequenceOptions} o */
  constructor(o) {
    this.o = Object.assign({ axis: 'ordinal', groups: 'open', events: [], participants: null }, o);
    this.axis = this.o.axis === 'time' ? 'time' : 'ordinal';
    this.kinds = Object.assign({ '': { label: '', glyph: 'arrow' } }, this.o.kinds || {});
    this.statuses = this.o.statuses || {};
    this.criticalSet = new Set((this.o.critical || []).map(String));
    this.criticalOrder = (this.o.critical || []).map(String);
    this.given = this.o.participants ? this.o.participants.map((p) => ({ id: String(p.id), label: p.label === undefined || p.label === null ? String(p.id) : p.label, group: p.group ? String(p.group) : null })) : null;
    this.events = new Map();
    this.seqNo = 0;
    this.folds = new Set();
    this.scale = 1;
    this.selected = null;
    this.listeners = new Set();
    this.version = 0;
    this.groupsStart = this.o.groups === 'folded';
    (this.o.events || []).forEach((e) => this.put(e));
    this.rebuild(true);
  }

  /** @private the event as kept */
  put(e) {
    if (!e || e.id === undefined || e.id === null) { throw new Error('an event needs an id'); }
    const id = String(e.id), old = this.events.get(id);
    const ev = { id: id, from: String(e.from), to: e.to === undefined || e.to === null || e.to === '' ? String(e.from) : String(e.to), at: spanTime(e.at), kind: e.kind || '',
      label: e.label === undefined || e.label === null ? '' : e.label, status: e.status || '', tone: e.tone || '', link: e.link || null, values: e.values || {}, seq: old ? old.seq : this.seqNo++, raw: e };
    this.events.set(id, ev);
    return ev;
  }

  /** @private participants, groups, lifelines, sorted rows and positions */
  rebuild(first) {
    const parts = new Map(), order = [], problems = [];
    const add = (p) => { if (!parts.has(p.id)) { parts.set(p.id, p); order.push(p.id); } };
    (this.given || []).forEach(add);
    const all = Array.from(this.events.values()).sort((a, b) => a.seq - b.seq);
    all.forEach((e) => [e.from, e.to].forEach((id) => { if (!parts.has(id)) { add({ id: id, label: id, group: null }); if (this.given) { problems.push({ id: e.id, problem: 'participant "' + id + '" is not in the participants' }); } } }));
    this.parts = parts;
    this.groupNames = Array.from(new Set(order.map((id) => parts.get(id).group).filter(Boolean)));
    if (first && this.groupsStart) { this.groupNames.forEach((g) => this.folds.add(g)); }
    const life = new Map(), lives = [];
    order.forEach((id) => {
      const p = parts.get(id), folded = !!p.group && this.folds.has(p.group), lid = folded ? 'group:' + p.group : id;
      if (!life.has(lid)) { const l = { id: lid, label: folded ? p.group : p.label, folded: folded, group: p.group, badge: 0, index: lives.length, members: [] }; life.set(lid, l); lives.push(l); }
      life.get(lid).members.push(id);
    });
    this.lifeOf = (pid) => life.get(parts.get(pid) && parts.get(pid).group && this.folds.has(parts.get(pid).group) ? 'group:' + parts.get(pid).group : pid);
    this.lives = lives;
    this.lifeById = life;
    // rows: time order, stable, the unreadable time last and listed
    const good = [], bad = [];
    all.forEach((e) => { (isFinite(e.at) ? good : bad).push(e); if (!isFinite(e.at)) { problems.push({ id: e.id, problem: 'its time is not readable' }); } });
    good.sort((a, b) => (a.at - b.at) || (a.seq - b.seq));
    this.sorted = good.concat(bad);
    this.sorted.forEach((e) => { const a = this.lifeOf(e.from), b = this.lifeOf(e.to); e.fi = a.index; e.ti = b.index; if (a === b && e.from !== e.to) { a.badge++; } });
    this.problems = problems;
    this.index = new Map();
    this.sorted.forEach((e, i) => this.index.set(e.id, i));
    this.positions();
    this.activations();
    this.version++;
  }

  /** @private each row's position in row units (fractional on the time axis, never closer than one row) */
  positions() {
    const rows = this.sorted, n = rows.length, pos = new Array(n), broken = new Array(n);
    const readable = rows.filter((e) => isFinite(e.at));
    if (this.axis === 'time' && readable.length > 1) {
      const t0 = readable[0].at, t1 = readable[readable.length - 1].at, span = Math.max(readable.length - 1, 1) / ((t1 - t0) || 1);
      let prev = -Infinity;
      rows.forEach((e, i) => {
        const nat = isFinite(e.at) ? (e.at - t0) * span : (i ? pos[i - 1] + 1 : 0);
        pos[i] = i === 0 ? nat : Math.max(nat, prev + 1);
        broken[i] = i > 0 && isFinite(e.at) && pos[i] > nat + 1e-9;
        prev = pos[i];
      });
    } else { rows.forEach((e, i) => { pos[i] = i; broken[i] = false; }); }
    this.pos = pos; this.broken = broken;
    this.length = n ? pos[n - 1] + 1 : 0;
  }

  /** @private activation bars: an event whose kind opens one starts it on its target lifeline; one whose kind closes it ends the latest open on its source */
  activations() {
    const open = new Map(), out = [];
    this.sorted.forEach((e, i) => {
      const k = this.kinds[e.kind] || {};
      if (k.closes) { const st = open.get(e.fi); if (st && st.length) { out.push({ life: e.fi, from: st.pop(), to: this.pos[i] }); } }
      if (k.opens) { if (!open.has(e.ti)) { open.set(e.ti, []); } open.get(e.ti).push(this.pos[i]); }
    });
    open.forEach((st, life) => st.forEach((p) => out.push({ life: life, from: p, to: this.length })));
    this.activ = out;
  }

  /** Listens to every change. @param {function(Object): void} fn @returns {function(): void} */
  onChange(fn) { this.listeners.add(fn); return () => this.listeners.delete(fn); }

  /** @private */
  changed(what) { this.listeners.forEach((f) => f(what)); }

  /** The lifelines now (folded groups as one). @returns {SequenceLifeline[]} */
  lifelines() { return this.lives.map((l) => ({ id: l.id, label: l.label, folded: l.folded, group: l.group, badge: l.badge, index: l.index })); }

  /** The group names. @returns {string[]} */
  groups() { return this.groupNames.slice(); }

  /** Whether a group is folded. @param {string} g @returns {boolean} */
  isFolded(g) { return this.folds.has(g); }

  /** Folds or unfolds a group. @param {string} group @param {boolean} folded @returns {boolean} whether it changed */
  foldGroup(group, folded) {
    if (this.groupNames.indexOf(group) < 0 || this.folds.has(group) === !!folded) { return false; }
    if (folded) { this.folds.add(group); } else { this.folds.delete(group); }
    this.rebuild(false);
    this.changed({ group: group, folded: !!folded });
    return true;
  }

  /** Changes the axis. @param {('time'|'ordinal')} a @returns {string} the axis now */
  setAxis(a) {
    if ((a === 'time' || a === 'ordinal') && a !== this.axis) { this.axis = a; this.positions(); this.version++; this.changed({ axis: a }); }
    return this.axis;
  }

  /** One event by id, or null. @param {string} id @returns {?Object} */
  event(id) { return this.events.get(String(id)) || null; }

  /** Selects an event (null: none). @param {?string} id @returns {?string} the id selected */
  select(id) { this.selected = id !== null && id !== undefined && this.events.has(String(id)) ? String(id) : null; this.changed({ select: this.selected }); return this.selected; }

  /** The id one step from an event in time order (from none: the first for +1, the last for -1); the end stays at the end. @param {?string} id @param {number} dir @returns {?string} */
  step(id, dir) {
    const n = this.sorted.length;
    if (!n) { return null; }
    const i = id === null || id === undefined || !this.index.has(String(id)) ? -1 : this.index.get(String(id));
    const j = i < 0 ? (dir > 0 ? 0 : n - 1) : Math.max(0, Math.min(n - 1, i + (dir > 0 ? 1 : -1)));
    return this.sorted[j].id;
  }

  /** The next critical event after one (wrapping), in time order. @param {?string} id @returns {?string} */
  nextCritical(id) {
    const n = this.sorted.length, from = id !== null && id !== undefined && this.index.has(String(id)) ? this.index.get(String(id)) : -1;
    for (let k = 1; k <= n; k++) { const e = this.sorted[(from + k + n) % n]; if (this.criticalSet.has(e.id)) { return e.id; } }
    return null;
  }

  /** Adds, updates and removes events. An update merges the given fields. @param {{add: Object[], update: Object[], remove: string[]}} t @returns {{added: number, updated: number, removed: number}} */
  applyTransaction(t) {
    t = t || {};
    let added = 0, updated = 0, removed = 0;
    (t.add || []).forEach((e) => { this.put(e); added++; });
    (t.update || []).forEach((e) => {
      const old = this.events.get(String(e.id));
      if (!old) { this.put(e); added++; } else { this.put(Object.assign({}, old.raw, e)); updated++; }
    });
    (t.remove || []).forEach((id) => { if (this.events.delete(String(id))) { removed++; this.criticalSet.delete(String(id)); } });
    if (added + updated + removed) { this.rebuild(false); this.changed({ added: added, updated: updated, removed: removed }); }
    return { added: added, updated: updated, removed: removed };
  }

  /** Zooms the rows (above 1: further apart). @param {number} f @returns {number} the scale */
  zoom(f) { this.scale = Math.max(SCALE_MIN, Math.min(SCALE_MAX, this.scale * (f > 0 ? f : 1))); this.changed({ window: true }); return this.scale; }

  /** Shows the rows at the first scale again. @returns {number} */
  reset() { this.scale = 1; this.changed({ window: true }); return this.scale; }

  /** The height of everything in pixels. @param {number} rowH @returns {number} */
  height(rowH) { return Math.ceil(this.length * rowH * this.scale); }

  /** The width of everything in pixels. @param {number} colW @returns {number} */
  width(colW) { return this.lives.length * colW; }

  /** @private the look of an event: status wins, then the kind */
  look(e) {
    const st = this.statuses[e.status] || {}, kd = this.kinds[e.kind] || this.kinds[''] || {};
    const line = LINES.indexOf(st.line) >= 0 ? st.line : 'solid', end = ENDS.indexOf(st.end) >= 0 ? st.end : 'arrow', glyph = GLYPHS.indexOf(kd.glyph) >= 0 ? kd.glyph : 'arrow';
    const tone = SPAN_TONES.indexOf(e.tone) >= 0 ? e.tone : SPAN_TONES.indexOf(st.tone) >= 0 ? st.tone : null;
    return { line: line, end: end, glyph: glyph, tone: tone, statusLabel: st.label || e.status || '', kindLabel: kd.label || e.kind || '' };
  }

  /** @private first row whose y (in rows) is at or after a position */
  lowerBound(p) { let lo = 0, hi = this.pos.length; while (lo < hi) { const m = (lo + hi) >> 1; if (this.pos[m] < p) { lo = m + 1; } else { hi = m; } } return lo; }

  /**
   * The layout of a window: only the lifelines and rows in view (virtual in both directions), activation bars and axis ticks.
   * @param {{top: number, height: number, rowH: number, colW: number, left?: number, width?: number}} w pixels
   * @returns {{lifelines: SequenceLifeline[], rows: SequenceRow[], activations: Object[], ticks: Object[], total: number, width: number}}
   */
  layout(w) {
    const rowH = w.rowH * this.scale, colW = w.colW, pad = 2;
    const p0 = Math.max(0, w.top / rowH - pad), p1 = (w.top + w.height) / rowH + pad;
    const c0 = Math.max(0, Math.floor((w.left || 0) / colW) - 1), c1 = w.width ? Math.min(this.lives.length - 1, Math.ceil(((w.left || 0) + w.width) / colW) + 1) : this.lives.length - 1;
    const x = (i) => i * colW + colW / 2;
    const lifelines = [];
    for (let i = c0; i <= c1; i++) { const l = this.lives[i]; lifelines.push({ id: l.id, x: x(i), label: l.label, folded: l.folded, group: l.group, badge: l.badge, index: i }); }
    const rows = [];
    for (let i = this.lowerBound(p0); i < this.sorted.length && this.pos[i] <= p1; i++) {
      const e = this.sorted[i], lo = Math.min(e.fi, e.ti), hi = Math.max(e.fi, e.ti);
      if (hi < c0 || lo > c1) { continue; }
      const k = this.look(e);
      rows.push({ id: e.id, y: this.pos[i] * rowH, fromX: x(e.fi), toX: x(e.ti), self: e.fi === e.ti, line: k.line, end: k.end, glyph: k.glyph, tone: k.tone, label: e.label, critical: this.criticalSet.has(e.id),
        selected: e.id === this.selected, broken: this.broken[i], status: e.status, statusLabel: k.statusLabel, kind: e.kind, kindLabel: k.kindLabel, at: e.at, from: e.from, to: e.to, link: e.link, index: i });
    }
    const activations = this.activ.filter((a) => a.life >= c0 && a.life <= c1 && a.to >= p0 && a.from <= p1).map((a) => ({ x: x(a.life), y0: a.from * rowH, y1: Math.max(a.to, a.from + 0.5) * rowH }));
    return { lifelines: lifelines, rows: rows, activations: activations, ticks: this.ticks(p0, p1, rowH), total: this.length * rowH, width: this.lives.length * colW };
  }

  /** @private the gutter's marks: time ticks (mapped through the rows' positions), or the ordinal numbers */
  ticks(p0, p1, rowH) {
    const out = [], n = this.sorted.length;
    if (!n) { return out; }
    if (this.axis === 'time' && isFinite(this.sorted[0].at)) {
      const readable = this.sorted.filter((e) => isFinite(e.at)), m = readable.length;
      if (m < 2) { return out; }
      const a = this.lowerBound(p0), b = Math.min(m - 1, this.lowerBound(p1) + 1), ts = axisTicks(readable[Math.max(0, a - 1)].at, readable[b].at, Math.max(3, Math.floor((p1 - p0) / 2)));
      let j = 0;
      ts.forEach((t) => {
        while (j < m - 2 && readable[j + 1].at < t) { j++; }
        const lo = readable[j], hi = readable[j + 1], f = hi.at > lo.at ? Math.max(0, Math.min(1, (t - lo.at) / (hi.at - lo.at))) : 0;
        const p = this.pos[j] + f * (this.pos[j + 1] - this.pos[j]);
        if (p >= p0 && p <= p1) { out.push({ y: p * rowH, t: t }); }
      });
    } else {
      const every = Math.max(1, Math.round(5 / this.scale));
      for (let i = Math.max(0, Math.floor(p0)); i <= Math.min(n - 1, Math.ceil(p1)); i++) { if (i % every === 0) { out.push({ y: this.pos[i] * rowH, n: i + 1 }); } }
    }
    return out;
  }

  /** The y in pixels of an event's row, or -1. @param {string} id @param {number} rowH @returns {number} */
  yOf(id, rowH) { const i = this.index.get(String(id)); return i === undefined ? -1 : this.pos[i] * rowH * this.scale; }

  /** The x in pixels of a lifeline by participant id, or -1. @param {string} pid @param {number} colW @returns {number} */
  xOf(pid, colW) { const l = this.parts.has(String(pid)) ? this.lifeOf(String(pid)) : null; return l ? l.index * colW + colW / 2 : -1; }

  /**
   * Every event as a table, the text alternative: critical rows first (in time order) when `critical` is set, else time order. A restricted
   * label stays restricted (the caller writes it).
   * @returns {{head: string[], rows: Array<Array<*>>}}
   */
  table() {
    const rows = this.sorted.map((e) => { const k = this.look(e); return { e: e, r: [e.at, this.parts.get(e.from).label, this.parts.get(e.to).label, k.kindLabel, k.statusLabel, e.label], c: this.criticalSet.has(e.id) }; });
    const ordered = this.criticalSet.size ? rows.filter((x) => x.c).concat(rows.filter((x) => !x.c)) : rows;
    return { head: ['At', 'From', 'To', 'Kind', 'Status', 'Label'], rows: ordered.map((x) => x.r), ids: ordered.map((x) => x.e.id), critical: ordered.map((x) => x.c) };
  }

  /**
   * The words a screen reader gets for an event: "<at> <from> to <to>: <label>, <status>" (a restricted value reads its words).
   * @param {string} id
   * @param {string} [atText] the time as the view writes it (default: the number)
   * @returns {string}
   */
  name(id, atText) {
    const e = this.event(id);
    if (!e) { return ''; }
    const k = this.look(e), lab = (v) => (isMasked(v) ? maskLabel(v) : String(v));
    return (atText === undefined ? String(e.at) : atText) + ' ' + lab(this.parts.get(e.from).label) + ' to ' + lab(this.parts.get(e.to).label) + ': ' + lab(e.label) + (k.statusLabel ? ', ' + k.statusLabel : '') + (this.criticalSet.has(e.id) ? ', critical' : '');
  }
}

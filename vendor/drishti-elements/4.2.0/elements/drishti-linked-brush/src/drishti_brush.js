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
/* The brush of a panel as a pure model (no DOM): what a panel can pick, the cursor and the selection, the keys, and the context the selection stands for.
   A panel's shape is read from its ViewModel data as given (`specOf`): `range` (a line or area: an interval of steps), `rect` (a scatter: a box over two
   fields, or a run of points), or `items` (bars, rows, slices, cells: a set of marks). Keys on every shape: arrows move the cursor, Space picks, Shift+arrows
   extend, Ctrl+Space adds, Esc clears this panel. The model publishes nothing and adds nothing up: it names the picked values and the fields; the server
   answers with every figure. Pure functions and one class. */
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';
import { rangeContext, pickContext, filterContext } from '../../drishti-linked/src/drishti_index.js';

const text = (x) => (x === null || x === undefined ? '' : String(x));

/** The kinds drawn on a canvas by the chart engine (the brush sits over them); every other kind has marks that are elements. */
export const CANVAS_KINDS = Object.freeze(['line', 'area', 'scatter', 'waterfall', 'histogram', 'candlestick', 'treemap', 'map']);

/**
 * What a panel can pick, from its ViewModel data as given.
 * @param {Object} panel a ViewModel panel ({kind, data})
 * @param {{brush: ?string, by: string[]}} im its resolved `interact` (readInteract)
 * @returns {?{shape: string, canvas: boolean, kind: string, fields: string[], items: {label: string, value: *, x: ?number, y: ?number}[], order: number[]}} null: nothing to pick here (the panel only listens); order: item indexes in reading order (a scatter reads by x)
 */
export function specOf(panel, im) {
  if (!panel || !im || !im.publishes) { return null; }
  const d = panel.data || {}, k = panel.kind, by = im.by || [];
  let items = null;
  if (k === 'line' || k === 'area') { const keys = list(d.xKeys).length ? d.xKeys : list(d.x); items = list(d.x).map((x, i) => ({ label: text(x), value: keys[i] === undefined ? x : keys[i] })); }
  else if (k === 'candlestick') { items = list(d.candles).map((c) => ({ label: text(c && c.x), value: c && c.x })); }
  else if (k === 'waterfall') { items = list(d.steps).map((s) => ({ label: text(s && s.label), value: s && (s.key !== undefined ? s.key : s.label) })); }
  else if (k === 'histogram') {      // lo and hi: the bin's edges (a drag names the range of the field the bins cover); mid: where the bin sits on the axis
    items = list(d.bins).map((b) => ({ label: text(b && (b.label || b.from)), value: b && (b.key !== undefined ? b.key : (b.label || b.from)), lo: Number(b && b.from), hi: Number(b && b.to), mid: (Number(b && b.from) + Number(b && b.to)) / 2 }));
  }
  else if (k === 'hbar') { items = list(d.bars).map((b) => ({ label: text(b && b.label), value: b && (b.key !== undefined ? b.key : b.label) })); }
  else if (k === 'treemap') { items = list(d.cells).map((c) => ({ label: text(c && c.label), value: c && (c.key !== undefined ? c.key : c.label) })); }
  else if (k === 'map') { items = list(d.shade && d.shade.items).map((c) => ({ label: text(c && (c.label || c.code)), value: c && c.code })); }
  else if (k === 'scatter') {
    items = list(d.points).map((p, i) => ({ label: text(p && (p.label || (p.xText || p.x) + ', ' + (p.yText || p.y))), value: p && (p.key !== undefined ? p.key : p.label || i), x: Number(p && p.x), y: Number(p && p.y) }));
  } else if (k === 'table' || k === 'ladder' || k === 'pivot') {
    const cols = list(d.columns).map((c) => text(c && typeof c === 'object' ? c.label || c.id : c).toLowerCase()), want = text(by[0]).toLowerCase();
    let at = cols.indexOf(want);
    if (at < 0) { at = cols.findIndex((c) => c.replace(/\s+/g, '_') === want); }
    if (at < 0) { at = 0; }
    items = list(d.rows).map((r) => { const c = list(r && r.cells)[at]; return { label: text(c && c.text), value: c && (c.value !== undefined ? c.value : c.text) }; });
  }
  if (!items) { return null; }
  const word = im.brush, steps = ['line', 'area', 'candlestick', 'waterfall', 'histogram'].indexOf(k) >= 0;
  const shape = word === 'xy' && k === 'scatter' && by.length > 1 ? 'rect' : (word === 'x' || word === 'xy') && (steps || k === 'scatter') ? 'range' : 'items';
  const order = items.map((_, i) => i);
  if (k === 'scatter') { order.sort((a, b) => (items[a].x - items[b].x) || (a - b)); }
  return { shape: shape, canvas: CANVAS_KINDS.indexOf(k) >= 0, kind: k, fields: by.slice(), items: items, order: order };
}

/** @private the value of a mark a range is named by: a scatter's x, else the mark's own value */
const rv = (spec, it) => (spec.kind === 'scatter' && spec.shape !== 'items' ? it.x : it.value);

/** The brush of one panel: the cursor, the selection, the keys. */
export class BrushModel {
  /**
   * @param {Object} spec specOf(...)
   */
  constructor(spec) { this.spec = spec; this.cursor = 0; this.anchor = 0; this.range = null; this.picks = []; this.box = null; }

  /** @returns {number} how many marks there are */
  get size() { return this.spec.items.length; }
  /** @returns {boolean} whether something is picked */
  get active() { return this.shape === 'items' ? this.picks.length > 0 : this.shape === 'rect' ? this.box !== null : this.range !== null; }
  /** @returns {string} range, rect or items */
  get shape() { return this.spec.shape; }

  /** @private the item index at reading position p */
  at(p) { return this.spec.order[Math.max(0, Math.min(this.size - 1, p))]; }

  /**
   * Replaces the data (the panel was drawn again): the selection follows its values.
   * @param {Object} spec
   * @returns {void}
   */
  rebind(spec) {
    const was = this.selectedValues(), old = this.spec;
    if (this.shape === 'rect' && this.box && !was.length) { this.spec = spec; return; }
    this.spec = spec;
    this.cursor = Math.max(0, Math.min(this.cursor, Math.max(0, this.size - 1)));
    if (!this.active || !was.length) { return; }
    const where = new Map(); spec.items.forEach((it, i) => where.set(text(rv(spec, it)), i));
    if (spec.shape === 'items') { this.picks = was.map((v) => where.get(text(v))).filter((i) => i !== undefined).sort((a, b) => a - b); }
    else if (this.range) {
      const pos = new Map(); spec.order.forEach((i, p) => pos.set(i, p));
      const a = where.get(text(was[0])), b = where.get(text(was[was.length - 1]));
      this.range = a === undefined || b === undefined ? null : [Math.min(pos.get(a), pos.get(b)), Math.max(pos.get(a), pos.get(b))];
      if (!this.range && old.shape !== 'rect') { this.box = null; }
    }
  }

  /**
   * The values of what is picked, in reading order (a range names a scatter by x).
   * @returns {Array}
   */
  selectedValues() {
    if (this.shape === 'items') { return this.picks.map((i) => this.spec.items[i].value); }
    return this.range ? this.spec.order.slice(this.range[0], this.range[1] + 1).map((i) => rv(this.spec, this.spec.items[i])) : [];
  }

  /**
   * The labels of what is picked, in reading order.
   * @returns {string[]}
   */
  selectedLabels() {
    if (this.shape === 'items') { return this.picks.map((i) => this.spec.items[i].label); }
    return this.range ? this.spec.order.slice(this.range[0], this.range[1] + 1).map((i) => this.spec.items[i].label) : [];
  }

  /**
   * The words of the selection, for the live status ("W10 to W17", "Data, Design").
   * @returns {string}
   */
  words() {
    const l = this.selectedLabels();
    if (!l.length) { return ''; }
    if (this.shape === 'items') { return l.join(', '); }
    return l.length === 1 ? l[0] : l[0] + ' to ' + l[l.length - 1];
  }

  /**
   * Clears the selection.
   * @returns {boolean} whether there was one
   */
  clear() { const had = this.active; this.range = null; this.picks = []; this.box = null; return had; }

  /**
   * Moves the cursor to a reading position (clamped).
   * @param {number} p
   * @returns {number} the position
   */
  move(p) { this.cursor = Math.max(0, Math.min(this.size - 1, p)); return this.cursor; }

  /**
   * A click or tap on a mark by item index.
   * @param {number} item
   * @param {{add: boolean}} [o] add: Shift, Ctrl or Meta, or a second tap on a touch screen
   * @returns {void}
   */
  pick(item, o) {
    const p = this.spec.order.indexOf(item);
    if (p < 0) { return; }
    this.cursor = p; this.anchor = p;
    if (this.shape === 'items') {
      const at = this.picks.indexOf(item);
      if (o && o.add) { if (at >= 0) { this.picks.splice(at, 1); } else { this.picks.push(item); this.picks.sort((a, b) => a - b); } }
      else { this.picks = at >= 0 && this.picks.length === 1 ? [] : [item]; }
    } else if (o && o.add && this.range) { this.setRange(Math.min(this.range[0], p), Math.max(this.range[1], p)); }
    else if (this.range && this.range[0] === p && this.range[1] === p) { this.range = null; this.box = null; }
    else { this.setRange(p, p); }
  }

  /**
   * A drag: an interval of reading positions.
   * @param {number} a
   * @param {number} b
   * @returns {void}
   */
  setRange(a, b) {
    const lo = Math.max(0, Math.min(a, b)), hi = Math.min(this.size - 1, Math.max(a, b));
    this.range = [lo, hi]; this.box = null;
    if (this.shape === 'rect') { this.box = this.bbox(lo, hi); }
  }

  /**
   * A drag of a rectangle (a scatter, `brush: xy`), in data coordinates.
   * @param {number} x0
   * @param {number} x1
   * @param {number} y0
   * @param {number} y1
   * @returns {void}
   */
  setBox(x0, x1, y0, y1) {
    const b = { x0: Math.min(x0, x1), x1: Math.max(x0, x1), y0: Math.min(y0, y1), y1: Math.max(y0, y1) };
    const inside = this.spec.order.map((i, p) => [p, this.spec.items[i]]).filter((e) => e[1].x >= b.x0 && e[1].x <= b.x1 && e[1].y >= b.y0 && e[1].y <= b.y1).map((e) => e[0]);
    this.box = b; this.range = inside.length ? [inside[0], inside[inside.length - 1]] : null;
  }

  /** @private the box round the points at reading positions a to b */
  bbox(a, b) {
    const pts = this.spec.order.slice(a, b + 1).map((i) => this.spec.items[i]);
    return { x0: Math.min.apply(null, pts.map((p) => p.x)), x1: Math.max.apply(null, pts.map((p) => p.x)), y0: Math.min.apply(null, pts.map((p) => p.y)), y1: Math.max.apply(null, pts.map((p) => p.y)) };
  }

  /**
   * A key on the panel. Arrows move the cursor, Home and End go to the ends, Space and Enter pick, Shift+arrows extend from the anchor, Ctrl+Space adds,
   * Esc clears this panel.
   * @param {{key: string, shiftKey: ?boolean, ctrlKey: ?boolean, metaKey: ?boolean}} e
   * @returns {?{moved: boolean, changed: boolean, cleared: boolean}} null when the key is not the brush's
   */
  key(e) {
    const k = e.key, step = k === 'ArrowRight' || k === 'ArrowDown' ? 1 : k === 'ArrowLeft' || k === 'ArrowUp' ? -1 : 0, n = this.size;
    if (!n && k !== 'Escape') { return null; }
    if (k === 'Escape') { if (e.shiftKey) { return null; } return { moved: false, changed: this.clear(), cleared: true }; }
    if (step || k === 'Home' || k === 'End' || k === 'PageUp' || k === 'PageDown') {
      const jump = k === 'PageDown' ? 10 : k === 'PageUp' ? -10 : step;
      const to = k === 'Home' ? 0 : k === 'End' ? n - 1 : this.cursor + jump;
      this.move(to);
      if (e.shiftKey) { this.extendTo(this.cursor); return { moved: true, changed: true, cleared: false }; }
      return { moved: true, changed: false, cleared: false };
    }
    if (k === ' ' || k === 'Enter' || k === 'Spacebar') {
      this.anchor = this.cursor;
      this.pick(this.at(this.cursor), { add: !!(e.ctrlKey || e.metaKey) });
      return { moved: false, changed: true, cleared: false };
    }
    return null;
  }

  /** @private Shift+arrows: from the anchor to position p */
  extendTo(p) {
    if (this.shape === 'items') { const lo = Math.min(this.anchor, p), hi = Math.max(this.anchor, p); this.picks = this.spec.order.slice(lo, hi + 1).sort((a, b) => a - b); }
    else { this.setRange(Math.min(this.anchor, p), Math.max(this.anchor, p)); }
  }

  /**
   * The context the selection stands for (null when nothing is picked): a range of one field, a box over two, or a pick of values.
   * @returns {?Object}
   */
  context() {
    if (!this.active) { return null; }
    const f = this.spec.fields;
    if (!f.length) { return null; }
    if (this.shape === 'items') { return pickContext(f.slice(0, 1), this.picks.map((i) => [this.spec.items[i].value])); }
    if (this.shape === 'rect') {
      const b = this.box;
      return filterContext({ and: [{ field: f[0], op: 'gte', value: b.x0 }, { field: f[0], op: 'lte', value: b.x1 }, { field: f[1], op: 'gte', value: b.y0 }, { field: f[1], op: 'lte', value: b.y1 }] });
    }
    if (this.spec.kind === 'histogram') { const its = this.spec.order.slice(this.range[0], this.range[1] + 1).map((i) => this.spec.items[i]); return rangeContext(f[0], its[0].lo, its[its.length - 1].hi); }   // the bins' value range: from the first bin's start to the last bin's end
    const v = this.selectedValues();
    return rangeContext(f[0], v[0], v[v.length - 1]);
  }

  /**
   * Takes a context back as the selection (undo, a chip removed elsewhere, a page restored).
   * @param {?Object} ctx
   * @returns {void}
   */
  adopt(ctx) {
    this.clear();
    if (!ctx) { return; }
    const where = new Map(); this.spec.items.forEach((it, i) => where.set(text(rv(this.spec, it)), i));
    const pos = new Map(); this.spec.order.forEach((i, p) => pos.set(i, p));
    if (ctx.kind === 'range' && this.shape !== 'items' && this.spec.kind === 'histogram') {
      const a = this.spec.items.findIndex((it) => it.lo === Number(ctx.from)), b = this.spec.items.findIndex((it) => it.hi === Number(ctx.to));
      if (a >= 0 && b >= 0) { this.setRange(pos.get(a), pos.get(b)); }
    } else if (ctx.kind === 'range' && this.shape !== 'items') {
      const a = where.get(text(ctx.from)), b = where.get(text(ctx.to));
      if (a !== undefined && b !== undefined) { this.setRange(pos.get(a), pos.get(b)); }
    } else if (ctx.kind === 'filter' && this.shape === 'items' && ctx.tree && ctx.tree.op === 'in') {
      this.picks = ctx.tree.value.map((v) => where.get(text(v))).filter((i) => i !== undefined).sort((a, b) => a - b);
    } else if (ctx.kind === 'filter' && this.shape === 'rect' && ctx.tree && ctx.tree.and && ctx.tree.and.length === 4) {
      const t = ctx.tree.and; this.setBox(t[0].value, t[1].value, t[2].value, t[3].value);
    }
  }
}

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
/* The brush of a panel as built UI (Set 4): a range dragged on a line or area (`brush: x`), a rectangle on a scatter (`brush: xy`), marks picked on bars,
   rows and points. The mouse drags or clicks; a touch screen taps to pick and a second tap adds, and a range is a long press then a drag (so a page scroll is
   never taken for a brush), with two handles after it; the keys work on every kind the model reads (arrows move, Space picks, Shift+arrows extend, Ctrl+Space
   adds, Esc clears this panel, Shift+Esc clears all). The look is dim plus a left bar on picked marks, never opacity alone. Nothing is asked while a drag
   is in progress: the brush is published on release (a key press at once), and the coordinator asks the server for every figure again (150 ms debounce).
   The page adds nothing up; a panel's figures are the server's answer. */
import { h, tx } from '../../drishti-kernel/src/drishti_index.js';
import { BrushModel, specOf } from './drishti_brush.js';

const HOLD = 450;       // ms of a long press
const SLOP = 10;        // px a finger may move before it is a scroll
const ITEMS = { hbar: '.dv-bars > li', table: 'tbody tr', ladder: 'tbody tr', pivot: 'tbody tr' };

/** @private nearest position in a sorted list of pixels */
function nearest(xs, px) {
  let best = 0, d = Infinity;
  for (let i = 0; i < xs.length; i++) { const e = Math.abs(xs[i] - px); if (e < d) { d = e; best = i; } }
  return best;
}

/**
 * The brush of one panel.
 */
export class PanelBrush {
  /**
   * @param {Object} frame the view's panel frame ({id, element, head, body})
   * @param {Object} panel the ViewModel panel
   * @param {Object} im its resolved `interact`
   * @param {{coordinator: Object, announce: ?function(string): void, labels: ?function(string): string}} o
   */
  constructor(frame, panel, im, o) {
    this.frame = frame; this.id = frame.id; this.co = o.coordinator; this.doc = frame.element.ownerDocument; this.say = o.announce || (() => {});
    this.im = im; this.panel = panel; this.model = null; this.overlay = null; this.band = null; this.status = null; this.lineEl = null; this.handles = null;
    this.drag = null; this.timer = null; this.touched = false; this.highlighted = null; this._sync = null;
    this._off = this.co.onChange(() => this.follow());
    const win = this.doc.defaultView;
    this._mo = win && win.MutationObserver ? new win.MutationObserver(() => this.later()) : null;
    if (this._mo && frame.body) { this._mo.observe(frame.body, { childList: true, subtree: true }); }
    this.update(panel, im);
  }

  /**
   * The panel was drawn again: the model follows the data.
   * @param {Object} panel
   * @param {Object} im
   * @returns {boolean} whether the panel can brush
   */
  update(panel, im) {
    this.panel = panel; this.im = im;
    const spec = specOf(panel, im);
    if (!spec || !this.frame.body) { this.model = null; this.detach(); return false; }
    if (this.model) { this.model.rebind(spec); } else { this.model = new BrushModel(spec); }
    this.later();
    return true;
  }

  /** @private one sync after the panel's drawing settles (the body is drawn after the painter is called, and charts draw later still) */
  later() { if (this._sync) { return; } this._sync = Promise.resolve().then(() => { this._sync = null; this.sync(); }); }

  /** Finds the panel's marks in the body and wires them (idempotent). @returns {void} */
  sync() {
    const m = this.model, body = this.frame.body;
    if (!m || !body) { return; }
    const spec = m.spec;
    if (spec.canvas) { this.syncCanvas(spec); } else { this.syncItems(spec); }
    this.paint();
  }

  /** @private */
  title() { return String((this.panel && this.panel.title) || this.id); }

  /** @private the words a screen reader hears when the host takes focus */
  hint() { return this.title() + '. Brush: arrow keys move, Space picks, Shift and arrows extend, Control and Space adds, Escape clears this panel, Shift and Escape clears all.'; }

  /** @private */
  statusEl(parent) {
    if (!this.status || this.status.parentNode !== parent) {
      if (this.status) { this.status.remove(); }
      this.status = h(this.doc, 'span', { cls: 'dl-sr', attrs: { role: 'status', 'aria-live': 'polite', 'aria-atomic': 'true' } });
      parent.appendChild(this.status);
    }
    return this.status;
  }

  /** @private the chart engine's instance for an element, when there is one */
  chartOf(el) { const win = this.doc.defaultView, E = win && win.echarts; return E && E.getInstanceByDom ? E.getInstanceByDom(el) : null; }

  /** @private a chart: an overlay over the drawing (keys always; the mouse and touch for a range or a rectangle) */
  syncCanvas(spec) {
    const body = this.frame.body, el = typeof this.frame.plot === 'function' ? this.frame.plot() : body.querySelector('[data-dv-plot]');   // the frame knows its plot (no drawer's class is read here)
    if (!el) { return; }
    const box = el.parentNode;
    if (!this.overlay || this.overlay.parentNode !== box || this.chartEl !== el) {
      this.detach();
      this.chartEl = el;
      const pointer = spec.shape !== 'items';
      this.band = h(this.doc, 'div', { cls: 'dl-band', attrs: { hidden: '', 'aria-hidden': 'true' } });
      this.lineEl = h(this.doc, 'div', { cls: 'dl-cursorline', attrs: { hidden: '', 'aria-hidden': 'true' } });
      this.handles = [0, 1].map((i) => h(this.doc, 'div', { cls: 'dl-handle', attrs: { hidden: '', 'aria-hidden': 'true' }, data: { edge: String(i) } }));
      this.overlay = h(this.doc, 'div', { cls: 'dl-brush' + (pointer ? ' dl-ptr' : ''), attrs: { tabindex: '0', role: 'application', 'aria-roledescription': 'brush', 'aria-label': this.hint() } }, [this.band, this.lineEl].concat(this.handles));
      box.insertBefore(this.overlay, el.nextSibling);
      this.statusEl(this.overlay);
      this.overlay.addEventListener('keydown', (e) => this.onKey(e));
      this.overlay.addEventListener('focus', () => this.paint());
      this.overlay.addEventListener('blur', () => this.paint());
      if (pointer) { this.wirePointer(); }
      else { const chart = this.chartOf(el); if (chart && !el.__dlClick) { el.__dlClick = true; chart.on('click', (e) => { if (e && typeof e.dataIndex === 'number') { this.pickItem(this.model.spec.order.length > e.dataIndex ? e.dataIndex : -1, e.event && e.event.event); } }); } }
      const win = this.doc.defaultView;
      if (win && win.ResizeObserver) { this._ro = new win.ResizeObserver(() => this.paint()); this._ro.observe(el); }
    }
    this.overlay.setAttribute('aria-label', this.hint());
    this.place();
  }

  /** @private the overlay sits exactly over the drawing */
  place() {
    const el = this.chartEl, o = this.overlay;
    if (!el || !o) { return; }
    o.style.left = el.offsetLeft + 'px'; o.style.top = el.offsetTop + 'px'; o.style.width = el.offsetWidth + 'px'; o.style.height = el.offsetHeight + 'px';
  }

  /** @private marks that are elements (bars, rows): the body is the host */
  syncItems(spec) {
    const body = this.frame.body;
    if (!this.hosted) {
      this.hosted = true;
      body.setAttribute('tabindex', '0'); body.setAttribute('role', 'group'); body.setAttribute('aria-roledescription', 'brush');
      body.classList.add('dl-keys');
      body.addEventListener('keydown', (e) => { if (e.target === body) { this.onKey(e); } });
      body.addEventListener('focus', () => this.paint());
      body.addEventListener('blur', () => this.paint());
      body.addEventListener('pointerdown', (e) => { this.touched = e.pointerType === 'touch'; });
      body.addEventListener('click', (e) => this.onClick(e));
    }
    body.setAttribute('aria-label', this.hint());
    this.statusEl(body);
  }

  /** @private the elements of the marks, in item order */
  elements() {
    const sel = ITEMS[this.model.spec.kind];
    return sel && this.frame.body ? Array.from(this.frame.body.querySelectorAll(sel)) : [];
  }

  /** @private a click or tap on a mark of an element kind */
  onClick(e) {
    const els = this.elements(), t = e.target && e.target.closest ? e.target : null;
    if (!t || t.closest('a, button, input, select, textarea')) { return; }
    const at = els.findIndex((x) => x === t || x.contains(t));
    if (at < 0) { return; }
    this.pickItem(at, e);
  }

  /** @private picks a mark (a click, a tap, a chart's mark): Shift, Ctrl or Meta adds; on a touch screen a second tap adds */
  pickItem(item, ev) {
    if (item < 0 || !this.model) { return; }
    const m = this.model, add = !!(ev && (ev.shiftKey || ev.ctrlKey || ev.metaKey)) || (this.touched && m.active);
    m.pick(item, { add: add });
    this.commit('picked');
  }

  /** @private the keys */
  onKey(e) {
    const m = this.model;
    if (!m) { return; }
    const r = m.key(e);
    if (!r) { return; }
    e.preventDefault(); e.stopPropagation();
    if (r.changed || r.cleared) { this.commit(r.cleared ? 'cleared' : 'picked'); }
    else if (r.moved) { this.paint(); this.tell(this.where()); }
  }

  /** @private where the cursor is, in words */
  where() {
    const m = this.model, i = m.at(m.cursor), it = m.spec.items[i], on = m.shape === 'items' ? m.picks.indexOf(i) >= 0 : !!(m.range && m.cursor >= m.range[0] && m.cursor <= m.range[1]);
    return it.label + ', ' + (m.cursor + 1) + ' of ' + m.size + (on ? ', picked' : '');
  }

  /** @private */
  tell(t) { if (this.status) { this.status.textContent = ''; this.status.textContent = t; } }

  /** @private publishes the brush (or clears it) and draws it */
  commit(what) {
    const m = this.model, ctx = m.context();
    if (ctx) {
      const r = this.co.publish(this.id, ctx);
      if (!r.ok) { m.clear(); this.say(this.title() + ': ' + r.reason); this.tell(r.reason); }
      else { this.tell(what === 'picked' ? tx('Picked ') + m.words() : tx('Cleared')); }
    } else { this.co.clear(this.id); this.tell(tx('Cleared')); }
    this.paint();
  }

  /** @private the coordinator changed (a chip removed, undo, Clear all): the model follows */
  follow() {
    const m = this.model;
    if (!m) { return; }
    const ctx = this.co.contexts(this.im.group)[this.id] || null, mine = m.context();
    if (JSON.stringify(ctx) !== JSON.stringify(mine)) { m.adopt(ctx); this.tell(ctx ? tx('Picked ') + m.words() : tx('Cleared')); }
    this.paint();
  }

  /** @private the x pixels of each reading position (the chart engine's own when it has them, else evenly) */
  xs() {
    const m = this.model, el = this.chartEl, w = el ? el.offsetWidth : 0, n = m.size, chart = el ? this.chartOf(el) : null;
    const out = [];
    if (chart && chart.convertToPixel) {
      for (let p = 0; p < n; p++) {
        const it = m.spec.items[m.spec.order[p]];
        const v = m.spec.kind === 'scatter' ? chart.convertToPixel({ xAxisIndex: 0, yAxisIndex: 0 }, [it.x, it.y]) : chart.convertToPixel({ xAxisIndex: 0 }, m.spec.kind === 'histogram' ? (this.bandAxis(chart) ? m.spec.order[p] : it.mid) : it.label);   // a histogram's axis is values: a bin sits at its middle
        const x = Array.isArray(v) ? v[0] : v;
        if (typeof x !== 'number' || !isFinite(x)) { out.length = 0; break; }
        out.push(x);
      }
      if (out.length === n) { return out; }
    }
    const pad = w * 0.06;
    for (let p = 0; p < n; p++) { out.push(n === 1 ? w / 2 : pad + p * (w - 2 * pad) / (n - 1)); }
    return out;
  }

  /** @private true when the chart's x axis is a category axis (the one chart path draws a histogram's bins as bands: a bin is then its position, not its value) */
  bandAxis(chart) { const o = chart.getOption && chart.getOption(), a = o && o.xAxis && o.xAxis[0]; return !!a && a.type === 'category'; }

  /** @private pixel to data for a rectangle on a scatter */
  toData(px, py) {
    const m = this.model, chart = this.chartEl ? this.chartOf(this.chartEl) : null;
    if (chart && chart.convertFromPixel) { const v = chart.convertFromPixel({ xAxisIndex: 0, yAxisIndex: 0 }, [px, py]); if (Array.isArray(v) && isFinite(v[0]) && isFinite(v[1])) { return { x: v[0], y: v[1] }; } }
    const its = m.spec.items, xs = its.map((i) => i.x), ys = its.map((i) => i.y), w = this.chartEl.offsetWidth, hh = this.chartEl.offsetHeight;
    const x0 = Math.min.apply(null, xs), x1 = Math.max.apply(null, xs), y0 = Math.min.apply(null, ys), y1 = Math.max.apply(null, ys);
    return { x: x0 + (px / w) * (x1 - x0 || 1), y: y1 - (py / hh) * (y1 - y0 || 1) };
  }

  /** @private pixel from data */
  toPx(x, y) {
    const chart = this.chartEl ? this.chartOf(this.chartEl) : null;
    if (chart && chart.convertToPixel) { const v = chart.convertToPixel({ xAxisIndex: 0, yAxisIndex: 0 }, [x, y]); if (Array.isArray(v) && isFinite(v[0]) && isFinite(v[1])) { return { x: v[0], y: v[1] }; } }
    const its = this.model.spec.items, xs = its.map((i) => i.x), ys = its.map((i) => i.y), w = this.chartEl.offsetWidth, hh = this.chartEl.offsetHeight;
    const x0 = Math.min.apply(null, xs), x1 = Math.max.apply(null, xs), y0 = Math.min.apply(null, ys), y1 = Math.max.apply(null, ys);
    return { x: ((x - x0) / (x1 - x0 || 1)) * w, y: ((y1 - y) / (y1 - y0 || 1)) * hh };
  }

  /** @private the mouse and touch on a range or a rectangle */
  wirePointer() {
    const o = this.overlay;
    o.addEventListener('pointerdown', (e) => this.down(e));
    o.addEventListener('pointermove', (e) => this.move(e));
    o.addEventListener('pointerup', (e) => this.up(e));
    o.addEventListener('pointercancel', () => this.cancel());
    o.addEventListener('touchmove', (e) => { if (this.drag && this.drag.armed && e.cancelable) { e.preventDefault(); } }, { passive: false });
    o.addEventListener('contextmenu', (e) => { if (this.drag || this.timer) { e.preventDefault(); } });
  }

  /** @private local pixel of a pointer in the overlay */
  local(e) { const r = this.overlay.getBoundingClientRect(); return { x: e.clientX - r.left, y: e.clientY - r.top }; }

  /** @private */
  down(e) {
    if (e.button > 0 || !this.model) { return; }
    const touch = e.pointerType === 'touch', handle = e.target && e.target.closest ? e.target.closest('.dl-handle') : null, at = this.local(e);
    this.touched = touch; if (touch) { this.overlay.classList.add('dl-touch'); }
    this.drag = { id: e.pointerId, touch: touch, x0: at.x, y0: at.y, armed: !touch, moved: false, edge: handle ? Number(handle.dataset.edge) : null };
    if (handle) { this.drag.armed = true; this.capture(e); return; }
    this.overlay.focus();
    if (touch) { this.timer = setTimeout(() => { this.timer = null; if (this.drag) { this.drag.armed = true; this.overlay.classList.add('dl-armed'); this.capture(e); this.begin(at); } }, HOLD); }
    else { this.capture(e); }
    if (!touch) { this.begin(at); }
  }

  /** @private */
  capture(e) {
    if (!this.overlay.setPointerCapture) { return; }
    try { this.overlay.setPointerCapture(e.pointerId); } catch (err) { /* silent: a pointer that is already gone cannot be captured; the drag goes on without capture and ends with the pointer's own events */ }
  }

  /** @private the first position of a drag (or the anchor of an edge drag) */
  begin(at) {
    const m = this.model, xs = this.xs();
    if (this.drag.edge !== null && m.range) { this.drag.anchor = this.drag.edge === 0 ? m.range[1] : m.range[0]; return; }
    this.drag.anchor = nearest(xs, at.x); this.drag.box0 = m.shape === 'rect' ? this.toData(at.x, at.y) : null;
    this.drag.start = at;
  }

  /** @private */
  move(e) {
    const d = this.drag;
    if (!d || d.id !== e.pointerId) { return; }
    const at = this.local(e);
    if (d.touch && !d.armed) { if (Math.abs(at.x - d.x0) > SLOP || Math.abs(at.y - d.y0) > SLOP) { clearTimeout(this.timer); this.timer = null; this.drag = null; } return; }
    if (!d.armed) { return; }
    if (Math.abs(at.x - d.x0) > 3 || Math.abs(at.y - d.y0) > 3) { d.moved = true; }
    const m = this.model;
    if (m.shape === 'rect' && d.edge === null && d.box0) { const p = this.toData(at.x, at.y); m.setBox(d.box0.x, p.x, d.box0.y, p.y); }
    else { const p = nearest(this.xs(), at.x); m.setRange(Math.min(d.anchor, p), Math.max(d.anchor, p)); }
    this.paint();
  }

  /** @private */
  up(e) {
    const d = this.drag;
    if (!d || d.id !== e.pointerId) { return; }
    clearTimeout(this.timer); this.timer = null; this.drag = null;
    this.overlay.classList.remove('dl-armed');
    const m = this.model;
    if (d.touch && !d.armed) {                       // a tap: pick the step, a second tap adds
      const p = nearest(this.xs(), d.x0);
      m.pick(m.at(p), { add: m.active });
      this.commit('picked'); return;
    }
    if (!d.moved && d.edge === null) {              // a click: pick the step (again: clear)
      const p = nearest(this.xs(), d.x0);
      m.pick(m.at(p), { add: false }); this.commit('picked'); return;
    }
    this.commit('picked');
  }

  /** @private */
  cancel() { clearTimeout(this.timer); this.timer = null; this.drag = null; if (this.overlay) { this.overlay.classList.remove('dl-armed'); } this.follow(); }

  /**
   * The marks the server's answer highlights (their labels), or null for none.
   * @param {?string[]} labels
   * @returns {void}
   */
  setHighlighted(labels) { this.highlighted = labels ? new Set(labels.map(String)) : null; this.paint(); }

  /** Draws the band, the cursor, the picked marks and the dim. @returns {void} */
  paint() {
    const m = this.model;
    if (!m) { return; }
    if (this.overlay) { this.paintChart(); } else { this.paintItems(); }
  }

  /** @private */
  paintChart() {
    const m = this.model, o = this.overlay, focus = this.doc.activeElement === o || (o.getRootNode && o.getRootNode().activeElement === o);
    this.place();
    o.classList.toggle('dl-on', m.active);
    if (!this.band) { return; }
    const xs = this.xs(), W = o.offsetWidth, hh = o.offsetHeight;
    if (m.shape === 'rect' && m.box) {
      const a = this.toPx(m.box.x0, m.box.y1), b = this.toPx(m.box.x1, m.box.y0);
      Object.assign(this.band.style, { left: a.x + 'px', top: a.y + 'px', width: Math.max(2, b.x - a.x) + 'px', height: Math.max(2, b.y - a.y) + 'px' });
      this.band.hidden = false;
      this.handles.forEach((x) => { x.hidden = true; });
    } else if (m.range && m.shape !== 'items') {
      const step = xs.length > 1 ? (xs[xs.length - 1] - xs[0]) / (xs.length - 1) : 0, l = xs[m.range[0]] - step / 2, r = xs[m.range[1]] + step / 2;
      Object.assign(this.band.style, { left: Math.max(0, l) + 'px', top: '0px', width: Math.max(2, Math.min(W, r) - Math.max(0, l)) + 'px', height: hh + 'px' });
      this.band.hidden = false;
      this.handles[0].style.left = Math.max(0, l) + 'px'; this.handles[1].style.left = Math.min(W, r) + 'px';
      this.handles.forEach((x) => { x.hidden = false; });
    } else { this.band.hidden = true; this.handles.forEach((x) => { x.hidden = true; }); }
    if (focus && xs.length) { this.lineEl.style.left = xs[m.cursor] + 'px'; this.lineEl.style.height = hh + 'px'; this.lineEl.hidden = false; } else { this.lineEl.hidden = true; }
  }

  /** @private dim and a left bar on the marks of an element kind; the cursor ring */
  paintItems() {
    const m = this.model, els = this.elements(), body = this.frame.body, mixed = m.active && this.co.modeOf(this.id) !== 'filter';
    const focus = body && (this.doc.activeElement === body || (body.getRootNode && body.getRootNode().activeElement === body));
    els.forEach((el, p) => {
      const picked = m.shape === 'items' && m.picks.indexOf(p) >= 0;
      const hl = this.highlighted ? this.highlighted.has(m.spec.items[p] ? m.spec.items[p].label : '') : false;
      el.classList.toggle('dl-picked', picked || hl);
      el.classList.toggle('dl-dim', (mixed && !picked) || (!!this.highlighted && !hl));
      el.classList.toggle('dl-cursor', !!focus && p === m.cursor);
      if (picked) { el.setAttribute('aria-selected', 'true'); } else { el.removeAttribute('aria-selected'); }
    });
  }

  /** Removes what the brush added to the panel. @returns {void} */
  detach() {
    if (this.overlay) { this.overlay.remove(); this.overlay = null; this.chartEl = null; }
    if (this._ro) { this._ro.disconnect(); this._ro = null; }
  }

  /**
   * Stops listening and takes what the brush added out of the panel.
   * @returns {void}
   */
  dispose() {
    this._off(); if (this._mo) { this._mo.disconnect(); }
    clearTimeout(this.timer);
    this.detach();
    if (this.status) { this.status.remove(); }
  }
}

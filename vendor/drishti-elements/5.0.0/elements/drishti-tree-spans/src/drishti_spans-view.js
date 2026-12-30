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
/* Spans, drawn: a virtual tree of names on the left (a treegrid: arrows walk and open, only the rows in view are made), the shared axis
   on the right (an SVG of bars: an open span grows with the clock, markers, dependency links in mode gantt, the cut line), the toolbar
   (mode, zoom, pan, reset, cut, open and close all) and a table of the same spans under it as the text alternative (a real table in a
   disclosure, made when opened). One drawing for a trace, a Gantt and a timeline: the mode only changes which rows are shown and whether
   links are drawn. Colours are tokens (classes in drishti_tree.css), heights and positions go through CSSOM, nothing is inline. A
   restricted label or figure is the one restricted chip, and "Restricted (<word>)" in the table. */
import { h, buttonEl, announce, EventBus, tx } from '../../drishti-kernel/src/drishti_index.js';
import { formatDuration, isMasked, maskChip, maskText } from '../../drishti-values/src/drishti_index.js';
import { DENSITIES } from '../../drishti-visual/src/drishti_index.js';
import { SpansModel, SPAN_MODES, axisTicks } from './drishti_spans-model.js';
import { svg } from '../../drishti-tree-core/src/drishti_index.js';

/** Every event the spans component emits (on spans.events, and as drishti:spans-<kebab-name> on its host). */
export const SPANS_EVENTS = Object.freeze(['select', 'openChanged', 'modeChanged', 'windowChanged', 'cutChanged']);

const MODE_NAMES = { tree: 'Trace', gantt: 'Gantt', timeline: 'Timeline' };
/** The height of a row in pixels, by density (the run compare draws the same rows). */
export const SPAN_ROW_HEIGHTS = Object.freeze({ comfortable: 30, compact: 24, terminal: 20 });
const ROW = SPAN_ROW_HEIGHTS;
const NAME_W = 260;

/**
 * The options of the spans component.
 * @typedef {Object} SpansOptions
 * @property {import('./drishti_spans-model.js').Span[]} rows the spans
 * @property {('tree'|'gantt'|'timeline')} [mode='tree'] trace (parents above children), gantt (plus dependencies), timeline (parents ignored)
 * @property {('comfortable'|'compact'|'terminal')} [density='compact'] how tight the rows are
 * @property {string} [label] the name for a screen reader (default "Spans")
 * @property {import('./drishti_spans-model.js').SpanMeasure[]} [measures] the figures shown as columns (non-additive ones marked with a lozenge)
 * @property {number} [height=360] the rows' viewport in pixels
 * @property {function(): number} [now] the clock open spans grow to (a number in the host's unit)
 * @property {number} [liveMs=1000] how often a drawing with open spans is made again (0: only on a change)
 * @property {Object<string, string>} [tones] status word to tone, added to the defaults
 * @property {function(number): string} [formatTime] an offset from the first start as text (default: drishti-core's formatDuration, the unit
 *   being milliseconds)
 * @property {number} [openDepth=1] spans open down to this depth at the start (-1: all)
 * @property {string[]} [modes] the modes the toolbar offers (default all; one: no switch)
 * @property {boolean} [chrome=true] false: no toolbar
 */

/**
 * Draws one bar of a layout (a rect, its clip marks and its markers, in a group) into an SVG: the one drawing of a span's bar, used by the
 * spans component and by the run compare (drishti-tree-compare).
 * @param {Document} d
 * @param {Element} parent the SVG the group is added to
 * @param {Object} b a bar of SpansModel.layout() ({x, w, row, hidden, open, tone, clipLeft, clipRight, markers})
 * @param {{rowH: number, id: string, title: string, timeText: function(number): string, selected?: boolean, onClick?: function(): void, tone?: string, cls?: string}} o
 * @returns {?Element} the group, or null for a bar outside the window
 */
export function drawSpanBar(d, parent, b, o) {
  if (b.hidden) { return null; }
  const H = o.rowH, y = b.row * H + Math.round(H * 0.22), hh = Math.max(6, Math.round(H * 0.56)), tone = o.tone === undefined ? b.tone : o.tone;
  const g = svg(d, 'g', { class: 'ds-b' + (o.selected ? ' ds-on' : '') + (b.open ? ' ds-grow' : '') + (tone ? ' ds-t-' + tone : '') + (o.cls ? ' ' + o.cls : ''), 'data-id': o.id });
  g.appendChild(svg(d, 'title', {}, [o.title]));
  g.appendChild(svg(d, 'rect', { class: 'ds-bar', x: b.x, y: y, width: b.w, height: hh, rx: 3 }));
  if (b.clipLeft) { g.appendChild(svg(d, 'path', { class: 'ds-clip', d: 'M' + (b.x + 1) + ' ' + y + ' l-4 ' + hh / 2 + ' l4 ' + hh / 2 })); }
  if (b.clipRight) { g.appendChild(svg(d, 'path', { class: 'ds-clip', d: 'M' + (b.x + b.w - 1) + ' ' + y + ' l4 ' + hh / 2 + ' l-4 ' + hh / 2 })); }
  b.markers.forEach((mk) => g.appendChild(svg(d, 'path', { class: 'ds-mk' + (mk.tone ? ' ds-t-' + mk.tone : ''), d: 'M' + mk.x + ' ' + (y - 1) + ' l4 ' + (hh / 2 + 1) + ' l-4 ' + (hh / 2 + 1) + ' l-4 -' + (hh / 2 + 1) + ' z' }, [svg(d, 'title', {}, [mk.label + ' at ' + o.timeText(mk.at)])])));
  if (o.onClick) { g.addEventListener('click', (e) => { e.stopPropagation(); o.onClick(e); }); }
  parent.appendChild(g);
  return g;
}

/**
 * The spans component: a trace, a Gantt chart or a timeline of rows on one shared time axis, with the plain JavaScript API every host uses
 * (the web component wraps it).
 */
export class Spans {
  /**
   * @param {HTMLElement} host the element it fills
   * @param {SpansOptions} options
   */
  constructor(host, options) {
    if (!host || !host.ownerDocument) { throw new Error('spans needs an element to fill'); }
    const o = this.o = Object.assign({ height: 360, liveMs: 1000, openDepth: 1, label: tx('Spans') }, options);
    this.host = host; this.doc = host.ownerDocument; this.win = this.doc.defaultView;
    this.events = new EventBus();
    this.model = new SpansModel({ rows: o.rows, mode: o.mode, measures: o.measures, now: o.now, tones: o.tones, openDepth: o.openDepth });
    this.density = DENSITIES.indexOf(o.density) >= 0 ? o.density : 'compact';
    this.rowH = ROW[this.density];
    this.selected = null; this.focused = null; this.top = 0; this.plotW = 600; this.altOpen = false;
    this.origin = this.model.extent()[0];
    this.fmtTime = typeof o.formatTime === 'function' ? o.formatTime : (v) => formatDuration(v);
    this.build();
    this.offModel = this.model.onChange(() => { this.draw(); });
    this.watchSize();
    this.draw();
    this.startClock();
  }

  /** @private */
  emit(name, detail) {
    this.events.emit(name, detail);
    this.host.dispatchEvent(new this.win.CustomEvent('drishti:spans-' + name.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()), { detail: detail || {}, bubbles: true, composed: true }));
  }

  /** @private the fixed parts */
  build() {
    const d = this.doc, o = this.o;
    this.host.textContent = '';
    this.root = h(d, 'div', { cls: 'ds', attrs: { 'data-density': this.density, 'data-mode': this.model.mode } });
    this.root.style.setProperty('--ds-row', this.rowH + 'px');
    this.root.style.setProperty('--ds-height', o.height + 'px');
    this.root.style.setProperty('--ds-name', NAME_W + 'px');
    if (o.chrome !== false) { this.root.appendChild(this.toolbar()); }
    this.names = h(d, 'div', { cls: 'ds-names', attrs: { role: 'rowgroup' } });
    this.head = h(d, 'div', { cls: 'ds-head' });
    this.axis = svg(d, 'svg', { class: 'ds-axis', height: 26, 'aria-hidden': 'true', focusable: 'false' });
    this.plot = svg(d, 'svg', { class: 'ds-plot', 'aria-hidden': 'true', focusable: 'false' });
    this.grid = h(d, 'div', { cls: 'ds-grid', attrs: { role: 'treegrid', 'aria-label': o.label, 'aria-readonly': 'true' } });
    this.scroll = h(d, 'div', { cls: 'ds-scroll' });
    this.plotBox = h(d, 'div', { cls: 'ds-plotbox' }, [this.plot]);
    const body = h(d, 'div', { cls: 'ds-rows' }, [this.names, this.plotBox]);
    this.headNames = h(d, 'div', { cls: 'ds-hname', attrs: { role: 'row' } });
    this.headAxis = h(d, 'div', { cls: 'ds-haxis' }, [this.axis]);
    this.head.appendChild(this.headNames); this.head.appendChild(this.headAxis);
    this.scroll.appendChild(this.head); this.scroll.appendChild(body);
    this.grid.appendChild(this.scroll);
    this.root.appendChild(this.grid);
    this.status = h(d, 'p', { cls: 'ds-status', attrs: { 'aria-live': 'polite' } });
    this.root.appendChild(this.status);
    this.alt = h(d, 'details', { cls: 'ds-alt' }, [h(d, 'summary', { text: tx('The spans as a table') })]);
    this.alt.addEventListener('toggle', () => { this.altOpen = this.alt.open; this.drawAlt(); });
    this.root.appendChild(this.alt);
    this.host.appendChild(this.root);
    this.scroll.addEventListener('scroll', () => { if (this.scroll.scrollTop !== this.top) { this.top = this.scroll.scrollTop; this.drawRows(); } });
    this.names.addEventListener('keydown', (e) => this.key(e));
    this.names.addEventListener('click', (e) => this.rowClick(e));
    this.plot.addEventListener('pointerdown', (e) => this.drag(e));
    this.plot.addEventListener('wheel', (e) => { if (e.ctrlKey || e.metaKey) { e.preventDefault(); this.model.zoom(e.deltaY < 0 ? 1.25 : 0.8, this.model.timeAt(this.px(e), this.plotW)); this.emit('windowChanged', this.windowDetail()); } }, { passive: false });
  }

  /** @private */
  toolbar() {
    const d = this.doc, modes = (this.o.modes || SPAN_MODES).filter((m) => SPAN_MODES.indexOf(m) >= 0);
    const btn = (act, text, title) => buttonEl(d, { cls: 'dt-btn', text: text, attrs: { 'data-act': act, title: title, 'aria-label': title } });
    const bar = h(d, 'div', { cls: 'ds-tb', attrs: { role: 'toolbar', 'aria-label': tx('Spans controls') } });
    if (modes.length > 1) {
      const seg = h(d, 'div', { cls: 'dt-seg', attrs: { role: 'group', 'aria-label': tx('View') } });
      modes.forEach((m) => seg.appendChild(buttonEl(d, { text: MODE_NAMES[m], attrs: { 'data-mode': m, 'aria-pressed': String(m === this.model.mode) },
        on: { click: () => this.setMode(m) } })));
      bar.appendChild(seg);
    }
    const acts = { 'zoom-in': ['+', 'Zoom in', () => this.zoom(1.5)], 'zoom-out': ['−', 'Zoom out', () => this.zoom(1 / 1.5)], 'pan-left': ['‹', 'Earlier', () => this.pan(-0.25)],
      'pan-right': ['›', 'Later', () => this.pan(0.25)], reset: ['All', 'Show all of the time', () => this.reset()], 'expand-all': ['Open all', 'Open every span', () => this.model.expandTo(-1)],
      'collapse-all': ['Close all', 'Close every span', () => this.model.expandTo(0)], 'cut-clear': ['Clear cut', 'Remove the cut line', () => this.setCut(null)] };
    Object.keys(acts).forEach((k) => { const b = btn(k, acts[k][0], acts[k][1]); b.addEventListener('click', acts[k][2]); bar.appendChild(b); });
    bar.appendChild(h(d, 'span', { cls: 'dt-sp' }));
    this.lbl = h(d, 'span', { cls: 'dt-lbl' });
    bar.appendChild(this.lbl);
    return bar;
  }

  /** @private pixel offset of a pointer in the axis */
  px(e) { const r = this.plot.getBoundingClientRect(); return e.clientX - r.left; }

  /** @private keeps the axis as wide as its box */
  watchSize() {
    const w = this.win;
    if (w.ResizeObserver) { this.ro = new w.ResizeObserver(() => { const n = Math.floor(this.plotBox.clientWidth); if (n > 40 && n !== this.plotW) { this.plotW = n; this.draw(); } }); this.ro.observe(this.plotBox); }
  }

  /** @private open spans grow: draw again as time passes */
  startClock() {
    if (!(this.o.liveMs > 0)) { return; }
    this.timer = this.win.setInterval(() => { if (this.model.hasOpen() && !this.model.win) { this.draw(); } else if (this.model.hasOpen()) { this.drawRows(); } }, this.o.liveMs);
  }

  /** The text of a time on the axis: its offset from the first start. @param {number} t @returns {string} */
  timeText(t) { return this.fmtTime(t - this.origin); }

  /** @private text or the restricted chip, into a node */
  put(el, v, o) { if (isMasked(v)) { el.appendChild(maskChip(this.doc, v, o)); } else { el.appendChild(this.doc.createTextNode(v === null || v === undefined ? '' : String(v))); } return el; }

  /** @private everything that depends on the model */
  draw() {
    const m = this.model;
    this.root.setAttribute('data-mode', m.mode);
    this.rows = m.visible();
    this.drawHead();
    this.drawRows();
    this.drawAlt();
    if (this.lbl) { this.lbl.textContent = this.rows.length + tx(' of ') + m.spans.size + tx(' spans'); }
    this.statusLine();
  }

  /** @private the column headings: Name, then one per figure (a lozenge on a non-additive one) */
  drawHead() {
    const d = this.doc, m = this.model;
    this.headNames.textContent = '';
    this.headNames.appendChild(h(d, 'span', { cls: 'ds-hn', text: tx('Span'), attrs: { role: 'columnheader' } }));
    m.measures.forEach((x) => this.headNames.appendChild(h(d, 'span', { cls: 'ds-hm', text: x.label + (x.additive === false ? ' ◆' : ''),
      attrs: { role: 'columnheader', title: x.additive === false ? x.label + ': not additive, never summed' : x.label } })));
    this.names.style.setProperty('--ds-cols', String(m.measures.length));
    this.headNames.style.setProperty('--ds-cols', String(m.measures.length));
  }

  /** @private the rows in view (names and bars) and the axis */
  drawRows() {
    const d = this.doc, m = this.model, rows = this.rows || m.visible(), H = this.rowH;
    const had = this.names.contains(d.activeElement) && d.activeElement.getAttribute ? d.activeElement.getAttribute('data-id') : null;   // a redraw keeps the focus on its row
    if (had) { this.focused = had; }
    const total = rows.length * H, view = this.o.height, first = Math.max(0, Math.floor(this.top / H) - 3), last = Math.min(rows.length, Math.ceil((this.top + view) / H) + 3);
    const slice = rows.slice(first, last);
    this.names.style.height = total + 'px';
    this.plotBox.style.height = total + 'px';
    const W = this.plotW;
    this.plot.setAttribute('width', String(W)); this.plot.setAttribute('height', String(total)); this.axis.setAttribute('width', String(W));
    this.names.textContent = '';
    slice.forEach((r, i) => this.names.appendChild(this.nameRow(r, first + i, rows.length)));
    if (had) { const el = Array.prototype.find.call(this.names.children, (x) => x.getAttribute('data-id') === had); if (el) { el.focus({ preventScroll: true }); } }
    const L = m.layout(slice, W, first);
    this.plot.textContent = '';
    this.drawAxis(L, total);
    slice.forEach((r, i) => { if (r.span.id === this.selected) { this.plot.appendChild(svg(d, 'rect', { class: 'ds-sel', x: 0, y: (first + i) * H, width: W, height: H })); } });
    if (m.mode === 'gantt') { L.links.forEach((k) => this.plot.appendChild(svg(d, 'path', { class: 'ds-link', d: this.linkPath(k, H) }))); }
    L.bars.forEach((b) => this.bar(b, rows[b.row]));
    if (L.cutX !== null && L.cutX >= 0 && L.cutX <= W) { this.plot.appendChild(svg(d, 'line', { class: 'ds-cut', x1: L.cutX, x2: L.cutX, y1: 0, y2: total })); }
  }

  /** @private */
  linkPath(k, H) {
    const y1 = k.y1 * H + H / 2, y2 = k.y2 * H + H / 2, mid = Math.max(k.x1 + 6, (k.x1 + k.x2) / 2);
    return 'M' + k.x1 + ' ' + y1 + ' H' + mid + ' V' + y2 + ' H' + k.x2;
  }

  /** @private gridlines and the tick labels in the header */
  drawAxis(L, total) {
    const d = this.doc, ticks = axisTicks(L.t0, L.t1, Math.max(3, Math.floor(this.plotW / 110)));
    this.axis.textContent = '';
    ticks.forEach((t) => {
      const x = (t - L.t0) * (this.plotW / (L.t1 - L.t0 || 1));
      this.plot.appendChild(svg(d, 'line', { class: 'ds-tick', x1: x, x2: x, y1: 0, y2: total }));
      this.axis.appendChild(svg(d, 'text', { class: 'ds-tl', x: x + 3, y: 17 }, [this.timeText(t)]));
      this.axis.appendChild(svg(d, 'line', { class: 'ds-tick', x1: x, x2: x, y1: 20, y2: 26 }));
    });
    if (L.cutX !== null && L.cutX >= 0 && L.cutX <= this.plotW) { this.axis.appendChild(svg(d, 'text', { class: 'ds-cuttext', x: Math.min(L.cutX + 3, this.plotW - 70), y: 9 }, ['cut ' + this.timeText(this.model.cut)])); }
  }

  /** @private one bar with its markers */
  bar(b, row) {
    const s = row.span;
    drawSpanBar(this.doc, this.plot, b, { rowH: this.rowH, id: s.id, selected: s.id === this.selected, title: this.barTitle(s), timeText: (t) => this.timeText(t), onClick: () => this.select(s.id) });
  }

  /** @private the tooltip and text of a bar (a restricted label reads "Restricted") */
  barTitle(s) {
    const label = isMasked(s.label) ? maskText(s.label) : String(s.label);
    return label + ': ' + this.timeText(s.start) + ' to ' + (s.open ? 'now (open)' : this.timeText(s.end)) + ', ' + this.fmtTime(this.model.duration(s)) + (s.status ? ', ' + s.status : '');
  }

  /** @private one name row of the treegrid */
  nameRow(r, i, count) {
    const d = this.doc, s = r.span, m = this.model, H = this.rowH, id = s.id;
    const tree = m.mode !== 'timeline';
    const row = h(d, 'div', { cls: 'ds-row' + (id === this.selected ? ' ds-on' : ''), attrs: { role: 'row', 'aria-rowindex': i + 2, 'aria-level': tree ? r.depth + 1 : null, 'aria-posinset': null,
      'aria-expanded': tree && r.kids ? String(r.open) : null, 'aria-selected': String(id === this.selected), tabindex: (this.focused || (this.rows[0] && this.rows[0].span.id)) === id ? '0' : '-1', 'data-id': id } });
    row.style.top = (i * H) + 'px';
    const cell = h(d, 'span', { cls: 'ds-cell ds-nm', attrs: { role: 'gridcell' } });
    cell.style.paddingInlineStart = (tree ? r.depth * 14 : 0) + 'px';
    cell.appendChild(h(d, 'span', { cls: 'ds-tog', text: tree && r.kids ? (r.open ? '▾' : '▸') : '', attrs: { 'data-tog': tree && r.kids ? '1' : null, 'aria-hidden': 'true' } }));
    const lab = h(d, 'span', { cls: 'ds-lab' });
    this.put(lab, s.label, { compact: true });
    cell.appendChild(lab);
    if (s.kind) { cell.appendChild(h(d, 'span', { cls: 'ds-kind', text: s.kind })); }
    row.appendChild(cell);
    m.measures.forEach((x) => {
      const f = m.figure(id, x.field), c = h(d, 'span', { cls: 'ds-cell ds-fig', attrs: { role: 'gridcell' } });
      if (isMasked(f.value)) { c.appendChild(maskChip(d, f.value, { compact: true })); } else if (f.value !== null && f.value !== undefined) { c.textContent = x.format ? x.format(f.value) : String(f.value); } else if (x.additive === false) { c.textContent = '–'; }
      row.appendChild(c);
    });
    return row;
  }

  /** @private */
  rowClick(e) {
    const row = e.target.closest ? e.target.closest('.ds-row') : null;
    if (!row) { return; }
    const id = row.getAttribute('data-id');
    if (e.target.closest && e.target.closest('[data-tog]')) { this.toggle(id); } else { this.select(id); }
  }

  /** Opens or closes a span. @param {string} id @param {boolean} [open] @returns {void} */
  toggle(id, open) {
    const was = this.model.isOpen(id), now = this.model.toggle(id, open);
    if (now !== was) { this.emit('openChanged', { id: id, open: now }); }
  }

  /** Selects a span (null: none) and says it. @param {?string} id @param {{silent: boolean}} [o] @returns {void} */
  select(id, o) {
    const s = id ? this.model.span(id) : null;
    this.selected = s ? s.id : null;
    if (s) { this.focused = s.id; this.model.reveal(s.id); }
    this.draw();
    if (s && !(o && o.silent)) { announce(this.barTitle(s), { document: this.doc }); this.emit('select', { id: s.id, span: s }); }
  }

  /** @private the keys of the treegrid */
  key(e) {
    const row = e.target.closest ? e.target.closest('.ds-row') : null, rows = this.rows || [];
    if (!row) { return; }
    const id = row.getAttribute('data-id'), i = rows.findIndex((r) => r.span.id === id), r = rows[i], m = this.model;
    const go = (j) => { j = Math.max(0, Math.min(rows.length - 1, j)); this.focusRow(rows[j].span.id); e.preventDefault(); };
    switch (e.key) {
      case 'ArrowDown': go(i + 1); break;
      case 'ArrowUp': go(i - 1); break;
      case 'Home': go(0); break;
      case 'End': go(rows.length - 1); break;
      case 'ArrowRight': if (m.mode !== 'timeline' && r.kids && !r.open) { this.toggle(id, true); } else if (r.open) { go(i + 1); } e.preventDefault(); break;
      case 'ArrowLeft': if (r.open) { this.toggle(id, false); } else if (r.span.parent && m.mode !== 'timeline') { const p = rows.findIndex((x) => x.span.id === r.span.parent); if (p >= 0) { go(p); } } e.preventDefault(); break;
      case 'Enter': case ' ': this.select(id); e.preventDefault(); break;
      case '+': case '=': this.zoom(1.5); e.preventDefault(); break;
      case '-': this.zoom(1 / 1.5); e.preventDefault(); break;
      case 'c': this.setCut(r.span.start); e.preventDefault(); break;
      case 'x': this.setCut(null); e.preventDefault(); break;
      default: break;
    }
    if (e.shiftKey && (e.key === 'PageUp' || e.key === 'PageDown')) { this.pan(e.key === 'PageUp' ? -0.25 : 0.25); e.preventDefault(); }
  }

  /** @private moves focus to a row, scrolling it into view */
  focusRow(id) {
    this.focused = id;
    const i = this.rows.findIndex((r) => r.span.id === id), H = this.rowH;
    if (i * H < this.scroll.scrollTop) { this.scroll.scrollTop = i * H; } else if ((i + 1) * H > this.scroll.scrollTop + this.o.height - 26) { this.scroll.scrollTop = (i + 1) * H - this.o.height + 26; }
    this.top = this.scroll.scrollTop;
    this.drawRows();
    const el = Array.prototype.find.call(this.names.children, (x) => x.getAttribute('data-id') === id);
    if (el) { el.focus(); }
  }

  /** @private a drag on the axis pans; a click on its background puts the cut line */
  drag(e) {
    if (e.button !== 0 || (e.target.closest && e.target.closest('.ds-b'))) { return; }
    const x0 = e.clientX, win = this.model.window(), k = (win[1] - win[0]) / this.plotW;
    let moved = false;
    const move = (ev) => { const dx = ev.clientX - x0; if (Math.abs(dx) > 3) { moved = true; } if (moved && this.model.win) { this.model.win = [win[0] - dx * k, win[1] - dx * k]; this.model.changed({ window: true }); } };
    const up = (ev) => {
      this.win.removeEventListener('pointermove', move); this.win.removeEventListener('pointerup', up);
      if (!moved) { this.setCut(this.model.timeAt(this.px(ev), this.plotW)); } else { this.emit('windowChanged', this.windowDetail()); }
    };
    this.win.addEventListener('pointermove', move); this.win.addEventListener('pointerup', up);
  }

  /** Changes the mode. @param {('tree'|'gantt'|'timeline')} mode @returns {void} */
  setMode(mode) {
    if (this.model.setMode(mode) === mode) {
      this.root.querySelectorAll('[data-mode]').forEach((b) => { if (b.tagName === 'BUTTON') { b.setAttribute('aria-pressed', String(b.getAttribute('data-mode') === mode)); } });
      this.emit('modeChanged', { mode: mode });
    }
  }

  /** @private */
  windowDetail() { const w = this.model.window(); return { start: w[0], end: w[1], all: !this.model.win }; }

  /** Zooms about the middle or a time. @param {number} factor @param {number} [about] @returns {void} */
  zoom(factor, about) { this.model.zoom(factor, about); this.emit('windowChanged', this.windowDetail()); announce(tx('Showing {x} to {x2}', { x: this.timeText(this.model.window()[0]), x2: this.timeText(this.model.window()[1]) }), { document: this.doc }); }

  /** Pans by a fraction of the window (negative: earlier). @param {number} fraction @returns {void} */
  pan(fraction) { const w = this.model.window(); if (!this.model.win) { this.model.zoom(1.0001); } this.model.pan((w[1] - w[0]) * fraction); this.emit('windowChanged', this.windowDetail()); }

  /** Shows all of the time again. @returns {void} */
  reset() { this.model.setWindow(); this.emit('windowChanged', this.windowDetail()); }

  /** Puts the cut line at a time (null: removes it) and says what was running there. @param {?number} t @returns {void} */
  setCut(t) {
    this.model.setCut(t);
    const at = this.model.atCut();
    this.emit('cutChanged', { at: this.model.cut, running: at.map((s) => s.id) });
    this.statusLine();
  }

  /** @private */
  statusLine() {
    const m = this.model;
    this.status.textContent = m.cut === null ? '' : tx('At ') + this.timeText(m.cut) + ' ' + m.atCut().length + tx(' span') + (m.atCut().length === 1 ? tx(' was') : 's were') + tx(' running.');
  }

  /** @private the table alternative, made when opened and kept in step */
  drawAlt() {
    if (!this.altOpen) { return; }
    const d = this.doc, t = this.model.table();
    const cellText = (v) => (isMasked(v) ? maskText(v) : v === null || v === undefined ? '' : String(v));
    const time = (v) => (v === null ? 'open' : this.fmtTime(v));
    const body = t.rows.map((r) => h(d, 'tr', {}, [h(d, 'th', { text: r[0].map(cellText).join(' › '), attrs: { scope: 'row' } }), h(d, 'td', { text: r[1] }), h(d, 'td', { cls: 'dt-n', text: time(r[2]) }),
      h(d, 'td', { cls: 'dt-n', text: time(r[3]) }), h(d, 'td', { cls: 'dt-n', text: this.fmtTime(r[4]) }), h(d, 'td', { text: r[5] }), h(d, 'td', { text: r[6] }), h(d, 'td', { cls: 'dt-n', text: String(r[7]) })]
      .concat(r.slice(8).map((v) => h(d, 'td', { cls: 'dt-n', text: cellText(v) }))))); 
    const old = this.alt.querySelector('table');
    if (old) { old.remove(); }
    this.alt.appendChild(h(d, 'table', { cls: 'dt-alt ds-table' }, [h(d, 'caption', { text: tx('Every span, its times as offsets from the first start') }),
      h(d, 'thead', {}, [h(d, 'tr', {}, t.head.map((x) => h(d, 'th', { text: x, attrs: { scope: 'col' } })))]), h(d, 'tbody', {}, body)]));
  }

  /** Adds, updates and removes spans (a live trace). @param {{add: Array, update: Array, remove: string[]}} t @returns {Object} */
  applyTransaction(t) { return this.model.applyTransaction(t); }

  /** Stops the clock and the watchers and empties the host. @returns {void} */
  destroy() {
    if (this.timer) { this.win.clearInterval(this.timer); }
    if (this.ro) { this.ro.disconnect(); }
    if (this.offModel) { this.offModel(); }
    this.host.textContent = '';
  }
}

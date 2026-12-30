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
/* Run compare, drawn: one scroller holding, side by side, the names with the change of each pair, the waterfall of run A, the waterfall of run B (the
   bars of the spans component, on one shared axis and one window) and the figures' deltas; so the two waterfalls scroll as one. A change is told by its
   tone (a band across the row, the bar's tone), its mark and its word. Toolbar: changes only, previous and next change, zoom, the legend with counts.
   Keys on a row: arrows and Home/End walk, ] or n next change, [ or p previous change, c changes only, + and - zoom, Shift+PageUp/PageDown pan,
   Enter selects. The table of pairs under the drawing is the text alternative. Tokens only; heights and positions go through CSSOM. */
import { h, buttonEl, announce, EventBus, tx } from '../../drishti-kernel/src/drishti_index.js';
import { formatDuration, isMasked, maskChip, maskText } from '../../drishti-values/src/drishti_index.js';
import { DENSITIES } from '../../drishti-visual/src/drishti_index.js';
import { svg } from '../../drishti-tree-core/src/drishti_index.js';
import { axisTicks, drawSpanBar, SPAN_ROW_HEIGHTS } from '../../drishti-tree-spans/src/drishti_index.js';
import { CompareModel, CHANGE_WORDS } from './drishti_compare-model.js';

/** Every event the compare emits (on compare.events, and as drishti:compare-<kebab-name> on its host). */
export const COMPARE_EVENTS = Object.freeze(['select', 'changesOnlyChanged', 'windowChanged']);

/**
 * The options of the run compare.
 * @typedef {Object} CompareOptions
 * @property {Object[]} a the spans of run A (the rows of the spans component)
 * @property {Object[]} b the spans of run B
 * @property {import('./drishti_compare-model.js').ComparePair[]} [pairs] the matching (default: by id)
 * @property {{a: string, b: string}} [labels] the names of the two runs (default "Run A", "Run B")
 * @property {Object[]} [measures] figures; each shows A, B and its change
 * @property {('comfortable'|'compact'|'terminal')} [density='compact'] how tight the rows are
 * @property {number} [height=360] the rows' viewport in pixels
 * @property {function(): number} [now] the clock open spans grow to
 * @property {Object<string, string>} [tones] status word to tone
 * @property {Object<string, string>} [changeTones] change word to tone
 * @property {number} [tolerance=0] a difference in time no larger than this is no change (when the change is derived)
 * @property {boolean} [changesOnly=false] show only the rows that changed
 * @property {function(number): string} [formatTime] an offset from a run's first start as text
 * @property {string} [label] the name for a screen reader (default "Run compare")
 * @property {boolean} [chrome=true] false: no toolbar
 */

/**
 * Two runs compared: the aligned waterfalls, the changes, the deltas, with the plain JavaScript API every host uses (the web component wraps it).
 */
export class SpansCompare {
  /**
   * @param {HTMLElement} host
   * @param {CompareOptions} options
   */
  constructor(host, options) {
    if (!host || !host.ownerDocument) { throw new Error('compare needs an element to fill'); }
    const o = this.o = Object.assign({ height: 360, label: tx('Run compare'), labels: { a: 'Run A', b: 'Run B' } }, options);
    this.host = host; this.doc = host.ownerDocument; this.win = this.doc.defaultView;
    this.events = new EventBus();
    this.model = new CompareModel({ a: o.a, b: o.b, pairs: o.pairs, measures: o.measures, now: o.now, tones: o.tones, changeTones: o.changeTones, tolerance: o.tolerance, changesOnly: o.changesOnly });
    this.density = DENSITIES.indexOf(o.density) >= 0 ? o.density : 'compact';
    this.rowH = SPAN_ROW_HEIGHTS[this.density];
    this.fmtTime = typeof o.formatTime === 'function' ? o.formatTime : (v) => formatDuration(v);
    this.selected = null; this.focused = null; this.top = 0; this.plotW = 260; this.altOpen = false;
    this.build();
    this.offModel = this.model.onChange(() => { this.draw(); });
    this.watchSize();
    this.draw();
  }

  /** @private */
  emit(name, detail) {
    this.events.emit(name, detail);
    this.host.dispatchEvent(new this.win.CustomEvent('drishti:compare-' + name.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()), { detail: detail || {}, bubbles: true, composed: true }));
  }

  /** @private the fixed parts */
  build() {
    const d = this.doc, o = this.o, m = this.model;
    this.host.textContent = '';
    this.root = h(d, 'div', { cls: 'ds dsc', attrs: { 'data-density': this.density } });
    this.root.style.setProperty('--ds-row', this.rowH + 'px');
    this.root.style.setProperty('--ds-height', o.height + 'px');
    this.root.style.setProperty('--dsc-fig', String(m.measures.length + 1));
    if (o.chrome !== false) { this.root.appendChild(this.toolbar()); }
    this.names = h(d, 'div', { cls: 'ds-names dsc-names', attrs: { role: 'rowgroup' } });
    this.deltas = h(d, 'div', { cls: 'dsc-deltas', attrs: { role: 'rowgroup' } });
    this.plotA = svg(d, 'svg', { class: 'ds-plot dsc-plot', 'aria-hidden': 'true', focusable: 'false' });
    this.plotB = svg(d, 'svg', { class: 'ds-plot dsc-plot', 'aria-hidden': 'true', focusable: 'false' });
    this.axisA = svg(d, 'svg', { class: 'ds-axis', height: 26, 'aria-hidden': 'true', focusable: 'false' });
    this.axisB = svg(d, 'svg', { class: 'ds-axis', height: 26, 'aria-hidden': 'true', focusable: 'false' });
    this.boxA = h(d, 'div', { cls: 'ds-plotbox dsc-box' }, [this.plotA]);
    this.boxB = h(d, 'div', { cls: 'ds-plotbox dsc-box' }, [this.plotB]);
    this.head = h(d, 'div', { cls: 'ds-head dsc-head' }, [
      h(d, 'div', { cls: 'ds-hname dsc-hname', attrs: { role: 'row' } }, [h(d, 'span', { cls: 'ds-hn', text: tx('Span'), attrs: { role: 'columnheader' } }), h(d, 'span', { cls: 'ds-hm', text: tx('Change'), attrs: { role: 'columnheader' } })]),
      h(d, 'div', { cls: 'ds-haxis dsc-haxis' }, [h(d, 'span', { cls: 'dsc-runname', text: o.labels.a }), this.axisA]),
      h(d, 'div', { cls: 'ds-haxis dsc-haxis' }, [h(d, 'span', { cls: 'dsc-runname', text: o.labels.b }), this.axisB]),
      this.deltaHead = h(d, 'div', { cls: 'dsc-hdelta', attrs: { role: 'row' } })]);
    this.scroll = h(d, 'div', { cls: 'ds-scroll' });
    this.scroll.appendChild(this.head);
    this.scroll.appendChild(h(d, 'div', { cls: 'ds-rows dsc-rows' }, [this.names, this.boxA, this.boxB, this.deltas]));
    this.grid = h(d, 'div', { cls: 'ds-grid', attrs: { role: 'grid', 'aria-label': o.label, 'aria-readonly': 'true' } }, [this.scroll]);
    this.root.appendChild(this.grid);
    this.status = h(d, 'p', { cls: 'ds-status', attrs: { 'aria-live': 'polite' } });
    this.root.appendChild(this.status);
    this.alt = h(d, 'details', { cls: 'ds-alt' }, [h(d, 'summary', { text: tx('The pairs as a table') })]);
    this.alt.addEventListener('toggle', () => { this.altOpen = this.alt.open; this.drawAlt(); });
    this.root.appendChild(this.alt);
    this.host.appendChild(this.root);
    this.scroll.addEventListener('scroll', () => { if (this.scroll.scrollTop !== this.top) { this.top = this.scroll.scrollTop; this.drawRows(); } });
    this.names.addEventListener('keydown', (e) => this.key(e));
    this.names.addEventListener('click', (e) => this.rowClick(e));
    this.deltas.addEventListener('click', (e) => this.rowClick(e));
    [this.plotA, this.plotB].forEach((p) => p.addEventListener('wheel', (e) => {
      if (e.ctrlKey || e.metaKey) { e.preventDefault(); const r = p.getBoundingClientRect(); this.model.zoom(e.deltaY < 0 ? 1.25 : 0.8, this.model.timeAt(e.clientX - r.left, this.plotW)); this.emit('windowChanged', this.windowDetail()); }
    }, { passive: false }));
  }

  /** @private */
  toolbar() {
    const d = this.doc, m = this.model;
    const bar = h(d, 'div', { cls: 'ds-tb', attrs: { role: 'toolbar', 'aria-label': tx('Run compare controls') } });
    this.btnOnly = buttonEl(d, { cls: 'dt-btn', text: tx('Changes only'), attrs: { 'data-act': 'changes-only', 'aria-pressed': String(m.changesOnly), title: tx('Show only the pairs that changed') }, on: { click: () => this.setChangesOnly() } });
    bar.appendChild(this.btnOnly);
    const btn = (act, text, title, fn) => bar.appendChild(buttonEl(d, { cls: 'dt-btn', text: text, attrs: { 'data-act': act, title: title, 'aria-label': title }, on: { click: fn } }));
    btn('prev-change', '‹ Change', 'Previous change', () => this.goChange(-1));
    btn('next-change', 'Change ›', 'Next change', () => this.goChange(1));
    btn('zoom-in', '+', 'Zoom in', () => this.zoom(1.5));
    btn('zoom-out', '−', 'Zoom out', () => this.zoom(1 / 1.5));
    btn('reset', 'All', 'Show all of the time', () => this.reset());
    this.legend = h(d, 'span', { cls: 'dsc-legend', attrs: { role: 'group', 'aria-label': tx('Changes') } });
    bar.appendChild(h(d, 'span', { cls: 'dt-sp' }));
    bar.appendChild(this.legend);
    this.lbl = h(d, 'span', { cls: 'dt-lbl' });
    bar.appendChild(this.lbl);
    return bar;
  }

  /** @private keeps the axes as wide as their boxes */
  watchSize() {
    const w = this.win;
    if (w.ResizeObserver) { this.ro = new w.ResizeObserver(() => { const n = Math.floor(this.boxA.clientWidth); if (n > 40 && n !== this.plotW) { this.plotW = n; this.draw(); } }); this.ro.observe(this.boxA); }
  }

  /** The text of an offset on an axis. @param {number} t @returns {string} */
  timeText(t) { return this.fmtTime(t); }

  /** @private a change in time as text with its sign */
  signed(v) { return v === null || v === undefined ? '' : (v === 0 ? '0' : (v > 0 ? '+' : '−') + this.fmtTime(Math.abs(v))); }

  /** @private text or the restricted chip, into a node */
  put(el, v, o) { if (isMasked(v)) { el.appendChild(maskChip(this.doc, v, o)); } else { el.appendChild(this.doc.createTextNode(v === null || v === undefined ? '' : String(v))); } return el; }

  /** @private */
  labelText(s) { return s ? (isMasked(s.label) ? maskText(s.label) : String(s.label)) : ''; }

  /** @private the sentence of a row: what changed, in words (a screen reader's and the title's) */
  say(r) {
    const m = this.model, name = this.labelText(r.b || r.a);
    if (!r.a) { return r.word + ': ' + name + ' is only in ' + this.o.labels.b; }
    if (!r.b) { return r.word + ': ' + name + ' is only in ' + this.o.labels.a; }
    return r.word + ': ' + name + ', ' + this.fmtTime(m.A.duration(r.a)) + ' in ' + this.o.labels.a + ', ' + this.fmtTime(m.B.duration(r.b)) + ' in ' + this.o.labels.b + (r.dur ? ', ' + this.signed(r.dur) : '');
  }

  /** @private everything that depends on the model */
  draw() {
    const m = this.model;
    this.rows = m.visible();
    this.root.setAttribute('data-changes-only', String(m.changesOnly));
    this.drawHead();
    this.drawRows();
    this.drawAlt();
    if (this.btnOnly) { this.btnOnly.setAttribute('aria-pressed', String(m.changesOnly)); }
    if (this.lbl) { this.lbl.textContent = this.rows.length + tx(' of ') + m.rows.length + tx(' pairs'); }
    this.drawLegend();
  }

  /** @private the counts of the changes, each with its mark and word */
  drawLegend() {
    if (!this.legend) { return; }
    const d = this.doc, c = this.model.counts();
    this.legend.textContent = '';
    Object.keys(c).forEach((k) => this.legend.appendChild(h(d, 'span', { cls: 'dsc-chip ds-t-' + (this.model.tones[k] || 'muted'), text: (this.model.rows.find((r) => r.change === k) || {}).mark + ' ' + (CHANGE_WORDS[k] || k) + ' ' + c[k] })));
  }

  /** @private the heading of the figures' deltas */
  drawHead() {
    const d = this.doc, m = this.model;
    this.deltaHead.textContent = '';
    this.deltaHead.appendChild(h(d, 'span', { cls: 'ds-hm', text: tx('Duration change'), attrs: { role: 'columnheader' } }));
    m.measures.forEach((x) => this.deltaHead.appendChild(h(d, 'span', { cls: 'ds-hm', text: x.label + tx(' change') + (x.additive === false ? ' ◆' : ''), attrs: { role: 'columnheader' } })));
  }

  /** @private the rows in view: names, deltas and, in each waterfall, the bands, the ticks and the bars */
  drawRows() {
    const d = this.doc, rows = this.rows || this.model.visible(), H = this.rowH;
    const had = this.names.contains(d.activeElement) && d.activeElement.getAttribute ? d.activeElement.getAttribute('data-key') : null;
    if (had && !this.moving) { this.focused = had; }
    const total = rows.length * H, first = Math.max(0, Math.floor(this.top / H) - 3), last = Math.min(rows.length, Math.ceil((this.top + this.o.height) / H) + 3), slice = rows.slice(first, last), W = this.plotW;
    [this.names, this.deltas, this.boxA, this.boxB].forEach((el) => { el.style.height = total + 'px'; });
    this.names.textContent = ''; this.deltas.textContent = '';
    slice.forEach((r, i) => { this.names.appendChild(this.nameRow(r, first + i)); this.deltas.appendChild(this.deltaRow(r, first + i)); });
    if (had) { const el = Array.prototype.find.call(this.names.children, (x) => x.getAttribute('data-key') === had); if (el) { el.focus({ preventScroll: true }); } }
    const [t0, t1] = this.model.window(), ticks = axisTicks(t0, t1, Math.max(2, Math.floor(W / 90)));
    [['a', this.plotA, this.axisA], ['b', this.plotB, this.axisB]].forEach((side) => {
      const plot = side[1], axis = side[2];
      plot.setAttribute('width', String(W)); plot.setAttribute('height', String(total)); axis.setAttribute('width', String(W));
      plot.textContent = ''; axis.textContent = '';
      slice.forEach((r, i) => { if (r.change !== 'same') { plot.appendChild(svg(d, 'rect', { class: 'dsc-band dsc-tone-' + r.tone, x: 0, y: (first + i) * H, width: W, height: H })); } });
      ticks.forEach((t) => {
        const x = (t - t0) * (W / (t1 - t0 || 1));
        plot.appendChild(svg(d, 'line', { class: 'ds-tick', x1: x, x2: x, y1: 0, y2: total }));
        axis.appendChild(svg(d, 'text', { class: 'ds-tl', x: x + 3, y: 17 }, [this.timeText(t)]));
        axis.appendChild(svg(d, 'line', { class: 'ds-tick', x1: x, x2: x, y1: 20, y2: 26 }));
      });
      slice.forEach((r, i) => {
        const y = first + i, s = r[side[0]];
        if (r.key === this.selected) { plot.appendChild(svg(d, 'rect', { class: 'ds-sel', x: 0, y: y * H, width: W, height: H })); }
        if (!s) { plot.appendChild(svg(d, 'text', { class: 'dsc-none', x: 8, y: y * H + H / 2 + 4 }, ['not in this run'])); return; }
        const b = this.model.bar(r, side[0], W, y);
        if (b) { drawSpanBar(d, plot, b, { rowH: H, id: r.key, tone: r.change === 'same' ? undefined : r.tone, selected: r.key === this.selected, title: this.barTitle(r, s, side[0]), timeText: (t) => this.timeText(t), onClick: () => this.select(r.key) }); }
      });
    });
  }

  /** @private the tooltip of a bar */
  barTitle(r, s, side) {
    const m = side === 'a' ? this.model.A : this.model.B;
    return this.labelText(s) + ' in ' + this.o.labels[side] + ': ' + this.timeText(s.start) + ' to ' + (s.open ? 'now (open)' : this.timeText(s.end)) + ', ' + this.fmtTime(m.duration(s)) + (s.status ? ', ' + s.status : '') + '. ' + r.word + '.';
  }

  /** @private one name row: the label (indented), the change's mark and word */
  nameRow(r, i) {
    const d = this.doc, H = this.rowH;
    const row = h(d, 'div', { cls: 'ds-row dsc-row dsc-c-' + r.tone + (r.key === this.selected ? ' ds-on' : ''), attrs: { role: 'row', 'aria-rowindex': i + 2, 'aria-selected': String(r.key === this.selected),
      'aria-label': this.say(r), tabindex: (this.focused || (this.rows[0] && this.rows[0].key)) === r.key ? '0' : '-1', 'data-key': r.key, 'data-change': r.change } });
    row.style.top = (i * H) + 'px';
    const cell = h(d, 'span', { cls: 'ds-cell ds-nm', attrs: { role: 'gridcell' } });
    cell.style.paddingInlineStart = (r.depth * 14) + 'px';
    const lab = h(d, 'span', { cls: 'ds-lab' });
    this.put(lab, (r.b || r.a).label, { compact: true });
    cell.appendChild(lab);
    if ((r.b || r.a).kind) { cell.appendChild(h(d, 'span', { cls: 'ds-kind', text: (r.b || r.a).kind })); }
    row.appendChild(cell);
    row.appendChild(h(d, 'span', { cls: 'ds-cell dsc-change ds-t-' + r.tone, attrs: { role: 'gridcell' } }, [h(d, 'span', { cls: 'dsc-mark', text: r.mark, attrs: { 'aria-hidden': 'true' } }), h(d, 'span', { text: r.word })]));
    return row;
  }

  /** @private one row of deltas: the change in duration and in each figure (A to B) */
  deltaRow(r, i) {
    const d = this.doc, H = this.rowH;
    const row = h(d, 'div', { cls: 'ds-row dsc-drow dsc-c-' + r.tone + (r.key === this.selected ? ' ds-on' : ''), attrs: { role: 'row', 'data-key': r.key } });
    row.style.top = (i * H) + 'px';
    row.appendChild(h(d, 'span', { cls: 'ds-cell ds-fig', text: this.signed(r.dur), attrs: { role: 'gridcell' } }));
    r.figures.forEach((f) => {
      const c = h(d, 'span', { cls: 'ds-cell ds-fig', attrs: { role: 'gridcell', title: f.label + ': ' + this.figText(f.a) + ' to ' + this.figText(f.b) } });
      if (isMasked(f.delta)) { c.appendChild(maskChip(d, f.delta, { compact: true })); } else if (typeof f.delta === 'number') { c.textContent = (f.delta > 0 ? '+' : f.delta < 0 ? '−' : '') + String(Math.abs(f.delta)); }
      row.appendChild(c);
    });
    return row;
  }

  /** @private a figure as text */
  figText(v) { return v === null || v === undefined ? 'none' : isMasked(v) ? maskText(v) : String(v); }

  /** @private */
  rowClick(e) { const row = e.target.closest ? e.target.closest('[data-key]') : null; if (row) { this.select(row.getAttribute('data-key')); } }

  /** Selects a pair (null: none) and says it. @param {?string} key @param {{silent: boolean}} [o] @returns {void} */
  select(key, o) {
    const r = key ? this.model.row(key) : null;
    this.selected = r ? r.key : null;
    if (r) { this.focused = r.key; }
    this.draw();
    if (r && !(o && o.silent)) { announce(this.say(r), { document: this.doc }); this.emit('select', { key: r.key, a: r.a, b: r.b, change: r.change }); }
  }

  /** Turns "changes only" on or off. @param {boolean} [on] default: toggles @returns {boolean} the state now */
  setChangesOnly(on) {
    const was = this.model.changesOnly, now = this.model.setChangesOnly(on);
    if (now !== was) { this.emit('changesOnlyChanged', { changesOnly: now }); announce(now ? tx('Showing only the ') + this.model.changes().length + ' pairs that changed' : tx('Showing all ') + this.model.rows.length + tx(' pairs'), { document: this.doc }); }
    return now;
  }

  /**
   * Moves focus to the next (dir 1) or previous (dir -1) change from the row in focus; says so when there is none.
   * @param {number} dir @returns {?Object} the row, or null
   */
  goChange(dir) {
    const r = this.model.step(this.focused, dir);
    if (!r) { announce(dir > 0 ? tx('No later change') : tx('No earlier change'), { document: this.doc }); this.status.textContent = dir > 0 ? tx('No later change.') : tx('No earlier change.'); return null; }
    this.status.textContent = this.say(r);
    this.focusRow(r.key);
    return r;
  }

  /** @private the keys of the grid */
  key(e) {
    const row = e.target.closest ? e.target.closest('.dsc-row') : null, rows = this.rows || [];
    if (!row) { return; }
    const key = row.getAttribute('data-key'), i = rows.findIndex((r) => r.key === key);
    const go = (j) => { j = Math.max(0, Math.min(rows.length - 1, j)); this.focusRow(rows[j].key); e.preventDefault(); };
    switch (e.key) {
      case 'ArrowDown': go(i + 1); break;
      case 'ArrowUp': go(i - 1); break;
      case 'Home': go(0); break;
      case 'End': go(rows.length - 1); break;
      case ']': case 'n': this.goChange(1); e.preventDefault(); break;
      case '[': case 'p': this.goChange(-1); e.preventDefault(); break;
      case 'c': this.setChangesOnly(); e.preventDefault(); break;
      case 'Enter': case ' ': this.select(key); e.preventDefault(); break;
      case '+': case '=': this.zoom(1.5); e.preventDefault(); break;
      case '-': this.zoom(1 / 1.5); e.preventDefault(); break;
      default: break;
    }
    if (e.shiftKey && (e.key === 'PageUp' || e.key === 'PageDown')) { this.pan(e.key === 'PageUp' ? -0.25 : 0.25); e.preventDefault(); }
  }

  /** @private moves focus to a row, scrolling it into view (a row hidden by the filter is not there to focus) */
  focusRow(key) {
    this.focused = key;
    const i = this.rows.findIndex((r) => r.key === key), H = this.rowH;
    if (i < 0) { return; }
    if (i * H < this.scroll.scrollTop) { this.scroll.scrollTop = i * H; } else if ((i + 1) * H > this.scroll.scrollTop + this.o.height - 26) { this.scroll.scrollTop = (i + 1) * H - this.o.height + 26; }
    this.top = this.scroll.scrollTop;
    this.moving = true;                                   // the redraw keeps the focus where it is going, not where it was
    this.drawRows();
    this.moving = false;
    const el = Array.prototype.find.call(this.names.children, (x) => x.getAttribute('data-key') === key);
    if (el) { el.focus(); }
  }

  /** @private */
  windowDetail() { const w = this.model.window(); return { start: w[0], end: w[1], all: !this.model.axis.win }; }

  /** Zooms both waterfalls about the middle or a time. @param {number} factor @param {number} [about] @returns {void} */
  zoom(factor, about) { this.model.zoom(factor, about); this.emit('windowChanged', this.windowDetail()); announce(tx('Showing {x} to {x2}', { x: this.timeText(this.model.window()[0]), x2: this.timeText(this.model.window()[1]) }), { document: this.doc }); }

  /** Moves both waterfalls by a fraction of the window (negative: earlier). @param {number} fraction @returns {void} */
  pan(fraction) { const w = this.model.window(); if (!this.model.axis.win) { this.model.zoom(1.0001); } this.model.pan((w[1] - w[0]) * fraction); this.emit('windowChanged', this.windowDetail()); }

  /** Shows all of the time again. @returns {void} */
  reset() { this.model.setWindow(); this.emit('windowChanged', this.windowDetail()); }

  /** @private the table alternative, made when opened and kept in step */
  drawAlt() {
    if (!this.altOpen) { return; }
    const d = this.doc, t = this.model.table();
    const text = (v) => (isMasked(v) ? maskText(v) : v === null || v === undefined ? '' : String(v));
    const time = (v) => (v === null || v === undefined || (typeof v === 'number' && !isFinite(v)) ? 'open' : this.fmtTime(v));
    const body = t.rows.map((r) => h(d, 'tr', {}, [h(d, 'th', { text: text(r[0]), attrs: { scope: 'row' } }), h(d, 'td', { text: text(r[1]) }), h(d, 'td', { text: r[2] }),
      h(d, 'td', { cls: 'dt-n', text: r[3] === null ? '' : this.fmtTime(r[3]) }), h(d, 'td', { cls: 'dt-n', text: r[4] === null ? '' : this.fmtTime(r[4]) }),
      h(d, 'td', { cls: 'dt-n', text: r[5] === null ? '' : time(r[5]) }), h(d, 'td', { cls: 'dt-n', text: r[6] === null ? '' : time(r[6]) }), h(d, 'td', { cls: 'dt-n', text: this.signed(r[7]) }),
      h(d, 'td', { text: r[8] }), h(d, 'td', { text: r[9] })].concat(r.slice(10).map((v) => h(d, 'td', { cls: 'dt-n', text: text(v) })))));
    const old = this.alt.querySelector('table');
    if (old) { old.remove(); }
    this.alt.appendChild(h(d, 'table', { cls: 'dt-alt ds-table' }, [h(d, 'caption', { text: tx('Every pair: the span in each run, its change, times as offsets from the run\'s first start') }),
      h(d, 'thead', {}, [h(d, 'tr', {}, t.head.map((x) => h(d, 'th', { text: x, attrs: { scope: 'col' } })))]), h(d, 'tbody', {}, body)]));
  }

  /** Stops the watchers and empties the host. @returns {void} */
  destroy() {
    if (this.ro) { this.ro.disconnect(); }
    if (this.offModel) { this.offModel(); }
    this.host.textContent = '';
  }
}

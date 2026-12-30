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
/* Sequence, drawn: a sticky head of lifelines (a group's head is a button that folds it), a sticky gutter of time (or step numbers), an
   SVG body of lifelines, activation bars and arrows (the line style and the end glyph say the status, never the colour alone), and over
   it a list of the events in time order, each a focusable item that carries the words of its arrow. Only the lifelines and rows in view
   are made (a virtual window in both directions), so 500 participants and 20,000 events are a screenful of nodes. A live feed is applied
   at most every live.throttleMs; a reader at the bottom follows it, any other reader gets an "N new" button and no jump. The events as
   a table sit behind a toolbar toggle. Colours are tokens (classes in drishti_tree-sequence.css), positions go through CSSOM. */
import { h, buttonEl, announce, EventBus, tx } from '../../drishti-kernel/src/drishti_index.js';
import { isMasked, maskChip, maskText } from '../../drishti-values/src/drishti_index.js';
import { DENSITIES } from '../../drishti-visual/src/drishti_index.js';
import { svg } from '../../drishti-tree-core/src/drishti_index.js';
import { SequenceModel } from './drishti_sequence-model.js';

const ROW = { comfortable: 48, compact: 40, terminal: 32 };
const COL = { comfortable: 150, compact: 132, terminal: 112 };
const GUTTER = 64, HEAD = 44;

/** The class a sequence diagram is: see SequenceOptions for what it takes. */
export class Sequence {
  /**
   * @param {HTMLElement} host the element it fills
   * @param {import('./drishti_sequence.js').SequenceOptions} options
   */
  constructor(host, options) {
    if (!host || !host.ownerDocument) { throw new Error('sequence needs an element to fill'); }
    const o = this.o = Object.assign({ height: 420, label: tx('Sequence diagram') }, options), live = Object.assign({ throttleMs: 200 }, o.live || {});
    this.host = host; this.doc = host.ownerDocument; this.win = this.doc.defaultView;
    this.events = new EventBus();
    this.model = new SequenceModel(o);
    this.density = DENSITIES.indexOf(o.density) >= 0 ? o.density : 'compact';
    const coarse = !!(this.win.matchMedia && this.win.matchMedia('(pointer: coarse)').matches);
    this.rowH = Math.max(ROW[this.density], coarse ? 44 : 0); this.colW = COL[this.density];
    this.throttle = live.throttleMs; this.queue = null; this.lastFlush = 0; this.timer = 0; this.newCount = 0;
    this.focused = null; this.top = 0; this.left = 0; this.viewW = 800; this.altOpen = false;
    this.build();
    this.offModel = this.model.onChange(() => this.draw());
    if (this.win.ResizeObserver) { this.ro = new this.win.ResizeObserver(() => { const w = Math.floor(this.scroll.clientWidth); if (w > 40 && w !== this.viewW) { this.viewW = w; this.drawRows(); } }); this.ro.observe(this.scroll); }
    this.draw();
  }

  /** Listens to an event of SEQUENCE_EVENTS. @param {string} name @param {function(Object): void} fn @returns {function(): void} stops it */
  on(name, fn) { return this.events.on(name, fn); }

  /** @private */
  emit(name, detail) {
    this.events.emit(name, detail);
    this.host.dispatchEvent(new this.win.CustomEvent('drishti:sequence-' + name.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()), { detail: detail || {}, bubbles: true, composed: true }));
  }

  /** @private */
  build() {
    const d = this.doc, o = this.o;
    this.host.textContent = '';
    this.root = h(d, 'div', { cls: 'dq', attrs: { 'data-density': this.density, 'data-axis': this.model.axis } });
    this.root.style.setProperty('--dq-height', o.height + 'px');
    this.root.style.setProperty('--dq-gutter', GUTTER + 'px');
    this.root.style.setProperty('--dq-head', HEAD + 'px');
    this.root.appendChild(this.toolbar());
    this.heads = h(d, 'div', { cls: 'dq-heads', attrs: { role: 'presentation' } });
    this.gutter = h(d, 'div', { cls: 'dq-gutter', attrs: { 'aria-hidden': 'true' } });
    this.plot = svg(d, 'svg', { class: 'dq-plot', 'aria-hidden': 'true', focusable: 'false' });
    this.list = h(d, 'div', { cls: 'dq-list', attrs: { role: 'list', 'aria-label': o.label } });
    this.body = h(d, 'div', { cls: 'dq-body' }, [this.plot, this.list]);
    const head = h(d, 'div', { cls: 'dq-head' }, [h(d, 'div', { cls: 'dq-corner', attrs: { 'aria-hidden': 'true' } }), this.heads]);
    const main = h(d, 'div', { cls: 'dq-main' }, [this.gutter, this.body]);
    this.inner = h(d, 'div', { cls: 'dq-inner' }, [head, main]);
    this.scroll = h(d, 'div', { cls: 'dq-scroll' }, [this.inner]);
    this.fresh = buttonEl(d, { cls: 'dt-btn dq-new', attrs: { hidden: '' }, on: { click: () => { this.toBottom(); this.newCount = 0; this.showNew(); } } });
    this.root.appendChild(h(d, 'div', { cls: 'dq-frame' }, [this.scroll, this.fresh]));
    this.status = h(d, 'p', { cls: 'dq-status', attrs: { role: 'status' } });
    this.alt = h(d, 'div', { cls: 'dq-alt', attrs: { hidden: '' } });
    this.root.appendChild(this.status); this.root.appendChild(this.alt);
    this.host.appendChild(this.root);
    this.scroll.addEventListener('scroll', () => { if (this.scroll.scrollTop !== this.top || this.scroll.scrollLeft !== this.left) { this.top = this.scroll.scrollTop; this.left = this.scroll.scrollLeft; this.drawRows(); } });
    this.list.addEventListener('keydown', (e) => this.key(e));
    this.list.addEventListener('click', (e) => { const it = e.target.closest ? e.target.closest('.dq-ev') : null; if (it) { this.focused = it.getAttribute('data-id'); this.select(this.focused); } });
  }

  /** @private */
  toolbar() {
    const d = this.doc, m = this.model;
    const bar = h(d, 'div', { cls: 'dq-tb', attrs: { role: 'toolbar', 'aria-label': tx('Sequence controls') } });
    const seg = h(d, 'div', { cls: 'dt-seg', attrs: { role: 'group', 'aria-label': tx('Axis') } });
    [['ordinal', 'Steps'], ['time', 'Time']].forEach((a) => seg.appendChild(buttonEl(d, { text: a[1], attrs: { 'data-axis': a[0], 'aria-pressed': String(m.axis === a[0]) }, on: { click: () => this.setAxis(a[0]) } })));
    bar.appendChild(seg);
    if (m.groups().length) {
      bar.appendChild(buttonEl(d, { cls: 'dt-btn', text: tx('Fold groups'), attrs: { 'data-act': 'fold' }, on: { click: () => { const all = m.groups().every((g) => m.isFolded(g)); m.groups().forEach((g) => this.foldGroup(g, !all)); } } }));
    }
    const act = (key, text, title, fn) => bar.appendChild(buttonEl(d, { cls: 'dt-btn', text: text, attrs: { 'data-act': key, title: title, 'aria-label': title }, on: { click: fn } }));
    act('zoom-in', '+', 'Zoom in', () => this.zoom(1.5)); act('zoom-out', '−', 'Zoom out', () => this.zoom(1 / 1.5)); act('reset', 'All', 'Show the first scale again', () => this.reset());
    this.tableBtn = buttonEl(d, { cls: 'dt-btn', text: tx('Table'), attrs: { 'data-act': 'table', 'aria-pressed': 'false', title: tx('The events as a table') }, on: { click: () => this.toggleTable() } });
    bar.appendChild(h(d, 'span', { cls: 'dt-sp' })); bar.appendChild(this.tableBtn);
    return bar;
  }

  /** The text of a time on the gutter and in the words of an arrow. @param {number} t @returns {string} */
  timeText(t) {
    if (typeof this.o.formatTime === 'function') { return this.o.formatTime(t); }
    if (this.o.unit) { return Math.round(t * 1000) / 1000 + ' ' + this.o.unit; }
    return t > 1e11 && t < 1e14 ? new Date(t).toISOString().slice(11, 23) : String(Math.round(t * 1000) / 1000);
  }

  /** @private text or the restricted chip, into a node */
  put(el, v, o) { if (isMasked(v)) { el.appendChild(maskChip(this.doc, v, o)); } else { el.appendChild(this.doc.createTextNode(v === null || v === undefined ? '' : String(v))); } return el; }

  /** @private everything that depends on the model */
  draw() {
    const m = this.model;
    this.root.setAttribute('data-axis', m.axis);
    this.root.querySelectorAll('.dt-seg [data-axis]').forEach((b) => b.setAttribute('aria-pressed', String(b.getAttribute('data-axis') === m.axis)));
    this.inner.style.width = (GUTTER + m.width(this.colW)) + 'px';
    this.body.style.height = m.height(this.rowH) + 'px';
    this.body.style.width = m.width(this.colW) + 'px';
    this.drawRows();
    this.drawAlt();
    const crit = m.criticalSet.size, bad = m.problems.length;
    this.status.textContent = m.sorted.length + tx(' events, ') + m.lives.length + tx(' lifelines') + (crit ? ', ' + crit + ' critical' : '') + (bad ? ', ' + bad + ' with a problem' : '') + '.';
  }

  /** @private the lifelines, rows, bars, gutter and list in view */
  drawRows() {
    const d = this.doc, m = this.model, H = this.rowH * m.scale;
    const had = this.list.contains(d.activeElement) && d.activeElement.getAttribute ? d.activeElement.getAttribute('data-id') : null;
    const hadHead = this.heads.contains(d.activeElement) ? d.activeElement.getAttribute('data-life') : null;
    if (had) { this.focused = had; }
    const W = m.width(this.colW), total = m.height(this.rowH);
    const L = m.layout({ top: this.top, height: this.o.height, rowH: this.rowH, colW: this.colW, left: Math.max(0, this.left), width: this.viewW });
    this.plot.setAttribute('width', String(W)); this.plot.setAttribute('height', String(total));
    this.plot.textContent = ''; this.heads.textContent = ''; this.gutter.textContent = ''; this.list.textContent = '';
    this.heads.style.width = W + 'px'; this.gutter.style.height = total + 'px';
    L.lifelines.forEach((l) => {
      this.plot.appendChild(svg(d, 'line', { class: 'dq-life', x1: l.x, x2: l.x, y1: 0, y2: total }));
      this.heads.appendChild(this.head(l));
    });
    L.activations.forEach((a) => this.plot.appendChild(svg(d, 'rect', { class: 'dq-act', x: a.x - 4, y: a.y0, width: 8, height: Math.max(4, a.y1 - a.y0) })));
    L.ticks.forEach((t) => this.gutter.appendChild(h(d, 'span', { cls: 'dq-tick', text: t.t !== undefined ? this.timeText(t.t) : String(t.n), style: { top: t.y + 'px' } })));
    const items = [];
    L.rows.forEach((r) => {
      if (r.selected) { this.plot.appendChild(svg(d, 'rect', { class: 'dq-selbar', x: 0, y: r.y, width: W, height: H })); }
      if (r.broken) { this.gutter.appendChild(h(d, 'span', { cls: 'dq-brk', text: '≈', attrs: { title: tx('The time axis is stretched here so two events never overlap') }, style: { top: r.y + 'px' } })); }
      this.plot.appendChild(this.arrow(r, H));
      items.push(this.item(r, H, W));
    });
    items.forEach((it) => this.list.appendChild(it));
    const tab = this.focused && this.list.querySelector('[data-id="' + this.cssId(this.focused) + '"]');
    const first = tab || this.list.firstChild;
    if (first) { first.setAttribute('tabindex', '0'); }
    if (had) { const el = this.list.querySelector('[data-id="' + this.cssId(had) + '"]'); if (el) { el.focus({ preventScroll: true }); } }
    if (hadHead) { const el = this.heads.querySelector('[data-life="' + this.cssId(hadHead) + '"]'); if (el) { el.focus({ preventScroll: true }); } }
  }

  /** @private an id in an attribute selector */
  cssId(id) { return String(id).replace(/["\\]/g, '\\$&'); }

  /** @private a lifeline's head: a button for a group (fold, unfold), a plain label otherwise */
  head(l) {
    const d = this.doc, left = l.index * this.colW + 2;
    const kids = [];
    const text = h(d, 'span', { cls: 'dq-hl' });
    if (l.group) { text.appendChild(d.createTextNode(l.folded ? '▸ ' : '▾ ')); }
    this.put(text, l.label, { compact: true });
    kids.push(text);
    if (l.folded && l.badge) { kids.push(h(d, 'span', { cls: 'dq-badge', text: String(l.badge), attrs: { title: l.badge + tx(' events inside the group') } })); }
    const labelText = isMasked(l.label) ? maskText(l.label) : String(l.label);
    const style = { left: left + 'px', width: (this.colW - 4) + 'px' };
    if (l.group) {
      return buttonEl(d, { cls: 'dt-btn dq-head-b', attrs: { 'data-life': l.id, 'aria-expanded': String(!l.folded), title: (l.folded ? tx('Unfold ') : tx('Fold ')) + (isMasked(l.group) ? tx('the group') : l.group),
        'aria-label': labelText + (l.folded ? tx(', folded group of ') + this.model.lifeById.get(l.id).members.length : tx(', in group ') + l.group) + ', ' + (l.folded ? 'unfold' : 'fold') }, style: style,
        on: { click: () => this.foldGroup(l.group, !l.folded) } }, kids);
    }
    return h(d, 'div', { cls: 'dq-head-p', attrs: { 'data-life': l.id, tabindex: '-1', role: 'presentation' }, style: style }, kids);
  }

  /** @private the arrow of a row as SVG */
  arrow(r, H) {
    const d = this.doc, y = r.y + Math.round(H * 0.74), g = svg(d, 'g', { class: 'dq-a dq-l-' + r.line + (r.tone ? ' dq-t-' + r.tone : '') + (r.critical ? ' dq-crit' : '') + (r.selected ? ' dq-on' : ''), 'data-id': r.id });
    const title = (isMasked(r.label) ? maskText(r.label) : String(r.label)) + (r.statusLabel ? ' (' + r.statusLabel + ')' : '') + (r.critical ? ', critical' : '');
    g.appendChild(svg(d, 'title', {}, [title]));
    if (r.self) {
      const x = r.fromX, w = 28, hh = Math.min(16, Math.round(H * 0.3));
      g.appendChild(svg(d, 'path', { class: 'dq-line', d: 'M' + x + ' ' + y + ' h' + w + ' v' + hh + ' h-' + (w - 2), fill: 'none' }));
      this.end(g, r, x, y + hh, -1);
      return g;
    }
    const dir = r.toX > r.fromX ? 1 : -1, cut = r.end === 'cross' ? 6 : r.end === 'none' || r.glyph === 'none' ? 0 : r.glyph === 'dot' || r.glyph === 'square' ? 3 : 8;
    g.appendChild(svg(d, 'line', { class: 'dq-line', x1: r.fromX, y1: y, x2: r.toX - dir * cut, y2: y }));
    this.end(g, r, r.toX, y, dir);
    return g;
  }

  /** @private the end of an arrow: the status' cross, none, or the kind's head */
  end(g, r, x, y, dir) {
    const d = this.doc;
    if (r.end === 'none') { return; }
    if (r.end === 'cross') {
      const c = x - dir * 7;
      g.appendChild(svg(d, 'path', { class: 'dq-cross', d: 'M' + (c - 4) + ' ' + (y - 4) + ' l8 8 M' + (c - 4) + ' ' + (y + 4) + ' l8 -8', fill: 'none' }));
      return;
    }
    switch (r.glyph) {
      case 'none': break;
      case 'open': g.appendChild(svg(d, 'path', { class: 'dq-head-open', d: 'M' + (x - dir * 9) + ' ' + (y - 5) + ' L' + x + ' ' + y + ' L' + (x - dir * 9) + ' ' + (y + 5), fill: 'none' })); break;
      case 'dot': g.appendChild(svg(d, 'circle', { class: 'dq-head-fill', cx: x - dir * 3, cy: y, r: 3.5 })); break;
      case 'square': g.appendChild(svg(d, 'rect', { class: 'dq-head-fill', x: x - dir * 3 - 3.5, y: y - 3.5, width: 7, height: 7 })); break;
      default: g.appendChild(svg(d, 'path', { class: 'dq-head-fill', d: 'M' + x + ' ' + y + ' L' + (x - dir * 9) + ' ' + (y - 4.5) + ' L' + (x - dir * 9) + ' ' + (y + 4.5) + ' z' }));
    }
  }

  /** @private the list item of a row: the words of the arrow over it */
  item(r, H, W) {
    const d = this.doc, lo = Math.min(r.fromX, r.toX), wide = r.self ? Math.min(this.colW * 1.1, W - lo) : Math.max(60, Math.abs(r.toX - r.fromX));
    const el = h(d, 'div', { cls: 'dq-ev' + (r.selected ? ' dq-on' : '') + (r.critical ? ' dq-crit' : ''), attrs: { role: 'listitem', tabindex: '-1', 'data-id': r.id, 'aria-posinset': r.index + 1, 'aria-setsize': this.model.sorted.length,
      'aria-label': this.model.name(r.id, this.timeText(r.at)), 'aria-current': r.selected ? 'true' : null },
      style: { left: (r.self ? lo + 6 : lo - 0) + 'px', top: r.y + 'px', width: Math.max(40, wide) + 'px', height: H + 'px' } });
    const lab = h(d, 'span', { cls: 'dq-lab' });
    this.put(lab, r.label, { compact: true });
    el.appendChild(lab);
    if (r.statusLabel) { el.appendChild(h(d, 'span', { cls: 'dq-st', text: r.statusLabel })); }
    if (r.critical) { el.appendChild(h(d, 'span', { cls: 'dq-flag', text: 'critical' })); }
    return el;
  }

  /** Selects an event (null: none), scrolls it into view and says it. @param {?string} id @param {{silent: boolean}} [o] @returns {void} */
  select(id, o) {
    const sel = this.model.select(id);
    if (sel) { this.focused = sel; this.reveal(sel); }
    this.draw();
    const e = sel && this.model.event(sel);
    if (e && !(o && o.silent)) { announce(this.model.name(sel, this.timeText(e.at)), { document: this.doc }); this.emit('select', { id: sel, event: e.raw, link: e.link }); }
    if (sel) { this.focusItem(sel); }
  }

  /** @private scrolls so an event's row is inside the view */
  reveal(id) {
    const y = this.model.yOf(id, this.rowH), H = this.rowH * this.model.scale, view = this.o.height - HEAD;
    if (y < 0) { return; }
    if (y < this.scroll.scrollTop) { this.scroll.scrollTop = y; } else if (y + H > this.scroll.scrollTop + view) { this.scroll.scrollTop = y + H - view; }
    this.top = this.scroll.scrollTop;
  }

  /** @private focuses the item of an event (after the window was drawn around it) */
  focusItem(id) {
    this.focused = id; this.drawRows();
    const el = this.list.querySelector('[data-id="' + this.cssId(id) + '"]');
    if (el) { el.focus({ preventScroll: true }); }
  }

  /** Selects the event one step on (+1) or back (-1) in time order. @param {number} dir @returns {?string} the id */
  step(dir) { const id = this.model.step(this.model.selected || this.focused, dir); if (id) { this.select(id); } return id; }

  /** @private moves focus to a lifeline head, scrolling it in */
  focusHead(pid) {
    const x = this.model.xOf(pid, this.colW);
    if (x < 0) { return; }
    if (x - this.colW / 2 < this.scroll.scrollLeft || x + this.colW / 2 > this.scroll.scrollLeft + this.viewW - GUTTER) { this.scroll.scrollLeft = Math.max(0, x - this.viewW / 2); this.left = this.scroll.scrollLeft; }
    this.drawRows();
    const el = this.heads.querySelector('[data-life="' + this.cssId(this.model.lifeOf(String(pid)).id) + '"]');
    if (el) { el.focus({ preventScroll: true }); }
  }

  /** @private the keys of the list */
  key(e) {
    const it = e.target.closest ? e.target.closest('.dq-ev') : null, m = this.model;
    if (!it || e.ctrlKey || e.metaKey || e.altKey) { return; }
    const id = it.getAttribute('data-id'), ev = m.event(id);
    const go = (target) => { if (target) { this.focused = target; this.reveal(target); this.focusItem(target); } e.preventDefault(); };
    switch (e.key) {
      case 'ArrowDown': go(m.step(id, 1)); break;
      case 'ArrowUp': go(m.step(id, -1)); break;
      case 'Home': go(m.sorted.length ? m.sorted[0].id : null); break;
      case 'End': go(m.sorted.length ? m.sorted[m.sorted.length - 1].id : null); break;
      case 'ArrowLeft': case 'ArrowRight': {
        const a = m.xOf(ev.from, this.colW), b = m.xOf(ev.to, this.colW), pick = (e.key === 'ArrowLeft') === (a <= b) ? ev.from : ev.to;
        this.focusHead(pick); e.preventDefault(); break;
      }
      case 'Enter': case ' ': this.select(id); e.preventDefault(); break;
      case 'c': case 'C': go(m.nextCritical(id)); break;
      case '+': case '=': this.zoom(1.5); this.focusItem(id); e.preventDefault(); break;
      case '-': this.zoom(1 / 1.5); this.focusItem(id); e.preventDefault(); break;
      case 't': case 'T': this.toggleTable(); e.preventDefault(); break;
      default: break;
    }
  }

  /** Changes the axis. @param {('time'|'ordinal')} a @returns {void} */
  setAxis(a) { if (this.model.setAxis(a) === a) { this.emit('axisChanged', { axis: a }); } }

  /** Folds or unfolds a group (its lifelines become one, or are many again). @param {string} group @param {boolean} folded @returns {void} */
  foldGroup(group, folded) { if (this.model.foldGroup(group, folded)) { this.emit('groupChanged', { group: group, folded: !!folded }); announce((folded ? tx('Folded ') : tx('Unfolded ')) + group, { document: this.doc }); } }

  /** Zooms the rows about the view's middle. @param {number} f above 1 spreads the rows @param {number} [about] a y in pixels of the whole (default: the view's middle) @returns {void} */
  zoom(f, about) {
    const old = this.model.scale, mid = about !== undefined ? about : this.scroll.scrollTop + this.o.height / 2;
    this.model.zoom(f);
    this.scroll.scrollTop = Math.max(0, mid * (this.model.scale / old) - (about !== undefined ? mid - this.scroll.scrollTop : this.o.height / 2)); this.top = this.scroll.scrollTop;
    this.drawRows();
    this.emit('windowChanged', { scale: this.model.scale });
  }

  /** Scrolls by a fraction of the view (negative: earlier). @param {number} fraction @returns {void} */
  pan(fraction) { this.scroll.scrollTop += fraction * (this.o.height - HEAD); this.top = this.scroll.scrollTop; this.drawRows(); this.emit('windowChanged', { scale: this.model.scale, top: this.top }); }

  /** Shows the first scale and the top again. @returns {void} */
  reset() { this.model.reset(); this.scroll.scrollTop = 0; this.top = 0; this.drawRows(); this.emit('windowChanged', { scale: 1 }); }

  /** @private */
  toBottom() { this.scroll.scrollTop = this.scroll.scrollHeight; this.top = this.scroll.scrollTop; this.drawRows(); }

  /** @private */
  atBottom() { return this.scroll.scrollTop + this.scroll.clientHeight >= this.scroll.scrollHeight - 4; }

  /** @private the "N new" button */
  showNew() { if (this.newCount > 0) { this.fresh.textContent = this.newCount + ' new'; this.fresh.removeAttribute('hidden'); } else { this.fresh.setAttribute('hidden', ''); } }

  /**
   * Adds, updates and removes events (a live feed), applied at most every live.throttleMs. A reader at the bottom follows; another gets "N new".
   * @param {{add: Object[], update: Object[], remove: string[]}} t
   * @returns {{queued: number}} how many changes were taken
   */
  applyTransaction(t) {
    t = t || {};
    const q = this.queue || (this.queue = { add: [], update: [], remove: [] });
    q.add.push.apply(q.add, t.add || []); q.update.push.apply(q.update, t.update || []); q.remove.push.apply(q.remove, t.remove || []);
    const n = (t.add || []).length + (t.update || []).length + (t.remove || []).length, wait = this.lastFlush + this.throttle - Date.now();
    if (wait <= 0) { this.flush(); } else if (!this.timer) { this.timer = this.win.setTimeout(() => { this.timer = 0; this.flush(); }, wait); }
    return { queued: n };
  }

  /** Applies what the throttle held. @returns {void} */
  flush() {
    if (this.timer) { this.win.clearTimeout(this.timer); this.timer = 0; }
    const q = this.queue;
    if (!q) { return; }
    this.queue = null; this.lastFlush = Date.now();
    const follow = this.atBottom(), r = this.model.applyTransaction(q);
    if (follow) { this.toBottom(); } else if (r.added) { this.newCount += r.added; this.showNew(); }
  }

  /** @private */
  toggleTable() {
    this.altOpen = !this.altOpen;
    this.tableBtn.setAttribute('aria-pressed', String(this.altOpen));
    if (this.altOpen) { this.alt.removeAttribute('hidden'); } else { this.alt.setAttribute('hidden', ''); }
    this.drawAlt();
  }

  /** @private the table alternative, made when shown and kept in step */
  drawAlt() {
    this.alt.textContent = '';
    if (!this.altOpen) { return; }
    const d = this.doc, t = this.model.table();
    const cell = (v) => (isMasked(v) ? maskText(v) : v === null || v === undefined ? '' : String(v));
    const body = t.rows.map((r, i) => h(d, 'tr', { cls: t.critical[i] ? 'dq-crit' : '' }, [h(d, 'td', { cls: 'dt-n', text: Number.isFinite(r[0]) ? this.timeText(r[0]) : '' })].concat(r.slice(1).map((v) => h(d, 'td', { text: cell(v) })))));
    this.alt.appendChild(h(d, 'table', { cls: 'dt-alt dq-table' }, [h(d, 'caption', { text: tx('Every event{x}', { x: (this.model.criticalSet.size ? ', the critical ones first' : '') }) }),
      h(d, 'thead', {}, [h(d, 'tr', {}, t.head.map((x) => h(d, 'th', { text: x, attrs: { scope: 'col' } })))]), h(d, 'tbody', {}, body)]));
  }

  /** Stops the timers and watchers and empties the host. @returns {void} */
  destroy() {
    if (this.timer) { this.win.clearTimeout(this.timer); }
    if (this.ro) { this.ro.disconnect(); }
    if (this.offModel) { this.offModel(); }
    this.host.textContent = '';
  }
}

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
/* new Chart(element, spec, options): the chart, drawn by the vendored ECharts from the spec. Every chart gets, without asking: the
   theme (it follows the page's) and the density (comfortable, compact, terminal), drishti-core's formats on axes and tooltips, a
   crosshair tooltip, legend toggles, click on any mark: Explain (the grid's hook and drawing) and the mark's rows selected (linked with
   a grid through drishti-core's bus), the data table (▦, the accessible alternative), export (PNG at 2x, SVG, CSV, the spec), drag-to-
   zoom with an overview window, the keyboard (arrows walk the marks, Enter explains, T the table), live updates by row id (throttled),
   and the card's chrome and status line. Two modes of one component : 'card' (A, the default) and 'studio' (B: the kinds in a rail,
   the chart with its table, the spec beside it with options that change both). A map (kind: 'map') is drawn by its view
   (drishti_map-view.js) inside the same card. */
import { h, EventBus, bus as sharedBus, announce, selectionTopic, url as drishtiUrl, fetcher, tx } from '../../drishti-kernel/src/drishti_index.js';
import { stateBlock, showState, noticeSlot } from '../../drishti-values/src/drishti_index.js';
import { renderExplain } from '../../drishti-visual/src/drishti_index.js';
import { normalizeSpec, kindOf } from './drishti_chart-spec.js';
import { rowsOf } from './drishti_chart-data.js';
import { chartTheme, formatterFor } from './drishti_chart-theme.js';
import { tooltipElement, dataTable, legendElement, markSelection, addZoom, dragBrush, rectBrush, idsInBox, valueText } from './drishti_chart-parts.js';
import { FrameBar, frameValues, frameRows, reducedMotion } from './drishti_chart-frames.js';
import { Studio } from './drishti_chart-studio.js';
import { ChartIO } from './drishti_chart-io.js';


let chartLinks = 0;
/** Every event a chart emits (on chart.events and as DOM events drishti:<kebab-name> on its element). */
export const CHART_EVENTS = Object.freeze(['rendered', 'markClicked', 'selectionChanged', 'legendToggled', 'zoomChanged', 'explainOpened', 'explainShown', 'exported',
  'tableToggled', 'dataUpdated', 'modeChanged', 'densityChanged', 'kindChanged', 'levelChanged', 'metricChanged', 'placeSelected', 'pointerMoved',
  'brushed', 'frameChanged', 'error']);

/** The modes of a chart: card (the default) and studio . */
export const CHART_MODES = Object.freeze(['card', 'studio']);

/**
 * The options of a chart (the spec says what to draw; these say how it lives in its page).
 * @typedef {Object} ChartOptions
 * @property {('card'|'studio')} [mode='card'] 'card' is the chart alone; 'studio' adds the choosing of kind and fields
 * @property {('comfortable'|'compact'|'terminal')} [density='compact'] how tight the text, points and padding are
 * @property {function(Object): Promise<*>} [explain] the Explain hook (the grid's): a mark's context ({kind, title, series, field, value,
 *   category, rows, ids}) to an ExplainResult, words or an element
 * @property {{channel: string, bus: Object}} [link] linked selection: the bus (default drishti-core's) and the channel a grid shares; also coordinator (a drishti-linked LinkCoordinator: the selection then goes to its selectIds, channel = group) and id (the chart's panel id on it)
 * @property {function(string): Promise<Object>} [fetch] reads a spec's data.source (default: fetch, same origin, JSON)
 * @property {Object} [echarts] the engine (default window.echarts)
 * @property {string} [mapsBase] the folder of the map shapes (default: vendor/echarts/maps/ beside the elements folder the core bundle was loaded from; else required)
 * @property {function(string): Promise<Object[]>} [placeData] a map's rows of a level (a country's ISO alpha-3) when it is drilled
 * @property {Object<string, import('./drishti_chart-spec.js').ChartSpec>} [samples] the studio's spec of each kind
 * @property {('ranking'|'table')} [mapMode='ranking'] a map's mode (A or B)
 * @property {function(string, (string|Blob), string): void} [download] where exports go (default: a download)
 * @property {number} [height] the drawing's height in pixels (default 300; a map 440)
 * @property {string} [asOf] the data's date, for the status line
 * @property {Array<{id: string, text: string, tone: ?string}>} [notices] facts about the whole chart ("partial data"), one status line under the title; each is announced once (tone ok is good); setNotices changes them
 */

/**
 * A chart: the spec drawn in its card (or studio), with its tools, Explain, selection, export and live data.
 */
export class Chart extends ChartIO {
  /**
   * @param {HTMLElement} el where the chart lives
   * @param {Object} spec the chart's spec (drishti_chart-spec.js)
   * @param {ChartOptions} [o]
   */
  constructor(el, spec, o) {
    super();
    this.el = el;
    this.doc = el.ownerDocument;
    this.win = this.doc.defaultView;
    this.o = Object.assign({ mode: 'card', density: 'compact' }, o);
    this.E = this.o.echarts || this.win.echarts;
    if (!this.E) { throw new Error('drishti-chart needs ECharts (vendor/echarts/echarts.min.js): load it first, or let Drishti.elements.load do it'); }
    /** @type {EventBus} */
    this.events = new EventBus();
    this.bus = (this.o.link && this.o.link.bus) || sharedBus;
    this.selected = new Set();
    this.hidden = new Set();
    this.rows = [];
    this.tableOpen = false;
    this.focusIndex = -1;
    this.timer = 0;
    this.setSpec(spec, { draw: false });
    this.mode = CHART_MODES.indexOf(this.o.mode) >= 0 ? this.o.mode : 'card';
    this.density = this.o.density;
    this.mount();
    if (this.o.link) { this.linkId = this.o.link.id || 'chart-' + (++chartLinks); }
    if (this.o.link) { this.offLink = this.bus.on(selectionTopic(this.o.link.channel), (p) => { if (p && p.source !== this && (!this.o.link.coordinator || p.source !== this.linkId)) { this.setSelection(p.ids, { silent: true }); } }); }
    this.watch = new this.win.MutationObserver(() => this.draw());
    this.watch.observe(this.doc.documentElement, { attributes: true, attributeFilter: ['data-theme', 'class'] });
    this.ready = this.load();
  }

  /** @private builds the DOM of the mode */
  mount() {
    const doc = this.doc;
    if (this.engine) { this.engine.dispose(); this.engine = null; }
    if (this.studio) { this.studio.destroy(); this.studio = null; }
    if (this.ro) { this.ro.disconnect(); }
    this.el.textContent = '';
    this.el.classList.add('dc');
    this.el.setAttribute('data-density', this.density);
    this.el.setAttribute('data-mode', this.mode);
    const tool = (id, text, title) => h(doc, 'button', { cls: 'dc-tool', text: text, attrs: { type: 'button', 'data-tool': id, title: title, 'aria-label': title }, on: { click: (e) => this.tool(id, e.currentTarget) } });
    this.titleEl = h(doc, 'span', { cls: 'dc-title' });
    this.kindEl = h(doc, 'span', { cls: 'dc-kind' });
    this.badgeEl = h(doc, 'span', { cls: 'dc-badge', attrs: { hidden: true } });
    this.headExtra = h(doc, 'span', { cls: 'dc-head-extra' });
    this.zoomReset = tool('zoom-reset', '⟲', 'Reset the zoom');
    this.zoomReset.hidden = true;
    this.tableBtn = tool('table', '▦', 'Data table');
    this.tableBtn.setAttribute('aria-pressed', 'false');
    this.head = h(doc, 'div', { cls: 'dc-head' }, [this.titleEl, this.kindEl, this.badgeEl, this.headExtra, h(doc, 'span', { cls: 'dc-sp' }),
      h(doc, 'span', { cls: 'dc-tools', attrs: { role: 'toolbar', 'aria-label': tx('Chart tools') } }, [this.zoomReset, this.tableBtn, tool('export', '⤓', 'Export'), tool('explain', '?', 'Explain'), tool('full', '⛶', 'Full screen')])]);
    this.subEl = h(doc, 'div', { cls: 'dc-sub' });
    this.canvas = h(doc, 'div', { cls: 'dc-canvas', attrs: { role: 'img', tabindex: '0', 'aria-label': tx('Chart') /* until a spec draws: then its summary */ }, on: { keydown: (e) => this.key(e) } });
    this.tableEl = h(doc, 'div', { cls: 'dc-table', attrs: { hidden: true } });
    this.loadingEl = stateBlock(doc, 'loading', { overlay: true });
    this.loadingEl.hidden = true;
    this.body = h(doc, 'div', { cls: 'dc-body' }, [this.canvas, this.tableEl, this.loadingEl]);
    this.side = h(doc, 'div', { cls: 'dc-side', attrs: { hidden: true } });
    this.main = h(doc, 'div', { cls: 'dc-main' }, [this.body, this.side]);
    this.legendHost = h(doc, 'div', { cls: 'dc-legend-host' });
    this.status = h(doc, 'div', { cls: 'dc-status' });
    this.sheet = h(doc, 'aside', { cls: 'dc-explain', attrs: { hidden: true, 'aria-label': tx('Explain') } });
    if (this.frameBar) { this.frameBar.stop(); }
    this.frameBar = new FrameBar(doc, (i, o) => this.onFrame(i, o));
    this.frameKey = null;
    this.notices = noticeSlot(doc, this.notices ? this.notices.list() : this.o.notices || []);
    this.card = h(doc, 'div', { cls: 'dc-card' }, [this.head, this.subEl, this.notices.el, this.frameBar.el, this.main, this.legendHost, this.status, this.sheet]);
    if (this.mode === 'studio') { this.studio = new Studio(this); } else { this.el.appendChild(this.card); }
    const height = this.o.height || this.spec.height || (this.spec.kind === 'map' ? 440 : 300);
    this.canvas.style.setProperty('height', height + 'px');
    this.engine = this.E.init(this.canvas, null, { renderer: this.o.renderer || 'canvas' });
    this.engineGL = !!this.E.graphicGL;                       // made after ECharts GL registered itself (a 3D kind needs that)
    this.engine.on('click', (p) => this.onMark(p));
    this.engine.getZr().on('click', (e) => { if (!e.target && this.selected.size && !this.map && !this.brushJust) { this.setSelection([]); this.clearRect(); } this.brushJust = false; });
    this.engine.on('datazoom', () => { const z = this.engine.getOption().dataZoom; const d = z && z[0]; this.zoomReset.hidden = !d || (d.start <= 0 && d.end >= 100); this.emit('zoomChanged', d ? { start: d.start, end: d.end } : {}); });
    dragBrush(this.engine, () => this.zooms && !this.map && !this.brushes(), 'rgba(127, 127, 127, 0.18)');
    this.clearRect = rectBrush(this.engine, () => this.brushes() && !this.map, { fill: 'rgba(127, 127, 127, 0.14)', stroke: 'rgba(127, 127, 127, 0.8)' }, (box) => this.onRect(box));
    // the crosshair: a page follows it (pointerMoved: the category's index and its rows) and puts it back after a resize (pointAt)
    this.engine.on('updateAxisPointer', (ev) => {
      let i = ev.dataIndex;
      if ((i === null || i === undefined) && ev.axesInfo && ev.axesInfo.length) { i = ev.axesInfo[0].value; }
      if (i !== null && i !== undefined && i !== this.pointed) { this.pointed = i; this.emit('pointerMoved', { index: i, row: (this.drawn || this.rows)[i] }); }
    });
    this.ro = new this.win.ResizeObserver(() => {
      if (!this.engine) { return; }
      this.engine.dispatchAction({ type: 'hideTip' });
      this.engine.resize();
      if (this.pinned !== undefined) { this.pointAt(this.pinned); }
    });
    this.ro.observe(this.canvas);
    if (this.hasView()) { this.map = this.map ? this.map.remount() : kindOf(this.spec.kind).view(this); } else { this.map = null; }
  }

  /**
   * Replaces the spec (the studio's kind rail does; a page may too) and draws it.
   * @param {Object} spec
   * @param {{draw: boolean}} [o] draw default true
   * @returns {Promise<void>}
   */
  setSpec(spec, o) {
    this.rawSpec = spec;
    this.spec = normalizeSpec(spec);
    if (o && o.draw === false) { return Promise.resolve(); }
    const wasMap = !!this.map, isMap = this.hasView();
    if (wasMap !== isMap) { this.map = null; this.mount(); }
    this.hidden.clear();
    this.ready = this.load();
    this.emit('kindChanged', { kind: this.spec.kind });
    return this.ready;
  }

  /** @private true when the spec's kind brings a view of its own (the map's: drishti-chart-maps registers it with the kind) */
  hasView() { const k = kindOf(this.spec.kind); return !!(k && typeof k.view === 'function'); }

  /** @private reads the spec's data (inline, or from its source) and draws */
  load() {
    const d = this.spec.data || {};
    if (this.map) { return this.map.load(); }
    if (d.source) {
      this.loadingEl.hidden = false;
      const get = this.o.fetch || ((u) => fetcher(null, this.win)(drishtiUrl(u), { credentials: 'same-origin' }).then((r) => { if (!r.ok) { throw new Error(u + ': ' + r.status); } return r.json(); }));
      return Promise.resolve(get(d.source)).then((ans) => { this.rows = rowsOf(ans); this.loadingEl.hidden = true; return this.draw(); }, (e) => { this.loadingEl.hidden = true; this.fail(e); });
    }
    this.rows = rowsOf(this.rawSpec.data && Array.isArray(this.rawSpec.data) ? this.rawSpec.data : d);
    return Promise.resolve(this.draw());
  }

  /** @private the theme and formats of a drawing */
  env() {
    const s = this.spec, th = chartTheme({ element: this.el, density: this.density });
    return { theme: th, fmt: formatterFor(s.format || (s.y && s.y.format) || (s.value && s.value.format)), xfmt: formatterFor(s.x && s.x.format), still: reducedMotion(this.win) };
  }

  /**
   * Draws the chart again from its rows (after a theme, density, data or selection change; live updates come here throttled).
   * @returns {Promise<void>|void} a promise when the kind first loads an engine of its own (trace3d: ECharts GL)
   */
  draw() {
    if (!this.engine) { return; }
    if (this.map) { this.map.draw(); return; }
    const t0 = Date.now(), s = this.spec, kind = kindOf(s.kind);
    if (kind && kind.prepare && !kind.prepared) {            // a kind with an engine of its own to load first (trace3d: ECharts GL)
      kind.prepared = Promise.resolve().then(() => kind.prepare()).catch(() => null) /* silent: a kind whose preparation failed is drawn without it */.then(() => { kind.ready = true; });
    }
    if (kind && kind.prepare && !kind.ready) { return kind.prepared.then(() => this.draw()); }   // ready waits for the drawing
    if (kind && kind.prepare && !this.engineGL && this.E.graphicGL) { this.mount(); }   // an engine made before ECharts GL loaded cannot draw 3D: made again
    const env = this.envNow = this.env();
    let built;
    const rows = this.drawn = this.framed();
    try { built = kind.build(s, rows, env); } catch (e) { this.fail(e); return; }
    this.built = built;
    const option = built.option;
    option.backgroundColor = 'transparent';
    if (option.tooltip && option.tooltip.show !== false) { option.tooltip = Object.assign({}, option.tooltip, this.tooltipStyle(env)); }
    const zooms = kind.cartesian && addZoom(option, s, built, env.theme);
    markSelection(option, this.selected, env.theme);
    if (option.legend && this.hidden.size) { option.legend.selected = {}; this.hidden.forEach((n) => { option.legend.selected[n] = false; }); }
    if (reducedMotion(this.win)) { option.animation = false; }
    if (this.stepping) { option.animationDurationUpdate = Math.min(700, Math.max(200, (s.frames.interval || 900) * 0.7)); this.engine.setOption(option, { replaceMerge: ['series'] }); } else { this.engine.setOption(option, true); }
    this.stepping = false;
    this.zooms = !!zooms;
    this.chrome(built, Date.now() - t0);
    if (built.preferTable && !this.tableOpen && !this.tableChosen) { this.tableChosen = true; this.toggleTable(true); }   // a kind that cannot be drawn here: its table instead
    this.emit('rendered', { kind: s.kind, ms: Date.now() - t0 });
  }

  /** @private the tooltip's look and its element */
  tooltipStyle(env) {
    const th = env.theme;
    return { confine: true, className: 'dc-tip-box', backgroundColor: th.surface2, borderColor: th.border, padding: [6, 9], extraCssText: '', textStyle: { color: th.ink, fontFamily: th.font, fontSize: th.size.font },
      formatter: (p) => tooltipElement(this.doc, p, { fmt: env.fmt, xfmt: env.xfmt }) };
  }

  /**
   * Sets the notices under the title: [{id, text, tone}] (tone ok is good). The slot is a polite live region: a notice is read once, when its
   * id first appears or its words change, and a list set again unchanged touches nothing.
   * @param {Array<{id: string, text: string, tone: ?string}>} list
   * @returns {void}
   */
  setNotices(list) { this.notices.set(list); }

  /** @private the card around the drawing: title, badge, legend, table, status, the canvas's description */
  chrome(built, ms) {
    const s = this.spec;
    this.titleEl.textContent = s.title || '';
    this.kindEl.textContent = s.kind;
    this.kindEl.classList.toggle('dc-kind-risk', /^risk\./.test(s.kind));
    this.subEl.textContent = s.subtitle || '';
    this.subEl.hidden = !s.subtitle;
    this.badgeEl.hidden = !built.badge;
    if (built.badge) { this.badgeEl.textContent = '● ' + built.badge.text; this.badgeEl.className = 'dc-badge dc-tone-' + (built.badge.tone || 'muted'); }
    this.canvas.setAttribute('aria-label', built.summary || s.kind);
    this.legendHost.textContent = '';
    if (s.legend !== 'none' && built.legend && built.legend.length) {
      this.legendHost.appendChild(legendElement(this.doc, built.legend, { toggles: !built.legendStatic, hidden: this.hidden, onToggle: (n) => this.toggleSeries(n) }));
    }
    this.legendHost.setAttribute('data-at', s.legend || 'bottom');
    if (this.tableOpen) { this.tableEl.textContent = ''; this.tableEl.appendChild(dataTable(this.doc, built.table, built.summary || '')); }
    const src = (s.data && s.data.source) || (s.from === 'vega-lite' ? 'Vega-Lite, translated' : 'inline rows');
    this.status.textContent = '';
    [h(this.doc, 'b', { text: src }), this.o.asOf || s.asOf ? h(this.doc, 'span', { text: tx('as of {asOf}', { asOf: (this.o.asOf || s.asOf) }) }) : null, h(this.doc, 'span', { cls: 'dc-rows', text: this.rows.length + ' rows' }),
      h(this.doc, 'span', { cls: 'dc-ms', text: ms + tx(' ms') }), h(this.doc, 'span', { cls: 'dc-hint', text: s.onClick === 'none' ? '' : tx('click a mark to explain it') })].forEach((x) => { if (x) { this.status.appendChild(x); } });
    if (this.studio) { this.studio.update(built); }
  }

  /** @private a failure, in words, in the card */
  fail(e) {
    this.loadingEl.hidden = false;
    showState(this.loadingEl, 'error', { text: tx('This chart could not be drawn: {x}', { x: (e && e.message ? e.message : e) }), overlay: true });
    this.emit('error', { error: e });
  }

  /**
   * Emits an event on chart.events and as a DOM event drishti:<kebab-name> on the element.
   * @param {string} name one of CHART_EVENTS
   * @param {Object} [detail]
   * @returns {void}
   */
  emit(name, detail) {
    this.events.emit(name, detail || {});
    if (this.el && this.win.CustomEvent) { this.el.dispatchEvent(new this.win.CustomEvent('drishti:' + name.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()), { detail: detail || {}, bubbles: true })); }
  }

  // ---- marks: Explain and selection -------------------------------------------------------------------------------------------------
  /** @private the rows a series' items index (a layer's own) */
  seriesRows(s) { return this.built && this.built.layers && s && s.layer !== undefined ? this.built.layers[s.layer] : (this.drawn || this.rows); }

  // ---- the brush and the frames -----------------------------------------------------------------------------------------------------
  /** @private whether a drag draws the rectangle brush (spec.brush 'rect' or {type: 'rect'}) rather than zooming */
  brushes() { const b = this.spec && this.spec.brush; return b === 'rect' || !!(b && b.type === 'rect'); }

  /** @private a rectangle drawn: the points in it selected (and told to the link's channel), then 'brushed' */
  onRect(box) {
    const ids = this.built ? Array.from(new Set(idsInBox(this.built.option, box))) : [];
    this.brushJust = true;
    this.setSelection(ids);
    this.emit('brushed', { box: box, ids: ids });
  }

  /**
   * Clears the rectangle brush's rectangle and the selection it made.
   * @returns {void}
   */
  clearBrush() { if (this.clearRect) { this.clearRect(); } this.setSelection([]); }

  /** @private the rows of the frame shown (all of them when the spec has no frames); the bar follows new frames */
  framed() {
    const f = this.spec.frames;
    if (!f || !f.field) { if (this.frameKey !== null) { this.frameBar.set(null, []); this.frameKey = null; } return this.rows; }
    const values = frameValues(this.rows, f), key = JSON.stringify([f.field, f.mode, f.label, values]);
    if (key !== this.frameKey) { this.frameKey = key; this.frameBar.set(f, values); }
    return frameRows(this.rows, f, values, this.frameBar.index);
  }

  /** @private the bar chose a frame */
  onFrame(i, o) {
    this.stepping = true;
    this.draw();
    this.emit('frameChanged', { index: i, value: this.frameBar.values[i], playing: !!(o && o.playing) });
  }

  /**
   * Shows a frame: by its value (a round, a date) or, given a number that is no frame's value, by its index.
   * @param {*} v
   * @returns {boolean} whether there is such a frame
   */
  setFrame(v) {
    const vals = this.frameBar.values;
    let i = vals.findIndex((x) => String(x) === String(v));
    if (i < 0 && typeof v === 'number' && v >= 0 && v < vals.length) { i = v; }
    if (i < 0) { return false; }
    this.frameBar.stop();
    this.frameBar.go(i);
    return true;
  }

  /**
   * The frame shown: its value and index (null when the spec has no frames).
   * @returns {?{value: *, index: number, of: number}}
   */
  frame() { const b = this.frameBar; return b && b.values.length ? { value: b.values[b.index], index: b.index, of: b.values.length } : null; }

  /**
   * Plays the frames (Play's own action): false when the spec has none or the person asked for reduced motion.
   * @returns {boolean}
   */
  play() { return this.frameBar ? this.frameBar.play() : false; }

  /**
   * Stops playing the frames.
   * @returns {void}
   */
  pause() { if (this.frameBar) { this.frameBar.stop(); } }

  /**
   * The context of a mark, as the Explain hook gets it.
   * @param {Object} p the engine's event params (seriesIndex, dataIndex, data, name, value)
   * @returns {Object} {kind, title, series, field, value, text, category, rows, ids}
   */
  markContext(p) {
    const opt = this.built ? this.built.option : {}, s = (opt.series || [])[p.seriesIndex] || {}, item = p.data || {}, rows = this.seriesRows(s);
    const env = this.envNow || this.env();
    return { kind: this.spec.kind, title: this.spec.title || '', series: p.seriesName, field: s.field || null, value: Array.isArray(p.value) ? p.value : p.value,
      text: valueText(p, env.fmt), category: p.name, seriesIndex: p.seriesIndex, dataIndex: p.dataIndex, rows: (item.r || []).map((i) => rows[i]).filter(Boolean), ids: item.ids || [] };
  }

  /** @private a click on a mark: select its rows (ctrl or shift adds), then Explain */
  onMark(p) {
    if (this.map) { this.map.onClick(p); return; }
    if (!p || (p.seriesName || '').indexOf('__') === 0 || p.seriesName === '_base') { return; }
    const ctx = this.markContext(p), ev = p.event && p.event.event, add = ev && (ev.ctrlKey || ev.metaKey || ev.shiftKey);
    this.emit('markClicked', ctx);
    if (this.spec.onClick === 'none') { return; }
    const next = add ? new Set(this.selected) : new Set();
    ctx.ids.forEach((id) => { if (add && this.selected.has(id)) { next.delete(id); } else { next.add(id); } });
    this.setSelection(Array.from(next));
    if (this.spec.onClick === 'explain') { this.explain(ctx); }
  }

  /**
   * Selects rows by id: their marks are outlined; tells the linked grid (unless silent).
   * @param {string[]} ids
   * @param {{silent: boolean}} [o] silent: a selection that came from the link (not sent back)
   * @returns {void}
   */
  setSelection(ids, o) {
    const next = new Set((ids || []).map(String));
    if (next.size === this.selected.size && Array.from(next).every((x) => this.selected.has(x))) { return; }
    this.selected = next;
    this.draw();
    this.emit('selectionChanged', { ids: Array.from(next), source: o && o.silent ? 'link' : 'chart' });
    if (this.o.link && !(o && o.silent)) {
      const lk = this.o.link;
      if (lk.coordinator) { lk.coordinator.selectIds(lk.channel, Array.from(next), this.linkId, lk.panel); } else { this.bus.emit(selectionTopic(lk.channel), { channel: lk.channel, ids: Array.from(next), source: this }); }
    }
  }

  /**
   * The ids selected.
   * @returns {string[]}
   */
  selection() { return Array.from(this.selected); }

  /**
   * Explains a mark through the hook, in the side sheet (the grid's drawing of an ExplainResult).
   * @param {Object} ctx a mark's context (markContext)
   * @returns {Promise<*>}
   */
  explain(ctx) {
    const close = () => { this.sheet.hidden = true; this.canvas.focus(); };
    this.sheet.hidden = false;
    if (!this.o.explain) { renderExplain(this.sheet, { result: 'This chart has no Explain hook: ' + (ctx.series || '') + ' ' + (ctx.text || '') }, 'drawer', { prefix: 'dc', onClose: close }); return Promise.resolve(null); }
    renderExplain(this.sheet, { loading: true }, 'drawer', { prefix: 'dc', onClose: close });
    this.emit('explainOpened', ctx);
    return Promise.resolve().then(() => this.o.explain(ctx)).then((res) => {
      renderExplain(this.sheet, { result: res }, 'drawer', { prefix: 'dc', onClose: close });
      this.emit('explainShown', { context: ctx, result: res });
      return res;
    }, (e) => { renderExplain(this.sheet, { error: e }, 'drawer', { prefix: 'dc', onClose: close }); return null; });
  }

  // ---- tools, legend, keys ----------------------------------------------------------------------------------------------------------
  /** @private a toolbar button */
  tool(id, btn) {
    if (id === 'table') { this.toggleTable(); }
    if (id === 'export') { this.exportMenu(btn); }
    if (id === 'explain') { const first = this.firstMark(); if (first) { this.explain(this.markContext(first)); } }
    if (id === 'full') { this.el.classList.toggle('dc-full'); btn.setAttribute('aria-pressed', String(this.el.classList.contains('dc-full'))); this.engine.resize(); }
    if (id === 'zoom-reset') { this.engine.dispatchAction({ type: 'dataZoom', start: 0, end: 100 }); }
  }

  /** @private the first mark with a figure: the toolbar's Explain and the keyboard's start */
  firstMark(i) {
    const opt = this.built && this.built.option;
    if (!opt) { return null; }
    const si = opt.series.findIndex((s) => !s.helper && s.name !== '__selected' && (s.data || []).length), s = opt.series[si];
    if (!s) { return null; }
    const di = Math.max(0, Math.min(s.data.length - 1, i || 0)), d = s.data[di];
    return { seriesIndex: si, dataIndex: di, data: d, seriesName: s.name, seriesType: s.type, value: d && d.value !== undefined ? d.value : d, name: d && d.name !== undefined ? d.name : (opt.xAxis && opt.xAxis.data ? opt.xAxis.data[di] : String(di)) };
  }

  /**
   * Shows or hides the data table (the accessible alternative) in place of the drawing.
   * @param {boolean} [open] default: the other state
   * @returns {void}
   */
  toggleTable(open) {
    this.tableOpen = open === undefined ? !this.tableOpen : !!open;
    this.tableEl.hidden = !this.tableOpen;
    this.canvas.hidden = this.tableOpen;
    this.tableBtn.setAttribute('aria-pressed', String(this.tableOpen));
    this.tableBtn.classList.toggle('dc-on', this.tableOpen);
    if (this.map) { this.map.draw(); } else { this.draw(); }
    if (!this.tableOpen && this.engine) { this.engine.resize(); }
    this.emit('tableToggled', { open: this.tableOpen });
  }

  /**
   * Hides or shows a series (a legend entry).
   * @param {string} name
   * @returns {void}
   */
  toggleSeries(name) {
    if (this.hidden.has(name)) { this.hidden.delete(name); } else { this.hidden.add(name); }
    this.engine.dispatchAction({ type: 'legendToggleSelect', name: name });
    const b = this.legendHost.querySelector('.dc-lg[data-name="' + name.replace(/["\\]/g, '\\$&') + '"]');
    if (b) { b.classList.toggle('dc-off', this.hidden.has(name)); b.setAttribute('aria-pressed', String(!this.hidden.has(name))); }
    this.emit('legendToggled', { name: name, shown: !this.hidden.has(name) });
  }

  /** @private the keys of the drawing: arrows walk the first series' marks, Enter or E explains, T the table, Escape closes */
  key(e) {
    const k = e.key, first = this.firstMark(0);
    if (!first) { return; }
    const n = this.built.option.series[first.seriesIndex].data.length;
    let i = this.focusIndex;
    if (k === 'ArrowRight' || k === 'ArrowDown') { i = Math.min(n - 1, i + 1); } else if (k === 'ArrowLeft' || k === 'ArrowUp') { i = Math.max(0, i - 1); } else if (k === 'Home') { i = 0; } else if (k === 'End') { i = n - 1; } else if (k === 'Enter' || k === 'e' || k === 'E') {
      e.preventDefault(); this.explain(this.markContext(this.firstMark(Math.max(0, i)))); return;
    } else if (k === 't' || k === 'T') { e.preventDefault(); this.toggleTable(); return; } else if (k === 'Escape') { this.sheet.hidden = true; this.el.classList.remove('dc-full'); return; } else { return; }
    e.preventDefault();
    this.focusIndex = i;
    const m = this.firstMark(i);
    this.engine.dispatchAction({ type: 'showTip', seriesIndex: m.seriesIndex, dataIndex: m.dataIndex });
    announce((m.name !== undefined ? m.name + ': ' : '') + valueText(m, this.envNow.fmt), { document: this.doc });
  }

  /**
   * Switches the mode: card  or studio .
   * @param {('card'|'studio')} mode
   * @returns {void}
   */
  setMode(mode) {
    if (CHART_MODES.indexOf(mode) < 0 || mode === this.mode) { return; }
    this.mode = mode;
    this.mount();
    this.draw();
    this.emit('modeChanged', { mode: mode });
  }

  /**
   * Switches a map's mode: ranking  or table ; nothing for other kinds.
   * @param {('ranking'|'table')} mode
   * @returns {void}
   */
  setMapMode(mode) { this.o.mapMode = mode; if (this.map) { this.map.setMode(mode); } }

  /**
   * Switches the density: comfortable, compact or terminal (the grid's three).
   * @param {('comfortable'|'compact'|'terminal')} d
   * @returns {void}
   */
  setDensity(d) {
    this.density = d;
    this.el.setAttribute('data-density', d);
    this.draw();
    this.emit('densityChanged', { density: d });
  }

  /**
   * Stops the chart: the engine, the observers, the link.
   * @returns {void}
   */
  destroy() {
    if (this.offLink) { this.offLink(); }
    if (this.watch) { this.watch.disconnect(); }
    if (this.ro) { this.ro.disconnect(); }
    if (this.timer) { this.win.clearTimeout(this.timer); }
    if (this.frameBar) { this.frameBar.stop(); }
    if (this.engine) { this.engine.dispose(); this.engine = null; }
    this.el.textContent = '';
  }
}

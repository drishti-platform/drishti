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
/* paint(el, source, options): a ViewModel drawn into an element, and the handle that keeps it. How a paint goes: read the source (a
   ViewModel, an address, a Response, a promise of one), refuse a major it does not draw, validate (warn by default), then draw the
   frame in ONE pass: the title line, the strip, the freshness line, the keys and every panel's frame in its place, each in its state.
   That first paint needs no engine. Then ready. A view is drawn inside a shadow root by default, so a ViewModel's names can neither
   collide with the page nor be styled by it; the theme's tokens still reach it (custom properties inherit).
   The painter computes nothing: every figure arrives as the producer's text. */
import { h, isObject, manifest, staticUrl, loadStyle, loadScript, load, loaded, need, now, fetcher, tx } from '../../drishti-kernel/src/drishti_index.js';
import { registerMaskReasons } from '../../drishti-values/src/drishti_index.js';
import { CONTRACT } from '../../drishti-views-spec/src/drishti_index.js';
import { validate, formatIssue } from '../../drishti-views-spec/src/drishti_index.js';
import { complete } from '../../drishti-views-spec/src/drishti_index.js';
import { MESSAGES, say, safeHref } from './drishti_views-cells.js';
import { PanelFrame } from './drishti_views-panels.js';
import { arrange, Layout } from './drishti_views-layout.js';
import { Screen, problemCard } from './drishti_views-screen.js';
import { Patcher } from './drishti_views-patch.js';
import { LiveLink } from './drishti_views-live.js';
import { datasetsOf } from './drishti_views-data.js';
import { StateStore, resolveFire, resolveWire, requestText, formFields } from './drishti_views-state.js';
import { ask } from './drishti_views-forms.js';
import { Historical } from './drishti_views-historical.js';
import { Controls, controlValues, controlQuery } from './drishti_views-controls.js';

/** The contract majors this painter draws. */
export const SPECS = Object.freeze([Number(String(CONTRACT).split('.')[0])]);

/** The prefix of the names a view gives its lazy parts ('views.part/pages'): the registry point, a slash and the part's name; the registry names the library that holds it. */
const PART_PREFIX = 'views.part/';
const HANDLES = new WeakMap();
const EVENTS = ['ready', 'error', 'issues', 'link', 'key', 'patch', 'navigate', 'pick', 'select', 'state-change', 'notify', 'host', 'refused', 'bound', 'drawn', 'dispose', 'point', 'filter', 'chart-table', 'control-change', 'historical', 'blocked', 'lazy', 'pivot', 'sutra', 'phone-all', 'route', 'overlay', 'answer', 'card', 'bookmark', 'move', 'reorder', 'drop', 'move-to'];
const CANCELABLE = { link: true, key: true, route: true };
let counter = 0;

/**
 * @typedef {Object} PaintOptions
 * @property {boolean} [shadow=true] draw inside a shadow root (false: into the element itself, styled by the page's sheets)
 * @property {CSSStyleSheet[]} [sheets] the host styles the view: these constructable sheets (Elements' tokens and the painter's and libraries'
 *   rules, as the host builds them) are adopted by the view's shadow root, or without one by the root the element is in (a host's shadow
 *   root or the document), and the painter links no stylesheet of its own or of a library: a host page whose style-src refuses links works
 * @property {function(): Promise<Object>} [engine] loads the chart engine (ECharts) the host's way (its Trusted Types policy); default: the
 *   painter loads the vendored engine the first time a view has a chart (drishti-core's loadScript of drishti-chart's scripts)
 * @property {{filters: boolean, chart: boolean, tree: boolean, menus: boolean}} [tableTools] tree: a table whose rows have children is drawn as drishti-tree's table tree (the tree grid with the grid's column menus, or the org chart; a switch, a filter box that keeps the matching rows and their ancestors); menus: a menu on each column heading of a table (sort, hide, pin); filters: a funnel on each column heading of a table (its values with counts,
 *   Select all, a search, a condition on a number column such as "> 1m"), filters that combine across columns; chart: Chart any table (a
 *   table's rows as shown, or a grid's range, opened as a chart in a dialog beside it: drishti-chart's openTableChart)
 * @property {('comfortable'|'compact'|'terminal')} [density] the density of the view (default: the page's)
 * @property {Object<string, string>} [messages] the painter's own words, over the bundled English ones
 * @property {('full'|'strip'|'none')} [header='full'] how much of the header is drawn
 * @property {string[]} [panels] draw only these panel ids
 * @property {('off'|'warn'|'refuse')} [validate='warn'] warn: paint and report the issues; refuse: do not paint an invalid view
 * @property {boolean} [complete=false] fill the fields contract 1 requires and the producer left out (ref, provenance, timings, a title's pill ...)
 *   with null or the type's empty value before checking, on a copy: a view made by hand, or by a producer that sends the minimum, then draws without
 *   the console warning "has no ref" (the contract still requires them of a producer that claims to follow it)
 * @property {number} [liveMinMs] the live redraw rule for frames pushed with handle.patch (live frames and the streaming ops): at most one paint per this many ms, always the newest values (Drishti.pace); unset: a paint in the next animation frame, as before
 * @property {boolean} [keys=false] the view's function keys answer the keyboard (inside the view)
 * @property {{href: function(Object): ?string, resolveView: function(Object): *, pivot: ?function(string): ?string, help: ?function(Object): ?string, sutra: ?function(string, string, ?Object): ?string}} [links] href: an address for a Link (else a link is a
 *   button that raises the link event); resolveView: a ViewModel, an address or a promise of either for a Link, painted in place with a back step
 *   Host hooks in the same object: pivot(source) answers an address, and a table that names its pivot source ({data.pivot.source}) draws a Pivot
 *   button to it; sutra(name, version, ref) answers an address, and a provenance "Layout" field "Sutra <name> v<N>" draws the Sutra as a link to it; connector(name, ref)
 *   answers an address, and a provenance "Source" field "<connector>[, gen N]" draws the connector's name as a link to it
 * @property {function(string, Object): Promise<Response>} [fetch] the host's fetch, for a view given by its address
 * @property {number} [headingLevel=2] the level of the view's title (1 to 5); panels are one below it, sections and groups one more, never past 6
 * @property {number} [panelLevel] the level of every panel's title (2 to 6), for a host page whose own outline puts panels below its sections (a title h1, panels h3): a group's
 *   title (and a section's heading) then sits one level above its panels and the panels inside an untitled group or a section stay at this level, a titled group nests as ever (default: panels one below the title, a group nests one deeper)
 * @property {string} [label] the region's accessible name (default: the title)
 * @property {string} [locale] how times are printed (default: the page's)
 * @property {Object<string, Object>} [libraries] the libraries a kind draws with, given by the host (drishti-chart, drishti-graph); else
 *   the ones on the page, else loaded by drishti-core's loader the first time a view has such a panel
 * @property {(function(): Promise<Object>|boolean)} [geo] the map helper of map panels (world, region, find, option, codeOf): by default
 *   drishti-chart's geo part (loaded the first time a view has a map, with the vendored Natural Earth shapes); a host's own function
 *   overrides it; false: no maps (a map panel says so in words)
 * @property {string} [mapsBase] the folder of the map shapes for the default helper (default: the static root's vendor/echarts/maps/)
 * @property {function(): Promise<void>} [gl] loads the 3D engine for a surface's 3D view
 * @property {{notify: ?function(Object, Object): void, run: ?function(Object, Object): void, bind: ?function(Object): *}} [host] the host's hooks for the screen's
 *   state and effects (contract 1.2). notify(effect, where) shows a notify effect {do, text, tone}; run(effect, where) runs a host effect {do, action, with}
 *   (Elements never runs one); bind({state, params}) is the next bind after a click wrote state: state is every value as text (null: cleared, its default
 *   stands), params the same as state.<id> request parameters; it answers the new ViewModel (or a promise of one), of which only the panels the changed
 *   states' reads name are drawn again (req.panels names them, null for the whole view: a host may ask its server for only those). Without bind
 *   the values are kept and nothing is drawn again (a control's change re-reads a view given by its address). where is {panel, trigger, mark}.
 * @property {function(string, {state: Object, params: Object}): (Array|Object|Promise)} [overlay] contract 1.5: binds an overlay when it opens: the host asks its server for the
 *   overlay's panels (a bind request that names `overlay=<id>` with the state) and answers them (an array of PanelViews, or an object with `panels`); without it the
 *   overlay is drawn from the panels the ViewModel holds. host.post({panel, trigger, values}) posts a form (the host sends it with its own sign-in) and answers the
 *   FormAnswer; host.file(file, {accept, field, panel}) keeps a file a `file` field was given and answers its handle (text); the painter never uploads one
 * @property {function({table: string, query?: Object, base?: string}, {asOf: *}): Object} [rdp] the page's source of a Data Protocol table for a dataset `{rdp: {table, query?, base?}}`: makes
 *   the drishti-data rdpSource (the view's as-of value is given while it reads the past); drishti-views imports nothing of drishti-data. Without it such a dataset's panels say so
 * @property {(boolean|Object)} [asOf] the view follows an as-of control: true (the page's shared bus) or a bus (or {bus}) that carries asof.changed; a
 *   past value marks the view historical (dv-historical, a banner line, the historical event) and, when it says actionsDisabled, refuses what writes (the
 *   blocked event); handle.past is the state (set(on, {value, actionsDisabled}) by hand). A ViewModel with historical: true starts so
 * @property {import('./drishti_views-live.js').LiveOptions} [live] the view's live stream over drishti-events (subscribed after the first paint)
 * @property {{panel: function(Object, Object): void, gone: function(string): void}} [linked] a linked painter (drishti-linked's linkedPainter): the view calls panel(frame, panel) each
 *   time it draws a panel and gone(id) when the panel leaves; it registers the panel with the page's coordinator and draws the panel's marks. This library never imports drishti-linked
 * @property {(string|Object<string, (string|number|boolean|null|string[]|number[])>|boolean)} [controls] the view's controls (ViewModel.controls) are drawn by the painter with drishti-inputs' components
 *   (in the bar under the title line, a side bar or a panel's header); a query text ("legs=2&ctl.when=2026-01-01..") or an object gives the values the
 *   reader had set (sent with every bind and added to a view's address); false: none drawn (the host draws its own and calls change()). A pick runs the
 *   control's change effects, then the host's bind with every value the reader set (ctl.<id>); without bind, a view given by its address is read again
 *   with them. The control-change event {control, value, values, query} tells the host first.
 */

function isView(v) { return v !== null && typeof v === 'object' && !Array.isArray(v) && typeof v.then !== 'function' && !(typeof Response !== 'undefined' && v instanceof Response); }

/** A painted view: what paint() answers. */
export class ViewHandle {
  /**
   * @param {HTMLElement} el the container
   * @param {PaintOptions} [options]
   */
  constructor(el, options) {
    this.el = el;
    this.options = Object.assign({ header: 'full', validate: 'warn', shadow: true }, options || {});
    this.listeners = new Map();
    this.stats = { paints: 0, patches: 0, ignored: 0, dropped: 0 };
    this.history = [];
    this.frames = new Map();
    this.picks = new Map();                                       // a select: multi panel's selected row keys (contract 1.4)
    this.ovl = null;
    this.vm = null;
    this.state = new StateStore();
    const given = controlValues(this.options.controls);
    /** the reader's control values (text by id) and the ids they set, kept across paints of the same handle */
    this.ctl = { values: given, touched: new Set(Object.keys(given)) };
    this.firing = Promise.resolve();
    this.disposed = false;
    this.lazyAsked = new Set(); this.lazyPending = []; this.lazyScheduled = false; this.lazyIO = null;
    this.prefix = 'dv' + (++counter) + '-';
    this.ctx = this.context();
    this.patcher = new Patcher(this);
    this.past = new Historical(this);
    this.host = this.mountRoot();
    this.root = h(this.ctx.doc, 'div', { cls: 'dv-view', attrs: { role: 'region', 'data-density': this.options.density || null } });
    this.root.addEventListener('keydown', (e) => this.onKey(e));
    this.host.appendChild(this.root);
    this.observe();
    let done;
    /** @type {Promise<ViewHandle>} the first paint is done (every panel drawn or in a state, or a card in its place) */
    this.ready = new Promise((r) => { done = r; });
    this.resolveReady = done;
    if (this.options.live) {
      this.ready.then(() => { if (!this.disposed && !this.liveLink) { this.liveLink = new LiveLink(this, this.options.live); this.liveLink.ready.catch((e) => this.emit('error', { code: 'view.live', error: e })); } });
    }
  }

  /** @private */
  context() {
    const self = this, o = this.options, doc = this.el.ownerDocument;
    const messages = Object.assign({}, MESSAGES, o.messages || {});
    let timeFmt = null;
    return {
      doc: doc, messages: messages, label: o.label || '',
      hb: Math.max(1, Math.min(5, Math.floor(o.headingLevel) || 2)), hl: o.panelLevel ? Math.max(2, Math.min(6, Math.floor(o.panelLevel) || 3)) : Math.max(1, Math.min(5, Math.floor(o.headingLevel) || 2)) + 1, pl: o.panelLevel ? Math.max(2, Math.min(6, Math.floor(o.panelLevel) || 3)) : 0,      // heading levels: the title, then its panels (options.headingLevel, default 2)
      uid: (s) => self.prefix + String(s).replace(/[^A-Za-z0-9_-]/g, '_'),
      hrefOf: (link) => (o.links && typeof o.links.href === 'function' ? safeHref(o.links.href(link)) : null),
      pivotHref: (source) => (o.links && typeof o.links.pivot === 'function' ? safeHref(o.links.pivot(source)) : null),                // host hook: where a table's rows open as a pivot
      helpHref: (p) => (o.links && typeof o.links.help === 'function' ? safeHref(o.links.help(p)) : null),       // host hook: the help page of a panel's kind
      viewRef: () => (self.vm && self.vm.ref && typeof self.vm.ref === 'object' ? self.vm.ref : null),         // the record the view is of: the ref a host hook answers with when the panel names none
      sutraHref: (name, version, ref) => (o.links && typeof o.links.sutra === 'function' ? safeHref(o.links.sutra(name, version, ref)) : null),   // host hook: where a Sutra opens
      connectorHref: (name, ref) => (o.links && typeof o.links.connector === 'function' ? safeHref(o.links.connector(name, ref)) : null),     // host hook: where a connector (a provenance Source) opens
      drillAt: (id) => (typeof o.drillAt === 'function' ? o.drillAt(id) : ''),
      open: (link, how) => self.openLink(link, how),
      frame: (c, p) => new PanelFrame(c, p),                      // a panel's own frame in a context (a group draws its panels in frames of their own)
      routeHref: (ref) => (o.links && typeof o.links.route === 'function' ? safeHref(o.links.route(ref)) : null),      // contract 1.5: host hook: the address of a RouteRef; the painter never builds one
      route: (ref) => self.emit('route', { route: ref }),
      linked: o.linked && typeof o.linked.panel === 'function' ? o.linked : null,
      styles: (name) => self.styles(name),
      emit: (name, detail) => self.emit(name, detail),
      selecting: (id) => !!(self.vm && Array.isArray(self.vm.selects) && self.vm.selects.some((x) => x && String(x.panel) === String(id) && x.by)),
      key: (k) => self.pressKey(k),
      back: () => self.back(),
      flash: (node) => self.flash(node),
      library: (name) => self.library(name),
      part: (name) => self.part(name),
      partStyles: (name) => self.partStyles(name),
      charts: () => self.charts(),
      tools: Object.assign({ filters: false, chart: false, tree: false, menus: false }, o.tableTools || {}),
      chartTable: (table, opener) => self.chartTable(table, opener),
      lazy: (id, el) => self.watchLazy(id, el),
      readOnly: () => !!(self.past && self.past.readOnly),
      selected: (id) => (self.picks.get(String(id)) || []).slice(),
      setSelection: (id, keys, extra) => self.setSelection(id, keys, extra),
      fire: (id, trigger, mark, values) => self.fire(id, trigger, mark, values).catch(() => null), /* silent: the host's failures are emitted as the view's error events (view.post, view.check) */
      hook: (n) => (o.host && typeof o.host[n] === 'function' ? o.host[n].bind(o.host) : null),                      // a host hook by name (file, post, ...)
      menu: (id, a, b) => self.menu(id, a, b),
      root: self.root,
      checkForm: (id, values) => self.checkForm(id, values),
      submitForm: (id, values) => self.fire(id, 'submit', 0, values, true),
      ask: (text) => (o.host && typeof o.host.confirm === 'function' ? Promise.resolve(o.host.confirm(text)).then((v) => v === true) : ask(self.ctx, text)),
      // fail closed (G2 gate F10, owner O8): an action that names a permission is enabled only when the host answers exactly true; no hook, no answer, or any
      // other answer leaves it disabled (a page that wants every button passes allowed: () => true). The host still decides in run: Elements runs no host action.
      allowed: (name) => { try { return !!(o.host && typeof o.host.allowed === 'function') && o.host.allowed(name) === true; } catch (e) { return false; } },
      dataset: (name) => (self.datasets && typeof name === 'string' ? self.datasets.get(name) || null : null),
      tables: (ref) => (typeof o.tables === 'function' ? o.tables(ref) || null : null),
      density: o.density || null,
      place: (id) => { const l = self.vm && self.vm.layout && typeof self.vm.layout === 'object' ? self.vm.layout : null, p = l && l.place && typeof l.place === 'object' ? l.place[id] : null; return p && typeof p === 'object' ? p : null; },
      schemaEvery: o.liveSchemaMs > 0 ? o.liveSchemaMs : 15000,
      can: (what) => (what === 'geo' ? o.geo !== false : false),
      time: (iso) => {
        const d = new Date(iso);
        if (isNaN(d.getTime())) { return String(iso); }
        try { timeFmt = timeFmt || new Intl.DateTimeFormat(o.locale || undefined, { hour: '2-digit', minute: '2-digit', second: '2-digit' }); return timeFmt.format(d); } catch (e) { return String(iso); }
      }
    };
  }

  /** @private */
  mountRoot() {
    const el = this.el;
    if (this.options.shadow !== false && typeof el.attachShadow === 'function') {
      let sr = el.shadowRoot;
      if (!sr) { try { sr = el.attachShadow({ mode: 'open' }); } catch (e) { sr = null; } }
      if (sr) {
        while (sr.firstChild) { sr.removeChild(sr.firstChild); }
        if (this.hostSheets()) { this.sheets = []; adoptSheets(sr, this.options.sheets); return sr; }
        this.sheets = this.links(sr);
        return sr;
      }
    }
    this.sheets = [];
    if (this.hostSheets()) { adoptSheets(el.getRootNode ? el.getRootNode() : el.ownerDocument, this.options.sheets); } else { sheetPaths().forEach((p) => loadStyle(staticUrl(p))); }
    while (el.firstChild) { el.removeChild(el.firstChild); }
    return el;
  }

  /** @private whether the host styles the view (options.sheets): the painter then links no stylesheet */
  hostSheets() { return Array.isArray(this.options.sheets); }

  /** @private */
  links(sr) {
    const doc = this.el.ownerDocument, pack = this.packSheet(doc);
    if (pack) { this.styled = this.styled || new Set(); this.styled.add(pack.href); }          // a pack's one stylesheet stands for every sheet
    return (pack ? [pack.href] : sheetPaths().map((p) => staticUrl(p))).map((href) => {
      const l = doc.createElement('link');
      l.rel = 'stylesheet';
      l.href = href;
      const loaded = new Promise((r) => { l.addEventListener('load', r, { once: true }); l.addEventListener('error', r, { once: true }); });
      sr.appendChild(l);
      return loaded;
    });
  }

  /** @private */
  observe() {
    const win = this.el.ownerDocument.defaultView;
    if (win && typeof win.ResizeObserver === 'function') {
      this.ro = new win.ResizeObserver((entries) => {
        const w = entries[entries.length - 1].contentRect.width;
        this.width = w;
        if (this.layout) { this.layout.fit(w); }
      });
      this.ro.observe(this.root);
    }
  }

  /**
   * Reads and paints a source: a ViewModel, an address, a Response or a promise of one.
   * @param {*} source
   * @returns {ViewHandle}
   */
  load(source) {
    const t0 = now();
    if (isView(source)) {                       // drawn in a microtask: listeners attached right after paint() hear its events
      Promise.resolve().then(() => { if (!this.disposed) { this.show(source, t0); } });
      return this;
    }
    let p;
    if (typeof source === 'string') {
      source = this.withControls(source);
      this.src = source;
      const f = fetcher(this.options.fetch) || ((u, init) => fetch(u, init));
      p = Promise.resolve().then(() => f(source, { credentials: 'same-origin', headers: { Accept: 'application/json' } })).then((r) => {
        if (!r.ok) { throw Object.assign(new Error(r.status + ' ' + (r.statusText || '')), { status: r.status }); }
        return r.json();
      });
    } else if (source && typeof source.json === 'function') {
      p = source.json();
    } else if (source && typeof source.then === 'function') {
      p = source.then((x) => (x && typeof x.json === 'function' && !isView(x) ? x.json() : x));
    } else {
      Promise.resolve().then(() => { if (!this.disposed) { this.show(source, t0); } });
      return this;
    }
    this.root.setAttribute('aria-busy', 'true');
    p.then((vm) => { if (!this.disposed) { this.show(vm, now()); } }, (e) => {
      if (this.disposed) { return; }
      this.card({ title: say(this.ctx.messages, 'viewFetch'), detail: String(e && e.message || e), retry: () => this.load(source) });
      this.emit('error', { code: 'view.fetch', status: e && e.status, error: e });
      this.settle();
    });
    return this;
  }

  /** @private */
  show(vm, t0) {
    const m = this.ctx.messages;
    if (!isView(vm)) {
      this.card({ title: say(m, 'viewInvalid'), detail: tx('the view is not a JSON object') });
      this.emit('error', { code: 'view.invalid', issues: [] });
      return this.settle();
    }
    const major = typeof vm.contract === 'string' ? Number(vm.contract.split('.')[0]) : SPECS[0];
    if (SPECS.indexOf(major) < 0) {
      this.card({ title: say(m, 'viewVersion', { major: major }), detail: 'contract ' + vm.contract });
      this.emit('error', { code: 'view.version', contract: vm.contract });
      return this.settle();
    }
    if (this.options.complete) { vm = complete(JSON.parse(JSON.stringify(vm)), 'ViewModel'); }
    if (this.options.validate !== 'off') {
      const r = validate(vm);
      if (r.issues.length) {
        this.emit('issues', { issues: r.issues });
        if (!r.ok && this.options.validate === 'refuse') {
          this.card({ title: say(m, 'viewInvalid'), issues: r.issues.filter((i) => i.level === 'error').map(formatIssue) });
          this.emit('error', { code: 'view.invalid', issues: r.issues });
          return this.settle();
        }
        if (!r.ok && typeof console !== 'undefined') { console.warn('drishti-views: the view has ' + r.issues.filter((i) => i.level === 'error').length + ' errors; it is drawn as far as it can be', r.issues.slice(0, 10).map(formatIssue)); }
      }
    }
    this.build(vm);
    this.stats.firstPaintMs = now() - t0;
    return this.settle(t0);
  }

  /** @private */
  build(vm) {
    if (this.repaint(vm)) { return; }
    const focus = this.controls ? this.controls.focused() : null;
    this.clear();
    this.vm = vm;
    this.state.load(vm.state);
    // contract 1.3: the host's reason words (the Data Protocol's maskReasons) for every mask chip the view draws; a 1.2 view has none
    if (vm.maskReasons && typeof vm.maskReasons === 'object' && !Array.isArray(vm.maskReasons)) { registerMaskReasons(vm.maskReasons); }
    const o = this.options, doc = this.el.ownerDocument, given = o.data && typeof o.data === 'object' ? o.data : {};
    this.dataEnv = { library: (n) => this.library(n), data: given, fetch: o.fetch,
      rdp: typeof o.rdp === 'function' ? (ref) => o.rdp(ref, { asOf: this.past && this.past.on ? this.past.value : null }) : null,
      where: { page: (doc.defaultView && doc.defaultView.location && doc.defaultView.location.href) || doc.baseURI || 'http://localhost/', view: this.src || null,
        allow: Array.isArray(given.allow) ? given.allow : [] } };
    this.datasets = datasetsOf(vm, this.dataEnv);
    const ctx = this.ctx, only = Array.isArray(this.options.panels) ? this.options.panels.map(String) : null;
    const panels = (Array.isArray(vm.panels) ? vm.panels : []).filter((p) => p && typeof p === 'object' && (!only || only.indexOf(String(p.id)) >= 0));
    ctx.label = this.options.label || (vm.title && (vm.title.pill || vm.title.id)) || (vm.ref && vm.ref.id) || '';
    this.screen = new Screen(ctx, vm, this.options.header);
    this.star();
    if (this.linkState) { this.screen.setLink(this.linkState); }
    panels.forEach((p) => { if (!this.frames.has(String(p.id))) { this.frames.set(String(p.id), new PanelFrame(ctx, p)); } });
    this.layout = new Layout(ctx, arrange(Object.assign({}, vm, { panels: panels })), this.frames);
    this.root.classList.toggle('dv-dense', !!(vm.layout && typeof vm.layout === 'object' && vm.layout.density === 'compact'));   // layout.density: the dense screen
    this.root.setAttribute('aria-labelledby', this.screen.title.id);
    if (this.options.label) { this.root.setAttribute('aria-label', this.options.label); this.root.removeAttribute('aria-labelledby'); }
    this.controls = this.options.controls === false ? null : new Controls(this, vm.controls, { drawn: panels.map((p) => String(p.id)), all: !only, submit: vm.submit });
    const side = this.controls ? this.controls.mount(this.screen, this.frames, focus) : null;
    const ps = vm.pageState && typeof vm.pageState === 'object' ? vm.pageState : null;
    const page = ps ? h(doc, 'div', { cls: 'dv-pagestate' }) : this.layout.element;      // contract 1.5: a whole-page state is drawn in place of the body, announced as an alert
    if (ps) { Promise.all([this.part('pages'), this.partStyles('pages')]).then(([P]) => { if (this.vm === vm) { page.appendChild(P.alertEl(this.ctx, ps, true)); } }).catch((e) => this.emit('error', { code: 'view.pagestate', error: e })); }
    this.root.append(this.screen.element, side ? h(this.ctx.doc, 'div', { cls: 'dv-ctl-split' }, [side, page]) : page);
    this.screen.back.hidden = !this.history.length;
    this.layout.fit(this.width || 1280);
    this.layout.mounted();
    this.markPicked();
    this.dragOn(vm);
    if (vm.historical === true && !this.past.on) { this.past.set(true, { value: vm.asOf, actionsDisabled: true }); } else { this.past.apply(); }
  }

  /** @private the datasets of a view with new rows and nothing else new: each with its rows now; null when more changed (the view is built again) */
  freshRows(old, vm) {
    const a = old.datasets || {}, b = vm.datasets || {}, out = [];
    for (const n of Object.keys(b)) {
      const ds = this.datasets && this.datasets.get(n), x = a[n], y = b[n];
      if (JSON.stringify(x) === JSON.stringify(y)) { continue; }
      if (!ds || !x || !ds.held || !y.values || JSON.stringify(x.fields) !== JSON.stringify(y.fields)) { return null; }
      const f = ds.fields.map((q) => q.name);
      out.push({ ds, def: y, rows: y.values.map((v) => { const r = {}; f.forEach((q, i) => { r[q] = v[i]; }); return r; }) });
    }
    return out;
  }

  /**
   * @private A new ViewModel of the shape already painted (the same panels of the same kinds in the same order, and everything else the same but the
   * panels' content, the strip, the provenance and the state) is drawn into the frames in place: the chart, the table and the controls the reader holds
   * stay the elements they were (live redraw, a re-ask). Anything else is a new view, built from nothing.
   * @param {Object} vm
   * @returns {boolean} whether it was drawn in place
   */
  repaint(vm) {
    const old = this.vm;
    if (!old || !this.layout || !this.screen || this.disposed || old.pageState || vm.pageState) { return false; }
    const ids = (v) => (Array.isArray(v.panels) ? v.panels.map((p) => String(p && p.id) + ':' + String(p && p.kind)).join('\u0001') : '');
    const shape = (v) => JSON.stringify(Object.assign({}, v, { panels: null, strip: null, provenance: null, state: null, datasets: null }));          // the datasets are the panels' content (rows), not its shape
    if (ids(old) !== ids(vm) || shape(old) !== shape(vm)) { return false; }
    const fresh = this.freshRows(old, vm);          // new rows: each dataset takes them as a reset, the panels that follow it draw them in place
    if (!fresh) { return false; }
    this.vm = vm;
    fresh.forEach((f) => { f.ds.def = f.def; f.ds.apply({ reset: f.rows }); });
    this.state.load(vm.state);
    if (vm.maskReasons && typeof vm.maskReasons === 'object' && !Array.isArray(vm.maskReasons)) { registerMaskReasons(vm.maskReasons); }
    (Array.isArray(vm.strip) ? vm.strip : []).forEach((c, i) => this.screen.setCell(i, c));
    this.screen.setProvenance(vm.provenance);
    if (this.linkState) { this.screen.setLink(this.linkState); }
    vm.panels.forEach((p) => { const f = p && this.frames.get(String(p.id)); if (f) { f.draw(p); } });
    this.markPicked();
    this.dragOn(vm);
    return true;
  }

  /** @private */
  card(o) {
    this.clear();
    this.root.appendChild(problemCard(this.ctx, o));
  }

  /** @private */
  settle(t0) {
    this.root.removeAttribute('aria-busy');
    const sheets = Promise.all(this.sheets || []);
    sheets.then(() => this.raf(() => {
      if (this.disposed) { return; }
      if (t0 !== undefined) { this.stats.readyMs = now() - t0; }
      this.emit('ready', {});
      this.resolveReady(this);
    }));
    return this;
  }

  /** @private */
  clear() {
    if (this.drag) { this.drag.destroy(); this.drag = null; }
    this.dropLazy();
    if (this.controls) { this.controls.dispose(); this.controls = null; }
    this.frames.forEach((f) => f.dispose());
    this.frames.clear();
    this.picks.clear();
    this.layout = null;
    this.screen = null;
    this.patcher.queue.length = 0;
    this.patcher.frozen = false;
    this.root.classList.remove('dv-frozen');
    while (this.root.firstChild) { this.root.removeChild(this.root.firstChild); }
  }

  /** @private */
  raf(fn) {
    const win = this.el.ownerDocument.defaultView;
    if (win && typeof win.requestAnimationFrame === 'function') { win.requestAnimationFrame(fn); } else { setTimeout(fn, 0); }
  }

  /**
   * The ViewModel as it stands, patches applied.
   * @returns {?Object}
   */
  get viewModel() { return this.vm; }

  /**
   * A new ViewModel (or address) for the same container.
   * @param {*} source
   * @returns {Promise<ViewHandle>}
   */
  update(source) {
    let done;
    this.ready = new Promise((r) => { done = r; });
    this.resolveReady = done;
    this.load(source);
    return this.ready;
  }

  /**
   * Applies a frame of the live stream ({seq, patches}) or a list of patches, in the next animation frame.
   * @param {(Object|Object[])} frame
   * @returns {boolean} false when the frame was dropped (not newer than the last applied)
   */
  patch(frame) { return this.disposed || !this.vm ? false : this.patcher.push(frame); }

  /**
   * One panel: its frame element, the panel as drawn, and its body.
   * @param {string} id
   * @returns {?{element: HTMLElement, body: HTMLElement, panel: Object, state: string}}
   */
  panel(id) {
    const f = this.frames.get(String(id));
    return f ? { element: f.element, body: f.body, panel: f.panel, state: f.element.getAttribute('data-state') } : null;
  }

  /**
   * Listens to the view's events: ready, error, issues, link*, key*, patch, navigate, pick (a row with a pick: {panel, pick, ev}), dispose (* cancelable). Each is also a DOM event
   * elements-view:<name> on the container.
   * @param {string} name
   * @param {function(Object): void} fn receives {type, detail, preventDefault}
   * @returns {function(): void} stops listening
   */
  on(name, fn) {
    if (EVENTS.indexOf(name) < 0) { throw new Error('drishti-views: no event ' + name + '; the events are ' + EVENTS.join(', ')); }
    if (!this.listeners.has(name)) { this.listeners.set(name, new Set()); }
    this.listeners.get(name).add(fn);
    return () => { const s = this.listeners.get(name); if (s) { s.delete(fn); } };
  }

  /** @private a row or bar that carries a pick, in a panel the ViewModel's selects name, sets that control (the same value again clears it) */
  selectFrom(d) {
    const s = this.vm && Array.isArray(this.vm.selects) ? this.vm.selects.find((x) => x && String(x.panel) === String(d.panel) && typeof x.by === 'string' && x.by) : null;
    if (!s || typeof d.pick !== 'string') { return; }
    const c = Array.isArray(this.vm.controls) ? this.vm.controls.find((x) => x && x.id === s.by) : null, now = this.ctl.values[s.by] === d.pick ? '' : d.pick;
    this.change(s.by, c && c.kind === 'multi-select' ? (now ? [now] : []) : now);
    if (this.controls) { this.controls.say(now ? say(this.ctx.messages, 'ctlSet', { label: (c && c.label) || s.by, value: now }) : say(this.ctx.messages, 'ctlCleared', { label: (c && c.label) || s.by })); }
  }

  /** @private the rows and bars whose pick is the value of the control their panel sets are marked selected (aria-selected, .dv-picked) */
  markPicked() {
    if (!this.vm || !Array.isArray(this.vm.selects) || !this.root) { return; }
    this.vm.selects.forEach((s) => {
      if (!s || !s.by) { return; }
      const f = this.frames.get(String(s.panel)), v = this.ctl.values[s.by];
      if (f) { f.element.querySelectorAll('[data-pick]').forEach((r) => { const on = v !== undefined && v !== '' && r.getAttribute('data-pick') === v; r.setAttribute('aria-selected', on ? 'true' : 'false'); r.classList.toggle('dv-picked', on); }); }
    });
  }

  /** @private */
  emit(name, detail) {
    if (name === 'pick' && detail) { this.selectFrom(detail); }
    let prevented = false;
    const ev = { type: name, detail: detail, preventDefault: () => { if (CANCELABLE[name]) { prevented = true; } } };
    (this.listeners.get(name) || []).forEach((fn) => { try { fn(ev); } catch (e) { if (typeof console !== 'undefined') { console.error(e); } } });
    const win = this.el.ownerDocument.defaultView;
    if (win && typeof win.CustomEvent === 'function') {
      const de = new win.CustomEvent('elements-view:' + name, { detail: detail, bubbles: true, composed: true, cancelable: !!CANCELABLE[name] });
      if (!this.el.dispatchEvent(de)) { prevented = true; }
    }
    return !prevented;
  }

  /** @private */
  openLink(link, how) {
    if (!this.emit('link', { link: link })) { return false; }
    if (how && how.follow === false) { return true; }
    const resolve = this.options.links && this.options.links.resolveView;
    if (typeof resolve === 'function') {
      Promise.resolve(resolve(link)).then((next) => {
        if (!next || this.disposed) { return; }
        if (this.vm) { this.history.push(this.vm); }
        this.emit('navigate', { link: link, depth: this.history.length });
        this.load(next);
      }, (e) => this.emit('error', { code: 'view.fetch', error: e, link: link }));
    }
    return true;
  }

  /**
   * Opens a Link the way a click on it does: the cancelable link event, then the host's resolveView, painted in place.
   * @param {Object} link
   * @returns {boolean} false when a listener cancelled it
   */
  open(link) { return this.openLink(link); }

  /** @private contract 1.13: the drag part (views.part/drag), loaded only for a view that offers a drag, reorder, move or drop, or an action that sends a selection */
  dragOn(vm) {
    if (this.drag) { this.drag.update(vm); return; }
    if (!/"(reorder|reparent|drag|drop|each)"|"move":\[/.test(JSON.stringify(vm.panels || []))) { return; }
    this.part('drag').then((P) => {
      if (this.vm !== vm || this.disposed || this.drag) { return; }
      this.drag = P.viewDrag({ root: this.root, vm: vm, frames: this.frames, emit: (n, d) => this.emit(n, d), selected: (id) => this.ctx.selected(id), on: (n, f) => this.on(n, f) });
    }).catch((e) => this.emit('error', { code: 'view.drag', error: e }));
  }

  /**
   * The host's answer to a move or a reorder the view raised (contract 1.13): without a refusal the item stays at its target until the host
   * draws its data; with {refused: words} it goes back with the server's words on it.
   * @param {string} panel
   * @param {string} key
   * @param {{refused?: (string|boolean), words?: string}} [result]
   * @returns {void}
   */
  answerMove(panel, key, result) { if (this.drag) { this.drag.answer(panel, key, result); } }

  /**
   * Goes back to the view before the last one opened in place.
   * @returns {boolean} whether there was one
   */
  back() {
    if (!this.history.length) { return false; }
    const vm = this.history.pop();
    this.emit('navigate', { back: true, depth: this.history.length });
    this.show(vm, now());
    return true;
  }

  /** @private */
  pressKey(k) {
    if (!this.emit('key', { key: k.key, action: k.action, panel: k.panel || null, link: k.link || null })) { return; }
    if (k.action === 'panel' && k.panel) {
      const f = this.frames.get(String(k.panel));
      if (f) { f.element.hidden = false; f.element.scrollIntoView({ block: 'nearest' }); f.element.focus({ preventScroll: true }); }
    } else if (k.action === 'link' && k.link) {
      this.openLink(k.link);
    }
  }

  /** @private */
  onKey(e) {
    if (!this.options.keys || !this.vm || !Array.isArray(this.vm.keys) || e.altKey || e.ctrlKey || e.metaKey) { return; }
    const k = this.vm.keys.find((x) => x && x.key === e.key && x.action !== 'denied');
    if (k) { e.preventDefault(); this.pressKey(k); }
  }

  /** @private */
  flash(node) {
    const win = this.el.ownerDocument.defaultView;
    if (!node.animate || (win && win.matchMedia && win.matchMedia('(prefers-reduced-motion: reduce)').matches)) { return; }
    node.animate([{ opacity: 0.35 }, { opacity: 1 }], { duration: 450, easing: 'ease-out' });
  }

  /**
   * The screen's state values now (contract 1.2), id to value, the empty ones left out.
   * @returns {Object<string, *>}
   */
  get stateValues() { return this.state.values(); }

  /**
   * Fires a trigger on a mark of a panel as a click does (a row, a bar, a point, a step, an event, a candle, a figure): the mark's effect
   * list runs in order (set, toggle, clear on the state; notify and host go to the host's hooks), the state goes back to the host's bind, and the
   * panels the changed states' reads name are drawn again from the ViewModel it answers. Triggers run one after the other.
   * @param {string} panel the panel's id
   * @param {string} trigger row-click, bar-click, point-click, submit or cancel (a form panel), or action (a panel's button)
   * @param {number} [mark=0] the mark's place, in the order the specification counts them (an action's place in the panel's list)
   * @param {Object} [values] a form's submitted values (event.<field> in its effects)
   * @param {boolean} [checked=false] the values were checked already (the form drawn by the painter checks them as the reader submits)
   * @returns {Promise<{effects: Object[], problems: Object[], state: Object<string, *>}>} effects as run; problems: RCH-5001 for a panel, trigger or mark the screen does not have (nothing runs)
   */
  fire(panel, trigger, mark, values, checked) {
    if (this.past.blocks(panel, trigger)) { return Promise.resolve({ effects: [], problems: [], state: this.state.values() }); }
    const job = this.firing.then(() => this.runFire(panel, trigger, mark, values, checked));
    this.firing = job.catch(() => null);   // silent: only the queue goes on; the caller's own promise carries the failure
    return job;
  }

  /**
   * A control's change (contract 1.2): the control takes the value and its change effects run in order with that value as the event, the
   * state and the control go back to the host's bind, and the panels that read them are drawn again. A control the screen lacks is refused
   * (RCH-5001; nothing runs). The painter's own controls call it when the reader picks a value; a host that draws its own (controls: false) calls it.
   * @param {string} control the control's id
   * @param {*} value the new value (a list for a multi-select)
   * @returns {Promise<{effects: Object[], problems: Object[], state: Object<string, *>}>}
   */
  change(control, value) {
    const job = this.firing.then(() => this.runFire(null, 'change', 0, undefined, false, control, value));
    this.firing = job.catch(() => null);   // silent: only the queue goes on; the caller's own promise carries the failure
    return job;
  }

  /**
   * The problems the host's check hook answers for a form's values (the form's rules, required fields and limits: evaluated by the Rachana
   * runtime, never here), as RCH-5003 problems; the values naming a field the form lacks are refused first (RCH-5001). No hook: none.
   * @private
   * @param {string} id the form panel's id
   * @param {Object} values
   * @returns {Promise<Object[]>}
   */
  async checkForm(id, values) {
    const panel = this.panelOf(id), found = resolveWire(panel, String(id), 'submit', { values: values });
    if (found.problems.length) { this.emit('refused', { panel: String(id), problems: found.problems }); return found.problems; }
    const check = this.options.host && this.options.host.check;
    if (typeof check !== 'function') { return []; }
    let got;
    try { got = await check({ panel: String(id), form: panel.form, values: found.event }); } catch (x) { this.emit('error', { code: 'view.check', error: x }); return []; }
    if (got && !Array.isArray(got) && Array.isArray(got.problems)) { got = got.problems; }
    const problems = (Array.isArray(got) ? got : []).map((p) => (typeof p === 'string' ? { message: p } : p)).filter((p) => p && typeof p.message === 'string')
      .map((p) => ({ code: typeof p.code === 'string' ? p.code : 'RCH-5003', message: p.message, severity: p.severity || 'error' }));
    if (problems.length) { this.emit('refused', { panel: String(id), problems: problems }); }
    return problems;
  }

  /**
   * A panel's selected row keys (the painter's `selection` of the panel, in the order shown), reported by its kind; the bulk bar follows.
   * @param {string} id the panel's id
   * @param {Array} keys
   * @param {Object} [extra] more words for the select event (the dataset)
   * @returns {void}
   */
  setSelection(id, keys, extra) {
    id = String(id);
    keys = (Array.isArray(keys) ? keys : []).map((k) => (typeof k === 'number' ? k : String(k)));
    const was = this.picks.get(id) || [];
    if (!keys.length) { this.picks.delete(id); } else { this.picks.set(id, keys); }
    const frame = this.frames.get(id);
    if (frame && typeof frame.selected === 'function') { frame.selected(keys.length); }
    if (keys.length || was.length) { this.emit('select', Object.assign({ panel: id }, extra || {}, { keys: keys.slice() })); }
  }

  /** @private */
  async runFire(id, trigger, mark, values, checked, control, value) {
    const hostHooks = this.options.host || {}, direct = trigger === 'row-action' || trigger === 'menu-action', pan = trigger === 'change' || direct ? null : this.panelOf(id);
    let found, where;
    if (trigger === 'change') {
      const ctl = (Array.isArray(this.vm && this.vm.controls) ? this.vm.controls : []).find((c) => c && String(c.id) === String(control));
      found = resolveWire(null, String(control), 'change', { control: ctl || null, value: value });
      where = { control: String(control), trigger: 'change', value: value };
      id = control;
    } else if (direct) {        // contract 1.5: a row's or a menu's own action: its effects run as an action's
      const off = mark && typeof mark.disabled === 'string';
      found = { problems: off ? [{ code: 'RCH-5001', message: "action '" + (mark && mark.id) + "' is disabled: " + mark.disabled }] : [], effects: mark && Array.isArray(mark.effects) ? mark.effects.filter(isObject) : [], event: null };
      where = { panel: String(id), trigger: trigger, actionId: mark && mark.id };
    } else if (trigger === 'submit' || trigger === 'cancel' || trigger === 'action' || (pan && pan.kind === 'host')) {
      const panel = pan;
      found = resolveWire(panel, String(id), trigger, { mark: mark, values: values });
      where = { panel: String(id), trigger: trigger, mark: mark || 0 };
      const act = trigger === 'action' && panel && Array.isArray(panel.actions) ? panel.actions.filter(isObject)[mark || 0] : null;
      if (act && act.bulk === true && !found.problems.length) {        // bulk: the request carries the keys
        const keys = (this.picks.get(String(id)) || []).slice();
        if (panel.select !== 'multi') { return { effects: [], problems: [], state: this.state.values() }; }
        where.keys = keys;
        found.event = { keys: keys.slice() };
      }
      if (!found.problems.length && trigger === 'submit' && !checked) { found = { problems: await this.checkForm(id, values || {}), effects: found.effects, event: found.event }; }
    } else {
      found = resolveFire(this.panelOf(id), String(id), trigger, mark);
      where = { panel: String(id), trigger: trigger, mark: mark || 0 };
    }
    if (found.problems.length) {
      return { effects: [], problems: found.problems, state: this.state.values() };
    }
    if ((trigger === 'submit' || trigger === 'cancel') && typeof hostHooks.post === 'function') {      // contract 1.5: the host posts and answers with the one FormAnswer
      let ans;
      try { ans = await hostHooks.post({ panel: String(id), trigger: trigger, values: found.event }); } catch (x) { this.emit('error', { code: 'view.post', error: x }); return { effects: [], problems: [], state: this.state.values() }; }
      return this.answer(id, ans, where);
    }
    if (trigger === 'change') { this.takeControl(String(control), value); }
    const done = trigger === 'change' || trigger === 'submit' || trigger === 'cancel' || (pan && pan.kind === 'host') ? this.state.run(found.effects, found.event) : trigger === 'action' || direct ? this.state.run(found.effects, found.event || null) : this.state.run(found.effects);
    await this.land(done, where, trigger === 'change' ? [{ id: String(control), value: value }] : []);
    return { effects: done.ran, problems: [], state: this.state.values() };
  }

  /** @private what a run of effects leaves: the host's hooks, the state back to its bind, then the overlays the effects open and close */
  async land(done, where, ctlChanged) {
    const hooks = this.options.host || {};
    done.ran.forEach((e) => {
      const hook = e.do === 'notify' ? hooks.notify : e.do === 'host' ? hooks.run : null;
      if (e.do === 'notify' || e.do === 'host') {
        this.emit(e.do, Object.assign({}, e, where));
        if (typeof hook === 'function') { try { hook(e, where); } catch (x) { this.emit('error', { code: 'view.host', error: x }); } }
      }
    });
    if (done.changed.length || ctlChanged.length) {
      if (done.changed.length) { this.emit('state-change', { changed: done.changed, values: this.state.values(), panel: where.panel || null, trigger: where.trigger, mark: where.mark }); }
      await this.rebind(done.changed, ctlChanged);
    }
    for (const e of done.ran) { if (e.do === 'open') { await this.openOverlay(e.overlay); } else if (e.do === 'close') { await this.closeOverlay(e.overlay); } }
  }

  /**
   * The answer to a form the host posted (contract 1.5, FormAnswer {outcome, problems?, effects?, notice?, go?}): the problems shown at their fields (or at the form),
   * a refused answer runs nothing; a sent or cancelled one runs its effects (state writes go into the next bind; notify, host, open and close are handed on), shows its
   * notice and follows go through the route hook (the cancelable route event). A host that posts by itself calls this with what the server answered.
   * @param {string} panel the form panel's id
   * @param {Object} ans the FormAnswer
   * @param {Object} [where] {panel, trigger, mark}
   * @returns {Promise<{effects: Object[], problems: Object[], state: Object<string, *>, outcome: string}>}
   */
  answer(panel, ans, where) { return this.overlayPart().then((P) => P.apply(this, String(panel), ans, where)); }

  /** @private a panel as the screen has it: drawn in a frame, drawn by an open overlay, or bound in an overlay of the ViewModel */
  panelOf(id) {
    id = String(id);
    const f = this.frames.get(id) || (this.ovl && this.ovl.frame(id));
    if (f) { return f.panel; }
    for (const o of (this.vm && Array.isArray(this.vm.overlays) ? this.vm.overlays : [])) {
      const p = o && Array.isArray(o.panels) ? o.panels.find((x) => x && String(x.id) === id) : null;
      if (p) { return p; }
    }
    return null;
  }

  /** @private the overlays part (the manager, the answer's words, the menu, the form's extra fields), loaded the first time */
  overlayPart() { return Promise.all([this.part('overlays'), this.partStyles('overlays')]).then((b) => b[0]); }

  /**
   * Opens an overlay (contract 1.5; the effect {do: open, overlay}): a dialog or a drawer over the view, its panels bound by the host's `options.overlay(id, {state, params})`
   * (panels, or an object with them) or, without it, as the ViewModel holds them. At most two are open: a third closes the top one.
   * @param {string} id
   * @returns {Promise<boolean>} whether it is open
   */
  openOverlay(id) { return this.overlayPart().then((P) => { this.ovl = this.ovl || P.overlays(this); return this.ovl.open(String(id)); }); }

  /**
   * Closes an overlay (the effect {do: close, overlay?}); with none named, the one on top.
   * @param {string} [id]
   * @returns {Promise<boolean>} whether one was closed
   */
  closeOverlay(id) { return this.ovl ? this.ovl.close(id === undefined || id === null || id === true ? null : String(id)) : Promise.resolve(false); }

  /** The ids of the overlays open now, the first opened first. @returns {string[]} */
  get openOverlays() { return this.ovl ? this.ovl.ids() : []; }

  /**
   * Opens the card of a mark (contract 1.6 `tooltip`, `drill-to`): a bottom sheet on a phone, a card anchored to the mark on a wide screen, over the view. Its panels are the
   * tooltip page's, asked of the host's server (spec.ask) or given (spec.panels); buttons Drill through (spec.drill {page, field}: runs the host effect analytic.goto-page),
   * Filter page (only with spec.onFilter) and Close; Escape closes it and gives the focus back. One card at a time.
   * @param {{id?: string, title: string, mark?: Object, anchor?: Object, sheet?: boolean, ask?: function(Object): Promise<Object>, panels?: Object[], drill?: Object, onFilter?: function(Object): *, onAction?: function(Object): *}} spec
   * @returns {Promise<{el: HTMLElement, close: function(string=): void}>}
   */
  markCard(spec) { return this.overlayPart().then((P) => { this.ovl = this.ovl || P.overlays(this); return P.markCard(this, spec); }); }

  /** The card open now, or null. @returns {?{el: HTMLElement, close: function(string=): void}} */
  get openCard() { return this.openMark || null; }

  /** Opens (or closes) the star menu of a page's bookmarks under a button. @param {HTMLElement} button @param {Object} spec @returns {Promise<void>} */
  starMenu(button, spec) { return this.overlayPart().then((P) => P.starMenu(this, button, spec)).catch((e) => this.emit('error', { code: 'view.bookmarks', error: e })); }

  /** Hands a host effect to the host (options.host.run and the `host` event) as an effect of the view runs one; Elements runs nothing itself. @param {string} action @param {Object} [withArgs] @param {Object} [where] @returns {Promise<void>} */
  runHost(action, withArgs, where) { return this.land({ ran: [{ do: 'host', action: String(action), with: withArgs || {} }], changed: [] }, where || { panel: null, trigger: 'host' }, []); }

  /** @private the star of a page's bookmarks (options.bookmarks: a list, or {list, current, save, onSave, onApply}) in the title bar: one button, one menu */
  star() {
    const b = this.options.bookmarks, spec = Array.isArray(b) ? { list: b } : (b && typeof b === 'object' ? b : null), doc = this.el.ownerDocument;
    if (!spec || (!(Array.isArray(spec.list) && spec.list.length) && !spec.save)) { return; }
    const bar = this.screen.element.querySelector('.dv-titlebar') || this.screen.element;
    const btn = h(doc, 'button', { cls: 'dv-star', text: '\u2605', attrs: { type: 'button', 'aria-haspopup': 'menu', 'aria-expanded': 'false', 'aria-label': say(this.ctx.messages, 'bookmarks'), title: say(this.ctx.messages, 'bookmarks'), 'data-star': '' },
      on: { click: () => this.starMenu(btn, spec) } });
    bar.appendChild(h(doc, 'span', { cls: 'dv-star-wrap' }, [btn]));
  }

  /** @private an action's menu (ActionView.menu): its entries, each an action of its own, opened under the button */
  menu(panel, a, button) { return this.overlayPart().then((P) => P.menu(this, String(panel), a, button)).catch((e) => this.emit('error', { code: 'view.menu', error: e })); }

  /** @private sends the state back to the host and draws what the changed states' reads name */
  async rebind(changed, controls, only) {
    controls = controls || [];
    let bind = this.options.host && this.options.host.bind;
    if (typeof bind !== 'function') {                   // no bind: a view given by its address is read again with the controls' values
      if ((!controls.length && !only) || typeof this.src !== 'string') { return false; }
      bind = (req) => this.reread(req);
    }
    let readers = only ? only.slice() : [];           // the panels the changed states and controls read (null: the whole view)
    const add = (names) => { if (only || readers === null) { return; } if (!Array.isArray(names)) { readers = null; return; } names.forEach((r) => { if (readers.indexOf(r) < 0) { readers.push(r); } }); };
    if (changed.length) { add(this.state.readers(changed)); }
    controls.forEach((c) => { const v = (Array.isArray(this.vm && this.vm.controls) ? this.vm.controls : []).find((x) => x && String(x.id) === c.id); add(v ? v.reads : null); });
    const state = this.state.request(), params = {}, ctl = {};
    changed.forEach((id) => { if (this.state.get(id) === null) { state[id] = null; } });
    Object.keys(state).forEach((id) => { if (state[id] !== null) { params['state.' + id] = state[id]; } });
    this.ctl.touched.forEach((id) => { const t = this.ctl.values[id]; ctl[id] = t == null ? '' : String(t); params['ctl.' + id] = ctl[id]; });   // every value the reader set, the changed one too
    const req = { state: state, params: params, changed: changed.slice(), panels: readers === null ? null : readers.slice() };   // panels: what is drawn again (null: the whole view)
    if (controls.length) { req.controls = ctl; }
    const busy = (on) => (readers === null ? Array.from(this.frames.keys()) : readers).map((r) => this.frames.get(String(r))).filter(Boolean).map((f) => f.element)
      .forEach((el) => { if (on) { el.setAttribute('aria-busy', 'true'); } else { el.removeAttribute('aria-busy'); } });
    if (controls.length || only) { busy(true); }
    let next;
    try { next = await bind(req); } catch (e) {
      busy(false);
      if (this.controls && controls.length) { this.controls.say(say(this.ctx.messages, 'ctlFailed', { detail: String((e && e.message) || e) })); }
      this.emit('error', { code: 'view.bind', error: e }); return true;
    }
    busy(false);
    if (this.disposed || !isView(next)) { return true; }
    if (this.options.complete) { next = complete(JSON.parse(JSON.stringify(next)), 'ViewModel'); }
    this.adopt(next, readers);
    if (this.ovl) { this.ovl.refresh(); }
    return true;
  }

  /**
   * A panel with load: "visible" and no data (contract 1.4) is drawn when it is near the viewport (200 px beyond it): the view's scroller is the
   * viewport. Panels that come near in the same frame go in one bind with panels: [ids], each id once. No IntersectionObserver, a print or
   * options.eager: all at once.
   * @private
   * @param {string} id
   * @param {HTMLElement} el the panel's frame
   * @returns {void}
   */
  watchLazy(id, el) {
    if (this.disposed || this.lazyAsked.has(id)) { return; }
    const win = this.el.ownerDocument.defaultView;
    const printing = !!(win && win.matchMedia && win.matchMedia('print').matches);
    if (this.options.eager === true || printing || !win || typeof win.IntersectionObserver !== 'function') { this.queueLazy(id); return; }
    if (!this.lazyIO) {
      this.lazyIO = new win.IntersectionObserver((entries) => {
        entries.forEach((e) => { if (e.isIntersecting) { const pid = e.target.getAttribute('data-panel'); this.lazyIO.unobserve(e.target); this.queueLazy(pid); } });
      }, { rootMargin: '200px' });
      this.lazyPrint = () => { this.lazyIO.disconnect(); Array.from(this.frames.keys()).forEach((k) => { const f = this.frames.get(k); if (f && f.element.getAttribute('data-state') === 'lazy') { this.queueLazy(k); } }); };
      win.addEventListener('beforeprint', this.lazyPrint);
    }
    this.lazyIO.observe(el);
  }

  /** @private stops watching the panels near the viewport (a new build, or the end) */
  dropLazy() {
    if (this.lazyIO) { this.lazyIO.disconnect(); const w = this.el.ownerDocument.defaultView; if (w) { w.removeEventListener('beforeprint', this.lazyPrint); } this.lazyIO = null; }
    this.lazyAsked.clear(); this.lazyPending.length = 0;
  }

  /** @private */
  queueLazy(id) {
    if (this.lazyAsked.has(id)) { return; }
    this.lazyAsked.add(id); this.lazyPending.push(id);
    if (this.lazyScheduled) { return; }
    this.lazyScheduled = true;
    this.raf(() => {
      this.lazyScheduled = false;
      const ids = this.lazyPending.splice(0);
      if (this.disposed || !ids.length) { return; }
      this.rebind([], [], ids).then((did) => {
        if (did === false) { ids.forEach((i) => { const f = this.frames.get(i); if (f && f.panel) { f.draw(Object.assign({}, f.panel, { empty: true })); } }); }   // nothing to ask: the panel says so
        this.emit('lazy', { panels: ids });
      });
    });
  }

  /** @private the ViewModel a bind answered: the named panels (and the strip) drawn again, else the whole view */
  adopt(next, readers) {
    const vm = this.vm, ids = (v) => (Array.isArray(v.panels) ? v.panels.map((p) => String(p && p.id)) : []);
    const same = vm && ids(vm).join('\u0001') === ids(next).join('\u0001');
    const partial = same && readers && readers.every((r) => r === 'strip' || this.panelOf(r)) && readers.indexOf('title') < 0 && !Array.isArray(this.options.panels);
    if (!partial) { this.show(next, now()); this.toldControls(null); this.emit('bound', { panels: ids(next), full: true }); return; }
    const drawn = [];
    readers.forEach((r) => {
      if (r === 'strip') {
        (Array.isArray(next.strip) ? next.strip : []).forEach((cell, i) => { if (this.screen && this.screen.setCell(i, cell) && Array.isArray(vm.strip)) { vm.strip[i] = cell; } });
        return;
      }
      const i = next.panels.findIndex((x) => x && String(x.id) === String(r)), frame = this.frames.get(String(r));
      if (i >= 0 && frame) { frame.draw(next.panels[i]); vm.panels[vm.panels.findIndex((x) => x && String(x.id) === String(r))] = next.panels[i]; drawn.push(String(r)); }
    });
    vm.state = next.state;
    if (next.overlays !== undefined) { vm.overlays = next.overlays; }          // an overlay's title follows the state
    if (next.controls !== undefined) { vm.controls = next.controls; if (this.controls) { this.controls.reconcile(next.controls); } }
    this.state.load(next.state);
    this.toldControls(drawn);
    this.emit('bound', { panels: drawn, full: false });
  }

  /** @private the status region says which panels a control's change drew again */
  toldControls(drawn) {
    this.markPicked();
    if (!this.controls) { return; }
    const m = this.ctx.messages, titles = (drawn || []).map((id) => { const f = this.frames.get(id); return f && f.panel && f.panel.title ? String(f.panel.title) : id; });
    this.controls.say(titles.length ? say(m, 'ctlUpdated', { panels: titles.join(', ') }) : say(m, 'ctlUpdatedAll'));
  }

  /** @private a control's value taken (a reader's pick or the host's change()): kept, shown, and told to the host */
  takeControl(id, value) {
    const t = requestText(value);
    this.ctl.values[id] = t === null ? '' : t;
    this.ctl.touched.add(id);
    if (this.controls) { this.controls.show(id); this.controls.keep(id, this.ctl.values[id]); }
    this.markPicked();
    this.emit('control-change', { control: id, value: value, values: this.controlValues, query: this.controlQuery() });
  }

  /**
   * The control values the reader set (text by id; a multi-select's joined with commas, a range from..to).
   * @returns {Object<string, string>}
   */
  get controlValues() { const out = {}; this.ctl.touched.forEach((id) => { out[id] = this.ctl.values[id]; }); return out; }

  /**
   * The control values the reader set as query text (ctl.legs=2&ctl.when=2026-01-01..), for the host's address or its own request.
   * @returns {string}
   */
  controlQuery() { return controlQuery(this.ctl.values, Array.from(this.ctl.touched)); }

  /** @private a view's address with the control values the reader set (ctl.<id>), the ones it had replaced */
  withControls(src) {
    if (!this.ctl.touched.size) { return src; }
    const doc = this.el.ownerDocument;
    let u;
    try { u = new URL(src, doc.baseURI); } catch (e) { return src; }
    Array.from(u.searchParams.keys()).filter((k) => k.indexOf('ctl.') === 0).forEach((k) => u.searchParams.delete(k));
    this.ctl.touched.forEach((id) => u.searchParams.set('ctl.' + id, this.ctl.values[id] == null ? '' : this.ctl.values[id]));
    return u.href;
  }

  /** @private the view read again from its address with the controls' and the state's values (the bind of a view without one) */
  reread(req) {
    let u;
    try { u = new URL(this.src, this.el.ownerDocument.baseURI); } catch (e) { return Promise.reject(e); }
    Array.from(u.searchParams.keys()).filter((k) => k.indexOf('ctl.') === 0 || k.indexOf('state.') === 0).forEach((k) => u.searchParams.delete(k));
    Object.keys(req.params).forEach((k) => u.searchParams.set(k, req.params[k]));
    this.src = u.href;                                   // a resync of the live stream reads the view with them too
    const f = fetcher(this.options.fetch) || ((x, init) => fetch(x, init));
    return Promise.resolve(f(u.href, { credentials: 'same-origin', headers: { Accept: 'application/json' } })).then((r) => {
      if (!r.ok) { throw Object.assign(new Error(r.status + ' ' + (r.statusText || '')), { status: r.status }); }
      return r.json();
    });
  }

  /**
   * Paint times and counts: firstPaintMs, readyMs, paints, patches applied, ignored and dropped, lastApplyMs.
   * @returns {Object<string, number>}
   */
  metrics() { return Object.assign({}, this.stats); }

  /** @private the stylesheet of a pack (drishti-elements.css) the page links, or null */
  packSheet(doc) {
    const l = doc.querySelector('link[rel~="stylesheet"][href$="/drishti-elements.css"], link[rel~="stylesheet"][href="drishti-elements.css"]');
    return l && l.href ? l : null;
  }

  /**
   * Adopts a library's sheets (and those of what it requires, as the manifest lists them) into the view's shadow root once; without a
   * shadow root they go to the page. A pack's one stylesheet, when the page links it, is what the shadow root takes.
   * @private
   * @param {string} name
   * @returns {Promise<void>}
   */
  styles(name) {
    const cut = name.indexOf('/');
    // a part ("tree.part/sequence"): the registry names the library that holds it, and that library's sheets are drawn
    if (cut > 0) { return need(name.slice(0, cut), name.slice(cut + 1)).then((held) => this.styles(held)); }
    const held = new Set(closureCss(PAINTER_LIBRARIES));                        // the painter already holds these (the core's and views')
    const css = closureCss([name]).filter((c) => !held.has(c));
    if (this.hostSheets()) { return Promise.resolve(); }                  // the host's sheets hold every rule
    if (this.host === this.el) { css.forEach((c) => loadStyle(staticUrl(c))); return Promise.resolve(); }
    this.styled = this.styled || new Set();
    const doc = this.el.ownerDocument;
    const pack = this.packSheet(doc);
    if (pack) {                                          // a pack's one stylesheet: the shadow root takes it once
      if (!this.styled.has(pack.href)) {
        this.styled.add(pack.href);
        const l = doc.createElement('link');
        l.rel = 'stylesheet';
        l.href = pack.href;
        const p = new Promise((r) => { l.addEventListener('load', r, { once: true }); l.addEventListener('error', r, { once: true }); });
        this.host.insertBefore(l, this.root);
        return p;
      }
      return Promise.resolve();
    }
    return Promise.all(css.filter((c) => !this.styled.has(c) && !/drishti_tokens\.css$/.test(c)).map((c) => {
      this.styled.add(c);
      const l = doc.createElement('link');
      l.rel = 'stylesheet';
      l.href = staticUrl(c);
      const p = new Promise((r) => { l.addEventListener('load', r, { once: true }); l.addEventListener('error', r, { once: true }); });
      this.host.insertBefore(l, this.root);
      return p;
    })).then(() => undefined);
  }

  /**
   * Adds the datasets a streamed panel brings (panel-add, panel-replace); a name the view already has keeps its rows.
   * @param {Object} defs name: Dataset
   * @returns {number} how many were added
   */
  addDatasets(defs) {
    if (!defs || typeof defs !== 'object' || !this.dataEnv) { return 0; }
    if (!this.datasets) { this.datasets = new Map(); }
    if (!this.vm.datasets || typeof this.vm.datasets !== 'object') { this.vm.datasets = {}; }
    const fresh = {};
    Object.keys(defs).forEach((n) => { if (!this.datasets.has(n)) { fresh[n] = defs[n]; } });
    datasetsOf({ datasets: fresh }, this.dataEnv).forEach((d, n) => { this.datasets.set(n, d); this.vm.datasets[n] = fresh[n]; });
    return Object.keys(fresh).length;
  }

  /**
   * A dataset of the painted view (contract 1.1): its fields, its rows (held, with rows patches applied) or its source.
   * @param {string} name
   * @returns {?import('./drishti_views-data.js').Dataset}
   */
  dataset(name) { return this.datasets ? this.datasets.get(String(name)) || null : null; }

  /**
   * A library (or a part, "tree.part/sequence") a kind draws with: the host's own (options.libraries), one already on the page, or loaded now by the kernel's loader.
   * @private
   * @param {string} name
   * @returns {Promise<Object>}
   */
  library(name) {
    const given = this.options.libraries && this.options.libraries[name];
    if (given) { return Promise.resolve(given); }
    const have = loaded(name), cut = name.indexOf('/');
    if (have) { return Promise.resolve(have); }
    if (cut <= 0) { return load(name); }
    // "tree.part/sequence": the registry names the library that holds the part
    return need(name.slice(0, cut), name.slice(cut + 1)).then((held) => loaded(held) || load(held));
  }

  /**
   * One of this family's lazy parts ('pages', 'makers', 'overlays', 'icons' ...): the host's own (options.libraries), else the library the registry names under views.part.
   * @private
   * @param {string} name
   * @returns {Promise<Object>}
   */
  part(name) { return this.library(PART_PREFIX + name); }

  /**
   * The sheets of one of this family's lazy parts, adopted as styles() does.
   * @private
   * @param {string} name
   * @returns {Promise<*>}
   */
  partStyles(name) { return this.styles(PART_PREFIX + name); }

  /**
   * The view's panel charts (drishti-chart's PanelCharts over this view's root), made the first time a chart is drawn.
   * @private
   * @returns {Promise<Object>}
   */
  charts() {
    if (!this.chartsP) {
      const win = this.el.ownerDocument.defaultView, o = this.options;
      this.chartsP = this.library('drishti-chart-panels').then((C) => {
        if (this.disposed) { throw new Error('disposed'); }
        this.panelCharts = new C.PanelCharts(this.host, { engine: () => this.engine(),
          tokensFrom: () => this.root, onLink: (l) => this.openLink(l), onPlaces: (el, places, note) => { if (typeof el.__dvPlaces === 'function') { el.__dvPlaces(places, note); } },
          interactOf: (el) => { const pn = el.closest('[data-panel]'), p = pn && this.panelOf(pn.getAttribute('data-panel')); return p ? p.interact : null; },
          onPoint: (m, el) => { const pn = el.closest('[data-panel]'); this.emit('point', Object.assign({ panel: pn ? pn.getAttribute('data-panel') : null }, m)); }, geo: typeof o.geo === 'function' ? o.geo : () => this.geoHelper(), gl: typeof o.gl === 'function' ? o.gl : () => this.gl3d(), graph: () => this.library('drishti-graph-core'), report: () => this.library('drishti-chart-report') });
        return this.panelCharts;
      });
    }
    return this.chartsP;
  }

  /**
   * The default 3D loader for a surface: drishti-chart's ensure3d (the vendored ECharts GL); rejects with the reason in words where WebGL is off.
   * @private
   * @returns {Promise<void>}
   */
  gl3d() {
    return this.library('drishti-chart-kinds').then((C) => (C && C.ensure3d ? C.ensure3d() : false)).then((ok) => {
      if (!ok) { throw new Error('this browser has no WebGL, or the 3D engine did not load'); }
    });
  }

  /**
   * The chart engine (ECharts): the page's own, else loaded the host's way (options.engine), else the vendored copy drishti-chart names.
   * @private
   * @returns {Promise<Object>}
   */
  engine() {
    const win = this.el.ownerDocument.defaultView, o = this.options;
    if (win.echarts) { return Promise.resolve(win.echarts); }
    if (!this.engineP) {
      const lib = manifest().libraries['drishti-chart-core'] || {};
      const go = typeof o.engine === 'function' ? Promise.resolve(o.engine()) : (lib.scripts || []).reduce((p, src) => p.then(() => loadScript(staticUrl(src))), Promise.resolve());
      this.engineP = go.then(() => { if (!win.echarts) { throw new Error('no chart engine'); } return win.echarts; });
      this.engineP.catch(() => { this.engineP = null; });
    }
    return this.engineP;
  }

  /**
   * Opens a table's rows as a chart in a dialog inside the view (tableTools.chart): drishti-chart's openTableChart, its engine and sheets.
   * @private
   * @param {{title: string, columns: string[], rows: Array<Array<*>>}} table
   * @param {HTMLElement} opener gets the focus back
   * @returns {Promise<Object>} the TableChart
   */
  chartTable(table, opener) {
    return Promise.all([this.library('drishti-chart-core'), this.engine(), this.styles('drishti-chart-core')]).then(([C]) => {
      if (this.disposed) { throw new Error('disposed'); }
      const t = new C.TableChart(this.root, table, { opener: opener, chart: { density: this.options.density || 'compact' } });
      this.emit('chart-table', { title: table.title || '', rows: table.rows.length });
      return t.open();
    }).catch((e) => { this.emit('error', { code: 'view.chart', error: e }); throw e; });
  }

  /**
   * The default map helper: drishti-maps' geoHelper (given by the host as libraries['drishti-maps'], else loaded), over the maps folder.
   * @private
   * @returns {Promise<Object>}
   */
  geoHelper() {
    const o = this.options, given = o.libraries && o.libraries['drishti-maps'], win = this.el.ownerDocument.defaultView;
    const part = given ? Promise.resolve(given) : this.library('drishti-maps');
    return part.then((P) => P.geoHelper({ base: o.mapsBase || staticUrl('vendor/echarts/maps/'), engine: () => win.echarts }));
  }

  /**
   * The live stream's connection on the view: a chip in the status line and the view marked stale while it is down.
   * @private
   * @param {?string} down the state's words' name (linkConnecting, linkReconnecting, linkOffline, linkRefused, linkClosed), or null when open
   * @returns {void}
   */
  setLink(down) {
    this.linkState = down;
    this.root.classList.toggle('dv-link-down', !!down);
    if (this.screen) { this.screen.setLink(down); }
  }

  /**
   * Stops everything, disposes every panel's drawing and empties the container.
   * @returns {void}
   */
  dispose() {
    if (this.disposed) { return; }
    this.clear();
    if (this.openMark) { this.openMark.close('dispose'); }
    if (this.ovl) { this.ovl.dispose(); this.ovl = null; }
    if (this.panelCharts) { this.panelCharts.dispose(); }
    if (this.ro) { this.ro.disconnect(); }
    this.dropLazy();
    this.patcher.stop();
    this.past.stop();
    if (this.liveLink) { this.liveLink.stop(); }
    this.disposed = true;
    this.emit('dispose', {});
    this.listeners.clear();
    if (this.host !== this.el) { while (this.host.firstChild) { this.host.removeChild(this.host.firstChild); } } else if (this.root.parentNode) { this.root.remove(); }
    if (HANDLES.get(this.el) === this) { HANDLES.delete(this.el); }
  }
}

/* the host's constructable sheets adopted by a root (a ShadowRoot or a Document), each once, after the ones it has */
function adoptSheets(root, sheets) {
  if (!root || !('adoptedStyleSheets' in root)) { return; }
  const have = root.adoptedStyleSheets;
  root.adoptedStyleSheets = have.concat(sheets.filter((x) => x && have.indexOf(x) < 0));
}

/** The libraries the painter itself stands on: their sheets (and those of what they require) are the view's own. */
const PAINTER_LIBRARIES = ['drishti-app', 'drishti-views-core'];

/** The sheets of libraries and of everything they require (the manifest's `requires` and `css`), deepest first, each once. */
function closureCss(names) {
  const known = manifest().libraries, seen = new Set(), out = [];
  const visit = (n) => {
    if (seen.has(n) || !known[n]) { return; }
    seen.add(n);
    (known[n].requires || []).forEach(visit);
    (known[n].css || []).forEach((c) => { if (out.indexOf(c) < 0) { out.push(c); } });
  };
  names.forEach(visit);
  return out;
}

function sheetPaths() {
  return closureCss(PAINTER_LIBRARIES).filter((c) => !/drishti_tokens\.css$/.test(c));
}

/**
 * Paints a view into an element (replacing what paint drew there before) and answers its handle.
 * @param {HTMLElement} el the container
 * @param {*} source a ViewModel, its address, a Response, or a promise of one
 * @param {PaintOptions} [options]
 * @returns {ViewHandle}
 * @example const view = paint(document.getElementById('orders'), '/views/orders.json'); view.ready.then(() => view.patch(frame));
 */
export function paint(el, source, options) {
  if (!el || typeof el.appendChild !== 'function') { throw new Error('paint: the first argument is the element to draw into'); }
  const old = HANDLES.get(el);
  if (old) { old.dispose(); }
  const handle = new ViewHandle(el, options);
  HANDLES.set(el, handle);
  return handle.load(source);
}

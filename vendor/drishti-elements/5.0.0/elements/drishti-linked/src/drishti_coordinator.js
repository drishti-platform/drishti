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
/* The one coordinator of a page's linking. Panels register with their ViewModel mapping (`interact`, read by drishti_interact.js); a brush is a typed
   context published on the panel's link group. What a panel receives is the AND of the OTHER panels' contexts in its group, split by what each
   publisher says (`as`: filter or highlight). Two things then happen, and nothing else:
     1. the rows the frame HOLDS are hidden or marked at once (FrameView.setFilter: a bitmap over the columns, no row object);
     2. every figure is asked of the server again: one request per listening panel (`ask`), debounced 150 ms, the superseded requests aborted, all of
        one brush read at the same {epoch, seq}: the first answer of an entry fixes it, a later answer of another version is asked once more at the
        fixed one, and marked stale if it still differs. The browser never adds a figure up: a panel's number is the server's answer or nothing.
   A clock step (PageClock) reads each entry that follows it once (the entry's rows, through the frame's reader) and asks every figure again: every
   entry follows unless its Sutra says fixed or a date, whether its panel is linked or not. Entries that cannot answer as-of show "live only" and are not read.
   A leaf that cannot apply to a panel (a masked column, a field the panel's entry lacks) is dropped for THAT panel alone, in its held rows and in its
   request, and reported (`filterFor(id).skipped`); it is never sent and never turns into zero rows. A keys brush is resolved with the PUBLISHER's key.
   The old options (a grid's linkGrid, a chart's link channel, followFilters, the filter bar's channel) call selectIds and setFilterModel here (channel =
   group); the old topics (ui.selection.<channel>, ui.filter.<channel>) are emitted outward from this one place, and a topic published by hand is not read. */
import { readInteract, entryOf, clockWordOf, PAGE_GROUP } from './drishti_interact.js';
import { isContext, treeOf, andTrees, treeKey, fieldsOf, pruneTree, keysContext } from './drishti_contexts.js';

/** How many steps of undo are kept. */
const HISTORY = 50;
import { sameVersion, marksOf } from './drishti_marks.js';
import { selectionTopic, filterTopic } from '../../drishti-kernel/src/drishti_index.js';

/**
 * The one coordinator of a page's linking.
 */
export class LinkCoordinator {
  /**
   * @param {{frame: Object, clock: ?Object, debounce: ?number, schedule: ?function, cancel: ?function, toWire: ?function(Object): *, fallback: ?Object, bus: ?Object}} o
   *   frame: a PageFrame; clock: a PageClock; debounce: ms (default 150); schedule(fn, ms) and cancel(handle): timers (default setTimeout and clearTimeout);
   *   toWire(tree): the host's form of a filter tree (default: the tree itself; a Data Protocol host passes drishti-data-rdp's toRdpFilter, the one converter);
   *   fallback: the mapping a panel without `interact` takes, FOR THE OLD OPTIONS ONLY (default none: not linked). The Rachana painter never passes it: a page
   *   links its panels only when it says so (`interact`), and a panel whose view says nothing stays out;
   *   bus: where the old topics are emitted outward (default none: nothing is emitted);
   *   retry: {retries: 1, delay: 250}, the one policy of every read of an entry: a failed read (not an abort, not a 4xx answer) is read again `retries` times, `delay` ms apart (a superseded read stops, waiting or not)
   */
  constructor(o) {
    this.frame = o.frame; this.clock = o.clock || null;
    this.debounce = o.debounce === undefined ? 150 : o.debounce;
    this._schedule = o.schedule || ((fn, ms) => setTimeout(fn, ms)); this._cancel = o.cancel || ((h) => clearTimeout(h));
    this.toWire = o.toWire || ((t) => t); this.fallback = o.fallback || null; this.bus = o.bus || null; this.retry = Object.assign({ retries: 1, delay: 250 }, o.retry); this._models = new Map(); this._listeners = new Map();
    this._panels = new Map(); this._ctx = new Map(); this._seq = 0; this._timer = null; this._pending = new Set(); this._asked = new Map();
    this._marks = new Map(); this._markFns = []; this._ac = null;
    this._hist = { undo: [], redo: [] }; this._last = null; this._changeFns = []; this._askFns = []; this._answerFns = []; this._settleFns = []; this._counts = new Map(); this._inflight = new Set(); this._stats = { asks: 0, reads: 0, aborted: 0, dropped: 0, retries: 0 };
    this._offClock = this.clock ? this.clock.onChange(() => this._step()) : null;
  }

  /** @returns {{asks: number, reads: number, aborted: number, dropped: number, retries: number}} counters (tests and the benchmark read them) */
  get stats() { return Object.assign({}, this._stats); }

  /**
   * Registers a panel.
   * @param {Object} panel a ViewModel panel ({id, kind, interact?, asOf?, entry})
   * @param {{entry: ?string, view: ?Object, ask: ?function(Object): Promise<Object>, onAnswer: ?function(Object, Object): void}} [o]
   *   entry: only for a panel whose view carries none (the ViewModel's `PanelView.entry` wins: the painter never infers it); view: its FrameView; ask(request): the server's answer for this panel's figures; onAnswer(answer, request)
   * @returns {?Object} the panel's resolved mapping, or null when it is not linked
   */
  register(panel, o) {
    o = o || {};
    const im = readInteract(panel) || (this.fallback ? readInteract({ id: panel.id, kind: panel.kind, interact: this.fallback }) : null);
    const entry = entryOf(panel, o.entry);
    this._panels.set(panel.id, { panel: panel, im: im, entry: entry, view: o.view || null, ask: o.ask || null, onAnswer: o.onAnswer || null, clockWord: clockWordOf(panel) });
    return im;
  }

  /**
   * Removes a panel and its brush.
   * @param {string} id
   * @returns {void}
   */
  unregister(id) {
    const p = this._panels.get(id);
    this._panels.delete(id); this._marks.delete(id); this._counts.delete(id);
    if (p && p.im) { this.clear(id, true); }
  }

  /**
   * Publishes a brush of a panel: it replaces the panel's earlier one.
   * @param {string} id the publishing panel
   * @param {Object} ctx a context (contexts.js)
   * @returns {{ok: boolean, reason: ?string}}
   */
  publish(id, ctx) {
    const p = this._panels.get(id);
    if (!p || !p.im || !p.im.joins) { return { ok: false, reason: 'the panel is not linked' }; }
    if (!p.im.publishes) { return { ok: false, reason: 'the panel only listens' }; }
    if (!isContext(ctx)) { return { ok: false, reason: 'not a context' }; }
    const cols = p.entry ? this.frame.columnsOf(p.entry) : null;
    if (cols) {
      const masked = Array.from(fieldsOf(treeOf(ctx, (this.frame.entry(p.entry) || {}).key))).filter((f) => cols.masked.has(f));
      if (masked.length) { return { ok: false, reason: 'a brush by a masked field is refused: ' + masked.join(', ') }; }
    }
    this._remember();
    const g = this._group(p.im.group);
    if (p.im.combine === 'single') { Array.from(g.keys()).forEach((other) => { if (other !== id) { g.delete(other); this._outward(p.im.group, other, null); } }); }
    g.set(id, ctx);
    this._outward(p.im.group, id, ctx);
    this._last = { type: 'publish', id: id, group: p.im.group };
    this._changed(p.im.group);
    return { ok: true, reason: null };
  }

  /**
   * Clears a panel's brush.
   * @param {string} id
   * @param {boolean} [quiet] a panel leaving the page: not a step of the history
   * @returns {boolean} whether it had one
   */
  clear(id, quiet) {
    const p = this._panels.get(id);
    if (!p || !p.im) { return false; }
    const g = this._ctx.get(p.im.group);
    const had = g && g.get(id);
    if (!g || !had) { return false; }
    if (!quiet) { this._remember(); }
    g.delete(id);
    this._outward(p.im.group, id, had.kind === 'keys' ? keysContext([]) : null);
    this._last = { type: 'clear', id: id, group: p.im.group };
    this._changed(p.im.group);
    return true;
  }

  /**
   * Clears several panels' brushes as one step of the history ("No rows match" has a Clear beside it).
   * @param {string[]} ids the publishing panels
   * @returns {number} how many brushes went
   */
  clearMany(ids) {
    const had = ids.filter((id) => { const p = this._panels.get(id), g = p && p.im ? this._ctx.get(p.im.group) : null; return g && g.has(id); });
    if (!had.length) { return 0; }
    this._remember();
    let group = PAGE_GROUP;
    had.forEach((id) => { const p = this._panels.get(id), g = this._ctx.get(p.im.group), c = g.get(id); group = p.im.group; g.delete(id); this._outward(group, id, c.kind === 'keys' ? keysContext([]) : null); });
    this._last = { type: 'clearAll', id: null, group: group };
    this._changed(group);
    return had.length;
  }

  /**
   * Clears every brush of a group (Shift+Esc).
   * @param {string} [group] default: the page's
   * @returns {number} how many brushes went
   */
  clearGroup(group) {
    group = group || PAGE_GROUP;
    const g = this._ctx.get(group), n = g ? g.size : 0;
    if (n) { this._remember(); const was = Array.from(g.entries()); g.clear(); this._last = { type: 'clearAll', id: null, group: group }; was.forEach(([pid, c]) => this._outward(group, pid, c.kind === 'keys' ? keysContext([]) : null)); this._changed(group); }
    return n;
  }

  /**
   * The brushes of a group, by panel.
   * @param {?string} [group]
   * @returns {Object<string, Object>}
   */
  contexts(group) { const out = {}; (this._ctx.get(group || PAGE_GROUP) || new Map()).forEach((c, id) => { out[id] = c; }); return out; }

  /**
   * What a panel receives: the AND of the other panels' contexts of its group, each resolved with its PUBLISHER's key and then pruned for THIS panel: a leaf
   * on a masked column or on a field the panel's entry lacks is dropped alone (it is neither applied to the held rows nor sent) and listed in `skipped`. An
   * entry whose columns are not known yet (a host table not read) is sent every leaf; the server's refusal is the same drop.
   * @param {string} id
   * @returns {{filter: ?Object, highlight: ?Object, from: string[], skipped: {from: string, field: ?string, code: string}[]}} from: the panels whose brush applies;
   *   skipped: what did not (code masked-column, unknown-column, or no-key for a keys brush whose publisher has no key columns)
   */
  filterFor(id) {
    const me = this._panels.get(id);
    if (!me || !me.im || !me.im.joins) { return { filter: null, highlight: null, from: [], skipped: [] }; }
    const cols = me.entry ? this.frame.columnsOf(me.entry) : null;
    const refuse = (f) => (!cols ? null : cols.masked.has(f) ? 'masked-column' : cols.names.has(f) ? null : 'unknown-column');
    const f = [], h = [], from = [], skipped = [];
    (this._ctx.get(me.im.group) || new Map()).forEach((ctx, pid) => {
      if (pid === id) { return; }
      const pub = this._panels.get(pid), spec = pub && pub.entry ? this.frame.entry(pub.entry) : null;
      const tree = treeOf(ctx, spec ? spec.key : []);
      if (!tree) { skipped.push({ from: pid, field: null, code: 'no-key' }); return; }
      const pr = pruneTree(tree, refuse);
      pr.dropped.forEach((d) => skipped.push({ from: pid, field: d.field, code: d.code }));
      if (!pr.tree) { return; }
      const mode = pub.im.to[id] || pub.im.as;                     // the publisher's word for THIS target (`to`), else its own
      if (mode === 'none') { return; }
      from.push(pid);
      (mode === 'highlight' ? h : f).push(pr.tree);
    });
    return { filter: andTrees(f), highlight: andTrees(h), from: from, skipped: skipped };
  }

  /**
   * The marks of a panel's last answer (marksOf), as given: the browser infers none.
   * @param {string} id
   * @returns {?Object}
   */
  marksFor(id) { return this._marks.get(id) || null; }

  /**
   * Hears every change of a panel's marks (a painter draws them).
   * @param {function(string, Object, ?Object): void} fn (panel id, marks, the earlier marks)
   * @returns {function(): void} stops listening
   */
  onMarks(fn) { this._markFns.push(fn); return () => { this._markFns = this._markFns.filter((x) => x !== fn); }; }

  /** @private */
  _setMarks(id, a) {
    const was = this._marks.get(id) || null, m = marksOf(a);
    this._marks.set(id, m);
    this._markFns.slice().forEach((fn) => fn(id, m, was));
  }

  /** @private the old topics, emitted outward from here and nowhere else: a keys brush is the old ui.selection.<channel> {channel, ids, source} */
  _outward(group, id, ctx) {
    if (this.bus && ctx && ctx.kind === 'keys') { this.bus.emit(selectionTopic(group), { channel: group, ids: ctx.ids.slice(), source: id }); }
  }

  /**
   * The old selection options (linkGrid, a chart's, graph's or tree's `link: {channel}`) call this instead of the bus: the ids a panel selected on a channel
   * (channel = group). The panel is registered as a publisher on the channel when it is new; no ids clears its brush. The old topic goes out from here.
   * @param {string} channel
   * @param {Array} ids
   * @param {string} source the selecting panel's id
   * @param {{entry: ?string, view: ?Object, ask: ?function}} [o] the panel's entry (a keys brush is resolved with the entry's key) and view, when it is new
   * @returns {{ok: boolean, reason: ?string}}
   */
  selectIds(channel, ids, source, o) {
    const p = this._panels.get(source);
    if (!p) { this.register({ id: source, kind: 'grid', interact: { as: 'filter', group: channel, brush: 'pick' } }, o); }
    if (!ids || !ids.length) { this.clear(source); return { ok: true, reason: null }; }
    return this.publish(source, keysContext(ids));
  }

  /**
   * The old filter option (a filter bar's `channel`) calls this instead of the bus: the bar's model {model, quickFilter}. It is kept per channel, the old
   * topic ui.filter.<channel> goes out from here, and `followFilters` listeners (onFilterModel) hear it.
   * @param {string} channel
   * @param {{model: Object, quickFilter: ?string}} payload
   * @param {string} source
   * @returns {void}
   */
  setFilterModel(channel, payload, source) {
    const msg = Object.assign({ source: source }, payload);
    this._models.set(channel, msg);
    if (this.bus) { this.bus.emit(filterTopic(channel), msg); }
    (this._listeners.get(channel) || []).slice().forEach((fn) => fn(msg));
  }

  /**
   * The old `followFilters` calls this: hears the filter model of a channel (and gets the current one at once).
   * @param {string} channel
   * @param {function(Object): void} fn
   * @returns {function(): void} stops listening
   */
  onFilterModel(channel, fn) {
    const l = this._listeners.get(channel) || [];
    l.push(fn); this._listeners.set(channel, l);
    if (this._models.has(channel)) { fn(this._models.get(channel)); }
    return () => { this._listeners.set(channel, (this._listeners.get(channel) || []).filter((x) => x !== fn)); };
  }

  /**
   * Hears every change of the brushes (a chip strip and the badges draw from it).
   * @param {function({type: string, id: ?string, group: string}): void} fn type: publish, clear, clearAll, undo or redo
   * @returns {function(): void} stops listening
   */
  onChange(fn) { this._changeFns.push(fn); return () => { this._changeFns = this._changeFns.filter((x) => x !== fn); }; }

  /**
   * Hears a panel start and stop being asked ("re-asking...").
   * @param {function(string, boolean): void} fn (panel id, asking)
   * @returns {function(): void} stops listening
   */
  onAsk(fn) { this._askFns.push(fn); return () => { this._askFns = this._askFns.filter((x) => x !== fn); }; }

  /**
   * Hears each answer of the server (the painter draws what the answer says: its count, the marks it highlights).
   * @param {function(string, Object): void} fn (panel id, answer)
   * @returns {function(): void} stops listening
   */
  onAnswered(fn) { this._answerFns.push(fn); return () => { this._answerFns = this._answerFns.filter((x) => x !== fn); }; }

  /**
   * Hears the moment every figure of a change has come back (or been dropped): one call per change, with the change and the server's count.
   * @param {function({change: ?Object, rows: ?number, counts: Object<string, number>}): void} fn rows: the count the server gave for the first row-listing panel that gave one, as given (never a sum)
   * @returns {function(): void} stops listening
   */
  onSettled(fn) { this._settleFns.push(fn); return () => { this._settleFns = this._settleFns.filter((x) => x !== fn); }; }

  /** @private */
  _settled() {
    const change = this._last, counts = {};
    this._last = null;
    this._counts.forEach((n, id) => { counts[id] = n; });
    let rows = null;
    this._panels.forEach((p, id) => { if (rows === null && this._counts.has(id) && ['grid', 'table', 'live', 'list', 'pivot'].indexOf(p.panel.kind) >= 0) { rows = this._counts.get(id); } });
    if (rows === null) { this._counts.forEach((n) => { if (rows === null) { rows = n; } }); }
    this._settleFns.slice().forEach((fn) => fn({ change: change, rows: rows, counts: counts }));
  }

  /**
   * The brushes as they are now (what a route or a view state keeps).
   * @returns {Array} [group, panel id, context] each
   */
  state() { return this._snapshot(); }
  /**
   * Puts brushes back (a route read again): what went and what came are emitted and every group is applied again.
   * @param {Array} snap [group, panel id, context] each
   * @returns {void}
   */
  setState(snap) { this._remember(); this._restore(snap, 'state'); }

  /** @private the brushes as they are now: one step of the history */
  _snapshot() { const out = []; this._ctx.forEach((g, group) => g.forEach((c, id) => out.push([group, id, c]))); return out; }

  /** @private called before a user's change */
  _remember() { this._hist.undo.push(this._snapshot()); if (this._hist.undo.length > HISTORY) { this._hist.undo.shift(); } this._hist.redo.length = 0; }

  /** @private puts a snapshot back: what went and what came are emitted outward and every group is applied again */
  _restore(snap, type) {
    const was = this._snapshot(), groups = new Set();
    this._ctx.forEach((g, name) => { groups.add(name); });
    snap.forEach((e) => groups.add(e[0]));
    const next = new Map();
    snap.forEach((e) => { if (!next.has(e[0])) { next.set(e[0], new Map()); } next.get(e[0]).set(e[1], e[2]); });
    was.forEach((e) => { const now = next.has(e[0]) && next.get(e[0]).get(e[1]); if (!now) { this._outward(e[0], e[1], e[2].kind === 'keys' ? keysContext([]) : null); } });
    snap.forEach((e) => this._outward(e[0], e[1], e[2]));
    groups.forEach((name) => { this._ctx.set(name, next.get(name) || new Map()); });
    this._last = { type: type, id: null, group: PAGE_GROUP };
    groups.forEach((name) => this._changed(name));
  }

  /** @returns {boolean} whether there is a change to undo */
  get canUndo() { return this._hist.undo.length > 0; }
  /** @returns {boolean} whether there is an undone change to redo */
  get canRedo() { return this._hist.redo.length > 0; }

  /**
   * Undoes the last change of the brushes.
   * @returns {boolean} whether there was one
   */
  undo() {
    if (!this._hist.undo.length) { return false; }
    this._hist.redo.push(this._snapshot());
    this._restore(this._hist.undo.pop(), 'undo');
    return true;
  }

  /**
   * Does the last undone change again.
   * @returns {boolean} whether there was one
   */
  redo() {
    if (!this._hist.redo.length) { return false; }
    this._hist.undo.push(this._snapshot());
    this._restore(this._hist.redo.pop(), 'redo');
    return true;
  }

  /**
   * The panels that join a group.
   * @param {?string} [group]
   * @returns {{id: string, title: string, kind: string, publishes: boolean}[]}
   */
  panelsOf(group) {
    const out = [];
    this._panels.forEach((p, id) => { if (p.im && p.im.joins && p.im.group === (group || PAGE_GROUP)) { out.push({ id: id, title: String(p.panel.title || id), kind: p.panel.kind, publishes: p.im.publishes }); } });
    return out;
  }

  /**
   * What a brush does to a panel: the publisher's word for it, and whether the panel can take its fields.
   * @param {string} pubId the publishing panel
   * @param {string} targetId
   * @returns {{effect: string, mode: ?string, fields: string[], skipped: {field: ?string, code: string}[]}} effect: own (the publisher), filtered, highlighted, left-out (the Sutra's `none`), not-filtered (no such field), refused (restricted field)
   */
  effectOn(pubId, targetId) {
    const pub = this._panels.get(pubId), t = this._panels.get(targetId), g = pub && pub.im ? this._ctx.get(pub.im.group) : null, ctx = g ? g.get(pubId) : null;
    if (pubId === targetId) { return { effect: 'own', mode: null, fields: [], skipped: [] }; }
    if (!pub || !t || !t.im || !t.im.joins || !ctx) { return { effect: 'left-out', mode: null, fields: [], skipped: [] }; }
    const mode = pub.im.to[targetId] || pub.im.as;
    if (mode === 'none') { return { effect: 'left-out', mode: mode, fields: [], skipped: [] }; }
    const spec = pub.entry ? this.frame.entry(pub.entry) : null, tree = treeOf(ctx, spec ? spec.key : []), cols = t.entry ? this.frame.columnsOf(t.entry) : null;
    if (!tree) { return { effect: 'not-filtered', mode: mode, fields: [], skipped: [{ field: null, code: 'no-key' }] }; }
    const refuse = (f) => (!cols ? null : cols.masked.has(f) ? 'masked-column' : cols.names.has(f) ? null : 'unknown-column');
    const fields = Array.from(fieldsOf(tree)), pr = pruneTree(tree, refuse);
    if (!pr.tree) { return { effect: pr.dropped.some((d) => d.code === 'masked-column') ? 'refused' : 'not-filtered', mode: mode, fields: fields, skipped: pr.dropped }; }
    return { effect: mode === 'highlight' ? 'highlighted' : 'filtered', mode: mode, fields: fields, skipped: pr.dropped };
  }

  /**
   * The effect of a brush on every panel of its group, in page order.
   * @param {string} pubId
   * @returns {{id: string, title: string, effect: string, mode: ?string, fields: string[], skipped: Object[]}[]}
   */
  effectsOf(pubId) {
    const pub = this._panels.get(pubId);
    if (!pub || !pub.im) { return []; }
    return this.panelsOf(pub.im.group).map((p) => Object.assign({ id: p.id, title: p.title }, this.effectOn(pubId, p.id)));
  }

  /**
   * The mode of a brush over the panels it reaches: filter, highlight or mixed.
   * @param {string} pubId
   * @returns {string}
   */
  modeOf(pubId) {
    const modes = new Set(this.effectsOf(pubId).filter((e) => e.effect === 'filtered' || e.effect === 'highlighted').map((e) => (e.effect === 'filtered' ? 'filter' : 'highlight')));
    const pub = this._panels.get(pubId);
    return modes.size > 1 ? 'mixed' : modes.size === 1 ? Array.from(modes)[0] : (pub && pub.im && pub.im.as === 'highlight' ? 'highlight' : 'filter');
  }

  /**
   * A registered panel's mapping and title (what a chip says about the publisher).
   * @param {string} id
   * @returns {?{id: string, title: string, kind: string, by: string[], brush: ?string, group: string, entry: ?string}}
   */
  panelInfo(id) {
    const p = this._panels.get(id);
    return p ? { id: id, title: String(p.panel.title || id), kind: p.panel.kind, by: p.im ? p.im.by : [], brush: p.im ? p.im.brush : null, group: p.im ? p.im.group : PAGE_GROUP, entry: p.entry } : null;
  }

  /** @private */
  _group(name) { let g = this._ctx.get(name); if (!g) { g = new Map(); this._ctx.set(name, g); } return g; }

  /** @private a group's contexts changed: the held rows now, the figures after the debounce */
  _changed(group) {
    this._seq++;
    this._panels.forEach((p, id) => {
      if (!p.im || !p.im.joins || p.im.group !== group) { return; }
      const f = this.filterFor(id), key = treeKey(f.filter) + '#' + treeKey(f.highlight);
      if (p.view) { p.view.setFilter(f); }
      if ((this._asked.has(id) ? this._asked.get(id) : '#') !== key && (p.ask || (p.view && p.view.mode === 'windowed'))) { this._pending.add(id); }
    });
    this._arm();
    const last = this._last;
    this._changeFns.slice().forEach((fn) => fn(last || { type: 'change', id: null, group: group }));
  }

  /** @private */
  _arm() {
    this._abort();
    if (this._timer !== null) { this._cancel(this._timer); }
    this._timer = this._schedule(() => { this._timer = null; this._run(); }, this.debounce);
  }

  /**
   * A live change on an entry: every figure of the panels on it is asked of the server again (debounced like a brush). The browser adds nothing up;
   * windowed views read the entry again with their filter. Held rows are the live adapter's: it applies the row-level changes itself.
   * @param {string} entry
   * @returns {number} how many panels will ask
   */
  reask(entry) {
    let n = 0;
    this._panels.forEach((p, id) => { if (p.entry === entry && (p.ask || (p.view && p.view.mode === 'windowed'))) { this._pending.add(id); n++; } });
    if (!n) { return 0; }
    // a question in flight is never cancelled by a live tick: its answer is drawn, then the figures are asked once more with the newest state
    if (this._inflight.size) { this._reaskWait = true; return n; }
    this._seq++;
    this._arm();
    return n;
  }

  /** @private the superseded requests are told to stop */
  _abort() { if (this._ac) { this._ac.abort(); this._stats.aborted++; this._ac = null; } }

  /** @private the clock word of a panel's entry: the entry's own, else the panel's */
  _word(p) { const spec = p.entry ? this.frame.entry(p.entry) : null; return (spec && spec.asOf) || p.clockWord; }

  /** @private a clock step: abort what is in flight, read each following entry once, ask every figure again */
  _step() {
    this._seq++;
    this._abort();
    if (this._timer !== null) { this._cancel(this._timer); this._timer = null; }
    const entries = new Set();
    this._panels.forEach((p, id) => {
      if (!p.entry || !this.clock.follows(this._word(p))) { return; }
      this._pending.add(id);
      entries.add(p.entry);
    });
    this._run(entries);
  }

  /**
   * Runs what is due now instead of waiting for the timer, and resolves when everything asked has been answered or dropped.
   * @returns {Promise<void>}
   */
  async flush() {
    if (this._timer !== null) { this._cancel(this._timer); this._timer = null; this._run(); }
    while (this._inflight.size) { await Promise.all(Array.from(this._inflight)); }
  }

  /** @private */
  _run(readEntries) {
    const ac = new AbortController(), seq = this._seq, snap = this.frame.snapshot(), pinned = {};
    this._ac = ac;
    const ids = Array.from(this._pending);
    this._pending.clear();
    const asked = ids.filter((id) => { const p = this._panels.get(id); return p && p.ask; });
    asked.forEach((id) => this._askFns.slice().forEach((fn) => fn(id, true)));
    const job = (async () => {
      const reads = [];
      (readEntries || new Set()).forEach((entry) => reads.push(this._read(entry, ac, seq)));
      // the entries of windowed views are read again with the filter (the server filters what the browser does not hold)
      ids.forEach((id) => { const p = this._panels.get(id); if (p && p.view && p.view.mode === 'windowed' && !(readEntries && readEntries.has(p.entry))) { reads.push(this._read(p.entry, ac, seq, p.view.filter)); } });
      await Promise.all(reads);
      await Promise.all(ids.map((id) => this._askPanel(id, ac, seq, snap, pinned)));
    })();
    const done = job.catch((err) => { this._stats.failed = (this._stats.failed || 0) + 1; this.lastError = err; }).then(() => {
      this._inflight.delete(done);
      asked.forEach((id) => this._askFns.slice().forEach((fn) => fn(id, false)));
      if (this._reaskWait && !this._inflight.size && !this._disposed) { this._reaskWait = false; this._seq++; this._arm(); return; }
      if (!this._inflight.size && this._timer === null && !this._pending.size) { this._settled(); }
    });
    this._inflight.add(done);
  }

  /** @private one read of an entry's rows, through the frame's reader */
  async _read(entry, ac, seq, filter) {
    const spec = this.frame.entry(entry) || {}, word = spec.asOf || null;
    const at = this.clock ? this.clock.resolve(entry, word) : { value: 'live', mode: 'none' };
    if (this.clock && this.clock.liveOnly(entry, word, spec.capabilities)) { this.frame.mark(entry, { liveOnly: true }); return; }
    const request = { query: filter ? { filter: filter } : null, asOf: at.value };
    if (!filter && this.frame.restore(entry, request)) { return; }
    if (!this.frame.reader) { return; }
    this._stats.reads++;
    let a;
    for (let k = 0; ; k++) {
      try { a = await this.frame.reader({ entry: entry, query: request.query && { filter: this.toWire(request.query.filter) }, asOf: at.value, signal: ac.signal }); break; } catch (e) {
        if (ac.signal.aborted || (e && e.aborted)) { return; }
        if (k >= this.retry.retries || (e && e.status >= 400 && e.status < 500)) { throw e; }
        this._stats.retries++;
        await new Promise((ok) => { const t = this._schedule(ok, this.retry.delay); ac.signal.addEventListener('abort', () => { this._cancel(t); ok(); }, { once: true }); });
        if (ac.signal.aborted) { return; }
      }
    }
    if (ac.signal.aborted || seq !== this._seq) { this._stats.dropped++; return; }
    this.frame.ingest(entry, request, a);
  }

  /** @private one panel's figures, asked of the server */
  async _askPanel(id, ac, seq, snap, pinned) {
    const p = this._panels.get(id);
    if (!p || !p.ask) { return; }
    const f = this.filterFor(id), spec = p.entry ? this.frame.entry(p.entry) : null, word = this._word(p);
    if (this.clock && p.entry && this.clock.liveOnly(p.entry, word, spec && spec.capabilities)) { this._setMarks(id, { liveOnly: true }); return; }
    const at = this.clock ? this.clock.resolve(p.entry, word).value : 'live';
    const build = (version) => ({ panel: p.panel, entry: p.entry, filter: this.toWire(f.filter), highlight: this.toWire(f.highlight), skipped: f.skipped, asOf: at, snapshot: version, brush: seq, signal: ac.signal });
    const once = async (version) => {
      this._stats.asks++;
      try { return await p.ask(build(version)); } catch (e) { if (ac.signal.aborted || (e && e.aborted)) { return null; } throw e; }
    };
    let a = await once(pinned[p.entry] || snap[p.entry] || null);
    if (!a || ac.signal.aborted || seq !== this._seq) { if (a) { this._stats.dropped++; } return; }
    if (!pinned[p.entry] && a.version) { pinned[p.entry] = a.version; }
    const fixed = pinned[p.entry];
    let stale = false;
    if (fixed && a.version && !sameVersion(a.version, fixed)) {
      a = await once(fixed);
      if (!a || ac.signal.aborted || seq !== this._seq) { if (a) { this._stats.dropped++; } return; }
      stale = !sameVersion(a.version, fixed);
    }
    if (stale) { a = Object.assign({}, a, { stale: true }); }
    this._setMarks(id, a);
    const n = typeof a.count === 'number' ? a.count : typeof a.rowCount === 'number' ? a.rowCount : null;
    if (n !== null) { this._counts.set(id, n); } else { this._counts.delete(id); }
    this._answerFns.slice().forEach((fn) => fn(id, a));
    this._asked.set(id, treeKey(f.filter) + '#' + treeKey(f.highlight));
    if (a.table || a.rows) { this.frame.ingest(p.entry, { query: f.filter ? { filter: f.filter } : null, asOf: at }, a); }
    if (p.onAnswer) { p.onAnswer(a, { entry: p.entry, filter: f.filter, highlight: f.highlight, skipped: f.skipped, asOf: at, brush: seq }); }
  }

  /**
   * Stops listening to the clock and drops every panel and brush.
   * @returns {void}
   */
  dispose() {
    this._disposed = true; this._reaskWait = false;
    this._abort();
    if (this._timer !== null) { this._cancel(this._timer); this._timer = null; }
    if (this._offClock) { this._offClock(); this._offClock = null; }
    this._panels.clear(); this._ctx.clear(); this._pending.clear(); this._changeFns = []; this._askFns = []; this._answerFns = []; this._settleFns = [];
  }
}

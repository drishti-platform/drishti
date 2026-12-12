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
import { sameVersion } from './drishti_marks.js';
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
   *   bus: where the old topics are emitted outward (default none: nothing is emitted)
   */
  constructor(o) {
    this.frame = o.frame; this.clock = o.clock || null;
    this.debounce = o.debounce === undefined ? 150 : o.debounce;
    this._schedule = o.schedule || ((fn, ms) => setTimeout(fn, ms)); this._cancel = o.cancel || ((h) => clearTimeout(h));
    this.toWire = o.toWire || ((t) => t); this.fallback = o.fallback || null; this.bus = o.bus || null; this._models = new Map(); this._listeners = new Map();
    this._panels = new Map(); this._ctx = new Map(); this._seq = 0; this._timer = null; this._pending = new Set(); this._asked = new Map();
    this._ac = null; this._inflight = new Set(); this._stats = { asks: 0, reads: 0, aborted: 0, dropped: 0 };
    this._offClock = this.clock ? this.clock.onChange(() => this._step()) : null;
  }

  /** @returns {{asks: number, reads: number, aborted: number, dropped: number}} counters (tests and the benchmark read them) */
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
    this._panels.delete(id);
    if (p && p.im) { this.clear(id); }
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
    const g = this._group(p.im.group);
    g.set(id, ctx);
    this._outward(p.im.group, id, ctx);
    this._changed(p.im.group);
    return { ok: true, reason: null };
  }

  /**
   * Clears a panel's brush.
   * @param {string} id
   * @returns {boolean} whether it had one
   */
  clear(id) {
    const p = this._panels.get(id);
    if (!p || !p.im) { return false; }
    const g = this._ctx.get(p.im.group);
    const had = g && g.get(id);
    if (!g || !g.delete(id)) { return false; }
    this._outward(p.im.group, id, had && had.kind === 'keys' ? keysContext([]) : null);
    this._changed(p.im.group);
    return true;
  }

  /**
   * Clears every brush of a group (Shift+Esc).
   * @param {string} [group] default: the page's
   * @returns {number} how many brushes went
   */
  clearGroup(group) {
    group = group || PAGE_GROUP;
    const g = this._ctx.get(group), n = g ? g.size : 0;
    if (n) { const was = Array.from(g.entries()); g.clear(); was.forEach(([pid, c]) => this._outward(group, pid, c.kind === 'keys' ? keysContext([]) : null)); this._changed(group); }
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
      from.push(pid);
      (pub.im.as === 'highlight' ? h : f).push(pr.tree);
    });
    return { filter: andTrees(f), highlight: andTrees(h), from: from, skipped: skipped };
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

  /** @private */
  _group(name) { let g = this._ctx.get(name); if (!g) { g = new Map(); this._ctx.set(name, g); } return g; }

  /** @private a group's contexts changed: the held rows now, the figures after the debounce */
  _changed(group) {
    this._seq++;
    this._panels.forEach((p, id) => {
      if (!p.im || !p.im.joins || p.im.group !== group) { return; }
      const f = this.filterFor(id), key = treeKey(f.filter) + '#' + treeKey(f.highlight);
      if (p.view) { p.view.setFilter(f); }
      if (this._asked.get(id) !== key && (p.ask || (p.view && p.view.mode === 'windowed'))) { this._pending.add(id); }
    });
    this._arm();
  }

  /** @private */
  _arm() {
    this._abort();
    if (this._timer !== null) { this._cancel(this._timer); }
    this._timer = this._schedule(() => { this._timer = null; this._run(); }, this.debounce);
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
    const job = (async () => {
      const reads = [];
      (readEntries || new Set()).forEach((entry) => reads.push(this._read(entry, ac, seq)));
      // the entries of windowed views are read again with the filter (the server filters what the browser does not hold)
      ids.forEach((id) => { const p = this._panels.get(id); if (p && p.view && p.view.mode === 'windowed' && !(readEntries && readEntries.has(p.entry))) { reads.push(this._read(p.entry, ac, seq, p.view.filter)); } });
      await Promise.all(reads);
      await Promise.all(ids.map((id) => this._askPanel(id, ac, seq, snap, pinned)));
    })();
    const done = job.catch((err) => { this._stats.failed = (this._stats.failed || 0) + 1; this.lastError = err; }).then(() => { this._inflight.delete(done); });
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
    try { a = await this.frame.reader({ entry: entry, query: request.query && { filter: this.toWire(request.query.filter) }, asOf: at.value, signal: ac.signal }); } catch (e) { if (ac.signal.aborted || (e && e.aborted)) { return; } throw e; }
    if (ac.signal.aborted || seq !== this._seq) { this._stats.dropped++; return; }
    this.frame.ingest(entry, request, a);
  }

  /** @private one panel's figures, asked of the server */
  async _askPanel(id, ac, seq, snap, pinned) {
    const p = this._panels.get(id);
    if (!p || !p.ask) { return; }
    const f = this.filterFor(id), spec = p.entry ? this.frame.entry(p.entry) : null, word = this._word(p);
    if (this.clock && p.entry && this.clock.liveOnly(p.entry, word, spec && spec.capabilities)) { return; }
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
    this._asked.set(id, treeKey(f.filter) + '#' + treeKey(f.highlight));
    if (a.table || a.rows) { this.frame.ingest(p.entry, { query: f.filter ? { filter: f.filter } : null, asOf: at }, a); }
    if (p.onAnswer) { p.onAnswer(a, { entry: p.entry, filter: f.filter, highlight: f.highlight, skipped: f.skipped, asOf: at, brush: seq }); }
  }

  /**
   * Stops listening to the clock and drops every panel and brush.
   * @returns {void}
   */
  dispose() {
    this._abort();
    if (this._timer !== null) { this._cancel(this._timer); this._timer = null; }
    if (this._offClock) { this._offClock(); this._offClock = null; }
    this._panels.clear(); this._ctx.clear(); this._pending.clear();
  }
}

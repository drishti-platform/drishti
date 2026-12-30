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
/* The live-delta adapter of a linked page: ONE adapter for an entry, fed by the server's live stream (the console's channel, the grid's live channel: any
   object with subscribe(handlers) answering an unsubscribe function; handlers hello, snapshot, rows, resync, stale, gone, error).
   A delta is never ADDED UP here. What it does:
     - row-listing panels: the row-level upserts (newer version wins) and removes are applied to the rows the frame holds, one frame write per paint
       (display of the server's rows, not arithmetic);
     - every aggregate panel (metric, chart, pivot, total): asked of the server AGAIN through the coordinator, throttled (a stream of a thousand rows a
       second asks once a second, never once a row);
     - Paused (the page clock's pause) stops applying and asking and counts "N updates waiting"; resuming applies what waited as one batch and asks once
       (or reads the snapshot again when the queue overflowed or a gap was seen);
     - the server's staleSince drives the stale pill; a gap in seq or a new epoch is a resync, never a guess;
     - in the past (a historical clock) the stream is closed and nothing is applied. */

const DEFAULTS = { askEvery: 1000, maxQueue: 10000 };

/** @private */
export const frameTimer = (fn) => (typeof requestAnimationFrame === 'function' ? requestAnimationFrame(fn) : setTimeout(fn, 16));

/**
 * The live-delta adapter of one entry.
 */
export class LiveDeltaAdapter {
  /**
   * @param {{frame: Object, coordinator: Object, clock: ?Object, entry: string, channel: {subscribe: function(Object): function(): void}, key: ?string,
   *   names: ?string[], resnap: ?function(): Promise<Object>, askEvery: ?number, maxQueue: ?number, schedule: ?function(function(), number): *,
   *   cancel: ?function(*): void, paint: ?function(function()): *, now: ?function(): number}} o
   *   key: the row's key field when a delta row has no id; resnap(): the snapshot again as {rows, names?, seq?, epoch?}; schedule/cancel: the ask throttle's timer; paint: the frame-write timer
   */
  constructor(o) {
    this.o = Object.assign({}, DEFAULTS, o);
    this.frame = o.frame; this.co = o.coordinator; this.clock = o.clock || null; this.entry = o.entry;
    this._sched = o.schedule || ((fn, ms) => setTimeout(fn, ms)); this._cancel = o.cancel || ((h) => clearTimeout(h)); this._paint = o.paint || frameTimer;
    this._now = o.now || (() => Date.now());
    this.rows = new Map(); this.names = o.names || null; this.version = null;
    this.paused = false; this.queue = []; this.waiting = 0; this.overflow = false; this._dirty = false; this._paintOn = false; this._askTimer = null; this._lastAsk = -Infinity; this._askDue = false;
    this._dead = false; this._fns = []; this._el = null; this._sinks = []; this._delta = { add: [], update: [], remove: [] };
    this.stats = { batches: 0, upserts: 0, removes: 0, stale: 0, asks: 0, writes: 0, resyncs: 0, queued: 0 };
    this._off = o.channel ? o.channel.subscribe({ hello: () => undefined, snapshot: (m) => this.load(m || {}), rows: (m) => this.onRows(m || {}), resync: () => this.resync('the server asked'),
      stale: (m) => this.onStale(m || {}), gone: () => this.onStale({ staleSince: this._now() }), error: () => undefined }) : null;
    this._offPause = this.clock && this.clock.onPause ? this.clock.onPause((e) => this.pause(e.paused)) : null;
    this._offClock = this.clock && this.clock.onChange ? this.clock.onChange((e) => { if (e.historical) { this._close(); } }) : null;
    if (this.clock && this.clock.paused) { this.paused = true; }
  }

  /**
   * Holds exactly these rows (the snapshot, or the snapshot again after a resync) and shows them.
   * @param {{rows: Object[], names: ?string[], seq: ?number, epoch: ?number, version: ?Object}} m rows are {id?, version?, doc?} or plain rows
   * @returns {void}
   */
  load(m) {
    this.rows.clear();
    (m.rows || []).forEach((r) => { const id = this._id(r); if (id !== null) { this.rows.set(id, this._entry(r)); } });
    if (m.names) { this.names = m.names.slice(); }
    this.version = m.version || (m.seq !== undefined ? { epoch: m.epoch === undefined ? 0 : m.epoch, seq: m.seq } : this.version);
    this._write();
  }

  /** @private the row's id: the delta's own, else its key field */
  _id(r) { const v = r && r.id !== undefined && r.doc ? r.id : (this.o.key && r ? r[this.o.key] : (r ? r.id : undefined)); return v === undefined || v === null ? null : String(v); }
  /** @private {version, doc} */
  _entry(r) { return r && r.doc ? { version: r.version === undefined ? 0 : r.version, doc: r.doc } : { version: r && r.version !== undefined ? r.version : 0, doc: r }; }

  /**
   * One rows event from the stream.
   * @param {{upserts: Object[], removes: string[], seq: ?number, epoch: ?number, staleSince: ?number}} ev
   * @returns {void}
   */
  onRows(ev) {
    if (this._dead) { return; }
    if (this.clock && this.clock.historical) { return; }
    const n = (ev.upserts ? ev.upserts.length : 0) + (ev.removes ? ev.removes.length : 0);
    if (ev.staleSince !== undefined) { this.onStale(ev); }
    if (this.paused) {
      this.waiting += Math.max(1, n);
      if (this.queue.length >= this.o.maxQueue) { this.overflow = true; this.queue.length = 0; } else if (!this.overflow) { this.queue.push(ev); }
      this._say();
      return;
    }
    this._apply(ev);
  }

  /** @private applies one event (a gap or a new epoch is a resync) */
  _apply(ev) {
    const v = this.version;
    if (ev.seq !== undefined && v && ((ev.epoch !== undefined && ev.epoch !== v.epoch) || ev.seq > v.seq + 1)) { this.resync('a gap in the stream'); return; }
    this.stats.batches++;
    (ev.upserts || []).forEach((r) => {
      const id = this._id(r); if (id === null) { return; }
      const held = this.rows.get(id), e = this._entry(r);
      if (held && e.version < held.version) { return; }
      if (held && e.version === held.version && e.version !== 0) { return; }
      this.rows.set(id, e); this.stats.upserts++;
      (held ? this._delta.update : this._delta.add).push(e.doc);
    });
    (ev.removes || []).forEach((id) => { if (this.rows.delete(String(id))) { this.stats.removes++; this._delta.remove.push(String(id)); } });
    if (ev.seq !== undefined) { this.version = { epoch: ev.epoch === undefined ? (v ? v.epoch : 0) : ev.epoch, seq: ev.seq }; }
    this._dirty = true;
    this._wantWrite();
    this._wantAsk();
  }

  /** @private one frame write per paint (and one delta to each sink: what changed since the last paint) */
  _wantWrite() { if (this._paintOn) { return; } this._paintOn = true; this._paint(() => { this._paintOn = false; if (this._dirty) { this._dirty = false; this._write(); this._sendDelta(); } }); }

  /**
   * Listens to the changes of the held rows, once per paint: {add, update, remove} (rows as the server's documents, removes as ids). A live chart takes it.
   * @param {function({add: Object[], update: Object[], remove: string[]}): void} fn
   * @returns {function(): void} stops listening
   */
  onDelta(fn) { this._sinks.push(fn); return () => { this._sinks = this._sinks.filter((f) => f !== fn); }; }

  /** @private */
  _sendDelta() { const d = this._delta; this._delta = { add: [], update: [], remove: [] }; if (d.add.length || d.update.length || d.remove.length) { this._sinks.slice().forEach((fn) => fn(d)); } }

  /** @private the held rows go to the frame (the entry's current request keeps its marks; the version moves to the stream's) */
  _write() {
    const slot = this.frame.slotOf(this.entry);
    if (!slot || !slot.table || slot.mode === 'windowed') { return; }          // windowed or not held: the server's figures are all there is (asked again)
    const names = this.names || slot.table.names, docs = Array.from(this.rows.values()).map((e) => e.doc), m = slot.marks;
    this.stats.writes++;
    this.frame.ingest(this.entry, slot.request, { rows: docs, names: names, version: this.version || m.version, marks: m, stale: m.stale, historical: m.historical, liveOnly: m.liveOnly });
  }

  /** @private the figures are asked again: at most once in askEvery ms, the last change always answered */
  _wantAsk() {
    this._askDue = true;
    if (this._askTimer !== null) { return; }
    const wait = Math.max(0, this._lastAsk + this.o.askEvery - this._now());
    this._askTimer = this._sched(() => { this._askTimer = null; this._ask(); }, wait);
  }

  /** @private */
  _ask() {
    if (!this._askDue || this.paused || this._dead) { return; }
    this._askDue = false; this._lastAsk = this._now(); this.stats.asks++;
    this.co.reask(this.entry);
  }

  /**
   * Re-reads the snapshot (a gap, a new epoch, the server's resync, an overflowed pause) and asks every figure again.
   * @param {string} [why]
   * @returns {Promise<void>}
   */
  async resync(why) {
    this.stats.resyncs++; this.why = why || null;
    if (!this.o.resnap) { this.onStale({ staleSince: this._now(), why: why || 'rows missed' }); this._wantAsk(); return; }
    try { this.load(await this.o.resnap()); } catch (e) { this.onStale({ staleSince: this._now(), why: 'the snapshot could not be read' }); return; }
    this.onStale({ staleSince: null });
    this._wantAsk();
  }

  /**
   * The server's staleSince (epoch ms) marks the entry stale; null clears it.
   * @param {{staleSince: ?number, marks: ?Object, why: ?string}} m
   * @returns {void}
   */
  onStale(m) {
    const at = m.staleSince !== undefined ? m.staleSince : (m.marks && m.marks.staleSince !== undefined ? m.marks.staleSince : undefined);
    if (at === undefined) { return; }
    this.stats.stale++;
    this.frame.mark(this.entry, at === null ? { staleSince: null, stale: false } : { staleSince: at, stale: true, why: m.why || null });
  }

  /**
   * Pauses (nothing applied, nothing asked, the changes counted) or resumes (what waited is applied as one batch and every figure asked once).
   * @param {boolean} on
   * @returns {void}
   */
  pause(on) {
    on = !!on;
    if (on === this.paused) { return; }
    this.paused = on;
    if (on) { this._say(); return; }
    const q = this.queue, over = this.overflow;
    this.queue = []; this.overflow = false; this.waiting = 0;
    if (over) { this.resync('updates missed while paused'); this._say(); return; }
    this.stats.queued += q.length;
    let gap = false;
    for (const ev of q) { const before = this.stats.resyncs; this._apply(ev); if (this.stats.resyncs !== before) { gap = true; break; } }
    if (!gap && q.length) { this._cancelAsk(); this._askDue = true; this._ask(); }
    this._say();
  }

  /** @private */
  _cancelAsk() { if (this._askTimer !== null) { this._cancel(this._askTimer); this._askTimer = null; } }

  /** @private the past closes the stream */
  _close() { if (this._off) { this._off(); this._off = null; } this._cancelAsk(); this.queue = []; this.waiting = 0; this._say(); }

  /**
   * The waiting count in words.
   * @returns {string} "3 updates waiting", or ""
   */
  waitingText() { return this.waiting ? this.waiting + (this.waiting === 1 ? ' update' : ' updates') + ' waiting' : ''; }

  /**
   * Listens to the waiting count.
   * @param {function(number, string): void} fn
   * @returns {function(): void}
   */
  onWaiting(fn) { this._fns.push(fn); return () => { this._fns = this._fns.filter((f) => f !== fn); }; }

  /** @private */
  _say() {
    const t = this.waitingText();
    if (this._el) { this._el.textContent = t; this._el.hidden = !t; }
    this._fns.slice().forEach((fn) => fn(this.waiting, t));
  }

  /**
   * The "N updates waiting" status element (hidden at zero).
   * @param {Element} host
   * @returns {Element}
   */
  mount(host) {
    const d = host.ownerDocument, el = d.createElement('span');
    el.className = 'dl-waiting'; el.setAttribute('role', 'status'); el.setAttribute('aria-live', 'polite');
    el.textContent = this.waitingText(); el.hidden = !this.waiting;
    host.appendChild(el); this._el = el;
    return el;
  }

  /**
   * Stops: the stream, the clock listeners, the timers.
   * @returns {void}
   */
  dispose() {
    this._dead = true;
    if (this._off) { this._off(); this._off = null; }
    if (this._offPause) { this._offPause(); this._offPause = null; }
    if (this._offClock) { this._offClock(); this._offClock = null; }
    this._cancelAsk(); this.queue = []; this.rows.clear(); this._fns = []; this._sinks = [];
    if (this._el && this._el.parentNode) { this._el.parentNode.removeChild(this._el); }
    this._el = null;
  }
}


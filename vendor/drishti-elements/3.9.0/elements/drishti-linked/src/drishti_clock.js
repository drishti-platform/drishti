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
/* The page clock: the one as-of value of a page (the string "live" or {date?, instant?, position?}, the AsOf control's value), owned here. A data entry
   says how it reads it: `follow` (read again at each step; also what an entry that says nothing does), `fixed` (stays where it was first read), or a date YYYY-MM-DD (pinned to that day). A past clock
   makes an entry whose table cannot answer as-of show "live only"; it never draws today's rows unmarked. The clock is a plain object with listeners; with
   a bus it also hears the control's `asof.changed` and says it again to the page. Compare (two dates) is not here. */
import { ASOF_TOPIC, LIVE, normalizeAsOf, asOfEquals, isHistorical } from '../../drishti-values/src/drishti_index.js';

/** @private whether a word is a day (the values library's own check of a date decides) */
function isDay(word) { try { return typeof normalizeAsOf({ date: word }) === 'object'; } catch (e) { return false; } }

/**
 * The one clock of a page.
 */
export class PageClock {
  /**
   * @param {{value: *, bus: ?Object}} [o] value: the first as-of (default live); bus: an EventBus whose `asof.changed` this clock follows
   */
  constructor(o) {
    o = o || {};
    this._v = normalizeAsOf(o.value === undefined ? LIVE : o.value);
    this._on = [];
    this._paused = false;
    this._onPause = [];
    this._pins = new Map();
    this._off = o.bus && typeof o.bus.on === 'function' ? o.bus.on(ASOF_TOPIC, (p) => { if (p && p.value !== undefined) { this.set(p.value); this.pause(!!p.paused); } }) : null;
  }

  /** @returns {*} the clock's value (live, or {date?, instant?, position?}) */
  get value() { return this._v; }
  /** @returns {boolean} whether the page is looking at the past */
  get historical() { return isHistorical(this._v); }

  /**
   * Moves the clock; listeners hear one change when the value is different.
   * @param {*} v
   * @returns {boolean} whether it changed
   */
  set(v) {
    const next = normalizeAsOf(v);
    if (asOfEquals(next, this._v)) { return false; }
    const previous = this._v;
    this._v = next;
    if (isHistorical(next)) { this.pause(false); }
    this._on.slice().forEach((fn) => fn({ value: next, previous: previous, live: next === LIVE, historical: isHistorical(next) }));
    return true;
  }

  /** @returns {boolean} whether the page is paused: still on the present, but no live change is taken (the time strip's Paused) */
  get paused() { return this._paused; }

  /**
   * Pauses or resumes. A pause never reads anything again: the value is the same, the page only stops taking live changes.
   * @param {boolean} on
   * @returns {boolean} whether it changed
   */
  pause(on) {
    on = !!on && !this.historical;
    if (on === this._paused) { return false; }
    this._paused = on;
    this._onPause.slice().forEach((fn) => fn({ paused: on }));
    return true;
  }

  /**
   * Listens to a pause or a resume.
   * @param {function(Object): void} fn
   * @returns {function(): void} stops listening
   */
  onPause(fn) { this._onPause.push(fn); return () => { this._onPause = this._onPause.filter((x) => x !== fn); }; }

  /**
   * Listens to changes.
   * @param {function(Object): void} fn
   * @returns {function(): void} stops listening
   */
  onChange(fn) { this._on.push(fn); return () => { this._on = this._on.filter((x) => x !== fn); }; }

  /**
   * How an entry reads the clock now.
   * @param {string} entry
   * @param {?string} word follow | fixed | YYYY-MM-DD | null (null: the Sutra said nothing, and following is the default, so it is read as follow)
   * @returns {{mode: string, value: *, pinned: boolean}} mode: follow | fixed | date; value: the as-of to ask with; pinned: show the "pinned" chip
   */
  resolve(entry, word) {
    if (!word || word === 'follow') { return { mode: 'follow', value: this._v, pinned: false }; }
    if (word === 'fixed') {
      if (!this._pins.has(entry)) { this._pins.set(entry, this._v); }
      return { mode: 'fixed', value: this._pins.get(entry), pinned: true };
    }
    if (isDay(word)) { return { mode: 'date', value: normalizeAsOf({ date: word }), pinned: true }; }
    throw new Error('an as-of word that is not follow, fixed or a date: ' + word);
  }

  /**
   * Whether a step of the clock makes the entry read again: an entry that follows it, which is also an entry whose Sutra said nothing (follow is the default).
   * @param {?string} word
   * @returns {boolean}
   */
  follows(word) { return !word || word === 'follow'; }

  /**
   * Whether an entry cannot be shown at the clock now: the clock is in the past and the table cannot answer as-of.
   * @param {string} entry
   * @param {?string} word
   * @param {{asOf: boolean}} [capabilities] what the table can do (absent: assume it can)
   * @returns {boolean}
   */
  liveOnly(entry, word, capabilities) {
    if (!capabilities || capabilities.asOf !== false) { return false; }
    const r = this.resolve(entry, word);
    return isHistorical(r.value);
  }

  /**
   * Forgets the pins of `fixed` entries (a new page).
   * @returns {void}
   */
  reset() { this._pins.clear(); }

  /**
   * Stops listening to the bus.
   * @returns {void}
   */
  dispose() { if (this._off) { this._off(); this._off = null; } this._on = []; this._onPause = []; }
}

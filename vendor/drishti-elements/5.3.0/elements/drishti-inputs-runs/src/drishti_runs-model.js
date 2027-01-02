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
/* The rules of <drishti-progress> that need no page (Elements 5.3; Rachana level 1.13, 2.21.2): run rows kept to their shape, the
   once-per-run watch that decides done / failed / cancelled when rows arrive (never for a run already ended when first seen), the redraw
   pacer of level 1.5 (one paint per animation frame or per `every` ms, the newest rows drawn) and a time as text. Every value becomes text
   here; nothing is ever read as markup, an address or code. Contract: docs/element-contracts/drishti-progress.md. */

/** The states a painter knows; any other word is drawn as its own text (an open set). */
export const RUN_STATES = Object.freeze(['queued', 'running', 'done', 'failed', 'cancelled']);

/** The states that end a run, each raising its event once. */
export const RUN_ENDS = Object.freeze(['done', 'failed', 'cancelled']);

/** The most step words a progress panel takes. */
export const MAX_STEPS = 12;

/** The most runs a progress panel draws, the newest included. */
export const MAX_RUNS = 50;

/** @private a value as plain text: empty for nothing and for anything that is not a primitive */
export function plainText(v) {
  if (v === null || v === undefined) { return ''; }
  const t = typeof v;
  return t === 'string' ? v : t === 'number' || t === 'boolean' || t === 'bigint' ? String(v) : '';
}

/** @private a whole number kept to [lo, hi], or the fallback */
function clampInt(v, lo, hi, fallback) {
  const n = Number(v);
  return Number.isFinite(n) ? Math.max(lo, Math.min(hi, Math.trunc(n))) : fallback;
}

/**
 * One run row kept to its shape: text where text is drawn, numbers checked, percent kept to 0..100 (absent: null), the result left as is.
 * @param {Object} r a row of a job: entry
 * @returns {{id: string, state: string, step: ?number, of: ?number, percent: ?number, words: string, started: string, ended: string, by: string, result: *}}
 */
export function normalizeRun(r) {
  r = r && typeof r === 'object' ? r : {};
  const num = (v) => (v === null || v === undefined || v === '' || !Number.isFinite(Number(v)) ? null : Number(v));
  const pct = num(r.percent);
  return {
    id: plainText(r.id), state: plainText(r.state).trim(), step: num(r.step), of: num(r.of),
    percent: pct === null ? null : Math.max(0, Math.min(100, pct)), words: plainText(r.words),
    started: plainText(r.started), ended: plainText(r.ended), by: plainText(r.by), result: r.result,
  };
}

/**
 * The rows of a job: entry kept to their shape, newest first as given, at most `last` of them (1..50).
 * @param {Array<Object>} rows
 * @param {number} [last=50]
 * @returns {Array<Object>}
 */
export function normalizeRuns(rows, last) {
  const n = clampInt(last === undefined ? MAX_RUNS : last, 1, MAX_RUNS, MAX_RUNS);
  return (Array.isArray(rows) ? rows : []).slice(0, n).map(normalizeRun);
}

/**
 * The step words of a progress panel: 1..12 texts (more are cut at 12; none: null, so the run's words are used).
 * @param {*} steps
 * @returns {?string[]}
 */
export function stepWords(steps) {
  if (!Array.isArray(steps) || !steps.length) { return null; }
  return steps.slice(0, MAX_STEPS).map(plainText);
}

/**
 * Remembers each run's state across row updates and says which runs have just ended: an end event once per run, and never for a run
 * that was already ended the first time it was seen (a page opened after the run ended does not react to it).
 */
export class RunWatch {
  /** A watch that has seen no rows yet: the first rows close the runs already ended, without an event. */
  constructor() {
    /** @private id -> true once the run's end is decided (raised or not to be raised) */ this.closed = new Map();
  }

  /**
   * Takes the newest rows; answers the runs that ended since the last rows, each with the state that ended it.
   * @param {Array<Object>} runs normalised run rows
   * @returns {Array<{state: string, run: Object}>}
   */
  update(runs) {
    const out = [];
    (runs || []).forEach((run) => {
      if (!run.id) { return; }
      const ended = RUN_ENDS.includes(run.state), known = this.closed.has(run.id);
      if (!known) { this.closed.set(run.id, ended); return; }       // first sight: an ended run is closed without an event
      if (ended && !this.closed.get(run.id)) { this.closed.set(run.id, true); out.push({ state: run.state, run: run }); }
    });
    return out;
  }
}

/**
 * The redraw pacer of level 1.5: request() asks for a paint; paints come at most once per animation frame, or once per everyMs when it
 * is above 0. The paint function reads the newest state when it runs, so a skipped request costs nothing and an older answer is never
 * drawn after a newer one. A hidden page has no animation frames: its paint waits until it is shown.
 */
export class Pacer {
  /**
   * @param {Window} win the page's window (its requestAnimationFrame, setTimeout and clock)
   * @param {number} everyMs the least time between paints; 0: one animation frame
   * @param {function(): void} paint
   */
  constructor(win, everyMs, paint) {
    this.win = win || {};
    this.everyMs = clampInt(everyMs, 0, 3600000, 0);
    this.paint = paint;
    this.pending = 0;
    this.last = -Infinity;
  }

  /** @private */
  now() { const p = this.win.performance; return p && typeof p.now === 'function' ? p.now() : Date.now(); }

  /**
   * Asks for a paint (one is pending at a time).
   * @returns {void}
   */
  request() {
    if (this.pending) { return; }
    const run = () => { this.pending = 0; this.last = this.now(); this.paint(); };
    if (this.everyMs > 0) {
      const wait = Math.max(0, this.everyMs - (this.now() - this.last));
      this.pending = { t: this.win.setTimeout(run, wait) };
    } else if (typeof this.win.requestAnimationFrame === 'function') {
      this.pending = { f: this.win.requestAnimationFrame(run) };
    } else {
      this.pending = { t: (this.win.setTimeout || setTimeout)(run, 16) };
    }
  }

  /**
   * Drops a pending paint.
   * @returns {void}
   */
  cancel() {
    const p = this.pending;
    if (!p) { return; }
    if (p.f !== undefined && typeof this.win.cancelAnimationFrame === 'function') { this.win.cancelAnimationFrame(p.f); }
    if (p.t !== undefined) { (this.win.clearTimeout || clearTimeout)(p.t); }
    this.pending = 0;
  }
}

/**
 * A time as text in the reader's locale (date and time); a value that is not a time is its own text.
 * @param {*} v an ISO 8601 text, a number of milliseconds or a Date
 * @param {string} [locale]
 * @returns {{iso: string, text: string}} iso: for <time datetime> (empty when not a time)
 */
export function timeText(v, locale) {
  const raw = v instanceof Date ? v : typeof v === 'number' || (typeof v === 'string' && v.trim()) ? new Date(v) : null;
  if (!raw || Number.isNaN(raw.getTime())) { return { iso: '', text: plainText(v) }; }
  let text;
  try { text = new Intl.DateTimeFormat(locale || undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(raw); } catch (e) { text = raw.toISOString(); }
  return { iso: raw.toISOString(), text: text };
}

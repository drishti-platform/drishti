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
/* The status badge: statusBadge(el, events) draws the connection and the feeds together with drishti-core's state kit: "Live",
   "Connecting", "Reconnecting in 4 s" with Reconnect now, "Offline: 3 changes waiting", "Refused: ..." with Try again, "Missed 12 updates"
   with Refresh. Speaks changes of state and counts through a polite live region, at most one announcement in five seconds, never
   individual messages; nothing steals focus. */
import { h, tx } from '../../drishti-kernel/src/drishti_index.js';
import { showState, formatCount } from '../../drishti-values/src/drishti_index.js';
import { hlcWall } from '../../drishti-events-core/src/drishti_index.js';

/** How often the badge may speak, in milliseconds. */
export const ANNOUNCE_EVERY_MS = 5000;

/** How long the badge keeps "Gap healed at ..." and "Caught up at ..." on show, in milliseconds. */
export const NOTE_SHOWN_MS = 8000;

/**
 * A server position (an hlc, or a time in ms) as the time of day in UTC: '10:15:00 UTC'. Null when it cannot be read.
 * @param {(string|number|undefined|null)} at
 * @returns {?string}
 */
export function timeWords(at) {
  const ms = typeof at === 'number' && isFinite(at) ? at : hlcWall(at);
  return ms === null ? null : new Date(ms).toISOString().slice(11, 19) + ' UTC';
}

/**
 * The words for a healed gap: 'Gap healed at 10:15:00 UTC' (no time: 'Gap healed').
 * @param {(string|number|undefined|null)} at
 * @param {function((string|number)): ?string} [fmt] how a position is written (default timeWords)
 * @returns {string}
 */
export function healedWords(at, fmt) { const t = (fmt || timeWords)(at); return t ? 'Gap healed at ' + t : 'Gap healed'; }

/**
 * The words for a stream read again from the server's position: 'Caught up at 10:15:00 UTC' (no time: 'Caught up').
 * @param {(string|number|undefined|null)} at
 * @param {function((string|number)): ?string} [fmt]
 * @returns {string}
 */
export function caughtUpWords(at, fmt) { const t = (fmt || timeWords)(at); return t ? 'Caught up at ' + t : 'Caught up'; }

/**
 * The notice (the shape of drishti-core's notices: {id, text, tone}) for subscriptions that receive reduced detail, or null when none does.
 * @param {{count: number, since: ?number}} reduced how many subscriptions are reduced, and the earliest start the server gave
 * @param {function((string|number)): ?string} [fmt]
 * @returns {?{id: string, text: string, tone: string}}
 */
export function fidelityNotice(reduced, fmt) {
  if (!reduced || !reduced.count) { return null; }
  const t = reduced.since != null ? (fmt || timeWords)(reduced.since) : null;
  return { id: 'events.fidelity', text: tx('Reduced detail: the latest value per item, not every change{x}', { x: (t ? ' (since ' + t + ')' : '') }), tone: 'warn' };
}

/**
 * What the badge shows for a connection and its feeds: the state kit's kind, the words, and the button (pure: the tests read it).
 * @param {{state: string, waitMs: ?number, at: number, reason: ?string, suspended: boolean}} st the last $events.state (at: when)
 * @param {{missed: number, waiting: number, now: number, server: boolean, reduced: ({count: number, since: ?number}|undefined), note: ({text: string}|undefined)}} f
 *   missed: updates lost since the last Refresh; waiting: unsent publishes; reduced: subscriptions on reduced detail; note: words shown for a moment
 * @returns {{kind: string, text: string, detail: ?string, fix: ?string, tone: string}} fix: 'reconnect', 'refresh' or null
 */
export function badgeView(st, f) {
  const s = (st && st.state) || 'idle';
  const waiting = f.waiting ? ': ' + f.waiting + (f.waiting === 1 ? ' change waiting' : ' changes waiting') : '';
  if (!f.server) { return { kind: 'empty', text: tx('This page only'), detail: null, fix: null, tone: 'muted' }; }
  if (s === 'reconnecting') {
    const left = st.waitMs == null ? null : Math.max(0, Math.ceil((st.at + st.waitMs - f.now) / 1000));
    return { kind: 'stale', text: left ? tx('Reconnecting in ') + left + ' s' : tx('Reconnecting'), detail: (st.reason || null), fix: 'reconnect', tone: 'warn' };
  }
  if (s === 'offline') { return { kind: 'stale', text: tx('Offline{waiting}', { waiting }), detail: null, fix: null, tone: 'warn' }; }
  if (s === 'refused') { return { kind: 'error', text: tx('Refused'), detail: st.reason || null, fix: 'reconnect', tone: 'bad' }; }
  if (s === 'closed') { return { kind: 'stale', text: st.suspended ? tx('Paused') + waiting : tx('Closed') + waiting, detail: null, fix: 'reconnect', tone: 'muted' }; }
  if (s === 'connecting' || s === 'idle') { return { kind: 'empty', text: tx('Connecting{waiting}', { waiting }), detail: null, fix: null, tone: 'muted' }; }
  if (f.missed) { return { kind: 'stale', text: tx('Missed {missed}{x}', { missed: formatCount(f.missed), x: (f.missed === 1 ? ' update' : ' updates') }), detail: null, fix: 'refresh', tone: 'warn' }; }
  if (f.reduced && f.reduced.count) {
    const t = f.reduced.since != null ? timeWords(f.reduced.since) : null;
    return { kind: 'stale', text: tx('Reduced detail{waiting}', { waiting }), detail: t ? 'Since ' + t : null, fix: null, tone: 'warn' };
  }
  if (f.note) { return { kind: 'empty', text: f.note.text + waiting, detail: null, fix: null, tone: 'good' }; }
  return { kind: 'empty', text: tx('Live{waiting}', { waiting }), detail: null, fix: null, tone: 'good' };
}

/**
 * Draws the connection's and the feeds' state into an element, and keeps it current.
 * @param {HTMLElement} el
 * @param {Object} events an Events
 * @param {{refresh: function(): void, tickMs: number, noteMs: number, onNotice: function(?Object): void}} [o] refresh: what Refresh does after missed updates
 *   (default: forget the count); noteMs: how long 'Gap healed at ...' stays (default NOTE_SHOWN_MS); onNotice: told the fidelityNotice (or null) whenever it changes
 * @returns {function(): void} stops it
 */
export function statusBadge(el, events, o) {
  const opts = Object.assign({ tickMs: 1000, noteMs: NOTE_SHOWN_MS }, o);
  const doc = el.ownerDocument, clock = events.clock;
  let st = { state: events.state, at: clock.now(), waitMs: null, reason: null };
  let missed = 0, note = null, noticeKey = null;
  const reducedBy = new Map();
  let spoken = '', lastSpoke = -Infinity, pending = null, timer = null, stopped = false;
  el.classList.add('drishti-events-badge');
  const box = h(doc, 'span', { cls: 'drishti-events-badge-state' });
  const voice = h(doc, 'span', { cls: 'drishti-visually-hidden', attrs: { role: 'status', 'aria-live': 'polite' } });
  el.appendChild(box);
  el.appendChild(voice);
  const say = (words) => {
    if (words === spoken) { return; }
    const now = clock.now();
    if (now - lastSpoke >= ANNOUNCE_EVERY_MS) { voice.textContent = words; spoken = words; lastSpoke = now; pending = null; return; }
    pending = words;
  };
  const waitingNow = () => { const m = events.metrics(); return (m.outbox && m.outbox.count) || 0; };
  const draw = () => {
    if (stopped) { return; }
    if (note && clock.now() >= note.until) { note = null; }
    let since = null;
    reducedBy.forEach((v) => { if (v !== null && (since === null || v < since)) { since = v; } });
    const reduced = { count: reducedBy.size, since: since };
    const notice = fidelityNotice(reduced), key = notice ? notice.text : null;
    if (key !== noticeKey) { noticeKey = key; if (opts.onNotice) { opts.onNotice(notice); } }
    const v = badgeView(st, { missed: missed, waiting: waitingNow(), now: clock.now(), server: !!events._adapter('server'), reduced: reduced, note: note });
    const fix = v.fix === 'reconnect' ? { label: tx('Reconnect now'), run: () => events.reconnect() }
      : v.fix === 'refresh' ? { label: tx('Refresh'), run: () => { missed = 0; if (opts.refresh) { opts.refresh(); } draw(); } } : undefined;
    showState(box, v.kind, { text: v.text, detail: v.detail || undefined, fix: fix, compact: true, role: 'presentation' });
    box.setAttribute('data-tone', v.tone);
    el.setAttribute('data-state', st.state);
    say(v.text.replace(/ in \d+ s$/, ''));
    if (pending && clock.now() - lastSpoke >= ANNOUNCE_EVERY_MS) { say(pending); }
  };
  const offs = [
    events.on('$events.state', (m) => { st = Object.assign({ at: clock.now() }, m.data); draw(); }),
    events.on('$events.gap', (m) => { const g = m.data; if (!g.recoverable) { missed += Math.max(0, (g.to - g.from + 1) || 0); draw(); } }),
    events.on('$events.healed', (m) => { note = { text: healedWords(m.data.at), until: clock.now() + opts.noteMs }; draw(); }),
    events.on('$events.resync', (m) => { if (m.data.at != null) { note = { text: caughtUpWords(m.data.at), until: clock.now() + opts.noteMs }; draw(); } }),
    events.on('$events.fidelity', (m) => {
      const d = m.data;
      if (d.mode === 'full') { reducedBy.delete(d.pattern); } else { reducedBy.set(d.pattern, d.since == null ? null : d.since); }
      draw();
    })
  ];
  const tick = () => { timer = clock.setTimeout(() => { draw(); tick(); }, opts.tickMs); };
  tick();
  draw();
  return () => {
    stopped = true;
    offs.forEach((f) => f());
    if (timer !== null) { clock.clearTimeout(timer); }
    if (box.parentNode === el) { el.removeChild(box); }
    if (voice.parentNode === el) { el.removeChild(voice); }
    el.classList.remove('drishti-events-badge');
  };
}

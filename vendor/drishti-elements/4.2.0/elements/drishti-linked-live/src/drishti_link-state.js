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
/* L05: the link groups, the brushes and the as-of of a page kept in its route and view state, and read back. The state is plain text (a route parameter or a
   view-state value). Reading it again validates every context (a context that is not well formed is left out, never guessed) and puts the brushes and the
   clock back; a brush whose panel is not on the page is kept out. The state holds no row and no figure: a brush is a context (keys, a filter tree or a range). */
import { isContext } from '../../drishti-linked/src/drishti_index.js';

const VERSION = 1;

/**
 * The state of a page's links as an object.
 * @param {Object} co a LinkCoordinator
 * @param {?Object} clock a PageClock
 * @returns {{v: number, brushes: Array, asOf: *, paused: boolean}}
 */
export function captureLinkState(co, clock) {
  return { v: VERSION, brushes: co.state().map((e) => [e[0], e[1], e[2]]), asOf: clock ? clock.value : 'live', paused: !!(clock && clock.paused) };
}

/**
 * The state as text (stable: the same state is the same text).
 * @param {Object} co
 * @param {?Object} clock
 * @returns {string}
 */
export function linkStateText(co, clock) { return JSON.stringify(captureLinkState(co, clock)); }

/**
 * Reads state back: brushes of panels the page holds and of a well formed context are applied, the clock is moved, the page is paused again.
 * @param {Object} co
 * @param {?Object} clock
 * @param {string|Object} text the state, as text or as an object
 * @returns {{ok: boolean, brushes: number, dropped: number, reason: ?string}}
 */
export function restoreLinkState(co, clock, text) {
  let st = text;
  if (typeof text === 'string') { try { st = JSON.parse(text); } catch (e) { return { ok: false, brushes: 0, dropped: 0, reason: 'the state is not readable' }; } }
  if (!st || st.v !== VERSION || !Array.isArray(st.brushes)) { return { ok: false, brushes: 0, dropped: 0, reason: 'the state is of another form' }; }
  const keep = st.brushes.filter((e) => Array.isArray(e) && e.length === 3 && typeof e[0] === 'string' && typeof e[1] === 'string' && isContext(e[2]) && co.panelInfo(e[1]));
  co.setState(keep);
  if (clock) { if (st.asOf !== undefined) { clock.set(st.asOf); } clock.pause(!!st.paused); }
  return { ok: true, brushes: keep.length, dropped: st.brushes.length - keep.length, reason: null };
}

/**
 * Keeps a page's link state in a place the host owns (a route parameter, a view-state value): written when the brushes or the as-of change, read once now.
 * @param {Object} co
 * @param {?Object} clock
 * @param {{read: function(): ?string, write: function(string): void}} store
 * @returns {function(): void} stops
 */
export function syncLinkState(co, clock, store) {
  const saved = store.read();
  if (saved) { restoreLinkState(co, clock, saved); }
  let last = linkStateText(co, clock), muted = false;
  const save = () => { if (muted) { return; } const t = linkStateText(co, clock); if (t !== last) { last = t; store.write(t); } };
  const a = co.onChange(save), b = clock ? clock.onChange(save) : null, c = clock && clock.onPause ? clock.onPause(save) : null;
  return () => { muted = true; a(); if (b) { b(); } if (c) { c(); } };
}

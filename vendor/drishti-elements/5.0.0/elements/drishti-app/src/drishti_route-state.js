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
/* The route state: a screen's own state (a tab, a filter, a selection, an as-of value) in one query parameter of the address, so a link
   opens the screen as it was. serializeRoute and restoreRoute are pure (a compact base64url of the state's JSON, never longer than the
   cap, a bad string restores to null and never throws); RouteState reads and writes the one parameter through the page's location and
   history and hears the back and forward buttons. A host names the parameter; nothing here knows what the state means. */

/** The longest serialized state (characters) an address may carry. */
export const ROUTE_MAX = 2000;

function toBase64(bytes) {
  let s = '';
  for (let i = 0; i < bytes.length; i++) { s += String.fromCharCode(bytes[i]); }
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
function fromBase64(t) {
  const s = atob(t.replace(/-/g, '+').replace(/_/g, '/'));
  const out = new Uint8Array(s.length);
  for (let i = 0; i < s.length; i++) { out[i] = s.charCodeAt(i); }
  return out;
}

/**
 * A state as one short string of URL-safe characters.
 * @param {Object} state plain JSON (an object)
 * @returns {string} '' for an empty state
 * @throws {Error} when the state is not an object or its string is longer than ROUTE_MAX
 */
export function serializeRoute(state) {
  if (state === null || typeof state !== 'object' || Array.isArray(state)) { throw new Error('routeState: the state is an object'); }
  if (!Object.keys(state).length) { return ''; }
  const out = toBase64(new TextEncoder().encode(JSON.stringify(state)));
  if (out.length > ROUTE_MAX) { throw new Error('routeState: the state is ' + out.length + ' characters; an address carries at most ' + ROUTE_MAX); }
  return out;
}

/**
 * The state a string stands for, or null when it is empty, damaged or not an object (a link somebody edited opens the screen as new).
 * @param {?string} text
 * @returns {?Object}
 */
export function restoreRoute(text) {
  if (!text || typeof text !== 'string' || text.length > ROUTE_MAX) { return null; }
  try {
    const v = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(fromBase64(text)));
    return v && typeof v === 'object' && !Array.isArray(v) ? v : null;
  } catch (e) { return null; }
}

/**
 * The route state of a window: one query parameter of its address.
 */
export class RouteState {
  /**
   * @param {Window} win
   * @param {{param: string, push: boolean}} [o] param: the query parameter (default "s"); push: write adds a history entry (default: replaces
   *   the current one, so the back button leaves the screen)
   */
  constructor(win, o) {
    this.win = win;
    this.o = Object.assign({ param: 's', push: false }, o);
    this.offs = [];
  }

  /**
   * The state in the address now (null when none or damaged).
   * @returns {?Object}
   */
  read() { return restoreRoute(new URL(this.win.location.href).searchParams.get(this.o.param)); }

  /**
   * Writes the state into the address (an empty state takes the parameter off); other parameters stay.
   * @param {Object} state
   * @param {{push: boolean}} [w]
   * @returns {string} the address now
   */
  write(state, w) {
    const u = new URL(this.win.location.href), s = serializeRoute(state);
    if (s) { u.searchParams.set(this.o.param, s); } else { u.searchParams.delete(this.o.param); }
    const push = w && w.push !== undefined ? w.push : this.o.push;
    this.win.history[push ? 'pushState' : 'replaceState'](null, '', u.pathname + u.search + u.hash);
    return u.href;
  }

  /**
   * Hears the back and forward buttons: fn gets the state of the address then.
   * @param {function(?Object): void} fn
   * @returns {function(): void} stops
   */
  onChange(fn) {
    const f = () => fn(this.read());
    this.win.addEventListener('popstate', f);
    const off = () => this.win.removeEventListener('popstate', f);
    this.offs.push(off);
    return off;
  }

  /**
   * Stops listening.
   * @returns {void}
   */
  destroy() { this.offs.splice(0).forEach((f) => f()); }
}

/**
 * A route state for a window.
 * @param {Window} win
 * @param {Object} [o] see RouteState
 * @returns {RouteState}
 */
export function routeState(win, o) { return new RouteState(win, o); }

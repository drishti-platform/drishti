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
/* The one channel for an earlier spelling (an option, a method or an event a later name replaced): one console warning per name per page,
   and the list of what was met so far (a test reads it). Nothing else in Elements warns about old names on its own. */

const seen = new Map();

/**
 * Says once per page that an earlier spelling was used, and what to write instead.
 * @param {string} name the earlier spelling
 * @param {string} instead the name to write
 * @param {string} removedIn the version that no longer accepts it
 * @returns {boolean} whether this call warned (false: said before on this page)
 */
export function deprecated(name, instead, removedIn) {
  if (seen.has(name)) { return false; }
  seen.set(name, { name: name, instead: instead, removedIn: removedIn });
  if (typeof console !== 'undefined' && console.warn) { console.warn('drishti: ' + name + ' is an earlier spelling of ' + instead + '; it works until ' + removedIn + '.'); }
  return true;
}

/**
 * The earlier spellings met on this page so far, in order.
 * @returns {Array<{name: string, instead: string, removedIn: string}>}
 */
export function deprecations() { return Array.from(seen.values()); }

/**
 * Forgets what was met (a test's fresh start).
 * @returns {void}
 */
export function resetDeprecations() { seen.clear(); }

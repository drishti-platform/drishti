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
/* The few one-line helpers and constants more than one library needs, each written once: a value as a list, a value as text, whether it is a finite number, the SVG
   namespace, the line styles and ends, an option as {value, label}, and the ULID (the id of a change). */

/** The SVG namespace, for every element a library draws with createElementNS. */
export const SVG_NS = 'http://www.w3.org/2000/svg';

/**
 * A value as a list: the array itself, or an empty one for anything else.
 * @param {*} x
 * @returns {Array}
 */
export const asList = (x) => (Array.isArray(x) ? x : []);

/**
 * A value as text: empty for null and undefined, else String(v).
 * @param {*} v
 * @returns {string}
 */
export const asText = (v) => (v === null || v === undefined ? '' : String(v));

/**
 * Whether a value is a number that is finite (not NaN, not an infinity, not a numeric string).
 * @param {*} v
 * @returns {boolean}
 */
export const isFiniteNumber = (v) => typeof v === 'number' && isFinite(v);

/** The line styles a line or an edge can have (a status is told by its line and glyph, never colour alone). */
export const LINE_STYLES = Object.freeze(['solid', 'dashed', 'dotted']);
/** The ends a line or an edge can have at its target. */
export const LINE_ENDS = Object.freeze(['arrow', 'cross', 'none']);

/**
 * An option as a list or a column offers it: a {value, label} object, or a plain value that is its own label.
 * @param {*} o
 * @returns {{value: *, label: string}}
 */
export function asOption(o) { return o !== null && typeof o === 'object' ? { value: o.value, label: String(o.label !== undefined ? o.label : o.value) } : { value: o, label: String(o) }; }

const CROCKFORD = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';

/**
 * A ULID: 26 characters, a time (48 bits) then randomness (80 bits), sortable by creation.
 * @param {number} [now] milliseconds (default: now)
 * @param {function(): number} [rnd] a random number in [0, 1) (default: crypto, else Math.random)
 * @returns {string}
 */
export function ulid(now, rnd) {
  let t = typeof now === 'number' ? now : Date.now(), out = '';
  for (let i = 0; i < 10; i++) { out = CROCKFORD[t % 32] + out; t = Math.floor(t / 32); }
  const bytes = new Uint8Array(16);
  const c = typeof globalThis !== 'undefined' ? globalThis.crypto : null;
  if (!rnd && c && c.getRandomValues) { c.getRandomValues(bytes); } else { const r = rnd || Math.random; for (let i = 0; i < 16; i++) { bytes[i] = Math.floor(r() * 256); } }
  for (let i = 0; i < 16; i++) { out += CROCKFORD[bytes[i] % 32]; }
  return out;
}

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
/* JSON Patch (RFC 6902) for the one state object of a turn, and nothing else: STATE_DELTA's operations are applied to a copy of that object and the copy
   replaces it only when every operation succeeded (a failed patch changes nothing). A path is read as RFC 6901 and may reach only into the object itself: a
   segment that names __proto__, constructor or prototype is refused, so a patch can never reach a prototype, a function or any other model. The value of
   an operation is data (JSON) copied in, never run. */

/** Why a patch was refused. */
export class PatchError extends Error {
  /** @param {string} message @param {number} [index] the operation's position */
  constructor(message, index) { super(message); this.name = 'PatchError'; this.index = index === undefined ? -1 : index; }
}

/** The most operations one patch may carry. */
export const PATCH_MAX_OPS = 5000;

/** @private a key that would reach a prototype */
function unsafe(k) { return k === '__proto__' || k === 'constructor' || k === 'prototype'; }

/** @private a plain JSON copy (functions, symbols and cycles are refused) */
function copy(v, depth) {
  if (depth > 64) { throw new PatchError('the value is nested too deeply'); }
  if (v === null || typeof v === 'string' || typeof v === 'boolean') { return v; }
  if (typeof v === 'number') { if (!isFinite(v)) { throw new PatchError('a number that is not finite'); } return v; }
  if (Array.isArray(v)) { return v.map((x) => copy(x, depth + 1)); }
  if (typeof v === 'object' && Object.getPrototypeOf(v) === Object.prototype) {
    const o = {};
    Object.keys(v).forEach((k) => { if (unsafe(k)) { throw new PatchError('a key named ' + k + ' is refused'); } o[k] = copy(v[k], depth + 1); });
    return o;
  }
  throw new PatchError('a value that is not JSON');
}

/**
 * A plain JSON copy of a value (what the state is made of).
 * @param {*} v
 * @returns {*}
 * @throws {PatchError} for a function, a cycle, a number that is not finite or a key that names a prototype
 */
export function plainCopy(v) { return copy(v, 0); }

/** @private the segments of a pointer */
function pointer(p, i) {
  if (typeof p !== 'string' || (p !== '' && p[0] !== '/')) { throw new PatchError('a path must be a JSON pointer', i); }
  if (p === '') { return []; }
  return p.slice(1).split('/').map((s) => {
    const t = s.replace(/~1/g, '/').replace(/~0/g, '~');
    if (unsafe(t)) { throw new PatchError('a path may not name ' + t, i); }
    return t;
  });
}

/** @private the container and key a path ends in */
function parent(doc, segs, i) {
  let at = doc;
  for (let k = 0; k < segs.length - 1; k++) {
    at = Array.isArray(at) ? at[index(segs[k], at.length, false, i)] : (at && typeof at === 'object' && Object.prototype.hasOwnProperty.call(at, segs[k]) ? at[segs[k]] : undefined);
    if (at === undefined || at === null || typeof at !== 'object') { throw new PatchError('the path does not exist', i); }
  }
  return at;
}

/** @private an array index from a segment */
function index(s, len, forAdd, i) {
  if (s === '-' && forAdd) { return len; }
  if (!/^(0|[1-9]\d*)$/.test(s)) { throw new PatchError('not an array index: ' + s, i); }
  const n = Number(s);
  if (n > len || (n === len && !forAdd)) { throw new PatchError('the index is past the end', i); }
  return n;
}

/** @private reads the value at a path (undefined when absent) */
function read(doc, segs, i) {
  let at = doc;
  for (const s of segs) {
    if (Array.isArray(at)) { at = at[index(s, at.length, false, i)]; } else if (at && typeof at === 'object' && Object.prototype.hasOwnProperty.call(at, s)) { at = at[s]; } else { return undefined; }
  }
  return at;
}

/** @private */
function same(a, b) { return JSON.stringify(a) === JSON.stringify(b); }

/**
 * Applies a patch to a copy of a state and returns the new state; the given state is not changed, and nothing changes at all when an operation fails.
 * @param {Object} state the turn's state object
 * @param {Array<{op: string, path: string, value: *, from: string}>} ops add, remove, replace, move, copy, test
 * @returns {*} the new state (a root replace may return any JSON value)
 * @throws {PatchError} naming the operation that failed
 */
export function applyPatch(state, ops) {
  if (!Array.isArray(ops)) { throw new PatchError('a patch is a list of operations'); }
  if (ops.length > PATCH_MAX_OPS) { throw new PatchError('a patch of more than ' + PATCH_MAX_OPS + ' operations'); }
  let doc = copy(state === undefined ? {} : state, 0);
  ops.forEach((o, i) => {
    if (!o || typeof o !== 'object') { throw new PatchError('an operation is an object', i); }
    const segs = pointer(o.path, i), op = o.op;
    const put = (at, key, v, adding) => { if (Array.isArray(at)) { const n = index(key, at.length, adding, i); if (adding) { at.splice(n, 0, v); } else { at[n] = v; } } else { at[key] = v; } };
    const take = (s2) => {
      if (!s2.length) { throw new PatchError('the root cannot be taken', i); }
      const at = parent(doc, s2, i), key = s2[s2.length - 1];
      if (Array.isArray(at)) { return at.splice(index(key, at.length, false, i), 1)[0]; }
      if (!Object.prototype.hasOwnProperty.call(at, key)) { throw new PatchError('the path does not exist', i); }
      const v = at[key]; delete at[key]; return v;
    };
    switch (op) {
      case 'add': case 'replace': {
        const v = copy(o.value, 0);
        if (!segs.length) { doc = v; break; }
        const at = parent(doc, segs, i), key = segs[segs.length - 1];
        if (op === 'replace' && read(doc, segs, i) === undefined) { throw new PatchError('replace needs an existing path', i); }
        put(at, key, v, op === 'add');
        break;
      }
      case 'remove': take(segs); break;
      case 'move': case 'copy': {
        const from = pointer(o.from, i);
        if (op === 'move' && segs.length > from.length && from.every((s, k) => segs[k] === s)) { throw new PatchError('a value cannot move into itself', i); }
        const v = op === 'move' ? take(from) : copy(read(doc, from, i), 0);
        if (v === undefined) { throw new PatchError('from does not exist', i); }
        if (!segs.length) { doc = v; break; }
        put(parent(doc, segs, i), segs[segs.length - 1], v, true);
        break;
      }
      case 'test': if (!same(read(doc, segs, i), copy(o.value, 0))) { throw new PatchError('the test failed', i); } break;
      default: throw new PatchError('unknown operation ' + String(op), i);
    }
  });
  return doc;
}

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
/* drishti-grid-chrome, the plan of a row drag (grid parity E33): where moved rows land, and the parent a row takes in a tree. Pure functions of the rows
   (no page): the drag, the keys and the tests ask the same ones. */

import { tg } from '../../drishti-kernel/src/drishti_index.js';
/**
 * The order of the rows' ids after some of them move before or after another.
 * @param {string[]} order the ids in the source's order
 * @param {string[]} moving the ids that move (any order; they keep the order they have in `order`)
 * @param {string} target the id they land beside
 * @param {('before'|'after')} where
 * @returns {?string[]} the new order, or null when nothing would change (the target is itself moving, or an id is unknown)
 */
export function planRowMove(order, moving, target, where) {
  const set = new Set(moving.map(String));
  if (!set.size || set.has(String(target)) || order.indexOf(String(target)) < 0) { return null; }
  const picked = order.filter((id) => set.has(id));
  if (picked.length !== set.size) { return null; }
  const rest = order.filter((id) => !set.has(id)), at = rest.indexOf(String(target)) + (where === 'after' ? 1 : 0);
  const out = rest.slice(0, at).concat(picked, rest.slice(at));
  return out.every((id, i) => id === order[i]) ? null : out;
}

/**
 * The ids of every row below some rows in a tree of rows that name their parent.
 * @param {Object[]} rows
 * @param {function(Object): string} getId
 * @param {function(Object): *} parentOf the parent's id of a row (empty for a top row)
 * @param {string[]} ids
 * @returns {Set<string>} the ids given and all their descendants
 */
export function withDescendants(rows, getId, parentOf, ids) {
  const out = new Set(ids.map(String)), kids = new Map();
  rows.forEach((r) => { const p = parentOf(r); if (p !== null && p !== undefined && p !== '') { const k = String(p); if (!kids.has(k)) { kids.set(k, []); } kids.get(k).push(String(getId(r))); } });
  const todo = Array.from(out);
  while (todo.length) { (kids.get(todo.pop()) || []).forEach((c) => { if (!out.has(c)) { out.add(c); todo.push(c); } }); }
  return out;
}

/**
 * Makes rows children of another (rows that name their parent): the moved rows get the target as their parent. A row never becomes a child of itself or of
 * one of its own descendants.
 * @param {Object[]} rows every row
 * @param {function(Object): string} getId
 * @param {string} field the field that names the parent
 * @param {string[]} moving ids
 * @param {?string} target the new parent's id; null or '' makes them top rows
 * @returns {{ok: boolean, why: ?string, rows: ?Object[], changed: number}} the rows with the moved ones copied and changed (the others are the same objects)
 */
export function planReparent(rows, getId, field, moving, target) {
  const parentOf = (r) => r[field];
  const below = withDescendants(rows, getId, parentOf, moving);
  if (target !== null && target !== undefined && target !== '' && below.has(String(target))) { return { ok: false, why: tg('A row cannot become its own child or a child of its own children'), rows: null, changed: 0 }; }
  const set = new Set(moving.map(String));
  let changed = 0;
  const out = rows.map((r) => {
    if (!set.has(String(getId(r)))) { return r; }
    const now = parentOf(r), want = target === undefined ? null : target;
    if ((now === null || now === undefined || now === '' ? null : String(now)) === (want === null || want === '' ? null : String(want))) { return r; }
    changed++;
    return Object.assign({}, r, { [field]: want === null || want === '' ? null : want });
  });
  return { ok: true, why: null, rows: out, changed: changed };
}

/**
 * Where a pointer is on a row: the top quarter is before it, the bottom quarter after it, the middle is into it (a tree: a child; else the nearer half).
 * @param {number} y the pointer's offset in the row, px
 * @param {number} height the row's height, px
 * @param {boolean} tree whether the middle means "into"
 * @returns {('before'|'after'|'into')}
 */
export function dropWhere(y, height, tree) {
  const f = height > 0 ? y / height : 0.5;
  if (tree && f > 0.25 && f < 0.75) { return 'into'; }
  return f < 0.5 ? 'before' : 'after';
}

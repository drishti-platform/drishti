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
/* drishti-grid-headings, the plan of a heading's move: where a dragged heading may go, what it does to the pin, and why a lock refuses it. Pure
   functions of the column list (no page): the drag, the keyboard and the tests ask the same ones. Locks are column options:
     movable: false      the heading cannot be dragged at all
     fixedPlace: true  it stays where it is (not moved, not pinned or unpinned, nothing dropped across it)
     fixedPin: true    its pin (left, right, none) stays; it may still be moved inside its pane */

import { tg } from '../../drishti-kernel/src/drishti_index.js';
/** @private */
const pinOf = (c) => c.pinned || null;

/**
 * Whether a heading may be picked up, and if not, why in words.
 * @param {Object} col a normalized column
 * @returns {{ok: boolean, why: ?string}}
 */
export function canPick(col) {
  if (!col) { return { ok: false, why: tg('no such column') }; }
  if (col.movable === false) { return { ok: false, why: (col.header || col.id) + ' cannot be moved' }; }
  if (col.fixedPlace) { return { ok: false, why: (col.header || col.id) + ' stays where it is' }; }
  return { ok: true, why: null };
}

/**
 * The plan of a move: the new order of every column, and the pin the column gets.
 * @param {Object[]} cols every column, hidden ones too, in order
 * @param {string} id the dragged column
 * @param {?{id: string, after: boolean}} target the heading dropped on and which side of it (null: only the pin changes)
 * @param {(string|null|undefined)} zone 'left' | 'right' | null (unpinned) | undefined (the pin is kept)
 * @returns {{ok: boolean, why: ?string, order: ?string[], pin: (string|null|undefined), changed: boolean}}
 */
export function planMove(cols, id, target, zone) {
  const no = (why) => ({ ok: false, why: why, order: null, pin: undefined, changed: false });
  const col = cols.find((c) => c.id === id), head = (c) => c.header || c.id;
  const pick = canPick(col);
  if (!pick.ok) { return no(pick.why); }
  const pin = zone === undefined ? pinOf(col) : zone;
  if (pin !== pinOf(col) && col.fixedPin) { return no(head(col) + ' stays ' + (pinOf(col) ? 'pinned ' + pinOf(col) : 'unpinned')); }
  const before = cols.map((c) => c.id), rest = before.filter((x) => x !== id);
  let at = rest.length;
  if (target) {
    const t = rest.indexOf(target.id);
    if (t < 0) { return no('no column ' + target.id); }
    at = t + (target.after ? 1 : 0);
  } else if (pin === 'left') { at = 0; }
  else if (pin !== 'right') { at = before.indexOf(id); }
  const order = rest.slice(0, at).concat(id, rest.slice(at));
  for (const c of cols) {
    if (c.id !== id && c.fixedPlace && order.indexOf(c.id) !== before.indexOf(c.id)) { return no('Not there: ' + head(c) + ' stays where it is'); }
  }
  const changed = pin !== pinOf(col) || order.some((x, i) => x !== before[i]);
  return { ok: true, why: null, order: order, pin: pin, changed: changed };
}

/**
 * The heading a step along the shown columns leads to: the neighbour in the same pane (a step never crosses into another pane; pinning does that).
 * @param {Object[]} shown the shown columns in display order (ColumnModel.visible())
 * @param {string} id
 * @param {number} dir -1 or +1
 * @returns {?{id: string, after: boolean}} null at the end of the pane
 */
export function stepTarget(shown, id, dir) {
  const i = shown.findIndex((c) => c.id === id);
  if (i < 0) { return null; }
  const n = shown[i + dir];
  return n && pinOf(n) === pinOf(shown[i]) ? { id: n.id, after: dir > 0 } : null;
}

/**
 * Does a plan: the pin, then the place, as the column model's own calls (each says it changed).
 * @param {Object} columns the grid's ColumnModel
 * @param {string} id
 * @param {{ok: boolean, order: string[], pin: (string|null|undefined)}} plan
 * @returns {void}
 */
export function applyPlan(columns, id, plan) {
  if (!plan.ok) { return; }
  const col = columns.get(id);
  if (plan.pin !== undefined && (col.pinned || null) !== plan.pin) { columns.pin(id, plan.pin); }
  const to = plan.order.indexOf(id);
  if (columns.all().findIndex((c) => c.id === id) !== to) { columns.move(id, to); }
}

/**
 * The sort badge's number for a column: its place in a sort of several columns (nothing for a sort of one).
 * @param {Array<{colId: string, sort: string}>} sortModel
 * @param {string} id
 * @returns {?number} 1-based, or null
 */
export function sortRank(sortModel, id) {
  if (!sortModel || sortModel.length < 2) { return null; }
  const i = sortModel.findIndex((s) => s.colId === id);
  return i < 0 ? null : i + 1;
}

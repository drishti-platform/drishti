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
/* The rules of the drag layer that need no page (Elements 5.3; Rachana level 1.13, 2.21.9; ViewModel contract 1.13): which panels offer
   a move, a reorder, a drag or a drop, the view events the layer raises and their details, where a reorder lands, whether a target takes
   a type, and the keys that open "Move to…". Nothing here moves a row: the layer only raises the reader's gesture, and the host's data
   says where a row is. */

import { isObject as isObj, asText as text } from '../../drishti-kernel/src/drishti_index.js';

/** The view events of the drag layer, raised as `elements-view:<name>` (the names the 1.13 painter expects). */
export const DRAG_EVENTS = Object.freeze(['move', 'reorder', 'drop', 'move-to']);

/** A drag type (LEVEL-1.13 2.21.9). */
export const DRAG_TYPE = /^[a-z][a-z0-9-]{0,31}$/;

const listed = (on, name) => isObj(on) && Array.isArray(on[name]) && on[name].length > 0;

/**
 * What a panel offers to the drag layer, or null when it offers nothing: {panel, kind, title, move: 'board'|'tree'|null, reorder, drag,
 * accepts}. A board offers its move only when its `on.move` list is written (a board of an older view stays as it was); `reorder` is
 * `reorder: true` on a table, grid or ladder; a tree's move is `reparent: true`; `drag` the type it offers; `accepts` the types its `drop`
 * takes (1 to 8).
 * @param {Object} panel a PanelView
 * @returns {?{panel: string, kind: string, title: string, move: ?string, reorder: boolean, drag: ?string, accepts: string[]}}
 */
export function dragFacts(panel) {
  if (!isObj(panel) || typeof panel.kind !== 'string' || panel.id === undefined || panel.id === null) { return null; }
  const on = panel.on, kind = panel.kind;
  const out = { panel: text(panel.id), kind: kind, title: text(panel.title || panel.id), move: null, reorder: false, drag: null, accepts: [] };
  if (kind === 'board' && listed(on, 'move')) { out.move = 'board'; }
  if (kind === 'tree' && panel.reparent === true) { out.move = 'tree'; }
  if (panel.reorder === true && ['table', 'grid', 'ladder'].indexOf(kind) >= 0) { out.reorder = true; }
  if (isObj(panel.drag) && DRAG_TYPE.test(text(panel.drag.as))) { out.drag = text(panel.drag.as); }
  if (isObj(panel.drop) && Array.isArray(panel.drop.accepts)) { out.accepts = panel.drop.accepts.map(text).filter((t) => DRAG_TYPE.test(t)).slice(0, 8); }
  return out.move || out.reorder || out.drag || out.accepts.length ? out : null;
}

/**
 * Whether the items of a panel can be picked up (a move, a reorder or a drag).
 * @param {?Object} facts dragFacts
 * @returns {boolean}
 */
export function lifts(facts) { return !!facts && !!(facts.move || facts.reorder || facts.drag); }

/**
 * Where a reorder lands: the key it goes before, '' for the end, or null when it would stay where it is.
 * @param {string[]} keys the panel's keys in the order shown
 * @param {string} key the row moved
 * @param {?string} over the row under the pointer ('' or null: past the last row)
 * @param {boolean} after the pointer is on the lower half of that row
 * @returns {?string}
 */
export function reorderBefore(keys, key, over, after) {
  const list = keys.map(text), k = text(key);
  if (list.indexOf(k) < 0) { return null; }
  let before;
  if (over === null || over === undefined || text(over) === '') { before = ''; }
  else {
    const at = list.indexOf(text(over));
    if (at < 0) { return null; }
    before = after ? (at + 1 < list.length ? list[at + 1] : '') : list[at];
  }
  if (before === k) { return null; }
  const rest = list.filter((x) => x !== k), now = list.indexOf(k);
  const next = now + 1 < list.length ? list[now + 1] : '';
  return before === next || (before === '' && now === list.length - 1) || (before !== '' && rest.indexOf(before) < 0) ? null : before;
}

/**
 * Whether a target takes a thing of a type, with the words the target shows while it is held over it.
 * @param {?string} type the type dragged
 * @param {string[]} accepts the target's types
 * @param {function(string, Object): string} say the words (tx)
 * @returns {{ok: boolean, words: string}}
 */
export function takes(type, accepts, say) {
  const ok = !!type && Array.isArray(accepts) && accepts.indexOf(type) >= 0;
  return { ok: ok, words: ok ? say('Accepts: {type}. Release to add.', { type: type }) : say('Does not accept: {type}.', { type: type || '' }) };
}

/**
 * The detail of a view event, in the shape the 1.13 painter reads: move {panel, key, to, lane?, before?} on a board, move {panel, key,
 * parent, before?} on a tree, reorder {panel, key, before?}, drop {panel (the target), type, key, at?}, move-to {panel, key}. An empty
 * optional field is left out.
 * @param {string} name one of DRAG_EVENTS
 * @param {Object} g the gesture's fields
 * @returns {Object}
 */
export function eventDetail(name, g) {
  const out = { panel: text(g.panel), key: text(g.key) };
  const opt = (k) => { if (g[k] !== undefined && g[k] !== null && text(g[k]) !== '') { out[k] = text(g[k]); } };
  if (name === 'move') {
    if (g.to !== undefined) { out.to = text(g.to); opt('lane'); } else { out.parent = text(g.parent); }
    opt('before');
  } else if (name === 'reorder') { opt('before'); }
  else if (name === 'drop') { out.type = text(g.type); opt('at'); }
  return out;
}

/**
 * Whether a key opens "Move to…" on an item: M, Shift+F10 or the menu key (with no other modifier).
 * @param {{key: string, shiftKey?: boolean, ctrlKey?: boolean, altKey?: boolean, metaKey?: boolean}} e
 * @returns {boolean}
 */
export function opensMenu(e) {
  if (!e || e.ctrlKey || e.altKey || e.metaKey) { return false; }
  return ((e.key === 'm' || e.key === 'M') && !e.shiftKey) || (e.key === 'F10' && !!e.shiftKey) || e.key === 'ContextMenu';
}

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
/* drishti-grid-groups: sticky group rows. A grouped grid scrolled into the middle of a group shows that group's heading rows (one per level, outermost
   first) under the column headings, so a reader always knows which group the rows in view belong to. The rows shown are the grid's own group rows,
   drawn from their own cells: no figure is computed here, whether the figures came from held rows or from the server. */

/** The most rows looked back over for one chain: a grid scrolled far into one huge group shows the chain found so far (and none when none is found). */
export const LOOK_BACK = 20000;

/**
 * The group rows above a row that it sits in, outermost first.
 * @param {{rowAt: function(number): ?Object}} model a row model (or the grid model): rowAt(i) gives {kind, depth}
 * @param {number} first the display index of the row at the top of the body
 * @param {number} [limit] how far to look back (LOOK_BACK)
 * @returns {number[]} display indexes of the group rows, outermost first, every one before first; [] for a row at the top level or outside groups
 */
export function stickyChain(model, first, limit) {
  const x = first >= 0 ? model.rowAt(first) : null;
  if (!x || typeof x.depth !== 'number' || x.depth <= 0 || x.kind === 'loading') { return []; }
  const out = [];
  let want = x.depth - 1;
  const stop = Math.max(0, first - (limit || LOOK_BACK));
  for (let i = first - 1; i >= stop && want >= 0; i--) {
    const y = model.rowAt(i);
    if (y && y.kind === 'group' && y.depth === want) { out.push(i); want--; }
  }
  return out.reverse();
}

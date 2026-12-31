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
/* drishti-grid-chrome, size to fit: the widths that make the columns fill the room, in proportion to what each has, within its least and most. Pure
   (no page): the side panel's button asks it, and a host may too. */
import { flexWidths } from '../../drishti-grid-model/src/drishti_index.js';

/**
 * The widths of columns that fill `available` px, each in proportion to its own width within its minWidth and maxWidth (a column that hits a limit
 * gives its surplus or shortfall to the others).
 * @param {Array<{id: string, width: number, minWidth: ?number, maxWidth: ?number}>} cols
 * @param {number} available px
 * @returns {Object<string, number>} the new width by column id (the same ids; nothing when there is no room to share)
 */
export function fitWidths(cols, available) {
  const out = {};
  if (!cols.length || !(available > 0)) { return out; }
  const list = cols.map((c) => ({ col: { flex: Math.max(1, c.width), minWidth: c.minWidth || 40, maxWidth: c.maxWidth || 0 }, width: c.width }));
  const w = flexWidths(list, available);
  cols.forEach((c, i) => { out[c.id] = w[i]; });
  return out;
}

/**
 * Sizes the shown columns to fill the grid's width (the columns that are not data, as the row numbers, keep theirs).
 * @param {Object} view the Grid
 * @returns {{count: number, width: number}} how many columns were set and the room they share
 */
export function sizeToFit(view) {
  const m = view.model, sc = view.body.scroller;
  const shown = m.shownColumns().filter((c) => !c.rowHeader);
  const fixed = shown.filter((c) => c.rowNumber || c.system), cols = shown.filter((c) => !c.rowNumber && !c.system);
  const room = sc.clientWidth - fixed.reduce((a, c) => a + c.width, 0) - (view.checkboxes() ? 44 : 0);
  const w = fitWidths(cols, room);
  if (m.pivotMode) { return { count: 0, width: room }; }
  cols.forEach((c) => { if (w[c.id]) { m.columns.setWidth(c.id, w[c.id]); } });
  view.say('Columns sized to fit');
  return { count: cols.length, width: room };
}

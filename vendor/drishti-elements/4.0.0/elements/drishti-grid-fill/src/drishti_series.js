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
/* The fill handle's series (tested in Node, no DOM): the values a line of cells continues with. Numbers continue by their step (1, 2 gives 3,
   4, 5; one number is copied), ISO dates by their step in days (one date steps by a day), anything else repeats the cells in turn. */

import { isMasked } from '../../drishti-values/src/drishti_index.js';

const DAY = 86400000;
const ISO = /^\d{4}-\d\d-\d\d$/;

/** @private whether a value is a masked one (the server's mask: never copied) */
const masked = isMasked;

/** @private an ISO date as days since 1970, or NaN */
function days(s) { const t = Date.UTC(+s.slice(0, 4), +s.slice(5, 7) - 1, +s.slice(8, 10)); return Math.round(t / DAY); }

/** @private days since 1970 as an ISO date */
function isoOf(d) { return new Date(d * DAY).toISOString().slice(0, 10); }

/**
 * The values that continue a line of cells.
 * @param {Array<*>} values the cells filled from, in the direction of the fill (the last one is nearest the new cells)
 * @param {number} count how many cells to make
 * @returns {{kind: ('number'|'date'|'copy'), values: Array<*>}} a masked source cell gives null (that target is left alone)
 */
export function series(values, count) {
  const n = values.length, out = [];
  if (!n || count <= 0) { return { kind: 'copy', values: out }; }
  if (!values.some(masked) && n >= 2 && values.every((v) => typeof v === 'number' && isFinite(v))) {
    const step = (values[n - 1] - values[0]) / (n - 1);
    for (let k = 1; k <= count; k++) { out.push(Math.round((values[n - 1] + step * k) * 1e9) / 1e9); }
    return { kind: 'number', values: out };
  }
  if (!values.some(masked) && values.every((v) => typeof v === 'string' && ISO.test(v) && !isNaN(days(v)))) {
    const d = values.map(days), step = n >= 2 ? (d[n - 1] - d[0]) / (n - 1) : 1;
    for (let k = 1; k <= count; k++) { out.push(isoOf(Math.round(d[n - 1] + step * k))); }
    return { kind: 'date', values: out };
  }
  for (let k = 0; k < count; k++) { const v = values[k % n]; out.push(masked(v) ? null : v); }
  return { kind: 'copy', values: out };
}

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
/* Interval marks on a series: a stem from each point to a bound the data gives (a low, a high, or both) and a cap at the bound. The bounds
   are the row's own: where more than one row was folded into a point no bound is drawn (a bound is never summed), and a bound given on
   one side only is drawn on that side only (no symmetric guess). The marks are a helper series of the engine (a custom series, out of the
   legend and silent); the words stay in the tooltip, the labels and the data table, so a bound is never only a drawing. */
import { num } from './drishti_chart-data.js';

/** The cap's length in pixels. */
export const INTERVAL_CAP = 8;

/**
 * A series' interval: the fields holding its bounds.
 * @typedef {Object} ChartInterval
 * @property {string} [low] the field of the lower bound
 * @property {string} [high] the field of the upper bound
 * @property {string} [label] words for the bounds in the tooltip ("95%"): shown inside the brackets before the bound
 */

/**
 * The bounds of one point, from its one row (none when the point folded several rows).
 * @param {Object[]} rows
 * @param {?{r: number[]}} e the point's entry
 * @param {ChartInterval} iv
 * @returns {{low: ?number, high: ?number}}
 */
export function boundsOf(rows, e, iv) {
  if (!e || e.r.length !== 1) { return { low: null, high: null }; }
  const r = rows[e.r[0]], low = iv.low ? num(r[iv.low]) : null, high = iv.high ? num(r[iv.high]) : null;
  return { low: low === undefined ? null : low, high: high === undefined ? null : high };
}

/**
 * A point's value in words with its bounds: "0.8% (≤ 2.1%)", "(≥ 0.1%)" or "(0.1% to 2.1%)", the label first inside the brackets.
 * @param {string} value the value, formatted
 * @param {{low: ?number, high: ?number}} b
 * @param {function(*): string} fmt
 * @param {string} [label]
 * @returns {string}
 */
export function boundsText(value, b, fmt, label) {
  const hasLow = typeof b.low === 'number', hasHigh = typeof b.high === 'number';
  if (!hasLow && !hasHigh) { return value; }
  const words = hasLow && hasHigh ? fmt(b.low) + ' to ' + fmt(b.high) : hasHigh ? '≤ ' + fmt(b.high) : '≥ ' + fmt(b.low);
  return value + ' (' + (label ? label + ' ' : '') + words + ')';
}

/**
 * The helper series that draws a series' bounds, over its points.
 * @param {{name: string, colour: string, horizontal: boolean, xs: Array<*>, bounds: Array<{low: ?number, high: ?number}>, values: Array<?number>, given: string[]}} p
 *   xs: each point's place on the category or time axis (an index for categories), values: its value, given: which bounds the data has ('low', 'high')
 * @returns {Object} an ECharts custom series
 */
export function intervalSeries(p) {
  const given = p.given, horizontal = p.horizontal;
  const data = p.xs.map((x, i) => ({ value: [x, p.values[i]].concat(given.map((g) => (p.bounds[i][g] === undefined ? null : p.bounds[i][g]))) }));
  return { type: 'custom', name: '__bounds ' + p.name, helper: true, silent: true, z: 4, tooltip: { show: false }, data, bounds: given.slice(), legendHoverLink: false,
    renderItem: (params, api) => {
      const x = api.value(0), v = api.value(1), at = (val) => api.coord(horizontal ? [val, x] : [x, val]), kids = [], style = { stroke: p.colour, lineWidth: 1.5, fill: 'none' };
      const line = (a, b) => ({ type: 'line', shape: { x1: a[0], y1: a[1], x2: b[0], y2: b[1] }, style, silent: true });
      const half = INTERVAL_CAP / 2;
      if (!isFinite(v)) { return { type: 'group', children: [] }; }
      const from = at(v);
      given.forEach((g, k) => {
        const val = api.value(2 + k);
        if (!isFinite(val)) { return; }
        const to = at(val);
        kids.push(line(from, to), horizontal ? line([to[0], to[1] - half], [to[0], to[1] + half]) : line([to[0] - half, to[1]], [to[0] + half, to[1]]));
      });
      return { type: 'group', children: kids };
    } };
}

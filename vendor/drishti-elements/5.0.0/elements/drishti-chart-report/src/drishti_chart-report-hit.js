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
/* A thin bar's click target: a bar thinner than a pixel is missed by the engine's own hit test. The click lands on empty space; this finds the bar of
   a category chart within `slop` pixels of it. What is drawn is not changed (no minimum width): only where a click counts. */

/**
 * The index of the bar (the category) within `slop` pixels of a point, or -1.
 * @param {{convertFromPixel: function(Object, *): *, convertToPixel: function(Object, *): *}} engine
 * @param {Object} option the drawn option (bar series on a category axis)
 * @param {number} x
 * @param {number} y
 * @param {number} [slop] pixels each side of the bar
 * @returns {number}
 */
export function nearBar(engine, option, x, y, slop) {
  const bars = ((option && option.series) || []).filter((s) => s && s.type === 'bar');
  if (!bars.length) { return -1; }
  const pad = slop === undefined ? 5 : slop;
  const horizontal = !Array.isArray(option.xAxis) && option.yAxis && !Array.isArray(option.yAxis) && option.yAxis.type === 'category';
  const cat = horizontal ? 'yAxisIndex' : 'xAxisIndex', val = horizontal ? 'xAxisIndex' : 'yAxisIndex', at = horizontal ? y : x, along = horizontal ? x : y;
  const one = (r) => (Array.isArray(r) ? r[0] : r);
  const i = Math.round(one(engine.convertFromPixel({ [cat]: 0 }, at)));
  const n = Math.max.apply(null, bars.map((s) => (s.data || []).length));
  if (!(i >= 0 && i < n)) { return -1; }
  if (Math.abs(one(engine.convertToPixel({ [cat]: 0 }, i)) - at) > pad) { return -1; }
  // the bar's extent in data units (stacks add up)
  let lo = 0, hi = 0;
  const stacked = {};
  bars.forEach((s) => {
    const d = s.data[i], v = Number(d && typeof d === 'object' && 'value' in d ? d.value : d);
    if (!Number.isFinite(v)) { return; }
    const k = s.stack || ('#' + Math.random());
    stacked[k] = (stacked[k] || 0) + v;
    lo = Math.min(lo, stacked[k], v); hi = Math.max(hi, stacked[k], v);
  });
  if (lo === 0 && hi === 0) { return -1; }
  const p = (v) => one(engine.convertToPixel({ [val]: 0 }, v));
  const a = p(lo), b = p(hi);
  return along >= Math.min(a, b) - pad && along <= Math.max(a, b) + pad ? i : -1;
}

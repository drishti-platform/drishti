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
/* The grid's small drawings in a cell: a sparkline (a row's series over time), a bar (a figure against the largest) and a bullet (a figure
   against its limit and bands). Each is a cellRenderer maker: columns: [{field: 'var', cellRenderer: bulletCell({limit: 'limit'})}]. The
   sparkline is drishti-core's; the bar and the bullet are drishti-chart's bullet (one drawing in the library). A cell's text stays the
   formatted figure (the copy, the export, the sort and the table of a screen reader's alternative); the drawing carries its words as
   its label. Colours: drishti_grid.css and drishti_chart.css, tokens only. */
import { sparkline } from '../../drishti-visual/src/drishti_index.js';
import { h, tg } from '../../drishti-kernel/src/drishti_index.js';
import { bullet } from '../../drishti-visual/src/drishti_index.js';
import { SVG_NS } from '../../drishti-kernel/src/drishti_index.js';

const pick = (spec, row, fallback) => (typeof spec === 'function' ? spec(row) : (typeof spec === 'string' ? (row ? row[spec] : undefined) : (spec === undefined ? fallback : spec)));
const wrap = (doc, drawn, text, show) => h(doc, 'span', { cls: 'dg-cell-draw' }, [drawn, show ? h(doc, 'span', { cls: 'dg-cell-fig', text: text }) : null]);

/**
 * @typedef {Object} CellDrawOptions
 * @property {boolean} [showValue=false] the formatted figure beside the drawing
 */

const KINDS = ['line', 'area', 'column', 'winloss'];
const svgEl = (doc, name, attrs, title) => {
  const e = doc.createElementNS(SVG_NS, name);
  Object.keys(attrs).forEach((k) => e.setAttribute(k, String(attrs[k])));
  if (title) { const t = doc.createElementNS(SVG_NS, 'title'); t.textContent = title; e.appendChild(t); }
  return e;
};

/**
 * @private the drawing of a sparkline of a kind other than the plain line, or with markers or point tooltips: a line, an area under the line,
 * columns (negative ones below the zero line) or win/loss squares (up for a gain, down for a loss, a gap for zero), with markers on the last
 * point, the extremes or every point. Every drawn point carries its figure as a tooltip (an SVG title); the whole carries the series as its label.
 */
function drawSpark(doc, nums, o, lim, fmt) {
  const w = 280, ht = 90, pad = 8, n = nums.length, kind = o.kind || 'line';
  const svg = svgEl(doc, 'svg', { viewBox: '0 0 ' + w + ' ' + ht, class: 'dg-cell-spark dg-cell-spark-' + kind, role: 'img', 'aria-label': tg('trend of {n} points, last {last}', { n, last: fmt(nums[n - 1]) }) });
  const lo0 = Math.min.apply(null, nums), hi0 = Math.max.apply(null, nums);
  const zeroBased = kind === 'column' || kind === 'winloss' || kind === 'area';
  const all = nums.concat(typeof lim === 'number' ? [lim] : [], zeroBased ? [0] : []);
  const lo = Math.min.apply(null, all), hi = Math.max.apply(null, all), span = hi - lo || 1;
  const y = (v) => ht - pad - (ht - 2 * pad) * (v - lo) / span;
  const slot = (w - 4) / n;
  const x = (i) => (n > 1 ? i * (w - 4) / (n - 1) + 2 : w / 2);
  if (kind === 'column' || kind === 'winloss') {
    const bw = Math.max(1, slot * 0.7), zero = y(0);
    nums.forEach((v, i) => {
      if (kind === 'winloss' && v === 0) { return; }
      const cx = 2 + slot * i + (slot - bw) / 2;
      const top = kind === 'winloss' ? (v > 0 ? zero - (ht / 2 - pad) * 0.8 : zero) : Math.min(y(v), zero);
      const hh = kind === 'winloss' ? (ht / 2 - pad) * 0.8 : Math.max(1, Math.abs(y(v) - zero));
      svg.appendChild(svgEl(doc, 'rect', { x: cx.toFixed(1), y: top.toFixed(1), width: bw.toFixed(1), height: hh.toFixed(1), class: 'dg-cell-spark-col ' + (v < 0 ? 'dg-cell-spark-neg' : 'dg-cell-spark-pos') }, fmt(v)));
    });
    svg.appendChild(svgEl(doc, 'line', { x1: 0, x2: w, y1: zero.toFixed(1), y2: zero.toFixed(1), class: 'dg-cell-spark-zero' }));
  } else {
    const pts = nums.map((v, i) => x(i).toFixed(1) + ',' + y(v).toFixed(1));
    if (kind === 'area') {
      svg.appendChild(svgEl(doc, 'polygon', { points: x(0).toFixed(1) + ',' + y(0).toFixed(1) + ' ' + pts.join(' ') + ' ' + x(n - 1).toFixed(1) + ',' + y(0).toFixed(1), class: 'dg-cell-spark-area' }));
    }
    svg.appendChild(svgEl(doc, 'polyline', { points: pts.join(' '), class: 'dg-cell-spark-line' }));
  }
  if (typeof lim === 'number') { svg.appendChild(svgEl(doc, 'line', { x1: 0, x2: w, y1: y(lim).toFixed(1), y2: y(lim).toFixed(1), class: 'dg-cell-spark-limit' })); }
  const m = o.markers;
  if (m && kind !== 'column' && kind !== 'winloss') {
    const marked = m === 'all' ? nums.map((_, i) => i) : (m === 'extremes' ? [nums.indexOf(lo0), nums.indexOf(hi0), n - 1] : [n - 1]);
    marked.filter((i, k) => marked.indexOf(i) === k).forEach((i) => svg.appendChild(svgEl(doc, 'circle', { cx: x(i).toFixed(1), cy: y(nums[i]).toFixed(1), r: 3,
      class: 'dg-cell-spark-mark' + (i === n - 1 ? ' dg-cell-spark-last' : (nums[i] === hi0 ? ' dg-cell-spark-high' : ' dg-cell-spark-low')) }, fmt(nums[i]))));
  }
  const tip = doc.createElementNS(SVG_NS, 'title');
  tip.textContent = n + ' points: low ' + fmt(lo0) + ', high ' + fmt(hi0) + ', last ' + fmt(nums[n - 1]);
  svg.insertBefore(tip, svg.firstChild);
  return svg;
}

/**
 * A cell renderer drawing the cell's series (an array of numbers: the value, or the row's field) as a sparkline.
 * `kind` picks the line (the default), an area, columns or win/loss squares; `markers` marks the last point, the extremes or every point; the figures are tooltips.
 * @param {CellDrawOptions & {values: (string|function(Object): number[]), limit: (number|string|function(Object): number), kind: string, markers: (string|boolean), format: function(number): string}} [o] kind: 'line' | 'area' | 'column' | 'winloss'; markers: 'last' | 'extremes' | 'all'; format: how a figure reads in a tooltip (default: the number)
 * @returns {function({value: *, text: string, row: Object, doc: Document}): ?Node}
 */
export function sparklineCell(o) {
  o = o || {};
  if (o.kind !== undefined && KINDS.indexOf(o.kind) < 0) { throw new Error("sparklineCell: kind is one of " + KINDS.join(', ')); }
  const plain = (!o.kind || o.kind === 'line') && !o.markers && !o.format;
  return (p) => {
    const series = o.values === undefined ? p.value : pick(o.values, p.row);
    if (!Array.isArray(series) || !series.length) { return null; }
    const nums = series.map(Number).filter(Number.isFinite);
    if (!nums.length) { return null; }
    const lim = pick(o.limit, p.row);
    const svg = plain ? sparkline(p.doc, nums, typeof lim === 'number' ? lim : undefined, 'dg-cell') : drawSpark(p.doc, nums, o, typeof lim === 'number' ? lim : undefined, o.format || String);
    return wrap(p.doc, svg, p.text, o.showValue);
  };
}

/**
 * A cell renderer drawing the cell's figure as a bullet against a limit and bands (drishti-chart's bullet).
 * @param {CellDrawOptions & {limit: (number|string|function(Object): number), bands: Array<{to: number, tone: string}>, min: number, max: number, orientation: string}} [o] limit: a number, the row's field or a function
 * @returns {function({value: *, text: string, row: Object, doc: Document}): ?Node}
 */
export function bulletCell(o) {
  o = o || {};
  return (p) => {
    const v = Number(p.value);
    if (!Number.isFinite(v)) { return null; }
    const lim = pick(o.limit, p.row);
    const svg = bullet(p.doc, { value: v, limit: typeof lim === 'number' ? lim : undefined, bands: o.bands, min: o.min, max: o.max, orientation: o.orientation,
      format: () => p.text, prefix: 'dc-bullet' });
    return wrap(p.doc, svg, p.text, o.showValue !== false);
  };
}

/**
 * A cell renderer drawing the cell's figure as a bar from the scale's start to its end (the bullet without a limit).
 * @param {CellDrawOptions & {min: number, max: (number|string|function(Object): number)}} [o] max: a number, the row's field or a function (default: the figure's own scale)
 * @returns {function({value: *, text: string, row: Object, doc: Document}): ?Node}
 */
export function barCell(o) {
  o = o || {};
  return (p) => {
    const v = Number(p.value);
    if (!Number.isFinite(v)) { return null; }
    const mx = pick(o.max, p.row);
    const svg = bullet(p.doc, { value: v, min: o.min, max: typeof mx === 'number' ? mx : undefined, format: () => p.text, prefix: 'dc-bullet' });
    return wrap(p.doc, svg, p.text, o.showValue !== false);
  };
}

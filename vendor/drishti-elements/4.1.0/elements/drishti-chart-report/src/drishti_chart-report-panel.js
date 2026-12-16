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
/* The ONE option builder of a ViewModel chart panel (contract 1.7, Rachana SPEC 2.15.8; a box's count and outliers, contract 1.8, SPEC 2.16.3; the looks, contract 1.8, SPEC 2.16.7): a DataChart's type, fields and keys, read with the rows of its
   dataset, become the visual and the answer the report part's reportOption draws. DataChart (drishti-views) and a report visual are therefore drawn by the
   same code: the same stacks, second axis, small multiples, highlight over the faded whole, colours by the server's tone and fade of what is not selected.
   Every figure, tone word and flag is a field of the rows (the server wrote it); this module only arranges them (a column per field, a row per row) and
   adds nothing up.

     const v = panelVisual(data, rows, { id, title });   // {spec, res, selected}: what reportOption reads
     const built = panelOption(data, rows, env, { id });         // reportOption(spec, res, env with env.selected)
     const handle = drawPanel(host, data, rows, env, { id });    // the same mount a report visual has  */
import { isMasked } from '../../drishti-values/src/drishti_index.js';
import { reportOption } from './drishti_chart-report-kinds.js';
import { drawBuilt } from './drishti_chart-report.js';

/** The DataChart types the report part draws: every one of the schema's (the one option builder). */
export const PANEL_REPORT_TYPES = Object.freeze(['bar', 'line', 'area', 'pie', 'donut', 'heatmap', 'combo', 'funnel', 'box', 'calendar', 'histogram', 'scatter']);

const LOOKS = ['labelDensity', 'labelPosition', 'labelStyle', 'valueAxis', 'categoryAxis', 'legend', 'tones', 'multiples'];
const list = (v) => (Array.isArray(v) ? v : v === undefined || v === null ? [] : [v]);
const field = (m) => (m && typeof m === 'object' ? m.field : m);

/**
 * The bins of a histogram: equal widths from the smallest value to the largest (the 1.1 arrangement; `bins` default 20), as the columns the report histogram reads
 * (bin, count, from, to). Rows that already carry `bin` and `count` are the server's bins and are drawn as they are.
 * @param {Object[]} rows
 * @param {string} field the figure
 * @param {number} [n] number of bins
 * @returns {Object[]}
 */
export function histogramRows(rows, field, n) {
  if (rows.length && rows[0] && 'bin' in rows[0] && 'count' in rows[0]) { return rows; }
  const xs = rows.map((r) => r[field]).filter((v) => typeof v === 'number' && isFinite(v));
  if (!xs.length) { return []; }
  let lo = Math.min.apply(null, xs), hi = Math.max.apply(null, xs);
  if (hi === lo) { lo -= 0.5; hi += 0.5; }
  const k = n > 0 ? Math.round(n) : 20, w = (hi - lo) / k, out = [];
  for (let i = 0; i < k; i++) { const a = lo + i * w, b = i === k - 1 ? hi : lo + (i + 1) * w; out.push({ bin: a + ' to ' + b, from: a, to: b, count: 0 }); }
  xs.forEach((v) => { out[Math.min(k - 1, Math.floor((v - lo) / w))].count++; });
  return out;
}

/**
 * Whether the report part draws a chart panel (its type, and its figure).
 * @param {Object} d the panel's data (DataChart)
 * @returns {boolean}
 */
export function viaReport(d) {
  const t = d.type || 'bar';
  return PANEL_REPORT_TYPES.indexOf(t) >= 0 && list(d.y).length > 0;
}

/** The report type a panel draws as: bars lying down are `bar`, standing up `column`. */
function reportType(d) {
  const t = d.type || 'bar';
  return t === 'bar' && d.horizontal !== true ? 'column' : t;
}

/**
 * The visual and the answer of a chart panel.
 * @param {Object} d the panel's data (DataChart: type, x, y, by, stack, horizontal, xLabel, yLabel, secondary, split, highlight, toneBy, selected, count, outliers; labelDensity, labelPosition, labelStyle, valueAxis, categoryAxis, legend, tones, multiples)
 * @param {Object[]} rows the rows to draw (already combined per x, by and split when the panel says agg)
 * @param {{id: string, title: string}} [o]
 * @returns {{spec: Object, res: Object, selected: ?{visual: string, values: string[]}}}
 */
export function panelVisual(d, rows, o) {
  o = o || {};
  const type = d.type || 'bar', y = list(d.y).map(field).filter(Boolean), second = list(d.secondary).map(field).filter(Boolean);
  const values = type === 'box' ? [y[2] || y[0]] : type === 'funnel' || type === 'calendar' ? y.slice(0, 1) : y;
  const wells = { axis: d.x ? [d.x] : [], legend: d.by && type !== 'funnel' ? [d.by] : [], values, split: d.split ? [d.split] : [], secondary: type === 'combo' ? second : [] };
  if (type === 'box') { Object.assign(wells, d.count ? { count: [d.count] } : {}, d.outliers ? { outliers: [d.outliers] } : {}); }
  if (type === 'scatter') { Object.assign(wells, { x: d.x ? [d.x] : [], y: y.slice(0, 1), details: [], size: y[1] ? [y[1]] : [] }); }
  const held = [];                                                    // a histogram's figure the viewer may not see: the note says so (the rows hold no number)
  if (type === 'histogram') { if (rows.length && rows.every((r) => isMasked(r[y[0]]))) { held.push(rows[0][y[0]]); } rows = histogramRows(rows, y[0], d.bins); }
  const names = [];
  const add = (n) => { if (n && names.indexOf(n) < 0) { names.push(n); } };
  [d.x, d.by, d.split].forEach(add);
  (type === 'box' ? y.slice(0, 5) : type === 'histogram' ? ['bin', 'count', 'from', 'to'].concat(values) : values.concat(wells.secondary)).forEach(add);
  if (type === 'scatter') { wells.size.forEach(add); }
  if (type === 'box') { [d.count, d.outliers].forEach(add); }          // Rachana 1.8 (SPEC 2.16.3): the server's count and list of outliers, by field
  [d.highlight, d.toneBy, d.selected].forEach(add);
  const at = (n) => names.indexOf(n);
  const masked = new Set(), reasons = {};
  const table = rows.map((r) => names.map((n) => {
    const v = r[n];
    if (isMasked(v)) { masked.add(n); if (v.reason) { reasons[n] = v.reason; } return null; }
    return v === undefined ? null : v;
  }));
  if (held.length) { masked.add(y[0]); if (held[0].reason) { reasons[y[0]] = held[0].reason; } }
  const meta = masked.size ? { masked: Array.from(masked), maskReasons: reasons } : {};
  const res = { columns: names.map((n) => ({ name: n })), rows: table, meta };
  if (d.highlight && at(d.highlight) >= 0 && values.length) {              // the part of the first figure that belongs to the linked selection, over the faded whole
    const hi = at(d.highlight), mi = at(values[0]);
    res.highlight = { columns: res.columns, rows: table.map((r) => names.map((n, i) => (i === mi ? r[hi] : wells.secondary.indexOf(n) >= 0 || values.indexOf(n) >= 0 ? null : r[i]))), meta };
  }
  const format = { stacked: d.stack === 'sum', percent: d.stack === 'percent', axisTitles: { x: d.xLabel || '', y: d.yLabel || '' }, sort: type === 'funnel' ? 'none' : undefined, labels: type === 'funnel' || d.labels === true ? true : undefined, smooth: d.smooth === true ? true : undefined };
  LOOKS.forEach((k) => { if (d[k] !== undefined && d[k] !== null) { format[k] = d[k]; } });         // Rachana 1.8 (SPEC 2.16.7): the looks, named as the format names them
  const spec = { id: o.id || 'chart', type: reportType(d), title: o.title || '', wells, format, tone: d.toneBy || undefined };
  let selected = null;
  if (d.selected && at(d.selected) >= 0 && d.x && at(d.x) >= 0) {
    const si = at(d.selected), xi = at(d.x);
    const keys = table.filter((r) => r[si] === true || r[si] === 'true' || r[si] === 1).map((r) => String(r[xi]));
    if (keys.length) { selected = { visual: spec.id, values: keys }; }
  }
  return { spec, res, selected };
}

/**
 * What the report part draws for a chart panel: reportOption of its visual and answer, with the selection the rows carry.
 * @param {Object} d the panel's data
 * @param {Object[]} rows
 * @param {Object} env the report part's adapter (ReportEnv)
 * @param {{id: string, title: string}} [o]
 * @returns {{option: Object, marks: Object, alt: string}|{empty: string}|null}
 */
export function panelOption(d, rows, env, o) {
  const v = panelVisual(d, rows, o);
  return reportOption(v.spec, v.res, v.selected ? Object.assign({}, env, { selected: v.selected }) : env);
}

/**
 * Draws a chart panel in the host (the chart, or its note): the same mount a report visual has (click, hover, the keyboard, a redraw in place).
 * @param {HTMLElement} host
 * @param {Object} d the panel's data
 * @param {Object[]} rows
 * @param {Object} env
 * @param {{id: string, title: string}} [o]
 * @returns {{dispose: function(): void, resize: function(): void}|null}
 */
export function drawPanel(host, d, rows, env, o) {
  const v = panelVisual(d, rows, o), e = v.selected ? Object.assign({}, env, { selected: v.selected }) : env;
  const built = reportOption(v.spec, v.res, e);
  return built ? drawBuilt(host, v.spec, built, e) : null;
}

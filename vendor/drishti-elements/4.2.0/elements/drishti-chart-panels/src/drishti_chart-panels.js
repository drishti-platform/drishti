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
/* The ViewModel's panel charts, moved here from the client renderer (1.2.0's m/charts.js): the
   options of the console's drishti_view.js (line, area) and drishti_charts.js (candlestick, graph,
   the surface as a heatmap or in 3D; the kinds drishti_chart-panels-visual.js hands to the report part have no builder here), built from a panel's data and the console's colour tokens (--d-*). The series are the
   console's, point for point, so the renderer and the console's pages draw the same chart (the parity suite compares them); axis
   ticks are drishti-core's formatCompact. Tooltips are markup written by the engine: every formatter escapes what it prints. The
   drawing (the engine, sizes, clicks, the map) is drishti_chart-panel-draw.js. */
import { formatCompact } from '../../drishti-values/src/drishti_index.js';
import { escapeHtml, isFiniteNumber as num, trustedHtml } from '../../drishti-kernel/src/drishti_index.js';

/** The panel kinds drawn with the engine. */
export const PANEL_KINDS = Object.freeze(['line', 'area', 'waterfall', 'histogram', 'scatter', 'candlestick', 'graph', 'donut', 'surface', 'map', 'treemap']);

/**
 * Text made safe for a tooltip (the engine writes tooltips as markup).
 * @param {*} s
 * @returns {string}
 */
export function escapeTip(s) { return escapeHtml(s); }
const esc = escapeTip;

const UNITS = [['bn', 1e9], ['m', 1e6], ['k', 1e3, 1e4]];
/**
 * An axis tick as the console's charts write it: 1.75m, 250k, −1.2bn (at most two decimals for bn, none past 100m, one for k, two
 * below 10,000; never grouped, as the console never groups a tick; trailing zeros dropped).
 * @param {number} v
 * @returns {string}
 */
export function panelCompact(v) {
  if (!num(v)) { return ''; }
  return formatCompact(v, { units: UNITS, trim: true, smallDecimals: 2, smallGrouping: false, empty: '',
    decimals: (a, unit) => (unit === 'bn' ? 2 : unit === 'm' ? (a >= 1e8 ? 0 : 2) : unit === 'k' ? 1 : 2) }).replace(/,/g, '');
}

/**
 * The line and area charts' own ticks (the console's view.js): fixed decimals (2.0bn, 1.5m, 250k, 12.5k), a plain minus, and at most
 * two decimals below 10,000.
 * @param {number} v
 * @returns {string}
 */
export function panelLineCompact(v) {
  if (!num(v)) { return ''; }
  return formatCompact(v, { units: UNITS, trim: 'small', smallDecimals: 2, smallGrouping: false, minus: '-', empty: '',
    decimals: (a, unit) => (unit === 'bn' ? 1 : unit === 'm' ? (a >= 1e7 ? 0 : 1) : unit === 'k' ? (a >= 1e5 ? 0 : 1) : 2) }).replace(/,/g, '');
}

const TOKEN_NAMES = ['ink', 'muted', 'faint', 'border', 'link', 'accent', 'neg', 'pos', 'ok', 'warn', 'bad', 'surface', 'bg-2'];
/**
 * The theme's colours as the console names them (--d-ink, --d-link, ...) and its mono font, read from an element of the view.
 * @param {Element} el
 * @returns {Object<string, string>} ink, muted, faint, border, link, accent, neg, pos, ok, warn, bad, surface, bg-2, mono
 */
export function panelTokens(el) {
  const s = el.ownerDocument.defaultView.getComputedStyle(el), t = {};
  TOKEN_NAMES.forEach((k) => { t[k] = s.getPropertyValue('--d-' + k).trim(); });
  t.mono = s.getPropertyValue('--d-font-mono').trim();
  return t;
}
const tone = (t, n) => t[n] || t.link;
const palette = (t) => [t.link, t.accent, t.ok, t.neg, t.warn, t.bad, t.muted, t.ink];
function axis(t) {
  return { axisLine: { lineStyle: { color: t.border } }, axisLabel: { color: t.muted, fontFamily: t.mono, fontSize: 10 },
    splitLine: { lineStyle: { color: t.border, opacity: 0.5 } }, nameTextStyle: { color: t.muted, fontSize: 10 } };
}
const tip = (t, extra) => Object.assign({ backgroundColor: t.surface, borderColor: t.border, textStyle: { color: t.ink, fontFamily: t.mono, fontSize: 11 } }, extra || {});

function candlestick(d, t) {
  const cs = d.candles || [], A = axis(t), vol = !!d.volume, x = cs.map((c) => c.x);
  const grids = vol ? [{ left: 56, right: 14, top: 12, height: '62%' }, { left: 56, right: 14, top: '80%', bottom: 22 }] : [{ left: 56, right: 14, top: 12, bottom: 26 }];
  const xAxes = [Object.assign({ type: 'category', data: x, gridIndex: 0, boundaryGap: true }, A, { splitLine: { show: false }, axisLabel: Object.assign({}, A.axisLabel, { show: !vol }) })];
  const yAxes = [Object.assign({ type: 'value', scale: true, gridIndex: 0, name: d.unit || '' }, A)];
  const series = [{ type: 'candlestick', name: 'Price', xAxisIndex: 0, yAxisIndex: 0, data: cs.map((c) => [c.open, c.close, c.low, c.high]),
    itemStyle: { color: t.pos, color0: t.neg, borderColor: t.pos, borderColor0: t.neg } }];
  if (vol) {
    xAxes.push(Object.assign({ type: 'category', data: x, gridIndex: 1, boundaryGap: true }, A, { splitLine: { show: false } }));
    yAxes.push(Object.assign({ type: 'value', gridIndex: 1, splitNumber: 2 }, A, { axisLabel: Object.assign({}, A.axisLabel, { formatter: panelCompact }) }));
    series.push({ type: 'bar', name: 'Volume', xAxisIndex: 1, yAxisIndex: 1, data: cs.map((c) => ({ value: c.volume, itemStyle: { color: c.close >= c.open ? t.pos : t.neg, opacity: 0.5 } })) });
  }
  return { animationDuration: 400, grid: grids, xAxis: xAxes, yAxis: yAxes, series, axisPointer: { link: [{ xAxisIndex: 'all' }] },
    dataZoom: cs.length > 60 ? [{ type: 'inside', xAxisIndex: vol ? [0, 1] : [0], start: 100 - Math.round(6000 / cs.length), end: 100 }] : [],
    tooltip: tip(t, { trigger: 'axis', axisPointer: { type: 'cross' }, formatter: (ps) => {
      const c = cs[ps[0].dataIndex];
      return c ? esc(c.x) + '<br>O ' + esc(c.open) + '  H ' + esc(c.high) + '<br>L ' + esc(c.low) + '  C <b>' + esc(c.close) + '</b>' + (num(c.volume) ? '<br>Vol ' + panelCompact(c.volume) : '') : '';
    } }) };
}

function surfaceOption(d, t, view) {
  const x = d.x || [], y = d.y || [], z = d.z || [], cells = [];
  z.forEach((row, j) => { (row || []).forEach((v, i) => { if (num(v)) { cells.push([i, j, v]); } }); });
  const lo = d.min != null ? d.min : 0, hi = d.max != null ? d.max : 1;
  const visual = { min: lo, max: hi, calculable: true, orient: 'horizontal', left: 'center', bottom: 0, itemHeight: 120, itemWidth: 10,
    textStyle: { color: t.muted, fontFamily: t.mono, fontSize: 10 }, inRange: { color: [t.link, t.surface, t.accent] } };
  if (view === '3d') {
    const axis3 = (name, labels) => ({ type: 'value', name, nameTextStyle: { color: t.muted }, min: 0, max: Math.max(labels.length - 1, 1), interval: 1,
      axisLabel: { color: t.muted, fontSize: 9, formatter: (v) => labels[Math.round(v)] || '' } });
    const pad = (hi - lo) * 0.15 || 1;
    return { visualMap: Object.assign(visual, { show: false }), xAxis3D: axis3('', x), yAxis3D: axis3('', y),
      zAxis3D: { type: 'value', name: d.unit || '', min: Math.floor((lo - pad) * 100) / 100, max: Math.ceil((hi + pad) * 100) / 100, nameTextStyle: { color: t.muted }, axisLabel: { color: t.muted, fontSize: 9 } },
      grid3D: { viewControl: { alpha: 28, beta: 38, distance: 190 }, axisLine: { lineStyle: { color: t.border } }, splitLine: { lineStyle: { color: t.border, opacity: 0.4 } } },
      series: [{ type: 'surface', wireframe: { show: true, lineStyle: { color: t.border, opacity: 0.6 } }, shading: 'color', data: cells }] };
  }
  return { tooltip: { formatter: (p) => esc(y[p.value[1]]) + ' · ' + esc(x[p.value[0]]) + ': ' + p.value[2] },
    grid: { left: 56, right: 12, top: 8, bottom: 70 },
    xAxis: { type: 'category', data: x, splitArea: { show: true }, axisLabel: { color: t.muted, fontFamily: t.mono, fontSize: 10 } },
    yAxis: { type: 'category', data: y, splitArea: { show: true }, axisLabel: { color: t.muted, fontFamily: t.mono, fontSize: 10 } },
    visualMap: visual,
    series: [{ type: 'heatmap', data: cells, label: { show: x.length * y.length <= 72, color: t.ink, fontFamily: t.mono, fontSize: 10, formatter: (p) => Math.round(p.value[2] * 100) / 100 } }] };
}

const BUILD = { candlestick,
  surface: (d, t, s, view) => surfaceOption(d, t, view || 'heatmap') };

/**
 * A panel's chart option: the console's, from the panel's data and the theme's tokens (panelTokens).
 * @param {string} kind one of PANEL_KINDS but map, graph and the kinds of VIA_REPORT (A9a: a donut, treemap, ... is drawn by drishti-chart-report's reportOption from panelVisualOf; here: line, area,
 *   candlestick, surface; a graph panel is drishti-graph's: PanelCharts hands it over)
 * @param {Object} data the panel's data
 * @param {Object<string, string>} tokens panelTokens of the view
 * @param {{width: number, height: number}} [size] the drawing's size (the waterfall's labels use it)
 * @param {('heatmap'|'3d')} [view] the surface's view (default heatmap)
 * @returns {Object} the engine's option
 */
export function panelOption(kind, data, tokens, size, view) {
  const b = BUILD[kind];
  if (!b) { throw new Error('no panel chart ' + kind + ' (' + Object.keys(BUILD).join(', ') + ')'); }
  return elementTooltips(b(data || {}, tokens, size || { width: 800, height: 360 }, view));
}

/**
 * Makes every tooltip of a chart option an element built with the DOM: the engine writes a markup string with style attributes, which a
 * strict content security policy (no 'unsafe-inline' for styles) blocks. A formatter's markup string is parsed inertly with its style
 * attributes dropped; with no formatter, a heading and one line per series with its swatch (set through the DOM's style object).
 * @param {Object} option the engine's option (changed and returned)
 * @returns {Object}
 */
export function elementTooltips(option) {
  const fix = (tip) => {
    if (!tip || typeof tip !== 'object' || tip.show === false) { return; }
    const doc = globalThis.document;
    if (!doc) { return; }
    const f = tip.formatter;
    tip.extraCssText = '';
    tip.formatter = (p, ...rest) => {
      const out = typeof f === 'function' ? f(p, ...rest) : null;
      if (out && typeof out === 'object') { return out; }
      const box = doc.createElement('div');
      if (typeof out === 'string') {
        const tpl = doc.createElement('template');
        tpl.innerHTML = trustedHtml(out, 'chart-tooltip');
        tpl.content.querySelectorAll('[style]').forEach((n) => n.removeAttribute('style'));
        box.appendChild(tpl.content);
        return box;
      }
      const list = Array.isArray(p) ? p : [p];
      const head = doc.createElement('div');
      head.textContent = String((list[0] && (list[0].axisValueLabel !== undefined ? list[0].axisValueLabel : list[0].name)) || '');
      box.appendChild(head);
      list.forEach((q) => {
        if (!q || (q.seriesName || '').startsWith('__')) { return; }
        const row = doc.createElement('div'), sw = doc.createElement('i'), b = doc.createElement('b');
        if (typeof q.color === 'string') { sw.style.setProperty('background', q.color); }
        sw.style.setProperty('display', 'inline-block'); sw.style.setProperty('width', '8px'); sw.style.setProperty('height', '8px'); sw.style.setProperty('margin-right', '6px');
        const v = Array.isArray(q.value) ? q.value[q.value.length - 1] : q.value;
        b.textContent = ' ' + (num(v) ? panelCompact(v) : String(v == null ? '' : v));
        row.appendChild(sw); row.appendChild(doc.createTextNode(q.seriesName || '')); row.appendChild(b);
        box.appendChild(row);
      });
      return box;
    };
  };
  if (option) { fix(option.tooltip); (Array.isArray(option.series) ? option.series : []).forEach((s) => fix(s && s.tooltip)); }
  return option;
}

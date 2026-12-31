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
/* The console's panel charts, handed to the ONE option builder (A9a): each panel kind in VIA_REPORT is turned into the visual and the answer drishti-chart's report part
   draws (spec, res), so a console panel and a report visual of the same figures are drawn by the same code. One adapter per kind: it reads the server's panel data
   (bars, cells, points, bins, steps, series) and writes the wells and rows of a visual; the server's own words (a figure's text, a total, a limit's label) go in the
   visual's format, and the ev and link of each mark stay beside it (`evs`: its name in the option, its place `at` in the panel's own list, its ev, set and link), so a click gives the host the same point as before. Nothing is added up here. */
import { isFiniteNumber as num } from '../../drishti-kernel/src/drishti_index.js';
import { panelCompact, panelLineCompact } from './drishti_chart-panels.js';

const table = (names, rows) => ({ columns: names.map((name) => ({ name })), rows, meta: {} });
const ev = (r) => (r && r.ev !== undefined && r.ev !== null ? { ev: String(r.ev) } : {});

/* line and area: one column per series (named by its label, made unique), one row per x; each series' own look, the step, the mark at an x and the limit are the visual's format. */
const lineOf = (type) => (d) => {
  const x = d.x || [], src = d.series || [], names = [];
  src.forEach((q, i) => { let n = String(q.label === undefined || q.label === null ? 'series ' + (i + 1) : q.label); while (names.includes(n)) { n += ' '; } names.push(n); });
  const looks = {}, tones = {};
  src.forEach((q, i) => { if (q.mark || q.axis === 'right') { looks[names[i]] = { mark: q.mark, axis: q.axis }; } if (q.tone) { tones[names[i]] = q.tone; } });
  const bars = src.some((q) => q.mark === 'bar'), evs = [];
  src.forEach((q, si) => x.forEach((_, i) => {
    const e = Array.isArray(q.ev) ? q.ev[i] : Array.isArray(d.ev) ? d.ev[i] : null;     // every point is a mark (its place `at`), as for the other kinds; the ev only where the server gave one
    evs.push(Object.assign({ name: String(x[i]), at: i, s: si, i, series: q.label }, ev({ ev: e }), Array.isArray(d.set) && d.set[i] ? { set: d.set[i] } : {}));
  }));
  return { spec: { type, wells: { axis: ['x'], values: names }, format: { legend: 'none', series: looks, tones, step: d.step ? true : undefined, markAt: d.mark, valueAxis: { scale: type !== 'area' && !bars },
      limit: num(d.limit) ? { value: d.limit, label: d.limitLabel } : undefined } },
    res: table(['x'].concat(names), x.map((v, i) => [v].concat(src.map((q) => { const y = (q.values || [])[i]; return num(y) ? y : null; })))), evs };
};

/**
 * Where a waterfall's step labels go: flat above the bars, turned up, or none, from the step count and the chart's size.
 * @param {Array<{text: string}>} steps
 * @param {{width: number, height: number}} [size]
 * @returns {{mode: ('flat'|'up'|'none'), top: number}}
 */
export function labelFit(steps, size) {
  const w = (size && size.width) || 800, h = (size && size.height) || 360, band = Math.max(1, (w - 64) / Math.max(1, steps.length));
  const long = steps.reduce((m, s) => Math.max(m, String(s.text == null ? '' : s.text).length), 0) * 6.4;
  return band >= long + 6 ? { mode: 'flat', top: 18 } : band >= 14 && long + 10 <= h * 0.4 ? { mode: 'up', top: Math.ceil(long) + 12 } : { mode: 'none', top: 18 };
}

const ADAPT = {
  line: lineOf('line'),
  area: lineOf('area'),
  donut(d) {
    const bars = (d.bars || []).filter((b) => num(b.value));
    return { spec: { type: 'donut', wells: { axis: ['label'], values: ['value'] }, format: { legend: 'none', total: d.total || '', texts: Object.fromEntries(bars.map((b) => [b.label, b.text])) } },
      res: table(['label', 'value'], bars.map((b) => [b.label, Math.abs(b.value)])), evs: bars.map((b) => ({ name: b.label, at: d.bars.indexOf(b) })) };
  },
  waterfall(d, env) {
    const src = d.steps || [], t = env.t || {}, fit = labelFit(src, env.size), ends = src.flatMap((x) => (x.total ? [x.value] : [x.from, x.to])), lo = Math.min(...ends), hi = Math.max(...ends), range = {};
    if (lo > 0 && hi - lo < 0.5 * hi) { range.min = Math.max(0, lo - (hi - lo) * 0.6); } else if (hi < 0 && hi - lo < 0.5 * -lo) { range.max = Math.min(0, hi + (hi - lo) * 0.6); }
    const steps = src.map((x) => ({ label: x.label, from: x.from, to: x.to, delta: x.value, total: !!x.total, text: x.text, colour: (x.tone && env.toneColour(x.tone)) || (x.tone ? t.link : x.total ? t.muted : x.value < 0 ? t.bad : t.ok) }));
    return { spec: { type: 'waterfall', wells: { axis: ['label'], values: ['value'] }, format: { axisTitles: { x: '', y: d.unit || '' }, steps, fit: Object.assign({ many: src.length > 6 }, fit), range } },
      res: table(['label', 'value'], src.map((x) => [x.label, x.value])), evs: src.map((x, i) => Object.assign({ name: x.label, at: i, s: 0, i }, ev(x), x.set ? { set: x.set } : {})) };
  },
  histogram(d) {
    const bins = d.bins || [], n = bins.length;
    const at = (v) => { const k = Math.max(0, bins.findIndex((b, i) => v < b.to || i === n - 1)), b = bins[k] || {}, w = b.to - b.from; return Math.max(-0.5, Math.min(n - 0.5, k - 0.5 + (w ? (v - b.from) / w : 0.5))); };   // a marker's place on the bins' category axis
    const markers = n ? (d.markers || []).filter((m) => num(m.value)).map((m) => ({ at: at(m.value), tone: m.tone, text: (m.label ? m.label + ' ' : '') + m.text })) : [];
    return { spec: { type: 'histogram', wells: { axis: [], values: [] }, format: { axisTitles: { x: d.unit || '', y: '' }, markers: markers.length ? markers : undefined } },
      res: table(['bin', 'count', 'from', 'to'], bins.map((b) => [b.label || String(b.from), b.count, b.from, b.to])), evs: [] };
  },
  scatter(d) {
    const pts = d.points || [], X = d.xLabel || 'x', Y = d.yLabel && d.yLabel !== X ? d.yLabel : (d.yLabel || 'y') + ' ', groups = [];
    pts.forEach((q) => { if (!groups.includes(q.group || '')) { groups.push(q.group || ''); } });
    const multi = groups.length > 1, name = (q, n) => q.label || q.group || String(n + 1), rows = pts.map((q, n) => [q.x, q.y, num(q.size) ? q.size : 0, name(q, n), q.group || '']);
    return { spec: { type: d.sized ? 'bubble' : 'scatter', wells: { x: [X], y: [Y], size: d.sized ? ['size'] : [], details: ['name'], legend: multi ? ['group'] : [] },
      format: { texts: pts.map((q) => [q.xText, q.yText]), labels: pts.length <= 24 } },
      res: table([X, Y, 'size', 'name', 'group'], rows), evs: pts.map((q, n) => { const g = multi ? groups.indexOf(q.group || '') : 0;
        return Object.assign({ name: name(q, n), at: n, s: g, i: pts.slice(0, n).filter((o) => !multi || (o.group || '') === (q.group || '')).length }, ev(q), q.set ? { set: q.set } : {}, q.link ? { link: q.link } : {}); }) };
  },
  treemap(d) {
    const cells = d.cells || [], grouped = cells.some((c) => c.group !== undefined && c.group !== null);
    const rows = cells.map((c) => [grouped ? (c.group === undefined || c.group === null ? c.label : c.group) : c.label, c.label, Math.max(0, c.value), c.tone ? (c.tone === 'pos' ? 'ok' : 'neg') : null]);
    return { spec: { type: 'treemap', wells: { axis: grouped ? ['group', 'label'] : ['label'], values: ['value'] }, tone: 'tone', format: { texts: Object.fromEntries(cells.map((c) => [c.label, c.text])) } },
      res: table(['group', 'label', 'value', 'tone'], rows), evs: cells.map((c, i) => Object.assign({ name: c.label, at: i }, ev(c), c.set ? { set: c.set } : {})) };
  }
};

/** The panel kinds drawn by the report part (the others are PanelCharts' own: candlestick, graph, surface). */
export const VIA_REPORT = Object.freeze(Object.keys(ADAPT));

/**
 * The visual and the answer of a console panel kind, for the report part's reportOption.
 * @param {string} kind one of VIA_REPORT
 * @param {Object} data the panel's data
 * @param {Object} [env] panelReportEnv of the view (a waterfall's colours and the size its labels are fitted to)
 * @returns {{spec: Object, res: Object, evs: Array<Object>}} evs: per mark, in the order of the answer's rows, {name, at, s?, i?, ev?, set?, link?}
 */
export function panelVisualOf(kind, data, env) {
  const a = ADAPT[kind];
  if (!a) { throw new Error('no report visual for panel kind ' + kind + ' (' + VIA_REPORT.join(', ') + ')'); }
  const out = a(data || {}, env || {});
  out.spec = Object.assign({ id: 'panel', title: '' }, out.spec);
  return out;
}

/**
 * The report part's adapter for a console panel: the view's colour tokens, palette and number words (the panel's figures are the server's text or the compact tick).
 * @param {Object<string, string>} t panelTokens of the view
 * @param {{width: number, height: number}} [size] the drawing's size (a waterfall's labels are fitted to it)
 * @param {string} [kind] the panel kind (a line's and an area's ticks are the console's own: fixed decimals)
 * @returns {Object} ReportEnv
 */
export function panelReportEnv(t, size, kind) {
  const tokens = Object.assign({ 'surface-2': t['bg-2'] }, t);
  const tones = { ok: t.ok, bad: t.bad, pos: t.pos, neg: t.neg, warn: t.warn, accent: t.accent, link: t.link };
  return { size, t: tokens, palette: [t.link, t.accent, t.ok, t.neg, t.warn, t.bad, t.muted, t.ink], numFmt: () => null, label: (f) => f,
    compact: kind === 'line' || kind === 'area' ? panelLineCompact : panelCompact, fmt: (v) => (v === null || v === undefined ? '–' : num(v) ? panelCompact(v) : String(v)), toneColour: (w) => tones[w] || null };
}

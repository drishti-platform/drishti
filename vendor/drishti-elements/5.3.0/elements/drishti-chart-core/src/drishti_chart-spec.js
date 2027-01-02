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
/* drishti-chart's spec: one engine-neutral description of a chart (what a page, a Sutra panel, a BI visual and a generator all write;
   nothing in it names ECharts), its checks, and the registry of kinds. A kind is a module that turns the spec and its rows into the
   drawing engine's option, the data table (the accessible alternative and the CSV), the legend and a one-line description; a domain
   library registers its own (registerKind) and they appear in the studio
   and in Sutras like the general ones.

     { "kind": "line", "title": "Daily P&L", "data": { "rows": [...] } or { "source": "/api/..." },
       "x": { "field": "date", "type": "time" }, "y": { "format": "money" },
       "series": [{ "field": "hypothetical" }, { "field": "var99", "negate": true, "style": "dashed", "tone": "bad" }],
       "marks": [{ "when": "hypothetical < -var99", "as": "point", "tone": "bad" }],
       "annotations": [{ "type": "line", "axis": "y", "value": 0 }, { "type": "band", "axis": "x", "from": "2026-03-02", "to": "2026-03-20" }],
       "legend": "bottom", "zoom": { "window": [150, 250] }, "onClick": "explain", "export": ["png", "svg", "csv", "spec"], "a11y": { "table": true } } */
import { compileCondition } from './drishti_chart-data.js';

const registry = new Map();

/**
 * A kind: how a spec of that kind is drawn.
 * @typedef {Object} KindDef
 * @property {function(Object, Object[], Object): BuiltChart} build the spec (normalised), its rows and the environment ({theme, fmt}) to
 *   what the engine draws
 * @property {string} [label] the kind's name in the studio's rail
 * @property {('general'|'risk'|'map'|string)} [family='general'] the rail's group (a domain library's name for its kinds)
 * @property {boolean} [cartesian] x and y axes (zoom and the crosshair apply)
 * @property {function(): Object} [sample] a small spec with data, for the studio and the gallery
 * @property {function(Object): Object} [view] the kind's own view inside a chart card (the map's), made from the Chart: it loads, draws, remounts and answers a click; the kind is drawn by it, not by build
 * @property {string[]} [studio] the studio's own options the kind offers beyond the general ones: 'log' (a log x axis), 'zoom'
 */

/**
 * What a kind builds.
 * @typedef {Object} BuiltChart
 * @property {Object} option the drawing engine's option (ECharts)
 * @property {{columns: Array<{header: string, format: *}>, rows: Array<Array<*>>}} table the data table and the CSV
 * @property {Array<{name: string, colour: string, style: string}>} legend the entries (style: line, dash, box, dot)
 * @property {string} summary one line a screen reader reads ("Line chart, 3 series, 250 points, from 2025-11-11 to 2026-11-06")
 * @property {Object} [badge] a status the card shows beside its title ({tone, text}: the backtest's zone)
 * @property {string[]} [notes] words about what the kind did not draw, and why (a bound on a stacked series)
 */

/**
 * An axis or a channel of a spec (x, y, value, size, colour, category, z, axes): a field's name, or the field with how it is drawn.
 * @typedef {(string|{field: string, type: ('value'|'category'|'time'|'log'|'temporal'|'quantitative'|'nominal'|'ordinal'), title: string, format: (string|import('../../drishti-values/src/drishti_index.js').NumberOptions),
 *   domain: Array<(number|string|null)>, labels: boolean, order: string[], scale: string, min: number, max: number, tones: Object<string, string>,
 *   legend: Array<{name: string, value: (string|number|boolean|null)}>})} ChartAxis
 */

/**
 * One series of a spec: a field drawn as a line, bars or points, or a constant (a limit line).
 * @typedef {Object} ChartSeries
 * @property {string} [field] the field drawn
 * @property {string} [name] its name in the legend (default: the field)
 * @property {number} [value] a constant series (a limit line)
 * @property {string} [type] the drawing when it differs from the kind's (line, bar)
 * @property {('solid'|'dashed'|'dotted')} [style]
 * @property {string} [tone] good, warn, bad, link or a theme tone
 * @property {boolean} [negate] drawn below zero (a VaR against P&L)
 * @property {(boolean|string)} [stack] stacked with the others (a name: its own stack)
 * @property {('left'|'right')} [axis] the value axis it reads (right: a second axis, titled by y2)
 * @property {boolean} [area] filled below
 * @property {boolean} [smooth]
 * @property {number} [opacity] 0 to 1
 * @property {number} [width] the line's width in pixels
 * @property {{low: string, high: string, label: string}} [interval] the fields of the series' own bounds (one-sided, never summed)
 */

/**
 * A chart's data given as an object: rows (or values with their columns), or source, the address of a server answer the chart reads
 * (the host's: a Sutra never names it).
 * @typedef {Object} ChartData
 * @property {Object[]} [rows] the rows
 * @property {Object[]} [values] the rows as value lists, with columns
 * @property {string[]} [columns] the names of the values' places
 * @property {string} [source] the address of a server answer (same origin; read by the chart's fetch)
 */

/**
 * What a chart draws: one engine-neutral spec. The keys every kind reads, then the keys of the chart libraries' own kinds (a domain
 * library's registered kind reads keys of its own, not listed here). checkSpec says what is wrong with one.
 * @typedef {Object} ChartSpec
 * @property {('line'|'area'|'bar'|'scatter'|'bubble'|'histogram'|'waterfall'|'boxplot'|'heatmap'|'candlestick'|'pie'|'donut'|'gauge'|'treemap'|'sankey'|'radar'|'violin'|'ridgeline'|'curve'|'density'|'lollipop'|'trace3d'|'segmented'|'matrix'|'map'|'calendar'|'layer')} kind
 *   the kind (BUILT_IN: the kinds of drishti-chart-core, drishti-chart-kinds and drishti-chart-maps)
 * @property {string} [title]
 * @property {string} [subtitle]
 * @property {string} [asOf] the data's date, for the status line
 * @property {(Object[]|ChartData)} [data] the rows, or {source}: the address of a server answer
 * @property {string} [id] the field that names a row (selection, live updates, Explain)
 * @property {ChartAxis} [x]
 * @property {ChartAxis} [y]
 * @property {ChartAxis} [y2] the second value axis (a series with axis right)
 * @property {ChartAxis} [value]
 * @property {ChartAxis} [size]
 * @property {ChartAxis} [colour]
 * @property {ChartAxis} [category]
 * @property {ChartAxis} [z] 3D trace: the third axis
 * @property {ChartAxis} [axes] radar: the field naming each spoke
 * @property {(string|{by: string}|ChartSeries[])} [series] the series: a list, or one per member of a field (by)
 * @property {(boolean|'percent')} [stack] stacked; percent: stacked to 100 %
 * @property {('vertical'|'horizontal')} [orient]
 * @property {boolean} [horizontal] bars across (the same as orient horizontal)
 * @property {(string|boolean)} [sort] the categories' order: asc, desc, by value (value-desc); false: as given
 * @property {Array<{when: string, field: string, as: string, tone: string, name: string}>} [marks] points that match a condition over the row's fields
 * @property {Array<{when: string, tone: string}>} [colourWhen] bars or points coloured by a condition
 * @property {Array<{type: ('line'|'band'|'point'|'text'), axis: ('x'|'y'), value: (string|number|boolean|null), from: (string|number|boolean|null), to: (string|number|boolean|null), text: string, label: string, tone: string}>} [annotations]
 * @property {('bottom'|'top'|'right'|'none'|false)} [legend]
 * @property {(boolean|{window: Array<(number|string)>})} [zoom] zoom, and the window shown at the start ([start, end])
 * @property {('explain'|'select'|'none')} [onClick]
 * @property {Array<('png'|'svg'|'csv'|'spec')>} [export]
 * @property {{table: boolean}} [a11y] the data table beside the drawing
 * @property {Array<{axis: ('x'|'y'), title: string, field: string, values: Object<string, (string|number|boolean|null)>, tones: ?Object<string, string>}>} [tracks] heatmap: strips of cells along an axis
 * @property {number} [trackSize] heatmap: a track's height in pixels
 * @property {('rect'|{type: 'rect'})} [brush] a rectangle that selects points (a scatter)
 * @property {{field: string, play: boolean, interval: number, mode: ('only'|'upto'), label: string}} [frames] steps a field of the rows with a slider and Play
 * @property {(string|import('../../drishti-values/src/drishti_index.js').NumberOptions)} [format] the values' format
 * @property {(string|import('../../drishti-values/src/drishti_index.js').NumberOptions)} [tooltipFormat]
 * @property {boolean} [labels] a label on each bar or point
 * @property {{type: ('sequential'|'diverging'|'quantile'), mid: number, classes: number}} [scale] the colour scale (heatmap, calendar, map)
 * @property {{throttleMs: number}} [live] live updates: at most one draw per window
 * @property {number} [opacity] the marks' opacity, 0 to 1
 * @property {boolean} [smooth] lines drawn smooth
 * @property {(boolean|string)} [step] a step line (true: middle; start or end)
 * @property {boolean} [markers] points on a line (default: up to 60 points)
 * @property {('circle'|'rect'|'tick-v'|'tick-h')} [symbol] a scatter's point
 * @property {string} [tone] the marks' tone
 * @property {(number|'auto')} [bins] histogram: how many bins
 * @property {{edges: number[], counts: number[]}} [binned] histogram: the server's bins, drawn as they are
 * @property {number[]} [extent] histogram: the range binned
 * @property {{below: (number|string), above: (number|string), tone: string}} [tail] histogram: the tail beyond a value marked
 * @property {(string[]|{field: string})} [totals] waterfall: the total bars (first, last, or a field that marks them)
 * @property {string} [up] waterfall: the tone of a rise (default good)
 * @property {string} [down] waterfall: the tone of a fall (default bad)
 * @property {string} [total] waterfall: the tone of a total (default link)
 * @property {{low: string, q1: string, median: string, q3: string, high: string, n: string}} [boxes] boxplot: the fields of the server's figures
 * @property {string} [open] candlestick: the field of the open
 * @property {string} [close] candlestick: the field of the close
 * @property {string} [low] candlestick: the field of the low
 * @property {string} [high] candlestick: the field of the high
 * @property {boolean} [donut] pie: with a hole
 * @property {number} [top] pie: the slices kept, the rest in Others (default 12)
 * @property {number} [min] gauge: the dial's start
 * @property {number} [max] gauge: the dial's end; radar: the spokes' end
 * @property {Array<{name: string, from: number, to: number, tone: string}>} [bands] gauge: stretches of the dial; lollipop: stretches of the axis
 * @property {string[]} [levels] treemap: the fields, outermost first
 * @property {string} [source] sankey: the field of a flow's start
 * @property {string} [target] sankey: the field of a flow's end
 * @property {number} [points] violin, ridgeline: the points of each curve (default 48)
 * @property {number} [overlap] ridgeline: how far the curves overlap (default 1.6 rows)
 * @property {('square'|'hex')} [shape] density: the bins' shape
 * @property {{x: number, y: number}} [cell] density: the bin size
 * @property {number} [length] lollipop: the axis's end
 * @property {number} [gap] heatmap, matrix: the gap between cells in pixels
 * @property {string} [order] 3D trace: the field the points are joined by
 * @property {boolean} [turn] 3D trace: turned by a drag
 * @property {('flat'|'table')} [fallback] 3D trace: what is drawn where three dimensions cannot be
 * @property {string[]} [selected] 3D trace: the ids drawn larger
 * @property {boolean} [gl] 3D trace: force the drawing on or off
 * @property {(Array<{name: string, from: number, to: number}>|{values: string[], tones: Object<string, string>})} [segments] segmented: the named parts of the axis
 * @property {Array<{value: number, label: string, tone: string}>} [thresholds] segmented: lines across the value axis
 * @property {{field: string, n: number}} [labelTop] segmented: the top n points labelled by a field
 * @property {{cell: number[], field: string}} [surface] segmented: a surface of values under the points
 * @property {string} [place] map: the field holding the place's code
 * @property {string} [level] map: the level drawn (world, or a country's ISO alpha-3)
 * @property {string} [drill] map: what a double-click opens (regions)
 * @property {Array<{field: string, title: string, format: (string|import('../../drishti-values/src/drishti_index.js').NumberOptions)}>} [metrics] map: the figures a reader can switch between
 * @property {(string|{field: string, lon: string, lat: string, label: string, title: string})} [bubbles] map: bubbles sized by a field (at a place, or at lon and lat)
 * @property {{from: string, to: string, value: string, title: string, rows: Object[]}} [flows] map: lines between two places sized by a figure
 * @property {(boolean|string)} [disclaimer] map: the words on borders (true: the standard words)
 * @property {ChartSpec[]} [layers] layer: specs drawn over one another
 */

/**
 * Registers a kind (a domain library's too). A name already taken is refused unless replace is said.
 * @param {string} name
 * @param {KindDef} def
 * @param {{replace: boolean}} [o]
 * @returns {void}
 */
export function registerKind(name, def, o) {
  if (!name || typeof def !== 'object' || typeof def.build !== 'function') { throw new Error('registerKind: a kind needs a name and a build function'); }
  if (registry.has(name) && !(o && o.replace)) { throw new Error('the kind ' + name + ' is registered already'); }
  registry.set(name, Object.assign({ label: name, family: 'general', cartesian: false }, def));
}

/**
 * A registered kind, or null.
 * @param {string} name
 * @returns {?KindDef}
 */
export function kindOf(name) { return registry.get(name) || null; }

/** The kinds the chart's libraries bring, in the order they have always been listed (the studio's rail and the refusal of an unknown kind follow it); a library loaded before or after another does not move them. */
const BUILT_IN = ['line', 'area', 'bar', 'scatter', 'bubble', 'histogram', 'waterfall', 'boxplot', 'heatmap', 'candlestick', 'pie', 'donut', 'gauge', 'treemap', 'sankey', 'radar', 'violin',
  'ridgeline', 'curve', 'density', 'lollipop', 'trace3d', 'segmented', 'matrix', 'map', 'calendar', 'layer'];

/**
 * The registered kinds in the order they were registered: name, label and family.
 * @returns {Array<{name: string, label: string, family: string, cartesian: boolean}>}
 */
export function kindList() {
  // the chart's own kinds keep their fixed order (BUILT_IN) whichever library registered them; the others follow in registration order
  const rank = (n) => { const i = BUILT_IN.indexOf(n); return i < 0 ? BUILT_IN.length : i; };
  return Array.from(registry.entries()).map(([n, d], at) => ({ name: n, label: d.label, family: d.family, cartesian: !!d.cartesian, at }))
    .sort((a, b) => rank(a.name) - rank(b.name) || a.at - b.at).map(({ at, ...k }) => k);
}

const LEGENDS = ['bottom', 'top', 'right', 'none'];
const ON_CLICK = ['explain', 'select', 'none'];
const EXPORTS = ['png', 'svg', 'csv', 'spec'];

/**
 * A spec's problems, each with its path: an unknown kind, a missing field, a condition that does not read, a value of the wrong kind.
 * @param {Object} spec
 * @returns {Array<{path: string, message: string}>}
 */
export function checkSpec(spec) {
  const out = [];
  const bad = (path, message) => out.push({ path: path, message: message });
  if (!spec || typeof spec !== 'object' || Array.isArray(spec)) { bad('$', 'a spec is an object'); return out; }
  const kind = spec.kind;
  if (!kind) { bad('$.kind', 'every spec names its kind'); } else if (!registry.has(kind)) { bad('$.kind', 'no kind ' + spec.kind + ' (there are ' + kindList().map((k) => k.name).join(', ') + ')'); }
  if (spec.data !== undefined && spec.data !== null && typeof spec.data !== 'object') { bad('$.data', 'data is rows, {rows}, {values}, {columns, rows} or {source}'); }
  if (spec.data && spec.data.source !== undefined && typeof spec.data.source !== 'string') { bad('$.data.source', 'a source is the address of a server answer'); }
  if (spec.legend !== undefined && typeof spec.legend === 'string' && LEGENDS.indexOf(spec.legend) < 0) { bad('$.legend', 'the legend is one of ' + LEGENDS.join(', ')); }
  if (spec.onClick !== undefined && ON_CLICK.indexOf(spec.onClick) < 0) { bad('$.onClick', 'onClick is one of ' + ON_CLICK.join(', ')); }
  (Array.isArray(spec.export) ? spec.export : []).forEach((e, i) => { if (EXPORTS.indexOf(e) < 0) { bad('$.export[' + i + ']', 'an export is one of ' + EXPORTS.join(', ')); } });
  if (spec.series !== undefined && !Array.isArray(spec.series) && typeof spec.series !== 'string' && !(spec.series && spec.series.by)) {
    bad('$.series', 'series is a list of {field}, or {by: field} (one series per member of a field)');
  }
  (Array.isArray(spec.series) ? spec.series : []).forEach((s, i) => { if (!s || (!s.field && !s.value)) { bad('$.series[' + i + ']', 'a series names its field'); } });
  (Array.isArray(spec.series) ? spec.series : []).forEach((s, i) => { if (s && s.interval !== undefined && !(s.interval && typeof s.interval === 'object' && (s.interval.low || s.interval.high))) { bad('$.series[' + i + '].interval', 'an interval names the field of its low bound, its high bound or both'); } });
  (spec.annotations || []).forEach((a, i) => {
    if (['line', 'band', 'point', 'text'].indexOf(a && a.type) < 0) { bad('$.annotations[' + i + '].type', 'an annotation is a line, a band, a point or a text'); }
    if (a && a.type === 'band' && (a.from === undefined || a.to === undefined)) { bad('$.annotations[' + i + ']', 'a band has from and to'); }
  });
  (spec.marks || []).forEach((m, i) => {
    if (!m || !m.when) { bad('$.marks[' + i + '].when', 'a mark has a condition (when)'); return; }
    try { compileCondition(m.when); } catch (e) { bad('$.marks[' + i + '].when', e.message); }
  });
  if (spec.zoom && spec.zoom.window && (!Array.isArray(spec.zoom.window) || spec.zoom.window.length !== 2)) { bad('$.zoom.window', 'a zoom window is [start, end] (indexes or values)'); }
  (Array.isArray(spec.tracks) ? spec.tracks : spec.tracks === undefined ? [] : [null]).forEach((t, i) => {
    if (!t || typeof t !== 'object') { bad('$.tracks' + (Array.isArray(spec.tracks) ? '[' + i + ']' : ''), 'tracks are a list of {axis, title, values or field}'); return; }
    if (t.axis !== undefined && t.axis !== 'x' && t.axis !== 'y') { bad('$.tracks[' + i + '].axis', 'a track is on axis x or y'); }
    if (!t.values && !t.field) { bad('$.tracks[' + i + ']', 'a track has values (by member) or a field'); }
  });
  if (spec.brush !== undefined && spec.brush !== 'rect' && !(spec.brush && spec.brush.type === 'rect')) { bad('$.brush', "the brush is 'rect' (a rectangle on a scatter)"); }
  if (spec.frames !== undefined && !(spec.frames && typeof spec.frames.field === 'string')) { bad('$.frames', 'frames name their field: {field, play, interval, mode}'); }
  if (spec.frames && spec.frames.mode !== undefined && ['only', 'upto'].indexOf(spec.frames.mode) < 0) { bad('$.frames.mode', 'a frame mode is only or upto'); }
  return out;
}

/**
 * A spec ready to draw: x, y and value as objects, the defaults filled in (legend at the bottom, click to
 * Explain, every export, the data table on). The spec given is not changed.
 * @param {Object} spec
 * @returns {Object}
 * @throws {Error} the first problem of checkSpec, with its path
 */
export function normalizeSpec(spec) {
  const problems = checkSpec(spec);
  if (problems.length) { const e = new Error(problems[0].path + ': ' + problems[0].message); e.problems = problems; throw e; }
  const s = JSON.parse(JSON.stringify(spec, (k, v) => (typeof v === 'function' ? undefined : v)));
  ['format', 'tooltipFormat'].forEach((k) => { if (typeof spec[k] === 'function') { s[k] = spec[k]; } });
  ['x', 'y', 'value', 'size', 'colour', 'category'].forEach((k) => { if (typeof s[k] === 'string') { s[k] = { field: s[k] }; } });
  if (s.color && !s.colour) { s.colour = typeof s.color === 'string' ? { field: s.color } : s.color; }
  if (typeof s.series === 'string') { s.series = { by: s.series }; }
  s.legend = s.legend === undefined ? 'bottom' : s.legend === false ? 'none' : s.legend;
  s.onClick = s.onClick || 'explain';
  s.export = Array.isArray(s.export) ? s.export : EXPORTS.slice();
  s.a11y = Object.assign({ table: true }, s.a11y);
  s.annotations = s.annotations || [];
  s.marks = s.marks || [];
  if (s.data && typeof spec.data === 'object' && spec.data && !Array.isArray(spec.data) && typeof spec.data.fetch === 'function') { s.data.fetch = spec.data.fetch; }
  return s;
}

/**
 * The spec as people read it: two-space JSON with the keys in a stable order (kind, title, data first); inline rows shortened to their
 * count so the spec stays readable beside the chart.
 * @param {Object} spec
 * @param {{rows: boolean}} [o] rows: keep inline rows whole (copy spec does)
 * @returns {string}
 */
export function specText(spec, o) {
  const order = ['kind', 'title', 'subtitle', 'data', 'x', 'y', 'category', 'value', 'series', 'size', 'colour', 'stack', 'orient'];
  const keys = Object.keys(spec).sort((a, b) => (order.indexOf(a) < 0 ? 99 : order.indexOf(a)) - (order.indexOf(b) < 0 ? 99 : order.indexOf(b)));
  const copy = {};
  keys.forEach((k) => {
    if (typeof spec[k] === 'function') { return; }
    if (k === 'data' && spec.data && !(o && o.rows)) {
      const d = Object.assign({}, spec.data);
      ['rows', 'values'].forEach((r) => { if (Array.isArray(d[r]) && d[r].length > 3) { d[r] = '… ' + d[r].length + ' rows'; } });
      if (typeof d.fetch === 'function') { delete d.fetch; }
      copy[k] = d;
    } else { copy[k] = spec[k]; }
  });
  return JSON.stringify(copy, null, 2);
}

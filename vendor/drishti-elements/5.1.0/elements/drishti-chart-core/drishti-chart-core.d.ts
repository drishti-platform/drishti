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
/* drishti-chart-core 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A chart's frames. */
export interface ChartFrames {
  field: string;
  values?: any[];
  at?: any;
  play?: boolean;
  interval?: number;
  mode?: ('only' | 'upto');
  label?: string;
  playText?: string;
}
/** A series' interval: the fields holding its bounds. */
export interface ChartInterval {
  low?: string;
  high?: string;
  label?: string;
}
export interface FacetOptions {
  columns?: number;
  shareY?: boolean;
  linkCrosshair?: boolean;
  height?: number;
  chart?: ChartOptionsLike;
}
export type ChartOptionsLike = Record<string, any>;
export interface ScaleOptions {
  type?: ('sequential' | 'diverging');
  domain: number[];
  midpoint?: number;
  ramp: string[];
  format?: ((a0: number) => string);
}
/** A kind: how a spec of that kind is drawn. */
export interface KindDef {
  build: ((a0: Record<string, any>, a1: Record<string, any>[], a2: Record<string, any>) => BuiltChart);
  label?: string;
  family?: ('general' | 'risk' | 'map' | string);
  cartesian?: boolean;
  sample?: (() => Record<string, any>);
  view?: ((a0: Record<string, any>) => Record<string, any>);
  studio?: string[];
}
/** What a kind builds. */
export interface BuiltChart {
  option: Record<string, any>;
  table: { columns: { header: string; format: any }[]; rows: any[][] };
  legend: { name: string; colour: string; style: string }[];
  summary: string;
  badge?: Record<string, any>;
  notes?: string[];
}
/** An axis or a channel of a spec (x, y, value, size, colour, category, z, axes): a field's name, or the field with how it is drawn. */
export type ChartAxis = (string | { field: string; type: ('value' | 'category' | 'time' | 'log' | 'temporal' | 'quantitative' | 'nominal' | 'ordinal'); title: string; format: (string | import('../drishti-values/drishti-values').NumberOptions); domain: ((number | string | null))[]; labels: boolean; order: string[]; scale: string; min: number; max: number; tones: Record<string, string>; legend: ({ name: string; value: (string | number | boolean | null) })[] });
/** One series of a spec: a field drawn as a line, bars or points, or a constant (a limit line). */
export interface ChartSeries {
  field?: string;
  name?: string;
  value?: number;
  type?: string;
  style?: ('solid' | 'dashed' | 'dotted');
  tone?: string;
  negate?: boolean;
  stack?: (boolean | string);
  axis?: ('left' | 'right');
  area?: boolean;
  smooth?: boolean;
  opacity?: number;
  width?: number;
  interval?: { low: string; high: string; label: string };
}
/** A chart's data given as an object: rows (or values with their columns), or source, the address of a server answer the chart reads (the host's: a Sutra never names it). */
export interface ChartData {
  rows?: Record<string, any>[];
  values?: Record<string, any>[];
  columns?: string[];
  source?: string;
}
/** What a chart draws: one engine-neutral spec. The keys every kind reads, then the keys of the chart libraries' own kinds (a domain library's registered kind reads keys of its own, not listed here). checkSpec says what is wrong with one. */
export interface ChartSpec {
  kind: ('line' | 'area' | 'bar' | 'scatter' | 'bubble' | 'histogram' | 'waterfall' | 'boxplot' | 'heatmap' | 'candlestick' | 'pie' | 'donut' | 'gauge' | 'treemap' | 'sankey' | 'radar' | 'violin' | 'ridgeline' | 'curve' | 'density' | 'lollipop' | 'trace3d' | 'segmented' | 'matrix' | 'map' | 'calendar' | 'layer');
  title?: string;
  subtitle?: string;
  asOf?: string;
  data?: (Record<string, any>[] | ChartData);
  id?: string;
  x?: ChartAxis;
  y?: ChartAxis;
  y2?: ChartAxis;
  value?: ChartAxis;
  size?: ChartAxis;
  colour?: ChartAxis;
  category?: ChartAxis;
  z?: ChartAxis;
  axes?: ChartAxis;
  series?: (string | { by: string } | ChartSeries[]);
  stack?: (boolean | 'percent');
  orient?: ('vertical' | 'horizontal');
  horizontal?: boolean;
  sort?: (string | boolean);
  marks?: { when: string; field: string; as: string; tone: string; name: string }[];
  colourWhen?: { when: string; tone: string }[];
  annotations?: ({ type: ('line' | 'band' | 'point' | 'text'); axis: ('x' | 'y'); value: (string | number | boolean | null); from: (string | number | boolean | null); to: (string | number | boolean | null); text: string; label: string; tone: string })[];
  legend?: ('bottom' | 'top' | 'right' | 'none' | false);
  zoom?: (boolean | { window: ((number | string))[] });
  onClick?: ('explain' | 'select' | 'none');
  export?: (('png' | 'svg' | 'csv' | 'spec'))[];
  a11y?: { table: boolean };
  tracks?: ({ axis: ('x' | 'y'); title: string; field: string; values: Record<string, (string | number | boolean | null)>; tones: Record<string, string> | null })[];
  trackSize?: number;
  brush?: ('rect' | { type: 'rect' });
  frames?: { field: string; play: boolean; interval: number; mode: ('only' | 'upto'); label: string };
  format?: (string | import('../drishti-values/drishti-values').NumberOptions);
  tooltipFormat?: (string | import('../drishti-values/drishti-values').NumberOptions);
  labels?: boolean;
  scale?: { type: ('sequential' | 'diverging' | 'quantile'); mid: number; classes: number };
  live?: { throttleMs: number };
  opacity?: number;
  smooth?: boolean;
  step?: (boolean | string);
  markers?: boolean;
  symbol?: ('circle' | 'rect' | 'tick-v' | 'tick-h');
  tone?: string;
  bins?: (number | 'auto');
  binned?: { edges: number[]; counts: number[] };
  extent?: number[];
  tail?: { below: (number | string); above: (number | string); tone: string };
  totals?: (string[] | { field: string });
  up?: string;
  down?: string;
  total?: string;
  boxes?: { low: string; q1: string; median: string; q3: string; high: string; n: string };
  open?: string;
  close?: string;
  low?: string;
  high?: string;
  donut?: boolean;
  top?: number;
  min?: number;
  max?: number;
  bands?: { name: string; from: number; to: number; tone: string }[];
  levels?: string[];
  source?: string;
  target?: string;
  points?: number;
  overlap?: number;
  shape?: ('square' | 'hex');
  cell?: { x: number; y: number };
  length?: number;
  gap?: number;
  order?: string;
  turn?: boolean;
  fallback?: ('flat' | 'table');
  selected?: string[];
  gl?: boolean;
  segments?: ({ name: string; from: number; to: number }[] | { values: string[]; tones: Record<string, string> });
  thresholds?: { value: number; label: string; tone: string }[];
  labelTop?: { field: string; n: number };
  surface?: { cell: number[]; field: string };
  place?: string;
  level?: string;
  drill?: string;
  metrics?: ({ field: string; title: string; format: (string | import('../drishti-values/drishti-values').NumberOptions) })[];
  bubbles?: (string | { field: string; lon: string; lat: string; label: string; title: string });
  flows?: { from: string; to: string; value: string; title: string; rows: Record<string, any>[] };
  disclaimer?: (boolean | string);
  layers?: ChartSpec[];
}
/** The chart's theme: a VisualTheme (drishti-core) with the chart's sizes. */
export interface ChartTheme {
  dark: boolean;
  tokens: Record<string, string>;
  palette: string[];
  density: string;
  size: { font: number; pad: number; symbol: number; line: number; title: number };
  tones: Record<string, string>;
  sequential: string[];
  diverging: string[];
  nodata: string;
}
/** A track of a heatmap: a strip of cells on one axis's members. */
export interface HeatTrack {
  axis?: ('x' | 'y');
  title: string;
  values?: Record<string, any>;
  field?: string;
  type?: ('category' | 'value');
  tones?: Record<string, string>;
  scale?: ('sequential' | 'diverging');
  mid?: number;
  min?: number;
  max?: number;
}
/** The options of a chart (the spec says what to draw; these say how it lives in its page). */
export interface ChartOptions {
  mode?: ('card' | 'studio');
  density?: ('comfortable' | 'compact' | 'terminal');
  explain?: ((a0: Record<string, any>) => Promise<any>);
  link?: { channel: string; bus: Record<string, any> };
  fetch?: ((a0: string) => Promise<Record<string, any>>);
  echarts?: Record<string, any>;
  mapsBase?: string;
  placeData?: ((a0: string) => Promise<Record<string, any>[]>);
  samples?: Record<string, ChartSpec>;
  mapMode?: ('ranking' | 'table');
  download?: ((a0: string, a1: (string | Blob), a2: string) => void);
  height?: number;
  asOf?: string;
  notices?: ({ id: string; text: string; tone: string | null })[];
}
/** Registers a kind (a domain library's too). A name already taken is refused unless replace is said. */
export declare function registerKind(name: string, def: KindDef, o?: { replace: boolean }): void;
/** A registered kind, or null. */
export declare function kindOf(name: string): KindDef | null;
/** The registered kinds in the order they were registered: name, label and family. */
export declare function kindList(): { name: string; label: string; family: string; cartesian: boolean }[];
/** A spec's problems, each with its path: an unknown kind, a missing field, a condition that does not read, a value of the wrong kind. */
export declare function checkSpec(spec: Record<string, any>): { path: string; message: string }[];
/** A spec ready to draw: x, y and value as objects, the defaults filled in (legend at the bottom, click to Explain, every export, the data table on). The spec given is not changed. */
export declare function normalizeSpec(spec: Record<string, any>): Record<string, any>;
/** The spec as people read it: two-space JSON with the keys in a stable order (kind, title, data first); inline rows shortened to their count so the spec stays readable beside the chart. */
export declare function specText(spec: Record<string, any>, o?: { rows: boolean }): string;
/** The rows of a spec's data as objects. */
export declare function rowsOf(data: any): Record<string, any>[];
/** The name of the field an encoding names: "DESK", {field: "DESK"}, or null. */
export declare function fieldOf(enc: any): string | null;
/** A number, or null when the value is not one. */
export declare function num(v: any): number | null;
/** The members of a field in the order they first appear (or the order given; members not in it follow). */
export declare function members(rows: Record<string, any>[], field: string, order?: string[]): string[];
/** The sum of a field over rows grouped by keys (a wide table from long rows): {key: sum}. */
export declare function sumBy(rows: Record<string, any>[], key: ((a0: Record<string, any>) => string), field: string): Map<string, number>;
/** The bins of a histogram: equal widths over the values' range (or the extent given), each with its count. */
export declare function bin(values: number[], o?: { bins: number; extent: number[] }): { x0: number; x1: number; count: number }[];
/** A quantile of sorted numbers (linear between the two nearest, as R's type 7). */
export declare function quantile(sorted: number[], p: number): number | null;
/** The five figures of a box (whiskers at the furthest values within 1.5 IQR) and the values beyond them. */
export declare function boxStats(values: number[]): { box: number[]; outliers: number[]; n: number } | null;
/** The class breaks of a quantile scale: classes - 1 breaks, each the value at its quantile of the values with a figure. */
export declare function quantileBreaks(values: (number | null)[], classes?: number): { breaks: number[]; min: number | null; max: number | null };
/** The class of a value under quantile breaks: 0 to breaks.length, or -1 for no data. */
export declare function classOf(v: any, breaks: number[]): number;
/** Reads a condition into a function of a row: comparisons (< <= > >= == != === !==) of numbers, strings and fields (a bare name, or datum.name and datum['name'] as Vega-Lite writes them), arithmetic (+ - * /, unary minus), !, && and ||, and brackets. Nothing else (no calls, no assignments): an unreadable condition is an error with its place. */
export declare function compileCondition(text: string): ((a0: Record<string, any>) => any);
/** The fields a condition reads (for the data table and the spec's checks). */
export declare function conditionFields(text: string): string[];
/** The densities: font size, the chart's inner padding, the symbol size and the line width. */
export declare const CHART_DENSITIES: any;
/** A colour between two (each a hex or rgb() colour), as rgb(). */
export declare function blend(a: string, b: string, f: number): string;
/** A colour with an alpha, as rgba(). */
export declare function alpha(c: string, a: number): string;
/** The chart's theme: drishti-core's visualTheme (tokens, palette, tones, ramps) and the chart's sizes at the density. */
export declare function chartTheme(o?: { element: Element; theme: string; density: string; tokens: Record<string, string> }): ChartTheme;
/** A tone a spec names (good, bad, warn, accent, muted ...) as its colour, or the colour itself, or the palette's nth. */
export declare function toneColour(th: import('../drishti-visual/drishti-visual').VisualTheme, tone: any, i?: number): string;
/** The colour of a value on a ramp (five colours) between lo and hi. */
export declare function rampColour(ramp: string[], v: number, lo: number, hi: number): string;
/** A formatter for a spec's format: a drishti-core named format (amount0, pct2, compact ...), money (compact, two decimals), number, integer, percent, bp, date, {currency: 'USD'}, or a function. Nothing given: a compact figure for large values, else up to two decimals. */
export declare function formatterFor(f: any): ((a0: any) => string);
/** The text style of the chart's words at the density. */
export declare function textStyle(th: ChartTheme, colour?: string): Record<string, any>;
/** An axis of the theme: its line, ticks, split lines and labels with their formatter. */
export declare function axisOf(th: ChartTheme, base: Record<string, any>, fmt?: ((a0: any) => string)): Record<string, any>;
/** The cap's length in pixels. */
export declare const INTERVAL_CAP: number;
/** The bounds of one point, from its one row (none when the point folded several rows). */
export declare function boundsOf(rows: Record<string, any>[], e: { r: number[] } | null, iv: ChartInterval): { low: number | null; high: number | null };
/** A point's value in words with its bounds: "0.8% (≤ 2.1%)", "(≥ 0.1%)" or "(0.1% to 2.1%)", the label first inside the brackets. */
export declare function boundsText(value: string, b: { low: number | null; high: number | null }, fmt: ((a0: any) => string), label?: string): string;
/** The helper series that draws a series' bounds, over its points. */
export declare function intervalSeries(p: { name: string; colour: string; horizontal: boolean; xs: any[]; bounds: ({ low: number | null; high: number | null })[]; values: (number | null)[]; given: string[] }): Record<string, any>;
/** The id of a row (the spec's id field, else its index). */
export declare function rowId(spec: Record<string, any>, row: Record<string, any>, i: number): string;
/** The shared frame of a cartesian kind: animation, text, grid, the axis-pointer tooltip and the hidden legend, around the kind's axes and series (for the kinds of drishti-chart-kinds, not for pages). */
export declare function frame(spec: Record<string, any>, env: Record<string, any>, xAxis: Record<string, any>, yAxis: Record<string, any> | Record<string, any>[], series: Record<string, any>[], extra?: Record<string, any>): Record<string, any>;
/** An x axis of the spec's type: categories, time or values (for the kinds of drishti-chart-kinds, not for pages). */
export declare function xAxisOf(spec: Record<string, any>, env: Record<string, any>, type: string, cats?: any[]): Record<string, any>;
/** The value axis for y: its format, title, minimum and maximum, log scale (for the kinds of drishti-chart-kinds, not for pages). */
export declare function yAxisOf(spec: Record<string, any>, env: Record<string, any>, extra?: Record<string, any>): Record<string, any>;
/** The colour scale of a heatmap or a calendar: the range of the values (centred on spec.scale.mid when diverging) and the legend. */
export declare function heatScale(spec: Record<string, any>, vals: number[], env: Record<string, any>): { lo: number; hi: number; visualMap: Record<string, any> };
/** The series a spec draws over x: a list of fields (wide rows), one series per member of a field ({by}: long rows, y.field the value), or y's field alone. */
export declare function seriesDefs(spec: Record<string, any>, rows: Record<string, any>[]): ({ name: string; field: string; test: ((a0: Record<string, any>) => boolean) | null; def: Record<string, any> })[];
/** The annotations of a spec as ECharts mark lines, mark areas and mark points of a series (the first one drawn). */
export declare function annotationMarks(spec: Record<string, any>, rows: Record<string, any>[], th: Record<string, any>, o: { horizontal: boolean; fmt: ((a0: any) => string); xfmt: ((a0: any) => string) }): Record<string, any>;
/** Line, area and bar: categories (or time, or values) on one axis, one series per field or member, with stacks, percent stacks, negated series, dashed styles, a right-hand axis, conditional marks and annotations. */
export declare function buildSeriesChart(spec: Record<string, any>, rows: Record<string, any>[], env: { theme: Record<string, any>; fmt: ((a0: any) => string); xfmt: ((a0: any) => string) }): BuiltChart;
/** Scatter and bubble: two value axes, a series per colour member, a size field scaled by area for bubbles. */
export declare function buildScatter(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): BuiltChart;
/** Histogram: the values of a field in equal bins (a value axis, so lines at a value, VaR's for one, sit where they belong), with the tail beyond a value in its own tone. */
export declare function buildHistogram(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): BuiltChart;
/** Waterfall: each step's change from the one before, as floating bars, with totals (the first, the last, or rows marked by a field) drawn from zero; increases and decreases in their tones. */
export declare function buildWaterfall(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): BuiltChart;
/** Box plot: the five figures of a field's values per category (whiskers at 1.5 IQR) and the values beyond them as points. Or the server's figures as they are (spec.boxes names the fields of low, q1, median, q3, high and n in one row per category). */
export declare function buildBoxplot(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): BuiltChart;
/** Heatmap: a value at each (x, y) pair of categories, coloured on a sequential or diverging scale (diverging is centred on mid, 0 by default), with the legend's scale under it; or coloured by a category (value.type 'category': a tone each, the legend's keys); with annotation tracks on either axis (drishti_chart-tracks.js). */
export declare function buildHeatmap(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): BuiltChart;
/** A heatmap's overview strip: a window over its columns (the heatmap and every x track move together) with a slider under it, for a wide matrix on a narrow screen. spec.zoom: true, or {window: [first, last]} (column indexes). */
export declare function overviewStrip(option: Record<string, any>, spec: Record<string, any>, xs: string[], th: Record<string, any>): void;
/** Candlestick: open, close, low and high of each date, up in the good tone and down in the bad one. */
export declare function buildCandlestick(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): BuiltChart;
/** Layers: several cartesian specs over the same axes (a strip of dots with a tick at each median; bars with a line), the data and the encodings a layer leaves out taken from the spec around it, categories the union of every layer's. */
export declare function buildLayers(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>, kindOf: ((a0: string) => Record<string, any> | null), rowsOfSpec: ((a0: Record<string, any>) => Record<string, any>[])): BuiltChart;
/** Registers the kinds of this module (the library's entry calls it once). */
export declare function registerAxisKinds(): void;
/** The values of a track by member: its values, or its field read from the first row of each member. */
export declare function trackValues(t: HeatTrack, rows: Record<string, any>[], keyField: string, keys: string[]): any[];
/** How a track's (or category cells') values are coloured: a function of a value to its colour, and the legend's keys for a category. */
export declare function trackColour(t: HeatTrack, vals: any[], th: Record<string, any>): { colour: ((a0: any) => string | null); category: boolean; keys: { name: string; colour: string; style: string }[] };
/** Category cells: the heatmap's cells coloured by a category (spec.value.type 'category') rather than a scale. */
export declare function categoryCells(spec: Record<string, any>, rows: Record<string, any>[], th: Record<string, any>): { colour: ((a0: any) => string | null); keys: { name: string; colour: string; style: string }[]; codes: string[] };
/** Adds a heatmap's tracks to its option: the heatmap's grid keeps index 0 (its axes too, so a selection's outline lands on it), and each track is a grid of its own on the same members, sharing the heatmap's left and right edges (x) or top and bottom (y). The heatmap's grid is laid out with room for them; the data table gains a column (x: a row) per track. Changes option and table in place. */
export declare function addTracks(option: Record<string, any>, spec: Record<string, any>, rows: Record<string, any>[], axes: { xs: string[]; ys: string[]; xf: string; yf: string }, env: Record<string, any>, table: { columns: any[]; rows: any[] }): { name: string; colour: string; style: string }[];
/** The segment a value falls in (by from and to, the segments in order), or -1. */
export declare function segmentOf(segs: { from: number; to: number }[], v: number): number;
/** Adds a scatter's segments, top labels and surface to its option (in place); the first series carries the bands. */
export declare function scatterOverlays(option: Record<string, any>, spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): { name: string; colour: string; style: string }[];
/** The frames of a field: the values given, or the field's distinct values (numbers ascending, else text order). */
export declare function frameValues(rows: Record<string, any>[], frames: ChartFrames): any[];
/** The rows drawn at a frame: the frame's own (mode only) or every frame's up to it (mode upto). */
export declare function frameRows(rows: Record<string, any>[], frames: ChartFrames, values: any[], index: number): Record<string, any>[];
/** Whether the person asked for reduced motion (Play is then not offered). */
export declare function reducedMotion(win?: Window): boolean;
/** The frames' bar in a chart's card: Play (or Pause), the slider and the frame's words. It tells its owner the index chosen. */
export declare class FrameBar {
  constructor(doc: Document, onFrame: ((a0: number, a1: { playing: boolean }) => void));
  /** Sets the frames (a new spec or new rows); keeps the frame shown when it is still there. */
  set(frames: ChartFrames, values: any[]): number;
  /** Shows a frame by its index (clamped). */
  go(i: number): void;
  /** Plays the frames from the one shown (from the first when the last is shown), one each interval, and stops at the last. */
  play(): boolean;
  /** Stops playing. */
  stop(): void;
  [member: string]: any;
}
/** A mark's figure in words, by its series type (a bar's value, a box's five figures, a bin's range and count, a flow's value). */
export declare function valueText(p: Record<string, any>, fmt: ((a0: any) => string)): string;
/** The tooltip: a heading (the axis value or the mark's name) and one line per series with its swatch; an element, built with the DOM. */
export declare function tooltipElement(doc: Document, params: (Record<string, any> | Record<string, any>[]), o: { fmt: ((a0: any) => string); xfmt: ((a0: any) => string); names: ((a0: Record<string, any>) => string) }): HTMLElement;
/** The data table: a caption (the chart's description), the columns' headings and every row formatted as on the chart; the first column is the row's heading. */
export declare function dataTable(doc: Document, table: { columns: { header: string; format: any }[]; rows: any[][] }, caption: string, o?: { limit: number }): HTMLElement;
/** The legend's entries: buttons that hide and show their series (aria-pressed), or plain keys where the entries are not series. */
export declare function legendElement(doc: Document, entries: { name: string; colour: string; style: string }[], o: { toggles: boolean; hidden: Set<string>; onToggle: ((a0: string) => void) }): HTMLElement;
/** Marks the selected rows' marks: an outline over each (a cartesian chart), or the slices selected (a pie). Rows are matched by id. */
export declare function markSelection(option: Record<string, any>, ids: Set<string>, th: Record<string, any>): number;
/** The overview window of a cartesian chart: an 'inside' zoom on the wheel and a slider with the series' shape under the chart (the card adds drag-to-zoom: dragBrush). A window of indexes ([150, 250]) or values. */
export declare function addZoom(option: Record<string, any>, spec: Record<string, any>, built: Record<string, any>, th: Record<string, any>): boolean;
/** Drag-to-zoom on a chart's plot: a drag across draws a band and zooms the x axis to it when the mouse is let go (a click, with no drag, stays a click on a mark). */
export declare function dragBrush(engine: Record<string, any>, active: (() => boolean), colour: string): void;
/** A drag on the grid that picks a range of the axis (linked brushing): a band while it moves, onBrush(from, to) with the axis's own values at the end; the band stays until the returned function clears it. */
export declare function rangeBrush(engine: Record<string, any>, active: (() => boolean), colour: string, onBrush: ((a0: any, a1: any) => void), axis?: ('x' | 'y')): (() => void);
/** The rectangle brush: a drag on a plot draws a rectangle and, when the mouse is let go, gives the values of both axes at its corners, lower first (a click, with no drag, stays a click on a mark). The rectangle stays until the next drag or the clear function. */
export declare function rectBrush(engine: Record<string, any>, active: (() => boolean), look: { fill: string; stroke: string }, onBrush: ((a0: { x: number[]; y: number[] }) => void)): (() => void);
/** The marks of an option inside a rectangle of axis values: the row ids of every point of the first grid whose x and y fall in it. */
export declare function idsInBox(option: Record<string, any>, box: { x: number[]; y: number[] }): string[];
/** The chart as SVG text, drawn off screen by the engine's server-side renderer at the card's size (the export's SVG). */
export declare function svgOf(E: Record<string, any>, option: Record<string, any>, width: number, height: number): string;
/** The studio mode's frame around a Chart: the kind rail, the table under the chart, the spec and its options. */
export declare class Studio {
  constructor(chart: Record<string, any>);
  /** Draws the rail, the options and the spec for what the chart shows now. */
  update(built: Record<string, any>): void;
  /** Leaves the studio (the chart goes back to a card). */
  destroy(): void;
  [member: string]: any;
}
/** The kinds a table is offered as. */
export declare const TABLE_CHART_KINDS: readonly string[];
/** The most series drawn by default. */
export declare const TABLE_CHART_SERIES: number;
/** A table's fields and rows as values: each column's type from its cells, numbers read from their text. */
export declare function tableChartData(table: { columns: string[]; rows: any[][] }): { fields: ({ name: string; type: ('number' | 'date' | 'text') })[]; rows: Record<string, any>[] };
/** The chart spec of a table and the reader's choice: what goes across (x), the series, the kind. Left out: the smart default. */
export declare function tableChartSpec(table: { columns: string[]; rows: any[][]; title: string }, choice?: { kind: string; x: string; series: string[] }): { spec: Record<string, any>; fields: Record<string, any>[]; choice: { kind: string; x: string; series: string[] } };
/** A table opened as a chart: the dialog, its settings and drishti-chart's card. new TableChart(root, table, options).open(). */
export declare class TableChart {
  constructor(root: (Element | ShadowRoot), table: { columns: string[]; rows: any[][]; title: string }, o?: { opener: HTMLElement; chart: Record<string, any>; choice: Record<string, any>; onClose: (() => void) });
  /** Shows the dialog with the chart drawn. */
  open(): Promise<TableChart>;
  /** Draws another choice (kind, x, series). */
  choose(choice: { kind: string; x: string; series: string[] }): Promise<void>;
  /** Closes the dialog (the focus goes back to the opener). */
  shut(): void;
  [member: string]: any;
}
/** Opens a table as a chart in a dialog inside root. */
export declare function openTableChart(root: (Element | ShadowRoot), table: { columns: string[]; rows: any[][]; title: string }, o?: Record<string, any>): TableChart;
/** Every event a chart emits (on chart.events and as DOM events drishti:<kebab-name> on its element). */
export declare const CHART_EVENTS: readonly string[];
/** The modes of a chart: card (the default) and studio . */
export declare const CHART_MODES: readonly string[];
/** A chart: the spec drawn in its card (or studio), with its tools, Explain, selection, export and live data. */
export declare class Chart extends ChartIO {
  constructor(el: HTMLElement, spec: Record<string, any>, o?: ChartOptions);
  /** Replaces the spec (the studio's kind rail does; a page may too) and draws it. */
  setSpec(spec: Record<string, any>, o?: { draw: boolean }): Promise<void>;
  /** Draws the chart again from its rows (after a theme, density, data or selection change; live updates come here throttled). */
  draw(): Promise<void> | void;
  /** Sets the notices under the title: [{id, text, tone}] (tone ok is good). The slot is a polite live region: a notice is read once, when its id first appears or its words change, and a list set again unchanged touches nothing. */
  setNotices(list: ({ id: string; text: string; tone: string | null })[]): void;
  /** Emits an event on chart.events and as a DOM event drishti:<kebab-name> on the element. */
  emit(name: string, detail?: Record<string, any>): void;
  /** Clears the rectangle brush's rectangle and the selection it made. */
  clearBrush(): void;
  /** Shows a frame: by its value (a round, a date) or, given a number that is no frame's value, by its index. */
  setFrame(v: any): boolean;
  /** The frame shown: its value and index (null when the spec has no frames). */
  frame(): { value: any; index: number; of: number } | null;
  /** Plays the frames (Play's own action): false when the spec has none or the person asked for reduced motion. */
  play(): boolean;
  /** Stops playing the frames. */
  pause(): void;
  /** The context of a mark, as the Explain hook gets it. */
  markContext(p: Record<string, any>): Record<string, any>;
  /** Selects rows by id: their marks are outlined; tells the linked grid (unless silent). */
  setSelection(ids: string[], o?: { silent: boolean }): void;
  /** The ids selected. */
  selection(): string[];
  /** Explains a mark through the hook, in the side sheet (the grid's drawing of an ExplainResult). */
  explain(ctx: Record<string, any>): Promise<any>;
  /** Shows or hides the data table (the accessible alternative) in place of the drawing. */
  toggleTable(open?: boolean): void;
  /** Hides or shows a series (a legend entry). */
  toggleSeries(name: string): void;
  /** Switches the mode: card or studio . */
  setMode(mode: ('card' | 'studio')): void;
  /** Switches a map's mode: ranking or table ; nothing for other kinds. */
  setMapMode(mode: ('ranking' | 'table')): void;
  /** Switches the density: comfortable, compact or terminal (the grid's three). */
  setDensity(d: ('comfortable' | 'compact' | 'terminal')): void;
  /** Stops the chart: the engine, the observers, the link. */
  destroy(): void;
  [member: string]: any;
}
/** A chart's export and live data; every member works on Chart's own fields. */
export declare class ChartIO {
  /** The chart as a picture, not downloaded: a PNG at twice the pixels (a data URL) or an SVG drawn off screen (its text), with what a reader needs beside it (the title, the one-line summary, the data's date). Export uses it; so does Explain's snapshot attachment. */
  snapshot(what?: ('png' | 'svg')): { what: string; data: string; file: string; type: string; title: string; summary: string; asOf: string | null };
  /** Exports the chart: a PNG at twice the pixels, an SVG drawn off screen, the data as CSV, or the spec (copied, and handed back). */
  export(what: ('png' | 'svg' | 'csv' | 'spec')): string;
  /** Applies a transaction by row id (the spec's id field): rows added, updated (merged) and removed; drawn again, throttled. */
  apply(tx: { add: Record<string, any>[]; update: Record<string, any>[]; remove: ((string | Record<string, any>))[] }): { added: number; updated: number; removed: number };
  /** Appends rows (a feed's new points), drawn again throttled; the spec's live.keep caps how many stay. */
  append(rows: Record<string, any>[]): void;
  /** Replaces every row. */
  replace(rows: Record<string, any>[]): void;
  /** Shows the crosshair and the tooltip at a row (a page's selected row followed by the chart); it comes back there after a resize. */
  pointAt(index: number): void;
  [member: string]: any;
}
/** A bullet bar as SVG. */
export declare function bullet(doc: Document, o: import('../drishti-visual/drishti-visual').BulletOptions): SVGElement;
/** The scale a bullet is drawn on: its start, its end, and a function from a figure to a place 0..100 along the bar. */
export declare function bulletScale(o: import('../drishti-visual/drishti-visual').BulletOptions): { min: number; max: number; at: ((a0: number) => number) };
/** The words of a bullet for a screen reader and the title ("VaR 99% 1d: 82 of a limit of 100, 82% used"). */
export declare function bulletSummary(o: import('../drishti-visual/drishti-visual').BulletOptions): string;
/** A colour scale: colour(v) for a figure, the domain it covers and a legend element. */
export declare function colourScale(o: ScaleOptions): { type: string; lo: number; hi: number; mid: number | null; colour: ((a0: number) => string); legend: ((a0: Document) => SVGElement) };
/** Links the crosshair (and tooltip) of charts: pointing at a place on one shows it in all. */
export declare function linkCrosshair(charts: Chart[], E?: Record<string, any>): (() => void);
/** One chart per member of a field (small multiples): the spec's rows split by the field, each panel titled with the member, the same y scale in all (so they compare), the crosshair linked. The panels sit in a grid of columns that wraps on a phone. */
export declare function facets(host: HTMLElement, spec: Record<string, any>, by: string, o?: FacetOptions): { charts: Chart[]; members: string[]; ready: Promise<void>; destroy: (() => void) };
/** The topic of a linked selection channel: 'ui.selection.<channel>'. Its payload is {channel, ids, source}. */
export declare function selectionTopic(channel: string): string;
/** The topic of a filter channel: 'ui.filter.<channel>' (default channel 'default'). Its payload is {source, model, quickFilter}. */
export declare function filterTopic(channel?: string): string;
/** Links a drishti-grid (the Grid, the element's grid, or its GridModel) to a selection channel: its row selection is published, and a selection published by a chart selects the grid's rows. */
export declare function linkGrid(grid: Record<string, any>, o: { channel: string; bus: Record<string, any> }): (() => void);
/** Publishes a selection on a channel (a page's own control, a test). */
export declare function publishSelection(channel: string, ids: string[], o?: { bus: Record<string, any>; source: any }): void;
/** The element's tag name. */
export declare const CHART_ELEMENT: string;
/** Defines <drishti-chart> in a registry (once; the bundle does it when it loads in a page). */
export declare function defineChartElement(registry?: CustomElementRegistry, win?: Window): boolean;
/** A chart in a host element: a <drishti-chart> made there once (the host's content replaced), its spec set, and set again on the next call. What a page that draws a spec it was given (a report visual, a Python answer) calls instead of building a chart itself. */
export declare function chartIn(host: HTMLElement, spec: Record<string, any>, o?: Record<string, any>): Record<string, any>;
/** Starts drishti-chart-core in a page (the bundle calls it when it loads; nothing happens without a document): defines <drishti-chart>. */
export declare function install(root: Window): void;

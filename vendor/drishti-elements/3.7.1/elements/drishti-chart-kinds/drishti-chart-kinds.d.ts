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
/* drishti-chart-kinds 3.7.1: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** Pie and donut: a value per category (summed), the largest first unless the spec keeps its order; small slices beyond top folded into "Other". */
export declare function buildPie(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Gauge: one figure against its range, with bands in tones (a limit's green, amber and red). */
export declare function buildGauge(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Treemap: a value nested by levels of fields (desk, then book), each top-level member in its palette colour. */
export declare function buildTreemap(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Sankey: flows from a source to a target with a value (the links summed), nodes in palette colours. */
export declare function buildSankey(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Registers the kinds of this module (the library's entry calls it once). */
export declare function registerOtherKinds(): void;
/** Lollipop: a stem and a head at each position; the head's colour a category or a number. */
export declare function buildLollipop(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** A 3D trace: points joined in order, coloured by a figure; flat (x against y) where three dimensions cannot be drawn. */
export declare function buildTrace3d(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Segmented scatter: one long axis of named segments, threshold lines, the points past the first threshold in its tone, top labels. */
export declare function buildSegmented(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Matrix: category cells in the given order of rows and columns, every column kept, tracks, the overview strip past 150 columns. */
export declare function buildMatrix(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Whether three dimensions can be drawn here: ECharts GL loaded and WebGL on. */
export declare function canDraw3d(root?: Record<string, any>): boolean;
/** Loads the vendored ECharts GL once (vendor/echarts-gl/); resolves either way (a trace3d is drawn flat without it). */
export declare function ensure3d(): Promise<boolean>;
/** Registers lollipop, trace3d, segmented and matrix. */
export declare function registerSequenceKinds(): void;
/** A Gaussian kernel density estimate of numbers on a grid of points (Silverman's rule of thumb for the bandwidth unless given). */
export declare function kernelDensity(values: number[], o?: { points: number; bandwidth: number; extent: number[] }): { x: number; d: number }[];
/** Days a tenor label stands for (ON, 1W, 3M, 10Y, a bare number of days) so a curve's points sit in order; unknown labels go last. */
export declare function tenorDays(label: string): number;
/** Radar: one polygon per series over the members of an axes field (the profile of a desk over risk classes). */
export declare function buildRadar(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Violin: the density of a value per category, mirrored about the category's centre. */
export declare function buildViolin(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Ridgeline: the densities of a value per category stacked, one row each, overlapping slightly. */
export declare function buildRidgeline(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Curve (term structure): points ordered by tenor (ON, 1W, 3M, 2Y ...), one line per curve (a date, a scenario) to compare. */
export declare function buildCurve(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Density: counts in bins as squares or hexagons on two value axes, in a sequential scale. The bins are the server's (x, y the bin centres, value the count); this draws them and never bins the points. */
export declare function buildDensity(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;
/** Registers the kinds of this module (the library's entry calls it once). */
export declare function registerDistributionKinds(): void;
/** Calendar: a value per date. */
export declare function buildCalendar(spec: Record<string, any>, rows: Record<string, any>[], env: Record<string, any>): import('../drishti-chart-core/drishti-chart-core').BuiltChart;

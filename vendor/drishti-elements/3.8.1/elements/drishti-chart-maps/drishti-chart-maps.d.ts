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
/* drishti-chart-maps 3.8.1: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The metrics a map offers (its picker): the spec's metrics, or its value alone. */
export declare function mapMetrics(spec: Record<string, any>): { field: string; title: string; format: any }[];
/** Each place's value on a level: the rows matched to places (by the place field: an ISO code or a name) and summed per place; places without a figure keep null (no data); rows that match no place are counted. */
export declare function placeValues(spec: Record<string, any>, rows: Record<string, any>[], geo: import('../drishti-maps/drishti-maps').RegionGeo, metric: { field: string }): { places: ({ code: string; name: string; point: boolean; v: number | null; r: number[]; ids: string[] })[]; unmatched: number };
/** The choropleth's scale: quantile classes (each with its range, colour and count of places, and the no-data count) or a continuous ramp; colourOf gives a value's colour, classOf its class. */
export declare function mapScale(places: ({ v: number | null })[], th: Record<string, any>, scale?: { type: ('quantile' | 'continuous'); classes: number }): { type: string; classes: { from: number; to: number; colour: string; count: number }[]; nodata: number; min: number | null; max: number | null; colourOf: ((a0: number | null) => string | null); classOf: ((a0: number | null) => number) };
/** The top places by value (largest first), with their share of the level's total. */
export declare function ranking(places: ({ code: string; name: string; v: number | null })[], n?: number): { code: string; name: string; v: number; share: number; rank: number }[];
/** The map as the engine draws it, with what the view shows around it. */
export declare function buildMap(spec: Record<string, any>, rows: Record<string, any>[], geo: import('../drishti-maps/drishti-maps').RegionGeo, env: { theme: Record<string, any>; mapName: string; metric: Record<string, any>; highlight: number | null; selected: string[]; hatch: any; width: number; height: number }): Record<string, any>;
/** Registers the map kind: its build needs the shapes, so the view draws it (drishti_map-view.js); the registry lists it for the studio and the spec's checks. */
export declare function registerMapKind(): void;
/** A map's modes: ranking (the default) and table . */
export declare const MAP_MODES: readonly string[];
/** The shared loader of a maps folder (one per folder in a page: every map of the page shares its cache). */
export declare function geoLoader(base: string, fetchJson?: ((a0: string) => Promise<Record<string, any>>)): Record<string, any>;
/** The map's view inside a Chart: the level, its shapes and rows, the legend, ranking, table, breadcrumb and drill. */
export declare class MapView {
  constructor(chart: Record<string, any>);
  /** Attaches to the card again (after the chart's mode changed): the breadcrumb, the metric picker, the side column or the table, events. */
  remount(): MapView;
  /** The metric shown (the picker's). */
  metric(): Record<string, any>;
  /** Loads the spec's level (the world, or a country's regions) and draws it. */
  load(): Promise<void>;
  /** Opens a country's first-level regions (loaded once, then from the cache). */
  drill(iso3: string): Promise<void>;
  /** A short message at the card's foot (a drill's regions loaded, a country without a regions file). */
  say(text: string): void;
  /** Back to the world. */
  back(): Promise<void>;
  /** Opens a place one level down: a continent its sub-regions, a sub-region its countries, a country its first-level regions. */
  activate(code: string): Promise<void> | null;
  /** Draws the level: the map, the legend, the ranking or the table, the breadcrumb and the status line. */
  draw(): void;
  /** Selects a place: its figure in the side column or card, its rows to a linked grid. */
  pick(code: string, o?: { explain: boolean }): void;
  /** Switches the mode: ranking or table . */
  setMode(mode: ('ranking' | 'table')): void;
  /** The table of places (the CSV export). */
  table(): { columns: Record<string, any>[]; rows: any[][] };
  /** What the SVG export changes: the hatching (a canvas pattern) drawn as the plain no-data colour. */
  svgOption(): Record<string, any>;
  [member: string]: any;
}

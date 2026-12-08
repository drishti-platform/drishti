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
/* drishti-chart 3.7.1, its part 'geo' (drishti_chart-geohelper.js): TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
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
export interface RegionGeo {
  level: string;
  projection: string;
  project: ((a0: number, a1: number) => number[]);
  shapes: Record<string, any>[];
  points: { code: string; name: string; xy: number[] }[];
  by: { code: Record<string, any>; name: Record<string, any>; short: Record<string, any> };
  list: { code: string; name: string; point: boolean }[];
  fit: number[];
  all: number[];
  frames: { code: string; box: number[]; k: number; dx: number; dy: number }[];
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
export interface PanelChartsOptions {
  engine: (() => Promise<Record<string, any>>);
  gl?: (() => Promise<void>);
  geo?: (() => Promise<Record<string, any>>);
  graph?: (() => Promise<Record<string, any>>);
  onLink?: ((a0: Record<string, any>, a1: HTMLElement) => void);
  onPoint?: ((a0: Record<string, any>, a1: HTMLElement) => void);
  onPlaces?: ((a0: HTMLElement, a1: { name: string; link: Record<string, any>; text: string }[], a2: string) => void);
  selector?: string;
  specOf?: ((a0: HTMLElement) => { kind: string; data: Record<string, any> } | null);
  tokensFrom?: (() => Element);
  attr?: string;
  relayout?: boolean;
}
/** The host's adapter: how the report's page reads, formats and colours what a chart draws. */
export interface ReportEnv {
  t: Record<string, string>;
  palette: string[];
  fmt: ((a0: any, a1: string, a2: boolean) => string);
  compact: ((a0: number) => string);
  numFmt: ((a0: string) => string);
  styler?: ((a0: Record<string, any>) => ({ point: ((a0: string, a1: any, a2: any[]) => (string | null)) } | null));
  label?: ((a0: string) => string);
  selected?: { visual: string; values: any[] };
  interactive?: boolean;
  update?: boolean;
  rolling?: Record<string, Record<string, any>>;
  rollingKey?: string;
}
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
  samples?: Record<string, Record<string, any>>;
  mapMode?: ('ranking' | 'table');
  download?: ((a0: string, a1: (string | Blob), a2: string) => void);
  height?: number;
  asOf?: string;
  notices?: ({ id: string; text: string; tone: string | null })[];
}
export interface GeoHelperOptions {
  base?: string;
  fetchJson?: ((a0: string) => Promise<Record<string, any>>);
  engine?: (Record<string, any> | (() => Record<string, any>));
}
export interface GeoHelper {
  world: (() => Promise<Record<string, any>>);
  region: ((a0: string) => Promise<Record<string, any>>);
  find: ((a0: Record<string, any>, a1: any) => { iso3: string; iso2: string | null; name: string } | null);
  place: ((a0: Record<string, any>, a1: any) => { code: string; name: string } | null);
  project: ((a0: Record<string, any>, a1: number, a2: number) => number[]);
  bounds: ((a0: Record<string, any>) => { fit: number[]; all: number[] });
  option: ((a0: Record<string, any>) => Record<string, any>);
  codeOf: ((a0: Record<string, any>) => string | null);
  loads: string[];
  base: string;
}
export interface GeoMapConfig {
  level: ('world' | 'region');
  geo: Record<string, any>;
  t?: Record<string, string>;
  items?: ({ code: string; value: number | null; text: string | null })[];
  highlight?: string[];
  clickable?: string[] | null;
  linked?: boolean;
  selected?: string[];
  bubbles?: { code: string; lon: number; lat: number; value: number; name: string; text: string }[];
  legend?: string;
  unit?: string;
  numText?: ((a0: number) => string);
  openText?: string;
  closedText?: string;
  width?: number;
  height?: number;
}
/** The Equal Earth projection (Šavrič, Patterson and Jenny, 2018): equal area, the world's shapes kept pleasant. */
export declare function equalEarth(lon: number, lat: number): number[];
/** An Albers equal-area conic projection with two standard parallels. */
export declare function albers(o: { p1: number; p2: number; p0: number; l0: number }): ((a0: number, a1: number) => number[]);
/** A plate carrée scaled at a latitude (for a country where a conic does not fit). */
export declare function plateCarree(midLat: number, l0: number): ((a0: number, a1: number) => number[]);
/** A projected copy of a GeoJSON geometry (Polygon, MultiPolygon, Point). */
export declare function projectGeometry(g: Record<string, any>, fn: ((a0: number, a1: number) => number[])): Record<string, any>;
/** The extent a country's map is fitted to (lon/lat): its rings near the area-weighted centre, so far-away parts (France's overseas regions) do not shrink the mainland; they stay on the map, reachable by panning. */
export declare function coreExtent(features: Record<string, any>[]): { lon0: number; lat0: number; lat1: number; lonMin: number; lonMax: number };
/** The projection of a country's regions: Albers for the United States and Canada (Statistics Canada's parallels), a conic fitted to the country's core extent otherwise, a scaled plate carrée where a conic cannot fit (the parallels on both sides of the equator). */
export declare function countryProjection(iso3: string, features: Record<string, any>[]): { name: string; project: ((a0: number, a1: number) => number[]); extent: Record<string, any> };
/** The insets of the United States: Alaska and Hawaii, each in its own Albers, scaled and set under the lower 48's south-west; area is the lon/lat box ([west, south, east, north]) whose points are drawn in the inset (a point given by its longitude and latitude). */
export declare const US_INSETS: any;
/** A country's regions projected: polygons named by their ISO 3166-2 code (so the engine's map matches data by code), the small ones as points, the extent to fit, and for the United States Alaska and Hawaii moved into insets with their frames. */
export declare function prepareRegions(geo: Record<string, any>): RegionGeo;
/** The world projected (Equal Earth): countries named by ISO alpha-3, the small ones (world-points.json) as points. */
export declare function prepareWorld(geo: Record<string, any>, pts?: { iso3: string; iso2: string; name: string; lon: number; lat: number }[]): RegionGeo;
/** The place a code or name means on a level: an ISO alpha-3 or alpha-2 country, an ISO 3166-2 region ("US-CA"), a region's code without its country ("CA" on the United States' map) or an English name; null when the map has no such place. */
export declare function findPlace(geo: RegionGeo, code: any): { code: string; name: string } | null;
/** A longitude and latitude on a level's map ([x, y] projected): the level's projection, or for the United States a point in Alaska or Hawaii placed in its inset, as the state's shape is. */
export declare function locate(geo: RegionGeo, lon: number, lat: number): number[];
/** A loader of the shapes: the world once, each country's regions the first time they are asked, cached for the session (a failed load is forgotten, so it can be asked again). */
export declare function createGeoLoader(o: { base: string; fetchJson: ((a0: string) => Promise<Record<string, any>>) }): { world: (() => Promise<RegionGeo>); regions: ((a0: string) => Promise<RegionGeo>); regionLevel: ((a0: string) => Promise<RegionGeo>); hasRegions: ((a0: string) => boolean); loads: string[] };
/** A copy of a geometry whose rings cross the antimeridian (a ring spanning more than 180 degrees of longitude, as Fiji's and Russia's do at 1:110m) held on the side most of the ring is on, so no ring draws a line across the whole map. */
export declare function holdAntimeridian(g: Record<string, any>): Record<string, any>;
/** The view that shows a level's fit box in a drawing of a size: the centre and zoom of the map, whose unzoomed view is the box of everything drawn fitted to the drawing (the aspect kept). */
export declare function fitView(geo: RegionGeo, width?: number, height?: number): { center: number[]; zoom: number };
/** The one grouping of countries (ISO alpha-3) into sub-regions and continents, from Natural Earth (public domain): codes CT-<ABC> and SR-<NAME>. */
export declare const WORLD_REGIONS: { continents: Record<string, string>; subregions: Record<string, { name: string; continent: string; countries: string[] }>; byCountry: Record<string, string> };
/** The level names the map starts at: the world's countries, or its continents. */
export declare const REGION_START_LEVELS: readonly string[];
/** Whether a level string is one of the region levels (continents, a continent's code CT-…, a sub-region's code SR-…). */
export declare function isRegionLevel(level: string): boolean;
/** A country's region: its sub-region and continent (code and name), or null when the table does not list it. */
export declare function regionOf(iso3: string): { subregion: { code: string; name: string }; continent: { code: string; name: string } } | null;
/** The name of a region by its code (a continent's or a sub-region's), else the code. */
export declare function regionName(code: string): string;
/** The geography of a region level from the projected world: 'continents' (every continent as one place), 'CT-…' (that continent's sub-regions as places), 'SR-…' (that sub-region's countries, drawn as the world draws them). */
export declare function prepareRegionLevel(world: RegionGeo, level: string): RegionGeo;
/** The box of points [[x, y], ...]: [minX, minY, maxX, maxY]. */
export declare function bounds(pts: number[][]): number[];
/** The map helper of a maps folder: one per folder in a page (every map of the page shares its files and cache), unless fetchJson is given (a test's reader: a helper of its own). */
export declare function geoHelper(o?: GeoHelperOptions): GeoHelper;
/** A map helper of its own (geoHelper shares one per folder). */
export declare function createGeoHelper(o?: GeoHelperOptions): GeoHelper;
/** The ECharts option of a world or region map over the projected shapes (an identity projection: the helper projected them). */
export declare function buildGeoOption(cfg: GeoMapConfig, register: ((a0: Record<string, any>) => void)): Record<string, any>;

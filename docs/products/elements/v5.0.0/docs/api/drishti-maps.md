<!--
  Drishti Elements

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY.

  This file is the proprietary property of Ashutosh Sinha.
  Copying, use, modification or distribution of this file, via any medium,
  is not permitted except with the express prior written permission of the
  copyright holder.

  See the LICENSE file in the root of this repository.
-->

# drishti-maps

Geography with no chart: the projections (Equal Earth, Albers, a fitted conic), the world's continents and sub-regions, the loader of the vendored Natural Earth shapes (the world and every country's first-level regions, read on demand) and the map helper a view's map panels draw with

Bundle `elements/drishti-maps/drishti_maps.js`, global `Drishti.elements.maps`, declarations `elements/drishti-maps/drishti-maps.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 50,198 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-visual`](drishti-visual.md), [`drishti-chart-panels`](drishti-chart-panels.md) |

## drishti_chart-geo.js

### `equalEarth(lon, lat)`

The Equal Earth projection (Šavrič, Patterson and Jenny, 2018): equal area, the world's shapes kept pleasant.

| Parameter | Type | Meaning |
|---|---|---|
| `lon` | `number` | degrees |
| `lat` | `number` | degrees |

Returns `number[]`: [x, y] (y down).

### `albers(o)`

An Albers equal-area conic projection with two standard parallels.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{p1: number, p2: number, p0: number, l0: number}` | standard parallels, the origin's latitude and the central meridian |

Returns `function(number, number): number[]`: (lon, lat) to [x, y] (y down).

### `plateCarree(midLat, l0)`

A plate carrée scaled at a latitude (for a country where a conic does not fit).

| Parameter | Type | Meaning |
|---|---|---|
| `midLat` | `number` |  |
| `l0` | `number` | the central meridian |

Returns `function(number, number): number[]`.

### `projectGeometry(g, fn)`

A projected copy of a GeoJSON geometry (Polygon, MultiPolygon, Point).

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `Object` |  |
| `fn` | `function(number, number): number[]` |  |

Returns `Object`.

### `coreExtent(features)`

The extent a country's map is fitted to (lon/lat): its rings near the area-weighted centre, so far-away parts (France's overseas regions) do not shrink the mainland; they stay on the map, reachable by panning.

| Parameter | Type | Meaning |
|---|---|---|
| `features` | `Object[]` | GeoJSON features (polygons; points ignored) |

Returns `{lon0: number, lat0: number, lat1: number, lonMin: number, lonMax: number}`.

### `countryProjection(iso3, features)`

The projection of a country's regions: Albers for the United States and Canada (Statistics Canada's parallels), a conic fitted to the country's core extent otherwise, a scaled plate carrée where a conic cannot fit (the parallels on both sides of the equator).

| Parameter | Type | Meaning |
|---|---|---|
| `iso3` | `string` |  |
| `features` | `Object[]` |  |

Returns `{name: string, project: function(number, number): number[], extent: Object}`.

### `US_INSETS`

The insets of the United States: Alaska and Hawaii, each in its own Albers, scaled and set under the lower 48's south-west; area is the lon/lat box ([west, south, east, north]) whose points are drawn in the inset (a point given by its longitude and latitude).

### `prepareRegions(geo)`

A country's regions projected: polygons named by their ISO 3166-2 code (so the engine's map matches data by code), the small ones as points, the extent to fit, and for the United States Alaska and Hawaii moved into insets with their frames.

| Parameter | Type | Meaning |
|---|---|---|
| `geo` | `Object` | regions/&lt;ISO3&gt;.json |

Returns `RegionGeo`.

### `prepareWorld(geo, pts)`

The world projected (Equal Earth): countries named by ISO alpha-3, the small ones (world-points.json) as points.

| Parameter | Type | Meaning |
|---|---|---|
| `geo` | `Object` | world-countries.json |
| `[pts]` | `Array&lt;{iso3: string, iso2: string, name: string, lon: number, lat: number}&gt;` | world-points.json |

Returns `RegionGeo`.

### `findPlace(geo, code)`

The place a code or name means on a level: an ISO alpha-3 or alpha-2 country, an ISO 3166-2 region ("US-CA"), a region's code without its country ("CA" on the United States' map) or an English name; null when the map has no such place.

| Parameter | Type | Meaning |
|---|---|---|
| `geo` | `RegionGeo` |  |
| `code` | `*` |  |

Returns `?{code: string, name: string}`.

### `locate(geo, lon, lat)`

A longitude and latitude on a level's map ([x, y] projected): the level's projection, or for the United States a point in Alaska or Hawaii placed in its inset, as the state's shape is.

| Parameter | Type | Meaning |
|---|---|---|
| `geo` | `RegionGeo` |  |
| `lon` | `number` |  |
| `lat` | `number` |  |

Returns `number[]`.

### `createGeoLoader(o)`

A loader of the shapes: the world once, each country's regions the first time they are asked, cached for the session (a failed load is forgotten, so it can be asked again).

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{base: string, fetchJson: function(string): Promise&lt;Object&gt;}` | base: the maps folder, required ("/vendor/echarts/maps/"); fetchJson: how to read a file (default: fetch, same origin) |

Returns `{world: function(): Promise&lt;RegionGeo&gt;, regions: function(string): Promise&lt;RegionGeo&gt;, regionLevel: function(string): Promise&lt;RegionGeo&gt;, hasRegions: function(string): boolean, loads: string[]}`.

### `holdAntimeridian(g)`

A copy of a geometry whose rings cross the antimeridian (a ring spanning more than 180 degrees of longitude, as Fiji's and Russia's do at 1:110m) held on the side most of the ring is on, so no ring draws a line across the whole map.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `Object` |  |

Returns `Object`.

### `fitView(geo, width, height)`

The view that shows a level's fit box in a drawing of a size: the centre and zoom of the map, whose unzoomed view is the box of everything drawn fitted to the drawing (the aspect kept).

| Parameter | Type | Meaning |
|---|---|---|
| `geo` | `RegionGeo` |  |
| `[width=1]` | `number` | the drawing's width |
| `[height=1]` | `number` | the drawing's height |

Returns `{center: number[], zoom: number}`.

## drishti_world-regions.js

### `WORLD_REGIONS` : `{continents: Object&lt;string, string&gt;, subregions: Object&lt;string, {name: string, continent: string, countries: string[]}&gt;, byCountry: Object&lt;string, string&gt;}`

The one grouping of countries (ISO alpha-3) into sub-regions and continents, from Natural Earth (public domain): codes CT-&lt;ABC&gt; and SR-&lt;NAME&gt;.

## drishti_chart-regions.js

### `REGION_START_LEVELS`

The level names the map starts at: the world's countries, or its continents.

### `isRegionLevel(level)`

Whether a level string is one of the region levels (continents, a continent's code CT-…, a sub-region's code SR-…).

| Parameter | Type | Meaning |
|---|---|---|
| `level` | `string` |  |

Returns `boolean`.

### `regionOf(iso3)`

A country's region: its sub-region and continent (code and name), or null when the table does not list it.

| Parameter | Type | Meaning |
|---|---|---|
| `iso3` | `string` |  |

Returns `?{subregion: {code: string, name: string}, continent: {code: string, name: string}}`.

### `regionName(code)`

The name of a region by its code (a continent's or a sub-region's), else the code.

| Parameter | Type | Meaning |
|---|---|---|
| `code` | `string` |  |

Returns `string`.

### `prepareRegionLevel(world, level)`

The geography of a region level from the projected world: 'continents' (every continent as one place), 'CT-…' (that continent's sub-regions as places), 'SR-…' (that sub-region's countries, drawn as the world draws them).

| Parameter | Type | Meaning |
|---|---|---|
| `world` | `import('./drishti_chart-geo.js').RegionGeo` | prepareWorld's answer |
| `level` | `string` |  |

Returns `import('./drishti_chart-geo.js').RegionGeo`: with regionKind ('continents'\|'subregions'\|'countries'), title and trail (the levels above, to go back to).

### `bounds(pts)`

The box of points [[x, y], ...]: [minX, minY, maxX, maxY].

| Parameter | Type | Meaning |
|---|---|---|
| `pts` | `number[][]` |  |

Returns `number[]`.

## drishti_geohelper.js

### `geoHelper(o)`

The map helper of a maps folder: one per folder in a page (every map of the page shares its files and cache), unless fetchJson is given (a test's reader: a helper of its own).

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `GeoHelperOptions` |  |

Returns `GeoHelper`.

### `createGeoHelper(o)`

A map helper of its own (geoHelper shares one per folder).

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `GeoHelperOptions` |  |

Returns `GeoHelper`.

### `buildGeoOption(cfg, register)`

The ECharts option of a world or region map over the projected shapes (an identity projection: the helper projected them).

| Parameter | Type | Meaning |
|---|---|---|
| `cfg` | `GeoMapConfig` |  |
| `register` | `function(Object): void` | registers the level's shapes with the engine |

Returns `Object`.

## Types of drishti-maps

### `RegionGeo` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `level` | `string` | 'world' or the country's ISO alpha-3 |
| `projection` | `string` | equal-earth, albers-usa, albers-canada, albers-fitted or plate-carree |
| `project` | `function(number, number): number[]` | (lon, lat) to the map's projected [x, y] |
| `shapes` | `Object[]` | projected GeoJSON features named by place code |
| `points` | `Array&lt;{code: string, name: string, xy: number[]}&gt;` | the places drawn as points |
| `by` | `{code: Object, name: Object, short: Object}` | lookups (a country's iso3 and iso2 for the world) |
| `list` | `Array&lt;{code: string, name: string, point: boolean}&gt;` | every place |
| `fit` | `number[]` | [minX, minY, maxX, maxY] the view fits |
| `all` | `number[]` | [minX, minY, maxX, maxY] of everything drawn |
| `frames` | `Array&lt;{code: string, box: number[], k: number, dx: number, dy: number}&gt;` | inset frames (Alaska, Hawaii): the box drawn and the scale and offset that place the inset's own projection in it |

### `GeoHelperOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[base]` | `string` | the maps folder (default: drishti-core's static root + "vendor/echarts/maps/") |
| `[fetchJson]` | `function(string): Promise&lt;Object&gt;` | how to read a file (default: fetch, same origin) |
| `[engine]` | `(Object\|function(): Object)` | ECharts, or a function that gives it (default: the page's window.echarts when a map is drawn); the shapes are registered with it under drishti-geo-world and drishti-geo-&lt;ISO3&gt; |

### `GeoHelper` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `world` | `function(): Promise&lt;Object&gt;` | the world (a RegionGeo with by.iso3 and by.iso2 too) |
| `region` | `function(string): Promise&lt;Object&gt;` | one country's regions by ISO alpha-3 (a RegionGeo) |
| `find` | `function(Object, *): ?{iso3: string, iso2: ?string, name: string}` | a country of the world by code or name |
| `place` | `function(Object, *): ?{code: string, name: string}` | a place of a level by code, short code or name |
| `project` | `function(Object, number, number): number[]` | a longitude and latitude on the level's map |
| `bounds` | `function(Object): {fit: number[], all: number[]}` | the box the map fits and the box of everything drawn |
| `option` | `function(Object): Object` | the ECharts option of a map (see GeoMapConfig) |
| `codeOf` | `function(Object): ?string` | the place code of an ECharts click or hover on a map built by option() |
| `loads` | `string[]` | the files read so far (for a test) |
| `base` | `string` | the maps folder |

### `GeoMapConfig` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `level` | `('world'\|'region')` | the world's countries, or one country's regions |
| `geo` | `Object` | world() or region(iso3) |
| `[t]` | `Object&lt;string, string&gt;` | the theme's colours (panelTokens: ink, muted, border, surface, link, accent, pos, mono) |
| `[items]` | `Array&lt;{code: string, value: ?number, text: ?string}&gt;` | the figures that shade the places (a code, short code or name) |
| `[highlight]` | `string[]` | places drawn in the accent colour, with their names |
| `[clickable]` | `?string[]` | null: every place; else the places a click opens (the others say so on hover) |
| `[linked]` | `boolean` | whether clicking opens anything at all |
| `[selected]` | `string[]` | the places a cross-filter keeps (the others dimmed) |
| `[bubbles]` | `Array&lt;{code: string, lon: number, lat: number, value: number, name: string, text: string}&gt;` | a layer of circles sized by value, each at a place (code) or a longitude and latitude |
| `[legend]` | `string` | the title of the colour scale; unit: appended to a figure |
| `[unit]` | `string` | written after a figure in a hover text |
| `[numText]` | `function(number): string` | a figure as text (default panelCompact) |
| `[openText]` | `string` | the hover text of a place a click opens; closedText: of one it does not |
| `[closedText]` | `string` | the hover text of a place that a click does not open |
| `[width]` | `number` | the drawing's width and height in pixels (fit the map to it; default 800 by 400) |
| `[height]` | `number` | the drawing's height in pixels (default 400) |

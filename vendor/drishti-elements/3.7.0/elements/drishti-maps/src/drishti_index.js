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
/* drishti-maps: geography with no chart. The projections (Equal Earth for the world, Albers for the United States and Canada, a fitted conic elsewhere),
   the world's regions (continents and sub-regions), the loader of the vendored Natural Earth shapes (the world, then each country's first-level regions,
   read from the page's own server on demand and cached) and the map helper a view's map panels draw with (geoHelper). No tiles, no map service, no CDN. */
export { equalEarth, albers, plateCarree, projectGeometry, coreExtent, countryProjection, US_INSETS, prepareRegions, prepareWorld, findPlace, locate,
  createGeoLoader, holdAntimeridian, fitView } from './drishti_chart-geo.js';
export { WORLD_REGIONS } from './drishti_world-regions.js';
export { REGION_START_LEVELS, isRegionLevel, regionOf, regionName, prepareRegionLevel, bounds } from './drishti_chart-regions.js';
export { geoHelper, createGeoHelper, buildGeoOption } from './drishti_geohelper.js';

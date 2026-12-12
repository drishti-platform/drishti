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
/* drishti-chart-maps: the chart's map kind (a choropleth of the world, then a country's first-level regions) and its view inside a chart card (the ranking
   and table modes). It registers the kind with its view; drishti-chart-core asks the kind for the view and names nothing of this library. */
import { registerKind, kindOf } from '../../drishti-chart-core/src/drishti_index.js';
import { registerMapKind } from './drishti_chart-map.js';
import { MapView } from './drishti_map-view.js';

export { mapMetrics, placeValues, mapScale, ranking, buildMap, registerMapKind } from './drishti_chart-map.js';
export { MAP_MODES, geoLoader, MapView } from './drishti_map-view.js';

registerMapKind();
registerKind('map', Object.assign({}, kindOf('map'), { view: (chart) => new MapView(chart) }), { replace: true });   // the kind gains its view: the chart asks the kind for it

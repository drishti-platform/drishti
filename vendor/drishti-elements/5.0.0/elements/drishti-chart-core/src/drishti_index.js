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
/* drishti-chart-core: one engine-neutral chart spec over the vendored ECharts (Apache-2.0): the spec and its checks, the axis kinds (line, area,
   bar, scatter, bubble, histogram, waterfall, box plot, heatmap, candlestick, layers) and the map kind, heatmap tracks and category cells, a
   scatter's segments, top labels and surface, the rectangle brush and frames (a field stepped by a slider and Play), the theme and formats of
   drishti-core, Explain on any mark (the grid's hook), the data table, export, linked selection with drishti-grid and live updates; the card and
   studio modes and the map's ranking and table modes. The other kinds are drishti-chart-kinds, the painter's charts drishti-chart-panels,
   Vega-Lite drishti-chart-vega. A domain library registers its kinds (registerKind). */
import { registerAxisKinds, buildLayers } from './drishti_chart-kinds.js';
import { registerKind, kindOf } from './drishti_chart-spec.js';
import { rowsOf } from './drishti_chart-data.js';
import { defineChartElement } from './drishti_chart-element.js';

export { registerKind, kindOf, kindList, checkSpec, normalizeSpec, specText } from './drishti_chart-spec.js';
export { rowsOf, fieldOf, num, members, sumBy, bin, quantile, boxStats, quantileBreaks, classOf, compileCondition, conditionFields } from './drishti_chart-data.js';
export { CHART_DENSITIES, blend, alpha, chartTheme, toneColour, rampColour, formatterFor, textStyle, axisOf } from './drishti_chart-theme.js';
export { INTERVAL_CAP, boundsOf, boundsText, intervalSeries } from './drishti_chart-interval.js';
export { rowId, frame, xAxisOf, yAxisOf, heatScale, seriesDefs, annotationMarks, buildSeriesChart, buildScatter, buildHistogram, buildWaterfall, buildBoxplot, buildHeatmap, overviewStrip,
  buildCandlestick, buildLayers, registerAxisKinds } from './drishti_chart-kinds.js';
export { trackValues, trackColour, categoryCells, addTracks } from './drishti_chart-tracks.js';
export { segmentOf, scatterOverlays } from './drishti_chart-overlays.js';
export { frameValues, frameRows, reducedMotion, FrameBar } from './drishti_chart-frames.js';
export { valueText, tooltipElement, dataTable, legendElement, markSelection, addZoom, dragBrush, rangeBrush, rectBrush, idsInBox, svgOf } from './drishti_chart-parts.js';
export { Studio } from './drishti_chart-studio.js';
export { TABLE_CHART_KINDS, TABLE_CHART_SERIES, tableChartData, tableChartSpec, TableChart, openTableChart } from './drishti_chart-table.js';
export { CHART_EVENTS, CHART_MODES, Chart } from './drishti_chart-view.js';
export { ChartIO } from './drishti_chart-io.js';
export { bullet, bulletScale, bulletSummary } from '../../drishti-visual/src/drishti_index.js';
export { colourScale } from './drishti_chart-scale.js';
export { linkCrosshair, facets } from './drishti_chart-multiples.js';
export { selectionTopic, filterTopic, linkGrid, publishSelection } from '../../drishti-kernel/src/drishti_index.js';
export { CHART_ELEMENT, defineChartElement, chartIn } from './drishti_chart-element.js';

registerAxisKinds();
registerKind('layer', { label: 'layers', cartesian: true, build: (spec, rows, env) => buildLayers(spec, rows, env, kindOf, (l) => rowsOf(l.data)) });

/**
 * Starts drishti-chart-core in a page (the bundle calls it when it loads; nothing happens without a document): defines <drishti-chart>.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { if (root && root.document && root.customElements) { defineChartElement(root.customElements, root); } }

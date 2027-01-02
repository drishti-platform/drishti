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
/* drishti-chart-kinds: the other kinds of the chart, each registered with drishti-chart-core's registry: part-to-whole and flow (pie, donut,
   gauge, treemap, sankey), distribution (radar, violin, ridgeline, curve, density), sequence and generic (lollipop, the 3D trace, segmented,
   matrix) and the calendar heatmap. */
import { tx } from '../../drishti-kernel/src/drishti_index.js';
import { registerOtherKinds } from './drishti_chart-kinds2.js';
import { registerDistributionKinds } from './drishti_chart-kinds3.js';
import { registerSequenceKinds } from './drishti_chart-kinds4.js';
import { registerKind } from '../../drishti-chart-core/src/drishti_index.js';
import { buildCalendar } from './drishti_chart-calendar.js';

export { buildPie, buildGauge, buildTreemap, buildSankey, registerOtherKinds } from './drishti_chart-kinds2.js';
export { buildLollipop, buildTrace3d, buildSegmented, buildMatrix, canDraw3d, ensure3d, registerSequenceKinds } from './drishti_chart-kinds4.js';
export { kernelDensity, tenorDays, buildRadar, buildViolin, buildRidgeline, buildCurve, buildDensity, registerDistributionKinds } from './drishti_chart-kinds3.js';
export { buildCalendar } from './drishti_chart-calendar.js';

registerOtherKinds();
registerDistributionKinds();
registerSequenceKinds();
registerKind('calendar', { build: buildCalendar, label: tx('calendar heatmap'), cartesian: false });

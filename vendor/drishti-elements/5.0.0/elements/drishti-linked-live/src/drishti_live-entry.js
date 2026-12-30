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
/* drishti-linked-live: the live-delta adapter of a linked page (row deltas applied to held rows, every aggregate asked of the server again, Paused counts
   what waits), the live chart (incremental drawing), the frame consumers (chart, map, tree, graph) and the link state of a route, loaded only by a page whose entries stream. It reaches drishti-linked only through its entry. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
export { LiveDeltaAdapter } from './drishti_live-adapter.js';
export { LiveChart } from './drishti_live-chart.js';
export { bindChart, bindTree, bindGraph } from './drishti_frame-bind.js';
export { captureLinkState, linkStateText, restoreLinkState, syncLinkState } from './drishti_link-state.js';

provide('linked.part', 'live', 'drishti-linked-live');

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
/* drishti-graph-table: the graph's tables, each a drishti-grid: the selection under the canvas, the Nodes, Edges and Path tabs of the table mode and the
   adjacency table. It adds them to the registry under 'graph.panel' as it loads; drishti-graph-core asks for them there, loading this library if the page has not. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { GraphTables } from './drishti_graph-tables.js';

export { GraphTables } from './drishti_graph-tables.js';

provide('graph.panel', 'tables', GraphTables);

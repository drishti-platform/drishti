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
/* drishti-grid-tools: the grid's optional tools, moved out of drishti-grid-view so the view stays small: find in the grid (option findInGrid), batch editing's
   bar (editing.batch), the set filter panel and the advanced filter builder (their menu items), row spanning (a column's rowSpan), aligned grids (alignGrids) and the React, Vue and Angular bindings. A lazy part: the grid asks for each by the point grid.tools the
   first time it is used; what each does is as it was. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { attachFind } from './drishti_tools-find.js';
import { attachBatch, batchWords } from './drishti_tools-batch.js';
import { openSetFilter, keptBy, setFilterOf } from './drishti_tools-setfilter.js';
import { attach as attachSpans, rowSpanOf, spanCovering } from './drishti_tools-spans.js';
import { alignGrids } from './drishti_tools-align.js';
import { eventName, propEvent, bindGrid, reactGrid, vueGrid, angularGrid } from './drishti_tools-frameworks.js';
import { openAdvancedFilter } from './drishti_tools-advanced.js';
export { attachFind } from './drishti_tools-find.js';
export { attachBatch, batchWords } from './drishti_tools-batch.js';
export { openSetFilter, keptBy, setFilterOf } from './drishti_tools-setfilter.js';
export { attach as attachSpans, rowSpanOf, spanCovering } from './drishti_tools-spans.js';
export { alignGrids } from './drishti_tools-align.js';
export { eventName, propEvent, bindGrid, reactGrid, vueGrid, angularGrid } from './drishti_tools-frameworks.js';
export { openAdvancedFilter } from './drishti_tools-advanced.js';

provide('grid.tools', 'find', Object.freeze({ attachFind: attachFind }));
provide('grid.tools', 'batch', Object.freeze({ attachBatch: attachBatch, batchWords: batchWords }));
provide('grid.tools', 'setfilter', Object.freeze({ openSetFilter: openSetFilter, keptBy: keptBy, setFilterOf: setFilterOf }));
provide('grid.tools', 'advanced', Object.freeze({ openAdvancedFilter: openAdvancedFilter }));
provide('grid.tools', 'spans', Object.freeze({ attach: attachSpans, rowSpanOf: rowSpanOf, spanCovering: spanCovering }));
provide('grid.tools', 'align', Object.freeze({ alignGrids: alignGrids }));
provide('grid.tools', 'frameworks', Object.freeze({ eventName: eventName, propEvent: propEvent, bindGrid: bindGrid, reactGrid: reactGrid, vueGrid: vueGrid, angularGrid: angularGrid }));

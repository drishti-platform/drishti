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
/* drishti-tree: also the spans component (a trace, a Gantt chart and a timeline of one shared time axis), below; hierarchies in four modes of one component (the tree grid, the default, on drishti-grid's
   tree data; the org chart; the sunburst and the icicle), one engine under them (HierarchyModel: open state, search with breadcrumbs,
   measures with non-additive ones (◆) asked of the host and never summed, the edit mode's proposal for four eyes), the layouts and
   partitions as pure functions, export, keys and ARIA. Works without a Drishti server; a server gives the non-additive figures and
   Explain through hooks. In a page the bundle defines <drishti-tree>. */
import { defineTreeElement } from './drishti_tree-element.js';
import { defineSpansElement } from './drishti_spans-element.js';

export { PATH_SEP, HierarchyModel } from './drishti_tree-model.js';
export { orgLayout, partition, arcPath, statusTone, nodeStatus } from './drishti_tree-layout.js';
export { svg, nodeColour, drawOrg, drawPartition, partitionTable } from './drishti_tree-draw.js';
export { gridRows, TreeGrid } from './drishti_tree-grid.js';
export { loadOpenChildren } from './drishti_tree-hooks.js';
export { rdpChildren } from './drishti_tree-rdp.js';
export { sideContent, statusParts } from './drishti_tree-side.js';
export { TREE_EXPORTS, svgText, pngOf, dataText, keyMove, exportTree } from './drishti_tree-io.js';
export { TREE_MODES, TREE_EVENTS, Tree } from './drishti_tree-view.js';
export { PANEL_MODES, readTableTree, isChain, TreePanel, treeTables } from './drishti_tree-panel.js';
export { flattenTree, findNode, isWithin, moveNode, nodesSource } from './drishti_tree-nodes.js';
export { OUTLINE_TONES, outlineFilter, outlineKey, TreeOutline } from './drishti_tree-outline.js';
export { TREE_ELEMENT, defineTreeElement } from './drishti_tree-element.js';
export { SPAN_MODES, SPAN_TONES, SpansModel, spanTime, axisTicks } from './drishti_spans-model.js';
export { SPANS_EVENTS, Spans } from './drishti_spans-view.js';
export { SPANS_ELEMENT, defineSpansElement } from './drishti_spans-element.js';
export { Decomposition } from './drishti_decomposition.js';

/**
 * Starts drishti-tree in a page (the bundle calls it when it loads): defines <drishti-tree>.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { if (root && root.document && root.customElements) { defineTreeElement(root.customElements, root); defineSpansElement(root.customElements, root); } }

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
/* drishti-tree-core: hierarchies in four modes of one component (the tree grid, the default, drawn by drishti-tree-grid when it is on the page; the org chart; the
   sunburst and the icicle), one engine under them (HierarchyModel: open state, search with breadcrumbs, measures with non-additive ones (◆) asked of the host and
   never summed, the edit mode's proposal for four eyes), the layouts and partitions as pure functions, export, keys and ARIA, and the outline of an authoring
   screen. Works without a Drishti server; a server gives the non-additive figures and Explain through hooks. In a page the bundle defines <drishti-tree>. */
import { defineTreeElement } from './drishti_tree-element.js';

export { PATH_SEP, HierarchyModel } from './drishti_tree-model.js';
export { orgLayout, partition, arcPath, statusTone, nodeStatus } from './drishti_tree-layout.js';
export { svg, nodeColour, drawOrg, drawPartition, partitionTable } from './drishti_tree-draw.js';
export { loadOpenChildren } from './drishti_tree-hooks.js';
export { rdpChildren } from './drishti_tree-rdp.js';
export { sideContent, statusParts } from './drishti_tree-side.js';
export { TREE_EXPORTS, svgText, pngOf, dataText, keyMove, exportTree } from './drishti_tree-io.js';
export { TREE_MODES, TREE_EVENTS, Tree } from './drishti_tree-view.js';
export { flattenTree, findNode, isWithin, moveNode, nodesSource } from './drishti_tree-nodes.js';
export { OUTLINE_TONES, outlineFilter, outlineKey, TreeOutline } from './drishti_tree-outline.js';
export { TREE_ELEMENT, defineTreeElement } from './drishti_tree-element.js';

/**
 * Starts drishti-tree-core in a page (the bundle calls it when it loads): defines <drishti-tree>.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { if (root && root.document && root.customElements) { defineTreeElement(root.customElements, root); } }

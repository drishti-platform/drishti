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
/* drishti-tree-grid: the indented tree with measures, on drishti-grid's tree data (TreeGrid, the grid layout of drishti-tree-core's Tree, which it adds to the
   registry under 'tree.layout' as it loads), and the table tree (a server's tree table read as the tree grid or the org chart). */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { TreeGrid } from './drishti_tree-grid.js';

export { gridRows, TreeGrid } from './drishti_tree-grid.js';
export { PANEL_MODES, readTableTree, isChain, TreePanel, treeTables } from './drishti_tree-panel.js';

provide('tree.layout', 'grid', TreeGrid);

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
/* drishti-views's table tools part (the host's tableTools.tree and tableTools.menus): a table with children drawn as drishti-tree's tree grid or
   org chart, a table's column menu (sort, hide, pin), and the pivot kind (the matrix the server lays out). Loaded by need('views.part', 'tabletools') the first time a table uses one or a page has a pivot. */
import { LAZY_MESSAGES } from '../../drishti-views-core/src/drishti_index.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';

Object.assign(LAZY_MESSAGES, {
  sortAsc: 'Sort ascending',
  sortDesc: 'Sort descending',
  sortClear: 'Clear sort',
  hideColumn: 'Hide column',
  showColumns: 'Show all columns',
  pinHere: 'Pin up to here',
  unpin: 'Unpin columns'
});

export { headMenu, freeze } from './drishti_tabletools-menu.js';
export { treeTable, readTree } from './drishti_tabletools-tree.js';
export { pivot } from './drishti_tabletools-pivot.js';

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('views.part', 'tabletools', 'drishti-views-tabletools');

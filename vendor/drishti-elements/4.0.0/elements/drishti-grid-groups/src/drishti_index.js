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
/* drishti-grid-groups: the group display of a grouped grid (sticky group rows). A lazy part: the grid asks for it by the point grid.band when its
   option stickyGroups is on. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { stickyChain } from './drishti_sticky.js';
export { stickyChain, LOOK_BACK } from './drishti_sticky.js';

provide('grid.band', 'groups', Object.freeze({ stickyChain: stickyChain }));

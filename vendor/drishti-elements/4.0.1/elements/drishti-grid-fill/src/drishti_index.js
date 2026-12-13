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
/* drishti-grid-fill: the grid's fill handle (a series or a copy dragged four ways, Ctrl+D and Ctrl+R, one undo step). A lazy part: a grid
   whose option fillHandle is on asks for it by the point grid.fill. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { series } from './drishti_series.js';
import { fillRange, fillCopy } from './drishti_fill.js';
import { attach, dragTarget } from './drishti_fill-ui.js';
export { series } from './drishti_series.js';
export { fillRange, fillCopy } from './drishti_fill.js';
export { attach, dragTarget } from './drishti_fill-ui.js';

provide('grid.fill', 'fill', Object.freeze({ series: series, fillRange: fillRange, fillCopy: fillCopy, attach: attach, dragTarget: dragTarget }));

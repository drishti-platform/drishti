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
/* drishti-views's drag part (Elements 5.3; Rachana level 1.13, 2.21.9): the drag layer drawn in place, its rules and its binding to a
   painted view, with the selection gate of the actions that send a selection. Loaded beside the bundle by need('views.part', 'drag') only
   when a view's panels offer a drag, a reorder, a move or a drop, or an action sends a selection. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
export { DRAG_EVENTS, DRAG_TYPE, dragFacts, lifts, reorderBefore, takes, eventDetail, opensMenu } from './drishti_drag-model.js';
export { DragLayer } from './drishti_drag-layer.js';
export { BOARD_ADAPTER, dragPanels, eachActions, eachWhy, viewDrag, treeDrag } from './drishti_drag-view.js';

/** The part's name. */
export const DRAG_PART = 'drag';

/* The registry: the painter asks for this part by its name, whatever library holds it. */
provide('views.part', 'drag', 'drishti-views-drag');

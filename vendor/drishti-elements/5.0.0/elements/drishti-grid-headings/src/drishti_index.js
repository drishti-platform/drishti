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
/* drishti-grid-headings: the grid's headings dragged and locked (grid parity E18): a heading dragged to another place, into a pin zone at an edge or
   onto the group well, locks (movable, fixedPlace, fixedPin), the keyboard (Alt+Shift+arrows, Home, End) and the group well; qualityDots marks the
   headings of columns whose data-quality checks failed. A lazy part: a grid
   whose option headingDrag or groupWell is on asks for it by the point grid.headings. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { planMove, applyPlan, stepTarget, canPick, sortRank } from './drishti_plan.js';
import { attach, canGroup, groupsOf, qualityDots } from './drishti_headings-ui.js';
export { planMove, applyPlan, stepTarget, canPick, sortRank } from './drishti_plan.js';
export { attach, canGroup, groupsOf, qualityDots } from './drishti_headings-ui.js';

provide('grid.headings', 'headings', Object.freeze({ planMove: planMove, applyPlan: applyPlan, stepTarget: stepTarget, canPick: canPick, sortRank: sortRank, attach: attach, canGroup: canGroup, groupsOf: groupsOf, qualityDots: qualityDots }));

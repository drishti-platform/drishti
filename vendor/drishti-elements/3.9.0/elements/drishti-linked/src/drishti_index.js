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
/* drishti-linked: linked and live, the headless part. One PageFrame per page (the columns every panel of the page shows, as views), typed selection
   contexts, the one coordinator that applies the other panels' brushes and asks the server for every figure again, the page clock (as-of follow,
   fixed or a date) and the partial, thinned and stale marks. No drawing and no page: the painters take views from it (a later slice); the core never
   imports this library. */
export { NAMES, PAGE_GROUP, DEFAULT_BRUSH, readInteract, entryOf, clockWordOf } from './drishti_interact.js';
export { keysContext, filterContext, rangeContext, pickContext, isContext, treeOf, andTrees, treeKey, bitsOf, fieldsOf, pruneTree, FilterRefused } from './drishti_contexts.js';
export { MARK_NAMES, marksOf, withMarks, sameVersion, markWords, officialRefusal } from './drishti_marks.js';
export { PageClock } from './drishti_clock.js';
export { PageFrame, FrameView, LIMITS, slotKey } from './drishti_page-frame.js';
export { LinkCoordinator } from './drishti_coordinator.js';

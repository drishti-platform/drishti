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
/* The words of the overlays part (dialogs and drawers, the form answer, a file field, an action's menu), added to the painter's words when the part loads; a host's own
   messages still win. */
import { LAZY_MESSAGES } from '../../drishti-views-core/src/drishti_index.js';

/** The words registered. */
export const OVERLAY_WORDS = Object.assign(LAZY_MESSAGES, {
  overlayClose: 'Close',
  overlayLoading: 'Loading',
  overlayFailed: 'This could not be opened',
  answerProblems: 'These need your attention',
  noticeDismiss: 'Dismiss',
  fileNone: 'No file chosen',
  fileKeeping: 'Keeping {name}',
  fileKept: '{name} kept',
  fileFailed: 'The file could not be kept',
  fileNoHost: 'This page does not take files',
  fileClear: 'Remove the file',
  menuOf: '{label} menu',
  cardDrill: 'Drill through',
  cardFilter: 'Filter page',
  cardClose: 'Close',
  cardFailed: 'This could not be shown',
  bookmarkNone: 'No saved views',
  bookmarkSave: 'Save current view',
  bookmarkNew: 'View {n}'
});

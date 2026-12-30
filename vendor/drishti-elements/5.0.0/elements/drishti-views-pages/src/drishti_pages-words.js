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
/* The words of the pages part's painters, added to the painter's words when the part loads; a host's own messages still win. */
import { LAZY_MESSAGES } from '../../drishti-views-core/src/drishti_index.js';

/** The words registered. */
export const PAGES_WORDS = Object.assign(LAZY_MESSAGES, {
  contents: 'Contents',
  groupMore: '{count} more not shown',
  alertCode: 'Code {code}',
  alertLinks: 'Where to go next',
  partialBanner: 'Partial',
  partialDetail: ": not every server that holds this page's data answered{missing}. The totals and rows leave out what it holds; the page is whole again when it is back.",
  staleBehind: ' is behind: its last new data was ',
  staleWithin: ', and it expects some within {within}',
  staleEnd: '. What you see may be out of date.'
});

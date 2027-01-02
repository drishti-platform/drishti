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
/* The showcase "What-if: resize the books": one gallery example at full width. */
Drishti.gallery.showcase({
  id: 'what-if',
  title: 'What-if: resize the books',
  summary: 'Scale three books and read the value at risk of the result. The maths figures are a preview.',
  words: 'Two gallery examples: the live VaR by desk and what-if-books. The maths library is Preview: the server is the authority on a risk figure.',
  layout: { columns: 'minmax(0, 1fr)', areas: ['desks', 'main'] },
  panels: [
    { area: 'desks', title: 'VaR by desk today', example: 'chart-live-bars', height: 320 },
    { area: 'main', title: 'Resize the books (Preview)', example: 'what-if-books', height: 640 }
  ]
});

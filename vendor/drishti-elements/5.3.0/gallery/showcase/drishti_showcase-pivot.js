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
/* The showcase "Pivot analysis": one gallery example at full width. */
Drishti.gallery.showcase({
  id: 'pivot',
  title: 'Pivot analysis',
  summary: 'MTM and day P&L by desk, product and currency, with colour scales, rearranged by the reader.',
  words: 'A pivot of 1,200 invented trades: change the rows, columns and values with the chips above the grid, then export to Excel.',
  layout: { columns: 'minmax(0, 1fr)', areas: ['main'] },
  panels: [{ area: 'main', title: 'Pivot analysis', example: 'showcase-pivot-mtm', height: 700 }]
});

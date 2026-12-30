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
/* The showcase "Editable trade blotter": one gallery example at full width. */
Drishti.gallery.showcase({
  id: 'blotter',
  title: 'Editable trade blotter',
  summary: 'Filter chips, desk groups with totals, editable status and notional, day P&L ticking and Excel export.',
  words: 'One grid and a filter bar over 1,200 invented trades. Edit a status, filter, group by dragging a heading; your server receives each edit.',
  layout: { columns: 'minmax(0, 1fr)', areas: ['main'] },
  panels: [{ area: 'main', title: 'Editable trade blotter', example: 'showcase-blotter-live', height: 720 }]
});

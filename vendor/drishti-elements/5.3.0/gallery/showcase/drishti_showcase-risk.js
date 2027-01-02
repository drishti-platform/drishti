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
/* The showcase "A daily risk overview": one gallery example at full width. */
Drishti.gallery.showcase({
  id: 'risk',
  title: 'A daily risk overview',
  summary: 'One screen of market risk: the key figures, VaR against its limit, desks, sensitivities and positions.',
  words: 'The gallery example risk-dashboard at full width: one element and one object from your server. The figures are synthetic.',
  layout: { columns: 'minmax(0, 1fr)', areas: ['main'] },
  panels: [{ area: 'main', title: 'Daily overview', example: 'risk-dashboard', height: 1150 }]
});

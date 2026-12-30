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
/* drishti-grid-chrome: the grid's own chrome beyond the rows (grid parity E20, E35): the side panel (Columns, Filters and the host's panes, autosize, size to
   fit), status items, the host's items in the menus with submenus, overlays, tooltips and notes on cells. A lazy part: a grid whose option sidePanel (the point
   grid.chrome, name sidebar; rowDrag, name rowdrag) or statusItems, menuItems, cellNotes, overlay or a column's tooltip (name extras) is on asks for it. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { fitWidths, sizeToFit } from './drishti_fit.js';
import { attach as attachSidebar } from './drishti_sidebar.js';
import { attach as attachRowDrag } from './drishti_rowdrag.js';
import { planRowMove, planReparent, withDescendants, dropWhere } from './drishti_rowplan.js';
import { attach as attachExtras, panelText, tooltipFor, notesStore } from './drishti_extras.js';
export { fitWidths, sizeToFit } from './drishti_fit.js';
export { attach as attachSidebar } from './drishti_sidebar.js';
export { attach as attachRowDrag } from './drishti_rowdrag.js';
export { planRowMove, planReparent, withDescendants, dropWhere } from './drishti_rowplan.js';
export { attach as attachExtras, panelText, tooltipFor, notesStore } from './drishti_extras.js';

provide('grid.chrome', 'sidebar', Object.freeze({ attach: attachSidebar, fitWidths: fitWidths, sizeToFit: sizeToFit }));
provide('grid.chrome', 'extras', Object.freeze({ attach: attachExtras, panelText: panelText, tooltipFor: tooltipFor, notesStore: notesStore }));
provide('grid.chrome', 'rowdrag', Object.freeze({ attach: attachRowDrag, planRowMove: planRowMove, planReparent: planReparent, withDescendants: withDescendants, dropWhere: dropWhere }));

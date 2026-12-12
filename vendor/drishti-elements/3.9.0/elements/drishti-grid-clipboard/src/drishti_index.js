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
/* drishti-grid-clipboard: the clipboard's HTML table form of a grid (a block of cell text written as a table, a spreadsheet's table read back
   as cells). A lazy part: the grid asks for it by the point grid.clipboard when it copies or pastes; without it text is copied and pasted
   as tab-separated text. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { toHtmlTable, parseHtmlTable } from './drishti_html.js';
export { toHtmlTable, parseHtmlTable } from './drishti_html.js';

provide('grid.clipboard', 'html', Object.freeze({ toHtmlTable: toHtmlTable, parseHtmlTable: parseHtmlTable }));

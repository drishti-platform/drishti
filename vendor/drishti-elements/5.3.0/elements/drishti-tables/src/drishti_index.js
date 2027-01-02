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
/* drishti-tables: document tables. A page's own <table>s sorted, filtered, selected and paged without a grid (docTable, docPivot, enhanceDocTables, consoleTables, rowSelection), and the plain renderer that serves tests and print (renderWindow, renderText, renderHtml). */
export { renderWindow, renderText, renderHtml } from './drishti_plain-render.js';
export { docTable, docPivotable, docDrill, heatBucket, docPivot, docPlainTable } from './drishti_doc-table.js';
export { pageInfo, enhanceDocTables } from './drishti_doc-behave.js';
export { consoleTables } from './drishti_doc-console.js';
export { rowSelection } from './drishti_doc-select.js';

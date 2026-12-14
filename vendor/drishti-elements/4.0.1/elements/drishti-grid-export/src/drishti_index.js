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
/* drishti-grid-export: the grid's export II (grid parity E15, E16). A lazy part: GridModelBase.exportWorkbook asks for it by the point
   grid.export. The first writer (drishti-grid-model's toXlsx, one sheet, stored) stays for the plain case; this one adds what a report needs. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { toWorkbook, toWorkbookDeflated, WORKBOOK_TYPE } from './drishti_workbook.js';
import { toCsvWith, serverExport, tableOf } from './drishti_formats.js';
import { toPdf, printHtml, printTable, layout, pageSetup } from './drishti_print.js';
export { toWorkbook, toWorkbookDeflated, WORKBOOK_TYPE } from './drishti_workbook.js';
export { toCsvWith, serverExport, tableOf } from './drishti_formats.js';
export { toPdf, printHtml, printTable, layout, pageSetup, textWidth, PAPER } from './drishti_print.js';
export { deflateRaw, zipEntries } from './drishti_zip.js';

provide('grid.export', 'workbook', Object.freeze({ toWorkbook: toWorkbook, toWorkbookDeflated: toWorkbookDeflated, toCsvWith: toCsvWith, serverExport: serverExport, toPdf: toPdf, printHtml: printHtml, printTable: printTable, layout: layout, tableOf: tableOf, type: WORKBOOK_TYPE }));

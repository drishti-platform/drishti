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
/* drishti-grid-xlsx: the grid's plain Excel writer, moved out of drishti-grid-model (a lazy part). One sheet, stored: numbers stay numbers with the
   column's number format, dates are dates, the heading row is bold and frozen, group rows keep their outline levels. The zip writer (crc32, zipStore) and the Excel
   number formats are here too: the workbook writer of drishti-grid-export builds on them. GridModelBase.exportXlsx asks for it by the point grid.xlsx. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { crc32, zipStore, excelFormat, toXlsx } from './drishti_xlsx.js';
export { crc32, zipStore, excelFormat, toXlsx } from './drishti_xlsx.js';

provide('grid.xlsx', 'plain', Object.freeze({ toXlsx: toXlsx }));

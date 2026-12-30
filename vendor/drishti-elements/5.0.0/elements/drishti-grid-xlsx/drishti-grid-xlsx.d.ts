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
/* drishti-grid-xlsx 5.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export type ExportTable = import('../drishti-values/drishti-values').ExportTable;
/** CRC-32 of bytes (the zip's checksum). */
export declare function crc32(b: Uint8Array): number;
/** A zip archive of files, stored (no compression). */
export declare function zipStore(files: ({ name: string; data: (Uint8Array | string); method: number; size: number; crc: number })[]): Uint8Array;
/** A column's Excel number format: from its named format (decimals, grouping, a sign always, a percentage), or its options. */
export declare function excelFormat(c: { type: string; format: any }): string | null;
/** The table as an Excel workbook (.xlsx bytes). */
export declare function toXlsx(t: ExportTable, o?: { sheetName: string; title: string }): Uint8Array;

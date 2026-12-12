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
/* drishti-grid-export 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The workbook as bytes, every part stored. */
export declare function toWorkbook(sheets: Record<string, any>[], o?: Record<string, any>): Uint8Array;
/** The workbook as bytes, every part deflated (a context without CompressionStream stores). */
export declare function toWorkbookDeflated(sheets: Record<string, any>[], o?: Record<string, any>): Promise<Uint8Array>;
/** The media type of an .xlsx file. */
export declare const WORKBOOK_TYPE: any;
/** The table as CSV text, with options: drishti-values' toCsv (separator, quote, eol, decimal, heading, bom, formatted). One writer. */
export declare const toCsvWith: any;
/** The file made by the host's server: the hook gets what the grid shows (the state, the shown columns, the format) and answers with the file. Nothing is made in the page. */
export declare function serverExport(model: Record<string, any>, hook: ((a0: Record<string, any>) => (Promise<(string | Uint8Array | Blob)> | string | Uint8Array | Blob)), o?: { format: ('xlsx' | 'csv'); sheetName: string }): Promise<(string | Uint8Array | Blob)>;
/** The table to export from a grid model (shown columns and rows as shown). */
export declare function tableOf(model: { toTable: (() => Record<string, any>) }): Record<string, any>;
/** Raw deflate of bytes, or null where the platform has no CompressionStream. */
export declare function deflateRaw(bytes: Uint8Array): Promise<Uint8Array | null>;
/** The zip of entries: drishti-grid-model's zipStore, each entry deflated first when it gets smaller. */
export declare function zipEntries(files: ({ name: string; data: (Uint8Array | string) })[], o?: { deflate: boolean }): Promise<Uint8Array>;

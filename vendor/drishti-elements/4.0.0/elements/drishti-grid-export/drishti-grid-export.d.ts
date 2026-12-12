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
/* drishti-grid-export 4.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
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
/** The table as a PDF (bytes): a page per layout page, the heading row repeated, the title, header and footer, numbers right-aligned, bold rows (groups, totals). */
export declare function toPdf(table: Record<string, any>, o?: Record<string, any>): Uint8Array;
/** A print document for the browser's own print dialog: @page with the paper, orientation and margins, the heading row repeated on every page (thead), rows that do not split, the title, and the header and footer as page margin boxes ({page}, {pages}); numbers right-aligned, bold rows, the first column indented by the row's level. */
export declare function printHtml(table: Record<string, any>, o?: Record<string, any>): string;
/** Prints the table with the browser's print dialog: a hidden frame holding printHtml, printed, then removed. */
export declare function printTable(table: Record<string, any>, o?: Record<string, any>): Promise<{ pages: number }>;
/** Lays a table out on pages: the same answer for the PDF and for a test. Columns are as wide as the grid's own columns (width px) or their content; a table wider than the page is shrunk to it (fit 'width', not below 40 percent, then its columns split) or split into bands of columns with the first column repeated (fit 'none'). */
export declare function layout(table: Record<string, any>, o?: Record<string, any>): { setup: Record<string, any>; page: number[]; pages: { band: number; from: number; to: number; cols: number[]; number: number }[]; scale: number; widths: number[]; rowHeight: number; headHeight: number; bands: number[][]; bodyHeight: number };
/** The page setup with every default filled in and every value checked. */
export declare function pageSetup(o?: Record<string, any>): Record<string, any>;
/** The width of a text in points at a font size. */
export declare function textWidth(s: string, size: number, bold?: boolean): number;
/** The paper sizes in points (portrait). */
export declare const PAPER: any;
/** Raw deflate of bytes, or null where the platform has no CompressionStream. */
export declare function deflateRaw(bytes: Uint8Array): Promise<Uint8Array | null>;
/** The zip of entries: drishti-grid-model's zipStore, each entry deflated first when it gets smaller. */
export declare function zipEntries(files: ({ name: string; data: (Uint8Array | string) })[], o?: { deflate: boolean }): Promise<Uint8Array>;

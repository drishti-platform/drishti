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
/* drishti-grid-clipboard 4.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** Cells as an HTML table (the clipboard's text/html form): one row per line, one cell per td; text only, no style. */
export declare function toHtmlTable(grid: any[][]): string;
/** The first table of an HTML text as rows of cell text (th and td; a colspan or rowspan repeats the value over the cells it covers); null when there is no table. */
export declare function parseHtmlTable(html: string): string[][] | null;

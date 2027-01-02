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
/* drishti-tables 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** What the host draws in a document table: a cell's content, its tone class, a row's extra attributes. */
export interface DocTableHooks {
  content?: ((a0: Record<string, any>) => (Node | string | any[]));
  tone?: ((a0: Record<string, any>) => string);
  rowAttrs?: ((a0: Record<string, any>, a1: number) => Record<string, any>);
}
/** The window the viewport draws: its rows and columns and every cell's text. */
export declare function renderWindow(grid: import('../drishti-grid-model/drishti-grid-model').GridModel): { first: number; last: number; columns: Record<string, any>[]; cells: string[][]; offset: number };
/** The window as text, a line per row, cells by " | ", headings first. */
export declare function renderText(grid: import('../drishti-grid-model/drishti-grid-model').GridModel): string;
/** The window as plain table markup (escaped), with the grid roles a screen reader needs. */
export declare function renderHtml(grid: import('../drishti-grid-model/drishti-grid-model').GridModel): string;
/** A table panel's table (the macro table): plain, or a tree when the data says expand (rows with children, open to that depth). */
export declare function docTable(doc: Document, d: Record<string, any>, hooks?: DocTableHooks): HTMLElement;
/** A table that offers Pivot (the macro pivotable): the table, and under it the link to the pivot screen on the panel's rows when the data names a pivot source. */
export declare function docPivotable(doc: Document, panel: { id: string; title: string; data: Record<string, any> }, hooks?: DocTableHooks): (HTMLElement | HTMLElement[]);
/** A table whose data has levels (the macro drill): one level shows at a time, the breadcrumb above it, a row opens the rows under it. The behaviour is enhanceDocTables'. */
export declare function docDrill(doc: Document, panel: { id: string; title: string; data: Record<string, any> }, hooks?: DocTableHooks): HTMLElement;
/** The heat bucket 0..9 of a figure between the smallest and the largest (5 when the scale is flat), rounded half up as the server rounds. */
export declare function heatBucket(v: number, lo: number, hi: number): number;
/** The pivot kind's table (the macros pivot and pivot_table): rows by one field, or nested by several (the plain table, which a host's pivot grid may redraw from data-pv-tree), with heat buckets, row totals and the totals row. */
export declare function docPivot(doc: Document, d: Record<string, any>, hooks?: DocTableHooks): HTMLElement;
/** The plain Data table a chart keeps (nothing is only in the picture): in a details element whose summary is "Data", a table that is never sorted (data-plain). A heading is a string (numeric after the first) or {text, num}; a row's first cell is its row heading (o.rowHeader draws it, e.g. an entity link), every other cell a figure (td.mono.num) or {content, cls} for a cell of another class (cls null: none). A row heading that is a Node is drawn as it is. */
export declare function docPlainTable(doc: Document, headRow: ((string | { text: string; num: boolean }))[], rows: any[][], o?: { summary: string; details: boolean; rowHeader: ((a0: any, a1: number) => (Node | string | any[])) }): HTMLElement;
/** A pager's state and words: the page kept inside the pages, the rows it shows, "1–25 of 60" or "No rows match". */
export declare function pageInfo(total: number, page: number, size: number): { page: number; pages: number; first: number; last: number; text: string };
/** Enhances the document tables under a scope (a whole view, or one panel drawn again): tree tables, drills and, with tables on, sorting, filtering and paging on every plain table (not a tree, a drill's table, a pivot or a Data table). Each element once. */
export declare function enhanceDocTables(scope: (Element | DocumentFragment | ShadowRoot), o?: { tables: boolean; sort: boolean; pageSize: number }): void;
/** The console's table behaviours on every table.tbl under a root (the document or a ShadowRoot), now and as panels are swapped in. */
export declare function consoleTables(root: (Document | ShadowRoot), options?: { scope: string; chart: boolean; openChart: ((a0: HTMLTableElement, a1: { visible: (() => HTMLTableRowElement[]); filtered: boolean }, a2: HTMLElement) => void); columnFilters: Record<string, any>; storageKey: string }): { scan: ((a0: Node) => void); dispose: (() => void) };
/** The selection of a console table, made once per table. */
export declare function rowSelection(t: HTMLTableElement, o: { rows: (() => HTMLTableRowElement[]) }): { ids: (() => string[]); rows: (() => HTMLTableRowElement[]); set: ((a0: Iterable<string>) => void); clear: (() => void) } | null;

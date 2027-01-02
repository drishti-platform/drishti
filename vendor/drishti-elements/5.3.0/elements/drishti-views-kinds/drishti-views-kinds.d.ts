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
/* drishti-views-kinds 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** Rows drawn at first, and added by each "Show more". */
export declare const PAGE_ROWS: number;
/** A table drawn into a body (the drill table draws one per level): sort, filter box, paging; `onDrill(place)` is called for a row that carries `drill`. */
export declare function tableView(body: HTMLElement, panel: Record<string, any>, ctx: Record<string, any>, o?: { ladder?: boolean; onDrill?: ((a0: number) => void) }): { update: ((a0: Record<string, any>) => void); dispose: (() => void) };
/** The number a formatted text shows ("1,234.5", "-4.2%", "(1,200)", "12.3m"), or NaN: the order of a numeric column. */
export declare function numberOfText(t: string): number;
/** A number column's condition as drishti-core's filter model ("> 1m", "<= 250k", "= 0", "1.5m"), or null when it is not one. */
export declare function parseCondition(t: string): { type: string; op: string; value: number } | null;
/** The presentation layout.place asks of a table panel (tiles, line, chips), or null: drawn as a table. */
export declare function presentOf(ctx: Record<string, any>, panel: Record<string, any>): string | null;
/** The text of a cell for sort, search, condition and chart: a masked cell (contract 1.3) reads as '' whatever text the producer sent. */
export declare const cellText: any;
/** What a cell is called where a person reads it (a funnel value, a row's aria-label): the mask's words for a masked cell, else its text. */
export declare const cellLabel: any;
/** Whether a cell passes a column's filter (tableTools.filters): the values kept (a set of texts, BLANK for an empty cell), a number condition, or both. */
export declare function cellPasses(text: string, numeric: boolean, f: { keep?: Set<string>; cond?: Record<string, any> } | null, shown?: string): boolean;
/** How deep tabs may nest panels. */
export declare const MAX_NESTING: number;
/** The kinds the pages part draws. */
export declare const PAGE_KINDS: readonly string[];
/** The kinds drawn by drishti-chart's panel charts (hbar only in its donut shape). */
export declare const CHART_KINDS: readonly string[];
/** The rows of a chart's data table: its column heads and rows of text (at most 500 rows). */
export declare function chartTable(kind: string, d: Record<string, any>, messages?: Record<string, string>): { columns: string[]; rows: string[][] };
/** The kinds drawn from a dataset (contract 1.1; live 1.2). */
export declare const DATASET_KINDS: readonly string[];
/** The kinds of contract 1.4 that read a dataset and draw a flow: spans, sequence, thread, board (their painters are in the makers part). */
export declare const FLOW_KINDS: readonly string[];
/** The fields each flow kind must name (a field of the dataset). */
export declare const FLOW_REQUIRED: any;
/** drishti-grid's columns of a grid panel: its columns, or every field of its dataset; each formats its raw values with the field's fmt. */
export declare function gridColumns(d: Record<string, any>, ds: Record<string, any>): Record<string, any>[];
/** drishti-chart's spec of a chart panel over rows already derived (grouped and combined). */
export declare function chartSpec(d: Record<string, any>, ds: Record<string, any>, rows: Record<string, any>[]): Record<string, any>;
/** Chart any table on a grid (the host's tableTools.chart): the grid's "Chart the range" (its context menu) opens the range as a chart in a dialog beside the grid, the row's first column across. Without the tool the grid only raises chartRequested. */
export declare function gridChart(ctx: Record<string, any>, panel: Record<string, any>, cols: Record<string, any>[]): ((a0: Record<string, any>) => void) | null;

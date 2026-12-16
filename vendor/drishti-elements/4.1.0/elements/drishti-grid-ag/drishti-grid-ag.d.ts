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
/* drishti-grid-ag 4.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface AgServerContext {
  column: ((a0: string) => Record<string, any> | null);
  aggOf: ((a0: string) => string | null);
  api?: Record<string, any>;
  context?: any;
  separator?: string;
  levelLimit?: number;
  grandRow?: boolean;
  rowTotals?: boolean;
  infinite?: boolean;
}
/** What the adapter did with one option: mapped in part, not supported, nothing to do, or a name it does not know. */
export interface AgReportItem {
  option: string;
  state: ('partial' | 'unsupported' | 'no-op' | 'unknown');
  words: string;
}
/** The adapter's mapping, one row per group of AG Grid Enterprise options (public API shapes): its state (mapped, partial, unsupported) and its drishti-grid form. */
export declare const AG_MAPPING: any;
/** What version 1 leaves out, in words. */
export declare const AG_NOT_COVERED: string;
/** Grid options the adapter takes (translated or carried): any other name is reported. */
export declare const AG_GRID_OPTIONS: readonly string[];
/** Column definition keys the adapter takes. */
export declare const AG_COLUMN_KEYS: readonly string[];
/** Options the adapter does not cover, each with its drishti-grid way (a warning names both). */
export declare const AG_UNSUPPORTED: any;
/** Options that need nothing in drishti-grid (said once, as information). */
export declare const AG_NO_OP: readonly string[];
/** The AG Grid events the adapter raises (onXxx options and addEventListener), each from drishti-grid's typed events. */
export declare const AG_EVENTS: readonly string[];
/** One column's AG Grid-shaped filter as drishti-grid's ColumnFilter (text, number, date, set; blank). A filter with two conditions keeps the first; what cannot be kept is said through warn. */
export declare function agFilterToDrishti(f: Record<string, any>, colType?: string, warn?: ((a0: string) => void)): Record<string, any> | null;
/** One drishti ColumnFilter in AG Grid's shape (what getFilterModel and a server-side request carry). */
export declare function drishtiFilterToAg(f: Record<string, any>): Record<string, any> | null;
/** A whole filter model translated: AG Grid's shape to drishti-grid's (toDrishti true) or back. */
export declare function translateFilterModel(model: Record<string, Record<string, any>>, toDrishti: boolean, typeOf?: ((a0: string) => string | null), warn?: ((a0: string) => void)): Record<string, Record<string, any>>;
/** The adapter's group column (added when rows may be grouped or make a tree): its id. */
export declare const AG_GROUP_COLUMN: string;
/** The adapter's report: each option said once in the console (a warning, or information for one that needs nothing) and kept. */
export declare class AgReport {
  constructor(out?: { warn: ((a0: string) => void); info: ((a0: string) => void) });
  /** Says and keeps one item (once per option and state). */
  add(option: string, state: ('partial' | 'unsupported' | 'no-op' | 'unknown'), words: string): void;
  [member: string]: any;
}
/** An aggregation as the AG option names it, as drishti-grid's: a built-in name, a function or an aggFuncs name (registered), a non-additive server measure ('drishti:server', 'drishti:server:var(99, 1d)'), or another name (the server's measure). */
export declare function agAggFunc(agg: any, id: string, ctx: Record<string, any>): { aggFunc: string | null; additive: (boolean | undefined); measure: (string | undefined); agName: (string | undefined) };
/** The translation: AG Grid-shaped grid options as drishti-grid's options, the pivot's wells, the start state and the report. */
export declare function translateAgOptions(go: Record<string, any>, o?: { report: AgReport; api: Record<string, any> }): { options: Record<string, any>; wells: Record<string, any>; rowGroups: string[]; sort: any[]; flex: Record<string, number>; expand: { rows: number; columns: number }; autoHeight: boolean; events: Record<string, (...args: any[]) => any>; aggNames: Record<string, string>; registered: string[]; report: AgReport };
/** Calls an AG-style getRows once and answers a promise: success({rowData, rowCount, pivotResultFields}) or the older successCallback(rows, lastRow) resolve it; fail() or failCallback() reject it. An abort rejects it at once. */
export declare function callGetRows(ds: { getRows: ((a0: Record<string, any>) => void) }, request: Record<string, any>, ctx: AgServerContext, signal?: AbortSignal, parentNode?: Record<string, any>): Promise<{ rows: Record<string, any>[]; rowCount: number | null; pivotResultFields: string[] | null }>;
/** The AG-shaped request of a drishti block request (columns as objects, the filter model in AG's shape). */
export declare function agRequest(req: import('../drishti-grid-model/drishti-grid-model').BlockRequest, ctx: AgServerContext): Record<string, any>;
/** drishti-grid's Datasource over an application's serverSideDatasource (or an infinite model's datasource). */
export declare function agDatasource(ds: { getRows: ((a0: Record<string, any>) => void) }, ctx: AgServerContext): any;
/** A pivot result field's keys: the field less its value column (and the separator before it), split by the separator. */
export declare function parseResultField(field: string, valueIds: string[], sep: string, depth: number): { keys: string[]; valueId: string } | null;
/** drishti-grid's serverPivot over an application's serverSideDatasource: the view's top level, each open row node's level and, when asked, the grand total row and the rows' totals, each one getRows call in pivot mode; the answer in the pivot answer's shape. */
export declare function agServerPivot(ds: { getRows: ((a0: Record<string, any>) => void) }, ctx: AgServerContext): ((a0: { view: Record<string, any> }, a1: AbortSignal) => Promise<Record<string, any>>);
/** The events, nodes, columns and widths of an AgGridApi. */
export declare class AgEvents {
  constructor(api: Record<string, any>);
  /** Starts raising events: drishti-grid's own, the wells', pivot mode; then gridReady and, when the first rows are in, firstDataRendered. */
  start(): void;
  /** Stops raising events. */
  stop(): void;
  /** Sets an onXxx handler (setGridOption). */
  setHandler(name: string, fn: ((a0: Record<string, any>) => void) | null): void;
  /** Adds a listener of an AG-named event. */
  add(type: string, fn: ((a0: Record<string, any>) => void)): void;
  /** Removes a listener. */
  remove(type: string, fn: ((a0: Record<string, any>) => void)): void;
  /** Raises an AG-named event: its handler (onXxx) and its listeners, given {type, api, context} and the event's own parameters. */
  fire(type: string, params: Record<string, any>): void;
  /** A row node as an application reads it: id, data, group, key, level, expanded, rowIndex, setSelected and isSelected. */
  nodeOf(data: Record<string, any> | null, id: string | null, x?: Record<string, any>, rowIndex?: number): Record<string, any>;
  /** The row node at a display index (a leaf, a group, a pivot row). */
  nodeAt(i: number): Record<string, any> | null;
  /** The leaf nodes: every row of the data, or (filtered) those that pass the filters in display order. */
  leaves(filtered: boolean): Record<string, any>[];
  /** A column as an application reads it: {colId, colDef, getColId, isVisible, getActualWidth, pinned}. */
  columnOf(c: Record<string, any> | null): Record<string, any> | null;
  /** Each column's state. */
  columnState(): Record<string, any>[];
  /** Gives back column states (see AgGridApi.applyColumnState). */
  applyColumnState(p: { state: Record<string, any>[]; applyOrder: boolean; defaultState: Record<string, any> }): boolean;
  /** Shares the element's width among the shown columns: by flex where given (a flex column takes its share of what the others leave), else every column in proportion to its width. */
  sizeToFit(): void;
  /** domLayout autoHeight: the element's height follows the rows shown (heading and status bar included), now and as rows change. */
  fitHeight(): void;
  /** Hands the person a file: the host's drishti.download hook, else a link clicked (with an element). */
  download(name: string, data: (string | Uint8Array), type: string): void;
  [member: string]: any;
}
/** The filter, column, grouping and pivot calls of the adapter's handle (it holds go, t, report, model, grid and events). */
export declare class AgColumnsApi {
  /** Filters by an AG-shaped filter model (null clears). */
  setFilterModel(model: Record<string, any> | null): void;
  /** The filter model in AG's shape. */
  getFilterModel(): Record<string, any>;
  /** Whether any column is filtered (or the quick filter). */
  isAnyFilterPresent(): boolean;
  /** Each column's state: width, hidden, pinned, sort, row group, pivot and aggregation. */
  getColumnState(): Record<string, any>[];
  /** Gives back column states (by colId): width, hide, pinned, sort and sortIndex, rowGroup and rowGroupIndex, pivot and pivotIndex, aggFunc; applyOrder moves the columns to the state's order; defaultState applies to the columns not named. */
  applyColumnState(p: { state: Record<string, any>[]; applyOrder: boolean; defaultState: Record<string, any> }): boolean;
  /** The column state the grid was made with. */
  resetColumnState(): void;
  /** Shares the element's width among the shown columns (by flex where given, else by width). */
  sizeColumnsToFit(): void;
  /** Sizes every shown column to its content. */
  autoSizeAllColumns(): void;
  /** Sizes some columns to their content. */
  autoSizeColumns(keys: string[]): void;
  /** Shows or hides columns. */
  setColumnsVisible(keys: string[], visible: boolean): void;
  /** Pins columns left or right, or unpins them. */
  setColumnsPinned(keys: string[], pinned: string | null): void;
  /** Sets columns' widths. */
  setColumnWidths(list: { key: string; newWidth: number }[]): void;
  /** Moves columns to a place in the order. */
  moveColumns(keys: string[], toIndex: number): void;
  /** The column definitions as the application gave them. */
  getColumnDefs(): Record<string, any>[];
  /** The columns (not the adapter's group column) as {colId, colDef, visible, pinned}. */
  getColumns(): Record<string, any>[];
  /** Turns pivot mode on or off. */
  setPivotMode(on: boolean): Promise<void>;
  /** Whether the grid is a pivot. */
  isPivotMode(): boolean;
  /** Sets the row group columns, in order. */
  setRowGroupColumns(keys: string[]): void;
  /** Adds row group columns at the end. */
  addRowGroupColumns(keys: string[]): void;
  /** Takes columns out of the row groups. */
  removeRowGroupColumns(keys: string[]): void;
  /** The row group columns. */
  getRowGroupColumns(): Record<string, any>[];
  /** Sets the pivot columns, in order. */
  setPivotColumns(keys: string[]): void;
  /** The pivot columns. */
  getPivotColumns(): Record<string, any>[];
  /** Sets the value columns (ids take their column's aggFunc; {colId, aggFunc} sets it). */
  setValueColumns(keys: ((string | { colId: string; aggFunc: string }))[]): void;
  /** The value columns. */
  getValueColumns(): Record<string, any>[];
  /** The pivot's result columns: {colId, colDef: {headerName, pivotKeys, pivotValueColumn}}. */
  getPivotResultColumns(): Record<string, any>[] | null;
  /** Opens every group (and every pivot column group). */
  expandAll(): Promise<void>;
  /** Closes every group. */
  collapseAll(): Promise<void>;
  /** Asks the server again: every level (or the route's level and those under it); purge forgets the row counts too. A server pivot is computed again. */
  refreshServerSide(p?: { route: string[]; purge: boolean }): void;
  /** Forgets every server-side block and asks again (the older name of refreshServerSide({purge: true})). */
  purgeServerSideCache(): void;
  [member: string]: any;
}
/** The handle an application calls as it called AG Grid's api: the common calls, the events, and reportUnsupported(). */
export declare class AgGridApi extends AgColumnsApi {
  constructor(el: HTMLElement | null, gridOptions: Record<string, any>, o?: { out: { warn: ((a0: string) => void); info: ((a0: string) => void) } });
  /** An option as the application last set it. */
  getGridOption(key: string): any;
  /** Changes one option at run time (rowData, pivotMode, quickFilterText, columnDefs, groupDefaultExpanded, the totals, sideBar, serverSideDatasource, domLayout, context and the onXxx events); any other is reported. */
  setGridOption(key: string, value: any): void;
  /** Changes several options at once. */
  updateGridOptions(options: Record<string, any>): void;
  /** The older name of setGridOption('rowData', rows). */
  setRowData(rows: Record<string, any>[]): void;
  /** Adds, updates and removes rows by id (client-side rows). */
  applyTransaction(t: { add: Record<string, any>[]; update: Record<string, any>[]; remove: Record<string, any>[] }): { add: Record<string, any>[]; update: Record<string, any>[]; remove: Record<string, any>[] };
  /** Queues a transaction with the others of the next few milliseconds (one refresh for a live feed); the callback hears its nodes. */
  applyTransactionAsync(t: { add: Record<string, any>[]; update: Record<string, any>[]; remove: Record<string, any>[] }, callback?: ((a0: Record<string, any>) => void)): Promise<Record<string, any>>;
  /** Applies the queued transactions now. */
  flushAsyncTransactions(): void;
  /** The selected rows' data. */
  getSelectedRows(): Record<string, any>[];
  /** The selected row nodes. */
  getSelectedNodes(): Record<string, any>[];
  /** Selects every row that passes the filters. */
  selectAll(): void;
  /** Clears the row selection. */
  deselectAll(): void;
  /** Calls back with every row node of the data (client-side rows; the loaded rows on the server side). */
  forEachNode(fn: ((a0: Record<string, any>, a1: number) => void)): void;
  /** Every row node that passes the filters, in the data's order. */
  forEachNodeAfterFilter(fn: ((a0: Record<string, any>, a1: number) => void)): void;
  /** Every row node that passes the filters, in the sort's order. */
  forEachNodeAfterFilterAndSort(fn: ((a0: Record<string, any>, a1: number) => void)): void;
  /** Every leaf row node (no groups). */
  forEachLeafNode(fn: ((a0: Record<string, any>, a1: number) => void)): void;
  /** How many rows are shown (groups and pivot rows included). */
  getDisplayedRowCount(): number;
  /** The row node at a display index. */
  getDisplayedRowAtIndex(i: number): Record<string, any> | null;
  /** A row node by its id. */
  getRowNode(id: string): Record<string, any> | null;
  /** The grid as shown as CSV text. */
  getDataAsCsv(p?: { columnSeparator: string }): string;
  /** The grid as shown as an Excel workbook's bytes (the writer is the lazy part drishti-grid-xlsx, loaded on first use). */
  getDataAsExcel(p?: { sheetName: string }): Promise<Uint8Array>;
  /** Hands the person a CSV file of the grid as shown (drishti.download, else a link clicked). */
  exportDataAsCsv(p?: { fileName: string; columnSeparator: string }): void;
  /** Hands the person an Excel workbook of the grid as shown (values and outline). */
  exportDataAsExcel(p?: { fileName: string; sheetName: string }): Promise<void>;
  /** Draws the cells again. */
  refreshCells(): void;
  /** Draws the rows again. */
  redrawRows(): void;
  /** Scrolls a display row into view. */
  ensureIndexVisible(i: number): void;
  /** Focuses a cell. */
  setFocusedCell(rowIndex: number, colKey: string): void;
  /** The focused cell, or null. */
  getFocusedCell(): { rowIndex: number; column: Record<string, any> } | null;
  /** The cell ranges selected. */
  getCellRanges(): Record<string, any>[];
  /** Clears the cell ranges. */
  clearCellSelection(): void;
  /** Starts editing a cell (with an element). */
  startEditingCell(p: { rowIndex: number; colKey: string }): void;
  /** Stops editing (cancel: the value is not kept). */
  stopEditing(cancel?: boolean): void;
  /** Undoes the last edit. */
  undoCellEditing(): void;
  /** Redoes the last edit undone. */
  redoCellEditing(): void;
  /** Listens to an AG-named event (AG_EVENTS). */
  addEventListener(type: string, fn: ((a0: Record<string, any>) => void)): void;
  /** Stops listening. */
  removeEventListener(type: string, fn: ((a0: Record<string, any>) => void)): void;
  /** Every option the adapter did not take in full: its name, its state (partial, unsupported, no-op, unknown) and drishti-grid's way. */
  reportUnsupported(): AgReportItem[];
  /** Takes the grid away (its element emptied, its aggregations forgotten). */
  destroy(): void;
  /** Whether destroy() was called. */
  isDestroyed(): boolean;
  [member: string]: any;
}
/** A drishti-grid from AG Grid Enterprise-shaped grid options: draws it in the element (or, without one, holds the model alone) and answers the handle an application calls as it called AG Grid's api. */
export declare function createGridFromAgOptions(el: HTMLElement | null, gridOptions: Record<string, any>, o?: { out: { warn: ((a0: string) => void); info: ((a0: string) => void) } }): AgGridApi;

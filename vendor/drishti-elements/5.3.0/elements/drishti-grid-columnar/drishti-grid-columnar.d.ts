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
/* drishti-grid-columnar 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The columnar row model. Filter, sort, group and aggregate are the query kernels of drishti-data-core (runQuery), run in the data worker for a large table and on the page's thread for a small one or when there is no worker: the same function, so the same answers either way. A request in the worker is answered later, and a newer request supersedes it (an answer of a superseded request is never drawn); until it lands the rows shown are the last answer's. `idle()` is a promise that settles when no request is waiting, and `ensureRange` waits for it. A worker that fails is given up and the page's thread answers. The option `worker` is false (never), true (whenever the page has a Worker) or a DataWorker (shared with others); by default a table of workerRows (100,000) or more uses one. */
export declare class ColumnarRowModel {
  constructor(o: { columns: Record<string, any>; table: import('../drishti-data-core/drishti-data-core').ColumnTable; frame: Record<string, any>; rows: Record<string, any>[]; getRowId: ((a0: Record<string, any>, a1: number) => string); idField: string; openLevels: number; clientAggregation: boolean });
  /** Sets the table before the first refresh; ids come from idField or getRowId, else the row's number. */
  init(o: Record<string, any>): void;
  /** Forgets the ids found so far (they are found again when one is asked). */
  reindexIds(): void;
  /** The row's view (a small object over the columns, made now, not kept). */
  rowOf(i: number): Record<string, any>;
  /** A row's value in a column: from its vector (the row is its number here); a value getter reads the row's view. */
  value(row: (number | Record<string, any>), col: Record<string, any>): any;
  /** The rows that pass the filters: a bitmap per filtered column, anded; the quick filter, which reads every shown column, on what is left. */
  matching(): Uint32Array;
  /** One typed key per row: a number column's values, a text column's words ranked once; anything else the client model's way. */
  sortKeys(idx: Uint32Array, col: Record<string, any>): Float64Array;
  /** The query as a plain specification for the kernels, or null when a column it needs is not read straight from a vector of numbers, words or booleans (a value getter, a column's own comparator, a restricted column, a mixed column): then the client model's own way answers. */
  querySpec(): Record<string, any> | null;
  /** The data worker this model queries through, when the table is large enough (or the option says so) and the page has one; null otherwise. */
  dataWorker(): import('../drishti-data-core/drishti-data-core').DataWorker | null;
  /** Filters, sorts, groups and flattens again: in the worker (answered later) or on the page. */
  refresh(reason?: string): void;
  /** E11: the pivot of the rows that pass the filters, in the data worker for a large table (else on the page's thread); null when the view reads a field the kernels cannot (the grid then computes it from row views). */
  pivotAsync(view: Record<string, any>, o: { state: Record<string, any>; nonAdditive: string[] }): (Record<string, any> | Promise<Record<string, any>> | null);
  /** A promise that settles when no request is waiting for its answer (the rows shown are then the newest request's). */
  idle(): Promise<void>;
  /** The rows of a range are in when no request is waiting: the contract's ensureRange. */
  ensureRange(): Promise<void>;
  /** The table grew at its end (rows are only added, the rows already here keep their numbers): the rows shown stay valid while the answer for the longer table is found, so a grid that is scrolled, sorted or filtered while an Arrow stream loads does not jump. */
  grow(table: import('../drishti-data-core/drishti-data-core').ColumnTable): void;
  /** Fills the model from an Arrow IPC stream as it arrives: the first batch makes the first rows, the row count grows with the rest (see TableStream). Emits `loading` {rows, batches, final} with every table and returns the final table. Scrolling, sorting and filtering work meanwhile. */
  stream(source: (Response | ReadableStream | ArrayBuffer | Uint8Array), o: { Arrow: Record<string, any>; first: number; grow: number }): Promise<import('../drishti-data-core/drishti-data-core').ColumnTable>;
  /** Adds, updates (by id) and removes (by id) rows, with the client model's result. The columns are made again from the rows as they are after the change (a cost of the row count, once per transaction: a feed of many small changes belongs to the window model or to a grid with `rowModel: 'client'`); the sort, the filter and the groups then apply to the new table as they did to the old one. */
  applyTransaction(t: { add: Record<string, any>[]; update: Record<string, any>[]; remove: ((Record<string, any> | string))[] }): { added: number; updated: number; removed: number; changes: { id: string; cells: Record<string, any> }[]; staleGroups: string[][] };
  /** Ends the worker this model started (a shared one is left to its owner) and forgets the table in it. */
  destroy(): void;
  /** The bytes the columns hold. */
  bytes(): number;
  /** The rows that pass the filters as plain objects of their own fields (a row of this model is a view over the columns: its fields are on its prototype, so a host's `Object.assign({}, row)` or spread would get nothing). */
  rowsForServer(): Record<string, any>[];
  /** Replaces every row. Row objects (what a page, a feed and the AG adapter hand over) are copied by column into a new table; the row numbers of the model's own steps (a Uint32Array into the table held) are taken as they are. */
  setRows(rows: Record<string, any>[] | Uint32Array): void;
  /** Replaces the data. */
  setTable(table: import('../drishti-data-core/drishti-data-core').ColumnTable): void;
  [member: string]: any;
}

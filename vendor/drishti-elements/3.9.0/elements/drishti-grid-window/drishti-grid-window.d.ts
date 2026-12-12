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
/* drishti-grid-window 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** Merges one rows event into the held rows by key and version. */
export declare function mergeWindow(byId: Map<string, Record<string, any>>, ev: { upserts: Record<string, any>[]; removes: string[]; top: string[] }, o: { rowOf: ((a0: Record<string, any>) => Record<string, any>); key: string; version: string; paged: boolean }): { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[]; stale: number };
/** The ids a stream's window names: the rows in view and a margin, in the order shown; null (the viewer holds every row) when the set fits. */
export declare function windowIdsOf(shown: string[], first: number, last: number, paged: boolean, rows?: number): string[] | null;
/** The window row model. */
export declare class WindowRowModel {
  constructor(o: { columns: Record<string, any>; rows: Record<string, any>[]; windowKey: string; windowVersion: string; windowRow: ((a0: Record<string, any>) => Record<string, any>); windowTotal: number; windowSeq: number });
  /** Sets what the key properties and the row maker are before the first rows are held. */
  init(o: Record<string, any>): void;
  /** Replaces every row (the held rows and the index by key). */
  setRows(rows: Record<string, any>[]): void;
  /** Holds exactly these server rows (a snapshot or a resync): the set's total and sequence are the snapshot's. The rows are not drawn until setRows (the grid's setRows) is given the result. */
  load(rows: Record<string, any>[], total?: number, seq?: number): Record<string, any>[];
  /** Merges one rows event by key and version; the grid applies the returned transaction. */
  merge(ev: { upserts: Record<string, any>[]; removes: string[]; top: string[]; total: number; seq: number }, paged?: boolean): { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[]; stale: number };
  /** The ids of the window to tell the server: the rows in view and a margin in the order shown; null when every row of the set is held. */
  windowIds(first: number, last: number): string[] | null;
  [member: string]: any;
}
/** The pager over a row model. */
export declare class PagedRowModel {
  constructor(inner: Record<string, any>, o?: { pageSize: number; sizes: number[]; page: number });
  /** How many rows this page shows. */
  rowCount(): number;
  /** The row at an index of this page. */
  rowAt(i: number): Record<string, any> | null;
  /** The index of a row id on this page (-1 when it is on another page or hidden). */
  indexOfId(id: string): number;
  /** The page a row id is on (-1 when the id is not shown). */
  pageOfId(id: string): number;
  /** The rows of a range of this page are in. */
  ensureRange(a: number, b: number): Promise<void>;
  /** Sorts as the inner model does, then shows the first page (the order changes which rows come first). */
  setSortModel(m: { colId: string; sort: string }[]): void;
  /** Filters as the inner model does, then shows the first page. */
  setFilterModel(m: Record<string, any>): void;
  /** Quick-filters as the inner model does, then shows the first page. */
  setQuickFilter(q: string): void;
  /** Groups as the inner model does, then shows the first page. */
  setGrouping(s: Record<string, any>): void;
  /** Groups by columns as the inner model does, then shows the first page. */
  setGroupBy(ids: string[]): void;
  /** Shows a page. */
  setPage(n: number): boolean;
  /** The page and its size, to keep with the grid's state (the grid's getState carries them when its row model is a pager). */
  getPaging(): { page: number; size: number };
  /** Gives back a kept page and size (the page stays in range of what there is now; a change of order or rows in the same state does not send it back). */
  setPaging(p: { page: number; size: number }): void;
  /** Shows the next page. */
  next(): boolean;
  /** Shows the previous page. */
  prev(): boolean;
  /** Changes how many rows a page holds, keeping the page's first row on the page. */
  setPageSize(n: number): void;
  /** The rows and the page in words. */
  status(): string;
  /** What PageDown and PageUp do at the edge of a page: PageDown on the last row opens the next page at its first row, PageUp on the first row the previous page at its last row. */
  pageTurn(dir: number, row: number): { row: number } | null;
  /** The pager's controls for the grid's status bar: first, previous, the page in words, next, last and the rows per page. */
  statusControls(doc: Document): HTMLElement[];
  [member: string]: any;
}
export declare function pagedModel(inner: any, o: any): void;

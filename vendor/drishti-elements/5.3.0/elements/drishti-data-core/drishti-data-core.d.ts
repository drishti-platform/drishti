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
/* drishti-data-core 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A request for rows (the grid's BlockRequest). */
export interface RowRequest {
  startRow: number;
  endRow: number;
  sortModel?: { colId: string; sort: string }[];
  filterModel?: Record<string, Record<string, any>>;
  quickFilter?: string;
  rowGroupCols?: string[];
  groupKeys?: string[];
  valueCols?: { colId: string; agg: string }[];
  signal?: AbortSignal;
}
/** A data source. */
export interface DataSource {
  getRows: ((a0: RowRequest) => Promise<{ rows: Record<string, any>[]; rowCount: number }>);
  capabilities: { sort: boolean; filter: boolean; group: boolean; pivot: boolean; live: boolean };
  subscribe?: ((a0: ((a0: Record<string, any>) => void)) => (() => void));
}
/** The media type of an Arrow IPC stream. */
export declare const ARROW_MEDIA: string;
/** The vendored Arrow JS, relative to the static root. */
export declare const ARROW_VENDOR: string;
/** Arrow JS: the one given, the page's, or the vendored one loaded now. */
export declare function arrowLib(given?: Record<string, any>): Promise<Record<string, any>>;
/** One Arrow vector as a column: data (the Arrow buffer where it can be: a Float64Array with no nulls), get(i) (the JSON value), and its type for a grid (number, text, date, boolean). A fixed-size list of floats: each row a Float32Array or Float64Array view of its numbers (vector: the column's list vector). */
export declare function readColumn(vec: Record<string, any>, field: Record<string, any>, A: Record<string, any>): { data: (any[] | Float64Array); get: ((a0: number) => any); type: string; copied: boolean };
/** A table, column by column, from Arrow or from JSON: the same API either way. */
export declare class DataFrame {
  constructor(p: { format: string; names: string[]; length: number; columns: Record<string, { data: any; get: ((a0: number) => any); type: string }>; meta: Record<string, any>; bytes: number });
  /** A column's data (a typed array for numbers where it can be). */
  column(name: string): any;
  /** One cell, as JSON would have it. */
  value(name: string, i: number): any;
  /** The columns' types for a grid. */
  fields(): { name: string; type: string }[];
  /** The rows as views: each holds its row number and reads the columns when a property is asked (row.MTM); toObject() makes a plain copy. */
  rows(): Record<string, any>[];
  /** The rows as plain objects (a copy). */
  objects(): Record<string, any>[];
  /** What a drishti-grid needs: column definitions from the types and the row views. */
  toGrid(o?: { id: string; formats: Record<string, string>; headers: Record<string, string> }): { columns: Record<string, any>[]; rows: Record<string, any>[]; getRowId: ((a0: Record<string, any>) => string) | null };
  [member: string]: any;
}
/** A frame from Arrow IPC bytes (the metadata drishti.answer, when the server wrote one, is its meta). */
export declare function fromArrow(buf: (ArrayBuffer | Uint8Array), A: Record<string, any>): DataFrame;
/** A frame from an Arrow Table. */
export declare function fromArrowTable(tb: Record<string, any>, A: Record<string, any>, bytes?: number): DataFrame;
/** A frame from JSON rows: records ([{a: 1}]) or a {columns, rows} answer. */
export declare function fromJson(json: (Record<string, any>[] | { columns: any[]; rows: any[] }), bytes?: number): DataFrame;
/** Reads a fetch Response as a frame: Arrow when it is Arrow (batch by batch to onBatch when asked), JSON otherwise; a problem (status 400 and up) rejects with the server's words (.status, .code, .detail). */
export declare function readResponse(r: Response, o?: { Arrow: Record<string, any>; onBatch: ((a0: number, a1: number) => void) }): Promise<DataFrame>;
/** Fetches a table: Arrow over HTTP where the server can, JSON where it cannot. */
export declare function fetchFrame(url: string, o?: { method: string; body: Record<string, any>; headers: Record<string, any>; fetch: ((...args: any[]) => any); Arrow: Record<string, any>; signal: AbortSignal; onBatch: ((a0: number, a1: number) => void) }): Promise<DataFrame>;
/** A server's data, read the best way it offers: Flight over HTTP (a ticket POSTed to its do-get address) when its capabilities say so, Arrow over HTTP otherwise. */
export declare class ArrowClient {
  constructor(o?: { capabilitiesUrl: string; flight: (boolean | { doGet: string }); fetch: ((...args: any[]) => any); Arrow: Record<string, any>; headers: Record<string, any> });
  /** What the server offers: {flightHttp: ?{doGet: string}} (asked once; a server that does not answer offers Arrow over HTTP only). */
  capabilities(): Promise<{ flightHttp: { doGet: string } | null }>;
  /** Reads a request: {ticket} through Flight over HTTP when offered, else {url} (and body) as Arrow over HTTP. */
  read(req: { ticket: Record<string, any>; url: string; method: string; body: Record<string, any>; onBatch: ((a0: number, a1: number) => void); signal: AbortSignal }): Promise<DataFrame & { via: string }>;
  [member: string]: any;
}
/** Counts numbers into equal-width bins over their range (or the extent given); NaN and values outside the extent are left out. */
export declare function binCounts(values: (Float64Array | number[]), o?: { bins: number; extent: number[] }): { x0: number; width: number; counts: Uint32Array; n: number };
/** The worker's file, relative to the static root. */
export declare const DATA_WORKER: string;
/** A DataFrame from what the worker decoded. */
export declare function frameFromWorker(p: { names: string[]; length: number; columns: { name: string; type: string; data: any }[]; meta: Record<string, any>; bytes: number }): DataFrame;
/** Decoding and binning off the page's thread. */
export declare class DataWorker {
  constructor(o?: { url: string; Worker: (...args: any[]) => any; arrow: Record<string, any>; worker: boolean });
  /** Whether a worker is doing the work. */
  usesWorker(): boolean;
  /** Arrow IPC bytes as a DataFrame (the bytes are transferred to the worker: do not use them after). */
  decode(buffer: ArrayBuffer): Promise<DataFrame>;
  /** Counts numbers into equal-width bins (a Float64Array is transferred to the worker: do not use it after). */
  bin(values: Float64Array, options?: { bins: number; extent: number[] }): Promise<{ x0: number; width: number; counts: Uint32Array; n: number }>;
  /** Hands a table to the worker, one column per message (a column is copied, or shared when its array sits on a SharedArrayBuffer), so no single message holds the page's thread for long. Only columns of numbers, words and booleans are sent (the query kernels read no others). A table put again under the same key replaces the first. */
  putTable(key: string, table: ColumnTable): Promise<void>;
  /** Lets the worker forget a table. */
  dropTable(key: string): void;
  /** Filters, sorts and groups a table put with putTable by a specification (drishti_query.js), in the worker, or on the page's thread when there is none. The answer is { view, groups }, or { cancelled: true } when a newer query of the table or cancelQuery superseded this one before it ran. */
  query(key: string, spec: Record<string, any>): Promise<Record<string, any>>;
  /** Runs an operation a library added to the worker (registerOp) over a table put with putTable: in the worker, or on the page's thread when there is none (the operation must be registered on the page too: its library's module does that). */
  run(op: string, key: string, payload?: Record<string, any>): Promise<any>;
  /** Asks the worker to skip a query that has not begun (one that is running cannot be stopped; its answer is dropped by whoever asked). */
  cancelQuery(p: Promise<any>): void;
  /** Ends the worker. */
  destroy(): void;
  [member: string]: any;
}
/** A request with every default filled in. */
export declare function rowRequest(r?: Record<string, any>): RowRequest;
/** Rows in the page as a source: filtered, sorted, grouped (a level's members with their counts and sums) and windowed here. */
export declare function memorySource(rows: Record<string, any>[], o?: { delay: number; columns: ({ id: string; field: string; comparator: ((...args: any[]) => any) })[] }): DataSource & { calls: RowRequest[]; setRows: ((a0: Record<string, any>[]) => void) };
/** A REST service as a source, a page at a time. */
export declare function restSource(url: string, o?: { method: ('POST' | 'GET'); fetch: ((...args: any[]) => any); headers: Record<string, any>; map: ((a0: Record<string, any>, a1: RowRequest) => { rows: Record<string, any>[]; rowCount: number }) }): DataSource;
/** Drishti's server-side rows as a source: the grid's request POSTed as it is, {rows, rowCount} back (groups and pivots on the server). */
export declare function serverSideSource(url: string, o?: { fetch: ((...args: any[]) => any); headers: Record<string, any>; source: string; date: string; asOf: string; arrow: boolean; Arrow: Record<string, any> }): DataSource;
/** An Arrow table as a source: fetched once (or given as a DataFrame) and served from memory as row views; with paged, each window is its own request (offset and limit parameters) answered as Arrow. */
export declare function arrowSource(src: (string | Record<string, any>), o?: { paged: boolean; fetch: ((...args: any[]) => any); Arrow: Record<string, any>; rowCount: ((a0: Record<string, any>) => number) }): DataSource & { frame: (() => Promise<Record<string, any>>) };
/** A source with a live feed: getRows from the source, subscribe from the feed (a drishti-events subscription, or any {subscribe}), so a grid connects both. */
export declare function liveSource(source: DataSource, feed: { subscribe: ((a0: ((a0: Record<string, any>) => void)) => (() => void)) }): DataSource;
/** Every row a request matches, a page at a time up to a limit (what a chart reads from a source). */
export declare function readAll(source: DataSource, req?: Record<string, any>, o?: { pageSize: number; limit: number }): Promise<{ rows: Record<string, any>[]; rowCount: number; truncated: boolean }>;
/** A column of numbers: a typed array, and where some are null a byte per row (1 = null; the array then holds NaN there when it can). */
export declare class NumberVector {
  constructor(data: (Float64Array | Float32Array | Int32Array | Uint32Array | Int16Array | Uint16Array | Int8Array | Uint8Array), nulls?: Uint8Array | null);
  /** The value of row i (null for a null). */
  get(i: number): number | null;
  /** Whether row i is null. */
  isNull(i: number): boolean;
  /** The bytes the vector holds. */
  bytes(): number;
  [member: string]: any;
}
/** A column of words: one code per row into the distinct words (-1: null). */
export declare class DictVector {
  constructor(codes: Int32Array, dict: string[]);
  /** The value of row i (null for a null). */
  get(i: number): string | null;
  /** Whether row i is null. */
  isNull(i: number): boolean;
  /** The bytes the codes hold (the words are shared strings). */
  bytes(): number;
  [member: string]: any;
}
/** A column of booleans: a byte per row (0, 1; 2 is a null). */
export declare class BoolVector {
  constructor(bits: Uint8Array);
  /** The value of row i (null for a null). */
  get(i: number): boolean | null;
  /** Whether row i is null. */
  isNull(i: number): boolean;
  /** The bytes the vector holds. */
  bytes(): number;
  [member: string]: any;
}
/** A column of anything else: a plain array of values. */
export declare class ArrayVector {
  constructor(values: any[]);
  /** The value of row i (null for a null). */
  get(i: number): any;
  /** Whether row i is null. */
  isNull(i: number): boolean;
  /** The bytes the vector holds. */
  bytes(): number;
  [member: string]: any;
}
/** A table held by column: names, one vector each, a length. */
export declare class ColumnTable {
  constructor(names: string[], vectors: any[]);
  /** A table from row objects (a copy by column; the rows may then be dropped). */
  static fromRows(rows: Record<string, any>[], names?: string[]): ColumnTable;
  /** A table from a DataFrame (drishti_arrow.js): its typed arrays kept, its words encoded. */
  static fromFrame(frame: { names: string[]; length: number; cols: Record<string, any> }): ColumnTable;
  /** The column's vector. */
  vector(name: string): Record<string, any> | null;
  /** One value of the column. */
  value(name: string, i: number): any;
  /** The bytes the columns hold. */
  bytes(): number;
  /** One row as a small object whose properties read the columns when asked (toObject() copies it). */
  rowView(i: number): Record<string, any>;
  [member: string]: any;
}
/** The vector for n values read by get(i): numbers become a Float64Array, words a dictionary, booleans bytes; anything mixed stays an array. */
export declare function vectorOf(get: ((a0: number) => any), n: number): (NumberVector | DictVector | BoolVector | ArrayVector);
/** A frame's column (drishti_arrow.js: {data, get, type}) as a vector: a typed array of numbers is kept as it is (no copy) unless it has nulls, which are found once; words are encoded; everything else is read through get. */
export declare function vectorOfColumn(col: { data: any; get: ((a0: number) => any); type: string }, n: number): (NumberVector | DictVector | BoolVector | ArrayVector);
/** A vector's arrays as plain parts to send to a worker (null for a column of anything else, which the query kernels do not read). The arrays are the vector's own: a message copies them (or shares them when they sit on a SharedArrayBuffer). */
export declare function vectorParts(vec: Record<string, any>): Record<string, any> | null;
/** The vector that vectorParts described. */
export declare function vectorFromParts(p: Record<string, any>): (NumberVector | DictVector | BoolVector);
/** Vectors of one column, one per batch, as one vector. Numbers keep a typed array (of the common type, else Float64), words are one dictionary, booleans stay bytes, lists of one size one typed array; pieces of different kinds (a 64-bit column that was exact text in one batch and a number in another) become exact text. */
export declare function concatVectors(parts: any[]): Record<string, any>;
/** A bitmap of n bits (one 32-bit word per 32 rows). */
export declare class BitSet {
  constructor(n: number, full?: boolean);
  /** Sets the bit of row i. */
  set(i: number): void;
  /** Whether the bit of row i is set. */
  has(i: number): boolean;
  /** Keeps only the bits set in both. */
  and(o: BitSet): BitSet;
  /** How many bits are set. */
  count(): number;
  /** The numbers of the set bits, ascending. */
  toIndex(): Uint32Array;
  [member: string]: any;
}
/** The rows of a vector whose value passes a test. */
export declare function columnBits(vec: Record<string, any>, test: ((a0: any) => boolean)): BitSet;
/** One typed sort key per row for a vector: a number's value, a word's rank among the vector's distinct words under compare; NaN where blank. */
export declare function sortKeyOf(vec: Record<string, any>, compare: ((a0: any, a1: any) => number), numeric?: boolean): Float64Array;
/** Sorts row numbers in place by typed keys: blanks (NaN) last whichever way, ties in the rows' order. */
export declare function sortIndex(idx: Uint32Array, keys: Float64Array[], dirs: number[]): Uint32Array;
/** Whether a vector can be read by the query kernels (a column of plain numbers, words or booleans). */
export declare function queryable(vec: Record<string, any>): boolean;
/** Filters, sorts and groups a table by a specification (see the top of this file). */
export declare function runQuery(table: ColumnTable, spec: Record<string, any>): { view: Uint32Array; groups: Record<string, any> | null };
/** The buffers of an answer, to hand to postMessage as the transfer list. */
export declare function answerBuffers(a: { view: Uint32Array; groups: Record<string, any> | null }): ArrayBuffer[];
/** The operations added to the data worker, by name (registerOp fills it; the worker and the page's thread read it). */
export declare const OPS: any;
/** Adds an operation to the data worker (and to the page's thread, for a table held without a worker). */
export declare function registerOp(name: string, fn: ((a0: Record<string, any>, a1: { tableOf: ((a0: string) => Record<string, any>) }) => any)): void;
/** A column whose cells may be masked: the cell is {$masked: true, reason?} where the mask is set, the inner vector's value elsewhere. Not read by the query kernels. */
export declare class MaskedVector {
  constructor(inner: Record<string, any>, mask: Uint8Array, reasons: any[] | null);
  /** The cell of row i. */
  get(i: number): any;
  /** Whether the cell is masked or empty. */
  isNull(i: number): boolean;
  /** The bytes the vector holds. */
  bytes(): number;
  [member: string]: any;
}
/** Reads an Arrow stream into tables as it arrives. */
export declare class TableStream {
  constructor(o: { Arrow: Record<string, any>; first: number; grow: number; onTable: ((a0: ColumnTable, a1: { rows: number; batches: number; final: boolean }) => void) });
  /** Takes one record batch. */
  add(batch: Record<string, any>): void;
  /** The table of every batch so far. */
  table(): ColumnTable;
  /** Reads a whole stream: every batch, then the final table. */
  read(source: (Response | ReadableStream | ArrayBuffer | Uint8Array | AsyncIterable<any>)): Promise<ColumnTable>;
  [member: string]: any;
}
/** Reads an Arrow IPC stream batch by batch into a table by column, calling onTable as it grows (see the top of this file). */
export declare function streamTable(source: (Response | ReadableStream | ArrayBuffer | Uint8Array), o: { Arrow: Record<string, any>; first: number; grow: number; onTable: ((a0: ColumnTable, a1: { rows: number; batches: number; final: boolean }) => void) }): Promise<ColumnTable>;

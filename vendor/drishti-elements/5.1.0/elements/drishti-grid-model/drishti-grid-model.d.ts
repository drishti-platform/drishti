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
/* drishti-grid-model 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A row as the grid sees it at a display index. */
export interface DisplayRow {
  kind: ('leaf' | 'group' | 'footer');
  id: string;
  depth: number;
  row: Record<string, any> | null;
  index?: number;
  field?: string;
  value?: any;
  path?: string[];
  count?: number;
  expanded?: boolean;
  aggregates?: Record<string, any>;
  pendingServer?: string[];
}
export interface ColumnDef {
  id?: string;
  field?: string;
  header?: string;
  type?: ('text' | 'number' | 'date' | 'boolean');
  format?: (string | Record<string, any> | ((a0: any, a1: Record<string, any>) => string));
  formula?: string;
  valueGetter?: ((a0: Record<string, any>) => any);
  comparator?: ((a0: any, a1: any) => number);
  width?: number;
  minWidth?: number;
  maxWidth?: number;
  pinned?: ('left' | 'right' | null);
  hidden?: boolean;
  sortable?: boolean;
  filterable?: boolean;
  resizable?: boolean;
  editable?: (boolean | ((a0: Record<string, any>, a1: { rowId: string; colId: string; field: string; value: any }) => boolean));
  editor?: ('text' | 'number' | 'date' | 'select' | 'checkbox' | 'code' | 'largeText' | 'datetime' | string);
  loadOptions?: ((a0: Record<string, any>) => (any[] | Promise<any[]>));
  codeMode?: string;
  complete?: ((a0: Record<string, any>) => (any[] | Promise<any[]>));
  agg?: string;
  aggWeight?: string;
  additive?: boolean;
  aggregate?: string;
  measure?: string;
  canGroup?: boolean;
  canPivot?: boolean;
  canAggregate?: boolean;
  group?: string;
  showWhen?: ('open' | 'closed');
  colSpan?: (number | ((...args: any[]) => any) | { when: (DataRule | ((...args: any[]) => any)); span: number });
  movable?: boolean;
  fixedPlace?: boolean;
  fixedPin?: boolean;
  tooltip?: (string | ((a0: any, a1: Record<string, any>) => string | null));
  tooltipField?: string;
  headerTooltip?: string;
  rowSpan?: (number | ((...args: any[]) => any) | { when: (DataRule | ((...args: any[]) => any)); span: number });
  description?: string;
  role?: ('field' | 'measure');
  folder?: string;
  listHidden?: boolean;
  funcs?: string[];
  perCell?: boolean;
  unit?: string;
  cellClass?: (string | ((a0: any, a1: Record<string, any>) => (string | string[])));
  cellRules?: ({ when: (((...args: any[]) => any) | DataRule); class: string })[];
  cellStyle?: (Record<string, any> | ((a0: any, a1: Record<string, any>) => Record<string, any>));
  link?: (string | ((a0: Record<string, any>) => string));
  chips?: Record<string, string>;
  flex?: number;
  wrap?: boolean;
  restricted?: (boolean | string);
  system?: boolean;
  cellRenderer?: ((a0: { value: any; text: string; row: Record<string, any>; doc: Document }) => (Node | string | null));
  headerRenderer?: ((a0: { column: Record<string, any>; label: string; sort: (string | null); doc: Document }) => (Node | string | null));
  /** @deprecated use agg (an earlier spelling; removed in 6.0.0) */
  aggFunc?: any;
  /** @deprecated use canGroup (an earlier spelling; removed in 6.0.0) */
  enableRowGroup?: any;
  /** @deprecated use canPivot (an earlier spelling; removed in 6.0.0) */
  enablePivot?: any;
  /** @deprecated use canAggregate (an earlier spelling; removed in 6.0.0) */
  enableValue?: any;
  /** @deprecated use showWhen (an earlier spelling; removed in 6.0.0) */
  columnGroupShow?: any;
  /** @deprecated use fixedPlace (an earlier spelling; removed in 6.0.0) */
  lockPosition?: any;
  /** @deprecated use fixedPin (an earlier spelling; removed in 6.0.0) */
  lockPinned?: any;
  /** @deprecated use cellRules (an earlier spelling; removed in 6.0.0) */
  cellClassRules?: any;
}
/** One cell's change. */
export interface CellEdit {
  rowId: string;
  colId: string;
  field: string;
  old: any;
  value: any;
}
/** An edit transaction. */
export interface EditTransaction {
  id: number;
  source: ('edit' | 'paste' | 'clear' | 'undo' | 'redo' | 'api');
  edits: CellEdit[];
  status: ('applied' | 'proposed' | 'refused' | 'pending');
  proposalId: string | null;
}
/** A row's update as the grid tells it: the row's id and each changed cell's old and new value and direction. */
export interface RowChange {
  id: string;
  cells: Record<string, { old: any; value: any; dir: string | null }>;
}
/** A rule written as data (what compileRule reads): `{field, op, value}` (a row rule names a field; a cell rule leaves it out and tests the cell's own value; in takes a list, between two ends), a list of rules (all must hold), `{any: [rules]}` or `{not: rule}`. */
export type DataRule = ({ field?: string; op: ('eq' | 'ne' | 'gt' | 'ge' | 'lt' | 'le' | 'in' | 'between' | 'empty' | 'filled'); value?: ((string | number | boolean | null) | ((string | number | boolean | null))[]) } | DataRule[] | { any: DataRule[] } | { not: DataRule });
/** A cell's context (cellContext): what Explain, the rows behind a cell and their events carry. Every key is optional and the object stays open (a host may add its own); the keys named here are typed. */
export interface GridCellContext {
  row?: number;
  col?: number;
  columnId?: string;
  header?: string;
  value?: any;
  text?: string;
  additive?: boolean;
  kind?: any;
  coords?: Record<string, string>;
  path?: string[];
  measure?: any;
  members?: any;
  rowId?: any;
  data?: any;
  view?: any;
}
export interface GridOptions {
  columns: ColumnDef[];
  rows?: Record<string, any>[];
  datasource?: Datasource;
  getRowId?: ((a0: Record<string, any>, a1: number) => string);
  layout?: ('wells' | 'panel' | 'terminal');
  density?: ('comfortable' | 'compact' | 'terminal');
  rowHeight?: number;
  theme?: Record<string, (string | number)>;
  rowRules?: ({ when: (((...args: any[]) => any) | DataRule); class: string })[];
  serverPivot?: ((a0: { view: Record<string, any> }, a1: AbortSignal, a2: Record<string, any>[]) => Promise<Record<string, any>>);
  clientAggregation?: boolean;
  explain?: ((a0: Record<string, any>) => Promise<any>);
  rowSelection?: ('single' | 'multiple' | 'none');
  blockSize?: number;
  serverGroupTotals?: ((a0: { groupBy: string[]; groups: { path: string[]; columns: string[] }[] }) => Promise<{ path: string[]; values: Record<string, any> }[]>);
  live?: { asyncWaitMs: number; flashMs: number; serverDebounceMs: number };
  editing?: { writeBack: ((a0: Record<string, any>) => Promise<Record<string, any>>); fourEyes: boolean; undoLimit: number };
  locale?: string;
  serverFuncs?: ((string | { name: string; label: string }))[];
  valueFuncs?: string[];
  pivotFormat?: ((a0: Record<string, any>) => (string | Record<string, any> | ((a0: any, a1: Record<string, any>) => string)) | null);
  cellFormulas?: boolean;
  detail?: { render: ((a0: Record<string, any>, a1: Document) => (Node | string | Promise<any>)); load: ((a0: Record<string, any>, a1: Document) => Promise<any>); grid: (Record<string, any> | ((a0: Record<string, any>) => Record<string, any>)); height: (number | string); maxHeight: number; isMaster: ((a0: Record<string, any>) => boolean) };
  decorateCell?: ((a0: Record<string, any>) => { cls: string; title: string; style: Record<string, string>; before: Node; content: Node; after: (string | Node) } | null);
  treeData?: boolean;
  getTreePath?: ((a0: Record<string, any>) => string[]);
  getParentId?: ((a0: Record<string, any>) => any) | string;
  getTreeLabel?: ((a0: Record<string, any>) => string) | string;
  treeFilterMode?: ('ancestors' | 'descendants');
  treeRollup?: boolean;
  hasChildren?: ((a0: Record<string, any>) => boolean);
  getTreeKey?: ((a0: Record<string, any>) => string);
  openLevels?: number;
  /** @deprecated use rowRules (an earlier spelling; removed in 6.0.0) */
  rowClassRules?: any;
  /** @deprecated use getTreePath (an earlier spelling; removed in 6.0.0) */
  getDataPath?: any;
  /** @deprecated use hasChildren (an earlier spelling; removed in 6.0.0) */
  isServerSideGroup?: any;
  /** @deprecated use getTreeKey (an earlier spelling; removed in 6.0.0) */
  getServerSideGroupKey?: any;
  /** @deprecated use openLevels (an earlier spelling; removed in 6.0.0) */
  groupDefaultExpanded?: any;
}
export interface KeyResult {
  focus: { row: number; col: number } | null;
  action: string | null;
  handled: boolean;
}
export interface PivotValue {
  measure: string;
  as?: string;
}
export interface PivotView {
  source?: string;
  rows: string[];
  columns: string[];
  values: PivotValue[];
  filters?: Record<string, { in: string[]; notIn: string[] }>;
  expanded?: ({ axis: string; path: string[][]; by: string | null })[];
  expandTo?: { rows: number; columns: number };
  sort?: Record<string, { by: string; desc: boolean }>;
  top?: Record<string, { n: number; by: string }>;
  subtotals?: ('below' | 'above');
  valueFilters?: { dim: string; by: string; op: string; value: any; valueTo: any }[];
  options?: Record<string, string>;
}
export interface CellRange {
  r1: number;
  r2: number;
  c1: number;
  c2: number;
}
export interface BlockRequest {
  startRow: number;
  endRow: number;
  sortModel: { colId: string; sort: string }[];
  filterModel: Record<string, Record<string, any>>;
  quickFilter: string;
  rowGroupCols: string[];
  groupKeys: string[];
  valueCols: { colId: string; agg: string }[];
  pivotCols: string[];
  pivotMode: boolean;
  treeData?: boolean;
  signal?: AbortSignal;
}
export interface BlockAnswer {
  rows: Record<string, any>[];
  rowCount?: number;
  grandTotal?: Record<string, any>;
}
/** A data source: the one function the model calls. */
export interface Datasource {
  getRows: ((a0: BlockRequest) => Promise<BlockAnswer>);
}
/** One level of the server-side rows: the top level, an open group or an open tree node, with the blocks of rows loaded for it. */
export interface Level {
  keys: string[];
  blocks: Map<number, { rows: Record<string, any>[] }>;
  rowCount: number | null;
  knownEnd: number;
}
/** A tree node. */
export interface TreeNode {
  id: number;
  path: string[];
  depth: number;
  row: number;
  children: TreeNode[];
  aggregates: Record<string, any>;
  serverCols: string[];
  pendingServer: string[];
}
export interface WellValue {
  colId: string;
  agg: string;
  args?: ((string | number))[];
  formula?: string;
  as?: string;
  showAs?: string;
}
export interface Hierarchy {
  id: string;
  title: string;
  levels: { id: string; label: string }[];
}
/** Reads the text of an advanced filter into its tree. */
export declare function parseAdvanced(text: string, columns: { all: (() => Record<string, any>[]) }): Record<string, any> | null;
/** The text of an advanced filter's tree. */
export declare function formatAdvanced(tree: Record<string, any> | null, columns: { get: ((a0: string) => Record<string, any>) }): string;
/** A test of a row from an advanced filter's tree. */
export declare function compileAdvanced(tree: Record<string, any> | null, columns: { get: ((a0: string) => Record<string, any>) }, value: ((a0: Record<string, any>, a1: Record<string, any>) => any)): ((a0: Record<string, any>) => boolean) | null;
/** Aggregation functions the browser computes from members (never from other totals). */
export declare const ADDITIVE_FUNCS: readonly string[];
/** A column definition with every default filled in. */
export declare function normalizeColumn(def: ColumnDef, index?: number): Record<string, any>;
/** The widths of the columns when some have a flex share: the fixed ones keep theirs, the rest of `available` is shared by flex within each column's minWidth and maxWidth (a column that hits its limit gives its surplus or shortfall to the others). */
export declare function flexWidths(list: { col: Record<string, any>; width: number }[], available: number): number[];
/** What a restricted column is refused, in words: "Cannot sort by Notional: it is restricted for you (no entitlement to this desk)." The reason words are the host's (registerMaskReasons); a reason it did not register, or none, leaves the plain sentence. */
export declare function restrictedWords(col: Record<string, any>, what: ('sort' | 'filter' | 'group' | 'pivot' | 'value')): string;
/** A column's value in a row. */
export declare function getValue(row: Record<string, any>, col: Record<string, any>): any;
/** A value as the column shows it; a nested list or record as words (plain values joined, records counted, a record as JSON). */
export declare function formatValue(v: any, col: Record<string, any>, row?: Record<string, any>): string;
/** A nested value in one cell (a curve's points, a trade's legs): a list of plain values joined; a list of records counted (the record opens them whole); a record as JSON. Never "[object Object]". Every place that writes a nested value as one line of text uses this (the grid's cells, a live list's list columns, the record panel's plain lists, a chart of a list's rows). */
export declare function nestedText(v: Record<string, any> | any[]): string;
/** The columns of a grid: their order, widths, pinning and visibility, and the field list. */
export declare class ColumnModel {
  constructor(defs: ColumnDef[]);
  /** Replaces every column. */
  setColumns(defs: ColumnDef[]): void;
  /** Every column, in order (hidden ones too). */
  all(): Record<string, any>[];
  /** A column by id. */
  get(id: string): Record<string, any> | null;
  /** The shown columns in display order: pinned left, the middle, pinned right. */
  visible(): Record<string, any>[];
  /** Where each part of the shown columns sits: the pinned ones and the middle, each column's left edge within its part, and widths. */
  layout(): { left: Record<string, any>[]; center: Record<string, any>[]; right: Record<string, any>[]; centerOffsets: Float64Array; centerWidth: number; leftWidth: number; rightWidth: number };
  /** Sets a column's width, within its least and most. */
  setWidth(id: string, width: number): number;
  /** The groups that can open and close: those with a column that says showWhen. */
  collapsibleGroups(): string[];
  /** Whether a column group is open (a group nobody closed is open). */
  isGroupOpen(name: string): boolean;
  /** Opens or closes a column group (E19): its 'open' columns show or go, its 'closed' columns the other way. */
  setGroupOpen(name: string, open?: boolean): void;
  /** The closed groups, to keep (state) or to give back. */
  getClosedGroups(): string[];
  /** Gives back the closed groups (every other column group is open). */
  setClosedGroups(names: string[]): void;
  /** Shows or hides a column. */
  setVisible(id: string, shown: boolean): void;
  /** Pins a column left or right, or unpins it (null). */
  pin(id: string, side: ('left' | 'right' | null)): void;
  /** Moves a column to a place in the order of all columns. */
  move(id: string, to: number): void;
  /** The field list a person picks from to build a view: every column with what it can be used for, filtered by words (all of them, in the header, the id or the description; case and accents ignored), grouped columns kept together. */
  fields(search?: string): ({ id: string; header: string; type: string; group: string | null; rowGroup: boolean; pivot: boolean; value: boolean; additive: boolean; description: string })[];
  /** The columns' state, to keep and give back (widths, order, pinning, visibility). */
  getState(): ({ id: string; width: number; pinned: string | null; hidden: boolean })[];
  /** Gives back a kept state (columns it does not name keep theirs, after the named ones). */
  setState(state: ({ id: string; width: number; pinned: string | null; hidden: boolean })[]): void;
  [member: string]: any;
}
/** The functions by name. */
export declare const AGG_FUNCS: any;
/** A function by its name (the server's: sum, count, count_distinct, avg ...; median and p0..p100 over the members; wavg with a weight column), or a registered one; null when the browser does not compute it. */
export declare function aggFunc(name: string): import('../drishti-values/drishti-values').AggFunc | null;
/** Registers a host's own aggregation for client-side rows (a named aggregation a column asks for): it is given every member's value of a cell or total and answers the figure; the state is the list of values, so a total is still made from its own members, never from other cells' figures. A built-in name cannot be replaced. The name must be a plain word (it goes into a measure's text, name(FIELD)). */
export declare function registerAggFunc(name: string, fn: ((a0: any[]) => any), o?: { label: string; numeric: boolean }): import('../drishti-values/drishti-values').AggFunc;
/** Forgets a registered aggregation (a grid that registered it is gone). */
export declare function unregisterAggFunc(name: string): boolean;
/** A measure's text read: func(field), or count() for the members; null when it is not that simple form (var(99, 1d), ratio(...)). */
export declare function parseMeasure(measure: string): { func: string; field: string | null } | null;
/** Whether a measure must be asked of the server for every cell and total: the browser does not compute its function, or its field is marked non-additive (VaR, ES, a ratio: their totals are never sums of the parts). */
export declare function isServerMeasure(measure: string, column?: ((a0: string) => Record<string, any> | null)): boolean;
/** The aggregate of some values by a function (a one-off: a selection's figure, a group's, a chart's category). The mask is never summed: a masked member makes every numeric aggregation (sum, min, max, avg) masked, and a distinct count counts all masks as one value. */
export declare function aggregate(values: Iterable<any>, func: string): any;
/** The unit separator joining a path's values in a key. */
export declare const SEP: string;
/** A blank member's text, as the server writes it. */
export declare const BLANK: string;
/** A value as a member: text; null, missing and empty text are "(blank)"; whole numbers without ".0" (the server's and the console's). */
export declare function memberText(v: any): string;
/** A value's label (its as, else the measure's text). */
export declare function valueLabel(v: PivotValue): string;
/** A view with every default filled in, checked: rows and columns do not repeat a dimension, at least one value. */
export declare function normalizeView(view: PivotView): PivotView;
/** The body of a server pivot request (POST /api/pivot/query on the console): {view} in the server's PivotView shape. Only the server's fields go (valueFilters are the browser's). */
export declare function serverRequest(view: PivotView, o?: { only: string[] }): { view: Record<string, any> };
/** Translates a grid filter model into the server's member filters ({in, notIn} per dimension); a filter the server cannot take (text contains, number ranges) is listed in `unsupported`, in words, never dropped silently. */
export declare function memberFilters(model: Record<string, Record<string, any>>): { filters: Record<string, { in: string[]; notIn: string[] }>; unsupported: string[] };
/** The open state of a pivot's nodes, rows and columns: which members are expanded (by path), what level every node is opened to, and the change of either; toView() puts it in a view. A collapsed column group shows only its total. */
export declare class PivotState {
  constructor(view?: { expanded: any[]; expandTo: Record<string, any> });
  /** The state as plain data, to cross a message to a worker (PivotState.fromPlain makes it again). */
  toPlain(): { expandTo: Record<string, any>; open: any[]; closed: Record<string, any> };
  /** A state made again from toPlain's data. */
  static fromPlain(p: Record<string, any>): PivotState;
  /** Whether a node is open. */
  isOpen(axis: ('rows' | 'columns'), path: string[]): boolean;
  /** Opens or closes a node. */
  toggle(axis: ('rows' | 'columns'), pairs: string[][], open?: boolean, by?: string): boolean;
  /** Opens every node of an axis down to a level (1: only level one shown), forgetting single opens and closes on that axis. */
  expandToLevel(axis: ('rows' | 'columns'), level: number): void;
  /** The state in a view's terms (expanded, expandTo). A node closed below expandTo has no server form: the view opens to level one and names the open nodes it knows (from an answer's entries). */
  toView(known?: { rows: any[]; columns: any[] }): { expanded: any[]; expandTo: { rows: number; columns: number } };
  [member: string]: any;
}
/** A pivot of rows the page holds, answered in the server's shape. */
export declare function pivotLocal(records: Record<string, any>[], view: PivotView, o?: Record<string, any>): Record<string, any>;
/** Orders the rows of every level by the figure of one pivot column: sort = {dimension: {by: a measure's label, desc, column: a column entry's key}}. A dimension with no `column` (or by "label") is left as the answer has it (the view's own sort did it). A member with no figure goes last whichever way the order runs; an Others row stays last; the grand total rows stay where the answer put them. */
export declare function sortPivotRows(answer: Record<string, any>, sort?: Record<string, { by: string; desc: boolean; column: string }>): boolean;
/** Puts the column totals (the total of an open column group, the grand total) before the members they total, or after (the answer's own way). */
export declare function placeColumnTotals(answer: Record<string, any>, where?: ('before' | 'after')): boolean;
/** Changes a local pivot's figures for rows that changed (pivotLocal's answer, in place): each changed row's old values out of every cell it is in, its new ones in, by difference: exact for sums, counts and averages. The other cases (a row moved to another member, a min or max, top N, value filters) answer false: compute the pivot again. Non-additive measures are untouched: ask the server again. */
export declare function pivotApplyUpdates(answer: Record<string, any>, updates: { old: Record<string, any>; value: Record<string, any> }[]): { applied: boolean; cells: string[] };
/** Puts a server answer's figures into a local answer's pending cells, matched by coordinates; the cells the server did not answer keep their note. Returns how many figures came in. */
export declare function mergeAnswer(local: Record<string, any>, server: Record<string, any>): number;
/** Hides the rows of a server answer whose members fail a value filter (with their children); the totals still include them and the answer's notes say so. */
export declare function applyValueFilters(answer: Record<string, any>, valueFilters: { dim: string; by: string; op: string; value: any; valueTo: any }[]): number;
/** The grid's columns of a pivot answer: the row heading column, then one column per (column entry, value): a column member's figures, a collapsed group's total, the grand total; each with its heading path (the members from the top, then the value's label). */
export declare function resultColumns(answer: Record<string, any>, o?: { hideTotals: boolean }): { id: string; colKey: string; measure: string; headerPath: string[]; kind: string; depth: number; server: boolean }[];
/** A cell's figure in an answer. */
export declare function cellValue(answer: Record<string, any>, rowKey: string, colKey: string, measure: string): { value: any; note: string | null; members: number };
/** A server answer's figure as the pivot shows it, by the answer's own measure fields (it formats, never computes): a text answer (string_agg, the mode of names) as its text; percentages for a pct show-as; whole numbers for a rank, an ntile bucket and a measure whose unit is count; bn and m for large figures; two decimals otherwise. A grid takes it as its pivotFormat (answerFormat). */
export declare function measureText(v: any, m?: { id: string; unit: string | null; showAs: string | null }): string;
/** The format of an answer's measure for GridOptions.pivotFormat: measureText bound to the measure. */
export declare function answerFormat(m: { id: string; unit: string | null; showAs: string | null }): ((a0: any) => string);
/** Each measure's one unit over an answer (one number format per column: "74.63 m" beside "0.84 m"): drishti-core's columnScale of every cell's figure of the measure. A count, a percentage, a rank and a text answer keep their own forms (no scale). */
export declare function answerScales(answer: Record<string, any>): Record<string, { unit: string; size: number }>;
/** The wells, in the ribbon's order. */
export declare const WELLS: readonly string[];
/** The aggregations a value can take in the browser (a non-additive column's value is the server's measure). */
export declare const VALUE_FUNCS: readonly string[];
/** The functions in plain words, as the value pickers say them; a name not here reads as itself. */
export declare const FUNC_LABELS: any;
/** The functions that take an argument after the field, and what it is: wavg a weight field, percentile a quantile. */
export declare const FUNC_ARGS: any;
/** A function's label in plain words. */
export declare function funcLabel(name: string): string;
/** The wells of a pivot. */
export declare class WellsModel {
  constructor(columns: ColumnModel, initial?: { rows: string[]; columns: string[]; values: WellValue[]; filters: { colId: string; filter: Record<string, any> }[] });
  /** The source's hierarchies (the server's catalogue: {id, title, levels: [{field, label}]}); levels the grid has no column for are left out. */
  setHierarchies(list: Record<string, any>[]): void;
  /** The hierarchy a field is a level of, or null. */
  hierarchyOf(colId: string): Hierarchy | null;
  /** Rows or Columns as the line draws them: consecutive levels of one hierarchy as one item, each other field as its own. */
  segments(well: ('rows' | 'columns')): ({ hierarchy: Hierarchy | null; ids: string[]; index: number })[];
  /** The level stepper of a hierarchy in a well: down (+1) adds its next level after its deepest one there (the first level when it is not there yet), up (−1) takes its deepest level away. */
  stepHierarchy(well: ('rows' | 'columns'), id: string, dir: number): { ok: boolean; why: string | null };
  /** Puts exactly these levels of a hierarchy in a well (in the hierarchy's order), where its first level was (else at the end). */
  setHierarchyLevels(well: ('rows' | 'columns'), id: string, levels: string[]): void;
  /** The aggregations a value may take: the browser's (VALUE_FUNCS), then the server's own (GridOptions.serverFuncs). */
  funcs(): { name: string; label: string; server: boolean }[];
  /** The functions a value of a field may take, in plain words: the column's own list (funcs, the server's catalogue says which are valid for the field) or else the grid's (funcs()) by its type; a function that would mislead is shown off with the reason (a rate is never summed, a text is counted). A measure computed per cell (VaR, ES: a column with a server measure that is not additive) takes none. */
  funcsFor(colId: string): ({ name: string; label: string; server: boolean; disabled: boolean; why: string | null; arg: Record<string, any> | null })[];
  /** An aggregation's label (Sum, Median), or its name when it is not known. */
  funcLabel(name: string): string;
  /** The field list, searched (ColumnModel.fields), each field with the wells it is in and its hierarchy. */
  fieldList(search?: string): Record<string, any>[];
  /** Whether a field is in a well. */
  has(well: string, colId: string): boolean;
  /** Whether a field may be dropped in a well, and if not, why (in words). */
  canDrop(colId: string, well: string): { ok: boolean; why: string | null };
  /** Drops a field in a well at a place (moving it from Rows to Columns or back; a field may be a value and a filter as well, and a value several times with different functions). */
  drop(colId: string, well: string, index?: number, value?: { agg: string; args: any[] }): void;
  /** Takes a field out of a well (a value by its place, since a field may be a value twice). */
  remove(well: string, which: (string | number)): void;
  /** Moves an item within its well. */
  reorder(well: string, from: number, to: number): void;
  /** Sets a value's function (and its arguments: wavg's weight field, percentile's q). A value computed per cell by the server (VaR, ES) keeps its measure whatever is asked, and says so; a function that is not valid for the field is refused with the reason. */
  setAggregation(index: number, func: string, args?: ((string | number))[]): { ok: boolean; why: string | null };
  /** Makes a value a custom formula (Rachana, or a custom function's call: wret(RET, W)); the server checks it when it answers. */
  setFormula(index: number, formula: string, label?: string): { ok: boolean; why: string | null };
  /** Shows a value as (the server's show-as: pct-grand, pct-row, pct-column, pct-parent-row, rank, ntile:4, diff:1:<dim>, pct-change:1:<dim>), or as its figure (null). */
  setShowAs(index: number, showAs: string | null): void;
  /** Sets a filter field's member filter ({type: 'set', values} or {type: 'set', excluded}). */
  setFilter(colId: string, filter: Record<string, any> | null): void;
  /** The wells' state, to keep and give back. */
  getState(): { rows: string[]; columns: string[]; values: WellValue[]; filters: { colId: string; filter: Record<string, any> }[] };
  /** Gives back a kept state. */
  setState(s: { rows: string[]; columns: string[]; values: WellValue[]; filters: any[] }): void;
  /** A value's measure text: the column's own server measure when it has one, a custom formula as written, else func(field[, args]). */
  measureOf(v: WellValue): string;
  /** A value's label when it has none of its own: the field's header, with its function in words unless a sum (PV, PV (median), PV (weighted average by NOTIONAL), PV (percentile 0.95)); a custom formula its text; a server measure its header. */
  labelOf(v: WellValue): string;
  /** The pivot view the wells make (with the member filters of the Filters well and of any filter given). */
  toView(extra?: Record<string, any>): PivotView;
  [member: string]: any;
}
/** The capabilities every model states, in order. */
export declare const ROW_MODEL_CAPABILITIES: readonly string[];
/** The methods every model has. */
export declare const ROW_MODEL_METHODS: readonly string[];
/** What a model lacks of the contract. */
export declare function rowModelProblems(model: Record<string, any>): string[];
/** Registers a row model under a name (a second registration of the name replaces the first). */
export declare function registerRowModel(name: string, spec: { create: ((a0: Record<string, any>, a1: Record<string, any>) => Record<string, any>); match: ((a0: Record<string, any>) => boolean); priority: number; title: string }): void;
/** Removes a registered model. */
export declare function unregisterRowModel(name: string): boolean;
/** The registered models' names, highest priority first. */
export declare function rowModelNames(): string[];
/** A grid's row model from its options: the one the option rowModel names ('client' plain rows, 'columnar' columns, 'server', 'window', or 'auto': autoRowModel decides), else the highest-priority registered model whose match(options) is true (server-side rows when there is a datasource, columnar rows when that model is loaded and the rows are not a tree, else plain rows). The model carries `choice` {requested, name, reason}. */
export declare function rowModelFor(o: Record<string, any>, columns: ColumnModel): Record<string, any>;
/** What the option rowModel 'auto' picks for these options, and why (the choice is visible: the grid model's rowModelChoice). Server rows when there is a datasource, plain rows when there are few rows or the text columns are mostly unique or the rows are a tree, columnar rows otherwise (and plain rows when the columnar model is not loaded). */
export declare function autoRowModel(o: Record<string, any>): { name: string; reason: string };
/** Rows under which the option rowModel 'auto' keeps plain rows (a grid's option autoRows changes it). */
export declare const AUTO_ROWS: number;
/** The distinct share of a text column's values (in the first 1000 rows) above which the column is "mostly unique"; when more than half the text columns are, dictionary encoding repays little. */
export declare const AUTO_UNIQUE: number;
/** The client-side row model. */
export declare class ClientRowModel {
  constructor(o: { columns: ColumnModel; rows: Record<string, any>[]; getRowId: ((a0: Record<string, any>, a1: number) => string); clientAggregation: boolean; treeData: boolean; getTreePath: ((a0: Record<string, any>) => string[]); openLevels: number });
  /** A model that holds its rows another way (the columnar model) sets what it needs here, before the first refresh. */
  init(): void;
  /** The row's data as the grid sees it: the object itself here (a view over column vectors in the columnar model). */
  rowOf(i: number): Record<string, any>;
  /** The filter and the quick filter as one test of a row. */
  rowTest(): ((a0: Record<string, any>) => boolean) | null;
  /** The advanced filter's test of a row (E25), or null. */
  setAdvancedTest(test: ((a0: Record<string, any>) => boolean) | null): void;
  /** The numbers of the rows that pass the filters, in the data's order. */
  matching(): Uint32Array;
  /** The rows of a range are in (they all are): the contract's ensureRange. */
  ensureRange(): Promise<void>;
  /** Groups by the columns of a grouping state (the contract's setGrouping; the client model has no values or pivot of its own). */
  setGrouping(s: { rowGroupCols: string[] }): void;
  /** Replaces every row. */
  setRows(rows: Record<string, any>[]): void;
  /** A row's changed cells: column id to the old and new value and the way a number moved (for a cell's flash). */
  changesOf(before: Record<string, any>, after: Record<string, any>): Record<string, { old: any; value: any; dir: string | null }>;
  /** Adds, updates (by id) and removes (by id) rows. Updates alone are applied in place: a row whose sort or filter values changed is taken out of the order and merged back where it now belongs (ties keep the rows' order, so the order is stable), and the figures of its groups follow by difference (sums and counts) or from their members (the others); adds and removes refresh the whole view. */
  applyTransaction(t: { add: Record<string, any>[]; update: Record<string, any>[]; remove: ((Record<string, any> | string))[] }): { added: number; updated: number; removed: number; changes: { id: string; cells: Record<string, any> }[]; staleGroups: string[][] };
  /** Puts the server's figures of a group in (its non-additive columns: VaR, ES): they are no longer waiting. */
  setGroupServerValues(path: string[], values: Record<string, any>): boolean;
  /** The groups and the columns whose figures the server gives (non-additive, or every one when clientAggregation is off). */
  serverGroupColumns(): { path: string[]; columns: string[] }[];
  /** Sorts by a sort model. */
  setSortModel(m: { colId: string; sort: string }[]): void;
  /** Filters by a filter model (column id to its filter). */
  setFilterModel(m: Record<string, Record<string, any>>): void;
  /** Filters by words across the shown columns. */
  setQuickFilter(q: string): void;
  /** Groups rows by columns (outermost first); [] for none. */
  setGroupBy(colIds: string[]): void;
  /** Opens or closes a group. */
  setExpanded(path: string[], open?: boolean): void;
  /** Whether a group is open. */
  isExpanded(path: string[]): boolean;
  /** Opens every group down to a level (0: all closed; Infinity: all open). */
  expandToLevel(level: number): void;
  /** Filters, sorts, groups and flattens again. */
  refresh(reason?: string): void;
  /** Shows or hides the footers of the open groups. */
  setGroupFooters(on: boolean): void;
  /** The open state of the groups, to keep: the level opened by default and the groups that differ from it. */
  getOpen(): { level: (number | string); toggled: string[][] };
  /** Gives back a kept open state (getOpen's). */
  setOpen(o: { level: (number | string); toggled: string[][] }): void;
  /** How many rows are displayed (groups and the rows of open groups). */
  rowCount(): number;
  /** How many data rows pass the filters. */
  filteredCount(): number;
  /** The row at a display index. */
  rowAt(i: number): DisplayRow | null;
  /** The display index of a row id (-1 when it is filtered out or in a closed group). */
  indexOfId(id: string): number;
  /** A row's data by its id. */
  getRowById(id: string): Record<string, any> | null;
  /** The rows passing the filters, in order (for export and selection of all). */
  filteredRows(): Record<string, any>[];
  /** The rows that pass the filters, as plain objects of their own fields: what a host's function (the server's pivot) is handed. */
  rowsForServer(): Record<string, any>[];
  /** The distinct members of a column among all rows (for a member filter's list), sorted, blanks last, with counts. */
  members(colId: string, limit?: number): { value: any; text: string; count: number }[];
  [member: string]: any;
}
/** The server-side row model. */
export declare class ServerRowModel {
  constructor(o: { datasource: Datasource; blockSize: number; maxBlocks: number; getRowId: ((a0: Record<string, any>, a1: number, a2: string[]) => string); treeData: boolean; hasChildren: ((a0: Record<string, any>) => boolean); getTreeKey: ((a0: Record<string, any>) => string); openLevels: number });
  /** The display index of a row id among the rows held now (-1 when it is not loaded, filtered out or in a closed group; the source is not asked). */
  indexOfId(id: string): number;
  /** Sorts by a sort model: what is in flight is aborted, the blocks asked again. */
  setSortModel(m: any[]): void;
  /** Filters by a filter model: what is in flight is aborted, the blocks asked again. */
  setFilterModel(m: Record<string, any>): void;
  /** Filters by words (the server decides where it looks). */
  setQuickFilter(q: string): void;
  /** Sets the row groups, values and pivot the requests carry. */
  setGrouping(s: { rowGroupCols: string[]; valueCols: any[]; pivotCols: string[]; pivotMode: boolean }): void;
  /** Opens or closes a group row (its level loads when it comes into view). */
  setExpanded(keys: string[], open?: boolean): void;
  /** Opens every group or tree node down to a level as it loads (0: all closed; 99 or Infinity: all), forgetting single opens and closes. A level is asked of the server only when its rows come into view. */
  expandToLevel(level: number): void;
  /** Drops cached blocks and asks again: every level, or one level and those under it. */
  refresh(o?: { keys: string[]; purge: boolean }): void;
  /** Forgets one block (its rows are asked again when they are in view); the row count is kept. */
  invalidateBlock(keys: string[], block: number): boolean;
  /** Forgets everything held (blocks, counts, open groups' levels kept open) and aborts what is in flight: the next draw asks again. */
  purge(): void;
  /** A server's "data changed" notice (drishti-data's live feed): {purge: true} forgets everything; {keys} a level (and those under it); {keys, blocks} only those blocks; {rows: [ids]} the blocks holding those rows. The rows on screen are asked again at the next draw. */
  dataChanged(notice: { purge: boolean; keys: string[]; blocks: number[]; rows: string[] }): string;
  /** The keys of the node or group a loaded row opens, or null when it opens nothing (a leaf). */
  childKeys(lv: Level, r: Record<string, any>): string[] | null;
  /** How many rows are displayed (an estimate while a level's count is not known). */
  rowCount(): number;
  /** The row at a display index: the data when its block is in, else a placeholder ({loading: true}); asks for the block. */
  rowAt(i: number): Record<string, any> | null;
  /** Asks for the blocks of a range of display rows (a renderer calls it with the viewport's rows). */
  ensureRange(first: number, last: number): Promise<void>;
  /** Loads one block of a level (once; a block in flight is shared). */
  ensureBlock(levelKey: string, block: number): Promise<void>;
  /** How many blocks are held, and how many are being asked for. */
  cacheStats(): { blocks: number; inFlight: number };
  [member: string]: any;
}
/** A data source over rows held in memory (tests, demos, and a page that wants the server-side model's paging over local data): sorts, filters and groups as a server would, with an optional delay. With getTreePath it answers tree data a level at a time, as a server would: a request with treeData and groupKeys [k1..kn] gets the children of that node, each the row whose path ends there (or, for a node no row names, {[keyField]: key}) with treeGroup (it has children), treeKey (its key) and childCount; use hasChildren: (r) => r.treeGroup and getTreeKey: (r) => r.treeKey. */
export declare function memoryDatasource(rows: Record<string, any>[], o?: { delay: number; columns: ColumnModel; getTreePath: ((a0: Record<string, any>) => string[]); keyField: string }): Datasource & { calls: BlockRequest[] };
/** The tallest scrolled height used (px); Firefox's limit is near 17.9 million. */
export declare const MAX_SCROLL_HEIGHT: number;
/** The first index whose left edge is past x (binary search of the edges, offsets[0] = 0, offsets[n] = the total). */
export declare function columnAt(offsets: (Float64Array | number[]), x: number): number;
/** The scroll arithmetic of a grid's body. */
export declare class Viewport {
  constructor(o?: { rowHeight: number; height: number; width: number; overscanRows: number; overscanColumns: number; maxScrollHeight: number });
  /** Makes a row taller than the rest by px (a list cell expanded in place); 0 gives it the usual height back. Virtual scrolling stays exact: the rows' tops, the scrolled height and the rows in view all count the extra. */
  setExtra(index: number, px: number): boolean;
  /** Every row has the usual height again. */
  clearExtras(): boolean;
  /** The px a row is taller than the usual height. */
  extra(index: number): number;
  /** The height of a row (px). */
  heightOf(index: number): number;
  /** The real top of a row (px from the first row's top). */
  rowTop(index: number): number;
  /** The row holding a real offset (px from the first row's top), clamped to the rows. */
  indexAt(y: number): number;
  /** Sets the size of the view (px). */
  resize(width: number, height: number): void;
  /** Sets how many rows there are. */
  setRowCount(n: number): void;
  /** The real height of every row (px). */
  contentHeight(): number;
  /** The height the scroller is given (the real one, capped). */
  scrollHeight(): number;
  /** The largest scroll position. */
  maxScrollTop(): number;
  /** Scrolls (clamped). */
  scrollTo(top: number, left?: number): void;
  /** The rows to draw now: first to last (inclusive, overscan included), and where the first goes (px from the scroller's top). */
  rows(): { first: number; last: number; offset: number; firstVisible: number; lastVisible: number };
  /** The scrollTop that shows a row (the least scroll that brings it into view; null when it is in view already). */
  scrollToRow(index: number): number | null;
  /** The middle columns to draw for the scroll position, given their edges (ColumnModel.layout().centerOffsets) and the room the pinned columns take. */
  columns(offsets: (Float64Array | number[]), pinnedWidth?: number): { first: number; last: number };
  [member: string]: any;
}
/** Rows and cell ranges selected. */
export declare class SelectionModel {
  constructor(o?: { mode: ('single' | 'multiple' | 'none') });
  /** A click on a row: alone it selects only that row; ctrl toggles it; shift selects the run from the anchor. */
  clickRow(index: number, idAt: ((a0: number) => string | null), mods?: { ctrl: boolean; shift: boolean }): void;
  /** Selects every given id (the filtered rows'), or clears. */
  selectAll(ids?: Iterable<string>): void;
  /** Whether a row is selected. */
  isSelected(id: string): boolean;
  /** The selected ids, in the order they were selected. */
  selectedIds(): string[];
  /** Starts a cell range at a cell (ctrl: as another range, else replacing). */
  startRange(row: number, col: number, mods?: { ctrl: boolean }): void;
  /** Stretches the last range from its anchor to a cell (a drag, or Shift+click, or Shift+arrows). */
  extendRange(row: number, col: number): void;
  /** Forgets every range. */
  clearRanges(): void;
  /** Whether a cell is in a range. */
  inRange(row: number, col: number): boolean;
  [member: string]: any;
}
/** The figures of the selected cells for the status line: how many cells, how many numbers, and their sum, average, min and max. When a number comes from a non-additive column (VaR, ES, a ratio) the sum and average are not given (null) and `warning` says why, in words. */
export declare function rangeStats(ranges: CellRange[], valueAt: ((a0: number, a1: number) => any), columnAt: ((a0: number) => { header: string; additive: boolean })): { cells: number; count: number; sum: number | null; avg: number | null; min: number | null; max: number | null; nonAdditive: string[]; warning: string | null };
/** Cells as TSV, Excel's paste format: rows by line, cells by tab; a cell with a tab, a line break or a quote is quoted ("" for a quote). */
export declare function toTsv(grid: any[][]): string;
/** The cells of the ranges as rows of text (each range's rows under the previous), for a copy. */
export declare function rangeCells(ranges: CellRange[], textAt: ((a0: number, a1: number) => string), o?: { headers: ((a0: number) => string) }): string[][];
/** The focused cell and the keys' meaning. */
export declare class GridNavigator {
  constructor(grid: { rowCount: (() => number); columnCount: (() => number); pageSize: (() => number); isGroup: ((a0: number) => boolean); isExpanded: ((a0: number) => boolean); explain: boolean });
  /** Puts the focus on a cell (clamped), or nowhere (null). */
  setFocus(row: number | null, col?: number): { row: number; col: number } | null;
  /** What a key does. */
  handleKey(e: { key: string; ctrlKey: boolean; metaKey: boolean; shiftKey: boolean; altKey: boolean }): KeyResult;
  /** The keys as words for a help line ("Arrows: move · Shift+Arrows: select a range · ..."), the same in every layout. */
  static help(): { keys: string; does: string }[];
  [member: string]: any;
}
/** The name of a key press as the help line writes it (drishti-core's keyName). */
export declare function keyLabel(e: KeyboardEvent): string;
/** The grid model. */
export declare class GridModel extends GridModelBase {
  constructor(o: GridOptions);
  /** How many rows are shown (groups and pivot rows included). */
  rowCount(): number;
  /** The row at a display index: a leaf or group of the row model, or a pivot entry ({kind: 'pivot', entry}). */
  rowAt(i: number): Record<string, any> | null;
  /** The shown columns: in grid mode the visible columns (pinned first); in pivot mode the row heading column, then the pivot's result columns (one per column member, total and value). */
  shownColumns(): Record<string, any>[];
  /** A cell's raw value (a group's figure; a pivot cell's figure). */
  cellValue(r: number, c: number): any;
  /** A cell's text as shown (formatted; a group's first cell its member and count; a pending figure "…"). */
  cellText(r: number, c: number): string;
  /** Sorts by a sort model. */
  setSortModel(model: { colId: string; sort: string }[]): void;
  /** What a restricted column is refused: the entries of a sort, filter or group request that name one are dropped, and one `refused` event says so in words ({what, columns, words}); a call that names nothing restricted passes unchanged. */
  allowed(what: ('sort' | 'filter' | 'group'), list: any[], idOf: ((a0: any) => string)): any[];
  /** A restricted column asked to sort, filter or group: refused, in words, on the `refused` event (the view says it). */
  refuse(what: ('sort' | 'filter' | 'group'), cols: Record<string, any> | Record<string, any>[]): void;
  /** A header click: none, ascending, descending (Shift: adds to the sort). */
  toggleSort(colId: string, multi?: boolean): { colId: string; sort: string }[];
  /** Filters by a filter model. */
  setFilterModel(model: Record<string, Record<string, any>>): void;
  /** Filters by words across the shown columns. */
  setQuickFilter(q: string): void;
  /** Sets the advanced filter (E25): a condition over several columns with AND, OR and NOT, as text (`Desk = 'RATES' AND (Qty > 5 OR Qty < -5)`) or a tree ({join, conditions} / {not, condition} / {column, op, value}); null or an empty text clears it. It narrows the rows beside the column filters. */
  setAdvancedFilter(input: (string | Record<string, any> | null)): { ok: boolean; error: string | null; text: string };
  /** The advanced filter's tree (a copy), or null. */
  getAdvancedFilter(): Record<string, any> | null;
  /** The advanced filter as text ('' for none). */
  advancedText(): string;
  /** The cells of the rows shown whose text has the words (case and accents ignored), in reading order: what a find in the grid walks. */
  findCells(text: string, limit?: number): { row: number; col: number }[];
  /** Follows a filter bar (drishti-inputs) or any page part that emits the filter model on a bus under the topic 'ui.filter.<channel>': each payload's filters on this grid's columns (by id or field) become its filter model, and its quick filter the grid's; filters on fields this grid has not are left out. */
  followFilters(bus: import('../drishti-kernel/drishti-kernel').EventBus, o?: { channel: string; source: string }): (() => void);
  /** Groups rows (grid mode). */
  setRowGroups(colIds: string[]): void;
  /** Opens or closes the group at a display row (a row group or a pivot row). */
  toggleRow(r: number, open?: boolean): Promise<void>;
  /** The id of a display row: a leaf's id, a pivot row's (pivot:<kind>:<key>, so the rows of a pivot may be selected too); null for a group, a pivot's heading line or a placeholder. */
  idAt(r: number): string | null;
  /** Whether the grid has master-detail rows (GridOptions.detail). */
  detailEnabled(): boolean;
  /** A key press on the grid: moves the focus, changes the selection and runs the action the layout needs no part in layout does (copy text to the clipboard, start an edit, show an Explain). */
  key(e: KeyboardEvent): { handled: boolean; action: string | null; focus: Record<string, any> | null; copy: string | null };
  /** Where Ctrl+Arrow goes from a cell, in the direction (dr, dc), as a spreadsheet does: from a filled cell with a filled neighbour to the last filled cell of the run; otherwise to the next filled cell; otherwise to the edge of the grid. */
  edgeOf(r: number, c: number, dr: number, dc: number): { row: number; col: number };
  /** Selects a whole column as a cell range (every row, the shown column c); Ctrl adds it to the ranges already selected. */
  selectColumn(c: number, mods?: { ctrl: boolean }): CellRange | null;
  /** Selects a whole row as a cell range (every shown column of the display row r); Ctrl adds it. It is the cells, not the row's selection by id. */
  selectRowCells(r: number, mods?: { ctrl: boolean }): CellRange | null;
  /** Selects a rectangle of cells (display rows by shown columns), clamped to the grid; Ctrl adds it to the ranges already selected. The focus goes to its first cell and rangeAnchor to its first corner, so Shift+arrows stretch it. */
  selectRange(r1: number, c1: number, r2: number, c2: number, mods?: { ctrl: boolean }): CellRange | null;
  /** The cell ranges selected, as copies ({r1, c1, r2, c2}, display rows by shown columns). */
  getRanges(): CellRange[];
  /** Selects every row that passes the filters (client-side), or clears. */
  selectAll(): void;
  /** The cells to copy as rows of text: the ranges (each under the previous), else the focused cell; numbers raw, so Excel reads them as numbers; a masked cell as its mask words (never the value); the grid's clipboard.processCellForClipboard may change each text. */
  copyBlock(o?: { headers: boolean }): string[][];
  /** The selected cells as TSV (the ranges, else the focused cell): numbers raw, so Excel reads them as numbers. */
  copy(o?: { headers: boolean }): string;
  /** The figures of the selected range for the status line (count, sum, average, min, max; a non-additive column warns instead of summing). */
  rangeStats(): Record<string, any>;
  /** A cell's context for Explain: the row (or a pivot cell's coordinates), the column or measure, the value, and whether the figure is additive. */
  cellContext(r: number, c: number): GridCellContext | null;
  /** Explains a cell through the grid's Explain hook (rejects when the grid has none). */
  explain(r: number, c: number): Promise<any>;
  /** Listens to a typed event (GRID_EVENTS) or to changed. */
  on(name: string, fn: ((a0: Record<string, any>, a1: string) => void)): (() => void);
  /** The element the grid's events are dispatched on as DOM CustomEvents (drishti:cell-clicked ...): the web component's host. */
  setEventTarget(el: EventTarget | null): void;
  /** A click on a cell (a layout calls it): focus, the range, the row's selection, and cellClicked. */
  cellClicked(r: number, c: number, mods?: { ctrl: boolean; shift: boolean }): void;
  /** A double click on a cell: cellDoubleClicked (a layout starts an edit or opens a group). */
  cellDoubleClicked(r: number, c: number): void;
  /** An edit: a leaf's value of an editable column set, validated, as an edit transaction (rows updated by id, cellValueChanged and editTransaction told, kept for undo); the write-back hook, when there is one, hears it. */
  setCellValue(r: number, c: number, value: any): boolean;
  /** Adds, changes and removes rows by id at once (rows held in the page); the rowsChanged event says what changed, cell by cell. */
  applyChanges(changes: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): { added: number; updated: number; removed: number; changes: any[] };
  /** Gathers changes with the others of the next few milliseconds and applies them together: a live feed's thousands of updates a second become one refresh. */
  queueChanges(changes: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): Promise<Record<string, any>>;
  /** The earlier spelling of applyChanges (until 6.0.0). @deprecated use applyChanges */
  applyTransaction(tx: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): { added: number; updated: number; removed: number; changes: any[] };
  /** The earlier spelling of queueChanges (until 6.0.0). @deprecated use queueChanges */
  applyTransactionAsync(tx: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): Promise<Record<string, any>>;
  /** Applies the gathered changes now. */
  flushTransactions(): Record<string, any> | null;
  /** A cell's flash after a live change: up, down or null. */
  flashOf(rowId: string, colId: string): string | null;
  /** Connects a live feed (drishti_live.js: Server-Sent Events, a WebSocket, or drishti-data's live sources). */
  connectLive(feed: { subscribe: ((a0: ((a0: Record<string, any>) => void)) => (() => void)) }): (() => void);
  [member: string]: any;
}
/** A new grid model. */
export declare function createGridModel(o: GridOptions): GridModel;
/** The layouts a grid is drawn in (the visual shell; the model is the same). */
export declare const LAYOUTS: readonly string[];
/** The densities, with their row heights in px. */
export declare const DENSITIES: any;
/** The media type of an Excel workbook (the file the grid's exports hand out). */
export declare const XLSX_TYPE: string;
/** Puts a pivot answer's grand total row where a view asks (its pivotOptions' grandTotalAt): 'top', 'bottom', or 'none' (left out); anything else keeps the answer's own place (with the subtotals: below them at the bottom, above them at the top). */
export declare function placeGrandRow(answer: Record<string, any> | null, where?: ('top' | 'bottom' | 'none')): void;
/** The pivot, the export and the kept state of a grid model; GridModel adds the rest (rows, columns, selection, keys, editing). */
export declare class GridModelBase {
  /** Turns pivot mode on or off; on, the wells' view is computed (or asked). */
  setPivotMode(on: boolean): Promise<void>;
  /** Sets the view's other parts (sort per level, top N, subtotals above or below, value filters, source, provider options). */
  setPivotOptions(extra: Record<string, any>): Promise<void>;
  /** The pivot view now: the wells, the grid's member filters, the open state and the options. */
  pivotView(): Record<string, any>;
  /** Computes the pivot: in the browser for client-side rows (the non-additive measures then asked of the server, when serverPivot is given), else asked of the server. A value filter is applied either way. */
  runPivot(): Promise<void>;
  /** Shows a pivot answer the host fetched itself (a progressive answer's first, approximate one; a live patch; an answer a page holds), in the server's PivotAnswer shape. A request in flight is left alone when `o.keepAsking` (a progressive answer's exact one follows). With `o.patched` only figures moved: they flash, the open state and the columns stay. */
  showAnswer(answer: Record<string, any>, o?: { patched: boolean; keepAsking: boolean }): void;
  /** Sets the pivot's open state from a view (its expanded nodes and expandTo), without computing: a saved view given back. */
  setOpenState(view: { expanded: any[]; expandTo: Record<string, any> }): void;
  /** Opens or closes a pivot row or column group, and computes again. */
  togglePivotNode(axis: ('rows' | 'columns'), path: string[][], open?: boolean): Promise<void>;
  /** Opens every pivot node of an axis to a level. */
  expandPivotTo(axis: ('rows' | 'columns'), level: number): Promise<void>;
  /** A server's "data changed" notice: server-side rows are asked again (all, a level, blocks, or the blocks holding some rows); a server pivot is computed again. */
  dataChanged(notice: { purge: boolean; keys: string[]; blocks: number[]; rows: string[] }): string;
  /** Changes the local pivot's figures for changed rows by difference (false: compute it again). */
  applyPivotUpdates(pairs: { old: Record<string, any>; value: Record<string, any> }[]): boolean;
  /** Asks the server again for the pivot's non-additive measures (every cell), and puts the figures in. */
  refreshServerMeasures(): Promise<number>;
  /** The grid as shown, as a table to export: shown columns; in grid mode every filtered row (or the groups and their rows), in pivot mode the pivot's rows, with outline levels. */
  toTable(): import('../drishti-grid-xlsx/drishti-grid-xlsx').ExportTable;
  /** CSV text of the grid as shown. */
  exportCsv(o?: { formatted: boolean }): string;
  /** An Excel workbook of the grid as shown. The first writer (one sheet, stored) of the lazy part drishti-grid-xlsx, loaded on first use. */
  exportXlsx(o?: { sheetName: string }): Promise<Uint8Array>;
  /** A workbook of the grid as shown, with the second writer (the lazy part drishti-grid-export, loaded on first use): the grid's own sheet with its styles, a title, merged group headings, formulas, a totals row, list validation and deflate, and any more sheets. */
  exportWorkbook(o?: { sheetName: string; title: string; groups: any[]; totals: (boolean | Record<string, any>); more: Record<string, any>[]; deflate: boolean; borders: boolean }): Promise<Uint8Array>;
  /** The grid as shown as a PDF (the lazy part drishti-grid-export, loaded on first use): paper, orientation, margins, fit to the page's width or a scale, the heading row on every page, a title, a header and a footer with {page} {pages} {title} {date}. */
  exportPdf(o?: { paper: string; orientation: string; margins: (number | Record<string, any>); fit: (string | number); fontSize: number; repeatHeader: boolean; gridlines: boolean; title: string; header: Record<string, any>; footer: Record<string, any>; zebra: boolean; dir: string }): Promise<Uint8Array>;
  /** The page layout a print or PDF of the grid would have: {pages, scale, widths, ...} (drishti-grid-export's layout). */
  printLayout(o?: Record<string, any>): Promise<Record<string, any>>;
  /** The print document of the grid as shown (an HTML document with @page, a repeated heading row and rows that do not split), or, with `dialog`, the browser's print dialog. */
  printGrid(o?: Record<string, any>): Promise<(string | { pages: number })>;
  /** CSV of the grid as shown, with the options of drishti-grid-export (separator, quote all, line ending, decimal comma, no heading). */
  exportCsvWith(o?: Record<string, any>): Promise<string>;
  /** The file the host's server makes of what the grid shows (every row, not the rows in the page): the hook gets the state and the shown columns. */
  exportOnServer(hook: ((a0: Record<string, any>) => any), o?: { format: ('xlsx' | 'csv'); sheetName: string }): Promise<(string | Uint8Array | Blob)>;
  /** Sets the density (the row height follows). */
  setDensity(d: ('comfortable' | 'compact' | 'terminal')): void;
  /** Sets a row height of any size (16 to 160 px) in place of the density's, or null to go back to the density's (grid parity E38). */
  setRowHeight(px: number | null): void;
  /** Sets theme parameters of this grid only (see THEME_PARAMETERS): the ones given change, a value of null or '' clears one. Throws on a problem. */
  setTheme(params: Record<string, (string | number | null)>): void;
  /** Sets the layout's name (the shell draws it; nothing in the model changes). */
  setLayout(l: ('wells' | 'panel' | 'terminal')): void;
  /** One figure of a column over some of the rows the grid holds, computed from those rows' own values (never from other figures): the rows that pass the filters (the default) or the selected rows. A weighted average takes the column's aggWeight. Rows the browser does not hold (a server model) give null. */
  aggregateOver(colId: string, func?: string, scope?: ('filtered' | 'selected')): any;
  /** Everything a person set, to keep with a view or a link: columns, sort, filters, wells, pivot mode and open state, layout, density. */
  getState(): Record<string, any>;
  /** Gives back a kept state. */
  setState(s: Record<string, any>): Promise<void>;
  /** The pivot's row-header column wide enough for its labels (indented by depth), 220 px at least and 460 at most: full row labels (POS-BOOK-RATES-3~CORP-BOND-ALLY-4.25-2031), a longer one ends with … and its full path in its tooltip. */
  headWidth(): number;
  [member: string]: any;
}
/** Every event a grid emits, by name. */
export declare const GRID_EVENTS: readonly string[];
/** The DOM name of a grid event: "drishti:" and the name in kebab case (cellClicked: drishti:cell-clicked). */
export declare function domEventName(name: string): string;
/** The live side of a grid model: its events, transactions, batching, flashes, the feed and the server's totals. */
export declare class GridLive {
  constructor(grid: Record<string, any>, o?: { asyncWaitMs: number; flashMs: number; serverDebounceMs: number; now: (() => number) });
  /** Emits a typed event on the bus and, when there is one, on the grid's element. */
  emit(name: string, detail?: Record<string, any>): void;
  /** Applies a transaction now and tells everyone (rowsChanged, with every changed cell). */
  apply(tx: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): { added: number; updated: number; removed: number; changes: RowChange[] };
  /** Queues a transaction to apply with the others that arrive within asyncWaitMs (one refresh for many updates; a row's last update wins; adds and removes keep their order). */
  applyAsync(tx: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): Promise<Record<string, any>>;
  /** Applies the queued transactions now as one. */
  flush(): Record<string, any> | null;
  /** A cell's flash: up or down while the change is younger than flashMs, else null. */
  flashOf(rowId: string, colId: string): string | null;
  /** Asks the server now for the non-additive figures that went stale (group totals through serverGroupTotals; a pivot's through serverPivot). */
  askServer(): Promise<void>;
  /** Connects a live feed (drishti_live.js): transactions are batched into the rows in the page, dataChanged notices refresh server-side rows, a rows message replaces every row. */
  connect(feed: { subscribe: ((a0: ((a0: Record<string, any>) => void)) => (() => void)) }): (() => void);
  [member: string]: any;
}
/** Every earlier spelling: old, new, kind, since, removed and (for a changed shape) convert. */
export declare const RENAMED: any;
/** A class rule map ({className: rule}) as the list form [{when: rule, class: className}]. */
export declare function rulesFromMap(map: Record<string, (((...args: any[]) => any) | DataRule)>): ({ when: (((...args: any[]) => any) | DataRule); class: string })[];
/** A column definition with its earlier spellings moved to the new names (the same object when it has none). */
export declare function renamedColumn(def: Record<string, any>, quiet?: boolean): Record<string, any>;
/** The grid's options (the model's and the view's) with their earlier spellings moved to the new names (the same object when it has none). Also the pivot options (`pivotOptions`), whose `grandTotalAt` is the view option's. */
export declare function renamedOptions(o: Record<string, any>, quiet?: boolean): Record<string, any>;
/** A wells value ({colId, agg}) with its earlier spelling of the function moved (a saved view written before 5.0.0). */
export declare function renamedValue(v: Record<string, any>): Record<string, any>;
/** The event's name now: an earlier spelling is said once and answered with its new name. */
export declare function renamedEvent(name: string): string;
/** The earlier name of an event (its DOM event is sent under that name too until the removal), or null. */
export declare function earlierEvent(name: string): string | null;
/** Says once that an earlier method name was called, with its new name and removal from the table. */
export declare function renamedMethod(old: string): string;
/** The editors a column may name; a column without one gets its type's. 'code' is a formula: drishti-inputs' one-line CodeEditor (the column's codeMode, default Rachana, and its complete hook) when that library is on the page, else text. */
export declare const EDITORS: readonly string[];
/** A column's editor: its editor, else checkbox for a boolean, date for a date, number for a number, select when it has options, text. */
export declare function editorOf(col: Record<string, any>): string;
/** Text read as a column's value: {value} or {error} in words. */
export declare function parseCellText(col: Record<string, any>, text: string, o?: { locale: string }): { value: any; error: string | null };
/** A value's problem in words for a column, or null: required, min, max, maxLength, options, and the column's validate(value, row) (which answers a message, true or null for fine, false for "is not valid"). */
export declare function validateCell(col: Record<string, any>, v: any, row: Record<string, any>): string | null;
/** Tab-separated text (what Excel and the grid copy) as rows of cells: quoted cells may hold tabs, new lines and doubled quotes; a final line break is not an empty row. */
export declare function parseTsv(text: string): string[][];
/** The editing of a grid model: what may change, transactions, undo and redo, paste, write-back and four eyes. */
export declare class GridEditing {
  constructor(grid: Record<string, any>, o?: { writeBack: ((a0: EditTransaction) => Promise<{ status: string; proposalId: string; message: string }>); fourEyes: boolean; locale: string; undoLimit: number });
  /** A cell's mark and its words (a live edit's states); a cell with a pending mark is not edited again until it is cleared. */
  setMark(rowId: string, colId: string, mark: string | null, note?: string): void;
  /** A cell's words for its mark, or null. */
  noteOf(rowId: string, colId: string): string | null;
  /** Whether a shown cell may be edited. */
  canEdit(r: number, c: number): boolean;
  /** A cell's mark: edited (changed here), proposed (waiting for a second person), or null. */
  markOf(rowId: string, colId: string): string | null;
  /** The edits of shown cells as a transaction's cells, validated: {edits, problems}. */
  plan(cells: { r: number; c: number; value: any }[]): { edits: CellEdit[]; problems: { r: number; c: number; message: string }[] };
  /** Applies cell edits as one transaction (validated first: any problem refuses them all), tells the write-back hook. */
  commit(cells: { r: number; c: number; value: any }[], source?: string): Promise<EditTransaction>;
  /** Applies prepared edits (by row and column id) as one transaction. */
  apply(edits: CellEdit[], source: string): Promise<EditTransaction>;
  /** Whether edits are kept as unsaved changes until commitBatch (the option editing.batch). */
  isBatch(): boolean;
  /** The unsaved changes: one per cell, from what it held to what it holds now. */
  batchEdits(rowIds?: string[]): CellEdit[];
  /** The rows with unsaved changes. */
  dirtyRows(): string[];
  /** What is wrong with the unsaved changes, in words: {rowId, colId, field, message} per cell the column's rules refuse in its row as it is now. */
  batchProblems(rowIds?: string[]): { rowId: any; colId: string; field: string; message: string }[];
  /** Sends the unsaved changes as one transaction (source batch) to the write-back hook, validated first: a problem sends nothing. */
  commitBatch(rowIds?: string[]): Promise<EditTransaction>;
  /** Puts the old values back and forgets the unsaved changes. */
  discardBatch(rowIds?: string[]): number;
  /** Takes the last transaction back (a new transaction, source undo). */
  undo(): Promise<EditTransaction | null>;
  /** Does the last undone transaction again. */
  redo(): Promise<EditTransaction | null>;
  /** Whether there is something to undo and to redo. */
  history(): { undo: number; redo: number };
  /** A four-eyes proposal decided: approved keeps the values (marked edited), rejected puts the old ones back. */
  resolveProposal(proposalId: string, decision: ('approved' | 'rejected')): boolean;
  /** Pasted text (tab-separated) from a cell down and right; one value over a larger range fills it. Cells that cannot be edited are skipped; values that do not read or are not valid are left out and listed. One transaction. */
  paste(text: string, at: { r: number; c: number; r2: number; c2: number }): Promise<{ transaction: EditTransaction | null; pasted: number; skipped: number; problems: { r: number; c: number; message: string }[] }>;
  /** A block of cell text (rows of cells, as read from tab-separated text or an HTML table) pasted from a cell down and right; a block smaller than the range is repeated over it. Several ranges: the block lands in each, a cell once. The grid's clipboard.processCellFromClipboard may change each text. Cells that cannot be edited are skipped; values that do not read or are not valid are left out and listed. One transaction. */
  pasteBlock(grid: string[][], at: Record<string, any>): Promise<Record<string, any>>;
  /** Empties the editable cells of a range (Delete); a required cell is left as it is and listed. */
  clear(range: { r1: number; c1: number; r2: number; c2: number }): Promise<{ transaction: EditTransaction | null; problems: any[] }>;
  /** Empties the editable cells of several ranges as one transaction (a cut: the copy is made first, by the view); a required cell is left as it is and listed. */
  clearRanges(ranges: Record<string, any>[], source?: string): Promise<Record<string, any>>;
  [member: string]: any;
}
/** Whether a value is the Data Protocol's mask ({"$masked": true}): a value the reader may not see. */
export declare function isMaskedValue(v: any): boolean;
/** The theme parameters of a grid and the CSS custom property each one sets on that grid's element only (no other grid, no page). */
export declare const THEME_PARAMETERS: any;
/** The smallest row height (px) a grid takes. */
export declare const ROW_HEIGHT_MIN: number;
/** The largest row height (px) a grid takes. */
export declare const ROW_HEIGHT_MAX: number;
/** The comparisons a class rule written as data uses. */
export declare const CLASS_RULE_OPS: any;
/** The parameters of a theme that are not valid, in words (none: an empty list). A value is a plain length or colour (letters, digits, #, %, ., commas, brackets; no url, no expression, no variable that is not a Drishti token). */
export declare function themeProblems(params: Record<string, string | number>): string[];
/** The style of a theme: custom property to value, for the parameters that are set (a cleared one is left out). Throws on a problem. */
export declare function themeStyle(params: Record<string, string | number>): Record<string, string>;
/** A row height in pixels (a whole number, 16 to 160), or null for the density's own. */
export declare function rowHeightOf(px: number | null | undefined): number | null;
/** One class rule written as data: `{field, op, value}` (a row rule names a field; a cell rule leaves it out and tests the cell's own value), a list of them (all must hold), or `{any: [rules]}`; a function is kept as it is (value or row, and the row). */
export declare function compileRule(rule: (((...args: any[]) => any) | DataRule), cell: boolean): ((a0: any, a1: Record<string, any>, a2: number) => boolean);
/** The class names whose rule holds for a row or a cell. `rules` is a list of `{when, class}`, the form of a cell's `cellRules` and of a grid's `rowRules` (a class name of letters, digits, - and _ only; the others are dropped); a map `{className: rule}` is read as the same list. A rule that throws does not hold. */
export declare function classesFor(rules: (({ when: (((...args: any[]) => any) | DataRule); class: string })[] | Record<string, (((...args: any[]) => any) | DataRule)>), value: any, row: Record<string, any>, index: number, cell?: boolean): string;

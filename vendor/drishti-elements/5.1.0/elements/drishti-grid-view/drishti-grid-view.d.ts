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
/* drishti-grid-view 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface CellDrawOptions {
  showValue?: boolean;
}
export interface ExplainState {
  row: number;
  col: number;
  loading: boolean;
  result: (Record<string, any> | string | Node) | null;
  error: Error | null;
}
export interface HeaderSpan {
  start: number;
  end: number;
  label: string;
  group: Record<string, any> | null;
}
export interface ConditionalFormat {
  column?: string;
  measure?: string;
  type: ('colourScale' | 'dataBar' | 'threshold' | 'top');
  colour?: string;
  op?: string;
  value?: number;
  value2?: number;
  percent?: number;
  tone?: ('good' | 'warn' | 'bad');
}
export interface MenuItem {
  id?: string;
  label?: string;
  key?: string;
  icon?: string;
  checked?: boolean;
  disabled?: boolean;
  why?: string;
  heading?: string;
  sep?: boolean;
  keep?: boolean;
  input?: { placeholder: string; value: string };
}
/** A value of a pivot's wells. */
export interface GridPivotValue {
  colId: string;
  agg?: string;
}
/** A filter of a pivot's wells. */
export interface GridPivotFilter {
  colId: string;
  filter?: import('../drishti-values/drishti-values').ColumnFilter | null;
}
/** The wells a grid starts as a pivot with. */
export interface GridPivotStart {
  rows?: string[];
  columns?: string[];
  values?: GridPivotValue[];
  filters?: GridPivotFilter[];
}
/** The order of a pivot dimension's members. */
export interface GridPivotSort {
  by: string;
  desc?: boolean;
}
/** The first n members of a pivot dimension. */
export interface GridPivotTop {
  n: number;
  by?: string;
}
/** A pivot's members kept by their figure. */
export interface GridPivotValueFilter {
  dim: string;
  op: string;
  by?: string;
  value?: (string | number | boolean | null);
  valueTo?: (string | number | boolean | null);
}
/** How deep a pivot is open at the start. */
export interface GridPivotExpand {
  rows?: number;
  columns?: number;
}
/** The pivot view's other parts at the start. */
export interface GridPivotParts {
  sort?: Record<string, GridPivotSort>;
  top?: Record<string, GridPivotTop>;
  subtotals?: ('below' | 'above');
  valueFilters?: GridPivotValueFilter[];
  expandTo?: GridPivotExpand;
  grandTotalAt?: ('top' | 'bottom' | 'none');
  columnTotals?: boolean;
}
/** Rows by page. */
export interface GridPagination {
  pageSize?: number;
  sizes?: number[];
  page?: number;
}
/** A page's functions for what is copied and pasted. */
export interface GridClipboard {
  processCellForClipboard?: ((a0: Record<string, any>) => string);
  processCellFromClipboard?: ((a0: Record<string, any>) => any);
}
/** Cell editing. */
export interface GridEditing {
  writeBack?: ((a0: Record<string, any>) => Promise<Record<string, any>>);
  fourEyes?: boolean;
  undoLimit?: number;
  batch?: boolean;
}
/** A pane of the host's own in the side panel. */
export interface GridHostPane {
  id: string;
  label: string;
  render: ((a0: HTMLElement, a1: Record<string, any>) => void);
}
/** The side panel. */
export interface GridSidePanel {
  panes?: (('columns' | 'filters' | GridHostPane))[];
  open?: string;
}
/** A status line item of the host's own. */
export interface GridStatusItem {
  id: string;
  align?: ('left' | 'right');
  text: ((a0: Record<string, any>) => string);
}
/** A message over the rows. */
export interface GridOverlay {
  kind?: ('loading' | 'error' | 'custom');
  text?: string;
  render?: ((a0: HTMLElement) => void);
}
/** Rows dragged by a grip. */
export interface GridRowDrag {
  group?: string;
  multi?: boolean;
  mode?: ('move' | 'copy');
  managed?: boolean;
  accept?: boolean;
  dropZone?: (HTMLElement | string);
  onDrop?: ((a0: Record<string, any>) => void);
  canDrop?: ((a0: Record<string, any>) => boolean);
}
/** Charts of the grid. */
export interface GridCharts {
  open?: ('range' | 'pivot');
  dock?: ('right' | 'bottom');
  crossFilter?: boolean;
  choice?: Record<string, any>;
}
export type GridViewOptions = import('../drishti-grid-model/drishti-grid-model').GridOptions & {
  layout?: ('wells' | 'panel' | 'terminal');
  density?: ('comfortable' | 'compact' | 'terminal');
  title?: string;
  subtitle?: string;
  label?: string;
  pivot?: GridPivotStart;
  pivotOptions?: GridPivotParts;
  pagination?: (boolean | GridPagination);
  clipboard?: GridClipboard;
  pinTotals?: boolean;
  grandColumn?: boolean;
  columnGroupTotals?: boolean;
  conditionalFormats?: ConditionalFormat[];
  checkboxes?: boolean;
  editors?: Record<string, ((a0: Record<string, any>) => Record<string, any>)>;
  drillThrough?: ((a0: Record<string, any>) => (Promise<Record<string, any>[]> | Record<string, any>[]));
  members?: ((a0: string) => (Promise<{ text: string; count: number }[]> | any[]));
  phoneWidth?: number;
  autoHeight?: (boolean | number);
  fitRows?: number;
  pinnedTopRows?: Record<string, any>[];
  pinnedBottomRows?: Record<string, any>[];
  exportServer?: ((a0: Record<string, any>) => any);
  exportTitle?: string;
  stickyGroups?: boolean;
  groupFooters?: boolean;
  groupFooterLabel?: string;
  groupDisplay?: ('first' | 'wide');
  grandTotalAt?: ('top' | 'bottom');
  grandTotal?: Record<string, (string | number | boolean | null)>;
  grandTotalLabel?: string;
  fillHandle?: boolean;
  rowNumbers?: boolean;
  rangeHandle?: boolean;
  columnGroupsClosed?: string[];
  headingDrag?: boolean;
  groupWell?: boolean;
  sidePanel?: (boolean | GridSidePanel);
  statusItems?: (('rows' | 'selected' | 'filtered' | GridStatusItem))[];
  menuItems?: { column: any[]; cell: any[] };
  cellNotes?: (boolean | Record<string, Record<string, string>>);
  pinRows?: boolean;
  overlay?: ('loading' | 'error' | 'custom' | GridOverlay);
  alignWith?: Record<string, any>[];
  rowDrag?: (boolean | GridRowDrag);
  headingLines?: number;
  getRowHeight?: ((a0: Record<string, any>, a1: number) => number | null);
  rowHeightRules?: ({ when: (import('../drishti-grid-model/drishti-grid-model').DataRule | ((...args: any[]) => any)); height: number })[];
  fullWidthRow?: (((a0: Record<string, any>, a1: number) => string | null | { when: (import('../drishti-grid-model/drishti-grid-model').DataRule | ((...args: any[]) => any)); text: string }));
  editing?: GridEditing;
  filterRow?: boolean;
  advancedFilter?: boolean;
  findInGrid?: boolean;
  getRowClass?: ((a0: Record<string, any>) => string | null);
  getRowData?: ((a0: Record<string, any>) => Record<string, any> | null);
  hierarchies?: { id: string; title: string; levels: { field: string; label: string }[] }[];
  showAs?: ({ id: string; label: string; needs: string | null })[];
  views?: ViewsHook;
  customize?: boolean;
  ribbon?: boolean;
  pivotToggle?: boolean;
  toolbarItems?: HTMLElement[];
  quietStatus?: boolean;
  valueOptions?: ((a0: Record<string, any>, a1: Record<string, any>) => { items: Record<string, any>[]; run: ((a0: string) => void) });
  customFunctions?: { name: string; label: string }[];
  formulaEditor?: ((a0: { formula: string; field: Record<string, any>; value: Record<string, any>; done: ((a0: string, a1: string) => void) }) => void);
  charts?: (boolean | GridCharts);
  model?: import('../drishti-grid-model/drishti-grid-model').GridModel;
  chrome?: boolean;
  /** @deprecated use alignWith (an earlier spelling; removed in 6.0.0) */
  alignedGrids?: any;
  /** @deprecated use sidePanel (an earlier spelling; removed in 6.0.0) */
  sideBar?: any;
  /** @deprecated use statusItems (an earlier spelling; removed in 6.0.0) */
  statusPanels?: any;
  /** @deprecated use filterRow (an earlier spelling; removed in 6.0.0) */
  floatingFilters?: any;
  /** @deprecated use grandTotalAt (an earlier spelling; removed in 6.0.0) */
  grandTotalRow?: any;
};
export interface ViewsHook {
  list: (() => Promise<{ ready: ViewEntry[]; mine: ViewEntry[]; shared: ViewEntry[] }>);
  open: ((a0: ViewEntry) => void);
  save: ((a0: string, a1: ('personal' | 'shared'), a2: string) => Promise<ViewEntry>);
  current: (() => { name: string; dirty: boolean } | null);
  revert?: (() => void);
  title?: string;
}
export interface ViewEntry {
  id: string;
  name: string;
  detail?: string;
  badge?: string;
}
/** The icon of a field in a picker. */
export declare function fieldIcon(f: Record<string, any>): string;
/** The groups of fields for a well: hierarchies, fields by folder, measures by folder, more fields (collapsed). */
export declare function fieldGroups(w: import('../drishti-grid-model/drishti-grid-model').WellsModel, well: string): import('../drishti-inputs-core/drishti-inputs-core').PickerGroup[];
/** What a pick in a well's picker (or a check in the Fields pane) does: a hierarchy on or off (its first level), one of its levels on or off, a field in or out; in Values a field is added again (several values of one field) or its last value taken away. */
export declare function pickField(v: Record<string, any>, well: string, item: Record<string, any>, child: Record<string, any> | null): void;
/** Opens a well's field picker under an anchor (R, C, V, F or a click on the well's name or +). */
export declare function openPicker(v: Record<string, any>, well: string, anchor: Element): import('../drishti-inputs-core/drishti-inputs-core').FieldPicker;
/** The View picker of a grid. */
export declare class ViewPicker {
  constructor(v: Record<string, any>);
  /** The host's views hook (GridOptions.views). */
  hook(): ViewsHook;
  /** The button in front of the line: VIEW and the open view's name (a dot when the layout changed since). */
  button(): HTMLElement;
  /** Whether it is open. */
  isOpen(): boolean;
  /** Opens the picker under an anchor (the VIEW button). */
  open(anchor: Element): Promise<void>;
  /** Closes it. */
  close(): void;
  [member: string]: any;
}
/** The floating cell editor of a drawn grid. */
export declare class CellEditor {
  constructor(view: Record<string, any>);
  /** Whether a cell is being edited. */
  isActive(): boolean;
  /** Starts editing a cell (when it may be edited); a checkbox turns at once. */
  start(r: number, c: number, o?: { initial: string }): boolean;
  /** Puts the editor over its cell again (after the rows were drawn or scrolled); hidden while the cell is out of view. */
  place(): void;
  /** Saves the editor's value (validated; a problem keeps the editor open) and moves the focus. */
  commit(move: { dr: number; dc: number } | null, leaving?: boolean): Promise<boolean>;
  /** The next cell after (r, c) that may be edited, going right (dc 1) or left (dc -1) and on to the next or the previous row; null when none. */
  nextEditable(r: number, c: number, dc: number): { r: number; c: number } | null;
  /** Leaves the cell as it was. */
  cancel(): void;
  [member: string]: any;
}
/** The view's own events (the engine's are GRID_EVENTS): dispatched on the element as drishti:<kebab-name> and on the grid's bus. */
export declare const VIEW_EVENTS: readonly string[];
/** Below this width (px) the grid is drawn for a phone. */
export declare const PHONE_WIDTH: number;
/** The terminal layout's function keys, each an action of the view. */
export declare const FUNCTION_KEYS: any;
/** The conditional formats a column may take. */
export declare const CF_TYPES: readonly string[];
/** The heading rows of columns given their labels by level: consecutive columns with the same labels down to a level share one span at that level (a member over its children, the value's name at the foot). */
export declare function headerSpans(labels: string[][]): HeaderSpan[][];
/** A pivot result column's labels by level: its members from the top (a collapsed group "Total" below its name, an open group's total "Total" under the group), "Grand total" at the top for the grand total, the value's name at the foot. */
export declare function pivotColumnLabels(col: { kind: string; colKey: string; measure: string }, entry: Record<string, any> | null, levels: number): string[];
/** Marks the spans that open and close a pivot column group: the span at a level whose members name a group that has children. */
export declare function markGroups(spans: HeaderSpan[][], entries: (Record<string, any> | null)[]): HeaderSpan[][];
/** Whether a figure is a total: a pivot row that is a grand total, a subtotal or a group's own line, a total column, a row group. */
export declare function isTotalCell(rowKind: string, colKind: string | null, expandable?: boolean): boolean;
/** The hover note of a non-additive total: the figure is the server's own for the whole group, never the sum of its parts. */
export declare function nonAdditiveNote(header: string, text: string): string;
/** How strong a colour-scale cell is: 0.08 at the least figure, 0.58 at the most (a line of one figure: the middle). */
export declare function colourScaleAlpha(v: number, min: number, max: number): number;
/** A data bar's length: the figure's share of the largest magnitude, as a percentage of the cell (at most 92, so the figure stays readable). */
export declare function dataBarWidth(v: number, maxAbs: number): number;
/** The background of a conditionally formatted cell (a CSS background-image; the colours are the theme's tokens), or null. */
export declare function cfBackground(rule: ConditionalFormat, v: any, range: { min: number; max: number; maxAbs: number }): string | null;
/** Whether a figure meets a threshold rule (op gt, ge, lt, le, eq, between). */
export declare function thresholdHit(rule: ConditionalFormat, v: number): boolean;
/** The least, most and largest magnitude of figures (non-numbers left out); null when there are none. */
export declare function figureRange(values: any[]): { min: number; max: number; maxAbs: number } | null;
/** The rule that formats a column, if any. */
export declare function ruleFor(rules: ConditionalFormat[], col: { id: string; measure: string; source: string }): ConditionalFormat | null;
/** The columns a phone shows: a grid keeps every column with the first one pinned (it scrolls across); a pivot collapses to its row headings and one value column, the grand total of the measure picked in the switcher. */
export declare function phoneColumns(display: ({ col: Record<string, any>; i: number; pin: string | null })[], pivot: boolean, measure?: string): ({ col: Record<string, any>; i: number; pin: string | null })[];
/** The measures of pivot columns, in order, once each. */
export declare function pivotMeasures(cols: Record<string, any>[]): string[];
/** The column menu's items: sort, filter (members, top N, a value filter), aggregation, hide, autosize, pin, Explain. */
export declare function columnMenuItems(c: Record<string, any>): MenuItem[];
/** The context menu's items for a cell: Explain, copy, export, chart the range, the rows behind it, pin, group. */
export declare function cellMenuItems(c: Record<string, any>): MenuItem[];
/** The terminal's command line for wells: PIVOT ROWS a b BY c VALUES d:avg FILTER e. */
export declare function commandText(wells: { rows: string[]; columns: string[]; values: { colId: string; agg: string }[]; filters: { colId: string }[] }): string;
/** Reads a command line back into wells: words name fields by id or heading (case ignored; "quoted words" for a heading with spaces); ROWS (or no keyword), BY (columns), VALUES (field:aggregation), FILTER; PIVOT and GO are skipped. */
export declare function parseCommand(text: string, fields: { id: string; header: string }[]): { wells: Record<string, any> | null; error: string | null };
/** Reads a value filter's condition as a person types it: "> 400k", ">= 1.5m", "< 0", "= 12"; null when it is not one. */
export declare function parseCondition(text: string): { op: string; value: number } | null;
/** Reads a pasted or typed list of values for an "is in a list" filter: values separated by new lines, tabs, semicolons or commas (a column pasted from Excel, a line of ids); a value in double quotes keeps its commas ("Smith, J"); blanks are dropped and a value is kept once, in the order written. */
export declare function parseValueList(text: string): string[];
/** A value filter as words: "VaR > 400,000". */
export declare function conditionText(f: { by: string; op: string; value: any; valueTo: any }, fmt?: ((a0: any) => string)): string;
/** The status bar's figures of a range, as words: count, sum, average, min and max (each formatted), or one cell's figure; a warning when a non-additive figure is in it (a sum of VaR is not a VaR). */
export declare function statusItems(s: { cells: number; count: number; sum: number | null; avg: number | null; min: number | null; max: number | null; warning: string | null; nonAdditive: string[] }, fmt: ((a0: number) => string)): { label: string; value: string; warn: boolean }[];
/** A row cell's own classes and style from its column's cellClass and cellStyle (ColumnDef): class names of letters, digits, - and _ only, and only the safe style properties (colour, background, font weight and style, alignment, decoration; no url(), no expression). */
export declare function cellLook(col: Record<string, any>, value: any, row: Record<string, any>): { cls: string; style: Record<string, string> };
/** Remembers the figures drawn and tells which changed after live data came in: up or down, while the change is younger than flashMs. */
export declare class FlashTracker {
  constructor(o?: { flashMs: number; now: (() => number) });
  /** Live data came in: the next figures drawn that differ from the last ones flash. */
  arm(): void;
  /** A figure drawn at a key (a row's identity and a column): returns its flash ({dir, age} or null). */
  seen(key: string, value: any): { dir: string; age: number } | null;
  /** The drawing is over: changes are no longer expected until arm() again. */
  settle(): void;
  /** Whether some flash is still running (the view draws again when it ends). */
  active(): boolean;
  /** Forgets every figure (a new pivot, new columns). */
  reset(): void;
  [member: string]: any;
}
/** A menu: items (drishti_grid-ui.js MenuItem) as role menu, opened at a point or under an element; the arrows move, Enter or Space runs, Escape and a click outside close; focus goes back to where it was. */
export declare class Menu {
  constructor(doc: Document, o?: { className: string; onClose: (() => void) });
  /** Whether the menu is open. */
  isOpen(): boolean;
  /** Opens the menu. */
  open(items: Record<string, any>[] | (() => Record<string, any>[]), at: { x: number; y: number; anchor: Element; label: string; run: ((a0: string, a1: any) => void); theme: Element }): HTMLElement;
  /** Closes the menu (focus back where it was when asked). */
  close(refocus?: boolean): void;
  [member: string]: any;
}
/** The hover note (a tooltip: role tooltip, described by the cell) and the short message at the grid's foot (role status). */
export declare class Notes {
  constructor(host: HTMLElement, uid: string);
  /** Shows the note under an element. */
  showTip(text: string, el: Element): void;
  /** Hides the note. */
  hideTip(): void;
  /** Says something briefly at the grid's foot. */
  say(text: string): void;
  /** Takes the note away from the page. */
  destroy(): void;
  [member: string]: any;
}
/** A small line of figures over time, as SVG (the colours are the style sheet's: .dg-spark). */
export declare function sparkline(doc: Document, values: number[], limit?: number): SVGElement;
/** Draws an Explain state into its place: 'drawer' and 'card' one column, 'split' three panes (the explanation, the worst scenarios, the trend). */
export declare function renderExplain(el: HTMLElement, st: ExplainState | null, mode: ('drawer' | 'card' | 'split'), o?: { onClose: (() => void); explainable: boolean }): void;
/** A cell renderer drawing the cell's series (an array of numbers: the value, or the row's field) as a sparkline. `kind` picks the line (the default), an area, columns or win/loss squares; `markers` marks the last point, the extremes or every point; the figures are tooltips. */
export declare function sparklineCell(o?: CellDrawOptions & ({ values: (string | ((a0: Record<string, any>) => number[])); limit: (number | string | ((a0: Record<string, any>) => number)); kind: string; markers: (string | boolean); format: ((a0: number) => string) })): ((a0: { value: any; text: string; row: Record<string, any>; doc: Document }) => Node | null);
/** A cell renderer drawing the cell's figure as a bullet against a limit and bands (drishti-chart's bullet). */
export declare function bulletCell(o?: CellDrawOptions & ({ limit: (number | string | ((a0: Record<string, any>) => number)); bands: { to: number; tone: string }[]; min: number; max: number; orientation: string })): ((a0: { value: any; text: string; row: Record<string, any>; doc: Document }) => Node | null);
/** A cell renderer drawing the cell's figure as a bar from the scale's start to its end (the bullet without a limit). */
export declare function barCell(o?: CellDrawOptions & ({ min: number; max: (number | string | ((a0: Record<string, any>) => number)) })): ((a0: { value: any; text: string; row: Record<string, any>; doc: Document }) => Node | null);
/** The words of a rule ("MTM is more than 1,000,000: bad"). */
export declare function ruleText(r: ConditionalFormat): string;
/** The problems of a rule, in words (none: an empty list). */
export declare function ruleProblems(r: ConditionalFormat): string[];
/** The schema of the rule form (drishti-inputs' Form) for the columns of a grid. */
export declare function ruleFormSchema(columns: { id: string; header: string }[]): Record<string, any>;
/** Opens the rule builder over a grid: the form in a dialog; Save adds the rule to the grid's conditional formats. */
export declare function openRuleBuilder(grid: Record<string, any>, o?: { onAdded: ((a0: Record<string, any>) => void) }): { dialog: HTMLDialogElement; form: import('../drishti-inputs-forms/drishti-inputs-forms').Form; close: (() => void) };
/** A grid's state as text safe in an address (base64url of its JSON, versioned). */
export declare function encodeView(state: Record<string, any>): string;
/** The state an address's text carries; throws in words when it is not one of ours. */
export declare function decodeView(text: string): Record<string, any>;
/** The link that opens a page with a view laid out: the address with the view in its fragment (#grid-view=...), so a server never sees it. */
export declare function shareLink(href: string, state: Record<string, any>, key?: string): string;
/** The view an address carries, or null when it has none. */
export declare function readSharedView(href: string, key?: string): Record<string, any> | null;
/** The heat-cell pivot: every value column coloured by its figure on a scale, with the marginal totals (the grand column and the column group totals) and the grand row. Spread into the grid's options: new Grid(el, Object.assign({columns, rows}, heatPivotPreset(['mtm', 'var']))) */
export declare function heatPivotPreset(measures: string[], o?: { colour: string; pinTotals: boolean }): Record<string, any>;
/** The rows in the page behind a cell's context (a pivot cell's members, a group's path). */
export declare function localDrill(v: Record<string, any>, ctx: Record<string, any>): Record<string, any>[];
/** The filter a floating cell's text means for a column, or null for no text. */
export declare function parseFloating(col: { type: string }, text: string): Record<string, any> | null;
/** Sets a column's filter from its floating text (a bad number or date text keeps the old filter and marks the cell). */
export declare function applyFloating(model: Record<string, any>, col: Record<string, any>, text: string): boolean;
/** The floating row, one cell per shown column. */
export declare function floatingRow(body: Record<string, any>, disp: Record<string, any>, centerShown: Record<string, any>[], lead: number, trail: number, hrh: number): Element;
/** The height a leaf row takes: the option `getRowHeight(row, index)` (px, or nothing for the usual height), or `rowHeightRules`, a list of `{when: rule, height: px}` of which the first that holds gives the height (a rule is the class rules' data form: {field, op, value}, a list, {any}, {not}). */
export declare function rowHeightRule(o: Record<string, any>): ((a0: Record<string, any>, a1: number) => number | null) | null;
/** The text of a full-width row (one cell over the whole width, no figure cells): the option `fullWidthRow` as a function (row, index) giving the text or nothing, or data `{when: rule, text: field}` (the field's value is the text; omitted: the first field's). */
export declare function fullWidthRule(o: Record<string, any>): ((a0: Record<string, any>, a1: number) => string | null) | null;
/** How many columns a cell spans (1: its own): a column's `colSpan` is a number, a function (row, index), or data `{when: rule, span: n}`. */
export declare function colSpanOf(col: Record<string, any>, row: Record<string, any>, index: number): number;
/** What a layout asks of its grid: the columns as drawn and the changes a person makes in the chrome. */
export declare class GridBase {
  /** The columns as drawn: each shown column (its index in the model's shown columns, its width, its pane), split into the pinned left, the middle (with each one's left edge) and the pinned right; a phone's subset. */
  displayColumns(): { all: Record<string, any>[]; left: Record<string, any>[]; center: Record<string, any>[]; right: Record<string, any>[]; offs: Float64Array; leftW: number; centerW: number; rightW: number; byIndex: Record<string, any>; leftOffset: Record<string, any>; rightOffset: Record<string, any> };
  /** Why nothing is drawn, in words (null when there are rows). */
  emptyText(): string | null;
  /** Whether rows are grouped (grid mode): the first column then holds the tree. */
  grouped(): boolean;
  /** Whether the rows carry checkboxes. */
  checkboxes(): boolean;
  /** A shown column's sort as drawn: asc, desc or null (a pivot column: its measure's order of the rows). */
  sortOf(d: { col: Record<string, any> }): string | null;
  /** A pivot column's source field (the value's column id), for its conditional format. */
  sourceOf(col: Record<string, any>): string | null;
  /** A column's heading by id. */
  headerOf(id: string): string;
  /** A figure of a measure (a pivot value's label) as its column shows it. */
  fmtMeasure(label: string, v: any): string;
  /** The middle and the top quarter of a measure's figures at one level of the pivot's rows (for a value filter's presets). */
  levelFigures(dim: string, by: string): { median: number; p75: number } | null;
  /** A field's members for its filter: the host's (members option) or the rows in the page. */
  membersOf(colId: string): { text: string; count: number }[];
  /** The wells being edited: the live ones, or the draft while updates are deferred (panel layout). */
  activeWells(): import('../drishti-grid-model/drishti-grid-model').WellsModel;
  /** The wells changed: the pivot is on when there is a value; the chrome is drawn again; the change is said. */
  wellsChanged(what: string | null, vars?: Record<string, any>): void;
  /** Applies the deferred wells (the panel's Update). */
  applyDraft(): void;
  /** A switch of the panel layout: pivot mode, the grand total column, subtotals above, deferred update. */
  panelSwitch(id: string, on: boolean): void;
  /** Sets more of the pivot's view (sort, top N, subtotals, value filters) and computes it again. */
  setPivotOptions(extra: Record<string, any>, what?: string): Promise<void>;
  /** Replaces the pivot's value filters. */
  setValueFilters(list: { dim: string; by: string; op: string; value: number }[]): Promise<void>;
  /** Sorts by a shown column (a heading's click): grid mode none, ascending, descending (Shift adds); a pivot orders its rows by the measure (largest first, then smallest, then by name). */
  sortColumn(c: number, multi?: boolean): void;
  /** Sets a shown column's width (grid mode: the model's column; a pivot column: kept by the view). */
  setColumnWidth(d: { col: Record<string, any>; i: number }, w: number): void;
  /** Sizes a column to its widest text among the heading and the first rows (all columns when c is -1). */
  autosize(c: number): void;
  /** The phone's measure switcher: the one value column shows this measure. */
  switchMeasure(label: string): void;
  /** The measures a phone may switch between. */
  measures(): string[];
  /** Customize › (and \): the Fields and Build panes (layout panel, A) from the compact line (B, C), and back to the layout it came from. */
  toggleCustomize(): void;
  /** Opens a well's field picker (the keys R, C, V and F). */
  openPicker(well: ('rows' | 'columns' | 'values' | 'filters')): void;
  /** Opens the View picker (Shift+V) when the grid has a views hook. */
  openViews(): boolean;
  /** A hierarchy in Rows (or Columns) a level up (−1) or down (+1): Alt+↑ and Alt+↓, the stepper's ▲ and ▼. */
  stepHierarchy(dir: number, id?: string): void;
  /** The source's hierarchies (the server's catalogue), each one item of the pickers. */
  setHierarchies(list: Record<string, any>[]): void;
  [member: string]: any;
}
/** The grid, drawn: a layout around the engine's model, with the plain JavaScript API every host uses (the web component wraps it). */
export declare class Grid extends GridBase {
  constructor(host: HTMLElement, options: GridViewOptions);
  /** Runs a function now and after every new shell (a layout change draws the regions again): for the regions a lazy part adds. */
  onShell(fn: ((a0: Record<string, any>, a1: Record<string, any>) => void)): void;
  /** Runs a function with an optional tool of drishti-grid-tools (find, batch, setfilter, advanced): now when the part is loaded, else when it has loaded. */
  tool(name: string, fn: ((a0: Record<string, any>) => void)): void;
  /** Draws everything again now (the chrome and the rows in view). */
  refresh(): void;
  /** Draws the chrome again: toolbar, wells, command line, function keys, status bar and the Explain area. */
  renderChrome(): void;
  /** The focus moved (a click or a key): the rows drawn again, the status bar, and Explain following the selection where it is open. */
  afterFocus(scroll: boolean): void;
  /** A drag across cells ended. */
  afterRange(): void;
  /** Says a row's new open state to a screen reader. */
  announceRow(r: number): void;
  /** Explains a cell through the Explain hook, in the layout's place for it (drawer, card or split pane). */
  explain(r: number, c: number): Promise<any>;
  /** Explains the focused cell. */
  explainFocused(): Promise<any>;
  /** Closes Explain. */
  closeExplain(): void;
  /** Says something at the grid's foot (a live region), in the page's language. */
  say(text: string, vars?: Record<string, any>): void;
  /** Opens the column menu of a shown column. */
  openColumnMenu(c: number, anchor: Element): void;
  /** Opens the context menu of a cell. */
  openCellMenu(r: number, c: number, at: { x: number; y: number }): void;
  /** Runs one of the view's actions by id (a toolbar button, a function key, a menu item): explain, copy, copy-headers, export-csv, export-xlsx, chart, drill, group, pin-totals, expand-all, collapse-all, toggle-pivot, save-view, ... */
  runAction(id: string, arg?: Record<string, any>): any;
  /** Starts editing a cell (Enter, F2, a double click or typing do it); a checkbox turns at once. */
  startEditing(r: number, c: number, o?: { initial: string }): boolean;
  /** Stops editing: saves the value (cancel false) or leaves the cell as it was. */
  stopEditing(cancel?: boolean): Promise<boolean>;
  /** Takes the last edit transaction back. */
  undo(): Promise<Record<string, any> | null>;
  /** Does the last undone edit transaction again. */
  redo(): Promise<Record<string, any> | null>;
  /** Pastes tab-separated text (from Excel) at the focus, or fills the selected range with one value; one transaction. */
  pasteText(text: string): Promise<Record<string, any>>;
  /** Pastes cells (the rows read from an HTML table, else the tab-separated text) at the focus or over the selected ranges; one transaction. */
  pasteRows(rows: string[][] | null, text: string): Promise<Record<string, any>>;
  /** A four-eyes proposal of an edit was decided: approved keeps the values, rejected puts them back. */
  resolveProposal(proposalId: string, decision: ('approved' | 'rejected')): boolean;
  /** Follows a filter bar's filter model on a bus (GridModel.followFilters). */
  followFilters(bus: Record<string, any>, o?: { channel: string; source: string }): (() => void);
  /** Changes the layout: 'wells', 'panel' or 'terminal'. */
  setLayout(layout: ('wells' | 'panel' | 'terminal')): void;
  /** Sets theme parameters of this grid only, with no reload (spacing, headSpacing, fontSize, rowLine, columnLine, stripe, hover, headBackground, accent; null clears one). Throws on a name or a value that is not allowed. */
  setTheme(params: Record<string, (string | number | null)>): void;
  /** Sets a row height of any size (16 to 160 px) in place of the density's; null goes back to the density's. */
  setRowHeight(px: number | null): void;
  /** Changes the density: 'comfortable', 'compact' or 'terminal'. */
  setDensity(density: ('comfortable' | 'compact' | 'terminal')): void;
  /** Turns the pivot on or off. */
  setPivotMode(on: boolean): Promise<void>;
  /** Sets the wells and turns the pivot on. */
  setPivot(wells: { rows: string[]; columns: string[]; values: { colId: string; agg: string }[]; filters: any[] }): Promise<void>;
  /** Replaces the conditional formats. */
  setConditionalFormats(rules: ConditionalFormat[]): void;
  /** Replaces the rows (client-side). */
  setRows(rows: Record<string, any>[]): void;
  /** Adds, changes and removes rows by id at once; the figures that changed flash. */
  applyChanges(changes: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): Record<string, any>;
  /** Gathers changes with the others of the next few milliseconds and applies them together (a live feed). */
  queueChanges(changes: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): Promise<Record<string, any>>;
  /** The earlier spelling of applyChanges (until 6.0.0). @deprecated use applyChanges */
  applyTransaction(tx: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): Record<string, any>;
  /** The earlier spelling of queueChanges (until 6.0.0). @deprecated use queueChanges */
  applyTransactionAsync(tx: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): Promise<Record<string, any>>;
  /** Connects a live feed (drishti_live.js). */
  connectLive(feed: { subscribe: ((a0: ((a0: Record<string, any>) => void)) => (() => void)) }): (() => void);
  /** A cell's element by its place (the grid may sit in a shadow root, where the document does not look). */
  cellEl(r: number, c: number): HTMLElement | null;
  /** Puts the focus on a cell (and the range there) and scrolls it into view. */
  focusCell(r: number, c: number): void;
  /** Everything a person set, to keep and give back: the model's state and the view's (pinned totals, hidden columns, widths, formats). */
  getState(): Record<string, any>;
  /** Gives back a kept state. */
  setState(s: Record<string, any>): Promise<void>;
  /** Listens to a grid event (GRID_EVENTS) or a view event (VIEW_EVENTS). */
  on(name: string, fn: ((a0: Record<string, any>, a1: string) => void)): (() => void);
  /** Emits a view event on the grid's bus and as a DOM event on the element (drishti:<kebab-name>). */
  emitView(name: string, detail?: Record<string, any>): void;
  /** Takes the grid out of its element: listeners, menus, notes. */
  destroy(): void;
  [member: string]: any;
}
/** The element's tag name. */
export declare const ELEMENT_NAME: string;
/** Defines <drishti-grid> in a registry (once; the bundle does it when it loads in a page). */
export declare function defineGridElement(registry?: CustomElementRegistry, win?: Window): boolean;
/** A label in the current language: its entry in the words table keyed "grid:" + the English text, else the English text. */
export declare function tr(text: string): string;
/** A menu item, its label, heading, note and the reason it is off said in the current language (the item itself when the language is English). */
export declare function trItem(it: Record<string, any>): Record<string, any>;
/** The direction a grid reads: the option when it says ltr or rtl; else the nearest dir attribute from the element up, else the page's, else the language's. */
export declare function directionOf(host: Element, option?: string): ('ltr' | 'rtl');
/** Starts drishti-grid-view in a page (the bundle calls it when it loads; nothing happens without a document): defines <drishti-grid>. */
export declare function install(root: Window): void;

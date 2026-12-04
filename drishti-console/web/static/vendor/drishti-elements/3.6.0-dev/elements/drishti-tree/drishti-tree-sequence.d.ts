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
/* drishti-tree 3.6.0-dev, its part 'sequence' (drishti_tree-sequence.js): TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** One column of the answer the host gives. */
export interface DecompositionAnswer {
  node: { value: number | null; component: number | null; note: (string | undefined) };
  children: ({ member: string | null; label: string; value: number | null; component: number | null; others: boolean; note: (string | undefined) })[];
  additive: boolean;
  sumStandalone?: number;
  diversification?: number;
  componentLabel?: string | null;
  unit?: string;
}
/** The options of a decomposition tree. */
export interface DecompositionOptions {
  title: string;
  splits: { field: string; label: string }[];
  load: ((a0: { split: string | null; path: { field: string; value: string }[] }) => Promise<DecompositionAnswer>);
  first?: string[];
  format?: ((a0: number | null, a1: string) => string);
}
/** One lifeline as laid out. */
export interface SequenceLifeline {
  id: string;
  x: number;
  label: string;
  folded: boolean;
  group: string | null;
  badge: number;
}
/** One event row as laid out. */
export interface SequenceRow {
  id: string;
  y: number;
  fromX: number;
  toX: number;
  self: boolean;
  line: string;
  end: string;
  glyph: string;
  tone: string | null;
  label: any;
  critical: boolean;
  selected: boolean;
  broken: boolean;
}
/** One participant (a lifeline). Order given is left to right; absent, derived from the events in first-seen order. */
export interface SequenceParticipant {
  id: string;
  label: string;
  group?: string;
}
/** One event (an arrow between two lifelines, or a self event when `to` is absent or equals `from`). */
export interface SequenceEvent {
  id: string;
  from: string;
  to?: string;
  at: number;
  kind?: string;
  label: string;
  status?: string;
  tone?: string;
  link?: string;
  values?: Record<string, any>;
}
/** The options of `new Sequence(host, options)` (contract C2 of the wave-2 specs; lane T builds it, drishti-views' `sequence` kind calls it). Host words (kinds, statuses, tones) are data: the library holds no domain vocabulary. */
export interface SequenceOptions {
  participants?: SequenceParticipant[];
  events: SequenceEvent[];
  axis?: 'time' | 'ordinal';
  kinds?: any;
  statuses?: any;
  critical?: string[];
  groups?: 'open' | 'folded';
  now?: (() => number);
  unit?: string;
  density?: string;
  live?: { throttleMs: number };
  height?: number;
  label?: string;
  formatTime?: ((a0: number) => string);
}
/** One span. */
export interface Span {
  id: string;
  parent?: string | null;
  label: (string | Record<string, any>);
  kind?: string;
  start: (number | string);
  end?: (number | string) | null;
  status?: string;
  after?: string[];
  markers?: ({ at: (number | string); label: string; tone: string })[];
  values?: Record<string, any>;
}
/** A figure of a span. */
export interface SpanMeasure {
  field: string;
  label?: string;
  additive?: boolean;
  format?: ((a0: any) => string);
}
/** The options of the spans model. */
export interface SpansModelOptions {
  rows: Span[];
  mode?: ('tree' | 'gantt' | 'timeline');
  measures?: SpanMeasure[];
  now?: (() => number);
  tones?: Record<string, string>;
  openDepth?: number;
}
/** The options of the spans component. */
export interface SpansOptions {
  rows: Span[];
  mode?: ('tree' | 'gantt' | 'timeline');
  density?: ('comfortable' | 'compact' | 'terminal');
  label?: string;
  measures?: SpanMeasure[];
  height?: number;
  now?: (() => number);
  liveMs?: number;
  tones?: Record<string, string>;
  formatTime?: ((a0: number) => string);
  openDepth?: number;
  modes?: string[];
  chrome?: boolean;
}
/** What a drawing needs: the model, the theme, the formatter of each measure, the view's state. */
export interface DrawContext {
  model: any;
  theme: import('../drishti-core/drishti-core').VisualTheme;
  text: ((a0: string, a1: any) => string);
  selected: string | null;
  hits: Set<string>;
  colourBy: string | null;
  shown: string[];
  sizeBy: string | null;
  focus: string | null;
  editing: boolean;
  status?: { field: string; tones: Record<string, string> };
  sizes?: Record<string, any>;
}
/** The tree grid's hooks for a host (TreeOptions.grid). */
export interface TreeGridHooks {
  labelColumn?: Record<string, any>;
  columns?: Record<string, any>[];
  rowClass?: ((a0: Record<string, any>) => string | null);
  rowData?: ((a0: Record<string, any>) => Record<string, any> | null);
  widths?: Record<string, number>;
  onResize?: ((a0: Record<string, number>) => void);
  fitRows?: number;
  phoneWidth?: number;
}
/** What the host's loadChildren hook is given. */
export interface TreeChildrenRequest {
  id: string;
  label: string;
  kind: string;
  path: string[];
  data: Record<string, any>;
}
/** The org chart's sizes. */
export interface OrgSizes {
  boxW?: number;
  boxH?: number;
  gapX?: number;
  gapY?: number;
}
/** A slice of the partition: a node's share of the whole, from a0 up to (not including) a1, (0 to 1) and its ring (depth below the focus). */
export interface TreeSlice {
  id: string;
  a0: number;
  a1: number;
  depth: number;
  value: number;
}
/** A measure of the nodes. */
export interface TreeMeasure {
  field: string;
  label?: string;
  format?: (string | Record<string, any> | ((a0: any) => string));
  additive?: boolean;
  rollup?: boolean;
  childSum?: boolean;
  bar?: { status: string; tones: Record<string, string>; max: number };
  column?: Record<string, any>;
}
/** A node of the hierarchy. */
export interface TreeNode {
  id: string;
  label: string;
  kind: string;
  parent: TreeNode | null;
  children: TreeNode[];
  also: string[];
  depth: number;
  values: Record<string, any>;
  data: Record<string, any>;
  moved: boolean;
  lazy: boolean;
  lazyError: string | null;
}
/** How a hierarchy is read. */
export interface HierarchySource {
  rows?: Record<string, any>[];
  root?: Record<string, any>;
  idField?: string;
  parentField?: string;
  labelField?: string;
  kindField?: string;
  childrenField?: string;
  alsoField?: string;
  getPath?: ((a0: Record<string, any>) => string[]);
  lazyField?: string;
  measures?: TreeMeasure[];
}
/** A nested node of an outline (OutlineOptions.nodes). */
export interface OutlineNode {
  id: string;
  label: string;
  detail?: string;
  icon?: string;
  children?: OutlineNode[];
  fixed?: boolean;
  cls?: string;
  attrs?: Record<string, string>;
}
/** A mark after a node's label. */
export interface OutlineMark {
  text: string;
  tone?: ('muted' | 'accent' | 'link' | 'good' | 'warn' | 'bad');
  badge?: boolean;
  title?: string;
  mono?: boolean;
  clip?: boolean;
  href?: string;
  attrs?: Record<string, string>;
}
/** A small button after a node's line. */
export interface OutlineAction {
  label: string;
  text?: string;
  title?: string;
  disabled?: boolean;
  attrs?: Record<string, string>;
  run: ((a0: TreeNode) => void);
}
/** The options of an outline. */
export interface OutlineOptions {
  data?: HierarchySource;
  nodes?: OutlineNode[];
  title?: string;
  label?: string;
  density?: ('comfortable' | 'compact' | 'terminal');
  labelWidth?: number;
  openDepth?: number;
  fitRows?: number;
  marks?: ((a0: TreeNode) => OutlineMark[]);
  rowClass?: ((a0: TreeNode) => string | null);
  text?: ((a0: TreeNode) => string);
  detail?: ((a0: TreeNode, a1: HTMLElement) => (string[] | void));
  onKey?: ((a0: TreeNode, a1: KeyboardEvent) => boolean);
  button?: ((a0: TreeNode) => { label: string; title: string; attrs: Record<string, string> } | null);
  activate?: ((a0: TreeNode, a1: Event) => void);
  wire?: ((a0: TreeNode, a1: HTMLElement) => void);
  attrs?: ((a0: TreeNode) => Record<string, string> | null);
  actions?: ((a0: TreeNode) => OutlineAction[]);
  startOpen?: ((a0: TreeNode) => boolean);
  fill?: boolean;
  mono?: boolean;
  selection?: Record<string, any>;
  canDrop?: ((a0: string, a1: string, a2: string) => (boolean | string));
  movable?: boolean;
  readOnly?: boolean;
}
/** One row of a server's tree table. */
export interface TableTreeRow {
  id: string;
  parent: string | null;
  depth: number;
  label: string;
  texts: string[];
  tones: (string | null)[];
  cells: (Element | null)[];
  kids: boolean;
  open: boolean;
  highlight: boolean;
}
/** A server's tree table, read. */
export interface TableTree {
  headers: string[];
  numeric: boolean[];
  rows: TableTreeRow[];
  foot: string[];
}
/** What a table tree keeps between two drawings of the same table (a live patch). */
export interface TreePanelState {
  mode?: string;
  q?: string;
  open?: string[];
}
/** A host's page address for its table trees' filters (treeTables' options.address). */
export interface TreeAddress {
  read: ((a0: string) => string | null);
  write: ((a0: string, a1: string) => void);
}
/** How the tree asks a table for children. */
export interface RdpChildrenOptions {
  parent: string;
  key?: string;
  pageRows?: number;
  maxPages?: number;
}
/** The options of a tree. */
export interface TreeOptions {
  data: HierarchySource;
  mode?: ('grid' | 'org' | 'sunburst' | 'icicle');
  density?: ('comfortable' | 'compact' | 'terminal');
  title?: string;
  label?: string;
  modes?: string[];
  serverMeasures?: ((a0: { id: string; path: string[]; fields: string[] }[]) => Promise<{ id: string; values: Record<string, any> }[]>);
  serverDebounceMs?: number;
  explain?: ((a0: Record<string, any>) => Promise<any>);
  link?: { channel: string; bus: Record<string, any> };
  editable?: boolean;
  proposalNote?: string;
  sizeBy?: string;
  colourBy?: string;
  shown?: string[];
  openDepth?: number;
  status?: string[];
  statusField?: string;
  statusTones?: Record<string, string>;
  notices?: { id: string; text: string; tone: string }[];
  emptyText?: string;
  download?: ((a0: string, a1: (string | Blob), a2: string) => void);
  chrome?: boolean;
  grid?: TreeGridHooks;
  loadChildren?: ((a0: TreeChildrenRequest) => Promise<Record<string, any>[]>);
  lazyText?: string;
}
/** The part's name. */
export declare const SEQUENCE_PART: string;
/** The events a Sequence emits. */
export declare const SEQUENCE_EVENTS: readonly string[];
/** Line styles of a status (line style and glyph, never colour alone). */
export declare const SEQUENCE_LINES: readonly string[];
/** Arrow ends of a status. */
export declare const SEQUENCE_ENDS: readonly string[];
/** The custom element's tag. */
export declare const SEQUENCE_ELEMENT: string;
/** Defines <drishti-sequence> in a page (a part has no install hook: this runs when the part loads in a window). */
export declare function install(root: Window): void;

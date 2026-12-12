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
/* drishti-views 3.9.0, its part 'icons' (drishti_views-icons.js): TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface BoardColumns {
  field: string;
  order: string[];
  labels?: Record<string, string>;
  other?: ('show' | 'hide');
}
/** The options of the board component. */
export interface BoardOptions {
  rows: Record<string, any>[];
  key?: string;
  columns: BoardColumns;
  lanes?: any;
  card: any;
  counts?: (Record<string, (number | Record<string, number>)> | ((a0: string, a1: string | null) => number | null));
  paged?: boolean;
  move?: boolean;
  density?: ('comfortable' | 'compact' | 'terminal');
  height?: number;
  words?: Record<string, string>;
  label?: string;
  now?: (() => number);
}
/** The `panel.data` of a `board` panel (ViewModel contract 1.4); `columns` and `counts` are literal, the rest are field names. */
export interface BoardData {
  dataset: string;
  id: string;
  column: string;
  title: string;
  columns: { value: string; label: string }[];
  lane?: string;
  chips?: string[];
  measure?: string;
  fmt?: string;
  counts?: any;
}
/** The `panel.data` of a `spans` panel (carried kind; registered with the three new ones in one views module, one loader helper). */
export interface SpansKindData {
  dataset: string;
  id: string;
  start: string;
  end?: string;
  parent?: string;
  label: string;
  status?: string;
  kind?: string;
  after?: string;
  mode?: 'tree' | 'gantt' | 'timeline';
  measures?: any;
  tones?: Record<string, string>;
}
/** The `panel.data` of a `sequence` panel (`critical` is a boolean field). */
export interface SequenceKindData {
  dataset: string;
  id: string;
  from: string;
  to?: string;
  at: string;
  label: string;
  kind?: string;
  status?: string;
  critical?: string;
  axis?: 'time' | 'ordinal';
  participants?: any;
  statuses?: any;
}
export interface PageShellOptions {
  model: Record<string, any>;
  page?: Record<string, any>;
  mode?: string;
  routes?: Record<string, string>;
  fromParam?: string;
  icon?: (string | ((a0: Document, a1: string) => Node | null));
  mark?: ((a0: Document) => Node);
  links?: { route: ((a0: Record<string, any>) => string | null) };
  allowed?: ((a0: string) => boolean);
  confirm?: ((a0: string) => (boolean | Promise<boolean>));
  messages?: Record<string, string>;
  command?: string;
  commandHint?: string;
  footer?: string;
  rememberTheme?: boolean;
  title?: boolean;
  mainId?: string;
}
/** One message of a thread, as the component holds it. */
export interface ThreadMessage {
  id: string;
  thread?: string;
  author: any;
  role?: string;
  at: (number | string | Date);
  body: any;
  state?: string;
  labels?: string[];
  link?: string;
}
/** The options of the threads component. */
export interface ThreadsOptions {
  messages: ThreadMessage[];
  states?: any;
  markup?: ('plain' | 'basic');
  counts?: (Record<string, number> | ((a0: string) => number | null));
  threadTitle?: ((a0: string) => string);
  composer?: (HTMLElement | ((a0: HTMLElement) => void));
  open?: ('all' | 'last' | string[]);
  density?: ('comfortable' | 'compact' | 'terminal');
  height?: number;
  bodyMax?: number;
  words?: Record<string, string>;
  label?: string;
  now?: (() => number);
}
/** The `panel.data` of a `thread` panel, a dataset kind like `grid` (ViewModel contract 1.4); every value except `markup` and `states` is a field name of the dataset. A row click fires the panel's row event exactly as `grid` does. Bodies are drawn by `inertContent` (no second Markdown code). */
export interface ThreadData {
  dataset: string;
  id: string;
  author: string;
  at: string;
  body: string;
  thread?: string;
  role?: string;
  state?: string;
  labels?: string;
  markup?: 'plain' | 'basic';
  states?: any;
}
export interface InertOptions {
  markup?: ('basic' | 'plain');
  max?: number;
}
export interface KindPainter {
  paint: ((a0: HTMLElement, a1: Record<string, any>, a2: Record<string, any>) => { update: ((a0: Record<string, any>) => void); dispose: (() => void) } | null);
  chart?: boolean;
}
export interface LiveOptions {
  events?: Record<string, any>;
  url?: string;
  topic?: string;
  raw?: boolean;
  resync?: (() => any);
  connect?: Record<string, any>;
}
export interface PaintOptions {
  shadow?: boolean;
  sheets?: any[];
  engine?: (() => Promise<Record<string, any>>);
  tableTools?: { filters: boolean; chart: boolean; tree: boolean; menus: boolean };
  density?: ('comfortable' | 'compact' | 'terminal');
  messages?: Record<string, string>;
  header?: ('full' | 'strip' | 'none');
  panels?: string[];
  validate?: ('off' | 'warn' | 'refuse');
  complete?: boolean;
  keys?: boolean;
  links?: { href: ((a0: Record<string, any>) => string | null); resolveView: ((a0: Record<string, any>) => any); pivot: ((a0: string) => string | null) | null; help: ((a0: Record<string, any>) => string | null) | null; sutra: ((a0: string, a1: string, a2: Record<string, any> | null) => string | null) | null };
  fetch?: ((a0: string, a1: Record<string, any>) => Promise<Response>);
  headingLevel?: number;
  panelLevel?: number;
  label?: string;
  locale?: string;
  libraries?: Record<string, Record<string, any>>;
  geo?: ((() => Promise<Record<string, any>> | boolean));
  mapsBase?: string;
  gl?: (() => Promise<void>);
  host?: { notify: ((a0: Record<string, any>, a1: Record<string, any>) => void) | null; run: ((a0: Record<string, any>, a1: Record<string, any>) => void) | null; bind: ((a0: Record<string, any>) => any) | null };
  overlay?: ((a0: string, a1: { state: Record<string, any>; params: Record<string, any> }) => (any[] | Record<string, any> | Promise<any>));
  rdp?: any;
  asOf?: (boolean | Record<string, any>);
  live?: LiveOptions;
  linked?: { panel: ((a0: Record<string, any>, a1: Record<string, any>) => void); gone: ((a0: string) => void) };
  controls?: (string | Record<string, any> | boolean);
}
export interface ViewIssue {
  level: ('error' | 'warning' | 'note');
  code: string;
  path: string;
  message: string;
  fix?: string;
}
export interface ValidateOptions {
  strict?: boolean;
  as?: ('view' | 'frame');
  limits?: { panels: number; strip: number; depth: number };
}
/** The part's name. */
export declare const ICONS_PART: string;
/** Rachana's icon names (the closed set of language level 1.4 and its additions), sorted. */
export declare const ICON_NAMES: any;
/** Every Bootstrap Icons id the part draws, sorted. */
export declare const ICON_IDS: any;
/** Rachana icon name to Bootstrap Icons id: the one table. */
export declare const ICON_TABLE: any;
/** The Bootstrap Icons id a name draws as: a Rachana name's id, else the name itself when it is an id the part has; '' for neither. */
export declare function iconId(name: string): string;
/** Whether the part draws a name. */
export declare function hasIcon(name: string): boolean;
/** An icon: an aria-hidden SVG one em square in the colour of the text beside it (fill: currentColor); null for a name the part does not have. The one API of every caller: the painter, the Shell and a host page. */
export declare function iconEl(name: string, doc?: Document): SVGElement | null;
/** Draws an icon into an (aria-hidden) slot; a name the part does not have removes the slot, so the words beside it stand alone. */
export declare function icon(slot: HTMLElement, name: string): boolean;

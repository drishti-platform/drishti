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
/* drishti-views 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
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
/** The contract the schema describes, major.minor. */
export declare const CONTRACT: string;
/** SHA-256 of the copy this form was made from (the pin). */
export declare const SCHEMA_SHA256: string;
/** The bounds a view is held to whatever its schema says: panels, strip cells, nesting of tabs inside tabs. */
export declare const LIMITS: any;
/** Keys no object of a view or a frame may carry: they would reach an object's prototype. */
export declare const FORBIDDEN_KEYS: readonly string[];
/** Validates a ViewModel (or, with as: 'frame', a frame of its live stream) against the specification: {ok, issues}. ok is false when any issue is an error. Fast enough to run on every load of a view; never run per patch. */
export declare function validate(value: any, o?: ValidateOptions): { ok: boolean; issues: ViewIssue[] };
/** One issue as a line: its path, what is wrong and what to write instead. */
export declare function formatIssue(issue: ViewIssue): string;
/** The record each kind's data is (contract 1). */
export declare const KIND_DATA: any;
/** The stamp of a ViewModel: 1.1 when it has datasets, a grid, tree or chart panel (in tabs too) or a map with points; else 1.0. */
export declare function stampOf(vm: Record<string, any>): string;
/** A ViewModel or frame the builders refused: the problems, each with its path and what to write. */
export declare class ViewError {
  constructor(message: string, issues: Record<string, any>[]);
  [member: string]: any;
}
/** The value with every field contract 1 requires and the producer left out filled in: null where the schema allows it, otherwise the type's empty value (false, 0, '', [], {}); nested records alike; a ViewModel without a contract speaks this painter's (CONTRACT). Nothing is removed or changed. */
export declare function complete(value: any, def: string): any;
/** The ViewModel builder: view(title) answers one. */
export declare class ViewBuilder {
  constructor(title?: string);
  /** The subject of the view ({kind, id}): links and the live topic name it. */
  ref(kind: string, id: string): ViewBuilder;
  /** The title line: its pill, words and the cell beside them. */
  title(pill: string, id?: string, withCell?: Record<string, any>): ViewBuilder;
  /** The mnemonic the view answers to. */
  mnemonic(m: string): ViewBuilder;
  /** The strip of figures ({label, text, tone?, emphasis?, link?}). */
  strip(cells: Record<string, any>[]): ViewBuilder;
  /** A function key ({key, label, action, panel?, link?}). */
  key(k: Record<string, any>): ViewBuilder;
  /** The view's provenance (source, updatedAt, businessDate, live, stale, ...). */
  provenance(p: Record<string, any>): ViewBuilder;
  /** The layout (areas, tabs, sections, the split). */
  layout(l: Record<string, any>): ViewBuilder;
  /** A dataset (contract 1.1): rows (objects) written as values in the order of their fields; the fields guessed from the first rows (name and type) unless given. o: {key, fields: [{name, type, label, fmt}], formats: {field: fmt}, labels: {field: label}}; or o.name, o.arrow, o.pages, o.server (rows null) for a dataset read from elsewhere. */
  dataset(name: string, rows: Record<string, any>[] | null, o?: Record<string, any>): ViewBuilder;
  /** A panel of any kind, checked now: {id?, kind, title?, data, span?, height?, ...}. The id is guessed from the title when missing. */
  panel(p: Record<string, any>): ViewBuilder;
  /** The ViewModel, checked whole (a ViewError when it is not valid). */
  toJSON(): Record<string, any>;
  [member: string]: any;
}
/** A new ViewModel builder. */
export declare function view(title?: string): ViewBuilder;
/** The frame builder: frame(seq) answers one. */
export declare class FrameBuilder {
  constructor(seq?: number);
  /** The view's generation the frame belongs to. */
  generation(g: number): FrameBuilder;
  /** A strip cell at its index. */
  strip(index: number, cell: Record<string, any>): FrameBuilder;
  /** A whole panel again (by its id). */
  panel(panel: Record<string, any>): FrameBuilder;
  /** The view's provenance. */
  provenance(p: Record<string, any>): FrameBuilder;
  /** The view's subject is gone. */
  deleted(at?: string): FrameBuilder;
  /** The view's subject is back. */
  restored(): FrameBuilder;
  /** A dataset's row changes by key (contract 1.1): o = {reset, remove, update, add}. */
  rows(dataset: string, o: { reset: Record<string, any>[]; remove: string[]; update: Record<string, any>[]; add: Record<string, any>[] }): FrameBuilder;
  /** The frame, checked (a ViewError when it is not valid). */
  toJSON(): Record<string, any>;
  [member: string]: any;
}
/** A new frame builder. */
export declare function frame(seq?: number): FrameBuilder;
/** Writes a view's live stream as Server-Sent Events through write(text) (a Node response's write, for one): the read-only form of the events protocol (welcome, subd, then msg frames with a rising seq, ids for resume), or with raw the plain form (events named view and frame). The caller sends the headers (Content-Type: text/event-stream, Cache-Control: no-store). */
export declare function sse(write: ((a0: string) => any), o?: { topic: string; raw: boolean; epoch: string; session: string; heartbeatMs: number; now: (() => number) }): { view: ((a0: Record<string, any>) => void); frame: ((a0: Record<string, any>) => void); piece: ((a0: Record<string, any>) => void); beat: (() => void) };
/** The streaming ops, besides the six of the base protocol (strip, panel, provenance, deleted, restored, rows). */
export declare const STREAM_OPS: readonly string[];
/** What one stream may do (counted by the painter from the first streaming op of a view). */
export declare const STREAM_LIMITS: any;
/** What is wrong with a streaming op, in words (empty: it keeps the contract). Only the shape the painter relies on is checked; a panel's own content is the view contract's (validate). */
export declare function streamProblems(p: Record<string, any>): string[];
/** The painter's own words; a host's options.messages replaces any of them ({name} is filled in as text). */
export declare const MESSAGES: any;
/** The tones of the specification; a word outside it is drawn untoned. */
export declare const TONES: readonly string[];
/** The class of a tone, or '' for a word the specification does not name. */
export declare function toneClass(tone: any): string;
/** The words for a message name, with {name} filled in from vars. */
export declare function say(messages: Record<string, string>, key: string, vars?: Record<string, any>): string;
/** Draws a Cell: its text as the producer wrote it (a dash when it has none), its tone, emphasis and link; a masked Cell (contract 1.3) is the mask chip, whose label says why when the view's maskReasons name its reason. The label is not drawn here: a strip or a list of fields places it. */
export declare function drawCell(ctx: Record<string, any>, cell: Record<string, any>, tag?: string): HTMLElement;
/** The mask of a Cell (contract 1.3 Cell.masked: {"$masked": true, "reason"?}), or null for a Cell the reader may see. */
export declare function cellMask(cell: any): Record<string, any> | null;
/** Draws a Link around a node: an address when the host's links.href answers one (a click still raises the cancelable link event), otherwise a button that asks the host (handle.open). A link is never followed by the painter on its own. */
export declare function linkTo(ctx: Record<string, any>, link: Record<string, any>, content: (Node | string), label?: string): HTMLElement;
/** An icon (contract 1.5: an icon name on a panel, action, tab or alert) put in an element, aria-hidden: the text beside it names the thing. The set is the icons part's (the one icon library), loaded the first time a view has an icon; a name it does not have draws none. */
export declare function iconInto(ctx: Record<string, any>, el: HTMLElement, name: any): void;
/** An address made safe for an href, or null (javascript:, data: and the like are refused). */
export declare function safeHref(u: any): string | null;
/** The words of the painters that load later (the makers part adds them when it loads); a host's own messages still win. */
export declare const LAZY_MESSAGES: any;
/** The states a panel's frame is drawn in (data-state on the frame). */
export declare const PANEL_STATES: readonly string[];
/** One panel: its frame (kept for the life of the panel, so a patch never moves it) and its body. */
export declare class PanelFrame {
  constructor(ctx: Record<string, any>, panel: Record<string, any>);
  /** Moves the panel's title to heading level n (a panel inside a section or a group sits one below it). */
  level(n: number): void;
  /** The title's tag: a heading of the level, or, with no title, a hidden span that only names the group (no heading in the outline). */
  tag(): void;
  /** The bulk bar's count and buttons follow the selection (n rows selected). */
  selected(n: number): void;
  /** Draws the panel (again): the header's words, then the body in its state. A kind that can update itself in place does so. */
  draw(panel: Record<string, any>): void;
  /** The strip of a computed source (compute.state, never a blank panel): computing with a bar and the percent when progress gives done and of, stale with its message, failed or refused with the connector, the reason and the request; "showing the last result" when the last result is drawn under it. Words only: the percent is the server's done over of, shown as given. */
  computeStrip(panel: Record<string, any>): void;
  /** The Show all button of a compact panel on a phone: it asks the host (event "phone-all": {panel}) to fetch the whole panel. */
  phoneAll(panel: Record<string, any>): void;
  /** Disposes the kind's drawing; the frame leaves the page with its container. */
  dispose(): void;
  [member: string]: any;
}
/** The container widths (px) at which the arrangement changes: at most NARROW is a phone, at most MEDIUM a tablet, from LARGE on the large picture (layout.large) when the view has one. */
export declare const WIDTHS: any;
/** The arrangement a view's layout asks for, as data: the mode (flow, columns, areas, sections), each area's panels in order, the tabbed and sticky areas, the split, the folds, and each panel's rank in the phone order. Pure: no DOM. */
export declare function arrange(vm: Record<string, any>): Record<string, any>;
/** The arrangement for a container width: narrow, medium, wide, or large (at least WIDTHS.large, and only with a large picture). */
export declare function fitMode(width: number, large?: boolean): string;
/** The presentations of a table panel. */
export declare const PRESENTS: readonly string[];
/** Draws a Cell the way a draw hint asks; a text that does not read is drawn as the plain cell. */
export declare function drawnCell(ctx: Record<string, any>, cell: Record<string, any>, how: string, where?: string): HTMLElement;
/** The ways a cell can be drawn. */
export declare const DRAWS: readonly string[];
/** The tone words a drawn cell's text may end with. */
export declare const DRAW_TONES: readonly string[];
/** A spark cell's numbers (two or more, every word a number), or null. */
export declare function parseSpark(text: string): number[] | null;
/** A bullet cell's ratio of its limit and its tone, or null. */
export declare function parseBullet(text: string): { ratio: number; tone: string | null } | null;
/** A strip cell's marks (each ok, warn, bad, muted or none; 0 reads muted, 1 reads bad), or null. */
export declare function parseStrip(text: string): string[] | null;
/** A chip's (or a toned text's) words and its trailing tone; a text of one tone word is its own words. */
export declare function parseChip(text: string): { text: string; tone: string | null } | null;
/** The words a strip says to a screen reader ("3 of 250 bad, 2 warn"). */
export declare function stripWords(marks: string[]): string;
/** A panel's draw hints as column places: {index: how} from {header label: how}. */
export declare function drawsOf(place: Record<string, any> | null, columns: string[]): Record<number, string>;
/** The patch ops of contract 1 (rows since 1.1). */
export declare const OPS: readonly string[];
/** The patches of frames, conflated: for each identity (a strip index, a panel id, the provenance) only the newest, placed where it last arrived; deleted and restored are kept and nothing is conflated across them. Patches with no identity are kept as they are. */
export declare function conflate(patches: Record<string, any>[]): { patches: Record<string, any>[]; conflated: number };
/** Applies frames to one painted view; owned by its handle. */
export declare class Patcher {
  constructor(view: Record<string, any>);
  /** Queues a frame ({seq?, patches}) or a list of patches; drawn in the next animation frame. */
  push(frame: (Record<string, any> | Record<string, any>[])): boolean;
  /** Stops waiting for the page to be shown (the view is disposed). */
  stop(): void;
  /** Applies every queued frame now (the animation frame's work); answers the patches applied. */
  flush(): number;
  /** Applies one patch to the painted view. */
  apply(p: Record<string, any>): boolean;
  [member: string]: any;
}
/** The contract majors this painter draws. */
export declare const SPECS: any;
/** A painted view: what paint() answers. */
export declare class ViewHandle {
  constructor(el: HTMLElement, options?: PaintOptions);
  /** Reads and paints a source: a ViewModel, an address, a Response or a promise of one. */
  load(source: any): ViewHandle;
  /** A new ViewModel (or address) for the same container. */
  update(source: any): Promise<ViewHandle>;
  /** Applies a frame of the live stream ({seq, patches}) or a list of patches, in the next animation frame. */
  patch(frame: (Record<string, any> | Record<string, any>[])): boolean;
  /** One panel: its frame element, the panel as drawn, and its body. */
  panel(id: string): { element: HTMLElement; body: HTMLElement; panel: Record<string, any>; state: string } | null;
  /** Listens to the view's events: ready, error, issues, link*, key*, patch, navigate, pick (a row with a pick: {panel, pick, ev}), dispose (* cancelable). Each is also a DOM event elements-view:<name> on the container. */
  on(name: string, fn: ((a0: Record<string, any>) => void)): (() => void);
  /** Opens a Link the way a click on it does: the cancelable link event, then the host's resolveView, painted in place. */
  open(link: Record<string, any>): boolean;
  /** Goes back to the view before the last one opened in place. */
  back(): boolean;
  /** Fires a trigger on a mark of a panel as a click does (a row, a bar, a point, a step, an event, a candle, a figure): the mark's effect list runs in order (set, toggle, clear on the state; notify and host go to the host's hooks), the state goes back to the host's bind, and the panels the changed states' reads name are drawn again from the ViewModel it answers. Triggers run one after the other. */
  fire(panel: string, trigger: string, mark?: number, values?: Record<string, any>, checked?: boolean): Promise<{ effects: Record<string, any>[]; problems: Record<string, any>[]; state: Record<string, any> }>;
  /** A control's change (contract 1.2): the control takes the value and its change effects run in order with that value as the event, the state and the control go back to the host's bind, and the panels that read them are drawn again. A control the screen lacks is refused (RCH-5001; nothing runs). The painter's own controls call it when the reader picks a value; a host that draws its own (controls: false) calls it. */
  change(control: string, value: any): Promise<{ effects: Record<string, any>[]; problems: Record<string, any>[]; state: Record<string, any> }>;
  /** A panel's selected row keys (the painter's `selection` of the panel, in the order shown), reported by its kind; the bulk bar follows. */
  setSelection(id: string, keys: any[], extra?: Record<string, any>): void;
  /** The answer to a form the host posted (contract 1.5, FormAnswer {outcome, problems?, effects?, notice?, go?}): the problems shown at their fields (or at the form), a refused answer runs nothing; a sent or cancelled one runs its effects (state writes go into the next bind; notify, host, open and close are handed on), shows its notice and follows go through the route hook (the cancelable route event). A host that posts by itself calls this with what the server answered. */
  answer(panel: string, ans: Record<string, any>, where?: Record<string, any>): Promise<{ effects: Record<string, any>[]; problems: Record<string, any>[]; state: Record<string, any>; outcome: string }>;
  /** Opens an overlay (contract 1.5; the effect {do: open, overlay}): a dialog or a drawer over the view, its panels bound by the host's `options.overlay(id, {state, params})` (panels, or an object with them) or, without it, as the ViewModel holds them. At most two are open: a third closes the top one. */
  openOverlay(id: string): Promise<boolean>;
  /** Closes an overlay (the effect {do: close, overlay?}); with none named, the one on top. */
  closeOverlay(id?: string): Promise<boolean>;
  /** The control values the reader set as query text (ctl.legs=2&ctl.when=2026-01-01..), for the host's address or its own request. */
  controlQuery(): string;
  /** Paint times and counts: firstPaintMs, readyMs, paints, patches applied, ignored and dropped, lastApplyMs. */
  metrics(): Record<string, number>;
  /** Adds the datasets a streamed panel brings (panel-add, panel-replace); a name the view already has keeps its rows. */
  addDatasets(defs: Record<string, any>): number;
  /** A dataset of the painted view (contract 1.1): its fields, its rows (held, with rows patches applied) or its source. */
  dataset(name: string): Dataset | null;
  /** Stops everything, disposes every panel's drawing and empties the container. */
  dispose(): void;
  [member: string]: any;
}
/** Paints a view into an element (replacing what paint drew there before) and answers its handle. */
export declare function paint(el: HTMLElement, source: any, options?: PaintOptions): ViewHandle;
/** The kinds that have a painter, in the order they were registered. */
export declare function kinds(): string[];
/** Registers the painter of a kind (a built-in kind, or a host's own; the last registration of a name wins). */
export declare function defineKind(name: string, def: KindPainter): void;
/** The painter of a kind, or null when none is registered. */
export declare function kindOf(name: string): KindPainter | null;
/** The screen's state values as the ViewModel's state[] gave them and as the effects changed them. */
export declare class StateStore {
  constructor();
  /** Takes the ViewModel's state[] (replacing every value: the host's bind is the truth). */
  load(states: Record<string, any>[]): void;
  /** A state's value. */
  get(id: string): any;
  /** Every state's value. */
  values(): Record<string, any>;
  /** The state.<id> parameters of the next bind. */
  request(): Record<string, string | null>;
  /** The panels (and strip or title) that read any of the states, each once. */
  readers(ids: string[]): string[] | null;
  /** Runs an effect list on the values, in order. set, toggle and clear change them (a state the ViewModel does not hold is made); notify and host change nothing and are handed back for the host. Answers the effects as run: {do, state, value} for the three, the effect itself for the two. With an event (a submitted form's values, a control's new value), a set that names `event` takes that part of it and a host effect's `withEvent` arguments are filled from it; nothing is evaluated. */
  run(effects: Record<string, any>[], event?: any): { ran: Record<string, any>[]; changed: string[] };
  [member: string]: any;
}
/** Makes an element fire a mark's trigger when clicked (or Enter or Space on it), when the mark carries effects: the pointer cursor, a place in the tab order, and data-mark (the mark's place). Answers whether the mark carries effects. */
export declare function clickable(ctx: Record<string, any>, el: HTMLElement, panel: Record<string, any>, trigger: string, ix: number, mark: Record<string, any>): boolean;
/** The marks of a panel in the order the specification counts them: a table's rows (depth first through children), an hbar's bars, a chart's points, steps, events or candles, a line or area chart's x positions, the one mark of a metric, gauge or fields panel. Each mark is {set, on, ev} (the ViewModel's own objects, or the pieces beside x of a line or area chart). */
export declare function marksOf(panel: Record<string, any>): Record<string, any>[];
/** The effect list a mark carries for a trigger: its `on` list when it has one, else its `set` map written as set effects. */
export declare function effectsOf(mark: Record<string, any>, trigger: string): Record<string, any>[];
/** Whether a mark carries any effect (set or on) at all, for the cursor and the keyboard. */
export declare function hasEffects(mark: Record<string, any>): boolean;
/** The trigger a kind's marks fire. */
export declare function triggerFor(kind: string): string | null;
/** A value as a bind request carries it: text, a list's items joined by commas. */
export declare function requestText(v: any): string | null;
/** Checks a trigger against the screen as the specification's fire cases do. Answers the marks and the effects, or the refusal (RCH-5001: a panel, trigger or mark the screen does not have; nothing runs). */
export declare function resolveFire(panel: Record<string, any> | null, id: string, trigger: string, mark?: number): any;
/** Checks a form trigger (submit or cancel), an action button's press or a control's change against the screen as the specification's fire cases do. Answers the effects and the values they read as event, or the refusal (RCH-5001; nothing runs). The form's own rules are not evaluated here: the host's check hook answers them (paint.js). */
export declare function resolveWire(panel: Record<string, any> | null, id: string, trigger: string, o?: { mark: (number | undefined); values: Record<string, any> | null; control: Record<string, any> | null }): any;
/** The part of an event a path names: '' the whole event, else the dotted fields of it (null when it has none). */
export declare function pickEvent(event: any, path: string): any;
/** The fields of a form panel as the ViewModel gives them. */
export declare function formFields(panel: Record<string, any>): Record<string, any>[];
/** The object schema drishti-inputs' Form draws for a form panel's fields. */
export declare function formSchema(panel: Record<string, any>): Record<string, any>;
/** The values a form starts with (the ViewModel's, the empty ones left out). */
export declare function formValues(panel: Record<string, any>): Record<string, any>;
/** Where each problem the host answered belongs in the form: a rule's message at the rule's first field, a message that begins with a field's label at that field, any other at the first field. The form shows them in its summary and at those fields. */
export declare function problemsByField(panel: Record<string, any>, problems: Record<string, any>[]): Record<string, string>;
/** A disabled action shows why in words (contract 1.5, ActionView.disabled): the host's words are the button's title and a visible line beside it (the button's description); nothing runs. Without words the button alone is answered back. */
export declare function disabledWords(ctx: Record<string, any>, b: HTMLElement, why: (string | boolean)): HTMLElement;
/** The buttons of a panel's header, in order (an empty list: none). Each fires its place (trigger action, mark = its place), after asking when it has a confirm; a button whose requires the host does not allow is disabled. */
export declare function drawActions(ctx: Record<string, any>, panel: Record<string, any>, into: HTMLElement): void;
/** One view's historical state. */
export declare class Historical {
  constructor(view: Record<string, any>);
  /** Sets the state. */
  set(on: boolean, o?: any): boolean;
  /** Paints the state on the view (after each build, and when it changes). */
  apply(): void;
  /** Whether a trigger is refused now (and says so as an event). */
  blocks(panel: string | null, trigger: string): boolean;
  /** Stops listening. */
  stop(): void;
  [member: string]: any;
}
/** The triggers that write (refused in a read-only past view). */
export declare const WRITING_TRIGGERS: readonly string[];
/** The inline parts of a line: code, strong, emphasis and links (an address an href may carry: http, https, mailto or relative; anything else is drawn as text). */
export declare function inlineNodes(doc: Document, text: string, o?: any): Node[];
/** Text in the basic markup as nodes: # headings (drawn one level under the panel's title), paragraphs, - and 1. lists, ``` code blocks, and the inline parts. No HTML is read: a tag in the text is text. */
export declare function markupNodes(doc: Document, text: string, o?: any): DocumentFragment;
/** The words of the link statuses (a status outside them is drawn as its own word). */
export declare const LINK_STATUS: any;
/** The code point of an invisible character as the words of its token: "U+202E RLO". */
export declare function hiddenToken(ch: string): string;
/** Text as nodes with each invisible character shown as a token (a span of the class dv-inert-mark, its words the token). */
export declare function inertText(doc: Document, text: string): Node[];
/** A markup link or image as inert nodes: a link is "words (target)" with the target in its own span; an image is "[image: words]" and its target. Both are spans of text, nothing to follow or load. */
export declare function inertLink(doc: Document, src: string, image: boolean): HTMLElement;
/** The element's tag. */
export declare const INERT_ELEMENT: string;
/** The default length cap, in characters. */
export declare const INERT_MAX: number;
/** Untrusted text as inert nodes, capped. */
export declare function inertContent(doc: Document, text: string, o?: InertOptions): { nodes: DocumentFragment; truncated: boolean; length: number; shown: number };
/** Registers <drishti-inert> (or another tag); nothing when the window has none or the tag is taken. */
export declare function defineInert(o?: any): boolean;
/** The aggregations a measure may name. */
export declare const AGGS: readonly string[];
/** The engine's name for an aggregation a view names (the ViewModel says `distinct`; the engine and the server say `count_distinct`). */
export declare function engineAgg(name: string): string;
/** Aggregates values by a view's aggregation name. */
export declare function aggregate(values: any[], name: string): any;
/** The forms a dataset's rows come in. */
export declare const DATASET_FORMS: readonly string[];
/** How many rows a chart or a tree reads from a source by address at most. */
export declare const READ_LIMIT: number;
/** A raw value as text, by a format name (drishti-core's named formats) and the field's type; the mask as the mask, nothing as ''. */
export declare function valueText(v: any, fmt: string | null, type?: string): string;
/** A row's key: its key fields' values as text, joined by U+001F (docs/CONTRACTS.md, datasets); the row's place when the dataset has no key. */
export declare function rowKey(row: Record<string, any>, key: string[], index?: number): string;
/** The fields of rows given without any: every own key of the first 50 rows, in order, typed from their values. */
export declare function inferFields(rows: Record<string, any>[]): { name: string; type: string }[];
/** A derived read (docs/VIEWS.md, datasets): the rows grouped by x (and by), each measure combined by its aggregation; without any aggregation the rows as they are. limit keeps the categories with the largest first figure (the others are left out). */
export declare function derive(rows: Record<string, any>[], q: { x: string | null; by: string | null; y: ({ field: string; agg: string | null })[]; limit: number }): Record<string, any>[];
/** Whether an address may be read: http(s) (or the page's own scheme) at the page's origin, the view's origin or an origin the host allowed (options.data.allow: origins, or 'any-https'). */
export declare function allowedAddress(url: string, where: { page: string; view: string | null; allow: string[] }): string | null;
/** One dataset of a view: its fields, its rows (inline) or its source (by address or handed by the page), and the panels that read it. */
export declare class Dataset {
  constructor(name: string, def: Record<string, any>, env: Record<string, any>);
  /** A field by name. */
  field(name: string): Record<string, any> | null;
  /** Every row held or read (a source by address is read up to READ_LIMIT rows, a page at a time). */
  rows(): Promise<Record<string, any>[]>;
  /** The rows as a source: an array (rows held) or a drishti-data DataSource (by address, or one the page handed). */
  source(): Promise<(Record<string, any>[] | Record<string, any>)>;
  /** Listens to the dataset's changes: fn({reset, add, update, remove}) with whole rows (update) and keys (remove). */
  on(fn: ((a0: Record<string, any>) => void)): (() => void);
  /** A rows patch (contract 1.1): reset first, then remove, update (merged by key; an unknown key added), add (appended; an existing key updated). Only rows the dataset holds can change: a windowed source is told by its own server. */
  apply(p: { reset: Record<string, any>[]; remove: string[]; update: Record<string, any>[]; add: Record<string, any>[] }): boolean;
  [member: string]: any;
}
/** The datasets of a view, by name (made when the view is drawn; nothing is read until a panel asks). */
export declare function datasetsOf(vm: Record<string, any>, env: Record<string, any>): Map<string, Dataset>;
/** Whether a value is the Data Protocol's mask ({"$masked": true}): a value the reader may not see. */
export declare function isMasked(v: any): boolean;
/** The message kinds a view's stream carries. */
export declare const LIVE_KINDS: readonly string[];
/** One view's subscription to its stream. */
export declare class LiveLink {
  constructor(handle: Record<string, any>, o: LiveOptions);
  /** Reads the view again and paints it (a gap the stream could not fill, or a new epoch). */
  resync(): void;
  /** Stops the subscription (and the connection it made). */
  stop(): void;
  [member: string]: any;
}
/** A button of type "button" with the caller's class, words, attributes and listeners. */
export declare const tbtn: any;
/** The control kinds drawn (contract 1: ControlView.kind); another kind is drawn as a search field. */
export declare const CONTROL_KINDS: readonly string[];
/** Milliseconds of rest before a typed value (search, a number) counts. */
export declare const TYPING_PAUSE_MS: number;
/** The value handed to a view's change(): a multi-select's list, else the text. */
export declare const handed: any;
/** The controls of one painted ViewModel, drawn into the view's header, side bar and panels' headers. */
export declare class Controls {
  constructor(view: Record<string, any>, list: Record<string, any>[], panels: { drawn: string[]; all: boolean });
  /** Keeps a control's value when the control says remember (the view calls it for every pick and change()). */
  keep(id: string, text: string): void;
  /** The reader's value of a control now. */
  value(id: string): string;
  /** Draws every control's holder in its place (the frames exist), then fills them with drishti-inputs' components. */
  mount(screen: Record<string, any>, frames: Map<string, Record<string, any>>, focus?: string): HTMLElement | null;
  /** A value taken by the view (a pick, or the host's change()): the widget shows it. */
  show(id: string): void;
  /** The controls a bind answered: new options draw the control again (not while the reader is in it), a corrected value is shown. */
  reconcile(list: Record<string, any>[]): void;
  /** Says in the status region (read by a screen reader) what the last change did. */
  say(text: string): void;
  /** The control that holds the focus. */
  focused(): string | null;
  /** Puts the focus on a control's component. */
  focus(id: string): void;
  /** Stops the pending picks and takes every component out (an open list closes). */
  dispose(): void;
  [member: string]: any;
}
/** The control values a host gives: a query text ("legs=2&ctl.when=2026-01-01..") or an object, keyed by the control's id (ctl. dropped). */
export declare function controlValues(given: (string | Record<string, any>)): Record<string, string>;
/** The query text of control values (ctl.<id>=<value>&...), commas and colons kept readable. */
export declare function controlQuery(values: Record<string, string>, ids?: string[]): string;
/** A ControlView's value as text: a multi-select's values joined with commas, a range from..to, empty when none. */
export declare function controlText(c: Record<string, any>): string;
/** The element's tag. */
export declare const VIEW_ELEMENT: string;
/** The attributes the element reads (each as the option of the same name; live is the events address). */
export declare const VIEW_ATTRIBUTES: readonly string[];
/** Registers <elements-view> (or another tag) in a window's custom elements; nothing when the window has none or the tag is taken. */
export declare function define(o?: { tag: string; window: Record<string, any> }): boolean;
/** Registers a panel kind's painter: a host's own kind, drawn in the frame, with the states, the layout and the patches of every kind. */
export declare function registerKind(name: string, def: KindPainter): void;
/** Registers <elements-view> in a page (the bundle calls it when it loads); nothing under Node. */
export declare function install(root: Record<string, any>): void;
/** Rows drawn at first, and added by each "Show more". */
export declare const PAGE_ROWS: number;
/** A table drawn into a body (the drill table draws one per level): sort, filter box, paging; `onDrill(place)` is called for a row that carries `drill`. */
export declare function tableView(body: HTMLElement, panel: Record<string, any>, ctx: Record<string, any>, o?: any): any;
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
export declare function cellPasses(text: string, numeric: boolean, f: any, shown?: string): boolean;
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
/** Starts the libraries this old name holds (the pack calls it when it loads; each was started as it loaded, and defines what it defines once). */
export declare function install(root: Window): void;

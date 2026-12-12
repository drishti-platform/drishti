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
/* drishti-app 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface ClientOptions {
  base?: string;
  asOf?: (string | (() => string | null));
  asOfHeader?: string;
  asOfHeaders?: ((a0: (string | Record<string, any>)) => Record<string, string>);
  headers?: Record<string, string>;
  credentials?: string;
  retries?: number;
  retryDelay?: number;
  timeout?: number;
  onUnauthorized?: ((a0: ApiError) => void);
  fetch?: ((a0: string, a1: Record<string, any>) => Promise<Response>);
  unreachable?: string;
  errorFrom?: ((a0: any, a1: number) => ({ code: string | null; detail: string | null; issues: any[] | null } | string | null | undefined));
}
export interface CallOptions {
  signal?: AbortSignal;
  headers?: Record<string, string>;
  asOf?: string | null;
  retries?: number;
  timeout?: number;
  fallback?: string;
  as?: ('json' | 'text' | 'blob' | 'response');
}
export interface Envelope {
  ok: boolean;
  status: number;
  body: any;
  error: ApiError | null;
}
export interface ShellBarItem {
  id: string;
  label: string;
  icon?: (string | Node | ((a0: Document) => Node));
  count?: number;
  href?: string;
  run?: ((a0: ShellBarItem) => void);
  tone?: string;
}
export interface ShellOptions {
  brand?: { text: string; href: string; label: string };
  commandLine?: (CommandLine | Record<string, any> | Node);
  asOf?: (AsOf | Record<string, any> | Node);
  bar?: ShellBarItem[];
  subBar?: { facts: { label: string; value: string; tone: string }[]; actions: ({ id: string; label: string; href: string; run: (() => void); disabled: boolean })[]; title: string };
  tabs?: { id: string; label: string; href: string; count: number }[];
  current?: string;
  footer?: { text: string; items: { text: string; href: string }[] };
  main?: Node;
  route?: RouteState;
  state?: Record<string, any>;
  navLabel?: string;
  skipLabel?: string;
  toastMs?: number;
}
export interface AsOfOptions {
  kind?: ('date' | 'instant' | 'position');
  value?: any;
  min?: string;
  max?: string;
  step?: (string | number);
  positions?: { id: string; label: string }[];
  markers?: { at: string; label: string }[];
  playMs?: number;
  bus?: import('../drishti-kernel/drishti-kernel').EventBus;
  onChange?: ((a0: Record<string, any>) => void);
  snap?: ((a0: (string | Record<string, any>)) => (string | Record<string, any>));
  label?: string;
  strip?: boolean;
  announce?: boolean;
}
export interface Mnemonic {
  word: string;
  arg?: (string | { name: string; required: boolean });
  title: string;
  go: ((a0: string, a1: Record<string, any>) => any);
}
export interface Suggestion {
  title: string;
  detail?: string;
  go: (() => any);
}
export interface PaletteCommand {
  id: string;
  title: string;
  group?: string;
  detail?: string;
  words?: string[];
  keys?: string[];
  href?: string;
  run?: ((a0: PaletteCommand) => void);
}
export interface DockNode {
  type: ('tabs' | 'split');
  panels?: string[];
  active?: string;
  dir?: ('row' | 'column');
  ratio?: number;
  a?: DockNode;
  b?: DockNode;
}
export interface DockOptions {
  model: DockModel;
  render: ((a0: string) => HTMLElement);
  title?: ((a0: string) => string);
  popOut?: boolean;
}
export interface ChipOptions {
  channel: string;
  bus?: Record<string, any>;
  describe?: ((a0: string[]) => string);
  history?: number;
}
/** The options of a tour. */
export interface TourOptions {
  steps?: number;
  at?: number;
  onStep?: ((a0: number) => void);
  words?: ((a0: number, a1: number) => string);
}
/** The default name of the header that carries the page's as-of date (option asOfHeader). */
export declare const AS_OF_HEADER: string;
/** A failed call, in words. */
export declare class ApiError {
  constructor(message: string, info?: { status: number; code: string | null; detail: string | null; body: any; issues: any[]; aborted: boolean; timedOut: boolean });
  [member: string]: any;
}
/** The words of an error answer: its code and the server's detail ("E-1001 ..."), else the fallback. */
export declare function errorWords(body: any, status: number, fallback?: string): { message: string; code: string | null; detail: string | null };
/** An API client. */
export declare class ApiClient {
  constructor(o?: ClientOptions);
  /** Calls the server; resolves with the answer (JSON by default; null for 204) or rejects with an ApiError in words. */
  request(method: string, path: string, body?: any, c?: CallOptions): Promise<any>;
  /** The call's outcome as an envelope that never rejects ({ok, status, body, error}), for code that branches on the status. */
  send(method: string, path: string, body?: any, c?: CallOptions): Promise<Envelope>;
  /** A GET (retried on a network failure or a busy server). */
  get(path: string, c?: CallOptions): Promise<any>;
  /** A POST (never retried unless asked). */
  post(path: string, body?: any, c?: CallOptions): Promise<any>;
  /** A PUT. */
  put(path: string, body?: any, c?: CallOptions): Promise<any>;
  /** A PATCH. */
  patch(path: string, body?: any, c?: CallOptions): Promise<any>;
  /** A DELETE. */
  del(path: string, c?: CallOptions): Promise<any>;
  [member: string]: any;
}
/** A new API client. */
export declare function createClient(o?: ClientOptions): ApiClient;
/** The client a console page shares: same origin, the browser's session. In the console the as-of date travels in its cookie (the console sends it on as X-Drishti-As-Of); a page that calls a Drishti server directly makes its own client with {asOf}. */
export declare const api: ApiClient;
/** One line of a screen's "call and throw in words" helper: the fetch the console's screens used to write each for itself. */
export declare function call(method: string, url: string, body?: any, c?: CallOptions): Promise<any>;
/** The longest serialized state (characters) an address may carry. */
export declare const ROUTE_MAX: number;
/** A state as one short string of URL-safe characters. */
export declare function serializeRoute(state: Record<string, any>): string;
/** The state a string stands for, or null when it is empty, damaged or not an object (a link somebody edited opens the screen as new). */
export declare function restoreRoute(text: string | null): Record<string, any> | null;
/** The route state of a window: one query parameter of its address. */
export declare class RouteState {
  constructor(win: Window, o?: { param: string; push: boolean });
  /** The state in the address now (null when none or damaged). */
  read(): Record<string, any> | null;
  /** Writes the state into the address (an empty state takes the parameter off); other parameters stay. */
  write(state: Record<string, any>, w?: { push: boolean }): string;
  /** Hears the back and forward buttons: fn gets the state of the address then. */
  onChange(fn: ((a0: Record<string, any> | null) => void)): (() => void);
  /** Stops listening. */
  destroy(): void;
  [member: string]: any;
}
/** A route state for a window. */
export declare function routeState(win: Window, o?: Record<string, any>): RouteState;
/** Splits what was typed into its first word and the rest. */
export declare function parseCommandLine(text: string): { word: string; arg: string };
/** The command line. */
export declare class CommandLine {
  constructor(doc: Document, o?: Record<string, any>);
  /** Registers a mnemonic; the function returned takes it off. */
  register(m: Mnemonic): (() => void);
  /** The mnemonics, by word. */
  mnemonics(): ({ word: string; arg: { name: string; required: boolean } | null; title: string })[];
  /** The words run before, newest first. */
  history(): string[];
  /** Puts the focus in the line. */
  focus(): void;
  /** Runs what was typed (the GO key): a mnemonic with its argument, else the host's fallback. */
  run(text?: string): Promise<{ ok: boolean; kind: string; message: string | null }>;
  /** Takes the line out of the page. */
  destroy(): void;
  [member: string]: any;
}
/** A new command line. */
export declare function commandLine(doc: Document, o?: Record<string, any>): CommandLine;
/** The as-of control. */
export declare class AsOf {
  constructor(doc: Document, o?: AsOfOptions);
  /** Paused: the page stops taking live changes and stays on the present (the value is still live); a past view is left first. One asof.changed, with paused set. */
  setPaused(on: boolean): boolean;
  /** The mode in words: live, paused or date. */
  mode(): string;
  /** The value now. */
  get(): (string | Record<string, any>);
  /** Sets the value; one asof.changed when it differs. */
  set(v: any, source?: string): boolean;
  /** Moves by steps (negative: back); from live it starts at the newest place. At either end it stays. */
  step(n: number): boolean;
  /** Starts Play: one step forward each playMs until the newest place, then it stops. */
  play(): void;
  /** Stops Play. */
  pause(): void;
  /** Plays when stopped, pauses when playing. */
  toggle(): void;
  /** Registers the step keys with a key registry (ELM-002): {back, forward, live} are key names (default Alt+ArrowLeft, Alt+ArrowRight, Alt+L); a clash with another binding throws there. Returns a function that takes them off. */
  bindKeys(keys: { register: ((a0: Record<string, any>) => (() => void)) }, k?: { back: string; forward: string; live: string; scope: string; group: string }): (() => void);
  /** Marks a root element as a past view while the value is not live (data-asof-historical), for a host's styling, and keeps it so. Returns a function that stops. */
  mark(root: Element): (() => void);
  /** Stops Play and the key bindings and takes the control out of the page. */
  destroy(): void;
  [member: string]: any;
}
/** A new as-of control. */
export declare function asOfControl(doc: Document, o?: AsOfOptions): AsOf;
/** The application shell. */
export declare class AppShell {
  constructor(doc: Document, o?: ShellOptions);
  /** Hears an event: tab {id}, bar {id}, action {id}, state {state}. */
  on(type: ('tab' | 'bar' | 'action' | 'state'), fn: ((a0: Record<string, any>) => void)): (() => void);
  /** Replaces the icon row. */
  setBar(items: ShellBarItem[]): AppShell;
  /** Sets the count of one bar item (the bell, the inbox); announced when it grows. */
  setCount(id: string, count: number): AppShell;
  /** Replaces the sub-bar: the facts about the page and its actions. */
  setSubBar(sub: Record<string, any> | null): AppShell;
  /** Disables or enables the sub-bar's actions that write (a past view is read only): every action with write: true, or all when ids is null. */
  disableActions(disabled: boolean, ids?: string[] | null): AppShell;
  /** Replaces the link tabs; the current one carries aria-current="page". */
  setTabs(tabs: { id: string; label: string; href: string; count: number }[], current?: string): AppShell;
  /** Marks a tab current. */
  setCurrent(id: string): AppShell;
  /** Replaces the footer. */
  setFooter(f: { text: string; items: { text: string; href: string }[] } | null): AppShell;
  /** Shows a notification in the shell's tray (announced politely; it goes by itself). */
  notify(n: { text: string; tone: string; action: { label: string; run: (() => void) }; timeout: number; href: string }): { element: HTMLElement; close: (() => void) } | null;
  /** The page's state (a copy). */
  get(): Record<string, any>;
  /** Merges keys into the page's state and writes it to the address (a key set to null leaves it); one state event. */
  setState(patch: Record<string, any>, w?: { push: boolean }): Record<string, any>;
  /** Takes the shell out of the page. */
  destroy(): void;
  [member: string]: any;
}
/** A new application shell. */
export declare function appShell(doc: Document, o?: ShellOptions): AppShell;
/** How well a query's letters follow a text, or -1 when they do not occur in order. Runs of letters and letters at the start of a word score higher, an earlier match scores higher. */
export declare function fuzzyScore(query: string, text: string): number;
/** The commands that match a query, best first (title, then synonyms and the detail count less); every command when the query is empty. */
export declare function rankCommands(commands: PaletteCommand[], query: string, limit?: number): PaletteCommand[];
/** The commands of the console's keymap registry (Drishti.keys: register/list): each registered key with a description, run by firing its chord at the document, so the registry's own scope and conditions apply. */
export declare function keymapCommands(registry: { list: (() => { id: string; keys: string[]; description: string; group: string }[]) }, doc: Document): PaletteCommand[];
/** The palette: a dialog with a search box and a list, over a page's registered commands. */
export declare class CommandPalette {
  constructor(doc: Document, o?: { placeholder: string; label: string; empty: string; limit: number; source: (() => PaletteCommand[]); onRun: ((a0: PaletteCommand) => void); groupOrder: string[] });
  /** Registers commands; the function returned takes them off. */
  register(commands: (PaletteCommand | PaletteCommand[])): (() => void);
  /** Whether it is open. */
  isOpen(): boolean;
  /** Opens it with an empty search (what had the focus gets it back on close). */
  open(): void;
  /** Closes it; focus goes back to what had it. */
  close(): void;
  /** Opens it when closed, closes it when open. */
  toggle(): void;
  /** Closes it and takes it out of the page. */
  destroy(): void;
  [member: string]: any;
}
/** Binds Ctrl+K and Cmd+K to a palette: through the console's keymap registry when it is given (so the "?" list shows it and a clash is found), else a keydown on the window. Returns a function that takes the binding off. */
export declare function bindPaletteKey(win: Window, palette: CommandPalette, registry?: { register: ((a0: Record<string, any>) => (() => void)) }): (() => void);
/** The dock's layout as data. */
export declare class DockModel {
  constructor(root?: DockNode);
  /** A model with the panels in one group. */
  static of(ids: string[]): DockModel;
  /** Listens to changes. */
  onChange(fn: ((a0: DockModel) => void)): (() => void);
  /** Every panel id, in layout order. */
  panels(): string[];
  /** The tab group holding a panel. */
  groupOf(id: string): DockNode | null;
  /** Adds a panel as a tab of the group of another (or of the first group). */
  add(id: string, besideId?: string): void;
  /** Makes a panel the shown one of its group. */
  activate(id: string): void;
  /** Takes a panel out (an emptied group goes, its sibling takes its place). */
  close(id: string): void;
  /** Splits the group of a panel and puts the panel in the new half (after: right or below; before: left or above). */
  split(id: string, dir: ('row' | 'column'), besideId?: string, before?: boolean): void;
  /** Moves a panel into the group of another as a tab. */
  moveToGroupOf(id: string, intoId: string): void;
  /** Sets the share of a split (the node as found in root). */
  setRatio(node: DockNode, ratio: number): void;
  /** The workspace as data, to keep (JSON). */
  toJSON(): DockNode;
  /** A model from a saved workspace; panels not in `known` are dropped and `known` panels it lacks are added to the first group, so a workspace saved before a panel existed still opens. */
  static fromJSON(saved: DockNode, known: string[]): DockModel;
  [member: string]: any;
}
/** The dock drawn: groups with tabs, splits with handles, a keyboard path for every move. */
export declare class Dock {
  constructor(host: HTMLElement, o: DockOptions);
  /** Draws the layout again (the model calls it on every change). */
  draw(): void;
  /** Moves a panel into a window of its own; closing that window brings it back as a tab. */
  popOut(id: string): Window | null;
  /** Stops listening and takes the dock out (pop-out windows are closed). */
  destroy(): void;
  [member: string]: any;
}
/** Keeps a workspace in the browser under a key (this person's, this browser's; a failure to store is silent). */
export declare function workspaceStore(key: string, storage?: Storage): { save: ((a0: DockModel) => void); load: ((a0: string[]) => DockModel | null); clear: (() => void) };
/** The last selections of a channel, newest first, each once. */
export declare class SelectionHistory {
  constructor(limit?: number);
  /** Remembers a selection (an empty one is not kept; the same set again moves to the front). */
  push(channel: string, ids: string[], label?: string): void;
  /** The history, newest first. */
  list(): { channel: string; ids: string[]; label: string; at: number }[];
  [member: string]: any;
}
/** The chip: the selection now, a Clear, and a History menu that brings an earlier selection back (published on the channel). */
export declare class SelectionChip {
  constructor(host: HTMLElement, o: ChipOptions);
  /** Clears the selection of the channel (every card hears it). */
  clear(): void;
  /** Brings an earlier selection back. */
  restore(index: number): void;
  /** Draws the chip again. */
  draw(): void;
  /** Stops listening and takes the chip out. */
  destroy(): void;
  [member: string]: any;
}
/** A page walked in steps: the parts marked for a step shown, the others hidden, Back and Next and the step in words. */
export declare class Tour {
  constructor(root: Element, o?: TourOptions);
  /** Shows a step (clamped to the steps there are). */
  go(n: number): number;
  /** The next step. */
  next(): number;
  /** The step before. */
  back(): number;
  /** Stops the tour: every part shown again, the controls let go. */
  destroy(): void;
  [member: string]: any;
}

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
/* drishti-inputs-core 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface ButtonOptions {
  label?: string;
  action?: string;
  variant?: ('plain' | 'primary' | 'link' | 'bare');
  pressed?: boolean;
  toggle?: boolean;
  role?: string;
  selected?: boolean;
  current?: boolean;
  title?: string;
  disabled?: boolean;
  cls?: string;
  data?: Record<string, string>;
  attrs?: Record<string, string>;
  onClick?: ((a0: Event) => void);
}
export interface ButtonGroupOptions {
  label?: string;
  buttons: ButtonOptions[];
  mode?: ('none' | 'single');
  value?: string;
  cls?: string;
}
export interface ComboboxOptions {
  source: (((string | number | ChoiceOption))[] | ((a0: string, a1: AbortSignal) => Promise<any[]>));
  value?: ({ value: (string | number | boolean); label: string } | '');
  debounceMs?: number;
  minChars?: number;
  cacheSize?: number;
  allowFree?: boolean;
  label?: string;
  placeholder?: string;
  renderOption?: ((a0: Record<string, any>, a1: HTMLElement) => void);
  input?: HTMLInputElement;
  suggest?: boolean;
}
export interface PickerItem {
  id: string;
  label: string;
  detail?: string;
  icon?: string;
  note?: string;
  checked?: boolean;
  disabled?: boolean;
  why?: string;
  children?: PickerItem[];
  open?: boolean;
}
export interface PickerGroup {
  id: string;
  label: string;
  items: PickerItem[];
  collapsed?: boolean;
  columns?: boolean;
}
export interface FileDropOptions {
  label?: string;
  hint?: string;
  accept?: string[];
  disabled?: boolean;
  multiple?: boolean;
}
/** A server's answer to an upload, parsed: any JSON value (null when it is not JSON). */
export type JsonValue = any;
/** One choice of a list, given whole. */
export interface ChoiceOption {
  value?: (string | number | boolean);
  label?: string;
  detail?: string;
  group?: string;
  disabled?: boolean;
}
export interface MultiSelectOptions {
  options: ((string | number | ChoiceOption))[];
  value?: (((string | number | boolean))[] | '');
  maxChips?: number;
  max?: number;
  selectAll?: boolean;
  label?: string;
  placeholder?: string;
}
export interface NavItem {
  id: string;
  label: string;
  detail?: string;
  keywords?: string;
  group?: string;
  children?: NavItem[];
  disabled?: boolean;
}
export interface NavListOptions {
  items: NavItem[];
  value?: string;
  search?: boolean;
  placeholder?: string;
  empty?: string;
  label?: string;
  expanded?: boolean;
}
export interface SelectOptions {
  options?: ((string | number | ChoiceOption))[];
  value?: (string | number | boolean) | null;
  label?: string;
  placeholder?: string;
  search?: (boolean | string);
  searchMin?: number;
  name?: string;
  disabled?: boolean;
  renderOption?: ((a0: Record<string, any>, a1: HTMLElement) => void);
  native?: boolean;
}
export interface SplitPaneDef {
  id?: string;
  content?: (HTMLElement | string);
  size?: number;
  min?: number;
  max?: number;
  label?: string;
}
export interface SplitPaneOptions {
  direction?: ('horizontal' | 'vertical');
  panes: SplitPaneDef[];
  persistKey?: string;
  step?: number;
  label?: string;
}
export interface SwitchOptions {
  label?: string;
  help?: string;
  value?: boolean;
  disabled?: boolean;
}
export interface TabDef {
  id: string;
  label: string;
  content?: (HTMLElement | string | (() => (HTMLElement | string)));
  badge?: (string | number);
  disabled?: boolean;
  closable?: boolean;
}
export interface TabsOptions {
  tabs: TabDef[];
  value?: string;
  orientation?: ('horizontal' | 'vertical');
  manual?: boolean;
  label?: string;
}
export interface TreePickerOptions {
  nodes: TreeNode[];
  loadChildren?: ((a0: Record<string, any>) => Promise<any[]>);
  search?: ((a0: string) => Promise<{ node: Record<string, any>; path: Record<string, any>[] }[]>);
  multiple?: boolean;
  value?: string[];
  inline?: boolean;
  label?: string;
  placeholder?: string;
}
export interface TreeNode {
  id: string;
  label: string;
  detail?: string;
  children?: TreeNode[];
  hasChildren?: boolean;
  disabled?: boolean;
}
/** A visible row of the tree. */
export interface TreeRow {
  node: TreeNode;
  depth: number;
  branch: boolean;
  expanded: boolean;
  state: ('checked' | 'mixed' | 'unchecked');
  status: string | null;
  match: boolean;
}
/** A new id for an element of a component ("di-<prefix>-<n>"). */
export declare function uid(prefix: string): string;
/** A function that runs fn once calls stop for ms milliseconds (the last call's arguments); .cancel() drops a pending call, .flush() runs it now. */
export declare function debounce(fn: ((...rest: any[]) => void), ms: number): ((...rest: any[]) => void);
/** The base of every input component: the host element, the options, typed events on a bus and on the element. */
export declare class InputBase {
  constructor(host: HTMLElement, options: Record<string, any>, cls: string);
  /** Listens to one of the component's events. */
  on(name: string, fn: ((a0: Record<string, any>, a1: string) => void)): (() => void);
  /** Emits an event on the bus and as a DOM event drishti:<kebab-name> on the host (bubbling). */
  emit(name: string, detail?: Record<string, any>): void;
  /** Makes an element of this document. */
  el(tag: string, p?: Record<string, any>, children?: any[]): HTMLElement;
  /** Takes the component out of its element. */
  destroy(): void;
  [member: string]: any;
}
/** A floating panel under an anchor (position fixed, in the page's body): a click outside and Escape close it; focus goes back to where it was. */
export declare class Popover {
  constructor(doc: Document, o?: { cls: string; label: string; role: string; onClose: (() => void); theme: Element });
  /** Whether it is open. */
  isOpen(): boolean;
  /** Opens the panel under an anchor with its content. */
  open(anchor: Element, content: Node, o?: { focus: boolean }): HTMLElement;
  /** Places the panel again (its content changed size). */
  place(): void;
  /** Closes the panel. */
  close(refocus?: boolean): void;
  [member: string]: any;
}
/** Options in a list (role listbox): drawn up to a cap, the active one kept by aria-activedescendant on the element that keeps the focus. */
export declare class Listbox {
  constructor(doc: Document, o: { multiple: boolean; cap: number; label: string; render: ((a0: Record<string, any>, a1: HTMLElement) => void); onPick: ((a0: Record<string, any>, a1: Event) => void); followActive: boolean });
  /** Draws options. */
  render(items: { value: any; label: string; detail: string; disabled: boolean; group: string }[], selected: ((a0: Record<string, any>) => boolean), o?: { more: number; empty: string }): void;
  /** Makes an option the active one (scrolled into view) and tells the focused element. */
  setActive(i: number, owner?: Element): void;
  /** A key from the element with the focus: moves the active option or picks it. Returns whether the key was the list's. */
  key(e: KeyboardEvent, owner: Element): boolean;
  [member: string]: any;
}
/** Options as the components take them: strings, numbers, or {value, label, detail, disabled, group}. */
export declare function normalizeOptions(list: ((string | number | Record<string, any>))[]): { value: any; label: string; detail: string; disabled: boolean; group: string }[];
/** Options that match a search, best first: the label that is the word, then the label starting with it, then a word of it starting with it, then containing it; the detail last. Every word of the search must match; items that match nothing are left out (items that are plain strings, numbers or {value} are read as their label and come back as given). */
export declare function searchOptions(items: { label: string; detail: string }[], q: string): Record<string, any>[];
/** A tree with lazy children, tri-state checks and search. */
export declare class TreeModel {
  constructor(o: { nodes: TreeNode[]; loadChildren: ((a0: TreeNode) => Promise<TreeNode[]>); multiple: boolean; value: string[] });
  /** Replaces the roots (and everything under them). */
  setNodes(nodes: TreeNode[]): void;
  /** A node by id. */
  node(id: string): TreeNode | null;
  /** Whether a node has, or may have, children. */
  isBranch(n: TreeNode): boolean;
  /** The ids from the root down to a node's parent. */
  ancestors(id: string): string[];
  /** The path of labels to a node ("Rates › Swaps"). */
  pathLabel(id: string): string;
  /** Opens or closes a node; opening an unloaded branch asks the loader for its children. */
  toggle(id: string, open?: boolean): Promise<void>;
  /** Loads a node's children when they are not known yet. */
  ensureChildren(n: TreeNode): Promise<void>;
  /** A node's state: checked (it or an ancestor is), mixed (something under it is), unchecked. */
  stateOf(id: string): ('checked' | 'mixed' | 'unchecked');
  /** Checks or unchecks a node (single: picks it alone). The selection stays compact: a parent whose children are all checked becomes the parent; unchecking under a checked parent checks the parent's other children instead. */
  check(id: string, on?: boolean): void;
  /** Checks every root (everything), or nothing. */
  checkAll(on: boolean): void;
  /** The selection: compact (a checked node stands for everything under it; the default) or the loaded leaves under it. */
  getValue(o?: { mode: ('compact' | 'leaves') }): string[];
  /** Sets the selection (ids; ids not loaded yet are kept and apply when they load). */
  setValue(ids: string[]): void;
  /** Searches: the loaded nodes whose label or detail holds every word, with their ancestors opened. With a server hook, its answer (nodes with their paths) is merged in first. */
  search(q: string, server?: ((a0: string) => Promise<{ node: TreeNode; path: TreeNode[] }[]>)): Promise<number>;
  /** The visible rows, in order: the roots and the children of open nodes (only the search's matches and their ancestors while searching). */
  rows(): TreeRow[];
  /** The selection in words: "Rates, FX › Spot" or "3 selected" past a few; "Everything" when every root is checked. */
  summary(o?: { max: number; none: string }): string;
  [member: string]: any;
}
/** A tree picker. Events: change {value, leaves}, open, close, loadFailed {id, error}. */
export declare class TreePicker extends InputBase {
  constructor(host: HTMLElement, options: TreePickerOptions);
  /** Opens the panel (focus in the search field). */
  open(): void;
  /** Closes the panel. */
  close(): void;
  /** Draws the tree, the count and the button's words. */
  render(): void;
  /** Opens or closes a node (children from the server the first time). */
  expand(id: string, open?: boolean): Promise<void>;
  /** Checks everything or nothing. */
  checkAll(on: boolean): void;
  /** The checked ids (compact), or the loaded leaves under them. */
  getValue(o?: { mode: ('compact' | 'leaves') }): string[];
  /** Sets the checked ids. */
  setValue(ids: string[]): void;
  /** Replaces the roots. */
  setNodes(nodes: TreeNode[]): void;
  [member: string]: any;
}
/** A field picker. */
export declare class FieldPicker {
  constructor(doc: Document, o: { label: string; title: string; hint: string; groups: (() => PickerGroup[]); onPick: ((a0: PickerItem, a1: PickerItem | null, a2: { close: boolean }) => void); link: { label: string; run: (() => void) }; theme: Element; keys: string });
  /** Whether it is open. */
  isOpen(): boolean;
  /** Opens the picker under an anchor. */
  open(anchor: Element): HTMLElement;
  /** Closes it. */
  close(): void;
  /** Draws the items again (after a pick changed them), keeping the search and the active item. */
  refresh(): void;
  [member: string]: any;
}
/** A multi-select with search, chips and select-all. Events: change {value, added, removed}, open, close. */
export declare class MultiSelect extends InputBase {
  constructor(host: HTMLElement, options: MultiSelectOptions);
  /** Opens the list. */
  open(): void;
  /** Closes the list. */
  close(): void;
  /** Picks or unpicks one value. */
  toggle(v: any): void;
  /** Picks every option the search matches (or every option), or none (Clear: every pick, matching or not). */
  selectAll(on: boolean): void;
  /** Draws the chips. */
  render(): void;
  /** The picked values, in the options' order. */
  getValue(): any[];
  /** Sets the picked values. */
  setValue(values: any[]): void;
  /** Replaces the options (picks that are no longer options are dropped). */
  setOptions(options: any[]): void;
  /** Puts the keyboard focus in the field. */
  focus(): void;
  [member: string]: any;
}
/** Options from a source as a person types: debounced, cached, aborted and in order. */
export declare class TypeAhead {
  constructor(o: { source: (any[] | ((a0: string, a1: AbortSignal) => Promise<any[]>)); debounceMs: number; minChars: number; cacheSize: number; onResult: ((a0: { query: string; options: any[]; error: Error | null; loading: boolean }) => void) });
  /** Asks for the options of a query (after the debounce); the answer goes to onResult. */
  query(q: string): void;
  /** Aborts the request in flight. */
  abort(): void;
  /** Stops: no answer is given after this. */
  cancel(): void;
  [member: string]: any;
}
/** A combobox with type-ahead. Events: change {value, option}, search {query}, error {error}. */
export declare class Combobox extends InputBase {
  constructor(host: HTMLElement, options: ComboboxOptions);
  /** Whether the list is open. */
  isOpen(): boolean;
  /** Closes the list. */
  close(): void;
  /** Picks an option. */
  pick(it: { value: any; label: string }): void;
  /** The value ({value, label}) or null. */
  getValue(): { value: any; label: string } | null;
  /** Sets the value. */
  setValue(v: { value: any; label: string } | null, emit?: boolean, option?: Record<string, any>): void;
  /** Puts the keyboard focus in the field. */
  focus(): void;
  /** Stops the type-ahead and takes the combobox out. */
  destroy(): void;
  [member: string]: any;
}
/** A single-choice select with keyboard, type-ahead and search. Events: change {value, option} (the value changed), pick {value, option} (a person picked, the same value too), open, close. */
export declare class Select extends InputBase {
  constructor(host: HTMLElement, options: SelectOptions);
  /** Opens the list (on the picked option, or the first). */
  open(at?: number): void;
  /** Closes the list. */
  close(refocus?: boolean): void;
  /** Picks an option (a disabled one is refused). */
  pick(it: { value: any; label: string }): void;
  /** The value picked, or null. */
  getValue(): any;
  /** The option picked ({value, label, detail, group, disabled}), or null (nothing picked, or a value no option has). */
  getOption(): Record<string, any> | null;
  /** Sets the value: an option's value (the option's own value is kept: "0.99" picks the option 0.99), or one no option has (shown as it is). */
  setValue(v: any, emit?: boolean): void;
  /** Replaces the options; the value is kept when an option still has it, else value (when given), else the first enabled option. */
  setOptions(list: any[], value?: any): void;
  /** Turns the select on or off. */
  setDisabled(off: boolean): void;
  /** Puts the keyboard focus on the control. */
  focus(): void;
  [member: string]: any;
}
/** A Select in its own <drishti-select> element, for a screen or a library that draws one in code: the element carries the attributes (an id, a hook, a class, a name), its value and component are as on any page (el.value, el.component, el.disabled, el.focus()), and a pick fires input and change on it as a native select's did. options as the Select's; options.options may be values, [value, label] pairs or objects. */
export declare function selectElement(doc: Document, options: SelectOptions, attrs?: Record<string, any>): HTMLElement;
/** Gives a <drishti-select> element the properties a native select had, read through its component: value, disabled and focus(). */
export declare function selectProperties(box: HTMLElement): void;
/** A split pane. Events: resize {sizes: {id: share}, px: {id: px}} (on every move; a drag also emits resized {…} when it ends). */
export declare class SplitPane extends InputBase {
  constructor(host: HTMLElement, options: SplitPaneOptions);
  /** The panes' shares of the container, by id (they add up to one). */
  getSizes(): Record<string, number>;
  /** The panes' sizes in px as drawn, by id. */
  sizesPx(): Record<string, number>;
  /** Sets the shares by id (any numbers; they are scaled to add up to one); a pane left out keeps its share. No event. */
  setSizes(sizes: Record<string, number>): void;
  /** A pane's element, to fill or read. */
  pane(id: string): (HTMLElement | null);
  /** The value is the shares by id. */
  getValue(): Record<string, number>;
  /** Sets the shares (as setSizes). */
  setValue(v: Record<string, number>): void;
  /** Takes the split out of its element (the panes' content stays in the page's hands: it is removed with the element). */
  destroy(): void;
  [member: string]: any;
}
/** Tabs. Events: change {value, previous}, close {value} (the tab is removed unless the listener's page keeps it by calling addTab again). A closable tab is closed with Delete on the tab (said to assistive technology as its description) or with a click on its ×, which is a mark for the pointer and not a control of its own. */
export declare class Tabs extends InputBase {
  constructor(host: HTMLElement, options: TabsOptions);
  /** The open tab's id. */
  getValue(): (string | null);
  /** Opens a tab by id (a disabled or unknown id is ignored). */
  setValue(id: string, tell?: boolean): void;
  /** A tab's panel element. */
  panel(id: string): (HTMLElement | null);
  /** Adds a tab at the end (an existing id is replaced). */
  addTab(def: TabDef, open?: boolean): void;
  /** Removes a tab; when it was open the next enabled one (or the one before) opens. */
  removeTab(id: string, quiet?: boolean): void;
  /** Changes a tab's badge (a count or word; empty removes it). */
  setBadge(id: string, badge: (string | number)): void;
  [member: string]: any;
}
/** A navigator. Events: change {value, item}, expand {id, open}, search {query, count}. */
export declare class NavList extends InputBase {
  constructor(host: HTMLElement, options: NavListOptions);
  /** Opens or closes a branch (no argument: turns it). */
  toggle(id: string, open?: boolean): void;
  /** The picked item's id. */
  getValue(): (string | null);
  /** Picks an item by id, without an event (its parents open). */
  setValue(id: (string | null)): void;
  /** Replaces the items. */
  setItems(items: NavItem[]): void;
  /** Sets the search words (the list filters; same as typing). */
  setQuery(q: string): void;
  /** Moves the focus to the search field (or the list when there is none). */
  focus(): void;
  [member: string]: any;
}
/** A file drop zone. Events: pick {file}, refused {name, reason}, progress {loaded, total, percent}, done {status, body}, cancel. */
export declare class FileDrop extends InputBase {
  constructor(host: HTMLElement, options: FileDropOptions);
  /** Takes a file, as a drop does (a page that was handed one). */
  take(file: File): boolean;
  /** Takes many files, as a drop or a folder choice does (multiple: true): the accepted ones are kept, the others refused one by one. */
  takeMany(items: { file: File; path: string }[]): number;
  /** Sends the picked files one after another, each as the body of a POST to urlOf(item), the bar following the bytes of all of them. Resolves with each answer [{path, status, body}]; stops at the first failure. */
  sendMany(urlOf: ((a0: { file: File; path: string }) => string), headers?: Record<string, string>): Promise<{ path: string; status: number; body: any }[]>;
  /** Sends the file as the body of a POST, streamed by the browser, the bar following. */
  send(url: string, headers?: Record<string, string>): Promise<{ status: number; body: any }>;
  /** The file's line shown in place of the zone. */
  showing(name: string, text?: string): void;
  /** Moves the bar. */
  setProgress(loaded: number, total: number): void;
  /** Stops a send under way and shows the zone again. */
  cancel(): void;
  /** Back to the empty zone. */
  clear(): void;
  /** Turns the zone off or on. */
  setDisabled(on: boolean): void;
  /** Empties the host, stopping a send under way. */
  destroy(): void;
  [member: string]: any;
}
/** True when a name ends with one of the endings (any case; no endings: every name). */
export declare function acceptedName(name: string, accept?: string[]): boolean;
/** A switch. Events: change {value}. */
export declare class Switch extends InputBase {
  constructor(host: HTMLElement, options: SwitchOptions);
  /** The value: on or off. */
  getValue(): boolean;
  /** Turns it on or off, without an event. */
  setValue(v: boolean): void;
  /** Changes the words beside the track. */
  setLabel(text: string): void;
  /** Turns the switch off for use, or back on. */
  setDisabled(off: boolean): void;
  /** Moves the focus to the switch. */
  focus(): void;
  [member: string]: any;
}
/** A button. Events: click {event}, change {pressed} (a toggle flipped by a click). */
export declare class Button extends InputBase {
  constructor(host: HTMLElement, options: ButtonOptions);
  /** The words on the button. */
  setLabel(text: string): void;
  /** The pressed state of a toggle (false for a button that is not one). */
  getValue(): boolean;
  /** Sets the pressed state, without an event. */
  setValue(on: boolean): void;
  /** Sets the pressed state (aria-pressed), without an event. */
  setPressed(on: boolean): void;
  /** Sets the selected state of a tab (aria-selected), without an event. */
  setSelected(on: boolean): void;
  /** Turns the button off for use, or back on. */
  setDisabled(off: boolean): void;
  /** Moves the focus to the button. */
  focus(): void;
  /** Takes the component off its element: the listeners stay on a <button> it drew on, so the button is left as it is. */
  destroy(): void;
  [member: string]: any;
}
/** A labelled row of buttons. Events: change {value} (mode single). */
export declare class ButtonGroup extends InputBase {
  constructor(host: HTMLElement, options: ButtonGroupOptions);
  /** The pressed button's value (mode single). */
  getValue(): string | null;
  /** Presses the button of a value, without an event. */
  setValue(v: string): void;
  [member: string]: any;
}
/** Makes a button element in one call. */
export declare function button(doc: Document, options: ButtonOptions): HTMLButtonElement;
/** Every element of drishti-inputs and the class it draws. */
export declare const INPUT_ELEMENTS: any;
/** Adds a library's elements to INPUT_ELEMENTS (it does not define them on a page). */
export declare function registerInputElements(table: Record<string, ((...args: any[]) => any)>, flags?: { always?: string[]; native?: string[]; form?: string[] }): string[];
/** What a library's `install` does for its elements: defines them on the page's registry (nothing happens without a document). */
export declare function installInputElements(root: Window, names: string[]): void;
/** Defines the elements (once each) on a registry. */
export declare function defineInputElements(registry: CustomElementRegistry, win: Window): void;
/** A component's value as a surrounding form submits it, the one rule for every form-associated input that has no formValue of its own: nothing (null, empty text, an empty list, false) is not submitted; true is "on" (as a checkbox); a list is one entry per item under the name; a picked option ({value, label}) is its value; a range ({from, to}) is "from/to" (an ISO 8601 interval); anything else is its text. */
export declare function formEntry(v: any, name: string, FormDataCls: ((...args: any[]) => any) | null): (string | null | FormData);
/** Starts drishti-inputs-core in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements. */
export declare function install(root: Window): void;

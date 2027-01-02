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
/* drishti-kits 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** One custom element's contract as the kits read it (a row of the generated table). */
export interface KitElement {
  tag: string;
  name: string;
  library: string;
  attributes: string[];
  properties: string[];
  methods: string[];
  events: string[];
}
/** A binding of one element: set gives it the next values, release takes every listener off. */
export interface KitBinding {
  set: ((a0: Record<string, any>) => void);
  release: (() => void);
}
/** A mount function: draws a component into host with these props; answers the function that takes it down. */
export type KitMount = (host: Element, props: Record<string, any>) => (() => void);
/** The context the grid gives a column's cellRenderer. */
export interface KitCellContext {
  value: any;
  text: string;
  row: Record<string, any>;
  doc: Document;
  pinned?: any;
}
/** The context the grid gives a host editor (its editors option). */
export interface KitEditorContext {
  host: Element;
  value: any;
  row?: Record<string, any>;
  column: Record<string, any>;
  label: string;
  initial?: string;
  commit: (() => void);
  cancel: (() => void);
}
/** The context the grid gives a column's headerRenderer. */
export interface KitHeaderContext {
  column: Record<string, any>;
  label: string;
  sort: (string | null);
  doc: Document;
}
/** The menu's context: for the column menu {column, header}; for the cell menu {row, rowId, column, at}. */
export interface KitMenuContext {
  column: string;
  header?: string;
  row?: number;
  rowId?: any;
  at?: { x: number; y: number };
}
/** One item of the host's menu: the grid's own item shape. run is the action; disabled and visible are a value or a function of the menu's context (an item whose visible answers false is left out; one whose disabled answers true is drawn and cannot be chosen, why says why); an item with items opens a submenu; {sep: true} is a line. */
export interface KitMenuItem {
  label?: string;
  icon?: string;
  key?: string;
  run?: ((a0: KitMenuContext) => void);
  disabled?: (boolean | ((a0: KitMenuContext) => boolean));
  visible?: (boolean | ((a0: KitMenuContext) => boolean));
  why?: string;
  items?: KitMenuItem[];
  sep?: boolean;
}
/** The host's items of the two menus. */
export interface KitMenuItems {
  column?: KitMenuItem[];
  cell?: KitMenuItem[];
}
/** One row per custom element, by tag. */
export declare const KIT_ELEMENTS: KitElement[];
/** The names a kit never forwards to the element: the framework's own and the ones each kit passes to the markup itself. */
export declare const KIT_RESERVED: readonly string[];
/** Plain HTML attributes a kit passes to the element as they are, with primitive values only (data-* and aria-* too). */
export declare const KIT_PASSED: readonly string[];
/** The plain attributes a kit component gives the element it draws besides the element's own: style, and data-*, aria-* and the plain HTML attributes of KIT_PASSED with primitive values. The React and Svelte kits both draw them this way. */
export declare function passedAttributes(values: Record<string, any>): Record<string, any>;
/** The kit table's row of a tag, or null when Elements defines no such element. */
export declare function kitElement(tag: string): KitElement | null;
/** The camelCase form of a kebab name (as-of: asOf). */
export declare function camelName(name: string): string;
/** The kebab form of a camelCase name (cellClicked: cell-clicked). */
export declare function kebabName(name: string): string;
/** The handler name a kit gives a DOM event (drishti:cell-clicked: onCellClicked; elements-view:painted: onPainted). */
export declare function handlerName(event: string): string;
/** The DOM event a handler name stands for on an element: the element's own event of that handler name when it has one, else drishti:kebab-name (onCellClicked: drishti:cell-clicked). Null when the name is no handler name. */
export declare function handlerEvent(handler: string, spec?: KitElement | null): string | null;
/** Sorts a flat set of values for one element: listeners (by DOM event), properties and attributes (by attribute name). Reserved names and values that are none of the three are left out. */
export declare function sortValues(values: Record<string, any>, spec: KitElement | null): { on: Record<string, ((...args: any[]) => any)>; props: Record<string, any>; attrs: Record<string, any> };
/** The text an attribute value is written as: true as present (''), false, null and undefined as absent (null), anything else as its string. */
export declare function attributeText(value: any): string | null;
/** The attributes a kit writes into the markup when it draws the element (so a server-drawn page has them, and an attribute the element reads once is there when it joins the page): the element's attributes among the values, by attribute name, with their text. */
export declare function markupAttributes(values: Record<string, any>, spec: KitElement | null): Record<string, string>;
/** Binds one Elements custom element to a flat set of values, the way every kit does: onName functions (onCellClicked) listen to drishti:kebab-name (drishti:cell-clicked) and are called with (detail, event); properties are set only when they changed (by identity), after the element is defined, so a value given before the library loaded is not hidden from the element's own setter; attributes are written only when their text changed, and one the binding wrote is taken off again when its value goes away; className (space-separated) adds its classes and takes off only those it added before, so the classes an element gives itself stay. run wraps each handler call (Angular's NgZone.run). */
export declare function bindElement(el: Element, values?: Record<string, any>, opts?: { tag?: string; run?: ((...args: any[]) => any) }): KitBinding;
/** A Svelte action: a drishti-grid tag with use:elementAction={{ options, layout: 'terminal', onCellClicked }}. The values are those of bindElement. */
export declare function elementAction(node: Element, values?: Record<string, any>): { update: ((a0: Record<string, any>) => void); destroy: (() => void) };
/** The values a Svelte component binds, as a new plain object (so the action sees each change): its props as they are, with class as className (the binding adds and takes off its classes, so the classes an element gives itself stay). */
export declare function svelteValues(props: Record<string, any>): Record<string, any>;
/** The attributes a Svelte component writes on the tag it draws (in the server's markup too): the element's own attributes among the values, and style, data-*, aria-* and the plain HTML attributes (the same as the React kit's markup). */
export declare function svelteMarkup(tag: string, values: Record<string, any>): Record<string, any>;
/** A grid column's headerRenderer that draws a Svelte 5 component in the place of the heading's words, with props {label, column, sort}: { field: 'pnl', headerRenderer: svelteHeaderRenderer({ mount, unmount }, PnlHeader) }. The heading keeps its sort mark, menu button and resize edge. Menus: hostMenu(() => menu) of @drishti/elements/kits reads a $state object anew at each opening. */
export declare function svelteHeaderRenderer(svelte: { mount: ((...args: any[]) => any); unmount: ((...args: any[]) => any) }, Component: any): ((a0: KitHeaderContext) => Node);
/** How often (ms) the cells' and headings' components are looked at while any is up. */
export declare const CELL_SWEEP_MS: number;
/** A column's cellRenderer from a mount function: each call draws the component into a new span with props {value, text, row, pinned}; a span that has left the page has its component taken down. sweep() looks now (a test's or a host's call). */
export declare function componentCell(mount: KitMount): { render: ((a0: KitCellContext) => Node); sweep: (() => number); count: (() => number) };
/** A column's headerRenderer from a mount function: each call draws the component into a new span with props {label, column, sort}, in the place of the heading's words (the heading keeps its sort mark, menu button and resize edge); a span that has left the page has its component taken down. */
export declare function componentHeader(mount: KitMount): { render: ((a0: KitHeaderContext) => Node); sweep: (() => number); count: (() => number) };
/** A host editor of the grid (a factory for its editors option) from a mount function: the component is drawn into the editor's box with props {value, row, column, label, initial, commit, cancel, setValue}; setValue(v) gives the value getValue answers when the grid saves (commit saves and closes). destroy takes the component down. */
export declare function componentEditor(mount: KitMount): ((a0: KitEditorContext) => { getValue: (() => any); destroy: (() => void) });
/** The grid's menuItems option from the host's items, read again each time a menu opens: { columns, menuItems: hostMenu(() => state.items) }. */
export declare function hostMenu(source: (KitMenuItems | (() => KitMenuItems)), call?: ((a0: (() => any)) => any)): { column: KitMenuItem[]; cell: KitMenuItem[] };

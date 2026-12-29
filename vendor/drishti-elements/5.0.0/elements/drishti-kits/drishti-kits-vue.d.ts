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
/* drishti-kits 5.0.0, its part 'vue' (drishti_kits-vue.js): TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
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
/** The name a Vue component emits a DOM event under (drishti:cell-clicked: cell-clicked). */
export declare function vueEventName(event: string): string;
/** The Vue 3 component of one custom element. events: the DOM events to emit (default: the element's own, from the contract), each given as a DOM event name (drishti:cell-clicked) or a camelCase event name (cellClicked). The component exposes element(). */
export declare function vueComponent(Vue: { defineComponent: ((...args: any[]) => any); h: ((...args: any[]) => any); ref: ((...args: any[]) => any); onMounted: ((...args: any[]) => any); onBeforeUnmount: ((...args: any[]) => any); watch: ((...args: any[]) => any) }, tag: string, opts?: { events?: string[]; contractOf?: string }): Record<string, any>;
/** Every Elements custom element as a Vue 3 component, by its component name, and component(tag, opts) for another tag or another event list. Register them with app.component(name, kit[name]) or import them where used. */
export declare function vueKit(Vue: { defineComponent: ((...args: any[]) => any); h: ((...args: any[]) => any); ref: ((...args: any[]) => any); onMounted: ((...args: any[]) => any); onBeforeUnmount: ((...args: any[]) => any); watch: ((...args: any[]) => any) }): Record<string, Record<string, any>>;
/** A grid column's cellRenderer that draws a Vue component in each cell, with props {value, text, row, pinned}: { field: 'pnl', cellRenderer: vueCellRenderer(Vue, PnlCell, { app }) }. Keep the component small: it is drawn once per cell shown. */
export declare function vueCellRenderer(Vue: { h: ((...args: any[]) => any); render: ((...args: any[]) => any) }, Component: any, opts?: { app?: Record<string, any> }): ((a0: KitCellContext) => Node);
/** A grid host editor that draws a Vue component, with props {value, row, column, label, initial, commit, cancel, setValue}: the grid's option editors: { desk: vueCellEditor(Vue, DeskEditor) } and the column's editor: 'desk'. The component calls setValue as the value changes and commit() to save. */
export declare function vueCellEditor(Vue: { h: ((...args: any[]) => any); render: ((...args: any[]) => any) }, Component: any, opts?: { app?: Record<string, any> }): ((a0: KitEditorContext) => { getValue: (() => any); destroy: (() => void) });
/** A grid column's headerRenderer that draws a Vue component in the place of the heading's words, with props {label, column, sort}: { field: 'pnl', headerRenderer: vueHeaderRenderer(Vue, PnlHeader, { app }) }. The heading keeps its sort mark, menu button and resize edge. */
export declare function vueHeaderRenderer(Vue: { h: ((...args: any[]) => any); render: ((...args: any[]) => any) }, Component: any, opts?: { app?: Record<string, any> }): ((a0: KitHeaderContext) => Node);
/** The grid's menuItems option from a ref, a reactive object or a getter of the items, read again each time a menu opens: menuItems: vueHostMenu(Vue, () => ({ cell: [{ label: 'Open the trade', run: (ctx) => open(ctx.rowId), disabled: () => !canOpen.value }] })). */
export declare function vueHostMenu(Vue: { unref: ((...args: any[]) => any); toValue?: ((...args: any[]) => any) }, source: any): { column: KitMenuItem[]; cell: KitMenuItem[] };

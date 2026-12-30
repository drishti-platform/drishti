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
/* drishti-kits 5.0.0, its part 'react' (drishti_kits-react.js): TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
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
/** The props a React component gives the element it draws: the ref, the element's attributes among the props (true as present, false or null left out), style, and data-*, aria-* and the plain HTML attributes with primitive values (passedAttributes). className is not among them: the binding adds and takes off its classes, so React never overwrites the classes the element gives itself. */
export declare function reactMarkup(props: Record<string, any>, spec: KitElement | null, ref: Record<string, any>): Record<string, any>;
/** The React component of one custom element (its tag, or the tag a page registered it under with define({ tag })). Props: the element's attributes (camelCase or as written: asOf or as-of) and properties, onName handlers called with (detail, event), className, style, id, data-* and aria-*. The ref is the element (ref.current.grid, .chart ... once onReady fired). */
export declare function reactComponent(React: { createElement: ((...args: any[]) => any); forwardRef: ((...args: any[]) => any); useRef: ((...args: any[]) => any); useEffect: ((...args: any[]) => any); useImperativeHandle: ((...args: any[]) => any) }, tag: string, contractOf?: string): ((...args: any[]) => any);
/** Every Elements custom element as a React component, by its component name (DrishtiGrid, DrishtiChart, DrishtiSelect, ElementsView ...), and component(tag) for another tag. React is the application's own copy. */
export declare function reactKit(React: { createElement: ((...args: any[]) => any); forwardRef: ((...args: any[]) => any); useRef: ((...args: any[]) => any); useEffect: ((...args: any[]) => any); useImperativeHandle: ((...args: any[]) => any) }): Record<string, ((...args: any[]) => any)>;
/** A grid column's cellRenderer that draws a React component in each cell, with props {value, text, row, pinned}: { field: 'pnl', cellRenderer: reactCellRenderer(React, { createRoot }, PnlCell) }. Keep the component small: it is drawn once per cell shown. */
export declare function reactCellRenderer(React: { createElement: ((...args: any[]) => any) }, dom: { createRoot: ((...args: any[]) => any); flushSync?: ((...args: any[]) => any) }, Component: any): ((a0: KitCellContext) => Node);
/** A grid host editor that draws a React component, with props {value, row, column, label, initial, commit, cancel, setValue}: the grid's option editors: { desk: reactCellEditor(React, { createRoot, flushSync }, DeskEditor) } and the column's editor: 'desk'. The component calls setValue as the value changes and commit() to save; flushSync (of react-dom), when given, draws it before the grid gives it focus. */
export declare function reactCellEditor(React: { createElement: ((...args: any[]) => any) }, dom: { createRoot: ((...args: any[]) => any); flushSync?: ((...args: any[]) => any) }, Component: any): ((a0: KitEditorContext) => { getValue: (() => any); destroy: (() => void) });
/** A grid column's headerRenderer that draws a React component in the place of the heading's words, with props {label, column, sort}: { field: 'pnl', headerRenderer: reactHeaderRenderer(React, { createRoot }, PnlHeader) }. The heading keeps its sort mark, menu button and resize edge; a control of the component that should not sort the column stops its click (event.stopPropagation()). */
export declare function reactHeaderRenderer(React: { createElement: ((...args: any[]) => any) }, dom: { createRoot: ((...args: any[]) => any) }, Component: any): ((a0: KitHeaderContext) => Node);
/** A React hook: the grid's menuItems option from the component's items, read again each time a menu opens, so the newest state, props and callbacks are what the menus show and run; the answer stays the same object across renders. const menuItems = useHostMenu(React, { column: [{ label: 'Chart this column', icon: '📈', run: (ctx) => chart(ctx.column), visible: (ctx) => numeric(ctx.column) }] }). */
export declare function useHostMenu(React: { useRef: ((...args: any[]) => any) }, items: KitMenuItems): { column: KitMenuItem[]; cell: KitMenuItem[] };

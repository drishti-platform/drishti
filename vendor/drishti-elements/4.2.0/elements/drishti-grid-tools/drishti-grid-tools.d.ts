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
/* drishti-grid-tools 4.2.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** Puts the find bar on a grid. */
export declare function attachFind(v: Record<string, any>): { open: (() => void); close: (() => void); bar: Element };
/** Puts the batch bar on a grid (it shows only while there is something unsaved). */
export declare function attachBatch(v: Record<string, any>): { bar: Element; save: (() => Promise<any>); discard: (() => number); problems: (() => any[]) };
/** The words of a batch's state. */
export declare function batchWords(cells: number, rows: number): string;
/** Opens a column's set filter panel under an anchor. */
export declare function openSetFilter(v: Record<string, any>, col: Record<string, any>, anchor: Element): void;
/** What a set filter keeps, as the members' texts. */
export declare function keptBy(f: Record<string, any> | null, members: { text: string; value: any }[]): Set<string>;
/** The set filter for the members kept (null when all are kept). */
export declare function setFilterOf(kept: Set<string>, members: { text: string; value: any }[]): Record<string, any> | null;
/** Puts row spanning on a grid. */
export declare function attachSpans(view: Record<string, any>): { mark: (() => void) };
/** How many rows a column's cell takes at a row (1: its own). */
export declare function rowSpanOf(col: Record<string, any>, row: Record<string, any>, index: number): number;
/** Where the span that covers a row starts, and its length. */
export declare function spanCovering(spanAt: ((a0: number) => number), r: number, lo: number): { start: number; span: number };
/** Keeps the columns of grids in step. */
export declare function alignGrids(views: Record<string, any>[], o?: { scroll: (boolean | undefined); what: (string[] | undefined) }): { release: (() => void); views: Record<string, any>[] };
/** The DOM event of a grid event name (cellClicked: drishti:cell-clicked). */
export declare function eventName(name: string): string;
/** The grid event a React prop stands for (onCellClicked: cellClicked). */
export declare function propEvent(prop: string): string | null;
/** Binds <drishti-grid> to options, attributes and event handlers (the one place the three adapters share). */
export declare function bindGrid(el: HTMLElement, s?: { options: Record<string, any>; layout: string; density: string; on: Record<string, ((...args: any[]) => any)> }): { set: ((a0: Record<string, any>) => void); release: (() => void) };
/** The React component: reactGrid(React) gives a function component taking options, layout, density, className, style and onCellClicked, onSelectionChanged ... (every on + grid event name); a ref gives the <drishti-grid> element (its .grid once drishti:ready fired). */
export declare function reactGrid(React: { createElement: ((...args: any[]) => any); forwardRef: ((...args: any[]) => any); useRef: ((...args: any[]) => any); useEffect: ((...args: any[]) => any); useImperativeHandle: ((...args: any[]) => any) }): ((...args: any[]) => any);
/** The Vue 3 component: vueGrid(Vue) gives a component with props options, layout, density; it re-emits every grid event under its kebab name (@cell-clicked) with the event's detail. */
export declare function vueGrid(Vue: { defineComponent: ((...args: any[]) => any); h: ((...args: any[]) => any); ref: ((...args: any[]) => any); onMounted: ((...args: any[]) => any); onBeforeUnmount: ((...args: any[]) => any); watch: ((...args: any[]) => any) }, events: string[]): Record<string, any>;
/** The Angular binding: an Angular directive cannot be written without Angular's decorators, so this gives the function the application's own directive calls: angularGrid(elementRef.nativeElement, zoneRun) returns {set(state), release()}. In a standalone component: add CUSTOM_ELEMENTS_SCHEMA, put <drishti-grid #g></drishti-grid> in the template and call set in ngAfterViewInit and ngOnChanges; zoneRun wraps each handler (NgZone.run) when given. */
export declare function angularGrid(el: HTMLElement, zoneRun?: ((a0: ((...args: any[]) => any)) => any)): { set: ((a0: Record<string, any>) => void); release: (() => void) };
/** Opens the advanced filter dialog. */
export declare function openAdvancedFilter(v: Record<string, any>): HTMLDialogElement;

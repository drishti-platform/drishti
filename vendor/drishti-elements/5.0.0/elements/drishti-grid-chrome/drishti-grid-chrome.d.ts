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
/* drishti-grid-chrome 5.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The widths of columns that fill `available` px, each in proportion to its own width within its minWidth and maxWidth (a column that hits a limit gives its surplus or shortfall to the others). */
export declare function fitWidths(cols: ({ id: string; width: number; minWidth: number | null; maxWidth: number | null })[], available: number): Record<string, number>;
/** Sizes the shown columns to fill the grid's width (the columns that are not data, as the row numbers, keep theirs). */
export declare function sizeToFit(view: Record<string, any>): { count: number; width: number };
/** Puts the side panel on a grid. */
export declare function attachSidebar(view: Record<string, any>): { open: ((a0: string) => boolean); close: (() => void); toggle: ((a0: string) => void); isOpen: (() => string | null); el: Element | null; panes: string[] };
/** Puts the row drag on a grid. */
export declare function attachRowDrag(view: Record<string, any>): { move: ((a0: string[], a1: string, a2: string) => boolean); remove: ((a0: string[]) => number); group: string; accepts: (() => boolean) };
/** The order of the rows' ids after some of them move before or after another. */
export declare function planRowMove(order: string[], moving: string[], target: string, where: ('before' | 'after')): string[] | null;
/** Makes rows children of another (rows that name their parent): the moved rows get the target as their parent. A row never becomes a child of itself or of one of its own descendants. */
export declare function planReparent(rows: Record<string, any>[], getId: ((a0: Record<string, any>) => string), field: string, moving: string[], target: string | null): { ok: boolean; why: string | null; rows: Record<string, any>[] | null; changed: number };
/** The ids of every row below some rows in a tree of rows that name their parent. */
export declare function withDescendants(rows: Record<string, any>[], getId: ((a0: Record<string, any>) => string), parentOf: ((a0: Record<string, any>) => any), ids: string[]): Set<string>;
/** Where a pointer is on a row: the top quarter is before it, the bottom quarter after it, the middle is into it (a tree: a child; else the nearer half). */
export declare function dropWhere(y: number, height: number, tree: boolean): ('before' | 'after' | 'into');
/** Puts the status items, the host's menu items, the overlay, the tooltips and the notes on a grid. */
export declare function attachExtras(view: Record<string, any>): { setOverlay: ((a0: (string | null), a1: Record<string, any>) => void); setNote: ((a0: string, a1: string, a2: string | null) => void); getNotes: (() => Record<string, any>); panels: Element | null };
export declare function panelText(key: any, m: any): void;
/** The words of a column's tooltip for a cell, or null. */
export declare function tooltipFor(col: Record<string, any>, value: any, row: Record<string, any>): string | null;
/** The notes of a grid: a map of `rowId` to `{colId: text}`; empty text takes a note away. */
export declare function notesStore(start?: Record<string, Record<string, string>>): { get: ((a0: string, a1: string) => string | null); set: ((a0: string, a1: string, a2: string | null) => void); all: (() => Record<string, any>); load: ((a0: Record<string, any>) => void) };

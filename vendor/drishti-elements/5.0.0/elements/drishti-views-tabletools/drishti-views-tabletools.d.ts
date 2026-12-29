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
/* drishti-views-tabletools 5.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** Opens a column's menu on a table. */
export declare function headMenu(view: Record<string, any>, col: number, opener: HTMLElement): void;
/** Keeps the pinned columns in view: each one sticks at the left by the widths of those before it. */
export declare function freeze(view: Record<string, any>): void;
/** Draws a table with children as the tree grid or the org chart (loads drishti-tree and its sheets; answers at once, draws when they are there). */
export declare function treeTable(body: HTMLElement, panel: Record<string, any>, ctx: Record<string, any>): Promise<{ update: ((a0: Record<string, any>) => void); dispose: (() => void) }>;
/** A table's rows as drishti-tree's TableTree: each row after the row it is nested under, a subtotal row as the last child of its parent. */
export declare function readTree(panel: Record<string, any>, ctx: Record<string, any>): Record<string, any>;
/** A pivot panel drawn into the body: {update(panel), dispose()}. */
export declare const pivot: any;

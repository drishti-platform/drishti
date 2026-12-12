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
/* drishti-grid-fill 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The values that continue a line of cells. */
export declare function series(values: any[], count: number): { kind: ('number' | 'date' | 'copy'); values: any[] };
/** Fills a range further: its cells continue as a series (numbers by their step, dates by days) or repeat, over count more lines. */
export declare function fillRange(model: Record<string, any>, range: { r1: number; r2: number; c1: number; c2: number }, dir: ('down' | 'up' | 'left' | 'right'), count: number): Promise<{ transaction: Record<string, any> | null; filled: number; skipped: number; problems: any[] }>;
/** Ctrl+D and Ctrl+R: the first row (down) or column (right) of the range copied through the rest of it. */
export declare function fillCopy(model: Record<string, any>, range: { r1: number; r2: number; c1: number; c2: number }, dir: ('down' | 'right')): Promise<{ transaction: Record<string, any> | null; filled: number; skipped: number; problems: any[] }>;
/** Puts the fill handle on a grid. */
export declare function attach(view: Record<string, any>): { place: (() => void); handle: Element };
export declare function dragTarget(g: any, r: any, c: any): void;

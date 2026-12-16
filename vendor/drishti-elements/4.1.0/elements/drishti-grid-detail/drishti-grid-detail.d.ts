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
/* drishti-grid-detail 4.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The panel of an open row: the kept one, or a new one. */
export declare function detailPanel(body: Record<string, any>, r: number, x: Record<string, any>, dt: Record<string, any>): HTMLElement;
/** Takes a row's panel down (a nested grid is destroyed). */
export declare function dropDetail(body: Record<string, any>, r: number): void;
/** The extra height a row's panel needs now. */
export declare function detailHeight(dt: Record<string, any>, entry: Record<string, any> | null): number;

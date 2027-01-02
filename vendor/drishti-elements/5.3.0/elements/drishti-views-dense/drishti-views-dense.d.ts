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
/* drishti-views-dense 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The part's name. */
export declare const DENSE_PART: string;
/** Draws a table panel as tiles, a line or chips. */
export declare function present(body: HTMLElement, panel: Record<string, any>, ctx: Record<string, any>): { update: ((a0: Record<string, any>) => void); dispose: (() => void) };

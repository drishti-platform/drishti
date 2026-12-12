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
/* drishti-grid-groups 4.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The group rows above a row that it sits in, outermost first. */
export declare function stickyChain(model: { rowAt: ((a0: number) => Record<string, any> | null) }, first: number, limit?: number): number[];
/** The most rows looked back over for one chain: a grid scrolled far into one huge group shows the chain found so far (and none when none is found). */
export declare const LOOK_BACK: number;

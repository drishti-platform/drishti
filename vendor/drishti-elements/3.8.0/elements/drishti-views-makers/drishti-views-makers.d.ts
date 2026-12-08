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
/* drishti-views-makers 3.8.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The part's name. */
export declare const MAKERS_PART: string;
/** Every kind the part draws, with its library and its function. */
export declare const MAKERS: any;
/** Draws one panel of a dataset or flow kind: loads the kind's library and its sheets (the host's own libraries first), then its maker. */
export declare function make(kind: string, box: HTMLElement, panel: Record<string, any>, ds: Record<string, any>, ctx: Record<string, any>): Promise<Record<string, any>>;

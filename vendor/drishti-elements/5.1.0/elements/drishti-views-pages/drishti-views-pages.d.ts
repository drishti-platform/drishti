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
/* drishti-views-pages 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The part's name. */
export declare const PAGES_PART: string;
/** The kinds the part draws. */
export declare const PAGE_KINDS: any;
/** Draws one panel of a page kind into its body. */
export declare function paint(kind: string, body: HTMLElement, panel: Record<string, any>, ctx: Record<string, any>): { dispose: (() => void) };

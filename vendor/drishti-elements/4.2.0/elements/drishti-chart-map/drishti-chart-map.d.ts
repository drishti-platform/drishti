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
/* drishti-chart-map 4.2.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** Draws a map panel with a map helper; resolves with its clickable places and its note. */
export declare function drawMap(E: Record<string, any>, G: Record<string, any>, el: HTMLElement, d: Record<string, any>, t: Record<string, string>, onLink: ((a0: Record<string, any>) => void), chartsOut: Record<string, any>[], pick?: { ia: Record<string, any> | null; emit: ((a0: Record<string, any>) => void) } | null): Promise<{ places: { name: string; link: Record<string, any>; text: string }[]; note: string } | null>;

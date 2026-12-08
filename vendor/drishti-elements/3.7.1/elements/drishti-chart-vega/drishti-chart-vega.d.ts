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
/* drishti-chart-vega 3.7.1: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A colour as the tone people meant: red is bad, green good, orange or amber accent, grey muted, anything else link. */
export declare function colourTone(c: string): string;
/** A d3 number format as drishti-core's named format (or a format object): ",.0f" amount0, ",.2f" amount2, ".0%" pct0, ".2%" pct2, "~s" and ".2s" compact, "$,.0f" amount0; null when there is no near match. */
export declare function d3Format(f: string): any;
/** A Vega-Lite specification as a drishti-chart spec, with every part that did not translate. */
export declare function fromVegaLite(vl: Record<string, any>, o?: { rows: Record<string, any>[]; title: string }): { spec: Record<string, any> | null; unsupported: string[]; refused: string | null };
/** What to use instead of an unsupported Vega-Lite feature, from its path in the specification. */
export declare function vegaLiteAlternative(path: string): string;
/** The sentence a refused specification shows: each unsupported feature with what to use instead. */
export declare function vegaLiteRefusal(unsupported: string[]): string;
/** A Vega-Lite specification drawn in a host by drishti-chart, or refused there in words (each unsupported feature with what to use instead): never drawn wrong. The refusal is a status paragraph (class dc-refused, data-refused holding the unsupported paths). */
export declare function vegaLiteIn(host: HTMLElement, vl: Record<string, any>, o?: Record<string, any>): { chart: Record<string, any> | null; refused: string | null; unsupported: string[]; spec: Record<string, any> | null };

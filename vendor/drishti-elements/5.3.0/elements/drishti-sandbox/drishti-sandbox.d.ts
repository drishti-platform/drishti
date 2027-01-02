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
/* drishti-sandbox 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The host API of contract 1.0 (frozen). */
export declare const DrishtiSandbox: any;
/** The size of a message as the contract measures it (section 5, H rule 2), stopping as soon as it passes the limit. */
export declare function messageSize(v: any, limit: number): number;
/** Whether `v` is a value of the declared type (section 5: text, number, boolean, date, and for state list; null for an unset state). */
export declare function typed(kind: string, v: any, isState?: boolean): boolean;
/** A frame message checked against frameToHost (messages-1); null when it is outside the hop. */
export declare function checkFrameMessage(m: any): Record<string, any> | null;
/** The one node builder, page side. */
export declare const DrishtiNodes: any;
/** The host widening of the render vocabulary: what the painter's own chrome may use beyond it (trusted code only; the frame never widens). */
export declare const HOST: any;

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
/* drishti-grid-headings 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The plan of a move: the new order of every column, and the pin the column gets. */
export declare function planMove(cols: Record<string, any>[], id: string, target: { id: string; after: boolean } | null, zone: (string | null | undefined)): { ok: boolean; why: string | null; order: string[] | null; pin: (string | null | undefined); changed: boolean };
/** Does a plan: the pin, then the place, as the column model's own calls (each says it changed). */
export declare function applyPlan(columns: Record<string, any>, id: string, plan: { ok: boolean; order: string[]; pin: (string | null | undefined) }): void;
/** The heading a step along the shown columns leads to: the neighbour in the same pane (a step never crosses into another pane; pinning does that). */
export declare function stepTarget(shown: Record<string, any>[], id: string, dir: number): { id: string; after: boolean } | null;
/** Whether a heading may be picked up, and if not, why in words. */
export declare function canPick(col: Record<string, any>): { ok: boolean; why: string | null };
/** The sort badge's number for a column: its place in a sort of several columns (nothing for a sort of one). */
export declare function sortRank(sortModel: { colId: string; sort: string }[], id: string): number | null;
/** Puts the heading drag, the pin zones, the group well and the keys on a grid. */
export declare function attach(view: Record<string, any>): { well: Record<string, any> | null; move: ((a0: string, a1: number) => boolean); pin: ((a0: string, a1: string | null) => boolean) };
/** Whether a column may be dropped on the group well, and if not, why in words. */
export declare function canGroup(m: Record<string, any>, id: string): { ok: boolean; why: string | null };
export declare function groupsOf(m: any): void;
/** Marks the headings of the columns whose data-quality checks failed with a dot; its tooltip and accessible name are the server's words for the column (`columnWords[col]`), else "Checks failed on this column". A summary without columns takes the dots away. */
export declare function qualityDots(view: Record<string, any>, quality: { columns: string[]; columnWords: Record<string, string> } | null): Record<string, string>;

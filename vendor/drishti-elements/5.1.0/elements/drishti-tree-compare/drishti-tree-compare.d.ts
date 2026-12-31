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
/* drishti-tree-compare 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** One pair of the matching. */
export interface ComparePair {
  a: string | null;
  b: string | null;
  change?: string;
}
/** The options of the compare model. */
export interface CompareModelOptions {
  a: Record<string, any>[];
  b: Record<string, any>[];
  pairs?: ComparePair[];
  measures?: Record<string, any>[];
  now?: (() => number);
  tones?: Record<string, string>;
  changeTones?: Record<string, string>;
  tolerance?: number;
  changesOnly?: boolean;
}
/** The options of the run compare. */
export interface CompareOptions {
  a: Record<string, any>[];
  b: Record<string, any>[];
  pairs?: ComparePair[];
  labels?: { a: string; b: string };
  measures?: Record<string, any>[];
  density?: ('comfortable' | 'compact' | 'terminal');
  height?: number;
  now?: (() => number);
  tones?: Record<string, string>;
  changeTones?: Record<string, string>;
  tolerance?: number;
  changesOnly?: boolean;
  formatTime?: ((a0: number) => string);
  label?: string;
  chrome?: boolean;
}
/** The changes the compare knows. A host may use other words (they get the tone given in changeTones, else muted). */
export declare const CHANGES: readonly string[];
/** The default tone of each change (tone words of the spans: good, warn, bad, info, muted). */
export declare const CHANGE_TONES: any;
/** The word of each change (a change is never told by its tone alone). */
export declare const CHANGE_WORDS: any;
/** The mark of each change, drawn beside its word. */
export declare const CHANGE_MARKS: any;
/** The compare's state: aligned rows with their changes and deltas, the shared window, the filter, and the layout of a row. */
export declare class CompareModel {
  constructor(o: CompareModelOptions);
  /** Listens to every change (the filter, the window). */
  onChange(fn: ((a0: Record<string, any>) => void)): (() => void);
  /** One row by key, or null. */
  row(key: string): Record<string, any> | null;
  /** The rows shown: all, or only those that changed. */
  visible(): Record<string, any>[];
  /** The rows that changed. */
  changes(): Record<string, any>[];
  /** Counts of the rows by change word. */
  counts(): Record<string, number>;
  /** Turns the "changes only" filter on or off. */
  setChangesOnly(on?: boolean): boolean;
  /** The next row that changed after (dir 1) or before (dir -1) a row of the shown ones (none given: from the start or the end). No wrap: null at the end. */
  step(key: string | null, dir: number): Record<string, any> | null;
  /** The window shared by both runs, as offsets from each run's first start. */
  window(): [number, number];
  /** Zooms both runs about a time. */
  zoom(factor: number, about?: number): [number, number];
  /** Moves both runs by a time. */
  pan(dt: number): [number, number];
  /** Shows all of the time again (or a window). */
  setWindow(t0?: number, t1?: number): [number, number];
  /** The time under a pixel. */
  timeAt(x: number, width: number): number;
  /** The bars of a row on a side, as SpansModel lays them out (pixels, clipped to the shared window); null for a side the row does not have. */
  bar(row: Record<string, any>, side: ('a' | 'b'), width: number, y: number): Record<string, any> | null;
  /** Every pair as a table, the text alternative of the drawing: both labels, the change, start and duration in each run (offsets from its first start), the delta, both statuses and per figure A, B and the delta. Restricted values stay restricted (the caller writes them). */
  table(): { head: string[]; rows: any[][] };
  [member: string]: any;
}
/** The matching of two runs by span id: a span with the same id in both is a pair; the order is run A's trace order, a span only in B follows the span its parent is paired with. A span that is in both runs under another parent is still one pair (the model calls it moved). */
export declare function matchById(a: Record<string, any>[], b: Record<string, any>[]): ComparePair[];
/** Every event the compare emits (on compare.events, and as drishti:compare-<kebab-name> on its host). */
export declare const COMPARE_EVENTS: readonly string[];
/** Two runs compared: the aligned waterfalls, the changes, the deltas, with the plain JavaScript API every host uses (the web component wraps it). */
export declare class SpansCompare {
  constructor(host: HTMLElement, options: CompareOptions);
  /** The text of an offset on an axis. */
  timeText(t: number): string;
  /** Selects a pair (null: none) and says it. */
  select(key: string | null, o?: { silent: boolean }): void;
  /** Turns "changes only" on or off. */
  setChangesOnly(on?: boolean): boolean;
  /** Moves focus to the next (dir 1) or previous (dir -1) change from the row in focus; says so when there is none. */
  goChange(dir: number): Record<string, any> | null;
  /** Zooms both waterfalls about the middle or a time. */
  zoom(factor: number, about?: number): void;
  /** Moves both waterfalls by a fraction of the window (negative: earlier). */
  pan(fraction: number): void;
  /** Shows all of the time again. */
  reset(): void;
  /** Stops the watchers and empties the host. */
  destroy(): void;
  [member: string]: any;
}
/** The element's tag name. */
export declare const COMPARE_ELEMENT: string;
/** Defines <drishti-spans-compare> in a registry (once; the bundle does it when it loads in a page). */
export declare function defineCompareElement(registry?: CustomElementRegistry, win?: Window): boolean;
/** The part's name. */
export declare const COMPARE_PART: string;
/** Starts drishti-tree-compare in a page (the bundle calls it when it loads): defines <drishti-spans-compare>. */
export declare function install(root: Window): void;

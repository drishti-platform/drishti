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
/* drishti-tree-spans 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** One span. */
export interface Span {
  id: string;
  parent?: string | null;
  label: (string | import('../drishti-values/drishti-values').RestrictedValue);
  kind?: string;
  start: (number | string);
  end?: (number | string) | null;
  status?: string;
  after?: string[];
  markers?: ({ at: (number | string); label: string; tone: string })[];
  values?: Record<string, (string | number | boolean | null | import('../drishti-values/drishti-values').RestrictedValue)>;
}
/** A figure of a span. */
export interface SpanMeasure {
  field: string;
  label?: string;
  additive?: boolean;
  format?: ((a0: any) => string);
}
/** The options of the spans model. */
export interface SpansModelOptions {
  rows: Span[];
  mode?: ('tree' | 'gantt' | 'timeline');
  measures?: SpanMeasure[];
  now?: (() => number);
  tones?: Record<string, string>;
  openDepth?: number;
}
/** The options of the spans component. */
export interface SpansOptions {
  rows: Span[];
  mode?: ('tree' | 'gantt' | 'timeline');
  density?: ('comfortable' | 'compact' | 'terminal');
  label?: string;
  measures?: SpanMeasure[];
  height?: number;
  now?: (() => number);
  liveMs?: number;
  tones?: Record<string, string>;
  formatTime?: ((a0: number) => string);
  openDepth?: number;
  modes?: string[];
  chrome?: boolean;
}
/** The modes of one spans component. */
export declare const SPAN_MODES: readonly string[];
/** The tones a span's status may be drawn in (a status word maps to one through options.tones). */
export declare const SPAN_TONES: readonly string[];
/** The spans' state: rows, open state, window (zoom and pan), the cut line, and the layout of a window as pure data. */
export declare class SpansModel {
  constructor(o: SpansModelOptions);
  /** Every span, in start order (the longer first on a tie). */
  all(): Record<string, any>[];
  /** One span by id, or null. */
  span(id: string): Record<string, any> | null;
  /** The end of a span: its own, or now while it is open. */
  endOf(s: Record<string, any>): number;
  /** The span's duration in the host's unit. */
  duration(s: Record<string, any>): number;
  /** Whether any span is open (the view then asks again as time passes). */
  hasOpen(): boolean;
  /** Listens to every change (a transaction, open, window, cut, mode). */
  onChange(fn: ((a0: Record<string, any>) => void)): (() => void);
  /** Adds, updates and removes spans in one go (a live trace). An update merges the given fields; removing a span removes its children. */
  applyTransaction(t: { add: Span[]; update: Span[]; remove: string[] }): { added: number; updated: number; removed: number };
  /** Changes the mode: the same rows drawn another way. */
  setMode(mode: ('tree' | 'gantt' | 'timeline')): string;
  /** Whether a span is open to show its children. */
  isOpen(id: string): boolean;
  /** Opens or closes a span. */
  toggle(id: string, open?: boolean): boolean;
  /** Opens every span down to a depth. */
  expandTo(depth: number): void;
  /** Opens the ancestors of a span so it shows. */
  reveal(id: string): void;
  /** The rows shown, top to bottom: each with its depth and whether it has children and is open. */
  visible(): { span: Record<string, any>; depth: number; kids: number; open: boolean }[];
  /** The time all spans cover (open ones to now). */
  extent(): [number, number];
  /** The window shown: the one set by zoom and pan, else all of it. */
  window(): [number, number];
  /** Zooms the window about a time. */
  zoom(factor: number, about?: number): [number, number];
  /** Moves the window by a time (positive: later), kept within the spans' extent. */
  pan(dt: number): [number, number];
  /** Shows a given window (or all: no arguments). */
  setWindow(t0?: number, t1?: number): [number, number];
  /** Puts the cut line at a time (null: removes it). */
  setCut(t: number | null): number | null;
  /** The spans running at the cut line (start at or before it, end after it). */
  atCut(): Record<string, any>[];
  /** A figure of a span: its own, or (additive, none of its own) the sum of its children's; a non-additive one is never summed. A restricted value makes a sum restricted. */
  figure(id: string, field: string): { value: any; own: boolean; additive: boolean };
  /** The layout of the visible rows in a window, as pure data: a bar per row (x and width in pixels, clipped to the window), markers, and in mode gantt the links from the end of what a span waits for to its start. */
  layout(rows: { span: Record<string, any>; depth: number }[], width: number, first?: number): { t0: number; t1: number; bars: Record<string, any>[]; links: Record<string, any>[]; cutX: number | null };
  /** The time under a pixel of the axis. */
  timeAt(x: number, width: number): number;
  /** Every span as a table, the text alternative of the drawing: path, kind, start and end as offsets from the first start, duration, status, one column per figure. A restricted value stays restricted (the caller writes it). */
  table(): { head: string[]; rows: any[][] };
  [member: string]: any;
}
/** A time as a number: a number stays, a date text is read (milliseconds since the epoch), anything else is NaN. */
export declare function spanTime(v: any): number;
/** The steps of a shared axis: round ticks (1, 2 or 5 times a power of ten) inside a window. */
export declare function axisTicks(t0: number, t1: number, count?: number): number[];
/** Every event the spans component emits (on spans.events, and as drishti:spans-<kebab-name> on its host). */
export declare const SPANS_EVENTS: readonly string[];
/** The spans component: a trace, a Gantt chart or a timeline of rows on one shared time axis, with the plain JavaScript API every host uses (the web component wraps it). */
export declare class Spans {
  constructor(host: HTMLElement, options: SpansOptions);
  /** The text of a time on the axis: its offset from the first start. */
  timeText(t: number): string;
  /** Opens or closes a span. */
  toggle(id: string, open?: boolean): void;
  /** Selects a span (null: none) and says it. */
  select(id: string | null, o?: { silent: boolean }): void;
  /** Changes the mode. */
  setMode(mode: ('tree' | 'gantt' | 'timeline')): void;
  /** Zooms about the middle or a time. */
  zoom(factor: number, about?: number): void;
  /** Pans by a fraction of the window (negative: earlier). */
  pan(fraction: number): void;
  /** Shows all of the time again. */
  reset(): void;
  /** Puts the cut line at a time (null: removes it) and says what was running there. */
  setCut(t: number | null): void;
  /** Adds, updates and removes spans (a live trace). */
  applyTransaction(t: { add: any[]; update: any[]; remove: string[] }): Record<string, any>;
  /** Stops the clock and the watchers and empties the host. */
  destroy(): void;
  [member: string]: any;
}
/** Draws one bar of a layout (a rect, its clip marks and its markers, in a group) into an SVG: the one drawing of a span's bar, used by the spans component and by the run compare (drishti-tree-compare). */
export declare function drawSpanBar(d: Document, parent: Element, b: Record<string, any>, o: { rowH: number; id: string; title: string; timeText: ((a0: number) => string); selected?: boolean; onClick?: (() => void); tone?: string; cls?: string }): Element | null;
/** The height of a row in pixels, by density (the run compare draws the same rows). */
export declare const SPAN_ROW_HEIGHTS: any;
/** The element's tag name. */
export declare const SPANS_ELEMENT: string;
/** Defines <drishti-spans> in a registry (once; the bundle does it when it loads in a page). */
export declare function defineSpansElement(registry?: CustomElementRegistry, win?: Window): boolean;
/** Starts drishti-tree-spans in a page (the bundle calls it when it loads): defines <drishti-spans>. */
export declare function install(root: Window): void;

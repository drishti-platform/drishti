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
/* drishti-chart-panels 4.2.1: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface PanelChartsOptions {
  engine: (() => Promise<Record<string, any>>);
  gl?: (() => Promise<void>);
  geo?: (() => Promise<Record<string, any>>);
  graph?: (() => Promise<Record<string, any>>);
  report?: (() => Promise<Record<string, any>>);
  onLink?: ((a0: Record<string, any>, a1: HTMLElement) => void);
  onPoint?: ((a0: Record<string, any>, a1: HTMLElement) => void);
  interactOf?: ((a0: HTMLElement) => Record<string, any> | null);
  onPlaces?: ((a0: HTMLElement, a1: { name: string; link: Record<string, any>; text: string }[], a2: string) => void);
  selector?: string;
  specOf?: ((a0: HTMLElement) => { kind: string; data: Record<string, any> } | null);
  tokensFrom?: (() => Element);
  attr?: string;
  relayout?: boolean;
}
/** The panel kinds drawn with the engine. */
export declare const PANEL_KINDS: readonly string[];
/** Makes every tooltip of a chart option an element built with the DOM: the engine writes a markup string with style attributes, which a strict content security policy (no 'unsafe-inline' for styles) blocks. A formatter's markup string is parsed inertly with its style attributes dropped; with no formatter, a heading and one line per series with its swatch (set through the DOM's style object). */
export declare function elementTooltips(option: Record<string, any>): Record<string, any>;
/** Text made safe for a tooltip (the engine writes tooltips as markup). */
export declare function escapeTip(s: any): string;
/** An axis tick as the console's charts write it: 1.75m, 250k, −1.2bn (at most two decimals for bn, none past 100m, one for k, two below 10,000; never grouped, as the console never groups a tick; trailing zeros dropped). */
export declare function panelCompact(v: number): string;
/** The line and area charts' own ticks (the console's view.js): fixed decimals (2.0bn, 1.5m, 250k, 12.5k), a plain minus, and at most two decimals below 10,000. */
export declare function panelLineCompact(v: number): string;
/** The theme's colours as the console names them (--d-ink, --d-link, ...) and its mono font, read from an element of the view. */
export declare function panelTokens(el: Element): Record<string, string>;
/** A panel's chart option: the console's, from the panel's data and the theme's tokens (panelTokens). */
export declare function panelOption(kind: string, data: Record<string, any>, tokens: Record<string, string>, size?: { width: number; height: number }, view?: ('heatmap' | '3d')): Record<string, any>;
/** The panel charts of one rendered view (a shadow root or an element): draw, redraw after a theme change, dispose. */
export declare class PanelCharts {
  /** Whether a chart container is drawn, still animating, or not drawn yet (a page's settled signal asks; the engine is the page's). */
  static state(el: HTMLElement): ('drawn' | 'animating' | 'none');
  constructor(root: (ShadowRoot | Element), o: PanelChartsOptions);
  /** Draws every chart container in a scope (the whole view by default, or one panel a live frame replaced). */
  draw(scope?: (ShadowRoot | Element)): Promise<void>;
  /** Draws every chart again (a theme change: the colours are read anew). */
  redraw(): Promise<void>;
  /** Moves a drawn chart to its container's new data without drawing it anew (a live panel's next point): the option is merged. */
  update(el: HTMLElement): Promise<void>;
  /** The engine instances drawn now (tests read their options). */
  instances(): Record<string, any>[];
  /** Stops listening and disposes of every chart. */
  dispose(): void;
  [member: string]: any;
}
/** The mark a click on a panel chart chose, when it carries its row (contract 1.2 ev): a surface's cell (its ev), else the record the option item holds (a point, a step, a candle, an event). */
export declare function pointOf(kind: string, d: Record<string, any>, p: Record<string, any>): { ev: string; series: (string | undefined); set: (Record<string, any> | undefined) } | null;
/** The panel kinds drawn by the report part (the others are PanelCharts' own: candlestick, graph, surface). */
export declare const VIA_REPORT: any;
/** Where a waterfall's step labels go: flat above the bars, turned up, or none, from the step count and the chart's size. */
export declare function labelFit(steps: { text: string }[], size?: { width: number; height: number }): { mode: ('flat' | 'up' | 'none'); top: number };
/** The visual and the answer of a console panel kind, for the report part's reportOption. */
export declare function panelVisualOf(kind: string, data: Record<string, any>, env?: Record<string, any>): { spec: Record<string, any>; res: Record<string, any>; evs: Record<string, any>[] };
/** The report part's adapter for a console panel: the view's colour tokens, palette and number words (the panel's figures are the server's text or the compact tick). */
export declare function panelReportEnv(t: Record<string, string>, size?: { width: number; height: number }, kind?: string): Record<string, any>;

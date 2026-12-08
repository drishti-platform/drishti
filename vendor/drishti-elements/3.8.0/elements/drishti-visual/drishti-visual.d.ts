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
/* drishti-visual 3.8.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface BulletOptions {
  value: number;
  limit?: number;
  min?: number;
  max?: number;
  bands?: { to: number; tone: string }[];
  orientation?: ('horizontal' | 'vertical');
  label?: string;
  format?: ((a0: number) => string);
  prefix?: string;
}
export interface ExplainResult {
  title?: string;
  value?: string;
  scope?: string;
  steps?: { label: string; value: string }[];
  parts?: { label: string; value: number; text: string }[];
  partsTitle?: string;
  scenarios?: { label: string; value: string }[];
  trend?: number[];
  limit?: number;
  links?: { label: string; href: string }[];
  note?: string;
}
export interface ExplainState {
  row: number;
  col: number;
  loading: boolean;
  result: (ExplainResult | string | Node) | null;
  error: Error | null;
}
export interface FigureDelta {
  value: (number | string);
  text?: string;
  label?: string;
  tone?: ('good' | 'bad' | 'neutral');
  direction?: ('up' | 'down' | 'flat');
  goodWhen?: ('up' | 'down');
}
export interface FigureOptions {
  label: string;
  value: any;
  unit?: string;
  delta?: FigureDelta;
  spark?: number[];
  meter?: { value: number; limit: number; label: string };
  visual?: (Node | ((a0: Document) => Node));
  notices?: { id: string; text: string; tone: string }[];
  href?: string;
  onClick?: ((a0: Event) => void);
  id?: string;
}
export interface VisualTheme {
  dark: boolean;
  tokens: Record<string, string>;
  palette: string[];
  density: string;
  tones: Record<string, string>;
  sequential: string[];
  diverging: string[];
  nodata: string;
}
/** A small line of figures over time, as SVG (the colours are the style sheet's: .<prefix>-spark). */
export declare function sparkline(doc: Document, values: number[], limit?: number, prefix?: string): SVGElement;
/** Draws an Explain state into its place: 'drawer' and 'card' one column, 'split' three panes (the explanation, the worst scenarios, the trend). */
export declare function renderExplain(el: HTMLElement, st: ExplainState | null, mode: ('drawer' | 'card' | 'split'), o?: { onClose: (() => void); explainable: boolean; prefix: string; hint: string }): void;
/** The tone and direction a delta has, from its own fields or its number's sign. */
export declare function deltaTone(d: FigureDelta): { tone: string; direction: string };
/** Draws a figure tile. */
export declare function figure(doc: Document, o: FigureOptions): HTMLElement;
/** A bullet bar as SVG. */
export declare function bullet(doc: Document, o: BulletOptions): SVGElement;
/** The scale a bullet is drawn on: its start, its end, and a function from a figure to a place 0..100 along the bar. */
export declare function bulletScale(o: BulletOptions): { min: number; max: number; at: ((a0: number) => number) };
/** The words of a bullet for a screen reader and the title ("VaR 99% 1d: 82 of a limit of 100, 82% used"). */
export declare function bulletSummary(o: BulletOptions): string;
/** The densities every component shares (the grid's three), in the order a picker lists them. */
export declare const DENSITIES: readonly string[];
/** A colour between two (each a hex or rgb() colour), as rgb(). */
export declare function blend(a: string, b: string, f: number): string;
/** A colour with an alpha, as rgba(). */
export declare function alpha(c: string, a: number): string;
/** The look every drawing component shares (the chart, the graph, the tree): the tokens it draws with, the categorical palette, the tones a spec names, the ramps of scales and the density. */
export declare function visualTheme(o?: { element: Element; theme: string; density: string; tokens: Record<string, string> }): VisualTheme;
/** A tone a spec names (good, bad, warn, accent, muted ...) as its colour, or the colour itself, or the palette's nth. */
export declare function toneColour(th: VisualTheme, tone: any, i?: number): string;
/** The colour of a value on a ramp (five colours) between lo and hi. */
export declare function rampColour(ramp: string[], v: number, lo: number, hi: number): string;
/** A formatter for a spec's format: a drishti-core named format (amount0, pct2, compact ...), money (compact, two decimals), number, integer, percent, bp, date, {currency: 'USD'}, or a function. Nothing given: a compact figure for large values, else up to two decimals. */
export declare function formatterFor(f: any): ((a0: any) => string);

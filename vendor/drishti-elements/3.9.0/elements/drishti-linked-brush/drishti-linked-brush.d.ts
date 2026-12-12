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
/* drishti-linked-brush 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** What a panel can pick, from its ViewModel data as given. */
export declare function specOf(panel: Record<string, any>, im: { brush: string | null; by: string[] }): { shape: string; canvas: boolean; kind: string; fields: string[]; items: ({ label: string; value: any; x: number | null; y: number | null })[]; order: number[] } | null;
/** The brush of one panel: the cursor, the selection, the keys. */
export declare class BrushModel {
  constructor(spec: Record<string, any>);
  /** Replaces the data (the panel was drawn again): the selection follows its values. */
  rebind(spec: Record<string, any>): void;
  /** The values of what is picked, in reading order (a range names a scatter by x). */
  selectedValues(): any[];
  /** The labels of what is picked, in reading order. */
  selectedLabels(): string[];
  /** The words of the selection, for the live status ("W10 to W17", "Data, Design"). */
  words(): string;
  /** Clears the selection. */
  clear(): boolean;
  /** Moves the cursor to a reading position (clamped). */
  move(p: number): number;
  /** A click or tap on a mark by item index. */
  pick(item: number, o?: { add: boolean }): void;
  /** A drag: an interval of reading positions. */
  setRange(a: number, b: number): void;
  /** A drag of a rectangle (a scatter, `brush: xy`), in data coordinates. */
  setBox(x0: number, x1: number, y0: number, y1: number): void;
  /** A key on the panel. Arrows move the cursor, Home and End go to the ends, Space and Enter pick, Shift+arrows extend from the anchor, Ctrl+Space adds, Esc clears this panel. */
  key(e: { key: string; shiftKey: boolean | null; ctrlKey: boolean | null; metaKey: boolean | null }): { moved: boolean; changed: boolean; cleared: boolean } | null;
  /** The context the selection stands for (null when nothing is picked): a range of one field, a box over two, or a pick of values. */
  context(): Record<string, any> | null;
  /** Takes a context back as the selection (undo, a chip removed elsewhere, a page restored). */
  adopt(ctx: Record<string, any> | null): void;
  [member: string]: any;
}
/** The kinds drawn on a canvas by the chart engine (the brush sits over them); every other kind has marks that are elements. */
export declare const CANVAS_KINDS: readonly string[];
/** The brush of one panel. */
export declare class PanelBrush {
  constructor(frame: Record<string, any>, panel: Record<string, any>, im: Record<string, any>, o: { coordinator: Record<string, any>; announce: ((a0: string) => void) | null; labels: ((a0: string) => string) | null });
  /** The panel was drawn again: the model follows the data. */
  update(panel: Record<string, any>, im: Record<string, any>): boolean;
  /** Finds the panel's marks in the body and wires them (idempotent). */
  sync(): void;
  /** The marks the server's answer highlights (their labels), or null for none. */
  setHighlighted(labels: string[] | null): void;
  /** Draws the band, the cursor, the picked marks and the dim. */
  paint(): void;
  /** Removes what the brush added to the panel. */
  detach(): void;
  /** Stops listening and takes what the brush added out of the panel. */
  dispose(): void;
  [member: string]: any;
}

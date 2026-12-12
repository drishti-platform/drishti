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
/* drishti-linked-chips 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The chip strip of a page. */
export declare class ChipStrip {
  constructor(doc: Document, co: Record<string, any>, o?: { host: Element | null; group: string | null; labels: ((a0: string) => string) | null; announce: ((a0: string) => void) | null });
  /** The chips, in the order the brushes were made. */
  rows(): ({ id: string; ctx: Record<string, any>; info: Record<string, any> | null; mode: string; text: string; badge: string; from: string })[];
  /** Draws the chips again. */
  render(): void;
  /** Moves focus to the chip of a panel's brush (the badge of a panel does this). */
  focusChip(id: string): boolean;
  /** Closes the menu. */
  closeMenu(restore?: boolean): void;
  /** Stops listening and takes the strip out of the page. */
  dispose(): void;
  [member: string]: any;
}
/** A context in words, for a chip and a badge. */
export declare function describeContext(ctx: Record<string, any>, o?: { labels: ((a0: string) => string) | null; key: string[] | null }): { chip: string; badge: string; fields: string[] };
/** The state words of one panel. */
export declare class PanelState {
  constructor(frame: Record<string, any>, co: Record<string, any>, o?: { group: string | null; labels: ((a0: string) => string) | null; strip: (() => Record<string, any> | null) | null });
  /** Draws the badge from the coordinator's state. */
  refresh(): void;
  /** The server's figures are being asked again ("re-asking..."): the old figure stays, dimmed, and the panel keeps its height. */
  asking(on: boolean): void;
  /** Lets the panel's height go (every figure of a change has come back). */
  release(): void;
  /** The server answered: zero rows says "No rows match". */
  answered(a: Record<string, any>): void;
  /** Takes the badge, the tag and the zero-rows note out of the panel. */
  dispose(): void;
  [member: string]: any;
}

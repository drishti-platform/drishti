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
/* drishti-events-inspector 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The inspector's tabs. */
export declare const INSPECTOR_TABS: readonly string[];
/** What became of a recorded message, in words. */
export declare function outcomeOf(e: Record<string, any>): string;
/** The Messages tab's rows: the recorder's entries, newest first, filtered by a topic pattern ('prices.>') or words in the topic, kind or outcome; and by direction and outcome. */
export declare function messageRows(events: Record<string, any>, f?: { text: string; dir: string; outcome: string; max: number }): Record<string, any>[];
/** The Subscriptions tab's rows. */
export declare function subscriptionRows(events: Record<string, any>): Record<string, any>[];
/** The Queue tab's rows: what waits for a server, oldest first. */
export declare function queueRows(events: Record<string, any>): Record<string, any>[];
/** The Connection tab: the states, newest last, and the figures in words. */
export declare function connectionView(events: Record<string, any>): { states: { time: string; state: string; reason: string }[]; figures: { label: string; value: string }[] };
/** The inspector drawn into an element. */
export declare class Inspector {
  constructor(el: HTMLElement, events: Record<string, any>, o?: { refreshMs: number; onClose: (() => void); gridLib: Record<string, any> });
  /** Shows a tab. */
  show(t: string): void;
  /** Draws the shown tab from the events' state now. */
  refresh(): void;
  /** Opens one message: its header and, when the recorder keeps payloads, its data (as text). */
  open(row: (Record<string, any> | number)): void;
  /** Closes the inspector (its element is emptied). */
  close(): void;
  [member: string]: any;
}
/** Opens the inspector: into an element (a dock's panel, a page's own place), or else a drawer at the page's side. drishti-grid is loaded first. */
export declare function openInspector(events: Record<string, any>, el?: HTMLElement, o?: { refreshMs: number }): Promise<Inspector>;
/** A command for drishti-core's command palette: "Open the events inspector". */
export declare function inspectorCommand(events: Record<string, any>): { id: string; title: string; run: (() => Promise<Inspector>) };

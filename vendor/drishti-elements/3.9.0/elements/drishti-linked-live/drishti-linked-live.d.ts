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
/* drishti-linked-live 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The live-delta adapter of one entry. */
export declare class LiveDeltaAdapter {
  constructor(o: { frame: Record<string, any>; coordinator: Record<string, any>; clock: Record<string, any> | null; entry: string; channel: { subscribe: ((a0: Record<string, any>) => (() => void)) }; key: string | null; names: string[] | null; resnap: (() => Promise<Record<string, any>>) | null; askEvery: number | null; maxQueue: number | null; schedule: ((a0: (() => void), a1: number) => any) | null; cancel: ((a0: any) => void) | null; paint: ((a0: (() => void)) => any) | null; now: (() => number) | null });
  /** Holds exactly these rows (the snapshot, or the snapshot again after a resync) and shows them. */
  load(m: { rows: Record<string, any>[]; names: string[] | null; seq: number | null; epoch: number | null; version: Record<string, any> | null }): void;
  /** One rows event from the stream. */
  onRows(ev: { upserts: Record<string, any>[]; removes: string[]; seq: number | null; epoch: number | null; staleSince: number | null }): void;
  /** Listens to the changes of the held rows, once per paint: {add, update, remove} (rows as the server's documents, removes as ids). A live chart takes it. */
  onDelta(fn: ((a0: { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }) => void)): (() => void);
  /** Re-reads the snapshot (a gap, a new epoch, the server's resync, an overflowed pause) and asks every figure again. */
  resync(why?: string): Promise<void>;
  /** The server's staleSince (epoch ms) marks the entry stale; null clears it. */
  onStale(m: { staleSince: number | null; marks: Record<string, any> | null; why: string | null }): void;
  /** Pauses (nothing applied, nothing asked, the changes counted) or resumes (what waited is applied as one batch and every figure asked once). */
  pause(on: boolean): void;
  /** The waiting count in words. */
  waitingText(): string;
  /** Listens to the waiting count. */
  onWaiting(fn: ((a0: number, a1: string) => void)): (() => void);
  /** The "N updates waiting" status element (hidden at zero). */
  mount(host: Element): Element;
  /** Stops: the stream, the clock listeners, the timers. */
  dispose(): void;
  [member: string]: any;
}
/** The incremental drawing of one Chart. */
export declare class LiveChart {
  constructor(chart: Record<string, any>, o?: { paint: ((a0: (() => void)) => any) | null });
  /** Rows to add; they are drawn at the next paint with every other row pushed before it. */
  push(rows: Record<string, any>[]): void;
  /** A live delta {add, update, remove} (what LiveDeltaAdapter.onDelta gives): adds are incremental, a change to a held row is the chart's own path. */
  delta(d: { add: Record<string, any>[] | null; update: Record<string, any>[] | null; remove: any[] | null }): void;
  /** Draws what waits now (one apply). */
  flush(): void;
  /** Stops (what waits is dropped). */
  dispose(): void;
  [member: string]: any;
}
/** A Chart (or a map) shows a view's rows. The first draw is now; each later change of the view draws once per paint. */
export declare function bindChart(chart: Record<string, any>, view: Record<string, any>, o?: { paint: ((a0: (() => void)) => any) | null }): (() => void);
/** A Tree shows a view's rows as its hierarchy. */
export declare function bindTree(tree: Record<string, any>, view: Record<string, any>, o?: { source: Record<string, any> | null; paint: (...args: any[]) => any | null }): (() => void);
/** A Graph shows the rows of a nodes view and an edges view (an edge row names source and target, or from and to). */
export declare function bindGraph(graph: Record<string, any>, nodes: Record<string, any>, edges: Record<string, any>, o?: { directed: boolean | null; paint: (...args: any[]) => any | null }): (() => void);
/** The state of a page's links as an object. */
export declare function captureLinkState(co: Record<string, any>, clock: Record<string, any> | null): { v: number; brushes: any[]; asOf: any; paused: boolean };
/** The state as text (stable: the same state is the same text). */
export declare function linkStateText(co: Record<string, any>, clock: Record<string, any> | null): string;
/** Reads state back: brushes of panels the page holds and of a well formed context are applied, the clock is moved, the page is paused again. */
export declare function restoreLinkState(co: Record<string, any>, clock: Record<string, any> | null, text: string | Record<string, any>): { ok: boolean; brushes: number; dropped: number; reason: string | null };
/** Keeps a page's link state in a place the host owns (a route parameter, a view-state value): written when the brushes or the as-of change, read once now. */
export declare function syncLinkState(co: Record<string, any>, clock: Record<string, any> | null, store: { read: (() => string | null); write: ((a0: string) => void) }): (() => void);

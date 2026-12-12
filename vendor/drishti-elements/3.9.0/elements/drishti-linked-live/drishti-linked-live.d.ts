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

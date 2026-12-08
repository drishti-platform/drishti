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
/* drishti-events-mock 3.7.1: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The options of a MockServer. */
export interface MockServerOptions {
  clock?: Record<string, any>;
  address?: string;
  heartbeatMs?: number;
  logSize?: number;
  dedupeMs?: number;
  auth?: ((a0: string | null) => (boolean | string));
  can?: string[];
  name?: string;
}
/** Tabs in one page. */
export declare class MockTabs {
  constructor(o?: { clock: Record<string, any>; worker: boolean });
  /** The environment of one more tab: give it to createEvents or connect as env. */
  tab(extra?: Record<string, any>): Record<string, any>;
  /** The hub a mock SharedWorker holds (tests look inside), or null. */
  workerHost(name?: string): Record<string, any> | null;
  /** Closes a tab: its channels and ports close, its locks are released (the next tab waiting takes them). */
  close(env: Record<string, any>): void;
  [member: string]: any;
}
/** What a MockServer offers in its welcome. */
export declare const MOCK_CAN: readonly string[];
/** An in-page server that speaks the events protocol, version 1, for tests and demos. */
export declare class MockServer {
  constructor(o?: MockServerOptions);
  /** The transport the client's connection uses (connect(server) calls it for every attempt). */
  transport(ctx: Record<string, any>): { kind: string; send: ((a0: Record<string, any>[]) => Promise<void>); close: ((a0: number) => void); bufferedAmount: (() => number) };
  /** Publishes a message to every connection subscribed to a matching pattern (numbered in its stream, retained, logged). */
  publish(topic: string, data: any, o?: { key: string; kind: string; stream: string; meta: Record<string, any>; id: string; source: string; retain: boolean }): Record<string, any>;
  /** Answers requests on a topic or pattern. */
  reply(pattern: string, fn: ((a0: { topic: string; data: any; id: string; signal: AbortSignal }) => any)): (() => void);
  /** Runs fn every ms on the server's clock (a ticker). */
  every(ms: number, fn: (() => void)): (() => void);
  /** Drops every connection (as a network would: close 1006). */
  drop(): void;
  /** Drops every connection and refuses new ones for ms. */
  partition(ms: number): void;
  /** The next n messages published are not sent (their numbers are used: the clients see a gap). */
  lose(n: number): void;
  /** The next n messages are sent twice. */
  duplicate(n: number): void;
  /** Every frame, both ways, takes ms (0 to stop). */
  delay(ms: number): void;
  /** The next n messages are held and sent in reverse order. */
  reorder(n: number): void;
  /** Refuses connections: 'auth' (close 4401: the client asks auth once more), 'forbidden' (4403: it stops), or null to accept again; a pattern for 'subscribe' refuses subscriptions it covers; 'publish' makes the server read only. */
  refuse(what: (string | null), pattern?: string): void;
  /** Restarts: a new epoch (the numbering starts again), the log, the retained values and the sessions forgotten, every connection dropped. */
  restart(): void;
  /** The next n messages are dropped for every client as a slow client's would be; then a gap frame says so. */
  slow(n?: number): void;
  /** Says every subscription that hears `pattern` (default: all) how much detail it now gets: 'full', or 'coalesced' (what a slow client gets). The frame is the protocol's `fidelity`; the mock does not itself reduce what it sends. */
  fidelity(mode: string, pattern?: string): void;
  /** Stops every timer and connection; the address is free again. */
  close(): void;
  [member: string]: any;
}

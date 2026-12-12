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
/* drishti-events-link 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The options of connect (with those of an Events: routes, clock, limits, signal, ...). */
export interface ConnectOptions {
  transport?: ('websocket' | 'sse' | 'fetch' | ((a0: Record<string, any>) => Record<string, any>));
  protocol?: (1 | 'raw');
  auth?: ((a0: { reason: string; status: number }) => Promise<{ token: string; expiresAt: number }>);
  wsAuth?: ('hello' | 'subprotocol' | 'cookie');
  headers?: (Record<string, string> | (() => Record<string, string>));
  credentials?: string;
  heartbeatMs?: number;
  backoff?: { baseMs: number; maxMs: number; factor: number; jitter: boolean };
  subprotocol?: string;
  outbox?: OutboxOptions;
  namespace?: string;
  share?: boolean;
  worker?: (string | boolean);
  idleCloseMs?: number;
  events?: string[];
  topicOf?: ((a0: any, a1: Record<string, any>) => string);
  seqOf?: ((a0: any, a1: Record<string, any>) => number);
  idOf?: ((a0: any, a1: Record<string, any>) => string);
  keyOf?: ((a0: any, a1: Record<string, any>) => string);
  kindOf?: ((a0: any, a1: Record<string, any>) => string);
  env?: { WebSocket: ((...args: any[]) => any); EventSource: ((...args: any[]) => any); fetch: ((...args: any[]) => any); window: Record<string, any> };
}
/** Where persisted publishes rest: IndexedDB, or a stand-in with the same calls. */
export interface OutboxStore {
  kind: string;
  put: ((a0: Record<string, any>) => Promise<void>);
  delete: ((a0: string) => Promise<void>);
  all: (() => Promise<Record<string, any>[]>);
  clear: (() => Promise<void>);
}
/** The options of the queue (connect's outbox option). */
export interface OutboxOptions {
  persist?: boolean;
  max?: number;
  maxBytes?: number;
  maxAgeMs?: number;
  overflow?: ('reject' | 'drop-oldest');
  store?: OutboxStore;
  restore?: boolean;
}
export interface SequencerOptions {
  clock: import('../drishti-events-core/drishti-events-core').Clock;
  gapWaitMs?: number;
  maxHeld?: number;
  maxStreams?: number;
  idWindow?: number;
  canReplay?: boolean;
  onReplay?: ((a0: { stream: string; epoch: string | null; from: number; to: number }) => void);
  onGap?: ((a0: { stream: string; from: number; to: number; recoverable: boolean }) => void);
  onResync?: ((a0: { stream: string; reason: string; at: (string | number | undefined) }) => void);
  onHealed?: ((a0: { stream: string; from: number; to: number; at: (string | number | undefined) }) => void);
  onRelease?: ((a0: Record<string, any>[]) => void);
  onStale?: ((a0: { stream: string; quietMs: number }) => void);
  onFresh?: (() => void);
}
/** An SSE event. */
export interface SseEvent {
  event: string;
  data: string;
  id: string | null;
  comment: boolean;
  retry: (number | undefined);
}
/** What a transport is given (the connection makes it for each attempt). */
export interface TransportContext {
  url: string;
  protocol: (1 | 'raw');
  env: { WebSocket: ((...args: any[]) => any); EventSource: ((...args: any[]) => any); fetch: ((...args: any[]) => any) };
  headers: Record<string, string>;
  credentials: string;
  protocols: string[];
  lastEventId: string | null;
  hello: Record<string, any>;
  subs: Record<string, any>[];
  events: string[];
  session: (() => string | null);
  onOpen: (() => void);
  onText: ((a0: string, a1: { event: string; id: string | null }) => void);
  onComment: (() => void);
  onRetry: ((a0: number) => void);
  onBinary: (() => void);
  onClose: ((a0: { code: number; status: number; reason: string }) => void);
}
/** A transport: sends frames, closes. */
export interface Transport {
  kind: string;
  send: ((a0: Record<string, any>[]) => Promise<void>);
  close: ((a0: number) => void);
  bufferedAmount: (() => number);
}
/** The connection's states. */
export declare const CONNECTION_STATES: readonly string[];
/** Query parameters an address may not carry: a secret travels in auth or headers, never in an address. */
export declare const SECRET_PARAMS: readonly string[];
/** The connection to a server: the 'server' scope of an Events. */
export declare class Connection {
  constructor(events: Record<string, any>, address: (string | (() => string | Record<string, any>)), o?: ConnectOptions);
  /** Holds a subscription at the server ('sub' now when open, and after every reconnect). */
  subscribe(sub: Record<string, any>): boolean;
  /** Gives a subscription back. */
  unsubscribe(sub: Record<string, any>): void;
  /** Whether a subscription still waits for the server. */
  pending(sub: Record<string, any>): boolean;
  /** Publishes a message to the server: sent now, or held (in order) until the connection opens; resolves when acknowledged. */
  publish(m: Record<string, any>, o: Record<string, any>): Promise<{ acked: boolean }>;
  /** Sends a request and waits for its answer (res); the Events times it out. Aborting tells the server (cancel). */
  request(m: Record<string, any>, o: { timeoutMs: number; signal: AbortSignal }): Promise<Record<string, any>>;
  /** Sends what waits now (it is sent on its own when the connection opens). */
  flush(): Promise<number>;
  /** Empties the queue: what waits is not sent (each publish rejects). */
  clearOutbox(): Promise<number>;
  /** The person signs out: the queue emptied, the stream positions forgotten. */
  signOut(): Promise<void>;
  /** Opens again now (a person pressed Reconnect; also after close or refused). */
  reconnect(): void;
  /** Closes and stops trying (a WebSocket says bye first). */
  close(): void;
  /** Closes, rejects what waits and forgets the page's listeners. */
  destroy(): void;
  /** The connection's figures. */
  metrics(): Record<string, any>;
  [member: string]: any;
}
/** Throws when an address names a secret in its query (a token, a key, a password...), and says how to send it instead. */
export declare function checkAddress(url: string): string;
/** A token as base64url (a WebSocket sub-protocol's characters). */
export declare function base64url(text: string): string;
/** The bounds of section 3.8. */
export declare const SEQUENCE_LIMITS: any;
/** Orders, deduplicates and repairs the messages of numbered streams. */
export declare class Sequencer {
  constructor(o: SequencerOptions);
  /** Takes one message from the server and says what may be delivered now, in order. A message held for a gap is delivered later through onRelease. A message with no seq is delivered unless its id was seen lately. */
  accept(m: Record<string, any>): Record<string, any>[];
  /** A `gap` frame of the server: it did not send this range (a slow client, a trimmed log). A recoverable one is asked for again; one that is not is declared lost, and what follows is delivered. */
  serverGap(g: { stream: string; from: number; to: number; recoverable: boolean }): Record<string, any>[];
  /** Where each stream was: the `after` of a `sub` after a reconnect. */
  positions(): Record<string, { epoch: string | null; seq: number; token: (string | undefined) }>;
  /** The server's answer to a `sub` (`subd`): the streams as they stand now, and whether everything after `after` will follow. A new epoch, or recovered false, starts the stream again from the server's position and asks for a resync. */
  resumed(streams: Record<string, { epoch: string; seq: number }>, recovered: boolean): string[];
  /** Takes positions heard elsewhere (the tabs of a shared hub that took over): a stream not yet known here resumes after them. */
  seed(positions: Record<string, { epoch: string | null; seq: number }>): number;
  /** Forgets one stream (the server no longer knows it: a restart that lost the log); its next message starts it again. */
  forgetStream(name: string): void;
  /** Forgets the numbering (a new session with no resume): positions are empty, held messages are dropped. */
  reset(): void;
  /** Says (onStale, once) when a stream is quiet for longer than it should be, and (onFresh) when it speaks again. */
  watch(stream: string, staleMs: number): (() => void);
  /** Whether a watched stream is stale now. */
  isStale(stream: string): boolean;
  /** How many messages wait for a gap, over every stream. */
  held(): number;
  [member: string]: any;
}
/** Reads Server-Sent Events from text: the whole events and what is left for the next chunk. */
export declare function parseSse(text: string): { events: SseEvent[]; rest: string };
/** The events of a fetch answer that streams Server-Sent Events, as an async iterator (ends with the answer, or when the signal fires). */
export declare function readSse(response: Response, o?: { signal: AbortSignal }): AsyncIterable<SseEvent>;
/** The queue's bounds by default. */
export declare const OUTBOX_DEFAULTS: any;
/** The publishes not yet acknowledged, in the order they were made. */
export declare class Outbox {
  constructor(o: { clock: Record<string, any>; options: OutboxOptions; namespace: string; env: Record<string, any>; onDrop: ((a0: Record<string, any>, a1: string, a2: string) => void) });
  /** Whether a message waits. */
  has(id: string): boolean;
  /** Holds a publish (refused in words past a bound, unless the oldest may go). */
  add(frame: Record<string, any>, o: { persist: boolean; ttlMs: number; ack: boolean; resolve: ((...args: any[]) => any); reject: ((...args: any[]) => any) }): Record<string, any>;
  /** What waits to be sent, in order (expired messages dropped first); each is marked sent. */
  takeUnsent(): Record<string, any>[];
  /** After a reconnect every message not acknowledged is to be sent again. */
  resend(): number;
  /** A message was sent and wants no acknowledgement, or it was acknowledged: it leaves the queue (and the disk). */
  done(id: string, acked: boolean): boolean;
  /** A message is given up (refused, dropped, aborted, expired): it leaves the queue and its publish is rejected. */
  remove(id: string, err: Error, reason?: string): boolean;
  /** Drops what is older than its age or ttl. */
  sweep(): number;
  /** Whether the connection's first opening takes back what an earlier page left (once). */
  wantsRestore(): boolean;
  /** What an earlier page left on disk, taken back (under a Web Lock, so one tab at a time): those messages are sent with the rest. The lock is held until they are acknowledged (or for at most holdMs). */
  restore(send: (() => void), holdMs?: number): Promise<number>;
  /** Empties the queue (and the disk): every waiting publish is rejected. */
  clear(): Promise<number>;
  /** The queue's figures. */
  metrics(): { count: number; bytes: number; unsent: number; persisted: boolean; oldestMs: number | null };
  /** Stops the expiry timer and rejects what waits (the connection is destroyed); the disk keeps persisted messages for the next page. */
  destroy(err: Error): void;
  [member: string]: any;
}
/** A store in memory, with the calls of the IndexedDB one (tests; a page that wants none on disk). Kept across connections it stands for a reload. */
export declare function memoryStore(): OutboxStore;
/** The IndexedDB store of an application (and a signed-in person: the namespace), or null where there is no IndexedDB. */
export declare function indexedDbStore(o?: { namespace: string; indexedDB: Record<string, any> }): OutboxStore | null;
/** How often a tab tells the hub it is alive, and how long the hub waits before it forgets a silent tab. */
export declare const HUB_TIMING: any;
/** The hub: one Connection serving many tabs (in a SharedWorker or the leader tab). */
export declare class HubHost {
  constructor(o: { address: any; options: Record<string, any>; clock: Record<string, any>; env: Record<string, any>; id: string; post: ((a0: string, a1: Record<string, any>) => void); auth: ((a0: Record<string, any>) => Promise<Record<string, any>>) });
  /** A frame from a tab. */
  frame(cid: string, f: Record<string, any>): void;
  /** Closes the connection; the tabs are told. */
  destroy(): void;
  [member: string]: any;
}
/** A tab's side of the shared hub: the 'server' scope of its Events. */
export declare class HubClient {
  constructor(events: Record<string, any>, link: { post: ((a0: Record<string, any>) => void); listen: ((a0: ((a0: Record<string, any>) => void)) => void); close: (() => void) }, o: { mode: string; auth: ((...args: any[]) => any); headers: any; clock: Record<string, any> });
  /** Holds a subscription at the hub. */
  subscribe(sub: Record<string, any>): boolean;
  /** Gives a subscription back. */
  unsubscribe(sub: Record<string, any>): void;
  /** Whether a subscription still waits for the hub. */
  pending(sub: Record<string, any>): boolean;
  /** Publishes through the hub; resolves when the server acknowledges. Kept until then, and sent again (same id) if the hub changes. */
  publish(m: Record<string, any>, o: Record<string, any>): Promise<{ acked: boolean }>;
  /** Asks the server through the hub. Aborting tells the hub (which tells the server). */
  request(m: Record<string, any>, o: { timeoutMs: number; signal: AbortSignal }): Promise<Record<string, any>>;
  /** Sends what waits at the hub now. */
  flush(): Promise<number>;
  /** Empties the hub's queue. */
  clearOutbox(): Promise<number>;
  /** The person signs out: the hub's queue and positions are forgotten, and so are this tab's. */
  signOut(): Promise<void>;
  /** Opens the shared connection again now. */
  reconnect(): void;
  /** Closes the shared connection (for every tab). */
  close(): void;
  /** The figures: the hub's (as last heard) and this tab's. */
  metrics(): Record<string, any>;
  /** Leaves the hub. */
  destroy(): void;
  [member: string]: any;
}
/** Serves the shared hub inside a SharedWorker: every tab's port joins the one HubHost of this worker (the worker's name carries the namespace and the address). */
export declare function serveSharedWorker(scope: Record<string, any>, o?: { clock: Record<string, any>; env: Record<string, any> }): { host: (() => HubHost | null) };
/** The address of the hub's worker file: the option, else beside the loaded bundle. */
export declare function workerAddress(o: Record<string, any>): string | null;
/** How often the badge may speak, in milliseconds. */
export declare const ANNOUNCE_EVERY_MS: number;
/** How long the badge keeps "Gap healed at ..." and "Caught up at ..." on show, in milliseconds. */
export declare const NOTE_SHOWN_MS: number;
/** A server position (an hlc, or a time in ms) as the time of day in UTC: '10:15:00 UTC'. Null when it cannot be read. */
export declare function timeWords(at: (string | number | undefined | null)): string | null;
/** The words for a healed gap: 'Gap healed at 10:15:00 UTC' (no time: 'Gap healed'). */
export declare function healedWords(at: (string | number | undefined | null), fmt?: ((a0: (string | number)) => string | null)): string;
/** The words for a stream read again from the server's position: 'Caught up at 10:15:00 UTC' (no time: 'Caught up'). */
export declare function caughtUpWords(at: (string | number | undefined | null), fmt?: ((a0: (string | number)) => string | null)): string;
/** The notice (the shape of drishti-core's notices: {id, text, tone}) for subscriptions that receive reduced detail, or null when none does. */
export declare function fidelityNotice(reduced: { count: number; since: number | null }, fmt?: ((a0: (string | number)) => string | null)): { id: string; text: string; tone: string } | null;
/** What the badge shows for a connection and its feeds: the state kit's kind, the words, and the button (pure: the tests read it). */
export declare function badgeView(st: { state: string; waitMs: number | null; at: number; reason: string | null; suspended: boolean }, f: { missed: number; waiting: number; now: number; server: boolean; reduced: ({ count: number; since: number | null } | undefined); note: ({ text: string } | undefined) }): { kind: string; text: string; detail: string | null; fix: string | null; tone: string };
/** Draws the connection's and the feeds' state into an element, and keeps it current. */
export declare function statusBadge(el: HTMLElement, events: Record<string, any>, o?: { refresh: (() => void); tickMs: number; noteMs: number; onNotice: ((a0: Record<string, any> | null) => void) }): (() => void);
/** Registers (or, with null, forgets) the mock server answering an address such as 'mock:' (the mock part calls this). */
export declare function registerMock(address: string, server: Record<string, any> | null, only?: Record<string, any>): void;
/** An Events connected to a server (WebSocket for ws: and wss: addresses, Server-Sent Events otherwise), or, with no address and no configured events endpoint, the page and its tabs only. With share: true (and a namespace) the application's tabs share one connection: a SharedWorker holds it, else the leader tab, else each tab connects for itself. Nothing has to be awaited: subscriptions are sent when the connection opens, publishes wait for it, and every reconnect restores both. */
export declare function connect(url?: (string | (() => string | Record<string, any>)), options?: (import('../drishti-events-core/drishti-events-core').EventsOptions | ConnectOptions)): import('../drishti-events-core/drishti-events-core').Events;

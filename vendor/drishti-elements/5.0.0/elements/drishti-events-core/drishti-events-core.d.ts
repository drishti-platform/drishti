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
/* drishti-events-core 5.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A message. */
export interface Message<T = any> {
  id: string;
  topic: string;
  data: T;
  time: number;
  source: string;
  seq?: number;
  stream?: string;
  hlc?: (string | number);
  key?: string;
  kind?: string;
  re?: string;
  meta?: Record<string, string>;
  scope: ('page' | 'tabs' | 'server');
  receivedAt: number;
  retained?: boolean;
  replayed?: boolean;
  invalid?: boolean;
}
/** A check of a message's data: true, or what is wrong in words. */
export type Validator = (data: any, message?: Message<any>) => (boolean | string);
/** What a publish answers once it is delivered. */
export interface Receipt {
  id: string;
  topic: string;
  time: number;
  to: string[];
  acked: boolean;
  unrouted?: string[];
}
/** The options of a subscription (section 2.3 of the design). */
export interface SubscribeOptions {
  scope?: ('page' | 'tabs' | 'server');
  signal?: AbortSignal;
  where?: ((a0: Message<any>) => boolean);
  validate?: ((a0: any, a1: Message<any>) => (boolean | string));
  onInvalid?: ('drop' | 'deliver');
  conflate?: ({ key: (string | ((a0: Message<any>) => string)); merge: ((a0: Message<any>, a1: Message<any>) => Message<any>) } | boolean);
  deliver?: ('now' | 'frame' | { everyMs: number });
  batch?: boolean;
  buffer?: { max: number; overflow: ('conflate' | 'drop-oldest' | 'drop-newest' | 'error') };
  retained?: boolean;
  from?: ('now' | 'resume');
  onGap?: ('replay' | 'resync' | 'ignore');
  staleMs?: number;
}
/** The options of a publish. */
export interface PublishOptions {
  to?: (string | string[]);
  key?: string;
  kind?: string;
  meta?: Record<string, string>;
  ack?: boolean;
  queue?: ('memory' | 'persist' | boolean);
  ttlMs?: number;
  signal?: AbortSignal;
}
/** The options of a request. */
export interface RequestOptions {
  timeoutMs?: number;
  signal?: AbortSignal;
  to?: (string | string[]);
  kind?: string;
  meta?: Record<string, string>;
}
/** The options of an Events. */
export interface EventsOptions {
  routes?: Record<string, (string | string[])>;
  clock?: Clock;
  bus?: import('../drishti-kernel/drishti-kernel').EventBus;
  source?: string;
  limits?: Record<string, number>;
  signal?: AbortSignal;
  namespace?: string;
  tabs?: boolean;
  env?: Record<string, any>;
  onError?: ((a0: Error, a1: Record<string, any>) => void);
  recorder?: (RecorderOptions | boolean);
  onMetrics?: ((a0: Record<string, any>) => void);
}
/** The options of a grid sink. */
export interface GridSinkOptions {
  getRowId?: ((a0: Record<string, any>) => string);
  maxInFlight?: number;
  highWater?: number;
  onStats?: ((a0: Record<string, any>) => void);
}
/** How raw mode turns a server's own JSON into messages. */
export interface RawMapping {
  topicOf?: ((a0: any, a1: { event: string; id: string | null }) => string);
  seqOf?: ((a0: any, a1: { event: string; id: string | null }) => (number | undefined));
  idOf?: ((a0: any, a1: { event: string; id: string | null }) => (string | undefined));
  keyOf?: ((a0: any, a1: { event: string; id: string | null }) => (string | undefined));
  kindOf?: ((a0: any, a1: { event: string; id: string | null }) => (string | undefined));
}
/** The clock every part of the library reads. */
export interface Clock {
  now: (() => number);
  setTimeout: ((a0: ((...args: any[]) => any), a1: number) => any);
  clearTimeout: ((a0: any) => void);
  requestFrame: ((a0: ((...args: any[]) => any)) => any);
  cancelFrame: ((a0: any) => void);
  random: (() => number);
  hidden: (() => boolean);
}
/** A clock a test moves by hand. */
export interface TestClock {
  now: (() => number);
  setTimeout: ((a0: ((...args: any[]) => any), a1: number) => number);
  clearTimeout: ((a0: any) => void);
  requestFrame: ((a0: ((...args: any[]) => any)) => number);
  cancelFrame: ((a0: any) => void);
  random: (() => number);
  hidden: (() => boolean);
  tick: ((a0: number) => number);
  frame: (() => number);
  runAll: ((a0: number) => number);
  setHidden: ((a0: boolean) => void);
  pending: (() => number);
}
/** The options of the recorder. */
export interface RecorderOptions {
  max?: number;
  payloads?: boolean;
}
/** The scopes a message travels in. */
export declare const SCOPES: readonly string[];
/** The library's own topics. */
export declare const OWN_TOPICS: readonly string[];
/** The ceilings of every store, and their defaults (section 3.8 of the design); `limits` changes any of them. */
export declare const DEFAULT_LIMITS: any;
/** Events in the page, across tabs and with a server: publish and subscribe, request and reply, streams. */
export declare class Events {
  constructor(o?: EventsOptions);
  /** The scopes a topic is published to (the most specific route that matches it). */
  routeOf(topic: string): string[];
  /** The scopes a pattern is heard from: every scope a route that some topic of the pattern can take names. */
  scopesOf(pattern: string): string[];
  /** Routes a pattern to a scope as well ('ui.selection.>' to 'tabs': selections reach the other tabs and still the page). */
  share(pattern: string, o: { to: (string | string[]) }): (() => void);
  /** Hears every message matching the pattern (as EventBus.on). */
  on(pattern: string, fn: ((a0: Message<any>) => void), options?: SubscribeOptions): (() => void);
  /** The same as on, as an object with state, statistics and helpers (a feed for a grid, an async iterator, latest values). */
  subscribe(pattern: string, fn?: ((a0: Message<any>) => void), options?: SubscribeOptions): Subscription;
  /** The next message matching the pattern. */
  once(pattern: string, options?: { timeoutMs: number; signal: AbortSignal; where: ((a0: Message<any>) => boolean); scope: string }): Promise<Message<any>>;
  /** Stops one listener, every listener of a pattern, or (with nothing) every listener. */
  off(pattern?: string, fn?: ((a0: Message<any>) => void)): void;
  /** Messages as an async iterator: for await (const m of events.stream('prices.>', { signal })). */
  stream(pattern: string, options?: SubscribeOptions): AsyncIterable<Message<any>>;
  /** Publishes; resolves when delivered (the page: at once; a server: when it acknowledges). */
  publish(topic: string, data: any, options?: PublishOptions): Promise<Receipt>;
  /** Sends and waits for the one answer; rejects with a TimeoutError after timeoutMs (default 10 s). */
  request(topic: string, data: any, options?: RequestOptions): Promise<Message<any>>;
  /** Answers requests on a topic or pattern in the page and the tabs (what the function answers is the reply; what it throws is the requester's rejection). */
  reply(topic: string, fn: ((a0: Message<any>) => (any | Promise<any>))): (() => void);
  /** A typed handle on a topic or pattern: ticks.on(fn), ticks.publish(data), ticks.request(data). */
  topic(name: string, o?: { kind: string; validate: ((a0: any, a1: Message<any>) => (boolean | string)); scope: string }): Topic;
  /** Registers the check of a kind: a message of that kind whose data fails it is dropped on the way in (recorded as invalid) and refused on the way out. */
  define(kind: string, validate: ((a0: any, a1: Message<any>) => (boolean | string))): void;
  /** Opens the connection again now (a person pressed Reconnect). */
  reconnect(): void;
  /** Closes the connection and stops trying (subscriptions stay, and are sent again by reconnect()). */
  close(): void;
  /** Sends what the queue holds now (it is sent on its own when the connection opens). */
  flush(): Promise<number>;
  /** Empties the queue: what waits is not sent. */
  clearOutbox(): Promise<number>;
  /** The person signs out: the queue is emptied, the positions in streams are forgotten and the other tabs are told to do the same. */
  signOut(): Promise<void>;
  /** The figures so far (one plain object). */
  metrics(): Record<string, any>;
  /** Opens the events inspector (its own file, loaded now with drishti-grid): into an element (a dock's panel, a page's place), or a drawer at the page's side. A page of ES modules imports src/drishti_inspector.js and calls openInspector(events, el) itself. */
  inspect(el?: HTMLElement, o?: { refreshMs: number }): Promise<Record<string, any>>;
  /** Why a message did or did not reach this page's listeners, in words: the steps (a listener matched, the route, the subscription, the connection, arrival, validity, kept, the listener ran), the first that failed marked. Draw it with drishti-core's renderExplain. */
  explain(query: { topic: string; key: string; id: string; since: number }): Record<string, any>;
  /** Closes the connection, ends every subscription and request, stops answering: the Events is done. */
  destroy(): void;
  [member: string]: any;
}
/** The same calls pinned to one scope, whatever the routes say (events.page, events.tabs, events.server). */
export declare class ScopedEvents {
  constructor(events: Events, scope: string);
  /** As Events.on, in this scope. */
  on(pattern: string, fn: ((a0: Message<any>) => void), options?: SubscribeOptions): (() => void);
  /** As Events.subscribe, in this scope. */
  subscribe(pattern: string, fn?: ((a0: Message<any>) => void), options?: SubscribeOptions): Subscription;
  /** As Events.once, in this scope. */
  once(pattern: string, options?: Record<string, any>): Promise<Message<any>>;
  /** As Events.off. */
  off(pattern?: string, fn?: ((...args: any[]) => any)): void;
  /** As Events.publish, to this scope. */
  publish(topic: string, data: any, options?: PublishOptions): Promise<Receipt>;
  /** As Events.request, in this scope. */
  request(topic: string, data: any, options?: RequestOptions): Promise<Message<any>>;
  /** As Events.reply. */
  reply(topic: string, fn: ((a0: Message<any>) => any)): (() => void);
  /** As Events.stream, in this scope. */
  stream(pattern: string, options?: SubscribeOptions): AsyncIterable<Message<any>>;
  /** As Events.topic, in this scope. */
  topic(name: string, o?: Record<string, any>): Topic;
  [member: string]: any;
}
/** A typed handle on a topic (or a pattern: publishing then names the topic in options.topic). */
export declare class Topic<T = any> {
  constructor(events: Events, name: string, o: { kind: string; validate: ((...args: any[]) => any); scope: string });
  /** Hears this topic's messages. */
  on(fn: ((a0: Message<T>) => void), options?: SubscribeOptions): (() => void);
  /** A subscription to this topic. */
  subscribe(fn?: ((a0: Message<T>) => void), options?: SubscribeOptions): Subscription;
  /** The next message. */
  once(options?: Record<string, any>): Promise<Message<T>>;
  /** Publishes data of this topic's kind (options.topic names the topic when the handle is a pattern). */
  publish(data: T, options?: PublishOptions): Promise<Receipt>;
  /** Asks on this topic. */
  request(data: T, options?: RequestOptions): Promise<Message<any>>;
  /** This topic's messages as an async iterator. */
  stream(options?: SubscribeOptions): AsyncIterable<Message<T>>;
  [member: string]: any;
}
/** A new Events with no server: the page and (when given) the tabs. */
export declare function createEvents(options?: EventsOptions): Events;
/** Says whether every topic of the specific pattern is a topic of the general one. */
export declare function covers(general: string, specific: string): boolean;
/** A subscription's states. `coalesced`: live, but the server sends the latest value per key, not every change (a slow client). */
export declare const SUBSCRIPTION_STATES: readonly string[];
/** A subscription to a pattern. */
export declare class Subscription {
  constructor(events: Record<string, any>, pattern: string, fn: ((a0: Record<string, any>) => void) | null, o: Record<string, any>);
  /** The latest message (of a key, when given; a message's key is what a later one replaces). */
  latest(key?: string): Record<string, any> | null;
  /** Every latest message by key, oldest first. */
  latestAll(): Record<string, any>[];
  /** A feed: fn hears each message's data (and the message), so drishti-grid's connectLive and drishti-data's liveSource take a subscription as they take any feed. */
  subscribe(fn: ((a0: any, a1: Record<string, any>) => void)): (() => void);
  /** Handlers by the message's kind ({ rows: fn, resync: fn, ... }; '*' hears the kinds no handler names): each hears the data and the message. With it a subscription is a live-set channel: { subscribe: (h) => subscription.byKind(h) }. */
  byKind(handlers: Record<string, ((a0: any, a1: Record<string, any>) => void)>): (() => void);
  /** Feeds a grid with backpressure: the flow ends in the grid's queueChanges with at most one batch in flight, everything that arrives meanwhile folded by row id (each message's data: a transaction, every row, or a data-changed notice). */
  toGrid(grid: Record<string, any>, o?: GridSinkOptions): { sink: GridSink; stop: (() => void) };
  /** Ends it: the listeners are stopped, a server is told, iterators end. */
  off(): void;
  [member: string]: any;
}
/** A failure of drishti-events, in words: a code and the detail. */
export declare class EventError {
  constructor(code: string, detail: string, extra?: Record<string, any>);
  [member: string]: any;
}
/** A wait that ran out of time. */
export declare class TimeoutError extends EventError {
  constructor(detail: string);
  [member: string]: any;
}
/** A wait that was given up (its AbortSignal fired, or the Events was closed). */
export declare class AbortError extends EventError {
  constructor(detail?: string);
  [member: string]: any;
}
/** The longest id the protocol allows. */
export declare const MAX_ID_LENGTH: number;
/** Makes a message (and marks it as one). */
export declare function makeMessage(fields: Record<string, any>): Message<any>;
/** Says whether a value is a message made by drishti-events (and not a plain payload some other code put on the page's bus). */
export declare function isMessage(x: any): boolean;
/** Throws when a topic is not one a message may be published on (or, with own, a library's own '$' topic). */
export declare function checkTopic(topic: any, own?: boolean): string;
/** Throws when a pattern is not one a listener may name ('$events.*' allowed: the library's own topics). */
export declare function checkPattern(pattern: any): string;
/** Says whether a topic matches a pattern (drishti-core's matcher; a library's own '$' topics too). */
export declare function matches(pattern: string, topic: string): boolean;
/** Says whether some topic matches both patterns. */
export declare function patternsOverlap(a: string, b: string): boolean;
/** A small shape checker: shape({ symbol: 'string', bid: 'number', note: 'string?', legs: [{ side: 'string' }], at: { x: 'number' } }). Types: string, number, boolean, object, array, any, null; a final "?" makes a field optional; an array of one shape is a list of that shape; an object is a nested shape. Fields not named are allowed. */
export declare function shape(spec: Record<string, any>): Validator;
/** The page's own clock (or Node's): Date.now, setTimeout, requestAnimationFrame, Math.random and the document's visibility. */
export declare function systemClock(o?: { document: Record<string, any> }): Clock;
/** A clock for tests: time moves only when the test says. */
export declare function testClock(o?: { seed: number; start: number }): TestClock;
/** A seeded random function (mulberry32): the same seed, the same numbers. */
export declare function seededRandom(seed: number): (() => number);
/** Exponential back-off with full jitter: attempt n waits a random time up to min(max, base * factor^n), never under half the base, and never under a floor a server advised (bye's afterMs, SSE's retry:). */
export declare class Backoff {
  constructor(o?: { baseMs: number; maxMs: number; factor: number; jitter: boolean; random: (() => number) });
  /** The wait before the next attempt (and the attempt counted). */
  next(floorMs?: number): number;
  /** A connection held: the next wait starts small again. */
  reset(): void;
  [member: string]: any;
}
/** A watchdog on the clock: beat() on every sign of life; when none comes for timeoutMs, onTimeout runs (once until the next beat). */
export declare class Heartbeat {
  constructor(o: { timeoutMs: number; onTimeout: (() => void); clock: Clock });
  /** A sign of life: the watch starts again. */
  beat(): void;
  /** Watches with a new timeout (a server's figure from its welcome). */
  setTimeoutMs(ms: number): void;
  /** Stops watching. */
  stop(): void;
  [member: string]: any;
}
/** The protocol's version. */
export declare const PROTOCOL_VERSION: number;
/** The WebSocket sub-protocol of version 1 (a host that needs its own name gives the option subprotocol). */
export declare const SUBPROTOCOL: string;
/** The frames a client sends. */
export declare const CLIENT_FRAMES: readonly string[];
/** The frames a server sends. */
export declare const SERVER_FRAMES: readonly string[];
/** The protocol's own error codes (a server may send any other code of its own). */
export declare const ERROR_CODES: readonly string[];
/** WebSocket close codes: 4400 a bad frame, 4401 not authenticated, 4403 forbidden, 4408 no hello in time, 4429 too fast, 4500 the server's fault. */
export declare const CLOSE_CODES: any;
/** One frame or a batch, as the text a transport sends. */
export declare function encodeFrames(frames: Record<string, any>[]): string;
/** Reads a transport message: its frames, or why it was dropped (too-large, not-json, not-a-frame). A frame of an unknown type is kept with unknown: true (to be counted and ignored). */
export declare function decodeFrames(text: string, o?: { maxBytes: number }): { frames: Record<string, any>[]; bytes: number; error: string | null };
/** Checks a server's frame before use: true, or what is wrong in words. */
export declare function checkFrame(f: Record<string, any>): (true | string);
/** The wall-clock part of a server's hybrid logical clock value, in ms since 1970, or null when it cannot be read. Read: a number (ms), a string of digits with an optional counter and node after it ('1794000000123', '1794000000123-0004', '1794000000123:4:node-a'), or an ISO 8601 date-time ('2026-11-28T10:15:00.123Z', with an optional counter after a '#'). */
export declare function hlcWall(hlc: (string | number | undefined | null)): number | null;
/** The logical counter of an hlc (the decimal digits after the wall clock), or 0 when there is none. */
export declare function hlcCounter(hlc: (string | number | undefined | null)): number;
/** Orders two hlc values: negative when a is earlier, 0 when equal, positive when later (wall clock first, then counter). A value that cannot be read orders before one that can. */
export declare function compareHlc(a: (string | number), b: (string | number)): number;
/** How long a message took from the server's clock to this page's: receivedAt minus the wall part of its hlc (its time when it has no hlc), in ms, never negative. With `offset` (the heartbeat's estimate of the server's clock minus this page's, metrics().server.offset) the page's clock is corrected first. Null when the message carries neither. */
export declare function latencyFrom(msg: Record<string, any>, offset?: number): number | null;
/** A server's msg frame as a message. */
export declare function messageOf(f: Record<string, any>, now: number): Record<string, any>;
/** A raw server's value as a message (raw mode). */
export declare function rawMessage(value: any, meta: { event: string; id: string | null }, map: RawMapping, newId: (() => string), now: number): Record<string, any>;
/** The overflow rules of a buffer. */
export declare const OVERFLOW_RULES: readonly string[];
/** How long a hidden page waits between deliveries (it has no animation frames). */
export declare const HIDDEN_DELIVERY_MS: number;
/** The latest value by key: push messages, take what is held in arrival order (a later message with a held key takes the earlier one's place, or is merged into it). Bounded: past max the overflow rule applies. */
export declare class Conflater {
  constructor(o?: { key: (string | ((a0: Record<string, any>) => string | null)); merge: ((a0: Record<string, any>, a1: Record<string, any>) => Record<string, any>); max: number; overflow: string; onDrop: ((a0: Record<string, any>, a1: string) => void) });
  /** Adds a message (it may replace a held one with its key, or be dropped by the overflow rule). */
  push(m: Record<string, any>): boolean;
  /** Takes everything held, in arrival order. */
  take(): Record<string, any>[];
  /** Forgets everything held. */
  clear(): void;
  [member: string]: any;
}
/** A grid fed with backpressure: at most maxInFlight batches in the grid, everything arriving meanwhile folded by row id. A message's data is {type: 'transaction', add, update, remove}, {type: 'rows', rows} or {type: 'dataChanged', ...}. */
export declare class GridSink {
  constructor(target: { queueChanges: ((a0: Record<string, any>) => Promise<any>); setRows: ((a0: Record<string, any>[]) => void); dataChanged: ((a0: Record<string, any>) => void) }, o?: GridSinkOptions);
  /** One message's data: a transaction, every row, or a data-changed notice. */
  push(msg: Record<string, any>): void;
  /** Resolves when everything received has reached the grid. */
  drained(): Promise<void>;
  [member: string]: any;
}
/** The version of the tab frames. */
export declare const TABS_VERSION: number;
/** The 'tabs' scope of an Events: an adapter over one BroadcastChannel, opened when first used. */
export declare class TabsScope {
  constructor(events: Record<string, any>, o?: { namespace: string; env: Record<string, any> });
  /** Sends a message to the other tabs. */
  publish(m: Record<string, any>): Promise<{ acked: boolean }>;
  /** Asks the other tabs; the first answer wins (the Events times it out). Aborting tells the tab that works on it. */
  request(m: Record<string, any>, o: { signal: AbortSignal }): Promise<Record<string, any>>;
  /** Listening needs the channel open; nothing is asked of anyone. */
  subscribe(): boolean;
  /** Nothing to give back. */
  unsubscribe(): void;
  /** Answers requests from the other tabs. */
  reply(pattern: string, fn: ((a0: Record<string, any>) => any)): (() => void);
  /** Tells the other tabs the person signed out (each empties its queue and forgets its stream positions). */
  signOut(): Promise<void>;
  /** The scope's figures. */
  metrics(): Record<string, any>;
  /** Closes the channel. */
  destroy(): void;
  [member: string]: any;
}
/** The leader among the tabs of one namespace: the tab holding a Web Lock. When it closes, the next tab waiting takes over. */
export declare class Leader {
  constructor(o: { name: string; env: Record<string, any>; onLead: (() => void) });
  /** Waits for the lock; onLead runs when this tab leads (held until stop()). */
  start(): void;
  /** Gives the lock back (the next tab leads). */
  stop(): void;
  [member: string]: any;
}
/** A message as a plain object to send (the fields of the envelope only: no scope, no receivedAt, no signal). */
export declare function wireOf(m: Record<string, any>): Record<string, any>;
/** A message received from another tab or the shared hub, checked: a Message, or words saying what is wrong. */
export declare function messageFromWire(w: any, scope: string, now: number): (Record<string, any> | string);
/** The BroadcastChannel class of the environment (a stand-in's, the window's), or null. */
export declare function broadcastChannelOf(env?: Record<string, any>): ((...args: any[]) => any) | null;
/** The Web Locks of the environment (a stand-in's, the browser's), or null. */
export declare function locksOf(env?: Record<string, any>): { request: ((...args: any[]) => any) } | null;
/** The upper bounds of the histogram's buckets, in milliseconds: 0.01 ms doubling to about 84 s, then one for the rest. */
export declare const BUCKETS: any;
/** A histogram of durations in fixed log-scale buckets. */
export declare class Histogram {
  constructor();
  /** Counts one duration. */
  add(ms: number): void;
  /** The duration under which this share of the counts falls (a bucket's upper bound; the largest seen for the last bucket). */
  quantile(p: number): number | null;
  /** The figures a metrics object shows. */
  summary(): { count: number; p50: number | null; p99: number | null; max: number | null };
  [member: string]: any;
}
/** Counts per second over the last one and ten seconds (ten one-second slots). */
export declare class Rate {
  constructor(clock: { now: (() => number) });
  /** Counts n now. */
  add(n?: number): void;
  /** Per second over the last second (the one before this one) and the last ten. */
  summary(): { total: number; perSecond1s: number; perSecond10s: number };
  [member: string]: any;
}
/** A ring of message headers and what became of each, with the connection's and the subscriptions' changes beside them. */
export declare class Recorder {
  constructor(clock: { now: (() => number) }, o?: RecorderOptions);
  /** Records a message coming in or going out. */
  record(m: Record<string, any>, dir: ('in' | 'out'), scope?: string): Record<string, any> | null;
  /** A message was delivered to a subscription's listeners. */
  delivered(m: Record<string, any>, pattern: string, listeners: number): void;
  /** A message stopped: the reason in a word and in words. */
  dropped(m: Record<string, any> | null, reason: string, words: string, pattern: string | null): void;
  /** The connection changed state. */
  state(d: Record<string, any>): void;
  /** Something beside the messages: a subscription's change, a gap, a listener's error. */
  note(n: Record<string, any>): void;
  /** The entries matching a filter, newest last. */
  find(q?: { topic: string; key: string; id: string; since: number; dir: string }): Record<string, any>[];
  /** Forgets everything recorded. */
  clear(): void;
  /** The recorder's figures. */
  metrics(): { headers: number; max: number; payloads: boolean };
  [member: string]: any;
}
/** Why a message did or did not reach the page's listeners: the steps in words, the first that failed marked. */
export declare function explainWhy(events: Record<string, any>, q: { topic: string; key: string; id: string; since: number }): import('../drishti-visual/drishti-visual').ExplainResult;
/** Whether a topic matches a pattern; a pattern that is not valid matches nothing. */
export declare function safeMatch(p: string, t: string): boolean;
/** Encodes any text as one topic segment (drishti-core's segment): 'Bank of Canada' becomes one segment a topic can carry. */
export declare function segment(text: string): string;

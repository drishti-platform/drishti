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
/* drishti-data-rdp 3.8.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The rows of a page as objects, from either JSON form (columnar-by-row or objects). */
export declare function rdpRows(page: Record<string, any>): Record<string, any>[];
/** The grid's filter model (and quick filter) as the protocol's filter tree, or null when nothing filters. */
export declare function toRdpFilter(model: Record<string, Record<string, any>>, o?: { quickFilter: string; quickColumns: string[]; kinds: Record<string, string> }): Record<string, any> | null;
/** The sort model as the query's sort list. */
export declare function toRdpSort(sortModel: { colId: string; sort: string }[]): { col: string; dir: string }[];
/** A row's key as text: the key values in key order (the id a grid and a remove patch agree on). */
export declare function rdpKeyId(key: string[], row: Record<string, any>): string;
/** A table of a Data Protocol host as a data source. */
export declare function rdpSource(o: Record<string, any>): Record<string, any>;
/** Whether a source is a Data Protocol source (it answers schema and notices). */
export declare function isRdpSource(s: any): boolean;
/** A ULID, the id of a change (time, then 80 random bits): sending a change again with its id answers the first answer. */
export declare function ulid(now?: number): string;
/** A graph of a Data Protocol host. */
export declare function rdpGraph(o: Record<string, any>): { load: ((a0: Record<string, any>) => Promise<Record<string, any>>); expand: ((a0: Record<string, any>) => Promise<Record<string, any>>); schema: (() => Promise<Record<string, any>>); nodes: Record<string, any>; edgeSource: Record<string, any> };
/** A Data Protocol error: the code (rdp.*), the HTTP status and the host's error object. */
export declare class RdpError {
  constructor(status: number, error?: Record<string, any>);
  [member: string]: any;
}
/** The view's end of the in-process bridge (PROTOCOL 12; a desktop host's web view channel): `hello` first, the host's `welcome` kept (its maskReasons, can and limits: the bridge's base document); requests as bridge messages, each answered once by `res` (or `res.arrow`); subscriptions as `sub` / `unsub`, the host's `msg` frames routed by their `sub` id; `ping` answered by `pong`. Only messages from the given channel are read; a message type not known here is ignored (PROTOCOL 14). */
export declare class RdpBridge {
  constructor(ch: { post: ((a0: Record<string, any>) => void); listen: ((a0: (...args: any[]) => any) => (...args: any[]) => any) });
  /** The host's `welcome` (PROTOCOL 12: {v, can?, limits?, maskReasons?}), or null when none came within ms. */
  welcome(ms?: number): Promise<Record<string, any> | null>;
  /** An HTTP-shaped request as its bridge message (tables, a table's schema, its query). */
  request(method: string, path: string, body?: Record<string, any>, accept?: string): Promise<any>;
  /** Follows a table: frames as the HTTP stream gives them (msg, gap; a `subd` first when windowed). */
  subscribe(table: string, after: { epoch: string; seq: number }, filter: Record<string, any> | null, everyMs: number, onFrame: ((a0: Record<string, any>) => void), onError: ((a0: Error) => void), window?: { keys: any[]; top: boolean }): (() => void);
  /** A write (PROTOCOL 12 `write`, 16): answered by res whose body is {change, state, message, version?}. */
  write(table: string, change: Record<string, any>): Promise<Record<string, any>>;
  /** A windowed subscription's window changed (PROTOCOL 16 `win`). */
  window(sub: string, keys: any[], top: boolean): Promise<void>;
  [member: string]: any;
}
/** A drishti-events hub (anything with subscribe(topic, fn, options) and on(topic, fn); nothing is imported) as the `subscribe` hook of rdpFollow: the table on the topic rdp.<table> (PROTOCOL 8.2), each message a frame of the one handler of rdpSource, a resync of the hub for the topic a gap, a change of fidelity a fidelity frame; the hub's own resume is asked for. */
export declare function rdpHubSubscribe(hub: { subscribe: ((a0: string, a1: (...args: any[]) => any, a2: Record<string, any>) => any); on: ((a0: string, a1: (...args: any[]) => any) => any) | null }): ((a0: string, a1: Record<string, any>, a2: (...args: any[]) => any, a3: (...args: any[]) => any, a4: Record<string, any>) => (() => void));
/** An Arrow IPC stream (PROTOCOL 5.2) as the columnar-by-row JSON page the host would have answered (PROTOCOL 5.1), every protocol fact of the schema metadata kept (page.json `arrowSchemaMetadata`): version {epoch, seq, at?}, historical, total, next, notices. A masked cell is {$masked: true}, with its reason when the host gave one (PROTOCOL 3.2: the `<name>$masked` and `<name>$reason` columns are read, never returned as data columns). */
export declare function rdpArrowPage(A: Record<string, any>, bytes: Uint8Array): Record<string, any>;
/** NDJSON text (PROTOCOL 5.3: a header object, then one array of cells per line) as the columnar-by-row JSON page. */
export declare function rdpNdjsonPage(text: string): Record<string, any>;
/** The change stream of a table after a position, the frames (`msg`, `gap`, and `subd` of a windowed stream) parsed, in the minimal SSE form (PROTOCOL 8.2) read with fetch, through a host's own subscription, or over the bridge. The plain stream is `GET {base}/changes?table=&after=<epoch>:<seq>` (the form every host with `changes` offers); a filtered (only the matching rows), conflated (at most one message per everyMs, 8.4) or windowed ({keys, top}: only the patches of the keys the page shows, 16) stream is `POST {base}/changes` with those in the body. Which of them the table declares is the caller's check (rdpSource). */
export declare function rdpFollow(o: Record<string, any>): (() => void);
/** The frames of an SSE body as they arrive: events end at a blank line, lines end at CR LF, LF or CR (the SSE grammar), `data:` lines joined; each event's data parsed as JSON. A CR LF split between two chunks is one line end. */
export declare function sseFrames(onFrame: ((a0: Record<string, any>) => void)): { push: ((a0: string) => void) };
/** The declaration LiveSetGrid draws, from a table's schema. */
export declare function rdpSpec(schema: Record<string, any>, o?: { title: string }): Record<string, any>;
/** A Data Protocol source as the three things LiveSetGrid takes. */
export declare function rdpLiveSet(source: Record<string, any>, o?: { title: string; snapshotRows: number }): Promise<{ spec: Record<string, any>; api: Record<string, any>; channel: Record<string, any>; source: Record<string, any> }>;

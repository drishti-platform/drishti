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
/* drishti-events-agui 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface TurnMessage {
  id: string;
  role: string;
  text: string;
  complete: boolean;
  state: ('provisional' | 'committed');
  stepRef: string | null;
  partial?: boolean;
  interrupted?: boolean;
  truncated?: boolean;
}
export interface TurnToolCall {
  id: string;
  name: string;
  messageId: string | null;
  args: string;
  argsValue?: any;
  complete: boolean;
  result?: any;
  state: ('provisional' | 'committed');
  stepRef: string | null;
}
/** The options of the turn view. */
export interface TurnOptions {
  reducer?: TurnReducer;
  label?: string;
  words?: Record<string, string>;
  maxState?: number;
  schedule?: ((a0: (() => void)) => any);
}
/** The AG-UI event types the codec reads. Any other type is kept as {type, unknown: true} and counted, not an error. */
export declare const AGUI_TYPES: readonly string[];
/** The topic's prefix: a turn's events are on agui.<thread>. */
export declare const AGUI_TOPIC: string;
/** The most a transport message may be (bytes of text); a longer one is dropped. */
export declare const AGUI_MAX_BYTES: number;
/** Checks an event: true, or what is wrong in words. */
export declare function checkEvent(e: any): (true | string);
/** Reads one event from a JSON text or an object. */
export declare function decodeEvent(input: (string | Record<string, any>)): { event: Record<string, any> | null; error: string | null };
/** An event as the text a transport sends: JSON, or one server-sent-events record. */
export declare function encodeEvent(event: Record<string, any>, o?: { as: ('json' | 'sse') }): string;
/** A server-sent-events stream's decoder: push the chunks as they arrive (a record may be split between two), get the events each completes. */
export declare class AguiDecoder {
  constructor();
  /** Adds the text that arrived and reads every record it completes. */
  push(chunk: string): Record<string, any>[];
  /** The stream ended: a last record without its blank line is read. */
  flush(): Record<string, any>[];
  [member: string]: any;
}
/** The topic of a thread's events: agui.<thread> (the thread id as one topic segment). */
export declare function topicOf(threadId: string, prefix?: string): string;
/** An event as a drishti-events message on its thread's topic (kind 'agui'; data is the event; no seq and no stream: nothing to replay). */
export declare function toMessage(event: Record<string, any>, o: { thread: string; id: string; time: number; source: string; prefix: string }): Record<string, any>;
/** The event a message carries, or null when it is not one (another kind, or data that fails checkEvent). */
export declare function fromMessage(message: Record<string, any>): Record<string, any> | null;
/** Why a patch was refused. */
export declare class PatchError {
  constructor(message: string, index?: number);
  [member: string]: any;
}
/** The most operations one patch may carry. */
export declare const PATCH_MAX_OPS: number;
/** Applies a patch to a copy of a state and returns the new state; the given state is not changed, and nothing changes at all when an operation fails. */
export declare function applyPatch(state: Record<string, any>, ops: { op: string; path: string; value: any; from: string }[]): any;
/** A plain JSON copy of a value (what the state is made of). */
export declare function plainCopy(v: any): any;
/** The limits of one turn (a stream that goes past one is cut and marked, never trusted). */
export declare const TURN_LIMITS: any;
/** The reducer. */
export declare class TurnReducer {
  constructor(o?: { limits: Record<string, any> });
  /** Listens to every change. */
  on(fn: ((a0: Record<string, any>) => void)): (() => void);
  /** One message, or null. */
  message(id: string): TurnMessage | null;
  /** One tool call, or null. */
  toolCall(id: string): TurnToolCall | null;
  /** Applies one event. An event that fails its check, names something already committed, or is of a type the reducer does not read is counted, not applied. */
  apply(e: Record<string, any>): boolean;
  /** The host's journal step landed: every message and tool call that is complete and still provisional becomes committed and keeps the step's reference. What is still being written stays provisional. The host may give the journal's own text for a message (a resumed one that lacks its beginning). */
  commit(stepRef: string, o?: { text: Record<string, string> }): { messages: string[]; toolCalls: string[] };
  /** After a reconnect: the last committed step first. The turn becomes what the journal holds (messages, tool calls, state), every draft is dropped, and the events that follow continue from there (an event for something committed is ignored; text whose start was missed is marked partial until the host commits it). */
  resume(committed: { messages: any[]; toolCalls: any[]; state: Record<string, any>; stepRef: string; threadId: string; runId: string }): void;
  /** Drops every draft (what is provisional); what is committed stays. */
  discard(): string[];
  [member: string]: any;
}
/** Feeds a reducer from drishti-events: every AG-UI message on the pattern is applied (messages of another kind are left alone). */
export declare function feedReducer(events: Record<string, any>, pattern: string, reducer: TurnReducer, fromMessage: ((a0: Record<string, any>) => Record<string, any> | null)): (() => void);
/** Feeds the threads component's streaming API (ELM-015) from a reducer: a message that starts opens a stream, its words are appended, the commit of its step commits the stream, a draft that is discarded aborts it, and after a resume the committed messages the component lacks are added. */
export declare function bindThreads(reducer: TurnReducer, threads: Record<string, any>, o: { thread: string; author: (string | ((a0: Record<string, any>) => string)) }): (() => void);
/** Every event the turn view emits (on view.events, and as drishti:turn-<kebab-name> on its host). */
export declare const TURN_EVENTS: readonly string[];
/** The words the view says; a host passes `words` to say them its own way. */
export declare const TURN_WORDS: any;
/** One agent turn, drawn. */
export declare class TurnView {
  constructor(host: HTMLElement, options?: TurnOptions);
  /** Draws what changed now (the view does it once per frame; call it to settle a test). */
  flush(): void;
  /** Stops listening and empties the host. */
  destroy(): void;
  [member: string]: any;
}
export declare function flatten(v: any, max: any): void;
/** The element's tag name. */
export declare const TURN_ELEMENT: string;
/** Defines <drishti-turn> in a registry (once; the bundle does it when it loads in a page). */
export declare function defineTurnElement(registry?: CustomElementRegistry, win?: Window): boolean;
/** The part's name. */
export declare const AGUI_PART: string;
/** Starts drishti-events-agui in a page (the bundle calls it when it loads): defines <drishti-turn>. */
export declare function install(root: Window): void;

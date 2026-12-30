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
/* The AG-UI codec: AG-UI's events (an agent run's stream: run, step, text message, tool call, state, custom) as drishti-events messages and back. Pure:
   no DOM, no timers, no connection (drishti-events is the only place Elements opens one). Three jobs: decode what a transport carried (a JSON text, an object, or
   the chunks of a server-sent-events stream, which may split anywhere), encode an event for a transport, and map an event to a message on the topic
   agui.<thread> and back. The messages carry no seq and no stream, so the client never asks for a replay of a turn (a turn is resumed from the journal, see
   TurnReducer.resume), and a gap is not a gap. Everything received is data: checked before use, never run. */
import { segment, isTopic } from '../../drishti-kernel/src/drishti_index.js';
import { EventError, makeMessage } from '../../drishti-events-core/src/drishti_index.js';

/** The AG-UI event types the codec reads. Any other type is kept as {type, unknown: true} and counted, not an error. */
export const AGUI_TYPES = Object.freeze(['RUN_STARTED', 'RUN_FINISHED', 'RUN_ERROR', 'STEP_STARTED', 'STEP_FINISHED', 'TEXT_MESSAGE_START', 'TEXT_MESSAGE_CONTENT', 'TEXT_MESSAGE_END',
  'TEXT_MESSAGE_CHUNK', 'TOOL_CALL_START', 'TOOL_CALL_ARGS', 'TOOL_CALL_END', 'TOOL_CALL_RESULT', 'STATE_SNAPSHOT', 'STATE_DELTA', 'MESSAGES_SNAPSHOT', 'RAW', 'CUSTOM']);

/** The topic's prefix: a turn's events are on agui.<thread>. */
export const AGUI_TOPIC = 'agui';

/** The most a transport message may be (bytes of text); a longer one is dropped. */
export const AGUI_MAX_BYTES = 1048576;

/** What each type must carry: [field, kind] ('s' a non-empty string, 'S' a string that may be empty, 'o' an object, 'a' an array, 'x' anything). */
const NEEDS = {
  RUN_STARTED: [['threadId', 's'], ['runId', 's']], RUN_FINISHED: [['threadId', 's'], ['runId', 's']], RUN_ERROR: [['message', 'S']],
  STEP_STARTED: [['stepName', 's']], STEP_FINISHED: [['stepName', 's']],
  TEXT_MESSAGE_START: [['messageId', 's']], TEXT_MESSAGE_CONTENT: [['messageId', 's'], ['delta', 'S']], TEXT_MESSAGE_END: [['messageId', 's']], TEXT_MESSAGE_CHUNK: [['messageId', 's']],
  TOOL_CALL_START: [['toolCallId', 's'], ['toolCallName', 's']], TOOL_CALL_ARGS: [['toolCallId', 's'], ['delta', 'S']], TOOL_CALL_END: [['toolCallId', 's']], TOOL_CALL_RESULT: [['toolCallId', 's']],
  STATE_SNAPSHOT: [['snapshot', 'o']], STATE_DELTA: [['delta', 'a']], MESSAGES_SNAPSHOT: [['messages', 'a']], RAW: [], CUSTOM: [['name', 's']]
};

/**
 * Checks an event: true, or what is wrong in words.
 * @param {*} e
 * @returns {(true|string)}
 */
export function checkEvent(e) {
  if (!e || typeof e !== 'object' || Array.isArray(e)) { return 'an AG-UI event is an object'; }
  if (typeof e.type !== 'string' || !e.type) { return 'an AG-UI event has no type'; }
  const need = NEEDS[e.type];
  if (!need) { return true; }
  for (const f of need) {
    const v = e[f[0]], k = f[1];
    const ok = k === 's' ? typeof v === 'string' && v.length > 0 && v.length <= 256 : k === 'S' ? typeof v === 'string' : k === 'o' ? !!v && typeof v === 'object' && !Array.isArray(v) : Array.isArray(v);
    if (!ok) { return e.type + ' needs ' + f[0] + (k === 'a' ? ' (a list)' : k === 'o' ? ' (an object)' : ' (text)'); }
  }
  return true;
}

/**
 * Reads one event from a JSON text or an object.
 * @param {(string|Object)} input
 * @returns {{event: ?Object, error: ?string}} an event ({type, ..., unknown: true for a type the codec does not read}) or why not
 */
export function decodeEvent(input) {
  let v = input;
  if (typeof input === 'string') {
    if (input.length > AGUI_MAX_BYTES) { return { event: null, error: 'too-large' }; }
    try { v = JSON.parse(input); } catch (x) { return { event: null, error: 'not-json' }; }
  }
  const ok = checkEvent(v);
  if (ok !== true) { return { event: null, error: ok }; }
  if (!NEEDS[v.type]) { return { event: { type: v.type, unknown: true }, error: null }; }
  return { event: v, error: null };
}

/**
 * An event as the text a transport sends: JSON, or one server-sent-events record.
 * @param {Object} event
 * @param {{as: ('json'|'sse')}} [o] default json
 * @returns {string}
 * @throws {EventError} 'agui.invalid' when the event fails checkEvent
 */
export function encodeEvent(event, o) {
  const ok = checkEvent(event);
  if (ok !== true) { throw new EventError('agui.invalid', ok); }
  const text = JSON.stringify(event);
  return o && o.as === 'sse' ? 'data: ' + text + '\n\n' : text;
}

/**
 * A server-sent-events stream's decoder: push the chunks as they arrive (a record may be split between two), get the events each completes.
 */
export class AguiDecoder {
  /** Makes a decoder with nothing buffered. */
  constructor() { this.buf = ''; this.data = []; this.stats = { events: 0, unknown: 0, errors: 0 }; this.errors = []; }

  /** @private one finished record */
  record(out) {
    if (!this.data.length) { return; }
    const r = decodeEvent(this.data.join('\n'));
    this.data = [];
    if (r.error) { this.stats.errors++; if (this.errors.length < 20) { this.errors.push(r.error); } return; }
    if (r.event.unknown) { this.stats.unknown++; } else { this.stats.events++; out.push(r.event); }
  }

  /**
   * Adds the text that arrived and reads every record it completes.
   * @param {string} chunk text as it arrived
   * @returns {Object[]} the events this chunk completed (unknown types and bad records are counted, not returned)
   */
  push(chunk) {
    const out = [];
    this.buf += String(chunk);
    if (this.buf.length > AGUI_MAX_BYTES * 2) { this.buf = ''; this.data = []; this.stats.errors++; return out; }
    let at;
    while ((at = this.buf.search(/\r\n|\n|\r/)) >= 0) {
      const line = this.buf.slice(0, at), cut = this.buf.slice(at, at + 2) === '\r\n' ? 2 : 1;
      if (this.buf.length === at + 1 && this.buf[at] === '\r') { break; }                       // a lone CR at the end: its LF may follow
      this.buf = this.buf.slice(at + cut);
      if (line === '') { this.record(out); } else if (line[0] !== ':' && line.slice(0, 5) === 'data:') { this.data.push(line.slice(line[5] === ' ' ? 6 : 5)); }
    }
    return out;
  }

  /** The stream ended: a last record without its blank line is read. @returns {Object[]} */
  flush() { const out = []; if (this.buf.slice(0, 5) === 'data:') { this.data.push(this.buf.slice(this.buf[5] === ' ' ? 6 : 5)); } this.buf = ''; this.record(out); return out; }
}

/**
 * The topic of a thread's events: agui.<thread> (the thread id as one topic segment).
 * @param {string} threadId
 * @param {string} [prefix='agui']
 * @returns {string}
 */
export function topicOf(threadId, prefix) { return (prefix || AGUI_TOPIC) + '.' + segment(threadId); }

/**
 * An event as a drishti-events message on its thread's topic (kind 'agui'; data is the event; no seq and no stream: nothing to replay).
 * @param {Object} event a checked event
 * @param {{thread: string, id: string, time: number, source: string, prefix: string}} o thread: the thread id (default: the event's threadId); id: a message id
 * @returns {Object} a message
 * @throws {EventError} when the topic or the event is invalid
 */
export function toMessage(event, o) {
  const ok = checkEvent(event);
  if (ok !== true) { throw new EventError('agui.invalid', ok); }
  const thread = (o && o.thread) || event.threadId || 'default', topic = topicOf(thread, o && o.prefix);
  if (!isTopic(topic)) { throw new EventError('topic.invalid', topic); }
  return makeMessage({ id: (o && o.id) || (event.type + ':' + (event.messageId || event.toolCallId || event.runId || event.timestamp || '0')).slice(0, 64), topic: topic, data: event,
    time: (o && o.time) || (typeof event.timestamp === 'number' ? event.timestamp : 0), source: (o && o.source) || 'server', kind: 'agui' });
}

/**
 * The event a message carries, or null when it is not one (another kind, or data that fails checkEvent).
 * @param {Object} message
 * @returns {?Object}
 */
export function fromMessage(message) {
  if (!message || message.kind !== 'agui') { return null; }
  const r = decodeEvent(message.data);
  return r.error || r.event.unknown ? null : r.event;
}

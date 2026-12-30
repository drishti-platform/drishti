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
/* The turn reducer: the state of one agent turn built from AG-UI events. Text per message, tool calls (arguments as they stream, then the result), the steps,
   the run's status, and ONE state object that STATE_SNAPSHOT replaces and STATE_DELTA patches (JSON Patch, applied only to that object: no path reaches anything
   else). What the stream says is PROVISIONAL until the host commits it: commit(stepRef) is called when the journal step lands, and only then does a finished
   message or tool call become committed (and keep the step's reference). After a reconnect, resume(committed) shows the last committed step first (what the
   journal holds), drops every draft, and the live events that follow continue from there; an event for something already committed is ignored. The same events in
   the same order always give the same turn (the fixtures replay to identical states). Pure: no DOM, no timers. */
import { applyPatch, plainCopy, PatchError } from './drishti_agui-patch.js';

/** The limits of one turn (a stream that goes past one is cut and marked, never trusted). */
export const TURN_LIMITS = Object.freeze({ text: 1000000, args: 200000, messages: 2000, toolCalls: 2000, steps: 500, custom: 200, state: 1000000, errors: 50 });

/**
 * @typedef {Object} TurnMessage
 * @property {string} id the message's id
 * @property {string} role assistant, user, system, tool (the agent's word)
 * @property {string} text the words that have arrived
 * @property {boolean} complete TEXT_MESSAGE_END arrived
 * @property {('provisional'|'committed')} state provisional while it streams, committed once the journal holds it
 * @property {?string} stepRef the journal step that committed it
 * @property {boolean} [partial] the start was missed (a resume): the text lacks its beginning until the host commits the whole
 * @property {boolean} [interrupted] the run ended in an error before the message was complete
 * @property {boolean} [truncated] the text was cut at the limit
 */

/**
 * @typedef {Object} TurnToolCall
 * @property {string} id the tool call's id
 * @property {string} name the tool's name
 * @property {?string} messageId the message it belongs to
 * @property {string} args the arguments as text (what arrived so far)
 * @property {*} [argsValue] the arguments read as JSON, when complete and valid
 * @property {boolean} complete TOOL_CALL_END arrived
 * @property {*} [result] the result text
 * @property {('provisional'|'committed')} state provisional while it streams, committed once the journal holds it
 * @property {?string} stepRef the journal step that committed it, or null
 */

/**
 * The state of a turn that is not yet any run.
 * @returns {Object}
 */
function blank() {
  return { threadId: null, runId: null, status: 'idle', result: null, error: null, messages: [], toolCalls: [], steps: [], state: {}, custom: [], stepRef: null,
    stats: { events: 0, invalid: 0, unknown: 0, ignored: 0, raw: 0 }, problems: [] };
}

/**
 * The reducer.
 */
export class TurnReducer {
  /** @param {{limits: Object}} [o] limits: any of TURN_LIMITS to lower or raise */
  constructor(o) {
    this.limits = Object.assign({}, TURN_LIMITS, o && o.limits);
    this.t = blank();
    this.byId = new Map();             // message id -> message
    this.byCall = new Map();           // tool call id -> call
    this.listeners = new Set();
    this.done = new Set();             // ids committed (an event for one is ignored)
  }

  /** Listens to every change. @param {function(Object): void} fn gets {kind, id?, ...} @returns {function(): void} stops it */
  on(fn) { this.listeners.add(fn); return () => this.listeners.delete(fn); }

  /** @private */
  emit(kind, d) { const c = Object.assign({ kind: kind }, d); this.listeners.forEach((f) => f(c)); }

  /** @private a problem in words (kept, at most TURN_LIMITS.errors) */
  problem(text) { this.t.stats.invalid++; if (this.t.problems.length < this.limits.errors) { this.t.problems.push(text); } this.emit('problem', { text: text }); }

  /** The turn now, as plain data (a copy: nothing the caller does to it changes the reducer). @returns {Object} */
  get turn() { return JSON.parse(JSON.stringify(this.t)); }

  /** One message, or null. @param {string} id @returns {?TurnMessage} */
  message(id) { return this.byId.get(id) || null; }

  /** One tool call, or null. @param {string} id @returns {?TurnToolCall} */
  toolCall(id) { return this.byCall.get(id) || null; }

  /** @private a message, made now when the stream did not start it (a resumed turn) */
  ensure(id, role, partial) {
    let m = this.byId.get(id);
    if (m || this.t.messages.length >= this.limits.messages) { return m || null; }
    m = { id: id, role: role || 'assistant', text: '', complete: false, state: 'provisional', stepRef: null };
    if (partial) { m.partial = true; }
    this.t.messages.push(m); this.byId.set(id, m);
    this.emit('message.start', { id: id, role: m.role, partial: !!partial });
    return m;
  }

  /**
   * Applies one event. An event that fails its check, names something already committed, or is of a type the reducer does not read is counted, not applied.
   * @param {Object} e an AG-UI event
   * @returns {boolean} whether it changed the turn
   */
  apply(e) {
    const t = this.t;
    t.stats.events++;
    if (!e || typeof e.type !== 'string') { this.problem('an event with no type'); return false; }
    if (t.status === 'resuming' && /^(TEXT_|TOOL_|STEP_|STATE_)/.test(e.type)) { t.status = 'running'; this.emit('run', { status: 'running' }); }
    switch (e.type) {
      case 'RUN_STARTED':
        if (typeof e.threadId !== 'string' || typeof e.runId !== 'string') { this.problem('RUN_STARTED needs threadId and runId'); return false; }
        t.threadId = e.threadId; t.runId = e.runId; t.status = 'running'; t.error = null; t.result = null;
        this.emit('run', { status: 'running', threadId: e.threadId, runId: e.runId });
        return true;
      case 'RUN_FINISHED':
        this.closeOpen(false);
        t.status = 'finished'; t.result = e.result === undefined ? null : e.result;
        this.emit('run', { status: 'finished' });
        return true;
      case 'RUN_ERROR':
        this.closeOpen(true);
        t.status = 'error'; t.error = { message: String(e.message === undefined ? '' : e.message).slice(0, 2000), code: e.code === undefined ? null : String(e.code).slice(0, 100) };
        this.emit('run', { status: 'error', error: t.error });
        return true;
      case 'STEP_STARTED': case 'STEP_FINISHED': return this.step(e);
      case 'TEXT_MESSAGE_START': {
        if (typeof e.messageId !== 'string' || !e.messageId) { this.problem('TEXT_MESSAGE_START needs messageId'); return false; }
        if (this.done.has(e.messageId)) { t.stats.ignored++; return false; }
        const had = this.byId.get(e.messageId);
        if (had) { had.partial = false; if (typeof e.role === 'string') { had.role = e.role; } return true; }
        return !!this.ensure(e.messageId, typeof e.role === 'string' ? e.role.slice(0, 40) : 'assistant', false);
      }
      case 'TEXT_MESSAGE_CONTENT': case 'TEXT_MESSAGE_CHUNK': {
        if (typeof e.messageId !== 'string' || (e.delta !== undefined && typeof e.delta !== 'string')) { this.problem(e.type + ' needs messageId and a text delta'); return false; }
        if (this.done.has(e.messageId)) { t.stats.ignored++; return false; }
        const m = this.ensure(e.messageId, typeof e.role === 'string' ? e.role.slice(0, 40) : 'assistant', e.type === 'TEXT_MESSAGE_CONTENT');
        if (!m || m.complete || !e.delta) { return false; }
        const room = this.limits.text - m.text.length;
        if (room <= 0) { m.truncated = true; return false; }
        const add = e.delta.length > room ? e.delta.slice(0, room) : e.delta;
        if (add.length < e.delta.length) { m.truncated = true; }
        m.text += add;
        this.emit('message.delta', { id: m.id, delta: add });
        return true;
      }
      case 'TEXT_MESSAGE_END': {
        const m = this.byId.get(e.messageId);
        if (this.done.has(e.messageId)) { t.stats.ignored++; return false; }
        if (!m || m.complete) { return false; }
        m.complete = true;
        this.emit('message.end', { id: m.id });
        return true;
      }
      case 'TOOL_CALL_START': {
        if (typeof e.toolCallId !== 'string' || typeof e.toolCallName !== 'string' || !e.toolCallName) { this.problem('TOOL_CALL_START needs toolCallId and toolCallName'); return false; }
        if (this.done.has(e.toolCallId)) { t.stats.ignored++; return false; }
        if (this.byCall.has(e.toolCallId) || t.toolCalls.length >= this.limits.toolCalls) { return false; }
        const c = { id: e.toolCallId, name: e.toolCallName.slice(0, 200), messageId: typeof e.parentMessageId === 'string' ? e.parentMessageId : null, args: '', complete: false, state: 'provisional', stepRef: null };
        t.toolCalls.push(c); this.byCall.set(c.id, c);
        this.emit('tool.start', { id: c.id, name: c.name });
        return true;
      }
      case 'TOOL_CALL_ARGS': {
        if (this.done.has(e.toolCallId)) { t.stats.ignored++; return false; }
        const c = this.byCall.get(e.toolCallId);
        if (!c || c.complete || typeof e.delta !== 'string' || !e.delta) { return false; }
        const room = this.limits.args - c.args.length;
        if (room <= 0) { c.truncated = true; return false; }
        const add = e.delta.length > room ? e.delta.slice(0, room) : e.delta;
        if (add.length < e.delta.length) { c.truncated = true; }
        c.args += add;
        this.emit('tool.args', { id: c.id, delta: add });
        return true;
      }
      case 'TOOL_CALL_END': {
        if (this.done.has(e.toolCallId)) { t.stats.ignored++; return false; }
        const c = this.byCall.get(e.toolCallId);
        if (!c || c.complete) { return false; }
        c.complete = true;
        if (c.args) { try { c.argsValue = plainCopy(JSON.parse(c.args)); } catch (x) { c.argsValue = undefined; } }
        this.emit('tool.end', { id: c.id });
        return true;
      }
      case 'TOOL_CALL_RESULT': {
        if (this.done.has(e.toolCallId)) { t.stats.ignored++; return false; }
        const c = this.byCall.get(e.toolCallId);
        if (!c) { return false; }
        c.result = typeof e.content === 'string' ? e.content.slice(0, this.limits.args) : e.content === undefined ? null : JSON.stringify(e.content).slice(0, this.limits.args);
        this.emit('tool.result', { id: c.id });
        return true;
      }
      case 'STATE_SNAPSHOT': return this.setState(e.snapshot, 'snapshot');
      case 'STATE_DELTA': {
        try { return this.setState(applyPatch(t.state, e.delta), 'delta'); } catch (x) {
          if (!(x instanceof PatchError)) { throw x; }
          this.problem('a state patch was refused: ' + x.message + (x.index >= 0 ? ' (operation ' + x.index + ')' : ''));
          return false;
        }
      }
      case 'MESSAGES_SNAPSHOT': return this.messagesSnapshot(e.messages);
      case 'CUSTOM':
        if (typeof e.name !== 'string') { this.problem('CUSTOM needs a name'); return false; }
        if (t.custom.length >= this.limits.custom) { t.custom.shift(); }
        try { t.custom.push({ name: e.name.slice(0, 200), value: e.value === undefined ? null : plainCopy(e.value) }); } catch (x) { this.problem('a custom event with a value that is not JSON'); return false; }
        this.emit('custom', { name: e.name });
        return true;
      case 'RAW': t.stats.raw++; return false;
      default: t.stats.unknown++; return false;
    }
  }

  /** @private steps by name: started adds, finished closes */
  step(e) {
    const t = this.t;
    if (typeof e.stepName !== 'string' || !e.stepName) { this.problem(e.type + ' needs stepName'); return false; }
    if (e.type === 'STEP_STARTED') { if (t.steps.length < this.limits.steps) { t.steps.push({ name: e.stepName.slice(0, 200), state: 'running' }); } } else {
      const s = t.steps.slice().reverse().find((x) => x.name === e.stepName && x.state === 'running');
      if (s) { s.state = 'done'; }
    }
    this.emit('step', { name: e.stepName, state: e.type === 'STEP_STARTED' ? 'running' : 'done' });
    return true;
  }

  /** @private the one state object is replaced */
  setState(v, how) {
    let s;
    try { s = plainCopy(v); } catch (x) { this.problem('a state that is not JSON: ' + x.message); return false; }
    if (s === null || typeof s !== 'object' || Array.isArray(s)) { this.problem('the state of a turn is an object'); return false; }
    if (JSON.stringify(s).length > this.limits.state) { this.problem('the state is larger than ' + this.limits.state + ' characters'); return false; }
    this.t.state = s;
    this.emit('state', { how: how });
    return true;
  }

  /** @private the agent's own list of messages replaces the turn's messages, as committed (no journal step names them) */
  messagesSnapshot(list) {
    const t = this.t;
    t.messages = []; t.toolCalls = []; this.byId.clear(); this.byCall.clear();
    (list || []).slice(0, this.limits.messages).forEach((x) => {
      if (!x || typeof x.id !== 'string' || !x.id) { this.problem('a snapshot message with no id'); return; }
      const m = { id: x.id, role: typeof x.role === 'string' ? x.role.slice(0, 40) : 'assistant', text: typeof x.content === 'string' ? x.content.slice(0, this.limits.text) : '', complete: true, state: 'committed', stepRef: null };
      t.messages.push(m); this.byId.set(m.id, m); this.done.add(m.id);
      (Array.isArray(x.toolCalls) ? x.toolCalls : []).forEach((c) => {
        if (!c || typeof c.id !== 'string' || !c.function || typeof c.function.name !== 'string') { return; }
        const args = typeof c.function.arguments === 'string' ? c.function.arguments.slice(0, this.limits.args) : '';
        const k = { id: c.id, name: c.function.name.slice(0, 200), messageId: m.id, args: args, complete: true, state: 'committed', stepRef: null };
        try { if (args) { k.argsValue = plainCopy(JSON.parse(args)); } } catch (y) { k.argsValue = undefined; }
        t.toolCalls.push(k); this.byCall.set(k.id, k); this.done.add(k.id);
      });
    });
    this.emit('messages', {});
    return true;
  }

  /** @private the run ended: what was still being written is complete (finished) or interrupted (an error) */
  closeOpen(failed) {
    this.t.messages.forEach((m) => { if (!m.complete && m.state === 'provisional') { if (failed) { m.interrupted = true; } else { m.complete = true; this.emit('message.end', { id: m.id }); } } });
    this.t.toolCalls.forEach((c) => { if (!c.complete && c.state === 'provisional') { c.complete = true; if (failed) { c.interrupted = true; } } });
    this.t.steps.forEach((s) => { if (s.state === 'running') { s.state = failed ? 'failed' : 'done'; } });
  }

  /**
   * The host's journal step landed: every message and tool call that is complete and still provisional becomes committed and keeps the step's reference.
   * What is still being written stays provisional. The host may give the journal's own text for a message (a resumed one that lacks its beginning).
   * @param {string} stepRef the journal's reference of the step
   * @param {{text: Object<string, string>}} [o] text: {messageId: the committed text}
   * @returns {{messages: string[], toolCalls: string[]}} the ids committed
   */
  commit(stepRef, o) {
    const out = { messages: [], toolCalls: [] }, texts = (o && o.text) || {};
    this.t.stepRef = String(stepRef);
    this.t.messages.forEach((m) => {
      if (m.state !== 'provisional') { return; }
      if (typeof texts[m.id] === 'string') { m.text = texts[m.id]; m.complete = true; m.partial = false; }
      if (!m.complete) { return; }
      m.state = 'committed'; m.stepRef = String(stepRef); this.done.add(m.id); out.messages.push(m.id);
      this.emit('message.commit', { id: m.id, stepRef: m.stepRef });
    });
    this.t.toolCalls.forEach((c) => {
      if (c.state !== 'provisional' || !c.complete) { return; }
      c.state = 'committed'; c.stepRef = String(stepRef); this.done.add(c.id); out.toolCalls.push(c.id);
      this.emit('tool.commit', { id: c.id, stepRef: c.stepRef });
    });
    return out;
  }

  /**
   * After a reconnect: the last committed step first. The turn becomes what the journal holds (messages, tool calls, state), every draft is dropped, and the
   * events that follow continue from there (an event for something committed is ignored; text whose start was missed is marked partial until the host commits it).
   * @param {{messages: Array, toolCalls: Array, state: Object, stepRef: string, threadId: string, runId: string}} committed
   * @returns {void}
   */
  resume(committed) {
    const c = committed || {}, t = blank();
    t.threadId = c.threadId === undefined ? this.t.threadId : c.threadId; t.runId = c.runId === undefined ? this.t.runId : c.runId; t.status = 'resuming'; t.stepRef = c.stepRef === undefined ? null : String(c.stepRef);
    this.byId.clear(); this.byCall.clear(); this.done.clear();
    (c.messages || []).forEach((m) => {
      const x = { id: String(m.id), role: m.role || 'assistant', text: String(m.text || ''), complete: true, state: 'committed', stepRef: m.stepRef === undefined ? t.stepRef : m.stepRef };
      t.messages.push(x); this.byId.set(x.id, x); this.done.add(x.id);
    });
    (c.toolCalls || []).forEach((k) => {
      const x = { id: String(k.id), name: String(k.name || ''), messageId: k.messageId || null, args: String(k.args || ''), complete: true, state: 'committed', stepRef: k.stepRef === undefined ? t.stepRef : k.stepRef };
      if (k.result !== undefined) { x.result = k.result; }
      t.toolCalls.push(x); this.byCall.set(x.id, x); this.done.add(x.id);
    });
    try { t.state = c.state === undefined ? {} : plainCopy(c.state); } catch (x) { t.state = {}; }
    t.stats = this.t.stats;
    this.t = t;
    this.emit('resume', { stepRef: t.stepRef });
  }

  /** Drops every draft (what is provisional); what is committed stays. @returns {string[]} the ids dropped */
  discard() {
    const gone = [];
    this.t.messages = this.t.messages.filter((m) => { if (m.state === 'provisional') { this.byId.delete(m.id); gone.push(m.id); this.emit('message.discard', { id: m.id }); return false; } return true; });
    this.t.toolCalls = this.t.toolCalls.filter((c) => { if (c.state === 'provisional') { this.byCall.delete(c.id); gone.push(c.id); this.emit('tool.discard', { id: c.id }); return false; } return true; });
    return gone;
  }
}

/**
 * Feeds a reducer from drishti-events: every AG-UI message on the pattern is applied (messages of another kind are left alone).
 * @param {Object} events an Events (or ScopedEvents)
 * @param {string} pattern a topic pattern ('agui.>' or one thread's topic)
 * @param {TurnReducer} reducer
 * @param {function(Object): ?Object} fromMessage the codec's fromMessage
 * @returns {function(): void} stops listening
 */
export function feedReducer(events, pattern, reducer, fromMessage) {
  return events.on(pattern, (m) => { const e = fromMessage(m); if (e) { reducer.apply(e); } });
}

/**
 * Feeds the threads component's streaming API (ELM-015) from a reducer: a message that starts opens a stream, its words are appended, the commit of
 * its step commits the stream, a draft that is discarded aborts it, and after a resume the committed messages the component lacks are added.
 * @param {TurnReducer} reducer
 * @param {Object} threads a Threads (stream(), applyTransaction())
 * @param {{thread: string, author: (string|function(Object): string)}} o thread: the thread the messages belong to; author: the name shown (default: the role)
 * @returns {function(): void} stops
 */
export function bindThreads(reducer, threads, o) {
  const open = new Map(), who = (m) => (typeof o.author === 'function' ? o.author(m) : o.author || m.role);
  const begin = (id) => {
    const m = reducer.message(id);
    if (m && !open.has(id)) { const s = threads.stream(id, { author: who(m), role: m.role, thread: o.thread }); open.set(id, s); if (m.text) { s.append(m.text); } }
  };
  return reducer.on((c) => {
    switch (c.kind) {
      case 'message.start': begin(c.id); break;
      case 'message.delta': { begin(c.id); const s = open.get(c.id); if (s) { s.append(c.delta); } break; }
      case 'message.commit': { const s = open.get(c.id), m = reducer.message(c.id); if (s) { s.commit({ body: m ? m.text : undefined }); open.delete(c.id); } break; }
      case 'message.discard': { const s = open.get(c.id); if (s) { s.abort('discarded'); open.delete(c.id); } break; }
      case 'resume': {
        open.forEach((s) => s.abort('resumed')); open.clear();
        const t = reducer.turn;
        if (typeof threads.applyTransaction === 'function') { threads.applyTransaction({ add: t.messages.map((m) => ({ id: m.id, thread: o.thread, author: who(m), role: m.role, at: Date.now(), body: m.text })) }); }
        break;
      }
      default: break;
    }
  });
}

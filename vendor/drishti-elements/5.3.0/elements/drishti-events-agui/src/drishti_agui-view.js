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
/* The turn view: one agent turn drawn from a TurnReducer. The run's status and steps on top; under them, in the order they began, the messages (text as it
   streams, marked Draft until the step commits, then Committed) with their tool calls (name, arguments as they stream, the result); the state object as a
   table of paths and values. Text only: nothing the agent sent is put in the page as markup. Deltas change the text of one node once per frame; a provisional
   word is never in a live region, only the commit of a step, the end of the run and an error are said. Keys: arrows, Home and End walk the items (one Tab
   stop), Enter on a tool call opens it. Tokens only. */
import { h, announce, rovingTabindex, tx } from '../../drishti-kernel/src/drishti_index.js';
import { TurnReducer } from './drishti_agui-turn.js';

/** Every event the turn view emits (on view.events, and as drishti:turn-<kebab-name> on its host). */
export const TURN_EVENTS = Object.freeze(['select']);

/** The words the view says; a host passes `words` to say them its own way. */
export const TURN_WORDS = Object.freeze({ idle: 'Waiting', running: 'Running', finished: 'Finished', error: 'Failed', resuming: 'Resumed from the last committed step',
  provisional: 'Draft', committed: 'Committed', partial: 'The start of this message was not seen', interrupted: 'Interrupted', truncated: 'Cut at the limit', state: 'State', values: 'values',
  get empty() { return tx('Nothing yet'); }, commit: 'A step was committed', finished_say: 'The run finished', failed_say: 'The run failed: {message}', tool: 'Tool', result: 'Result', args: 'Arguments', steps: 'Steps' });

const TONES = { idle: 'muted', running: 'info', finished: 'good', error: 'bad', resuming: 'warn', provisional: 'warn', committed: 'good', running_step: 'info', done: 'good', failed: 'bad' };

/** @private the state object as [path, text] rows, at most max */
export function flatten(v, max) {
  const out = [];
  const walk = (x, path, depth) => {
    if (out.length >= max) { return; }
    if (x !== null && typeof x === 'object' && depth < 6 && (Array.isArray(x) ? x.length : Object.keys(x).length)) {
      Object.keys(x).forEach((k) => walk(x[k], path + '/' + String(k).replace(/~/g, '~0').replace(/\//g, '~1'), depth + 1));
    } else { out.push([path || '/', x === null ? 'null' : typeof x === 'object' ? (Array.isArray(x) ? '[]' : '{}') : String(x)]); }
  };
  walk(v, '', 0);
  return out;
}

/**
 * The options of the turn view.
 * @typedef {Object} TurnOptions
 * @property {TurnReducer} [reducer] the turn to draw (default: a new one, view.reducer)
 * @property {string} [label] the name for a screen reader (default "Agent turn")
 * @property {Object<string, string>} [words] words to say differently
 * @property {number} [maxState=200] the most state values drawn
 * @property {function(function(): void): *} [schedule] how a redraw is deferred (default requestAnimationFrame, else a timer; tests pass a function)
 */

/**
 * One agent turn, drawn.
 */
export class TurnView {
  /**
   * @param {HTMLElement} host
   * @param {TurnOptions} [options]
   */
  constructor(host, options) {
    if (!host || !host.ownerDocument) { throw new Error('the turn view needs an element to fill'); }
    const o = this.o = Object.assign({ label: tx('Agent turn'), maxState: 200 }, options);
    this.host = host; this.doc = host.ownerDocument; this.win = this.doc.defaultView;
    this.words = Object.assign({}, TURN_WORDS, o.words);
    this.reducer = o.reducer || new TurnReducer();
    this.events = { handlers: new Map(), emit: (n, d) => (this.events.handlers.get(n) || []).forEach((f) => f(d)), on: (n, f) => { const l = this.events.handlers.get(n) || []; l.push(f); this.events.handlers.set(n, l); } };
    this.dirty = new Set(); this.full = true; this.pending = false; this.said = '';
    this.build();
    this.off = this.reducer.on((c) => this.changed(c));
    this.redraw();
  }

  /** @private */
  say(key, vars) { let s = this.words[key] || key; Object.keys(vars || {}).forEach((k) => { s = s.replace('{' + k + '}', vars[k]); }); return s; }

  /** @private */
  chip(text, tone, extra) { return h(this.doc, 'span', { cls: 'dag-chip dag-t-' + (tone || 'muted') + (extra ? ' ' + extra : ''), text: text }); }

  /** @private */
  build() {
    const d = this.doc;
    this.host.textContent = '';
    this.root = h(d, 'section', { cls: 'dag', attrs: { 'aria-label': this.o.label } });
    this.head = h(d, 'div', { cls: 'dag-head' });
    this.list = h(d, 'div', { cls: 'dag-items', attrs: { role: 'list', 'aria-label': this.o.label + tx(': messages and tool calls') } });
    this.stateBox = h(d, 'details', { cls: 'dag-state' });
    this.alert = h(d, 'p', { cls: 'dag-error', attrs: { role: 'alert' } });
    this.status = h(d, 'p', { cls: 'dag-status', attrs: { 'aria-live': 'polite' } });
    [this.head, this.list, this.stateBox, this.alert, this.status].forEach((e) => this.root.appendChild(e));
    this.host.appendChild(this.root);
    this.rove = rovingTabindex(this.list, { selector: '.dag-item', orientation: 'vertical' });
    this.list.addEventListener('click', (e) => { const it = e.target.closest ? e.target.closest('.dag-item') : null; if (it) { this.events.emit('select', { id: it.getAttribute('data-id'), kind: it.getAttribute('data-kind') }); } });
  }

  /** @private a change in the reducer: a delta changes one node, anything else draws again */
  changed(c) {
    if (c.kind === 'message.delta' || c.kind === 'tool.args') { this.dirty.add(c.id); } else { this.full = true; }
    if (c.kind === 'message.commit' || c.kind === 'tool.commit') { this.said = this.words.commit; }
    if (c.kind === 'run' && c.status === 'finished') { this.said = this.words.finished_say; }
    if (c.kind === 'run' && c.status === 'error') { this.said = this.say('failed_say', { message: c.error ? c.error.message : '' }); }
    this.schedule();
  }

  /** @private one redraw per frame */
  schedule() {
    if (this.pending || this.gone) { return; }
    this.pending = true;
    const run = () => { this.pending = false; if (!this.gone) { this.flush(); } };
    if (this.o.schedule) { this.o.schedule(run); } else if (this.win && this.win.requestAnimationFrame) { this.win.requestAnimationFrame(run); } else { setTimeout(run, 16); }
  }

  /** Draws what changed now (the view does it once per frame; call it to settle a test). @returns {void} */
  flush() {
    if (this.full) { this.redraw(); } else {
      this.dirty.forEach((id) => {
        const el = this.texts && this.texts.get(id), m = this.reducer.message(id) || this.reducer.toolCall(id);
        if (el && m) { el.textContent = m.args !== undefined && m.name !== undefined ? m.args : m.text; }
      });
    }
    this.dirty.clear(); this.full = false;
    if (this.said) { const s = this.said; this.said = ''; this.status.textContent = s; announce(s, { document: this.doc }); }
  }

  /** @private everything */
  redraw() {
    const d = this.doc, t = this.reducer.t, w = this.words;
    this.root.setAttribute('data-status', t.status);
    this.head.textContent = '';
    this.head.appendChild(this.chip(w[t.status] || t.status, TONES[t.status], 'dag-run'));
    if (t.threadId) { this.head.appendChild(h(d, 'span', { cls: 'dag-ids', text: t.threadId + (t.runId ? ' / ' + t.runId : '') })); }
    if (t.steps.length) {
      const st = h(d, 'span', { cls: 'dag-steps', attrs: { role: 'group', 'aria-label': w.steps } });
      t.steps.forEach((s) => st.appendChild(this.chip(s.name + ' · ' + s.state, s.state === 'done' ? 'good' : s.state === 'failed' ? 'bad' : 'info')));
      this.head.appendChild(st);
    }
    this.list.textContent = ''; this.texts = new Map();
    this.list.setAttribute('aria-busy', String(t.status === 'running'));
    const calls = t.toolCalls.slice(), take = (mid) => { const out = calls.filter((c) => c.messageId === mid); out.forEach((c) => calls.splice(calls.indexOf(c), 1)); return out; };
    t.messages.forEach((m) => { this.list.appendChild(this.messageEl(m)); take(m.id).forEach((c) => this.list.appendChild(this.toolEl(c))); });
    calls.forEach((c) => this.list.appendChild(this.toolEl(c)));
    if (!t.messages.length && !t.toolCalls.length) { this.list.appendChild(h(d, 'p', { cls: 'dag-empty', text: w.empty, attrs: { role: 'listitem' } })); }   // every child of the list is an item, as its messages and tool calls are
    this.rove.refresh();
    const rows = flatten(t.state, this.o.maxState);
    this.stateBox.textContent = '';
    this.stateBox.hidden = rows.length === 0;
    if (rows.length) {
      this.stateBox.appendChild(h(d, 'summary', { text: w.state + ' (' + rows.length + ' ' + w.values + ')' }));
      this.stateBox.appendChild(h(d, 'table', { cls: 'dag-table' }, [h(d, 'caption', { text: w.state }), h(d, 'thead', {}, [h(d, 'tr', {}, [h(d, 'th', { text: tx('Path'), attrs: { scope: 'col' } }), h(d, 'th', { text: tx('Value'), attrs: { scope: 'col' } })])]),
        h(d, 'tbody', {}, rows.map((r) => h(d, 'tr', {}, [h(d, 'th', { text: r[0], attrs: { scope: 'row' } }), h(d, 'td', { text: r[1] })])))]));
    }
    this.alert.textContent = t.error ? t.error.message + (t.error.code ? ' (' + t.error.code + ')' : '') : '';
    this.alert.hidden = !t.error;
  }

  /** @private */
  messageEl(m) {
    const d = this.doc, w = this.words;
    const text = h(d, 'p', { cls: 'dag-text', text: m.text });
    this.texts.set(m.id, text);
    const head = h(d, 'div', { cls: 'dag-mh' }, [h(d, 'span', { cls: 'dag-role', text: m.role }), this.chip(w[m.state], TONES[m.state])]);
    if (m.partial) { head.appendChild(this.chip(w.partial, 'warn')); }
    if (m.interrupted) { head.appendChild(this.chip(w.interrupted, 'bad')); }
    if (m.truncated) { head.appendChild(this.chip(w.truncated, 'warn')); }
    return h(d, 'article', { cls: 'dag-item dag-msg dag-' + m.state, attrs: { role: 'listitem', tabindex: '-1', 'data-id': m.id, 'data-kind': 'message', 'data-state': m.state, 'aria-busy': m.state === 'provisional' && !m.complete ? 'true' : null } }, [head, text]);
  }

  /** @private */
  toolEl(c) {
    const d = this.doc, w = this.words;
    const args = h(d, 'pre', { cls: 'dag-args', text: c.args });
    this.texts.set(c.id, args);
    const kids = [h(d, 'summary', { cls: 'dag-item dag-ts', attrs: { tabindex: '-1', 'data-id': c.id, 'data-kind': 'tool' } }, [h(d, 'span', { cls: 'dag-role', text: w.tool + ': ' + c.name }), this.chip(w[c.state], TONES[c.state]), c.interrupted ? this.chip(w.interrupted, 'bad') : null]),
      h(d, 'p', { cls: 'dag-label', text: w.args }), args];
    if (c.result !== undefined && c.result !== null) { kids.push(h(d, 'p', { cls: 'dag-label', text: w.result }), h(d, 'pre', { cls: 'dag-result', text: String(c.result) })); }
    return h(d, 'details', { cls: 'dag-tool dag-' + c.state, attrs: { role: 'listitem', 'data-id': c.id, 'data-state': c.state } }, kids);
  }

  /** Stops listening and empties the host. @returns {void} */
  destroy() { this.gone = true; if (this.off) { this.off(); } if (this.rove) { this.rove.destroy(); } this.host.textContent = ''; }
}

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
/* Threads, drawn: one section per thread (a heading that opens and closes it, the count) and its messages as articles, only the rows in the
   scroll window made (a long conversation is a spacer above, the window, a spacer below). A message body is the views' inert renderer
   (never markup that acts); a restricted author or body is the one restricted chip. A provisional (streaming) message says "Draft", is
   marked busy and is never in a live region: the screen reader hears "<author> is writing" at most every five seconds and "message
   complete" once. The component posts nothing: a composer is the host's own element in a slot. */
import { h, buttonEl, announce, EventBus, tx } from '../../drishti-kernel/src/drishti_index.js';
import { isMasked, maskChip, maskLabel, maskText } from '../../drishti-values/src/drishti_index.js';
import { DENSITIES } from '../../drishti-visual/src/drishti_index.js';
import { inertContent, inertText, toneClass } from '../../drishti-views-core/src/drishti_index.js';
import { ThreadsModel, THREAD_ROW } from './drishti_threads-model.js';

/** Every event the threads component emits (on threads.on, and as drishti:threads-<kebab-name> on its host). */
export const THREADS_EVENTS = Object.freeze(['select', 'threadOpened', 'streamCommitted', 'streamAborted']);

/** The words the component says; a host passes `words` to say them its own way. */
export const THREADS_WORDS = Object.freeze({ provisional: 'Draft', writing: '{author} is writing', complete: '{author}: message complete', discarded: '{author}: the draft was discarded',
  loaded: 'loaded', messages: 'messages', showAll: 'Show all', table: 'The messages as a table', get empty() { return tx('No messages'); }, restricted: 'Restricted' });

/**
 * The options of the threads component.
 * @typedef {Object} ThreadsOptions
 * @property {import('./drishti_threads-model.js').ThreadMessage[]} messages the messages to show
 * @property {Object<string, {label: string, tone?: string, glyph?: string}>} [states] the host's message states (words are the host's)
 * @property {('plain'|'basic')} [markup='basic'] how a body is read (always inert)
 * @property {(Object<string, number>|function(string): ?number)} [counts] the host's message count per thread; without it a thread shows the messages held and says "loaded"
 * @property {function(string): string} [threadTitle] a thread's title from its value
 * @property {(HTMLElement|function(HTMLElement): void)} [composer] the host's own composer, put under the threads (the component never posts)
 * @property {('all'|'last'|string[])} [open='all'] which threads are open at the start
 * @property {('comfortable'|'compact'|'terminal')} [density='compact'] how tight the messages are
 * @property {number} [height=420] the scroll window's height in pixels
 * @property {number} [bodyMax=2000] characters of a body drawn before "Show all"
 * @property {Object<string, string>} [words] the component's words over THREADS_WORDS
 * @property {string} [label] the name for a screen reader (default "Messages")
 * @property {function(): number} [now] the clock (the announcement's pace)
 */

const say = (words, key, vars) => String(words[key]).replace(/\{(\w+)\}/g, (m, k) => (vars && vars[k] !== undefined ? String(vars[k]) : ''));
const plain = (v, words) => (isMasked(v) ? maskText(v) || words.restricted : v === null || v === undefined ? '' : String(v));

/** The time of a message as text: a string as given, a number as a UTC date and minute. */
function timeText(m) {
  if (typeof m.at === 'string') { return m.at; }
  return Number.isNaN(m.t) ? '' : new Date(m.t).toISOString().replace('T', ' ').slice(0, 16) + ' UTC';
}

/** The threads component. */
export class Threads {
  /**
   * @param {HTMLElement} host the element it fills
   * @param {ThreadsOptions} options
   */
  constructor(host, options) {
    if (!host || !host.ownerDocument) { throw new Error('threads needs an element to fill'); }
    const o = this.o = Object.assign({ height: 420, bodyMax: 2000, label: tx('Messages'), markup: 'basic', now: () => Date.now() }, options);
    this.host = host; this.doc = host.ownerDocument; this.win = this.doc.defaultView;
    this.words = Object.assign({}, THREADS_WORDS, o.words || {});
    this.events = new EventBus();
    this.model = new ThreadsModel({ messages: o.messages, open: o.open, counts: o.counts, threadTitle: o.threadTitle });
    this.density = DENSITIES.indexOf(o.density) >= 0 ? o.density : 'compact';
    this.focusKey = null; this.selected = null; this.expanded = new Set(); this.dirty = new Set(); this.told = -Infinity; this.passes = 0; this.pending = false;
    this.build();
    this.off = this.model.onChange(() => this.schedule());
    this.render();
  }

  /** @private */
  emit(name, detail) {
    this.events.emit(name, detail);
    this.host.dispatchEvent(new this.win.CustomEvent('drishti:threads-' + name.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()), { detail: detail || {}, bubbles: true, composed: true }));
  }

  /**
   * Listens to an event of THREADS_EVENTS.
   * @param {string} name
   * @param {function(Object): void} fn
   * @returns {function(): void} stops listening
   */
  on(name, fn) {
    if (THREADS_EVENTS.indexOf(name) < 0) { throw new Error('threads: no event ' + name + '; the events are ' + THREADS_EVENTS.join(', ')); }
    return this.events.on(name, fn);
  }

  /** @private */
  build() {
    const d = this.doc, o = this.o;
    this.host.textContent = '';
    this.root = h(d, 'div', { cls: 'dv-th', attrs: { 'data-density': this.density } });
    this.root.style.setProperty('--dv-th-h', o.height + 'px');
    this.scroll = h(d, 'div', { cls: 'dv-th-scroll', attrs: { tabindex: '-1', role: 'region', 'aria-label': o.label } });
    this.before = h(d, 'div', { cls: 'dv-th-pad', attrs: { 'aria-hidden': 'true' } });
    this.win_ = h(d, 'div', { cls: 'dv-th-win' });
    this.after = h(d, 'div', { cls: 'dv-th-pad', attrs: { 'aria-hidden': 'true' } });
    this.scroll.append(this.before, this.win_, this.after);
    this.root.appendChild(this.scroll);
    this.slot = null;
    if (o.composer) {
      this.slot = h(d, 'div', { cls: 'dv-th-composer' });
      if (typeof o.composer === 'function') { o.composer(this.slot); } else { this.slot.appendChild(o.composer); }
      this.root.appendChild(this.slot);
    }
    this.status = h(d, 'p', { cls: 'dv-th-status' });
    this.root.appendChild(this.status);
    this.alt = h(d, 'details', { cls: 'dv-th-alt' }, [h(d, 'summary', { text: this.words.table })]);
    this.alt.addEventListener('toggle', () => this.drawAlt());
    this.root.appendChild(this.alt);
    this.host.appendChild(this.root);
    this.scroll.addEventListener('scroll', () => this.render());
    this.scroll.addEventListener('keydown', (e) => this.key(e));
    this.scroll.addEventListener('click', (e) => this.click(e));
  }

  /** @private one render per animation frame however many changes */
  schedule() {
    if (this.pending) { return; }
    this.pending = true;
    const run = () => { this.pending = false; if (!this.gone) { this.render(); } };
    if (this.win && this.win.requestAnimationFrame) { this.win.requestAnimationFrame(run); } else { setTimeout(run, 0); }
  }

  /** @private */
  render() {
    const m = this.model, d = this.doc, items = m.items(), w = m.window(this.scroll.scrollTop || 0, this.o.height);
    const had = this.scroll.contains && this.scroll.contains(d.activeElement) && d.activeElement.getAttribute ? d.activeElement.getAttribute('data-key') : null;
    this.before.style.setProperty('height', w.before + 'px');
    this.after.style.setProperty('height', w.after + 'px');
    this.win_.textContent = '';
    let feed = null, feedId = null;
    for (let i = w.start; i < w.end; i++) {
      const it = items[i];
      if (it.type === 'head') { feed = null; feedId = null; this.win_.appendChild(this.head(it.group)); continue; }
      if (feedId !== it.group.id) {
        feedId = it.group.id;
        feed = h(d, 'div', { cls: 'dv-th-feed', attrs: { role: 'feed', 'aria-label': it.group.title || this.o.label, 'aria-busy': it.group.messages.some((x) => x.provisional) ? 'true' : 'false' } });
        this.win_.appendChild(feed);
      }
      feed.appendChild(this.article(it));
    }
    if (!items.length) { this.win_.appendChild(h(d, 'p', { cls: 'dv-th-empty', text: this.words.empty })); }
    const firstMsg = this.win_.querySelector('[data-key]');
    if (firstMsg && !this.win_.querySelector('[tabindex="0"][data-key]')) { firstMsg.setAttribute('tabindex', '0'); }
    if (had) { const el = this.win_.querySelector('[data-key="' + (this.win.CSS && this.win.CSS.escape ? this.win.CSS.escape(had) : had) + '"]'); if (el) { el.focus({ preventScroll: true }); } }
    this.status.textContent = this.summary();
    this.measure(w);
    if (this.alt.open) { this.drawAlt(); }
  }

  /** @private the measured heights replace the estimates (once or twice per draw, never a loop) */
  measure(w) {
    const nodes = this.win_.querySelectorAll ? this.win_.querySelectorAll('[data-rowkey]') : [];
    let moved = false;
    Array.prototype.forEach.call(nodes, (n) => { const px = n.offsetHeight; if (px > 0 && this.model.setHeight(n.getAttribute('data-rowkey'), px)) { moved = true; } });
    if (moved && this.passes < 2) { this.passes++; this.render(); } else { this.passes = 0; }
  }

  /** @private */
  summary() {
    const g = this.model.groups(), held = this.model.size, w = this.words;
    const hostCounts = g.every((x) => !x.loaded);
    return g.length + ' ' + (g.length === 1 ? 'thread' : 'threads') + ', ' + held + ' ' + w.messages + (hostCounts ? '' : ' ' + w.loaded);
  }

  /** @private */
  head(g) {
    const d = this.doc, w = this.words;
    const btn = buttonEl(d, { cls: 'dv-th-toggle', attrs: { 'aria-expanded': String(g.open), 'data-thread': g.id }, on: { click: () => this.openThread(g.id, !g.open) } }, [h(d, 'span', { cls: 'dv-th-caret', text: g.open ? '▾' : '▸', attrs: { 'aria-hidden': 'true' } }), h(d, 'span', { cls: 'dv-th-title', text: g.title || w.messages })]);
    const count = h(d, 'span', { cls: 'dv-th-count', text: g.count + (g.loaded ? ' ' + w.loaded : '') });
    return h(d, 'h3', { cls: 'dv-th-head', attrs: { 'data-rowkey': 'h:' + g.id } }, [btn, count]);
  }

  /** @private */
  chip(text, tone, extra) { return h(this.doc, 'span', { cls: 'dv-chip ' + (toneClass(tone) || 'dv-t-muted') + (extra ? ' ' + extra : ''), text: text }); }

  /** @private */
  article(it) {
    const d = this.doc, m = it.message, g = it.group, o = this.o, w = this.words;
    const stateDef = m.state ? (o.states && o.states[m.state]) || null : null, stateLabel = stateDef ? (stateDef.label || m.state) : m.state;
    const authorMasked = isMasked(m.author), name = [authorMasked ? maskLabel(m.author) : plain(m.author, w), m.role, timeText(m), stateLabel].filter(Boolean).join(', ');
    const art = h(d, 'article', { cls: 'dv-th-msg' + (m.provisional ? ' dv-thread-provisional' : '') + (this.selected === m.id ? ' is-selected' : ''), attrs: { role: 'article', tabindex: this.focusKey === m.id ? '0' : '-1',
      'aria-posinset': String(it.index + 1), 'aria-setsize': String(g.count), 'aria-label': name, 'aria-busy': m.provisional ? 'true' : null, 'data-key': m.id, 'data-rowkey': m.id } });
    const head = h(d, 'div', { cls: 'dv-th-mh' });
    head.appendChild(authorMasked ? maskChip(d, m.author, { compact: true }) : h(d, 'strong', { cls: 'dv-th-author', text: plain(m.author, w) }));
    if (m.role) { head.appendChild(this.chip(m.role, 'muted', 'dv-th-role')); }
    head.appendChild(h(d, 'time', { cls: 'dv-th-time', text: timeText(m) }));
    if (m.provisional) { head.appendChild(this.chip(w.provisional, 'warn', 'dv-th-draft')); }
    if (m.state) { head.appendChild(this.chip((stateDef && stateDef.glyph ? stateDef.glyph + ' ' : '') + stateLabel, stateDef ? stateDef.tone : 'muted', 'dv-th-state')); }
    m.labels.forEach((l) => head.appendChild(this.chip(plain(l, w), 'muted', 'dv-th-label')));
    art.appendChild(head);
    art.appendChild(this.body(m));
    return art;
  }

  /** @private the message's body: restricted as the chip, a draft as plain words, else the inert renderer (capped, with "Show all") */
  body(m) {
    const d = this.doc, box = h(d, 'div', { cls: 'dv-th-body' }), w = this.words;
    if (isMasked(m.body)) { box.appendChild(maskChip(d, m.body)); return box; }
    if (m.provisional) { box.appendChild(h(d, 'p', { cls: 'dv-inert-plain' }, inertText(d, String(m.body || '')))); return box; }
    const all = this.expanded.has(m.id), r = inertContent(d, m.body, { markup: this.o.markup === 'plain' ? 'plain' : 'basic', max: all ? 20000 : this.o.bodyMax });
    box.appendChild(r.nodes);
    if (r.truncated && !all) { box.appendChild(buttonEl(d, { cls: 'dv-th-more', text: w.showAll, attrs: { 'data-more': m.id }, on: { click: () => { this.expanded.add(m.id); this.measureReset(); this.render(); } } })); }
    return box;
  }

  /** @private */
  measureReset() { this.model.heights.clear(); if (this.model.cache) { this.model.cache.offsets = null; } }

  /** @private */
  click(e) {
    const art = e.target.closest ? e.target.closest('[data-key]') : null;
    if (art && !(e.target.closest && e.target.closest('button'))) { this.select(art.getAttribute('data-key')); }
  }

  /**
   * Selects a message (emits select with its link).
   * @param {?string} id
   * @returns {void}
   */
  select(id) {
    const m = id === null ? null : this.model.get(id);
    this.selected = m ? m.id : null; this.focusKey = this.selected;
    this.render();
    if (m) { this.emit('select', { id: m.id, message: m.raw, link: m.link }); }
  }

  /**
   * Opens or closes a thread.
   * @param {string} id @param {boolean} open
   * @returns {void}
   */
  openThread(id, open) { this.model.setOpen(id, open); this.render(); this.emit('threadOpened', { id: String(id), open: open !== false }); }

  /**
   * Adds, replaces and removes messages.
   * @param {{add?: Object[], update?: Object[], remove?: string[]}} t
   * @returns {void}
   */
  applyTransaction(t) { this.model.applyTransaction(t); }

  /** @private the keys: J/K or Down/Up between messages, Enter selects, [ and ] between threads */
  key(e) {
    if (e.ctrlKey || e.metaKey || e.altKey) { return; }
    const art = e.target.closest ? e.target.closest('[data-key]') : null, k = e.key;
    const thread = e.target.closest ? e.target.closest('.dv-th-head') : null;
    if (k === '[' || k === ']') { e.preventDefault(); this.moveThread(art || thread, k === ']' ? 1 : -1); return; }
    if (!art) { return; }
    if (k === 'j' || k === 'ArrowDown') { e.preventDefault(); this.moveMessage(art.getAttribute('data-key'), 1); } else if (k === 'k' || k === 'ArrowUp') { e.preventDefault(); this.moveMessage(art.getAttribute('data-key'), -1); } else if (k === 'Enter' && e.target === art) { e.preventDefault(); this.select(art.getAttribute('data-key')); }
  }

  /** @private */
  moveMessage(key, step) {
    const items = this.model.items(), at = items.findIndex((x) => x.key === key);
    for (let i = at + step; i >= 0 && i < items.length; i += step) { if (items[i].type === 'message') { this.reveal(items[i].key); return; } }
  }

  /** @private */
  moveThread(from, step) {
    const items = this.model.items(), key = from && from.getAttribute ? from.getAttribute('data-key') || from.getAttribute('data-rowkey') : null, at = items.findIndex((x) => x.key === key);
    const heads = items.map((x, i) => (x.type === 'head' ? i : -1)).filter((i) => i >= 0);
    let own = at < 0 ? -1 : items[at].type === 'head' ? heads.indexOf(at) : heads.indexOf(heads.filter((i) => i < at).pop());
    own = Math.max(0, Math.min(heads.length - 1, own + step));
    if (heads.length) { this.reveal(items[heads[own]].key); }
  }

  /** @private scrolls a row into the window and puts the focus on it */
  reveal(key) {
    const m = this.model, top = m.topOf(key), h0 = this.o.height;
    if (top < 0) { return; }
    this.focusKey = key.indexOf('h:') === 0 ? this.focusKey : key;
    const st = this.scroll.scrollTop || 0, row = m.heights.get(key) || THREAD_ROW[key.indexOf('h:') === 0 ? 'head' : 'message'];
    if (top < st) { this.scroll.scrollTop = top; } else if (top + row > st + h0) { this.scroll.scrollTop = top + row - h0; }
    this.render();
    const sel = key.indexOf('h:') === 0 ? '[data-rowkey="' + key + '"] button' : '[data-key="' + key + '"]';
    const el = this.win_.querySelector(sel);
    if (el) { el.setAttribute('tabindex', '0'); el.focus({ preventScroll: true }); }
  }

  /**
   * A provisional message that is being written (a streamed answer): words are added with append, it becomes a normal message with
   * commit, or disappears with abort. It is never in a live region.
   * @param {string} id
   * @param {{author: *, role?: string, thread?: string, at?: *}} meta
   * @returns {{id: string, append: function(string): void, commit: function(Object=): void, abort: function(string=): void}}
   */
  stream(id, meta) {
    const self = this, key = String(id);
    this.model.begin(key, meta || {});
    let live = true, name = key;
    const author = () => { const m = self.model.get(name); return m ? plain(m.author, self.words) : ''; };
    return {
      id: key,
      append(words) {
        if (!live || !self.model.append(name, words)) { return; }
        self.dirty.add(name); self.flush();
        const t = self.o.now();
        if (t - self.told >= 5000) { self.told = t; announce(say(self.words, 'writing', { author: author() }), { document: self.doc }); }
      },
      commit(o) {
        if (!live) { return; }
        const who = author();
        live = false;
        if (self.model.commit(name, o)) { name = o && o.ref !== undefined ? String(o.ref) : name; self.measureReset(); announce(say(self.words, 'complete', { author: who }), { document: self.doc }); self.emit('streamCommitted', { id: name }); }
      },
      abort(reason) {
        if (!live) { return; }
        const who = author();
        live = false;
        if (self.model.abort(name)) { announce(say(self.words, 'discarded', { author: who }), { document: self.doc }); self.emit('streamAborted', { id: name, reason: reason || '' }); }
      }
    };
  }

  /** @private appended words reach the drawn draft once per animation frame */
  flush() {
    if (this.flushing) { return; }
    this.flushing = true;
    const run = () => {
      this.flushing = false;
      if (this.gone) { return; }
      this.dirty.forEach((id) => {
        const el = this.win_.querySelector('[data-key="' + id + '"] .dv-th-body'), m = this.model.get(id);
        if (el && m) { el.textContent = ''; el.appendChild(h(this.doc, 'p', { cls: 'dv-inert-plain' }, inertText(this.doc, String(m.body)))); }
      });
      this.dirty.clear();
    };
    if (this.win && this.win.requestAnimationFrame) { this.win.requestAnimationFrame(run); } else { setTimeout(run, 0); }
  }

  /** @private the table alternative: every message, made when opened */
  drawAlt() {
    const d = this.doc, old = this.alt.querySelector('table');
    if (old) { old.remove(); }
    if (!this.alt.open) { return; }
    const cols = ['Thread', 'Time', 'Author', 'Role', 'State', 'Message'];
    const rows = this.model.table().map((r) => h(d, 'tr', {}, r.map((c) => h(d, 'td', { text: c === null ? this.words.restricted : c }))));
    this.alt.appendChild(h(d, 'table', { cls: 'dv-th-table' }, [h(d, 'thead', {}, [h(d, 'tr', {}, cols.map((c) => h(d, 'th', { text: c, attrs: { scope: 'col' } })))]), h(d, 'tbody', {}, rows)]));
  }

  /** Removes the component's drawing and stops it. @returns {void} */
  destroy() { this.gone = true; if (this.off) { this.off(); } this.host.textContent = ''; }
}

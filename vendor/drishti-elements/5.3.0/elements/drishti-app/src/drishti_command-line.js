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
/* The command line: one input a person types a mnemonic into ("VAR desk-7", then Enter, the GO key) or free words into. The host registers
   its mnemonics ({word, arg, title, go}) and may suggest more as the person types (a search of its own); the line keeps the words last run.
   An ARIA combobox (an input that owns a listbox, aria-activedescendant on the active option) with a text status for a screen reader.
   Colours and spacing are css/drishti_shell.css (tokens only). The line names no mnemonic and no search of its own. */
import { h, buttonEl, tx } from '../../drishti-kernel/src/drishti_index.js';
import { announce } from '../../drishti-kernel/src/drishti_index.js';

/**
 * @typedef {Object} Mnemonic
 * @property {string} word the short word typed first ("VAR"); letters and digits, any case
 * @property {(string|{name: string, required: boolean})} [arg] the argument it takes: its name ("desk"), or {name, required}
 * @property {string} title what it does, in words ("Open the VaR of a desk")
 * @property {function(string, Object): *} go does it; given the argument text ('' when none) and {mnemonic, text}
 */

/**
 * @typedef {Object} Suggestion
 * @property {string} title
 * @property {string} [detail]
 * @property {function(): *} go
 */

let seq = 0;
const WORD = /^[A-Za-z0-9][A-Za-z0-9_.-]*$/;

/**
 * Splits what was typed into its first word and the rest.
 * @param {string} text
 * @returns {{word: string, arg: string}}
 */
export function parseCommandLine(text) {
  const t = String(text || '').trim(), i = t.search(/\s/);
  return i < 0 ? { word: t, arg: '' } : { word: t.slice(0, i), arg: t.slice(i + 1).trim() };
}

/** The command line. */
export class CommandLine {
  /**
   * @param {Document} doc
   * @param {Object} [o]
   * @param {Mnemonic[]} [o.mnemonics] registered at once
   * @param {function(string): (Promise<Suggestion[]>|Suggestion[])} [o.suggest] the host's own suggestions for the text now (a search)
   * @param {function(string): *} [o.fallback] what Enter does with words that are no mnemonic and no suggestion was chosen
   * @param {string[]} [o.history] words run before, newest first
   * @param {number} [o.historyLimit=20]
   * @param {function(string[]): void} [o.onHistory] told when the history changes (a host that keeps it)
   * @param {number} [o.limit=8] suggestions shown
   * @param {string} [o.label='Command line'] the input's name for a screen reader
   * @param {string} [o.placeholder='Type a command'] 
   * @param {string} [o.goLabel='Go'] the GO button's words
   * @param {string} [o.unknown] the words for an unknown mnemonic with no fallback (a function of the word is allowed)
   */
  constructor(doc, o) {
    this.doc = doc;
    this.o = Object.assign({ historyLimit: 20, limit: 8, label: tx('Command line'), placeholder: tx('Type a command'), goLabel: tx('Go') }, o);
    this.words = new Map();
    this.hist = (this.o.history || []).slice(0, this.o.historyLimit);
    this.shown = [];
    this.active = -1;
    this.token = 0;
    this.id = 'drishti-cmdline-' + (++seq);
    this.input = h(doc, 'input', { cls: 'drishti-cmdline-input', attrs: { type: 'text', role: 'combobox', 'aria-expanded': 'false', 'aria-controls': this.id + '-list',
      'aria-autocomplete': 'list', 'aria-label': this.o.label, placeholder: this.o.placeholder, autocomplete: 'off', spellcheck: 'false', enterkeyhint: 'go' },
      on: { input: () => this.refresh(), keydown: (e) => this.key(e), focus: () => this.refresh(), blur: () => this.close() } });
    this.list = h(doc, 'ul', { cls: 'drishti-cmdline-list', attrs: { role: 'listbox', id: this.id + '-list', 'aria-label': this.o.label + ' suggestions', hidden: '' } });
    this.status = h(doc, 'span', { cls: 'drishti-cmdline-status', attrs: { role: 'status', 'aria-live': 'polite' } });
    this.go = buttonEl(doc, { cls: 'drishti-cmdline-go', text: this.o.goLabel, attrs: { type: 'button' },
      on: { mousedown: (e) => e.preventDefault(), click: () => this.submit() } });
    this.el = h(doc, 'div', { cls: 'drishti-cmdline', attrs: { role: 'search', 'aria-label': this.o.label } }, [this.input, this.go, this.list, this.status]);
    (this.o.mnemonics || []).forEach((m) => this.register(m));
  }

  /**
   * Registers a mnemonic; the function returned takes it off.
   * @param {Mnemonic} m
   * @returns {function(): void}
   * @throws {Error} when the word is not letters and digits, the word is taken, or there is no go
   */
  register(m) {
    if (!m || !WORD.test(String(m.word || ''))) { throw new Error('commandLine: a mnemonic needs a word of letters and digits'); }
    if (typeof m.go !== 'function') { throw new Error('commandLine: the mnemonic ' + m.word + ' needs go'); }
    const key = m.word.toUpperCase();
    if (this.words.has(key)) { throw new Error('commandLine: the mnemonic ' + m.word + ' is registered already (as ' + this.words.get(key).word + ')'); }
    const rec = Object.assign({}, m, { arg: typeof m.arg === 'string' ? { name: m.arg, required: false } : m.arg || null });
    this.words.set(key, rec);
    return () => { if (this.words.get(key) === rec) { this.words.delete(key); } };
  }

  /**
   * The mnemonics, by word.
   * @returns {Array<{word: string, arg: ?{name: string, required: boolean}, title: string}>}
   */
  mnemonics() { return Array.from(this.words.values()).map((m) => ({ word: m.word, arg: m.arg, title: m.title })).sort((a, b) => a.word.localeCompare(b.word)); }

  /**
   * The words run before, newest first.
   * @returns {string[]}
   */
  history() { return this.hist.slice(); }

  /**
   * Puts the focus in the line.
   * @returns {void}
   */
  focus() { this.input.focus(); }

  /**
   * Runs what was typed (the GO key): a mnemonic with its argument, else the host's fallback.
   * @param {string} [text] default: the input's text
   * @returns {Promise<{ok: boolean, kind: string, message: ?string}>} kind: mnemonic, suggestion, fallback, unknown, missing
   */
  run(text) {
    const t = String(text === undefined ? this.input.value : text).trim();
    if (!t) { return Promise.resolve({ ok: false, kind: 'empty', message: null }); }
    const p = parseCommandLine(t), m = this.words.get(p.word.toUpperCase());
    if (m) {
      if (m.arg && m.arg.required && !p.arg) { return this.say('missing', m.word.toUpperCase() + tx(' needs ') + m.arg.name + ': ' + m.word.toUpperCase() + ' <' + m.arg.name + '>'); }
      return this.done(t, 'mnemonic', () => m.go(p.arg, { mnemonic: m.word, text: t }));
    }
    if (this.o.fallback) { return this.done(t, 'fallback', () => this.o.fallback(t)); }
    return this.say('unknown', typeof this.o.unknown === 'function' ? this.o.unknown(p.word) : this.o.unknown || (tx('No command ') + p.word.toUpperCase() + '.'));
  }

  /** @private */
  say(kind, message) {
    this.status.textContent = message;
    this.input.setAttribute('aria-invalid', 'true');
    return Promise.resolve({ ok: false, kind: kind, message: message });
  }

  /** @private */
  done(text, kind, fn) {
    this.input.removeAttribute('aria-invalid');
    this.status.textContent = '';
    this.hist = [text].concat(this.hist.filter((x) => x !== text)).slice(0, this.o.historyLimit);
    if (this.o.onHistory) { this.o.onHistory(this.hist.slice()); }
    this.input.value = '';
    this.close();
    return Promise.resolve().then(fn).then(() => ({ ok: true, kind: kind, message: null }));
  }

  /** @private the GO key and the button */
  submit() {
    const s = this.shown[this.active];
    if (s && this.input.getAttribute('aria-activedescendant')) { return this.choose(s); }
    return this.run();
  }

  /** @private */
  choose(s) {
    if (s.history) { this.input.value = s.history; this.refresh(); return this.run(s.history); }
    if (s.mnemonic) {
      const m = s.mnemonic;
      if (m.arg) { this.input.value = m.word.toUpperCase() + ' '; this.refresh(); this.input.focus(); return Promise.resolve({ ok: false, kind: 'arg', message: null }); }
      return this.run(m.word);
    }
    return this.done(this.input.value.trim() || s.title, 'suggestion', () => s.go());
  }

  /** @private builds the list for the text now */
  refresh() {
    const t = this.input.value, p = parseCommandLine(t), me = ++this.token;
    this.input.removeAttribute('aria-invalid');
    this.status.textContent = '';
    let rows = [];
    if (!t.trim()) { rows = this.hist.slice(0, this.o.limit).map((x) => ({ title: x, detail: 'Recent', history: x })); }
    else if (!/\s/.test(t.trim()) || !this.words.has(p.word.toUpperCase())) {
      const w = p.word.toUpperCase();
      rows = Array.from(this.words.values()).filter((m) => m.word.toUpperCase().indexOf(w) === 0).sort((a, b) => a.word.length - b.word.length || a.word.localeCompare(b.word))
        .slice(0, this.o.limit).map((m) => ({ title: m.word.toUpperCase() + (m.arg ? ' <' + m.arg.name + '>' : ''), detail: m.title, mnemonic: m }));
    } else {
      const m = this.words.get(p.word.toUpperCase());
      rows = [{ title: m.word.toUpperCase() + (m.arg ? ' ' + (p.arg || '<' + m.arg.name + '>') : ''), detail: m.title, mnemonic: Object.assign({}, m, { arg: null }) }];
    }
    this.render(rows);
    if (this.o.suggest && t.trim()) {
      Promise.resolve(this.o.suggest(t)).then((more) => {
        if (me !== this.token || !Array.isArray(more)) { return; }
        this.render(rows.concat(more.slice(0, this.o.limit)));
      }, () => {});
    }
  }

  /** @private */
  render(rows) {
    const doc = this.doc;
    this.shown = rows.slice(0, this.o.limit * 2);
    while (this.list.firstChild) { this.list.removeChild(this.list.firstChild); }
    this.shown.forEach((s, i) => {
      this.list.appendChild(h(doc, 'li', { cls: 'drishti-cmdline-item', attrs: { role: 'option', id: this.id + '-o' + i, 'aria-selected': 'false' },
        on: { mousedown: (e) => e.preventDefault(), click: () => this.choose(s) } },
        [h(doc, 'span', { cls: 'drishti-cmdline-title', text: s.title }), s.detail ? h(doc, 'span', { cls: 'drishti-cmdline-detail', text: s.detail }) : null]));
    });
    this.active = -1;
    this.input.removeAttribute('aria-activedescendant');
    const open = this.shown.length > 0 && this.doc.activeElement === this.input;
    this.list.hidden = !open;
    this.input.setAttribute('aria-expanded', open ? 'true' : 'false');
    if (open) { announce(this.shown.length + (this.shown.length === 1 ? ' suggestion' : ' suggestions'), { document: doc }); }
  }

  /** @private */
  close() {
    this.list.hidden = true;
    this.input.setAttribute('aria-expanded', 'false');
    this.input.removeAttribute('aria-activedescendant');
    this.active = -1;
  }

  /** @private makes row i the active one */
  mark(i) {
    const items = this.list.querySelectorAll('[role="option"]');
    if (!items.length) { return; }
    this.active = (i + items.length) % items.length;
    items.forEach((el, k) => { el.setAttribute('aria-selected', k === this.active ? 'true' : 'false'); });
    this.input.setAttribute('aria-activedescendant', items[this.active].id);
  }

  /** @private */
  key(e) {
    const k = e.key;
    if (k === 'ArrowDown') { e.preventDefault(); if (this.list.hidden) { this.refresh(); } this.mark(this.active + 1); }
    else if (k === 'ArrowUp') { e.preventDefault(); this.mark(this.active < 0 ? -1 : this.active - 1); }
    else if (k === 'Enter') { e.preventDefault(); this.submit(); }
    else if (k === 'Escape') { if (!this.list.hidden) { e.preventDefault(); this.close(); } else if (this.input.value) { e.preventDefault(); this.input.value = ''; this.refresh(); } }
    else if (k === 'Tab' && !this.list.hidden) {
      const s = this.shown[this.active >= 0 ? this.active : 0];
      if (s && s.mnemonic) { e.preventDefault(); this.input.value = s.mnemonic.word.toUpperCase() + ' '; this.refresh(); }
    }
  }

  /**
   * Takes the line out of the page.
   * @returns {void}
   */
  destroy() { this.token++; this.el.remove(); }
}

/**
 * A new command line.
 * @param {Document} doc
 * @param {Object} [o] see CommandLine
 * @returns {CommandLine}
 */
export function commandLine(doc, o) { return new CommandLine(doc, o); }

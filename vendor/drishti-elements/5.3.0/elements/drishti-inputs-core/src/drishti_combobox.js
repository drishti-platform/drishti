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
/* The combobox: a field whose options come as a person types, from a list or from a server. TypeAhead is its model (tested in Node):
   a search waits until typing pauses (debounce), needs a few characters (minChars), aborts the request it replaces (AbortSignal), keeps
   recent answers (a cache by query), and drops an answer that comes back after a newer one was asked. The drawn combobox follows the
   ARIA combobox pattern: the arrows move through the list, Enter picks, Escape closes (and, pressed again, clears), Tab keeps the pick.
   With allowFree, typed text that is not an option is a value of its own. With an `input` of the page's own, the combobox draws its list
   under that field (wrapped in place, its listeners and value kept); `suggest` makes it a type-ahead only: the field's text stays the
   page's (never put back or cleared), a pick is a change with its option, and Enter or Escape with the list closed reach the page. */
import { announce, tx } from '../../drishti-kernel/src/drishti_index.js';
import { InputBase, Listbox, Popover, normalizeOptions, searchOptions, uid } from './drishti_inputs-dom.js';

/**
 * Options from a source as a person types: debounced, cached, aborted and in order.
 */
export class TypeAhead {
  /**
   * @param {{source: (Array|function(string, AbortSignal): Promise<Array>), debounceMs: number, minChars: number, cacheSize: number,
   *   onResult: function({query: string, options: Array, error: ?Error, loading: boolean}): void}} o debounceMs default 200 (0 for a list);
   *   minChars default 1 (0 for a list); cacheSize default 50 queries
   */
  constructor(o) {
    const local = Array.isArray(o.source);
    this.o = Object.assign({ debounceMs: local ? 0 : 200, minChars: local ? 0 : 1, cacheSize: 50 }, Object.fromEntries(Object.entries(o).filter((kv) => kv[1] !== undefined)));   // an option left out keeps its default
    this.list = local ? normalizeOptions(o.source) : null;
    this.cache = new Map();
    this.timer = 0;
    this.ctrl = null;
    this.seq = 0;
    this.asked = 0;
  }

  /**
   * Asks for the options of a query (after the debounce); the answer goes to onResult.
   * @param {string} q
   * @returns {void}
   */
  query(q) {
    clearTimeout(this.timer);
    const query = String(q || '');
    const id = ++this.seq;
    if (this.list) { this.o.onResult({ query: query, options: searchOptions(this.list, query), error: null, loading: false }); return; }
    if (query.trim().length < this.o.minChars) { this.abort(); this.o.onResult({ query: query, options: [], error: null, loading: false, short: true }); return; }
    if (this.cache.has(query)) { this.abort(); const opts = this.cache.get(query); this.cache.delete(query); this.cache.set(query, opts); this.o.onResult({ query: query, options: opts, error: null, loading: false }); return; }
    this.o.onResult({ query: query, options: null, error: null, loading: true });
    this.timer = setTimeout(() => this.run(query, id), this.o.debounceMs);
  }

  /** @private */
  run(query, id) {
    this.abort();
    const ctrl = this.ctrl = typeof AbortController === 'function' ? new AbortController() : null;
    this.asked++;
    Promise.resolve().then(() => this.o.source(query, ctrl ? ctrl.signal : undefined)).then((res) => {
      if (id !== this.seq) { return; }
      const opts = normalizeOptions(res || []);
      this.cache.set(query, opts);
      while (this.cache.size > this.o.cacheSize) { this.cache.delete(this.cache.keys().next().value); }
      this.o.onResult({ query: query, options: opts, error: null, loading: false });
    }, (err) => {
      if (id !== this.seq || (err && (err.name === 'AbortError' || err.aborted))) { return; }
      this.o.onResult({ query: query, options: [], error: err instanceof Error ? err : new Error(String(err)), loading: false });
    });
  }

  /**
   * Aborts the request in flight.
   * @returns {void}
   */
  abort() { if (this.ctrl) { this.ctrl.abort(); this.ctrl = null; } }

  /**
   * Stops: no answer is given after this.
   * @returns {void}
   */
  cancel() { clearTimeout(this.timer); this.seq++; this.abort(); }
}

/**
 * @typedef {Object} ComboboxOptions
 * @property {(Array<(string|number|import('./drishti_inputs-dom.js').ChoiceOption)>|function(string, AbortSignal): Promise<Array>)} source the options, or a server search: (text, signal) to options
 * @property {({value: (string|number|boolean), label: string}|'')} [value] the option picked at the start, as {value, label}
 * @property {number} [debounceMs=200] how long typing must pause before a server search is asked, in milliseconds
 * @property {number} [minChars=1] the fewest characters typed before the search is asked
 * @property {number} [cacheSize=50] recent answers kept by query (0: every search asks again)
 * @property {boolean} [allowFree=false] typed text that is not an option is a value of its own
 * @property {string} [label] the field's accessible name
 * @property {string} [placeholder] the words shown while the field is empty
 * @property {function(Object, HTMLElement): void} [renderOption] draws an option's content
 * @property {HTMLInputElement} [input] a field of the page to use (wrapped in place) instead of a new one
 * @property {boolean} [suggest=false] suggestions only: the field's text is the page's; Enter and Escape with the list closed are not taken
 */

/**
 * A combobox with type-ahead. Events: change {value, option}, search {query}, error {error}.
 */
export class Combobox extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {ComboboxOptions} options
   */
  constructor(host, options) {
    super(host, options, 'di-combobox');
    const o = this.o;
    this.value = o.value ? { value: o.value.value, label: String(o.value.label !== undefined ? o.value.label : o.value.value) } : null;
    this.list = new Listbox(this.doc, { label: o.label || tx('Suggestions'), render: o.renderOption, onPick: (it) => this.pick(it) });
    this.pop = new Popover(this.doc, { cls: 'di-combo-pop', role: 'presentation', theme: host, onClose: () => { this.input.setAttribute('aria-expanded', 'false'); this.input.removeAttribute('aria-activedescendant'); this.input.removeAttribute('aria-controls'); } });
    this.status = this.el('div', { cls: 'di-combo-status', attrs: { role: 'status', 'aria-live': 'polite' } });
    this.panel = this.el('div', { cls: 'di-combo-panel' }, [this.list.el, this.status]);
    if (o.input) {
      this.input = o.input;
      const a = { role: 'combobox', 'aria-expanded': 'false', 'aria-autocomplete': 'list', autocomplete: 'off', spellcheck: 'false' };
      Object.keys(a).forEach((k) => this.input.setAttribute(k, a[k]));
      if (!this.input.id) { this.input.id = uid('combo'); }
      if (!this.input.getAttribute('aria-label') && !(this.input.labels && this.input.labels.length)) { this.input.setAttribute('aria-label', o.label || tx('Search')); }
      this.input.removeAttribute('aria-controls');
      this.control = this.input;
      if (!host.contains(this.input)) { this.input.insertAdjacentElement('beforebegin', host); host.appendChild(this.input); }
    } else {
      this.input = this.el('input', { cls: 'di-field', attrs: { type: 'text', role: 'combobox', 'aria-expanded': 'false', 'aria-autocomplete': 'list',
        'aria-label': o.label || tx('Search'), placeholder: o.placeholder || tx('Type to search'), autocomplete: 'off', spellcheck: 'false', id: uid('combo') } });
      this.control = this.el('div', { cls: 'di-control' }, [this.input]);
      host.appendChild(this.control);
    }
    this.ta = new TypeAhead({ source: o.source, debounceMs: o.debounceMs, minChars: o.minChars, cacheSize: o.cacheSize, onResult: (r) => this.result(r) });
    this.input.addEventListener('input', () => { this.emit('search', { query: this.input.value }); this.ta.query(this.input.value); });
    this.input.addEventListener('focus', () => { if (Array.isArray(o.source)) { this.ta.query(this.input.value === (this.value && this.value.label) ? '' : this.input.value); } });
    this.input.addEventListener('keydown', (e) => this.onKey(e));
    this.input.addEventListener('blur', () => { this.ta.cancel(); if (!o.suggest) { this.settle(); } this.pop.close(); });
    if (!o.suggest) { this.show(); }
  }

  /** @private */
  show() { if (!this.o.suggest) { this.input.value = this.value ? this.value.label : ''; } }

  /**
   * Whether the list is open.
   * @returns {boolean}
   */
  isOpen() { return this.pop.isOpen(); }

  /**
   * Closes the list.
   * @returns {void}
   */
  close() { this.ta.cancel(); this.pop.close(); }

  /** @private an answer of the type-ahead */
  result(r) {
    if (this.doc.activeElement !== this.input) { return; }
    if (r.loading) { this.status.textContent = tx('Searching…'); this.host.classList.add('di-busy'); this.openPanel(); return; }
    this.host.classList.remove('di-busy');
    if (r.error) { this.status.textContent = tx('The search failed: {error}', { error: r.error.message }); this.list.render([], () => false, { empty: ' ' }); this.emit('error', { error: r.error }); this.openPanel(); return; }
    if (r.short) { this.pop.close(); this.status.textContent = ''; return; }
    this.list.render(r.options, (it) => !!this.value && it.value === this.value.value, { empty: r.query ? 'Nothing matches "' + r.query + '"' : 'Nothing to pick' });
    this.list.setActive(r.options.length ? 0 : -1, this.input);
    this.status.textContent = r.options.length ? r.options.length + (r.options.length === 1 ? ' suggestion' : ' suggestions') : '';
    this.openPanel();
  }

  /** @private */
  openPanel() { if (!this.pop.isOpen()) { this.pop.open(this.control, this.panel, { focus: false }); this.input.setAttribute('aria-controls', this.list.id); this.input.setAttribute('aria-expanded', 'true'); } else { this.pop.place(); } }

  /** @private */
  onKey(e) {
    if (e.key === 'ArrowDown' && !this.pop.isOpen()) { e.preventDefault(); this.ta.query(this.input.value); return; }
    if (e.key === 'Escape') {
      if (this.pop.isOpen()) { e.preventDefault(); e.stopPropagation(); this.ta.cancel(); this.pop.close(); return; }
      if (this.o.suggest) { return; }
      if (this.input.value) { e.preventDefault(); this.input.value = ''; this.setValue(null, true); }
      return;
    }
    if (this.pop.isOpen() && this.list.key(e, this.input)) { return; }
    if (e.key === 'Tab' && this.o.suggest && this.pop.isOpen() && this.list.active >= 0 && this.input.value.trim()) { this.pick(this.list.items[this.list.active]); return; }
    if (e.key === 'Enter' && !this.o.suggest) { e.preventDefault(); this.settle(); }
  }

  /** @private the field's text kept as a value (allowFree), or put back as the value's label */
  settle() {
    const t = this.input.value.trim();
    if (this.value && t === this.value.label) { return; }
    if (!t) { if (this.value) { this.setValue(null, true); } return; }
    if (this.o.allowFree) { this.setValue({ value: t, label: t }, true); return; }
    this.show();
  }

  /**
   * Picks an option.
   * @param {{value: *, label: string}} it
   * @returns {void}
   */
  pick(it) {
    this.ta.cancel();
    this.setValue({ value: it.value, label: it.label }, true, it);
    this.pop.close();
    this.input.focus();
  }

  /**
   * The value ({value, label}) or null.
   * @returns {?{value: *, label: string}}
   */
  getValue() { return this.value ? Object.assign({}, this.value) : null; }

  /**
   * Sets the value.
   * @param {?{value: *, label: string}} v
   * @param {boolean} [emit]
   * @param {Object} [option] the option picked (passed on in change)
   * @returns {void}
   */
  setValue(v, emit, option) {
    const before = this.value ? this.value.value : null;
    this.value = v ? { value: v.value, label: String(v.label !== undefined ? v.label : v.value) } : null;
    this.show();
    if (emit && (this.value ? this.value.value : null) !== before) { announce(this.value ? this.value.label + ' picked' : 'Cleared'); this.emit('change', { value: this.getValue(), option: option || null }); }
  }

  /**
   * Puts the keyboard focus in the field.
   * @returns {void}
   */
  focus() { this.input.focus(); }

  /**
   * Stops the type-ahead and takes the combobox out.
   * @returns {void}
   */
  destroy() { this.ta.cancel(); super.destroy(); }
}

/**
 * A text field that searches as the reader types and offers matches.
 * @element drishti-combobox
 * @bind value change value
 * @fires drishti:change {{ value: {value: (string|number|boolean), label: string} | null, option: import('./drishti_inputs-dom.js').ChoiceOption | null }} An option was picked or the field was cleared.
 * @fires drishti:search {{ query: string }} The reader typed; detail.query is the text.
 * @fires drishti:error {{ error: Error }} The search failed.
 * @attr label The field's name, shown and read aloud.
 * @attr placeholder Words shown while the field is empty.
 * @attr value The value picked when the element joins the page.
 * @prop disabled Reads the `disabled` option; setting it has no effect on this element (it has no switch for it).
 * @prop value The picked option's value, or null; setting it picks without an event.
 */

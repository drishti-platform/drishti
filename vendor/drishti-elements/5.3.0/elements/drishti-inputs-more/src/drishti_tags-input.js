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
/* A tags input: free words kept as a list of tags, each a list item with its remove button, and a text field after them. Enter, a comma or
   a semicolon adds what is typed; a paste of several (separated by commas, semicolons or new lines) adds each; a duplicate, a tag past the
   most allowed or one the page's check refuses is said in words and not added. Backspace in an empty field moves to the last tag's remove
   button; on a remove button the arrows move between tags, Delete or Backspace removes the tag and the focus goes to its neighbour.
   Suggestions, when given, open under the field as a listbox (the combobox pattern: the arrows move, Enter picks). Every addition and
   removal is announced. */
import { tx, announce, buttonEl } from '../../drishti-kernel/src/drishti_index.js';
import { InputBase, Popover, Listbox, uid, normalizeOptions, searchOptions } from '../../drishti-inputs-core/src/drishti_index.js';
import { splitTags, addTags } from './drishti_more-model.js';

/**
 * @typedef {Object} TagsInputOptions
 * @property {string} [label] what the tags are, for a screen reader ("Tags")
 * @property {string[]} [value] the starting tags
 * @property {Array<(string|{value: string, label: string, detail: string})>} [suggestions] words offered as the person types (any word may
 *   still be added unless only is set)
 * @property {boolean} [only=false] only the suggestions may be added
 * @property {number} [max] the most tags
 * @property {boolean} [unique=true] a tag that is already there (in any case) is refused
 * @property {function(string): ?string} [check] a reason in words to refuse a tag, or nothing to accept it
 * @property {string} [pattern] a regular expression every tag must match (a check of its own, said as "Not allowed: <tag>")
 * @property {string[]} [separators] what ends a tag as it is typed or pasted (default comma, semicolon and a new line)
 * @property {string} [placeholder] the words shown in the empty text field
 * @property {string} [help] what the tags are for, said after the field's name
 * @property {boolean} [required=false] no tags is not valid
 * @property {boolean} [disabled=false] the field and the tags' remove buttons are off
 * @property {boolean} [readOnly=false] the tags are shown, none added or removed
 */

/**
 * A tags input. Events: change {value, added, removed}, invalid {text, reason}.
 */
export class TagsInput extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {TagsInputOptions} options
   */
  constructor(host, options) {
    super(host, options, 'di-tags');
    const o = this.o;
    if (o.max !== undefined && o.max !== null && o.max !== '') { o.max = Number(o.max); } else { delete o.max; }
    this.tags = [];
    const id = uid('tags');
    this.listEl = this.el('ul', { cls: 'di-tags-list', attrs: { role: 'list', 'aria-label': o.label || tx('Tags') } });
    this.input = this.el('input', { cls: 'di-field di-tags-field', attrs: { type: 'text', id: id, autocomplete: 'off', spellcheck: 'false',
      'aria-label': tx('Add to {label}', { label: o.label || tx('Tags') }), placeholder: o.placeholder || tx('Add a tag'), 'aria-required': o.required ? 'true' : null,
      'aria-description': (o.help ? o.help + '. ' : '') + tx('Enter or a comma adds; Backspace goes to the tags'), 'aria-describedby': id + '-msg' } });
    this.box = this.el('div', { cls: 'di-control di-tags-control' }, [this.listEl, this.input]);
    this.msg = this.el('div', { cls: 'di-msg', attrs: { id: id + '-msg', 'aria-live': 'polite' } });
    host.append(this.box, this.msg);
    this.box.addEventListener('click', (e) => { if (e.target === this.box || e.target === this.listEl) { this.input.focus(); } });
    this.input.addEventListener('keydown', (e) => this.onKey(e));
    this.input.addEventListener('input', () => this.onInput());
    this.input.addEventListener('paste', (e) => this.onPaste(e));
    this.input.addEventListener('blur', () => { if (this.pop) { this.pop.close(); } if (this.input.value.trim() && !this.o.only) { this.add(this.input.value); } });
    if (o.suggestions) {
      this.options = normalizeOptions(o.suggestions);
      this.list = new Listbox(this.doc, { label: tx('Suggestions'), onPick: (it) => { this.add(String(it.value)); this.input.focus(); } });
      this.pop = new Popover(this.doc, { cls: 'di-combo-pop', role: 'presentation', theme: host, onClose: () => { this.input.setAttribute('aria-expanded', 'false'); this.input.removeAttribute('aria-activedescendant'); this.input.removeAttribute('aria-controls'); } });
      Object.entries({ role: 'combobox', 'aria-autocomplete': 'list', 'aria-expanded': 'false' }).forEach(([k, v]) => this.input.setAttribute(k, v));
    }
    this.setValue(Array.isArray(o.value) ? o.value : typeof o.value === 'string' ? splitTags(o.value, o.separators) : []);
    this.setReadOnly(!!o.readOnly);
    this.setDisabled(!!o.disabled);
  }

  /** @private the tags drawn: each a list item with its words and a remove button */
  paint() {
    this.listEl.textContent = '';
    const off = this.o.disabled || this.o.readOnly;
    this.tags.forEach((t, i) => {
      const x = buttonEl(this.doc, { cls: 'di-tag-x', text: '×', data: { i: String(i) }, attrs: { type: 'button', tabindex: '-1', 'aria-label': tx('Remove {name}', { name: t }), title: tx('Remove {name}', { name: t }), disabled: off || null } });
      x.addEventListener('click', () => this.remove(i, true));
      x.addEventListener('keydown', (e) => this.onTagKey(e, i));
      this.listEl.appendChild(this.el('li', { cls: 'di-tag' }, [this.el('span', { cls: 'di-tag-label', text: t }), x]));
    });
    this.listEl.hidden = !this.tags.length;
    this.input.hidden = !!this.o.readOnly;
    this.host.classList.toggle('di-tags-full', typeof this.o.max === 'number' && this.tags.length >= this.o.max);
  }

  /** @private the remove button of a tag, focused */
  focusTag(i) {
    const xs = this.listEl.querySelectorAll('.di-tag-x');
    if (!xs.length || i < 0) { this.input.focus(); return; }
    const x = xs[Math.min(i, xs.length - 1)];
    Array.prototype.forEach.call(xs, (b) => { b.tabIndex = b === x ? 0 : -1; });
    x.focus();
  }

  /** @private */
  onKey(e) {
    if (this.pop && this.pop.isOpen() && this.list.key(e, this.input)) { return; }
    const seps = this.o.separators || [',', ';'];
    if (e.key === 'Enter' || (e.key.length === 1 && seps.includes(e.key))) {
      if (this.input.value.trim()) { e.preventDefault(); this.add(this.input.value); }
      else if (e.key !== 'Enter') { e.preventDefault(); }
      return;
    }
    if (e.key === 'Escape' && this.pop && this.pop.isOpen()) { e.preventDefault(); e.stopPropagation(); this.pop.close(); return; }
    if ((e.key === 'Backspace' || (e.key === 'ArrowLeft' && this.input.selectionStart === 0)) && !this.input.value && this.tags.length) { e.preventDefault(); this.focusTag(this.tags.length - 1); }
    if (e.key === 'ArrowDown' && this.pop && !this.pop.isOpen()) { e.preventDefault(); this.suggest(); }
  }

  /** @private a key on a tag's remove button */
  onTagKey(e, i) {
    const n = this.tags.length;
    if (e.key === 'ArrowLeft' || e.key === 'ArrowUp') { e.preventDefault(); this.focusTag(Math.max(0, i - 1)); }
    else if (e.key === 'ArrowRight' || e.key === 'ArrowDown') { e.preventDefault(); if (i + 1 >= n) { this.input.focus(); } else { this.focusTag(i + 1); } }
    else if (e.key === 'Home') { e.preventDefault(); this.focusTag(0); }
    else if (e.key === 'End') { e.preventDefault(); this.input.focus(); }
    else if (e.key === 'Delete' || e.key === 'Backspace') { e.preventDefault(); this.remove(i, true); if (this.tags.length) { this.focusTag(e.key === 'Backspace' ? Math.max(0, i - 1) : i); } else { this.input.focus(); } }
  }

  /** @private */
  onInput() {
    const v = this.input.value, seps = this.o.separators || [',', ';', '\n'];
    if (seps.some((s) => v.includes(s))) { this.add(v); return; }
    if (this.pop) { this.suggest(); }
  }

  /** @private a paste of several tags adds each */
  onPaste(e) {
    const text = e.clipboardData ? e.clipboardData.getData('text') : '';
    if (!text || splitTags(text, this.o.separators).length < 2) { return; }
    e.preventDefault();
    this.add(this.input.value + ',' + text);
  }

  /** @private the suggestions that match the field, under it */
  suggest() {
    const have = new Set(this.tags.map((t) => t.toLowerCase()));
    const items = searchOptions(this.options.filter((it) => !have.has(String(it.value).toLowerCase())), this.input.value.trim());
    if (!items.length && !this.input.value.trim()) { this.pop.close(); return; }
    this.list.render(items, () => false, { empty: tx('No suggestion') });
    this.list.setActive(items.length ? 0 : -1, this.input);
    if (!this.pop.isOpen()) { this.pop.open(this.box, this.list.el, { focus: false }); this.input.setAttribute('aria-controls', this.list.id); this.input.setAttribute('aria-expanded', 'true'); } else { this.pop.place(); }
  }

  /** @private the page's check, the pattern and only-the-suggestions, as one check */
  check(t) {
    const o = this.o;
    if (o.only && this.options && !this.options.some((it) => String(it.value).toLowerCase() === t.toLowerCase())) { return tx('Not one of the suggestions: {tag}', { tag: t }); }
    if (o.pattern && !new RegExp('^(?:' + o.pattern + ')$').test(t)) { return tx('Not allowed: {tag}', { tag: t }); }
    return o.check ? o.check(t) : null;
  }

  /**
   * Adds the tags in a text (split at the separators), by the rules; what is refused is said in words. With a change event when any was added.
   * @param {string} text
   * @returns {string[]} the tags added
   */
  add(text) {
    if (this.o.disabled || this.o.readOnly) { return []; }
    const r = addTags(this.tags, splitTags(text, this.o.separators), { max: this.o.max, unique: this.o.unique !== false, check: (t) => this.check(t) });
    this.input.value = '';
    if (this.pop) { this.pop.close(); }
    const why = r.refused.map((x) => (x.why === 'duplicate' ? tx('{tag} is already there', { tag: x.tag }) : x.why === 'max' ? tx('At most {max} tags', { max: this.o.max }) : x.why));
    if (why.length) { this.fail(text, why.join('. ')); } else { this.clearMsg(); }
    if (r.added.length) {
      this.tags = r.tags;
      this.paint();
      announce(tx('Added {tags}', { tags: r.added.join(', ') }), { document: this.doc });
      this.emit('change', { value: this.getValue(), added: r.added, removed: [] });
    }
    return r.added;
  }

  /**
   * Removes the tag at an index.
   * @param {number} i
   * @param {boolean} [emit] tell the page (a change event)
   * @returns {void}
   */
  remove(i, emit) {
    if (i < 0 || i >= this.tags.length || this.o.disabled || this.o.readOnly) { return; }
    const [gone] = this.tags.splice(i, 1);
    this.paint();
    this.clearMsg();
    announce(tx('Removed {name}', { name: gone }), { document: this.doc });
    if (emit) { this.emit('change', { value: this.getValue(), added: [], removed: [gone] }); }
  }

  /** @private */
  fail(text, reason) { this.msg.textContent = reason; this.host.classList.add('di-invalid'); this.emit('invalid', { text: text, reason: reason }); }

  /** @private */
  clearMsg() { this.msg.textContent = ''; this.host.classList.remove('di-invalid'); }

  /**
   * The tags.
   * @returns {string[]}
   */
  getValue() { return this.tags.slice(); }

  /**
   * Sets the tags (duplicates dropped, the rules not asked), without an event.
   * @param {(string[]|string)} v a list, or a text split at the separators
   * @returns {void}
   */
  setValue(v) {
    const list = Array.isArray(v) ? v.map(String) : splitTags(v || '', this.o.separators);
    this.tags = addTags([], list, { unique: this.o.unique !== false }).tags;
    this.clearMsg();
    this.paint();
  }

  /**
   * The value as a surrounding form submits it: one entry per tag under the element's name, or null when there is none.
   * @returns {?FormData}
   */
  formValue() {
    if (!this.tags.length || typeof this.win.FormData !== 'function') { return null; }
    const f = new this.win.FormData(), name = this.host.getAttribute('name') || 'tags';
    this.tags.forEach((t) => f.append(name, t));
    return f;
  }

  /**
   * Why the value is not valid, for a surrounding form, or null when it is.
   * @returns {?{flags: Object<string, boolean>, message: string, anchor: HTMLElement}}
   */
  validity() { return this.o.required && !this.tags.length ? { flags: { valueMissing: true }, message: tx('Add at least one tag'), anchor: this.input } : null; }

  /**
   * Turns the input off for use, or back on.
   * @param {boolean} off
   * @returns {void}
   */
  setDisabled(off) { this.o.disabled = !!off; this.input.disabled = !!off; this.host.classList.toggle('di-disabled', !!off); this.paint(); }

  /**
   * Makes the tags read-only (shown, none added or removed), or editable again.
   * @param {boolean} on
   * @returns {void}
   */
  setReadOnly(on) { this.o.readOnly = !!on; this.host.classList.toggle('di-readonly', !!on); this.paint(); }

  /**
   * Moves the focus to the text field.
   * @returns {void}
   */
  focus() { this.input.focus(); }
}

/**
 * Free words kept as a list of tags.
 * @element drishti-tags
 * @bind value change value
 * @fires drishti:change {{ value: string[], added: string[], removed: string[] }} Tags were added or removed; detail.value is the list as it now stands.
 * @fires drishti:invalid {{ text: string, reason: string }} A tag was refused (a duplicate, past the most, or not matching); detail.reason says why.
 * @prop disabled Turns the field and the remove buttons off and on; reads true while they are off.
 */

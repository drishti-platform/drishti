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
/* A number input with a stepper (the spin button pattern): a text field with role spinbutton and its value, bounds and words for a screen
   reader; Up and Down move a step, Page Up and Page Down a big step, Home and End go to the bounds; minus and plus buttons beside it for the
   pointer (out of the tab order, the keys do the same). What a person types is read as drishti-values reads any typed number (1,250.5,
   1.5m, 300k, (2,000), 12.5%) when they leave the field or press Enter, kept within the bounds and on the step, and written back formatted. */
import { tx, buttonEl } from '../../drishti-kernel/src/drishti_index.js';
import { formatNumber, parseNumberText } from '../../drishti-values/src/drishti_index.js';
import { InputBase, uid } from '../../drishti-inputs-core/src/drishti_index.js';
import { fitNumber, stepNumber, decimalsOf } from './drishti_more-model.js';

/**
 * @typedef {Object} NumberInputOptions
 * @property {string} [label] what the number is, for a screen reader ("Notional")
 * @property {?number} [value] the starting value; null or none leaves the field empty
 * @property {number} [min] the smallest value
 * @property {number} [max] the largest value
 * @property {number} [step=1] one press of Up or Down, or of a button; a typed value is put on the step (counted from min)
 * @property {number} [bigStep] one press of Page Up or Page Down (default ten steps)
 * @property {number} [decimals] decimals shown (default: the step's)
 * @property {boolean} [grouping=true] commas every three digits when the field is not being typed in
 * @property {string} [prefix] before the digits ("$")
 * @property {string} [suffix] after the digits (" bp", "%")
 * @property {string} [locale] a BCP 47 locale for the decimal and group marks of what is typed and shown
 * @property {string} [placeholder] the words shown while the field is empty
 * @property {string} [help] what the field is for, said after its name (aria-description)
 * @property {boolean} [required=false] an empty field is not valid
 * @property {boolean} [disabled=false] the field and its buttons are off
 * @property {boolean} [readOnly=false] shown, focusable, not changed
 * @property {boolean} [buttons=true] the minus and plus buttons
 */

/**
 * A number input with a stepper. Events: change {value}, invalid {text, reason}.
 */
export class NumberInput extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {NumberInputOptions} options
   */
  constructor(host, options) {
    super(host, options, 'di-number');
    const o = this.o;
    ['min', 'max', 'step', 'bigStep', 'decimals'].forEach((k) => { if (o[k] !== undefined && o[k] !== null && o[k] !== '') { o[k] = Number(o[k]); } else { delete o[k]; } });
    if (!(o.step > 0)) { o.step = 1; }
    this.decimals = typeof o.decimals === 'number' ? o.decimals : Math.max(decimalsOf(o.step), decimalsOf(o.min || 0));
    const id = uid('num');
    this.input = this.el('input', { cls: 'di-field di-number-field', attrs: { type: 'text', role: 'spinbutton', id: id, inputmode: this.decimals ? 'decimal' : 'numeric',
      autocomplete: 'off', spellcheck: 'false', 'aria-label': o.label || tx('Number'), 'aria-description': o.help || null, placeholder: o.placeholder || null,
      'aria-required': o.required ? 'true' : null, 'aria-describedby': id + '-msg', 'aria-valuemin': o.min, 'aria-valuemax': o.max } });
    this.control = this.el('div', { cls: 'di-control di-number-control' });
    if (o.buttons !== false) {
      const btn = (cls, text, label, n) => buttonEl(this.doc, { cls: 'di-icon-btn di-number-step ' + cls, text: text,
        attrs: { type: 'button', tabindex: '-1', 'aria-label': label, title: label }, on: { click: () => { this.step(n); this.input.focus(); } } });
      this.down = btn('di-number-down', '−', tx('Decrease'), -1);
      this.up = btn('di-number-up', '+', tx('Increase'), 1);
      this.control.append(this.down, this.input, this.up);
    } else { this.control.append(this.input); }
    this.msg = this.el('div', { cls: 'di-msg', attrs: { id: id + '-msg', 'aria-live': 'polite' } });
    host.append(this.control, this.msg);
    this.input.addEventListener('keydown', (e) => this.onKey(e));
    this.input.addEventListener('focus', () => { if (!this.o.readOnly) { this.input.value = this.editText(); } });
    this.input.addEventListener('blur', () => this.settle());
    this.value = null;
    const start = o.value === undefined || o.value === null || o.value === '' ? null : parseNumberText(String(o.value), o.locale);
    this.setValue(start);
    this.setReadOnly(!!o.readOnly);
    this.setDisabled(!!o.disabled);
  }

  /** @private the bounds and step as the model takes them */
  rules() { return { min: this.o.min, max: this.o.max, step: this.o.step }; }

  /** @private the value written for reading (grouping, prefix, suffix) */
  shownText() {
    const o = this.o;
    if (this.value === null) { return ''; }
    return formatNumber(this.value, { decimals: this.decimals, grouping: o.grouping !== false, prefix: o.prefix || '', suffix: o.suffix || '', locale: o.locale });
  }

  /** @private the value written for changing (no grouping, no prefix or suffix) */
  editText() {
    if (this.value === null) { return ''; }
    return formatNumber(this.value, { decimals: this.decimals, grouping: false, locale: this.o.locale });
  }

  /** @private draws the value: the field (unless it is being typed in) and the spin button's state */
  paint() {
    const typing = this.doc.activeElement === this.input && !this.o.readOnly;
    this.input.value = typing ? this.editText() : this.shownText();
    if (this.value === null) { this.input.removeAttribute('aria-valuenow'); this.input.removeAttribute('aria-valuetext'); }
    else { this.input.setAttribute('aria-valuenow', String(this.value)); this.input.setAttribute('aria-valuetext', this.shownText()); }
    const o = this.o, off = !!o.disabled || !!o.readOnly;
    if (this.down) { this.down.disabled = off || (typeof o.min === 'number' && this.value !== null && this.value <= o.min); }
    if (this.up) { this.up.disabled = off || (typeof o.max === 'number' && this.value !== null && this.value >= o.max); }
  }

  /** @private */
  onKey(e) {
    if (this.o.disabled || this.o.readOnly) { return; }
    const o = this.o, big = o.bigStep ? Math.max(1, Math.round(o.bigStep / o.step)) : 10;
    if (e.key === 'ArrowUp') { e.preventDefault(); this.step(1); }
    else if (e.key === 'ArrowDown') { e.preventDefault(); this.step(-1); }
    else if (e.key === 'PageUp') { e.preventDefault(); this.step(big); }
    else if (e.key === 'PageDown') { e.preventDefault(); this.step(-big); }
    else if (e.key === 'Home' && typeof o.min === 'number') { e.preventDefault(); this.commit(o.min); }
    else if (e.key === 'End' && typeof o.max === 'number') { e.preventDefault(); this.commit(o.max); }
    else if (e.key === 'Enter' && this.input.value !== this.editText()) { e.preventDefault(); this.settle(); }   // Enter that reads typed text is the field's own (as the tags input's): the surrounding form is not submitted with it; Enter on a kept value submits as a native field's does
    else if (e.key === 'Escape' && this.input.value !== this.editText()) { e.preventDefault(); this.clearMsg(); this.paint(); }
  }

  /** @private a typed text read when the person leaves the field or presses Enter */
  settle() {
    if (this.o.readOnly) { return; }
    const text = this.input.value.trim();
    if (!text) {
      if (this.o.required) { this.fail(text, tx('A number is required')); return; }
      this.clearMsg(); this.commit(null); return;
    }
    let bare = text;
    const pre = (this.o.prefix || '').trim(), suf = (this.o.suffix || '').trim();
    if (pre && bare.startsWith(pre)) { bare = bare.slice(pre.length); }
    if (suf && bare.endsWith(suf)) { bare = bare.slice(0, -suf.length); }
    const n = parseNumberText(bare, this.o.locale);
    if (n === null) { this.fail(text, tx('Not a number: write 1250.5, 1.5m or (2,000)')); return; }
    const o = this.o;
    if (typeof o.min === 'number' && n < o.min) { this.fail(text, tx('The smallest is {min}', { min: formatNumber(o.min, { decimals: this.decimals }) })); return; }
    if (typeof o.max === 'number' && n > o.max) { this.fail(text, tx('The largest is {max}', { max: formatNumber(o.max, { decimals: this.decimals }) })); return; }
    this.clearMsg();
    this.commit(n);
  }

  /** @private keeps a value (fitted) and tells the page when it changed */
  commit(n) {
    const before = this.value;
    this.setValue(n);
    if (this.value !== before) { this.emit('change', { value: this.value }); }
  }

  /**
   * Moves the value a count of steps (as Up, Down, Page Up and Page Down do), with a change event.
   * @param {number} count steps (negative: down)
   * @returns {void}
   */
  step(count) {
    if (this.o.disabled || this.o.readOnly) { return; }
    this.clearMsg();
    this.commit(stepNumber(this.value, count, this.rules()));
  }

  /** @private */
  fail(text, reason) {
    this.input.setAttribute('aria-invalid', 'true');
    this.msg.textContent = reason;
    this.host.classList.add('di-invalid');
    this.reason = reason;
    this.emit('invalid', { text: text, reason: reason });
  }

  /** @private */
  clearMsg() { this.input.removeAttribute('aria-invalid'); this.msg.textContent = ''; this.host.classList.remove('di-invalid'); this.reason = ''; }

  /**
   * The value, or null when the field is empty.
   * @returns {?number}
   */
  getValue() { return this.value; }

  /**
   * Sets the value (kept within the bounds and on the step), without an event.
   * @param {?(number|string)} v a number, a text that reads as one, or null to empty the field
   * @returns {void}
   */
  setValue(v) {
    const n = v === null || v === undefined || v === '' ? null : typeof v === 'number' ? v : parseNumberText(String(v), this.o.locale);
    this.value = n === null ? null : fitNumber(n, this.rules());
    this.paint();
  }

  /**
   * The value as a surrounding form submits it: the plain number, or null when empty.
   * @returns {?string}
   */
  formValue() { return this.value === null ? null : String(this.value); }

  /**
   * Why the value is not valid, for a surrounding form, or null when it is.
   * @returns {?{flags: Object<string, boolean>, message: string, anchor: HTMLElement}}
   */
  validity() {
    if (this.reason) { return { flags: { badInput: true }, message: this.reason, anchor: this.input }; }
    if (this.o.required && this.value === null) { return { flags: { valueMissing: true }, message: tx('A number is required'), anchor: this.input }; }
    return null;
  }

  /**
   * Turns the input off for use, or back on.
   * @param {boolean} off
   * @returns {void}
   */
  setDisabled(off) {
    this.o.disabled = !!off;
    this.input.disabled = !!off;
    this.host.classList.toggle('di-disabled', !!off);
    this.paint();
  }

  /**
   * Makes the input read-only (shown and focusable, not changed), or editable again.
   * @param {boolean} on
   * @returns {void}
   */
  setReadOnly(on) {
    this.o.readOnly = !!on;
    this.input.readOnly = !!on;
    this.input.setAttribute('aria-readonly', on ? 'true' : 'false');
    this.paint();
  }

  /**
   * Moves the focus to the field.
   * @returns {void}
   */
  focus() { this.input.focus(); }
}

/**
 * A number typed or stepped, kept within its bounds and on its step.
 * @element drishti-number
 * @bind value change value
 * @fires drishti:change {{ value: number | null }} The number changed by typing, a key or a button; null when the field was emptied.
 * @fires drishti:invalid {{ text: string, reason: string }} What was typed is not a number, is out of bounds, or is missing though required.
 * @prop disabled Turns the field and its buttons off and on; reads true while they are off.
 */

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
/* A text input with a mask: a fixed shape such as an account number, a phone number or a code (9 a digit, A a letter, * either; any other
   character a fixed mark, \ before a slot character makes it one). As a person types or pastes, the characters that fit are kept, the
   fixed marks are put in for them and the caret stays after the same character; Backspace over a fixed mark removes the character before
   it (the characters after a removed one move up a slot; in a mask of letters and digits, one that no longer fits is dropped). The field is a plain text box (role textbox), the shape is said as its description, and an incomplete value is named in words when
   the person leaves the field. */
import { tx } from '../../drishti-kernel/src/drishti_index.js';
import { InputBase, uid } from '../../drishti-inputs-core/src/drishti_index.js';
import { applyMask, caretAfter, keptBefore, maskPlaceholder, parseMask } from './drishti_more-model.js';

/**
 * @typedef {Object} MaskedInputOptions
 * @property {string} mask the shape: 9 a digit, A a letter, * a letter or a digit, any other character fixed ("AA-999999", "(999) 999-9999")
 * @property {string} [label] what the field holds, for a screen reader ("Account")
 * @property {string} [value] the starting value (the characters alone, or the masked text)
 * @property {('text'|'raw')} [valueAs='text'] what getValue and a surrounding form give: the masked text, or the characters alone
 * @property {boolean} [upper=false] letters kept in capitals
 * @property {string} [placeholder] default: the mask with _ for each slot
 * @property {string} [help] what the field is for, said after its name; the shape is said after it
 * @property {boolean} [required=false] an empty field is not valid
 * @property {boolean} [disabled=false] the field is off and left out of the tab order
 * @property {boolean} [readOnly=false] shown and focusable, not edited
 */

/**
 * A text input with a mask. Events: input {value, raw, complete} as it is typed, change {value, raw, complete} when it is left, invalid {text, reason}.
 */
export class MaskedInput extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {MaskedInputOptions} options
   */
  constructor(host, options) {
    super(host, options, 'di-masked');
    const o = this.o;
    o.mask = String(o.mask || '');
    const id = uid('mask'), shape = maskPlaceholder(o.mask);
    this.slots = parseMask(o.mask).filter((p) => p.slot).length;
    this.input = this.el('input', { cls: 'di-field di-masked-field', attrs: { type: 'text', id: id, autocomplete: 'off', spellcheck: 'false',
      inputmode: /^[^A*]*$/.test(o.mask.replace(/\\./g, '')) ? 'numeric' : null, maxlength: String(o.mask.replace(/\\(.)/g, '$1').length),
      'aria-label': o.label || tx('Text'), placeholder: o.placeholder || shape, 'aria-required': o.required ? 'true' : null,
      'aria-description': (o.help ? o.help + '. ' : '') + tx('Shape: {shape}', { shape: shape }), 'aria-describedby': id + '-msg' } });
    this.msg = this.el('div', { cls: 'di-msg', attrs: { id: id + '-msg', 'aria-live': 'polite' } });
    host.append(this.el('div', { cls: 'di-control di-masked-control' }, [this.input]), this.msg);
    this.state = applyMask(o.mask, '', o);
    this.committed = '';
    this.input.addEventListener('input', () => this.onInput());
    this.input.addEventListener('keydown', (e) => this.onKey(e));
    this.input.addEventListener('blur', () => this.settle());
    this.setValue(o.value === undefined || o.value === null ? '' : String(o.value));
    this.setReadOnly(!!o.readOnly);
    this.setDisabled(!!o.disabled);
  }

  /** @private the field's text laid over the mask again, the caret after the same character */
  onInput() {
    const el = this.input, at = el.selectionStart === null ? el.value.length : el.selectionStart;
    const kept = keptBefore(this.o.mask, el.value, at);
    this.state = applyMask(this.o.mask, el.value, this.o);
    el.value = this.state.text;
    this.place(caretAfter(this.o.mask, Math.min(kept, this.state.raw.length)));
    if (this.state.complete) { this.clearMsg(); }
    this.emit('input', { value: this.getValue(), raw: this.state.raw, complete: this.state.complete });
  }

  /** @private Backspace just after fixed marks removes the character before them */
  onKey(e) {
    const el = this.input;
    if (e.key === 'Enter') { this.settle(); return; }
    if (e.key !== 'Backspace' || el.selectionStart !== el.selectionEnd || this.o.readOnly || this.o.disabled) { return; }
    const at = el.selectionStart, parts = parseMask(this.o.mask);
    if (!at || !parts[at - 1] || parts[at - 1].slot) { return; }
    const kept = keptBefore(this.o.mask, el.value, at);
    if (!kept) { return; }
    e.preventDefault();
    const raw = this.state.raw.slice(0, kept - 1) + this.state.raw.slice(kept);
    this.state = applyMask(this.o.mask, raw, this.o);
    el.value = this.state.text;
    this.place(caretAfter(this.o.mask, kept - 1));
    this.emit('input', { value: this.getValue(), raw: this.state.raw, complete: this.state.complete });
  }

  /** @private */
  place(at) { if (this.doc.activeElement === this.input && this.input.setSelectionRange) { this.input.setSelectionRange(at, at); } }

  /** @private the value kept when the person leaves the field or presses Enter; an incomplete one is named */
  settle() {
    if (this.o.readOnly) { return; }
    const s = this.state;
    if (!s.raw && this.o.required) { this.fail('', tx('This field is required')); }
    else if (s.raw && !s.complete) { this.fail(s.text, tx('Incomplete: {n} more characters for {shape}', { n: this.slots - s.raw.length, shape: maskPlaceholder(this.o.mask) })); }
    else { this.clearMsg(); }
    const v = this.getValue();
    if (v !== this.committed) { this.committed = v; this.emit('change', { value: v, raw: s.raw, complete: s.complete }); }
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
   * The value: the masked text, or the characters alone (valueAs 'raw'); empty when nothing is typed.
   * @returns {string}
   */
  getValue() { return this.o.valueAs === 'raw' ? this.state.raw : this.state.text; }

  /**
   * The characters typed, without the fixed marks.
   * @returns {string}
   */
  getRaw() { return this.state.raw; }

  /**
   * Whether every slot of the mask is filled.
   * @returns {boolean}
   */
  isComplete() { return this.state.complete; }

  /**
   * Sets the value (the characters alone or the masked text), without an event.
   * @param {?string} v
   * @returns {void}
   */
  setValue(v) {
    this.state = applyMask(this.o.mask, v === null || v === undefined ? '' : String(v), this.o);
    this.input.value = this.state.text;
    this.committed = this.getValue();
    this.clearMsg();
  }

  /**
   * The value as a surrounding form submits it, or null when empty.
   * @returns {?string}
   */
  formValue() { return this.state.raw ? this.getValue() : null; }

  /**
   * Why the value is not valid, for a surrounding form, or null when it is.
   * @returns {?{flags: Object<string, boolean>, message: string, anchor: HTMLElement}}
   */
  validity() {
    if (!this.state.raw) { return this.o.required ? { flags: { valueMissing: true }, message: tx('This field is required'), anchor: this.input } : null; }
    if (!this.state.complete) { return { flags: { patternMismatch: true }, message: this.reason || tx('Incomplete: {n} more characters for {shape}', { n: this.slots - this.state.raw.length, shape: maskPlaceholder(this.o.mask) }), anchor: this.input }; }
    return null;
  }

  /**
   * Turns the field off for use, or back on.
   * @param {boolean} off
   * @returns {void}
   */
  setDisabled(off) { this.o.disabled = !!off; this.input.disabled = !!off; this.host.classList.toggle('di-disabled', !!off); }

  /**
   * Makes the field read-only, or editable again.
   * @param {boolean} on
   * @returns {void}
   */
  setReadOnly(on) { this.o.readOnly = !!on; this.input.readOnly = !!on; }

  /**
   * Moves the focus to the field.
   * @returns {void}
   */
  focus() { this.input.focus(); }
}

/**
 * A text field with a fixed shape, such as an account code or a phone number.
 * @element drishti-masked
 * @bind value change value
 * @fires drishti:input {{ value: string, raw: string, complete: boolean }} Each keystroke or paste; detail.raw holds the characters without the fixed marks and detail.complete says whether every slot is filled.
 * @fires drishti:change {{ value: string, raw: string, complete: boolean }} The reader left the field, or pressed Enter, with a different value.
 * @fires drishti:invalid {{ text: string, reason: string }} The value is missing though required, or is incomplete; detail.reason says why in words.
 * @prop disabled Turns the field off and on; reads true while it is off.
 */

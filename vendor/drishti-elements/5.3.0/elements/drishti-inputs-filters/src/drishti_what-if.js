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
/* What-if controls: a slider, a stepper or a range for an assumption (a shock in basis points, a confidence level, a horizon), each
   asking the server a question when the person stops: the call is debounced, an answer to an older value is dropped, a failure is shown
   with its Retry (drishti-core's state kit). The control is drishti-inputs-more's own: its Slider (one thumb, or two for a range: the
   arrow keys, Page Up, Page Down, Home and End, a press or a drag on the track, a right-to-left page mirrored) or its NumberInput (minus, a
   field to type in and plus), so a screen reader names the value; the answer is words in a live region, so nothing is only in a drawing.
   A value is kept within its bounds and on its step by fitNumber, the one fit of drishti-inputs-more. */
import { tx } from '../../drishti-kernel/src/drishti_index.js';
import { InputBase } from '../../drishti-inputs-core/src/drishti_index.js';
import { showState } from '../../drishti-values/src/drishti_index.js';
import { Slider, NumberInput, fitNumber } from '../../drishti-inputs-more/src/drishti_index.js';

/**
 * @typedef {Object} WhatIfOptions
 * @property {('slider'|'stepper'|'range')} [mode='slider'] one value by a slider, one by minus and plus, or a low and a high
 * @property {string} [label] what is assumed ("Parallel shock")
 * @property {number} [min=0]
 * @property {number} [max=100]
 * @property {number} [step=1]
 * @property {(number|number[])} [value] the starting value (range: [low, high])
 * @property {function(number): string} [format] how a figure is written ("+25 bp")
 * @property {function((number|number[])): Promise<*>} [call] the question to the server for a value: its answer is shown by describe
 * @property {function(*): string} [describe] the answer in words ("VaR 99% 1d: 12.4m, +1.1m")
 * @property {number} [debounce=300] milliseconds of rest before the call
 */

/** A slider, stepper or range whose value is asked of the server once it rests. Events: input {value}, change {value}, result {value, result}, error {error}. */
export class WhatIf extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {WhatIfOptions} options
   */
  constructor(host, options) {
    super(host, Object.assign({ mode: 'slider', min: 0, max: 100, step: 1, debounce: 300, format: String }, options), 'di-whatif');
    const o = this.o, two = o.mode === 'range';
    const start = o.value === undefined ? (two ? [o.min, o.max] : o.min) : o.value;
    this.value = this.fitted(two ? (Array.isArray(start) ? start.slice(0, 2) : [o.min, start]) : (Array.isArray(start) ? start[0] : start));
    this.seq = 0;
    this.timer = 0;
    const box = this.el('div', { cls: 'di-whatif-control' });
    this.out = this.el('div', { cls: 'di-whatif-answer', attrs: { role: 'status', 'aria-live': 'polite' } });
    const moved = (d) => { if (String(d.value) !== String(this.value)) { this.set(d.value, true); } };
    if (o.mode === 'stepper') {
      this.shown = this.el('output', { cls: 'di-whatif-value', attrs: { 'aria-live': 'off' } });
      host.append(this.el('div', { cls: 'di-whatif-head' }, [this.el('span', { cls: 'di-whatif-label', text: o.label || '' }), this.shown]), box, this.out);
      this.control = new NumberInput(box, { label: o.label || tx('Value'), min: o.min, max: o.max, step: o.step, value: this.value });
      this.control.on('change', (d) => { if (d.value === null) { this.control.setValue(this.value); } else { moved(d); } });
    } else {
      host.append(box, this.out);
      this.control = new Slider(box, { label: o.label, min: o.min, max: o.max, step: o.step, range: two, value: this.value, format: o.format });
      this.control.on('input', moved);
      this.control.on('change', moved);
    }
    this.paint();
  }

  /** @private a value (or a low and a high, put in order) within min and max and on the step */
  fitted(v) {
    const o = this.o, fit = (x) => fitNumber(x, { min: o.min, max: o.max, step: o.step });
    if (!Array.isArray(v)) { return fit(v); }
    const lo = fit(v[0]), hi = fit(v[1]);
    return [Math.min(lo, hi), Math.max(lo, hi)];
  }

  /** @private puts the value in the control, and writes it beside the stepper */
  paint() {
    if (this.shown) { this.shown.textContent = this.o.format(this.value); }
    if (this.control && String(this.control.getValue()) !== String(this.value)) { this.control.setValue(this.value); }
  }

  /**
   * Sets the value (kept within min and max, on the step; a range's ends put in order); with ask, the server is asked once it rests.
   * @param {(number|number[])} v
   * @param {boolean} [ask=false] a person's change: the debounced call and the events
   * @returns {void}
   */
  set(v, ask) {
    const o = this.o;
    this.value = this.fitted(v);
    this.paint();
    if (!ask) { return; }
    this.emit('input', { value: this.getValue() });
    this.win.clearTimeout(this.timer);
    this.timer = this.win.setTimeout(() => this.ask(), o.debounce);
  }

  /**
   * Asks the server about the value now (an answer to an older value that arrives later is dropped).
   * @returns {Promise<void>}
   */
  ask() {
    const o = this.o, mine = ++this.seq, value = this.value;
    this.emit('change', { value: value });
    if (!o.call) { return Promise.resolve(); }
    this.host.setAttribute('aria-busy', 'true');
    return Promise.resolve().then(() => o.call(value)).then((result) => {
      if (mine !== this.seq) { return; }
      this.host.removeAttribute('aria-busy');
      this.out.className = 'di-whatif-answer';
      this.out.textContent = o.describe ? o.describe(result) : String(result);
      this.emit('result', { value: value, result: result });
    }, (error) => {
      if (mine !== this.seq) { return; }
      this.host.removeAttribute('aria-busy');
      showState(this.out, 'error', { text: (error && error.message) || String(error), compact: true, fix: { label: tx('Retry'), run: () => this.ask() } });
      this.emit('error', { error: error });
    });
  }

  /**
   * The value (a number, or [low, high] for a range).
   * @returns {(number|number[])}
   */
  getValue() { return Array.isArray(this.value) ? this.value.slice() : this.value; }

  /**
   * Sets the value without asking the server or an event.
   * @param {(number|number[])} v
   * @returns {void}
   */
  setValue(v) { this.set(v, false); }

  /**
   * Moves the focus to the control (the first thumb of the slider, or the stepper's field).
   * @returns {void}
   */
  focus() { this.control.focus(); }

  /**
   * Stops a pending call and takes the control out.
   * @returns {void}
   */
  destroy() { this.win.clearTimeout(this.timer); this.seq++; this.control.destroy(); super.destroy(); }
}

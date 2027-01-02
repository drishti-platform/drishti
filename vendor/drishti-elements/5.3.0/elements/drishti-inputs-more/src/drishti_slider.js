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
/* A slider (the slider pattern, and the multi-thumb slider for a range): each thumb has role slider, its value, bounds and words for a
   screen reader; Right and Up move a step, Left and Down step back (under dir="rtl" Left and Right swap, as the track does), Page Up and
   Page Down a big step, Home and End the bounds. A press on the track moves the nearer thumb there and a drag follows the pointer; the two
   thumbs of a range never cross. Ticks with their words may be drawn under the track. The thumbs are placed by a custom property and
   logical sides, so a strict CSP draws it and a right-to-left page mirrors it. */
import { tx } from '../../drishti-kernel/src/drishti_index.js';
import { formatNumber } from '../../drishti-values/src/drishti_index.js';
import { InputBase, uid } from '../../drishti-inputs-core/src/drishti_index.js';
import { fitNumber, ratioOf, valueAt, decimalsOf } from './drishti_more-model.js';

/**
 * @typedef {Object} SliderOptions
 * @property {string} [label] what the value is ("Confidence level"); a range's thumbs are named "<label>, low" and "<label>, high"
 * @property {number} [min=0] the value at the start of the track
 * @property {number} [max=100] the value at the end of the track
 * @property {number} [step=1] one press of an arrow key; a dragged value is put on the step
 * @property {number} [bigStep] one press of Page Up or Page Down (default a tenth of the track, on the step)
 * @property {boolean} [range=false] two thumbs: the value is [low, high]
 * @property {(number|number[])} [value] the starting value (a range: [low, high]; default min, or [min, max])
 * @property {number} [decimals] decimals shown (default: the step's)
 * @property {string} [prefix] before the digits of the value shown
 * @property {string} [suffix] after them (" bp", "%")
 * @property {function(number): string} [format] how a value is written (wins over decimals, prefix and suffix)
 * @property {Array<(number|{value: number, label: string})>} [ticks] marks under the track with their words
 * @property {boolean} [showValue=true] the value written beside the label
 * @property {string} [help] what the slider is for, said after its name (aria-description)
 * @property {boolean} [disabled=false] the thumbs are off and left out of the tab order
 * @property {boolean} [readOnly=false] shown and focusable, not moved
 */

/**
 * A slider of one value or of a range. Events: input {value} while it moves, change {value} when it rests (a key, or the pointer let go).
 */
export class Slider extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {SliderOptions} options
   */
  constructor(host, options) {
    super(host, options, 'di-slider');
    const o = this.o;
    o.min = o.min === undefined || o.min === '' ? 0 : Number(o.min);
    o.max = o.max === undefined || o.max === '' ? 100 : Number(o.max);
    o.step = Number(o.step) > 0 ? Number(o.step) : 1;
    if (!(o.max > o.min)) { o.max = o.min + o.step; }
    this.two = o.range === true || o.range === 'true' || Array.isArray(o.value);
    this.decimals = typeof o.decimals === 'number' ? o.decimals : Math.max(decimalsOf(o.step), decimalsOf(o.min));
    this.id = uid('slider');
    const label = o.label || tx('Value');
    this.head = this.el('div', { cls: 'di-slider-head' }, [this.el('span', { cls: 'di-slider-label', text: o.label || '', attrs: { id: this.id + '-l' } })]);
    this.shown = this.el('output', { cls: 'di-slider-value', attrs: { 'aria-hidden': 'true' } });   // the thumbs say the value themselves
    if (o.showValue !== false) { this.head.appendChild(this.shown); }
    this.track = this.el('div', { cls: 'di-slider-track' });
    this.fill = this.el('div', { cls: 'di-slider-fill', attrs: { 'aria-hidden': 'true' } });
    this.track.appendChild(this.fill);
    this.thumbs = (this.two ? [tx('{label}, low', { label: label }), tx('{label}, high', { label: label })] : [label]).map((name, i) => {
      const t = this.el('div', { cls: 'di-slider-thumb', data: { i: String(i) }, attrs: { role: 'slider', tabindex: '0', 'aria-label': name,
        'aria-orientation': 'horizontal', 'aria-valuemin': String(o.min), 'aria-valuemax': String(o.max), 'aria-description': o.help || null } });
      t.addEventListener('keydown', (e) => this.onKey(e, i));
      this.track.appendChild(t);
      return t;
    });
    host.append(this.head, this.track);
    if (o.ticks && o.ticks.length) { host.appendChild(this.drawTicks(o.ticks)); }
    this.track.addEventListener('pointerdown', (e) => this.onDown(e));
    const start = o.value === undefined || o.value === null || o.value === '' ? (this.two ? [o.min, o.max] : o.min) : o.value;
    this.setValue(typeof start === 'string' && this.two ? start.split(',') : start);
    this.setReadOnly(!!o.readOnly);
    this.setDisabled(!!o.disabled);
  }

  /** @private the ticks under the track, each at its place */
  drawTicks(ticks) {
    const row = this.el('div', { cls: 'di-slider-ticks', attrs: { 'aria-hidden': 'true' } });
    ticks.forEach((t) => {
      const v = typeof t === 'object' ? Number(t.value) : Number(t);
      const tick = this.el('span', { cls: 'di-slider-tick', text: typeof t === 'object' && t.label !== undefined ? String(t.label) : this.write(v) });
      tick.style.setProperty('--di-at', (ratioOf(v, this.o.min, this.o.max) * 100) + '%');
      row.appendChild(tick);
    });
    return row;
  }

  /** @private a value in words */
  write(v) {
    const o = this.o;
    return o.format ? String(o.format(v)) : formatNumber(v, { decimals: this.decimals, prefix: o.prefix || '', suffix: o.suffix || '' });
  }

  /** @private the bounds and step */
  rules() { return { min: this.o.min, max: this.o.max, step: this.o.step }; }

  /** @private the values as a list of one or two */
  list() { return this.two ? this.value.slice() : [this.value]; }

  /** @private places the thumbs and the fill, and writes the value */
  paint() {
    const o = this.o, vals = this.list(), r = vals.map((v) => ratioOf(v, o.min, o.max) * 100);
    this.thumbs.forEach((t, i) => {
      t.style.setProperty('--di-at', r[i] + '%');
      t.setAttribute('aria-valuenow', String(vals[i]));
      t.setAttribute('aria-valuetext', this.write(vals[i]));
      if (this.two) { t.setAttribute('aria-valuemin', String(i === 0 ? o.min : vals[0])); t.setAttribute('aria-valuemax', String(i === 0 ? vals[1] : o.max)); }
    });
    this.fill.style.setProperty('--di-from', (this.two ? r[0] : 0) + '%');
    this.fill.style.setProperty('--di-to', (this.two ? r[1] : r[0]) + '%');
    this.shown.textContent = this.two ? tx('{low} to {high}', { low: this.write(vals[0]), high: this.write(vals[1]) }) : this.write(vals[0]);
  }

  /** @private whether the page reads right to left (the track then runs from the right) */
  rtl() { return (this.win.getComputedStyle ? this.win.getComputedStyle(this.track).direction : '') === 'rtl'; }

  /** @private */
  onKey(e, i) {
    if (this.o.disabled || this.o.readOnly) { return; }
    const o = this.o, back = this.rtl() ? 1 : -1, cur = this.list()[i];
    const big = o.bigStep ? Number(o.bigStep) : Math.max(o.step, fitNumber((o.max - o.min) / 10, { step: o.step }));
    let to = null;
    if (e.key === 'ArrowRight') { to = cur - back * o.step; }
    else if (e.key === 'ArrowLeft') { to = cur + back * o.step; }
    else if (e.key === 'ArrowUp') { to = cur + o.step; }
    else if (e.key === 'ArrowDown') { to = cur - o.step; }
    else if (e.key === 'PageUp') { to = cur + big; }
    else if (e.key === 'PageDown') { to = cur - big; }
    else if (e.key === 'Home') { to = o.min; }
    else if (e.key === 'End') { to = o.max; }
    if (to === null) { return; }
    e.preventDefault();
    if (this.move(i, to)) { this.emit('change', { value: this.getValue() }); }
  }

  /** @private one thumb to a value (kept between the bounds and, in a range, the other thumb); whether the value changed */
  move(i, v) {
    const vals = this.list(), before = vals.join();
    let x = fitNumber(v, this.rules());
    if (this.two) { x = i === 0 ? Math.min(x, vals[1]) : Math.max(x, vals[0]); }
    vals[i] = x;
    this.value = this.two ? vals : vals[0];
    this.paint();
    return vals.join() !== before;
  }

  /** @private the value at a pointer's place on the track */
  at(e) {
    const box = this.track.getBoundingClientRect(), x = (e.clientX - box.left) / (box.width || 1);
    return valueAt(this.rtl() ? 1 - x : x, this.o);
  }

  /** @private a press on the track: the nearer thumb goes there and follows the pointer until it is let go */
  onDown(e) {
    if (this.o.disabled || this.o.readOnly || e.button > 0) { return; }
    e.preventDefault();
    const v = this.at(e), vals = this.list();
    let i = 0;
    if (this.two) { i = vals[0] === vals[1] ? (v < vals[0] ? 0 : 1) : (Math.abs(v - vals[0]) <= Math.abs(v - vals[1]) ? 0 : 1); }   // thumbs on one place: the side pressed picks
    const thumb = this.thumbs[i];
    thumb.focus();
    let moved = this.move(i, v);
    if (moved) { this.emit('input', { value: this.getValue() }); }
    if (this.track.setPointerCapture && e.pointerId !== undefined) { try { this.track.setPointerCapture(e.pointerId); } catch (err) { /* a synthetic pointer has no capture: the move still follows */ } }
    this.host.classList.add('di-slider-dragging');
    const onMove = (m) => { if (this.move(i, this.at(m))) { moved = true; this.emit('input', { value: this.getValue() }); } };
    const onUp = () => {
      this.track.removeEventListener('pointermove', onMove);
      this.track.removeEventListener('pointerup', onUp);
      this.track.removeEventListener('pointercancel', onUp);
      this.host.classList.remove('di-slider-dragging');
      if (moved) { this.emit('change', { value: this.getValue() }); }
    };
    this.track.addEventListener('pointermove', onMove);
    this.track.addEventListener('pointerup', onUp);
    this.track.addEventListener('pointercancel', onUp);
  }

  /**
   * The value: a number, or [low, high] for a range.
   * @returns {(number|number[])}
   */
  getValue() { return this.two ? this.value.slice() : this.value; }

  /**
   * Sets the value (kept within the bounds and on the step; a range's ends put in order), without an event.
   * @param {(number|string|Array<(number|string)>)} v
   * @returns {void}
   */
  setValue(v) {
    const o = this.o, fit = (x) => fitNumber(x === undefined || x === null || x === '' ? NaN : Number(x), this.rules());
    if (this.two) {
      const a = Array.isArray(v) ? v : [o.min, v];
      const lo = fit(a[0] === undefined ? o.min : a[0]), hi = fit(a[1] === undefined ? o.max : a[1]);
      this.value = [Math.min(lo, hi), Math.max(lo, hi)];
    } else { this.value = fit(Array.isArray(v) ? v[0] : v); }
    this.paint();
  }

  /**
   * The value as a surrounding form submits it: the number, or "low,high" for a range.
   * @returns {string}
   */
  formValue() { return this.list().map(String).join(','); }

  /**
   * Turns the slider off for use, or back on.
   * @param {boolean} off
   * @returns {void}
   */
  setDisabled(off) {
    this.o.disabled = !!off;
    this.thumbs.forEach((t) => { t.setAttribute('aria-disabled', off ? 'true' : 'false'); t.tabIndex = off ? -1 : 0; });
    this.host.classList.toggle('di-disabled', !!off);
  }

  /**
   * Makes the slider read-only (shown and focusable, not moved), or movable again.
   * @param {boolean} on
   * @returns {void}
   */
  setReadOnly(on) {
    this.o.readOnly = !!on;
    this.thumbs.forEach((t) => t.setAttribute('aria-readonly', on ? 'true' : 'false'));
    this.host.classList.toggle('di-readonly', !!on);
  }

  /**
   * Moves the focus to the (first) thumb.
   * @returns {void}
   */
  focus() { this.thumbs[0].focus(); }
}

/**
 * One value or a range picked on a track.
 * @element drishti-slider
 * @bind value change value
 * @fires drishti:input {{ value: number | number[] }} The thumb is moving under a pointer; detail.value is [low, high] for a range.
 * @fires drishti:change {{ value: number | number[] }} The value came to rest: a key was pressed or the pointer let go.
 * @prop disabled Turns the slider off and on; reads true while it is off.
 */

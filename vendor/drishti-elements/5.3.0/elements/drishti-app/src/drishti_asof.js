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
/* One as-of value and one control for it. The value is the string "live" or {date?, instant?, position?}: a business date, an instant
   (an ISO UTC time) and a position the host understands (opaque to the library: an id of a journal entry, a sequence number). The AsOf
   control shows it: a Live toggle, a field, a slider with markers, step keys, Play. A change is one bus event, "asof.changed", carrying
   {value, previous, live, historical, actionsDisabled}: a screen listens, asks its server for the past and disables what writes
   (actionsDisabled: a past view is read only). The host names the headers a call sends (asOfHeaders); nothing here names one. Colours and
   spacing are css/drishti_asof.css (tokens only). */
import { h, buttonEl, tx } from '../../drishti-kernel/src/drishti_index.js';
import { announce } from '../../drishti-kernel/src/drishti_index.js';
import { bus as defaultBus } from '../../drishti-kernel/src/drishti_index.js';
import { ASOF_TOPIC, LIVE, normalizeAsOf, asOfEquals, asOfLabel, asOfWords } from '../../drishti-values/src/drishti_index.js';

const DAY = 86400000;


function toInstant(ms) { return new Date(ms).toISOString().replace(/\.\d{3}Z$/, 'Z'); }
function fieldText(kind, v) { return kind === 'instant' ? v.instant.slice(0, 16) : v.date; }
const STEP_MS = { day: DAY, hour: 3600000, minute: 60000 };

let seq = 0;

/**
 * @typedef {Object} AsOfOptions
 * @property {('date'|'instant'|'position')} [kind='date'] what the control moves: a business date, an instant, or a host position
 * @property {*} [value='live'] the value to start with
 * @property {string} [min] the earliest (a date or an instant, by kind)
 * @property {string} [max] the latest
 * @property {(string|number)} [step='day'] the step: day, hour, minute or a number of milliseconds (kind instant); days for date are always 1
 * @property {Array<{id: string, label: string}>} [positions] kind position: the host's positions, oldest first
 * @property {Array<{at: string, label: string}>} [markers] marks on the slider: at is a date, an instant or a position id by kind
 * @property {number} [playMs=1000] the pause between steps of Play
 * @property {EventBus} [bus] where asof.changed is published (default: the page's shared bus)
 * @property {function(Object): void} [onChange] also told of a change, with the same payload
 * @property {function((string|Object)): (string|Object)} [snap] the host moves a value to one it has (the previous business day)
 * @property {string} [label='As of'] the group's name for a screen reader
 * @property {boolean} [strip=false] the time strip face of the same control (a linked page): the words Live | Paused | Date, a scrubber that reads on release (a phone gets step buttons instead), Back to live, and the past in amber saying "figures are as of then"
 * @property {boolean} [announce=true] the control announces a change itself (a page that announces once, with its counts, says false)
 */

/** The as-of control. */
export class AsOf {
  /** @param {Document} doc @param {AsOfOptions} [o] */
  constructor(doc, o) {
    this.doc = doc;
    this.o = Object.assign({ kind: 'date', step: 'day', playMs: 1000, label: tx('As of') }, o);
    if (['date', 'instant', 'position'].indexOf(this.o.kind) < 0) { throw new Error('asOf: kind is date, instant or position'); }
    if (this.o.kind === 'position' && !(this.o.positions && this.o.positions.length)) { throw new Error('asOf: kind position needs positions'); }
    this.bus = this.o.bus || defaultBus;
    this.id = 'drishti-asof-' + (++seq);
    this.value = normalizeAsOf(this.o.value);
    this.timer = 0;
    this.paused = false;
    this.offs = [];
    this.build();
    this.draw();
  }

  /** @private the length of a step in ms, or 1 for a position */
  stepMs() { return this.o.kind === 'date' ? DAY : typeof this.o.step === 'number' ? this.o.step : STEP_MS[this.o.step] || DAY; }

  /** @private the places the slider has: count and the value at i */
  grid() {
    const o = this.o;
    if (o.kind === 'position') { return { n: o.positions.length, at: (i) => ({ position: o.positions[i].id }), index: (v) => o.positions.findIndex((p) => p.id === v.position) }; }
    const lo = Date.parse(o.min || '1970-01-01'), hi = Date.parse(o.max || o.min || '1970-01-01'), s = this.stepMs();
    const n = Math.max(1, Math.floor((hi - lo) / s) + 1);
    const at = (i) => { const ms = lo + i * s; return o.kind === 'date' ? { date: new Date(ms).toISOString().slice(0, 10) } : { instant: toInstant(ms) }; };
    const index = (v) => { const t = Date.parse(o.kind === 'date' ? v.date : v.instant); return isNaN(t) ? -1 : Math.min(n - 1, Math.max(0, Math.round((t - lo) / s))); };
    return { n: n, at: at, index: index };
  }

  /** @private */
  build() {
    const doc = this.doc, o = this.o, g = this.grid();
    this.live = buttonEl(doc, { cls: 'drishti-asof-live', text: tx('Live'), attrs: { type: 'button', 'aria-pressed': 'true' }, on: { click: () => this.set(this.value === LIVE ? this.lastPast() : LIVE, 'live') } });
    const fieldType = o.kind === 'date' ? 'date' : o.kind === 'instant' ? 'datetime-local' : 'text';
    this.field = o.kind === 'position' ? h(doc, 'select', { cls: 'drishti-asof-field', attrs: { 'aria-label': o.label + ' position' },
      on: { change: () => this.set({ position: this.field.value }, 'field') } }, o.positions.map((p) => h(doc, 'option', { text: p.label, attrs: { value: p.id } })))
      : h(doc, 'input', { cls: 'drishti-asof-field', attrs: { type: fieldType, 'aria-label': o.label + (o.kind === 'instant' ? ' (UTC)' : tx(' date')), min: o.min ? fieldText(o.kind, o.kind === 'date' ? { date: o.min } : { instant: o.min }) : null,
        max: o.max ? fieldText(o.kind, o.kind === 'date' ? { date: o.max } : { instant: o.max }) : null }, on: { change: () => this.fromField() } });
    this.slider = h(doc, 'input', { cls: 'drishti-asof-slider', attrs: { type: 'range', min: 0, max: g.n - 1, step: 1, value: g.n - 1, 'aria-label': o.label + ' slider', list: this.id + '-marks' },
      on: o.strip ? {} : { input: () => this.set(this.grid().at(Number(this.slider.value)), 'slider') } });      // the strip reads on release (change), see buildStrip
    this.marks = h(doc, 'datalist', { attrs: { id: this.id + '-marks' } });
    (o.markers || []).forEach((m) => {
      const v = o.kind === 'position' ? { position: m.at } : o.kind === 'date' ? { date: m.at } : { instant: m.at };
      const i = g.index(v);
      if (i >= 0) { this.marks.appendChild(h(doc, 'option', { attrs: { value: i, label: m.label } })); }
    });
    const btn = (cls, text, label, fn) => buttonEl(doc, { cls: 'drishti-asof-btn ' + cls, text: text, attrs: { type: 'button', 'aria-label': label, title: label }, on: { click: fn } });
    this.back = btn('drishti-asof-back', '◀', 'One step back', () => this.step(-1));
    this.fwd = btn('drishti-asof-fwd', '▶', 'One step forward', () => this.step(1));
    this.playBtn = buttonEl(doc, { cls: 'drishti-asof-btn drishti-asof-play', text: tx('Play'), attrs: { type: 'button', 'aria-pressed': 'false' }, on: { click: () => this.toggle() } });
    this.words = h(doc, 'span', { cls: 'drishti-asof-words', attrs: { role: 'status', 'aria-live': 'polite' } });
    this.el = h(doc, 'div', { cls: 'drishti-asof', attrs: { role: 'group', 'aria-label': o.label }, data: { kind: o.kind } },
      [this.live, this.back, this.field, this.fwd, this.slider, this.marks, this.playBtn, this.words]);
    if (o.strip) { this.buildStrip(); }
  }

  /** @private the time strip: Live | Paused | Date, the scrubber (a draft while dragged, read on release), Back to live, the words; a phone gets the step buttons in place of the scrubber (css) */
  buildStrip() {
    const doc = this.doc, o = this.o, seg = (cls, text, fn) => buttonEl(doc, { cls: 'drishti-asof-opt ' + cls, text: text, attrs: { type: 'button', 'aria-pressed': 'false' }, on: { click: fn } });
    this.optLive = seg('drishti-asof-live', 'Live', () => this.goLive());
    this.optPause = seg('drishti-asof-paused', 'Paused', () => this.setPaused(!this.paused));
    this.optDate = seg('drishti-asof-date', 'Date', () => this.set(this.lastPast(), 'date'));
    this.toLive = buttonEl(doc, { cls: 'drishti-asof-btn drishti-asof-tolive', text: tx('Back to live'), attrs: { type: 'button' }, on: { click: () => this.goLive() } });
    this.icon = h(doc, 'span', { cls: 'drishti-asof-icon', attrs: { 'aria-hidden': 'true' } });
    this.seg = h(doc, 'span', { cls: 'drishti-asof-seg', attrs: { role: 'group', 'aria-label': o.label + ' mode' } }, [this.optLive, this.optPause, this.optDate]);
    this.slider.addEventListener('input', () => this.draft(Number(this.slider.value)));
    this.slider.addEventListener('change', () => this.set(this.grid().at(Number(this.slider.value)), 'slider'));
    this.slider.addEventListener('keydown', (e) => { if (e.key === 'End') { e.preventDefault(); this.goLive(); } });
    this.back.textContent = '‹'; this.fwd.textContent = '›';
    this.back.setAttribute('aria-label', tx('Earlier')); this.fwd.setAttribute('aria-label', tx('Later'));
    this.back.title = tx('Earlier'); this.fwd.title = tx('Later');
    Array.from(this.el.children).forEach((c) => { if (c !== this.slider && c !== this.back && c !== this.fwd && c !== this.field && c !== this.marks && c !== this.words) { c.remove(); } });
    this.el.className = 'drishti-asof drishti-asof-strip';
    this.el.setAttribute('data-mode', 'live');
    this.el.insertBefore(this.seg, this.el.firstChild);
    this.el.insertBefore(this.icon, this.words);
    this.el.appendChild(this.toLive);
    this.slider.setAttribute('aria-label', o.label + ' scrubber');
  }

  /** @private while the scrubber is dragged: the date shows, nothing is read until release */
  draft(i) { const v = this.grid().at(i); this.slider.setAttribute('aria-valuetext', asOfWords(v)); this.words.textContent = asOfWords(v) + tx(' (release to read)'); if (this.o.kind !== 'position') { this.field.value = fieldText(this.o.kind, v); } }

  /** @private back to live (and out of Paused) */
  goLive() { const was = this.paused; this.paused = false; if (!this.set(LIVE, 'live') && was) { this.say('pause'); } }

  /**
   * Paused: the page stops taking live changes and stays on the present (the value is still live); a past view is left first. One asof.changed, with paused set.
   * @param {boolean} on
   * @returns {boolean} whether it changed
   */
  setPaused(on) {
    on = !!on;
    if (on === this.paused) { return false; }
    if (on && this.value !== LIVE) { this.set(LIVE, 'pause'); }       // a past view is left first (one change, read live)
    this.paused = on;
    this.say('pause');
    return true;
  }

  /** @private one asof.changed (the same value, the pause changed) */
  say(source) {
    this.draw();
    const payload = { value: this.value, previous: this.value, live: this.value === LIVE, historical: this.value !== LIVE, actionsDisabled: this.value !== LIVE, paused: this.paused, mode: this.mode(), source: source };
    if (this.o.announce !== false) { announce(this.paused ? 'Paused' : 'Live', { document: this.doc }); }
    this.bus.emit(ASOF_TOPIC, payload);
    if (this.o.onChange) { this.o.onChange(payload); }
  }

  /** The mode in words: live, paused or date. @returns {string} */
  mode() { return this.value !== LIVE ? 'date' : this.paused ? 'paused' : 'live'; }

  /** @private the last past value, or the newest place, for the Live toggle going back to the past */
  lastPast() { return this.past || this.grid().at(this.grid().n - 1); }

  /** @private */
  fromField() {
    const t = this.field.value;
    if (!t) { return; }
    try { this.set(this.o.kind === 'date' ? { date: t } : { instant: t.length === 16 ? t + ':00Z' : t.replace(/Z?$/, 'Z') }, 'field'); } catch (e) { this.words.textContent = e.message; }
  }

  /** @private repaints from the value */
  draw() {
    const live = this.value === LIVE, g = this.grid();
    this.live.setAttribute('aria-pressed', live ? 'true' : 'false');
    this.el.setAttribute('data-live', live ? 'true' : 'false');
    [this.field, this.slider, this.back, this.fwd].forEach((c) => { c.disabled = false; });
    const shown = live ? this.lastPast() : this.value;
    if (this.o.kind === 'position') { this.field.value = shown.position || ''; }
    else { this.field.value = fieldText(this.o.kind, shown[this.o.kind] ? shown : g.at(g.n - 1)); }
    const i = g.index(shown);
    this.slider.value = String(i < 0 ? g.n - 1 : i);
    this.slider.setAttribute('aria-valuetext', asOfLabel(live ? LIVE : this.value));
    this.words.textContent = asOfLabel(this.value);
    this.playBtn.disabled = live && g.n < 2;
    if (this.o.strip) { this.drawStrip(live, shown); }
  }

  /** @private the strip's words, mode and buttons */
  drawStrip(live, shown) {
    const m = this.mode(), at = asOfWords(this.value);
    this.el.setAttribute('data-mode', m);
    this.optLive.setAttribute('aria-pressed', String(m === 'live')); this.optPause.setAttribute('aria-pressed', String(m === 'paused')); this.optDate.setAttribute('aria-pressed', String(m === 'date'));
    this.toLive.disabled = m === 'live';
    this.slider.setAttribute('aria-valuetext', asOfWords(live ? shown : this.value));
    this.icon.textContent = m === 'date' ? '◷' : m === 'paused' ? '⏸' : '●';
    this.words.textContent = m === 'date' ? tx('Viewing ') + at + '. Figures are as of then; writes are off.' : m === 'paused' ? tx('Paused. New changes are not shown.') : tx('Live');
  }

  /**
   * The value now.
   * @returns {(string|Object)}
   */
  get() { return this.value; }

  /**
   * Whether the control shows a past view.
   * @returns {boolean}
   */
  get historical() { return this.value !== LIVE; }

  /**
   * Sets the value; one asof.changed when it differs.
   * @param {*} v "live" or {date, instant, position}
   * @param {string} [source='api'] who changed it (live, field, slider, step, play, keys, api), carried in the event
   * @returns {boolean} whether it changed
   */
  set(v, source) {
    let n = normalizeAsOf(v);
    if (n !== LIVE && this.o.snap) { n = normalizeAsOf(this.o.snap(n)); }
    if (n !== LIVE) { this.past = n; }
    if (asOfEquals(n, this.value)) { this.draw(); return false; }
    const previous = this.value;
    this.value = n;
    if (n !== LIVE) { this.paused = false; }
    this.draw();
    const payload = { value: n, previous: previous, live: n === LIVE, historical: n !== LIVE, actionsDisabled: n !== LIVE, paused: this.paused, mode: this.mode(), source: source || 'api' };
    if (this.o.announce !== false) { announce(asOfLabel(n), { document: this.doc }); }
    this.bus.emit(ASOF_TOPIC, payload);
    if (this.o.onChange) { this.o.onChange(payload); }
    return true;
  }

  /**
   * Moves by steps (negative: back); from live it starts at the newest place. At either end it stays.
   * @param {number} n
   * @returns {boolean}
   */
  step(n) {
    const g = this.grid(), cur = this.value === LIVE ? g.n - 1 : g.index(this.value), i = Math.min(g.n - 1, Math.max(0, (cur < 0 ? g.n - 1 : cur) + n));
    if (this.value === LIVE && n > 0) { return false; }
    return this.set(g.at(i), 'step');
  }

  /**
   * Starts Play: one step forward each playMs until the newest place, then it stops.
   * @returns {void}
   */
  play() {
    if (this.timer) { return; }
    const g = this.grid();
    if (this.value === LIVE || g.index(this.value) >= g.n - 1) { this.set(g.at(0), 'play'); }
    this.playBtn.setAttribute('aria-pressed', 'true');
    this.playBtn.textContent = tx('Pause');
    this.timer = setInterval(() => {
      if (g.index(this.value) >= g.n - 1) { this.pause(); return; }
      this.set(g.at(g.index(this.value) + 1), 'play');
    }, this.o.playMs);
  }

  /**
   * Stops Play.
   * @returns {void}
   */
  pause() {
    clearInterval(this.timer);
    this.timer = 0;
    this.playBtn.setAttribute('aria-pressed', 'false');
    this.playBtn.textContent = tx('Play');
  }

  /**
   * Plays when stopped, pauses when playing.
   * @returns {void}
   */
  toggle() { if (this.timer) { this.pause(); } else { this.play(); } }

  /**
   * Registers the step keys with a key registry (ELM-002): {back, forward, live} are key names (default Alt+ArrowLeft, Alt+ArrowRight,
   * Alt+L); a clash with another binding throws there. Returns a function that takes them off.
   * @param {{register: function(Object): function(): void}} keys
   * @param {{back: string, forward: string, live: string, scope: string, group: string}} [k]
   * @returns {function(): void}
   */
  bindKeys(keys, k) {
    k = Object.assign({ back: 'Alt+ArrowLeft', forward: 'Alt+ArrowRight', live: 'Alt+L', scope: 'global', group: 'As of' }, k);
    const mk = (id, key, description, run) => ({ id: this.id + '.' + id, keys: [key], scope: k.scope, group: k.group, description: description, run: (e) => { if (e && e.preventDefault) { e.preventDefault(); } run(); } });
    const offs = [keys.register(mk('back', k.back, 'As of: one step back', () => this.step(-1))), keys.register(mk('forward', k.forward, 'As of: one step forward', () => this.step(1))),
      keys.register(mk('live', k.live, 'As of: back to live', () => this.set(LIVE, 'keys')))];
    const off = () => offs.forEach((f) => f());
    this.offs.push(off);
    return off;
  }

  /**
   * Marks a root element as a past view while the value is not live (data-asof-historical), for a host's styling, and keeps it so. Returns
   * a function that stops.
   * @param {Element} root
   * @returns {function(): void}
   */
  mark(root) {
    const put = () => { if (this.historical) { root.setAttribute('data-asof-historical', ''); } else { root.removeAttribute('data-asof-historical'); } };
    put();
    const off = this.bus.on(ASOF_TOPIC, put);
    this.offs.push(off);
    return off;
  }

  /**
   * Stops Play and the key bindings and takes the control out of the page.
   * @returns {void}
   */
  destroy() { this.pause(); this.offs.splice(0).forEach((f) => f()); this.el.remove(); }
}

/**
 * A new as-of control.
 * @param {Document} doc
 * @param {AsOfOptions} [o]
 * @returns {AsOf}
 */
export function asOfControl(doc, o) { return new AsOf(doc, o); }

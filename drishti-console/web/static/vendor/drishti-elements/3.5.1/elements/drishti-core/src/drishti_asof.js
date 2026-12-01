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
import { h, buttonEl } from './drishti_dom.js';
import { announce } from './drishti_a11y.js';
import { bus as defaultBus } from './drishti_events.js';

/** The topic the control publishes on. */
export const ASOF_TOPIC = 'asof.changed';
/** The value of the present. */
export const LIVE = 'live';

const DATE = /^\d{4}-\d{2}-\d{2}$/;
const INSTANT = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2}(?:\.\d{1,3})?)?Z$/;
const DAY = 86400000;

/**
 * The one form of an as-of value: "live", or an object with the keys it has (date, instant, position). A date string or an instant string
 * stands for itself; null, undefined and an empty object mean live.
 * @param {*} v
 * @returns {(string|{date: string, instant: string, position: string})}
 * @throws {Error} for a malformed date or instant, or a key that is not one of the three
 */
export function normalizeAsOf(v) {
  if (v === null || v === undefined || v === LIVE || v === '') { return LIVE; }
  if (typeof v === 'string') { return normalizeAsOf(DATE.test(v) ? { date: v } : { instant: v }); }
  if (typeof v !== 'object') { throw new Error('asOf: a value is "live" or {date, instant, position}'); }
  const out = {};
  Object.keys(v).forEach((k) => {
    if (v[k] === undefined || v[k] === null || v[k] === '') { return; }
    if (k !== 'date' && k !== 'instant' && k !== 'position') { throw new Error('asOf: no key ' + k + ' (the keys are date, instant, position)'); }
    out[k] = String(v[k]);
  });
  if (out.date && (!DATE.test(out.date) || isNaN(Date.parse(out.date + 'T00:00:00Z')))) { throw new Error('asOf: the date ' + out.date + ' is not YYYY-MM-DD'); }
  if (out.instant && (!INSTANT.test(out.instant) || isNaN(Date.parse(out.instant)))) { throw new Error('asOf: the instant ' + out.instant + ' is not an ISO UTC time (2026-11-27T16:00:00Z)'); }
  return Object.keys(out).length ? out : LIVE;
}

/**
 * Whether the value is a past view (anything but live).
 * @param {*} v
 * @returns {boolean}
 */
export function isHistorical(v) { return normalizeAsOf(v) !== LIVE; }

/**
 * Whether two values are the same.
 * @param {*} a
 * @param {*} b
 * @returns {boolean}
 */
export function asOfEquals(a, b) { return JSON.stringify(normalizeAsOf(a)) === JSON.stringify(normalizeAsOf(b)); }

/**
 * The value in words: "Live", "As of 2026-11-27", "As of 2026-11-27 16:00 UTC", "As of position 4812" (more than one key: joined by "and").
 * @param {*} v
 * @returns {string}
 */
export function asOfLabel(v) {
  const n = normalizeAsOf(v);
  if (n === LIVE) { return 'Live'; }
  const parts = [];
  if (n.date) { parts.push(n.date); }
  if (n.instant) { parts.push(n.instant.replace('T', ' ').replace(/(:\d{2})(?::\d{2}(?:\.\d+)?)?Z$/, '$1 UTC')); }
  if (n.position) { parts.push('position ' + n.position); }
  return 'As of ' + parts.join(' and ');
}

/**
 * The headers a call carries for a value, named by the host: {date: 'X-As-Of', instant: 'X-Known-At', position: 'X-Position'}. A key the
 * value lacks, or the host did not name, sends nothing; live sends nothing.
 * @param {*} v
 * @param {{date: string, instant: string, position: string}} names
 * @returns {Object<string, string>}
 */
export function asOfHeaders(v, names) {
  const n = normalizeAsOf(v), out = {};
  if (n === LIVE) { return out; }
  Object.keys(n).forEach((k) => { if (names && names[k]) { out[names[k]] = n[k]; } });
  return out;
}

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
 */

/** The as-of control. */
export class AsOf {
  /** @param {Document} doc @param {AsOfOptions} [o] */
  constructor(doc, o) {
    this.doc = doc;
    this.o = Object.assign({ kind: 'date', step: 'day', playMs: 1000, label: 'As of' }, o);
    if (['date', 'instant', 'position'].indexOf(this.o.kind) < 0) { throw new Error('asOf: kind is date, instant or position'); }
    if (this.o.kind === 'position' && !(this.o.positions && this.o.positions.length)) { throw new Error('asOf: kind position needs positions'); }
    this.bus = this.o.bus || defaultBus;
    this.id = 'drishti-asof-' + (++seq);
    this.value = normalizeAsOf(this.o.value);
    this.timer = 0;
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
    this.live = buttonEl(doc, { cls: 'drishti-asof-live', text: 'Live', attrs: { type: 'button', 'aria-pressed': 'true' }, on: { click: () => this.set(this.value === LIVE ? this.lastPast() : LIVE, 'live') } });
    const fieldType = o.kind === 'date' ? 'date' : o.kind === 'instant' ? 'datetime-local' : 'text';
    this.field = o.kind === 'position' ? h(doc, 'select', { cls: 'drishti-asof-field', attrs: { 'aria-label': o.label + ' position' },
      on: { change: () => this.set({ position: this.field.value }, 'field') } }, o.positions.map((p) => h(doc, 'option', { text: p.label, attrs: { value: p.id } })))
      : h(doc, 'input', { cls: 'drishti-asof-field', attrs: { type: fieldType, 'aria-label': o.label + (o.kind === 'instant' ? ' (UTC)' : ' date'), min: o.min ? fieldText(o.kind, o.kind === 'date' ? { date: o.min } : { instant: o.min }) : null,
        max: o.max ? fieldText(o.kind, o.kind === 'date' ? { date: o.max } : { instant: o.max }) : null }, on: { change: () => this.fromField() } });
    this.slider = h(doc, 'input', { cls: 'drishti-asof-slider', attrs: { type: 'range', min: 0, max: g.n - 1, step: 1, value: g.n - 1, 'aria-label': o.label + ' slider', list: this.id + '-marks' },
      on: { input: () => this.set(this.grid().at(Number(this.slider.value)), 'slider') } });
    this.marks = h(doc, 'datalist', { attrs: { id: this.id + '-marks' } });
    (o.markers || []).forEach((m) => {
      const v = o.kind === 'position' ? { position: m.at } : o.kind === 'date' ? { date: m.at } : { instant: m.at };
      const i = g.index(v);
      if (i >= 0) { this.marks.appendChild(h(doc, 'option', { attrs: { value: i, label: m.label } })); }
    });
    const btn = (cls, text, label, fn) => buttonEl(doc, { cls: 'drishti-asof-btn ' + cls, text: text, attrs: { type: 'button', 'aria-label': label, title: label }, on: { click: fn } });
    this.back = btn('drishti-asof-back', '◀', 'One step back', () => this.step(-1));
    this.fwd = btn('drishti-asof-fwd', '▶', 'One step forward', () => this.step(1));
    this.playBtn = buttonEl(doc, { cls: 'drishti-asof-btn drishti-asof-play', text: 'Play', attrs: { type: 'button', 'aria-pressed': 'false' }, on: { click: () => this.toggle() } });
    this.words = h(doc, 'span', { cls: 'drishti-asof-words', attrs: { role: 'status', 'aria-live': 'polite' } });
    this.el = h(doc, 'div', { cls: 'drishti-asof', attrs: { role: 'group', 'aria-label': o.label }, data: { kind: o.kind } },
      [this.live, this.back, this.field, this.fwd, this.slider, this.marks, this.playBtn, this.words]);
  }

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
    this.draw();
    const payload = { value: n, previous: previous, live: n === LIVE, historical: n !== LIVE, actionsDisabled: n !== LIVE, source: source || 'api' };
    announce(asOfLabel(n), { document: this.doc });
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
    this.playBtn.textContent = 'Pause';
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
    this.playBtn.textContent = 'Play';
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

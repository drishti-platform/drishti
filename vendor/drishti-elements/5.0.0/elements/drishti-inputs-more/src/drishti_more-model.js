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
/* The rules of drishti-inputs-more without a page, so that each is tested once under Node and the drawn controls only draw: a number kept
   to its step and its bounds (no binary drift: 0.1 + 0.2 steps to 0.3), a position on a track read as a value, a mask laid over what a
   person typed (the characters kept, the fixed marks put back, the caret placed after the same character), tags read from typed or pasted
   text, and the steps of a wizard (where a person may go, what is done). */

/**
 * How many decimals a number is written with (0.25 has 2, 1e-7 has 7, 10 has 0).
 * @param {number} n
 * @returns {number}
 */
export function decimalsOf(n) {
  if (typeof n !== 'number' || !isFinite(n)) { return 0; }
  const s = String(Math.abs(n)), e = s.indexOf('e-');
  if (e >= 0) { return Number(s.slice(e + 2)) + decimalsOf(Number(s.slice(0, e))); }
  const dot = s.indexOf('.');
  return dot < 0 ? 0 : s.length - dot - 1;
}

/**
 * A number within its bounds and on its step (counted from min, or from 0 with no min), rounded to the step's decimals.
 * @param {number} v
 * @param {{min?: number, max?: number, step?: number}} [o] a step of 0 or none keeps any value
 * @returns {number}
 */
export function fitNumber(v, o) {
  o = o || {};
  const min = typeof o.min === 'number' && isFinite(o.min) ? o.min : null, max = typeof o.max === 'number' && isFinite(o.max) ? o.max : null;
  const step = typeof o.step === 'number' && o.step > 0 ? o.step : 0;
  let x = Number(v);
  if (!isFinite(x)) { return min !== null ? min : 0; }
  if (step) {
    const base = min !== null ? min : 0, d = Math.max(decimalsOf(step), decimalsOf(base));
    x = Number((Math.round((x - base) / step) * step + base).toFixed(d));
    if (max !== null && x > max) { x = Number((Math.floor((max - base) / step) * step + base).toFixed(d)); }
  }
  if (min !== null && x < min) { x = min; }
  if (max !== null && x > max) { x = max; }
  return x;
}

/**
 * A number moved by a count of steps, then kept within its bounds and on its step.
 * @param {?number} v the value now (null: start from min, or 0)
 * @param {number} count steps to move (negative: down)
 * @param {{min?: number, max?: number, step?: number}} [o]
 * @returns {number}
 */
export function stepNumber(v, count, o) {
  o = o || {};
  const step = typeof o.step === 'number' && o.step > 0 ? o.step : 1;
  if (v === null || v === undefined || !isFinite(Number(v))) { return fitNumber(typeof o.min === 'number' ? o.min : 0, o); }
  const d = Math.max(decimalsOf(step), decimalsOf(Number(v)));
  return fitNumber(Number((Number(v) + count * step).toFixed(d)), Object.assign({}, o, { step: step }));
}

/**
 * A value's place on a track from 0 to 1 (a value outside the bounds is at an end).
 * @param {number} v
 * @param {number} min
 * @param {number} max
 * @returns {number}
 */
export function ratioOf(v, min, max) {
  if (!(max > min)) { return 0; }
  return Math.max(0, Math.min(1, (v - min) / (max - min)));
}

/**
 * The value at a place on a track from 0 to 1, on its step.
 * @param {number} ratio
 * @param {{min: number, max: number, step?: number}} o
 * @returns {number}
 */
export function valueAt(ratio, o) {
  const r = Math.max(0, Math.min(1, Number(ratio) || 0));
  return fitNumber(o.min + r * (o.max - o.min), o);
}

/**
 * The characters a mask accepts: 9 a digit, A a letter, * a letter or a digit; \ makes the next character a fixed mark.
 * @type {Object<string, RegExp>}
 */
export const MASK_SLOTS = Object.freeze({ '9': /\d/, A: /[A-Za-z]/, '*': /[A-Za-z0-9]/ });

/**
 * A mask read once: each place a slot (with its test) or a fixed mark.
 * @param {string} mask for example "9999-99-99", "AA-999999", "(999) 999-9999"
 * @returns {Array<{slot: boolean, test?: RegExp, ch: string}>}
 */
export function parseMask(mask) {
  const out = [], s = String(mask || '');
  for (let i = 0; i < s.length; i++) {
    const c = s[i];
    if (c === '\\' && i + 1 < s.length) { out.push({ slot: false, ch: s[++i] }); }
    else if (MASK_SLOTS[c]) { out.push({ slot: true, test: MASK_SLOTS[c], ch: c }); }
    else { out.push({ slot: false, ch: c }); }
  }
  return out;
}

/**
 * Lays a mask over typed text: the characters that fit the slots are kept in order (fixed marks typed by the person are skipped, others
 * that fit no slot are dropped), the fixed marks are put back up to the last character kept.
 * @param {string} mask
 * @param {string} typed what the field holds or what was pasted
 * @param {{upper?: boolean}} [o] upper: letters kept in capitals
 * @returns {{text: string, raw: string, complete: boolean, slots: number}} text: as shown; raw: the characters only; slots: how many the mask has
 */
export function applyMask(mask, typed, o) {
  const parts = parseMask(mask), slots = parts.filter((p) => p.slot).length;
  let src = String(typed === null || typed === undefined ? '' : typed);
  if (o && o.upper) { src = src.toUpperCase(); }
  let lead = '';
  for (const p of parts) { if (p.slot) { break; } lead += p.ch; }
  for (let n = lead.length; n > 0; n--) { if (src.startsWith(lead.slice(0, n))) { src = src.slice(n); break; } }   // "+1 (" before the slots: its 1 is not typed
  const marks = new Set(parts.filter((p) => !p.slot).map((p) => p.ch));
  let raw = '', text = '', pending = '', i = 0;
  for (const p of parts) {
    if (!p.slot) { pending += p.ch; continue; }
    let got = '';
    while (i < src.length) {
      const c = src[i++];
      if (p.test.test(c)) { got = c; break; }
      if (marks.has(c)) { continue; }
    }
    if (!got) { break; }
    text += pending + got; pending = ''; raw += got;
  }
  if (raw.length === slots) { text += pending; }
  return { text: text, raw: raw, complete: slots > 0 && raw.length === slots, slots: slots };
}

/**
 * Where the caret goes in the masked text so that it stands after the same count of kept characters as before.
 * @param {string} mask
 * @param {number} count kept characters before the caret
 * @returns {number} the caret's place in the shown text
 */
export function caretAfter(mask, count) {
  const parts = parseMask(mask);
  if (count <= 0) { let k = 0; while (k < parts.length && !parts[k].slot) { k++; } return k; }
  let seen = 0;
  for (let k = 0; k < parts.length; k++) {
    if (parts[k].slot && ++seen === count) {
      let j = k + 1;
      while (j < parts.length && !parts[j].slot) { j++; }   // past the fixed marks that follow, so the next character goes in its slot
      return seen === parts.filter((p) => p.slot).length ? parts.length : j;
    }
  }
  return parts.length;
}

/**
 * How many of a text's characters before a place are kept by the mask (what the caret stands after).
 * @param {string} mask
 * @param {string} text the shown text
 * @param {number} at the caret's place in it
 * @returns {number}
 */
export function keptBefore(mask, text, at) {
  return applyMask(mask, String(text || '').slice(0, Math.max(0, at))).raw.length;
}

/**
 * The text a mask shows before anything is typed: each slot as a place-holder character.
 * @param {string} mask
 * @param {string} [blank='_']
 * @returns {string}
 */
export function maskPlaceholder(mask, blank) {
  return parseMask(mask).map((p) => (p.slot ? (blank || '_') : p.ch)).join('');
}

/**
 * Tags read from typed or pasted text: split at commas, semicolons and new lines (or the given separators), trimmed, empty ones dropped.
 * @param {string} text
 * @param {string[]} [separators] default [',', ';', '\n']
 * @returns {string[]}
 */
export function splitTags(text, separators) {
  const seps = separators && separators.length ? separators : [',', ';', '\n'];
  let parts = [String(text === null || text === undefined ? '' : text)];
  seps.forEach((s) => { parts = [].concat(...parts.map((p) => p.split(s))); });
  return parts.map((p) => p.replace(/\s+/g, ' ').trim()).filter(Boolean);
}

/**
 * Tags added to a list by the rules: a duplicate (in any case) is refused, past max is refused, a tag a check refuses is refused.
 * @param {string[]} list the tags now
 * @param {string[]} adding
 * @param {{max?: number, unique?: boolean, check?: function(string): (string|boolean|null), caseSensitive?: boolean}} [o] check: a reason
 *   in words to refuse, or nothing to accept; unique defaults to true
 * @returns {{tags: string[], added: string[], refused: Array<{tag: string, why: string}>}} why: duplicate, max or the check's words
 */
export function addTags(list, adding, o) {
  o = o || {};
  const tags = list.slice(), added = [], refused = [], key = (t) => (o.caseSensitive ? t : t.toLowerCase());
  const seen = new Set(tags.map(key));
  adding.forEach((t) => {
    if (o.unique !== false && seen.has(key(t))) { refused.push({ tag: t, why: 'duplicate' }); return; }
    if (typeof o.max === 'number' && tags.length >= o.max) { refused.push({ tag: t, why: 'max' }); return; }
    const said = o.check ? o.check(t) : null;
    if (said && said !== true) { refused.push({ tag: t, why: String(said) }); return; }
    tags.push(t); added.push(t); seen.add(key(t));
  });
  return { tags: tags, added: added, refused: refused };
}

/**
 * The steps of a wizard and where a person may go: the steps before the current one and the next are open; with linear false, any step is
 * (but Finish still asks every step that is not optional to be done).
 */
export class WizardModel {
  /**
   * @param {Array<{id: string, optional?: boolean, disabled?: boolean}>} steps
   * @param {{linear?: boolean, value?: string}} [o] linear defaults to true
   */
  constructor(steps, o) {
    o = o || {};
    this.steps = (steps || []).map((s) => ({ id: String(s.id), optional: !!s.optional, disabled: !!s.disabled }));
    this.linear = o.linear !== false;
    this.done = new Set();
    const at = this.steps.findIndex((s) => s.id === o.value && !s.disabled);
    this.at = at >= 0 ? at : Math.max(0, this.steps.findIndex((s) => !s.disabled));
    for (let i = 0; i < this.at; i++) { this.done.add(this.steps[i].id); }
  }

  /**
   * The current step's id.
   * @returns {?string}
   */
  current() { return this.steps.length ? this.steps[this.at].id : null; }

  /**
   * The index of a step, or -1.
   * @param {string} id
   * @returns {number}
   */
  indexOf(id) { return this.steps.findIndex((s) => s.id === id); }

  /** @private the next or previous step that is not disabled, or -1 */
  near(from, dir) {
    for (let i = from + dir; i >= 0 && i < this.steps.length; i += dir) { if (!this.steps[i].disabled) { return i; } }
    return -1;
  }

  /**
   * Whether a person may go to a step now: not disabled, and (linear) at or before the current one, or after it with every step between
   * done (the current step's own check is the caller's, before the move).
   * @param {string} id
   * @returns {boolean}
   */
  canGo(id) {
    const i = this.indexOf(id);
    if (i < 0 || this.steps[i].disabled) { return false; }
    if (!this.linear || i <= this.at) { return true; }
    return this.steps.slice(this.at + 1, i).every((s) => s.disabled || this.done.has(s.id));   // the current step is checked by the move itself
  }

  /**
   * Goes to a step when allowed (the current step is marked done when the move is forward).
   * @param {string} id
   * @returns {boolean} whether it moved
   */
  go(id) {
    const i = this.indexOf(id);
    if (i === this.at || !this.canGo(id)) { return false; }
    if (i > this.at) { this.done.add(this.steps[this.at].id); }
    this.at = i;
    return true;
  }

  /**
   * The id of the next step that is not disabled, or null on the last.
   * @returns {?string}
   */
  nextId() { const i = this.near(this.at, 1); return i < 0 ? null : this.steps[i].id; }

  /**
   * The id of the previous step that is not disabled, or null on the first.
   * @returns {?string}
   */
  previousId() { const i = this.near(this.at, -1); return i < 0 ? null : this.steps[i].id; }

  /**
   * Whether the current step is the last that is not disabled.
   * @returns {boolean}
   */
  isLast() { return this.near(this.at, 1) < 0; }

  /**
   * The steps that must be done before Finish and are not (the current one counts as done when it is checked at Finish).
   * @param {boolean} [currentDone] the current step has just passed its check
   * @returns {string[]}
   */
  missing(currentDone) {
    return this.steps.filter((s, i) => !s.disabled && !s.optional && !this.done.has(s.id) && !(currentDone && i === this.at)).map((s) => s.id);
  }

  /**
   * Each step's state for drawing: current, done, open (may be gone to) or locked.
   * @returns {Array<{id: string, state: ('current'|'done'|'open'|'locked'), optional: boolean, disabled: boolean}>}
   */
  states() {
    return this.steps.map((s, i) => ({ id: s.id, optional: s.optional, disabled: s.disabled,
      state: i === this.at ? 'current' : this.done.has(s.id) ? 'done' : this.canGo(s.id) ? 'open' : 'locked' }));
  }
}

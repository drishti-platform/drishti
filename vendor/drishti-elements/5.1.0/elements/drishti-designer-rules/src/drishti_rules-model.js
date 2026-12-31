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
/* The rules of a Format pane, as data: the kinds of rule Rachana's format schema holds under `rules` (a rule on a measure, a colour scale, icons, a colour per
   value) and the short form under `conditional`, a new rule of each kind, what a rule keeps (only the keys it says), what is wrong with one, and the words
   that describe it. Pure functions over the JSON the key already holds: no DOM, so Node tests them, and no key the schema does not define. */

/** The comparisons of a rule, in the order the format schema lists them (`between` takes a second number, `to`).
 * @type {ReadonlyArray<string>} */
export const OPS = Object.freeze(['lt', 'le', 'gt', 'ge', 'eq', 'ne', 'between']);
/** The words of each comparison, in the order of OPS.
 * @type {ReadonlyArray<string>} */
export const OP_WORDS = Object.freeze(['<', '≤', '>', '≥', '=', '≠', 'between']);
/** The kinds of rule the `rules` key holds.
 * @type {ReadonlyArray<string>} */
export const KINDS = Object.freeze(['rule', 'gradient', 'icons', 'values']);
/** The words of each kind, in the order of KINDS.
 * @type {ReadonlyArray<string>} */
export const KIND_WORDS = Object.freeze(['Rule', 'Colour scale', 'Icons', 'Colour per value']);
/** The icon sets a rule of kind icons may name.
 * @type {ReadonlyArray<string>} */
export const ICON_SETS = Object.freeze(['arrows', 'traffic', 'signs', 'flags']);
/** The glyphs of an icon set, low, middle, high (what a preview shows; the viewer draws its own).
 * @type {Readonly<Object<string, string[]>>} */
export const ICON_GLYPHS = Object.freeze({ arrows: ['▼', '▶', '▲'], traffic: ['●', '●', '●'], signs: ['✖', '!', '✔'], flags: ['⚑', '⚑', '⚑'] });
export const COLOUR = /^#[0-9a-fA-F]{6}$/;

/**
 * The words of a rule kind.
 * @param {string} kind
 * @returns {string}
 */
export function kindWord(kind) { const i = KINDS.indexOf(kind); return i < 0 ? String(kind) : KIND_WORDS[i]; }

/**
 * The text colour that reads on a fill: dark on a light fill, white on a dark one (WCAG relative luminance; the one with the higher contrast ratio).
 * @param {string} fill a #RRGGBB colour
 * @returns {string} '#0d0d0d' or '#ffffff' ('' when the fill is not a #RRGGBB colour)
 */
export function contrastInk(fill) {
  if (!COLOUR.test(fill || '')) { return ''; }
  const c = [1, 3, 5].map((i) => { const v = parseInt(fill.slice(i, i + 2), 16) / 255; return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); });
  const l = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
  return (l + 0.05) / 0.054 >= 1.05 / (l + 0.05) ? '#0d0d0d' : '#ffffff';
}

/**
 * Whether a value is a number (not NaN): a number a rule was given.
 * @param {*} x
 * @returns {boolean}
 */
export const given = (x) => typeof x === 'number' && !isNaN(x);

/**
 * A new rule of a kind, as the old designer made it: a colour scale from red to green, icons with thresholds 0 and 1,000,000, a colour per value with none yet, a rule
 * "less than 0" in red. `env` names what may be coloured: {measures, fields, bad, good}.
 * @param {string} kind
 * @param {{measures?: string[], fields?: string[], bad?: string, good?: string}} [env]
 * @returns {Object}
 */
export function defaultRule(kind, env) {
  env = env || {};
  const m = (env.measures || [])[0] || '', f = (env.fields || [])[0] || '', bad = env.bad || '#b3261e', good = env.good || '#1b873f';
  if (kind === 'gradient') { return { type: 'gradient', apply: m, min: bad, mid: '#ffffff', max: good }; }
  if (kind === 'icons') { return { type: 'icons', apply: m, icons: 'arrows', thresholds: [0, 1000000] }; }
  if (kind === 'values') { return { type: 'values', apply: f, colours: {} }; }
  return { type: 'rule', apply: m, op: 'lt', value: 0, colour: bad };
}

/**
 * A rule without the keys that say nothing (undefined or an empty text), so the YAML carries only what the rule says.
 * @param {Object} rule
 * @returns {Object}
 */
export function tidy(rule) {
  const o = {};
  Object.keys(rule || {}).forEach((k) => { if (rule[k] !== undefined && rule[k] !== '') { o[k] = rule[k]; } });
  return o;
}

/**
 * A list of rules, each tidied; the same list when it is not a list (a text the document holds in another form is left as it is).
 * @param {*} list
 * @returns {*}
 */
export function tidyAll(list) { return Array.isArray(list) ? list.map((r) => (r && typeof r === 'object' && !Array.isArray(r) ? tidy(r) : r)) : list; }

/**
 * A rule changed to another kind: the new kind's defaults, keeping what it colours when the new kind can colour it (a colour per value colours a field, the others a measure).
 * @param {Object} rule
 * @param {string} kind
 * @param {Object} [env]
 * @returns {Object}
 */
export function changeKind(rule, kind, env) {
  env = env || {};
  const next = defaultRule(kind, env), list = kind === 'values' ? env.fields : env.measures;
  if (rule && rule.apply && (!list || !list.length || list.indexOf(rule.apply) >= 0)) { next.apply = rule.apply; }
  return next;
}

/**
 * What is wrong with a rule, in words, or ''.
 * @param {*} r a rule
 * @returns {string}
 */
export function ruleProblem(r) {
  if (!r || typeof r !== 'object') { return 'This rule is not a rule'; }
  if (KINDS.indexOf(r.type) < 0) { return 'The kind "' + r.type + '" is not one the editor knows; change it in Advanced'; }
  if (!r.apply) { return r.type === 'values' ? 'Choose the field to colour' : 'Choose what it colours'; }
  if (r.type === 'rule') {
    if (OPS.indexOf(r.op) < 0) { return 'Choose a comparison'; }
    if (!given(r.value)) { return 'Give a value to compare with'; }
    if (r.op === 'between' && !given(r.to)) { return 'Give the upper value of between'; }
    if (r.op === 'between' && r.to < r.value) { return 'The upper value is below the lower one'; }
    if (!r.colour && !r.background) { return 'Give a text colour or a background colour'; }
  } else if (r.type === 'gradient') {
    if (!COLOUR.test(r.min || '') || !COLOUR.test(r.max || '')) { return 'A colour scale needs a lowest and a highest colour'; }
    if (given(r.minValue) && given(r.maxValue) && r.maxValue <= r.minValue) { return 'The highest value must be above the lowest'; }
  } else if (r.type === 'icons') {
    const t = r.thresholds;
    if (!Array.isArray(t) || !t.length || !t.every(given)) { return 'Give the number the icons turn at'; }
    if (t.length > 1 && t[1] < t[0]) { return 'The second number is below the first'; }
  }
  return '';
}

/**
 * What is wrong with the whole list (the first problem, with its rule's number), or ''.
 * @param {Array} list
 * @returns {string}
 */
export function listProblem(list) {
  for (let i = 0; i < (list || []).length; i++) { const p = ruleProblem(list[i]); if (p) { return 'Rule ' + (i + 1) + ': ' + p; } }
  return '';
}

/**
 * What is wrong with one row of the short form, in words, or ''.
 * @param {*} r a row
 * @returns {string}
 */
export function rowProblem(r) {
  if (!r || typeof r !== 'object') { return 'This row is not a rule'; }
  if (!r.measure) { return 'Choose the measure'; }
  if (OPS.indexOf(r.op) < 0 || r.op === 'between') { return 'Choose a comparison'; }
  if (!given(r.value)) { return 'Give a value to compare with'; }
  return '';
}

/**
 * A new row of the short form.
 * @param {{measures?: string[], bad?: string}} [env]
 * @returns {Object}
 */
export function defaultRow(env) { return { measure: ((env || {}).measures || [])[0] || '', op: 'lt', value: 0, colour: (env || {}).bad || '#b3261e' }; }

/**
 * A rule in a few words, for the card's heading and a screen reader ("MTM: colour scale", "Notional: icons, arrows", "MTM < 0").
 * @param {*} r a rule or a row of the short form
 * @returns {string}
 */
export function describe(r) {
  if (!r || typeof r !== 'object') { return 'not a rule'; }
  if (r.type === undefined && r.measure !== undefined) { const i = OPS.indexOf(r.op); return r.measure + (i < 0 ? '' : ' ' + OP_WORDS[i]) + (given(r.value) ? ' ' + r.value : ''); }
  const on = r.apply ? r.apply + ': ' : '';
  if (r.type === 'rule') { const i = OPS.indexOf(r.op); return on + (r.on ? 'when ' + r.on + ' ' : '') + (i < 0 ? '' : OP_WORDS[i]) + (given(r.value) ? ' ' + r.value : '') + (r.op === 'between' && given(r.to) ? ' and ' + r.to : ''); }
  if (r.type === 'gradient') { return on + 'colour scale' + (r.mid ? ', three colours' : ''); }
  if (r.type === 'icons') { return on + 'icons, ' + (r.icons || 'arrows') + (Array.isArray(r.thresholds) ? ' at ' + r.thresholds.join(' and ') : ''); }
  if (r.type === 'values') { return on + 'colour per value, ' + Object.keys(r.colours || {}).length + ' set'; }
  return on + String(r.type);
}

/**
 * The list moved: the rule at `from` placed at `to` (a new list; the same one when either is out of range).
 * @param {Array} list
 * @param {number} from
 * @param {number} to
 * @returns {Array}
 */
export function move(list, from, to) {
  if (from === to || from < 0 || to < 0 || from >= list.length || to >= list.length) { return list; }
  const out = list.slice(), x = out.splice(from, 1)[0];
  out.splice(to, 0, x);
  return out;
}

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
/* Forms from a schema, the model (tested in Node): a JSON-schema-like description of the fields (string, number, integer, money, boolean,
   date, time, date and time, date range, enum, array, object), their defaults, the conditions that show a field (when: another field equals, is in, is more than,
   is true; all, any, not), and validation with messages in words ("Notional must be at least 1,000", "Pick at most 3 desks", "Maturity
   must be after the trade date"). A field that is hidden is neither validated nor part of the value. Changes between two values (the
   four-eyes proposal's diff) are listed by path. Paths read "legs[1].notional". */
import { formatNumber, formatDate, isoDate, parseNumberText, isMasked } from '../../drishti-values/src/drishti_index.js';
import { isObject, tx } from '../../drishti-kernel/src/drishti_index.js';
import { parseTime, parseDateTime } from '../../drishti-inputs-dates/src/drishti_index.js';
import { identityMap, mapProblems } from './drishti_column-map-rules.js';

/**
 * The options of a formula field (widget: 'formula'): a one-line code editor in the field.
 * @typedef {Object} FormulaFieldOptions
 * @property {('rachana'|'yaml'|'json'|'python'|'javascript'|'html'|'text')} [mode='rachana'] the language
 * @property {function({word: string, line: string, ch: number, mode: string}): (Promise<Array>|Array)} [complete] the completion hook
 *   (a page's script)
 */

/**
 * The options of a textarea field (widget: 'textarea', or format: 'textarea').
 * @typedef {Object} TextareaFieldOptions
 * @property {number} [rows=3] the lines shown
 */

/**
 * A field of a form schema.
 * @typedef {Object} FieldSchema
 * @property {('string'|'number'|'integer'|'money'|'boolean'|'date'|'time'|'datetime'|'daterange'|'array'|'object'|'columnmap')} type money: a number
 *   shown grouped with its currency; time: "HH:MM"; datetime: "YYYY-MM-DDTHH:MM" in its timeZone
 * @property {string} [title] the label (default: the key in words)
 * @property {string} [description] help under the field
 * @property {*} [default]
 * @property {Array} [enum] the values allowed
 * @property {string[]} [enumLabels] words for each value
 * @property {number} [minimum]
 * @property {number} [maximum]
 * @property {number} [multipleOf]
 * @property {number} [minLength]
 * @property {number} [maxLength]
 * @property {string} [pattern] a regular expression the whole text must match
 * @property {string} [patternMessage] the words when it does not ("a book code such as RT-123")
 * @property {string} [format] number: a named display format; string: email, textarea, code
 * @property {string} [after] date: a field it must be after
 * @property {string} [before] date: a field it must be before
 * @property {Object} [when] the condition that shows it
 * @property {FieldSchema} [items] array: each item's schema
 * @property {number} [minItems]
 * @property {number} [maxItems]
 * @property {boolean} [uniqueItems]
 * @property {Object<string, FieldSchema>} [properties] object: its fields
 * @property {string[]} [required] object: the keys that must have a value
 * @property {string[]} [order] object: the order of its fields (default: as written)
 * @property {string} [widget] how it is drawn: text, textarea, select, radio, checkbox, switch, multiselect, combobox, tree, date, daterange, code, formula (one line, options.mode and options.complete), columnmap. An enum with up to three values is radios and with more a select; widget: 'select' (or 'radio') forces the one you want whatever the count
 * @property {(import('../../drishti-inputs-core/src/drishti_index.js').ComboboxOptions|import('../../drishti-inputs-core/src/drishti_index.js').TreePickerOptions|import('../../drishti-inputs-core/src/drishti_index.js').MultiSelectOptions|import('../../drishti-inputs-dates/src/drishti_index.js').DatePickerOptions|import('../../drishti-inputs-dates/src/drishti_index.js').TimePickerOptions|import('../../drishti-inputs-dates/src/drishti_index.js').DateTimePickerOptions|import('../../drishti-inputs-dates/src/drishti_index.js').DateRangeOptions|import('../../drishti-inputs-code/src/drishti_index.js').CodeEditorOptions|import('./drishti_column-map.js').ColumnMapOptions|FormulaFieldOptions|TextareaFieldOptions)} [options]
 *   the widget's own options, by widget: combobox ComboboxOptions (its source), tree TreePickerOptions (its nodes), multiselect
 *   MultiSelectOptions, date DatePickerOptions, time TimePickerOptions, datetime DateTimePickerOptions, daterange DateRangeOptions, code
 *   CodeEditorOptions, columnmap ColumnMapOptions (targets, columns, unique), formula FormulaFieldOptions, textarea TextareaFieldOptions.
 *   What the form sets itself (the value, the label, disabled, readOnly) wins over the same key here. A page's own widget (defineWidget,
 *   options.widgets) reads its options by code: a Sutra writes none for it
 * @property {boolean} [readOnly]
 * @property {string} [placeholder]
 * @property {string} [currency] money: its currency code (USD), or the key of the field that holds it (a sibling, or "/path")
 * @property {string} [timeZone] datetime: the zone named beside it
 * @property {number} [stepMinutes] time, datetime: the minutes between the times offered (default 15)
 * @property {string} [name] the name a surrounding server form submits the value under (hidden inputs; a native control carries it)
 * @property {*} [nameValue] boolean with a name: what is submitted when it is on (default "true")
 * @property {(string|Object<string, string>)} [hook] data attributes on the field's control: "format-title" is data-format-title="";
 *   an object sets each attribute the kernel's attrAllowed accepts (never an on* handler or a style; the hooks tutorials and tests find a
 *   field by)
 * @property {string} [step] the step (of the form's steps) the field belongs to
 * @property {string} [dependsOn] enum lists: the field whose chosen values narrow the values offered (see parents)
 * @property {Object<string, string[]>} [parents] enum lists: for each value, the values of dependsOn it goes with
 * @property {string} [optionHook] checkboxes and radios: each option's control gets data-<optionHook>="<value>"
 * @property {boolean} [allowEmpty] select: false leaves out the empty choice
 * @property {string} [emptyLabel] select: the words of the empty choice
 * @property {boolean} [lazy] text and numbers: the value changes when the field is left or Enter is pressed, not at each key
 * @property {boolean} [noLabel] a custom widget that draws its own label
 * @property {string} [addLabel] an array of objects: the words of its Add button
 * @property {(string|Object<string, string>)} [itemHook] an array of objects: data attributes on each item's group (as hook)
 * @property {(string|Object<string, string>)} [addHook] an array of objects: data attributes on its Add button (as hook)
 * @property {string} [parseMessage] the words when typed text does not read as the field's type (default: the form's own)
 */

/**
 * A key in words: tradeDate and TRADE_DATE read "Trade date".
 * @param {string} key
 * @returns {string}
 */
export function words(key) {
  const s = String(key).replace(/[_-]+/g, ' ').replace(/([a-z0-9])([A-Z])/g, '$1 $2').trim().toLowerCase();
  return s.charAt(0).toUpperCase() + s.slice(1);
}

/**
 * A path's parts: "legs[1].notional" is ['legs', 1, 'notional'].
 * @param {string} path
 * @returns {Array<(string|number)>}
 */
export function pathParts(path) {
  const out = [];
  String(path || '').replace(/([^.[\]]+)|\[(\d+)\]/g, (m, key, idx) => { out.push(idx !== undefined ? +idx : key); return m; });
  return out;
}

/**
 * The value at a path.
 * @param {Object} obj
 * @param {string} path
 * @returns {*}
 */
export function getPath(obj, path) { return pathParts(path).reduce((o, k) => (o === null || o === undefined ? undefined : o[k]), obj); }

/**
 * A copy of obj with the value at a path set (objects and arrays on the way are copied, never changed).
 * @param {Object} obj
 * @param {string} path
 * @param {*} value
 * @returns {Object}
 */
export function setPath(obj, path, value) {
  const parts = pathParts(path);
  const put = (o, i) => {
    const k = parts[i], base = Array.isArray(o) ? o.slice() : Object.assign({}, o);
    base[k] = i === parts.length - 1 ? value : put(o && o[k] !== undefined && o[k] !== null ? o[k] : (typeof parts[i + 1] === 'number' ? [] : {}), i + 1);
    return base;
  };
  return parts.length ? put(obj || {}, 0) : value;
}

/** @private the path of a sibling: a name relative to the field's object, or "/a.b" from the root */
function sibling(path, name) {
  if (name.charAt(0) === '/') { return name.slice(1); }
  const parts = String(path).split('.');
  parts.pop();
  return parts.concat([name]).join('.');
}

/**
 * Whether a condition holds for a field at a path: {field, equals | notEquals | in | notIn | gt | gte | lt | lte | truthy | falsy | empty},
 * {all: [...]}, {any: [...]}, {not: {...}}. field is a sibling's key, or "/path" from the root.
 * @param {Object} cond
 * @param {Object} values the whole form's value
 * @param {string} path the field the condition belongs to
 * @returns {boolean}
 */
export function conditionHolds(cond, values, path) {
  if (!cond) { return true; }
  if (cond.all) { return cond.all.every((c) => conditionHolds(c, values, path)); }
  if (cond.any) { return cond.any.some((c) => conditionHolds(c, values, path)); }
  if (cond.not) { return !conditionHolds(cond.not, values, path); }
  if (typeof cond.field !== 'string' || !cond.field) { return true; }
  const v = getPath(values, sibling(path, cond.field));
  if ('equals' in cond) { return v === cond.equals; }
  if ('notEquals' in cond) { return v !== cond.notEquals; }
  if (cond.in) { return cond.in.indexOf(v) >= 0; }
  if (cond.notIn) { return cond.notIn.indexOf(v) < 0; }
  if ('gt' in cond) { return v > cond.gt; }
  if ('gte' in cond) { return v >= cond.gte; }
  if ('lt' in cond) { return v < cond.lt; }
  if ('lte' in cond) { return v <= cond.lte; }
  if (cond.truthy) { return !!v && !(Array.isArray(v) && !v.length); }
  if (cond.falsy) { return !v || (Array.isArray(v) && !v.length); }
  if (cond.empty) { return v === undefined || v === null || v === '' || (Array.isArray(v) && !v.length); }
  return true;                                                  // a condition that cannot be read never hides a field (conditionProblems says what is wrong with it)
}

const CONDITION_WORDS = Object.freeze(['equals', 'notEquals', 'in', 'notIn', 'gt', 'gte', 'lt', 'lte', 'truthy', 'falsy', 'empty']);

/**
 * What is wrong with the `when` conditions of a schema, read once with the schema: a condition that is not an object, a test that is none of
 * equals, notEquals, in, notIn, gt, gte, lt, lte, truthy, falsy or empty (or all, any, not around others), a missing or non-text `field`, a
 * `field` that is not a field of the form (a name is a sibling of the field; "/a.b" is from the root), `all` and `any` that are not lists.
 * Each problem names the field and says why: a field with such a condition is shown (never silently hidden) and the form lists it.
 * @param {FieldSchema} schema an object schema
 * @returns {Array<{path: string, field: string, message: string}>}
 */
export function conditionProblems(schema) {
  const known = new Set(), asked = [];
  const walk = (sch, base) => fieldsOf(sch, base).forEach((f) => {
    known.add(f.path);
    if (f.field.when !== undefined) { asked.push(f); }
    if (f.field.type === 'object') { walk(f.field, f.path); }
    if (f.field.type === 'array' && f.field.items && f.field.items.type === 'object') { known.add(f.path + '[]'); walk(f.field.items, f.path + '[]'); }
  });
  walk(schema, '');
  const out = [];
  const flat = (p) => String(p).replace(/\[\d+\]/g, '[]');
  const check = (c, f) => {
    const say = (m) => out.push({ path: f.path, field: f.label, message: f.label + ': ' + m });
    if (!c || typeof c !== 'object' || Array.isArray(c)) { say(tx('its "when" must be an object such as {field, equals}')); return; }
    if (c.all !== undefined || c.any !== undefined) {
      ['all', 'any'].forEach((k) => { if (c[k] !== undefined) { if (Array.isArray(c[k])) { c[k].forEach((x) => check(x, f)); } else { say(tx('"{x}" in its "when" must be a list of conditions', { x: k })); } } });
      return;
    }
    if (c.not !== undefined) { check(c.not, f); return; }
    const word = CONDITION_WORDS.filter((w) => w in c);
    if (!word.length) { const bad = Object.keys(c).filter((k) => k !== 'field'); say(tx('its "when" has {x}; use {x2}', { x: (bad.length ? 'no known test ("' + bad.join('", "') + '" is not one)' : 'no test'), x2: CONDITION_WORDS.join(', ') })); }
    if (typeof c.field !== 'string' || !c.field) { say(tx('its "when" names no field to look at')); return; }
    const target = flat(c.field.charAt(0) === '/' ? c.field.slice(1) : sibling(f.path, c.field));
    if (!known.has(target)) { say(tx('its "when" looks at "{field}", which is not a field of this form', { field: c.field })); }
  };
  asked.forEach((f) => check(f.field.when, f));
  return out;
}

/**
 * The fields of an object schema in order, each with its key, path, label and whether it is required.
 * @param {FieldSchema} schema an object schema
 * @param {string} [base] the object's path
 * @returns {Array<{key: string, path: string, field: FieldSchema, label: string, required: boolean}>}
 */
export function fieldsOf(schema, base) {
  const props = schema.properties || {}, req = schema.required || [];
  const keys = (schema.order || []).concat(Object.keys(props).filter((k) => (schema.order || []).indexOf(k) < 0));
  return keys.filter((k) => props[k]).map((k) => ({ key: k, path: base ? base + '.' + k : k, field: props[k], label: props[k].title || words(k), required: req.indexOf(k) >= 0 }));
}

/**
 * A schema's starting value: every default, objects filled in, arrays at their minItems.
 * @param {FieldSchema} schema
 * @returns {*}
 */
export function defaults(schema) {
  if (schema.default !== undefined) { return JSON.parse(JSON.stringify(schema.default)); }
  switch (schema.type) {
    case 'object': { const o = {}; fieldsOf(schema).forEach((f) => { const d = defaults(f.field); if (d !== undefined) { o[f.key] = d; } }); return o; }
    case 'array': return Array.from({ length: schema.minItems || 0 }, () => defaults(schema.items || { type: 'string' }));
    case 'boolean': return false;
    case 'columnmap': return schema.options && schema.options.targets ? identityMap(schema.options.targets, schema.options.columns) : {};
    default: return undefined;
  }
}

function blank(v) { return v === undefined || v === null || v === '' || (Array.isArray(v) && !v.length) || (typeof v === 'number' && isNaN(v)); }
function num(v, field) { return field && field.format ? formatNumber(v, { decimals: /\d/.test(field.format) ? +field.format.replace(/\D/g, '') : undefined }) : formatNumber(v, { maxDecimals: 6 }); }
function listWords(xs) { return xs.length <= 1 ? xs.join('') : xs.slice(0, -1).join(', ') + ' or ' + xs[xs.length - 1]; }
function enumLabel(field, v) { const i = (field.enum || []).indexOf(v); return field.enumLabels && i >= 0 ? field.enumLabels[i] : String(v); }

/**
 * One field's problem in words, or null (its own rules; not the fields inside it).
 * @param {FieldSchema} field
 * @param {*} v
 * @param {{label: string, required: boolean, values: Object, path: string, labelOf: function(string): string}} c
 * @returns {?string}
 */
export function fieldProblem(field, v, c) {
  const L = c.label;
  if (field.type === 'columnmap') {                 // a mapping of local columns on the caller's: its own rules (options.targets, columns, unique)
    const bad = mapProblems(field.options || {}, v);
    return bad.length ? bad[0].message + (bad.length > 1 ? ' (and ' + (bad.length - 1) + ' more)' : '') : null;
  }
  if ((blank(v) && !(Array.isArray(v) && field.minItems)) || (field.type === 'boolean' && v === false && c.required && field.widget === 'checkbox')) {
    if (!c.required) { return null; }
    return field.type === 'array' || field.widget === 'multiselect' ? 'Pick at least one for ' + L.toLowerCase() : field.enum || field.widget === 'combobox' || field.widget === 'tree' ? 'Pick ' + L.toLowerCase() : L + ' is required';
  }
  if (field.enum && field.type !== 'array' && field.enum.indexOf(v) < 0) { return L + ' must be one of ' + listWords(field.enum.map((x) => enumLabel(field, x))); }
  switch (field.type) {
    case 'integer':
    case 'money':
    case 'number': {
      if (typeof v !== 'number' || isNaN(v)) { return L + ' must be a number'; }
      if (field.type === 'integer' && !Number.isInteger(v)) { return L + ' must be a whole number'; }
      if (field.minimum !== undefined && v < field.minimum) { return L + ' must be at least ' + num(field.minimum, field); }
      if (field.maximum !== undefined && v > field.maximum) { return L + ' must be at most ' + num(field.maximum, field); }
      if (field.exclusiveMinimum !== undefined && v <= field.exclusiveMinimum) { return L + ' must be more than ' + num(field.exclusiveMinimum, field); }
      if (field.multipleOf && Math.abs(v / field.multipleOf - Math.round(v / field.multipleOf)) > 1e-9) { return L + ' must be a multiple of ' + num(field.multipleOf, field); }
      return null;
    }
    case 'string': {
      const s = String(v);
      if (field.minLength && s.length < field.minLength) { return L + ' needs at least ' + field.minLength + ' characters'; }
      if (field.maxLength && s.length > field.maxLength) { return L + ' may have at most ' + field.maxLength + ' characters (it has ' + s.length + ')'; }
      if (field.pattern && !new RegExp('^(?:' + field.pattern + ')$').test(s)) { return L + ' must look like ' + (field.patternMessage || 'the pattern ' + field.pattern); }
      if (field.format === 'email' && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(s)) { return L + ' must be an email address'; }
      return null;
    }
    case 'date': {
      const d = isoDate(v);
      if (!d) { return L + ' must be a date'; }
      const cmp = (other, after) => {
        const p = sibling(c.path, other), o = isoDate(getPath(c.values, p));
        if (!o) { return null; }
        const ok = after ? d > o : d < o;
        return ok ? null : L + ' must be ' + (after ? 'after ' : 'before ') + (c.labelOf ? c.labelOf(p) : words(other)).toLowerCase() + ' (' + formatDate(o, 'd MMM yyyy') + ')';
      };
      if (field.minimum && d < field.minimum) { return L + ' must be on or after ' + formatDate(field.minimum, 'd MMM yyyy'); }
      if (field.maximum && d > field.maximum) { return L + ' must be on or before ' + formatDate(field.maximum, 'd MMM yyyy'); }
      return (field.after && cmp(field.after, true)) || (field.before && cmp(field.before, false)) || null;
    }
    case 'time': {
      const t = parseTime(v);
      if (!t) { return L + ' must be a time such as 14:05'; }
      if (field.minimum && t < field.minimum) { return L + ' must be at or after ' + field.minimum; }
      if (field.maximum && t > field.maximum) { return L + ' must be at or before ' + field.maximum; }
      return null;
    }
    case 'datetime': {
      const t = parseDateTime(v);
      if (!t) { return L + ' must be a date and a time such as 2026-12-31 17:00'; }
      if (field.minimum && t < field.minimum) { return L + ' must be on or after ' + field.minimum.replace('T', ' '); }
      if (field.maximum && t > field.maximum) { return L + ' must be on or before ' + field.maximum.replace('T', ' '); }
      for (const [other, after] of [[field.after, true], [field.before, false]]) {
        if (!other) { continue; }
        const p = sibling(c.path, other), o = parseDateTime(getPath(c.values, p)) || (isoDate(getPath(c.values, p)) ? isoDate(getPath(c.values, p)) + 'T00:00' : null);
        if (o && (after ? t <= o : t >= o)) { return L + ' must be ' + (after ? 'after ' : 'before ') + (c.labelOf ? c.labelOf(p) : words(other)).toLowerCase() + ' (' + o.replace('T', ' ') + ')'; }
      }
      return null;
    }
    case 'daterange': return v.from && v.to && v.from > v.to ? L + ': the start must not be after the end' : null;
    case 'array': {
      const n = v.length, what = L.toLowerCase();
      if (field.minItems && n < field.minItems) { return 'Pick at least ' + field.minItems + ' for ' + what + ' (' + n + ' now)'; }
      if (field.maxItems && n > field.maxItems) { return 'Pick at most ' + field.maxItems + ' for ' + what + ' (' + n + ' now)'; }
      if (field.uniqueItems && new Set(v.map((x) => JSON.stringify(x))).size !== n) { return L + ' has the same entry twice'; }
      if (field.items && field.items.enum) { const bad = v.filter((x) => field.items.enum.indexOf(x) < 0); if (bad.length) { return L + ': ' + bad.join(', ') + ' is not allowed'; } }
      return null;
    }
    default: return null;
  }
}

/**
 * A money field's currency: its fixed code, or what the field it names holds.
 * @param {FieldSchema} field
 * @param {Object} values the whole form's value
 * @param {string} path the money field's path
 * @returns {string}
 */
export function currencyOf(field, values, path) {
  const c = field.currency || '';
  if (/^[A-Z]{3}$/.test(c)) { return c; }
  const v = c ? getPath(values, sibling(path, c)) : null;
  return v ? String(v) : '';
}

/**
 * The values an enum list offers now: those whose parents include a value chosen in the field it depends on (all when none is chosen).
 * @param {FieldSchema} field
 * @param {Object} values
 * @param {string} path
 * @returns {Array}
 */
export function offeredValues(field, values, path) {
  const list = field.enum || (field.items && field.items.enum) || [];
  if (!field.dependsOn || !field.parents) { return list; }
  const chosen = getPath(values, sibling(path, field.dependsOn));
  const picked = Array.isArray(chosen) ? chosen.map(String) : chosen === undefined || chosen === null || chosen === '' ? [] : [String(chosen)];
  if (!picked.length) { return list; }
  return list.filter((v) => (field.parents[v] || []).some((p) => picked.indexOf(String(p)) >= 0));
}

/**
 * Validates a value against a schema: every shown field's problem, by path.
 * @param {FieldSchema} schema the form's object schema
 * @param {Object} values
 * @returns {{ok: boolean, errors: Object<string, string>}}
 */
export function validate(schema, values) {
  const errors = {}, labels = {};
  const label = (p) => labels[p] || words(String(p).split('.').pop());
  const visit = (sch, base) => {
    fieldsOf(sch, base).forEach((f) => {
      labels[f.path] = f.label;
      if (!conditionHolds(f.field.when, values, f.path)) { return; }
      const v = getPath(values, f.path);
      if (isMasked(v)) { return; }                                  // a restricted value is not the person's to fix: nothing to validate
      const why = fieldProblem(f.field, v, { label: f.label, required: f.required, values: values, path: f.path, labelOf: label });
      if (why) { errors[f.path] = why; }
      if (f.field.type === 'object' && v) { visit(f.field, f.path); }
      if (f.field.type === 'array' && f.field.items && f.field.items.type === 'object' && Array.isArray(v)) {
        v.forEach((item, i) => visit(f.field.items, f.path + '[' + i + ']'));
      }
    });
  };
  fieldsOf(schema).forEach((f) => { labels[f.path] = f.label; });
  visit(schema, '');
  return { ok: !Object.keys(errors).length, errors: errors };
}

/**
 * The value without the fields that are hidden (what a form submits).
 * @param {FieldSchema} schema
 * @param {Object} values
 * @returns {Object}
 */
export function visibleValue(schema, values) {
  const strip = (sch, v, base) => {
    if (!v || typeof v !== 'object') { return v; }
    const out = {};
    fieldsOf(sch, base).forEach((f) => {
      if (!conditionHolds(f.field.when, values, f.path) || v[f.key] === undefined || isMasked(v[f.key])) { return; }   // a restricted value is never submitted
      const x = v[f.key];
      if (f.field.type === 'object') { out[f.key] = strip(f.field, x, f.path); }
      else if (f.field.type === 'array' && f.field.items && f.field.items.type === 'object' && Array.isArray(x)) { out[f.key] = x.map((it, i) => strip(f.field.items, it, f.path + '[' + i + ']')); }
      else { out[f.key] = x; }
    });
    return out;
  };
  return strip(schema, values, '');
}

/**
 * What changed between two values, leaf by leaf (a four-eyes proposal's diff); a restricted value on either side is left out.
 * @param {*} before
 * @param {*} after
 * @param {string} [base]
 * @returns {Array<{path: string, old: *, value: *}>}
 */
export function changes(before, after, base) {
  const out = [], p = base || '';
  if (isMasked(before) || isMasked(after)) { return out; }                                // a restricted value was never the person's: no change to show
  if (isObject(before) || isObject(after)) {
    const keys = new Set(Object.keys(before || {}).concat(Object.keys(after || {})));
    keys.forEach((k) => out.push.apply(out, changes((before || {})[k], (after || {})[k], p ? p + '.' + k : k)));
    return out;
  }
  if (JSON.stringify(before) !== JSON.stringify(after)) { out.push({ path: p, old: before, value: after }); }
  return out;
}

/**
 * Reads typed text as a field's value: numbers with grouping, a true minus, k, m and bn, percentages; integers; booleans; dates (ISO).
 * Returns {value} or {error} in words.
 * @param {FieldSchema} field
 * @param {string} text
 * @param {string} [label]
 * @returns {{value: *, error: ?string}}
 */
export function parseField(field, text, label) {
  const t = String(text === undefined || text === null ? '' : text).trim(), L = label || field.title || 'The value';
  if (!t) { return { value: undefined, error: null }; }
  if (field.type === 'number' || field.type === 'integer' || field.type === 'money') {
    const v = parseNumberText(t);
    if (v === null) { return { value: undefined, error: L + ' must be a number, such as 1,250,000 or 1.25m' }; }
    return { value: v, error: null };
  }
  if (field.type === 'boolean') { return { value: /^(true|yes|y|1|on)$/i.test(t), error: null }; }
  if (field.type === 'date') { const d = isoDate(t); return d ? { value: d, error: null } : { value: undefined, error: L + ' must be a date such as 2026-11-06' }; }
  if (field.type === 'time') { const x = parseTime(t); return x ? { value: x, error: null } : { value: undefined, error: L + ' must be a time such as 14:05' }; }
  if (field.type === 'datetime') { const x = parseDateTime(t); return x ? { value: x, error: null } : { value: undefined, error: L + ' must be a date and a time such as 2026-12-31 17:00' }; }
  return { value: t, error: null };
}

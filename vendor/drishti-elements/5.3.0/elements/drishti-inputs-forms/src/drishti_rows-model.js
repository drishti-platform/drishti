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
/* The rules of the rows field that need no page (Elements 5.3; Rachana level 1.13, 2.21.7): the field's description as a form schema, the
   server's problem paths as the form's paths, and whether two lists of records are the same. */

/** The most fields of a row, and the most records of a list. */
export const MAX_FIELDS = 20;
export const MAX_ROWS = 200;

/** The field types a row does not take. */
const NOT_IN_ROWS = Object.freeze(['rows', 'file', 'password', 'code', 'hidden']);

/** @private a whole number kept to [lo, hi], or the fallback */
function whole(v, lo, hi, fallback) {
  const n = v === null || v === undefined || v === '' ? NaN : Number(v);
  return Number.isFinite(n) ? Math.max(lo, Math.min(hi, Math.trunc(n))) : fallback;
}

/** @private one field of a row as a form schema property */
function property(f) {
  const p = { title: String(f.label || f.id) };
  const type = String(f.type || 'text');
  if (type === 'number' || type === 'integer' || type === 'boolean') { p.type = type; }
  else if (type === 'money') { p.type = 'money'; p.currency = String(f.currency || ''); }
  else if (type === 'date' || type === 'time' || type === 'datetime') { p.type = type; }
  else { p.type = 'string'; if (type === 'textarea') { p.widget = 'textarea'; } }
  if (type === 'enum') {
    const list = (Array.isArray(f.options) ? f.options : []).map((x) => (x && typeof x === 'object' ? x : { value: x, label: x }));
    p.enum = list.map((x) => x.value);
    p.enumLabels = list.map((x) => String(x.label === undefined ? x.value : x.label));
  }
  if (f.readonly) { p.readOnly = true; }
  return p;
}

/**
 * The form schema of a rows field: one property `rows`, an array of objects. Fields a row does not take are left out (the compiler refuses
 * them: RCH-2336); `required: true` on the field is min 1.
 * @param {Object} o fields, min, max, required, label, itemLabel
 * @param {string} item the default word for one record
 * @param {string} list the default words for the list
 * @returns {Object}
 */
export function rowsSchema(o, item, list) {
  const properties = {}, required = [], order = [];
  (Array.isArray(o.fields) ? o.fields : []).filter((f) => f && f.id && !NOT_IN_ROWS.includes(f.type) && !Object.prototype.hasOwnProperty.call(properties, f.id)).slice(0, MAX_FIELDS).forEach((f) => {
    properties[f.id] = property(f);
    order.push(f.id);
    if (f.required) { required.push(f.id); }
  });
  if (!order.length) { throw new Error('rows need at least one field'); }
  const max = whole(o.max, 1, MAX_ROWS, 50), min = whole(o.min, 0, max, o.required ? 1 : 0);
  return {
    type: 'object',
    properties: { rows: { type: 'array', title: String(o.label || list), minItems: min, maxItems: max,
      items: { type: 'object', title: String(o.itemLabel || item), properties: properties, required: required, order: order } } },
  };
}

/**
 * The server's problems as the form's paths: `<name>[3].amount` is `rows[3].amount`, `<name>` is `rows`; other fields' problems are left out.
 * @param {Object<string, string>} problems
 * @param {string} [name] the field's id (default 'rows')
 * @returns {Object<string, string>}
 */
export function rowsProblems(problems, name) {
  const id = name || 'rows', out = {};
  Object.keys(problems || {}).forEach((p) => {
    if (p === id || p.startsWith(id + '[')) { out['rows' + p.slice(id.length)] = String(problems[p]); }
  });
  return out;
}

/**
 * Whether two lists of records hold the same values (an unset value and an absent key are the same).
 * @param {Object[]} a
 * @param {Object[]} b
 * @returns {boolean}
 */
export function sameRows(a, b) {
  const text = (list) => JSON.stringify(list.map((r) => Object.keys(r).filter((k) => r[k] !== undefined).sort().map((k) => [k, r[k]])));
  return text(a) === text(b);
}

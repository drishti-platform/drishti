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
/* The look of one grid, set by parameters and rules (grid parity E38): theme parameters for this grid only (spacing, borders, stripes, type), a row height
   of any size, and class rules, row and cell, written as data. Pure functions: the view draws what they return; nothing here touches a page. */

/** The theme parameters of a grid and the CSS custom property each one sets on that grid's element only (no other grid, no page). */
export const THEME_PARAMETERS = Object.freeze({
  spacing: '--dg-pad-x',          // the cell's side padding: a length (8px)
  headSpacing: '--dg-head-pad-x', // the heading's side padding
  fontSize: '--dg-font-size',     // the size of the text in the body
  rowLine: '--dg-row-line',       // the line under a row: a colour (transparent for none)
  columnLine: '--dg-col-line',    // the line between headings
  stripe: '--dg-stripe',          // the background of every second leaf row: a colour
  hover: '--dg-hover',            // the hovered row's tint
  headBackground: '--dg-head-bg', // the heading's background
  accent: '--dg-accent'           // the focus ring and the selection's tint
});

/** The smallest row height (px) a grid takes. */
export const ROW_HEIGHT_MIN = 16;
/** The largest row height (px) a grid takes. */
export const ROW_HEIGHT_MAX = 160;

const VALUE = /^[#\w.%, ()-]{1,80}$/;
const FORBIDDEN = /url|expression|var\(\s*--(?!d-)/i;

/**
 * The parameters of a theme that are not valid, in words (none: an empty list). A value is a plain length or colour (letters, digits, #, %, ., commas,
 * brackets; no url, no expression, no variable that is not a Drishti token).
 * @param {Object<string, string|number>} params
 * @returns {string[]}
 */
export function themeProblems(params) {
  const out = [];
  Object.keys(params || {}).forEach((k) => {
    if (!THEME_PARAMETERS[k]) { out.push('No theme parameter ' + k + ' (' + Object.keys(THEME_PARAMETERS).join(', ') + ')'); return; }
    const v = params[k];
    if (v === null || v === undefined || v === '') { return; }        // cleared
    const s = typeof v === 'number' ? v + 'px' : String(v);
    if (!VALUE.test(s) || FORBIDDEN.test(s)) { out.push('The value of ' + k + ' is a plain length or colour'); }
  });
  return out;
}

/**
 * The style of a theme: custom property to value, for the parameters that are set (a cleared one is left out). Throws on a problem.
 * @param {Object<string, string|number>} params
 * @returns {Object<string, string>}
 */
export function themeStyle(params) {
  const bad = themeProblems(params);
  if (bad.length) { throw new Error(bad.join('; ')); }
  const out = {};
  Object.keys(params || {}).forEach((k) => {
    const v = params[k];
    if (v === null || v === undefined || v === '') { return; }
    out[THEME_PARAMETERS[k]] = typeof v === 'number' ? v + 'px' : String(v);
  });
  return out;
}

/**
 * A row height in pixels (a whole number, 16 to 160), or null for the density's own.
 * @param {number|null|undefined} px
 * @returns {?number}
 */
export function rowHeightOf(px) {
  if (px === null || px === undefined) { return null; }
  const n = Math.round(Number(px));
  if (!Number.isFinite(n) || n < ROW_HEIGHT_MIN || n > ROW_HEIGHT_MAX) { throw new Error('A row height is ' + ROW_HEIGHT_MIN + ' to ' + ROW_HEIGHT_MAX + ' px'); }
  return n;
}

const OPS = {
  eq: (a, b) => a === b || (a !== null && b !== null && a !== undefined && b !== undefined && String(a) === String(b)),
  ne: (a, b) => !OPS.eq(a, b),
  gt: (a, b) => a !== null && a !== undefined && Number(a) > Number(b),
  ge: (a, b) => a !== null && a !== undefined && Number(a) >= Number(b),
  lt: (a, b) => a !== null && a !== undefined && Number(a) < Number(b),
  le: (a, b) => a !== null && a !== undefined && Number(a) <= Number(b),
  in: (a, b) => Array.isArray(b) && b.some((x) => OPS.eq(a, x)),
  between: (a, b) => Array.isArray(b) && a !== null && a !== undefined && Number(a) >= Number(b[0]) && Number(a) <= Number(b[1]),
  empty: (a) => a === null || a === undefined || a === '',
  filled: (a) => !(a === null || a === undefined || a === '')
};

/**
 * A rule written as data (what compileRule reads): `{field, op, value}` (a row rule names a field; a cell rule leaves it out and tests the cell's
 * own value; in takes a list, between two ends), a list of rules (all must hold), `{any: [rules]}` or `{not: rule}`.
 * @typedef {({field?: string, op: ('eq'|'ne'|'gt'|'ge'|'lt'|'le'|'in'|'between'|'empty'|'filled'), value?: ((string|number|boolean|null)|Array<(string|number|boolean|null)>)}|DataRule[]|{any: DataRule[]}|{not: DataRule})} DataRule
 */

/** The comparisons a class rule written as data uses. */
export const CLASS_RULE_OPS = Object.freeze(Object.keys(OPS));

/**
 * One class rule written as data: `{field, op, value}` (a row rule names a field; a cell rule leaves it out and tests the cell's own value), a list of
 * them (all must hold), or `{any: [rules]}`; a function is kept as it is (value or row, and the row).
 * @param {(Function|DataRule)} rule
 * @param {boolean} cell true for a cell rule (the value is the cell's)
 * @returns {function(*, Object, number): boolean}
 */
export function compileRule(rule, cell) {
  if (typeof rule === 'function') { return rule; }
  if (Array.isArray(rule)) { const all = rule.map((r) => compileRule(r, cell)); return (v, row, i) => all.every((f) => f(v, row, i)); }
  if (rule && Array.isArray(rule.any)) { const any = rule.any.map((r) => compileRule(r, cell)); return (v, row, i) => any.some((f) => f(v, row, i)); }
  if (rule && rule.not) { const f = compileRule(rule.not, cell); return (v, row, i) => !f(v, row, i); }
  if (!rule || !OPS[rule.op]) { throw new Error('A class rule is a function, a list, or {field, op, value} with op one of ' + CLASS_RULE_OPS.join(', ')); }
  const op = OPS[rule.op];
  return (v, row) => op(rule.field ? (row || {})[rule.field] : v, rule.value);
}

const CLASS_NAME = /^[A-Za-z_][\w-]*$/;

/**
 * The class names whose rule holds for a row or a cell. `rules` is a list of `{when, class}`, the form of a cell's `cellRules` and of a
 * grid's `rowRules` (a class name of letters, digits, - and _ only; the others are dropped); a map `{className: rule}` is read as the same
 * list. A rule that throws does not hold.
 * @param {(Array<{when: (Function|DataRule), class: string}>|Object<string, (Function|DataRule)>)} rules
 * @param {*} value the cell's value (a row rule: the row)
 * @param {Object} row
 * @param {number} index the row's place
 * @param {boolean} [cell=false]
 * @returns {string}
 */
export function classesFor(rules, value, row, index, cell) {
  if (!rules) { return ''; }
  const list = Array.isArray(rules) ? rules : Object.keys(rules).map((k) => ({ when: rules[k], class: k }));
  const out = [];
  list.forEach((r) => {
    const name = r && r.class;
    if (typeof name !== 'string' || !CLASS_NAME.test(name)) { return; }
    try {
      const rule = r.when;
      if (typeof rule === 'function' ? (cell ? rule(value, row) : rule(row, index)) : compileRule(rule, !!cell)(cell ? value : row, row, index)) { out.push(name); }
    } catch (e) { /* a rule that fails does not hold */ }
  });
  return out.join(' ');
}

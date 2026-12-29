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
/* The advanced filter (grid parity E25): a condition over several columns, nested with AND, OR and NOT, written as text or kept as a tree.
   Text:   Desk = 'RATES' AND (Qty > 5 OR Qty < -5) AND NOT Trader contains "ao"
   Forms:  column (= == != <> > >= < <=) value · column contains / not contains / startsWith / endsWith value · column in (a, b) · column between a and b ·
           column is blank / is not blank; a column is its id, field or heading (in [brackets] or quotes when it has spaces); words are not case-sensitive.
   Tree:   {join: 'and'|'or', conditions: [...]} · {not: true, condition} · a leaf {column, op, value, valueTo, values}. The tree is the one thing kept;
   the text is made from it (formatAdvanced) and read back (parseAdvanced). Each leaf is tested by the column filters of drishti-values. */
import { passes } from '../../drishti-values/src/drishti_index.js';

const WORD_OPS = { contains: 'contains', startswith: 'startsWith', endswith: 'endsWith', in: 'in' };
const SYMBOLS = { '=': 'equals', '==': 'equals', '!=': 'notEquals', '<>': 'notEquals', '>': 'gt', '>=': 'gte', '<': 'lt', '<=': 'lte' };
const TEXTS = { equals: '=', notEquals: '!=', gt: '>', gte: '>=', lt: '<', lte: '<=', contains: 'contains', notContains: 'not contains', startsWith: 'startsWith', endsWith: 'endsWith' };

/** @private the tokens of a text: {t: 'word'|'str'|'num'|'op'|'(' |')' |',', v, at} */
function tokens(text) {
  const out = [], s = String(text);
  let i = 0;
  while (i < s.length) {
    const c = s[i];
    if (/\s/.test(c)) { i++; continue; }
    if (c === '(' || c === ')' || c === ',') { out.push({ t: c, v: c, at: i }); i++; continue; }
    if (c === '\'' || c === '"') {
      let j = i + 1, v = '';
      while (j < s.length && s[j] !== c) { v += s[j] === '\\' && j + 1 < s.length ? s[++j] : s[j]; j++; }
      if (j >= s.length) { throw new Error('a quote opened at ' + (i + 1) + ' is not closed'); }
      out.push({ t: 'str', v: v, at: i }); i = j + 1; continue;
    }
    if (c === '[') {
      const j = s.indexOf(']', i);
      if (j < 0) { throw new Error('a [ opened at ' + (i + 1) + ' is not closed'); }
      out.push({ t: 'field', v: s.slice(i + 1, j), at: i }); i = j + 1; continue;
    }
    const sym = /^(==|!=|<>|>=|<=|=|>|<)/.exec(s.slice(i));
    if (sym) { out.push({ t: 'op', v: sym[1], at: i }); i += sym[1].length; continue; }
    const w = /^[^\s()=,<>!'"[\]]+/.exec(s.slice(i));
    if (!w) { throw new Error('unexpected "' + c + '" at ' + (i + 1)); }
    out.push({ t: 'word', v: w[0], at: i }); i += w[0].length;
  }
  return out;
}

/**
 * Reads the text of an advanced filter into its tree.
 * @param {string} text
 * @param {{all: function(): Object[]}} columns the grid's columns (its ColumnModel)
 * @returns {?Object} the tree, or null for an empty text
 * @throws {Error} with the words of what is wrong and where
 */
export function parseAdvanced(text, columns) {
  const toks = tokens(text);
  if (!toks.length) { return null; }
  const cols = columns.all().filter((c) => !c.system);
  let p = 0;
  const peek = () => toks[p], word = (w) => toks[p] && toks[p].t === 'word' && toks[p].v.toLowerCase() === w;
  const fail = (m) => { throw new Error(m); };
  const find = (name) => {
    const n = String(name).toLowerCase();
    const c = cols.find((x) => String(x.id).toLowerCase() === n) || cols.find((x) => String(x.field).toLowerCase() === n) || cols.find((x) => String(x.header).toLowerCase() === n);
    if (!c) { fail('no column "' + name + '"'); }
    return c;
  };
  const value = (col) => {
    const t = toks[p++];
    if (!t || (t.t !== 'word' && t.t !== 'str')) { return fail('a value is missing' + (t ? ' at ' + (t.at + 1) : ' at the end')); }
    if (col.type === 'number' && (t.v === '' || isNaN(Number(t.v)))) { fail('"' + t.v + '" is not a number (' + col.header + ')'); }
    return t.v;
  };
  const cond = () => {
    const f = toks[p++];
    if (!f || (f.t !== 'word' && f.t !== 'str' && f.t !== 'field')) { return fail('a column is expected' + (f ? ' at ' + (f.at + 1) : ' at the end')); }
    const col = find(f.v), leaf = { column: col.id };
    const o = peek();
    if (!o) { return fail('what to test ' + col.header + ' for is missing'); }
    if (o.t === 'op') { p++; leaf.op = SYMBOLS[o.v]; leaf.value = value(col); return leaf; }
    if (word('not')) {
      p++;
      if (word('contains')) { p++; leaf.op = 'notContains'; leaf.value = value(col); return leaf; }
      if (word('in')) { p++; leaf.op = 'notIn'; leaf.values = list(col); return leaf; }
      return fail('after not: contains or in');
    }
    if (word('is')) {
      p++;
      const neg = word('not');
      if (neg) { p++; }
      if (!word('blank')) { fail('after is: blank or not blank'); }
      p++; leaf.op = neg ? 'notBlank' : 'blank'; return leaf;
    }
    if (word('between')) { p++; leaf.op = 'between'; leaf.value = value(col); if (!word('and')) { fail('between a and b: and is missing'); } p++; leaf.valueTo = value(col); return leaf; }
    const key = o.t === 'word' ? WORD_OPS[o.v.toLowerCase()] : null;
    if (!key) { return fail('"' + o.v + '" is not a test (= != > >= < <= contains startsWith endsWith in between is blank)'); }
    p++;
    if (key === 'in') { leaf.op = 'in'; leaf.values = list(col); return leaf; }
    leaf.op = key; leaf.value = value(col); return leaf;
  };
  const list = (col) => {
    if (!peek() || peek().t !== '(') { fail('in ( a, b, ... ): the ( is missing'); }
    p++;
    const vs = [];
    while (peek() && peek().t !== ')') { vs.push(value(col)); if (peek() && peek().t === ',') { p++; } }
    if (!peek()) { fail('the list is not closed'); }
    p++;
    return vs;
  };
  const atom = () => {
    if (peek() && peek().t === '(') {
      p++;
      const e = or();
      if (!peek() || peek().t !== ')') { fail('a ( is not closed'); }
      p++;
      return e;
    }
    return cond();
  };
  const not = () => { if (word('not')) { p++; return { not: true, condition: not() }; } return atom(); };
  const chain = (next, w) => {
    const parts = [next()];
    while (word(w)) { p++; parts.push(next()); }
    return parts.length === 1 ? parts[0] : { join: w, conditions: parts };
  };
  const and = () => chain(not, 'and');
  const or = () => chain(and, 'or');
  const tree = or();
  if (p < toks.length) { fail('"' + toks[p].v + '" at ' + (toks[p].at + 1) + ' does not belong here'); }
  return tree;
}

const quote = (v) => (/^-?\d+(\.\d+)?$/.test(String(v)) || /^[A-Za-z_][\w.-]*$/.test(String(v)) ? String(v) : '\'' + String(v).replace(/\\/g, '\\\\').replace(/'/g, '\\\'') + '\'');

/**
 * The text of an advanced filter's tree.
 * @param {?Object} tree
 * @param {{get: function(string): Object}} columns
 * @returns {string}
 */
export function formatAdvanced(tree, columns) {
  const name = (id) => { const c = columns.get(id), h = c ? c.header : id; return /^[A-Za-z_][\w.-]*$/.test(h) ? h : '[' + h + ']'; };
  const one = (n, top) => {
    if (!n) { return ''; }
    if (n.not) { return 'NOT ' + (n.condition && (n.condition.join || n.condition.not) ? '(' + one(n.condition, true) + ')' : one(n.condition, true)); }
    if (n.join) { const t = n.conditions.map((x) => one(x, false)).join(' ' + n.join.toUpperCase() + ' '); return top ? t : '(' + t + ')'; }
    const c = name(n.column);
    if (n.op === 'blank') { return c + ' is blank'; }
    if (n.op === 'notBlank') { return c + ' is not blank'; }
    if (n.op === 'between') { return c + ' between ' + quote(n.value) + ' and ' + quote(n.valueTo); }
    if (n.op === 'in' || n.op === 'notIn') { return c + (n.op === 'notIn' ? ' not in (' : ' in (') + (n.values || []).map(quote).join(', ') + ')'; }
    return c + ' ' + (TEXTS[n.op] || n.op) + ' ' + quote(n.value);
  };
  return one(tree, true);
}

/**
 * A test of a row from an advanced filter's tree.
 * @param {?Object} tree
 * @param {{get: function(string): Object}} columns
 * @param {function(Object, Object): *} value a row's value in a column
 * @returns {?function(Object): boolean} null for no tree
 */
export function compileAdvanced(tree, columns, value) {
  if (!tree) { return null; }
  const leaf = (n) => {
    const col = columns.get(n.column);
    if (!col) { throw new Error('no column ' + n.column); }
    const kind = col.type === 'number' ? 'number' : col.type === 'date' ? 'date' : 'text';
    let f;
    if (n.op === 'blank' || n.op === 'notBlank') { f = { type: 'blank', op: n.op }; }
    else if (n.op === 'in' || n.op === 'notIn') { f = { type: 'set', values: n.values || [] }; }
    else { f = { type: kind, op: n.op, value: n.value, valueTo: n.valueTo }; }
    const neg = n.op === 'notIn';
    return (row) => { const ok = passes(value(row, col), f); return neg ? !ok : ok; };
  };
  const build = (n) => {
    if (n.not) { const c = build(n.condition); return (r) => !c(r); }
    if (n.join) { const parts = n.conditions.map(build); return n.join === 'or' ? (r) => parts.some((f) => f(r)) : (r) => parts.every((f) => f(r)); }
    return leaf(n);
  };
  return build(tree);
}

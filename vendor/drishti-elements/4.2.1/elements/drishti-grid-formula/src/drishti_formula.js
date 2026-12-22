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
/* The grid's formula language: spreadsheet-style arithmetic over values the grid was SUPPLIED (a row's fields), parsed and evaluated here with no eval and
   no access to anything but the context a caller hands in. It is display-side arithmetic, never a valuation: there is no pricing, curve or model function,
   and the figures a server owns (a non-additive measure) are not read by column functions.

     formula  := ["="] expression
     operands := numbers (1, 2.5, 1e3, 12%), text ("a" or 'a'), TRUE, FALSE, a column by its id or field (NOTIONAL), or in brackets for any name ([Net P&L]),
                 a column of another row by that row's id (NOTIONAL@T7, [Net P&L]@"T 7")
     operators, tightest first:  ^ (right to left)   unary - +   * / %   + -   &  (text joined)   = <> < <= > >=
     row functions     ABS ROUND(x, places) FLOOR CEIL SQRT POW MOD(x, y) MIN MAX SUM AVG COUNT (of the arguments), IF(test, a, b), AND OR NOT, IFERROR(x, instead),
                       ISBLANK, COALESCE, CONCAT, LEN, UPPER, LOWER, TEXT(x, places)
     column functions  SUMC AVGC MINC MAXC COUNTC (a column over the rows that pass the filters; a blank is skipped)

   A formula that fails is a value, not an exception: #DIV/0!, #NAME? (a name that is no column or function), #VALUE! (text where a number is needed), #CYCLE!
   (a formula that reads itself), #REF! (a row id that is not there), #ERR! (the text does not parse). */

/** An error value of a formula (a thrown one is caught where the formula is evaluated). */
export class FormulaError extends Error {
  /**
   * @param {string} code #DIV/0!, #NAME?, #VALUE!, #CYCLE!, #REF!, #ERR!
   * @param {string} [why] the reason in words
   */
  constructor(code, why) { super(why || code); this.code = code; }
}

const fail = (code, why) => { throw new FormulaError(code, why); };

// ---- the text into tokens -----------------------------------------------------------------------------------------------------------------
function tokenize(text) {
  const out = [];
  let i = 0;
  const n = text.length;
  while (i < n) {
    const c = text[i];
    if (/\s/.test(c)) { i++; continue; }
    let m;
    if ((m = /^(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?/.exec(text.slice(i)))) { out.push({ t: 'num', v: parseFloat(m[0]) }); i += m[0].length; continue; }
    if (c === '"' || c === "'") {
      let j = i + 1, s = '';
      while (j < n && text[j] !== c) { s += text[j++]; }
      if (j >= n) { fail('#ERR!', 'a text is not closed'); }
      out.push({ t: 'str', v: s }); i = j + 1; continue;
    }
    if (c === '[') {
      const j = text.indexOf(']', i);
      if (j < 0) { fail('#ERR!', 'a [name] is not closed'); }
      out.push({ t: 'name', v: text.slice(i + 1, j) }); i = j + 1; continue;
    }
    if ((m = /^[A-Za-z_][A-Za-z0-9_.]*/.exec(text.slice(i)))) { out.push({ t: 'name', v: m[0], bare: true }); i += m[0].length; continue; }
    const two = text.slice(i, i + 2);
    if (two === '<>' || two === '<=' || two === '>=') { out.push({ t: 'op', v: two }); i += 2; continue; }
    if ('+-*/%^&=<>(),@'.indexOf(c) >= 0) { out.push({ t: 'op', v: c }); i++; continue; }
    fail('#ERR!', 'unexpected ' + c);
  }
  return out;
}

// ---- the tokens into a tree ---------------------------------------------------------------------------------------------------------------
/**
 * Parses a formula to a tree (a plain object).
 * @param {string} text with or without the leading "="
 * @returns {Object}
 */
export function parse(text) {
  const src = String(text).replace(/^\s*=/, '');
  const toks = tokenize(src);
  let p = 0;
  const peek = () => toks[p], isOp = (v) => toks[p] && toks[p].t === 'op' && toks[p].v === v;
  const eat = (v) => { if (!isOp(v)) { fail('#ERR!', 'expected ' + v); } p++; };
  function level(ops, next) {
    return () => {
      let l = next();
      while (toks[p] && toks[p].t === 'op' && ops.indexOf(toks[p].v) >= 0) { const op = toks[p++].v; l = { k: 'bin', op: op, l: l, r: next() }; }
      return l;
    };
  }
  function atom() {
    const t = toks[p++];
    if (!t) { fail('#ERR!', 'the formula ends too soon'); }
    if (t.t === 'num') { if (isOp('%')) { const nx = toks[p + 1]; if (!nx || (nx.t === 'op' && nx.v !== '(')) { p++; return { k: 'num', v: t.v / 100 }; } } return { k: 'num', v: t.v }; }
    if (t.t === 'str') { return { k: 'str', v: t.v }; }
    if (t.t === 'op' && t.v === '(') { const e = compare(); eat(')'); return e; }
    if (t.t === 'name') {
      if (t.bare && isOp('(')) {
        p++;
        const args = [];
        if (!isOp(')')) { do { args.push(compare()); if (isOp(',')) { p++; continue; } break; } while (true); }
        eat(')');
        return { k: 'call', name: t.v.toUpperCase(), args: args };
      }
      const up = t.v.toUpperCase();
      if (t.bare && (up === 'TRUE' || up === 'FALSE')) { return { k: 'bool', v: up === 'TRUE' }; }
      if (isOp('@')) {
        p++;
        const r = toks[p++];
        if (!r || r.t === 'op') { fail('#ERR!', 'a row id follows @'); }
        return { k: 'ref', name: t.v, row: r.t === 'num' ? String(r.v) : r.v };
      }
      return { k: 'ref', name: t.v, row: null };
    }
    return fail('#ERR!', 'unexpected ' + t.v);
  }
  function unary() {
    if (isOp('-') || isOp('+')) { const op = toks[p++].v; const e = unary(); return op === '-' ? { k: 'neg', e: e } : e; }
    return power();
  }
  function power() { const b = atom(); if (isOp('^')) { p++; return { k: 'bin', op: '^', l: b, r: unary() }; } return b; }
  const mult = level(['*', '/', '%'], unary), add = level(['+', '-'], mult), cat = level(['&'], add), compare = level(['=', '<>', '<', '<=', '>', '>='], cat);
  const tree = compare();
  if (peek()) { fail('#ERR!', 'unexpected ' + peek().v); }
  return tree;
}

// ---- the tree to a value ------------------------------------------------------------------------------------------------------------------
const blank = (v) => v === null || v === undefined || v === '';
/** A value as a number for arithmetic: a blank is 0, text that reads as a number is that number, else #VALUE!. */
function num(v) {
  if (typeof v === 'number') { return v; }
  if (blank(v)) { return 0; }
  if (typeof v === 'boolean') { return v ? 1 : 0; }
  if (typeof v === 'string') { const x = Number(v.replace(/,/g, '').trim()); if (v.trim() !== '' && isFinite(x)) { return x; } }
  return fail('#VALUE!', 'not a number: ' + v);
}
const text = (v) => (blank(v) ? '' : typeof v === 'number' ? String(Math.round(v * 1e12) / 1e12) : String(v));
const flat = (vals) => vals.filter((v) => !blank(v));

const FUNCS = {
  ABS: (a) => Math.abs(num(a[0])), SQRT: (a) => { const x = num(a[0]); return x < 0 ? fail('#VALUE!', 'the root of a negative') : Math.sqrt(x); },
  ROUND: (a) => { const d = a.length > 1 ? num(a[1]) : 0, f = Math.pow(10, d), x = num(a[0]); return Math.sign(x) * Math.round(Math.abs(x) * f + 1e-9) / f; },
  FLOOR: (a) => Math.floor(num(a[0])), CEIL: (a) => Math.ceil(num(a[0])), POW: (a) => Math.pow(num(a[0]), num(a[1])),
  MOD: (a) => { const y = num(a[1]); return y === 0 ? fail('#DIV/0!') : num(a[0]) - y * Math.floor(num(a[0]) / y); },
  MIN: (a) => (flat(a).length ? Math.min(...flat(a).map(num)) : 0), MAX: (a) => (flat(a).length ? Math.max(...flat(a).map(num)) : 0),
  SUM: (a) => flat(a).reduce((s, v) => s + num(v), 0), COUNT: (a) => flat(a).length,
  AVG: (a) => (flat(a).length ? flat(a).reduce((s, v) => s + num(v), 0) / flat(a).length : fail('#DIV/0!')),
  AND: (a) => a.every((v) => !!v), OR: (a) => a.some((v) => !!v), NOT: (a) => !a[0],
  ISBLANK: (a) => blank(a[0]), COALESCE: (a) => { const v = a.find((x) => !blank(x)); return v === undefined ? null : v; },
  CONCAT: (a) => a.map(text).join(''), LEN: (a) => text(a[0]).length, UPPER: (a) => text(a[0]).toUpperCase(), LOWER: (a) => text(a[0]).toLowerCase(),
  TEXT: (a) => (a.length > 1 ? num(a[0]).toFixed(Math.max(0, Math.min(12, num(a[1])))) : text(a[0]))
};
const COLUMN_FUNCS = { SUMC: 'SUM', AVGC: 'AVG', MINC: 'MIN', MAXC: 'MAX', COUNTC: 'COUNT' };

/**
 * Evaluates a parsed formula.
 * @param {Object} tree parse()'s result
 * @param {{get: function(string): *, getAt: function(string, string): *, column: function(string): Array}} ctx get: a column's value in the row being evaluated (throws
 *   FormulaError #NAME? for a name that is no column); getAt: a column's value in the row with an id (#REF!); column: a column's values over the rows that pass the filters
 * @returns {*} a number, text or boolean; throws FormulaError
 */
export function evaluate(tree, ctx) {
  const ev = (n) => {
    switch (n.k) {
      case 'num': case 'str': case 'bool': return n.v;
      case 'neg': return -num(ev(n.e));
      case 'ref': return n.row === null ? ctx.get(n.name) : ctx.getAt(n.name, n.row);
      case 'bin': {
        if (n.op === '&') { return text(ev(n.l)) + text(ev(n.r)); }
        const l = ev(n.l), r = ev(n.r);
        if (['=', '<>', '<', '<=', '>', '>='].indexOf(n.op) >= 0) {
          const a = (typeof l === 'string' || typeof r === 'string') ? text(l).toLowerCase() : num(l), b = (typeof l === 'string' || typeof r === 'string') ? text(r).toLowerCase() : num(r);
          return n.op === '=' ? a === b : n.op === '<>' ? a !== b : n.op === '<' ? a < b : n.op === '<=' ? a <= b : n.op === '>' ? a > b : a >= b;
        }
        const x = num(l), y = num(r);
        if (n.op === '+') { return x + y; } if (n.op === '-') { return x - y; } if (n.op === '*') { return x * y; }
        if (n.op === '/') { return y === 0 ? fail('#DIV/0!') : x / y; }
        if (n.op === '%') { return y === 0 ? fail('#DIV/0!') : x - y * Math.floor(x / y); }
        const v = Math.pow(x, y);
        return isFinite(v) ? v : fail('#VALUE!', 'the power is not a number');
      }
      case 'call': {
        if (n.name === 'IF') { return ev(n.args[0]) ? (n.args[1] ? ev(n.args[1]) : true) : (n.args[2] ? ev(n.args[2]) : false); }
        if (n.name === 'IFERROR') { try { const v = ev(n.args[0]); return typeof v === 'number' && !isFinite(v) ? ev(n.args[1]) : v; } catch (e) { if (e instanceof FormulaError) { return n.args[1] ? ev(n.args[1]) : null; } throw e; } }
        if (COLUMN_FUNCS[n.name]) {
          const a = n.args[0];
          if (!a || a.k !== 'ref' || a.row !== null) { fail('#ERR!', n.name + ' takes a column'); }
          return FUNCS[COLUMN_FUNCS[n.name]](ctx.column(a.name));
        }
        const f = FUNCS[n.name];
        if (!f) { fail('#NAME?', 'no function ' + n.name); }
        return f(n.args.map(ev));
      }
      default: return fail('#ERR!');
    }
  };
  return ev(tree);
}

/**
 * Compiles a formula once: a function of a context, returning the value or the error code as text (#DIV/0!), never throwing.
 * @param {string} formula
 * @returns {{run: function(Object): *, error: ?string}} error is set when the text does not parse (run then answers #ERR!)
 */
export function compile(formula) {
  let tree = null, error = null;
  try { tree = parse(formula); } catch (e) { error = e instanceof FormulaError ? e.code : '#ERR!'; }
  return {
    error: error,
    run: (ctx) => {
      if (error) { return error; }
      try { const v = evaluate(tree, ctx); return typeof v === 'number' && !isFinite(v) ? '#VALUE!' : v; } catch (e) { if (e instanceof FormulaError) { return e.code; } throw e; }
    }
  };
}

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
/* Typed selection contexts. A brush becomes a context of one of three kinds, published on a link group by the panel that holds it:
     keys    {kind: 'keys',   ids: [...]}                      row ids (the entry's key columns, one id per row; a composite key's id is an array)
     filter  {kind: 'filter', tree}                            a filter tree on named fields
     range   {kind: 'range',  field, from, to}                 an interval of one field (either end may be null: open)
   A tree is {and: [t...]} | {or: [t...]} | {field, op, value}, op in eq ne in nin lt lte gt gte (in/nin take a list). A tree is this library's own neutral
   shape; the host turns it into its wire form with `toWire` (the Data Protocol's filter tree is the host's meaning). The browser filters and hides
   the rows it holds by a tree; it never adds anything up. A column that is masked cannot be filtered: the server refuses it, and so does the frame. */
import { BitSet, columnBits } from '../../drishti-data-core/src/drishti_index.js';

const OPS = ['eq', 'ne', 'in', 'nin', 'lt', 'lte', 'gt', 'gte'];

/**
 * A context of row ids.
 * @param {Array} ids
 * @returns {{kind: string, ids: Array}}
 */
export function keysContext(ids) { return { kind: 'keys', ids: ids.slice() }; }
/**
 * A context of a filter tree.
 * @param {Object} tree
 * @returns {{kind: string, tree: Object}}
 */
export function filterContext(tree) { return { kind: 'filter', tree: tree }; }
/**
 * A context of an interval of one field (an end that is null is open).
 * @param {string} field
 * @param {*} from
 * @param {*} to
 * @returns {{kind: string, field: string, from: *, to: *}}
 */
export function rangeContext(field, from, to) { return { kind: 'range', field: field, from: from === undefined ? null : from, to: to === undefined ? null : to }; }
/**
 * A pick of marks by fields: one value per field, or a list of such picks (several bars): the filter context of "desk in RATES, FX".
 * @param {string[]} by
 * @param {Array<Array>} picks each an array of one value per field of by
 * @returns {{kind: string, tree: Object}}
 */
export function pickContext(by, picks) {
  if (by.length === 1) { return filterContext({ field: by[0], op: 'in', value: picks.map((p) => p[0]) }); }
  return filterContext({ or: picks.map((p) => ({ and: by.map((f, i) => ({ field: f, op: 'eq', value: p[i] })) })) });
}

/**
 * Whether a value is a context of a known kind, well formed.
 * @param {*} c
 * @returns {boolean}
 */
export function isContext(c) {
  if (!c || typeof c !== 'object') { return false; }
  if (c.kind === 'keys') { return Array.isArray(c.ids); }
  if (c.kind === 'filter') { return validTree(c.tree); }
  if (c.kind === 'range') { return typeof c.field === 'string' && (c.from !== null || c.to !== null); }
  return false;
}

function validTree(t) {
  if (!t || typeof t !== 'object') { return false; }
  if (t.and || t.or) { const l = t.and || t.or; return Array.isArray(l) && l.length > 0 && l.every(validTree); }
  return typeof t.field === 'string' && OPS.indexOf(t.op) >= 0 && (t.op === 'in' || t.op === 'nin' ? Array.isArray(t.value) : t.value !== undefined);
}

/**
 * The tree a context stands for on an entry whose rows are keyed by `keyFields`.
 * @param {Object} ctx
 * @param {string[]} keyFields the entry's key columns (needed by a keys context)
 * @returns {?Object} the tree, or null when the context selects nothing it can name (a keys context on an entry without a key)
 */
export function treeOf(ctx, keyFields) {
  if (ctx.kind === 'filter') { return ctx.tree; }
  if (ctx.kind === 'range') {
    const l = [];
    if (ctx.from !== null) { l.push({ field: ctx.field, op: 'gte', value: ctx.from }); }
    if (ctx.to !== null) { l.push({ field: ctx.field, op: 'lte', value: ctx.to }); }
    return l.length === 1 ? l[0] : { and: l };
  }
  if (ctx.kind === 'keys') {
    if (!keyFields || !keyFields.length) { return null; }
    if (!ctx.ids.length) { return { field: keyFields[0], op: 'in', value: [] }; }
    if (keyFields.length === 1) { return { field: keyFields[0], op: 'in', value: ctx.ids.map((i) => (Array.isArray(i) ? i[0] : i)) }; }
    return { or: ctx.ids.map((id) => ({ and: keyFields.map((f, i) => ({ field: f, op: 'eq', value: id[i] })) })) };
  }
  return null;
}

/**
 * The AND of trees (nulls left out), flattened; null when there is none.
 * @param {Array<?Object>} trees
 * @returns {?Object}
 */
export function andTrees(trees) {
  const out = [];
  trees.forEach((t) => { if (t) { (t.and ? t.and : [t]).forEach((x) => out.push(x)); } });
  return out.length === 0 ? null : out.length === 1 ? out[0] : { and: out };
}

/**
 * A stable text for a tree (the same filter always gives the same text): a cache key and a test of "did it change".
 * @param {?Object} t
 * @returns {string}
 */
export function treeKey(t) {
  if (!t) { return ''; }
  if (t.and || t.or) { const k = t.and ? 'and' : 'or', l = (t.and || t.or).map(treeKey); if (k === 'and') { l.sort(); } return k + '(' + l.join(',') + ')'; }
  const v = t.op === 'in' || t.op === 'nin' ? JSON.stringify(t.value.slice().sort()) : JSON.stringify(t.value);
  return t.field + ' ' + t.op + ' ' + v;
}

/** @private */
function leafTest(op, value) {
  if (op === 'in' || op === 'nin') {
    const set = new Set(value), want = op === 'in';
    return (v) => set.has(v) === want;
  }
  if (op === 'eq') { return (v) => v === value; }
  if (op === 'ne') { return (v) => v !== value; }
  // a blank never passes a comparison
  if (op === 'lt') { return (v) => v !== null && v < value; }
  if (op === 'lte') { return (v) => v !== null && v <= value; }
  if (op === 'gt') { return (v) => v !== null && v > value; }
  return (v) => v !== null && v >= value;
}

/** An error code a caller can read: `masked-column` (the field is masked), `unknown-column`. */
export class FilterRefused extends Error {
  /**
   * @param {string} code
   * @param {string} field
   */
  constructor(code, field) { super('a filter on ' + field + ' is refused (' + code + ')'); this.name = 'FilterRefused'; this.code = code; this.field = field; }
}

/**
 * The rows of a table that pass a tree, as a bitmap. A leaf on a field the table lacks passes every row when `lenient` (the field is another
 * entry's; the server applies it), else is refused. A leaf on a masked column is always refused: a brush cannot probe a masked value.
 * @param {Object} table a ColumnTable
 * @param {?Object} tree
 * @param {{lenient: boolean}} [o]
 * @returns {BitSet}
 */
export function bitsOf(table, tree, o) {
  const n = table.length;
  if (!tree) { return new BitSet(n, true); }
  if (tree.and || tree.or) {
    const parts = (tree.and || tree.or).map((t) => bitsOf(table, t, o));
    const out = parts[0];
    for (let i = 1; i < parts.length; i++) {
      if (tree.and) { out.and(parts[i]); } else { const a = out.words, b = parts[i].words; for (let w = 0; w < a.length; w++) { a[w] |= b[w]; } }
    }
    return out;
  }
  const vec = table.vector(tree.field);
  if (!vec) {
    if (o && o.lenient) { return new BitSet(n, true); }
    throw new FilterRefused('unknown-column', tree.field);
  }
  if (vec.kind === 'masked') { throw new FilterRefused('masked-column', tree.field); }
  return columnBits(vec, leafTest(tree.op, tree.value));
}

/**
 * A tree without the leaves that cannot apply: a leaf `refuse(field)` names (a masked column, a column the entry lacks) is dropped ALONE, and it passes
 * every row, so the rest of the tree keeps its meaning (in an `and` the leaf goes; an `or` holding such a leaf passes every row, so it goes too). Never
 * zero rows: zero rows would say "no data", which is false.
 * @param {?Object} tree
 * @param {function(string): ?string} refuse the code a field is refused with (`masked-column`, `unknown-column`), or null/undefined when it applies
 * @returns {{tree: ?Object, dropped: {field: string, code: string}[]}} tree null: nothing is left to filter by
 */
export function pruneTree(tree, refuse) {
  const dropped = [];
  const walk = (t) => {
    if (!t) { return null; }
    if (t.and || t.or) {
      const l = (t.and || t.or).map(walk);
      if (t.and) { const k = l.filter(Boolean); return k.length === 0 ? null : k.length === 1 ? k[0] : { and: k }; }
      return l.some((x) => !x) ? null : l.length === 1 ? l[0] : { or: l };
    }
    const code = refuse(t.field);
    if (code) { if (!dropped.some((d) => d.field === t.field && d.code === code)) { dropped.push({ field: t.field, code: code }); } return null; }
    return t;
  };
  return { tree: walk(tree), dropped: dropped };
}

/**
 * The fields a tree names.
 * @param {?Object} t
 * @param {Set<string>} [into]
 * @returns {Set<string>}
 */
export function fieldsOf(t, into) {
  const s = into || new Set();
  if (t) { if (t.and || t.or) { (t.and || t.or).forEach((x) => fieldsOf(x, s)); } else { s.add(t.field); } }
  return s;
}

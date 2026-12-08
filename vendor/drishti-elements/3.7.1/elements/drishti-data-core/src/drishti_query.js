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
/* The kernels over column vectors (drishti_vectors.js): pure functions of typed arrays, so the page and a worker run the same code and give the same
/* The query kernels: filter, sort, group and aggregate over a table held by column, as ONE pure function (runQuery) of a table and a plain
   specification. The page's thread calls it for a small table; the data worker calls it for a large one; the grid's columnar row model asks
   whichever is there and gets the same answer, because it is the same function (a worker never holds a second copy of the rules). The
   specification is plain data (it crosses a message), the answer is typed arrays and plain values (it crosses back by transfer):

     spec    { filters: [{id, field, filter}], quick: string, quickFields: [{id, field}], sort: [{field, dir: 1 | -1}],
               group: {by: [{id, field}], values: [{id, field, func}]} | null }
     answer  { view: Uint32Array,                      the rows that pass, in the sort's order (the table's order when no sort)
               groups: null | {count, parent, level, value, counts, own, start, rows, aggregates} }

   Groups follow the client row model's way exactly: a node is made when its first row is met (so ids run in the order of the rows), a
   blank (null, empty text, a number that is not finite) is one group, a node's figures are each aggregation function's own add over its
   leaves taken in the order own rows first, then each child's leaves (so a figure equals the client model's, bit for bit). `rows` holds the
   view's row numbers in that order, `start[g]` where node g's leaves begin and `own[g]` how many of them are its own rows. */
import { rowFilter, searchWords, compareValues, aggFunc } from '../../drishti-values/src/drishti_index.js';
import { BitSet, columnBits, sortKeyOf, sortIndex } from './drishti_kernels.js';

/**
 * Whether a vector can be read by the query kernels (a column of plain numbers, words or booleans).
 * @param {Object} vec
 * @returns {boolean}
 */
export function queryable(vec) { return !!vec && (vec.kind === 'number' || vec.kind === 'text' || vec.kind === 'boolean'); }

/** @private the rows that pass the filters of a spec: bitmaps anded, then the quick filter on what is left */
function matching(table, spec) {
  const n = table.length;
  let bits = null;
  (spec.filters || []).forEach((f) => {
    const vec = table.vector(f.field);
    if (!queryable(vec)) { throw new Error('column ' + f.field + ' cannot be filtered by the query kernels'); }
    const keep = rowFilter({ [f.id]: f.filter }, '', [{ id: f.id }], (v) => v);                      // the value itself stands for the row
    const mask = columnBits(vec, keep);
    bits = bits ? bits.and(mask) : mask;
  });
  let idx = (bits || new BitSet(n, true)).toIndex();
  if (searchWords(spec.quick).length) {
    const fields = spec.quickFields || [], vecs = fields.map((c) => table.vector(c.field));
    if (vecs.some((v) => !queryable(v))) { throw new Error('a column of the quick filter cannot be read by the query kernels'); }
    const byId = new Map(fields.map((c, i) => [c.id, vecs[i]]));
    const test = rowFilter({}, spec.quick, fields.map((c) => ({ id: c.id })), (r, c) => byId.get(c.id).get(r));
    if (test) {
      let k = 0;
      for (let i = 0; i < idx.length; i++) { if (test(idx[i])) { idx[k++] = idx[i]; } }
      idx = idx.slice(0, k);
    }
  }
  return idx;
}

/** @private one small integer per row for a group level: equal values share a code, every blank is code 0; also the codes' count and a reader of a code's value */
function levelCodes(vec, view) {
  const n = view.length, codes = new Int32Array(n);
  if (vec.kind === 'text') {
    const dict = vec.dict, map = new Int32Array(dict.length);
    for (let d = 0; d < dict.length; d++) { map[d] = dict[d] === '' ? 0 : d + 1; }
    for (let i = 0; i < n; i++) { const c = vec.codes[view[i]]; codes[i] = c < 0 ? 0 : map[c]; }
    return { codes: codes, size: dict.length + 1 };
  }
  if (vec.kind === 'boolean') {
    for (let i = 0; i < n; i++) { const b = vec.bits[view[i]]; codes[i] = b === 2 ? 0 : b + 1; }
    return { codes: codes, size: 3 };
  }
  const seen = new Map();
  for (let i = 0; i < n; i++) {
    const r = view[i], v = vec.data[r];
    if ((vec.nulls !== null && vec.nulls[r] === 1) || !isFinite(v)) { codes[i] = 0; continue; }
    let c = seen.get(v);
    if (c === undefined) { c = seen.size + 1; seen.set(v, c); }
    codes[i] = c;
  }
  return { codes: codes, size: seen.size + 1 };
}

/** @private the group tree of a view, its leaves in the client's order and its figures */
function groupView(table, view, group) {
  const n = view.length, levels = group.by.map((c) => {
    const vec = table.vector(c.field);
    if (!queryable(vec)) { throw new Error('column ' + c.field + ' cannot be grouped by the query kernels'); }
    return { vec: vec, lv: levelCodes(vec, view) };
  });
  // pass 1, level by level: every row's node at each level (a node is a path of codes)
  const parent = [], level = [], value = [];
  let node = new Int32Array(n).fill(-1);
  levels.forEach((L, d) => {
    const ids = new Map(), next = new Int32Array(n), size = L.lv.size, codes = L.lv.codes;
    for (let i = 0; i < n; i++) {
      const key = node[i] < 0 ? codes[i] : node[i] * size + codes[i];
      let g = ids.get(key);
      if (g === undefined) {
        g = parent.length; ids.set(key, g);
        parent.push(node[i]); level.push(d);
        value.push(codes[i] === 0 ? null : L.vec.get(view[i]));
      }
      next[i] = g;
    }
    node = next;
  });
  // the client numbers a node when its first row is met (a row makes its missing nodes from the top down): renumber by that position, then level
  const count = parent.length, created = new Int32Array(count).fill(-1);
  for (let i = 0; i < n; i++) { for (let g = node[i]; g >= 0 && created[g] < 0; g = parent[g]) { created[g] = i; } }
  const order = Array.from({ length: count }, (_, g) => g).sort((a, b) => created[a] - created[b] || level[a] - level[b]);
  const renum = new Int32Array(count), par = new Int32Array(count), lev = new Uint8Array(count), vals = new Array(count);
  order.forEach((g, k) => { renum[g] = k; });
  for (let g = 0; g < count; g++) { const k = renum[g]; par[k] = parent[g] < 0 ? -1 : renum[parent[g]]; lev[k] = level[g]; vals[k] = value[g]; }
  const leaf = new Int32Array(n), own = new Int32Array(count), counts = new Int32Array(count);
  for (let i = 0; i < n; i++) { leaf[i] = renum[node[i]]; own[leaf[i]]++; }
  counts.set(own);
  for (let g = count - 1; g >= 0; g--) { if (par[g] >= 0) { counts[par[g]] += counts[g]; } }          // a child's id is above its parent's
  // the leaves in the client's order: a node's own rows, then each child's leaves; roots follow one another
  const start = new Int32Array(count), next = new Int32Array(count);                                 // next: where the next child of a node begins
  let rootAt = 0;
  for (let g = 0; g < count; g++) {
    if (par[g] < 0) { start[g] = rootAt; rootAt += counts[g]; } else { start[g] = next[par[g]]; next[par[g]] += counts[g]; }
    next[g] = start[g] + own[g];
  }
  const rows = new Uint32Array(n), fill = start.slice();
  for (let i = 0; i < n; i++) { rows[fill[leaf[i]]++] = view[i]; }
  const aggregates = {};
  (group.values || []).forEach((c) => {
    const vec = table.vector(c.field), f = aggFunc(c.func);
    if (!queryable(vec) || !f) { throw new Error('column ' + c.field + ' cannot be aggregated by the query kernels'); }
    const results = new Array(count), states = new Array(count);
    for (let g = 0; g < count; g++) {
      let st = f.init();
      for (let j = start[g], e = start[g] + counts[g]; j < e; j++) { st = f.add(st, vec.get(rows[j])); }
      states[g] = st;
      results[g] = f.result(st);
    }
    aggregates[c.id] = { results: results, states: states };
  });
  return { count: count, parent: par, level: lev, value: vals, counts: counts, own: own, start: start, rows: rows, aggregates: aggregates };
}

/**
 * Filters, sorts and groups a table by a specification (see the top of this file).
 * @param {import('./drishti_vectors.js').ColumnTable} table
 * @param {Object} spec
 * @returns {{view: Uint32Array, groups: ?Object}}
 */
export function runQuery(table, spec) {
  let view = matching(table, spec);
  const sort = spec.sort || [];
  if (sort.length) {
    const keys = sort.map((s) => {
      const vec = table.vector(s.field);
      if (!queryable(vec)) { throw new Error('column ' + s.field + ' cannot be sorted by the query kernels'); }
      return sortKeyOf(vec, compareValues, s.numeric);
    });
    view = sortIndex(view, keys, sort.map((s) => s.dir));
  }
  return { view: view, groups: spec.group && spec.group.by.length ? groupView(table, view, spec.group) : null };
}

/**
 * The buffers of an answer, to hand to postMessage as the transfer list.
 * @param {{view: Uint32Array, groups: ?Object}} a
 * @returns {ArrayBuffer[]}
 */
export function answerBuffers(a) {
  const out = [a.view.buffer];
  if (a.groups) { ['parent', 'level', 'counts', 'own', 'start', 'rows'].forEach((k) => out.push(a.groups[k].buffer)); }
  return out;
}

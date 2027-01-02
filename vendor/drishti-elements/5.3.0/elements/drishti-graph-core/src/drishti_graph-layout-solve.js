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
/* The layout worker's sum, without a worker: a message in ({id, name, nodes, edges, options}) to the positions out, by the same layout() the
   page calls. Pure and free of the page (it imports the layouts only), so a worker can import it and a test can run it under Node: the same
   input gives the same picture on either side. The input is plain data: nodes reduced to what a layout reads, edges to their id, ends and weight (the layered layout breaks a cycle by edge id),
   a rank as a number on each node (a function cannot cross), the fixed and start positions as lists of entries. */
import { layout } from './drishti_graph-layout.js';

/**
 * What a layout request carries.
 * @typedef {Object} LayoutRequest
 * @property {number} id the request's number; the answer carries it back, so an old answer is dropped
 * @property {string} name the layout
 * @property {Object[]} nodes {id, label, type, group, pinned, x, y, rank, <the grouped attribute>}
 * @property {Object[]} edges {source, target, weight}
 * @property {Object} options the layout's options with fixed and start as [id, {x, y}] lists and rank as hasRank
 */

/**
 * Reduces the page's graph and options to a request's plain data. The rank function is evaluated here, on each node, into a number; the
 * order of the nodes and edges is kept (the layout depends on it).
 * @param {string} name
 * @param {{nodes: Object[], edges: Object[]}} g
 * @param {Object} [lo] the layout's options
 * @returns {{name: string, nodes: Object[], edges: Object[], options: Object}}
 */
export function packLayoutRequest(name, g, lo) {
  lo = lo || {};
  const by = lo.groupBy, rank = typeof lo.rank === 'function' ? lo.rank : null;
  const nodes = g.nodes.map((n) => {
    const o = { id: n.id, label: n.label, type: n.type, group: n.group, pinned: !!n.pinned, x: n.x, y: n.y };
    if (by && by !== 'type' && by !== 'group') { o[by] = n[by]; }
    if (rank) { const r = rank(n); o.rank = typeof r === 'number' && isFinite(r) ? r : undefined; }
    return o;
  });
  const options = {};
  Object.keys(lo).forEach((k) => { const v = lo[k]; if (k !== 'fixed' && k !== 'start' && k !== 'rank' && typeof v !== 'function' && v !== undefined) { options[k] = v; } });
  if (lo.fixed) { options.fixed = Array.from(lo.fixed, ([id, p]) => [id, { x: p.x, y: p.y }]); }
  if (lo.start) { options.start = Array.from(lo.start, ([id, p]) => [id, { x: p.x, y: p.y }]); }
  if (rank) { options.hasRank = true; }
  return { name, nodes, edges: g.edges.map((e) => ({ id: e.id, source: e.source, target: e.target, weight: e.weight })), options };
}

/**
 * A request in its wire form: the nodes and edges as typed arrays over one table of distinct values, so the request crosses to the worker
 * as a handful of transferred buffers (no structured clone of 15,000 objects on the page's thread). A value is a table index (-1: absent);
 * numbers that may be absent are NaN.
 * @param {{name: string, nodes: Object[], edges: Object[], options: Object}} req what packLayoutRequest answers
 * @param {number} id
 * @returns {{message: Object, transfer: ArrayBuffer[]}} the message to post and what to transfer with it
 */
export function wireRequest(req, id) {
  const table = [], at = new Map(), ix = (v) => { if (v === undefined) { return -1; } let k = at.get(v); if (k === undefined) { k = table.length; table.push(v); at.set(v, k); } return k; };
  const n = req.nodes.length, m = req.edges.length;
  const by = req.nodes.length ? Object.keys(req.nodes[0]).filter((k) => ['id', 'label', 'type', 'group', 'pinned', 'x', 'y', 'rank'].indexOf(k) < 0)[0] || null : null;
  const nk = new Int32Array(n * 5), pinned = new Uint8Array(n), xy = new Float64Array(n * 2), rank = new Float64Array(n);
  const num = (v) => (typeof v === 'number' ? v : NaN);
  req.nodes.forEach((o, i) => {
    nk[i * 5] = ix(o.id); nk[i * 5 + 1] = ix(o.label); nk[i * 5 + 2] = ix(o.type); nk[i * 5 + 3] = ix(o.group); nk[i * 5 + 4] = by ? ix(o[by]) : -1;
    pinned[i] = o.pinned ? 1 : 0; xy[i * 2] = num(o.x); xy[i * 2 + 1] = num(o.y); rank[i] = num(o.rank);
  });
  const ek = new Int32Array(m * 3), ew = new Float64Array(m);
  req.edges.forEach((e, i) => { ek[i * 3] = ix(e.id); ek[i * 3 + 1] = ix(e.source); ek[i * 3 + 2] = ix(e.target); ew[i] = num(e.weight); });
  const wire = { table, by, nk, pinned, xy, rank, ek, ew };
  return { message: { id, name: req.name, options: req.options, wire }, transfer: [nk.buffer, pinned.buffer, xy.buffer, rank.buffer, ek.buffer, ew.buffer] };
}

/**
 * The plain request a wire message stands for (what solveLayout reads), made in the worker.
 * @param {{id: number, name: string, options: Object, wire: Object}} m
 * @returns {LayoutRequest}
 */
export function unwireRequest(m) {
  const w = m.wire, t = w.table, at = (k) => (k < 0 ? undefined : t[k]), val = (v) => (Number.isNaN(v) ? undefined : v);
  const nodes = [], edges = [], n = w.pinned.length, c = w.ew.length;
  for (let i = 0; i < n; i++) {
    const o = { id: at(w.nk[i * 5]), label: at(w.nk[i * 5 + 1]), type: at(w.nk[i * 5 + 2]), group: at(w.nk[i * 5 + 3]), pinned: w.pinned[i] === 1, x: val(w.xy[i * 2]), y: val(w.xy[i * 2 + 1]) };
    if (w.by) { o[w.by] = at(w.nk[i * 5 + 4]); }
    if (m.options && m.options.hasRank) { o.rank = val(w.rank[i]); }
    nodes.push(o);
  }
  for (let i = 0; i < c; i++) { edges.push({ id: at(w.ek[i * 3]), source: at(w.ek[i * 3 + 1]), target: at(w.ek[i * 3 + 2]), weight: val(w.ew[i]) }); }
  return { id: m.id, name: m.name, nodes, edges, options: m.options };
}

/**
 * Runs a request: the layout of its graph. Positions come back as [id, x, y] lists (a Map of objects does not cross a worker's boundary
 * as itself).
 * @param {LayoutRequest} m
 * @returns {{id: number, ok: boolean, positions: Array<Array<*>>, frames: Object[]}} the positions as [id, x, y] lists; for a wire request (wireRequest) `ids` and `xy` (a Float64Array of x, y pairs) in place of `positions`
 */
export function solveLayout(m) {
  const wired = !!m.wire;
  if (wired) { m = unwireRequest(m); }
  const o = Object.assign({}, m.options);
  if (o.fixed) { o.fixed = new Map(o.fixed); }
  if (o.start) { o.start = new Map(o.start); }
  if (o.hasRank) { o.rank = (n) => n.rank; }
  delete o.hasRank;
  const r = layout(m.name, { nodes: m.nodes, edges: m.edges }, o);
  if (wired) {                                // the answer in its wire form too: the ids, and the coordinates in one buffer the worker transfers
    const ids = [], xy = new Float64Array(r.positions.size * 2);
    r.positions.forEach((p, id) => { xy[ids.length * 2] = p.x; xy[ids.length * 2 + 1] = p.y; ids.push(id); });
    return { id: m.id, ok: true, ids, xy, frames: r.frames || [] };
  }
  return { id: m.id, ok: true, positions: Array.from(r.positions, ([id, p]) => [id, p.x, p.y]), frames: r.frames || [] };
}

/**
 * Positions from a worker's wire answer.
 * @param {Array<*>} ids
 * @param {Float64Array} xy x, y pairs in the order of ids
 * @returns {Map<string, {x: number, y: number}>}
 */
export function positionsFromWire(ids, xy) {
  const out = new Map();
  ids.forEach((id, i) => out.set(id, { x: xy[i * 2], y: xy[i * 2 + 1] }));
  return out;
}

/**
 * Positions from a worker's answer.
 * @param {Array<Array<*>>} list [id, x, y] lists
 * @returns {Map<string, {x: number, y: number}>}
 */
export function positionsFromList(list) {
  const out = new Map();
  list.forEach(([id, x, y]) => out.set(id, { x, y }));
  return out;
}

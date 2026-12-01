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
 * @property {number} id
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
 * Runs a request: the layout of its graph. Positions come back as [id, x, y] lists (a Map of objects does not cross a worker's boundary
 * as itself).
 * @param {LayoutRequest} m
 * @returns {{id: number, ok: boolean, positions: Array<Array<*>>, frames: Object[]}}
 */
export function solveLayout(m) {
  const o = Object.assign({}, m.options);
  if (o.fixed) { o.fixed = new Map(o.fixed); }
  if (o.start) { o.start = new Map(o.start); }
  if (o.hasRank) { o.rank = (n) => n.rank; }
  delete o.hasRank;
  const r = layout(m.name, { nodes: m.nodes, edges: m.edges }, o);
  return { id: m.id, ok: true, positions: Array.from(r.positions, ([id, p]) => [id, p.x, p.y]), frames: r.frames || [] };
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

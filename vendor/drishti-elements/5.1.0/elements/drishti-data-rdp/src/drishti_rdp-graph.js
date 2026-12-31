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
/* A graph read over the Data Protocol (PROTOCOL 6.5): <name>.nodes and <name>.edges. load reads a sampled picture (the heaviest edges), then the
   nodes they name in chunks; expand reads the neighbourhood of a node. The answers are the shape drishti-graph takes: {nodes, edges, hidden}, hidden
   being the host's own count of the edges it did not send (null: not said, or every edge was read). */
import { rdpSource, toRdpFilter } from './drishti_rdp.js';

const CHUNK = 500;
const treeOf = (f) => (!f ? undefined : f.op !== undefined || f.col !== undefined || f.lit !== undefined ? f : toRdpFilter(f) || undefined);

/**
 * A graph of a Data Protocol host.
 * @param {Object} o the options of rdpSource (base, fetch, headers, ...) without table, and name: the graph's name
 * @returns {{load: function(Object): Promise<Object>, expand: function(Object): Promise<Object>, schema: function(): Promise<Object>, nodes: Object, edgeSource: Object}}
 *   load({top, by, keep, filter}) and expand({id, hops, dir, top, by}) answer {nodes, edges, hidden, dropped} (dropped: edges left out for want of a node the reader may not see)
 */
export function rdpGraph(o) {
  if (!o || !o.name) { throw new Error('rdpGraph needs the graph\'s name (its tables are name.nodes and name.edges)'); }
  const nodes = rdpSource(Object.assign({}, o, { table: o.name + '.nodes' })), edges = rdpSource(Object.assign({}, o, { table: o.name + '.edges' }));
  const readAll = (query, rows) => edges.page(Object.assign({ limit: 5000 }, query)).then((p) => { rows = (rows || []).concat(p.rows); return p.next ? readAll(Object.assign({}, query, { cursor: p.next }), rows) : rows; });
  /** The nodes the edges name, by id in chunks; the edges whose two nodes were sent. */
  const finish = (rows, hidden) => edges.schema().then((s) => {
    const g = s.graph || {}, a = g.source || 'source', b = g.target || 'target', ids = Array.from(new Set([].concat(...rows.map((r) => [String(r[a]), String(r[b])]))));
    return ids.reduce((acc, _, i) => (i % CHUNK ? acc : acc.then((all) => nodes.page({ filter: { op: 'in', args: [{ col: 'id' }, { list: ids.slice(i, i + CHUNK).map((v) => ({ lit: v })) }] }, limit: CHUNK }).then((p) => all.concat(p.rows)))), Promise.resolve([]))
      .then((got) => {
        const known = new Set(got.map((n) => String(n.id))), keep = rows.filter((r) => known.has(String(r[a])) && known.has(String(r[b])));
        return { nodes: got, edges: keep.map((r) => Object.assign({}, r, { source: String(r[a]), target: String(r[b]) })), hidden: hidden, dropped: rows.length - keep.length };
      });
  });
  return {
    nodes: nodes, edgeSource: edges,
    /** The two schemas and the edges table's graph facts. */
    schema() { return Promise.all([nodes.schema(), edges.schema()]).then(([n, e]) => ({ nodes: n, edges: e, graph: e.graph || null })); },
    /** The picture: the edges a sample gives (a table that cannot be sampled is read whole), and their nodes. */
    load(q) {
      q = q || {};
      return edges.can().then((can) => (can.includes('sample') && q.top !== undefined ? edges.sample({ top: q.top, by: q.by, keep: q.keep, filter: q.filter }).then((r) => finish(r.rows, r.hidden))
        : readAll(treeOf(q.filter) ? { filter: treeOf(q.filter) } : {}).then((rows) => finish(rows, null))));
    },
    /** The edges around a node (sampled inside when top and by are given), and their nodes: the shape of Graph's expand option. */
    expand(q) {
      return edges.sample({ around: { node: String(q.id), hops: q.hops, dir: q.dir }, top: q.top, by: q.by, keep: q.keep, filter: q.filter }).then((r) => finish(r.rows, r.hidden));
    }
  };
}

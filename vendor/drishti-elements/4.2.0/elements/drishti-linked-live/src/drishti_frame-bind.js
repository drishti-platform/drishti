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
/* Frame consumers: a chart (and so a map, which is a chart kind), a tree and a graph take their rows from a page's FrameView. Each bind listens to the view's
   change event and draws once per paint however many changes came (one apply per frame). The chart takes the view's rows as VIEWS over the shared columns
   (no row is copied); a tree and a graph keep their nodes as objects by their model's design, so each row is copied once per change, by the fields the
   model reads. Every bind answers a function that stops it. */

import { frameTimer } from './drishti_live-adapter.js';

/** @private calls fn once per paint however many times the returned trigger is called */
function perPaint(fn, paint) { let on = false; return () => { if (on) { return; } on = true; (paint || frameTimer)(() => { on = false; fn(); }); }; }

/** @private a row as a plain object (a view's columns are on its prototype) */
const plain = (r) => (r && typeof r.toObject === 'function' ? r.toObject() : r);

/**
 * A Chart (or a map) shows a view's rows. The first draw is now; each later change of the view draws once per paint.
 * @param {Object} chart
 * @param {Object} view a FrameView
 * @param {{paint: ?function(function()): *}} [o]
 * @returns {function(): void} stops
 */
export function bindChart(chart, view, o) {
  o = o || {};
  const put = () => {
    chart.rows = view.rows();
    if (chart.map) { chart.map.draw(); } else { chart.draw(); }
    chart.emit('dataUpdated', { replaced: chart.rows.length, frame: true });
  };
  put();
  const off = view.on('change', perPaint(put, o.paint));
  return () => { off(); };
}

/**
 * A Tree shows a view's rows as its hierarchy.
 * @param {Object} tree
 * @param {Object} view a FrameView
 * @param {{source: ?Object, paint: ?function}} [o] source: the HierarchySource fields (idField, parentField, labelField, ...), rows are the view's
 * @returns {function(): void} stops
 */
export function bindTree(tree, view, o) {
  o = o || {};
  const put = () => tree.setData(Object.assign({}, o.source, { rows: view.rows().map(plain) }));
  put();
  const off = view.on('change', perPaint(put, o.paint));
  return () => { off(); };
}

/**
 * A Graph shows the rows of a nodes view and an edges view (an edge row names source and target, or from and to).
 * @param {Object} graph
 * @param {Object} nodes a FrameView
 * @param {Object} edges a FrameView
 * @param {{directed: ?boolean, paint: ?function}} [o]
 * @returns {function(): void} stops
 */
export function bindGraph(graph, nodes, edges, o) {
  o = o || {};
  const put = () => graph.setData({ directed: o.directed, nodes: nodes.rows().map(plain), edges: edges.rows().map(plain) });
  put();
  const go = perPaint(put, o.paint), a = nodes.on('change', go), b = edges.on('change', go);
  return () => { a(); b(); };
}

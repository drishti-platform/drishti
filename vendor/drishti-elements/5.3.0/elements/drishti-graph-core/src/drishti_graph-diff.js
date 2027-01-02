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
/* The graph's diff (what changed between two states, computed by the host): added nodes and edges join the picture through one transaction the
   diff owns (so clearDiff removes exactly them), removed ones stay drawn ghosted, changed ones are marked with the fields that changed. A
   mark is a tone and a glyph (+ added, − removed, ~ changed), never colour alone. diffMarks is pure: it reads the model and the host's diff
   and returns the marks, the rows of the change table and the ids the model does not know. Words ("added", "removed", "changed") are the
   library's own; what a change means is the host's. */

/** The marks of a diff, and the tone and glyph each draws with. */
export const DIFF_MARKS = Object.freeze({ added: { tone: 'good', glyph: '+' }, removed: { tone: 'bad', glyph: '\u2212' }, changed: { tone: 'warn', glyph: '~' } });

/**
 * The diff a host computed: what is new, what is gone, what changed (by id, with the names of the fields that changed).
 * @typedef {Object} GraphDiff
 * @property {{nodes: ?import('./drishti_graph-model.js').GraphNodeInput[], edges: ?import('./drishti_graph-model.js').GraphEdgeInput[]}} [added] the new nodes and edges
 * @property {{nodes: ?string[], edges: ?string[]}} [removed] the ids of the nodes and edges that are gone
 * @property {{nodes: ?Array<{id: string, fields: ?string[]}>, edges: ?Array<{id: string, fields: ?string[]}>}} [changed] the ids of what changed, each with the names of the changed fields
 */

/**
 * The id an added edge will have: its own, else source then an arrow then target.
 * @param {Object} e
 * @returns {string}
 */
export function addedEdgeId(e) {
  if (e.id !== undefined && e.id !== null && e.id !== '') { return String(e.id); }
  return String(e.source !== undefined ? e.source : e.from) + '\u2192' + String(e.target !== undefined ? e.target : e.to);
}

/**
 * The marks of a diff against the model: a Map of node ids and a Map of edge ids to 'added', 'removed' or 'changed', the rows of the change
 * table (what, id, label, change, fields) and the ids named that the model does not have (left out of the marks, reported).
 * @param {import('./drishti_graph-model.js').GraphModel} model
 * @param {GraphDiff} d
 * @returns {{nodes: Map<string, string>, edges: Map<string, string>, rows: Array<{what: string, id: string, label: string, change: string, fields: string}>, unknown: string[]}}
 */
export function diffMarks(model, d) {
  const nodes = new Map(), edges = new Map(), rows = [], unknown = [], D = d || {};
  const labelOf = (what, id, given) => {
    if (what === 'node') { const n = model.node(id); return n ? n.label : given || id; }
    const e = model.edges.get(id); if (!e) { return given || id; }
    const a = model.node(e.source), b = model.node(e.target);
    return (a ? a.label : e.source) + ' \u2192 ' + (b ? b.label : e.target) + (e.label ? ' (' + e.label + ')' : '');
  };
  const put = (what, map, id, change, fields, given) => { id = String(id); map.set(id, change); rows.push({ what, id, label: labelOf(what, id, given), change, fields: (fields || []).join(', ') }); };
  ((D.added && D.added.nodes) || []).forEach((n) => put('node', nodes, n.id, 'added', [], n.label));
  ((D.added && D.added.edges) || []).forEach((e) => put('edge', edges, addedEdgeId(e), 'added', [], e.label));
  const known = (what, id) => (what === 'node' ? model.nodes.has(String(id)) : model.edges.has(String(id)));
  ((D.removed && D.removed.nodes) || []).forEach((id) => { if (known('node', id)) { put('node', nodes, id, 'removed'); } else { unknown.push(String(id)); } });
  ((D.removed && D.removed.edges) || []).forEach((id) => { if (known('edge', id)) { put('edge', edges, id, 'removed'); } else { unknown.push(String(id)); } });
  ((D.changed && D.changed.nodes) || []).forEach((c) => { if (c && known('node', c.id)) { put('node', nodes, c.id, 'changed', c.fields); } else if (c) { unknown.push(String(c.id)); } });
  ((D.changed && D.changed.edges) || []).forEach((c) => { if (c && known('edge', c.id)) { put('edge', edges, c.id, 'changed', c.fields); } else if (c) { unknown.push(String(c.id)); } });
  return { nodes, edges, rows, unknown };
}

/**
 * How many of each mark a diff has (nodes and edges together).
 * @param {{nodes: Map<string, string>, edges: Map<string, string>}} marks
 * @returns {{added: number, removed: number, changed: number}}
 */
export function diffCounts(marks) {
  const out = { added: 0, removed: 0, changed: 0 };
  [marks.nodes, marks.edges].forEach((m) => m.forEach((v) => { out[v]++; }));
  return out;
}

/**
 * The nodes a "changes only" view leaves out: those that carry no mark and touch no marked edge.
 * @param {import('./drishti_graph-model.js').GraphModel} model
 * @param {{nodes: Map<string, string>, edges: Map<string, string>}} marks
 * @returns {string[]}
 */
export function quietNodes(model, marks) {
  const touched = new Set();
  marks.edges.forEach((_, id) => { const e = model.edges.get(id); if (e) { touched.add(e.source); touched.add(e.target); } });
  const out = [];
  model.nodes.forEach((n, id) => { if (!marks.nodes.has(id) && !touched.has(id)) { out.push(id); } });
  return out;
}

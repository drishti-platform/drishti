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
/* The node and edge document of a designer graph canvas (a formation: roles, boards and topics as nodes, messages as directed edges). The
   document is two lists, `nodes` (id, kind, label, at {x, y}, and the host's own keys) and `edges` (id, from "node.port", to "node.port"),
   in the order a YAML file keeps them. Every change is one step of the designer's CommandStack (drishti-designer), made of a few invertible
   steps (insert an item, remove an item, set a key), and every step also tells the host what it did as an operation in the vocabulary of
   the yaml-write patch primitives of drishti-designer (setKey, removeKey, insertItem, removeItem: path, key, at, value), so a host patches
   the text of the unedited document minimally (applyOps) and comments, key order and unknown keys survive. Undo and redo tell the inverse
   operations the same way. No DOM here: the canvas (drishti_graph-canvas.js) draws it, the tests run it under Node. */
import { EventBus, tx } from '../../drishti-kernel/src/drishti_index.js';
import { alignRects } from '../../drishti-designer/src/drishti_index.js';
import { layout } from '../../drishti-graph-core/src/drishti_index.js';

/** The width the canvas draws a node with (pixels). */
export const NODE_W = 168;
/** The height of a node's head (pixels). */
export const NODE_HEAD = 30;
/** The height of one port row (pixels). */
export const PORT_ROW = 26;
/** The space under a node's last port row (pixels). */
export const NODE_FOOT = 8;
/** The step of keyboard moves and the first place of an arranged graph (pixels). */
export const GRID_PX = 24;

/**
 * A kind of node.
 * @typedef {Object} NodeKind
 * @property {string} label how the palette and the node's head call it
 * @property {Array<{id: string, dir: ('in'|'out'), type: string, label: string}>} ports typed ports; a connection joins an out port to an in port of the same type ('any' joins every type)
 * @property {number} [w] width in pixels (default NODE_W)
 */

/**
 * The size of a node of a kind.
 * @param {Object} node
 * @param {Object<string, NodeKind>} kinds
 * @returns {{w: number, h: number}}
 */
export function nodeSize(node, kinds) {
  const k = kinds[node.kind] || { ports: [] }, ins = k.ports.filter((p) => p.dir === 'in').length, outs = k.ports.filter((p) => p.dir === 'out').length;
  return { w: k.w || NODE_W, h: NODE_HEAD + Math.max(1, ins, outs) * PORT_ROW + NODE_FOOT };
}

/**
 * Where a port of a node is (the middle of its edge: left for an in port, right for an out port).
 * @param {Object} node
 * @param {string} portId
 * @param {Object<string, NodeKind>} kinds
 * @returns {?{x: number, y: number, dir: string}}
 */
export function portPoint(node, portId, kinds) {
  const k = kinds[node.kind];
  const p = k && k.ports.find((x) => x.id === portId);
  if (!p) { return null; }
  const same = k.ports.filter((x) => x.dir === p.dir), i = same.indexOf(p), s = nodeSize(node, kinds);
  return { x: node.at.x + (p.dir === 'out' ? s.w : 0), y: node.at.y + NODE_HEAD + i * PORT_ROW + PORT_ROW / 2, dir: p.dir };
}

/**
 * An end of an edge, "node.port", as its two parts (the port is after the last dot).
 * @param {string} end
 * @returns {{node: string, port: string}}
 */
export function splitEnd(end) {
  const s = String(end), i = s.lastIndexOf('.');
  return i < 0 ? { node: s, port: '' } : { node: s.slice(0, i), port: s.slice(i + 1) };
}

/**
 * Operations applied to the text of a YAML document with the patch primitives of drishti-designer (pass the module: `import * as K`), so the
 * text keeps its comments, its key order and every key the designer does not know. Stops at the first operation the text refuses.
 * @param {string} text
 * @param {Array<Object>} ops from the doc's `ops` event
 * @param {{setKey: Function, removeKey: Function, insertItem: Function, removeItem: Function, moveItem: Function}} write the patch primitives
 * @returns {{text: string}|{error: string, op: Object}}
 */
export function applyOps(text, ops, write) {
  let cur = text;
  for (const op of ops) {
    const f = write[op.op];
    if (typeof f !== 'function') { return { error: 'the patch primitive ' + op.op + ' is not there', op }; }
    const r = op.op === 'setKey' ? f(cur, op.path, op.key, op.value) : op.op === 'removeKey' ? f(cur, op.path, op.key) : op.op === 'insertItem' ? f(cur, op.path, op.at, op.value)
      : op.op === 'removeItem' ? f(cur, op.path, op.at) : f(cur, op.path, op.from, op.to);
    if (r.error) { return { error: r.error, op }; }
    cur = r.text;
  }
  return { text: cur };
}

const copy = (v) => JSON.parse(JSON.stringify(v));

/**
 * The document. Events: change {how}, ops {ops, how: 'run'|'undo'|'redo', label}, markers {count}.
 */
export class GraphDoc {
  /**
   * @param {{kinds: Object<string, NodeKind>, stack: import('../../drishti-designer/src/drishti_index.js').CommandStack, rule: function(Object, Object): ?string, nodes: Object[], edges: Object[], itemPath: Object}} o
   *   kinds: the kinds of node; stack: the designer's command stack (one per designer; made when not given by the caller, a canvas always passes the page's);
   *   rule: the host's own rule for a connection (candidate {from, to, fromNode, toNode}, doc): a reason in words to refuse it, or null; nodes, edges: the document
   */
  constructor(o) {
    if (!o || !o.kinds || !o.stack) { throw new Error('a graph document needs kinds and the designer\'s command stack'); }
    this.kinds = o.kinds;
    this.stack = o.stack;
    this.rule = o.rule || null;
    this.paths = Object.assign({ nodes: 'nodes', edges: 'edges' }, o.paths);
    this.events = new EventBus();
    this.nodes = [];
    this.edges = [];
    this.markers = {};
    this.seq = 0;
    this.suspended = 0;
    if (o.nodes || o.edges) { this.load({ nodes: o.nodes || [], edges: o.edges || [] }); }
  }

  /**
   * Listens to one of its events; answers the function that stops listening.
   * @param {string} name
   * @param {function(Object): void} fn
   * @returns {function(): void}
   */
  on(name, fn) { return this.events.on(name, fn); }

  /**
   * Replaces the document (a new file, text edited in the YAML pane): no step, no operation; the stack forgets nothing (the host clears it).
   * @param {{nodes: Object[], edges: Object[]}} d
   * @returns {void}
   */
  load(d) {
    this.nodes = (d.nodes || []).map((n) => Object.assign({}, copy(n), { at: { x: Math.round((n.at && n.at.x) || 0), y: Math.round((n.at && n.at.y) || 0) } }));
    this.edges = (d.edges || []).map((e) => copy(e));
    this.edges.forEach((e) => { if (!e.id) { e.id = this.freshId('e', this.edges); } });
    this.events.emit('change', { how: 'load' });
  }

  /**
   * The document as plain values (what the YAML holds).
   * @returns {{nodes: Object[], edges: Object[]}}
   */
  toDocument() { return { nodes: copy(this.nodes), edges: copy(this.edges) }; }

  /**
   * The node with an id.
   * @param {string} id
   * @returns {?Object} null when there is none
   */
  node(id) { return this.nodes.find((n) => n.id === id) || null; }

  /**
   * The edge with an id.
   * @param {string} id
   * @returns {?Object} null when there is none
   */
  edge(id) { return this.edges.find((e) => e.id === id) || null; }

  /**
   * Whether a node or an edge has the id.
   * @param {string} id
   * @returns {boolean}
   */
  has(id) { return !!(this.node(id) || this.edge(id)); }

  /**
   * What an id names.
   * @param {string} id
   * @returns {?string} 'node', 'edge' or null
   */
  typeOf(id) { return this.node(id) ? 'node' : this.edge(id) ? 'edge' : null; }

  /** @private a new id that is free among nodes and edges */
  freshId(prefix, list) {
    let id;
    do { id = prefix + (++this.seq); } while (this.has(id) || list.some((x) => x.id === id));
    return id;
  }

  /**
   * The port of an end of an edge, or null.
   * @param {string} end "node.port"
   * @returns {?{node: Object, port: Object, kind: NodeKind}}
   */
  portOf(end) {
    const s = splitEnd(end), n = this.node(s.node), k = n && this.kinds[n.kind], p = k && k.ports.find((x) => x.id === s.port);
    return p ? { node: n, port: p, kind: k } : null;
  }

  /**
   * The box of a node.
   * @param {string} id
   * @returns {?{x: number, y: number, w: number, h: number}}
   */
  box(id) { const n = this.node(id); return n ? Object.assign({ x: n.at.x, y: n.at.y }, nodeSize(n, this.kinds)) : null; }

  /**
   * Whether an out port may be joined to an in port, and if not, why (in words).
   * @param {string} from "node.port" of an out port
   * @param {string} to "node.port" of an in port
   * @param {string} [ignoreEdge] an edge that is being replaced (reconnect)
   * @returns {?string} null when allowed
   */
  refuse(from, to, ignoreEdge) {
    const a = this.portOf(from), b = this.portOf(to);
    if (!a || !b) { return 'There is no such port.'; }
    if (a.port.dir !== 'out' || b.port.dir !== 'in') { return 'A message goes from an output to an input.'; }
    if (a.node === b.node) { return a.node.label + ' cannot send to itself.'; }
    if (a.port.type !== 'any' && b.port.type !== 'any' && a.port.type !== b.port.type) { return a.port.label + ' carries ' + a.port.type + ' but ' + b.port.label + ' takes ' + b.port.type + '.'; }
    if (this.edges.some((e) => e.id !== ignoreEdge && e.from === from && e.to === to)) { return 'Already connected.'; }
    return this.rule ? this.rule({ from, to, fromNode: a.node, toNode: b.node }, this) || null : null;
  }

  /**
   * The ports of a node that can take a connection from a given port (or give one to it), for the keyboard's "choose a port".
   * @param {string} end "node.port" already chosen
   * @param {string} nodeId the other node
   * @returns {Array<{end: string, port: Object}>}
   */
  candidates(end, nodeId) {
    const a = this.portOf(end), n = this.node(nodeId), k = n && this.kinds[n.kind];
    if (!a || !k) { return []; }
    return k.ports.filter((p) => p.dir !== a.port.dir).map((p) => ({ end: n.id + '.' + p.id, port: p }))
      .filter((c) => !(a.port.dir === 'out' ? this.refuse(end, c.end) : this.refuse(c.end, end)));
  }

  // ---- the steps: three invertible primitives, each tells the operation it did --------------------------------------------------

  /** @private */
  list(name) { return name === 'nodes' ? this.nodes : this.edges; }

  /** @private applies a primitive; returns its inverse */
  apply(s, how, label) {
    const ops = [], list = this.list(s.list), path = this.paths[s.list];
    let inv;
    if (s.t === 'ins') {
      list.splice(s.at, 0, copy(s.value));
      ops.push({ op: 'insertItem', path, at: s.at, value: copy(s.value) });
      inv = { t: 'del', list: s.list, at: s.at };
    } else if (s.t === 'del') {
      const gone = list.splice(s.at, 1)[0];
      ops.push({ op: 'removeItem', path, at: s.at });
      inv = { t: 'ins', list: s.list, at: s.at, value: gone };
    } else {
      const i = list.findIndex((x) => x.id === s.id), item = list[i], before = copy(item[s.key]);
      if (s.value === undefined) { delete item[s.key]; ops.push({ op: 'removeKey', path: path + '[' + i + ']', key: s.key }); }
      else { item[s.key] = copy(s.value); ops.push({ op: 'setKey', path: path + '[' + i + ']', key: s.key, value: copy(s.value) }); }
      inv = { t: 'key', list: s.list, id: s.id, key: s.key, value: before };
    }
    if (!this.suspended) { this.events.emit('ops', { ops, how, label }); }
    return inv;
  }

  /** @private one undoable step from a list of primitives (made as one command of the stack; a group of steps is one step of the stack) */
  step(label, steps, mergeKey) {
    if (!steps.length) { return false; }
    let undoList = null, first = true;
    this.stack.run({ label, mergeKey,
      redo: () => { const how = first ? 'run' : 'redo'; first = false; undoList = []; steps.forEach((s) => { undoList.unshift(this.apply(s, how, label)); }); this.events.emit('change', { how }); },
      undo: () => { undoList.forEach((s) => this.apply(s, 'undo', label)); undoList = null; this.events.emit('change', { how: 'undo' }); } });
    return true;
  }

  // ---- the operations a person does; each is one step on the command stack ---------------------------------------------------------

  /**
   * Adds a node of a kind.
   * @param {string} kind
   * @param {{x: number, y: number}} at
   * @param {Object} [extra] more keys of the node (label, the host's data)
   * @returns {?string} the new node's id, or null when the kind is unknown
   */
  addNode(kind, at, extra) {
    const k = this.kinds[kind];
    if (!k) { return null; }
    const id = (extra && extra.id) || this.freshId(kind.replace(/[^\w-]/g, '') + '-', this.nodes);
    const n = Object.assign({ id, kind, label: k.label }, extra, { at: { x: Math.max(0, Math.round(at.x)), y: Math.max(0, Math.round(at.y)) } });
    n.id = id;
    this.step('Add ' + n.label, [{ t: 'ins', list: 'nodes', at: this.nodes.length, value: n }]);
    return id;
  }

  /**
   * Takes nodes (and the edges on them) out, or edges.
   * @param {string[]} ids nodes and edges
   * @returns {number} how many items went
   */
  remove(ids) {
    const nodeIds = ids.filter((id) => this.node(id)), edgeIds = new Set(ids.filter((id) => this.edge(id)));
    this.edges.forEach((e) => { if (nodeIds.indexOf(splitEnd(e.from).node) >= 0 || nodeIds.indexOf(splitEnd(e.to).node) >= 0) { edgeIds.add(e.id); } });
    const steps = [];
    // from the end of each list, so the indexes of the items still to go stay right
    this.edges.map((e, i) => [e, i]).filter((x) => edgeIds.has(x[0].id)).reverse().forEach((x) => steps.push({ t: 'del', list: 'edges', at: x[1] }));
    this.nodes.map((n, i) => [n, i]).filter((x) => nodeIds.indexOf(x[0].id) >= 0).reverse().forEach((x) => steps.push({ t: 'del', list: 'nodes', at: x[1] }));
    const what = nodeIds.length ? (nodeIds.length === 1 ? 'Delete ' + this.node(nodeIds[0]).label : 'Delete ' + nodeIds.length + ' nodes') : edgeIds.size === 1 ? 'Delete a connection' : 'Delete ' + edgeIds.size + ' connections';
    this.step(what, steps);
    return nodeIds.length + edgeIds.size;
  }

  /**
   * Moves nodes by an offset (a drag's many moves, or the arrows pressed in a row, are one step: they merge).
   * @param {string[]} ids
   * @param {number} dx
   * @param {number} dy
   * @param {{merge: boolean}} [o] merge: join the step before when it is a move too (the keys); a drag does one move, when it is let go
   * @returns {boolean}
   */
  move(ids, dx, dy, o) {
    const steps = ids.map((id) => this.node(id)).filter(Boolean).map((n) => ({ t: 'key', list: 'nodes', id: n.id, key: 'at', value: { x: Math.max(0, n.at.x + dx), y: Math.max(0, n.at.y + dy) } }))
      .filter((s) => { const n = this.node(s.id); return s.value.x !== n.at.x || s.value.y !== n.at.y; });
    return this.step(steps.length > 1 ? 'Move ' + steps.length + ' nodes' : 'Move ' + (steps.length ? this.node(steps[0].id).label : 'a node'), steps, o && o.merge ? 'move:' + ids.join(',') : undefined);
  }

  /**
   * Puts nodes at places (auto layout, align).
   * @param {Object<string, {x: number, y: number}>} places
   * @param {string} label
   * @returns {boolean}
   */
  place(places, label) {
    const steps = Object.keys(places).filter((id) => this.node(id)).map((id) => ({ t: 'key', list: 'nodes', id, key: 'at', value: { x: Math.max(0, Math.round(places[id].x)), y: Math.max(0, Math.round(places[id].y)) } }))
      .filter((s) => { const n = this.node(s.id); return s.value.x !== n.at.x || s.value.y !== n.at.y; });
    return this.step(label, steps);
  }

  /**
   * Joins an out port to an in port.
   * @param {string} from "node.port"
   * @param {string} to "node.port"
   * @returns {{ok: boolean, id: ?string, why: ?string}} why: in words, when refused
   */
  connect(from, to) {
    const why = this.refuse(from, to);
    if (why) { return { ok: false, id: null, why }; }
    const id = this.freshId('e', this.edges);
    this.step('Connect ' + this.portOf(from).node.label + ' to ' + this.portOf(to).node.label, [{ t: 'ins', list: 'edges', at: this.edges.length, value: { id, from, to } }]);
    return { ok: true, id, why: null };
  }

  /**
   * Moves one end of an edge to another port.
   * @param {string} edgeId
   * @param {('from'|'to')} end
   * @param {string} target "node.port"
   * @returns {{ok: boolean, why: ?string}}
   */
  reconnect(edgeId, end, target) {
    const e = this.edge(edgeId);
    if (!e) { return { ok: false, why: 'There is no such connection.' }; }
    const from = end === 'from' ? target : e.from, to = end === 'to' ? target : e.to, why = this.refuse(from, to, edgeId);
    if (why) { return { ok: false, why }; }
    this.step('Reconnect to ' + this.portOf(target).node.label, [{ t: 'key', list: 'edges', id: edgeId, key: end, value: target }]);
    return { ok: true, why: null };
  }

  /**
   * Renames a node.
   * @param {string} id
   * @param {string} label
   * @returns {boolean}
   */
  rename(id, label) { const n = this.node(id); return !!n && n.label !== label && this.step('Rename ' + n.label, [{ t: 'key', list: 'nodes', id, key: 'label', value: label }], 'rename:' + id); }

  /**
   * Lines nodes up on an edge of their box (left, right, top, bottom, center, middle); the layout rules of the grid canvas do the sum.
   * @param {string[]} ids at least two nodes
   * @param {string} edge
   * @returns {boolean}
   */
  align(ids, edge) {
    const ns = ids.map((id) => this.node(id)).filter(Boolean);
    if (ns.length < 2) { return false; }
    const rects = ns.map((n) => Object.assign({ x: n.at.x, y: n.at.y }, nodeSize(n, this.kinds))), out = alignRects(rects, edge), places = {};
    ns.forEach((n, i) => { places[n.id] = { x: out[i].x, y: out[i].y }; });
    return this.place(places, 'Align ' + ns.length + ' nodes ' + edge);
  }

  /**
   * Arranges every node with a layout of drishti-graph (layered left to right by default), as one step.
   * @param {('layered'|'radial'|'circular'|'force'|'grouped')} [name='layered']
   * @param {{direction: ('LR'|'TB'), only: string[]}} [o] only: arrange just these nodes
   * @returns {boolean}
   */
  autoLayout(name, o) {
    o = o || {};
    const only = o.only && o.only.length > 1 ? new Set(o.only) : null, ns = this.nodes.filter((n) => !only || only.has(n.id));
    if (!ns.length) { return false; }
    const g = { nodes: ns.map((n) => ({ id: n.id })), edges: this.edges.map((e) => ({ source: splitEnd(e.from).node, target: splitEnd(e.to).node })).filter((e) => ns.some((n) => n.id === e.source) && ns.some((n) => n.id === e.target)) };
    const dir = o.direction || 'LR', pos = layout(name || 'layered', g, { direction: dir, seed: 7 }).positions;
    const sx = dir === 'TB' ? 3 : 1.5, sy = dir === 'TB' ? 1.4 : 1.9;
    const raw = ns.map((n) => pos.get(n.id) || { x: 0, y: 0 }), minX = Math.min(...raw.map((p) => p.x)), minY = Math.min(...raw.map((p) => p.y));
    const ox = only ? Math.min(...ns.map((n) => n.at.x)) : GRID_PX, oy = only ? Math.min(...ns.map((n) => n.at.y)) : GRID_PX, places = {};
    ns.forEach((n, i) => { places[n.id] = { x: ox + (raw[i].x - minX) * sx, y: oy + (raw[i].y - minY) * sy }; });
    return this.place(places, 'Arrange ' + ns.length + ' nodes (' + (name || 'layered') + ')');
  }

  // ---- markers, from the host's lint keyed by id -----------------------------------------------------------------------------------

  /**
   * The host's lint: markers by node or edge id. Replaces the markers; the canvas draws and announces them.
   * @param {Object<string, {level: ('error'|'warning'), text: string}|Array<{level: string, text: string}>>} byId
   * @returns {{errors: number, warnings: number}}
   */
  setMarkers(byId) {
    this.markers = {};
    Object.keys(byId || {}).forEach((id) => { const l = [].concat(byId[id]).filter((m) => m && m.text); if (l.length && this.has(id)) { this.markers[id] = l; } });
    const c = this.markerCounts();
    this.events.emit('markers', c);
    return c;
  }

  /**
   * The counts of the markers now.
   * @returns {{errors: number, warnings: number}}
   */
  markerCounts() {
    let errors = 0, warnings = 0;
    Object.keys(this.markers).forEach((id) => this.markers[id].forEach((m) => { if (m.level === 'error') { errors++; } else { warnings++; } }));
    return { errors, warnings };
  }

  /**
   * The nodes as the outline takes them: each node with its outgoing connections as children (a connection's id is the edge's).
   * @returns {Array<{id: string, label: string, detail: string, children: Array<Object>}>}
   */
  outline() {
    return this.nodes.map((n) => ({ id: n.id, label: n.label, detail: (this.kinds[n.kind] || {}).label || n.kind,
      children: this.edges.filter((e) => splitEnd(e.from).node === n.id).map((e) => { const t = this.node(splitEnd(e.to).node); return { id: e.id, label: '→ ' + (t ? t.label : e.to), detail: e.from.slice(n.id.length + 1) + tx(' to ') + e.to.slice((t ? t.id : '').length + 1) }; }) }));
  }
}

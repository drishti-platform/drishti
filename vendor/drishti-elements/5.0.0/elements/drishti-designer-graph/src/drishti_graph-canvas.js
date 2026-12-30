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
/* The graph canvas of a designer: nodes with typed ports and directed edges, drawn over a GraphDoc (drishti_graph-doc.js). It adds no
   second command stack and no second drag system: every change is a step of the designer's CommandStack, the selection is the designer's
   Selection (the outline, the inspector and the YAML pane follow it), and every pointer action is a drag of the page's DragHub (move,
   connect from a port, move an edge's end, a marquee, a palette entry dropped). Every pointer action has a key: arrows pick the
   neighbour, Alt+arrows move, C connects (pick a source port, a target node, a target port), R and Shift+R reconnect an edge, E walks a
   node's edges, Delete deletes, Ctrl+Shift+arrows align, L arranges, Ctrl+Z and Ctrl+Y undo and redo. On a phone a tap on a port starts
   a connection and a tap on a node or port ends it. Nothing inline: positions go through the CSSOM, edges are SVG attributes. */
import { EventBus, SVG_NS, announce, h, buttonEl, tx } from '../../drishti-kernel/src/drishti_index.js';
import { designerKeys } from '../../drishti-designer/src/drishti_index.js';
import { neighbourInDirection } from '../../drishti-graph-core/src/drishti_index.js';
import { NODE_HEAD, PORT_ROW, GRID_PX, nodeSize, portPoint, splitEnd } from './drishti_graph-doc.js';

const MINI_W = 168, MINI_H = 104;

/** The keys of the graph canvas (the designer's scheme with the graph's own on top; a binding set to null is removed). */
export const GRAPH_KEYS = Object.freeze({
  'ArrowLeft': { type: 'nav', dir: 'left' }, 'ArrowRight': { type: 'nav', dir: 'right' }, 'ArrowUp': { type: 'nav', dir: 'up' }, 'ArrowDown': { type: 'nav', dir: 'down' },
  'Alt+ArrowLeft': { type: 'move', dx: -1, dy: 0 }, 'Alt+ArrowRight': { type: 'move', dx: 1, dy: 0 }, 'Alt+ArrowUp': { type: 'move', dx: 0, dy: -1 }, 'Alt+ArrowDown': { type: 'move', dx: 0, dy: 1 },
  'Shift+ArrowLeft': null, 'Shift+ArrowRight': null, 'Shift+ArrowUp': null, 'Shift+ArrowDown': null, '-': null, '=': null, '+': null, 'A': null,
  'Space': { type: 'toggle' }, 'C': { type: 'connect' }, 'R': { type: 'reconnect', end: 'to' }, 'Shift+R': { type: 'reconnect', end: 'from' }, 'E': { type: 'edges' }, 'L': { type: 'arrange' },
  'Mod+Shift+ArrowLeft': { type: 'align', edge: 'left' }, 'Mod+Shift+ArrowRight': { type: 'align', edge: 'right' }, 'Mod+Shift+ArrowUp': { type: 'align', edge: 'top' }, 'Mod+Shift+ArrowDown': { type: 'align', edge: 'bottom' },
  'Mod+D': null, 'Mod+C': null, 'Mod+X': null, 'Mod+V': null, 'Mod+G': null, 'Mod+Shift+G': null, 'Mod+]': null, 'Mod+[': null, 'Mod+Shift+]': null, 'Mod+Shift+[': null
});

const ALIGN_WORDS = { left: 'Left edges', right: 'Right edges', top: 'Top edges', bottom: 'Bottom edges', center: 'Centres, vertical line', middle: 'Centres, horizontal line' };
const ARRANGE = [['layered', 'LR', 'Layered, left to right'], ['layered', 'TB', 'Layered, top to bottom'], ['radial', 'LR', 'Radial'], ['circular', 'LR', 'Circular']];
const plural = (n, w) => n + ' ' + w + (n === 1 ? '' : 's');

/**
 * The canvas. Events: select {ids}, open {id}, status {text}, rendered.
 */
export class GraphCanvas {
  /**
   * @param {HTMLElement} el the element the canvas fills (it gets a toolbar, the scrolling world and a minimap)
   * @param {{doc: import('./drishti_graph-doc.js').GraphDoc, selection: import('../../drishti-designer/src/drishti_index.js').Selection, hub: import('../../drishti-designer/src/drishti_index.js').DragHub, label: string, readOnly: boolean, toolbar: boolean, minimap: boolean}} o
   *   doc: the node and edge document; selection and hub: the page's own (the same ones the palette, the outline and the inspector use)
   */
  constructor(el, o) {
    if (!o || !o.doc || !o.selection || !o.hub) { throw new Error('a graph canvas needs a document, the designer\'s selection and its drag hub'); }
    this.el = el;
    this.doc = el.ownerDocument;
    this.o = Object.assign({ label: tx('Graph canvas'), readOnly: false, toolbar: true, minimap: true }, o);
    this.g = o.doc;
    this.sel = o.selection;
    this.hub = o.hub;
    this.events = new EventBus();
    this.els = new Map();
    this.edgeEls = new Map();
    this.preview = null;
    this.mode = null;
    this.target = null;
    this.key = designerKeys('select', GRAPH_KEYS);
    this.offs = [];
    this.build();
    this.offs.push(this.g.on('change', () => this.render()));
    this.offs.push(this.g.on('markers', (c) => this.markersChanged(c)));
    this.offs.push(this.sel.on('change', (s) => { this.mark(); this.events.emit('select', s); if (s.source === 'key' || s.source === 'outline') { this.focusPrimary(); } }));
    this.offs.push(this.g.stack.on('change', () => this.tools()));
    this.wire();
    this.render();
  }

  /**
   * Listens to one of its events; answers the function that stops listening.
   * @param {string} name
   * @param {function(Object): void} fn
   * @returns {function(): void}
   */
  on(name, fn) { return this.events.on(name, fn); }

  /** @private */
  build() {
    const d = this.doc, el = this.el;
    el.classList.add('dgn-canvas');
    this.toolbar = this.o.toolbar ? this.buildToolbar() : null;
    this.statusEl = h(d, 'div', { cls: 'dgn-status', attrs: { 'aria-hidden': 'true' } });
    this.world = h(d, 'div', { cls: 'dgn-world' });
    this.svg = this.svgEl('svg', { class: 'dgn-edges', 'aria-hidden': 'true' });
    this.edgeLayer = this.svgEl('g', {});
    this.tempEdge = this.svgEl('path', { class: 'dgn-temp', hidden: 'hidden' });
    this.svg.append(this.edgeLayer, this.tempEdge);
    this.marquee = h(d, 'div', { cls: 'dgn-marquee', attrs: { hidden: true, 'aria-hidden': 'true' } });
    this.world.append(this.svg, this.marquee);
    this.scroll = h(d, 'div', { cls: 'dgn-scroll', attrs: { role: 'application', 'aria-label': this.o.label, 'aria-roledescription': tx('graph canvas'), tabindex: '0' } }, [this.world]);
    this.choose = h(d, 'div', { cls: 'dgn-choose', attrs: { role: 'listbox', tabindex: '-1', hidden: true } });
    this.mini = this.o.minimap ? this.buildMini() : null;
    el.append(...[this.toolbar, this.statusEl, this.scroll, this.mini, this.choose].filter(Boolean));
  }

  /** @private */
  svgEl(tag, attrs) {
    const e = this.doc.createElementNS(SVG_NS, tag);
    Object.keys(attrs || {}).forEach((k) => { if (attrs[k] !== null && attrs[k] !== undefined) { e.setAttribute(k, attrs[k]); } });
    return e;
  }

  /** @private */
  buildToolbar() {
    const d = this.doc, btn = (id, text, title, fn) => { const b = buttonEl(d, { cls: 'dgn-btn', text, attrs: { 'data-dg': id, title } }); b.addEventListener('click', fn); return b; };
    const pick = (id, label, items, fn) => {
      const s = h(d, 'select', { cls: 'dgn-select', attrs: { 'aria-label': label, 'data-dg': id } }, [h(d, 'option', { text: label, attrs: { value: '' } })].concat(items.map((x) => h(d, 'option', { text: x[1], attrs: { value: x[0] } }))));
      s.addEventListener('change', () => { const v = s.value; s.value = ''; if (v) { fn(v); } });
      return s;
    };
    this.btn = {
      undo: btn('undo', 'Undo', 'Undo (Ctrl+Z)', () => this.run({ type: 'undo' })), redo: btn('redo', 'Redo', 'Redo (Ctrl+Y)', () => this.run({ type: 'redo' })),
      connect: btn('connect', 'Connect', 'Connect the selected node to another (C)', () => this.run({ type: 'connect' })),
      del: btn('delete', 'Delete', 'Delete the selection (Delete)', () => this.run({ type: 'delete' }))
    };
    this.alignSel = pick('align', 'Align', Object.keys(ALIGN_WORDS).map((k) => [k, ALIGN_WORDS[k]]), (v) => this.run({ type: 'align', edge: v }));
    this.arrangeSel = pick('arrange', 'Arrange', ARRANGE.map((a, i) => [String(i), a[2]]), (v) => this.arrange(ARRANGE[+v]));
    return h(d, 'div', { cls: 'dgn-toolbar', attrs: { role: 'toolbar', 'aria-label': this.o.label + ' tools' } }, [this.btn.undo, this.btn.redo, this.btn.connect, this.btn.del, this.alignSel, this.arrangeSel]);
  }

  /** @private */
  buildMini() {
    const d = this.doc;
    this.miniSvg = this.svgEl('svg', { class: 'dgn-mini-svg', viewBox: '0 0 ' + MINI_W + ' ' + MINI_H, width: String(MINI_W), height: String(MINI_H), 'aria-hidden': 'true' });
    return h(d, 'div', { cls: 'dgn-mini', attrs: { 'aria-hidden': 'true' } }, [this.miniSvg]);
  }

  /** @private enables the toolbar for the selection and the stack */
  tools() {
    if (!this.toolbar) { return; }
    const s = this.g.stack.state(), ids = this.sel.list(), nodes = ids.filter((i) => this.g.node(i));
    const ro = this.o.readOnly;
    this.btn.undo.disabled = ro || !s.canUndo; this.btn.redo.disabled = ro || !s.canRedo;
    this.btn.undo.title = s.canUndo ? tx('Undo ') + s.undoLabel + ' (Ctrl+Z)' : tx('Nothing to undo'); this.btn.redo.title = s.canRedo ? tx('Redo ') + s.redoLabel + ' (Ctrl+Y)' : tx('Nothing to redo');
    this.btn.connect.disabled = ro || nodes.length !== 1; this.btn.del.disabled = ro || !ids.length;
    this.alignSel.disabled = ro || nodes.length < 2; this.arrangeSel.disabled = ro || !this.g.nodes.length;
  }

  // ---- drawing ----------------------------------------------------------------------------------------------------------------------

  /**
   * A node as the canvas draws it now (a drag's preview in place of its place).
   * @param {Object} n
   * @returns {Object}
   */
  at(n) { const p = this.preview && this.preview[n.id]; return p ? { id: n.id, kind: n.kind, at: p } : n; }

  /**
   * Draws the document again: nodes made, placed and labelled, edges drawn, markers shown, the minimap.
   * @returns {void}
   */
  render() {
    const g = this.g, ids = new Set(g.nodes.map((n) => n.id));
    this.els.forEach((e, id) => { if (!ids.has(id)) { e.remove(); this.els.delete(id); } });
    let right = 0, bottom = 0;
    g.nodes.forEach((n) => {
      let e = this.els.get(n.id);
      if (!e) { e = this.makeNode(n); this.els.set(n.id, e); this.world.appendChild(e); }
      this.fill(e, n);
      const p = this.at(n), s = nodeSize(n, g.kinds);
      e.style.setProperty('left', p.at.x + 'px'); e.style.setProperty('top', p.at.y + 'px'); e.style.setProperty('width', s.w + 'px'); e.style.setProperty('height', s.h + 'px');
      right = Math.max(right, p.at.x + s.w); bottom = Math.max(bottom, p.at.y + s.h);
    });
    this.world.style.setProperty('width', (right + 160) + 'px'); this.world.style.setProperty('height', (bottom + 120) + 'px');
    this.svg.setAttribute('width', String(right + 160)); this.svg.setAttribute('height', String(bottom + 120));
    this.drawEdges();
    this.sel.prune((id) => g.has(id));
    this.mark();
    this.drawMini();
    this.tools();
    this.events.emit('rendered', { nodes: g.nodes.length, edges: g.edges.length });
  }

  /** @private */
  makeNode(n) {
    const d = this.doc, k = this.g.kinds[n.kind] || { ports: [] };
    const e = h(d, 'div', { cls: 'dgn-node', attrs: { role: 'group', tabindex: '-1', 'data-dg-node': n.id, 'data-kind': n.kind } }, [
      h(d, 'div', { cls: 'dgn-head' }, [h(d, 'span', { cls: 'dgn-title' }), h(d, 'span', { cls: 'dgn-kind', text: k.label || n.kind }), h(d, 'span', { cls: 'dgn-badge', attrs: { hidden: true } })])]);
    ['in', 'out'].forEach((dir) => k.ports.filter((p) => p.dir === dir).forEach((p, i) => {
      const b = buttonEl(d, { cls: 'dgn-port dgn-' + dir, attrs: { tabindex: '-1', 'data-end': n.id + '.' + p.id, 'data-dir': dir, 'data-type': p.type, 'aria-label': '' } }, [
        h(d, 'span', { cls: 'dgn-dot', attrs: { 'aria-hidden': 'true' } }), h(d, 'span', { cls: 'dgn-plabel', text: p.label, attrs: { 'aria-hidden': 'true' } }), h(d, 'span', { cls: 'dgn-ptype', text: p.type, attrs: { 'aria-hidden': 'true' } })]);
      b.style.setProperty('top', (NODE_HEAD + i * PORT_ROW) + 'px'); b.style.setProperty('height', PORT_ROW + 'px');
      e.appendChild(b);
    }));
    return e;
  }

  /** @private labels, markers and connection state of a node's element */
  fill(e, n) {
    const g = this.g, k = g.kinds[n.kind] || { ports: [] }, ms = g.markers[n.id] || [];
    e.querySelector('.dgn-title').textContent = n.label;
    const worst = ms.some((m) => m.level === 'error') ? 'error' : ms.length ? 'warning' : '';
    e.classList.toggle('dgn-error', worst === 'error'); e.classList.toggle('dgn-warning', worst === 'warning');
    const badge = e.querySelector('.dgn-badge');
    badge.hidden = !worst; badge.textContent = worst ? (worst === 'error' ? tx('Error') : tx('Warning')) + (ms.length > 1 ? ' ×' + ms.length : '') : '';
    badge.title = ms.map((m) => m.text).join('\n');
    e.querySelectorAll('.dgn-port').forEach((b) => {
      const end = b.getAttribute('data-end'), p = k.ports.find((x) => x.id === splitEnd(end).port), used = g.edges.filter((x) => x.from === end || x.to === end).length;
      b.setAttribute('aria-label', n.label + ', ' + (p.dir === 'out' ? 'output ' : 'input ') + p.label + ', ' + p.type + (used ? ', ' + plural(used, 'connection') : tx(', not connected')) + tx('. Press to start a connection.'));
      b.classList.toggle('dgn-used', used > 0);
    });
    e.setAttribute('aria-label', this.describe(n));
  }

  /**
   * The words a screen reader says on a node: its label and kind, whether it is selected, its connections and its markers.
   * @param {Object} n
   * @returns {string}
   */
  describe(n) {
    const g = this.g, out = g.edges.filter((e) => splitEnd(e.from).node === n.id), inn = g.edges.filter((e) => splitEnd(e.to).node === n.id), ms = g.markers[n.id] || [];
    const name = (end) => { const t = g.node(splitEnd(end).node); return t ? t.label : end; };
    return n.label + ', ' + ((g.kinds[n.kind] || {}).label || n.kind) + '. ' + (this.sel.has(n.id) ? 'Selected. ' : '') + plural(inn.length, 'incoming connection') + (inn.length ? ' from ' + inn.map((e) => name(e.from)).join(', ') : '') + '; '
      + plural(out.length, 'outgoing connection') + (out.length ? ' to ' + out.map((e) => name(e.to)).join(', ') : '') + '.' + ms.map((m) => ' ' + (m.level === 'error' ? 'Error' : 'Warning') + ': ' + m.text).join('');
  }

  /** @private */
  edgePath(a, b) {
    const dx = Math.max(48, Math.abs(b.x - a.x) / 2);
    return 'M' + a.x + ' ' + a.y + ' C' + (a.x + dx) + ' ' + a.y + ' ' + (b.x - dx) + ' ' + b.y + ' ' + b.x + ' ' + b.y;
  }

  /** @private the point of a port, with the drag's preview */
  point(end) { const s = splitEnd(end), n = this.g.node(s.node); return n ? portPoint(this.at(n), s.port, this.g.kinds) : null; }

  /** @private */
  drawEdges() {
    const g = this.g, seen = new Set();
    g.edges.forEach((e) => {
      const a = this.point(e.from), b = this.point(e.to);
      if (!a || !b) { return; }
      seen.add(e.id);
      let ge = this.edgeEls.get(e.id);
      if (!ge) {
        ge = this.svgEl('g', { class: 'dgn-edge', 'data-dg-edge': e.id });
        ge.append(this.svgEl('path', { class: 'dgn-hit' }), this.svgEl('path', { class: 'dgn-line' }), this.svgEl('path', { class: 'dgn-arrow' }), this.svgEl('g', { class: 'dgn-emark' }));
        this.edgeEls.set(e.id, ge); this.edgeLayer.appendChild(ge);
      }
      const d = this.edgePath(a, b);
      ge.children[0].setAttribute('d', d); ge.children[1].setAttribute('d', d);
      ge.children[2].setAttribute('d', 'M' + b.x + ' ' + b.y + ' l-10 -5.5 v11 z');
      const ms = g.markers[e.id] || [], worst = ms.some((m) => m.level === 'error') ? 'error' : ms.length ? 'warning' : '', mk = ge.children[3];
      ge.setAttribute('class', 'dgn-edge' + (worst ? ' dgn-' + worst : '') + (this.sel.has(e.id) ? ' dgn-selected' : ''));
      mk.textContent = '';
      if (worst) {
        mk.appendChild(this.svgEl('rect', { x: String((a.x + b.x) / 2 - 22), y: String((a.y + b.y) / 2 - 9), width: '44', height: '18', rx: '9' }));
        const t = this.svgEl('text', { x: String((a.x + b.x) / 2), y: String((a.y + b.y) / 2 + 4), 'text-anchor': 'middle' }); t.textContent = worst === 'error' ? tx('Error') : tx('Warn');
        const ti = this.svgEl('title', {}); ti.textContent = ms.map((m) => m.text).join('\n'); mk.append(t, ti);
      }
    });
    this.edgeEls.forEach((ge, id) => { if (!seen.has(id)) { ge.remove(); this.edgeEls.delete(id); } });
  }

  /** @private the minimap: a rectangle for each node, the viewport, a click scrolls there */
  drawMini() {
    if (!this.miniSvg) { return; }
    const g = this.g, boxes = g.nodes.map((n) => g.box(n.id)), W = Math.max(400, ...boxes.map((b) => b.x + b.w + 40)), H = Math.max(240, ...boxes.map((b) => b.y + b.h + 40)), k = Math.min(MINI_W / W, MINI_H / H);
    this.miniK = k;
    this.miniSvg.textContent = '';
    boxes.forEach((b, i) => { const n = g.nodes[i], ms = g.markers[n.id]; this.miniSvg.appendChild(this.svgEl('rect', { class: 'dgn-mn' + (this.sel.has(n.id) ? ' dgn-selected' : '') + (ms ? ' dgn-error' : ''), x: String(b.x * k), y: String(b.y * k), width: String(Math.max(3, b.w * k)), height: String(Math.max(2, b.h * k)) })); });
    this.viewRect = this.svgEl('rect', { class: 'dgn-view' });
    this.miniSvg.appendChild(this.viewRect);
    this.drawView();
  }

  /** @private */
  drawView() {
    if (!this.viewRect) { return; }
    const s = this.scroll, k = this.miniK || 1;
    this.viewRect.setAttribute('x', String(s.scrollLeft * k)); this.viewRect.setAttribute('y', String(s.scrollTop * k));
    this.viewRect.setAttribute('width', String(Math.min(MINI_W, (s.clientWidth || 400) * k))); this.viewRect.setAttribute('height', String(Math.min(MINI_H, (s.clientHeight || 300) * k)));
  }

  /** @private selection, focus stops and the target of a connection drawn */
  mark() {
    const cur = this.currentNode();
    this.els.forEach((e, id) => {
      e.classList.toggle('dgn-selected', this.sel.has(id)); e.classList.toggle('dgn-target', !!this.target && this.target.node === id);
      e.setAttribute('tabindex', cur === id ? '0' : '-1');
      const n = this.g.node(id); if (n) { e.setAttribute('aria-label', this.describe(n)); }
    });
    this.edgeEls.forEach((ge, id) => ge.classList.toggle('dgn-selected', this.sel.has(id)));
    this.scroll.setAttribute('tabindex', this.els.size ? '-1' : '0');
    this.drawHandles();
    this.drawMini();
    this.tools();
  }

  /** @private the node the keys work from: the primary pick if it is a node, else the node an edge starts at, else the first */
  currentNode() {
    const p = this.sel.primary();
    if (p && this.g.node(p)) { return p; }
    const e = p && this.g.edge(p);
    if (e) { return splitEnd(e.from).node; }
    return this.g.nodes.length ? this.g.nodes[0].id : null;
  }

  /** @private */
  focusPrimary() { const id = this.currentNode(), e = id && this.els.get(id); if (e) { e.focus({ preventScroll: false }); } }

  /**
   * Says something: on the line under the toolbar and to a screen reader.
   * @param {string} text
   * @returns {void}
   */
  say(text) { this.statusEl.textContent = text; announce(text, { document: this.doc }); this.events.emit('status', { text }); }

  /** @private */
  markersChanged(c) {
    this.render();
    const list = [];
    Object.keys(this.g.markers).forEach((id) => { const n = this.g.node(id), what = n ? n.label : 'a connection'; this.g.markers[id].forEach((m) => list.push((m.level === 'error' ? 'Error' : 'Warning') + ' on ' + what + ': ' + m.text)); });
    this.say(c.errors + c.warnings ? plural(c.errors, 'error') + tx(' and ') + plural(c.warnings, 'warning') + '. ' + list.slice(0, 3).join('. ') + (list.length > 3 ? tx('. And ') + (list.length - 3) + ' more.' : '') : tx('No problems found.'));
  }

  // ---- the pointer: every action is a drag of the page's DragHub ------------------------------------------------------------------

  /** @private client coordinates in the world */
  local(x, y) { const r = this.scroll.getBoundingClientRect(); return { x: x - r.left + this.scroll.scrollLeft, y: y - r.top + this.scroll.scrollTop }; }

  /** @private */
  wire() {
    const on = (t, ev, fn) => { t.addEventListener(ev, fn); this.offs.push(() => t.removeEventListener(ev, fn)); };
    const hub = this.hub, ro = () => this.o.readOnly;
    // node move, connect from a port, the end of a selected edge: from the world's nodes
    this.offs.push(hub.draggable(this.world, { handle: '.dgn-head, .dgn-port, .dgn-handle', payload: (e) => {
      if (ro() || this.mode) { return null; }
      const port = e.target.closest('.dgn-port'), hd = e.target.closest('.dgn-handle'), node = e.target.closest('.dgn-node');
      if (hd) { return { graph: 'reconnect', edge: hd.getAttribute('data-edge'), end: hd.getAttribute('data-end'), label: tx('Connection') }; }
      if (port) { return { graph: 'connect', end: port.getAttribute('data-end'), dir: port.getAttribute('data-dir'), x0: e.clientX, y0: e.clientY, label: tx('Connect from {x}', { x: port.getAttribute('data-end') }) }; }
      if (!node) { return null; }
      const id = node.getAttribute('data-dg-node');
      if (!this.sel.has(id)) { this.sel.pick(id, e.shiftKey || e.ctrlKey || e.metaKey, 'canvas'); }
      return { graph: 'move', ids: this.sel.list().filter((i) => this.g.node(i)), x0: e.clientX, y0: e.clientY, label: this.sel.size() > 1 ? plural(this.sel.size(), 'node') : (this.g.node(id) || {}).label };
    }, label: (p) => p.label || '' }));
    // a marquee on the empty ground (mouse and pen: a finger scrolls)
    this.offs.push(hub.draggable(this.scroll, { payload: (e) => {
      if (e.pointerType === 'touch' || this.mode || (e.target !== this.scroll && e.target !== this.world && e.target !== this.svg)) { return null; }
      const p = this.local(e.clientX, e.clientY);
      return { graph: 'marquee', x0: p.x, y0: p.y, add: e.shiftKey || e.ctrlKey || e.metaKey, base: this.sel.list(), label: tx('Select') };
    }, label: () => 'Select' }));
    this.scroll.style.setProperty('touch-action', 'pan-x pan-y');                       // draggable() made it none: a finger scrolls the world
    this.world.style.setProperty('touch-action', 'pan-x pan-y');
    this.offs.push(hub.target({ el: this.scroll, accepts: (p) => !ro() && (!!p.graph || !!p.palette),
      over: (x, y, p) => this.over(x, y, p), leave: () => this.leave(), drop: (x, y, p) => this.drop(x, y, p) }));
    on(this.world, 'click', (e) => this.click(e));
    on(this.el, 'keydown', (e) => this.keydown(e));
    on(this.scroll, 'scroll', () => this.drawView());
    if (this.mini) {
      const go = (e) => { const r = this.miniSvg.getBoundingClientRect(), k = this.miniK || 1; this.scroll.scrollLeft = (e.clientX - r.left) / k - this.scroll.clientWidth / 2; this.scroll.scrollTop = (e.clientY - r.top) / k - this.scroll.clientHeight / 2; };
      on(this.mini, 'pointerdown', (e) => { go(e); const mv = (ev) => go(ev), up = () => { this.doc.removeEventListener('pointermove', mv); this.doc.removeEventListener('pointerup', up); }; this.doc.addEventListener('pointermove', mv); this.doc.addEventListener('pointerup', up); });
    }
    on(this.choose, 'keydown', (e) => this.chooseKey(e));
  }

  /** @private */
  over(x, y, p) {
    const pt = this.local(x, y);
    if (p.graph === 'move') {
      const dx = Math.round(x - p.x0), dy = Math.round(y - p.y0);
      this.preview = {};
      p.ids.forEach((id) => { const n = this.g.node(id); if (n) { this.preview[id] = { x: Math.max(0, n.at.x + dx), y: Math.max(0, n.at.y + dy) }; } });
      this.render();
    } else if (p.graph === 'connect' || p.graph === 'reconnect') {
      const fixed = p.graph === 'connect' ? p.end : (p.end === 'from' ? this.g.edge(p.edge).to : this.g.edge(p.edge).from), a = this.point(fixed);
      const outFirst = p.graph === 'connect' ? p.dir === 'out' : p.end === 'to';
      if (a) { this.tempEdge.removeAttribute('hidden'); this.tempEdge.setAttribute('d', outFirst ? this.edgePath(a, pt) : this.edgePath(pt, a)); }
      const over = this.portUnder(x, y), end = over && over.getAttribute('data-end');
      this.portFeedback(over, end ? this.pairRefusal(p, end) : null);
    } else if (p.graph === 'marquee') {
      const x1 = Math.min(p.x0, pt.x), y1 = Math.min(p.y0, pt.y), w = Math.abs(pt.x - p.x0), hh = Math.abs(pt.y - p.y0);
      this.marquee.hidden = false;
      this.marquee.style.setProperty('left', x1 + 'px'); this.marquee.style.setProperty('top', y1 + 'px'); this.marquee.style.setProperty('width', w + 'px'); this.marquee.style.setProperty('height', hh + 'px');
      const inside = this.g.nodes.filter((n) => { const b = this.g.box(n.id); return b.x < x1 + w && b.x + b.w > x1 && b.y < y1 + hh && b.y + b.h > y1; }).map((n) => n.id);
      this.sel.set(p.add ? p.base.concat(inside.filter((i) => p.base.indexOf(i) < 0)) : inside, 'canvas');
    } else if (p.palette) {
      this.marquee.hidden = false;
      this.marquee.style.setProperty('left', pt.x + 'px'); this.marquee.style.setProperty('top', pt.y + 'px'); this.marquee.style.setProperty('width', '120px'); this.marquee.style.setProperty('height', '40px');
    }
  }

  /** @private the port element under a point */
  portUnder(x, y) { const p = this.under(x, y, '.dgn-port'); return p && this.world.contains(p) ? p : null; }

  /** @private the first element under a point that matches (an end handle over a port does not hide the port) */
  under(x, y, sel) { const l = this.doc.elementsFromPoint(x, y); for (let i = 0; i < l.length; i++) { const m = l[i].closest && l[i].closest(sel); if (m) { return m; } } return null; }

  /** @private the reason a drag's ends cannot be joined, or null */
  pairRefusal(p, end) {
    if (p.graph === 'connect') { return p.dir === 'out' ? this.g.refuse(p.end, end) : this.g.refuse(end, p.end); }
    const e = this.g.edge(p.edge);
    return this.g.refuse(p.end === 'from' ? end : e.from, p.end === 'to' ? end : e.to, e.id);
  }

  /** @private colours the port under the pointer: fits, or does not (and says why in its title) */
  portFeedback(port, why) {
    this.world.querySelectorAll('.dgn-port.dgn-fit, .dgn-port.dgn-nofit').forEach((b) => b.classList.remove('dgn-fit', 'dgn-nofit'));
    if (port) { port.classList.add(why ? 'dgn-nofit' : 'dgn-fit'); if (why) { this.statusEl.textContent = why; } }
  }

  /** @private */
  leave() {
    this.preview = null; this.tempEdge.setAttribute('hidden', 'hidden'); this.marquee.hidden = true; this.portFeedback(null);
    this.render();
  }

  /** @private */
  drop(x, y, p) {
    const pt = this.local(x, y), g = this.g;
    if (p.graph === 'move') {
      const dx = Math.round(x - p.x0), dy = Math.round(y - p.y0);
      if (dx || dy) { g.move(p.ids, dx, dy); this.say(p.ids.length > 1 ? plural(p.ids.length, 'node') + ' moved.' : (g.node(p.ids[0]) || {}).label + tx(' moved.')); }
    } else if (p.graph === 'connect' || p.graph === 'reconnect') {
      const port = this.portUnder(x, y), end = port && port.getAttribute('data-end');
      if (!end) {
        const ne = this.under(x, y, '.dgn-node');
        if (ne && p.graph === 'connect') { this.finishOnNode(p.end, ne.getAttribute('data-dg-node')); }
        return;
      }
      if (p.graph === 'connect') { this.joinEnds(p.dir === 'out' ? p.end : end, p.dir === 'out' ? end : p.end); } else { this.joinReconnect(p.edge, p.end, end); }
    } else if (p.palette) {
      this.addAt(p.palette, { x: pt.x, y: pt.y });
    }
  }

  /** @private */
  joinEnds(from, to) {
    const r = this.g.connect(from, to);
    if (r.ok) { this.sel.set(r.id, 'canvas'); this.say(tx('Connected {label} to {label2}.', { label: this.g.portOf(from).node.label, label2: this.g.portOf(to).node.label })); } else { this.say(r.why); }
    return r.ok;
  }

  /** @private */
  joinReconnect(edgeId, end, target) {
    const r = this.g.reconnect(edgeId, end, target);
    this.say(r.ok ? tx('Connection moved to ') + this.g.portOf(target).node.label + '.' : r.why);
    return r.ok;
  }

  /** @private a drag or tap that ended on a node, not a port: the only fitting port is taken, else the person chooses */
  finishOnNode(end, nodeId) {
    const c = this.g.candidates(end, nodeId);
    if (!c.length) { this.say(tx('Nothing on {label} can connect to that port.', { label: this.g.node(nodeId).label })); return; }
    if (c.length === 1) { this.pairOf(end, c[0].end); return; }
    this.openChoose(c.map((x) => ({ id: x.end, label: x.port.label + ' (' + x.port.type + ')' })), tx('Port of ') + this.g.node(nodeId).label, nodeId, (pick) => this.pairOf(end, pick));
  }

  /** @private end is the fixed one; the pair is made out to in whichever way round it is */
  pairOf(a, b) {
    const pa = this.g.portOf(a);
    return pa.port.dir === 'out' ? this.joinEnds(a, b) : this.joinEnds(b, a);
  }

  // ---- adding -----------------------------------------------------------------------------------------------------------------------------

  /**
   * Adds a node of a kind at a place and selects it (a palette drop, or the palette's Enter).
   * @param {string} kind
   * @param {{x: number, y: number}} [at] default: beside the selected node, or the next free place
   * @returns {?string} the id
   */
  addAt(kind, at) {
    const g = this.g;
    if (!g.kinds[kind]) { return null; }
    let p = at;
    if (!p) {
      const cur = this.currentNode(), b = cur && g.box(cur);
      p = b ? { x: b.x + b.w + 72, y: b.y } : { x: GRID_PX, y: GRID_PX };
      while (g.nodes.some((n) => Math.abs(n.at.x - p.x) < 40 && Math.abs(n.at.y - p.y) < 40)) { p = { x: p.x, y: p.y + 96 }; }
    }
    const id = g.addNode(kind, { x: Math.round(p.x / 8) * 8, y: Math.round(p.y / 8) * 8 });
    if (id) { this.sel.set(id, 'key'); this.say(tx('Added {label}.', { label: g.node(id).label })); }
    return id;
  }

  // ---- clicks and taps ------------------------------------------------------------------------------------------------------------------

  /** @private */
  click(e) {
    const add = e.shiftKey || e.ctrlKey || e.metaKey, port = e.target.closest('.dgn-port'), node = e.target.closest('.dgn-node'), edge = e.target.closest('.dgn-edge');
    if (this.mode) {
      if (port) { this.finishMode(port.getAttribute('data-end')); } else if (node) { this.finishOnNodeMode(node.getAttribute('data-dg-node')); }
      return;
    }
    if (port && !this.o.readOnly) { this.beginAt(port.getAttribute('data-end')); return; }
    if (node) { this.sel.pick(node.getAttribute('data-dg-node'), add, 'canvas'); node.focus({ preventScroll: true }); }
    else if (edge) { this.sel.pick(edge.getAttribute('data-dg-edge'), add, 'canvas'); this.scroll.focus({ preventScroll: true }); this.sayEdge(edge.getAttribute('data-dg-edge')); }
    else if (e.target === this.scroll || e.target === this.world || e.target === this.svg) { this.sel.clear(); }
  }

  /** @private */
  sayEdge(id) {
    const e = this.g.edge(id), a = e && this.g.portOf(e.from), b = e && this.g.portOf(e.to);
    if (a && b) { this.say(tx('Connection from {label} {label2} to {label3} {label4} selected.', { label: a.node.label, label2: a.port.label, label3: b.node.label, label4: b.port.label })); }
  }

  // ---- the keyboard -----------------------------------------------------------------------------------------------------------------------

  /** @private */
  keydown(e) {
    if (e.target.closest && e.target.closest('input, textarea, [contenteditable]')) { return; }
    if (e.target.closest && e.target.closest('.dgn-toolbar')) { return; }
    if (this.choose.contains(e.target)) { return; }
    if ((e.key === 'Enter' || e.key === ' ') && e.target.closest && e.target.closest('.dgn-port')) { return; }   // the port is a button: its click does it
    const a = this.key(e);
    if (!a) { return; }
    if (this.run(a, e)) { e.preventDefault(); e.stopPropagation(); }
  }

  /**
   * Does a key's action (also the toolbar's).
   * @param {{type: string}} a
   * @param {Event} [e]
   * @returns {boolean} whether it was the canvas's
   */
  run(a, e) {
    const g = this.g, ro = this.o.readOnly, ids = this.sel.list(), nodes = ids.filter((i) => g.node(i));
    if (this.mode) { return this.modeKey(a); }
    switch (a.type) {
      case 'nav': return this.nav(a.dir);
      case 'select': { const l = g.nodes; if (!l.length) { return false; } this.sel.set((a.dir === 'last' ? l[l.length - 1] : l[0]).id, 'key'); return true; }
      case 'toggle': { const c = this.currentNode(); if (c) { this.sel.pick(c, true, 'key'); } return !!c; }
      case 'selectAll': this.sel.set(g.nodes.map((n) => n.id), 'key'); this.say(tx('All {x} selected.', { x: plural(g.nodes.length, 'node') })); return true;
      case 'escape': if (this.sel.size()) { this.sel.clear(); return true; } return false;
      case 'open': { const p = this.sel.primary(); if (p) { this.events.emit('open', { id: p }); } return !!p; }
      case 'undo': { if (ro) { return true; } const c = g.stack.undo(); this.say(c ? tx('Undid ') + c.label + '.' : tx('Nothing to undo.')); return true; }
      case 'redo': { if (ro) { return true; } const c = g.stack.redo(); this.say(c ? tx('Redid ') + c.label + '.' : tx('Nothing to redo.')); return true; }
      case 'delete': { if (ro || !ids.length) { return !!ids.length; } const n = g.remove(ids); this.say(tx('Deleted {x}.', { x: plural(n, 'item') })); this.focusPrimary(); return true; }
      case 'move': {
        if (ro || !nodes.length) { return true; }
        g.move(nodes, a.dx * GRID_PX, a.dy * GRID_PX, { merge: true });
        this.say(nodes.length > 1 ? plural(nodes.length, 'node') + ' moved.' : g.node(nodes[0]).label + tx(' at ') + g.node(nodes[0]).at.x + ', ' + g.node(nodes[0]).at.y + '.');
        return true;
      }
      case 'align': { if (ro) { return true; } if (nodes.length < 2) { this.say(tx('Select two or more nodes to align them.')); return true; } g.align(nodes, a.edge); this.say(plural(nodes.length, 'node') + ' aligned: ' + ALIGN_WORDS[a.edge].toLowerCase() + '.'); return true; }
      case 'arrange': if (!ro) { this.arrange(ARRANGE[0]); } return true;
      case 'connect': { if (ro) { return true; } if (nodes.length !== 1) { this.say(tx('Select one node, then press C to connect it.')); return true; } this.beginNode(nodes[0]); return true; }
      case 'reconnect': { if (ro) { return true; } const p = this.sel.primary(); if (!p || !g.edge(p)) { this.say(tx('Select a connection first (E walks the connections of a node).')); return true; } this.beginReconnect(p, a.end); return true; }
      case 'edges': return this.walkEdges();
      default: return false;
    }
  }

  /** @private arrows pick the neighbour: the node that lies best in the direction */
  nav(dir) {
    const cur = this.currentNode(), g = this.g;
    if (!cur) { return false; }
    const c = (id) => { const b = g.box(id); return { id, x: b.x + b.w / 2, y: b.y + b.h / 2 }; };
    const next = neighbourInDirection(c(cur), g.nodes.filter((n) => n.id !== cur).map((n) => c(n.id)), dir);
    if (next) { this.sel.set(next, 'key'); }                                            // the focus moves to it: its label is what is read
    return true;
  }

  /** @private E: the next connection of the current node (incoming first, then outgoing), then back to the node */
  walkEdges() {
    const cur = this.currentNode(), g = this.g;
    if (!cur) { return false; }
    const list = g.edges.filter((e) => splitEnd(e.to).node === cur).concat(g.edges.filter((e) => splitEnd(e.from).node === cur));
    if (!list.length) { this.say(g.node(cur).label + tx(' has no connections.')); return true; }
    const p = this.sel.primary(), i = list.findIndex((e) => e.id === p);
    if (i === list.length - 1) { this.sel.set(cur, 'key'); return true; }
    this.sel.set(list[i + 1].id, 'canvas'); this.sayEdge(list[i + 1].id);
    return true;
  }

  /** @private */
  arrange(a) {
    const nodes = this.sel.list().filter((i) => this.g.node(i));
    if (this.g.autoLayout(a[0], { direction: a[1], only: nodes.length > 1 ? nodes : null })) { this.say(tx('Arranged {x}: {x2}.', { x: (nodes.length > 1 ? plural(nodes.length, 'node') : 'the graph'), x2: a[2].toLowerCase() })); }
  }

  // ---- the keyboard connect: source port, target node, target port --------------------------------------------------------------------

  /** @private C on a node: its ports that can connect to something; one is taken, several are chosen from */
  beginNode(nodeId) {
    const g = this.g, n = g.node(nodeId), k = g.kinds[n.kind];
    const ports = k.ports.filter((p) => g.nodes.some((o) => o.id !== nodeId && g.candidates(nodeId + '.' + p.id, o.id).length));
    if (!ports.length) { this.say(n.label + tx(' has no port that can connect to another node.')); return; }
    if (ports.length === 1) { this.beginAt(nodeId + '.' + ports[0].id); return; }
    this.openChoose(ports.map((p) => ({ id: nodeId + '.' + p.id, label: (p.dir === 'out' ? tx('Output ') : tx('Input ')) + p.label + ' (' + p.type + ')' })), tx('Connect from a port of ') + n.label, nodeId, (end) => this.beginAt(end));
  }

  /** @private the source end is known: the targets are the other nodes with a port that fits */
  beginAt(end) {
    const g = this.g, from = splitEnd(end).node, targets = g.nodes.filter((n) => n.id !== from && g.candidates(end, n.id).length);
    if (!targets.length) { this.say(tx('Nothing can connect to {label} of {label2}.', { label: g.portOf(end).port.label, label2: g.node(from).label })); return; }
    this.mode = { kind: 'connect', end, targets: targets.map((n) => n.id) };
    this.setTarget(this.nearest(from, this.mode.targets));
    this.el.classList.add('dgn-connecting');
    this.say(tx('Connecting {label} {label2}. Choose a target: arrows move, Enter connects, Escape cancels. {x}', { label: g.node(from).label, label2: g.portOf(end).port.label, x: this.describeTarget() }));
  }

  /** @private R and Shift+R: the end of an edge is moved; the targets are nodes with a port that fits the other end */
  beginReconnect(edgeId, endName) {
    const g = this.g, e = g.edge(edgeId), fixed = endName === 'to' ? e.from : e.to;
    const targets = g.nodes.filter((n) => n.id !== splitEnd(fixed).node && g.candidates(fixed, n.id).some((c) => !g.refuse(endName === 'to' ? fixed : c.end, endName === 'to' ? c.end : fixed, edgeId)));
    if (!targets.length) { this.say(tx('No other port fits that connection.')); return; }
    this.mode = { kind: 'reconnect', edge: edgeId, end: endName, fixed, targets: targets.map((n) => n.id) };
    this.setTarget(this.nearest(splitEnd(endName === 'to' ? e.to : e.from).node, this.mode.targets));
    this.el.classList.add('dgn-connecting');
    this.say(tx('Moving the {x} end. Choose a node: arrows move, Enter chooses, Escape cancels. {x2}', { x: (endName === 'to' ? 'receiving' : 'sending'), x2: this.describeTarget() }));
  }

  /** @private */
  nearest(fromId, ids) {
    const f = this.g.box(fromId), c = (id) => { const b = this.g.box(id); return Math.hypot(b.x - f.x, b.y - f.y) + (b.x > f.x ? 0 : 1e6); };      // a node to the right first: a message goes forward
    return ids.slice().sort((a, b) => c(a) - c(b))[0];
  }

  /** @private */
  setTarget(id) { this.target = id ? { node: id } : null; this.mark(); const e = id && this.els.get(id); if (e) { e.focus(); e.scrollIntoView && e.scrollIntoView({ block: 'nearest', inline: 'nearest' }); } }

  /** @private */
  describeTarget() { const n = this.target && this.g.node(this.target.node); return n ? 'Target: ' + n.label + '.' : ''; }

  /** @private keys while a connection is being made */
  modeKey(a) {
    const m = this.mode;
    if (a.type === 'escape') { this.cancelMode('Cancelled.'); return true; }
    if (a.type === 'open') { this.finishOnNodeMode(this.target.node); return true; }
    if (a.type === 'nav') {
      const cur = this.target.node, ids = m.targets, c = (id) => { const b = this.g.box(id); return { id, x: b.x + b.w / 2, y: b.y + b.h / 2 }; };
      let next = neighbourInDirection(c(cur), ids.filter((i) => i !== cur).map(c), a.dir);
      if (!next) { const i = ids.indexOf(cur), step = a.dir === 'left' || a.dir === 'up' ? -1 : 1; next = ids[(i + step + ids.length) % ids.length]; }
      this.setTarget(next); this.say(this.describeTarget());
      return true;
    }
    return a.type !== 'undo' && a.type !== 'redo' ? true : false;
  }

  /** @private */
  cancelMode(text) { this.mode = null; this.target = null; this.el.classList.remove('dgn-connecting'); this.mark(); if (text) { this.say(text); } this.focusPrimary(); }

  /** @private Enter or a tap on a node while a connection is being made */
  finishOnNodeMode(nodeId) {
    const m = this.mode, g = this.g;
    if (!m || m.targets.indexOf(nodeId) < 0) { this.say(tx('That node cannot take this connection.')); return; }
    const c = m.kind === 'connect' ? g.candidates(m.end, nodeId) : g.candidates(m.fixed, nodeId).filter((x) => !g.refuse(m.end === 'to' ? m.fixed : x.end, m.end === 'to' ? x.end : m.fixed, m.edge));
    if (c.length === 1) { this.finishMode(c[0].end); return; }
    this.openChoose(c.map((x) => ({ id: x.end, label: x.port.label + ' (' + x.port.type + ')' })), tx('Port of ') + g.node(nodeId).label, nodeId, (end) => this.finishMode(end));
  }

  /** @private the target port is known */
  finishMode(end) {
    const m = this.mode;
    if (!m) { return; }
    const ok = m.kind === 'connect' ? this.pairOf(m.end, end) : this.joinReconnect(m.edge, m.end, end);
    if (ok) { this.cancelMode(null); }
  }

  // ---- a small list to choose a port from -----------------------------------------------------------------------------------------------

  /** @private */
  openChoose(items, label, nearNode, done) {
    const d = this.doc, c = this.choose;
    this.chooseState = { items, done, i: 0, back: this.mode ? this.target && this.els.get(this.target.node) : this.els.get(nearNode) };
    c.textContent = '';
    c.setAttribute('aria-label', label);
    items.forEach((it, i) => c.appendChild(h(d, 'div', { cls: 'dgn-choice', text: it.label, attrs: { role: 'option', id: 'dgn-ch-' + i, 'data-i': String(i), 'aria-selected': i === 0 ? 'true' : 'false' } })));
    const b = this.g.box(nearNode), pr = this.scroll.getBoundingClientRect(), er = this.el.getBoundingClientRect();
    c.hidden = false;
    c.style.setProperty('left', Math.max(0, pr.left - er.left + b.x - this.scroll.scrollLeft + 12) + 'px'); c.style.setProperty('top', Math.max(0, pr.top - er.top + b.y - this.scroll.scrollTop + 36) + 'px');
    c.setAttribute('aria-activedescendant', 'dgn-ch-0');
    c.focus();
    c.onclick = (ev) => { const o = ev.target.closest('[data-i]'); if (o) { this.chooseState.i = +o.getAttribute('data-i'); this.chooseDone(true); } };
    this.say(label + ': ' + plural(items.length, 'choice') + tx('. Arrows choose, Enter takes it, Escape cancels.'));
  }

  /** @private */
  chooseKey(e) {
    const s = this.chooseState;
    if (!s) { return; }
    const move = (n) => { s.i = (s.i + n + s.items.length) % s.items.length; this.choose.querySelectorAll('[role=option]').forEach((o, i) => o.setAttribute('aria-selected', i === s.i ? 'true' : 'false')); this.choose.setAttribute('aria-activedescendant', 'dgn-ch-' + s.i); this.say(s.items[s.i].label); };
    if (e.key === 'ArrowDown' || e.key === 'ArrowRight') { move(1); } else if (e.key === 'ArrowUp' || e.key === 'ArrowLeft') { move(-1); }
    else if (e.key === 'Enter' || e.key === ' ') { this.chooseDone(true); } else if (e.key === 'Escape') { this.chooseDone(false); } else { return; }
    e.preventDefault(); e.stopPropagation();
  }

  /** @private */
  chooseDone(take) {
    const s = this.chooseState;
    this.chooseState = null; this.choose.hidden = true; this.choose.onclick = null;
    if (s && s.back) { s.back.focus(); }
    if (take && s) { s.done(s.items[s.i].id); } else if (this.mode) { this.cancelMode('Cancelled.'); }
  }

  /**
   * Draws the end handles of the selected connection so a pointer can drag them to another port.
   * @returns {void}
   */
  drawHandles() {
    this.world.querySelectorAll('.dgn-handle').forEach((x) => x.remove());
    const id = this.sel.primary(), e = id && this.g.edge(id);
    if (!e || this.o.readOnly) { return; }
    [['from', e.from], ['to', e.to]].forEach((x) => {
      const p = this.point(x[1]);
      if (!p) { return; }
      const b = h(this.doc, 'span', { cls: 'dgn-handle', attrs: { 'data-edge': id, 'data-end': x[0], 'aria-hidden': 'true', title: tx('Drag to another port') } });
      b.style.setProperty('left', p.x + 'px'); b.style.setProperty('top', p.y + 'px');
      this.world.appendChild(b);
    });
  }

  /**
   * Removes the listeners and the canvas's elements.
   * @returns {void}
   */
  destroy() { this.offs.forEach((f) => f()); this.offs = []; this.el.textContent = ''; this.el.classList.remove('dgn-canvas', 'dgn-connecting'); }
}

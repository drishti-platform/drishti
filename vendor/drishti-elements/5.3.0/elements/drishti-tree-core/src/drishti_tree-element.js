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
/* <drishti-tree>: the web component, for hosts with any framework or none. Its hierarchy is a property (el.data = {rows, measures}, or
   options.data), its options too (el.options = {serverMeasures, explain, link, editable, ...}), its mode and density attributes (mode="org"
   density="terminal"), its events DOM events on the element (drishti:selection-changed, drishti:proposal ...) and el.tree the plain
   JavaScript Tree with every method. No shadow root: the page's theme tokens and style sheets reach it.

     <drishti-tree mode="grid" density="compact"></drishti-tree>
     <script>document.querySelector('drishti-tree').data = { rows, measures: [{ field: 'count' }] };</script> */
import { need } from '../../drishti-kernel/src/drishti_index.js';
import { Tree } from './drishti_tree-view.js';

/** The element's tag name. */
export const TREE_ELEMENT = 'drishti-tree';

/**
 * Defines <drishti-tree> in a registry (once; the bundle does it when it loads in a page).
 * @param {CustomElementRegistry} [registry] default: the window's
 * @param {Window} [win] the window whose HTMLElement the element extends
 * @returns {boolean} whether it was defined now
 */
export function defineTreeElement(registry, win) {
  const w = win || (typeof window !== 'undefined' ? window : null);
  const reg = registry || (w && w.customElements);
  if (!w || !reg || reg.get(TREE_ELEMENT)) { return false; }
  class DrishtiTreeElement extends w.HTMLElement {
    static get observedAttributes() { return ['mode', 'density']; }

    constructor() { super(); this.tree = null; this._data = null; this._options = {}; }

    connectedCallback() { if (!this.tree && this._data) { this.mount(); } }

    disconnectedCallback() { this.undrag(); if (this.tree) { this.tree.destroy(); this.tree = null; } }

    undrag() { if (this.drag) { this.drag.destroy(); } this.drag = null; }

    answerMove(key, result) { if (this.drag) { this.drag.answer(key, result); } }

    attributeChangedCallback(name, old, value) {
      if (!this.tree || old === value || !value) { return; }
      if (name === 'mode') { this.tree.setMode(value); }
      if (name === 'density') { this.tree.setDensity(value); }
    }

    set data(d) { this._data = d; if (this.isConnected) { if (this.tree) { this.tree.setData(d); } else { this.mount(); } } }

    get data() { return this._data; }

    set options(o) { this._options = o || {}; if (this._options.data) { this._data = this._options.data; } if (this.isConnected && this._data) { this.mount(); } }

    get options() { return this._options; }

    mount() {
      if (this.tree) { this.tree.destroy(); }
      const o = Object.assign({}, this._options, { data: this._data });
      if (this.getAttribute('mode')) { o.mode = this.getAttribute('mode'); }
      if (this.getAttribute('density')) { o.density = this.getAttribute('density'); }
      const g = o.grid || {};
      if (o.reparent) { o.grid = Object.assign({}, g, { rowData: (r) => Object.assign({}, g.rowData && g.rowData(r), { dvKey: r.__id }) }); }
      this.undrag();
      this.tree = new Tree(this, o);
      if (o.reparent) { const t = this.tree; need('views.part', 'drag').then((P) => { if (this.tree === t && !this.drag) { this.drag = P.treeDrag(this); } }).catch(() => {}); }   // silent: no drag part, no drag; the tree works as before
      this.dispatchEvent(new w.CustomEvent('drishti:ready', { detail: { tree: this.tree }, bubbles: true }));
    }
  }
  reg.define(TREE_ELEMENT, DrishtiTreeElement);
  return true;
}

/**
 * A hierarchy as a tree grid, org chart, sunburst or icicle, with measures.
 * @element drishti-tree
 * @fires drishti:ready {{ tree: import('./drishti_tree-view.js').Tree }} After the element has drawn; `detail.tree` is the plain JavaScript Tree.
 * @fires drishti:selection-changed {{ ids: string[], path: string[] }} The reader selected a node (`ids`, empty when cleared) and its path from the top.
 * @fires drishti:move {{ panel: string, key: string, parent: string, before?: string }} With `reparent`: a node was dragged under another (`parent`, '' for the top); it stays dimmed there until the page calls answerMove.
 * @fires drishti:move-to {{ panel: string, key: string }} With `reparent`: the reader asked to move a node by the keyboard; the page offers the places.
 * @attr mode `grid`, `org`, `sunburst` or `icicle`; a change switches the view.
 * @attr density `comfortable`, `compact` or `terminal`.
 * @prop data The hierarchy and its measures (`HierarchySource`). Setting it draws the tree.
 * @prop options The tree options (`TreeOptions`); setting them draws the tree again.
 * @method mount Draws the tree again from the current data, options and attributes.
 * @method answerMove The page's answer to a move (`key`, `{refused: words}` sends the node back with the words; else it stays until the data is drawn).
 * @method undrag Takes the drag layer off the tree (the element does it itself when it leaves the page or draws again).
 */

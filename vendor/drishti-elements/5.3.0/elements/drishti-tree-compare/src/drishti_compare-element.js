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
/* <drishti-spans-compare>: the web component of the run compare, for hosts with any framework or none. Its two runs and the matching are properties
   (el.a = [...]; el.b = [...]; el.pairs = [...], or el.options = {a, b, pairs, labels, measures, ...}), its density and changes-only attributes,
   its events DOM events on the element (drishti:compare-select ...) and el.compare the plain JavaScript SpansCompare. No shadow root.

     <drishti-spans-compare changes-only></drishti-spans-compare>
     <script>Object.assign(document.querySelector('drishti-spans-compare'), { a: runA, b: runB });</script> */
import { SpansCompare } from './drishti_compare-view.js';

/** The element's tag name. */
export const COMPARE_ELEMENT = 'drishti-spans-compare';

/**
 * Defines <drishti-spans-compare> in a registry (once; the bundle does it when it loads in a page).
 * @param {CustomElementRegistry} [registry] default: the window's
 * @param {Window} [win] the window whose HTMLElement the element extends
 * @returns {boolean} whether it was defined now
 */
export function defineCompareElement(registry, win) {
  const w = win || (typeof window !== 'undefined' ? window : null);
  const reg = registry || (w && w.customElements);
  if (!w || !reg || reg.get(COMPARE_ELEMENT)) { return false; }
  class DrishtiCompareElement extends w.HTMLElement {
    static get observedAttributes() { return ['density', 'changes-only']; }

    constructor() { super(); this.compare = null; this._o = {}; }

    connectedCallback() { if (!this.compare && this._o.a && this._o.b) { this.mount(); } }

    disconnectedCallback() { if (this.compare) { this.compare.destroy(); this.compare = null; } }

    attributeChangedCallback(name, old, value) {
      if (!this.compare || old === value) { return; }
      if (name === 'changes-only') { this.compare.setChangesOnly(value !== null); }
      if (name === 'density') { this.mount(); }
    }

    set a(v) { this._o.a = v; this.refresh(); }

    get a() { return this._o.a; }

    set b(v) { this._o.b = v; this.refresh(); }

    get b() { return this._o.b; }

    set pairs(v) { this._o.pairs = v; this.refresh(); }

    get pairs() { return this._o.pairs; }

    set options(o) { this._o = Object.assign({}, o || {}); this.refresh(); }

    get options() { return this._o; }

    refresh() { if (this.isConnected && this._o.a && this._o.b) { this.mount(); } }

    mount() {
      if (this.compare) { this.compare.destroy(); }
      const o = Object.assign({}, this._o);
      if (this.getAttribute('density')) { o.density = this.getAttribute('density'); }
      if (this.hasAttribute('changes-only')) { o.changesOnly = true; }
      this.compare = new SpansCompare(this, o);
      this.dispatchEvent(new w.CustomEvent('drishti:ready', { detail: { compare: this.compare }, bubbles: true }));
    }
  }
  reg.define(COMPARE_ELEMENT, DrishtiCompareElement);
  return true;
}

/**
 * Two runs of spans side by side, with what was added, removed, slower or faster.
 * @element drishti-spans-compare
 * @fires drishti:ready {{ compare: object }} After the element has drawn; `detail.compare` is the plain JavaScript SpansCompare.
 * @attr density `comfortable`, `compact` or `terminal`.
 * @attr changes-only When present, only the rows that changed are shown.
 * @prop a The spans of run A.
 * @prop b The spans of run B. The element draws once both runs are set.
 * @prop pairs The rows matched across the two runs, in order; default: matched by id.
 * @prop options The compare options (`CompareOptions`).
 * @method mount Draws the comparison.
 * @method refresh Draws again, when both runs are set and the element is in the page.
 */

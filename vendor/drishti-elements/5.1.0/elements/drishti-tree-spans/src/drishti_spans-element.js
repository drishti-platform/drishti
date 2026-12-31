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
/* <drishti-spans>: the web component of the spans component, for hosts with any framework or none. Its spans are a property
   (el.rows = [...], or options.rows), its options too (el.options = {measures, now, tones, ...}), its mode and density attributes
   (mode="gantt" density="terminal"), its events DOM events on the element (drishti:spans-select ...) and el.spans the plain JavaScript
   Spans with every method. No shadow root: the page's theme tokens and style sheets reach it.

     <drishti-spans mode="tree"></drishti-spans>
     <script>document.querySelector('drishti-spans').rows = [{ id: 'a', label: 'load', start: 0, end: 900 }];</script> */
import { Spans } from './drishti_spans-view.js';

/** The element's tag name. */
export const SPANS_ELEMENT = 'drishti-spans';

/**
 * Defines <drishti-spans> in a registry (once; the bundle does it when it loads in a page).
 * @param {CustomElementRegistry} [registry] default: the window's
 * @param {Window} [win] the window whose HTMLElement the element extends
 * @returns {boolean} whether it was defined now
 */
export function defineSpansElement(registry, win) {
  const w = win || (typeof window !== 'undefined' ? window : null);
  const reg = registry || (w && w.customElements);
  if (!w || !reg || reg.get(SPANS_ELEMENT)) { return false; }
  class DrishtiSpansElement extends w.HTMLElement {
    static get observedAttributes() { return ['mode', 'density']; }

    constructor() { super(); this.spans = null; this._rows = null; this._options = {}; }

    connectedCallback() { if (!this.spans && this._rows) { this.mount(); } }

    disconnectedCallback() { if (this.spans) { this.spans.destroy(); this.spans = null; } }

    attributeChangedCallback(name, old, value) {
      if (!this.spans || old === value || !value) { return; }
      if (name === 'mode') { this.spans.setMode(value); }
      if (name === 'density') { this.mount(); }
    }

    set rows(r) { this._rows = r; if (this.isConnected) { if (this.spans) { this.spans.destroy(); this.spans = null; } this.mount(); } }

    get rows() { return this._rows; }

    set options(o) { this._options = o || {}; if (this._options.rows) { this._rows = this._options.rows; } if (this.isConnected && this._rows) { this.mount(); } }

    get options() { return this._options; }

    mount() {
      if (this.spans) { this.spans.destroy(); }
      const o = Object.assign({}, this._options, { rows: this._rows });
      if (this.getAttribute('mode')) { o.mode = this.getAttribute('mode'); }
      if (this.getAttribute('density')) { o.density = this.getAttribute('density'); }
      this.spans = new Spans(this, o);
      this.dispatchEvent(new w.CustomEvent('drishti:ready', { detail: { spans: this.spans }, bubbles: true }));
    }
  }
  reg.define(SPANS_ELEMENT, DrishtiSpansElement);
  return true;
}

/**
 * Spans of work over time: a trace tree, a Gantt chart or a timeline.
 * @element drishti-spans
 * @fires drishti:ready {{ spans: import('./drishti_spans-view.js').Spans }} After the element has drawn; `detail.spans` is the plain JavaScript Spans.
 * @attr mode `tree`, `gantt` or `timeline`.
 * @attr density `comfortable`, `compact` or `terminal`.
 * @fires drishti:spans-select {{ id: string, span: import('./drishti_spans-model.js').Span }} A span was picked.
 * @fires drishti:spans-open-changed {{ id: string, open: boolean }} A span was opened or closed.
 * @fires drishti:spans-mode-changed {{ mode: ('tree'|'gantt'|'timeline') }} The mode changed.
 * @fires drishti:spans-window-changed {{ start: number, end: number, all: boolean }} The time shown changed.
 * @fires drishti:spans-cut-changed {{ at: ?number, running: string[] }} The cut line moved.
 * @prop rows The spans (`Span` rows). Setting them draws the view.
 * @prop options The spans options (`SpansOptions`).
 * @method mount Draws the spans again.
 */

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
/* <drishti-turn>: the web component of the turn view. Its reducer is a property (el.reducer = new TurnReducer()), its words and label options (el.options), and
   el.view the plain JavaScript TurnView. Without a reducer the element makes one (el.reducer after it is connected). No shadow root.

     <drishti-turn label="Agent turn"></drishti-turn>
     <script>const r = document.querySelector('drishti-turn').reducer; r.apply({ type: 'RUN_STARTED', threadId: 't1', runId: 'r1' });</script> */
import { TurnView } from './drishti_agui-view.js';

/** The element's tag name. */
export const TURN_ELEMENT = 'drishti-turn';

/**
 * Defines <drishti-turn> in a registry (once; the bundle does it when it loads in a page).
 * @param {CustomElementRegistry} [registry] default: the window's
 * @param {Window} [win] the window whose HTMLElement the element extends
 * @returns {boolean} whether it was defined now
 */
export function defineTurnElement(registry, win) {
  const w = win || (typeof window !== 'undefined' ? window : null);
  const reg = registry || (w && w.customElements);
  if (!w || !reg || reg.get(TURN_ELEMENT)) { return false; }
  class DrishtiTurnElement extends w.HTMLElement {
    constructor() { super(); this.view = null; this._o = {}; }

    connectedCallback() { if (!this.view) { this.mount(); } }

    disconnectedCallback() { if (this.view) { this.view.destroy(); this.view = null; } }

    set reducer(r) { this._o.reducer = r; if (this.isConnected) { this.mount(); } }

    get reducer() { return this.view ? this.view.reducer : this._o.reducer; }

    set options(o) { this._o = Object.assign({}, o || {}); if (this.isConnected) { this.mount(); } }

    get options() { return this._o; }

    mount() {
      if (this.view) { this.view.destroy(); }
      const o = Object.assign({}, this._o);
      if (this.getAttribute('label')) { o.label = this.getAttribute('label'); }
      this.view = new TurnView(this, o);
      this.dispatchEvent(new w.CustomEvent('drishti:ready', { detail: { view: this.view }, bubbles: true }));
    }
  }
  reg.define(TURN_ELEMENT, DrishtiTurnElement);
  return true;
}

/**
 * One turn of an agent run, streamed: its messages, tool calls and state.
 * @element drishti-turn
 * @fires drishti:ready {{ view: object }} After the element has drawn; `detail.view` is the turn view.
 * @attr label The heading of the turn, also its name for a screen reader.
 * @prop reducer The run reducer that holds the events; setting it draws from that reducer.
 * @prop options Options of the turn view; setting them draws the turn again.
 * @method mount Draws the turn again.
 */

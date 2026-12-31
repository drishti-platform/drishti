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
/* <drishti-sequence>: the web component of the sequence diagram, for hosts with any framework or none. Its participants and events are
   properties (el.events = [...], el.participants = [...], or options), its options too (el.options = {statuses, kinds, critical, ...}),
   its axis and density attributes (axis="time" density="terminal"), its events DOM events on the element (drishti:sequence-select ...) and
   el.sequence the plain JavaScript Sequence with every method. No shadow root: the page's theme tokens and style sheets reach it.

     <drishti-sequence axis="time"></drishti-sequence>
     <script>document.querySelector('drishti-sequence').events = [{ id: 'e1', from: 'a', to: 'b', at: 1, label: 'ask' }];</script> */
import { Sequence } from './drishti_sequence-view.js';

/** The element's tag name. */
export const SEQUENCE_ELEMENT = 'drishti-sequence';

/**
 * Defines <drishti-sequence> in a registry (once; the part does it when it loads in a page).
 * @param {CustomElementRegistry} [registry] default: the window's
 * @param {Window} [win] the window whose HTMLElement the element extends
 * @returns {boolean} whether it was defined now
 */
export function defineSequenceElement(registry, win) {
  const w = win || (typeof window !== 'undefined' ? window : null);
  const reg = registry || (w && w.customElements);
  if (!w || !reg || reg.get(SEQUENCE_ELEMENT)) { return false; }
  class DrishtiSequenceElement extends w.HTMLElement {
    static get observedAttributes() { return ['axis', 'density']; }

    constructor() { super(); this.sequence = null; this._events = null; this._participants = null; this._options = {}; }

    connectedCallback() { if (!this.sequence && this._events) { this.mount(); } }

    disconnectedCallback() { if (this.sequence) { this.sequence.destroy(); this.sequence = null; } }

    attributeChangedCallback(name, old, value) {
      if (!this.sequence || old === value || !value) { return; }
      if (name === 'axis') { this.sequence.setAxis(value); }
      if (name === 'density') { this.mount(); }
    }

    set events(r) { this._events = r; if (this.isConnected) { this.mount(); } }

    get events() { return this._events; }

    set participants(p) { this._participants = p; if (this.isConnected && this._events) { this.mount(); } }

    get participants() { return this._participants; }

    set options(o) { this._options = o || {}; if (this._options.events) { this._events = this._options.events; } if (this._options.participants) { this._participants = this._options.participants; } if (this.isConnected && this._events) { this.mount(); } }

    get options() { return this._options; }

    mount() {
      if (this.sequence) { this.sequence.destroy(); this.sequence = null; }
      if (!this._events) { return; }
      const o = Object.assign({}, this._options, { events: this._events, participants: this._participants || this._options.participants });
      if (this.getAttribute('axis')) { o.axis = this.getAttribute('axis'); }
      if (this.getAttribute('density')) { o.density = this.getAttribute('density'); }
      this.sequence = new Sequence(this, o);
      this.dispatchEvent(new w.CustomEvent('drishti:ready', { detail: { sequence: this.sequence }, bubbles: true }));
    }
  }
  reg.define(SEQUENCE_ELEMENT, DrishtiSequenceElement);
  return true;
}

/**
 * Messages between participants over time, as lifelines and arrows.
 * @element drishti-sequence
 * @fires drishti:ready {{ sequence: import('./drishti_sequence-view.js').Sequence }} After the element has drawn; `detail.sequence` is the plain JavaScript Sequence.
 * @attr axis `time` spaces arrows by their time; `ordinal` spaces them equally.
 * @attr density `comfortable`, `compact` or `terminal`.
 * @fires drishti:sequence-select {{ id: string, event: import('./drishti_sequence.js').SequenceEvent, link?: string }} An arrow was picked.
 * @fires drishti:sequence-axis-changed {{ axis: ('time'|'ordinal') }} The axis changed.
 * @fires drishti:sequence-group-changed {{ group: string, folded: boolean }} A group was folded or unfolded.
 * @fires drishti:sequence-window-changed {{ scale: number, top?: number }} The view was zoomed, panned or reset.
 * @prop events The arrows to draw (`SequenceEvent` rows); setting them draws the diagram.
 * @prop participants The lifelines, left to right; without them they come from the events in first-seen order.
 * @prop options The sequence options (`SequenceOptions`).
 * @method mount Draws the diagram again.
 */

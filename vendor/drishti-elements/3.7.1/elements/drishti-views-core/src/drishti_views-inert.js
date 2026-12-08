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
/* <drishti-inert>: untrusted words in a frame that cannot act. The words are the property text (or the attribute text); the markup is the
   views' basic markup (markup="basic", the default) or none (markup="plain": the words as they are, lines kept). Nothing in them runs: no
   script, no handler, no image load, no link to follow (see drishti_views-inert-text.js). The frame has a label (the attribute label, or
   the property labelEl to fill with a host's own node: a source, a time), and a length cap (max, default 20000 characters): beyond it the
   words stop and a line says how many were left out. Events (on the element, bubbling): drishti:inert-truncated {length, shown}. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { markupNodes } from './drishti_views-words.js';
import { inertText } from './drishti_views-inert-text.js';

/** The element's tag. */
export const INERT_ELEMENT = 'drishti-inert';
/** The default length cap, in characters. */
export const INERT_MAX = 20000;

/**
 * @typedef {Object} InertOptions
 * @property {('basic'|'plain')} [markup='basic'] basic: headings, paragraphs, lists, code, emphasis; plain: the words as they are, lines kept
 * @property {number} [max=20000] the length cap in characters
 */

/**
 * Untrusted text as inert nodes, capped.
 * @param {Document} doc
 * @param {string} text
 * @param {InertOptions} [o]
 * @returns {{nodes: DocumentFragment, truncated: boolean, length: number, shown: number}}
 */
export function inertContent(doc, text, o) {
  o = o || {};
  const s = typeof text === 'string' ? text : (text === null || text === undefined ? '' : String(text)), max = Number.isInteger(o.max) && o.max > 0 ? o.max : INERT_MAX;
  const cut = s.length > max, shown = cut ? s.slice(0, max) : s;
  const frag = doc.createDocumentFragment();
  if (o.markup === 'plain') { frag.appendChild(h(doc, 'p', { cls: 'dv-inert-plain' }, inertText(doc, shown))); } else { frag.appendChild(markupNodes(doc, shown, { inert: true })); }
  if (cut) { frag.appendChild(h(doc, 'p', { cls: 'dv-inert-cut', text: '… ' + (s.length - max) + ' more characters not shown' })); }
  return { nodes: frag, truncated: cut, length: s.length, shown: shown.length };
}

/**
 * Registers <drishti-inert> (or another tag); nothing when the window has none or the tag is taken.
 * @param {{tag?: string, window?: Object}} [o]
 * @returns {boolean} whether it was registered now
 */
export function defineInert(o) {
  o = o || {};
  const w = o.window || (typeof window !== 'undefined' ? window : null), tag = o.tag || INERT_ELEMENT;
  if (!w || !w.customElements || !w.HTMLElement || w.customElements.get(tag)) { return false; }
  class DrishtiInert extends w.HTMLElement {
    static get observedAttributes() { return ['text', 'label', 'markup', 'max']; }

    constructor() { super(); this._text = null; this.truncated = false; this.labelEl = null; this.bodyEl = null; }

    connectedCallback() { this.build(); }

    attributeChangedCallback(name, old, value) { if (old !== value && this.bodyEl) { this.draw(); } }

    /** The words (a string). */
    set text(v) { this._text = v === null || v === undefined ? '' : String(v); if (this.bodyEl) { this.draw(); } }

    get text() { return this._text !== null ? this._text : (this.getAttribute('text') || ''); }

    /** @private */
    build() {
      if (this.bodyEl) { return; }
      const doc = this.ownerDocument, first = this._text === null && !this.hasAttribute('text') ? this.textContent : null;
      if (first) { this._text = first; }
      this.textContent = '';
      this.classList.add('dv-inert');
      if (!this.hasAttribute('role')) { this.setAttribute('role', 'group'); }
      this.labelEl = h(doc, 'div', { cls: 'dv-inert-label' });
      this.bodyEl = h(doc, 'div', { cls: 'dv-inert-body' });
      this.append(this.labelEl, this.bodyEl);
      this.draw();
    }

    /** @private */
    draw() {
      const doc = this.ownerDocument, label = this.getAttribute('label');
      if (label !== null && !this.labelEl.children.length) { this.labelEl.textContent = label; }
      this.labelEl.hidden = !this.labelEl.firstChild;
      this.setAttribute('aria-label', label || 'Untrusted content');
      const max = parseInt(this.getAttribute('max') || '', 10), r = inertContent(doc, this.text, { markup: this.getAttribute('markup') === 'plain' ? 'plain' : 'basic', max: max > 0 ? max : INERT_MAX });
      this.bodyEl.textContent = '';
      this.bodyEl.appendChild(r.nodes);
      this.truncated = r.truncated;
      if (r.truncated) { this.dispatchEvent(new w.CustomEvent('drishti:inert-truncated', { bubbles: true, detail: { length: r.length, shown: r.shown } })); }
    }
  }
  w.customElements.define(tag, DrishtiInert);
  return true;
}

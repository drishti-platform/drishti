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
/* <drishti-threads>: the web component of the threads component. Its messages are a property (el.messages = [...], or options.messages), its
   options too (el.options = {states, counts, ...}), the density attribute, its events DOM events (drishti:threads-select ...) and el.threads the
   plain JavaScript Threads. No shadow root: the page's tokens and sheets reach it. */
import { Threads } from './drishti_threads-view.js';

/** The element's tag name. */
export const THREADS_ELEMENT = 'drishti-threads';

/**
 * Defines <drishti-threads> in a registry (once).
 * @param {CustomElementRegistry} [registry] default: the window's
 * @param {Window} [win] the window whose HTMLElement the element extends
 * @returns {boolean} whether it was defined now
 */
export function defineThreadsElement(registry, win) {
  const w = win || (typeof window !== 'undefined' ? window : null);
  const reg = registry || (w && w.customElements);
  if (!w || !reg || reg.get(THREADS_ELEMENT)) { return false; }
  class DrishtiThreadsElement extends w.HTMLElement {
    static get observedAttributes() { return ['density']; }

    constructor() { super(); this.threads = null; this._messages = null; this._options = {}; }

    connectedCallback() { if (!this.threads && this._messages) { this.mount(); } }

    disconnectedCallback() { if (this.threads) { this.threads.destroy(); this.threads = null; } }

    attributeChangedCallback(name, old, value) { if (this.threads && old !== value && value) { this.mount(); } }

    set messages(m) { this._messages = m; if (this.isConnected) { this.mount(); } }

    get messages() { return this._messages; }

    set options(o) { this._options = o || {}; if (this._options.messages) { this._messages = this._options.messages; } if (this.isConnected && this._messages) { this.mount(); } }

    get options() { return this._options; }

    mount() {
      if (this.threads) { this.threads.destroy(); }
      const o = Object.assign({}, this._options, { messages: this._messages });
      if (this.getAttribute('density')) { o.density = this.getAttribute('density'); }
      this.threads = new Threads(this, o);
      this.dispatchEvent(new w.CustomEvent('drishti:ready', { detail: { threads: this.threads }, bubbles: true }));
    }
  }
  reg.define(THREADS_ELEMENT, DrishtiThreadsElement);
  return true;
}

/**
 * Threads of messages with authors, states and a composer of your own.
 * @element drishti-threads
 * @fires drishti:ready {{ threads: import('./drishti_threads-view.js').Threads }} After the element has drawn; `detail.threads` is the plain JavaScript Threads.
 * @attr density `comfortable`, `compact` or `terminal`.
 * @fires drishti:threads-select {{ id: string, message: import('./drishti_threads-model.js').ThreadMessage, link?: string }} A message was picked.
 * @fires drishti:threads-thread-opened {{ id: string, open: boolean }} A thread was opened or closed.
 * @fires drishti:threads-stream-committed {{ id: string }} A streamed message was completed.
 * @fires drishti:threads-stream-aborted {{ id: string, reason: string }} A streamed message was discarded.
 * @prop messages The messages (`ThreadMessage` rows). Setting them draws the threads.
 * @prop options The threads options (`ThreadsOptions`).
 * @method mount Draws the threads again.
 */

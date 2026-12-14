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
/* <elements-shell>: the web component of the Shell. Its model and page are properties (el.model = shellModel, el.page = viewModel.page), its other options
   too (el.options = {routes, icon, ...}), the mode attribute; what it holds when the model arrives becomes the main region's content. Each event of the
   Shell is a DOM event drishti:shell-<name> (cancelable where the Shell's is), and el.shell is the plain JavaScript Shell. No shadow root: the page's tokens
   and sheets reach it. */
import { Shell } from './drishti_shell-view.js';

/** The element's tag name. */
export const SHELL_ELEMENT = 'elements-shell';

/**
 * Defines <elements-shell> in a window's registry (once).
 * @param {Window} win
 * @returns {boolean} whether it was defined now
 */
export function defineShell(win) {
  const reg = win && win.customElements;
  if (!reg || reg.get(SHELL_ELEMENT)) { return false; }
  class ElementsShell extends win.HTMLElement {
    static get observedAttributes() { return ['mode']; }

    constructor() { super(); this.shell = null; this._model = null; this._page = null; this._options = {}; }

    connectedCallback() { if (!this.shell && this._model) { this.mount(); } }

    disconnectedCallback() { if (this.shell) { this.shell.dispose(); this.shell = null; } }

    attributeChangedCallback(name, old, value) { if (this.shell && old !== value) { this.shell.update({ mode: value || undefined }); } }

    set model(m) { this._model = m; this.refresh({ model: m }); }

    get model() { return this._model; }

    set page(p) { this._page = p || null; this.refresh({ page: this._page }); }

    get page() { return this._page; }

    set options(o) { this._options = o || {}; if (this.shell) { this.shell.dispose(); this.shell = null; } if (this.isConnected && this._model) { this.mount(); } }

    get options() { return this._options; }

    refresh(next) {
      if (this.shell) { this.shell.update(next); } else if (this.isConnected && this._model) { this.mount(); }
    }

    mount() {
      const o = Object.assign({}, this._options, { model: this._model, page: this._page, mode: this.getAttribute('mode') || this._options.mode });
      this.shell = new Shell(this, o);
      this.shell.onEvent = (name, detail, ev) => {
        const e = new win.CustomEvent('drishti:shell-' + name, { detail: detail, bubbles: true, cancelable: true });
        if (!this.dispatchEvent(e)) { ev.preventDefault(); }
      };
      this.dispatchEvent(new win.CustomEvent('drishti:ready', { detail: { shell: this.shell }, bubbles: true }));
    }
  }
  reg.define(SHELL_ELEMENT, ElementsShell);
  return true;
}

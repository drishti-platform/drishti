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

/**
 * A page of the host by its route (the ViewModel contract's RouteRef).
 * @typedef {Object} ShellRoute
 * @property {string} route
 * @property {Object<string, string>} [args]
 * @property {('same'|'new')} [target]
 * @property {string} [anchor] the place in the page, without a #
 */

/**
 * One effect of a page action (the ViewModel contract's EffectView).
 * @typedef {Object} ShellEffect
 * @property {('set'|'toggle'|'clear'|'notify'|'host'|'open'|'close')} do
 * @property {string} [state]
 * @property {JsonValue} [value]
 * @property {string} [text]
 * @property {('ok'|'warn'|'bad'|'accent')} [tone]
 * @property {string} [action] host: the host's action, a dotted name
 * @property {Object<string, JsonValue>} [with] host: its arguments
 * @property {string} [event]
 * @property {Object<string, string>} [withEvent]
 * @property {string} [overlay]
 */

/**
 * The page chrome of an application: navigation, command line, as-of control, notices and the main region.
 * @element elements-shell
 * @fires drishti:ready {{ shell: import('./drishti_shell-view.js').Shell }} After the element has drawn; `detail.shell` is the plain JavaScript Shell.
 * @fires drishti:shell-link {{ href: string }} When a link in the chrome is followed.
 * @fires drishti:shell-route {{ route: ShellRoute }} When a route link or button is picked.
 * @fires drishti:shell-command {{ text: string }} When a command is submitted in the command line.
 * @fires drishti:shell-asof {{ date: string, knownAt: string }} When the as-of date is changed.
 * @fires drishti:shell-fill {{ command: string }} When a command is about to be put in the command line.
 * @fires drishti:shell-theme {{ theme: string }} When a theme is picked.
 * @fires drishti:shell-find {{}} When the find button is pressed.
 * @fires drishti:shell-live {{ on: boolean }} When live updating is switched.
 * @fires drishti:shell-packs {{ names: string[] }} When packs are chosen.
 * @fires drishti:shell-server {{ id: string }} When a server is picked.
 * @fires drishti:shell-tool {{ name: string }} When a tool button is pressed.
 * @fires drishti:shell-sign-out {{}} When sign out is picked.
 * @fires drishti:shell-keys {{}} When the keyboard help is asked for.
 * @fires drishti:shell-action {{ id: string, label: string, effects: ShellEffect[] }} When a page action is pressed.
 * @fires drishti:shell-dismiss {{ id: string }} When a notice is dismissed.
 * @fires drishti:shell-menu {{ id: string, open: boolean }} When a menu opens or closes.
 * @fires drishti:shell-<name> {object} Every event of the Shell reaches the page under this family of names, shell-theme, shell-route and the others above; detail is that event's own.
 * @attr mode The display mode of the shell; a change updates it.
 * @prop model What the chrome shows: navigation, user, server, as-of and the rest.
 * @prop page The page in the main region (its heading, actions and notices).
 * @prop options The shell options; setting them builds the shell again.
 * @method mount Builds the shell from the model, the page and the options.
 * @method refresh Updates the drawn shell with a new model or page.
 */

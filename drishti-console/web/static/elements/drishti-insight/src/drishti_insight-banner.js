/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
/* The banner of a generated view (GenUI design D13): "Generated; not reviewed", the question that was asked, who and when, the board's
   lifetime (ephemeral with its expiry, or kept), and the buttons: Show Sutra (the generated Sutra, read-only), Keep (an ephemeral board only)
   and Delete. It draws and tells the host what was chosen; what each button does (the Sutra drawer, the server's keep and delete) is the
   host's. Text only, no markup from a model reaches the page as HTML. Strict CSP: the classes are css/drishti_generated.css. */

/**
 * @typedef {Object} GeneratedBannerOptions
 * @property {('ephemeral'|'kept')} [state='ephemeral'] the board's life: it expires, or it is kept (private, no expiry)
 * @property {string} [question] what the person asked (empty: nothing is said of it)
 * @property {string} [when] when the board was last written, in the person's clock (the host's words)
 * @property {string} [expires] how long it lasts ("expires in 23 h"); empty for a kept board
 * @property {boolean} [open=false] the Sutra is shown (Show Sutra is pressed)
 * @property {boolean} [save=false] offer Save as Sutra (the host's: it proposes the Sutra through the Approvals queue with its evidence)
 * @property {string} [proposed] the id of the proposal the board was saved as: the banner then says so and Save is not offered again
 * @property {function(string): void} [onAction] called with "show", "keep", "save" or "delete"
 */

/**
 * The banner above a generated view.
 */
export class GeneratedBanner {
  /**
   * @param {HTMLElement} host
   * @param {GeneratedBannerOptions} [options]
   */
  constructor(host, options) {
    this.host = host;
    this.o = Object.assign({ state: 'ephemeral' }, options || {});
    this.buttons = {};
    this.paint();
  }

  /** @private */
  h(tag, cls, text) {
    const e = this.host.ownerDocument.createElement(tag);
    if (cls) { e.className = cls; }
    if (text !== undefined && text !== null) { e.textContent = text; }
    return e;
  }

  /** @private */
  paint() {
    const o = this.o, host = this.host;
    host.textContent = '';
    host.classList.add('dg-banner');
    host.setAttribute('role', 'status');
    host.setAttribute('data-generated-banner', o.state);
    host.appendChild(this.h('span', 'dg-tag', 'Generated; not reviewed'));
    if (o.question) {
      const q = this.h('span', 'dg-asked', 'Asked: ');
      q.appendChild(this.h('span', 'dg-q', '“' + o.question + '”'));
      host.appendChild(q);
    }
    const life = o.state === 'kept' ? 'Kept · private · no expiry' : ['by you', o.when, o.expires].filter(Boolean).join(' · ');
    host.appendChild(this.h('span', 'dg-chip', o.state === 'kept' && o.when ? life + ' · ' + o.when : life));
    if (o.proposed) {
      host.appendChild(this.h('span', 'dg-chip', 'Proposed · in Approvals · evidence attached · ' + o.proposed));
    }
    const acts = this.h('span', 'dg-acts');
    this.buttons = {};
    const add = (name, label, title) => {
      const b = this.h('button', 'dg-btn', label);
      b.type = 'button';
      b.title = title;
      b.setAttribute('data-generated-action', name);
      b.addEventListener('click', () => { if (typeof o.onAction === 'function') { o.onAction(name); } });
      acts.appendChild(b);
      this.buttons[name] = b;
    };
    add('show', 'Show Sutra', 'The Sutra that was generated, read-only');
    this.buttons.show.setAttribute('aria-expanded', o.open ? 'true' : 'false');
    if (o.state !== 'kept') { add('keep', 'Keep', 'Keep this board: private to you, it no longer expires'); }
    if (o.save && !o.proposed) {
      add('save', 'Save as Sutra', 'Propose this Sutra for review: a second person decides in Approvals, with the question and the check as evidence');
      this.buttons.save.classList.add('dg-btn-primary');
    }
    add('delete', 'Delete', 'Delete this board and its versions');
    host.appendChild(acts);
  }

  /**
   * Shows the options again (a new version, a kept board, the Sutra opened or closed).
   * @param {GeneratedBannerOptions} options the changed options
   * @returns {void}
   */
  update(options) {
    Object.assign(this.o, options || {});
    this.paint();
  }

  /** @returns {void} */
  dispose() {
    this.host.textContent = '';
    this.host.classList.remove('dg-banner');
  }
}

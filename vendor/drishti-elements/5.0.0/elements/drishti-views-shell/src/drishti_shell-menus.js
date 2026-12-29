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
/* The shell's menus: every one is a disclosure (a button with aria-expanded and aria-controls, and the panel it opens), the pattern for site navigation, so a link
   in a panel stays a link. One is open at a time. The keys: Down or Up on the button opens the panel on its first or last entry, Down, Up, Home and End move in
   it, Esc closes it and gives the focus back to its button, Left and Right move between the buttons of a row of menus; a press outside or the focus leaving
   closes it. */

const ENTRIES = 'a[href], button:not([disabled]), input:not([disabled]):not([type=hidden])';

/** The open menu of a shell and its keys. */
export class Menus {
  /** @param {Object} sh the shell */
  constructor(sh) {
    this.sh = sh;
    this.cur = null;
    const doc = sh.doc;
    this.down = (e) => { if (this.cur && !this.cur.wrap.contains(e.target)) { this.hide(); } };
    this.key = (e) => { if (e.key === 'Escape' && this.cur) { const b = this.cur.button; this.hide(); b.focus(); e.preventDefault(); } };
    this.focus = (e) => { if (this.cur && e.target && e.target.nodeType === 1 && !this.cur.wrap.contains(e.target)) { this.hide(); } };
    doc.addEventListener('pointerdown', this.down, true);
    doc.addEventListener('keydown', this.key);
    doc.addEventListener('focusin', this.focus);
  }

  /**
   * Makes a button open a panel.
   * @param {HTMLElement} wrap holds both (a press inside it keeps the menu open)
   * @param {HTMLButtonElement} button
   * @param {HTMLElement} panel
   * @param {string} id the menu's name in the menu event
   * @returns {Object} the disclosure
   */
  add(wrap, button, panel, id) {
    const d = { wrap: wrap, button: button, panel: panel, id: id };
    panel.id = this.sh.uid();
    panel.hidden = true;
    button.setAttribute('aria-expanded', 'false');
    button.setAttribute('aria-controls', panel.id);
    button.addEventListener('click', () => (this.cur === d ? this.hide() : this.show(d)));
    button.addEventListener('keydown', (e) => {
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') { e.preventDefault(); this.show(d, e.key === 'ArrowUp' ? -1 : 0); }
      if ((e.key === 'ArrowLeft' || e.key === 'ArrowRight') && button.hasAttribute('data-row')) {
        const row = Array.from(button.closest('[data-row-of]').querySelectorAll('[data-row]')), i = row.indexOf(button);
        const next = row[(i + (e.key === 'ArrowLeft' ? row.length - 1 : 1)) % row.length];
        if (next && next !== button) { e.preventDefault(); const was = this.cur; next.focus(); if (was) { next.click(); } }
      }
    });
    panel.addEventListener('keydown', (e) => this.move(d, e));
    return d;
  }

  /** The entries of a panel the arrows move between. */
  entries(d) { return Array.from(d.panel.querySelectorAll(ENTRIES)).filter((x) => !x.closest('[hidden]')); }

  /**
   * Opens a menu (and closes the open one).
   * @param {Object} d
   * @param {number} [at] focus this entry (0 the first, -1 the last); none: the focus stays
   * @returns {void}
   */
  show(d, at) {
    if (this.cur && this.cur !== d) { this.hide(); }
    this.cur = d;
    d.panel.hidden = false;
    d.button.setAttribute('aria-expanded', 'true');
    d.wrap.classList.add('dsh-open');
    this.sh.emit('menu', { id: d.id, open: true });
    if (at !== undefined) { const all = this.entries(d), t = all[at < 0 ? all.length - 1 : at]; if (t) { t.focus(); } }
  }

  /** Closes the open menu. */
  hide() {
    const d = this.cur;
    if (!d) { return; }
    this.cur = null;
    d.panel.hidden = true;
    d.button.setAttribute('aria-expanded', 'false');
    d.wrap.classList.remove('dsh-open');
    this.sh.emit('menu', { id: d.id, open: false });
  }

  move(d, e) {
    const all = this.entries(d), i = all.indexOf(e.target), typing = e.target.tagName === 'INPUT' && e.target.type !== 'checkbox';
    let to = -2;
    if (e.key === 'ArrowDown') { to = (i + 1) % all.length; } else if (e.key === 'ArrowUp') { to = i <= 0 ? all.length - 1 : i - 1; } else if (!typing && e.key === 'Home') { to = 0; } else if (!typing && e.key === 'End') { to = all.length - 1; }
    if (to > -2 && all[to]) { e.preventDefault(); all[to].focus(); }
  }

  /** Stops listening (the shell is gone). */
  dispose() {
    const doc = this.sh.doc;
    doc.removeEventListener('pointerdown', this.down, true);
    doc.removeEventListener('keydown', this.key);
    doc.removeEventListener('focusin', this.focus);
  }
}

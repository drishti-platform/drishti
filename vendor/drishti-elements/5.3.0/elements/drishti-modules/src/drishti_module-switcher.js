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
/* The module switcher: one control in the top bar. It shows the current module (or lens) by title and opens a list: the distribution's lenses
   first, then the person's active modules by family, a filter field that takes the typing, and My modules at the foot. The ARIA combobox
   pattern (the field owns the listbox, aria-activedescendant names the active option); Up, Down, Home, End, Enter and Escape; Ctrl+K (Cmd+K)
   opens it with the filter focused (bindSwitcherKey). The part draws and reports a choice; where the choice goes (an address, a command) is the
   host's. Tokens only: css/drishti_modules.css. */
import { h, buttonEl, announce, tx } from '../../drishti-kernel/src/drishti_index.js';
import { switcherSections, moduleWord } from './drishti_module-model.js';

let serial = 0;

const within = (root, node) => { for (let n = node; n; n = n.parentNode) { if (n === root) { return true; } } return false; };

/**
 * @typedef {Object} SwitcherOptions
 * @property {{title: string, kind?: string}} [current] what the control shows (default: "No module yet")
 * @property {Array<{id: string, title: string, href?: string, current?: boolean}>} [lenses]
 * @property {import('./drishti_module-model.js').ModuleEntry[]} [modules] the person's modules (the active ones are listed)
 * @property {function({kind: string, id: string, title: string, href: ?string}): void} [onPick] a lens or a module was chosen
 * @property {function(): void} [onMine] "My modules" was chosen
 * @property {string} [mineLabel] default "My modules"
 * @property {string} [note] one quiet sentence under the list (the host says why the person's modules are missing)
 */
/** The module switcher: a trigger button and a menu with a filter field, the lenses and the person's active modules by family, and My modules. */
export class ModuleSwitcher {
  /**
   * @param {Document} doc
   * @param {SwitcherOptions} [o]
   */
  constructor(doc, o) {
    this.doc = doc;
    this.o = o || {};
    this.id = 'drishti-modsw-' + (++serial);
    this.isOpen = false;
    this.active = -1;
    this.rows = [];
    this.filterText = '';
    this.trigger = buttonEl(doc, { cls: 'drishti-modsw-trigger', attrs: { 'aria-haspopup': 'listbox', 'aria-expanded': 'false', 'aria-controls': this.id + '-menu' }, on: { click: () => this.toggle() } });
    this.field = h(doc, 'input', { cls: 'drishti-modsw-filter', attrs: { type: 'text', role: 'combobox', 'aria-controls': this.id + '-list', 'aria-expanded': 'true', 'aria-autocomplete': 'list', placeholder: tx('Find a module…  (type to filter)'), 'aria-label': tx('Find a module'), autocomplete: 'off', spellcheck: 'false' } });
    this.field.addEventListener('input', () => { this.filterText = this.field.value; this.draw(); });
    this.field.addEventListener('keydown', (e) => this.key(e));
    this.list = h(doc, 'div', { cls: 'drishti-modsw-list', attrs: { id: this.id + '-list', role: 'listbox', 'aria-label': tx('Modules') } });
    this.foot = buttonEl(doc, { cls: 'drishti-modsw-mine', data: { switcherMine: '1' }, on: { click: () => this.mine() } });
    this.menu = h(doc, 'div', { cls: 'drishti-modsw-menu', attrs: { id: this.id + '-menu', hidden: true } }, [h(doc, 'div', { cls: 'drishti-modsw-search' }, [this.field]), this.list, this.foot]);
    this.element = h(doc, 'div', { cls: 'drishti-modsw', data: { moduleSwitcher: '1' } }, [this.trigger, this.menu]);
    this.onDoc = (e) => { if (this.isOpen && !within(this.element, e.target)) { this.close(); } };
    doc.addEventListener('mousedown', this.onDoc);
    this.setData(this.o);
  }

  /**
   * Replaces what the switcher shows.
   * @param {SwitcherOptions} o
   * @returns {void}
   */
  setData(o) {
    this.o = Object.assign({}, this.o, o);
    const cur = this.o.current && this.o.current.title ? this.o.current.title : 'No module yet';
    this.trigger.textContent = '';
    this.trigger.appendChild(h(this.doc, 'span', { cls: 'drishti-modsw-mark', attrs: { 'aria-hidden': 'true' }, text: '◆' }));
    this.trigger.appendChild(h(this.doc, 'span', { cls: 'drishti-modsw-current', text: cur }));
    this.trigger.appendChild(h(this.doc, 'span', { cls: 'drishti-modsw-caret', attrs: { 'aria-hidden': 'true' }, text: '▾' }));
    this.trigger.setAttribute('aria-label', tx('Module: {cur}. Open the module switcher', { cur }));
    this.foot.textContent = '';
    this.foot.appendChild(h(this.doc, 'span', { text: (this.o.mineLabel || 'My modules') + '…' }));
    this.foot.appendChild(h(this.doc, 'kbd', { cls: 'drishti-modsw-kbd', text: moduleWord('') .trim() }));
    if (this.isOpen) { this.draw(); }
  }

  /** Draws the list for the current filter. @returns {void} */
  draw() {
    const doc = this.doc;
    this.list.textContent = '';
    this.rows = [];
    const sections = switcherSections(this.o.lenses, this.o.modules, this.filterText);
    sections.forEach((s) => {
      this.list.appendChild(h(doc, 'div', { cls: 'drishti-modsw-head', attrs: { role: 'presentation' }, text: s.heading }));
      s.items.forEach((it) => {
        const idx = this.rows.length;
        const row = h(doc, 'div', { cls: 'drishti-modsw-item' + (it.current ? ' drishti-modsw-cur' : ''), attrs: { role: 'option', id: this.id + '-o' + idx, 'aria-selected': it.current ? 'true' : 'false' }, data: { kind: it.kind, id: it.id }, on: { click: () => this.pick(it), mousemove: () => this.activate(idx) } }, [
          h(doc, 'span', { cls: 'drishti-modsw-title', text: (it.pinned ? '★ ' : '') + it.title }),
          it.current ? h(doc, 'span', { cls: 'drishti-chip drishti-modsw-chip', text: 'current' }) : (it.kind === 'module' ? h(doc, 'code', { cls: 'drishti-modsw-id', text: it.id }) : null)
        ]);
        this.rows.push({ el: row, item: it });
        this.list.appendChild(row);
      });
    });
    if (!this.rows.length) { this.list.appendChild(h(doc, 'div', { cls: 'drishti-modsw-empty', attrs: { role: 'presentation' }, text: this.filterText ? tx('Nothing matches "') + this.filterText + '"' : tx('No module is in your Drishti yet') })); }
    if (this.o.note) { this.list.appendChild(h(doc, 'div', { cls: 'drishti-modsw-note', attrs: { role: 'presentation' }, text: this.o.note })); }
    this.activate(this.rows.length ? 0 : -1);
    announce(this.rows.length + (this.rows.length === 1 ? ' module' : ' modules'), { politeness: 'polite', document: doc });
  }

  /**
   * Makes one option the active one.
   * @param {number} i
   * @returns {void}
   */
  activate(i) {
    this.active = i;
    this.rows.forEach((r, k) => { r.el.classList[k === i ? 'add' : 'remove']('drishti-modsw-on'); });
    if (i >= 0 && this.rows[i]) { this.field.setAttribute('aria-activedescendant', this.rows[i].el.id); } else { this.field.removeAttribute('aria-activedescendant'); }
  }

  /** @private */
  key(e) {
    const n = this.rows.length;
    if (e.key === 'Escape') { e.preventDefault(); this.close(true); } else if (e.key === 'ArrowDown' && n) { e.preventDefault(); this.activate((this.active + 1) % n); } else if (e.key === 'ArrowUp' && n) { e.preventDefault(); this.activate((this.active - 1 + n) % n); } else if (e.key === 'Home' && n) { e.preventDefault(); this.activate(0); } else if (e.key === 'End' && n) { e.preventDefault(); this.activate(n - 1); } else if (e.key === 'Enter') {
      e.preventDefault();
      if (this.rows[this.active]) { this.pick(this.rows[this.active].item); } else if (!n && this.filterText) { this.close(); }
    }
  }

  /** @private */
  pick(it) {
    this.close(true);
    if (this.o.onPick) { this.o.onPick({ kind: it.kind, id: it.id, title: it.title, href: it.href }); }
  }

  /** @private */
  mine() {
    this.close(true);
    if (this.o.onMine) { this.o.onMine(); }
  }

  /** Opens the list with the filter focused. @returns {void} */
  open() {
    if (this.isOpen) { this.field.focus(); return; }
    this.isOpen = true;
    this.filterText = '';
    this.field.value = '';
    this.menu.hidden = false;
    this.trigger.setAttribute('aria-expanded', 'true');
    this.draw();
    this.field.focus();
  }

  /**
   * Closes the list.
   * @param {boolean} [back] return the focus to the control
   * @returns {void}
   */
  close(back) {
    if (!this.isOpen) { return; }
    this.isOpen = false;
    this.menu.hidden = true;
    this.trigger.setAttribute('aria-expanded', 'false');
    if (back) { this.trigger.focus(); }
  }

  /** Opens it when closed, closes it when open. @returns {void} */
  toggle() { if (this.isOpen) { this.close(true); } else { this.open(); } }

  /** Takes the switcher off the page's listeners. @returns {void} */
  destroy() { this.doc.removeEventListener('mousedown', this.onDoc); this.element.remove(); }
}

/**
 * Binds Ctrl+K (Cmd+K on a Mac) on a document to open a switcher with its filter focused. Returns the function that takes the key off.
 * @param {Document} doc
 * @param {ModuleSwitcher} sw
 * @returns {function(): void}
 */
export function bindSwitcherKey(doc, sw) {
  const on = (e) => {
    if ((e.ctrlKey || e.metaKey) && !e.altKey && !e.shiftKey && String(e.key).toLowerCase() === 'k') { e.preventDefault(); sw.open(); }
  };
  doc.addEventListener('keydown', on);
  return () => doc.removeEventListener('keydown', on);
}

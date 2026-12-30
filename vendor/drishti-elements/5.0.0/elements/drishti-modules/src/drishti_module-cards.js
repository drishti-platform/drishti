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
/* My modules: every module the person may use as a card (family, title, a star when it is part of the application, what it is, its landing and what
   it needs, an Open link, the word that opens it, an active or available chip) with a switch. The switch asks the host (onToggle, which resolves to
   the sentence the server answered or rejects with its words); the card shows busy while it waits and says the answer in a status line. A module
   that is pinned, or switching turned off on the installation, has a switch that is disabled and says why. A card named by `focus` is marked
   and offers Activate and open. */
import { h, buttonEl, safeUrl, announce, tx } from '../../drishti-kernel/src/drishti_index.js';
import { groupByFamily, moduleWord, switchRefusal, familyOf, matchesText } from './drishti_module-model.js';

/**
 * @typedef {Object} CardsOptions
 * @property {import('./drishti_module-model.js').ModuleEntry[]} [modules]
 * @property {boolean} [selfService] default true
 * @property {string} [focus] a module id to mark (Activate and open)
 * @property {function(import('./drishti_module-model.js').ModuleEntry, boolean): Promise<(string|{text: string})>} [onToggle]
 * @property {function(import('./drishti_module-model.js').ModuleEntry): void} [onOpen] opens the module's landing (the host decides how)
 * @property {string} [switchNote] a sentence that disables every switch and is shown as their reason (the server side of switching is not built)
 * @property {string} [adminHref] where an administrator manages modules (the link is drawn when given)
 */
/** My modules: the cards, a filter, a status line and the switch on each card. */
export class ModuleCards {
  /**
   * @param {Document} doc
   * @param {CardsOptions} [o]
   */
  constructor(doc, o) {
    this.doc = doc;
    this.o = Object.assign({ modules: [], selfService: true }, o);
    this.filterText = '';
    this.said = h(doc, 'p', { cls: 'drishti-modcards-said', attrs: { role: 'status', 'aria-live': 'polite' }, data: { cardsSaid: '1' } });
    this.filter = h(doc, 'input', { cls: 'drishti-modcards-filter', attrs: { type: 'search', 'aria-label': tx('Filter your modules'), placeholder: tx('Filter your modules'), autocomplete: 'off' } });
    this.filter.addEventListener('input', () => { this.filterText = this.filter.value; this.draw(); });
    this.body = h(doc, 'div', { cls: 'drishti-modcards-body' });
    this.element = h(doc, 'section', { cls: 'drishti-modcards', data: { moduleCards: '1' } }, [h(doc, 'div', { cls: 'drishti-modcards-bar' }, [this.filter, this.said]), this.body]);
    this.cards = new Map();
    this.draw();
    if (this.o.switchNote) { this.said.textContent = this.o.switchNote; }
  }

  /**
   * Replaces the modules shown.
   * @param {import('./drishti_module-model.js').ModuleEntry[]} modules
   * @param {{selfService: boolean}} [o]
   * @returns {void}
   */
  setModules(modules, o) {
    this.o.modules = modules || [];
    if (o && o.selfService !== undefined) { this.o.selfService = o.selfService; }
    this.draw();
  }

  /**
   * Says a sentence in the status line.
   * @param {string} text
   * @param {boolean} [bad] an error
   * @returns {void}
   */
  say(text, bad) {
    this.said.textContent = text || '';
    if (bad) { this.said.setAttribute('data-bad', '1'); } else { this.said.removeAttribute('data-bad'); }
    if (text) { announce(text, { politeness: bad ? 'assertive' : 'polite', document: this.doc }); }
  }

  /** Draws the cards for the modules and the filter. @returns {void} */
  draw() {
    const doc = this.doc;
    this.body.textContent = '';
    this.cards = new Map();
    const shown = this.o.modules.filter((m) => matchesText(m, this.filterText));
    if (!this.o.modules.length) {
      this.body.appendChild(h(doc, 'p', { cls: 'drishti-modcards-none', attrs: { role: 'status' }, data: { cardsNone: '1' }, text: tx('Nothing is available to you yet.') }));
      if (this.o.adminHref && safeUrl(this.o.adminHref)) { this.body.appendChild(h(doc, 'a', { cls: 'drishti-modcards-admin', attrs: { href: this.o.adminHref }, text: tx('Manage modules') })); }
      return;
    }
    if (!shown.length) { this.body.appendChild(h(doc, 'p', { cls: 'drishti-modcards-none', attrs: { role: 'status' }, text: tx('No module matches "{filterText}".', { filterText: this.filterText }) })); }
    groupByFamily(shown).forEach((g) => {
      this.body.appendChild(h(doc, 'h2', { cls: 'drishti-modcards-family', text: g.family }));
      const grid = h(doc, 'div', { cls: 'drishti-modcards-grid' });
      g.modules.forEach((m) => grid.appendChild(this.card(m)));
      this.body.appendChild(grid);
    });
  }

  /** @private */
  card(m) {
    const doc = this.doc, why = switchRefusal(m, this.o.selfService, this.o.switchNote), focus = this.o.focus === m.id;
    const sw = buttonEl(doc, { cls: 'drishti-modsw-switch' + (m.active ? ' drishti-on' : ''), attrs: { role: 'switch', 'aria-checked': m.active ? 'true' : 'false', 'aria-label': (m.active ? tx('Turn off ') : tx('Turn on ')) + m.title, title: why || '', disabled: !!why, 'data-toggle': m.id } });
    sw.disabled = !!why;
    sw.addEventListener('click', () => this.toggle(m, !m.active, sw));
    const needs = (m.requires || []).length ? 'needs ' + m.requires.join(', ') : 'needs nothing';
    const open = m.landing && safeUrl(m.landing)
      ? h(doc, 'a', { cls: 'drishti-modcards-open', attrs: { href: m.landing }, text: tx('Open'), on: { click: (e) => { if (this.o.onOpen) { e.preventDefault(); this.o.onOpen(m); } } } })
      : h(doc, 'span', { cls: 'drishti-modcards-open drishti-off', text: tx('No landing') });
    const parts = [
      h(doc, 'div', { cls: 'drishti-modcards-head' }, [h(doc, 'div', {}, [h(doc, 'div', { cls: 'drishti-modcards-fam', text: familyOf(m) }), h(doc, 'h3', { cls: 'drishti-modcards-title', text: m.title + (m.pinned ? ' ★' : '') })]), sw]),
      h(doc, 'div', { cls: 'drishti-modcards-about', text: m.about || '' }),
      h(doc, 'div', { cls: 'drishti-modcards-meta' }, [h(doc, 'span', { text: tx('Landing ') }), h(doc, 'code', { text: m.landing || 'none' }), h(doc, 'span', { text: ' · ' + needs })]),
      h(doc, 'div', { cls: 'drishti-modcards-foot' }, [open, h(doc, 'code', { cls: 'drishti-modcards-word', text: moduleWord(m.id) }), h(doc, 'span', { cls: 'drishti-chip' + (m.active ? ' drishti-ok' : ''), text: m.active ? 'active' : 'available' })])
    ];
    if (focus && !m.active && !this.o.switchNote) {
      parts.push(h(doc, 'div', { cls: 'drishti-modcards-bar-activate', data: { activateBar: m.id } }, [h(doc, 'span', { text: m.title + ' is yours to use but not in your Drishti.' }), buttonEl(doc, { cls: 'drishti-btn drishti-primary', text: tx('Activate and open'), attrs: { 'data-activate-open': m.id }, on: { click: () => this.toggle(m, true, sw, true) } })]));
    }
    const el = h(doc, 'article', { cls: 'drishti-modcard' + (focus ? ' drishti-modcard-focus' : '') + (m.active ? '' : ' drishti-modcard-off'), data: { module: m.id, active: m.active ? 'true' : 'false' }, attrs: { 'aria-label': m.title } }, parts);
    this.cards.set(m.id, { el, sw });
    return el;
  }

  /**
   * Switches one module through the host and says what came back.
   * @param {import('./drishti_module-model.js').ModuleEntry} m
   * @param {boolean} on
   * @param {HTMLElement} sw
   * @param {boolean} [thenOpen]
   * @returns {Promise<void>}
   */
  async toggle(m, on, sw, thenOpen) {
    if (!this.o.onToggle) { return; }
    sw.disabled = true;
    sw.setAttribute('aria-busy', 'true');
    try {
      const r = await this.o.onToggle(m, on);
      const text = r && typeof r === 'object' ? r.text : r;
      m.active = on;
      this.say(String(text || (m.title + (on ? tx(' is now in your Drishti') : tx(' is out of your Drishti')))), false);
      this.draw();
      if (thenOpen && this.o.onOpen) { this.o.onOpen(m); }
    } catch (e) {
      this.say(String(e && e.message ? e.message : e), true);
      sw.disabled = false;
      sw.removeAttribute('aria-busy');
    }
  }
}

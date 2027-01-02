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
/* An accordion (the accordion pattern): sections, each a heading (of the level the page asks, h3 by default) holding a button with
   aria-expanded and aria-controls, over its panel (role region, named by its heading). Enter or Space opens and closes a section; Down and
   Up move between the headings, Home and End go to the first and last; disabled sections are skipped. Several sections may be open, or one
   at a time (single), which then may or may not close to none (collapsible). A panel is made the first time it opens when its content is a
   function, and a closed panel stays in the page, hidden, with its state. */
import { buttonEl } from '../../drishti-kernel/src/drishti_index.js';
import { InputBase, uid } from '../../drishti-inputs-core/src/drishti_index.js';

/**
 * @typedef {Object} AccordionSection
 * @property {string} id
 * @property {string} label the heading's words
 * @property {(string|Node|function(): (string|Node))} [content] the panel's content; a function is called the first time the section opens
 * @property {string} [detail] words after the heading (a count, a state)
 * @property {boolean} [disabled=false]
 */

/**
 * @typedef {Object} AccordionOptions
 * @property {AccordionSection[]} sections the sections in the order they are drawn, each with an id, a heading and its content
 * @property {string[]} [value] the ids of the sections open at the start
 * @property {boolean} [single=false] one section open at a time
 * @property {boolean} [collapsible=true] with single: the open section may be closed, leaving none open
 * @property {number} [level=3] the heading level (2 to 6) the sections take in the page's outline
 * @property {string} [label] what the sections are, for a screen reader (the group's name)
 */

/**
 * An accordion. Events: change {value, id, open}.
 */
export class Accordion extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {AccordionOptions} options
   */
  constructor(host, options) {
    super(host, options, 'di-accordion');
    const o = this.o;
    this.single = o.single === true || o.single === 'true' || o.mode === 'single';
    this.level = Math.max(2, Math.min(6, Number(o.level) || 3));
    this.uid = uid('acc');
    if (o.label) { host.setAttribute('role', 'group'); host.setAttribute('aria-label', o.label); }
    this.sections = [];
    (o.sections || []).forEach((s) => this.add(s));
    const start = Array.isArray(o.value) ? o.value : typeof o.value === 'string' && o.value ? o.value.split(',') : [];
    this.open = new Set(start.filter((id) => this.has(id)).slice(0, this.single ? 1 : undefined));
    if (this.single && o.collapsible === false && !this.open.size) { const first = this.sections.find((s) => !s.def.disabled); if (first) { this.open.add(first.def.id); } }
    this.paint();
  }

  /** @private whether a section is there and not disabled */
  has(id) { return this.sections.some((s) => s.def.id === id && !s.def.disabled); }

  /** @private one section: its heading, button and panel */
  add(def) {
    const key = this.uid + '-' + String(def.id).replace(/[^\w-]/g, '_'), bid = key + '-b', pid = key + '-p';
    const btn = buttonEl(this.doc, { cls: 'di-acc-btn', data: { section: def.id }, attrs: { type: 'button', id: bid, 'aria-controls': pid, 'aria-expanded': 'false', disabled: def.disabled || null } }, [
      this.el('span', { cls: 'di-acc-label', text: def.label }),
      def.detail ? this.el('span', { cls: 'di-acc-detail', text: String(def.detail) }) : null,
      this.el('span', { cls: 'di-acc-mark', attrs: { 'aria-hidden': 'true' } })]);
    const head = this.el('h' + this.level, { cls: 'di-acc-head' }, [btn]);
    const panel = this.el('div', { cls: 'di-acc-panel', attrs: { id: pid, role: 'region', 'aria-labelledby': bid, hidden: true } });
    btn.addEventListener('click', () => this.toggle(def.id, true));
    btn.addEventListener('keydown', (e) => this.onKey(e, def.id));
    const section = this.el('div', { cls: 'di-acc-section', data: { section: def.id } }, [head, panel]);
    this.host.appendChild(section);
    this.sections.push({ def: def, btn: btn, panel: panel, el: section, made: false });
  }

  /** @private a panel's content, made once */
  fill(s) {
    if (s.made) { return; }
    s.made = true;
    const c = typeof s.def.content === 'function' ? s.def.content() : s.def.content;
    if (typeof c === 'string') { s.panel.textContent = c; } else if (c) { s.panel.appendChild(c); }
  }

  /** @private draws which sections are open */
  paint() {
    this.sections.forEach((s) => {
      const on = this.open.has(s.def.id);
      s.btn.setAttribute('aria-expanded', String(on));
      s.el.classList.toggle('di-open', on);
      s.panel.hidden = !on;
      if (on) { this.fill(s); }
      const locked = on && this.single && this.o.collapsible === false;   // the one open section of a non-collapsible accordion cannot close
      if (locked) { s.btn.setAttribute('aria-disabled', 'true'); } else { s.btn.removeAttribute('aria-disabled'); }
    });
  }

  /** @private Down, Up, Home and End move between the headings */
  onKey(e, id) {
    const on = this.sections.filter((s) => !s.def.disabled), at = on.findIndex((s) => s.def.id === id), n = on.length;
    let to = -1;
    if (e.key === 'ArrowDown') { to = (at + 1) % n; } else if (e.key === 'ArrowUp') { to = (at - 1 + n) % n; }
    else if (e.key === 'Home') { to = 0; } else if (e.key === 'End') { to = n - 1; }
    if (to < 0) { return; }
    e.preventDefault();
    on[to].btn.focus();
  }

  /**
   * Opens or closes a section (single: opening one closes the other).
   * @param {string} id
   * @param {boolean} [tell] a person's act: a change event
   * @returns {void}
   */
  toggle(id, tell) { this.setOpen(id, !this.open.has(id), tell); }

  /**
   * Opens or closes a section.
   * @param {string} id
   * @param {boolean} open
   * @param {boolean} [tell] a change event
   * @returns {void}
   */
  setOpen(id, open, tell) {
    if (!this.has(id) || this.open.has(id) === !!open) { return; }
    if (!open && this.single && this.o.collapsible === false) { return; }
    if (open && this.single) { this.open.clear(); }
    if (open) { this.open.add(id); } else { this.open.delete(id); }
    this.paint();
    if (tell) { this.emit('change', { value: this.getValue(), id: id, open: !!open }); }
  }

  /**
   * The ids of the open sections, in their order.
   * @returns {string[]}
   */
  getValue() { return this.sections.filter((s) => this.open.has(s.def.id)).map((s) => s.def.id); }

  /**
   * Opens exactly these sections (single: the first of them), without an event.
   * @param {(string[]|string)} v ids, or one id
   * @returns {void}
   */
  setValue(v) {
    const ids = (Array.isArray(v) ? v : v ? [v] : []).filter((id) => this.has(id));
    this.open = new Set(this.single ? ids.slice(0, 1) : ids);
    this.paint();
  }

  /**
   * A section's panel element (for a page that fills it itself).
   * @param {string} id
   * @returns {?HTMLElement}
   */
  panel(id) { const s = this.sections.find((x) => x.def.id === id); return s ? s.panel : null; }

  /**
   * Moves the focus to the first heading that is not disabled.
   * @returns {void}
   */
  focus() { const s = this.sections.find((x) => !x.def.disabled); if (s) { s.btn.focus(); } }
}

/**
 * Sections under headings that open and close, several at once or one at a time.
 * @element drishti-accordion
 * @fires drishti:change {{ value: string[], id: string, open: boolean }} The reader opened or closed a section; detail.value is the open sections' ids, detail.id the one acted on.
 * @prop disabled Reads the `disabled` option; setting it has no effect on this element (it has no switch for it).
 */

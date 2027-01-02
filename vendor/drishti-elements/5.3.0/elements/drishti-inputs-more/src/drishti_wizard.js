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
/* A wizard: steps in order, one shown at a time. The steps are an ordered list of links (the current one aria-current="step", each with
   its state in words: done, current, not yet, optional), a panel with the step's heading, and Back, Next and Finish (or the page's own
   words). Next asks the step's check first (it may answer later, a promise): a refusal is said in words under the step and the person
   stays. In linear mode (the default) a later step opens only when every step before it is done; any done step can be gone back to. On a
   new step the focus goes to its heading, so a screen reader reads where the person is. Panels are made the first time their step opens
   and kept, so what was typed in a step stays. */
import { tx, announce, buttonEl } from '../../drishti-kernel/src/drishti_index.js';
import { InputBase, uid } from '../../drishti-inputs-core/src/drishti_index.js';
import { WizardModel } from './drishti_more-model.js';

/**
 * @typedef {Object} WizardStep
 * @property {string} id
 * @property {string} label the step's name, in the list and as the panel's heading
 * @property {(string|Node|function(): (string|Node))} [content] the step's content; a function is called the first time the step opens
 * @property {function(): (string|boolean|null|Promise<(string|boolean|null)>)} [check] asked on Next and Finish: words to refuse (or false), nothing or
 *   true to go on
 * @property {boolean} [optional=false] Finish does not wait for it
 * @property {boolean} [disabled=false] skipped
 */

/**
 * @typedef {Object} WizardOptions
 * @property {WizardStep[]} steps the steps in order, each with an id, a label, its content and an optional check
 * @property {string} [value] the step to start on
 * @property {boolean} [linear=true] a later step opens only when the steps before it are done
 * @property {string} [label] what the wizard does, for a screen reader ("New trade")
 * @property {number} [level=2] the heading level of a step's name in the page's outline
 * @property {{back?: string, next?: string, finish?: string, cancel?: string}} [words] the buttons' words
 * @property {boolean} [cancel=false] a Cancel button (event cancel)
 */

/**
 * A wizard. Events: step {value, previous}, refused {value, reason}, finish {value}, cancel {value}.
 */
export class Wizard extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {WizardOptions} options
   */
  constructor(host, options) {
    super(host, options, 'di-wizard');
    const o = this.o, w = o.words || {};
    this.defs = o.steps || [];
    this.model = new WizardModel(this.defs, { linear: !(o.linear === false || o.linear === 'false'), value: o.value });
    this.uid = uid('wiz');
    this.level = Math.max(2, Math.min(6, Number(o.level) || 2));
    host.setAttribute('role', 'group');
    host.setAttribute('aria-label', o.label || tx('Steps'));
    this.nav = this.el('ol', { cls: 'di-wiz-steps', attrs: { 'aria-label': tx('Steps') } });
    this.body = this.el('div', { cls: 'di-wiz-body' });
    this.msg = this.el('div', { cls: 'di-msg di-wiz-msg', attrs: { role: 'alert' } });
    this.backBtn = buttonEl(this.doc, { cls: 'di-button di-btn-plain di-wiz-back', text: w.back || tx('Back'), attrs: { type: 'button' }, on: { click: () => this.back() } });
    this.nextBtn = buttonEl(this.doc, { cls: 'di-button di-btn-primary di-wiz-next', text: w.next || tx('Next'), attrs: { type: 'button' }, on: { click: () => this.next() } });
    this.finishBtn = buttonEl(this.doc, { cls: 'di-button di-btn-primary di-wiz-finish', text: w.finish || tx('Finish'), attrs: { type: 'button' }, on: { click: () => this.finish() } });
    const bar = this.el('div', { cls: 'di-wiz-bar' }, [this.backBtn, this.el('span', { cls: 'di-wiz-gap' }), this.nextBtn, this.finishBtn]);
    if (o.cancel) { bar.insertBefore(buttonEl(this.doc, { cls: 'di-button di-btn-link di-wiz-cancel', text: w.cancel || tx('Cancel'), attrs: { type: 'button' }, on: { click: () => this.emit('cancel', { value: this.getValue() }) } }), bar.firstChild); }
    host.append(this.nav, this.body, this.msg, bar);
    this.panels = {};
    this.links = {};
    this.defs.forEach((d, i) => {
      const a = buttonEl(this.doc, { cls: 'di-wiz-link', data: { step: d.id }, attrs: { type: 'button' } }, [
        this.el('span', { cls: 'di-wiz-num', text: String(i + 1), attrs: { 'aria-hidden': 'true' } }),
        this.el('span', { cls: 'di-wiz-name', text: d.label }),
        this.el('span', { cls: 'di-wiz-state' })]);
      a.addEventListener('click', () => this.goTo(d.id));
      this.links[d.id] = a;
      this.nav.appendChild(this.el('li', { cls: 'di-wiz-item', data: { step: d.id } }, [a]));
    });
    this.busy = false;
    this.paint(false);
  }

  /** @private the step's panel, made the first time it opens */
  panelOf(id) {
    if (this.panels[id]) { return this.panels[id]; }
    const d = this.defs.find((x) => x.id === id) || { label: '' }, hid = this.uid + '-h-' + String(id).replace(/[^\w-]/g, '_');
    const heading = this.el('h' + this.level, { cls: 'di-wiz-heading', text: d.label, attrs: { id: hid, tabindex: '-1' } });
    const panel = this.el('section', { cls: 'di-wiz-panel', data: { step: id }, attrs: { 'aria-labelledby': hid, hidden: id !== this.model.current() || null } }, [heading]);
    const c = typeof d.content === 'function' ? d.content() : d.content;
    if (typeof c === 'string') { panel.appendChild(this.el('div', { cls: 'di-wiz-content', text: c })); } else if (c) { panel.appendChild(c); }
    this.body.appendChild(panel);
    this.panels[id] = panel;
    return panel;
  }

  /** @private draws the list, the panel and the buttons; focus: the new step's heading takes the focus */
  paint(focus) {
    const cur = this.model.current(), words = { done: tx('done'), current: tx('current step'), open: tx('not yet'), locked: tx('not yet') };
    this.model.states().forEach((s) => {
      const a = this.links[s.id], li = a.parentNode;
      li.className = 'di-wiz-item di-wiz-' + s.state + (s.optional ? ' di-wiz-optional' : '');
      a.disabled = s.disabled || s.state === 'locked';
      if (s.state === 'current') { a.setAttribute('aria-current', 'step'); } else { a.removeAttribute('aria-current'); }
      a.querySelector('.di-wiz-state').textContent = words[s.state] + (s.optional ? tx(', optional') : '');
    });
    Object.keys(this.panels).forEach((id) => { this.panels[id].hidden = id !== cur; });
    const panel = cur === null ? null : this.panelOf(cur);
    if (panel) { panel.hidden = false; }
    const last = this.model.isLast();
    this.backBtn.disabled = this.busy || this.model.previousId() === null;
    this.nextBtn.hidden = last;
    this.finishBtn.hidden = !last;
    this.nextBtn.disabled = this.finishBtn.disabled = this.busy;
    this.host.classList.toggle('di-busy', this.busy);
    if (focus && panel) { const h = panel.querySelector('.di-wiz-heading'); if (h) { h.focus(); } }
  }

  /** @private asks the current step's check; resolves to the refusal in words, or null */
  ask() {
    const d = this.defs.find((x) => x.id === this.model.current());
    if (!d || !d.check) { return Promise.resolve(null); }
    this.busy = true; this.paint(false);
    return Promise.resolve().then(() => d.check()).then((r) => (r === false ? tx('This step is not complete') : r && r !== true ? String(r) : null),
      (err) => String((err && err.message) || err)).then((why) => { this.busy = false; return why; });
  }

  /** @private a refusal said under the step */
  refuse(why) {
    this.msg.textContent = why;
    this.host.classList.add('di-invalid');
    this.paint(false);
    this.emit('refused', { value: this.getValue(), reason: why });
  }

  /** @private */
  clearMsg() { this.msg.textContent = ''; this.host.classList.remove('di-invalid'); }

  /** @private moves to a step the model allows, with the event and the focus */
  moveTo(id) {
    const previous = this.model.current();
    if (!this.model.go(id)) { this.paint(false); return false; }
    this.clearMsg();
    this.paint(true);
    announce(tx('Step {n} of {total}: {name}', { n: this.model.indexOf(id) + 1, total: this.defs.length, name: (this.defs.find((x) => x.id === id) || {}).label || id }), { document: this.doc });
    this.emit('step', { value: id, previous: previous });
    return true;
  }

  /**
   * Goes to the next step once the current step's check passes.
   * @returns {Promise<boolean>} whether it moved
   */
  next() {
    const to = this.model.nextId();
    if (to === null || this.busy) { return Promise.resolve(false); }
    return this.ask().then((why) => { if (why) { this.refuse(why); return false; } return this.moveTo(to); });
  }

  /**
   * Goes back a step (no check is asked).
   * @returns {boolean} whether it moved
   */
  back() { const to = this.model.previousId(); return to !== null && !this.busy && this.moveTo(to); }

  /**
   * Goes to a step: back to any step before, forward (linear) only past done steps, once the current step's check passes.
   * @param {string} id
   * @returns {Promise<boolean>} whether it moved
   */
  goTo(id) {
    const i = this.model.indexOf(id), at = this.model.indexOf(this.model.current());
    if (i < 0 || i === at || this.busy) { return Promise.resolve(false); }
    if (i < at) { return Promise.resolve(this.moveTo(id)); }
    return this.ask().then((why) => { if (why) { this.refuse(why); return false; } return this.moveTo(id); });
  }

  /**
   * Finishes: the current step's check, then every step that is not optional must be done; the event finish.
   * @returns {Promise<boolean>} whether it finished
   */
  finish() {
    if (this.busy) { return Promise.resolve(false); }
    return this.ask().then((why) => {
      if (why) { this.refuse(why); return false; }
      const missing = this.model.missing(true);
      if (missing.length) {
        const names = missing.map((id) => (this.defs.find((x) => x.id === id) || {}).label || id);
        this.refuse(tx('Not done yet: {steps}', { steps: names.join(', ') }));
        return false;
      }
      this.model.done.add(this.model.current());
      this.clearMsg();
      this.paint(false);
      this.emit('finish', { value: this.getValue() });
      return true;
    });
  }

  /**
   * The current step's id.
   * @returns {?string}
   */
  getValue() { return this.model.current(); }

  /**
   * Goes to a step without its check and without an event (a page restoring where a person was): every step before it counts as done.
   * @param {string} id
   * @returns {void}
   */
  setValue(id) {
    const i = this.model.indexOf(id);
    if (i < 0 || this.model.steps[i].disabled) { return; }
    for (let k = 0; k < i; k++) { this.model.done.add(this.model.steps[k].id); }
    this.model.at = i;
    this.clearMsg();
    this.paint(false);
  }

  /**
   * A step's panel element (made if it was not), for a page that fills it itself.
   * @param {string} id
   * @returns {?HTMLElement}
   */
  panel(id) { return this.model.indexOf(id) < 0 ? null : this.panelOf(id); }

  /**
   * Moves the focus to the current step's heading.
   * @returns {void}
   */
  focus() { const p = this.panels[this.model.current()]; const h = p && p.querySelector('.di-wiz-heading'); if (h) { h.focus(); } }
}

/**
 * Steps taken in order, each checked before the next.
 * @element drishti-wizard
 * @fires drishti:step {{ value: string, previous: string }} Another step is shown; detail.value is its id and detail.previous the one left.
 * @fires drishti:refused {{ value: string, reason: string }} A step's check, or a step not yet done, stopped the move; detail.reason is said under the step.
 * @fires drishti:finish {{ value: string }} Finish passed the last check and every step that is not optional is done.
 * @fires drishti:cancel {{ value: string }} The Cancel button was pressed (shown with the cancel option).
 * @prop disabled Reads the `disabled` option; setting it has no effect on this element (it has no switch for it).
 */

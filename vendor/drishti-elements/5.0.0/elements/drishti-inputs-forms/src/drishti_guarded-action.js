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
/* guardedAction: the careful way to change something that matters. A modal dialog shows what will happen (a preview: each change with
   what it blocks or costs), takes the fields the action needs (a Form from a schema), asks for a reason (required, optional or none),
   can ask the person to type a word to go on (typedConfirm), expires (the preview was made at a moment: after expiresAt the action is
   refused and the dialog says so), and hands the host one answer: which action, the values, the reason and the hash. The hash is an opaque
   string the host gives with the preview (a digest of what was shown): it is sent back unchanged, so the host can tell that what was approved
   is what was shown. The actions are named (Apply, Reject, Save draft): the first is the main one. With fourEyes the main action files a
   proposal as the Form does. Nothing here knows what is being changed: the host owns the words and the hook that applies it.
   Strict CSP: the classes are css/drishti_inputs.css. */
import { announce, tx } from '../../drishti-kernel/src/drishti_index.js';
import { InputBase } from '../../drishti-inputs-core/src/drishti_index.js';
import { Form } from './drishti_form.js';
import { button } from '../../drishti-inputs-core/src/drishti_index.js';

/**
 * @typedef {Object} PreviewItem
 * @property {string} id
 * @property {string} text what changes ("Switch off the CVA engine")
 * @property {string} [detail] more words
 * @property {string[]} [blocks] what it stops or breaks ("Blocks the nightly CVA run")
 * @property {('info'|'good'|'warn'|'bad')} [tone]
 */
/**
 * @typedef {Object} GuardedActionOptions
 * @property {string} title
 * @property {string} [intro] a line under the title
 * @property {(PreviewItem[]|Node)} [preview] the changes, or the host's own node
 * @property {import('./drishti_schema.js').FieldSchema} [form] an object schema of the fields the action needs
 * @property {Object} [value] the form's starting values
 * @property {('required'|'optional'|'none')} [reason='optional'] whether a reason is asked
 * @property {string} [reasonLabel='Reason']
 * @property {string} [typedConfirm] a word the person types before the main action is allowed (compared exactly)
 * @property {(number|string)} [expiresAt] when the preview stops being good (ms since the epoch or an ISO time)
 * @property {string} [hash] an opaque string given with the preview, sent back unchanged
 * @property {Array<{id: string, label: string, tone?: string, needsReason?: boolean}>} [actions] the named actions, the first the main one
 *   (default: one, "Apply"); a secondary action skips the typed word and, unless needsReason, the reason
 * @property {string} [cancelLabel='Cancel']
 * @property {import('./drishti_form.js').FourEyes} [fourEyes] the main action files a proposal instead
 * @property {HTMLElement} [host] where the dialog is placed (default: the page's body)
 * @property {function(): number} [now] the clock, in ms (default Date.now), for a test
 * @property {function(Object): (Promise<*>|*)} [run] the host's hook: called with the answer; its result is the answer's result; a throw
 *   keeps the dialog open with the words
 */

/**
 * The answer: ok with what was chosen, or not ok with why.
 * @typedef {Object} GuardedAnswer
 * @property {boolean} ok
 * @property {string} [why] "cancelled" or "expired" when not ok
 * @property {string} [action]
 * @property {Object} [values]
 * @property {string} [reason]
 * @property {string} [hash]
 * @property {*} [result]
 */

/** A guarded action's dialog. Events (host element, drishti:<kebab>): expired {hash}, answered {answer}, cancelled {}. */
export class GuardedAction extends InputBase {
  /**
   * @param {GuardedActionOptions} options
   */
  constructor(options) {
    const place = options.host || options.document.body, holder = place.ownerDocument.createElement('div');   // the dialog's own holder: the page's body is never classed or emptied
    place.appendChild(holder);
    super(holder, options, 'di-guarded');
    if (!this.o.title) { throw new Error('a guarded action needs a title'); }
    this.now = this.o.now || (() => Date.now());
    this.acts = (Array.isArray(this.o.actions) && this.o.actions.length ? this.o.actions : [{ id: 'apply', label: tx('Apply') }]).filter((a) => a && a.id && a.label);
    this.expired = false;
    this.settle = null;
    this.done = new Promise((resolve) => { this.settle = resolve; });
    this.build();
  }

  /** @private the expiry as ms, or null */
  expiry() { const e = this.o.expiresAt; if (e === undefined || e === null || e === '') { return null; } const n = typeof e === 'number' ? e : Date.parse(e); return isNaN(n) ? null : n; }

  /** @private */
  build() {
    const o = this.o, d = this.doc;
    this.dlg = this.el('dialog', { cls: 'di-dialog di-guarded', attrs: { 'aria-label': o.title }, data: { guarded: '' } });
    const kids = [this.el('h3', { text: o.title })];
    if (o.intro) { kids.push(this.el('p', { cls: 'di-help', text: o.intro })); }
    if (o.preview) { kids.push(this.preview(o.preview)); }
    this.expiryEl = this.el('p', { cls: 'di-guarded-expiry', attrs: { role: 'status', hidden: '' } });
    kids.push(this.expiryEl);
    if (o.form) {
      this.formHost = this.el('div', { cls: 'di-guarded-form' });
      kids.push(this.formHost);
      this.form = new Form(this.formHost, { schema: o.form, value: o.value, actions: false, label: o.title });
    }
    const rid = this.id = 'di-guarded-' + Math.random().toString(36).slice(2, 8);
    if (o.reason !== 'none') {
      this.reasonBox = this.el('textarea', { cls: 'di-field', attrs: { rows: '3', id: rid + '-reason', 'aria-describedby': rid + '-msg' }, data: { guarded: 'reason' } });
      kids.push(this.el('label', { cls: 'di-label', text: (o.reasonLabel || tx('Reason')) + (o.reason === 'required' ? tx(' (required)') : ''), attrs: { for: rid + '-reason' } }), this.reasonBox);
    }
    if (o.typedConfirm) {
      this.typed = this.el('input', { cls: 'di-field', attrs: { type: 'text', id: rid + '-typed', autocomplete: 'off', spellcheck: 'false', 'aria-describedby': rid + '-msg' }, data: { guarded: 'typed' },
        on: { input: () => this.refresh() } });
      kids.push(this.el('label', { cls: 'di-label', text: tx('Type {typedConfirm} to go on', { typedConfirm: o.typedConfirm }), attrs: { for: rid + '-typed' } }), this.typed);
    }
    this.msg = this.el('div', { cls: 'di-msg', attrs: { id: rid + '-msg', 'aria-live': 'polite' } });
    kids.push(this.msg);
    this.buttons = this.acts.map((a, i) => button(this.doc, { variant: 'bare', cls: 'di-btn' + (i === 0 ? ' di-primary' : '') + (a.tone ? ' di-t-' + a.tone : ''), label: a.label, data: { act: 'guarded', action: a.id },
      onClick: () => this.choose(a, i === 0) }));
    this.cancelBtn = button(this.doc, { variant: 'bare', cls: 'di-btn', label: o.cancelLabel || tx('Cancel'), data: { act: 'cancel' }, onClick: () => this.cancel() });
    kids.push(this.el('div', { cls: 'di-form-actions' }, this.buttons.concat([this.cancelBtn])));
    kids.forEach((k) => { if (k) { this.dlg.appendChild(k); } });
    this.dlg.addEventListener('cancel', (e) => { e.preventDefault(); this.cancel(); });
    this.host.appendChild(this.dlg);
    this.refresh();
    this.dlg.showModal();
    const first = this.dlg.querySelector('input, textarea, select') || this.cancelBtn;
    if (first && first.focus) { first.focus(); }
    const at = this.expiry();
    if (at !== null) {
      const left = at - this.now();
      if (left <= 0) { this.expire(); } else { this.timer = this.win.setTimeout(() => this.expire(), Math.min(left, 2147483647)); this.expiryEl.hidden = false; this.expiryEl.textContent = tx('This review is good until {x} UTC', { x: new Date(at).toISOString().replace('T', ' ').slice(0, 19) }); }
    }
  }

  /** @private the preview list */
  preview(p) {
    if (p && p.nodeType) { return this.el('div', { cls: 'di-guarded-preview' }, [p]); }
    const ul = this.el('ul', { cls: 'di-guarded-preview', attrs: { 'aria-label': tx('What will change') } });
    (Array.isArray(p) ? p : []).forEach((it) => {
      if (!it || !it.text) { return; }
      const kids = [this.el('span', { cls: 'di-guarded-text', text: String(it.text) })];
      if (it.detail) { kids.push(this.el('span', { cls: 'di-help', text: ' ' + it.detail })); }
      (Array.isArray(it.blocks) ? it.blocks : []).forEach((b) => kids.push(this.el('span', { cls: 'di-guarded-blocks', text: tx('Blocks: {x}', { x: b }) })));
      ul.appendChild(this.el('li', { cls: 'di-guarded-item' + (it.tone ? ' di-t-' + it.tone : ''), data: { item: String(it.id === undefined ? '' : it.id) } }, kids));
    });
    return ul;
  }

  /** @private the main action waits for the typed word and for the preview to be good */
  refresh() {
    const ok = !this.expired && (!this.o.typedConfirm || (this.typed && this.typed.value === this.o.typedConfirm));
    this.buttons.forEach((b, i) => { b.disabled = this.expired || (i === 0 && !ok); });
  }

  /** @private the preview ran out */
  expire() {
    if (this.expired || this.closed) { return; }
    this.expired = true;
    this.expiryEl.hidden = false;
    this.expiryEl.textContent = tx('This review expired: close it and open it again to see what changed.');
    this.refresh();
    announce(tx('This review expired'));
    this.emit('expired', { hash: this.o.hash });
  }

  /** @private */
  problem(words, el) { this.msg.textContent = words; if (el) { el.setAttribute('aria-invalid', 'true'); el.focus(); } announce(words); }

  /**
   * Chooses an action as the person would: checks the fields, the reason and the typed word, then asks the host's hook.
   * @param {{id: string, needsReason?: boolean}} a
   * @param {boolean} [main] the main action (the typed word is asked)
   * @returns {Promise<GuardedAnswer>}
   */
  choose(a, main) {
    const o = this.o;
    if (this.expired) { return this.done; }
    if (this.reasonBox) { this.reasonBox.removeAttribute('aria-invalid'); }
    if (this.typed) { this.typed.removeAttribute('aria-invalid'); }
    const needReason = o.reason === 'required' && (main !== false || a.needsReason);
    const reason = this.reasonBox ? this.reasonBox.value.trim() : '';
    if (main !== false && this.form) { const r = this.form.validate(); if (!r.ok) { this.msg.textContent = ''; this.form.focusField(Object.keys(r.errors)[0]); announce(Object.keys(r.errors).length + tx(' problems')); return this.done; } }
    if (needReason && !reason) { this.problem(tx('Say why: it is kept with the action'), this.reasonBox); return this.done; }
    if (main && o.typedConfirm && (!this.typed || this.typed.value !== o.typedConfirm)) { this.problem(tx('Type {typedConfirm} to go on', { typedConfirm: o.typedConfirm }), this.typed); return this.done; }
    const answer = { ok: true, action: a.id, values: this.form ? this.form.getValue() : {}, reason: reason, hash: o.hash };
    this.buttons.forEach((b) => { b.disabled = true; });
    this.msg.textContent = tx('Working…');
    const fe = o.fourEyes && main !== false ? o.fourEyes : null;
    const run = fe ? Promise.resolve(fe.submit({ values: answer.values, changes: [], comment: reason, approver: null, action: a.id, hash: o.hash })) : Promise.resolve(o.run ? o.run(answer) : null);
    run.then((result) => { answer.result = result; this.finish(answer); }, (err) => { this.msg.textContent = tx('Could not do it: {err}', { err: (err && err.message ? err.message : err) }); this.refresh(); });
    return this.done;
  }

  /** @private */
  finish(answer) {
    this.emit('answered', { answer: answer });
    this.close();
    this.settle(answer);
  }

  /**
   * The person walks away.
   * @returns {Promise<GuardedAnswer>}
   */
  cancel() {
    if (this.closed) { return this.done; }
    this.emit('cancelled', {});
    this.close();
    this.settle({ ok: false, why: this.expired ? 'expired' : 'cancelled', hash: this.o.hash });
    return this.done;
  }

  /** @private */
  close() {
    if (this.closed) { return; }
    this.closed = true;
    if (this.timer) { this.win.clearTimeout(this.timer); }
    if (this.form) { this.form.destroy(); }
    if (this.dlg.open) { this.dlg.close(); }
    this.dlg.remove();
    this.host.remove();
  }

  /** Takes the dialog away without an answer. @returns {void} */
  destroy() { this.cancel(); this.events.clear(); }

  /**
   * The dialog's answer, once.
   * @returns {Promise<GuardedAnswer>}
   */
  answer() { return this.done; }
}

/**
 * Opens a guarded action and answers when the person has chosen or walked away.
 * @param {GuardedActionOptions} options
 * @returns {Promise<GuardedAnswer>}
 */
export function guardedAction(options) {
  const o = Object.assign({}, options);
  if (!o.host && typeof document !== 'undefined') { o.document = document; }
  return new GuardedAction(o).answer();
}

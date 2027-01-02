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
/* ApprovalPanel: the page a person reads before deciding on a proposed change. In the order a screen reader should hear it (and so the DOM
   has it): the subject and the deadline; the fields to check (each risky path with its value, in the warn tone AND the word "Check"); the
   whole payload as a read-only tree (a risky path marked again in words); the context cells; the hash in full, with a Copy button; the
   earlier approvals (a void one struck through AND said); the reason; the actions. The hash sent is the hash shown: this.shownHash is set
   only where the hash text is written, and decide() reads nothing else. An edit is a Form on the schema; the host re-hashes the amendment
   (check), the new hash replaces the shown one, earlier approvals read "void: amended" on screen (the server's answer is the truth), and
   the editor's own main action stays disabled unless the request allows it. A decide() that fails as stale disables the actions and asks
   for a reload. Keys (scope panel, so never while typing): the first letter of an action, E to edit, J and K for the next and previous
   request of a host's list. */
import { announce, tx } from '../../drishti-kernel/src/drishti_index.js';
import { createKeys } from '../../drishti-keys/src/drishti_index.js';
import { isMasked, maskChip, maskText } from '../../drishti-values/src/drishti_index.js';
import { InputBase, button, uid } from '../../drishti-inputs-core/src/drishti_index.js';
import { Form } from '../../drishti-inputs-forms/src/drishti_index.js';
import { CodeDiff } from '../../drishti-inputs-code/src/drishti_index.js';
import { riskyFields, payloadRows, approvalRows, actionKeys, amendment, deadlineMs } from './drishti_approval-model.js';

/** Every event the approval panel emits (on panel.on, and as drishti:<name> on its host). */
export const APPROVAL_EVENTS = Object.freeze(['decided', 'stale', 'edited', 'cancelled', 'next', 'previous']);

const DEFAULT_ACTIONS = Object.freeze([{ id: 'approve', get label() { return tx('Approve'); } }, { id: 'reject', get label() { return tx('Reject'); }, tone: 'bad', needsReason: true }]);

/**
 * The options of the approval panel.
 * @typedef {Object} ApprovalOptions
 * @property {import('./drishti_approval-model.js').ApprovalRequest} request
 * @property {function({decision: string, hash: string, reason: string, amended: (Object|undefined)}): (Promise<*>|*)} decide the host's hook; a
 *   rejection that is stale (see staleCode) makes the panel ask for a reload
 * @property {function(*): Promise<{hash: string, problems: (Array<{path: string, message: string}>|undefined)}>} [check] the host re-hashes an
 *   amendment (Edit is offered only when this and request.schema are both given)
 * @property {Array<{id: string, label: string, tone: string, needsReason: boolean}>} [actions] the decisions, the first the main one (default Approve and Reject)
 * @property {('required'|'optional'|'none')} [reason='optional']
 * @property {(boolean|{register: function(Object): function(): void})} [keys=true] true: the panel's own key registry; a host's registry (its KeysSheet lists them); false: none
 * @property {function(): number} [now] the clock in ms (default Date.now), for a test
 * @property {string} [staleCode] the error code that means the request changed (default: any error with stale: true)
 */

/** The approval panel. Events: decided {decision, hash}, stale {}, edited {hash}, cancelled {}, next {}, previous {}. */
export class ApprovalPanel extends InputBase {
  /**
   * @param {HTMLElement} host the element it fills
   * @param {ApprovalOptions} options
   */
  constructor(host, options) {
    super(host, options, 'di-approval');
    const o = this.o;
    if (typeof o.decide !== 'function') { throw new Error('an approval panel needs decide(): the host decides what a decision does'); }
    this.now = o.now || (() => Date.now());
    this.acts = (Array.isArray(o.actions) && o.actions.length ? o.actions : DEFAULT_ACTIONS).filter((a) => a && a.id && a.label);
    this.id = uid('approval');
    this.shownHash = '';
    this.amended = null; this.edited = false; this.stale = false; this.done = false; this.busy = false; this.collapsed = new Set(); this.offKeys = [];
    host.setAttribute('data-keys-scope', 'panel'); host.setAttribute('data-keys-area', this.id);
    this.setRequest(o.request);
    this.bindKeys();
  }

  /** Puts a request on the panel (a new one for a host's list, or the reloaded one). @param {import('./drishti_approval-model.js').ApprovalRequest} r @returns {void} */
  setRequest(r) {
    if (!r || typeof r !== 'object') { throw new Error('an approval panel needs a request'); }
    this.req = r; this.amended = null; this.edited = false; this.stale = false; this.done = false; this.collapsed.clear();
    if (this.timer) { this.win.clearTimeout(this.timer); this.timer = 0; }
    this.render();
    const at = deadlineMs(r.deadline);
    if (at !== null && at > this.now()) { this.timer = this.win.setTimeout(() => { this.timer = 0; this.refresh(); }, Math.min(at - this.now(), 2147483647)); }
  }

  /** @private whether the deadline has passed */
  late() { const at = deadlineMs(this.req.deadline); return at !== null && at <= this.now(); }

  /** @private text or the restricted chip */
  put(el, v) {
    if (isMasked(v)) { el.appendChild(maskChip(this.doc, v, { compact: true })); } else { el.appendChild(this.doc.createTextNode(v === null || v === undefined ? 'none' : typeof v === 'object' ? JSON.stringify(v) : String(v))); }
    return el;
  }

  /** @private the one place the hash is written */
  writeHash(text) {
    this.shownHash = String(text);
    this.hashEl.textContent = this.shownHash;
  }

  /** @private everything, in reading order */
  render() {
    const r = this.req, d = this.doc, e = (tag, cls, text, attrs) => this.el(tag, { cls: cls, text: text, attrs: attrs });
    if (this.form) { this.form.destroy(); this.form = null; }
    this.host.textContent = '';
    const sec = (title, kids, cls) => { const s = e('section', 'di-approval-sec' + (cls ? ' ' + cls : ''), null, { 'aria-labelledby': this.id + '-' + title.replace(/\W+/g, '-').toLowerCase() }); s.appendChild(e('h4', 'di-approval-h', title, { id: this.id + '-' + title.replace(/\W+/g, '-').toLowerCase() })); kids.forEach((k) => k && s.appendChild(k)); return s; };
    // 1 the subject and the deadline
    const head = e('header', 'di-approval-head');
    head.appendChild(e('h3', 'di-approval-subject', r.subject));
    this.deadlineEl = e('p', 'di-approval-deadline');
    head.appendChild(this.deadlineEl);
    this.host.appendChild(head);
    // 2 the fields to check
    const risky = riskyFields(r.payload, r.risky);
    if (risky.length) {
      const ul = e('ul', 'di-approval-risky');
      risky.forEach((f) => {
        const li = e('li', 'di-approval-risk di-t-warn', null, { 'data-path': f.path });
        li.appendChild(e('span', 'di-approval-check', 'Check'));
        li.appendChild(e('code', 'di-approval-path', f.path));
        li.appendChild(f.present ? this.put(e('span', 'di-approval-value'), f.value) : e('span', 'di-approval-value di-approval-missing', 'not in the request'));
        ul.appendChild(li);
      });
      this.host.appendChild(sec('Fields to check', [ul], 'di-approval-risky-sec'));
    }
    // 3 the payload as a read-only tree
    this.payloadHost = e('div', 'di-approval-payload');
    this.host.appendChild(sec('The request', [this.payloadHost]));
    this.drawPayload();
    // 4 context
    if (Array.isArray(r.context) && r.context.length) {
      const dl = e('dl', 'di-approval-context');
      r.context.forEach((c) => { dl.appendChild(e('dt', null, c.label)); dl.appendChild(e('dd', c.tone ? 'di-t-' + c.tone : '', c.text)); });
      this.host.appendChild(sec('Context', [dl]));
    }
    // 5 the hash, in full
    this.hashEl = e('code', 'di-approval-hash', null, { 'data-hash': '' });
    this.copyBtn = button(d, { variant: 'bare', cls: 'di-btn', label: tx('Copy'), title: tx('Copy the hash'), data: { act: 'copy' }, onClick: () => this.copy() });
    const row = e('div', 'di-approval-hashrow');
    row.appendChild(this.hashEl); row.appendChild(this.copyBtn);
    this.host.appendChild(sec('Hash', [row]));
    this.writeHash(r.hash);
    // 6 earlier approvals
    this.approvalsHost = e('ul', 'di-approval-list');
    this.host.appendChild(sec('Approvals', [this.approvalsHost]));
    this.drawApprovals();
    // the amendment (only after an edit) sits before the reason
    this.amendHost = e('div', 'di-approval-amend', null, { hidden: '' });
    this.host.appendChild(this.amendHost);
    // 7 the reason
    if (this.o.reason !== 'none') {
      this.reasonBox = e('textarea', 'di-field', null, { rows: '3', id: this.id + '-reason', 'aria-describedby': this.id + '-msg' });
      this.host.appendChild(e('div', 'di-approval-reason', null)).append(e('label', 'di-label', 'Reason' + (this.o.reason === 'required' ? ' (required)' : ''), { for: this.id + '-reason' }), this.reasonBox);
    } else { this.reasonBox = null; }
    // 8 the actions
    this.msg = e('div', 'di-msg', null, { id: this.id + '-msg', role: 'status', 'aria-live': 'polite' });
    this.reload = button(d, { variant: 'bare', cls: 'di-btn', label: tx('Reload'), data: { act: 'reload' }, onClick: () => { this.emit('stale', {}); } });
    this.reload.hidden = true;
    const bar = e('div', 'di-form-actions di-approval-actions');
    this.buttons = this.acts.map((a, i) => button(d, { variant: 'bare', cls: 'di-btn' + (i === 0 ? ' di-primary' : '') + (a.tone ? ' di-t-' + a.tone : ''), label: a.label, data: { act: 'decide', action: a.id },
      onClick: () => this.choose(a) }));
    this.editBtn = this.o.check && r.schema ? button(d, { variant: 'bare', cls: 'di-btn', label: tx('Edit'), data: { act: 'edit' }, onClick: () => this.startEdit() }) : null;
    this.buttons.forEach((b) => bar.appendChild(b));
    if (this.editBtn) { bar.appendChild(this.editBtn); }
    this.host.appendChild(this.msg); this.host.appendChild(this.reload); this.host.appendChild(bar);
    this.refresh();
  }

  /** @private the payload tree */
  drawPayload() {
    const d = this.doc, rows = payloadRows(this.edited ? this.amended : this.req.payload, this.req.risky), e = (tag, cls, text, attrs) => this.el(tag, { cls: cls, text: text, attrs: attrs });
    const tree = e('div', 'di-approval-tree', null, { role: 'tree', 'aria-label': tx('The whole request, read only') });
    let hide = Infinity;
    const items = [];
    rows.forEach((row) => {
      if (row.depth > hide) { return; }
      hide = Infinity;
      const open = !this.collapsed.has(row.path);
      if (row.branch && !open) { hide = row.depth; }
      const it = e('div', 'di-approval-node' + (row.risky ? ' di-t-warn di-approval-risky-node' : ''), null, { role: 'treeitem', 'aria-level': row.depth + 1, 'aria-expanded': row.branch ? String(open) : null, tabindex: '-1', 'data-path': row.path });
      it.style.setProperty('--di-depth', String(row.depth));
      it.appendChild(e('span', 'di-approval-key', row.key + (row.branch ? (open ? ' ▾' : ' ▸') : ':')));
      if (row.branch) { it.appendChild(e('span', 'di-approval-size', Array.isArray(row.value) ? row.size + ' items' : row.size + ' fields')); } else { it.appendChild(this.put(e('span', 'di-approval-val'), row.value)); }
      if (row.risky) { it.appendChild(e('span', 'di-approval-flag', 'check')); }
      items.push(it);
    });
    items.forEach((it) => tree.appendChild(it));
    if (items[0]) { items[0].setAttribute('tabindex', '0'); }
    tree.addEventListener('keydown', (ev) => this.treeKey(ev, tree));
    tree.addEventListener('click', (ev) => { const n = ev.target.closest ? ev.target.closest('.di-approval-node') : null; if (n && n.hasAttribute('aria-expanded')) { this.toggleNode(n.getAttribute('data-path'), tree); } });
    this.payloadHost.textContent = '';
    this.payloadHost.appendChild(tree);
    this.tree = tree;
  }

  /** @private */
  toggleNode(path, tree) {
    if (this.collapsed.has(path)) { this.collapsed.delete(path); } else { this.collapsed.add(path); }
    this.drawPayload();
    const n = this.tree.querySelector('[data-path="' + String(path).replace(/["\\]/g, '\\$&') + '"]');
    if (n) { n.setAttribute('tabindex', '0'); n.focus(); }
  }

  /** @private arrows walk the read-only tree, Left and Right close and open a branch */
  treeKey(ev, tree) {
    const nodes = Array.prototype.slice.call(tree.querySelectorAll('.di-approval-node')), cur = ev.target.closest ? ev.target.closest('.di-approval-node') : null, i = nodes.indexOf(cur);
    if (i < 0) { return; }
    const go = (j) => { j = Math.max(0, Math.min(nodes.length - 1, j)); nodes.forEach((n) => n.setAttribute('tabindex', '-1')); nodes[j].setAttribute('tabindex', '0'); nodes[j].focus(); ev.preventDefault(); };
    const path = cur.getAttribute('data-path'), branch = cur.hasAttribute('aria-expanded'), open = cur.getAttribute('aria-expanded') === 'true';
    switch (ev.key) {
      case 'ArrowDown': go(i + 1); break;
      case 'ArrowUp': go(i - 1); break;
      case 'Home': go(0); break;
      case 'End': go(nodes.length - 1); break;
      case 'ArrowRight': if (branch && !open) { this.toggleNode(path, tree); ev.preventDefault(); } else { go(i + 1); } break;
      case 'ArrowLeft': if (branch && open) { this.toggleNode(path, tree); ev.preventDefault(); } break;
      default: break;
    }
  }

  /** @private the earlier approvals, a void one struck through and said */
  drawApprovals() {
    const rows = approvalRows(this.req.approvals, this.edited);
    this.approvalsHost.textContent = '';
    if (!rows.length) { this.approvalsHost.appendChild(this.el('li', { cls: 'di-help', text: tx('No approvals yet') })); return; }
    rows.forEach((a) => this.approvalsHost.appendChild(this.el('li', { cls: 'di-approval-entry' + (a.void ? ' di-approval-void' : ''), attrs: { 'data-state': a.state } }, [this.el('span', { cls: 'di-approval-who', text: a.who }),
      this.el('span', { cls: 'di-approval-state', text: ' ' + a.text }), a.at !== undefined && a.at !== null ? this.el('span', { cls: 'di-help', text: ' ' + (typeof a.at === 'number' ? new Date(a.at).toISOString() : a.at) }) : null])));
  }

  /** @private deadline words and which actions may be used */
  refresh() {
    const at = deadlineMs(this.req.deadline), late = this.late();
    this.deadlineEl.textContent = at === null ? '' : late ? tx('Past its deadline (') + new Date(at).toISOString() + ')' : tx('Respond by ') + new Date(at).toISOString();
    this.deadlineEl.classList.toggle('di-t-bad', late);
    const off = late || this.stale || this.done || this.busy;
    this.buttons.forEach((b, i) => { b.disabled = off || (i === 0 && this.edited && this.req.mayApproveOwnEdit !== true); });
    if (this.editBtn) { this.editBtn.disabled = off || !!this.form; }
    if (late && !this.msg.textContent) { this.msg.textContent = tx('Past its deadline: nothing can be decided.'); }
  }

  /** @private */
  copy() {
    const nav = this.win.navigator;
    Promise.resolve(nav && nav.clipboard ? nav.clipboard.writeText(this.shownHash) : Promise.reject(new Error('no clipboard'))).then(() => { announce(tx('Hash copied'), { document: this.doc }); this.msg.textContent = tx('Hash copied'); },
      () => { this.msg.textContent = tx('Could not copy: select the hash and copy it'); });
  }

  /** @private says why not, and focuses the field */
  problem(words, el) { this.msg.textContent = words; if (el) { el.setAttribute('aria-invalid', 'true'); el.focus(); } announce(words, { document: this.doc }); }

  /**
   * Chooses an action as the person would; decide() gets this.shownHash, the hash as shown.
   * @param {{id: string, label: string, needsReason: boolean}} a
   * @returns {Promise<boolean>} whether it was decided
   */
  choose(a) {
    if (this.stale || this.done || this.busy || this.late()) { return Promise.resolve(false); }
    const i = this.acts.indexOf(a);
    if (i === 0 && this.edited && this.req.mayApproveOwnEdit !== true) { return Promise.resolve(false); }
    if (this.reasonBox) { this.reasonBox.removeAttribute('aria-invalid'); }
    const reason = this.reasonBox ? this.reasonBox.value.trim() : '';
    if ((this.o.reason === 'required' || a.needsReason) && this.reasonBox && !reason) { this.problem(tx('Say why: it is kept with the decision'), this.reasonBox); return Promise.resolve(false); }
    this.busy = true; this.msg.textContent = tx('Working…'); this.refresh();
    const call = { decision: a.id, hash: this.shownHash, reason: reason };
    if (this.edited) { call.amended = this.amended; }
    return Promise.resolve().then(() => this.o.decide(call)).then(() => {
      this.busy = false; this.done = true; this.msg.textContent = a.label + ': done';
      this.refresh(); announce(a.label + ': done', { document: this.doc });
      this.emit('decided', { decision: a.id, hash: call.hash });
      return true;
    }, (err) => {
      this.busy = false;
      const stale = this.o.staleCode ? err && err.code === this.o.staleCode : !!(err && err.stale === true);
      if (stale) { this.stale = true; this.msg.textContent = tx('This request changed: reload'); this.reload.hidden = false; announce(tx('This request changed: reload'), { document: this.doc }); } else { this.msg.textContent = tx('Could not do it: {err}', { err: (err && err.message ? err.message : err) }); }
      this.refresh();
      return false;
    });
  }

  /** Opens the edit step: a form on the request's schema. @returns {void} */
  startEdit() {
    if (!this.editBtn || this.form || this.stale || this.done) { return; }
    const d = this.doc, wrap = this.el('div', { cls: 'di-approval-editor' });
    const formHost = this.el('div', { cls: 'di-approval-form' });
    this.form = new Form(formHost, { schema: this.req.schema, value: JSON.parse(JSON.stringify(this.edited ? this.amended : this.req.payload)), actions: false, label: tx('Edit the request') });
    this.problems = this.el('ul', { cls: 'di-approval-problems', attrs: { role: 'alert' } });
    wrap.appendChild(formHost); wrap.appendChild(this.problems);
    wrap.appendChild(this.el('div', { cls: 'di-form-actions' }, [button(d, { variant: 'bare', cls: 'di-btn di-primary', label: tx('Check my changes'), data: { act: 'check' }, onClick: () => this.checkEdit() }),
      button(d, { variant: 'bare', cls: 'di-btn', label: tx('Cancel edit'), data: { act: 'cancel-edit' }, onClick: () => this.cancelEdit() })]));
    this.payloadHost.textContent = ''; this.payloadHost.appendChild(wrap);
    this.editWrap = wrap;
    this.refresh();
    this.form.focusField(Object.keys(this.form.getValue() || {})[0]);
  }

  /** @private */
  cancelEdit() {
    if (this.form) { this.form.destroy(); this.form = null; }
    this.editWrap = null; this.drawPayload(); this.refresh(); this.emit('cancelled', {});
  }

  /** @private validates, asks the host to re-hash, then shows the amendment and the new hash */
  checkEdit() {
    if (!this.form) { return Promise.resolve(false); }
    const res = this.form.validate();
    if (!res.ok) { return Promise.resolve(false); }
    const amended = this.form.getValue();
    this.problems.textContent = '';
    return Promise.resolve(this.o.check(amended)).then((r) => {
      const bad = r && Array.isArray(r.problems) ? r.problems : [];
      if (bad.length) { bad.forEach((p) => this.problems.appendChild(this.el('li', { text: (p.path ? p.path + ': ' : '') + p.message }))); announce(bad.length + tx(' problems'), { document: this.doc }); return false; }
      if (!r || typeof r.hash !== 'string') { this.problems.appendChild(this.el('li', { text: tx('The check gave no hash: nothing was changed') })); return false; }
      const diff = amendment(this.edited ? this.amended : this.req.payload, amended);
      if (this.form) { this.form.destroy(); this.form = null; }
      this.edited = true; this.amended = amended;
      this.drawPayload(); this.drawApprovals(); this.writeHash(r.hash);
      this.showAmendment(diff);
      this.refresh();
      this.emit('edited', { hash: this.shownHash });
      return true;
    }, (err) => { this.problems.appendChild(this.el('li', { text: tx('Could not check: {err}', { err: (err && err.message ? err.message : err) }) })); return false; });
  }

  /** @private the amendment as change rows and a diff of the JSON, with the words that another person must approve */
  showAmendment(diff) {
    const h = this.amendHost;
    h.textContent = ''; h.removeAttribute('hidden');
    h.appendChild(this.el('p', { cls: 'di-approval-note', text: tx('You edited this request: another person must approve it'), attrs: { role: 'status' } }));
    const cell = (v) => (isMasked(v) ? maskText(v) : v === undefined ? 'none' : typeof v === 'object' ? JSON.stringify(v) : String(v));
    h.appendChild(this.el('table', { cls: 'di-approval-changes' }, [this.el('caption', { text: tx('What you changed') }), this.el('thead', {}, [this.el('tr', {}, ['Field', 'Before', 'After'].map((x) => this.el('th', { text: x, attrs: { scope: 'col' } })))]),
      this.el('tbody', {}, diff.rows.map((r) => this.el('tr', {}, [this.el('th', { text: r.path, attrs: { scope: 'row' } }), this.el('td', { text: cell(r.old) }), this.el('td', { text: cell(r.value) })])))]));
    const dh = this.el('div', { cls: 'di-approval-diff' });
    h.appendChild(dh);
    new CodeDiff(dh, { original: diff.before, value: diff.after, mode: 'json', labels: ['Proposed', 'Your version'], layout: 'unified' });
  }

  /** @private */
  bindKeys() {
    const k = this.o.keys === undefined ? true : this.o.keys;
    if (!k) { return; }
    let reg = k;
    if (k === true) { reg = createKeys(); const off = reg.install(this.host); this.offKeys.push(off, () => reg.dispose()); }
    const add = (id, key, description, run, when) => { this.offKeys.push(reg.register({ id: this.id + '.' + id, keys: [key], scope: 'panel', area: this.id, group: 'Approval panel', description: description, typing: false, run: (e) => { if (e && e.preventDefault) { e.preventDefault(); } run(); }, when: when })); };
    const letters = actionKeys(this.acts);
    this.acts.forEach((a) => { if (letters[a.id]) { add('act-' + a.id, letters[a.id], a.label, () => this.choose(a)); } });
    add('edit', 'e', 'Edit the request', () => this.startEdit(), () => !!this.editBtn);
    add('next', 'j', 'Next request', () => this.emit('next', {}));
    add('previous', 'k', 'Previous request', () => this.emit('previous', {}));
  }

  /** Takes the panel out. @returns {void} */
  destroy() {
    if (this.timer) { this.win.clearTimeout(this.timer); this.timer = 0; }
    if (this.form) { this.form.destroy(); this.form = null; }
    this.offKeys.splice(0).reverse().forEach((f) => { try { f(); } catch (e) { /* already gone */ } });
    super.destroy();
  }
}

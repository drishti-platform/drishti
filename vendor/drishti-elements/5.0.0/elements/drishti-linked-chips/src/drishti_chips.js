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
/* The chip strip (Set 1, A): ONE fixed row on a page that says `interact`, one chip for each brush that is on, never wrapping. A chip reads "Team is Data
   · from Cost by team" and says its mode as a glyph AND a word (filter, highlight, mixed); the mode is authored (`interact.as`, `to`), so there is no reader
   switch. Its menu lists what the brush does to each panel: filtered, highlighted, "not filtered (no such field)", "refused (restricted field)" or left
   out. More chips than fit: "+N more" opens the rest. Undo, Redo and Clear all are buttons beside them. The strip is one tab stop (role toolbar): arrows
   move, Delete or Backspace removes a chip and focus goes to the next, Enter opens the menu, Ctrl+Z and Ctrl+Y outside an editor, Shift+Esc clears all.
   One polite announcement per change with the server's count; the browser makes no count. */
import { h, buttonEl, announce as kernelAnnounce, tx } from '../../drishti-kernel/src/drishti_index.js';
import { fieldLabel, fieldsOf } from '../../drishti-linked/src/drishti_index.js';

const GLYPH = { filter: '▽', highlight: '◈', mixed: '◧' };
const WORD = { filter: 'filter', highlight: 'highlight', mixed: 'mixed' };
const EFFECT = { filtered: ['▽', 'Filtered'], highlighted: ['◈', 'Highlighted'], 'not-filtered': ['∅', 'Not filtered (no such field)'], refused: ['⛔', 'Refused (restricted field)'], 'left-out': ['–', 'Left out'], own: ['●', 'This panel (shows its own band)'] };

/**
 * A context in words, for a chip and a badge.
 * @param {Object} ctx a context
 * @param {{labels: ?function(string): string, key: ?string[]}} [o] labels(field): the field's label; key: the publisher's key columns (a keys context)
 * @returns {{chip: string, badge: string, fields: string[]}} chip: "Team is Data"; badge: "Team Data" (after "Filtered by")
 */
export function describeContext(ctx, o) {
  const lab = (o && o.labels) || fieldLabel, val = (v) => (v === null || v === undefined ? '' : String(v));
  if (!ctx) { return { chip: '', badge: '', fields: [] }; }
  if (ctx.kind === 'keys') { const n = ctx.ids.length, t = n + (n === 1 ? ' row' : ' rows'); return { chip: t + ' picked', badge: t, fields: [] }; }
  if (ctx.kind === 'range') { const f = lab(ctx.field), t = ctx.from !== null && ctx.to !== null && val(ctx.from) !== val(ctx.to) ? val(ctx.from) + '–' + val(ctx.to) : val(ctx.from !== null ? ctx.from : ctx.to); return { chip: f + ' ' + t, badge: f + ' ' + t, fields: [ctx.field] }; }
  const tree = ctx.tree, fields = Array.from(fieldsOf(tree));
  const leaf = (t) => (t.op === 'in' || t.op === 'eq' ? [lab(t.field), 'is', [].concat(t.value).map(val).join(', ')] : null);
  if (tree && tree.field) { const l = leaf(tree); if (l) { return { chip: l.join(' '), badge: l[0] + ' ' + l[2], fields: fields }; } }
  if (tree && tree.and && tree.and.every((t) => t.field && (t.op === 'gte' || t.op === 'lte'))) {
    const by = new Map(); tree.and.forEach((t) => { const e = by.get(t.field) || {}; e[t.op] = t.value; by.set(t.field, e); });
    const parts = Array.from(by.entries()).map(([f, e]) => lab(f) + ' ' + val(e.gte) + '–' + val(e.lte));
    return { chip: parts.join(', '), badge: parts.join(', '), fields: fields };
  }
  const n = tree && tree.or ? tree.or.length : 1, t = fields.map(lab).join(' and ') + ' (' + n + (n === 1 ? ' pick' : ' picks') + ')';
  return { chip: t, badge: t, fields: fields };
}

/** @private whether a key press happens in a place where Ctrl+Z belongs to the editor */
const editing = (t) => !!t && (t.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(t.tagName || ''));

/**
 * The chip strip of a page.
 */
export class ChipStrip {
  /**
   * @param {Document} doc
   * @param {Object} co the page's LinkCoordinator
   * @param {{host: ?Element, group: ?string, labels: ?function(string): string, announce: ?function(string): void}} [o]
   */
  constructor(doc, co, o) {
    o = o || {};
    this.doc = doc; this.co = co; this.group = o.group || 'page'; this.labels = o.labels || fieldLabel;
    this.say = o.announce || ((t) => kernelAnnounce(t, { politeness: 'polite', document: doc }));
    const btn = (cls, glyph, word, fn) => buttonEl(doc, { cls: 'dl-act ' + cls, attrs: { 'aria-label': word, title: word }, on: { click: fn } }, [h(doc, 'span', { cls: 'dl-glyph', text: glyph, attrs: { 'aria-hidden': 'true' } }), h(doc, 'span', { cls: 'dl-lbl', text: word })]);
    this.hint = h(doc, 'span', { cls: 'dl-hint', text: tx('Nothing picked. Pick a mark or drag a range in a panel.') });
    this.chips = h(doc, 'span', { cls: 'dl-chips' });
    this.moreBtn = buttonEl(doc, { cls: 'dl-more-btn', attrs: { hidden: '', 'aria-haspopup': 'dialog', 'aria-expanded': 'false' }, on: { click: () => this.openMore() } });
    this.undoBtn = btn('dl-undo', '↶', 'Undo', () => this.co.undo());
    this.redoBtn = btn('dl-redo', '↷', 'Redo', () => this.co.redo());
    this.clearBtn = btn('dl-clearall', '✕', 'Clear all', () => this.co.clearGroup(this.group));
    this.acts = h(doc, 'span', { cls: 'dl-strip-acts' }, [this.undoBtn, this.redoBtn, this.clearBtn]);
    this.el = h(doc, 'div', { cls: 'dl-strip', attrs: { role: 'toolbar', 'aria-label': tx('Selections on this page'), 'aria-orientation': 'horizontal', 'data-drishti-strip': '' } }, [this.chips, this.hint, this.moreBtn, this.acts]);
    this.pop = null; this.opener = null; this._rows = []; this._active = null;
    this.el.addEventListener('keydown', (e) => this.key(e));
    this._docKey = (e) => this.docKey(e);
    this._onDown = (e) => { if (this.pop && !this.pop.contains(e.target) && !this.el.contains(e.target)) { this.closeMenu(false); } };
    doc.addEventListener('keydown', this._docKey);
    this._offs = [co.onChange(() => this.render()), co.onSettled((s) => this.settled(s))];
    if (o.host) { o.host.appendChild(this.el); }
    const win = doc.defaultView;
    if (win && win.ResizeObserver) { this._ro = new win.ResizeObserver(() => this.layout()); this._ro.observe(this.el); }
    this.render();
  }

  /**
   * The chips, in the order the brushes were made.
   * @returns {{id: string, ctx: Object, info: ?Object, mode: string, text: string, badge: string, from: string}[]}
   */
  rows() {
    const out = [], ctxs = this.co.contexts(this.group);
    Object.keys(ctxs).forEach((id) => {
      const info = this.co.panelInfo(id), pub = this.co.panelInfo(id), d = describeContext(ctxs[id], { labels: this.labels });
      out.push({ id: id, ctx: ctxs[id], info: pub, mode: this.co.modeOf(id), text: d.chip, badge: d.badge, from: info ? info.title : id });
    });
    return out;
  }

  /**
   * Draws the chips again.
   * @returns {void}
   */
  render() {
    const doc = this.doc, rows = this.rows(), keep = this._active;
    this.closeMenu(false);
    this._rows = rows;
    while (this.chips.firstChild) { this.chips.removeChild(this.chips.firstChild); }
    rows.forEach((r) => this.chips.appendChild(this.chip(r)));
    this.hint.hidden = rows.length > 0;
    this.undoBtn.setAttribute('aria-disabled', this.co.canUndo ? 'false' : 'true'); this.redoBtn.setAttribute('aria-disabled', this.co.canRedo ? 'false' : 'true');
    this.clearBtn.setAttribute('aria-disabled', rows.length ? 'false' : 'true');
    [this.undoBtn, this.redoBtn, this.clearBtn].forEach((b) => b.classList.toggle('dl-off', b.getAttribute('aria-disabled') === 'true'));
    this.layout();
    this.roving(keep);
  }

  /** @private one chip: a real button with the mode as glyph and word */
  chip(r) {
    const doc = this.doc, b = buttonEl(doc, { cls: 'dl-chip dl-mode-' + r.mode, data: { pub: r.id, mode: r.mode }, attrs: { 'aria-haspopup': 'dialog', 'aria-expanded': 'false' }, on: { click: () => this.openChip(b, r) } },
      [h(doc, 'span', { cls: 'dl-glyph', text: GLYPH[r.mode], attrs: { 'aria-hidden': 'true' } }), h(doc, 'span', { cls: 'dl-mode', text: WORD[r.mode] }), h(doc, 'span', { cls: 'dl-chip-text', text: r.text + tx(' · from ') + r.from })]);
    return b;
  }

  /** @private which chips fit in the one row: the rest go behind "+N more" */
  layout() {
    const kids = Array.from(this.chips.children), room = this.chips.clientWidth;
    kids.forEach((c) => { c.hidden = false; });
    this.moreBtn.hidden = true;
    this.chips.classList.add('dl-measure');            // every chip at its own width, not squeezed by the row
    if (!room || !kids.length) { this.hidden = []; this.chips.classList.remove('dl-measure'); return; }
    let used = 0, shown = 0;
    const gap = 6, reserve = 84;
    for (let i = 0; i < kids.length; i++) {
      const w = kids[i].offsetWidth + gap;
      if (used + w > room - (i < kids.length - 1 ? reserve : 0) && i > 0) { break; }
      used += w; shown++;
    }
    this.chips.classList.remove('dl-measure');
    this.hidden = this._rows.slice(shown);
    kids.forEach((c, i) => { c.hidden = i >= shown; });
    if (this.hidden.length) { this.moreBtn.hidden = false; this.moreBtn.textContent = tx('+{n} more', { n: this.hidden.length }); this.moreBtn.setAttribute('aria-label', this.hidden.length + ' more selection' + (this.hidden.length > 1 ? 's' : '')); }
  }

  /** @private the tab stops of the toolbar: one */
  items() { return Array.from(this.el.querySelectorAll('button')).filter((b) => !b.hidden && !b.closest('.dl-pop')); }

  /** @private */
  roving(keep) {
    const it = this.items(), cur = it.indexOf(keep) >= 0 ? keep : it[0];
    it.forEach((b) => b.setAttribute('tabindex', b === cur ? '0' : '-1'));
    this._active = cur || null;
  }

  /**
   * Moves focus to the chip of a panel's brush (the badge of a panel does this).
   * @param {string} id the publishing panel
   * @returns {boolean} whether there was such a chip
   */
  focusChip(id) {
    const c = Array.from(this.chips.children).filter((x) => x.dataset.pub === id)[0];
    if (!c) { return false; }
    if (c.hidden) { this.openMore(); return true; }
    this.roving(c); c.focus();
    return true;
  }

  /** @private keys on the toolbar */
  key(e) {
    const it = this.items(), at = it.indexOf(e.target.closest ? e.target.closest('button') : e.target);
    if (e.target.closest && e.target.closest('.dl-pop')) { return; }
    if (e.key === 'Escape' && e.shiftKey) { e.preventDefault(); this.co.clearGroup(this.group); return; }
    if (at < 0) { return; }
    const go = (i) => { const t = it[Math.max(0, Math.min(it.length - 1, i))]; this.roving(t); t.focus(); };
    if (e.key === 'ArrowRight') { e.preventDefault(); go(at + 1); }
    else if (e.key === 'ArrowLeft') { e.preventDefault(); go(at - 1); }
    else if (e.key === 'Home') { e.preventDefault(); go(0); }
    else if (e.key === 'End') { e.preventDefault(); go(it.length - 1); }
    else if ((e.key === 'Delete' || e.key === 'Backspace') && it[at].classList.contains('dl-chip')) { e.preventDefault(); this.remove(it[at].dataset.pub, it, at); }
    else if (e.key === 'ArrowDown' && it[at].classList.contains('dl-chip')) { e.preventDefault(); it[at].click(); }
  }

  /** @private removes a chip's brush; focus goes to the next chip (else the one before, else Clear all) */
  remove(id, it, at) {
    const chips = Array.from(this.chips.children), i = chips.findIndex((c) => c.dataset.pub === id);
    const next = chips[i + 1] || chips[i - 1] || null, nextId = next ? next.dataset.pub : null;
    this.co.clear(id);
    const again = Array.from(this.chips.children).filter((c) => c.dataset.pub === nextId)[0] || this.items().filter((b) => b.classList.contains('dl-act'))[0];
    if (again) { this.roving(again); again.focus(); }
  }

  /** @private Ctrl+Z, Ctrl+Y (and Ctrl+Shift+Z) outside an editor; Shift+Esc anywhere */
  docKey(e) {
    if (editing(e.target)) { return; }
    const ctrl = e.ctrlKey || e.metaKey, k = String(e.key).toLowerCase();
    if (ctrl && k === 'z' && !e.shiftKey) { if (this.co.undo()) { e.preventDefault(); } }
    else if (ctrl && (k === 'y' || (k === 'z' && e.shiftKey))) { if (this.co.redo()) { e.preventDefault(); } }
    else if (e.key === 'Escape' && e.shiftKey && !(this.el.contains(e.target))) { if (this.co.clearGroup(this.group)) { e.preventDefault(); } }
  }

  /** @private the chip's menu: what the brush does to each panel */
  openChip(opener, r) {
    if (this.pop && this.opener === opener) { this.closeMenu(true); return; }
    const doc = this.doc, body = [h(doc, 'h5', {}, [h(doc, 'span', { cls: 'dl-pill dl-chip-mode' }, [h(doc, 'span', { cls: 'dl-glyph', text: GLYPH[r.mode], attrs: { 'aria-hidden': 'true' } }), h(doc, 'span', { text: WORD[r.mode] })]), h(doc, 'span', { text: r.text })]), h(doc, 'p', { cls: 'dl-from', text: tx('From {from}', { from: r.from }) })];
    const ul = h(doc, 'ul', { cls: 'dl-effects', attrs: { 'aria-label': tx('What this does to each panel') } });
    this.co.effectsOf(r.id).forEach((e) => {
      const w = EFFECT[e.effect] || ['', e.effect], fields = e.skipped.filter((s) => s.field).map((s) => this.labels(s.field)).join(', ');
      ul.appendChild(h(doc, 'li', { cls: 'dl-eff dl-eff-' + e.effect, data: { effect: e.effect } }, [h(doc, 'span', { cls: 'dl-glyph', text: w[0], attrs: { 'aria-hidden': 'true' } }), h(doc, 'span', { cls: 'dl-eff-panel', text: e.title }), h(doc, 'span', { cls: 'dl-eff-word', text: w[1].toLowerCase() === w[1] ? w[1] : w[1].charAt(0).toLowerCase() + w[1].slice(1) + (fields && e.effect !== 'filtered' && e.effect !== 'highlighted' ? ': ' + fields : '') })]));
    });
    body.push(ul);
    const rm = buttonEl(doc, { cls: 'dl-close dl-remove', text: tx('Remove this selection'), on: { click: () => { const id = r.id; this.closeMenu(false); this.remove(id); } } });
    body.push(rm);
    this.open(opener, body, r.text + ' · from ' + r.from);
  }

  /** @private the rest of the chips, behind "+N more" */
  openMore() {
    if (this.pop && this.opener === this.moreBtn) { this.closeMenu(true); return; }
    const doc = this.doc, ul = h(doc, 'ul', { cls: 'dl-effects dl-hiddenchips' });
    (this.hidden || []).forEach((r) => {
      const eff = this.co.effectsOf(r.id).filter((e) => e.effect === 'filtered' || e.effect === 'highlighted').length;
      ul.appendChild(h(doc, 'li', { cls: 'dl-eff', data: { pub: r.id } }, [h(doc, 'span', { cls: 'dl-glyph', text: GLYPH[r.mode], attrs: { 'aria-hidden': 'true' } }), h(doc, 'span', { cls: 'dl-eff-panel', text: r.text + tx(' · from ') + r.from }), h(doc, 'span', { cls: 'dl-eff-word', text: WORD[r.mode] + ', ' + eff + (eff === 1 ? tx(' panel') : tx(' panels')) }),
        buttonEl(doc, { cls: 'dl-close', text: tx('Remove'), attrs: { 'aria-label': tx('Remove {text}', { text: r.text }) }, on: { click: () => { this.closeMenu(false); this.co.clear(r.id); } } })]));
    });
    this.open(this.moreBtn, [h(doc, 'h5', { text: tx('More selections') }), ul, buttonEl(doc, { cls: 'dl-close', text: tx('Close'), on: { click: () => this.closeMenu(true) } })], 'More selections');
  }

  /** @private */
  open(opener, body, label) {
    this.closeMenu(false);
    const doc = this.doc, pop = h(doc, 'div', { cls: 'dl-pop dl-chipmenu', attrs: { role: 'dialog', tabindex: '-1', 'aria-label': label } }, body);
    pop.addEventListener('keydown', (e) => { if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); this.closeMenu(true); } else if (e.key === 'Tab') { const f = Array.from(pop.querySelectorAll('button')); if (f.length) { e.preventDefault(); const i = f.indexOf(doc.activeElement); f[(i + (e.shiftKey ? -1 : 1) + f.length) % f.length].focus(); } } });
    this.pop = pop; this.opener = opener;
    opener.setAttribute('aria-expanded', 'true');
    this.el.appendChild(pop);
    doc.addEventListener('pointerdown', this._onDown, true);
    pop.focus();
  }

  /**
   * Closes the menu.
   * @param {boolean} [restore] give focus back to the chip
   * @returns {void}
   */
  closeMenu(restore) {
    if (!this.pop) { return; }
    const op = this.opener;
    this.pop.remove(); this.pop = null; this.opener = null;
    this.doc.removeEventListener('pointerdown', this._onDown, true);
    if (op && op.isConnected) { op.setAttribute('aria-expanded', 'false'); if (restore) { op.focus(); } }
  }

  /** @private one polite announcement per change, with the server's count */
  settled(s) {
    const c = s.change;
    if (!c) { return; }
    const rows = this.rows(), n = (id) => this.co.effectsOf(id).filter((e) => e.effect === 'filtered').length, hl = (id) => this.co.effectsOf(id).filter((e) => e.effect === 'highlighted').length;
    const count = s.rows === null || s.rows === undefined ? '' : ', ' + String(Math.round(s.rows)).replace(/\B(?=(\d{3})+(?!\d))/g, ',') + ' rows';
    let t;
    if (c.type === 'publish') {
      const r = rows.filter((x) => x.id === c.id)[0];
      if (!r) { return; }
      const f = n(r.id), g = hl(r.id), parts = [];
      if (f) { parts.push(f + (f === 1 ? ' panel' : ' panels') + ' filtered'); }
      if (g) { parts.push(g + (g === 1 ? ' panel' : ' panels') + ' highlighted'); }
      t = r.text + ': ' + (parts.join(', ') || 'no panel affected') + count;
    } else if (c.type === 'clear' || c.type === 'clearAll') { t = (c.type === 'clearAll' ? 'All selections cleared' : 'Selection cleared') + ': ' + this.co.panelsOf(this.group).length + ' panels show every row' + count; }
    else { t = (c.type === 'undo' ? 'Undone' : 'Done again') + ': ' + (rows.length === 0 ? 'no selection' : rows.length + (rows.length === 1 ? ' selection' : ' selections')) + count; }
    this.say(t);
  }

  /**
   * Stops listening and takes the strip out of the page.
   * @returns {void}
   */
  dispose() {
    this.closeMenu(false);
    this._offs.forEach((f) => f());
    this.doc.removeEventListener('keydown', this._docKey);
    if (this._ro) { this._ro.disconnect(); }
    this.el.remove();
  }
}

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
/* The restricted value and the notice slot, drawn one way by every component. A value the reader may not see travels as
   {"$masked": true, "reason": "<word>"} (the reason is optional); the host registers the words each reason is shown as, a library names
   none. maskChip is the only drawing of it (a grid cell, a chart tooltip, a tree label, a graph node, a form field, a view's figure):
   the dots for the eye, "Restricted: <words>" for a screen reader, "Restricted (<word>)" in a copy or an export. A panel or a card
   shows the facts about its whole scope ("partial data", "as of 10:04") as notices: [{id, text, tone?}], one status line, each new
   notice announced once. Colours and spacing are css/drishti_states.css (tokens only, no style attributes: a strict CSP draws it). */
import { h, tx } from '../../drishti-kernel/src/drishti_index.js';
import { isMasked } from './drishti_aggregate.js';
import { MASK } from './drishti_format.js';

/**
 * A value the reader may not see, as it travels.
 * @typedef {Object} RestrictedValue
 * @property {boolean} $masked true
 * @property {string} [reason] the reason's word
 */

const REASONS = new Map();

/**
 * Registers the words each reason word is shown as ("entitlement" shows "your entitlements do not include this"). A later registration
 * of the same word replaces the earlier. Words are plain text; nothing in a library names a reason.
 * @param {Object<string, string>} table reason word to the words a reader sees
 * @returns {void}
 */
export function registerMaskReasons(table) {
  Object.keys(table || {}).forEach((k) => { if (k && typeof table[k] === 'string' && table[k]) { REASONS.set(k, table[k]); } });
}

/**
 * The reasons registered, as a copy.
 * @returns {Object<string, string>}
 */
export function maskReasons() { const o = {}; REASONS.forEach((v, k) => { o[k] = v; }); return o; }

/**
 * Forgets every registered reason (a page that swaps its host's words, a test).
 * @returns {void}
 */
export function clearMaskReasons() { REASONS.clear(); }

/**
 * A restricted value: {"$masked": true} with the reason when there is one.
 * @param {string} [reason] a reason word
 * @returns {{$masked: true, reason?: string}}
 */
export function restrictedValue(reason) { return reason ? { $masked: true, reason: String(reason) } : { $masked: true }; }

/**
 * The reason word of a restricted value, or '' (not restricted, or no reason given).
 * @param {*} v
 * @returns {string}
 */
export function maskReason(v) { return isMasked(v) && typeof v.reason === 'string' ? v.reason : ''; }

/**
 * The words a reader sees for a restricted value: the registered words of its reason, else '' (an unknown reason is the plain mask: the
 * word itself is never shown, it may be a host's internal name).
 * @param {*} v
 * @returns {string}
 */
export function maskWords(v) { const r = maskReason(v); return r && REASONS.has(r) ? REASONS.get(r) : ''; }

/**
 * The text of a restricted value for a screen reader and a tooltip: "Restricted" or "Restricted: <words>".
 * @param {*} v
 * @returns {string}
 */
export function maskLabel(v) { const w = maskWords(v); return w ? 'Restricted: ' + w : 'Restricted'; }

/**
 * The text of a restricted value in a copy or an export: "Restricted (<reason word>)" for a registered reason, else "Restricted". The
 * value itself was never sent, so nothing else can be written.
 * @param {*} v
 * @returns {string}
 */
export function maskText(v) { const r = maskReason(v); return r && REASONS.has(r) ? 'Restricted (' + r + ')' : 'Restricted'; }

/**
 * @typedef {Object} MaskChipOptions
 * @property {boolean} [compact] dots only, for a narrow cell (the words stay in the label and the tooltip)
 * @property {boolean} [words] show the registered words beside the dots (a record panel, a form field)
 */

/**
 * The one drawing of a restricted value: a chip of dots whose text alternative is "Restricted: <words>". Never throws for a value that
 * is not restricted (it draws the plain mask).
 * @param {Document} doc
 * @param {*} value the restricted value ({"$masked": true, "reason": "..."})
 * @param {MaskChipOptions} [o]
 * @returns {HTMLElement}
 */
export function maskChip(doc, value, o) {
  o = o || {};
  const label = maskLabel(value), words = maskWords(value);
  const chip = h(doc, 'span', { cls: 'drishti-mask' + (o.compact ? ' drishti-mask-compact' : ''), attrs: { role: 'img', 'aria-label': label, title: label },
    data: { masked: 'true' } });
  const r = maskReason(value);
  if (words) { chip.setAttribute('data-reason', r); }
  chip.appendChild(h(doc, 'span', { cls: 'drishti-mask-dots', text: MASK, attrs: { 'aria-hidden': 'true' } }));
  if (words && o.words) { chip.appendChild(h(doc, 'span', { cls: 'drishti-mask-words', text: words })); }
  return chip;
}

/** The tones a notice may have. */
export const NOTICE_TONES = Object.freeze(['info', 'good', 'warn', 'bad']);

/**
 * @typedef {Object} Notice
 * @property {string} id the notice's identity (the same id is the same notice: announced once, replaced in place)
 * @property {string} text the words, a fact about the whole scope ("Partial data: 2 of 5 desks answered")
 * @property {('info'|'good'|'warn'|'bad')} [tone='info']
 */

/** The tones of the Data Protocol and of ViewModel contract 1.3 (muted, ok, warn, bad) as the slot's own. */
const WIRE_TONES = { muted: 'info', ok: 'good' };

/**
 * A list of notices cleaned: entries without an id or words dropped, a repeated id keeps its last, the protocol's and the contract's
 * tones muted and ok are info and good, an unknown tone is info.
 * @param {*} list
 * @returns {Notice[]}
 */
export function normalizeNotices(list) {
  const out = new Map();
  (Array.isArray(list) ? list : []).forEach((n) => {
    if (!n || typeof n !== 'object' || n.id === undefined || n.id === null || n.id === '' || typeof n.text !== 'string' || !n.text) { return; }
    const tone = Object.prototype.hasOwnProperty.call(WIRE_TONES, n.tone) ? WIRE_TONES[n.tone] : n.tone;
    out.set(String(n.id), { id: String(n.id), text: n.text, tone: NOTICE_TONES.indexOf(tone) >= 0 ? tone : 'info' });
  });
  return Array.from(out.values());
}

/**
 * The notices as one line of text (a tooltip, an export header, a log).
 * @param {Notice[]} list
 * @returns {string}
 */
export function noticeLine(list) { return normalizeNotices(list).map((n) => n.text).join('; '); }

/**
 * A panel's notice slot: one status line (a polite live region) the host puts in the card chrome. set() replaces the list; a notice is
 * drawn in place and announced once, when its id first appears or its words change; an unchanged notice is left alone.
 */
export class NoticeSlot {
  /**
   * @param {Document} doc
   * @param {{label?: string}} [o] label: the region's name for a screen reader (default "Notices")
   */
  constructor(doc, o) {
    this.doc = doc;
    this.items = new Map();
    this.el = h(doc, 'div', { cls: 'drishti-notices', attrs: { role: 'status', 'aria-live': 'polite', 'aria-atomic': 'false', 'aria-label': (o && o.label) || tx('Notices'), hidden: '' } });
  }

  /**
   * Replaces the notices.
   * @param {Notice[]} list
   * @returns {NoticeSlot}
   */
  set(list) {
    const next = normalizeNotices(list), keep = new Set(next.map((n) => n.id));
    this.items.forEach((rec, id) => { if (!keep.has(id)) { this.el.removeChild(rec.el); this.items.delete(id); } });
    next.forEach((n, i) => {
      let rec = this.items.get(n.id);
      if (rec && rec.text === n.text && rec.tone === n.tone) { return; }
      const el = h(this.doc, 'div', { cls: 'drishti-notice drishti-notice-' + n.tone, text: n.text, data: { notice: n.id } });
      if (rec) { this.el.replaceChild(el, rec.el); } else { this.el.insertBefore(el, this.el.children[i] || null); }
      this.items.set(n.id, { el: el, text: n.text, tone: n.tone });
    });
    this.el.hidden = this.items.size === 0;
    return this;
  }

  /**
   * The notices now shown.
   * @returns {Notice[]}
   */
  list() { return Array.from(this.items.entries()).map(([id, r]) => ({ id: id, text: r.text, tone: r.tone })); }

  /**
   * Takes every notice off (the slot hides).
   * @returns {NoticeSlot}
   */
  clear() { return this.set([]); }
}

/**
 * A new notice slot with its notices.
 * @param {Document} doc
 * @param {Notice[]} [list]
 * @returns {NoticeSlot}
 */
export function noticeSlot(doc, list) { return new NoticeSlot(doc).set(list || []); }

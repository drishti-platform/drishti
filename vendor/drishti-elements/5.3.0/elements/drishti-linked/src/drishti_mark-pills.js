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
/* The marks of a panel as built UI (Set 3, corner pills). Each mark is a real button; its reason opens in a popover that takes focus, shows the server's
   own words (cut, why, reason, rule, as given) and closes on Esc or its Close button with focus returned. A warn mark says its number without a click
   ("Stale 4 min", "Partial 200,000 of 1,412,330"); the glyph is aria-hidden, the word is the name, so colour is never alone. At most two pills sit
   beside the title, then "+N"; the past's pill is the "as of" tag. A partial answer on a row-listing panel also gets an inline note saying what it does
   not affect. A panel becoming stale or partial is announced once, politely. The page only draws what the answer says: no mark is inferred.
   Data quality comes first: "Held" (the data is held, tone danger) or, when nothing is held, "N checks failed" (warned or failed checks, tone warn);
   their popover lists each hold's reason, who placed it and when, the counts in words and the links to the issues and the data-quality page.
   Their words go through the words hook (keys linked.quality.*). */
import { h, buttonEl, words, announce as kernelAnnounce, tx } from '../../drishti-kernel/src/drishti_index.js';
import { nf } from './drishti_marks.js';

/** The fixed order of the pills. */
export const PILL_ORDER = ['held', 'quality', 'stale', 'partial', 'thinned', 'asOf', 'liveOnly'];

/** The kinds that list rows (the inline note of a partial answer is for these only). */
export const ROW_LISTING = ['grid', 'table', 'live', 'list', 'pivot'];

/** The pills shown beside a title before "+N". */
export const MAX_PILLS = 2;

const GLYPH = { held: '⛔', quality: '⚠', stale: '⏱', partial: '◐', thinned: '⋯', asOf: '◷', liveOnly: '⊘' };
const WORD = { held: 'Held', quality: 'Checks failed', stale: 'Stale', partial: 'Partial', thinned: 'Thinned', asOf: 'As of', liveOnly: 'Live only' };
const TONE = { held: 'danger', quality: 'warn', stale: 'warn', partial: 'warn', thinned: 'info', asOf: 'hist', liveOnly: 'muted' };

/** @private a link the server gave: a web or page-relative address only (never a script) */
const safeHref = (x) => (typeof x === 'string' && x && !/^\s*[a-z][a-z0-9+.-]*:/i.test(x.replace(/^\s*https?:/i, '')) ? x : null);

/**
 * The words of a data-quality summary (the popover of the held and quality pills): each hold, the counts, the links.
 * @param {Object} q qualityOf(...)
 * @returns {{holds: string[][], counts: string, links: {href: string, text: string}[]}} holds: [reason, "Placed by ..., ..."] per hold
 */
export function qualityWords(q) {
  const holds = q.holds.map((x) => [x.reason || words('linked.quality.noReason', 'No reason given'),
    words('linked.quality.placed', 'Placed by {who}, {when}', { who: x.placedBy || words('linked.quality.someone', 'someone'), when: x.placedAt || words('linked.quality.unknownTime', 'time not given') })]);
  const counts = words('linked.quality.counts', '{fail} failed, {warn} warned, {notRun} not run', { fail: q.fail, warn: q.warn, notRun: q.notRun });
  const links = [[q.links.issues, words('linked.quality.openIssues', 'Open issues')], [q.links.page, words('linked.quality.page', 'Data quality')]]
    .map((l) => ({ href: safeHref(l[0]), text: l[1] })).filter((l) => l.href);
  return { holds: holds, counts: counts, links: links };
}

/**
 * How long ago, in words ("under 1 min", "4 min", "2 h").
 * @param {number} ms
 * @returns {string}
 */
export function ageText(ms) {
  const m = Math.floor(Math.max(0, ms) / 60000);
  return m < 1 ? 'under 1 min' : m < 60 ? m + ' min' : Math.floor(m / 60) + ' h';
}

/**
 * The pills of a panel's marks, in the fixed order. Each is {key, word, number, text, glyph, tone, why, fields}: number is the part a warn pill says without
 * a click; why is the server's words as given (never re-worded); fields are the server's marks as name and value.
 * @param {Object} m marksOf(...)
 * @param {{now: ?number}} [o]
 * @returns {Object[]}
 */
export function pillsOf(m, o) {
  const now = o && typeof o.now === 'number' ? o.now : Date.now(), out = [], add = (key, number, why, fields) => out.push({ key: key, word: WORD[key], number: number, text: WORD[key] + (number ? ' ' + number : ''), glyph: GLYPH[key], tone: TONE[key], why: why.filter(Boolean), fields: fields.filter((f) => f[1] !== null && f[1] !== undefined) });
  const q = m.quality || null, failed = q ? q.fail + q.warn : 0;
  const qualityPill = (key, word) => { const qw = qualityWords(q); out.push({ key: key, word: word, number: null, text: word, glyph: GLYPH[key], tone: TONE[key], why: [], fields: [], quality: qw }); };
  const by = {
    held: () => q && q.held && qualityPill('held', words('linked.quality.held', 'Held')),
    quality: () => q && !q.held && (q.state === 'warned' || q.state === 'failed') && qualityPill('quality', failed === 1 ? words('linked.quality.oneFailed', '1 check failed') : words('linked.quality.nFailed', '{n} checks failed', { n: failed })),
    stale: () => m.stale && add('stale', m.staleSince !== null ? ageText(now - m.staleSince) : null, [m.why, m.reason], [['stale', 'true'], ['reason', m.reason]]),
    partial: () => m.partial && add('partial', m.cap !== null && m.rowsSeen !== null ? nf(m.cap) + ' of ' + nf(m.rowsSeen) : null, [m.cut, m.why], [['rowsSeen', m.rowsSeen === null ? null : nf(m.rowsSeen)], ['cap', m.cap === null ? null : nf(m.cap)], ['cut', m.cut], ['order', m.order]]),
    thinned: () => m.thinned && add('thinned', m.thinnedIn !== null && m.thinnedOut !== null ? nf(m.thinnedIn) + ' → ' + nf(m.thinnedOut) : null, [m.rule, m.why], [['in', m.thinnedIn === null ? null : nf(m.thinnedIn)], ['out', m.thinnedOut === null ? null : nf(m.thinnedOut)], ['method', m.method], ['rule', m.rule]]),
    asOf: () => m.historical && add('asOf', m.asOf, m.notices, [['historical', 'true'], ['asOf', m.asOf]]),
    liveOnly: () => m.liveOnly && add('liveOnly', null, m.notices, [['liveOnly', 'true']])
  };
  PILL_ORDER.forEach((k) => by[k]());
  return out;
}

/**
 * The sentence the inline note carries for a partial answer: what the cut does and does not touch.
 * @param {Object} m marksOf(...)
 * @returns {string}
 */
export function partialNote(m) { return 'List shows ' + (m.cap !== null ? 'the first ' + nf(m.cap) + ' rows' : 'only part of the rows') + '. Totals cover every row.'; }

/**
 * The marks of one panel, drawn: a span of pill buttons (put it beside the title) and an inline note (put it under the heading).
 */
export class MarkPills {
  /**
   * @param {Document} doc
   * @param {{title: string, announce: ?function(string): void, now: ?function(): number, max: ?number}} [o] title: the panel's name (the popover's and the announcement's)
   */
  constructor(doc, o) {
    o = o || {};
    this.doc = doc; this.title = o.title || ''; this.max = o.max || MAX_PILLS; this.now = o.now || (() => Date.now());
    this.say = o.announce || ((t) => kernelAnnounce(t, { politeness: 'polite', document: doc }));
    this.el = h(doc, 'span', { cls: 'dl-marks', attrs: { role: 'group', 'aria-label': tx('Panel marks'), hidden: '' } });
    this.note = h(doc, 'div', { cls: 'dl-note', attrs: { hidden: '' } });
    this.pop = null; this.opener = null; this.keys = []; this._out = null;
    this._onKey = (e) => { if (e.key === 'Escape' && this.pop) { e.preventDefault(); e.stopPropagation(); this.close(true); } };
    this._onDown = (e) => { if (this.pop && !this.pop.contains(e.target) && !this.el.contains(e.target) && !this.note.contains(e.target)) { this.close(false); } };
  }

  /**
   * Draws the marks.
   * @param {Object} m marksOf(...)
   * @param {{rowListing: boolean, title: ?string}} [o]
   * @returns {Object[]} the pills
   */
  set(m, o) {
    o = o || {};
    if (o.title !== undefined && o.title !== null) { this.title = o.title; }
    const pills = pillsOf(m, { now: this.now() }), shown = pills.slice(0, this.max), rest = pills.slice(this.max), doc = this.doc;
    const was = this.keys, keys = pills.map((p) => p.key), sig = JSON.stringify([pills, !!(m.partial && o.rowListing), m.cap]);
    if (sig === this._sig) { return pills; }                    // the same words: an open popover stays open
    this._sig = sig; this.keys = keys;
    this.close(false);
    while (this.el.firstChild) { this.el.removeChild(this.el.firstChild); }
    shown.forEach((p) => this.el.appendChild(this.pill(p, [p])));
    if (rest.length) { const more = buttonEl(doc, { cls: 'dl-pill dl-more', text: '+' + rest.length, attrs: { 'aria-haspopup': 'dialog', 'aria-expanded': 'false', 'aria-label': rest.length + tx(' more mark') + (rest.length > 1 ? 's' : '') + ': ' + rest.map((p) => p.text).join(', ') }, on: { click: () => this.open(more, rest) } }); this.el.appendChild(more); }
    this.el.hidden = !pills.length;
    const note = m.partial && o.rowListing ? pills.filter((p) => p.key === 'partial')[0] : null;
    while (this.note.firstChild) { this.note.removeChild(this.note.firstChild); }
    if (note) {
      const nb = buttonEl(doc, { cls: 'dl-note-btn', attrs: { 'aria-haspopup': 'dialog', 'aria-expanded': 'false' }, on: { click: () => this.open(nb, [note]) } },
        [h(doc, 'span', { cls: 'dl-glyph', text: GLYPH.partial, attrs: { 'aria-hidden': 'true' } }), h(doc, 'span', { text: partialNote(m) }), h(doc, 'u', { text: 'why?' })]);
      this.note.appendChild(nb);
    }
    this.note.hidden = !note;
    ['held', 'stale', 'partial'].forEach((k) => {
      if (keys.indexOf(k) >= 0 && was.indexOf(k) < 0) { const p = pills.filter((x) => x.key === k)[0]; this.say((this.title ? this.title + ': ' : '') + p.text.toLowerCase()); }
    });
    return pills;
  }

  /** @private one pill: a real button; the glyph is hidden from a screen reader, the word and number are its name */
  pill(p, list) {
    const doc = this.doc;
    const b = buttonEl(doc, { cls: 'dl-pill dl-' + p.tone, data: { mark: p.key }, attrs: { 'aria-haspopup': 'dialog', 'aria-expanded': 'false' }, on: { click: () => this.open(b, list) } },
      [h(doc, 'span', { cls: 'dl-glyph', text: p.glyph, attrs: { 'aria-hidden': 'true' } }), h(doc, 'span', { text: p.text })]);
    return b;
  }

  /**
   * Opens the popover for some pills: it takes focus; Esc or Close shuts it and returns focus to the button.
   * @param {HTMLElement} opener
   * @param {Object[]} list the pills it explains
   * @returns {HTMLElement}
   */
  open(opener, list) {
    if (this.pop && this.opener === opener) { this.close(true); return null; }
    this.close(false);
    const doc = this.doc, id = 'dl-pop-' + Math.random().toString(36).slice(2, 8);
    const body = [];
    list.forEach((p, i) => {
      if (i) { body.push(h(doc, 'hr')); }
      body.push(h(doc, 'h5', {}, [h(doc, 'span', { cls: 'dl-pill dl-' + p.tone }, [h(doc, 'span', { cls: 'dl-glyph', text: p.glyph, attrs: { 'aria-hidden': 'true' } }), h(doc, 'span', { text: p.word })]), h(doc, 'span', { text: p.number || '' })]));
      p.why.forEach((w) => body.push(h(doc, 'p', { text: w })));
      if (p.quality) {
        p.quality.holds.forEach((x) => body.push(h(doc, 'p', { cls: 'dl-hold' }, [h(doc, 'span', { text: x[0] }), h(doc, 'br'), h(doc, 'small', { text: x[1] })])));
        body.push(h(doc, 'p', { text: p.quality.counts }));
        if (p.quality.links.length) { body.push(h(doc, 'p', { cls: 'dl-links' }, p.quality.links.map((l) => h(doc, 'a', { text: l.text, attrs: { href: l.href } })))); }
      }
      if (p.fields.length) { body.push(h(doc, 'dl', {}, [].concat.apply([], p.fields.map((f) => [h(doc, 'dt', { text: f[0] }), h(doc, 'dd', { text: String(f[1]) })])))); }
    });
    const close = buttonEl(doc, { cls: 'dl-close', text: tx('Close'), on: { click: () => this.close(true) } });
    const pop = h(doc, 'div', { cls: 'dl-pop', attrs: { role: 'dialog', id: id, tabindex: '-1', 'aria-label': (this.title ? this.title + ': ' : '') + list.map((p) => p.word).join(', ') } }, body.concat([close]));
    pop.addEventListener('keydown', (e) => { if (e.key === 'Tab') { e.preventDefault(); close.focus(); } else if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); this.close(true); } });
    this.pop = pop; this.opener = opener;
    opener.setAttribute('aria-expanded', 'true'); opener.setAttribute('aria-controls', id);
    const host = this.el.closest ? (this.el.closest('.dv-panel') || this.el.parentNode) : this.el.parentNode;
    (host || this.el.parentNode).appendChild(pop);
    doc.addEventListener('keydown', this._onKey, true); doc.addEventListener('pointerdown', this._onDown, true);
    pop.focus();
    return pop;
  }

  /**
   * Closes the popover.
   * @param {boolean} [restore] return focus to the button that opened it
   * @returns {void}
   */
  close(restore) {
    if (!this.pop) { return; }
    const op = this.opener;
    this.pop.remove(); this.pop = null; this.opener = null;
    this.doc.removeEventListener('keydown', this._onKey, true); this.doc.removeEventListener('pointerdown', this._onDown, true);
    if (op && op.isConnected) { op.setAttribute('aria-expanded', 'false'); op.removeAttribute('aria-controls'); if (restore) { op.focus(); } }
  }

  /**
   * Closes the popover and takes the pills and the note out of the page.
   * @returns {void}
   */
  dispose() { this.close(false); this.el.remove(); this.note.remove(); }
}

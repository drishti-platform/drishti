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
/* What a panel says about the brushes that reach it (Set 4): the "Filtered by Week W10–W17, Team Data" badge (a button that moves focus to the chip; "Picked"
   on the panel that holds the brush; a field the panel could not take says so there too), the "re-asking..." state while the server's figures come back
   (the old figure stays, dimmed, with aria-busy; no blank flash, the panel keeps its height), and "No rows match" with Clear beside it. */
import { h, buttonEl, tx } from '../../drishti-kernel/src/drishti_index.js';
import { describeContext } from './drishti_chips.js';
import { fieldLabel } from '../../drishti-linked/src/drishti_index.js';

/**
 * The state words of one panel.
 */
export class PanelState {
  /**
   * @param {Object} frame the view's panel frame ({id, element, head, body})
   * @param {Object} co the LinkCoordinator
   * @param {{group: ?string, labels: ?function(string): string, strip: ?function(): ?Object}} [o] strip(): the chip strip, when the page has one
   */
  constructor(frame, co, o) {
    o = o || {};
    this.frame = frame; this.co = co; this.o = o; this.doc = frame.element.ownerDocument; this.group = o.group || 'page'; this.pubs = [];
    this.badge = buttonEl(this.doc, { cls: 'dl-badge', attrs: { hidden: '' }, on: { click: () => this.go() } });
    this.tag = h(this.doc, 'span', { cls: 'dl-asking-tag', attrs: { hidden: '', 'aria-hidden': 'true' }, text: 're-asking…' });
    this.zero = h(this.doc, 'div', { cls: 'dl-zero', attrs: { hidden: '', role: 'status' } }, [h(this.doc, 'span', { text: tx('No rows match') }), buttonEl(this.doc, { cls: 'dl-zero-clear', text: tx('Clear'), attrs: { 'aria-label': tx('Clear the selections that hide every row') }, on: { click: () => { this.co.clearMany(this.pubs); } } })]);
    const first = frame.head.querySelector ? frame.head.querySelector('.dl-marks') : null;
    frame.head.insertBefore(this.badge, first || frame.acts || null);
    frame.element.appendChild(this.tag);
    if (frame.body && frame.body.parentNode) { frame.body.parentNode.insertBefore(this.zero, frame.body.nextSibling); }
    this.refresh();
  }

  /** @private the badge's button moves focus to the chip (the first brush that reaches the panel, else its own) */
  go() { const s = this.o.strip ? this.o.strip() : null, id = this.pubs[0] || this.frame.id; if (s) { s.focusChip(id); } }

  /** Draws the badge from the coordinator's state. @returns {void} */
  refresh() {
    const co = this.co, id = this.frame.id, ctxs = co.contexts(this.group), lab = this.o.labels || fieldLabel, say = (id2) => describeContext(ctxs[id2], { labels: lab }).badge;
    const by = { filtered: [], highlighted: [], 'not-filtered': [], refused: [] }, words = [], pubs = [];
    Object.keys(ctxs).forEach((pub) => {
      if (pub === id) { return; }
      const e = co.effectOn(pub, id);
      if (!by[e.effect]) { return; }
      by[e.effect].push({ pub: pub, text: say(pub), e: e });
      pubs.push(pub);
    });
    const names = (l) => l.map((x) => x.text).join(', ');
    if (ctxs[id]) { words.push('Picked: ' + say(id)); }
    if (by.filtered.length) { words.push('Filtered by ' + names(by.filtered)); }
    if (by.highlighted.length) { words.push('Highlighted by ' + names(by.highlighted)); }
    const fl = (l) => l.map((x) => x.e.fields.map((f) => lab(f)).join(', ')).join(', ');
    if (by['not-filtered'].length) { words.push('Not filtered by ' + fl(by['not-filtered']) + ' (no such field)'); }
    if (by.refused.length) { words.push('Refused: ' + fl(by.refused) + ' (restricted field)'); }
    this.pubs = by.filtered.concat(by.highlighted).map((x) => x.pub);
    const text = words.join(' · ');
    this.badge.hidden = !text;
    this.badge.textContent = text;
    this.badge.classList.toggle('dl-own', !!ctxs[id] && !pubs.length);
    this.badge.classList.toggle('dl-warn-badge', by['not-filtered'].length + by.refused.length > 0);
    if (text) { this.badge.setAttribute('aria-label', text + tx('. Go to the selection.')); this.badge.setAttribute('title', text); } else { this.badge.removeAttribute('aria-label'); this.badge.removeAttribute('title'); }
    if (!this.pubs.length) { this.zero.hidden = true; }
  }

  /**
   * The server's figures are being asked again ("re-asking..."): the old figure stays, dimmed, and the panel keeps its height.
   * @param {boolean} on
   * @returns {void}
   */
  asking(on) {
    const el = this.frame.element, b = this.frame.body;
    el.classList.toggle('dl-asking', on); this.tag.hidden = !on;
    if (b) { if (on) { b.setAttribute('aria-busy', 'true'); b.style.boxSizing = 'border-box'; b.style.minHeight = b.offsetHeight + 'px'; } else { b.removeAttribute('aria-busy'); } }
  }

  /** Lets the panel's height go (every figure of a change has come back). @returns {void} */
  release() { if (this.frame.body) { this.frame.body.style.minHeight = ''; this.frame.body.style.boxSizing = ''; } }

  /**
   * The server answered: zero rows says "No rows match".
   * @param {Object} a the answer
   * @returns {void}
   */
  answered(a) {
    const n = typeof a.count === 'number' ? a.count : typeof a.rowCount === 'number' ? a.rowCount : null;
    this.zero.hidden = !(n === 0 && this.pubs.length);
  }

  /**
   * Takes the badge, the tag and the zero-rows note out of the panel.
   * @returns {void}
   */
  dispose() { this.badge.remove(); this.tag.remove(); this.zero.remove(); }
}

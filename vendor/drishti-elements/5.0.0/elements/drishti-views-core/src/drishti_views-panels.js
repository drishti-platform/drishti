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
/* The frame of a panel and its states. A panel is a group with a real heading (its title, its header tag, its function key, "inferred")
   and a body. What the body shows follows the contract's fields, in this order: error (the reason, as an alert), denied ("No access" in
   words), a wire that waits on an event (its words), a computed source's state (computing, stale, failed, refused; over the last result
   when there is one), empty (the kind's own words), and only then the kind's painter. A painter that throws leaves that panel in an
   error state and the rest of the view drawn. Never a blank panel. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { showState, stateBlock, noticeSlot } from '../../drishti-values/src/drishti_index.js';
import { kindOf } from './drishti_views-kinds.js';
import { say, iconInto } from './drishti_views-cells.js';
import { drawActions, drawBulk, bulkCount } from './drishti_views-forms.js';
import { PRESENTS } from './drishti_views-drawn.js';

/** The feed states that show a chip (contract 1.6): the word and the tone class; live shows none. */
const FEED_WORDS = Object.freeze({ waiting: { say: 'feedWaiting', tone: 'dv-t-warn' }, stale: { say: 'feedStale', tone: 'dv-t-warn' }, off: { say: 'feedOff', tone: 'dv-t-muted' } });

/** The states a panel's frame is drawn in (data-state on the frame). */
export const PANEL_STATES = Object.freeze(['ready', 'error', 'denied', 'waiting', 'computing', 'stale', 'failed', 'empty', 'unknown-kind', 'lazy', 'phone']);

/** The words key of a denied reason: the producer's reason decides which explanation is drawn. */
function deniedKey(reason) {
  const r = String(reason);
  if (r === 'hidden for you') { return 'deniedHidden'; }
  if (r === 'not available to your role') { return 'deniedRole'; }
  if (r.indexOf('not active') === 0) { return 'deniedOff'; }
  return 'deniedKind';
}

function stateOf(p) {
  if (typeof p.error === 'string' && p.error) { return 'error'; }
  if (typeof p.denied === 'string' && p.denied) { return 'denied'; }
  if (p.wire && typeof p.wire.waits === 'string' && p.wire.waits) { return 'waiting'; }
  const c = p.compute && typeof p.compute === 'object' ? p.compute.state : null;
  const last = !!(p.compute && p.compute.hasResult && p.data);        // the last result stays drawn under the strip
  if ((c === 'failed' || c === 'refused') && !last) { return 'failed'; }
  if (c === 'computing' && !last) { return 'computing'; }
  if (p.phone && typeof p.phone === 'object' && ((p.phone.spark && typeof p.phone.spark === 'object') || Array.isArray(p.phone.list))) { return 'phone'; }      // the server's phone tier: a glance, not the whole panel
  if (p.load === 'visible' && p.empty !== true && (p.data === null || p.data === undefined)) { return 'lazy'; }       // contract 1.4: drawn when near the viewport
  const heads = p.kind === 'table' && p.data && Array.isArray(p.data.columns) && p.data.columns.length > 0 && !(Array.isArray(p.data.rows) && p.data.rows.length);       // an empty table (no rows) keeps its column headers
  if ((p.empty === true && !(p.kind === 'image' && p.data) && !heads) || p.data === null || p.data === undefined) { return 'empty'; }      // an image the host did not resolve is drawn: its alt words
  return kindOf(p.kind) ? 'ready' : 'unknown-kind';
}

/**
 * The feed chip of a grid, chart or live panel over a dataset with a feed (contract 1.6, Dataset.feed as first painted): Waiting, Stale or Off with the
 * reason as its title, in the one chip style; a feed that is live shows nothing. Words only: the state is the host's, never a source, a tool or a cursor.
 * @param {Object} ctx the paint's context (dataset(name), messages)
 * @param {Object} panel the specification's PanelView
 * @returns {?{state: string, text: string, tone: string, title: string}} null when there is nothing to show
 */
export function feedChipOf(ctx, panel) {
  const d = panel && panel.data, kind = panel && panel.kind;
  if (!d || typeof d.dataset !== 'string' || (kind !== 'grid' && kind !== 'chart' && kind !== 'live')) { return null; }
  const ds = ctx.dataset(d.dataset), feed = ds && ds.def ? ds.def.feed : null;
  const word = feed && typeof feed === 'object' && Object.prototype.hasOwnProperty.call(FEED_WORDS, feed.state) ? FEED_WORDS[feed.state] : null;
  return word ? { state: feed.state, text: say(ctx.messages, word.say), tone: word.tone, title: typeof feed.reason === 'string' ? feed.reason : '' } : null;
}

/** One panel: its frame (kept for the life of the panel, so a patch never moves it) and its body. */
export class PanelFrame {
  /**
   * @param {Object} ctx the paint's context
   * @param {Object} panel the specification's PanelView
   */
  constructor(ctx, panel) {
    this.ctx = ctx;
    this.id = String(panel.id);
    const doc = ctx.doc, hid = ctx.uid('h-' + this.id);
    this.title = h(doc, 'h' + Math.min(6, ctx.hl || 3), { cls: 'dv-panel-title', attrs: { id: hid } });
    this.tags = h(doc, 'span', { cls: 'dv-panel-tags' });
    this.acts = h(doc, 'span', { cls: 'dv-panel-acts', attrs: { hidden: '' } });
    this.head = h(doc, 'header', { cls: 'dv-panel-h' }, [this.title, this.tags, this.acts]);
    this.notices = noticeSlot(doc, []);          // the facts about the panel's whole scope: one status line
    this.bulk = h(doc, 'div', { cls: 'dv-bulk', attrs: { role: 'toolbar', 'aria-label': say(ctx.messages, 'bulkBar'), hidden: '' } });   // select: multi (contract 1.4)
    this.strip = h(doc, 'div', { cls: 'dv-cmp', attrs: { hidden: '' } });          // a computed source's state: computing (a bar), stale, failed, refused
    this.body = h(doc, 'div', { cls: 'dv-panel-b', attrs: { id: ctx.uid('b-' + this.id) } });
    this.element = h(doc, 'section', { cls: 'dv-panel', attrs: { role: 'group', 'aria-labelledby': hid, tabindex: '-1', 'data-panel': this.id, id: ctx.uid('p-' + this.id) } },
      [this.head, this.notices.el, this.bulk, this.strip, this.body]);
    this.all = null;
    this.instance = null;
    this.panel = null;
    this.draw(panel);
  }

  /** The plot of a chart panel: the one element every chart drawer marks `data-dv-plot` (the linked brush lays its overlay over it), or null when the panel draws none. @returns {?HTMLElement} */
  plot() { return this.body.querySelector('[data-dv-plot]'); }

  /**
   * Moves the panel's title to heading level n (a panel inside a section or a group sits one below it).
   * @param {number} n
   * @returns {void}
   */
  level(n) { this.lv = n; this.tag(); }

  /**
   * The title's tag: a heading of the level, or, with no title, a hidden span that only names the group (no heading in the outline).
   * @returns {void}
   */
  tag() {
    const t = this.title, none = this.panel && !this.panel.title, tag = none ? 'span' : 'h' + Math.min(6, this.lv || this.ctx.hl || 3);
    if (t.localName === tag) { return; }
    const nt = h(this.ctx.doc, tag, { cls: 'dv-panel-title', attrs: { id: t.id, hidden: none ? '' : null } });
    while (t.firstChild) { nt.appendChild(t.firstChild); }
    t.replaceWith(nt);
    this.title = nt;
  }

  /**
   * The bulk bar's count and buttons follow the selection (n rows selected).
   * @param {number} n
   * @returns {void}
   */
  selected(n) { bulkCount(this.ctx, this.bulk, n); }

  /**
   * Draws the panel (again): the header's words, then the body in its state. A kind that can update itself in place does so.
   * @param {Object} panel
   * @returns {void}
   */
  draw(panel) {
    const ctx = this.ctx, doc = ctx.doc, el = this.element, state = stateOf(panel);
    const same = this.panel && this.panel.kind === panel.kind && el.getAttribute('data-state') === 'ready' && state === 'ready';
    const follows = same && this.instance && this.instance.component && JSON.stringify(this.panel.data) === JSON.stringify(panel.data);          // a data panel reading its dataset as it did: new rows reach it through the dataset
    this.panel = panel;
    this.tag();
    this.past = !!(ctx.readOnly && ctx.readOnly());
    el.setAttribute('data-kind', String(panel.kind));
    el.setAttribute('data-state', state);
    el.classList.toggle('dv-has-title', !!panel.title);
    const at = ctx.place ? ctx.place(this.id) : null;           // layout.place present: a table drawn as tiles, a line or chips, in a bare frame
    const bare = panel.kind === 'table' && at && PRESENTS.indexOf(at.present) >= 0 ? at.present : null;
    el.classList.toggle('dv-bare', !!bare);
    if (bare) { el.setAttribute('data-present', bare); } else { el.removeAttribute('data-present'); }
    const lm = panel.landmark;
    el.setAttribute('role', lm ? lm.role : 'group');
    if (lm) { el.setAttribute('aria-label', lm.label); el.removeAttribute('aria-labelledby'); } else { el.removeAttribute('aria-label'); el.setAttribute('aria-labelledby', this.title.id); }
    this.title.textContent = typeof panel.title === 'string' && panel.title ? panel.title : this.id;
    iconInto(ctx, this.title, panel.icon);
    this.headTags(panel);
    drawActions(ctx, panel.kind === 'alert' ? {} : panel, this.acts);      // an alert's buttons sit inside it (the pages part draws them)
    drawBulk(ctx, panel, this.bulk);
    this.notices.set(panel.notices);
    this.computeStrip(panel);
    this.phoneAll(panel);
    if (ctx.linked) { try { ctx.linked.panel(this, panel); } catch (e) { ctx.emit('error', { code: 'panel.linked', panel: this.id, error: e, message: (e && e.message) || 'the linked painter failed' }); } }
    if (panel.compute && typeof panel.compute.state === 'string') { el.setAttribute('data-compute', panel.compute.state); } else { el.removeAttribute('data-compute'); }
    if (panel.span && Number.isInteger(panel.span)) { el.style.setProperty('--dv-span', String(Math.max(1, Math.min(12, panel.span)))); } else { el.style.removeProperty('--dv-span'); }
    if (panel.height && Number.isInteger(panel.height)) { el.style.setProperty('--dv-rows', String(Math.max(1, Math.min(48, panel.height)))); } else { el.style.removeProperty('--dv-rows'); }
    if (same && this.instance && typeof this.instance.update === 'function') {
      try { this.instance.update(panel); return; } catch (e) { this.failed(e); return; }
    }
    if (follows) { return; }
    this.clearBody();
    const m = ctx.messages;
    if (state === 'error') {
      this.body.appendChild(stateBlock(doc, 'error', { text: say(m, 'noData'), detail: say(m, 'errorShape') }));
      this.body.firstChild.title = panel.error;
      this.body.firstChild.appendChild(h(doc, 'span', { cls: 'drishti-state-detail', text: panel.error }));      // the producer's own words, after the server-drawn ones
    } else if (state === 'denied') {
      const why = String(panel.denied), b = stateBlock(doc, 'empty', { text: why.charAt(0).toUpperCase() + why.slice(1) });
      b.setAttribute('data-state', 'denied');
      b.appendChild(doc.createTextNode(' '));
      b.appendChild(h(doc, 'span', { cls: 'dv-denied-why', text: say(m, deniedKey(panel.denied)) }));      // why, in words, by the reason
      this.body.appendChild(b);
    } else if (state === 'waiting') {
      this.body.appendChild(stateBlock(doc, 'empty', { text: panel.wire.waits }));
    } else if (state === 'computing' || state === 'failed') {
      // the strip above says it all (the macro draws nothing else): no second block
    } else if (state === 'phone') {
      ctx.part('makers').then((M) => { if (this.panel === panel && !this.body.firstChild) { this.body.appendChild(M.phoneBody(ctx, panel)); } }).catch((err) => { this.body.appendChild(stateBlock(doc, 'error', { text: say(ctx.messages, 'partFailed', { reason: (err && err.message) || 'unknown' }) })); });      // the glance is drawn by the makers part
    } else if (state === 'lazy') {
      this.body.appendChild(stateBlock(doc, 'loading', { text: say(m, 'loading') }));
      if (ctx.lazy) { ctx.lazy(this.id, el); }
    } else if (state === 'empty') {
      const words = panel.kind === 'links' ? say(m, 'noLinks') : (panel.data && typeof panel.data.emptyLabel === 'string' && panel.data.emptyLabel ? panel.data.emptyLabel : say(m, 'noData'));
      this.body.appendChild(stateBlock(doc, 'empty', { text: words }));
    } else if (state === 'unknown-kind') {
      const b = stateBlock(doc, 'empty', { text: say(m, 'notDrawn', { kind: panel.kind }) });
      b.setAttribute('data-state', 'unknown-kind');
      this.body.appendChild(b);
    } else {
      this.paintKind(panel);
    }
  }

  /**
   * The strip of a computed source (compute.state, never a blank panel): computing with a bar and the percent when progress gives
   * done and of, stale with its message, failed or refused with the connector, the reason and the request; "showing the last result"
   * when the last result is drawn under it. Words only: the percent is the server's done over of, shown as given.
   * @param {Object} panel
   * @returns {void}
   */
  computeStrip(panel) {
    const c = panel.compute, strip = this.strip, st = c && typeof c === 'object' ? c.state : null;
    if (st !== 'computing' && st !== 'stale' && st !== 'failed' && st !== 'refused') { while (strip.firstChild) { strip.removeChild(strip.firstChild); } strip.className = 'dv-cmp'; strip.hidden = true; strip.removeAttribute('role'); return; }
    strip.hidden = false;
    this.ctx.part('makers').then((M) => { if (this.panel === panel) { M.computeStrip(this.ctx, strip, panel); } }).catch((err) => { strip.textContent = say(this.ctx.messages, 'partFailed', { reason: (err && err.message) || 'unknown' }); });      // the strip's words are the makers part's
  }

  /**
   * The Show all button of a compact panel on a phone: it asks the host (event "phone-all": {panel}) to fetch the whole panel.
   * @param {Object} panel
   * @returns {void}
   */
  phoneAll(panel) {
    const ph = panel.phone && typeof panel.phone === 'object' ? panel.phone : null, ctx = this.ctx, m = ctx.messages;
    if (!ph || ph.compact !== true) { if (this.all) { this.all.remove(); this.all = null; } return; }
    const unit = { chart: 'allChart', map: 'allMap' }[ph.unit];
    const text = unit ? say(m, unit) : ph.unit === 'tabs' && ph.total ? say(m, 'allTabs', { count: ph.total }) : Number.isInteger(ph.total) && Number.isInteger(ph.shown) && ph.total > ph.shown ? say(m, 'allCount', { count: ph.total }) : say(m, 'showAll');
    if (!this.all) {
      this.all = h(ctx.doc, 'button', { cls: 'dv-btn dv-phone-all', attrs: { type: 'button' }, on: { click: () => ctx.emit('phone-all', { panel: this.id }) } });
      this.element.appendChild(this.all);
    }
    this.all.textContent = text;
    this.all.setAttribute('aria-label', say(m, 'showAllOf', { title: panel.title || this.id }));
  }

  /** @private the tags of the title line: help, code, key, inferred, stale. */
  headTags(panel) {
    const doc = this.ctx.doc, m = this.ctx.messages, t = this.tags;
    while (t.firstChild) { t.removeChild(t.firstChild); }
    const hp = this.ctx.helpHref(panel), name = String(panel.title || this.id);
    if (hp) { t.appendChild(h(doc, 'a', { cls: 'dv-help', text: '?', attrs: { href: hp, 'aria-label': say(m, 'panelHelp', { title: name }), title: say(m, 'panelHelp', { title: name }) } })); }
    if (panel.code) { t.appendChild(h(doc, 'span', { cls: 'dv-code', text: String(panel.code) })); }
    if (panel.code && panel.key) { t.appendChild(h(doc, 'span', { cls: 'dv-sep', text: '·', attrs: { 'aria-hidden': 'true' } })); }      // "CRV · F4"
    if (panel.key) { t.appendChild(h(doc, 'kbd', { cls: 'dv-key', text: String(panel.key) })); }
    if (panel.inferred === true) { t.appendChild(h(doc, 'span', { cls: 'dv-tag', text: say(m, 'inferred'), attrs: { title: panel.explanation || null } })); }
    const stale = panel.provenance && panel.provenance.stale === true;
    if (stale) {
      const hint = panel.provenance ? [panel.provenance.source, panel.provenance.fetchedAt].filter(Boolean).join(' · ') : '';
      t.appendChild(h(doc, 'span', { cls: 'dv-chip dv-t-warn', text: say(m, 'stalePanel'), attrs: { title: hint || null } }));
    }
    this.element.classList.toggle('dv-stale', !!stale);
    this.feedChip(panel);
  }

  /** @private the feed chip of the panel (see feedChipOf), appended to the tags. */
  feedChip(panel) {
    const c = feedChipOf(this.ctx, panel);
    if (c) { this.tags.appendChild(h(this.ctx.doc, 'span', { cls: 'dv-chip dv-feed dv-feed-' + c.state + ' ' + c.tone, text: c.text, attrs: { title: c.title || null } })); }
  }

  /** @private draws the panel's kind into the body; a kind that throws shows the error state. */
  paintKind(panel) {
    const def = kindOf(panel.kind);
    try {
      this.instance = def.paint(this.body, panel, this.ctx) || null;
    } catch (e) {
      this.failed(e);
    }
  }

  /** @private the error state of the body, and the error event. */
  failed(e) {
    this.clearBody();
    this.element.setAttribute('data-state', 'error');
    this.body.appendChild(showState(this.ctx.doc.createElement('div'), 'error', { text: say(this.ctx.messages, 'painterFailed') }));
    this.ctx.emit('error', { code: 'panel.paint', panel: this.id, error: e });
  }

  /** @private disposes the kind's drawing and empties the body. */
  clearBody() {
    if (this.instance && typeof this.instance.dispose === 'function') { try { this.instance.dispose(); } catch (e) { /* a kind's dispose never stops the others */ } }
    this.instance = null;
    while (this.body.firstChild) { this.body.removeChild(this.body.firstChild); }
  }

  /**
   * Disposes the kind's drawing; the frame leaves the page with its container.
   * @returns {void}
   */
  dispose() {
    this.clearBody();
    if (this.ctx.linked && typeof this.ctx.linked.gone === 'function') { try { this.ctx.linked.gone(this.id); } catch (e) { this.ctx.emit('error', { code: 'panel.linked', panel: this.id, error: e, message: (e && e.message) || 'the linked painter failed' }); } }
  }
}

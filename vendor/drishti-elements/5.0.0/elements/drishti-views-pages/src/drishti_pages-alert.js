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
/* The alert of contract 1.5 (a panel of kind alert, and ViewModel.pageState drawn in place of the body): a state in words with the tone the compiler chose, an icon
   beside the words (the author's, else one by tone, so the colour is never the whole signal), a heading, the text, the host's code as written, a hint and links. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { say, toneClass, drawActions } from '../../drishti-views-core/src/drishti_index.js';
import { icon } from './drishti_pages-icons.js';
import { routeLink } from './drishti_pages-links.js';

const TONE_ICON = { bad: 'alert-circle', warn: 'alert-triangle', accent: 'info', muted: 'clock', ok: 'check-circle' };

/**
 * An alert drawn from an Alert record.
 * @param {Object} ctx the painter's context
 * @param {Object} a the Alert ({is, tone, heading?, text, code?, hint?, icon?, links?})
 * @param {boolean} [page=false] a whole-page state: always announced as an alert
 * @param {Object} [panel] the panel of kind alert: its actions are drawn inside
 * @returns {HTMLElement}
 */
export function alertEl(ctx, a, page, panel) {
  const doc = ctx.doc, tone = typeof a.tone === 'string' ? a.tone : 'muted';
  const loud = page === true || tone === 'bad' || tone === 'warn';
  const slot = h(doc, 'span', { cls: 'dv-ic dv-alert-ic', attrs: { 'aria-hidden': 'true' } });
  icon(slot, typeof a.icon === 'string' && a.icon ? a.icon : TONE_ICON[tone] || 'info', ctx);
  const words = h(doc, 'div', { cls: 'dv-alert-w' });
  if (a.heading) { words.appendChild(h(doc, 'p', { cls: 'dv-alert-h', text: String(a.heading) })); }
  words.appendChild(h(doc, 'p', { cls: 'dv-alert-t', text: String(a.text === undefined || a.text === null ? '' : a.text) }));
  if (a.hint) { words.appendChild(h(doc, 'p', { cls: 'dv-alert-hint', text: String(a.hint) })); }
  if (a.code) { words.appendChild(h(doc, 'p', { cls: 'dv-alert-code' }, [h(doc, 'code', { text: String(a.code), attrs: { title: say(ctx.messages, 'alertCode', { code: a.code }) } })])); }
  const links = (Array.isArray(a.links) ? a.links : []).filter((l) => l && typeof l === 'object' && l.link && typeof l.link === 'object');
  if (links.length) {
    words.appendChild(h(doc, 'ul', { cls: 'dv-alert-links', attrs: { 'aria-label': say(ctx.messages, 'alertLinks') } },
      links.map((l) => h(doc, 'li', {}, [routeLink(ctx, l.link, String(l.label === null || l.label === undefined ? '' : l.label))]))));
  }
  if (panel && Array.isArray(panel.actions) && panel.actions.length) {      // a panel's actions are the alert's own buttons (Ask, Print), in its words
    words.appendChild(doc.createTextNode(' '));       // the words and the buttons read apart in the status text ("... yet. Ask"), as a screen reader and a text extract take them
    const bar = h(doc, 'p', { cls: 'dv-alert-acts' });
    drawActions(ctx, panel, bar);
    words.appendChild(bar);
  }
  return h(doc, 'div', { cls: 'dv-alert ' + toneClass(tone), attrs: { role: loud ? 'alert' : 'status', 'data-is': String(a.is), 'data-tone': tone } }, [slot, words]);
}

/**
 * The banners above a view whose provenance says part of it did not answer (``partial``, with ``missing``: the servers that did not) or that its source is behind (``stale``, with
 * ``source``, ``updatedAt``, ``staleAfter``): each a line in words, announced as an alert, never a silently smaller or older page.
 * @param {Object} ctx the painter's context
 * @param {Object} p the view's Provenance
 * @returns {HTMLElement[]}
 */
export function bannerEls(ctx, p) {
  const doc = ctx.doc, m = ctx.messages, out = [], row = (icon_, kids) => {
    const slot = h(doc, 'span', { cls: 'dv-ic dv-alert-ic', attrs: { 'aria-hidden': 'true' } });
    icon(slot, icon_, ctx);
    return h(doc, 'div', { cls: 'dv-banner dv-t-warn', attrs: { role: 'alert' } }, [slot, h(doc, 'p', { cls: 'dv-alert-t' }, kids)]);
  };
  if (p.partial === true) {
    const list = (Array.isArray(p.missing) ? p.missing : []).filter((x) => typeof x === 'string');
    out.push(row('alert-triangle', [h(doc, 'strong', { text: say(m, 'partialBanner') }), say(m, 'partialDetail', { missing: list.length ? ' (' + list.join('; ') + ')' : '' })]));
  }
  if (p.stale === true) {
    const within = typeof p.staleAfter === 'string' && p.staleAfter ? p.staleAfter.replace('PT', '').toLowerCase() : '';
    out.push(row('clock', [h(doc, 'strong', { text: String(p.source || '') }), say(m, 'staleBehind'), h(doc, 'span', { cls: 'dv-mono', text: String(p.updatedAt || '') }), (within ? say(m, 'staleWithin', { within: within }) : '') + say(m, 'staleEnd')]));
  }
  return out;
}

/** The painter of the kind alert. */
export function alertKind(body, panel, ctx) {
  const el = alertEl(ctx, panel.data || {}, false, panel);
  body.appendChild(el);
  el.setAttribute('data-drawn', '');
  return { dispose() { el.remove(); } };
}

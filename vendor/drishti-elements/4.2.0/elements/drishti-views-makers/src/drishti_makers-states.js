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
/* The glance and the strip of a panel's states (the makers part): the phone tier (a sparkline with its last value and change, or a short list) and a
   computed source's strip (computing with a bar, stale, failed, refused). Loaded the first time a panel is in one of those states. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { say, toneClass } from '../../drishti-views-core/src/drishti_index.js';

/** The phone tier of a panel: a sparkline with its last value and change (phone.spark), or a short list (phone.list). The server computed every figure. */
export function phoneBody(ctx, panel) {
  const doc = ctx.doc, ph = panel.phone, sp = ph.spark;
  if (!sp) {
    return h(doc, 'ol', { cls: 'dv-ph-list' }, (Array.isArray(ph.list) ? ph.list : []).map((i) => h(doc, 'li', {}, [h(doc, 'span', { cls: 'dv-mono', text: String(i && i.label !== undefined ? i.label : '') }), h(doc, 'span', { cls: 'dv-mono', text: String(i && i.text !== undefined ? i.text : '') })])));
  }
  const NS = 'http://www.w3.org/2000/svg', lines = Array.isArray(sp.lines) ? sp.lines : [];
  const svg = doc.createElementNS(NS, 'svg');
  svg.setAttribute('viewBox', '0 0 ' + (Number(sp.w) || 100) + ' ' + (Number(sp.h) || 24));
  svg.setAttribute('preserveAspectRatio', 'none');
  svg.setAttribute('aria-hidden', 'true');
  svg.setAttribute('class', 'dv-ph-svg');
  lines.forEach((l) => { const pl = doc.createElementNS(NS, 'polyline'); pl.setAttribute('class', 'dv-ph-line' + (l && l.second ? ' dv-ph-line2' : '')); pl.setAttribute('points', String(l && l.points || '')); svg.appendChild(pl); });
  const figs = lines.map((l) => h(doc, 'span', {}, [l && l.label ? h(doc, 'span', { cls: 'dv-ph-lab', text: String(l.label) + ' ' }) : null, h(doc, 'b', { cls: 'dv-mono', text: String(l && l.last !== undefined ? l.last : '') }),
    l && l.change ? h(doc, 'span', { cls: 'dv-mono ' + toneClass(l.tone), text: ' ' + l.change }) : null]));
  const name = (panel.title || panel.id) + ': ' + lines.map((l) => (l && l.label ? l.label + ' ' : '') + (l && l.last !== undefined ? l.last : '') + (l && l.change ? ', ' + l.change : '')).join('; ');
  return h(doc, 'div', { cls: 'dv-ph-spark', attrs: { role: 'img', 'aria-label': name } }, [svg, h(doc, 'span', { cls: 'dv-ph-fig' }, figs), sp.x0 ? h(doc, 'span', { cls: 'dv-ph-x dv-mono', text: sp.x0 + ' – ' + sp.x1 }) : null]);
}

/**
 * Draws the strip of a computed source (compute.state, never a blank panel): computing with a bar and the percent when progress gives
 * done and of, stale with its message, failed or refused with the connector, the reason and the request; "showing the last result"
 * when the last result is drawn under it. Words only: the percent is the server's done over of, shown as given.
 * @param {Object} ctx the painter's context
 * @param {HTMLElement} strip the panel's strip element
 * @param {Object} panel
 * @returns {void}
 */
export function computeStrip(ctx, strip, panel) {
  const doc = ctx.doc, m = ctx.messages, c = panel.compute;
  const st = c && typeof c === 'object' ? c.state : null;
  while (strip.firstChild) { strip.removeChild(strip.firstChild); }
  strip.className = 'dv-cmp';
  if (st !== 'computing' && st !== 'stale' && st !== 'failed' && st !== 'refused') { strip.hidden = true; strip.removeAttribute('role'); return; }
  const conn = typeof c.connector === 'string' ? c.connector : '', msg = typeof c.message === 'string' && c.message ? c.message : '';
  const last = c.hasResult === true && !!panel.data, pr = c.progress && typeof c.progress === 'object' ? c.progress : null;
  const pct = pr && typeof pr.done === 'number' && typeof pr.of === 'number' && pr.of > 0 ? Math.round(pr.done / pr.of * 100) : null;
  let text;
  if (st === 'computing') {
    const bar = h(doc, 'span', { cls: 'dv-cmp-bar', attrs: { 'aria-hidden': 'true' } }, [h(doc, 'span', { cls: 'dv-cmp-fill' })]);
    bar.firstChild.style.setProperty('width', (pct === null ? 0 : Math.max(0, Math.min(100, pct))) + '%');
    strip.appendChild(bar);
    text = [pct === null ? say(m, 'computing').replace(/…$/, '') : say(m, 'computingAt', { pct: pct }), conn].filter(Boolean).join(' · ');
    strip.setAttribute('role', 'status');
  } else if (st === 'stale') {
    text = say(m, 'staleStrip', { message: msg || say(m, 'staleDefault', { connector: conn }) });
    strip.setAttribute('role', 'status');
  } else {
    const why = msg || say(m, 'noReason');
    text = st === 'failed' ? say(m, 'failedBy', { connector: conn, message: why }) : say(m, 'notComputed', { message: why });
    if (st === 'failed' && c.requestId) { text += ' ' + say(m, 'requestOf', { id: c.requestId }); }
    strip.setAttribute('role', 'alert');
  }
  if (last && st !== 'stale') { text += ' · ' + say(m, 'lastResult'); }
  strip.classList.add('dv-cmp-' + st);
  strip.appendChild(h(doc, 'span', { cls: 'dv-cmp-t', text: text }));
  strip.hidden = false;
}

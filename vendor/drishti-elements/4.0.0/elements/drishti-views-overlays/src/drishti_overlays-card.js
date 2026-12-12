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
/* The card of a mark (a tooltip page, contract 1.6 key `tooltip`): one overlay for every screen. On a phone (a viewport of 640 px or less, or `sheet: true`) a bottom
   sheet over a scrim; on a wide screen a card anchored to the mark. Opened by a tap or Enter on a mark, never by hovering alone. Its body is the panels of the tooltip
   page the host asked its server for (every figure is the server's; this part computes nothing), drawn in frames as an overlay's panels are. Buttons: Drill through
   (when the mark's panel has `drill-to`; runs the host effect `analytic.goto-page` carrying the field), Filter page (only when the host gives `onFilter`: the
   panel's `interacts` already does it) and Close. Escape and, anchored, a press outside close it; focus goes in and comes back to the mark. One card at a time. */
import { h, buttonEl, isObject } from '../../drishti-kernel/src/drishti_index.js';
import { say } from '../../drishti-views-core/src/drishti_index.js';

import { asList as list } from '../../drishti-kernel/src/drishti_index.js';
import { TABBABLE } from './drishti_overlays-manager.js';

const NARROW = 640;
const GAP = 8;

/**
 * Opens the card of a mark.
 * @param {Object} handle the ViewHandle
 * @param {{id?: string, title: string, mark?: {field?: string, value?: *, label?: string}, anchor?: (HTMLElement|{x: number, y: number, width?: number, height?: number}), sheet?: boolean,
 *   ask?: function(): Promise<{panels: Object[], title?: string}>, panels?: Object[], drill?: {page: string, field?: string}, onFilter?: function(): *, onAction?: function(Object): *}} spec
 * @returns {Promise<{el: HTMLElement, close: function(string=): void}>}
 */
export function markCard(handle, spec) {
  const ctx = handle.ctx, doc = ctx.doc, view = doc.defaultView || window, mark = isObject(spec.mark) ? spec.mark : {};
  if (handle.openMark) { handle.openMark.close('replaced'); }
  const sheet = spec.sheet === true || (spec.sheet !== false && view.innerWidth <= NARROW);
  const hid = ctx.uid('card-t'), before = handle.ovl ? handle.ovl.focused() : (spec.anchor && spec.anchor.focus ? spec.anchor : null);
  const title = h(doc, 'h2', { cls: 'dv-card-title', text: String(spec.title || ''), attrs: { id: hid } });
  const sub = mark.label !== undefined || mark.value !== undefined ? h(doc, 'p', { cls: 'dv-card-mark', text: (mark.field ? mark.field + ': ' : '') + String(mark.label !== undefined ? mark.label : mark.value) }) : null;
  const body = h(doc, 'div', { cls: 'dv-card-body', attrs: { 'aria-busy': 'true' } });
  const row = h(doc, 'div', { cls: 'dv-card-actions' });
  const el = h(doc, 'div', { cls: 'dv-card ' + (sheet ? 'dv-card-sheet' : 'dv-card-anchored'), attrs: { role: 'dialog', 'aria-modal': sheet ? 'true' : 'false', 'aria-labelledby': hid, 'data-card': String(spec.id || ''),
    'data-mark': mark.value === undefined ? null : String(mark.value), tabindex: '-1' } }, [title, sub, body, row]);
  const scrim = sheet ? h(doc, 'div', { cls: 'dv-card-scrim', on: { click: () => close('dismiss') } }) : null;
  const frames = new Map();
  let closed = false;
  const act = (id, extra) => {
    const done = Object.assign({ id: id, card: String(spec.id || ''), mark: mark }, extra || {});
    handle.emit('card', done);
    if (typeof spec.onAction === 'function') { try { spec.onAction(done); } catch (e) { handle.emit('error', { code: 'view.card', error: e }); } }
  };
  const button = (id, label, primary, run) => buttonEl(doc, { cls: 'dv-btn dv-card-btn' + (primary ? ' dv-card-primary' : ''), text: label, attrs: { 'data-card-action': id },
    on: { click: () => { close(id); run(); } } });
  if (isObject(spec.drill) && spec.drill.page) {
    row.appendChild(button('drill', say(ctx.messages, 'cardDrill'), true, () => {
      const d = { page: String(spec.drill.page), field: spec.drill.field || mark.field || null, value: mark.value === undefined ? null : mark.value };
      act('drill', d);
      handle.runHost('analytic.goto-page', d, { panel: null, trigger: 'card' });
    }));
  }
  if (typeof spec.onFilter === 'function') { row.appendChild(button('filter', say(ctx.messages, 'cardFilter'), false, () => { act('filter'); spec.onFilter(mark); })); }
  row.appendChild(button('close', say(ctx.messages, 'cardClose'), false, () => {}));

  function place() {
    if (sheet) { return; }
    const a = spec.anchor, r = a && a.getBoundingClientRect ? a.getBoundingClientRect() : { left: (a && a.x) || 0, top: (a && a.y) || 0, width: (a && a.width) || 0, height: (a && a.height) || 0 };
    const w = el.offsetWidth || 320, hh = el.offsetHeight || 200, vw = view.innerWidth, vh = view.innerHeight;
    let x = r.left + r.width + GAP, y = r.top;
    if (x + w > vw - GAP) { x = r.left - w - GAP; }                          // no room to the right: to the left of the mark
    if (x < GAP) { x = Math.max(GAP, Math.min(r.left, vw - w - GAP)); y = r.top + r.height + GAP; }   // neither: under the mark
    y = Math.max(GAP, Math.min(y, vh - hh - GAP));
    el.style.left = Math.round(x) + 'px';
    el.style.top = Math.round(y) + 'px';
  }

  const away = (e) => { if (!el.contains(e.target) && !(spec.anchor && spec.anchor.contains && spec.anchor.contains(e.target))) { close('dismiss'); } };
  const keys = (e) => {
    if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close('dismiss'); return; }
    if (e.key !== 'Tab' || !sheet) { return; }
    const all = Array.from(el.querySelectorAll(TABBABLE)).filter((x) => x.getClientRects().length);
    if (!all.length) { e.preventDefault(); el.focus(); return; }
    const root = el.getRootNode(), now = root && root.activeElement, first = all[0], last = all[all.length - 1];
    if (e.shiftKey && (now === first || now === el)) { e.preventDefault(); last.focus(); } else if (!e.shiftKey && now === last) { e.preventDefault(); first.focus(); }
  };
  const layer = handle.ovl.root();
  function close(by) {
    if (closed) { return; }
    closed = true;
    if (handle.openMark === api) { handle.openMark = null; }
    doc.removeEventListener('pointerdown', away, true);
    doc.removeEventListener('keydown', keys, true);
    frames.forEach((f) => { f.dispose(); });
    frames.clear();
    el.remove();
    if (scrim) { scrim.remove(); }
    if (before && before.focus && before.isConnected !== false) { before.focus(); }
    handle.emit('card', { id: 'closed', card: String(spec.id || ''), by: by || 'close', mark: mark });
  }
  const api = { el: el, close: close };
  handle.openMark = api;
  if (scrim) { layer.appendChild(scrim); }
  layer.appendChild(el);
  place();
  doc.addEventListener('keydown', keys, true);
  if (!sheet) { setTimeout(() => { if (!closed) { doc.addEventListener('pointerdown', away, true); } }, 0); }
  const first = row.querySelector('button');
  (first || el).focus();
  const draw = (got) => {
    if (closed) { return; }
    if (isObject(got) && typeof got.title === 'string' && got.title) { title.textContent = got.title; }
    list(isObject(got) ? got.panels : got).filter(isObject).forEach((p) => {
      const f = ctx.frame(ctx, p);
      frames.set(String(p.id), f);
      body.appendChild(f.element);
    });
    body.removeAttribute('aria-busy');
    place();
  };
  const asked = typeof spec.ask === 'function' ? Promise.resolve().then(() => spec.ask(mark)) : Promise.resolve({ panels: spec.panels });
  return asked.then((got) => { draw(got); return api; }, (e) => {
    handle.emit('error', { code: 'view.card', error: e });
    body.textContent = say(ctx.messages, 'cardFailed');
    body.removeAttribute('aria-busy');
    place();
    return api;
  });
}

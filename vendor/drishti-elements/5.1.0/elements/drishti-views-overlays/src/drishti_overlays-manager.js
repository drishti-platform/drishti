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
/* The overlays of a view (contract 1.5, ViewModel.overlays): a dialog or a drawer is a modal <dialog> inside the view's own root (the page behind it is inert, Tab
   stays inside, Escape closes it when `dismiss` allows), named by its title (role dialog, aria-modal), its first field focused once drawn and focus given back to what
   had it when it closes. Whether one is open is this object's fact, never the ViewModel's. The panels of an overlay are written without data: the host binds them
   (handle.options.overlay) each time it opens and again after the state changed. At most two are open, the second over the first; opening a third closes the top one. */
import { h, buttonEl, isObject } from '../../drishti-kernel/src/drishti_index.js';
import { say, iconInto } from '../../drishti-views-core/src/drishti_index.js';
import { OVERLAY_WORDS } from './drishti_overlays-words.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

void OVERLAY_WORDS;
const FIELD = 'input:not([type="hidden"]):not([disabled]), select:not([disabled]), textarea:not([disabled]), .CodeMirror textarea, [contenteditable="true"]';

export const TABBABLE = 'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

/** The most overlays open at once. */
export const MAX_OPEN = 2;

/** The overlays of one ViewHandle. */
export class OverlayManager {
  /**
   * @param {Object} handle the ViewHandle
   */
  constructor(handle) {
    this.h = handle;
    this.stack = [];                  // the open ones, the one on top last: {id, el, box, title, frames, before, ov}
    this.layer = null;
    this.tray = null;
    this.serial = 0;
  }

  /** @returns {string[]} the ids open now, the first opened first */
  ids() { return this.stack.map((e) => e.id); }

  /**
   * The frame of a panel an open overlay draws.
   * @param {string} id the panel's id
   * @returns {?Object}
   */
  frame(id) {
    for (const e of this.stack) { const f = e.frames.get(String(id)); if (f) { return f; } }
    return null;
  }

  /** @private the OverlayView the ViewModel holds */
  find(id) { return list(this.h.vm && this.h.vm.overlays).find((o) => o && String(o.id) === String(id)) || null; }

  /** The element the overlays and the notices live in, beside the view's root (a bind that draws the whole view again leaves it alone). @returns {HTMLElement} */
  root() {
    if (!this.layer) {
      const doc = this.h.ctx.doc;
      this.layer = h(doc, 'div', { cls: 'dv-ov-layer' });
      this.h.host.appendChild(this.layer);
    }
    return this.layer;
  }

  /**
   * The panels the host binds for an overlay (its options.overlay), else the ones the ViewModel holds.
   * @private
   * @param {Object} ov the OverlayView
   * @returns {Promise<{panels: Object[], title: ?string, failed: boolean}>}
   */
  async bound(ov) {
    const hook = this.h.options.overlay, held = list(ov.panels).filter(isObject);
    if (typeof hook !== 'function') { return { panels: held, title: null, failed: false }; }
    const state = this.h.state.request(), params = {};
    Object.keys(state).forEach((k) => { params['state.' + k] = state[k]; });
    let got;
    try { got = await hook(String(ov.id), { state: state, params: params }); } catch (e) { this.h.emit('error', { code: 'view.overlay', overlay: String(ov.id), error: e }); return { panels: [], title: null, failed: true }; }
    if (isObject(got) && Array.isArray(got.overlays)) { got = got.overlays.find((o) => o && String(o.id) === String(ov.id)) || null; }
    const panels = Array.isArray(got) ? got : isObject(got) && Array.isArray(got.panels) ? got.panels : held;
    return { panels: panels.filter(isObject), title: isObject(got) && typeof got.title === 'string' ? got.title : null, failed: false };
  }

  /**
   * Opens an overlay (already open: drawn again from the host's answer).
   * @param {string} id
   * @returns {Promise<boolean>} whether it is open
   */
  async open(id) {
    const ov = this.find(id), h0 = this.h;
    if (!ov) {
      const have = list(h0.vm && h0.vm.overlays).map((o) => o.id);
      h0.emit('error', { code: 'view.overlay', overlay: String(id), error: new Error("the view has no overlay '" + id + "'" + (have.length ? ' (it has ' + have.join(', ') + ')' : '')) });
      return false;
    }
    const was = this.stack.find((e) => e.id === String(ov.id));
    if (was) { await this.redraw(was); return true; }
    while (this.stack.length >= MAX_OPEN) { await this.close(this.stack[this.stack.length - 1].id, 'replaced'); }
    const ctx = h0.ctx, doc = ctx.doc, n = ++this.serial, hid = ctx.uid('ov-' + n + '-t');
    const drawer = ov.kind === 'drawer', size = ['s', 'm', 'l'].indexOf(ov.size) >= 0 ? ov.size : 'm', side = ov.side === 'left' ? 'left' : 'right', dismiss = ov.dismiss !== false;
    const title = h(doc, 'h2', { cls: 'dv-ov-title', text: String(ov.title), attrs: { id: hid } });
    const head = h(doc, 'header', { cls: 'dv-ov-head' }, [title]);
    const body = h(doc, 'div', { cls: 'dv-ov-body' });
    const box = h(doc, 'div', { cls: 'dv-ov-box', attrs: { tabindex: '-1' } }, [head, body]);
    const el = h(doc, 'dialog', { cls: 'dv-ov dv-ov-' + (drawer ? 'drawer dv-ov-' + side : 'dialog dv-ov-' + size), attrs: { role: 'dialog', 'aria-modal': 'true', 'aria-labelledby': hid, 'data-overlay': String(ov.id), 'data-kind': drawer ? 'drawer' : 'dialog' } }, [box]);
    const entry = { id: String(ov.id), el: el, box: box, body: body, title: title, frames: new Map(), before: this.focused(), ov: ov, drawn: null };
    if (dismiss) {
      head.appendChild(buttonEl(doc, { cls: 'dv-btn dv-ov-x', attrs: { 'aria-label': say(ctx.messages, 'overlayClose'), 'data-ov-close': '' }, on: { click: () => this.close(entry.id, 'dismiss') } }, [iconSlot(ctx)]));
    }
    el.addEventListener('keydown', (e) => { if (e.key === 'Tab') { this.trap(e, entry); } });                 // Tab stays inside: the platform may hand it to the browser's own controls
    el.addEventListener('cancel', (e) => { if (!dismiss) { e.preventDefault(); } });                      // Escape: closed by the platform, unless the overlay says it may not be
    el.addEventListener('click', (e) => { if (e.target === el && dismiss) { this.close(entry.id, 'dismiss'); } });   // a click on the backdrop
    el.addEventListener('close', () => { if (this.stack.indexOf(entry) >= 0) { this.close(entry.id, 'dismiss'); } });     // the platform closed it (Escape)
    this.root().appendChild(el);
    this.stack.push(entry);
    el.showModal();
    box.focus();
    entry.drawn = h0.on('drawn', () => this.autofocus(entry));
    body.setAttribute('aria-busy', 'true');
    await this.redraw(entry);
    h0.emit('overlay', { overlay: entry.id, open: true, kind: drawer ? 'drawer' : 'dialog', open_overlays: this.ids() });
    const fx = list(ov.on && ov.on.open).filter(isObject);
    if (fx.length) { await h0.land(h0.state.run(fx), { panel: null, trigger: 'overlay-open', overlay: entry.id }, []); }
    return true;
  }

  /** @private the focused element of the view's root (inside a shadow root, the page's activeElement is the host) */
  focused() {
    const r = this.h.host.getRootNode ? this.h.host.getRootNode() : null, a = (this.h.host.activeElement) || (r && r.activeElement) || this.h.ctx.doc.activeElement;
    return a && a.focus ? a : null;
  }

  /** @private Tab and Shift+Tab go round the focusable things of the overlay, never out of it */
  trap(e, entry) {
    const root = entry.el.getRootNode(), now = root && root.activeElement;
    const all = Array.from(entry.el.querySelectorAll(TABBABLE)).filter((x) => !x.closest('[hidden]') && x.getClientRects().length);
    if (!all.length) { e.preventDefault(); entry.box.focus(); return; }
    const first = all[0], last = all[all.length - 1], outside = !now || !entry.el.contains(now) || now === entry.box || now === entry.el;
    if (e.shiftKey && (now === first || outside)) { e.preventDefault(); last.focus(); } else if (!e.shiftKey && (now === last || outside)) { e.preventDefault(); first.focus(); }
  }

  /** @private the first field of an overlay takes the focus once drawn, while the focus is still on the box */
  autofocus(entry) {
    const root = entry.el.getRootNode(), now = root && root.activeElement;
    if (now && now !== entry.box && now !== entry.el && !(now.classList && now.classList.contains('dv-ov-x'))) { return; }
    const f = entry.body.querySelector(FIELD);
    if (f) { f.focus(); }
  }

  /**
   * Draws an open overlay's panels from the host's answer: a panel already drawn is drawn again in its frame, a new one gets a frame, one that is gone leaves.
   * @private
   * @param {Object} entry
   * @returns {Promise<void>}
   */
  async redraw(entry) {
    const ov = this.find(entry.id) || entry.ov, got = await this.bound(ov), ctx = this.h.ctx;
    if (this.stack.indexOf(entry) < 0) { return; }
    entry.ov = ov;
    const t = got.title !== null ? got.title : String(ov.title);
    if (entry.title.textContent !== t) { entry.title.textContent = t; }
    if (got.failed) {
      entry.body.textContent = say(ctx.messages, 'overlayFailed');
      entry.body.removeAttribute('aria-busy');
      return;
    }
    const keep = new Set(got.panels.map((p) => String(p.id)));
    entry.frames.forEach((f, id) => { if (!keep.has(id)) { f.dispose(); f.element.remove(); entry.frames.delete(id); } });
    got.panels.forEach((p) => {
      const id = String(p.id), have = entry.frames.get(id);
      if (have) { have.draw(p); return; }
      const f = ctx.frame(ctx, p);
      entry.frames.set(id, f);
      entry.body.appendChild(f.element);
    });
    entry.body.removeAttribute('aria-busy');
    this.autofocus(entry);
  }

  /**
   * The overlays open now drawn again from the host's answer (after a bind changed the state).
   * @returns {Promise<void>}
   */
  async refresh() { for (const e of this.stack.slice()) { await this.redraw(e); } }

  /**
   * Closes an overlay: the one named, else the one on top. Its close effects run after; focus goes back to what had it.
   * @param {?string} id null: the top one
   * @param {string} [by='effect'] effect, dismiss or replaced
   * @returns {Promise<boolean>} whether one was closed
   */
  async close(id, by) {
    const e = id === null || id === undefined ? this.stack[this.stack.length - 1] : this.stack.find((x) => x.id === String(id));
    if (!e) { return false; }
    this.stack.splice(this.stack.indexOf(e), 1);
    if (e.drawn) { e.drawn(); }
    if (e.el.open) { e.el.close(); }
    e.frames.forEach((f) => f.dispose());
    e.frames.clear();
    e.el.remove();
    const back = this.stack.length ? this.stack[this.stack.length - 1].box : e.before;
    if (back && back.focus && back.isConnected) { back.focus(); }
    this.h.emit('overlay', { overlay: e.id, open: false, by: by || 'effect', open_overlays: this.ids() });
    const fx = list(e.ov.on && e.ov.on.close).filter(isObject);
    if (fx.length) { await this.h.land(this.h.state.run(fx), { panel: null, trigger: 'overlay-close', overlay: e.id }, []); }
    return true;
  }

  /**
   * Shows a notice in the view's tray (a polite status line), above everything but an open overlay.
   * @param {HTMLElement} el
   * @returns {void}
   */
  notice(el) {
    if (!this.tray) {
      this.tray = h(this.h.ctx.doc, 'div', { cls: 'dv-answer-tray', attrs: { role: 'status', 'aria-live': 'polite' } });
      this.root().appendChild(this.tray);
    }
    while (this.tray.firstChild) { this.tray.removeChild(this.tray.firstChild); }
    this.tray.appendChild(el);
  }

  /** Closes every overlay and takes the layer out. @returns {void} */
  dispose() {
    this.stack.splice(0).forEach((e) => { if (e.drawn) { e.drawn(); } e.frames.forEach((f) => f.dispose()); });
    if (this.layer) { this.layer.remove(); this.layer = null; this.tray = null; }
  }
}

/** The close mark: a drawn cross, hidden from assistive technology (the button has its own name). */
function iconSlot(ctx) {
  const s = h(ctx.doc, 'span', { cls: 'dv-ic', attrs: { 'aria-hidden': 'true' } });
  iconInto(ctx, s, 'x');
  return s;
}

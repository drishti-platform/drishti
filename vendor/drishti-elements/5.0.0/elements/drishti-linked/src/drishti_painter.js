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
/* What a painter takes from drishti-linked (S2: also the brush of each panel, its badge and "re-asking..." state, and the page's chip strip). The host builds one linked painter from a coordinator and hands it to the view as options.linked; the views
   core calls it for each panel it draws and never imports this library. For each panel it (1) registers the panel with the coordinator, with its mapping
   as the ViewModel gives it (a panel whose view says nothing stays out: no fallback is passed, E8), and (2) draws the panel's marks (Set 3): the pills
   in the title line and the inline note under it, from the last answer's marks (marksOf) or the marks the view itself carries. */
import { marksOf } from './drishti_marks.js';
import { staticUrl, loaded, load, h, buttonEl, tx } from '../../drishti-kernel/src/drishti_index.js';
import { asOfWords, LIVE } from '../../drishti-values/src/drishti_index.js';
import { MarkPills, ROW_LISTING } from './drishti_mark-pills.js';

/** The sheet a view drawn inside a shadow root needs (the loader links it for a page that is not shadowed). */
export const SHEET = 'elements/drishti-linked/drishti_linked.css';
/** The two lazy parts, loaded only by a page that says `interact`: the library of each and its sheet. */
export const PARTS = Object.freeze({ brush: { lib: 'drishti-linked-brush', sheet: 'elements/drishti-linked-brush/drishti_linked-brush.css' }, chips: { lib: 'drishti-linked-chips', sheet: 'elements/drishti-linked-chips/drishti_linked-chips.css' } });

/**
 * A linked painter.
 * @param {{live: ?function(): void, parts: ?Object, coordinator: Object, views: ?function(Object): ?Object, ask: ?function(Object): ?function(Object): Promise<Object>, now: ?function(): number, announce: ?function(string): void, strip: ?(boolean|{host: ?Element, group: ?string}), labels: ?function(string): string, brush: ?boolean}} o
 *   strip: the chip strip: false for none, {host} for where it goes (default: the top of the panels' container; it exists only on a page whose panels say `interact`); labels(field): a field's label; brush: false turns the dragging and picking off;
 *   coordinator: a LinkCoordinator; views(panel): the panel's FrameView, when the host keeps one; ask(panel): the panel's request function (the server's figures)
 * @returns {{coordinator: Object, panel: function(Object, Object): void, gone: function(string): void, pills: function(string): ?Object, dispose: function(): void}}
 */
export function linkedPainter(o) {
  const co = o.coordinator, slots = new Map(), group = (o.strip && o.strip.group) || 'page', held = Object.assign({}, o.parts);
  let strip = null, asked = null;
  const have = (k) => held[k] || (held[k] = loaded(PARTS[k].lib) || null);
  /** Both parts, when a page needs them: the host's own (options.parts), one already on the page, or loaded now (the loader), then every slot is drawn again. */
  const wake = () => {
    if (asked || (have('brush') && have('chips'))) { return; }
    const names = Object.keys(PARTS).filter((k) => !have(k)).map((k) => PARTS[k].lib);
    asked = load(names).then(() => { asked = null; slots.forEach((s) => { if (s.last) { build(s); } }); }, (e) => { asked = null; if (typeof console !== 'undefined') { console.error('drishti-linked: ' + e.message); } });
  };
  const sheetIn = (frame, k) => {      // inside a shadow root a part has its own sheet too (the frame is drawn before it is in the page: look again once it is)
    Promise.resolve().then(() => {
      const root = frame.element.getRootNode ? frame.element.getRootNode() : null, a = 'data-drishti-linked-' + k;
      if (root && root.host && !root.querySelector('link[' + a + ']')) { const l = frame.element.ownerDocument.createElement('link'); l.rel = 'stylesheet'; l.href = staticUrl(PARTS[k].sheet); l.setAttribute(a, ''); root.appendChild(l); }
    });
  };
  const stripOf = (frame) => {
    if (strip || o.strip === false || !have('chips')) { return strip; }
    const ChipStrip = have('chips').ChipStrip;
    const host = o.strip && o.strip.host ? o.strip.host : null, doc = frame.element.ownerDocument;
    strip = new ChipStrip(doc, co, { group: group, labels: o.labels, announce: o.announce, host: host });
    if (!host) { const par = frame.element.parentNode; if (par) { par.insertBefore(strip.el, par.firstChild); } else { Promise.resolve().then(() => { const p = frame.element.parentNode; if (p && !strip.el.parentNode) { p.insertBefore(strip.el, p.firstChild); } }); } }
    return strip;
  };
  const slot = (frame, panel) => {
    let s = slots.get(frame.id);
    if (!s) {
      const doc = frame.element.ownerDocument;
      Promise.resolve().then(() => {          // the frame is drawn before it is in the page: look again once it is
        const root = frame.element.getRootNode ? frame.element.getRootNode() : null;
        if (root && root.host && !root.querySelector('link[data-drishti-linked]')) { const l = doc.createElement('link'); l.rel = 'stylesheet'; l.href = staticUrl(SHEET); l.setAttribute('data-drishti-linked', ''); root.appendChild(l); }      // inside a shadow root: its own sheet
      });
      s = { frame: frame, marks: new MarkPills(doc, { title: panel.title || frame.id, now: o.now, announce: o.announce }), carried: null, registered: false, im: null, brush: null, state: null };
      frame.head.insertBefore(s.marks.el, frame.acts);
      frame.head.parentNode.insertBefore(s.marks.note, frame.head.nextSibling);
      slots.set(frame.id, s);
    }
    return s;
  };
  /** The parts' share of a slot (the strip, the badge, the brush), as far as the parts are here. */
  const build = (s) => {
    const frame = s.frame, panel = s.last;
    if (!s.im || !s.im.joins) { return; }
    if (!have('chips') || !have('brush')) { wake(); }
    if (have('chips')) {
      sheetIn(frame, 'chips');
      if (!s.state) { stripOf(frame); s.state = new (have('chips').PanelState)(frame, co, { group: s.im.group, labels: o.labels, strip: () => strip }); }
    }
    if (have('brush') && o.brush !== false) {
      sheetIn(frame, 'brush');
      if (s.brush) { s.brush.update(panel, s.im); } else if (frame.body) { s.brush = new (have('brush').PanelBrush)(frame, panel, s.im, { coordinator: co, announce: o.announce, labels: o.labels }); }
    }
  };
  /** A panel whose table keeps no history, in the past: nothing is drawn (never today's rows), the reason stands in its place, with Back to live. */
  const liveOnly = (s, m) => {
    const on = !!(m && m.liveOnly) && !!s.frame.body, clock = co.clock;
    if (on && !s.lo) {
      const doc = s.frame.element.ownerDocument;
      s.lo = h(doc, 'div', { cls: 'dl-liveonly', attrs: { role: 'status', hidden: '' } }, [h(doc, 'b', { text: tx('Live only') }), h(doc, 'p', { cls: 'dl-lo-why' }),
        buttonEl(doc, { cls: 'dl-lo-live', text: tx('Back to live'), attrs: { type: 'button' }, on: { click: () => { if (o.live) { o.live(); } else if (clock) { clock.set(LIVE); } } } })]);
      s.frame.body.parentNode.insertBefore(s.lo, s.frame.body.nextSibling);
    }
    if (!s.lo) { return; }
    if (on) { s.lo.querySelector('.dl-lo-why').textContent = tx('This table keeps no history, so it cannot show {x}. Nothing is drawn rather than today\'s rows.', { x: (clock ? asOfWords(clock.value) : 'the past') }); }
    s.lo.hidden = !on; s.frame.body.hidden = on;
  };
  /** The re-asking state of a panel without a badge (the chips part draws its own): the old figure stays, dimmed, with aria-busy. */
  const busy = (s, on) => {
    if (s.state || !s.frame.body) { return; }
    s.frame.element.classList.toggle('dl-asking', on);
    if (on) { s.frame.body.setAttribute('aria-busy', 'true'); } else { s.frame.body.removeAttribute('aria-busy'); }
  };
  const draw = (s, m) => { liveOnly(s, m); s.marks.set(m, { rowListing: ROW_LISTING.indexOf(s.frame.panel && s.frame.panel.kind) >= 0, title: (s.frame.panel && s.frame.panel.title) || s.frame.id }); };
  let say = null;          // the page's clock change in progress: what it re-read, said once when everything has come back
  const off = co.onMarks((id, m) => { const s = slots.get(id); if (s) { draw(s, m); } if (say && m && m.liveOnly) { say.live.add(id); } });
  const offs = [off,
    co.clock ? co.clock.onChange((c) => { say = { at: c.value, read: new Set(), live: new Set() }; }) : () => {},
    co.onAsk((id, on) => { const s = slots.get(id); if (s) { busy(s, on); } }),
    co.onAnswered((id) => { if (say) { say.read.add(id); } }),
    co.onSettled(() => {
      const n = say; say = null;
      if (!n || !o.announce || !(n.read.size + n.live.size)) { return; }
      const pl = (k, w) => k + ' ' + w + (k === 1 ? '' : 's');
      o.announce((n.at === LIVE ? tx('Page live') : tx('Page as of ') + asOfWords(n.at)) + ': ' + pl(n.read.size, 'panel') + tx(' re-read') + (n.live.size ? ', ' + n.live.size + ' live only' : ''));
    }),
    co.onChange(() => slots.forEach((s) => { if (s.state) { s.state.refresh(); } })),
    co.onAsk((id, on) => { const s = slots.get(id); if (s && s.state) { s.state.asking(on); } }),
    co.onAnswered((id, a) => { const s = slots.get(id); if (s && s.state) { s.state.answered(a); if (s.brush) { s.brush.setHighlighted(Array.isArray(a.highlighted) ? a.highlighted : null); } } }),
    co.onSettled(() => slots.forEach((s) => { if (s.state) { s.state.release(); } }))];
  return {
    coordinator: co,
    /** the painter calls this each time it draws a panel */
    panel(frame, panel) {
      const s = slot(frame, panel);
      if (!s.registered) {
        s.registered = true;
        const im = co.register(panel, { view: o.views ? o.views(panel) : null, ask: o.ask ? o.ask(panel) : null });
        s.im = im;
      }
      s.last = panel;
      build(s);
      const given = marksOf({ stale: !!(panel.provenance && panel.provenance.stale) });       // the view's own word; every other mark comes from an answer
      draw(s, co.marksFor(frame.id) || given);
    },
    /** the painter calls this when a panel leaves the page */
    gone(id) { const s = slots.get(id); if (s) { if (s.lo) { s.lo.remove(); } s.marks.dispose(); if (s.brush) { s.brush.dispose(); } if (s.state) { s.state.dispose(); } slots.delete(id); } co.unregister(id); },
    /** the page's chip strip (null before a linked panel is drawn, or when the page has none) */
    strip() { return strip; },
    /** the brush of a panel (tests, the host) */
    brush(id) { const s = slots.get(id); return s && s.brush ? s.brush : null; },
    /** the pills of a panel (tests, the host) */
    pills(id) { const s = slots.get(id); return s ? s.marks : null; },
    dispose() { offs.forEach((f) => f()); Array.from(slots.keys()).forEach((id) => this.gone(id)); if (strip) { strip.dispose(); strip = null; } }
  };
}

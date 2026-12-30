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
/* A screen written while it is drawn: the streaming ops of a view's patches (drishti-views-spec's STREAM_OPS). The places of the panels that
   are coming are reserved first (skeleton: a box of the height the panel will have, so nothing below it moves when the panel arrives), a
   panel then takes its place (panel-add, panel-replace) with the height held until the stream is done, `done` ends it (places nobody filled
   are taken away, the busy mark is cleared, the view says so) and `error` says in words, in the place of the panel named (`place`) or at the end,
   what failed. Panels are the painter's own frames, so the links, the keys and the states of a streamed panel are those of a painted one,
   and a panel drawn again keeps its element, its focus and its place. Everything said goes in as text. */
import { STREAM_LIMITS, streamProblems } from '../../drishti-views-spec/src/drishti_index.js';

/** One view's stream. */
export class Streamer {
  /**
   * @param {Object} view the handle's internals: ctx (doc, frame), frames, vm, root, stats, emit(name, detail)
   */
  constructor(view) {
    this.view = view;
    this.places = new Map();
    this.held = [];
    this.box = null;
    this.ended = false;
    this.panels = 0;
  }

  /** @private the stream's place in the view, made with the first op */
  host() {
    if (!this.box) {
      const doc = this.view.ctx.doc, box = doc.createElement('div');
      box.className = 'dv-stream';
      box.setAttribute('aria-busy', 'true');
      this.view.root.appendChild(box);
      this.box = box;
    }
    return this.box;
  }

  /** @private says why an op was refused (an event, and a count) */
  refuse(p, problems) {
    const m = this.view.stats;
    m.refused = (m.refused || 0) + 1;
    this.view.emit('error', { code: 'view.stream', op: p && p.op, problems: problems });
    return false;
  }

  /** @private a place of a panel that is coming */
  place(x) {
    const doc = this.view.ctx.doc, el = doc.createElement('section');
    el.className = 'dv-panel dv-skeleton';
    el.setAttribute('data-panel', String(x.id));
    el.setAttribute('aria-hidden', 'true');
    if (x.height) { el.style.minHeight = x.height + 'px'; }
    if (x.title) { const t = doc.createElement('div'); t.className = 'dv-skeleton-title'; t.textContent = x.title; el.appendChild(t); }
    return el;
  }

  /**
   * Applies one streaming op.
   * @param {Object} p the patch
   * @returns {boolean} whether it did something
   */
  apply(p) {
    const v = this.view, L = STREAM_LIMITS;
    if (this.ended) { return false; }
    if (p.op !== 'done') { const bad = streamProblems(p); if (bad.length) { return this.refuse(p, bad); } }
    if (p.op === 'skeleton') {
      const fresh = p.panels.filter((x) => !v.frames.has(String(x.id)) && !this.places.has(String(x.id)));
      if (this.panels + fresh.length > L.maxPanels) { return this.refuse(p, ['the stream would pass ' + L.maxPanels + ' panels']); }
      fresh.forEach((x) => { const el = this.place(x); this.places.set(String(x.id), el); this.host().appendChild(el); this.panels++; });
      return fresh.length > 0;
    }
    if (p.op === 'panel-add' || p.op === 'panel-replace') {
      const id = String(p.panel.id), have = v.frames.get(id);
      if (p.datasets) { v.addDatasets(p.datasets); }                       // before the panel is drawn: a name the view has keeps its rows
      if (!Array.isArray(v.vm.panels)) { v.vm.panels = []; }
      if (have) {
        have.draw(p.panel);
        const i = v.vm.panels.findIndex((x) => x && String(x.id) === id);
        if (i >= 0) { v.vm.panels[i] = p.panel; } else { v.vm.panels.push(p.panel); }
        return true;
      }
      const reserved = this.places.get(id);
      if (!reserved && this.panels + 1 > L.maxPanels) { return this.refuse(p, ['the stream would pass ' + L.maxPanels + ' panels']); }
      const frame = v.ctx.frame(v.ctx, p.panel);
      v.frames.set(id, frame);
      v.vm.panels.push(p.panel);
      if (reserved) {
        if (reserved.style.minHeight) { frame.element.style.minHeight = reserved.style.minHeight; this.held.push(frame.element); }
        reserved.replaceWith(frame.element);
        this.places.delete(id);
      } else { this.host().appendChild(frame.element); this.panels++; }
      return true;
    }
    if (p.op === 'error') {
      const doc = v.ctx.doc, el = doc.createElement('div');
      el.className = 'dv-stream-error';
      el.setAttribute('role', 'alert');
      el.textContent = p.message;
      const id = p.place === undefined || p.place === null ? null : String(p.place), reserved = id === null ? null : this.places.get(id);
      if (reserved) { reserved.replaceWith(el); this.places.delete(id); } else { this.host().appendChild(el); }
      return true;
    }
    if (p.op === 'done') {
      const unfilled = this.places.size;
      this.places.forEach((el) => el.remove());
      this.places.clear();
      this.held.forEach((el) => { el.style.minHeight = ''; });
      this.held = [];
      if (this.box) { this.box.removeAttribute('aria-busy'); }
      this.ended = true;
      v.emit('stream', { done: true, panels: v.frames.size, unfilled: unfilled });
      return true;
    }
    return false;
  }
}

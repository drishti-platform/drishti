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
/* The drag layer bound to a painted view (Elements 5.3; ViewModel contract 1.13): every panel whose PanelView offers a move, a reorder, a
   drag or a drop is registered with the view's one DragLayer, its items found by the kind (a board's cards by data-id and its cells by
   data-column; any other kind's rows by data-dv-key, which its painter writes from the row key), and marked again each time the panel's
   body is drawn (a MutationObserver, once per frame). The layer's events go out through the view's own emit, so a page hears
   `elements-view:move`, `elements-view:reorder`, `elements-view:drop` and `elements-view:move-to`, and the view's answerMove reaches the
   layer. The same part keeps an action that sends a selection (`each:` in a host effect's `with`, level 1.13) off, with the reason in
   words, while its panel's selection is empty or above the action's max, checked again at each selection change and each draw. Nothing
   is bound for a view that offers none of these. */
import { tx } from '../../drishti-kernel/src/drishti_index.js';
import { DragLayer } from './drishti_drag-layer.js';
import { dragFacts } from './drishti_drag-model.js';

/** The way the layer reads a board drawn by drishti-views-board. */
export const BOARD_ADAPTER = Object.freeze({ items: '[data-id]', keyOf: (el) => el.getAttribute('data-id'), slots: '[data-column]', roving: false });

/**
 * The panels of a ViewModel that offer something to the drag layer, nested groups and sections included: [{facts, panel}].
 * @param {Object} vm
 * @returns {Array<{facts: Object, panel: Object}>}
 */
export function dragPanels(vm) {
  const out = [];
  const walk = (v) => {
    if (!v || typeof v !== 'object') { return; }
    if (Array.isArray(v)) { v.forEach(walk); return; }
    const f = typeof v.kind === 'string' ? dragFacts(v) : null;
    if (f) { out.push({ facts: f, panel: v }); }
    ['panels', 'children', 'sections'].forEach((k) => { if (Array.isArray(v[k])) { walk(v[k]); } });
  };
  walk(vm && vm.panels);
  return out;
}

/**
 * The actions of a ViewModel that send a selection: [{panel, id, each, max}] (panel: the panel the action is on; each: the panel whose
 * selected rows it sends; max: the input's max, at most 500).
 * @param {Object} vm
 * @returns {Array<{panel: string, id: string, each: string, max: number}>}
 */
export function eachActions(vm) {
  const out = [];
  const walk = (v) => {
    if (!v || typeof v !== 'object') { return; }
    if (Array.isArray(v)) { v.forEach(walk); return; }
    if (typeof v.kind === 'string' && Array.isArray(v.actions)) {
      v.actions.forEach((a) => {
        const hit = a && Array.isArray(a.effects) ? a.effects.map((e) => (e && e.with && typeof e.with === 'object' ? Object.values(e.with) : []))
          .reduce((x, y) => x.concat(y), []).find((w) => w && typeof w === 'object' && typeof w.each === 'string' && w.each) : null;
        if (hit) { out.push({ panel: String(v.id), id: String(a.id), each: hit.each, max: Number.isInteger(hit.max) && hit.max >= 1 ? Math.min(hit.max, 500) : 500 }); }
      });
    }
    ['panels', 'children', 'sections'].forEach((k) => { if (Array.isArray(v[k])) { walk(v[k]); } });
  };
  walk(vm && vm.panels);
  return out;
}

/**
 * Why an action that sends a selection cannot run now, in words, or '' when it can.
 * @param {number} n the rows selected
 * @param {number} max
 * @returns {string}
 */
export function eachWhy(n, max) {
  return n < 1 ? tx('Select one or more rows first') : n > max ? tx('At most {max} rows at a time: {n} are selected', { max: max, n: n }) : '';
}

/**
 * Binds the drag layer and the selection gate to a view handle: {root, vm, frames: Map<id, {element}>, emit(name, detail), selected(id),
 * on(name, fn)}. Answers null when no panel offers a drag and no action sends a selection, else {layer, update(vm), answer(panel, key,
 * result), gate(), destroy()}.
 * @param {{root: Element, vm: Object, frames: Map<string, {element: Element}>, emit: function(string, Object): boolean, selected: function(string): Array, on: function(string, function): function}} view
 * @returns {?{layer: DragLayer, update: function(Object): void, answer: function(string, string, Object): void, gate: function(): void, destroy: function(): void}}
 */
export function viewDrag(view) {
  const drags = dragPanels(view.vm), gated = eachActions(view.vm);
  if (!drags.length && !gated.length) { return null; }
  const layer = new DragLayer(view.root, { emit: (n, d) => view.emit(n, d) });
  const win = view.root.ownerDocument.defaultView || {};
  const watched = new Map();             // id -> {el, observer}
  let gates = gated;
  const raf = typeof win.requestAnimationFrame === 'function' ? (fn) => win.requestAnimationFrame(fn) : (fn) => fn();
  const gate = () => gates.forEach((g) => {
    // the id is compared as data, never written into a selector
    const fr = view.frames.get(g.panel);
    const b = fr && fr.element ? Array.from(fr.element.querySelectorAll('[data-action]')).find((x) => x.getAttribute('data-action') === g.id) : null;
    if (!b) { return; }
    if (!b.hasAttribute('data-dv-each')) { b.setAttribute('data-dv-each', b.disabled ? 'off' : 'on'); }
    let note = b.nextSibling && b.nextSibling.classList && b.nextSibling.classList.contains('dv-each-why') ? b.nextSibling : null;
    if (!note) {
      note = view.root.ownerDocument.createElement('span');
      note.className = 'dv-why dv-each-why';
      note.id = 'dv-each-' + Math.random().toString(36).slice(2, 9);
      b.parentNode.insertBefore(note, b.nextSibling);
      b.setAttribute('aria-describedby', note.id);
    }
    const why = eachWhy(typeof view.selected === 'function' ? view.selected(g.each).length : 0, g.max);
    b.disabled = !!why || b.getAttribute('data-dv-each') === 'off';
    note.textContent = why;
    note.hidden = !why;
    if (why) { b.setAttribute('title', why); } else { b.removeAttribute('title'); }
  });
  const watch = (id, refresh) => {
    const fr = view.frames.get(id);
    if (!fr || !fr.element) { return false; }
    const had = watched.get(id);
    if (had && had.el === fr.element) { return true; }
    if (had && had.observer) { had.observer.disconnect(); }
    let queued = false;
    const observer = typeof win.MutationObserver === 'function' ? new win.MutationObserver(() => {
      if (queued) { return; }
      queued = true;
      raf(() => { queued = false; refresh(); });
    }) : null;
    if (observer) { observer.observe(fr.element, { childList: true, subtree: true }); }
    watched.set(id, { el: fr.element, observer: observer });
    return true;
  };
  const bind = (vm) => {
    const seen = new Set();
    gates = eachActions(vm);
    dragPanels(vm).forEach(({ facts }) => {
      const fr = view.frames.get(facts.panel);
      if (!fr || !fr.element) { return; }
      seen.add(facts.panel);
      layer.panel(facts.panel, fr.element, facts, facts.kind === 'board' ? BOARD_ADAPTER : undefined);
      watch(facts.panel, () => { layer.refresh(facts.panel); gate(); });
    });
    gates.forEach((g) => { if (watch(g.panel, gate)) { seen.add(g.panel); } });
    watched.forEach((w, id) => { if (!seen.has(id)) { if (w.observer) { w.observer.disconnect(); } watched.delete(id); layer.forget(id); } });
    gate();
  };
  const off = typeof view.on === 'function' ? view.on('select', gate) : null;
  bind(view.vm);
  return {
    layer: layer,
    update(vm) { bind(vm); },
    answer(panel, key, result) { layer.answer(panel, key, result); },
    gate: gate,
    destroy() { if (typeof off === 'function') { off(); } watched.forEach((w) => { if (w.observer) { w.observer.disconnect(); } }); watched.clear(); layer.destroy(); },
  };
}

/**
 * Binds the drag layer to a <drishti-tree> element that offers re-parenting (its `reparent` option, level 1.13 2.21.9): a node row dragged
 * onto another raises drishti:move {panel, key, parent} on the element (parent '' for the top), and the keyboard way drishti:move-to
 * {panel, key}; the row stays dimmed at its target until the page calls answer(key, result). Rows carry data-dv-key (the element sets it).
 * @param {Element} el
 * @returns {{layer: DragLayer, answer: function(string, Object): void, destroy: function(): void}}
 */
export function treeDrag(el) {
  const id = el.id || 'tree', win = el.ownerDocument.defaultView || {};
  const layer = new DragLayer(el, { emit: (n, d) => el.dispatchEvent(new win.CustomEvent('drishti:' + n, { detail: d, bubbles: true, composed: true })) });
  layer.panel(id, el, { panel: id, kind: 'tree', title: el.getAttribute('aria-label') || id, move: 'tree', reorder: false, drag: null, accepts: [] });
  let queued = false;
  const raf = typeof win.requestAnimationFrame === 'function' ? (fn) => win.requestAnimationFrame(fn) : (fn) => fn();
  const observer = typeof win.MutationObserver === 'function' ? new win.MutationObserver(() => {
    if (!queued) { queued = true; raf(() => { queued = false; layer.refresh(id); }); }
  }) : null;
  if (observer) { observer.observe(el, { childList: true, subtree: true }); }
  return {
    layer: layer,
    answer(key, result) { layer.answer(id, key, result); },
    destroy() { if (observer) { observer.disconnect(); } layer.destroy(); },
  };
}

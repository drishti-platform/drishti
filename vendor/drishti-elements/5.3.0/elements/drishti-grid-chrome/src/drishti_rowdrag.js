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
/* drishti-grid-chrome, the row drag (grid parity E33): a grip at the left of each row; a row (or the selected rows, with `multi`) is dragged to another place in
   the grid (reorder), to another grid of the same `group` (move or copy), onto a drop zone of the host's, or, in a tree of rows that name their parent, onto the
   middle of a row to become its child. Ctrl+Alt+Up and Down move the focused row or the selected rows one place. The part changes the rows it owns (the
   grid's own `rows`: `managed`, the default); the host may take the drop itself (`onDrop`, `canDrop`). A reorder of a sorted or grouped list is refused in words. */
import { tg } from '../../drishti-kernel/src/drishti_index.js';
import { planRowMove, planReparent, dropWhere } from './drishti_rowplan.js';

/** @private the rows of a grid by id, in the source order */
function sourceOf(m) { const rm = m.rowModel; return Array.isArray(rm.rows) ? rm.rows : null; }

/**
 * Puts the row drag on a grid.
 * @param {Object} view the Grid
 * @returns {{move: function(string[], string, string): boolean, remove: function(string[]): number, group: string, accepts: function(): boolean}}
 */
export function attach(view) {
  const m = view.model, doc = view.doc, win = doc.defaultView, sc = view.body.scroller, rm = m.rowModel;
  const o = view.o.rowDrag === true ? {} : view.o.rowDrag || {};
  const group = o.group || 'default', multi = o.multi !== false, copy = o.mode === 'copy', managed = o.managed !== false, parentField = view.o.parentIdField || null;
  const say = (w, vars) => view.say(w, vars), idOf = (row, i) => rm.getRowId(row, i);
  let drag = null, layers = null;
  view.host.classList.add('dg-rowdrag');

  const rowsById = (ids) => { const src = sourceOf(m); if (!src) { return []; } return ids.map((id) => { const i = rm.idIndex.get(id); return i === undefined ? null : src[i]; }).filter(Boolean); };
  const refusal = (self) => {
    if (!managed) { return null; }
    if (self && (m.sortModel || []).length) { return 'Clear the sort to put rows in a new order'; }
    if (self && !rm.treeData && rm.groupBy && rm.groupBy.length) { return 'Ungroup to put rows in a new order'; }
    if (!sourceOf(m)) { return 'These rows are the server\'s: the host takes the drop'; }
    return null;
  };

  /** moves rows (ids) within this grid beside a target row, or into it (a child), as the rows it owns */
  const moveWithin = (ids, target, where) => {
    const why = refusal(true);
    if (why) { say(why); return false; }
    const src = sourceOf(m);
    let rows = src, changed = 0;
    if (rm.treeData && parentField) {
      const trow = rowsById([String(target)])[0], parent = where === 'into' ? target : trow ? trow[parentField] : null;
      const r = planReparent(rows, (x, i) => idOf(x, i), parentField, ids, parent);
      if (!r.ok) { say(r.why); return false; }
      rows = r.rows; changed += r.changed;
    } else if (where === 'into') { where = 'after'; }
    if (where !== 'into') {
      const order = rows.map((x, i) => String(idOf(x, i))), next = planRowMove(order, ids, String(target), where);
      if (next) { const at = new Map(rows.map((x, i) => [String(idOf(x, i)), x])); rows = next.map((id) => at.get(id)); changed += 1; }
    }
    if (!changed) { return false; }
    rm.setRows(rows);
    say(ids.length === 1 ? 'Row moved' : '{n} rows moved', { n: ids.length });
    view.emitView('rowsMoved', { ids: ids.slice(), target: target, where: where });
    return true;
  };

  /** takes rows (ids) out of this grid's own rows; returns how many */
  const remove = (ids) => {
    const src = sourceOf(m), gone = new Set(ids.map(String));
    if (!src) { return 0; }
    const rows = src.filter((x, i) => !gone.has(String(idOf(x, i))));
    const n = src.length - rows.length;
    if (n) { rm.setRows(rows); }
    return n;
  };

  /** accepts rows from another grid (or the zone): beside a target row, or at the end */
  const accept = (rows, target, where, from) => {
    if (!managed || !sourceOf(m)) { return 0; }
    const have = new Set(sourceOf(m).map((x, i) => String(idOf(x, i)))), fresh = rows.filter((x) => !have.has(String(idOf(x, -1))));
    if (!fresh.length) { say('Those rows are already here'); return 0; }
    let next = sourceOf(m).slice(), at = next.length;
    const ti = target === null || target === undefined ? -1 : next.findIndex((x, i) => String(idOf(x, i)) === String(target));
    if (ti >= 0) { at = ti + (where === 'after' || where === 'into' ? 1 : 0); }
    let add = fresh;
    if (where === 'into' && parentField && ti >= 0) { add = fresh.map((x) => Object.assign({}, x, { [parentField]: target })); }
    next = next.slice(0, at).concat(add, next.slice(at));
    rm.setRows(next);
    view.emitView('rowsDropped', { ids: add.map((x) => idOf(x, -1)), from: from || null, target: target === undefined ? null : target });
    return add.length;
  };

  const api = { group: group, move: moveWithin, remove: remove, accept: accept, accepts: () => o.accept !== false, view: view };
  view.rowDragApi = api;

  // ---- the grips, drawn after each paint
  const grips = () => {
    sc.querySelectorAll('.dg-rows > .dg-row').forEach((row) => {
      const r = row._dgRow, x = r === undefined ? null : m.rowAt(r);
      const has = row.querySelector(':scope > .dg-grip');
      if (!x || !x.row || m.pivotMode) { if (has) { has.remove(); } return; }
      if (has) { return; }
      const g = doc.createElement('span');
      g.className = 'dg-grip'; g.setAttribute('aria-hidden', 'true'); g.setAttribute('data-r', String(r)); g.title = tg('Drag to move the row'); g.textContent = '⋮⋮';
      row.insertBefore(g, row.firstChild);
    });
  };
  view.paintHooks = (view.paintHooks || []).concat(grips);

  // ---- the drag
  const ensure = () => {
    if (layers) { return; }
    const mk = (cls) => { const e = doc.createElement('div'); e.className = cls; e.setAttribute('aria-hidden', 'true'); e.style.setProperty('position', 'fixed'); e.style.setProperty('display', 'none'); e.style.setProperty('pointer-events', 'none'); e.style.setProperty('z-index', '30'); doc.body.appendChild(e); return e; };
    layers = { ghost: mk('dg-rghost'), line: mk('dg-rline') };
  };
  const hide = () => { if (layers) { layers.ghost.style.setProperty('display', 'none'); layers.line.style.setProperty('display', 'none'); } win.document.querySelectorAll('.dg-rzone-over, .dg-rinto').forEach((e) => e.classList.remove('dg-rzone-over', 'dg-rinto')); };
  const zoneEl = () => (typeof o.dropZone === 'string' ? doc.querySelector(o.dropZone) : o.dropZone || null);

  const hit = (e) => {
    const z = zoneEl();
    if (z && z.contains(doc.elementFromPoint(e.clientX, e.clientY))) { return { kind: 'zone', el: z }; }
    const els = doc.elementsFromPoint(e.clientX, e.clientY);
    const hostEl = els.map((x) => (x.closest ? x.closest('.dg') : null)).find((x) => x && x.grid && x.grid.rowDragApi);
    if (!hostEl) { return { kind: 'none' }; }
    const dst = hostEl.grid.rowDragApi;
    if (dst.group !== group || !dst.accepts()) { return { kind: 'none' }; }
    const rowEl = els.map((x) => (x.closest ? x.closest('.dg-rows > .dg-row') : null)).find(Boolean);
    const x = rowEl && rowEl._dgRow !== undefined ? dst.view.model.rowAt(rowEl._dgRow) : null;
    if (!rowEl || !x || !x.row) { return { kind: 'end', dst: dst }; }
    const r = rowEl.getBoundingClientRect(), tree = !!dst.view.model.rowModel.treeData && !!dst.view.o.parentIdField;
    return { kind: 'row', dst: dst, el: rowEl, id: String(x.id), rect: r, where: dropWhere(e.clientY - r.top, r.height, tree) };
  };

  const feedback = (e) => {
    const t = hit(e);
    layers.ghost.style.setProperty('display', 'block'); layers.ghost.style.setProperty('left', (e.clientX + 12) + 'px'); layers.ghost.style.setProperty('top', (e.clientY + 12) + 'px');
    layers.line.style.setProperty('display', 'none');
    win.document.querySelectorAll('.dg-rzone-over, .dg-rinto').forEach((n) => n.classList.remove('dg-rzone-over', 'dg-rinto'));
    drag.t = t;
    let bad = null;
    if (t.kind === 'zone') { t.el.classList.add('dg-rzone-over'); }
    else if (t.kind === 'row') {
      if (drag.ids.indexOf(t.id) >= 0 && t.dst === api) { bad = 'self'; }
      else if (t.where === 'into') { t.el.classList.add('dg-rinto'); }
      else { const y = t.where === 'before' ? t.rect.top : t.rect.bottom; const l = layers.line.style; l.setProperty('display', 'block'); l.setProperty('left', t.rect.left + 'px'); l.setProperty('top', (y - 1) + 'px'); l.setProperty('width', t.rect.width + 'px'); l.setProperty('height', '3px'); }
      if (!bad && t.dst === api) { bad = refusal(true); }
    }
    layers.ghost.classList.toggle('dg-refused', !!bad || t.kind === 'none');
  };

  const drop = (t) => {
    const ids = drag.ids, rows = rowsById(ids);
    if (t.kind === 'zone') {
      if (typeof o.onDrop === 'function') { o.onDrop({ rows: rows, ids: ids, zone: t.el, view: view }); }
      view.emitView('rowsDropped', { ids: ids, from: null, target: null, zone: true });
      say(ids.length === 1 ? 'Row dropped' : '{n} rows dropped', { n: ids.length });
      return;
    }
    if (t.kind === 'none') { return; }
    const target = t.kind === 'row' ? t.id : null, where = t.kind === 'row' ? t.where : 'after';
    if (typeof o.canDrop === 'function' && !o.canDrop({ rows: rows, target: target, where: where, to: t.dst.view })) { say('The rows cannot be dropped there'); return; }
    if (t.dst === api) {
      if (target === null) { const order = (sourceOf(m) || []).map((x, i) => String(idOf(x, i))); if (order.length) { moveWithin(ids, order[order.length - 1], 'after'); } return; }
      if (ids.indexOf(target) >= 0) { return; }
      moveWithin(ids, target, where);
      return;
    }
    const n = t.dst.accept(rows.map((r) => Object.assign({}, r)), target, where, view.uid);
    if (n && !copy && managed) { remove(ids); }
    if (n) { say(n === 1 ? (copy ? 'Row copied to the other grid' : 'Row moved to the other grid') : (copy ? '{n} rows copied to the other grid' : '{n} rows moved to the other grid'), { n }); }
  };

  sc.addEventListener('pointerdown', (e) => {
    const g = e.target.closest ? e.target.closest('.dg-grip') : null;
    if (!g || e.button !== 0 || m.pivotMode) { return; }
    const r = +g.dataset.r, x = m.rowAt(r);
    if (!x || !x.row) { return; }
    e.preventDefault(); e.stopPropagation();
    const id = String(x.id), sel = m.selection.selectedIds().map(String);
    const ids = multi && sel.indexOf(id) >= 0 ? sel : [id];
    drag = { ids: ids, x: e.clientX, y: e.clientY, on: false, t: null };
    const move = (ev) => {
      if (!drag) { return; }
      if (!drag.on) {
        if (Math.abs(ev.clientX - drag.x) + Math.abs(ev.clientY - drag.y) < 6) { return; }
        drag.on = true; ensure(); layers.ghost.textContent = ids.length === 1 ? 'Row ' + id : ids.length + ' rows'; doc.documentElement.classList.add('dg-heading-dragging');
      }
      feedback(ev);
    };
    const up = (ev) => {
      win.removeEventListener('pointermove', move); win.removeEventListener('pointerup', up); win.removeEventListener('pointercancel', up);
      const d = drag; drag = null;
      doc.documentElement.classList.remove('dg-heading-dragging');
      if (!d || !d.on) { return; }
      const t = d.t || hit(ev);
      hide();
      if (ev.type !== 'pointercancel') { drag = d; try { drop(t); } finally { drag = null; } }
    };
    win.addEventListener('pointermove', move); win.addEventListener('pointerup', up); win.addEventListener('pointercancel', up);
  });

  // ---- the keys: Ctrl+Alt+Up and Down
  sc.addEventListener('keydown', (e) => {
    if (!(e.ctrlKey || e.metaKey) || !e.altKey || e.shiftKey || (e.key !== 'ArrowUp' && e.key !== 'ArrowDown') || m.pivotMode || !m.navigator.focus) { return; }
    if (e.target !== sc && e.target.closest && e.target.closest('.dg-editor')) { return; }
    e.preventDefault(); e.stopPropagation();
    const f = m.navigator.focus, x = m.rowAt(f.row);
    if (!x || !x.row) { return; }
    const id = String(x.id), sel = m.selection.selectedIds().map(String), ids = multi && sel.indexOf(id) >= 0 ? sel : [id], up = e.key === 'ArrowUp';
    const picked = new Set(ids);
    let r = f.row + (up ? -1 : 1), n = m.rowAt(r);
    while (n && n.row && picked.has(String(n.id))) { r += up ? -1 : 1; n = m.rowAt(r); }
    if (!n || !n.row) { say(up ? 'The row is at the top' : 'The row is at the bottom'); return; }
    if (moveWithin(ids, String(n.id), up ? 'before' : 'after')) {
      const i = rm.indexOfId ? rm.indexOfId(id) : -1;
      if (i >= 0) { m.navigator.setFocus(i, f.col); view.afterFocus(true); }
    }
  }, true);
  grips();
  return api;
}

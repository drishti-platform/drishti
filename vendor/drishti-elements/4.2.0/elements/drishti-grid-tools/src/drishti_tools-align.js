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
/* drishti-grid-tools, aligned grids (grid parity E40): grids that keep the same columns in step, as AG Grid's alignedGrids does. A column's width, its
   place, its pin and its being shown or hidden are carried from the grid it was changed in to the others (by the column's id; a grid without that column
   skips it), and the horizontal scroll of the centre columns follows. Nothing is shared but those four things and the scroll: sort, filter and rows stay
   each grid's own. Returns a handle with release(). */

/**
 * Keeps the columns of grids in step.
 * @param {Object[]} views two or more Grids
 * @param {{scroll: (boolean|undefined), what: (string[]|undefined)}} [o] scroll: follow the horizontal scroll (default true); what: a part of
 *   ['width', 'order', 'pinned', 'visible'] (default all four)
 * @returns {{release: function(): void, views: Object[]}}
 */
export function alignGrids(views, o) {
  const opt = o || {}, list = (views || []).filter(Boolean), what = opt.what || ['width', 'order', 'pinned', 'visible'];
  const offs = [];
  let busy = false;
  const carry = (from, fn) => { if (busy) { return; } busy = true; try { list.forEach((v) => { if (v !== from) { fn(v.model.columns); } }); } finally { busy = false; } };
  const has = (cols, id) => !!cols.get(id);
  list.forEach((v) => {
    const m = v.model, on = (name, fn) => { offs.push(m.on(name, fn)); };
    if (what.indexOf('width') >= 0) { on('columnResized', (p) => carry(v, (cols) => { if (has(cols, p.colId) && cols.get(p.colId).width !== p.width) { cols.setWidth(p.colId, p.width); } })); }
    if (what.indexOf('order') >= 0) {
      on('columnMoved', (p) => { const at = m.columns.cols.findIndex((c) => c.id === p.colId); carry(v, (cols) => { if (has(cols, p.colId) && at >= 0 && cols.cols.findIndex((c) => c.id === p.colId) !== at) { cols.move(p.colId, at); } }); });
    }
    if (what.indexOf('pinned') >= 0) { on('columnPinned', (p) => carry(v, (cols) => { if (has(cols, p.colId) && (cols.get(p.colId).pinned || null) !== (p.pinned || null)) { cols.pin(p.colId, p.pinned || null); } })); }
    if (what.indexOf('visible') >= 0) { on('columnVisible', (p) => carry(v, (cols) => { if (has(cols, p.colId) && !cols.get(p.colId).hidden !== !!p.visible) { cols.setVisible(p.colId, !!p.visible); } })); }
    if (opt.scroll !== false && v.body && v.body.scroller) {
      const sc = v.body.scroller, fn = () => {
        if (busy) { return; }
        busy = true;
        try { list.forEach((w) => { if (w !== v && w.body && w.body.scroller && w.body.scroller.scrollLeft !== sc.scrollLeft) { w.body.scroller.scrollLeft = sc.scrollLeft; } }); } finally { busy = false; }
      };
      sc.addEventListener('scroll', fn, { passive: true });
      offs.push(() => sc.removeEventListener('scroll', fn));
    }
  });
  return { views: list, release: () => { offs.splice(0).forEach((f) => { if (typeof f === 'function') { f(); } }); } };
}

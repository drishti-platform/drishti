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
/* The fill handle on a drawn grid: a small square at the bottom right of the selected range that is dragged down, up, left or right (the
   cells continue as a series), and Ctrl+D / Ctrl+R (the first row or column copied through the range). Placed over the body by script
   (no inline style in the markup); one undo step; the words of a skipped or refused cell on the grid's own status line. */
import { fillRange, fillCopy, fillWords } from './drishti_fill.js';

/** @private the last range, normalised, or the focused cell */
function rangeOf(m) {
  const g = m.selection.ranges[m.selection.ranges.length - 1], f = m.navigator.focus;
  if (g) { return { r1: Math.min(g.r1, g.r2), r2: Math.max(g.r1, g.r2), c1: Math.min(g.c1, g.c2), c2: Math.max(g.c1, g.c2) }; }
  return f ? { r1: f.row, r2: f.row, c1: f.col, c2: f.col } : null;
}

/** @private where a drag to (r, c) from a range leads: direction and lines, or null (inside the range, or off to a corner) */
export function dragTarget(g, r, c) {
  const inCols = c >= g.c1 && c <= g.c2, inRows = r >= g.r1 && r <= g.r2;
  if (inCols && r > g.r2) { return { dir: 'down', count: r - g.r2 }; }
  if (inCols && r < g.r1) { return { dir: 'up', count: g.r1 - r }; }
  if (inRows && c > g.c2) { return { dir: 'right', count: c - g.c2 }; }
  if (inRows && c < g.c1) { return { dir: 'left', count: g.c1 - c }; }
  return null;
}

/**
 * Puts the fill handle on a grid.
 * @param {Object} view the Grid (drishti-grid-view)
 * @returns {{place: function(): void, handle: Element}}
 */
export function attach(view) {
  const m = view.model, sc = view.body.scroller, doc = view.doc, win = doc.defaultView;
  const fills = !!view.o.fillHandle;                       // else (rangeHandle only) the handle stretches the range and changes no cell
  const handle = doc.createElement('span');
  handle.className = fills ? 'dg-fill-handle' : 'dg-range-handle';
  handle.setAttribute('aria-hidden', 'true');
  handle.setAttribute(fills ? 'data-fill-handle' : 'data-range-handle', '');
  const st = handle.style;
  st.position = 'absolute'; st.width = '8px'; st.height = '8px'; st.background = 'var(--d-accent)'; st.border = '1px solid var(--d-surface)';
  st.cursor = 'crosshair'; st.zIndex = '5'; st.display = 'none'; st.touchAction = 'none';
  sc.appendChild(handle);
  let raf = 0, drag = null;
  const run = (p, verb, g) => p.then((res) => {
    if (res.filled && g) { const f = res.filled; m.selection.startRange(g.r1, g.c1); m.selection.extendRange(g.r2, g.c2); void f; }
    view.say(fillWords(res, verb));
    view.emitView('filled', { filled: res.filled, skipped: res.skipped, problems: res.problems.length });
    return res;
  }, (e) => { view.say('Not filled: {why}', { why: e.message }); return null; });
  const place = () => {
    raf = 0;
    const g = rangeOf(m), cell = g && !m.pivotMode ? view.cellEl(g.r2, g.c2) : null;
    if (!cell || m.selection.ranges.length === 0) { st.display = 'none'; return; }
    const a = cell.getBoundingClientRect(), b = sc.getBoundingClientRect();
    st.left = Math.round(a.right - b.left + sc.scrollLeft - 5) + 'px'; st.top = Math.round(a.bottom - b.top + sc.scrollTop - 5) + 'px'; st.display = 'block';
  };
  const later = () => { if (!raf) { raf = win.requestAnimationFrame(place); } };
  m.selection.events.on('changed', later);
  m.events.on('changed', later);
  sc.addEventListener('scroll', later);
  handle.addEventListener('pointerdown', (e) => {
    const g = rangeOf(m);
    if (!g || e.button !== 0) { return; }
    e.preventDefault(); e.stopPropagation();
    drag = { range: g, hit: null };
    handle.setPointerCapture(e.pointerId);
  });
  handle.addEventListener('pointermove', (e) => {
    if (!drag) { return; }
    const t = doc.elementFromPoint(e.clientX, e.clientY), cell = t && t.closest ? t.closest('.dg-cell') : null;
    const ok = cell && sc.contains(cell) && cell.dataset.pinned === undefined && cell.dataset.r !== undefined;
    if (!fills) { drag.hit = ok ? { r: +cell.dataset.r, c: +cell.dataset.c } : drag.hit; return; }
    drag.hit = ok ? dragTarget(drag.range, +cell.dataset.r, +cell.dataset.c) : null;
  });
  const finish = (e) => {
    if (!drag) { return; }
    const d = drag;
    drag = null;
    try { handle.releasePointerCapture(e.pointerId); } catch (err) { /* silent: the capture was already released */ }
    if (!d.hit) { return; }
    if (!fills) {
      m.selectRange(d.range.r1, d.range.c1, d.hit.r, d.hit.c, {});
      return;
    }
    const g = d.range, h = d.hit;
    const grown = { r1: g.r1 - (h.dir === 'up' ? h.count : 0), r2: g.r2 + (h.dir === 'down' ? h.count : 0), c1: g.c1 - (h.dir === 'left' ? h.count : 0), c2: g.c2 + (h.dir === 'right' ? h.count : 0) };
    run(fillRange(m, g, h.dir, h.count), 'Filled', grown);
  };
  handle.addEventListener('pointerup', finish);
  handle.addEventListener('pointercancel', () => { drag = null; });
  if (fills) { sc.addEventListener('keydown', (e) => {
    const k = e.key;
    if (!(e.ctrlKey || e.metaKey) || e.altKey || e.shiftKey || (k !== 'd' && k !== 'D' && k !== 'r' && k !== 'R')) { return; }
    if (e.target !== sc && e.target.closest && e.target.closest('.dg-editor')) { return; }
    const g = rangeOf(m);
    e.preventDefault();                                   // the browser's own Ctrl+D (bookmark) and Ctrl+R (reload) are not for the grid's focus
    e.stopPropagation();
    if (!g || m.pivotMode) { return; }
    const down = k === 'd' || k === 'D';
    if (down ? g.r2 === g.r1 : g.c2 === g.c1) { view.say(down ? 'Select a range of two or more rows to fill' : 'Select a range of two or more columns to fill'); return; }
    run(fillCopy(m, g, down ? 'down' : 'right'), down ? 'Filled down' : 'Filled right', null);
  }, true); }
  later();
  return { place: place, handle: handle };
}

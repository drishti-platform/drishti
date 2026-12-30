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
/* Find in the grid (grid parity E25, option findInGrid): Ctrl+F in the grid opens a small bar (a search box, previous and next, "3 of 12") over the
   rows shown; the cells found are marked, the current one is the focus and is scrolled into view; Enter and Shift+Enter walk them, Escape closes. */
import { h, buttonEl, tg } from '../../drishti-kernel/src/drishti_index.js';

/**
 * Puts the find bar on a grid.
 * @param {Object} v the Grid
 * @returns {{open: function(): void, close: function(): void, bar: Element}}
 */
export function attachFind(v) {
  const doc = v.doc, m = v.model, sc = v.body.scroller;
  const input = h(doc, 'input', { cls: 'dg-find-in', attrs: { type: 'search', 'aria-label': tg('Find in the grid'), placeholder: tg('Find'), autocomplete: 'off' } });
  const count = h(doc, 'span', { cls: 'dg-find-count', attrs: { role: 'status' } });
  const prev = buttonEl(doc, { cls: 'dg-btn', text: '↑', attrs: { type: 'button', 'aria-label': tg('Previous match') } });
  const next = buttonEl(doc, { cls: 'dg-btn', text: '↓', attrs: { type: 'button', 'aria-label': tg('Next match') } });
  const shut = buttonEl(doc, { cls: 'dg-btn', text: '×', attrs: { type: 'button', 'aria-label': tg('Close find') } });
  const bar = h(doc, 'div', { cls: 'dg-find', attrs: { role: 'search', 'aria-label': tg('Find in the grid') } }, [input, prev, next, count, shut]);
  bar.hidden = true;
  v.host.appendChild(bar);
  let found = [], at = -1;
  let keys = new Map();                                                    // 'row:col' of each match to its place in the list
  const mark = () => { keys = new Map(found.map((f, i) => [f.row + ':' + f.col, i])); v.body.schedule(); };
  const show = () => { count.textContent = !input.value.trim() ? '' : found.length ? (at + 1) + ' of ' + found.length : 'none'; };
  const go = (i) => {
    if (!found.length) { at = -1; show(); mark(); return; }
    at = (i + found.length) % found.length;
    const f = found[at];
    m.navigator.setFocus(f.row, f.col);
    v.afterFocus(true);
    show();
    mark();
  };
  const search = () => { found = m.findCells(input.value); at = -1; go(found.length ? Math.max(0, found.findIndex((f) => f.row >= (m.navigator.focus ? m.navigator.focus.row : 0))) : -1); };
  const redraw = () => mark();
  m.events.on('changed', () => { if (!bar.hidden && input.value) { found = m.findCells(input.value); at = Math.min(at, found.length - 1); show(); redraw(); } });
  input.addEventListener('input', search);
  input.addEventListener('keydown', (e) => {
    e.stopPropagation();
    if (e.key === 'Enter') { e.preventDefault(); go(at + (e.shiftKey ? -1 : 1)); }
    if (e.key === 'Escape') { e.preventDefault(); api.close(); }
  });
  prev.addEventListener('click', () => go(at - 1));
  next.addEventListener('click', () => go(at + 1));
  shut.addEventListener('click', () => api.close());
  const api = {
    bar: bar,
    /** the class of a cell for the find: '', 'dg-found' or 'dg-found-now' */
    stateOf(r, c) { if (bar.hidden) { return ''; } const i = keys.get(r + ':' + c); return i === undefined ? '' : i === at ? 'dg-found-now' : 'dg-found'; },
    open() { if (!bar.isConnected) { v.host.appendChild(bar); } bar.hidden = false; input.focus(); input.select(); if (input.value) { search(); } },
    close() { bar.hidden = true; found = []; at = -1; mark(); sc.focus({ preventScroll: true }); }
  };
  sc.addEventListener('keydown', (e) => {
    if ((e.ctrlKey || e.metaKey) && !e.altKey && !e.shiftKey && (e.key === 'f' || e.key === 'F') && (e.target === sc || !e.target.closest('.dg-editor'))) { e.preventDefault(); e.stopPropagation(); api.open(); }
  }, true);
  return api;
}

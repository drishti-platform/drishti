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
/* A table column's menu (tableTools.menus): sort ascending, descending or clear, hide the column, pin the columns up to this one (they stay in view
   when the table scrolls sideways), show every column again. A menu of the ARIA pattern: the opener has aria-haspopup, Up and Down move,
   Home and End, Enter and Space choose, Escape and a click outside close and the focus goes back to the opener. Loaded the first time a menu is opened. */
import { h, buttonEl } from '../../drishti-kernel/src/drishti_index.js';
import { say } from '../../drishti-views-core/src/drishti_index.js';

/**
 * Opens a column's menu on a table.
 * @param {Object} view the TableView
 * @param {number} col the column's index
 * @param {HTMLElement} opener the menu button (gets the focus back)
 * @returns {void}
 */
export function headMenu(view, col, opener) {
  const ctx = view.ctx, doc = ctx.doc, m = ctx.messages;
  if (view.popup) { view.popup.close(); }
  const dir = view.sort && view.sort.col === col ? view.sort.dir : null;
  const items = [
    { id: 'asc', text: say(m, 'sortAsc'), on: dir === 'ascending', run: () => { view.sort = { col: col, dir: 'ascending' }; } },
    { id: 'desc', text: say(m, 'sortDesc'), on: dir === 'descending', run: () => { view.sort = { col: col, dir: 'descending' }; } },
    dir ? { id: 'clear', text: say(m, 'sortClear'), run: () => { view.sort = null; } } : null,
    view.columns.length - view.hide.size > 1 ? { id: 'hide', text: say(m, 'hideColumn'), run: () => { view.hide.add(col); if (view.pin >= col) { view.pin = col - 1; } } } : null,
    view.pin === col ? { id: 'unpin', text: say(m, 'unpin'), run: () => { view.pin = -1; } } : { id: 'pin', text: say(m, 'pinHere'), run: () => { view.pin = col; view.hide.delete(col); } },
    view.hide.size ? { id: 'show', text: say(m, 'showColumns'), run: () => { view.hide.clear(); } } : null
  ].filter(Boolean);
  const close = (focus) => { pop.remove(); doc.removeEventListener('mousedown', outside, true); view.popup = null; opener.setAttribute('aria-expanded', 'false'); if (focus && opener.isConnected) { opener.focus(); } };
  const choose = (it) => {
    it.run();
    close(false);
    view.drawHead();
    view.drawRows();
    const again = view.thead.querySelector('[data-hmenu="' + col + '"]') || view.thead.querySelector('[data-hmenu]');       // the heading is drawn again: its new button takes the focus
    if (again) { again.focus(); }
    ctx.emit('columnmenu', { panel: view.panel.id, column: col, label: view.columns[col] || '', action: it.id });
  };
  const btns = items.map((it) => buttonEl(doc, { cls: 'dv-hm-item', text: it.text, attrs: { role: it.on === undefined ? 'menuitem' : 'menuitemradio', 'aria-checked': it.on === undefined ? null : String(!!it.on), tabindex: '-1', 'data-hm': it.id },
    on: { click: () => choose(it) } }));
  const pop = h(doc, 'div', { cls: 'dv-hm', attrs: { role: 'menu', 'aria-label': say(m, 'columnMenu', { label: view.columns[col] || '' }) },
    on: { keydown: (e) => {
      const at = btns.indexOf(e.target), go = (i) => { e.preventDefault(); btns[(i + btns.length) % btns.length].focus(); };
      if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close(true); } else if (e.key === 'ArrowDown') { go(at + 1); } else if (e.key === 'ArrowUp') { go(at - 1); } else if (e.key === 'Home') { go(0); } else if (e.key === 'End') { go(btns.length - 1); } else if (e.key === 'Tab') { close(false); }
    } } }, btns);
  const outside = (e) => { const p = e.composedPath(); if (!p.includes(pop) && !p.includes(opener)) { close(false); } };
  doc.addEventListener('mousedown', outside, true);
  const th = opener.closest('th');
  pop.style.setProperty('--dv-cf-left', Math.max(0, (th ? th.offsetLeft - view.scroll.scrollLeft : 0)) + 'px');
  view.box.appendChild(pop);
  view.popup = { close: () => close(false) };
  opener.setAttribute('aria-expanded', 'true');
  btns[0].focus();
}

/**
 * Keeps the pinned columns in view: each one sticks at the left by the widths of those before it.
 * @param {Object} view the TableView (its pin, the last pinned column)
 * @returns {void}
 */
export function freeze(view) {
  const rows = Array.prototype.slice.call(view.table.rows), first = view.table.tHead && view.table.tHead.rows[0];
  if (!first) { return; }
  const pinned = Array.prototype.slice.call(first.cells).filter((c) => c.classList.contains('dv-pin'));
  let x = 0;
  const lefts = pinned.map((c) => { const at = x; x += c.offsetWidth; return at; });
  rows.forEach((tr) => { Array.prototype.forEach.call(tr.cells, (c) => { if (!c.classList.contains('dv-pin')) { return; } const i = Array.prototype.indexOf.call(tr.querySelectorAll('.dv-pin'), c); c.style.left = (lefts[i] || 0) + 'px'; }); });
}

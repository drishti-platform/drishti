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
/* drishti-kits, the host's own menu items: the grid's column menu and cell menu take the host's items through its one menu hook (the menuItems
   option, drishti-grid-chrome). hostMenu gives that option from a framework's state: the items are read again each time a menu opens, so a
   component's newest state, props and callbacks are what a menu shows and runs; call wraps each callback (Angular's zone). */

/**
 * The menu's context: for the column menu {column, header}; for the cell menu {row, rowId, column, at}.
 * @typedef {Object} KitMenuContext
 * @property {string} column the column's id
 * @property {string} [header] the column's heading (the column menu)
 * @property {number} [row] the row's place (the cell menu)
 * @property {*} [rowId] the row's id (the cell menu)
 * @property {{x: number, y: number}} [at] where the menu opened (the cell menu)
 */

/**
 * One item of the host's menu: the grid's own item shape. run is the action; disabled and visible are a value or a function of the menu's
 * context (an item whose visible answers false is left out; one whose disabled answers true is drawn and cannot be chosen, why says why); an
 * item with items opens a submenu; {sep: true} is a line.
 * @typedef {Object} KitMenuItem
 * @property {string} [label] the words
 * @property {string} [icon] a short mark drawn before the words (a character or an emoji)
 * @property {string} [key] the key shown beside the words
 * @property {function(KitMenuContext): void} [run] what choosing it does
 * @property {(boolean|function(KitMenuContext): boolean)} [disabled]
 * @property {(boolean|function(KitMenuContext): boolean)} [visible]
 * @property {string} [why] why it is turned off
 * @property {Array<KitMenuItem>} [items] a submenu
 * @property {boolean} [sep] a line between items
 */

/**
 * The host's items of the two menus.
 * @typedef {Object} KitMenuItems
 * @property {Array<KitMenuItem>} [column] the column menu's
 * @property {Array<KitMenuItem>} [cell] the cell menu's
 */

/**
 * The grid's menuItems option from the host's items, read again each time a menu opens: { columns, menuItems: hostMenu(() => state.items) }.
 * @param {(KitMenuItems|function(): KitMenuItems)} source the items, or a function answering the newest
 * @param {function(function(): *): *} [call] runs each callback (default: calls it), e.g. inside Angular's zone
 * @returns {{column: Array<KitMenuItem>, cell: Array<KitMenuItem>}}
 */
export function hostMenu(source, call) {
  const through = typeof call === 'function' ? call : (f) => f();
  const read = () => (typeof source === 'function' ? source() : source) || {};
  const wrap = (fn) => (typeof fn === 'function' ? (ctx) => through(() => fn(ctx)) : fn);
  const items = (list) => (Array.isArray(list) ? list : []).map((it) => {
    if (!it || it.sep) { return { sep: true }; }
    const out = { label: it.label, icon: it.icon, key: it.key, why: it.why };
    if (it.disabled !== undefined) { out.disabled = wrap(it.disabled); }
    if (it.visible !== undefined) { out.visible = wrap(it.visible); }
    if (Array.isArray(it.items)) { out.items = items(it.items); } else if (typeof it.run === 'function') { out.run = wrap(it.run); }
    return out;
  });
  return Object.freeze({ get column() { return items(read().column); }, get cell() { return items(read().cell); } });
}

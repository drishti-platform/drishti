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
/* drishti-kits, components in grid cells and headings: the grid's own hooks take a framework component through these three, with no second way
   in the grid. A column's cellRenderer (a function from the cell to a node), its headerRenderer (a function from the heading to a node) and a host
   editor of the grid's editors option (a factory answering getValue and destroy) are made from a mount function a kit gives: mount(host, props)
   draws the component into host and answers the function that takes it down. A drawn cell or heading has no end the grid announces, so its
   component is taken down once its node has left the page (looked at after each draw, and every two seconds while any is up). */

/**
 * A mount function: draws a component into host with these props; answers the function that takes it down.
 * @callback KitMount
 * @param {Element} host
 * @param {Object} props
 * @returns {function(): void}
 */

/**
 * The context the grid gives a column's cellRenderer.
 * @typedef {Object} KitCellContext
 * @property {*} value the cell's value
 * @property {string} text the value as the grid shows it
 * @property {Object} row the row's data
 * @property {Document} doc the grid's document
 * @property {*} [pinned] the pinned row's place, for a pinned row
 */

/**
 * The context the grid gives a host editor (its editors option).
 * @typedef {Object} KitEditorContext
 * @property {Element} host where the editor draws
 * @property {*} value the cell's value
 * @property {Object} [row] the row's data
 * @property {Object} column the column
 * @property {string} label the accessible name (the column and the row)
 * @property {string} [initial] the key that started editing, when one did
 * @property {function(): void} commit saves the value and closes the editor
 * @property {function(): void} cancel closes the editor without saving
 */

/**
 * The context the grid gives a column's headerRenderer.
 * @typedef {Object} KitHeaderContext
 * @property {Object} column the column (its id, field, header, type and the rest of its definition)
 * @property {string} label the heading's words
 * @property {(string|null)} sort 'asc', 'desc' or null
 * @property {Document} doc the grid's document
 */

/** How often (ms) the cells' and headings' components are looked at while any is up. */
export const CELL_SWEEP_MS = 2000;

/**
 * A column's cellRenderer from a mount function: each call draws the component into a new span with props {value, text, row, pinned}; a span that
 * has left the page has its component taken down. sweep() looks now (a test's or a host's call).
 * @param {KitMount} mount
 * @returns {{render: function(KitCellContext): Node, sweep: function(): number, count: function(): number}} render is the cellRenderer
 */
export function componentCell(mount) {
  return swept(mount, 'data-kit-cell', (c) => ({ value: c.value, text: c.text, row: c.row, pinned: c.pinned }));
}

/**
 * A column's headerRenderer from a mount function: each call draws the component into a new span with props {label, column, sort}, in the place of
 * the heading's words (the heading keeps its sort mark, menu button and resize edge); a span that has left the page has its component taken down.
 * @param {KitMount} mount
 * @returns {{render: function(KitHeaderContext): Node, sweep: function(): number, count: function(): number}} render is the headerRenderer
 */
export function componentHeader(mount) {
  return swept(mount, 'data-kit-header', (c) => ({ label: c.label, column: c.column, sort: c.sort === undefined ? null : c.sort }));
}

/** @private draws a component per call into a new span marked with mark; takes down the ones whose span has left the page */
function swept(mount, mark, propsOf) {
  const up = [];
  let timer = null, win = null;
  const sweep = () => {
    timer = null;
    let gone = 0;
    for (let i = up.length - 1; i >= 0; i -= 1) {
      const u = up[i];
      if (u.host.isConnected) { u.seen = true; continue; }
      u.checks += 1;
      if (u.seen || u.checks > 1) { up.splice(i, 1); gone += 1; u.down(); }
    }
    if (up.length) { later(CELL_SWEEP_MS); }
    return gone;
  };
  const later = (ms) => {
    if (timer !== null || !win || !win.setTimeout) { return; }
    timer = win.setTimeout(sweep, ms);
    if (timer && typeof timer.unref === 'function') { timer.unref(); }
  };
  return {
    render: (ctx) => {
      const c = ctx || {}, doc = c.doc || (typeof document !== 'undefined' ? document : null);
      const host = doc.createElement('span');
      host.setAttribute(mark, '');
      win = win || doc.defaultView || (typeof window !== 'undefined' ? window : null);
      up.push({ host: host, down: mount(host, propsOf(c)), seen: false, checks: 0 });
      if (win && win.clearTimeout && timer !== null) { win.clearTimeout(timer); timer = null; }
      later(0);
      return host;
    },
    sweep: () => { if (timer !== null && win && win.clearTimeout) { win.clearTimeout(timer); timer = null; } return sweep(); },
    count: () => up.length
  };
}

/**
 * A host editor of the grid (a factory for its editors option) from a mount function: the component is drawn into the editor's box with props
 * {value, row, column, label, initial, commit, cancel, setValue}; setValue(v) gives the value getValue answers when the grid saves (commit saves
 * and closes). destroy takes the component down.
 * @param {KitMount} mount
 * @returns {function(KitEditorContext): {getValue: function(): *, destroy: function(): void}}
 */
export function componentEditor(mount) {
  return (ctx) => {
    let current = ctx.value, down = null;
    down = mount(ctx.host, { value: ctx.value, row: ctx.row, column: ctx.column, label: ctx.label, initial: ctx.initial, commit: ctx.commit, cancel: ctx.cancel,
      setValue: (v) => { current = v; } });
    return { getValue: () => current, destroy: () => { if (down) { const d = down; down = null; d(); } } };
  };
}

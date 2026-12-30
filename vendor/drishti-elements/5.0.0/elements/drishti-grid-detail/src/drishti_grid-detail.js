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
/* Master-detail rows (E28): the panel under an open row. Its content is one of: render(row, document), a Node or text at once; load(row), a promise
   of a Node or text (the panel says "Loading" until it lands, and says so when it fails); grid, a nested grid of the row's own rows (a field of the row
   by name, or a function of the row, at once or by promise). The height is a number of px or "auto": the panel then takes the height its content
   needs, up to maxHeight (480), and follows it when it grows (a nested grid whose rows arrive late). A panel is made once per open row and kept while it
   stays open (a scroll draws the row again and puts the same panel back, a nested grid keeps its state); closing, or rows that change, take it down. */
import { h, tg } from '../../drishti-kernel/src/drishti_index.js';

const AUTO_START = 120, AUTO_MAX = 480, NESTED_MAX = 320;

/** @private the number of px a row's panel starts with */
function startHeight(dt) { return dt.height === 'auto' ? AUTO_START : (dt.height || 160); }

/**
 * The extra height a row's panel needs now.
 * @param {Object} dt the grid's detail option
 * @param {?Object} entry the panel's entry
 * @returns {number}
 */
export function detailHeight(dt, entry) { return entry && entry.height ? entry.height : startHeight(dt); }

/** @private puts content in a panel: a Node, or text */
function fill(panel, body) {
  panel.textContent = '';
  if (typeof body === 'string') { panel.textContent = body; } else if (body && body.nodeType) { panel.appendChild(body); }
}

/** @private makes the nested grid of a row in the panel */
function nested(body, panel, entry, row, spec) {
  const view = body.view, doc = body.doc, GridCtor = view.constructor;
  const host = h(doc, 'div', { cls: 'dg-nested' });
  const rows = Array.isArray(spec.rows) ? spec.rows : typeof spec.rows === 'function' ? spec.rows(row) : row[spec.field || 'children'];
  const draw = (list) => {
    if (entry.gone) { return; }
    list = Array.isArray(list) ? list : [];
    const header = 36, per = view.model.viewport.rowHeight || 28;
    host.style.height = Math.min(spec.maxHeight || NESTED_MAX, header + Math.max(1, list.length) * per + 4) + 'px';
    fill(panel, null);
    panel.appendChild(host);
    entry.grid = new GridCtor(host, Object.assign({ layout: 'terminal', density: view.model.density, chrome: false, columns: spec.columns || [], rows: list }, spec.options));
    entry.fit();
  };
  if (rows && typeof rows.then === 'function') { return rows.then(draw); }
  draw(rows);
  return null;
}

/**
 * The panel of an open row: the kept one, or a new one.
 * @param {Object} body the GridBody
 * @param {number} r the row's display index
 * @param {Object} x the row
 * @param {Object} dt the grid's detail option
 * @returns {HTMLElement}
 */
export function detailPanel(body, r, x, dt) {
  const kept = body.detailPanels.get(r);
  if (kept) { return kept.panel; }
  const doc = body.doc, id = body.model.idAt(r);
  const panel = h(doc, 'div', { cls: 'dg-detail', attrs: { role: 'region', 'aria-label': tg('Details of the row'), tabindex: '-1' }, style: { top: body.model.viewport.rowHeight + 'px', height: startHeight(dt) + 'px' } });
  const entry = { panel: panel, id: id, row: r, height: 0, grid: null, gone: false, ro: null };
  /** Takes the height the content needs (auto), or keeps the number. */
  entry.fit = () => {
    if (entry.gone || dt.height !== 'auto') { return; }
    const prior = panel.style.height;
    panel.style.height = 'auto';
    const need = Math.min(dt.maxHeight || AUTO_MAX, Math.ceil(panel.scrollHeight + 2));
    panel.style.height = prior;
    if (Math.abs(need - (entry.height || AUTO_START)) < 2) { return; }
    entry.height = need;
    panel.style.height = need + 'px';
    body.model.viewport.setExtra(r, need);
    body.schedule();
  };
  body.detailPanels.set(r, entry);
  if (dt.height === 'auto' && typeof body.doc.defaultView.ResizeObserver === 'function') {
    entry.ro = new body.doc.defaultView.ResizeObserver(() => entry.fit());
    entry.ro.observe(panel);
  }
  panel.addEventListener('keydown', (e) => {                                           // Escape, or Alt+Up, goes back to the master row
    if (e.defaultPrevented || !(e.key === 'Escape' || (e.altKey && e.key === 'ArrowUp'))) { return; }
    e.preventDefault(); e.stopPropagation();
    body.focusMaster(r);
  });
  const done = (content) => { if (entry.gone) { return; } panel.removeAttribute('aria-busy'); if (content !== undefined) { fill(panel, content); } entry.fit(); };
  const failed = (err) => {
    if (entry.gone) { return; }
    panel.removeAttribute('aria-busy');
    fill(panel, h(doc, 'div', { cls: 'dg-detail-error', text: tg('The details could not be loaded.'), attrs: { role: 'alert' } }));
    body.view.emitView('detailFailed', { id: id, error: String((err && err.message) || err) });
  };
  const wait = () => { panel.setAttribute('aria-busy', 'true'); fill(panel, h(doc, 'div', { cls: 'dg-detail-loading', text: tg('Loading…') })); };
  try {
    if (dt.grid) {
      const spec = typeof dt.grid === 'function' ? dt.grid(x.row) : dt.grid;
      const p = nested(body, panel, entry, x.row, spec || {});
      if (p) { wait(); p.then(() => done(), failed); }
    } else if (typeof dt.load === 'function') {
      wait();
      dt.load(x.row, doc).then(done, failed);
    } else {
      const content = dt.render(x.row, doc);
      if (content && typeof content.then === 'function') { wait(); content.then(done, failed); } else { fill(panel, content); }
    }
  } catch (err) { failed(err); }
  if (dt.height === 'auto') { body.view.doc.defaultView.setTimeout(() => entry.fit(), 0); }
  return panel;
}

/**
 * Takes a row's panel down (a nested grid is destroyed).
 * @param {Object} body
 * @param {number} r
 * @returns {void}
 */
export function dropDetail(body, r) {
  const e = body.detailPanels.get(r);
  if (!e) { return; }
  e.gone = true;
  if (e.ro) { e.ro.disconnect(); }
  if (e.grid) { e.grid.destroy(); }
  e.panel.remove();
  body.detailPanels.delete(r);
}

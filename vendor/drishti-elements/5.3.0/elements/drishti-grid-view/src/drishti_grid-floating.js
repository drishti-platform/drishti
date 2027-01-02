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
/* The filter row (grid parity E24, option filterRow): under the headings, one small input per column. What is typed is a filter by the
   column's type: text "x" contains, "=x" equals, "!x" does not contain, "^x" starts with, "x$" ends with; a number or a date ">5", ">=5", "<5", "<=5",
   "=5", "!=5", "5..10" (between; a date as 2026-01-01..today); "blank" and "!blank" for any type. A filter set elsewhere shows as a mark and its words
   as the cell's title. A clear-all button leaves the row when no filter is set. */
import { h, buttonEl, tg } from '../../drishti-kernel/src/drishti_index.js';
import { filterWords } from '../../drishti-values/src/drishti_index.js';

const OPS = [['>=', 'gte'], ['<=', 'lte'], ['!=', 'notEquals'], ['>', 'gt'], ['<', 'lt'], ['=', 'equals']];

/**
 * The filter a floating cell's text means for a column, or null for no text.
 * @param {{type: string}} col
 * @param {string} text
 * @returns {?Object} a column filter (drishti-values), null when the text is empty
 */
export function parseFloating(col, text) {
  const t = String(text === undefined || text === null ? '' : text).trim();
  if (!t) { return null; }
  if (/^blank$/i.test(t)) { return { type: 'blank', op: 'blank' }; }
  if (/^!blank$/i.test(t)) { return { type: 'blank', op: 'notBlank' }; }
  const kind = col.type === 'number' ? 'number' : col.type === 'date' ? 'date' : col.type === 'list' ? 'list' : 'text';
  if (kind === 'number' || kind === 'date') {
    const between = /^(.+?)\s*\.\.\s*(.+)$/.exec(t);
    if (between) { return { type: kind, op: 'between', value: between[1], valueTo: between[2] }; }
    for (let i = 0; i < OPS.length; i++) {
      if (t.indexOf(OPS[i][0]) === 0) { return { type: kind, op: OPS[i][1], value: t.slice(OPS[i][0].length).trim() }; }
    }
    return { type: kind, op: 'equals', value: t };
  }
  if (kind === 'list') { return { type: 'list', op: 'has', value: t }; }
  if (t.indexOf('!=') === 0) { return { type: 'text', op: 'notEquals', value: t.slice(2) }; }
  if (t[0] === '=') { return { type: 'text', op: 'equals', value: t.slice(1) }; }
  if (t[0] === '!') { return { type: 'text', op: 'notContains', value: t.slice(1) }; }
  if (t[0] === '^') { return { type: 'text', op: 'startsWith', value: t.slice(1) }; }
  if (t[t.length - 1] === '$') { return { type: 'text', op: 'endsWith', value: t.slice(0, -1) }; }
  return { type: 'text', op: 'contains', value: t };
}

/**
 * Sets a column's filter from its floating text (a bad number or date text keeps the old filter and marks the cell).
 * @param {Object} model the GridModel
 * @param {Object} col the column
 * @param {string} text
 * @returns {boolean} false: the text is not a filter of the column's type
 */
export function applyFloating(model, col, text) {
  const f = parseFloating(col, text), next = Object.assign({}, model.filterModel);
  if (f && (f.type === 'number') && [f.value, f.valueTo].some((x) => x !== undefined && isNaN(Number(x)))) { return false; }
  if (f) { next[col.id] = f; } else { delete next[col.id]; }
  model.setFilterModel(next);
  return true;
}

/**
 * The floating row, one cell per shown column.
 * @param {Object} body the GridBody
 * @param {Object} disp the panes' columns
 * @param {Object[]} centerShown the center columns in the window
 * @param {number} lead px before them
 * @param {number} trail px after them
 * @param {number} hrh the row's height
 * @returns {Element}
 */
export function floatingRow(body, disp, centerShown, lead, trail, hrh) {
  const doc = body.doc, m = body.model, view = body.view, text = view.floatText || (view.floatText = {});
  const row = h(doc, 'div', { cls: 'dg-hrow dg-hfloat', attrs: { role: 'row' }, style: { height: hrh + 'px' } });
  const any = Object.keys(m.filterModel).length > 0;
  const words = filterWords(m.filterModel, (id) => (m.columns.get(id) || {}).header || id);
  const first = disp.all[0];
  const cell = (d) => {
    const col = d.col, set = m.filterModel[col.id];
    const style = { width: d.width + 'px' };
    if (d.pane === 'left') { style[view.rtl ? 'right' : 'left'] = disp.leftOffset[d.i] + 'px'; }
    if (d.pane === 'right') { style[view.rtl ? 'left' : 'right'] = disp.rightOffset[d.i] + 'px'; }
    const own = text[col.id] !== undefined && set;                          // the text the person typed, while its filter is the model's
    const el = h(doc, 'div', { cls: 'dg-fcell dg-' + d.pane + (set ? ' dg-fset' : ''), attrs: { role: 'gridcell', 'aria-colindex': String(d.i + 1) }, data: { c: String(d.i) }, style: style });
    if (d === first && (any || col.rowNumber)) {
      const b = buttonEl(doc, { cls: 'dg-fclear', text: '×', attrs: { type: 'button', 'aria-label': tg('Clear all filters'), title: any ? words : 'No filter' } });
      b.disabled = !any;
      b.addEventListener('click', (e) => { e.stopPropagation(); view.floatText = {}; m.setFilterModel({}); });
      el.appendChild(b);
    }
    if (col.rowNumber || col.filterable === false) { return el; }
    const input = h(doc, 'input', { cls: 'dg-finput', attrs: { type: 'text', 'aria-label': tg('Filter {name}', { name: col.header }), autocomplete: 'off', spellcheck: 'false',
      placeholder: col.type === 'number' || col.type === 'date' ? '> < = ..' : '' }, data: { col: col.id } });
    input.value = own ? text[col.id] : set && text[col.id] === undefined ? '' : text[col.id] || '';
    if (set && !own) { el.title = filterWords({ [col.id]: set }, (id) => (m.columns.get(id) || {}).header || id); input.placeholder = '●'; }
    let timer = 0;
    const run = () => {
      const ok = applyFloating(m, col, input.value);
      el.classList.toggle('dg-fbad', !ok);
      if (ok) { if (input.value.trim()) { text[col.id] = input.value; } else { delete text[col.id]; } }
    };
    input.addEventListener('input', () => { if (timer) { doc.defaultView.clearTimeout(timer); } timer = doc.defaultView.setTimeout(run, 250); });
    input.addEventListener('keydown', (e) => {
      e.stopPropagation();                                                  // the grid's own keys (arrows, Ctrl+C) are not for a text box
      if (e.key === 'Enter') { if (timer) { doc.defaultView.clearTimeout(timer); } run(); body.scroller.focus({ preventScroll: true }); }
      if (e.key === 'Escape') { input.value = ''; run(); }
    });
    ['mousedown', 'click', 'dblclick', 'contextmenu'].forEach((t) => input.addEventListener(t, (e) => e.stopPropagation()));
    el.appendChild(input);
    return el;
  };
  disp.left.forEach((d) => row.appendChild(cell(d)));
  if (lead) { row.appendChild(h(doc, 'div', { cls: 'dg-gap', attrs: { role: 'presentation' }, style: { width: lead + 'px' } })); }
  centerShown.forEach((d) => row.appendChild(cell(d)));
  if (trail > 0) { row.appendChild(h(doc, 'div', { cls: 'dg-gap', attrs: { role: 'presentation' }, style: { width: trail + 'px' } })); }
  disp.right.forEach((d) => row.appendChild(cell(d)));
  return row;
}

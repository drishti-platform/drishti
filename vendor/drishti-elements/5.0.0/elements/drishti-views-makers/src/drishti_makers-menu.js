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
/* A table column's funnel menu (tableTools.filters): the column's values with their counts (a search, Select all), a condition on a number column, OK,
   Clear and Cancel; Escape closes it and the focus goes back to the funnel. Loaded the first time a funnel is opened. */
import { h, buttonEl } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount, textSortKey, compareTextKeys } from '../../drishti-values/src/drishti_index.js';
import { say } from '../../drishti-views-core/src/drishti_index.js';
import { parseCondition, cellPasses, cellLabel as labelOf, PAGE_ROWS } from '../../drishti-views-kinds/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

const BLANK = '\u0000';
const tbtn = buttonEl;

/**
 * Opens a column's funnel menu on a table.
 * @param {Object} view the TableView (its filters, columns, rows and redraws)
 * @param {number} col the column's index
 * @param {HTMLElement} opener the funnel button (gets the focus back)
 * @returns {void}
 */
export function columnMenu(view, col, opener) {
  const self = view;
  const ctx = self.ctx, doc = ctx.doc, m = ctx.messages, label = self.columns[col] || '';
  if (self.popup) { self.popup.close(); }
  const counts = new Map();
  self.allRows().forEach((r) => { const t = labelOf(list(r.cells)[col]).trim() || BLANK; counts.set(t, (counts.get(t) || 0) + 1); });
  const values = Array.from(counts.keys()).sort((a, b) => (a === BLANK) - (b === BLANK) || compareTextKeys(textSortKey(a), textSortKey(b)));
  const cur = self.cf.get(col), kept = new Set(cur && cur.keep ? cur.keep : values);
  const search = h(doc, 'input', { cls: 'dv-filter dv-cf-search', attrs: { type: 'search', placeholder: say(m, 'searchValues'), 'aria-label': say(m, 'searchValues') } });
  const all = h(doc, 'input', { attrs: { type: 'checkbox', 'data-cf-all': '' } });
  const boxes = values.map((v) => {
    const input = h(doc, 'input', { attrs: { type: 'checkbox', 'data-cf-value': v === BLANK ? '' : v } });
    input.checked = kept.has(v);
    return { v: v, input: input, row: h(doc, 'label', { cls: 'dv-cf-item' }, [input, h(doc, 'span', { text: v === BLANK ? say(m, 'blankValue') : v }), h(doc, 'span', { cls: 'dv-count', text: formatCount(counts.get(v)) })]) };
  });
  const sync = () => { const shown = boxes.filter((b) => !b.row.hidden); all.checked = shown.every((b) => b.input.checked); all.indeterminate = !all.checked && shown.some((b) => b.input.checked); };
  all.addEventListener('change', () => { boxes.forEach((b) => { if (!b.row.hidden) { b.input.checked = all.checked; } }); sync(); });
  boxes.forEach((b) => b.input.addEventListener('change', sync));
  search.addEventListener('input', () => { const q = search.value.trim().toLowerCase(); boxes.forEach((b) => { b.row.hidden = !!q && (b.v === BLANK ? say(m, 'blankValue') : b.v).toLowerCase().indexOf(q) < 0; }); sync(); });
  sync();
  const numeric = !!self.numeric[col];
  const cond = numeric ? h(doc, 'input', { cls: 'dv-filter dv-cf-cond', attrs: { type: 'text', placeholder: say(m, 'conditionHint'), 'aria-label': say(m, 'conditionLabel', { label: label }) } }) : null;
  if (cond && cur && cur.condText) { cond.value = cur.condText; }
  const note = h(doc, 'p', { cls: 'dv-cf-note', attrs: { role: 'alert', hidden: true } });
  const close = (focus) => { pop.remove(); doc.removeEventListener('mousedown', outside, true); self.popup = null; if (focus && opener.isConnected) { opener.focus(); } };
  const apply = () => {
    const keep = new Set(boxes.filter((b) => b.input.checked).map((b) => b.v)), f = {};
    if (keep.size < values.length) { f.keep = keep; }
    if (cond && cond.value.trim()) {
      const c = parseCondition(cond.value);
      if (!c) { note.textContent = say(m, 'conditionBad'); note.hidden = false; cond.focus(); return; }
      f.cond = c; f.condText = cond.value.trim();
    }
    if (f.keep || f.cond) { self.cf.set(col, f); } else { self.cf.delete(col); }
    self.shown = PAGE_ROWS;
    close(false);
    self.drawHead();
    self.drawRows();
    const again = self.thead.querySelector('[data-funnel="' + col + '"]');     // the heading is drawn again: its new funnel takes the focus
    if (again) { again.focus(); }
    ctx.emit('filter', { panel: self.panel.id, column: col, label: label, active: self.cf.has(col) });
  };
  const btn = (text, cls, fn) => tbtn(doc, { cls: 'dv-tool-btn ' + cls, text: text, attrs: { type: 'button' }, on: { click: fn } });
  const pop = h(doc, 'div', { cls: 'dv-cf', attrs: { role: 'dialog', 'aria-label': say(m, 'filterColumn', { label: label }), 'data-cf-col': String(col) },
    on: { keydown: (e) => { if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close(true); } else if (e.key === 'Enter' && e.target && e.target.tagName === 'INPUT' && e.target.type !== 'checkbox') { e.preventDefault(); apply(); } } } }, [
    search,
    h(doc, 'label', { cls: 'dv-cf-item dv-cf-all' }, [all, h(doc, 'span', { text: say(m, 'selectAll') })]),
    h(doc, 'div', { cls: 'dv-cf-list' }, boxes.map((b) => b.row)),
    cond, note,
    h(doc, 'div', { cls: 'dv-cf-foot' }, [btn(say(m, 'ok'), 'dv-cf-ok', apply), btn(say(m, 'clear'), 'dv-cf-reset', () => { boxes.forEach((b) => { b.input.checked = true; b.row.hidden = false; }); search.value = ''; if (cond) { cond.value = ''; } apply(); }),
      btn(say(m, 'cancel'), 'dv-cf-cancel', () => close(true))])]);
  const outside = (e) => { if (!e.composedPath().includes(pop) && !e.composedPath().includes(opener)) { close(false); } };
  doc.addEventListener('mousedown', outside, true);
  const th = opener.closest('th');
  pop.style.setProperty('--dv-cf-left', Math.max(0, (th ? th.offsetLeft - self.scroll.scrollLeft : 0)) + 'px');
  self.box.appendChild(pop);
  self.popup = { close: () => close(false) };
  search.focus();
}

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
/* The explorer (Rachana 1.7 `pivot` on a live or grid panel, SPEC 2.15.8a; mock-up 3 option A): the field bar over the grid's pivot, the Grid / Chart / Both
   switch and the chart of the pivot. The pivot is the grid engine's, computed in the browser over the rows the panel holds: a live panel follows a window of at
   most 5,000 rows, so the pivot is of the newest rows the window holds, never of the whole table, and the page says so. The chips edit the grid's wells (rows
   and columns; the values stay as the Sutra wrote them); Grid / Chart / Both is the reader's state. pivotChart reads the grid's own pivot answer: nothing is
   added up here. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { say, tbtn } from '../../drishti-views-core/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

/** The views of the explorer, in the order of the switch. */
export const EXPLORER_VIEWS = Object.freeze(['grid', 'chart', 'both']);

/** The most levels a pivot takes on the rows or on the columns (Rachana 1.7, SPEC 2.15.8a). */
const MOST_LEVELS = 4;

/**
 * Whether a panel's data asks for the explorer: a live panel that writes a pivot, a grid whose pivot uses a word of contract 1.7.
 * @param {string} kind the panel's kind
 * @param {Object} d the panel's data
 * @returns {boolean}
 */
export function asksExplorer(kind, d) {
  const p = d && d.pivot;
  if (!p || typeof p !== 'object') { return false; }
  return kind === 'live' || list(p.fields).length > 0 || !!p.chart || p.heat === true;
}

/**
 * The fields a reader may regroup by: the pivot's `fields`, else the panel's columns that are not figures; a field that is a value of the pivot is a value, not a group.
 * @param {Object} d the panel's data
 * @param {function(string): ?Object} field a dataset's field by name
 * @returns {string[]}
 */
export function explorerFields(d, field) {
  const p = d.pivot || {}, values = new Set(list(p.values).map((v) => v && v.field));
  const named = list(p.fields).filter((f) => typeof f === 'string' && f);
  const names = named.length ? named : list(d.columns).map((c) => c && c.field).filter(Boolean);
  return names.filter((n, i) => names.indexOf(n) === i && !values.has(n) && (named.length || (field(n) || {}).type !== 'number'));
}

/**
 * The chart of a pivot answer (the grid's own: {measures, rows, columns, cells}): the first level of the rows is the x, the first level of the columns the series
 * (one series, the grand total, when no column field is written), the first measure the figure. Nothing is added up: each figure is the answer's.
 * @param {Object} answer the grid's pivot answer
 * @param {string} chart bar, line or heatmap
 * @returns {?{kind: string, x: string[], series: Array<{name: string, values: Array<?number>}>, measure: string}} null when the answer holds nothing to draw
 */
export function pivotChart(answer, chart) {
  if (!answer || !Array.isArray(answer.rows) || !answer.measures || !answer.measures.length) { return null; }
  const measure = answer.measures[0].label;
  const rows = answer.rows.filter((r) => r.depth === 1 && (r.kind === 'node' || r.kind === 'others' || r.kind === 'header' || r.kind === 'total')).filter((r) => r.kind !== 'total');
  const lead = list(answer.columns).filter((c) => c.depth === 1 && (c.kind === 'node' || c.kind === 'others'));
  const cols = lead.length ? lead : list(answer.columns).filter((c) => c.kind === 'grand');
  if (!rows.length || !cols.length) { return null; }
  const rowKey = (r) => r.key;
  const series = cols.map((c) => ({ name: lead.length ? c.label : measure, values: rows.map((r) => {
    const cell = answer.cells[rowKey(r) + '|' + c.key], v = cell && cell.values ? cell.values[measure] : null;
    return typeof v === 'number' && isFinite(v) ? v : null;
  }) }));
  return { kind: chart === 'line' || chart === 'heatmap' ? chart : 'bar', x: rows.map((r) => String(r.label)), series: series, measure: measure };
}

/** The rows and the spec drishti-chart draws a pivotChart as. */
export function chartSpecOf(pc, title) {
  if (pc.kind === 'heatmap') {
    const data = [];
    pc.series.forEach((s) => s.values.forEach((v, i) => { if (v !== null) { data.push({ x: pc.x[i], y: s.name, v: v }); } }));
    return { title: title || '', kind: 'heatmap', data: { rows: data }, x: { field: 'x' }, y: 'y', value: { field: 'v' } };
  }
  const rows = pc.x.map((x, i) => { const r = { x: x }; pc.series.forEach((s, k) => { r['s' + k] = s.values[i]; }); return r; });
  return { title: title || '', kind: pc.kind, data: { rows: rows }, x: { field: 'x' }, y: {}, series: pc.series.map((s, k) => ({ field: 's' + k, name: s.name })) };
}

/** One chip of a field bar: the field's name (a click or Left moves it one place toward the front, Right back), and its remove button. */
function fieldChip(doc, ctx, name, label, well, i, n, act) {
  const chip = h(doc, 'span', { cls: 'dv-ex-chip' });
  const b = tbtn(doc, { cls: 'dv-ex-chipname', text: label, attrs: { 'aria-label': say(ctx.messages, 'exChip', { field: label, well: say(ctx.messages, well === 'rows' ? 'exRows' : 'exColumns'), place: String(i + 1), count: String(n) }) } });
  b.addEventListener('click', () => act('move', name, well, i, i > 0 ? i - 1 : i));
  b.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowLeft' && i > 0) { e.preventDefault(); act('move', name, well, i, i - 1, true); }
    else if (e.key === 'ArrowRight' && i < n - 1) { e.preventDefault(); act('move', name, well, i, i + 1, true); }
    else if (e.key === 'Delete' || e.key === 'Backspace') { e.preventDefault(); act('remove', name, well, i); }
  });
  const x = tbtn(doc, { cls: 'dv-ex-chipx', text: '×', attrs: { 'aria-label': say(ctx.messages, 'exRemove', { field: label }) } });
  x.addEventListener('click', () => act('remove', name, well, i));
  chip.appendChild(b); chip.appendChild(x);
  return chip;
}

/**
 * The explorer over a grid: the field bar before the grid's host, the chart after it, the switch in the bar.
 * @param {Object} o {C: drishti-chart loader (a function giving a promise of the library), G: the grid, host, panel, ds, ctx, rows: function giving the rows now held}
 * @returns {{destroy: function(): void, view: function(string=): string}}
 */
export function explorer(o) {
  const g = o.G, host = o.host, panel = o.panel, ds = o.ds, ctx = o.ctx, doc = ctx.doc, d = panel.data, p = d.pivot || {};
  const wells = g.model.wells, label = (f) => (ds.field(f) || {}).label || f;
  const fields = explorerFields(d, (n) => ds.field(n));
  const frame = host.parentNode;
  let view = 'grid', chartObj = null, chartKind = p.chart || (p.heat === true ? 'heatmap' : 'bar'), gone = false, off = null;
  const bar = h(doc, 'div', { cls: 'dv-ex-bar' });
  const head = h(doc, 'div', { cls: 'dv-ex-head' });
  const status = h(doc, 'span', { cls: 'dv-chip dv-t-ok dv-ex-status', text: say(ctx.messages, panel.kind === 'live' ? 'exLive' : 'exFixed') });
  const sw = h(doc, 'span', { cls: 'dv-ex-switch', attrs: { role: 'group', 'aria-label': say(ctx.messages, 'exView') } });
  const fieldsEl = h(doc, 'details', { cls: 'dv-ex-fields' });
  fieldsEl.appendChild(h(doc, 'summary', { text: say(ctx.messages, 'exFields') }));
  const rowsEl = h(doc, 'div', { cls: 'dv-ex-row' }), colsEl = h(doc, 'div', { cls: 'dv-ex-row' });
  const note = h(doc, 'p', { cls: 'dv-more dv-ex-note', text: say(ctx.messages, panel.kind === 'live' ? 'exNoteLive' : 'exNoteGrid') });
  const live = h(doc, 'span', { cls: 'drishti-visually-hidden', attrs: { role: 'status', 'aria-live': 'polite' } });
  const chartEl = h(doc, 'div', { cls: 'dv-ex-chart dv-hide', attrs: { role: 'img' } });
  [status, h(doc, 'span', { cls: 'dv-ex-gap' }), sw].forEach((e) => head.appendChild(e));
  [rowsEl, colsEl, note].forEach((e) => fieldsEl.appendChild(e));
  [head, fieldsEl, live].forEach((e) => bar.appendChild(e));
  frame.insertBefore(bar, host);
  frame.insertBefore(chartEl, host.nextSibling);
  frame.classList.add('dv-ex');
  const narrow = ctx.doc.defaultView && ctx.doc.defaultView.matchMedia ? ctx.doc.defaultView.matchMedia('(max-width: 600px)').matches : false;
  fieldsEl.open = !narrow;                                         // on a phone the field bar is one "Fields" sheet (the same chips)
  const state = () => wells.getState();
  const act = (what, name, well, i, to, keep) => {
    if (what === 'remove') { wells.remove(well, name); } else if (what === 'move' && to !== i) { wells.reorder(well, i, to); }
    paint();
    if (keep) { const c = (well === 'rows' ? rowsEl : colsEl).querySelectorAll('.dv-ex-chipname')[to]; if (c) { c.focus(); } }
    live.textContent = say(ctx.messages, 'exRegrouped', { rows: state().rows.map(label).join(' › ') || '–', columns: state().columns.map(label).join(' › ') || '–' });
  };
  const adder = (well) => {
    const sel = h(doc, 'select', { cls: 'dv-ex-add', attrs: { 'aria-label': say(ctx.messages, 'exAdd', { well: say(ctx.messages, well === 'rows' ? 'exRows' : 'exColumns') }) } });
    const st = state(), used = new Set(st.rows.concat(st.columns)), room = st[well].length < MOST_LEVELS;
    sel.appendChild(h(doc, 'option', { text: say(ctx.messages, 'exAddField'), attrs: { value: '' } }));
    fields.filter((f) => !used.has(f)).forEach((f) => sel.appendChild(h(doc, 'option', { text: label(f), attrs: { value: f } })));
    sel.disabled = !room || sel.options.length < 2;
    sel.addEventListener('change', () => { if (sel.value) { wells.drop(sel.value, well); paint(); } });
    return sel;
  };
  const wellRow = (el, well) => {
    el.textContent = '';
    const st = state()[well];
    el.appendChild(h(doc, 'span', { cls: 'dv-ex-label', text: say(ctx.messages, well === 'rows' ? 'exRows' : 'exColumns') }));
    st.forEach((name, i) => el.appendChild(fieldChip(doc, ctx, name, label(name), well, i, st.length, act)));
    el.appendChild(adder(well));
  };
  const paintChart = () => {
    if (view === 'grid' || gone) { return; }
    const pc = pivotChart(g.model.answer, chartKind);
    if (chartObj) { chartObj.destroy(); chartObj = null; }
    chartEl.textContent = '';
    if (!pc) { chartEl.appendChild(h(doc, 'p', { cls: 'dv-more', text: say(ctx.messages, 'exNoChart') })); return; }
    chartEl.setAttribute('aria-label', say(ctx.messages, 'exChartLabel', { measure: pc.measure, count: String(pc.x.length) }));
    o.chartLib().then((C) => {
      if (gone || view === 'grid') { return; }
      if (chartObj) { chartObj.destroy(); }
      chartEl.textContent = '';
      chartObj = new C.Chart(chartEl, chartSpecOf(pc, panel.title || ''), { density: ctx.density || 'compact', height: 260 });
    }).catch(() => { chartEl.textContent = ''; chartEl.appendChild(h(doc, 'p', { cls: 'dv-more', text: say(ctx.messages, 'exNoChart') })); });
  };
  const paintSwitch = () => {
    sw.textContent = '';
    EXPLORER_VIEWS.forEach((v) => {
      const b = tbtn(doc, { cls: 'dv-ex-view', text: say(ctx.messages, v === 'grid' ? 'exGrid' : v === 'chart' ? 'exChart' : 'exBoth'), attrs: { 'aria-pressed': v === view ? 'true' : 'false', 'data-view': v } });
      b.addEventListener('click', () => setView(v));
      sw.appendChild(b);
    });
  };
  function setView(v) {
    view = EXPLORER_VIEWS.indexOf(v) >= 0 ? v : 'grid';
    host.classList.toggle('dv-hide', view === 'chart');
    chartEl.classList.toggle('dv-hide', view === 'grid');
    frame.setAttribute('data-explorer', view);
    paintSwitch();
    if (view !== 'grid') { paintChart(); }
  }
  function paint() { wellRow(rowsEl, 'rows'); wellRow(colsEl, 'columns'); }
  paint();
  paintSwitch();
  frame.setAttribute('data-explorer', view);
  off = g.model.events.on('changed', (e) => { if (e && (e.what === 'pivot') && view !== 'grid') { paintChart(); } });
  return {
    view(v) { if (v) { setView(v); } return view; },
    destroy() {
      gone = true;
      if (typeof off === 'function') { off(); }
      if (chartObj) { chartObj.destroy(); }
      bar.remove(); chartEl.remove();
      host.classList.remove('dv-hide');
      frame.classList.remove('dv-ex');
      frame.removeAttribute('data-explorer');
    }
  };
}

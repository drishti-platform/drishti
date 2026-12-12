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
/* The kinds of contract 1.1 that read a dataset: grid (drishti-grid: virtual rows, typed columns, groups, an order, a pivot computed in
   the browser, the server's windows for pages and server sources), tree (drishti-tree in its four modes) and chart (drishti-chart over
   a derived read of the rows). Each loads its library (and adopts its sheets) the first time a view has such a panel, reads its dataset
   by name and follows the dataset's rows patches: a grid by transaction (only the rows in view are drawn again), a tree and a chart by
   drawing their rows again in the next animation frame. Values are raw: each column formats them with its field's fmt. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { stateBlock, isMasked, formatCount } from '../../drishti-values/src/drishti_index.js';
import { defineKind } from '../../drishti-views-core/src/drishti_index.js';
import { say, toneClass } from '../../drishti-views-core/src/drishti_index.js';
import { valueText, engineAgg } from '../../drishti-views-core/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

/** The kinds drawn from a dataset (contract 1.1; live 1.2). */
export const DATASET_KINDS = Object.freeze(['grid', 'tree', 'chart', 'live']);

/** The kinds of contract 1.4 that read a dataset and draw a flow: spans, sequence, thread, board (their painters are in the makers part). */
export const FLOW_KINDS = Object.freeze(['spans', 'sequence', 'thread', 'board']);

/** The fields each flow kind must name (a field of the dataset). */
export const FLOW_REQUIRED = Object.freeze({ spans: ['id', 'start', 'label'], sequence: ['id', 'from', 'at', 'label'], thread: ['id', 'author', 'at', 'body'], board: ['id', 'column', 'title'] });

const GRID_TYPES = { number: 'number', boolean: 'boolean', date: 'date', datetime: 'date' };

/**
 * drishti-grid's columns of a grid panel: its columns, or every field of its dataset; each formats its raw values with the field's fmt.
 * @param {Object} d the panel's data (Grid)
 * @param {Object} ds the dataset
 * @returns {Object[]}
 */
export function gridColumns(d, ds) {
  const cols = list(d.columns).length ? list(d.columns) : list(ds.fields).map((f) => ({ field: f.name }));
  return cols.filter((c) => c && typeof c.field === 'string').map((c) => {
    const f = ds.field(c.field) || { name: c.field, type: 'string' }, fmt = c.fmt || f.fmt || null;
    const col = { field: c.field, header: c.label || f.label || c.field, type: GRID_TYPES[f.type] || 'text', format: (v) => valueText(v, fmt, f.type) };
    if (c.width > 0) { col.width = c.width; }
    if (c.pinned === 'left' || c.pinned === 'right') { col.pinned = c.pinned; }
    if (c.hidden === true) { col.hidden = true; }
    if (c.agg) { col.aggFunc = engineAgg(c.agg); col.enableValue = true; }
    if (c.tone === 'sign') { col.cellClass = (v) => (typeof v === 'number' ? (v > 0 ? 'dv-t-pos' : v < 0 ? 'dv-t-neg' : '') : ''); } else if (c.tone) { const t = toneClass(c.tone); col.cellClass = () => t; }
    if (col.type !== 'number') { col.enableRowGroup = true; col.enablePivot = true; }
    return col;
  });
}

/**
 * drishti-chart's spec of a chart panel over rows already derived (grouped and combined).
 * @param {Object} d the panel's data (DataChart)
 * @param {Object} ds the dataset
 * @param {Object[]} rows
 * @returns {Object}
 */
export function chartSpec(d, ds, rows) {
  const y = list(d.y).filter((m) => m && m.field), m0 = y[0] || { field: '' };
  const label = (n) => { const f = ds.field(n); return (f && f.label) || n; };
  const fmt = m0.fmt || (ds.field(m0.field) || {}).fmt || 'number';
  const clean = rows.map((r) => { const o = {}; Object.keys(r).forEach((k) => { o[k] = isMasked(r[k]) ? null : r[k]; }); return o; });
  const base = { title: '', data: { rows: clean } };
  const type = d.type || 'bar';
  if (type === 'bar' || type === 'line' || type === 'area') {
    const s = Object.assign(base, { kind: type, x: { field: d.x, title: d.xLabel || label(d.x) }, y: { format: fmt, title: d.yLabel || '' } });
    if (d.by) { s.y.field = m0.field; s.series = { by: d.by }; } else { s.series = y.map((m) => ({ field: m.field, name: m.label || label(m.field) })); }
    if (d.stack === 'percent') { s.stack = 'percent'; } else if (d.stack === 'sum') { s.stack = true; }
    if (d.horizontal === true) { s.orient = 'horizontal'; }
    return s;
  }
  if (type === 'scatter') { return Object.assign(base, { kind: 'scatter', x: { field: d.x, title: d.xLabel || label(d.x) }, y: { field: m0.field, format: fmt, title: d.yLabel || label(m0.field) }, colour: d.by || undefined }); }
  if (type === 'pie' || type === 'donut') { return Object.assign(base, { kind: type, category: d.x, value: { field: m0.field, format: fmt } }); }
  if (type === 'heatmap') { return Object.assign(base, { kind: 'heatmap', x: { field: d.x, title: d.xLabel || label(d.x) }, y: d.by, value: { field: m0.field, format: fmt } }); }
  if (type === 'histogram') { return Object.assign(base, { kind: 'histogram', value: { field: m0.field, format: fmt }, bins: d.bins > 0 ? d.bins : 20 }); }
  return Object.assign(base, { kind: type, x: d.x, y: { field: m0.field, format: fmt } });
}

/** The words of a panel that cannot draw: in its body, never a blank. */
function words(body, ctx, key, vars, detail) {
  const b = stateBlock(ctx.doc, key === 'noDataset' || key === 'dataFailed' ? 'error' : 'empty', { text: say(ctx.messages, key, vars), detail: detail || null });
  body.appendChild(b);
  return { dispose() { b.remove(); } };
}

/**
 * A dataset kind's painter: finds its dataset, loads its library and its sheets, draws, follows the rows patches, and draws again when
 * the panel is replaced.
 * @param {string} lib the library
 * @param {function(Object, HTMLElement, Object, Object, Object): Object} make (lib, box, panel, ds, ctx) => {change(c), destroy()}
 */
export function datasetKind(lib, make) {
  return {
    paint(body, panel, ctx) {
      const d = panel.data || {}, ds = ctx.dataset(d.dataset);
      if (!ds) { return words(body, ctx, 'noDataset', { name: String(d.dataset) }); }
      const doc = ctx.doc;
      const box = h(doc, 'div', { cls: 'dv-ds dv-ds-' + panel.kind, attrs: { 'data-dataset': ds.name, 'aria-label': panel.title || panel.id } });
      const host = h(doc, 'div', { cls: 'dv-ds-host' });          // the library's own element (a grid makes its host .dg, height 100%)
      box.appendChild(host);
      body.appendChild(box);
      let note = ds.more > 0 ? h(doc, 'p', { cls: 'dv-more', text: say(ctx.messages, 'rowsLeft', { count: formatCount(ds.more) }) }) : null;
      if (note) { body.appendChild(note); }
      const cutNote = () => {       // an rdp table with more rows than the read limit: the notice says how many were read
        if (!ds.cut || panel.kind === 'grid') { return; }       // a grid pages the whole table from the server: only the panels that read the rows read the limit
        if (note) { note.remove(); }
        note = h(doc, 'p', { cls: 'dv-more dv-rdp-limit', attrs: { role: 'status' }, text: say(ctx.messages, 'rdpLimit', { shown: formatCount(ds.cut.shown), total: formatCount(ds.cut.total) }) });
        body.appendChild(note);
      };
      let drawn = null, gone = false, off = null;
      Promise.all([ctx.library(lib), ctx.styles(lib)]).then(([L]) => {
        if (gone) { return null; }
        return Promise.resolve(make(L, host, panel, ds, ctx)).then((inst) => {
          if (gone) { if (inst && inst.destroy) { inst.destroy(); } return; }
          drawn = inst;
          cutNote();
          off = ds.on((c) => { if (drawn && drawn.change) { drawn.change(c); } });
          box.setAttribute('data-drawn', '');
          ctx.emit('drawn', { panel: panel.id, kind: panel.kind });
        });
      }).catch((e) => { if (!gone) { host.textContent = ''; words(host, ctx, 'dataFailed', null, String(e && e.message || e)); } });
      return {
        /** @returns {Object} the drawing (the grid, tree or chart), for a host that needs it */
        component() { return drawn && drawn.component; },
        dispose() {
          gone = true;
          if (off) { off(); }
          if (drawn && drawn.destroy) { try { drawn.destroy(); } catch (e) { /* a library's teardown never stops the view's */ } }
          box.remove();
          if (note) { note.remove(); }
        }
      };
    }
  };
}

/**
 * Chart any table on a grid (the host's tableTools.chart): the grid's "Chart the range" (its context menu) opens the range as a chart in a
 * dialog beside the grid, the row's first column across. Without the tool the grid only raises chartRequested.
 * @param {Object} ctx the painter's context
 * @param {Object} panel
 * @param {Object[]} cols the grid's columns
 * @returns {?function(Object): void} drishti-grid's chart option
 */
export function gridChart(ctx, panel, cols) {
  if (!(ctx.tools || {}).chart) { return null; }
  return (detail) => {
    const g = detail && list(detail.ranges)[0], t = (detail && detail.table) || { columns: [], rows: [] };
    if (!g || !t.rows.length) { return; }
    const first = g.c1 === 0;                       // the range holds the first column: its cells are the row's label already
    const columns = first ? t.columns.slice() : [String((cols[0] && cols[0].header) || '')].concat(t.columns);
    const rows = t.rows.map((r) => (first ? r.slice(1) : r.slice()));
    const opener = ctx.root && ctx.root.ownerDocument ? ctx.root.ownerDocument.activeElement : null;
    ctx.chartTable({ title: panel.title || '', columns: columns, rows: rows }, opener).catch(() => null);   // silent: chartTable already emitted the view's error event
  };
}

/** The part that holds the makers of every dataset kind and every flow kind: loaded beside the bundle the first time a page draws one. */
const MAKERS_PART = 'drishti-views:makers';

/** A kind whose painter lives in the makers part: the dataset, the frame and the follow are here, the drawing is the part's. */
const lazyKind = (kind) => datasetKind(MAKERS_PART, (M, box, panel, ds, ctx) => M.make(kind, box, panel, ds, ctx));

for (const kind of DATASET_KINDS) { defineKind(kind, lazyKind(kind)); }
for (const kind of FLOW_KINDS) { defineKind(kind, lazyKind(kind)); }

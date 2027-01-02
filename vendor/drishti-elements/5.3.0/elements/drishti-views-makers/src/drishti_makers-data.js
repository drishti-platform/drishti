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
/* The makers of the dataset kinds (contract 1.1; live 1.2): grid, tree, chart and live. A maker draws a panel's dataset with its library, follows
   the rows patches, and answers {component, change(c), destroy()}; the frame, the dataset and the failure words are the bundle's datasetKind. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount } from '../../drishti-values/src/drishti_index.js';
import { say, valueText, rowKey, rowKeyField, keysInPage, derive, engineAgg } from '../../drishti-views-core/src/drishti_index.js';
import { gridColumns, gridChart, chartSpec } from '../../drishti-views-kinds/src/drishti_index.js';
import { paintChartPanel } from './drishti_makers-chartpanel.js';
import { liveChart, lastChoices } from './drishti_makers-livechart.js';
import { explorer, asksExplorer } from './drishti_makers-explorer.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

const SEP = '\u001f';

/**
 * A row's id and its data-dv-key for a panel (contract 1.13): the field the panel names as its row key (a row without it: the dataset's
 * key), else the dataset's key; the key goes into the page only for a panel whose rows carry it (keysInPage).
 * @returns {{id: function(Object, number): string, data: (function(Object): Object|undefined)}}
 */
function keyWays(panel, ds) {
  const f = rowKeyField(panel), id = f ? (r, i) => (r[f] === null || r[f] === undefined ? rowKey(r, ds.key, i) : String(r[f])) : (r, i) => rowKey(r, ds.key, i);
  return { id: id, data: keysInPage(panel) ? (r) => ({ dvKey: id(r, -1) }) : undefined };
}

/** A maker: the library it draws with and its function (lib, box, panel, dataset, ctx). */
export const maker = (lib, make) => ({ lib, make });

/** Calls fn once in the next animation frame however often it is asked. */
function later(ctx, fn) {
  let asked = false;
  return () => {
    if (asked) { return; }
    asked = true;
    const win = ctx.doc.defaultView, run = () => { asked = false; fn(); };
    if (win && win.requestAnimationFrame) { win.requestAnimationFrame(run); } else { setTimeout(run, 0); }
  };
}

/**
 * Bars in the cells of the columns that ask for one (contract 1.2 GridColumn.bar): drishti-grid-view's barCell against the column's largest
 * magnitude among the rows now held.
 * @param {Object} G drishti-grid-view
 * @param {Object[]} cols the grid's columns
 * @param {Object} d the panel's data
 * @param {function(): Object[]} rows the rows now held
 */
function withBars(G, cols, d, rows) {
  const barred = new Set(list(d.columns).filter((c) => c && c.bar === true).map((c) => c.field));
  if (!barred.size || typeof G.barCell !== 'function') { return cols; }
  return cols.map((c) => {
    if (!barred.has(c.field)) { return c; }
    const max = () => rows().reduce((m, r) => { const v = r && typeof r[c.field] === 'number' ? Math.abs(r[c.field]) : 0; return v > m ? v : m; }, 0) || 1;
    return Object.assign({}, c, { cellRenderer: G.barCell({ max: max }), cellClass: c.cellClass, bar: true });
  });
}

/** The grid's selection mode: several rows for a `select: multi` panel (contract 1.4) unless the view is past, else one. */
const selectMode = (ctx, panel) => (panel.select === 'multi' && !(ctx.readOnly && ctx.readOnly()) ? 'multiple' : 'single');
/** A past view shows no checkboxes on a multi panel; otherwise the grid's own. */
const selectBoxes = (ctx, panel) => (panel.select === 'multi' && ctx.readOnly && ctx.readOnly() ? false : undefined);

/** A rebind that drops rows drops their selection (a `select: multi` panel): the ones still held stay, the painter is told. */
function keepSelected(g, ctx, panel, ds) {
  if (panel.select !== 'multi' || !g.model.selection) { return; }
  const ids = g.model.selection.selectedIds(), held = new Set((Array.isArray(ds.held) ? ds.held : []).map((r, i) => rowKey(r, ds.key, i)));
  const keep = ids.filter((id) => held.has(id));
  if (keep.length !== ids.length) { g.model.selection.selectAll(keep); ctx.setSelection(panel.id, keep, { dataset: ds.name }); }
}

/** The row models a grid panel may name (contract 1.6 Grid.rowModel); a word besides these is left to the grid's default. */
const ROW_MODELS = Object.freeze(['columnar', 'client', 'auto']);

/** The columnar row model is the grid's default for rows in the page; it registers itself when its library is loaded (a host without it keeps plain rows). */
const withRowModels = (ctx, wanted) => (wanted === 'client' ? Promise.resolve() : Promise.resolve(ctx.library('drishti-grid-columnar')).catch(() => null) /* silent: without the columnar engine the table keeps its client row model */);

/**
 * The grid's pivot of a panel's `pivot` (Grid.pivot): rows, columns and values as written; a pivot that writes no value (pivot: true, or only fields) gets the
 * sum of the first figure of the dataset (the count of the first field when it has none), so there is something to regroup.
 * @param {Object} d the panel's data
 * @param {Object} ds the dataset
 * @returns {?Object} drishti-grid's pivot option, or null when the panel writes none
 */
function pivotOf(d, ds) {
  const p = d.pivot;
  if (!p || typeof p !== 'object') { return null; }
  let values = list(p.values).filter((m) => m && m.field).map((m) => Object.assign({ colId: m.field, agg: engineAgg(m.agg || 'sum') }, m.label ? { as: m.label } : {}));
  if (!values.length) {
    const cols = list(d.columns).map((c) => c && c.field).filter(Boolean), fs = cols.length ? cols : list(ds.fields).map((f) => f.name);
    const num = fs.find((n) => (ds.field(n) || {}).type === 'number');
    values = num ? [{ colId: num, agg: 'sum' }] : fs.length ? [{ colId: fs[0], agg: 'count' }] : [];
    if (!values.length) { return null; }
  }
  return { rows: list(p.rows), columns: list(p.columns), filters: [], values: values };
}

const grid = maker('drishti-grid-view', (G, box, panel, ds, ctx) => ds.source().then((src) => withRowModels(ctx, panel.data && panel.data.rowModel).then(() => src)).then((src) => {
  const d = panel.data, k = keyWays(panel, ds);
  const o = { columns: withBars(G, gridColumns(d, ds), d, () => (Array.isArray(src) ? ds.held || src : [])), layout: 'wells', density: ctx.density || 'compact', rowSelection: selectMode(ctx, panel), checkboxes: selectBoxes(ctx, panel),
    getRowId: k.id, getRowData: k.data };
  const chart = gridChart(ctx, panel, o.columns);
  if (chart) { o.chart = chart; }
  if (typeof d.rowModel === 'string' && ROW_MODELS.indexOf(d.rowModel) >= 0 && Array.isArray(src)) { o.rowModel = d.rowModel; }   // rows held in the page; a server source is its own model
  if (Array.isArray(src)) { o.rows = src; } else { o.datasource = src; if (ds.def.pages && ds.def.pages.size > 0) { o.blockSize = ds.def.pages.size; } }
  const pv = pivotOf(d, ds);
  if (pv && (panel.kind === 'live' || list(d.pivot.values).length || asksExplorer(panel.kind, d))) { o.pivot = pv; }
  const g = new G.Grid(box, o);
  if (list(d.group).length) { g.model.setRowGroups(list(d.group)); }
  if (list(d.sort).length) { g.model.setSortModel(list(d.sort).map((s) => ({ colId: s.field, sort: s.desc ? 'desc' : 'asc' }))); }
  g.refresh();
  g.on('selectionChanged', () => {
    const ids = g.model.selection && g.model.selection.selectedIds ? g.model.selection.selectedIds() : [];
    ctx.setSelection(panel.id, ids, { dataset: ds.name });
  });
  const ex = o.pivot && asksExplorer(panel.kind, d) ? explorer({ G: g, host: box, panel: panel, ds: ds, ctx: ctx, chartLib: () => ctx.library('drishti-chart-core') }) : null;   // the field bar and the chart of the pivot (Rachana 1.7 `pivot`)
  return {
    component: g,
    change(c) {
      if (c.reset) { g.setRows(ds.held); } else { g.applyChanges({ add: c.add, update: c.update, remove: c.remove }); }
      keepSelected(g, ctx, panel, ds);
    },
    destroy() { if (ex) { ex.destroy(); } if (panel.select === 'multi') { ctx.setSelection(panel.id, []); } g.destroy(); }
  };
}));

function pathOf(v) {
  if (Array.isArray(v)) { return v.map(String); }
  return v === null || v === undefined ? [] : String(v).split('/').filter(Boolean);
}

const tree = maker('drishti-tree-core', (T, box, panel, ds, ctx) => ds.rows().then((rows) => {
  const d = panel.data;
  const measures = list(d.measures).filter((m) => m && m.field).map((m) => {
    const f = ds.field(m.field) || {}, fmt = m.fmt || f.fmt;
    return { field: m.field, label: m.label || f.label || m.field, format: (v) => valueText(v, fmt, 'number'), additive: m.agg !== 'min' && m.agg !== 'max' && m.agg !== 'avg' };
  });
  const options = () => ({ data: { rows: ds.held || rows, idField: d.node, parentField: d.parent || 'parent', labelField: d.label || d.node,
    getPath: d.path ? (r) => pathOf(r[d.path]) : undefined, measures: measures }, mode: d.mode || 'grid', toneField: d.toneBy || undefined, density: ctx.density || 'compact',
  title: panel.title || '', label: panel.title || panel.id, openDepth: d.open === -1 ? -1 : d.open > 0 ? d.open : 1,
  grid: keysInPage(panel) ? { rowData: (r) => ({ dvKey: r.__id }) } : undefined });
  let t = new T.Tree(box, options());
  const redraw = later(ctx, () => { const mode = t.mode; t.destroy(); box.textContent = ''; t = new T.Tree(box, Object.assign(options(), mode ? { mode: mode } : {})); });
  return { get component() { return t; }, change: redraw, destroy() { t.destroy(); } };
}));

const chart = maker('drishti-chart-core', (C, box, panel, ds, ctx) => (lastChoices(panel.data) && ds.def.live ? liveChart(C, box, panel, ds, ctx) : ds.rows().then((rows) => {
  const d = panel.data, q = { x: d.x, by: d.by, split: d.split, y: list(d.y).concat(list(d.secondary)).concat(d.highlight ? [{ field: d.highlight, agg: (list(d.y)[0] || {}).agg }] : []),
    carry: [d.toneBy, d.selected].filter(Boolean), limit: d.limit || 0 };
  const win = ctx.doc.defaultView;
  if (!win.echarts) { throw new Error('no chart engine'); }
  const derived = () => derive(ds.held || rows, q);
  // the one option builder is the report part's: it takes the types it draws (R.viaReport); a histogram and a scatter keep drishti-chart's own kinds
  return Promise.all([ctx.library('drishti-chart-report'), ctx.library('drishti-chart-kinds')]).then(([R]) => {
    if (!R.viaReport(d)) { return drawnByChart(C, box, panel, ds, ctx, d, q, rows); }
    const p = paintChartPanel(R, C, box, panel, ds, ctx, derived);
    return Object.assign(p, { change: later(ctx, p.change) });
  });
})));

/** A chart drawn by drishti-chart's own kinds (a histogram, a scatter, and the types the report part does not take as written). */
function drawnByChart(C, box, panel, ds, ctx, d, q, rows) {
  const c = new C.Chart(box, chartSpec(d, ds, derive(ds.held || rows, q)), { density: ctx.density || 'compact', height: (panel.height || 0) > 0 ? Math.max(160, panel.height * 32) : 280 });
  const redraw = later(ctx, () => { c.setSpec(chartSpec(d, ds, derive(ds.held || rows, q))); });
  return { component: c, change: redraw, destroy() { c.destroy(); } };
}

/**
 * The live kind (contract 1.2): a grid over a live table of the Data Protocol. The dataset's live reference names the table, the window,
 * top and the filter; options.tables(ref) (the page's: drishti-rachana's liveTables over its DataClient) answers page(query) and
 * follow(after, keys, top, onPatch, onGap). The first window is read in the panel's order, the grid subscribes with its keys, each patch
 * (PROTOCOL 8.1, 16: reset, remove by key lists, update, add, total, top) is applied as one transaction (changed cells tick), rows past
 * the window leave from the bottom and the window follows the rows shown; a gap reads the page again. Nothing here decides rights.
 */
const live = maker('drishti-grid-live', (L, box, panel, ds, ctx) => ctx.library('drishti-grid-view').then((V) => {
  const G = Object.assign({}, V, L);
  const d = panel.data, ref = ds.def.live || {}, t = ctx.tables(ref);
  if (!t) { throw new Error(say(ctx.messages, 'noTables', { name: String(ref.table) })); }
  const size = ref.window > 0 ? ref.window : 200, key = ds.key;
  const sort = list(d.sort).map((s) => ({ col: s.field, dir: s.desc ? 'desc' : 'asc' }));
  const query = Object.assign({ limit: size }, sort.length ? { sort: sort } : {}, ref.filter ? { filter: ref.filter } : {});
  const held = new Map();
  const idOf = (r) => rowKey(r, key, -1), k = keyWays(panel, ds);         // a live row keeps the dataset's key (its patches remove by it)
  const keysOf = () => Array.from(held.values()).map((r) => key.map((k) => r[k]));
  const note = h(ctx.doc, 'p', { cls: 'dv-more dv-live-count', attrs: { 'aria-live': 'polite' } });
  box.parentNode.insertBefore(note, box.nextSibling);
  const lane = h(ctx.doc, 'div', { cls: 'dv-live-lane' }), editLane = h(ctx.doc, 'div', { cls: 'dv-live-edit' });   // the notices (paused, "N new") and the edit (status, reason, record)
  note.parentNode.insertBefore(lane, note.nextSibling);
  lane.parentNode.insertBefore(editLane, lane.nextSibling);
  const mode = ref.edit === 'cells' || ref.edit === 'beside' ? ref.edit : null;
  const schemaOf = () => (typeof t.schema === 'function' ? Promise.resolve().then(() => t.schema()).then((s) => s || null, () => null) : Promise.resolve(null));
  let g = null, f = null, total = null, gone = false, edit = null, notices = null, timer = null, ex = null;
  const count = () => { note.textContent = say(ctx.messages, 'liveRows', { shown: formatCount(held.size), total: formatCount(total === null ? held.size : total) }); };
  const labelOf = (name) => { const x = ds.field(name); return (x && x.label) || name; };
  const idsOf = (p) => list(p.remove).map((k) => (Array.isArray(k) ? k.map((x) => (x === null || x === undefined ? '' : String(x))).join(SEP) : String(k))).concat(list(p.update).concat(list(p.add)).map(idOf));
  const apply = (p) => {
    if (!p || gone) { return; }
    let moved = false;
    const scrolled = g && g.body && g.body.scroller ? g.body.scroller.scrollTop : 0;       // how far the page is scrolled down, before the rows arrive
    if (Array.isArray(p.reset)) { held.clear(); p.reset.forEach((r) => held.set(idOf(r), Object.assign({}, r))); moved = true; }
    list(p.remove).forEach((k) => { if (held.delete(Array.isArray(k) ? k.map((x) => (x === null || x === undefined ? '' : String(x))).join(SEP) : String(k))) { moved = true; } });
    const update = [], top = new Set(list(p.top).map((k) => (Array.isArray(k) ? k.map(String).join(SEP) : String(k)))), first = [];
    let fresh = 0;
    list(p.update).concat(list(p.add)).forEach((r) => {
      const id = idOf(r), was = held.get(id);
      if (was) { const n = Object.assign({}, was, r); held.set(id, n); update.push(n); if (top.has(id)) { first.push(id); } } else { held.set(id, Object.assign({}, r)); if (top.has(id)) { first.push(id); fresh++; } moved = true; }
    });
    if (first.length) {                                             // a newest-first order: listed rows go on top, in the patch's order
      const rest = Array.from(held.entries()).filter((e) => first.indexOf(e[0]) < 0);
      const order = first.map((id) => [id, held.get(id)]).concat(rest);
      held.clear();
      order.forEach((e) => held.set(e[0], e[1]));
      moved = true;
    }
    if (edit) { if (Array.isArray(p.reset)) { edit.reset(); } else { edit.patched(idsOf(p)); } }     // the table's patch: what was pending is settled
    if (typeof p.total === 'number') { total = p.total; }
    while (held.size > size) { held.delete(Array.from(held.keys())[held.size - 1]); }   // past the window: the bottom rows leave
    if (moved) { g.setRows(Array.from(held.values())); } else if (update.length) { g.applyChanges({ update: update }); }   // ticks flash
    if (moved && f) { f.window(keysOf(), !!ref.top); }
    if (notices && fresh) { notices.arrived(fresh, scrolled); }
    count();
  };
  const drop = (id) => { if (held.delete(id) && g) { g.setRows(Array.from(held.values())); if (f) { f.window(keysOf(), !!ref.top); } count(); } };
  const showSchema = (schema) => {
    if (!notices) { notices = new G.LiveNotices(lane, { scroller: () => (g && g.body ? g.body.scroller : null) }); }
    notices.state(schema);
    const spec = G.writeSpec(schema);
    if (mode && spec && !edit && G.LiveEdit) {
      edit = new G.LiveEdit(editLane, { spec: spec, mode: mode, table: t, idOf: idOf, rowOf: (id) => held.get(id) || null, drop: drop, label: labelOf, grid: () => g });
    } else if (edit && !spec) { edit.lockAll = 'You may no longer edit this table'; }
  };
  const read = () => Promise.all([schemaOf(), t.page(query)]).then((both) => {
    const schema = both[0], page = both[1];
    if (gone) { return; }
    showSchema(schema);
    if (edit) { edit.reset(); }
    held.clear();
    list(page.rows).slice(0, size).forEach((r) => held.set(idOf(r), Object.assign({}, r)));
    total = typeof page.total === 'number' ? page.total : null;
    if (g) { g.setRows(Array.from(held.values())); } else {
      const cols = withBars(G, gridColumns(d, ds), d, () => Array.from(held.values()));
      const pv = pivotOf(d, ds);                                      // Rachana 1.7 `pivot`: the pivot of the window the panel follows
      g = new G.Grid(box, Object.assign({ columns: edit ? cols.map((c) => edit.column(c)) : cols, layout: 'wells', density: ctx.density || 'compact',
        rowSelection: selectMode(ctx, panel), checkboxes: selectBoxes(ctx, panel), getRowId: (r) => idOf(r), getRowData: k.data, rows: Array.from(held.values()), chart: gridChart(ctx, panel, cols) || undefined }, pv ? { pivot: pv } : {}, edit ? edit.gridOptions() : {}));
      if (pv && asksExplorer(panel.kind, d) && !ex) { ex = explorer({ G: g, host: box, panel: panel, ds: ds, ctx: ctx, chartLib: () => ctx.library('drishti-chart-core') }); }
      if (list(d.group).length) { g.model.setRowGroups(list(d.group)); }   // the rows keep the host's order (the query's sort)
      g.refresh();
      g.on('selectionChanged', () => {
        const ids = g.model.selection && g.model.selection.selectedIds ? g.model.selection.selectedIds() : [];
        if (edit) { edit.select(ids); }
        ctx.setSelection(panel.id, ids, { dataset: ds.name });
      });
    }
    count();
    if (f) { f.stop(); }
    f = page.version ? t.follow(page.version, keysOf(), !!ref.top, apply, () => { f = null; if (!gone) { read(); } }) : null;
    if (!timer && typeof t.schema === 'function') {                 // the paused and stale banners follow the table's schema
      const every = () => { timer = ctx.doc.defaultView.setTimeout(() => { schemaOf().then((s) => { if (!gone && s) { showSchema(s); } }).then(() => { if (!gone) { every(); } }); }, ctx.schemaEvery); };
      every();
    }
  });
  return read().then(() => ({
    get component() { return g; },
    change() { /* a live dataset is changed by its table's patches, never by the view's rows op */ },
    destroy() { gone = true; if (timer) { ctx.doc.defaultView.clearTimeout(timer); } if (f) { f.stop(); } if (edit) { edit.destroy(); } if (notices) { notices.destroy(); } if (ex) { ex.destroy(); } if (panel.select === 'multi') { ctx.setSelection(panel.id, []); } if (g) { g.destroy(); } note.remove(); lane.remove(); editLane.remove(); }
  }));
}));


export const DATA_MAKERS = Object.freeze({ grid, live, tree, chart });

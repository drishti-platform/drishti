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
/* The kinds of contract 1.4 that read a dataset and draw a flow: spans (a trace, a Gantt chart or a timeline: drishti-tree), sequence (a sequence
   diagram: drishti-tree's sequence part), thread (a discussion: this library's threads part) and board (cards in columns: its board part). One helper
   (flow) finds the dataset, names the fields the panel needs (a missing one is said in words, never a blank), loads the library or part and adopts
   its sheet into the shadow root, mounts, follows the dataset's rows patches by transaction (a reset mounts again) and raises the panel's row event
   exactly as a grid does ({panel, dataset, keys}). A restricted value passes through untouched: the components draw the one chip. */
import { defineKind } from './drishti_views-kinds.js';
import { datasetKind } from './drishti_views-datakinds.js';
import { valueText } from './drishti_views-data.js';

/** The kinds this module registers (contract 1.4). */
export const FLOW_KINDS = Object.freeze(['spans', 'sequence', 'thread', 'board']);

/** The fields each kind must name (a field of the dataset). */
export const FLOW_REQUIRED = Object.freeze({ spans: ['id', 'start', 'label'], sequence: ['id', 'from', 'at', 'label'], thread: ['id', 'author', 'at', 'body'], board: ['id', 'column', 'title'] });

const list = (x) => (Array.isArray(x) ? x : []);

/** The panel keys that name a field of the dataset. */
const FIELD_KEYS = ['id', 'start', 'end', 'parent', 'label', 'status', 'kind', 'after', 'from', 'to', 'at', 'critical', 'author', 'thread', 'role', 'state', 'labels', 'body', 'column', 'title', 'lane', 'measure'];

/** The fields every kind needs, and the ones it was given, checked against the dataset. Throws the words. */
function need(kind, d, ds) {
  const missing = FLOW_REQUIRED[kind].filter((k) => typeof d[k] !== 'string' || !d[k]);
  if (missing.length) { throw new Error('a ' + kind + ' panel needs ' + missing.map((k) => '"' + k + '"').join(', ') + ' (field names of its dataset)'); }
  const names = ds.fields ? ds.fields.map((f) => f.name) : [];
  const bad = names.length ? FIELD_KEYS.filter((k) => typeof d[k] === 'string' && d[k] && names.indexOf(d[k]) < 0) : [];
  if (bad.length) { throw new Error('the dataset "' + ds.name + '" has no field "' + d[bad[0]] + '" (named by ' + bad[0] + ')'); }
}

/** Calls the component's transaction with whole rows, or mounts again after a reset. */
function follow(rowsOf, tx, remount) {
  return (c) => {
    if (c.reset) { remount(); return; }
    tx({ add: list(c.add).map(rowsOf), update: list(c.update).map(rowsOf), remove: list(c.remove) });
  };
}

function flow(kind, lib, make) {
  return datasetKind(lib, (L, box, panel, ds, ctx) => ds.rows().then((rows) => {
    const d = panel.data || {};
    need(kind, d, ds);
    const raise = (id) => { ctx.emit('select', { panel: panel.id, dataset: ds.name, keys: [String(id)] }); };
    return make(L, box, panel, ds, ctx, d, raise);
  }));
}

const asList = (v) => (Array.isArray(v) ? v : (typeof v === 'string' && v ? v.split(',').map((x) => x.trim()).filter(Boolean) : []));

/** @returns {Promise<Object[]>} the rows of another dataset a panel names (participants, counts) */
const other = (ctx, name) => { const o = ctx.dataset(name); return o ? o.rows().then((r) => o.held || r) : Promise.reject(new Error('the dataset "' + name + '" is not in the view')); };

const spans = flow('spans', 'drishti-tree', (T, box, panel, ds, ctx, d, raise) => {
  const measures = list(d.measures).filter((m) => m && m.field).map((m) => {
    const f = ds.field(m.field) || {}, fmt = m.fmt || f.fmt;
    return { field: m.field, label: m.label || f.label || m.field, additive: m.additive !== false, format: (v) => valueText(v, fmt, 'number') };
  });
  const row = (r) => ({ id: String(r[d.id]), label: r[d.label], start: r[d.start], end: d.end ? (r[d.end] === undefined ? null : r[d.end]) : null, parent: d.parent && r[d.parent] !== null && r[d.parent] !== undefined && r[d.parent] !== '' ? String(r[d.parent]) : undefined,
    status: d.status ? r[d.status] : undefined, kind: d.kind ? r[d.kind] : undefined, after: d.after ? asList(r[d.after]) : undefined, values: Object.assign({}, ...measures.map((m) => ({ [m.field]: r[m.field] }))) });
  let sp = null;
  const mount = () => {
    if (sp) { sp.destroy(); }
    box.textContent = '';
    sp = new T.Spans(box, { rows: (ds.held || []).map(row), mode: d.mode || 'tree', measures: measures, tones: d.tones || undefined, label: panel.title || panel.id, density: ctx.density || 'compact', liveMs: 0 });
    sp.events.on('select', (e) => raise(e && (e.id !== undefined ? e.id : e.span && e.span.id)));
  };
  mount();
  return { get component() { return sp; }, change: follow(row, (t) => sp.applyTransaction(t), mount), destroy() { if (sp) { sp.destroy(); } } };
});

const sequence = flow('sequence', 'drishti-tree:sequence', (S, box, panel, ds, ctx, d, raise) => {
  const row = (r) => ({ id: String(r[d.id]), from: String(r[d.from]), to: d.to && r[d.to] !== null && r[d.to] !== undefined && r[d.to] !== '' ? String(r[d.to]) : undefined, at: r[d.at], label: r[d.label],
    kind: d.kind ? r[d.kind] : undefined, status: d.status ? r[d.status] : undefined });
  const people = d.participants ? other(ctx, d.participants.dataset) : Promise.resolve(null);
  let q = null;
  const mount = (parts) => {
    if (q) { q.destroy(); }
    box.textContent = '';
    const o = { events: (ds.held || []).map(row), axis: d.axis || 'ordinal', statuses: d.statuses || undefined, density: ctx.density || 'compact' };
    if (d.critical) { o.critical = (ds.held || []).filter((r) => r[d.critical] === true).map((r) => String(r[d.id])); }
    if (parts) { const p = d.participants; o.participants = parts.map((r) => ({ id: String(r[p.id]), label: r[p.label], group: p.group && r[p.group] !== null && r[p.group] !== undefined ? String(r[p.group]) : undefined })); }
    q = new S.Sequence(box, o);
    q.on('select', (e) => { if (e && e.id !== undefined && e.id !== null) { raise(e.id); } });
  };
  return people.then((parts) => {
    mount(parts);
    return { get component() { return q; }, change: follow(row, (t) => q.applyTransaction(t), () => mount(parts)), destroy() { if (q) { q.destroy(); } } };
  });
});

const thread = flow('thread', 'drishti-views:threads', (P, box, panel, ds, ctx, d, raise) => {
  const row = (r) => ({ id: String(r[d.id]), thread: d.thread ? r[d.thread] : undefined, author: r[d.author], role: d.role ? r[d.role] : undefined, at: r[d.at], body: r[d.body], state: d.state ? r[d.state] : undefined, labels: d.labels ? asList(r[d.labels]) : undefined });
  let t = null;
  const mount = () => {
    if (t) { t.destroy(); }
    box.textContent = '';
    t = new P.Threads(box, { messages: (ds.held || []).map(row), states: d.states || undefined, markup: d.markup === 'plain' ? 'plain' : 'basic', label: panel.title || panel.id, density: ctx.density || 'compact', open: 'all' });
    t.on('select', (e) => raise(e.id));
  };
  mount();
  return { get component() { return t; }, change: follow(row, (x) => t.applyTransaction(x), mount), destroy() { if (t) { t.destroy(); } } };
});

const board = flow('board', 'drishti-views:board', (P, box, panel, ds, ctx, d, raise) => {
  if (!Array.isArray(d.columns) || !d.columns.length) { throw new Error('a board panel needs "columns": a list of {value, label}'); }
  const f = ds.field(d.measure) || {}, fmt = d.fmt || f.fmt;
  const counts = d.counts ? other(ctx, d.counts.dataset).then((rs) => {
    const c = d.counts, out = {};
    rs.forEach((r) => { const n = Number(r[c.count]); if (c.lane) { const l = String(r[c.lane]); (out[l] = out[l] || {})[String(r[c.column])] = n; } else { out[String(r[c.column])] = n; } });
    return out;
  }) : Promise.resolve(undefined);
  let b = null;
  const mount = (cnt) => {
    if (b) { b.destroy(); }
    box.textContent = '';
    b = new P.Board(box, { rows: (ds.held || []).map((r) => Object.assign({}, r)), key: d.id, columns: { field: d.column, order: d.columns.map((c) => String(c.value)), labels: Object.assign({}, ...d.columns.map((c) => ({ [String(c.value)]: c.label }))) },
      lanes: d.lane ? { field: d.lane } : undefined, card: { title: d.title, chips: list(d.chips), measure: d.measure ? { field: d.measure, format: (v) => valueText(v, fmt, 'number') } : undefined },
      counts: cnt, label: panel.title || panel.id, density: ctx.density || 'compact', paged: !!ds.windowed });
    b.on('select', (e) => raise(e.id));
  };
  return counts.then((cnt) => {
    mount(cnt);
    return { get component() { return b; }, change: follow((r) => Object.assign({}, r), (t) => b.applyTransaction(t), () => mount(cnt)), destroy() { if (b) { b.destroy(); } } };
  });
});

defineKind('spans', spans);
defineKind('sequence', sequence);
defineKind('thread', thread);
defineKind('board', board);

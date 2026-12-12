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
/* The gallery's demos of drishti-tree (every mode: the tree grid, the org chart, the sunburst and the icicle; the edit mode with its
   proposal; a lineage drawn as an org chart with a second parent). The hierarchies are
   synthetic and made here; a stand-in server answers the non-additive figures (never the children's sum) and Explain. The options
   panel is made from TreeOptions' JSDoc; the event log listens to TREE_EVENTS. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const SCALARS = ['mode', 'density', 'title', 'editable', 'openDepth', 'sizeBy', 'colourBy'];

  function typed(values, names) {
    const o = {};
    names.forEach((n) => { if (values[n] !== undefined && values[n] !== '') { o[n] = values[n]; } });
    return o;
  }

  /** A deterministic company: four divisions, their departments and teams (headcount and cost add up; engagement and budget use do not). */
  function company(ctx) {
    return ctx.memo('tree-company', () => {
      let seed = 5;
      const rnd = () => { seed = (seed * 16807) % 2147483647; return seed / 2147483647; };
      const DIV = { ENG: ['Engineering', ['Platform', 'Apps', 'Data']], OPS: ['Operations', ['Support', 'Logistics']], SAL: ['Sales', ['Americas', 'EMEA', 'APAC']], FIN: ['Finance', ['Accounting', 'Planning']] };
      const rows = [{ id: 'CO', label: 'Company (synthetic)', kind: 'company' }], teams = {};
      Object.keys(DIV).forEach((d) => {
        rows.push({ id: d, parent: 'CO', label: DIV[d][0], kind: 'division' });
        DIV[d][1].forEach((dep, i) => {
          const id = d + '-' + (i + 1);
          rows.push({ id: id, parent: d, label: dep, kind: 'department' });
          for (let t = 1; t <= 3; t++) {
            const hc = 4 + Math.floor(rnd() * 26), budget = hc * (90 + rnd() * 60) * 1e3;
            const r = { id: id + '-T' + t, parent: id, label: dep + ' team ' + t, kind: 'team', headcount: hc, cost: Math.round(budget * (0.75 + rnd() * 0.4)), budget: Math.round(budget),
              engagement: Math.round((55 + rnd() * 40) * 10) / 10 };
            r.use = Math.round(r.cost / r.budget * 1000) / 1000;
            teams[r.id] = r;
            rows.push(r);
          }
        });
      });
      const kids = {};
      rows.forEach((r) => { if (r.parent) { (kids[r.parent] = kids[r.parent] || []).push(r.id); } });
      const sum = (id, f) => (teams[id] ? teams[id][f] : kids[id].reduce((a, k) => a + sum(k, f), 0));
      const eng = (id) => (teams[id] ? teams[id].engagement : Math.round(kids[id].reduce((a, k) => a + eng(k) * sum(k, 'headcount'), 0) / sum(id, 'headcount') * 10) / 10);
      const used = (id) => Math.round(sum(id, 'cost') / sum(id, 'budget') * 1000) / 1000;
      const said = (u) => (u > 1 ? 'over' : u >= 0.9 ? 'near' : 'within');            // the stand-in server's status; the tree only shows it
      const server = (reqs) => new Promise((resolve) => setTimeout(() => resolve(reqs.map((r) => ({ id: r.id, values: { engagement: eng(r.id), use: used(r.id), useStatus: said(used(r.id)) } }))), 20));
      const explain = (c) => ({ title: (c.measure || 'Node') + ' · ' + c.label, value: c.text, scope: c.path.join(' › '),
        steps: c.additive ? [{ label: 'Its teams added up', value: c.text }] : [{ label: 'Weighted by headcount, by the server', value: c.text }, { label: 'The children\'s figures', value: (kids[c.id] || []).length + ' parts' }],
        note: c.additive ? null : 'Not additive: the server computes it for the node; it is never the sum of the children.' });
      const measures = [{ field: 'headcount', label: 'Headcount', format: 'integer' }, { field: 'cost', label: 'Cost', format: 'money' },
        { field: 'engagement', label: 'Engagement', format: 'number', additive: false, childSum: false },
        { field: 'use', label: 'Budget use', format: 'percent', additive: false, bar: { max: 1, status: 'useStatus', tones: { within: 'good', near: 'warn', over: 'bad' } } }];
      return { rows: rows, measures: measures, server: server, explain: explain };
    });
  }

  /** A lineage: sources, tables, models, reports; one table also read from a second source (a DAG). */
  function lineage() {
    return [{ id: 'LAKE', label: 'Lake', kind: 'lake' },
      { id: 'S1', parent: 'LAKE', label: 'Orders feed', kind: 'source', rows: 120000 }, { id: 'S2', parent: 'LAKE', label: 'Reference data', kind: 'source', rows: 40000 },
      { id: 'T1', parent: 'S1', label: 'orders', kind: 'table', rows: 118000 }, { id: 'T2', parent: 'S2', label: 'customers', kind: 'table', rows: 38000, also: ['S1'] },
      { id: 'M1', parent: 'T1', label: 'Sales model', kind: 'model', rows: 9000 }, { id: 'M2', parent: 'T2', label: 'Customer model', kind: 'model', rows: 2000 },
      { id: 'R1', parent: 'M1', label: 'Daily sales', kind: 'report', rows: 300 }, { id: 'R2', parent: 'M2', label: 'Churn report', kind: 'report', rows: 120 }];
  }

  function mountTree(host, b) {
    const el = host.ownerDocument.createElement(b.tag);
    Object.keys(b.attrs || {}).forEach((k) => { if (b.attrs[k] !== undefined && b.attrs[k] !== null && b.attrs[k] !== '') { el.setAttribute(k, String(b.attrs[k])); } });
    host.appendChild(el);
    el.options = b.options;
    return { target: el, element: el, ready: el.tree ? el.tree.askNow() : Promise.resolve(), destroy: () => el.remove() };
  }

  function treeDemo(spec) {
    return Object.assign({
      library: 'drishti-tree-core', kind: 'element', about: 'drishti_tree-view.js', types: ['TreeOptions'], events: ['TREE_EVENTS'], keys: ['drishti_tree-io.js'], ag: false,
      mount: function (host, values, ctx) { return mountTree(host, this.build(values, ctx)); },
      sutra: () => null
    }, spec);
  }

  function companyBuild(values, ctx, more) {
    const c = company(ctx);
    const data = { rows: c.rows, measures: c.measures };
    const o = Object.assign({ data: data, serverMeasures: c.server, explain: c.explain, download: ctx.download, link: { channel: 'gallery-tree' } }, typed(values, SCALARS.filter((n) => n !== 'mode' && n !== 'density')), more);
    const names = new Map([[c.rows, 'rows'], [c.measures, 'measures'], [c.server, 'serverMeasures'], [c.explain, 'explain'], [ctx.download, 'download']]);
    return { tag: 'drishti-tree', ctor: 'Tree', library: 'drishti-tree-core', attrs: { mode: values.mode, density: values.density }, options: o, jsOptions: typed(values, ['mode', 'density']),
      names: names, given: Array.from(new Set(names.values())) };
  }

  demos.push(treeDemo({
    id: 'tree', title: 'Tree', summary: 'Hierarchies in four modes of one component: the tree grid (the default, on drishti-grid\'s tree data), the org chart, the sunburst and the icicle. Search with breadcrumbs, measures with non-additive ones (◆) asked of the server and never summed, Explain, linked selection, export, keyboard.',
    values: { mode: 'grid', density: 'compact', title: 'Company', openDepth: 1 },
    examples: [{ title: 'The tree grid (the default)', values: {} }, { title: 'The org chart ', values: { mode: 'org' } }, { title: 'The sunburst, sized by headcount ', values: { mode: 'sunburst' } },
      { title: 'The icicle, sized by cost', values: { mode: 'icicle', sizeBy: 'cost' } }, { title: 'Terminal density, everything open', values: { density: 'terminal', openDepth: -1 } }],
    build: function (values, ctx) { return companyBuild(values, ctx); }
  }));

  ['sunburst', 'icicle'].forEach((mode) => demos.push(treeDemo({
    id: mode, title: mode === 'sunburst' ? 'Sunburst' : 'Icicle', summary: 'Size by an additive measure, colour by a non-additive one read per node: click a part to select, Zoom in and out from the side panel.',
    values: { mode: mode, density: 'compact', title: 'Company', openDepth: -1 }, examples: [{ title: 'Sized by headcount', values: {} }, { title: 'Sized by cost', values: { sizeBy: 'cost' } }],
    build: function (values, ctx) { return companyBuild(values, ctx); }
  })));

  demos.push(treeDemo({
    id: 'tree-edit', title: 'Tree: propose a change', summary: 'The edit mode: drag a node onto its new parent (or pick it from "Move to"); the moves collect into one proposal for another person to approve (four eyes). Nothing changes until the host applies it.',
    values: { mode: 'org', density: 'compact', title: 'Company', editable: true, openDepth: 1 },
    examples: [{ title: 'Re-parent in the org chart', values: {} }, { title: 'Re-parent in the tree grid', values: { mode: 'grid' } }],
    build: function (values, ctx) { return companyBuild(values, ctx, { proposalNote: 'Approver: anyone in HR but the proposer · impact: 2 reports' }); },
    mount: function (host, values, ctx) {
      const m = mountTree(host, this.build(values, ctx));
      if (m.element.tree) { m.element.tree.setEditing(true); }
      return m;
    }
  }));

  demos.push(treeDemo({
    id: 'tree-lineage', title: 'Tree: a lineage', summary: 'Sources, tables, models and reports drawn as an org chart; a node read from two parents is marked ⧉ and its second link is dashed.',
    values: { mode: 'org', density: 'compact', title: 'Lineage', openDepth: -1 },
    examples: [{ title: 'The lineage', values: {} }, { title: 'As a tree grid', values: { mode: 'grid' } }],
    build: function (values, ctx) {
      const rows = ctx.memo('tree-lineage', lineage), data = { rows: rows, measures: [{ field: 'rows', label: 'Rows', format: 'integer' }] };
      const o = Object.assign({ data: data, download: ctx.download }, typed(values, SCALARS.filter((n) => n !== 'mode' && n !== 'density')));
      const names = new Map([[rows, 'rows'], [ctx.download, 'download']]);
      return { tag: 'drishti-tree', ctor: 'Tree', library: 'drishti-tree-core', attrs: { mode: values.mode, density: values.density }, options: o, jsOptions: typed(values, ['mode', 'density']), names: names, given: Array.from(new Set(names.values())) };
    }
  }));
  /** A synthetic load run as a trace: a job, its steps and calls, one still running, markers on the way; figures with a non-additive p99. */
  function loadRun(ctx) {
    return ctx.memo('spans-run', () => {
      const rows = [{ id: 'run', label: 'Nightly load (synthetic)', kind: 'job', start: 0, end: 9200, status: 'ok', values: { rows: 1180000, p99: 41 } }];
      const step = (id, label, start, end, rowsN, p99, extra) => rows.push(Object.assign({ id: id, parent: 'run', label: label, kind: 'step', start: start, end: end, status: 'ok', values: { rows: rowsN, p99: p99 } }, extra || {}));
      step('read', 'Read files', 0, 2400, 1180000, 12, { markers: [{ at: 1500, label: 'slow disk', tone: 'warn' }] });
      step('parse', 'Parse', 2400, 5200, 1180000, 33, { after: ['read'] });
      step('write', 'Write the table', 5200, 8700, 1180000, 41, { after: ['parse'], status: 'warn' });
      step('index', 'Build the index', 5200, null, 0, 9, { after: ['parse'] });
      [['c1', 'part 1', 5200, 6400], ['c2', 'part 2', 6400, 7600], ['c3', 'part 3', 7600, 8700]].forEach((c, i) => rows.push({ id: c[0], parent: 'write', label: c[1], kind: 'call', start: c[2], end: c[3],
        status: i === 1 ? 'failed' : 'ok', after: i ? ['c' + i] : [], values: { rows: 393000 + i * 1000, p99: 30 + i * 6 }, markers: i === 1 ? [{ at: 7000, label: 'retry after a timeout', tone: 'bad' }] : [] }));
      rows.push({ id: 'audit', parent: 'run', label: { $masked: true, reason: 'audit' }, kind: 'step', start: 8700, end: 9200, status: 'ok', after: ['write'], values: { rows: { $masked: true, reason: 'audit' }, p99: 3 } });
      return rows;
    });
  }

  demos.push(treeDemo({
    id: 'spans', title: 'Spans: trace, Gantt, timeline', about: 'drishti_spans-view.js', types: ['SpansOptions', 'Span', 'SpanMeasure'], events: ['SPANS_EVENTS'], keys: [],
    summary: 'One time-axis component, three modes by configuration: a trace (parents above children on a shared axis), a Gantt chart (the same rows with dependencies) and a timeline (parents ignored). A span with no end is open and grows with the clock; markers, figures (the non-additive one marked, never summed), zoom, pan, a cut line that says what was running, and a table of every span as the text alternative.',
    extra: [{ name: 'mode', control: { kind: 'select', values: ['tree', 'gantt', 'timeline'] }, desc: 'How the same rows are drawn.' }, { name: 'density', control: { kind: 'select', values: ['comfortable', 'compact', 'terminal'] }, desc: 'Row height and type size.' },
      { name: 'openDepth', control: { kind: 'number' }, desc: 'Spans open down to this depth at the start (-1: all).' }],
    values: { mode: 'tree', density: 'compact', openDepth: 1 },
    examples: [{ title: 'A trace', values: {} }, { title: 'A Gantt chart: the dependencies drawn', values: { mode: 'gantt', openDepth: -1 } }, { title: 'A timeline: parents ignored', values: { mode: 'timeline' } },
      { title: 'Terminal density, everything open', values: { density: 'terminal', openDepth: -1 } }],
    build: function (values, ctx) {
      const rows = loadRun(ctx), measures = [{ field: 'rows', label: 'Rows', format: (v) => Number(v).toLocaleString('en-US') }, { field: 'p99', label: 'p99 ms', additive: false }];
      const o = Object.assign({ rows: rows, measures: measures, label: 'A nightly load', height: 320, liveMs: 0, now: () => 9800, tones: { warn: 'warn' } }, typed(values, ['openDepth', 'density', 'mode']));
      const names = new Map([[rows, 'rows'], [measures, 'measures']]);
      return { tag: 'drishti-spans', ctor: 'Spans', library: 'drishti-tree-spans', attrs: { mode: values.mode, density: values.density }, options: o, jsOptions: typed(values, ['mode', 'density']),
        names: names, given: Array.from(new Set(names.values())) };
    },
    mount: function (host, values, ctx) {
      ctx.E.values.registerMaskReasons({ audit: 'the audit step is restricted to its owners' });
      const el = host.ownerDocument.createElement('drishti-spans'), b = this.build(values, ctx);
      Object.keys(b.attrs).forEach((k) => { if (b.attrs[k]) { el.setAttribute(k, String(b.attrs[k])); } });
      host.appendChild(el);
      el.options = b.options;
      return { target: el, element: el, ready: Promise.resolve(), destroy: () => el.remove() };
    }
  }));

  /** A synthetic request through a few services: calls and replies, a denied one, a late one, a self event and a folded group of workers. */
  function requestRun(ctx) {
    return ctx.memo('sequence-run', () => {
      const participants = [{ id: 'web', label: 'Web page' }, { id: 'api', label: 'API' }, { id: 'cache', label: 'Cache' }, { id: 'w1', label: 'Worker 1', group: 'Workers' },
        { id: 'w2', label: 'Worker 2', group: 'Workers' }, { id: 'store', label: 'Store' }];
      const E = (id, from, to, at, label, kind, status) => ({ id: id, from: from, to: to, at: at, label: label, kind: kind, status: status, link: 'event/' + id });
      const events = [E('e1', 'web', 'api', 0, 'GET /report', 'call'), E('e2', 'api', 'cache', 12, 'lookup', 'call'), E('e3', 'cache', 'api', 15, 'miss', 'reply', 'late'),
        E('e4', 'api', 'w1', 20, 'build part 1', 'call'), E('e5', 'api', 'w2', 21, 'build part 2', 'call'), E('e6', 'w1', 'store', 40, 'read', 'call'), E('e7', 'w2', 'store', 41, 'read', 'call', 'denied'),
        E('e8', 'store', 'w1', 90, 'rows', 'reply'), E('e9', 'w2', 'api', 95, 'refused', 'reply', 'denied'), E('e10', 'w1', 'w2', 96, 'hand over', 'note'), E('e11', 'api', null, 98, 'merge', 'note'),
        E('e12', 'w1', 'api', 100, 'part 1', 'reply'), E('e13', 'api', 'web', 120, 'partial report', 'reply', 'late')];
      return { participants: participants, events: events };
    });
  }

  demos.push(treeDemo({
    id: 'sequence', typesFrom: 'drishti-tree-sequence', title: 'Sequence diagram', about: 'drishti_sequence.js', types: ['SequenceOptions', 'SequenceEvent', 'SequenceParticipant'], events: ['SEQUENCE_EVENTS'], keys: [], kind: 'function',
    summary: 'Participants as lifelines, events as arrows between them. A status is drawn by its line style and its end (dashed, dotted, a cross), never by colour alone; the host marks the kinds that open and close an activation; a group folds into one lifeline; the axis is steps or proportional time. Only the lifelines and rows in view are made, so a long trace stays light. The events are also a list in time order (each one focusable) and a table. A part of drishti-tree, loaded when a page draws it.',
    extra: [{ name: 'axis', control: { kind: 'select', values: ['ordinal', 'time'] }, desc: 'Equal steps in time order, or proportional to time (never overlapping).' },
      { name: 'groups', control: { kind: 'select', values: ['open', 'folded'] }, desc: 'Whether a group of participants is one lifeline.' },
      { name: 'density', control: { kind: 'select', values: ['comfortable', 'compact', 'terminal'] }, desc: 'Row height and type size.' }],
    values: { axis: 'ordinal', groups: 'open', density: 'compact' },
    examples: [{ title: 'Steps', values: {} }, { title: 'Proportional time', values: { axis: 'time' } }, { title: 'The workers folded into one lifeline', values: { groups: 'folded' } }, { title: 'Terminal density', values: { density: 'terminal' } }],
    build: function (values, ctx) {
      const run = requestRun(ctx), statuses = { late: { label: 'Late', tone: 'warn', line: 'dotted' }, denied: { label: 'Denied', tone: 'bad', line: 'dashed', end: 'cross' } };
      const kinds = { call: { label: 'Call', opens: true }, reply: { label: 'Reply', closes: true, glyph: 'open' }, note: { label: 'Note', glyph: 'dot' } };
      const o = Object.assign({ participants: run.participants, events: run.events, statuses: statuses, kinds: kinds, critical: ['e7', 'e9'], label: 'A report request', height: 360, unit: 'ms' }, typed(values, ['axis', 'groups', 'density']));
      const names = new Map([[run.participants, 'participants'], [run.events, 'events'], [statuses, 'statuses'], [kinds, 'kinds']]);
      return { tag: 'drishti-sequence', ctor: 'Sequence', library: 'drishti-tree-core', attrs: { axis: values.axis, density: values.density }, options: o, jsOptions: typed(values, ['axis', 'groups', 'density']), names: names, given: Array.from(new Set(names.values())) };
    },
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, el = doc.createElement('drishti-sequence'), b = this.build(values, ctx), E = ctx.E.kernel;
      Object.keys(b.attrs).forEach((k) => { if (b.attrs[k]) { el.setAttribute(k, String(b.attrs[k])); } });
      host.appendChild(el);
      const ready = E.load('drishti-tree-sequence').then(() => { el.options = b.options; });
      return { target: el, element: el, ready: ready, destroy: () => el.remove() };
    }
  }));
}(typeof window !== 'undefined' ? window : globalThis));

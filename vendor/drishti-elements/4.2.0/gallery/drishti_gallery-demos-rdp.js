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
/* The gallery's demo of the Data Protocol client (drishti-data's rdpSource): a table read through the protocol into a grid, a restricted column
   with the host's reason words, the answer's notices, and a historical reading. The host is a small function answering as a protocol host
   would, so the page needs no server. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  const DESKS = ['Rates', 'FX', 'Credit'];
  const ROWS = Array.from({ length: 5000 }, (_, i) => ({ id: 'T-' + (100000 + i), desk: DESKS[i % 3], pnl: (i * 37) % 1000 - 400, limit: 1000 + (i % 9) * 100 }));
  const SCHEMA = { name: 'positions', key: ['id'], can: ['sort', 'filter', 'offset', 'count', 'asof'], version: { epoch: 'a1', seq: 1 },
    columns: [{ name: 'id', type: 'string', label: 'Trade' }, { name: 'desk', type: 'string', label: 'Desk' }, { name: 'pnl', type: 'integer', label: 'P&L' },
      { name: 'limit', type: 'integer', label: 'Limit', masked: true, maskReason: 'role' }] };

  /** A host in a function: the base document, the schema, and a query answered over the 5,000 rows (sort, filter by the tree's `in` and `contains`, offset). */
  function host() {
    const json = (body) => Promise.resolve({ status: 200, text: () => Promise.resolve(JSON.stringify(body)) });
    const test = (n, r) => {
      if (!n) { return true; }
      const val = (x) => (x.col ? r[x.col] : x.lit);
      switch (n.op) {
        case 'in': return n.args[1].list.some((l) => l.lit === r[n.args[0].col]);
        case 'contains': return String(val(n.args[0].op === 'lower' ? { col: n.args[0].args[0].col } : n.args[0])).toLowerCase().indexOf(n.args[1].lit) >= 0;
        case '>=': return r[n.args[0].col] >= n.args[1].lit;
        case '<=': return r[n.args[0].col] <= n.args[1].lit;
        case '&&': return n.args.every((a) => test(a, r));
        default: return true;
      }
    };
    return (url, init) => {
      const path = url.replace(/^.*\/rdp/, ''), q = init && init.body ? JSON.parse(init.body) : {};
      if (path === '') { return json({ protocol: 'rdp', v: 1, maskReasons: { role: 'your role may not see limits' } }); }
      if (path === '/tables/positions') { return json(SCHEMA); }
      let rows = ROWS.filter((r) => test(q.filter, r));
      (q.sort || []).slice().reverse().forEach((s) => { rows = rows.slice().sort((a, b) => (a[s.col] < b[s.col] ? -1 : a[s.col] > b[s.col] ? 1 : 0) * (s.dir === 'desc' ? -1 : 1)); });
      const page = rows.slice(q.offset || 0, (q.offset || 0) + q.limit);
      return json({ table: 'positions', columns: ['id', 'desk', 'pnl', 'limit'], values: page.map((r) => [r.id, r.desk, r.pnl, { $masked: true, reason: 'role' }]), total: rows.length, version: { epoch: 'a1', seq: 1 },
        historical: !!q.asOf, notices: [{ id: 'scope', text: q.asOf ? 'Read as of ' + q.asOf + ', with your rights today.' : 'Counts only the desks you may see.', tone: q.asOf ? 'warn' : 'muted' }] });
    };
  }

  demos.push({
    id: 'rdp-source', library: 'drishti-data-rdp', kind: 'function', ag: false, keys: [], events: [], sutra: () => null, title: 'Data Protocol source', about: 'drishti_rdp.js', types: [],
    summary: 'A table of a Rachana Data Protocol host read into the grid: sort and filter go out as a filter tree, never text; a column the reader may not see is the restricted chip with the host\'s words, and a sort on it is refused in words; each answer\'s notices show once above the grid; a reading as of a date says it is historical.',
    extra: [{ name: 'asOf', control: { kind: 'switch' }, desc: 'Read the table as of 2026-11-01 (a historical answer: no live changes, no writes).' }],
    values: { asOf: false }, examples: [{ title: 'Now', values: {} }, { title: 'As of a date', values: { asOf: true } }],
    mount: function (host_, values, ctx) {
      const E = ctx.E, doc = host_.ownerDocument, C = ctx.core;
      const slot = C.noticeSlot(doc, []);
      host_.appendChild(slot.el);
      const src = E.data_rdp.rdpSource({ base: '/rdp', table: 'positions', fetch: host(), asOf: values.asOf ? '2026-11-01' : undefined, onNotices: (n) => slot.set(n) });
      const g = doc.createElement('drishti-grid');
      host_.appendChild(g);
      g.options = { datasource: src, getRowId: (r) => r.id, title: 'Positions (Data Protocol)', blockSize: 100, checkboxes: false,
        columns: [{ field: 'id', header: 'Trade', flex: 1 }, { field: 'desk', header: 'Desk', width: 110 }, { field: 'pnl', header: 'P&L', type: 'number', width: 110 }, { field: 'limit', header: 'Limit', type: 'number', width: 110, restricted: 'role' }] };
      src.schema().then(() => src.getRows({ startRow: 0, endRow: 1 }));
      return { target: g, element: g, ready: Promise.resolve(), destroy: () => { g.grid.destroy(); g.remove(); slot.el.remove(); } };
    },
    code: (values) => ({ js: "import { rdpSource } from '/elements/drishti-data-rdp/src/drishti_index.js';\nimport { noticeSlot } from '/elements/drishti-values/src/drishti_index.js';\n\nconst notices = noticeSlot(document, []);\nconst source = rdpSource({\n  base: '/rdp', table: 'positions',\n  " + (values.asOf ? "asOf: '2026-11-01',          // a historical reading\n  " : '') + "onNotices: (list) => notices.set(list)   // scope facts, once each\n});\ngrid.options = {\n  datasource: source,                       // sort, filter, offset windows go to the host\n  getRowId: (r) => r.id,\n  columns: [{ field: 'id', flex: 1 }, { field: 'pnl', type: 'number' },\n    { field: 'limit', type: 'number', restricted: 'role' }]   // the host's reason words are registered from its base document\n};", element: '<drishti-grid></drishti-grid>' })
  });
  /** A graph host in a function: 400 nodes in 8 clusters, about 1,100 weighted edges; `sample` answers the heaviest with the count it did not send, `around` the neighbourhood. */
  const GN = Array.from({ length: 400 }, (_, i) => ({ id: 'n' + i, label: 'Account ' + i, kind: ['hub', 'member', 'member', 'member'][i % 4] }));
  const GE = [];
  GN.forEach((n, i) => { [1, 7, 31].forEach((k, j) => { const t = (i + k * (j + 1)) % 400; if (t !== i && (i + j) % 2 === 0) { GE.push({ id: 'e' + GE.length, source: n.id, target: 'n' + t, w: ((i * 7 + j * 13) % 90) + 10, status: (i % 17 === 0) ? 'flagged' : 'ok' }); } }); });
  function graphHost() {
    const json = (body) => Promise.resolve({ status: 200, text: () => Promise.resolve(JSON.stringify(body)) });
    const can = { 'net.nodes': ['filter', 'distinct'], 'net.edges': ['filter', 'sample', 'around', 'distinct'] };
    const cols = { 'net.nodes': [{ name: 'id', type: 'string' }, { name: 'label', type: 'string' }, { name: 'kind', type: 'string' }],
      'net.edges': [{ name: 'id', type: 'string' }, { name: 'source', type: 'string' }, { name: 'target', type: 'string' }, { name: 'w', type: 'integer' }, { name: 'status', type: 'string' }] };
    return (url, init) => {
      const path = url.replace(/^.*\/rdp/, ''), q = init && init.body ? JSON.parse(init.body) : {}, name = (path.match(/^\/tables\/([^/]+)/) || [])[1];
      if (path === '') { return json({ protocol: 'rdp', v: 1 }); }
      if (name && !/query$/.test(path)) { return json({ name, key: ['id'], can: can[name], columns: cols[name], graph: name === 'net.edges' ? { role: 'edges', pair: 'net.nodes', weight: 'w' } : { role: 'nodes', pair: 'net.edges' } }); }
      if (name === 'net.nodes') { const ids = q.filter && q.filter.op === 'in' ? q.filter.args[1].list.map((x) => x.lit) : null; return json({ table: name, rows: GN.filter((n) => !ids || ids.indexOf(n.id) >= 0) }); }
      let rows = GE;
      if (q.around) { let at = new Set([q.around.node]); for (let h = 0; h < (q.around.hops || 1); h++) { const nx = new Set(at); GE.forEach((e) => { if (at.has(e.source) || at.has(e.target)) { nx.add(e.source); nx.add(e.target); } }); at = nx; } rows = GE.filter((e) => at.has(e.source) && at.has(e.target)); }
      if (q.sample) { const top = rows.slice().sort((a, b) => b.w - a.w || (a.id < b.id ? -1 : 1)).slice(0, q.sample.top); return json({ table: name, rows: top, total: rows.length, hidden: rows.length - top.length }); }
      return json({ table: name, rows: rows, total: rows.length });
    };
  }

  demos.push({
    id: 'rdp-graph', library: 'drishti-data-rdp', kind: 'function', ag: false, keys: [], events: [], sutra: () => null, title: 'Data Protocol graph', about: 'drishti_rdp-graph.js', types: [],
    summary: 'A graph read through the protocol: the heaviest edges by sample, then their nodes by id; the caption says how many edges the host did not send (its number, never counted here); Expand around reads one node\'s neighbourhood by around.',
    extra: [{ name: 'top', control: { kind: 'select', values: ['60', '120', '240'] }, desc: 'How many of the heaviest edges to ask for.' }],
    values: { top: '120' }, examples: [{ title: 'The 120 heaviest edges', values: {} }, { title: 'The 240 heaviest', values: { top: '240' } }],
    mount: function (host_, values, ctx) {
      const E = ctx.E, doc = host_.ownerDocument;
      const rg = E.data_rdp.rdpGraph({ base: '/rdp', name: 'net', fetch: graphHost() });
      const el = doc.createElement('drishti-graph');
      el.setAttribute('density', 'compact');
      host_.appendChild(el);
      const edgeTypes = { flagged: { label: 'Flagged', tone: 'bad', line: 'dashed', end: 'cross' }, ok: { label: 'Settled', line: 'solid' } };
      rg.load({ top: Number(values.top), by: 'w' }).then((r) => {
        el.options = { data: { directed: true, nodes: r.nodes, edges: r.edges }, title: 'Accounts (a sampled picture)', height: 440, edgeTypes: edgeTypes, caption: { hidden: r.hidden }, expand: (n) => rg.expand({ id: n.id, top: 40, by: 'w' }) };
      });
      return { target: el, element: el, ready: Promise.resolve(), destroy: () => el.remove() };
    },
    code: (values) => ({ js: "import { rdpGraph } from '/elements/drishti-data-rdp/src/drishti_index.js';\n\nconst net = rdpGraph({ base: '/rdp', name: 'net' });   // net.nodes and net.edges\nconst { nodes, edges, hidden } = await net.load({ top: " + values.top + ", by: 'w' });\ngraph.options = {\n  data: { nodes, edges },\n  caption: { hidden },                          // the host's own count of the edges it did not send\n  expand: (n) => net.expand({ id: n.id, top: 40, by: 'w' })   // Expand around\n};", element: '<drishti-graph></drishti-graph>' })
  });
}(typeof window !== 'undefined' ? window : globalThis));

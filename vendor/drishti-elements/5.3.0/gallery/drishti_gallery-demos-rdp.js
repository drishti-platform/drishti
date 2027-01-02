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

  GAL.dataset('rdp-table-host', { as: 'tableHost', words: 'a function that answers as a Data Protocol host over 5,000 synthetic rows (your server)', make: () => host() });

  const rdpEx = (id, title, words, asOf) => ({ id, title, words, height: 460, data: ['rdp-table-host'], component: 'drishti-data-rdp#rdpSource', options: asOf ? { asOf } : {},
    create: function (host, data, options) {
      const notices = host.appendChild(document.createElement('div'));
      const grid = host.appendChild(document.createElement('drishti-grid'));
      grid.style.height = '400px';
      let gone = false;
      const ready = Drishti.elements.load(['drishti-data-rdp', 'drishti-grid-view']).then(() => {
        if (gone) { return null; }
        const slot = Drishti.elements.values.noticeSlot(document, []);
        notices.appendChild(slot.el);
        const source = Drishti.elements.data_rdp.rdpSource({ base: '/rdp', table: 'positions', fetch: data.tableHost, asOf: options.asOf, onNotices: (list) => slot.set(list) });
        grid.options = { datasource: source, getRowId: (r) => r.id, title: 'Positions (Data Protocol)', blockSize: 100, checkboxes: false,
          columns: [{ field: 'id', header: 'Trade', flex: 1 }, { field: 'desk', header: 'Desk', width: 110 }, { field: 'pnl', header: 'P&L', type: 'number', width: 110 }, { field: 'limit', header: 'Limit', type: 'number', width: 110, restricted: 'role' }] };
        return source.schema().then(() => source.getRows({ startRow: 0, endRow: 1 }));
      });
      return { ready, destroy: () => { gone = true; if (grid.grid) { grid.grid.destroy(); } grid.remove(); notices.remove(); } };
    } });

  demos.push({ id: 'rdp-source', library: 'drishti-data-rdp', title: 'Data Protocol source', about: 'drishti_rdp.js', types: [], events: [], keys: [],
    summary: 'A table of a Rachana Data Protocol host read into the grid. Sort and filter go out as a filter tree, never text; a column the reader may not see is the restricted chip with the host\'s words; notices show above the grid.',
    examples: [rdpEx('rdp-source-now', 'Read now', 'fetch stands for your host.'), rdpEx('rdp-source-as-of', 'Read as of a date', 'asOf makes a historical reading: no live changes, no writes.', '2026-11-01')] });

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

  GAL.dataset('rdp-graph-host', { as: 'graphFetch', words: 'a function that answers as a graph host: 400 synthetic accounts and about 1,100 weighted edges', make: () => graphHost() });

  const netEx = (id, title, words, top) => ({ id, title, words, height: 480, data: ['rdp-graph-host'], component: 'drishti-data-rdp#rdpGraph', options: { top },
    create: function (host, data, options) {
      const el = host.appendChild(document.createElement('drishti-graph'));
      el.setAttribute('density', 'compact');
      let gone = false;
      const ready = Drishti.elements.load(['drishti-data-rdp', 'drishti-graph-core']).then(() => {
        const net = Drishti.elements.data_rdp.rdpGraph({ base: '/rdp', name: 'net', fetch: data.graphFetch });
        return net.load({ top: options.top, by: 'w' }).then((r) => {
          if (gone) { return; }
          el.options = { data: { directed: true, nodes: r.nodes, edges: r.edges }, title: 'Accounts (a sampled picture)', height: 440, caption: { hidden: r.hidden },
            edgeTypes: { flagged: { label: 'Flagged', tone: 'bad', line: 'dashed', end: 'cross' }, ok: { label: 'Settled', line: 'solid' } },
            expand: (n) => net.expand({ id: n.id, top: 40, by: 'w' }) };
        });
      });
      return { ready, destroy: () => { gone = true; el.remove(); } };
    } });

  demos.push({ id: 'rdp-graph', library: 'drishti-data-rdp', title: 'Data Protocol graph', about: 'drishti_rdp-graph.js', types: [], events: [], keys: [],
    summary: 'A graph read through the protocol: the heaviest edges by sample, then their nodes by id. The caption says how many edges the host did not send, and Expand around reads one node\'s neighbourhood.',
    examples: [netEx('rdp-graph-120', 'The 120 heaviest edges', 'top is how many edges to ask for.', 120), netEx('rdp-graph-240', 'The 240 heaviest', 'The same host, more edges.', 240)] });
}(typeof window !== 'undefined' ? window : globalThis));

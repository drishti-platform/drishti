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
    id: 'rdp-source', library: 'drishti-data', kind: 'function', ag: false, keys: [], events: [], sutra: () => null, title: 'Data Protocol source', about: 'drishti_rdp.js', types: [],
    summary: 'A table of a Rachana Data Protocol host read into the grid: sort and filter go out as a filter tree, never text; a column the reader may not see is the restricted chip with the host\'s words, and a sort on it is refused in words; each answer\'s notices show once above the grid; a reading as of a date says it is historical.',
    extra: [{ name: 'asOf', control: { kind: 'switch' }, desc: 'Read the table as of 2026-11-01 (a historical answer: no live changes, no writes).' }],
    values: { asOf: false }, examples: [{ title: 'Now', values: {} }, { title: 'As of a date', values: { asOf: true } }],
    mount: function (host_, values, ctx) {
      const E = ctx.E, doc = host_.ownerDocument, C = E.core;
      const slot = C.noticeSlot(doc, []);
      host_.appendChild(slot.el);
      const src = E.data.rdpSource({ base: '/rdp', table: 'positions', fetch: host(), asOf: values.asOf ? '2026-11-01' : undefined, onNotices: (n) => slot.set(n) });
      const g = doc.createElement('drishti-grid');
      host_.appendChild(g);
      g.options = { datasource: src, getRowId: (r) => r.id, title: 'Positions (Data Protocol)', blockSize: 100, checkboxes: false,
        columns: [{ field: 'id', header: 'Trade', flex: 1 }, { field: 'desk', header: 'Desk', width: 110 }, { field: 'pnl', header: 'P&L', type: 'number', width: 110 }, { field: 'limit', header: 'Limit', type: 'number', width: 110, restricted: 'role' }] };
      src.schema().then(() => src.getRows({ startRow: 0, endRow: 1 }));
      return { target: g, element: g, ready: Promise.resolve(), destroy: () => { g.grid.destroy(); g.remove(); slot.el.remove(); } };
    },
    code: (values) => ({ js: "import { rdpSource } from '/elements/drishti-data/src/drishti_index.js';\nimport { noticeSlot } from '/elements/drishti-core/src/drishti_index.js';\n\nconst notices = noticeSlot(document, []);\nconst source = rdpSource({\n  base: '/rdp', table: 'positions',\n  " + (values.asOf ? "asOf: '2026-11-01',          // a historical reading\n  " : '') + "onNotices: (list) => notices.set(list)   // scope facts, once each\n});\ngrid.options = {\n  datasource: source,                       // sort, filter, offset windows go to the host\n  getRowId: (r) => r.id,\n  columns: [{ field: 'id', flex: 1 }, { field: 'pnl', type: 'number' },\n    { field: 'limit', type: 'number', restricted: 'role' }]   // the host's reason words are registered from its base document\n};", element: '<drishti-grid></drishti-grid>' })
  });
}(typeof window !== 'undefined' ? window : globalThis));

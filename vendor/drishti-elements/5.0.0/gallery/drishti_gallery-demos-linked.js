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
/* The gallery's demos of the linked page libraries (drishti-linked, its brush part and its chip-strip part): a small page with a line, bars and a table over
   one coordinator. The server is a function in this file (a stand-in): it answers each panel with the count of rows the other panels' brushes leave, and
   with marks (a partial table, thinned bars) and an as-of answer, as the real server does. The figures are made up. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  const COUNTRIES = ['FRA', 'DEU', 'ESP', 'ITA'], WEEKS = Array.from({ length: 12 }, (_, i) => 'W' + (i + 1));
  const ROWS = Array.from({ length: 48 }, (_, i) => ({ id: 'T-' + (1000 + i), country: COUNTRIES[i % 4], week: WEEKS[i % 12], amount: 1000 + ((i * 373) % 9000) }));

  /** the panels of the page: a line by week (brush a range), bars by country (pick), a table of the trades (pick) */
  function viewOf(title) {
    const sum = (key, vals) => vals.map((v) => ROWS.filter((r) => r[key] === v).reduce((a, r) => a + r.amount, 0));
    const byCountry = sum('country', COUNTRIES), byWeek = sum('week', WEEKS);
    return { contract: '1.0', ref: { kind: 'page', id: 'linked' }, title: { pill: 'Linked page', id: title }, strip: [], keys: [], timings: {},
      provenance: { layout: 'made-up', fingerprint: null, source: 'a function in the gallery', generation: 1, fetchedAt: '2026-11-19T09:30:00Z', live: true, businessDate: '2026-11-19', updatedAt: '2026-11-19T09:29:58Z', staleAfter: 'PT5M', stale: false, sutra: null, masked: 0, maskedPanels: [] },
      panels: [
        { id: 'trend', kind: 'line', title: 'Amount by week', area: 'main', inferred: false, empty: false, entry: 'trades', interact: { as: 'filter', brush: 'x', by: 'week' }, data: { x: WEEKS, series: [{ label: 'Amount', values: byWeek, tone: 'accent' }], unit: 'k' } },
        { id: 'by-country', kind: 'hbar', title: 'Amount by country', area: 'right', inferred: false, empty: false, entry: 'trades', interact: { as: 'filter', brush: 'pick', by: 'country' }, data: { bars: COUNTRIES.map((c, i) => ({ label: c, value: byCountry[i], text: String(byCountry[i]), tone: 'accent' })) } },
        { id: 'orders', kind: 'table', title: 'Trades', area: 'main', inferred: false, empty: false, entry: 'trades', interact: { as: 'filter', brush: 'pick', by: 'country' },
          data: { columns: ['Trade', 'Country', 'Amount'], numeric: [false, false, true], rows: ROWS.slice(0, 8).map((r) => ({ cells: [{ text: r.id }, { text: r.country }, { text: String(r.amount) }], highlight: false, path: null })) } }] };
  }

  /** The stand-in server: the rows the other panels' brushes leave (it reads the request's filter tree), the marks of a long table and a thinned chart, an as-of answer. */
  function server(opts) {
    const leaves = (n, out) => { if (n && n.op === '&&') { n.args.forEach((a) => leaves(a, out)); } else if (n) { out.push(n); } return out; };
    const keep = (r, n) => {
      const col = n.args && n.args[0] && n.args[0].col;
      if (n.op === 'in') { return n.args[1].list.some((l) => l.lit === r[col]); }
      if (n.op === '>=') { return r[col] >= n.args[1].lit; }
      if (n.op === '<=') { return r[col] <= n.args[1].lit; }
      return true;
    };
    return (panel) => async (req) => {
      const f = leaves(req.filter, []).filter((n) => n.args && n.args[0] && ['country', 'week'].indexOf(n.args[0].col) >= 0 && n.args[0].col !== (panel.interact && panel.interact.by));
      const weekNo = (r) => Number(r.week.slice(1));
      const count = ROWS.filter((r) => f.every((n) => (n.args[0].col === 'week' ? (n.op === '>=' ? weekNo(r) >= Number(String(n.args[1].lit).slice(1)) : n.op === '<=' ? weekNo(r) <= Number(String(n.args[1].lit).slice(1)) : true) : keep(r, n)))).length;
      const a = { count: count, version: { epoch: 1, seq: 1 } };
      if (opts.marks && panel.id === 'orders') { a.marks = { partial: true, cap: 8, rowsSeen: count, cut: 'only the first 8 of ' + count + ' rows are shown', why: 'a request returns at most 8 rows here' }; }
      if (opts.marks && panel.id === 'trend') { a.marks = { thinned: true, thinnedIn: 7449, thinnedOut: 1500, method: 'lttb', rule: 'keeps peaks and dips, at most 1500 points a series' }; }
      if (opts.quality && panel.id === 'orders') {
        a.marks = Object.assign({}, a.marks, { quality: { state: 'failed', warn: 1, fail: 2, notRun: 0, held: true, runAt: '2026-11-19T09:00:00Z', issues: 2,
          holds: [{ id: 'H-1', reason: 'Amounts of the FRA trades are twice the source system\'s', placedBy: 'Data steward', placedAt: '2026-11-19 09:05', rule: 'amount-matches-source' }],
          links: { issues: '#issues', page: '#data-quality' }, columns: ['Amount'], columnWords: { Amount: '2 rows over the source system\'s amount' } } });
      }
      if (opts.quality && panel.id === 'by-country') { a.marks = Object.assign({}, a.marks, { quality: { state: 'warned', warn: 1, fail: 0, notRun: 1, held: false, holds: [], links: { issues: '#issues' }, columns: [] } }); }
      if (req.asOf && req.asOf !== 'live') { a.historical = true; a.asOf = String(typeof req.asOf === 'string' ? req.asOf : JSON.stringify(req.asOf)); }
      return a;
    };
  }

  GAL.dataset('linked-trades', { as: 'linkedRows', words: '48 synthetic trades: id, country, week, amount (your rows)', make: () => ROWS });
  GAL.dataset('linked-view', { as: 'linkedView', words: 'a page of a line, bars and a table as a ViewModel (your server\'s view)', make: () => viewOf('one coordinator') });
  GAL.dataset('linked-server', { as: 'askOf', words: 'a stand-in for your server\'s figures of a panel, with marks on a long table and a thinned line', make: () => server({ marks: true }) });
  GAL.dataset('linked-server-quality', { as: 'askQuality', words: 'the same with a data-quality summary: the table held, the bars failed', make: () => server({ marks: true, quality: true }) });

  const pageEx = (id, title, words, serverName, options) => ({ id, title, words, height: 760, data: ['linked-trades', 'linked-view', serverName], component: 'drishti-linked#linkedPainter', options,
    create: function (host, data, options) {
      const E = Drishti.elements;
      const L = E.linked;
      const askOf = data.askOf || data.askQuality;
      const frame = new L.PageFrame().declare('trades', { key: ['id'] });
      const box = host.appendChild(document.createElement('div'));
      let handle = null;
      let painter = null;
      let gone = false;
      const ready = E.kernel.load(['drishti-data-core', 'drishti-views-core', 'drishti-linked-brush', 'drishti-linked-chips']).then(() => {
        if (gone) { return null; }
        frame.ingest('trades', {}, { table: E.data_core.ColumnTable.fromRows(data.linkedRows) });
        const coordinator = new L.LinkCoordinator({ frame, debounce: 20 });
        painter = L.linkedPainter({ coordinator, announce: E.kernel.announce, brush: options.brush, strip: options.chips ? undefined : false, ask: askOf });
        handle = E.views_core.paint(box, data.linkedView, { density: 'compact', linked: painter, validate: 'off' });
        return handle.ready;
      });
      return { ready, destroy: () => { gone = true; if (painter) { painter.dispose(); } if (handle) { handle.dispose(); } box.remove(); } };
    } });

  const base = { keys: [], events: [] };
  demos.push(Object.assign({}, base, { id: 'linked-page', library: 'drishti-linked', title: 'A linked page: marks and brushes', about: 'drishti_linked.js', types: ['LinkedPainterOptions'],
    summary: 'A line, bars and a table over one coordinator. A brush on any panel filters the others: each is asked again for its figures, and the answers\' marks are drawn as pills: a table showing only the first rows says so, a line says it was thinned.',
    examples: [pageEx('linked-marks', 'Marks on the answers', 'ask returns the count and marks of each panel.', 'linked-server', { brush: true, chips: true }),
      pageEx('linked-quality', 'Held data and failed checks', 'quality marks show what is held or failed.', 'linked-server-quality', { brush: true, chips: true })] }));
  demos.push(Object.assign({}, base, { id: 'linked-brush', library: 'drishti-linked-brush', title: 'Brushing: a range and a pick', about: 'drishti_linked_brush.js', types: ['PanelBrush'],
    summary: 'Drag a range on the line, or click or press Space on a bar or a row to pick it. The keyboard does all of it: arrows, Shift and arrows, Space, Escape.',
    examples: [pageEx('linked-brushing', 'Brush a range or pick a bar', 'interact on a panel says it can be brushed.', 'linked-server', { brush: true, chips: true }),
      pageEx('linked-no-brush', 'Brushing off', 'brush: false shows only the others\' filters.', 'linked-server', { brush: false, chips: true })] }));
  demos.push(Object.assign({}, base, { id: 'linked-chips', library: 'drishti-linked-chips', title: 'The chip strip', about: 'drishti_linked_chips.js', types: ['ChipStrip'],
    summary: 'The brushes of the page as one row of chips, each saying its mode and the panel it came from. Delete removes one; undo and redo walk the history.',
    examples: [pageEx('linked-chip-strip', 'The strip of brushes', 'strip: false leaves it out.', 'linked-server', { brush: true, chips: true }),
      pageEx('linked-no-strip', 'Without the strip', 'The filters still apply.', 'linked-server', { brush: true, chips: false })] }));

  demos.push(Object.assign({}, base, { id: 'linked-live', library: 'drishti-linked-live', title: 'Live rows: Pause and Resume', about: 'drishti_linked_live.js', types: ['LiveDeltaAdapter'],
    summary: 'A stand-in stream upserts rows. The adapter shows them as sent and never adds them up; the total is asked of the server again. Pause stops applying and says how many updates wait.',
    examples: [{ id: 'linked-live-rows', title: 'Send an update', words: 'Pause the clock, send updates, then resume.', height: 320, component: 'drishti-linked-live#LiveDeltaAdapter',
      create: function (host) {
        const E = Drishti.elements;
        const L = E.linked;
        const held = { a: 100, b: 200, c: 300 };
        const add = (tag, text) => { const node = host.appendChild(document.createElement(tag)); node.textContent = text || ''; return node; };
        const total = add('p');
        const list = add('ul');
        const bar = add('p');
        const handlers = {};
        let adapter = null;
        let gone = false;
        const ready = E.kernel.load(['drishti-linked', 'drishti-linked-live']).then(() => {
          if (gone) { return; }
          const frame = new E.linked.PageFrame().declare('t', { key: ['id'] });
          const clock = new E.linked.PageClock();
          const ids = () => Object.keys(held);
          frame.ingest('t', { query: null, asOf: 'live' }, { rows: ids().map((k) => ({ id: k, amt: held[k] })), names: ['id', 'amt'], version: { epoch: 1, seq: 1 } });
          const coordinator = new E.linked.LinkCoordinator({ frame, clock, debounce: 20 });
          coordinator.register({ id: 'total', kind: 'metric' }, { entry: 't', ask: () => Promise.resolve({ count: ids().length, version: frame.snapshot().t, marks: {}, total: ids().reduce((s, k) => s + held[k], 0) }),
            onAnswer: (a) => { total.textContent = 'The server says ' + a.count + ' rows, total ' + a.total; } });
          adapter = new E.linked_live.LiveDeltaAdapter({ frame, coordinator, clock, entry: 't', askEvery: 400, channel: { subscribe: (hs) => { Object.assign(handlers, hs); return () => undefined; } } });
          adapter.load({ rows: ids().map((k) => ({ id: k, version: 1, doc: { id: k, amt: held[k] } })), names: ['id', 'amt'], version: { epoch: 1, seq: 1 } });
          const draw = () => {
            const slot = frame.slotOf('t');
            list.textContent = '';
            for (let i = 0; i < slot.table.length; i += 1) { list.appendChild(document.createElement('li')).textContent = slot.table.value('id', i) + ' = ' + slot.table.value('amt', i); }
          };
          frame.view('t', { id: 'list' }).on('change', draw);
          draw();
          const button = (label, fn) => bar.appendChild(E.inputs_core.button(document, { label: label, onClick: fn }));
          const pause = button('Pause', () => { clock.pause(!clock.paused); pause.textContent = clock.paused ? 'Resume' : 'Pause'; });
          let seq = 1;
          button('Send an update', () => {
            seq += 1;
            const id = 'abcdef'[seq % 6];
            const amt = 100 * ((seq % 9) + 1);
            held[id] = amt;
            handlers.rows({ upserts: [{ id, version: seq, doc: { id, amt } }], removes: [], seq, epoch: 1 });
          });
          adapter.mount(bar);
        });
        return { ready, destroy: () => { gone = true; if (adapter) { adapter.dispose(); } host.textContent = ''; } };
      } }] }));
}(typeof window !== 'undefined' ? window : globalThis));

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
      if (req.asOf && req.asOf !== 'live') { a.historical = true; a.asOf = String(typeof req.asOf === 'string' ? req.asOf : JSON.stringify(req.asOf)); }
      return a;
    };
  }

  /** the page: the time strip (optional), the view painted with a linked painter, a stand-in server */
  function page(host, values, ctx, o) {
    const E = ctx.E, L = E.linked, V = E.views_core, D = E['data-core'] || E.libs['drishti-data-core'], doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
    host.appendChild(box);
    const frame = new L.PageFrame().declare('trades', { key: ['id'] });
    frame.ingest('trades', {}, { table: D.ColumnTable.fromRows(ROWS) });
    const clock = o.clock ? new L.PageClock({ bus: E.kernel.bus }) : null;
    const co = new L.LinkCoordinator(Object.assign({ frame: frame, debounce: 20 }, clock ? { clock: clock } : {}));
    let asOf = null;
    if (clock) {
      const bar = ctx.h(doc, 'div', { cls: 'gx-fn' });
      asOf = E.app.asOfControl(doc, { kind: 'date', value: { date: '2026-11-20' }, min: '2026-11-02', max: '2026-11-27', strip: true, announce: false, label: 'Page as of' });
      bar.appendChild(asOf.el); box.appendChild(bar);
    }
    const view = viewOf(o.title);
    const mount = ctx.h(doc, 'div', { cls: 'gx-fn' });
    box.appendChild(mount);
    const say = (t) => { ctx.log('said', t); E.kernel.announce(t); };
    const askOf = server({ marks: !!values.marks });
    const lp = L.linkedPainter({ coordinator: co, announce: say, strip: values.chips === false ? false : undefined, brush: values.brush !== false, live: asOf ? () => asOf.goLive() : undefined, ask: askOf });
    const handle = V.paint(mount, view, { density: 'compact', shadow: false, linked: lp, validate: 'off' });
    if (o.crowd) { handle.ready.then(() => { for (let i = 0; i < o.crowd; i++) { co.register({ id: 'x' + i, kind: 'hbar', title: 'Extra panel ' + i, entry: 'trades', interact: { as: i % 2 ? 'highlight' : 'filter', brush: 'pick', by: 'country' } }); co.publish('x' + i, L.pickContext(['country'], [['Country ' + i]])); } }); }
    return { target: box, element: box, ready: handle.ready, destroy: () => { try { lp.dispose(); } finally { handle.dispose(); box.remove(); } } };
  }

  /** a table of rows fed by a stand-in live stream: the adapter holds them, the page clock pauses and resumes it */
  function live(host, values, ctx) {
    const E = ctx.E, L = E.linked, A = E.linked_live, doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
    host.appendChild(box);
    const frame = new L.PageFrame().declare('t', { key: ['id'] }), clock = new L.PageClock(), handlers = {};
    const held = { a: 100, b: 200, c: 300 };
    frame.ingest('t', { query: null, asOf: 'live' }, { rows: Object.keys(held).map((k) => ({ id: k, amt: held[k] })), names: ['id', 'amt'], version: { epoch: 1, seq: 1 } });
    const co = new L.LinkCoordinator({ frame: frame, clock: clock, debounce: 20 });
    const total = ctx.h(doc, 'p', { cls: 'gx-fn' }), list = ctx.h(doc, 'ul', { cls: 'gx-fn' }), bar = ctx.h(doc, 'div', { cls: 'gx-fn' });
    co.register({ id: 'total', kind: 'metric' }, { entry: 't', ask: () => Promise.resolve({ count: Object.keys(held).length, version: frame.snapshot().t, marks: {}, total: Object.keys(held).reduce((s, k) => s + held[k], 0) }),
      onAnswer: (a) => { total.textContent = 'The server says ' + a.count + ' rows, total ' + a.total; } });
    const ad = new A.LiveDeltaAdapter({ frame: frame, coordinator: co, clock: clock, entry: 't', askEvery: 400, channel: { subscribe: (hs) => { Object.assign(handlers, hs); return () => undefined; } } });
    ad.load({ rows: Object.keys(held).map((k) => ({ id: k, version: 1, doc: { id: k, amt: held[k] } })), names: ['id', 'amt'], version: { epoch: 1, seq: 1 } });
    const draw = () => { const s = frame.slotOf('t'); list.textContent = ''; for (let i = 0; i < s.table.length; i++) { list.appendChild(ctx.h(doc, 'li', { text: s.table.value('id', i) + ' = ' + s.table.value('amt', i) })); } };
    frame.view('t', { id: 'list' }).on('change', draw); draw();
    const btn = ctx.E.inputs_core.button(doc, { label: 'Pause', onClick: () => { clock.pause(!clock.paused); btn.textContent = clock.paused ? 'Resume' : 'Pause'; } });
    bar.appendChild(btn); ad.mount(bar);
    let seq = 1, n = 0;
    const send = () => { seq++; n++; const id = 'abcdef'[n % 6], amt = 100 * ((n % 9) + 1); held[id] = amt; handlers.rows({ upserts: [{ id: id, version: seq, doc: { id: id, amt: amt } }], removes: [], seq: seq, epoch: 1 }); };
    const more = ctx.E.inputs_core.button(doc, { label: 'Send an update', onClick: send }); bar.appendChild(more);
    const timer = values.auto ? setInterval(send, 700) : null;
    box.appendChild(total); box.appendChild(list); box.appendChild(bar);
    return { target: box, element: box, ready: Promise.resolve(), destroy: () => { if (timer) { clearInterval(timer); } ad.dispose(); box.remove(); } };
  }

  const base = { kind: 'function', ag: false, keys: [], sutra: () => null, events: [] };
  const PAINT = "const frame = new PageFrame().declare('trades', { key: ['id'] });\nframe.ingest('trades', {}, { table: ColumnTable.fromRows(rows) });\nconst co = new LinkCoordinator({ frame, debounce: 20 });\nconst painter = linkedPainter({\n  coordinator: co,\n  ask: (panel) => (req) => fetchFigures(panel.id, req)   // the server answers: count, marks, asOf\n});\nconst page = paint(el, view, { linked: painter });";

  demos.push(Object.assign({}, base, {
    id: 'linked-page', library: 'drishti-linked', title: 'A linked page: marks and the time strip', about: 'drishti_linked.js', types: ['LinkedPainterOptions'],
    summary: 'One page of a line, bars and a table over one coordinator. A brush on any panel is a filter on the others: each is asked again for its figures (here by a function that stands for the server), and the answers\' marks are drawn as pills with popovers: a table that shows only the first rows says so, a line says it was thinned. The time strip (Live | Paused | Date) sets the whole page\'s as-of; it starts on a past date here (the amber state), so Live is one click.',
    extra: [{ name: 'marks', control: { kind: 'switch' }, desc: 'The server\'s answers carry marks (partial, thinned).' },
      { name: 'clock', control: { kind: 'switch' }, desc: 'The time strip above the page.' }],
    values: { marks: true, clock: true }, examples: [{ title: 'Marks and the time strip', values: {} }, { title: 'Just the figures', values: { marks: false, clock: false } }],
    mount: (host, values, ctx) => page(host, values, ctx, { title: 'marks and time', clock: !!values.clock }),
    code: () => ({ js: "import { PageFrame, LinkCoordinator, PageClock, linkedPainter } from '/elements/drishti-linked/src/drishti_index.js';\nimport { paint } from '/elements/drishti-views-core/src/drishti_index.js';\n\n" + PAINT + "\n// a pick on the bars: the table and the line are asked again, with the brush as a filter tree\n// the time strip: new PageClock({ bus }) beside asOfControl(document, { strip: true })", element: '<div id="page"></div>' })
  }));

  demos.push(Object.assign({}, base, {
    id: 'linked-brush', library: 'drishti-linked-brush', title: 'Brushing: a range, a pick, the badges', about: 'drishti_linked_brush.js', types: ['PanelBrush'],
    summary: 'Drag a range on the line, click or press Space on a bar or a table row to pick it: the picked mark carries a bar and the rest dim, the other panels say "Filtered by Week W3 to W6" and the panel that holds the brush says "Picked". The keyboard does all of it (arrows, Shift+arrows, Space, Esc); on a touch screen a tap picks and a long press starts a range.',
    extra: [{ name: 'brush', control: { kind: 'switch' }, desc: 'Brushing and picking on the panels (off: the page only shows the others\' filters).' }],
    values: { brush: true }, examples: [{ title: 'Brush on', values: {} }, { title: 'Brush off', values: { brush: false } }],
    mount: (host, values, ctx) => page(host, values, ctx, { title: 'brushing' }),
    code: () => ({ js: "import { linkedPainter } from '/elements/drishti-linked/src/drishti_index.js';\n\n// the brush part is loaded by the painter when a panel says interact\nconst painter = linkedPainter({ coordinator: co, brush: true, ask });\n// a panel that can be brushed says so in its Sutra: interact: { as: filter, brush: x, by: week }", element: '<div id="page"></div>' })
  }));

  demos.push(Object.assign({}, base, {
    id: 'linked-chips', library: 'drishti-linked-chips', title: 'The chip strip', about: 'drishti_linked_chips.js', types: ['ChipStrip'],
    summary: 'The brushes of the page as one fixed row of chips: each says its mode (a filter or a highlight) as a glyph and a word, names the panel it came from and its menu says where it does not apply. A long row ends in "+N more", never wraps. Delete removes a chip, undo and redo walk the history.',
    extra: [{ name: 'chips', control: { kind: 'switch' }, desc: 'The chip strip above the panels.' },
      { name: 'crowd', control: { kind: 'select', values: ['0', '6'] }, desc: 'Extra brushes, more than one row holds.' }],
    values: { chips: true, crowd: '6' }, examples: [{ title: 'A crowded strip', values: {} }, { title: 'A few chips', values: { crowd: '0' } }],
    mount: (host, values, ctx) => page(host, values, ctx, { title: 'chips', crowd: Number(values.crowd) }),
    code: () => ({ js: "import { linkedPainter } from '/elements/drishti-linked/src/drishti_index.js';\n\nconst painter = linkedPainter({ coordinator: co, strip: { host: document.getElementById('chips') }, labels: (field) => labelOf(field), ask });", element: '<div id=\"chips\"></div>' })
  }));
  demos.push(Object.assign({}, base, {
    id: 'linked-live', library: 'drishti-linked-live', title: 'Live rows: the adapter, Pause and Resume', about: 'drishti_linked_live.js', types: ['LiveDeltaAdapter'],
    summary: 'A stand-in stream upserts a row (here on each press of Send an update, or every moment with Auto). The adapter shows the rows as the server sent them and never adds them up: the total is asked of the server again, at most once in a while. Pause stops applying and asking and says how many updates wait; Resume catches up with one batch and one ask.',
    extra: [{ name: 'auto', control: { kind: 'switch' }, desc: 'The stand-in stream sends an update every moment (off: one update for each press of Send an update).' }],
    values: { auto: false }, examples: [{ title: 'By hand', values: {} }, { title: 'A busy stream', values: { auto: true } }],
    mount: (host, values, ctx) => live(host, values, ctx),
    code: () => ({ js: "import { PageFrame, LinkCoordinator, PageClock } from '/elements/drishti-linked/src/drishti_index.js';\nimport { LiveDeltaAdapter } from '/elements/drishti-linked-live/src/drishti_live-entry.js';\n\nconst adapter = new LiveDeltaAdapter({ frame, coordinator: co, clock, entry: 'trades', askEvery: 1000,\n  channel: { subscribe: (handlers) => stream.on(handlers) } });   // handlers: snapshot, rows, resync, stale, gone\nclock.pause(true);   // 'N updates waiting' until clock.pause(false)", element: '<div id="page"></div>' })
  }));
}(typeof window !== 'undefined' ? window : globalThis));

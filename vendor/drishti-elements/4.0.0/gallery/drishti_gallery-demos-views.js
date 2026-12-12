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
/* The gallery's demo of drishti-views: a ViewModel (contract 1.x, made-up figures) painted by paint(): the title line, the strip, the
   freshness line, the function keys and panels in each of their states. The kinds' own drawings come with the next steps of the
   library; until then a kind is drawn as a titled panel that says so. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const prov = { layout: 'made-up', fingerprint: null, source: 'orders-service', generation: 7, fetchedAt: '2026-11-19T09:30:00Z', live: true,
    businessDate: '2026-11-19', updatedAt: '2026-11-19T09:29:58Z', staleAfter: 'PT5M', stale: false, sutra: null, masked: 0, maskedPanels: [] };
  const view = (stale) => ({
    contract: '1.0', ref: { kind: 'region', id: 'EMEA' }, title: { pill: 'Region · Orders', id: 'EMEA', with: { label: 'Owner', text: 'Northwind Sales' } },
    strip: [{ label: 'Booked', text: '18,420,350', emphasis: true }, { label: 'vs yesterday', text: '+4.2%', tone: 'pos' }, { label: 'Open orders', text: '1,287' }],
    panels: [
      { id: 'summary', kind: 'kv', title: 'Summary', area: 'main', inferred: false, empty: false, data: { fields: [{ label: 'Region', text: 'EMEA' }] } },
      { id: 'capacity', kind: 'gauge', title: 'Capacity', area: 'right', inferred: false, empty: true, error: 'E-2041 the capacity service did not answer' },
      { id: 'related', kind: 'links', title: 'Related', area: 'right', inferred: false, empty: true, denied: 'no access to team' },
      { id: 'events', kind: 'timeline', title: 'Events', area: 'right', inferred: true, explanation: 'a dated list was found', empty: true, data: { events: [], more: 0 } }],
    keys: [{ key: 'F9', label: 'Raw JSON', action: 'raw' }], provenance: Object.assign({}, prov, { stale: !!stale }), timings: {} });

  demos.push({
    id: 'view', library: 'drishti-views-core', kind: 'function', title: 'A view from a ViewModel', about: 'drishti_views-paint.js', types: ['PaintOptions'],
    events: ['ready', 'error', 'issues', 'link', 'key', 'patch'], keys: [], ag: false, sutra: () => null,
    summary: 'paint(el, viewModel) draws a whole screen a server describes as JSON: the title line, the strip of figures, how fresh it is, the function keys and every panel in its place and state. Frames of the live stream patch it in one animation frame.',
    extra: [{ name: 'density', control: { kind: 'select', values: ['comfortable', 'compact', 'terminal'] }, desc: 'The density of the view.' },
      { name: 'stale', control: { kind: 'switch' }, desc: 'The source is older than its threshold.' }],
    values: { density: 'compact', stale: false },
    examples: [{ title: 'Compact', values: {} }, { title: 'Stale', values: { stale: true } }, { title: 'Terminal', values: { density: 'terminal' } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
      host.appendChild(box);
      const handle = ctx.E.views_core.paint(box, view(values.stale), { density: values.density, shadow: false });
      ['link', 'key', 'patch'].forEach((n) => handle.on(n, (e) => ctx.log(n, JSON.stringify(e.detail))));
      return { target: box, element: box, ready: handle.ready, destroy: () => { handle.dispose(); box.remove(); } };
    },
    code: () => ({ js: "const view = Drishti.elements.views_core.paint(document.getElementById('orders'), '/views/orders.json', { density: 'compact' });\nview.ready.then(() => view.patch({ seq: 8, patches: [{ op: 'strip', index: 0, cell: { label: 'Booked', text: '18,432,850' } }] }));", element: '<div id="orders"></div>' })
  });

  const HOSTILE = {
    answer: 'The **desk limit** is 4.2M. See [the policy](https://intranet.example/policy) and ![chart](https://tracker.example/pixel.png).',
    markup: '<img src=x onerror=alert(1)> <script>steal()</script> [open it](javascript:alert(1))\n\n# A heading\n- one\n- two',
    bidi: 'Invoice total: ‮000,001$‬ and a hidden​mark.',
    long: Array(40).join('A long comment that keeps going. ')
  };
  demos.push({
    id: 'inert', library: 'drishti-views-core', kind: 'function', title: 'Inert content (untrusted words)', about: 'drishti_views-inert.js', types: ['InertOptions'],
    events: [], keys: [], ag: false, sutra: () => null,
    summary: 'Words from a source nobody here trusts (an AI answer, a comment, a news body, streamed output) drawn so that nothing in them can act: no script, no handler, no image load, no link to follow. A link is its words and its target as text, an image a placeholder, a bidi or zero-width character a visible token, and a length cap says what it left out.',
    extra: [{ name: 'content', control: { kind: 'select', values: ['answer', 'markup', 'bidi', 'long'] }, desc: 'The untrusted words.' },
      { name: 'markup', control: { kind: 'select', values: ['basic', 'plain'] }, desc: 'basic: headings, lists, emphasis, code; plain: the words as they are.' },
      { name: 'max', control: { kind: 'number' }, desc: 'The length cap in characters (default 20000).' }],
    values: { content: 'answer', markup: 'basic', max: 20000 },
    examples: [{ title: 'An AI answer with a link and an image', values: {} }, { title: 'Markup that tries to act', values: { content: 'markup' } }, { title: 'Hidden characters', values: { content: 'bidi', markup: 'plain' } }, { title: 'Capped', values: { content: 'long', max: 300 } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, el = doc.createElement('drishti-inert');
      el.setAttribute('label', 'From the assistant · not verified');
      el.setAttribute('markup', values.markup === 'plain' ? 'plain' : 'basic');
      if (values.max) { el.setAttribute('max', String(values.max)); }
      el.addEventListener('drishti:inert-truncated', (e) => ctx.log('inert-truncated', JSON.stringify(e.detail)));
      host.appendChild(el);
      el.text = HOSTILE[values.content] || HOSTILE.answer;
      return { target: el, element: el, ready: Promise.resolve(), destroy: () => el.remove() };
    },
    code: () => ({ js: "const E = Drishti.elements.views_core;\nconst el = document.createElement('drishti-inert');\nel.setAttribute('label', 'From the assistant');\nel.setAttribute('max', '20000');\nel.text = untrustedText;   // links become words and a target, images a placeholder, hidden characters tokens\nhost.append(el);\n\n// or nodes for your own frame\nconst { nodes, truncated } = E.inertContent(document, untrustedText, { markup: 'basic', max: 5000 });", element: "<drishti-inert label=\"From the assistant\" max=\"20000\"></drishti-inert>" })
  });

  const pastView = () => ({
    contract: '1.0', ref: { kind: 'book', id: 'RATES' }, title: { pill: 'Book · Rates', id: 'RATES' },
    strip: [{ label: 'Positions', text: '1,287' }],
    panels: [{ id: 'sum', kind: 'kv', title: 'Summary', area: 'main', inferred: false, empty: false, data: { fields: [{ label: 'Book', text: 'RATES' }] },
      notices: [{ id: 'partial', text: 'Partial data: 2 of 5 desks answered', tone: 'warn' }, { id: 'src', text: 'Prices from the end-of-day snapshot' }],
      actions: [{ id: 'approve', label: 'Approve', requires: 'approve' }] },
      { id: 'note', kind: 'markdown', title: 'Note', area: 'main', inferred: false, empty: false, data: { text: 'Reading goes on in the past: see [the book policy](https://intranet.example/policy).' } }],
    keys: [], provenance: Object.assign({}, prov), timings: {} });
  demos.push({
    id: 'historical', library: 'drishti-views-core', kind: 'function', title: 'A past view (as of)', about: 'drishti_views-historical.js', types: [],
    events: [], keys: [], ag: false, sutra: () => null,
    summary: 'A view that follows an as-of control: the value of the past marks it (a line in the banner, the class dv-historical), its buttons and form submits are disabled when the past is read only, and a trigger that would write is refused with a blocked event. Notices on a panel are one status line.',
    extra: [{ name: 'past', control: { kind: 'switch' }, desc: 'The as-of value is a past date (live: off).' }],
    values: { past: true },
    examples: [{ title: 'A past date: read only', values: {} }, { title: 'Live', values: { past: false } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' }), bus = ctx.E.kernel.createBus();
      host.appendChild(box);
      const handle = ctx.E.views_core.paint(box, pastView(), { shadow: false, asOf: bus, host: { allowed: () => true } });
      ['historical', 'blocked'].forEach((n) => handle.on(n, (e) => ctx.log(n, JSON.stringify(e.detail))));
      handle.ready.then(() => bus.emit('asof.changed', values.past ? { value: { date: '2026-11-27' }, live: false, historical: true, actionsDisabled: true } : { value: 'live', live: true, historical: false, actionsDisabled: false }));
      return { target: box, element: box, ready: handle.ready, destroy: () => { handle.dispose(); box.remove(); } };
    },
    code: () => ({ js: "const core = Drishti.elements.app, views = Object.assign({}, Drishti.elements.views_spec, Drishti.elements.views_core, Drishti.elements.views_kinds);\nconst view = views.paint(el, '/views/book.json', { asOf: true });   // true: the page's shared bus, or any bus\nview.on('blocked', (e) => say('Read only: this is a past view'));\nconst asof = new core.AsOf(document, { kind: 'date', value: 'live' });   // publishes asof.changed\n// the host reads the past (the view's address, its bind) and paints; the view marks itself and refuses writes", element: '<div id="book"></div>' })
  });

  /* select: multi and bulk actions (contract 1.4): made-up orders. */
  const bulkView = () => ({
    contract: '1.4', ref: { kind: 'book', id: 'RATES' }, title: { pill: 'Book · Rates', id: 'RATES' }, strip: [], keys: [], timings: {},
    provenance: { layout: null, fingerprint: null, source: 'made up', generation: 1, fetchedAt: null, live: false, businessDate: '2026-12-01', updatedAt: null, staleAfter: null, stale: false, sutra: null, masked: 0, maskedPanels: null },
    panels: [{ id: 'orders', kind: 'table', title: 'Orders', area: 'main', inferred: false, empty: false, select: 'multi',
      actions: [{ id: 'approve', label: 'Approve', bulk: true, requires: 'approve' }, { id: 'cancel', label: 'Cancel', bulk: true, confirm: 'Cancel the selected orders?' }, { id: 'export', label: 'Export all' }],
      data: { columns: ['Order', 'Desk', 'Qty'], numeric: [false, false, true], rows: ['O-1001', 'O-1002', 'O-1003', 'O-1004', 'O-1005', 'O-1006'].map((id, i) => ({ cells: [{ text: id }, { text: ['Rates', 'FX', 'Credit'][i % 3] }, { text: String(1000 * (i + 1)) }], highlight: false, path: id })) } }]
  });
  demos.push({
    id: 'bulk', library: 'drishti-views-kinds', kind: 'function', title: 'Select several rows (bulk actions)', about: 'drishti_views-tables.js', types: [],
    events: [], keys: [], ag: false, sutra: () => null,
    summary: 'A panel with select: multi (a table, a grid or a live table) gets a checkbox column, a "select all loaded" box and a bulk bar that counts the rows selected and lists the actions marked bulk. Running one sends the selected keys once, after one confirm; the host decides what it does. A past view shows no checkboxes.',
    extra: [{ name: 'past', control: { kind: 'switch' }, desc: 'The as-of value is a past date: no checkboxes, no bar.' }],
    values: { past: false },
    examples: [{ title: 'Live: select and approve', values: {} }, { title: 'A past date', values: { past: true } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' }), bus = ctx.E.kernel.createBus();
      host.appendChild(box);
      const handle = ctx.E.views_core.paint(box, bulkView(), { shadow: false, asOf: bus, host: { allowed: () => true, run: (e, where) => ctx.log('run', e.action + ' ' + JSON.stringify(where.keys || [])) } });
      handle.on('select', (e) => ctx.log('select', JSON.stringify(e.detail.keys)));
      if (values.past) { handle.ready.then(() => bus.emit('asof.changed', { value: { date: '2026-11-27' }, live: false, historical: true, actionsDisabled: true })); }
      return { target: box, element: box, ready: handle.ready, destroy: () => { handle.dispose(); box.remove(); } };
    },
    code: () => ({ js: "const view = Drishti.elements.views_core.paint(el, '/views/orders.json', { host: { allowed: () => true, run: (effect, where) => send(effect.action, where.keys) } });\nview.on('select', (e) => say(e.detail.panel + ': ' + e.detail.keys.length + ' selected'));   // the panel's selection, in the order shown", element: '<div id="orders"></div>' })
  });

  /* Threads and the board are lazy parts of drishti-views: the page loads them when it draws one (loadPart). Made-up people and words. */
  const THREAD_MESSAGES = [
    { id: 'm1', thread: 'Pricing review', author: 'Ana Ortiz', role: 'analyst', at: '2026-12-01T09:02:00Z', body: 'The **curve** moved 4 bp overnight. See [the note](https://intranet.example/note) and ![chart](https://tracker.example/pixel.png).', state: 'open', labels: ['curve'] },
    { id: 'm2', thread: 'Pricing review', author: 'Ben Hale', role: 'reviewer', at: '2026-12-01T09:10:00Z', body: 'Agreed. Please attach the source.\n\n- snapshot time\n- the curve id', state: 'open' },
    { id: 'm3', thread: 'Pricing review', author: { $masked: true, reason: 'desk' }, role: 'desk', at: '2026-12-01T09:14:00Z', body: { $masked: true, reason: 'desk' }, state: 'hold' },
    { id: 'm4', thread: 'Limit breach', author: 'Chi Wu', role: 'risk', at: '2026-12-01T08:30:00Z', body: '<img src=x onerror=alert(1)> <script>steal()</script> [open it](javascript:alert(1))', state: 'done', labels: ['urgent', 'desk 4'] },
    { id: 'm5', thread: 'Limit breach', author: 'Dee Park', role: 'desk', at: '2026-12-01T08:41:00Z', body: Array(12).join('A long comment that keeps going. '), state: 'open' }
  ];
  const THREAD_STATES = { open: { label: 'Open', tone: 'accent', glyph: '●' }, hold: { label: 'On hold', tone: 'warn', glyph: '⏸' }, done: { label: 'Done', tone: 'ok', glyph: '✓' } };
  demos.push({
    id: 'threads', library: 'drishti-views-core', kind: 'function', title: 'Threads (a discussion)', about: 'drishti_threads-view.js', types: ['ThreadsOptions', 'ThreadMessage'], events: ['THREADS_EVENTS'], keys: [], ag: false, sutra: () => null,
    summary: 'Messages grouped by thread, in order, each body drawn by the inert renderer (nothing in it can act). A thread opens and closes; the count is the host\'s when given, else the messages held and the word "loaded". A message being written (a streamed answer) says "Draft", is never in a live region and is announced "is writing" at most every five seconds. A restricted author or body is the one restricted chip; the table below lists every message. The component posts nothing: a composer is the host\'s own element in a slot.',
    extra: [{ name: 'density', control: { kind: 'select', values: ['comfortable', 'compact', 'terminal'] }, desc: 'Row height and type size.' },
      { name: 'open', control: { kind: 'select', values: ['all', 'last'] }, desc: 'Which threads are open at the start.' },
      { name: 'hostCounts', control: { kind: 'switch' }, desc: 'The host gives the counts (250 and 12), not the messages held.' },
      { name: 'stream', control: { kind: 'switch' }, desc: 'A provisional message is being written, then committed.' }],
    values: { density: 'compact', open: 'all', hostCounts: false, stream: false },
    examples: [{ title: 'Two threads', values: {} }, { title: 'Host counts', values: { hostCounts: true } }, { title: 'A message being written', values: { stream: true } }, { title: 'Only the last thread open', values: { open: 'last' } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
      host.appendChild(box);
      ctx.E.values.registerMaskReasons({ desk: 'this desk is restricted to its members' });
      let threads = null, timer = 0, gone = false;
      const ready = ctx.E.kernel.load('drishti-views-threads').then((P) => {
        if (gone) { return; }
        threads = new P.Threads(box, { messages: THREAD_MESSAGES, states: THREAD_STATES, density: values.density, open: values.open, label: 'Pricing discussion', height: 360,
          counts: values.hostCounts ? { 'Pricing review': 250, 'Limit breach': 12 } : undefined });
        ['select', 'threadOpened', 'streamCommitted', 'streamAborted'].forEach((n) => threads.on(n, (e) => ctx.log(n, JSON.stringify(e.id || e))));
        if (values.stream) {
          const s = threads.stream('s1', { author: 'Assistant', role: 'assistant', thread: 'Pricing review' }), words = 'The source is the 09:00 snapshot; I will attach the curve id next.'.split(' ');
          let i = 0;
          timer = setInterval(() => { if (i < words.length) { s.append((i ? ' ' : '') + words[i++]); } else { clearInterval(timer); s.commit({ ref: 'm-assistant-1' }); } }, 400);
        }
      });
      return { target: box, element: box, ready: ready, destroy: () => { gone = true; if (timer) { clearInterval(timer); } if (threads) { threads.destroy(); } box.remove(); } };
    },
    code: () => ({ js: "const P = await Drishti.elements.kernel.load('drishti-views-threads');\nconst threads = new P.Threads(el, { messages: rows, states: { open: { label: 'Open', tone: 'accent', glyph: '●' } }, counts: { 'Pricing review': 250 } });\nconst s = threads.stream('s1', { author: 'Assistant' });   // a message being written\ns.append('Hello'); s.commit({ ref: 'm-9' });   // or s.abort('stopped')\nthreads.on('select', (e) => open(e.link));" })
  });

  const BOARD_ROWS = [['c1', 'Fix the curve', 'todo', 'rates', 'P1', 3], ['c2', 'Add the source', 'todo', 'rates', 'P2', 1], ['c3', 'Review limits', 'doing', 'risk', 'P1', 5], ['c4', 'Close the audit', 'doing', 'risk', 'P3', 2],
    ['c5', 'Publish the report', 'done', 'rates', 'P2', 2], ['c6', 'Restricted item', 'todo', 'risk', 'P1', 8], ['c7', 'Old ticket', 'parked', 'rates', 'P3', 1]]
    .map((r) => ({ id: r[0], title: r[1], status: r[2], team: r[3], prio: r[4], pts: r[5] }));
  demos.push({
    id: 'board', library: 'drishti-views-core', kind: 'function', title: 'Board (cards in columns)', about: 'drishti_board-view.js', types: ['BoardOptions', 'BoardColumns'], events: ['BOARD_EVENTS'], keys: [], ag: false, sutra: () => null,
    summary: 'Cards in columns, optionally in lanes, each column a scroll window (10,000 cards are a dozen nodes). A header count is the host\'s when it gave one; a value that is not a listed column goes to "Other". The board changes nothing itself: a move (M, the arrows, Enter, or a drag) raises `move` and the card stays until the host\'s transaction. A restricted title is the one restricted chip; the table below lists every card.',
    extra: [{ name: 'density', control: { kind: 'select', values: ['comfortable', 'compact', 'terminal'] }, desc: 'Card height and type size.' },
      { name: 'lanes', control: { kind: 'switch' }, desc: 'Horizontal bands by team.' },
      { name: 'move', control: { kind: 'switch' }, desc: 'The keyboard and a drag raise move; this demo, as the host, applies it.' },
      { name: 'hostCounts', control: { kind: 'switch' }, desc: 'The host gives the column counts (the board holds only some cards).' }],
    values: { density: 'compact', lanes: false, move: true, hostCounts: false },
    examples: [{ title: 'Columns', values: {} }, { title: 'Lanes by team', values: { lanes: true } }, { title: 'Host counts', values: { hostCounts: true } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
      host.appendChild(box);
      ctx.E.values.registerMaskReasons({ desk: 'this card is restricted to its desk' });
      let board = null, gone = false;
      const rows = BOARD_ROWS.map((r) => (r.id === 'c6' ? Object.assign({}, r, { title: { $masked: true, reason: 'desk' } }) : r));
      const ready = ctx.E.kernel.load('drishti-views-board').then((P) => {
        if (gone) { return; }
        board = new P.Board(box, { rows: rows, columns: { field: 'status', order: ['todo', 'doing', 'done'], labels: { todo: 'To do', doing: 'Doing', done: 'Done' } },
          lanes: values.lanes ? { field: 'team', order: ['rates', 'risk'], labels: { rates: 'Rates', risk: 'Risk' } } : undefined,
          card: { title: 'title', chips: [{ field: 'prio', tone: 'warn' }, 'team'], measure: { field: 'pts', format: (v) => v + ' pts' } },
          counts: values.hostCounts ? { todo: 140, doing: 31, done: 902, Other: 4 } : undefined, move: !!values.move, density: values.density, label: 'Work board', height: 280 });
        board.on('select', (e) => ctx.log('select', e.id));
        board.on('move', (e) => { ctx.log('move', JSON.stringify(e)); board.applyTransaction({ update: [{ id: e.id, status: e.to.column === '\u0000other' ? 'parked' : e.to.column, team: e.to.lane || undefined }] }); });
      });
      return { target: box, element: box, ready: ready, destroy: () => { gone = true; if (board) { board.destroy(); } box.remove(); } };
    },
    code: () => ({ js: "const P = await Drishti.elements.kernel.load('drishti-views-board');\nconst board = new P.Board(el, { rows: cards, columns: { field: 'status', order: ['todo', 'doing', 'done'] },\n  card: { title: 'title', chips: ['prio'] }, counts: { todo: 140 }, move: true });\nboard.on('move', (e) => host.move(e.id, e.to));   // the board changes nothing: answer with a transaction\nboard.applyTransaction({ update: [{ id: 'c1', status: 'doing' }] });" })
  });
  /* Field parameters (mock-up 4, option A): the page's parameter bar chooses WHICH field a visual draws. The "server" here is a function: it answers the view built for the
     choices (host.bind), writing the chosen measure and axis into the chart's and the table's data, so one pick redraws both and nothing else. */
  const FP_FIELDS = [{ name: 'desk', type: 'string', label: 'Desk' }, { name: 'region', type: 'string', label: 'Region' }, { name: 'ccy', type: 'string', label: 'Currency' },
    { name: 'PnL', type: 'number', label: 'PnL' }, { name: 'Delta', type: 'number', label: 'Delta' }, { name: 'VaR', type: 'number', label: 'VaR' }];
  const FP_ROWS = [['Rates', 'AMER', 'USD', 420, 90, 210], ['Credit', 'EMEA', 'EUR', -130, 40, 180], ['FX', 'APAC', 'JPY', 260, -20, 120], ['Equity', 'LATAM', 'GBP', -60, 110, 95], ['Commod', 'AMER', 'CHF', 310, 60, 140]];
  const fpView = (ctl) => {
    const measure = ctl.measure || 'PnL', axis = ctl.axis || 'desk', byMeasure = ctl.sort === 'by-measure', mi = FP_FIELDS.findIndex((f) => f.name === measure);
    const rows = FP_ROWS.slice().sort((a, b) => (byMeasure ? b[mi] - a[mi] : 0));
    const opt = (v, l) => ({ value: v, label: l || v });
    return { contract: '1.7', ref: { kind: 'desk', id: 'ALL' }, title: { pill: 'Field parameters', id: 'ALL', with: null }, strip: [], keys: [], timings: {}, provenance: Object.assign({}, prov, { generation: 1 }),
      datasets: { t: { key: ['desk'], fields: FP_FIELDS, values: rows } },
      panels: [{ id: 'chart', kind: 'chart', title: measure + ' by ' + axis, span: 6, height: 10, inferred: false, empty: false, data: { dataset: 't', type: 'bar', x: axis, y: [{ field: measure }] } },
        { id: 'table', kind: 'grid', title: 'The table follows the same choice', span: 6, height: 10, inferred: false, empty: false, data: { dataset: 't', columns: [{ field: axis }, { field: measure }] } }],
      controls: [{ id: 'measure', kind: 'segmented', label: 'Measure', options: [opt('PnL'), opt('Delta'), opt('VaR')], value: measure, reads: ['chart', 'table'] },
        { id: 'axis', kind: 'dropdown', label: 'Axis', required: true, options: [opt('desk', 'Desk'), opt('region', 'Region'), opt('ccy', 'Currency')], value: axis, reads: ['chart', 'table'] },
        { id: 'sort', kind: 'toggle', label: 'Sort', options: [opt('as-is', 'as is'), opt('by-measure', 'by measure')], value: ctl.sort || 'as-is', reads: ['chart', 'table'] }] };
  };
  demos.push({
    id: 'field-parameters', library: 'drishti-views-core', kind: 'function', title: 'Field parameters (the page parameter bar)', about: 'drishti_views-controls.js', types: [],
    events: ['ready', 'control-change', 'bound'], keys: [], ag: false, sutra: () => null,
    summary: 'A field parameter is a page control whose choice names the field or measure a visual draws. The bar is the page\'s controls row (Measure, Axis, Sort); one pick asks the host\'s bind, the answer writes the chosen field into the chart\'s and the table\'s data, and both are drawn again while the rest of the page stays. On a phone the bar wraps.',
    extra: [{ name: 'measure', control: { kind: 'select', values: ['PnL', 'Delta', 'VaR'] }, desc: 'The measure the chart and the table draw first.' },
      { name: 'axis', control: { kind: 'select', values: ['desk', 'region', 'ccy'] }, desc: 'The field of the axis.' }],
    values: { measure: 'PnL', axis: 'desk' },
    examples: [{ title: 'PnL by desk', values: {} }, { title: 'VaR by region', values: { measure: 'VaR', axis: 'region' } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
      host.appendChild(box);
      const handle = ctx.E.views_core.paint(box, fpView({ measure: values.measure, axis: values.axis }), { shadow: false, complete: true,
        host: { bind: (req) => { ctx.log('bind', JSON.stringify(req.params || req.controls || {})); return fpView(req.controls || {}); } } });
      ['control-change', 'bound'].forEach((n) => handle.on(n, (e) => ctx.log(n, JSON.stringify(e.detail && e.detail.control !== undefined ? { control: e.detail.control, value: e.detail.value } : e.detail))));
      return { target: box, element: box, ready: handle.ready, destroy: () => { handle.dispose(); box.remove(); } };
    },
    code: () => ({ js: "const view = Drishti.elements.views_core.paint(el, viewModel, {\n  host: { bind: (req) => fetch('/views/desk?' + req.query).then((r) => r.json()) }   // the server writes the chosen field into the panels' data\n});\nview.on('control-change', (e) => console.log(e.detail.control, e.detail.value));" })
  });
}(typeof window !== 'undefined' ? window : null));

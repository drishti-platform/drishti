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

  GAL.dataset('orders-view', { as: 'ordersView', words: 'a screen of one region as a ViewModel (your server answers it)', make: () => view(false) });
  GAL.dataset('orders-view-stale', { as: 'staleView', words: 'the same screen when the source is older than its threshold', make: () => view(true) });

  const painted = (id, title, words, dataset, attrs, more) => Object.assign({ id, title, words, height: 460, element: { tag: 'elements-view', attrs: Object.assign({ label: title, density: 'compact' }, attrs), props: { viewModel: { $data: dataset } } } }, more);

  demos.push({ id: 'view', library: 'drishti-views-core', title: 'A view from a ViewModel', about: 'drishti_views-paint.js', types: ['PaintOptions'], events: ['ready', 'error', 'issues', 'link', 'key', 'patch'], keys: [],
    summary: 'A whole screen a server describes as JSON: the title line, the strip of figures, how fresh it is, the function keys and every panel in its place and state. Frames of the live stream patch it in one animation frame.',
    examples: [painted('view-compact', 'A screen of one region', 'A panel can be ready, empty, refused or failed, and says which.', 'orders-view'),
      painted('view-stale', 'A stale source', 'provenance.stale marks figures older than the source allows.', 'orders-view-stale'),
      painted('view-patched', 'Patch one figure', 'patch() applies a frame from your stream to what is drawn.', 'orders-view', {}, {
        element: { tag: 'elements-view', attrs: { label: 'Patch one figure', density: 'compact' }, props: { viewModel: { $data: 'orders-view' } },
          on: { painted: (detail) => { detail.handle.patch({ seq: 8, patches: [{ op: 'strip', index: 0, cell: { label: 'Booked', text: '18,432,850', emphasis: true } }] }); } } } })] });


  GAL.dataset('view-events', { as: 'viewEvents', words: 'a stand-in for your page\'s drishti-events: it sends a changed figure every second (your Events, or give live the address alone)', make: () => ({
    subscribe: (topic, listen) => {
      let seq = 0;
      const timer = setInterval(() => {
        seq += 1;
        listen({ kind: 'view.frame', data: { seq, patches: [{ op: 'strip', index: 0, cell: { label: 'Booked', text: (18420350 + seq * 1250).toLocaleString('en-US'), emphasis: true } }] } });
        if (seq >= 600) { clearInterval(timer); }
      }, 1000);
      return { off: () => clearInterval(timer) };
    },
    on: () => () => {},
    metrics: () => ({ server: { state: 'open' } })
  }) });

  const pastView = () => ({
    contract: '1.0', ref: { kind: 'book', id: 'RATES' }, title: { pill: 'Book · Rates', id: 'RATES' },
    strip: [{ label: 'Positions', text: '1,287' }],
    panels: [{ id: 'sum', kind: 'kv', title: 'Summary', area: 'main', inferred: false, empty: false, data: { fields: [{ label: 'Book', text: 'RATES' }] },
      notices: [{ id: 'partial', text: 'Partial data: 2 of 5 desks answered', tone: 'warn' }, { id: 'src', text: 'Prices from the end-of-day snapshot' }],
      actions: [{ id: 'approve', label: 'Approve', requires: 'approve' }] },
      { id: 'note', kind: 'markdown', title: 'Note', area: 'main', inferred: false, empty: false, data: { text: 'Reading goes on in the past: see [the book policy](https://intranet.example/policy).' } }],
    keys: [], provenance: Object.assign({}, prov), timings: {} });
  GAL.dataset('past-view-live', { as: 'liveBook', words: 'the same book, live', make: () => pastView() });
  GAL.dataset('past-view-old', { as: 'oldBook', words: 'the same book as it was on a past date (historical and asOf say so)', make: () => Object.assign(pastView(), { historical: true, asOf: { date: '2026-11-27' } }) });

  const bookEx = (id, title, words, dataset, extra) => ({ id, title, words, height: 420,
    element: { tag: 'elements-view', attrs: { label: title }, props: Object.assign({ options: { asOf: true, host: { allowed: () => true } }, viewModel: { $data: dataset } }) } });

  demos.push({ id: 'historical', library: 'drishti-views-core', title: 'A past view (as of)', about: 'drishti_views-historical.js', types: [], events: [], keys: [],
    summary: 'A view that follows an as-of control. A past view is marked, its buttons and form submits are disabled when the past is read only, and a trigger that would write is refused. Notices on a panel are one status line.',
    examples: [bookEx('view-past', 'A past date: read only', 'historical: true in the ViewModel, with asOf, marks the view and disables writing.', 'past-view-old'),
      bookEx('view-live', 'Live', 'The same screen, live.', 'past-view-live')] });

  /* select: multi and bulk actions (contract 1.4): made-up orders. */
  const bulkView = () => ({
    contract: '1.4', ref: { kind: 'book', id: 'RATES' }, title: { pill: 'Book · Rates', id: 'RATES' }, strip: [], keys: [], timings: {},
    provenance: { layout: null, fingerprint: null, source: 'made up', generation: 1, fetchedAt: null, live: false, businessDate: '2026-12-01', updatedAt: null, staleAfter: null, stale: false, sutra: null, masked: 0, maskedPanels: null },
    panels: [{ id: 'orders', kind: 'table', title: 'Orders', area: 'main', inferred: false, empty: false, select: 'multi',
      actions: [{ id: 'approve', label: 'Approve', bulk: true, requires: 'approve' }, { id: 'cancel', label: 'Cancel', bulk: true, confirm: 'Cancel the selected orders?' }, { id: 'export', label: 'Export all' }],
      data: { columns: ['Order', 'Desk', 'Qty'], numeric: [false, false, true], rows: ['O-1001', 'O-1002', 'O-1003', 'O-1004', 'O-1005', 'O-1006'].map((id, i) => ({ cells: [{ text: id }, { text: ['Rates', 'FX', 'Credit'][i % 3] }, { text: String(1000 * (i + 1)) }], highlight: false, path: id })) } }]
  });
  GAL.dataset('bulk-orders-view', { as: 'bulkView', words: 'a table of orders with select: multi and bulk actions, synthetic', make: () => bulkView() });
  GAL.dataset('bulk-orders-past', { as: 'bulkPastView', words: 'the same table on a past date', make: () => Object.assign(bulkView(), { historical: true, asOf: { date: '2026-11-27' } }) });

  const bulkEx = (id, title, words, dataset) => ({ id, title, words, height: 460,
    element: { tag: 'elements-view', attrs: { label: title }, props: { options: { asOf: true, host: { allowed: () => true, run: (effect, where) => { console.log(effect.action, where.keys); } } }, viewModel: { $data: dataset } },
      on: { painted: (detail) => { detail.handle.on('select', (e) => console.log('selected', e.detail.keys)); } } } });

  demos.push({ id: 'bulk', library: 'drishti-views-kinds', title: 'Select rows and act on many', about: 'drishti_views-bulk.js', types: [], events: [], keys: [],
    summary: 'A panel with select: multi gets a checkbox column, a select-all box and a bulk bar that counts the rows selected and lists the bulk actions. Running one sends the selected keys once, after one confirm; your code decides what it does. A past view shows no checkboxes.',
    examples: [bulkEx('view-bulk', 'Select and approve', 'run receives the action and the selected keys.', 'bulk-orders-view'),
      bulkEx('view-bulk-past', 'On a past date', 'No checkboxes and no bar.', 'bulk-orders-past')] });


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
  GAL.dataset('field-view', { as: 'fieldView', words: 'a chart and a table of five desks, the measure and axis chosen by page controls', make: () => fpView({ measure: 'PnL', axis: 'desk' }) });
  GAL.dataset('field-view-var', { as: 'varView', words: 'the same screen with VaR by region', make: () => fpView({ measure: 'VaR', axis: 'region' }) });
  GAL.dataset('field-bind', { as: 'bind', words: 'a stand-in for your server: answers the view built for the choices', make: () => (req) => fpView(req.controls || {}) });

  const fieldEx = (id, title, words, dataset) => ({ id, title, words, height: 520,
    element: { tag: 'elements-view', attrs: { complete: true, label: title }, props: { options: { host: { bind: { $data: 'field-bind' } } }, viewModel: { $data: dataset } },
      on: { painted: (detail) => { detail.handle.on('control-change', (e) => console.log(e.detail.control, e.detail.value)); } } } });

  demos.push({ id: 'field-parameters', library: 'drishti-views-core', title: 'Field parameters (the page parameter bar)', about: 'drishti_views-controls.js', types: [], events: [], keys: [],
    summary: 'A page control whose choice names the field or measure a visual draws. One pick asks your bind, the answer writes the chosen field into the chart\'s and the table\'s data, and both are drawn again while the rest of the page stays.',
    examples: [fieldEx('view-fields-pnl', 'PnL by desk', 'Pick another measure or axis in the bar.', 'field-view'), fieldEx('view-fields-var', 'VaR by region', 'The same controls, another start.', 'field-view-var'),
      { id: 'view-fields-restored', title: 'Choices restored from the address', words: 'controls takes the query text a reader saved, so the parameter bar opens with those choices.', height: 520,
        element: { tag: 'elements-view', attrs: { complete: true, label: 'Choices restored' }, props: { options: { host: { bind: { $data: 'field-bind' } } }, viewModel: { $data: 'field-view-var' }, controls: 'ctl.measure=VaR&ctl.axis=region' } } }] });
}(typeof window !== 'undefined' ? window : null));

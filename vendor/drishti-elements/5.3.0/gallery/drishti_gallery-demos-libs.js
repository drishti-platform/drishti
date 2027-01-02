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
/* The gallery's demos of the chart, graph, tree, events and designer libraries that have no element of their own, one descriptor per
   example: distribution and share charts, maps, a ViewModel's chart panels, Vega-Lite, a sparkline, a graph's tables, a tree grid, the
   events client, mock server and inspector, and the rules editor. All figures and names are invented. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  const SPEND = [{ team: 'Logistics', category: 'Fuel', cost: 186000 }, { team: 'Logistics', category: 'Repairs', cost: 74000 }, { team: 'Logistics', category: 'Leases', cost: 132000 },
    { team: 'Warehouse', category: 'Power', cost: 58000 }, { team: 'Warehouse', category: 'Leases', cost: 240000 }, { team: 'Warehouse', category: 'Repairs', cost: 22000 },
    { team: 'Office', category: 'Power', cost: 18000 }, { team: 'Office', category: 'Leases', cost: 96000 }];
  const chart = (id, title, words, spec, data) => ({ id, title, words, height: 380, data, element: { tag: 'drishti-chart', attrs: { density: 'compact' }, props: { spec } } });

  demos.push({
    id: 'chart-shares', library: 'drishti-chart-kinds', title: 'Shares, flows and gauges', about: 'drishti_chart-kinds2.js', types: ['ChartOptions'],
    summary: 'Treemap, donut, sankey and gauge kinds for how a total splits and where it goes.',
    examples: [
      chart('chart-treemap', 'Cost by team and category', 'levels names the fields from the top; the area is the value.', { kind: 'treemap', title: 'Cost by team and category', data: { rows: SPEND }, levels: ['team', 'category'], value: { field: 'cost', format: 'money' } }),
      chart('chart-sankey', 'Where the orders go', 'source and target name the two ends of each flow.', { kind: 'sankey', title: 'Orders from channel to depot', data: { rows: [
        { from: 'Web', to: 'Lyon depot', orders: 420 }, { from: 'Web', to: 'Leeds depot', orders: 310 }, { from: 'Phone', to: 'Lyon depot', orders: 90 }, { from: 'Partners', to: 'Leeds depot', orders: 160 }, { from: 'Partners', to: 'Porto depot', orders: 210 }] },
        source: 'from', target: 'to', value: { field: 'orders' } }),
      chart('chart-gauge', 'A capacity gauge with bands', 'bands say where good ends and bad begins.', { kind: 'gauge', title: 'Warehouse capacity used', data: { rows: [{ used: 0.83 }] }, value: { field: 'used', title: 'used', format: 'percent' }, min: 0, max: 1,
        bands: [{ to: 0.7, tone: 'good' }, { to: 0.9, tone: 'warn' }, { to: 1, tone: 'bad' }] })
    ]
  });

  demos.push({
    id: 'chart-map-world', library: 'drishti-chart-maps', title: 'Figures on a world map', about: 'drishti_map-view.js', types: ['ChartOptions'],
    summary: 'A choropleth by country code with quantile classes, drill to regions, and a ranking or a table beside it.',
    examples: [{ id: 'chart-map-countries', title: 'Sales by country', words: 'place names the field with the ISO alpha-3 code; drill: "regions" opens a country on double-click.', height: 480,
      data: ['world-exposure'],
      element: { tag: 'drishti-chart', attrs: { density: 'compact', 'map-mode': 'ranking' }, props: {
        spec: { kind: 'map', title: 'Exposure by country', data: { rows: { $data: 'world-exposure' } }, place: 'code', id: 'code', metrics: [{ field: 'ead', title: 'Exposure', format: 'money' }, { field: 'cpty', title: 'Counterparties', format: 'integer' }],
          scale: { type: 'quantile', classes: 5 }, drill: 'regions' } } } }]
  });

  const panel = (title, words, extra, viewModel, height) => Object.assign({ title, words, height: height || 420, element: { tag: 'elements-view', attrs: { complete: true, label: title }, props: { viewModel } } }, extra);

  demos.push({
    id: 'chart-panels', library: 'drishti-chart-panels', title: 'Chart panels of a view', about: 'drishti_chart-panels.js', types: [],
    summary: 'The chart kinds a ViewModel carries: each panel holds its own small series and the view draws it.',
    examples: [panel('Waterfall, histogram and donut', 'Each panel names its kind and holds the figures already worked out.', { id: 'panels-operations' }, { contract: '1.4', title: { pill: 'Operations', id: 'Week 46', with: null }, panels: [
      { id: 'bridge', kind: 'waterfall', title: 'Stock change', span: 6, data: { steps: [{ label: 'Opening', value: 1200, total: true }, { label: 'Received', value: 340 }, { label: 'Shipped', value: -410 }, { label: 'Scrapped', value: -25 }, { label: 'Closing', value: 1105, total: true }] } },
      { id: 'share', kind: 'hbar', title: 'Shipments by depot', span: 6, data: { shape: 'donut', bars: [{ label: 'Lyon', value: 510, text: '510' }, { label: 'Leeds', value: 470, text: '470' }, { label: 'Porto', value: 210, text: '210' }] } },
      { id: 'pick', kind: 'histogram', title: 'Picking time (minutes)', span: 12, data: { bins: [{ label: '0-2', count: 41 }, { label: '2-4', count: 118 }, { label: '4-6', count: 96 }, { label: '6-8', count: 37 }, { label: '8+', count: 12 }], markers: [] } }] })]
  });

  demos.push({
    id: 'chart-map-panel', library: 'drishti-chart-map', title: 'A map panel in a view', about: 'drishti_chart-map.js', types: [],
    summary: 'A ViewModel panel of kind map: countries shaded and points placed, with links.',
    examples: [panel('Depots and their deliveries', 'shade colours countries by code; points mark places by longitude and latitude.', { id: 'map-panel-depots' }, { contract: '1.4', title: { pill: 'Network', id: 'Deliveries', with: null }, panels: [
      { id: 'map', kind: 'map', title: 'Deliveries by country', data: { shade: { label: 'Deliveries', items: [{ code: 'FRA', value: 840, text: '840' }, { code: 'GBR', value: 620, text: '620' }, { code: 'PRT', value: 210, text: '210' }, { code: 'ESP', value: 300, text: '300' }] },
        points: [{ label: 'Lyon depot', lon: 4.83, lat: 45.76 }, { label: 'Leeds depot', lon: -1.55, lat: 53.8 }, { label: 'Porto depot', lon: -8.61, lat: 41.15 }] } }] }, 480)]
  });

  demos.push({
    id: 'chart-vega', library: 'drishti-chart-vega', title: 'Vega-Lite specifications', about: 'drishti_chart-vega.js', types: [],
    summary: 'Draw a Vega-Lite bar, line or point specification with the chart library. A feature it does not support is refused in words, never drawn wrong.',
    examples: [{ id: 'vega-bar', title: 'A bar chart from Vega-Lite', words: 'vegaLiteIn draws into a host and says what it could not do.', height: 380, component: 'drishti-chart-vega#vegaLiteIn', options: {},
      create: function (host) {
        const out = Drishti.elements.chart_vega.vegaLiteIn(host, { mark: 'bar', encoding: { x: { field: 'depot', type: 'nominal' }, y: { field: 'orders', type: 'quantitative', title: 'Orders' } } },
          { rows: [{ depot: 'Lyon', orders: 420 }, { depot: 'Leeds', orders: 310 }, { depot: 'Porto', orders: 210 }], title: 'Orders by depot' });
        return { destroy: function () { if (out.chart) { out.chart.destroy(); } host.textContent = ''; } };
      } }]
  });

  demos.push({
    id: 'chart-report', library: 'drishti-chart-report', title: 'Small charts for a report', about: 'drishti_chart-report.js', types: [],
    summary: 'A sparkline sized to a table cell or a tile, drawn by the report painter.',
    examples: [{ id: 'report-sparkline', title: 'A sparkline', words: 'sparkline(el, categories, values, colour) draws a line with no axes; dispose removes it.', height: 160, component: 'drishti-chart-report#sparkline', options: {},
      create: function (host) {
        host.style.height = '80px';
        const line = Drishti.elements.chart_report.sparkline(host, ['Mon', 'Tue', 'Wed', 'Thu', 'Fri'], [41, 48, 45, 57, 61], '#4f7cff');
        return { destroy: function () { line.dispose(); } };
      } }]
  });

  demos.push({
    id: 'graph-tables', library: 'drishti-graph-table', title: 'A graph with its tables', about: 'drishti_graph-tables.js', types: ['GraphOptions'],
    summary: 'The graph in table mode: the same nodes and edges as sortable grids, linked to the canvas.',
    examples: [{ id: 'graph-table-mode', title: 'Suppliers and what they feed', words: 'mode: "table" puts the grids beside the canvas.', height: 520,
      element: { tag: 'drishti-graph', attrs: { mode: 'table', layout: 'layered', density: 'compact' }, on: { ready: function () { console.log('ready'); } }, props: {
        data: { directed: true, nodes: [{ id: 'mill', label: 'Steel mill', type: 'supplier', spend: 410000 }, { id: 'glass', label: 'Glass works', type: 'supplier', spend: 190000 }, { id: 'press', label: 'Press shop', type: 'plant', spend: 0 },
          { id: 'line', label: 'Assembly line', type: 'plant', spend: 0 }, { id: 'depot', label: 'Lyon depot', type: 'depot', spend: 0 }],
          edges: [{ source: 'mill', target: 'press', label: 'coil' }, { source: 'press', target: 'line', label: 'panels' }, { source: 'glass', target: 'line', label: 'panes' }, { source: 'line', target: 'depot', label: 'units' }] },
        options: { measures: [{ field: 'spend', label: 'Spend', format: 'money' }], title: 'Supply chain' } } } }]
  });

  demos.push({
    id: 'tree-grid', library: 'drishti-tree-grid', title: 'The tree grid', about: 'drishti_tree-grid.js', types: ['TreeOptions'],
    summary: 'A hierarchy as a grid: one row per node, with its figures, open and close by keyboard or pointer.',
    examples: [{ id: 'tree-grid-budget', title: 'A budget by department', words: 'rows name their parent; budget adds up, the fill rate does not.', height: 460,
      element: { tag: 'drishti-tree', attrs: { mode: 'grid', density: 'compact' }, on: { ready: function () { console.log('ready'); } }, props: { data: {
        rows: [{ id: 'co', label: 'Northwind' }, { id: 'ops', parent: 'co', label: 'Operations' }, { id: 'log', parent: 'ops', label: 'Logistics', budget: 420000, fill: 0.92 }, { id: 'war', parent: 'ops', label: 'Warehouse', budget: 310000, fill: 0.87 },
          { id: 'fin', parent: 'co', label: 'Finance' }, { id: 'acc', parent: 'fin', label: 'Accounts', budget: 180000, fill: 0.95 }],
        measures: [{ field: 'budget', label: 'Budget', format: 'money' }, { field: 'fill', label: 'Posts filled', format: 'percent', additive: false }] },
        options: { openDepth: -1, title: 'Department' } } } }]
  });

  demos.push({
    id: 'events-mock', library: 'drishti-events-mock', title: 'A server to build against', about: 'drishti_mock.js', types: [],
    summary: 'A stand-in events server inside the page: publish, subscribe and inject faults before your real server exists.',
    examples: [{ id: 'events-mock-ticker', title: 'A counter from a mock server', words: 'connect takes the mock server in place of an address.', height: 220, component: 'drishti-events-mock#MockServer', options: {},
      create: function (host) {
        const E = Drishti.elements;
        const server = new E.events_mock.MockServer({ address: null });
        const events = E.events_link.connect(server);
        const out = host.appendChild(document.createElement('p'));
        events.subscribe('counter.>', function (m) { out.textContent = 'Received ' + m.data.n; });
        let n = 0;
        const stop = server.every(1000, function () { n += 1; server.publish('counter.value', { n: n }); });
        return { destroy: function () { stop(); events.destroy(); out.remove(); } };
      } }]
  });

  demos.push({
    id: 'events-link', library: 'drishti-events-link', title: 'Connect to a server', about: 'drishti_connection.js', types: ['ConnectOptions'],
    summary: 'One call connects over WebSocket, SSE or fetch, reconnects with backoff and reports its state.',
    examples: [{ id: 'events-link-state', title: 'Watch the connection state', words: 'Replace the mock server with your address: connect("wss://example.org/events").', height: 220, component: 'drishti-events-mock#MockServer', options: {},
      create: function (host) {
        const E = Drishti.elements;
        const server = new E.events_mock.MockServer({ address: null });
        const events = E.events_link.connect(server, { backoff: { baseMs: 300, maxMs: 2000, factor: 2, jitter: true } });
        const out = host.appendChild(document.createElement('p'));
        out.textContent = 'State: ' + events.state;
        events.on('$events.state', function (m) { out.textContent = 'State: ' + m.data.state; });
        return { destroy: function () { events.destroy(); out.remove(); } };
      } }]
  });

  demos.push({
    id: 'events-inspector', library: 'drishti-events-inspector', title: 'The events inspector', about: 'drishti_inspector.js', types: [],
    summary: 'Messages, subscriptions, connection and queue of an Events, in tabs, to see why something did not arrive.',
    examples: [{ id: 'events-inspect', title: 'Inspect a live connection', words: 'openInspector draws into the element you give it, or a drawer without one.', height: 520, component: 'drishti-events-inspector#Inspector', options: {},
      create: function (host) {
        const E = Drishti.elements;
        let stop = null;
        let events = null;
        let inspector = null;
        let gone = false;
        const box = host.appendChild(document.createElement('div'));
        const ready = E.load('drishti-events-mock').then(function () {
          if (gone) { return null; }
          const server = new E.events_mock.MockServer({ address: null });
          events = E.events_link.connect(server, { recorder: { payloads: true } });
          events.subscribe('orders.>', function () {});
          let n = 0;
          stop = server.every(1500, function () { n += 1; server.publish('orders.new', { order: 'O-' + (1000 + n) }); });
          return E.events_inspector.openInspector(events, box).then(function (opened) { inspector = opened; });
        });
        return { ready: ready, destroy: function () { gone = true; if (stop) { stop(); } if (inspector) { inspector.destroy(); } if (events) { events.destroy(); } box.remove(); } };
      } }]
  });

  demos.push({
    id: 'designer-rules', library: 'drishti-designer-rules', title: 'Conditional format rules', about: 'drishti_rules-editor.js', types: ['RulesOptions'],
    summary: 'A card per rule: compare a measure, scale a colour, set icons or a colour per value; every change hands you the whole list.',
    examples: [{ id: 'rules-editor', title: 'Edit the rules of a column', words: 'onChange receives the whole list; keep it with your design.', height: 520, component: 'drishti-designer-rules#RulesEditor',
      options: { label: 'Highlight stock levels', measures: ['onHand', 'reorder'], value: [{ kind: 'rule', when: 'onHand', op: 'lt', value: 50, fill: '#fde2e1' }] },
      create: function (host, data, options) {
        return new Drishti.elements.designer_rules.RulesEditor(host, Object.assign({}, options, { onChange: function (rules) { console.log(rules); } }));
      } }]
  });
  demos.push({
    id: 'locale-hi', library: 'drishti-locale-hi', title: 'A second language for the fixed labels', about: 'drishti_index.js', types: [],
    summary: 'A lazy library of Hindi words for the labels the libraries and the grid say themselves. A page that wants it calls use(\'hi\') before it makes its components; without it every label is English. The Hindi text is machine-prepared, not reviewed by a native speaker.',
    examples: [{ id: 'locale-hi-words', title: 'The same labels in two languages', words: 'Each row is one fixed label, said through the words hook in English and then in Hindi. The language is put back afterwards.', height: 320,
      component: 'drishti-locale-hi#use', options: { labels: ['Search', 'Close', 'Clear', 'Back', 'Next', 'Pause', 'Command line'] },
      create: function (box, data, options) {
        const L = Drishti.elements.locale_hi, K = Drishti.elements.kernel;
        const before = K.language();
        const english = options.labels.map((label) => { L.use('en'); return K.tx(label); });
        const hindi = options.labels.map((label) => { L.use('hi'); return K.tx(label); });
        L.use(before);
        const table = document.createElement('table');
        table.appendChild(document.createElement('caption')).textContent = 'Fixed labels of the libraries';
        english.forEach((text, i) => {
          const tr = table.appendChild(document.createElement('tr'));
          tr.appendChild(document.createElement('th')).textContent = text;
          const td = tr.appendChild(document.createElement('td'));
          td.lang = 'hi'; td.textContent = hindi[i];
        });
        box.appendChild(table);
        return { destroy: () => table.remove() };
      } }]
  });
}(typeof window !== 'undefined' ? window : globalThis));

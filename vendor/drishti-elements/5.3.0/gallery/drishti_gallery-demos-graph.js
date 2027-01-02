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
/* The gallery's demos of drishti-graph (every mode: inspector, table and terminal; every layout; the lineage preset; a grid and a graph
   linked through the bus). The networks are synthetic and made here (a company's
   services calling each other, with teams, regions, request rates and errors); a stand-in server answers Explain and expands a node's
   neighbours on demand. The options panel is made from GraphOptions' JSDoc; the event log listens to GRAPH_EVENTS. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  /** Services calling services: gateways, services, stores and queues of six teams in three regions (deterministic). */
  function makeServices() {
      let seed = 9;
      const rnd = () => { seed = (seed * 16807) % 2147483647; return seed / 2147483647; };
      const TEAMS = ['Accounts', 'Search', 'Payments', 'Catalogue', 'Delivery', 'Identity'], REGIONS = ['east', 'west', 'central'];
      const nodes = [], edges = [];
      TEAMS.forEach((team, t) => {
        nodes.push({ id: 'gw-' + t, label: team + ' gateway', type: 'gateway', team, region: REGIONS[t % 3], rps: Math.round(800 + rnd() * 4000), errors: Math.round(rnd() * 40) / 10 });
        for (let s = 0; s < 6; s++) {
          const id = 'svc-' + t + '-' + s;
          nodes.push({ id, label: team + ' service ' + (s + 1), type: 'service', team, region: REGIONS[(t + s) % 3], rps: Math.round(100 + rnd() * 2000), errors: Math.round(rnd() * 60) / 10, latency: Math.round(5 + rnd() * 240) });
          edges.push({ source: 'gw-' + t, target: id, weight: Math.round(1 + rnd() * 9) });
          if (s % 2 === 0) { const st = 'db-' + t + '-' + s; nodes.push({ id: st, label: team + ' store ' + (s / 2 + 1), type: 'store', team, region: REGIONS[(t + s) % 3], size: Math.round(rnd() * 900) }); edges.push({ source: id, target: st, label: 'reads', weight: 3 }); }
          if (s % 3 === 1) { const q = 'q-' + t + '-' + s; nodes.push({ id: q, label: team + ' queue ' + s, type: 'queue', team, region: REGIONS[t % 3], depth: Math.round(rnd() * 5000) }); edges.push({ source: id, target: q, label: 'publishes', weight: 2 }); }
        }
      });
      for (let i = 0; i < 40; i++) { const a = Math.floor(rnd() * 6), b = (a + 1 + Math.floor(rnd() * 5)) % 6; edges.push({ source: 'svc-' + a + '-' + Math.floor(rnd() * 6), target: 'svc-' + b + '-' + Math.floor(rnd() * 6), label: 'calls', weight: Math.round(1 + rnd() * 6) }); }
      const seen = new Set();
      const data = { directed: true, nodes, edges: edges.filter((e) => { const k = e.source + '>' + e.target; if (seen.has(k) || e.source === e.target) { return false; } seen.add(k); return true; }) };
      const types = { gateway: { label: 'Gateways', shape: 'hexagon', colour: 'accent' }, service: { label: 'Services', shape: 'circle', colour: 'link' }, store: { label: 'Stores', shape: 'square', colour: 'good' }, queue: { label: 'Queues', shape: 'diamond', colour: 'warn' } };
      const measures = [{ field: 'rps', label: 'Requests/s', format: 'integer' }, { field: 'errors', label: 'Error rate %', format: 'number', additive: false }, { field: 'latency', label: 'p99 ms', format: 'integer', additive: false },
        { field: 'size', label: 'Size GB', format: 'integer' }, { field: 'depth', label: 'Depth', format: 'integer' }];
      let extra = 0;
      const expand = (n) => new Promise((res) => setTimeout(() => { const more = [1, 2].map((i) => ({ id: n.id + '/c' + (++extra), label: 'Client ' + extra, type: 'service', team: n.team, region: n.region, rps: 50 * i })); res({ nodes: more, edges: more.map((x) => ({ source: x.id, target: n.id, label: 'calls' })) }); }, 30));
      const explain = (c) => ({ title: (c.node.rps !== undefined ? 'Requests/s of ' : '') + c.label, value: c.node.rps !== undefined ? String(c.node.rps) : c.type, scope: (c.node.team || '') + ' · ' + (c.node.region || ''),
        steps: [{ label: 'Calls in', value: String(c.node.rps || 0) }, { label: 'Error rate (the server\'s, not summed)', value: String(c.node.errors || 0) + '%' }], note: 'The gallery\'s stand-in server.' });
      return { data, types, measures, expand, explain };
  }
  let made = null;
  const services = () => made || (made = makeServices());


  GAL.dataset('service-network', { as: 'network', words: 'services of six teams calling each other, synthetic (your nodes and edges)', make: () => services().data });
  GAL.dataset('service-types', { as: 'nodeTypes', words: 'the shape and colour of each node type (your types)', make: () => services().types });
  GAL.dataset('service-measures', { as: 'graphMeasures', words: 'the figures of a node; a rate does not add up (your measures)', make: () => services().measures });
  GAL.dataset('service-expand', { as: 'expand', words: 'a stand-in server answering the neighbours of a node (your server\'s call)', make: () => services().expand });
  GAL.dataset('service-explain', { as: 'graphExplain', words: 'a stand-in for your server\'s Explain of a node', make: () => services().explain });
  GAL.dataset('service-network-review', { as: 'reviewNetwork', words: 'the same network with some calls denied or pending (your edges, each with a status)',
    make: () => ({ directed: true, nodes: services().data.nodes, edges: services().data.edges.map((e, i) => Object.assign({}, e, i % 9 === 0 ? { status: 'denied' } : i % 13 === 0 ? { status: 'pending' } : {})) }) });
  GAL.dataset('lineage-spec', { as: 'spec', words: 'sources, tables, models and reports with a status on some, synthetic (your lineage)', make: () => ({ title: 'Lineage (synthetic)',
        nodes: [{ id: 's0', label: 'Orders feed', stage: 'source' }, { id: 's1', label: 'Prices feed', stage: 'source', status: 'stale' }, { id: 's2', label: 'Reference data', stage: 'source' },
          { id: 't0', label: 'ORDERS', stage: 'table' }, { id: 't1', label: 'PRICES', stage: 'table' }, { id: 't2', label: 'CUSTOMERS', stage: 'table' }, { id: 't3', label: 'POSITIONS', stage: 'table', status: 'bad' },
          { id: 'm0', label: 'Sales model', stage: 'model' }, { id: 'm1', label: 'Finance model', stage: 'model' },
          { id: 'r0', label: 'Daily sales', stage: 'report' }, { id: 'r1', label: 'Board pack', stage: 'report' }, { id: 'r2', label: 'Desk dashboard', stage: 'report', status: 'running' }],
        edges: [['s0', 't0'], ['s1', 't1'], ['s2', 't2'], ['t0', 't3'], ['t1', 't3'], ['t3', 'm0'], ['t2', 'm0'], ['t0', 'm1'], ['m0', 'r0'], ['m0', 'r2'], ['m1', 'r1'], ['t2', 'r1']].map(([a, b]) => ({ source: a, target: b })) }) });

  const graphOptions = (more) => Object.assign({ data: { $data: 'service-network' }, types: { $data: 'service-types' }, measures: { $data: 'service-measures' }, explain: { $data: 'service-explain' },
    expand: { $data: 'service-expand' }, download: { $data: 'download' }, title: 'Services (synthetic)', sizeBy: 'rps' }, more);
  const graphEx = (id, title, words, attrs, more, extra) => Object.assign({ id, title, words, height: 460,
    element: { tag: 'drishti-graph', attrs: Object.assign({ mode: 'inspector', density: 'compact' }, attrs), props: { options: graphOptions(more) } } }, extra);
  const base = { library: 'drishti-graph-core', about: 'drishti_graph-view.js', types: ['GraphOptions'], events: ['GRAPH_EVENTS'], keys: ['drishti_graph-pointer.js'] };

  demos.push(Object.assign({ id: 'graph', title: 'Graph', summary: 'Networks on a canvas for thousands of nodes: force, layered, radial and grouped layouts; zoom, pan and minimap; expand on demand; the shortest path; groups, size and colour by a measure; pin and lasso; Explain.',
    examples: [graphEx('graph-inspector', 'Canvas and inspector', 'The default mode: select a node to inspect it.', { layout: 'force' }),
      graphEx('graph-terminal', 'Terminal mode', 'mode="terminal" adds a command line.', { mode: 'terminal', density: 'terminal' }),
      graphEx('graph-layered', 'Layered layout', 'For flows with a direction.', { layout: 'layered' }),
      graphEx('graph-radial', 'Radial layout', 'Around the busiest node.', { layout: 'radial' }),
      graphEx('graph-teams', 'Folded into teams', 'groupBy folds nodes into one per team.', {}, { groupBy: 'team' }),
      graphEx('graph-errors', 'Coloured by error rate', 'colourBy names a measure.', {}, { colourBy: 'errors' })] }, base));

  demos.push(Object.assign({}, base, { id: 'graph-lineage', title: 'Graph: lineage', about: 'drishti_graph-lineage.js', summary: 'A preset of the layered layout: sources, tables, models and reports from left to right, with status badges on the nodes.',
    examples: [{ id: 'graph-lineage-flow', title: 'The lineage', words: 'lineageOptions turns your spec into graph options.', height: 420, data: ['lineage-spec', 'download'],
      element: { tag: 'drishti-graph', attrs: { mode: 'inspector', density: 'compact' }, on: { ready: function () { console.log('ready'); } }, props: {} },
      after: (el, data) => { el.options = Drishti.elements.graph_core.lineageOptions(data.spec, { download: data.download, title: 'Lineage (synthetic)' }); } }] }));

  demos.push(Object.assign({}, base, { id: 'graph-review', title: 'Graph: edge words, a sample and a diff', about: 'drishti_graph-diff.js', summary: 'Edge status drawn with a dash and an end, never colour alone; a caption with your own count of the edges not sent; a diff against yesterday with its Changes table.',
    examples: [graphEx('graph-edge-words', 'Edge words and a caption', 'edgeTypes names how each status is drawn; caption and notices are your words.', { layout: 'layered' },
        { data: { $data: 'service-network-review' }, tables: true, caption: { hidden: 120 }, notices: [{ id: 'sample', text: 'A sample: the busiest calls of the day', tone: 'warn' }],
          edgeTypes: { denied: { label: 'Denied', tone: 'bad', line: 'dashed', end: 'cross' }, pending: { label: 'Pending', tone: 'warn', line: 'dotted', flow: true } } }),
      graphEx('graph-diff', 'A diff against yesterday', 'diff() marks what was added, removed and changed.', { layout: 'layered' }, { tables: true }, {
        after: (el) => {
          el.graph.diff({ added: { nodes: [{ id: 'svc-new', label: 'Search service 7 (new)', type: 'service', team: 'Search', rps: 640 }], edges: [{ source: 'gw-1', target: 'svc-new', weight: 4 }] },
            removed: { nodes: ['svc-0-3'] }, changed: { nodes: [{ id: 'svc-0-5', fields: ['rps', 'errors'] }] } }, { label: 'against yesterday' });
        } })] }));

  const linkedSetup = (el, data) => {
    const grid = el.parentNode.appendChild(document.createElement('drishti-grid'));
    grid.setAttribute('density', 'compact');
    grid.options = { columns: [{ field: 'label', header: 'Node', width: 190 }, { field: 'team', header: 'Team' }, { field: 'rps', header: 'Requests/s', type: 'number', format: 'integer' }],
      rows: data.network.nodes.slice(), getRowId: (r) => r.id, rowSelection: 'multiple', title: 'Nodes' };
    Drishti.elements.kernel.linkGrid(grid.grid, { channel: 'gallery-graph' });
  };
  demos.push(Object.assign({}, base, { id: 'graph-linked', title: 'Graph and grid, linked', about: 'drishti_link.js', summary: 'A grid and a graph on the same channel: select nodes and the grid selects their rows; select rows and the graph selects the nodes.',
    examples: [graphEx('graph-and-grid', 'A grid and the graph', 'link: { channel } on the graph, linkGrid on the grid.', {}, { link: { channel: 'gallery-graph' } }, { height: 800, data: ['service-network'], after: linkedSetup })] }));

  demos.push(Object.assign({}, base, { id: 'graph-marks', title: 'Graph: counts, a given path, marks', summary: 'What your application knows and the graph does not: the size of folded groups, a path you computed, nodes to ring, and a restricted label drawn as a chip.',
    examples: [graphEx('graph-host-marks', 'Counts, a path and marks', 'showPath, highlight and applyTransaction draw what you know.', {}, { groupBy: 'team', toolbar: 'top',
        groupCounts: { Accounts: 1200, Search: 5400, Payments: 860, Catalogue: 20300, Delivery: 410, Identity: 95 } }, {
      after: (el) => {
        const graph = el.graph;
        graph.openGroup('group:team=Payments').then(() => {
          graph.showPath({ nodes: ['gw-2', 'svc-2-0', 'db-2-0'], label: 'Given path' });
          graph.highlight(['svc-2-1', 'svc-2-2'], { label: 'Marked by the application', dim: false });
          graph.applyTransaction({ updateNodes: [{ id: 'svc-2-3', label: { $masked: true, reason: 'entitlement' } }] });
        });
      } }),
      graphEx('graph-no-toolbar', 'Draw your own toolbar', 'toolbar: "none" hides it.', {}, { toolbar: 'none' })] }));
}(typeof window !== 'undefined' ? window : globalThis));

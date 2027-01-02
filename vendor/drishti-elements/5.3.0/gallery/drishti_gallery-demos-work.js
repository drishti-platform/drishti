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
/* The gallery's demos of work views, one descriptor per example: a board, message threads, an agent turn, a sequence diagram, a run
   comparison, the application shell and the designer's parts. All people, companies and figures are invented. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  demos.push({
    id: 'board', library: 'drishti-views-board', title: 'Board', about: 'drishti_board-view.js', types: ['BoardOptions'], keys: ['drishti_board-view.js'],
    summary: 'Cards in columns by status, with lanes, moved by drag or keyboard; a move is raised for your application to decide.', domEvents: ['drishti:ready', 'drishti:board-select', 'drishti:board-move'],
    examples: [{ id: 'board-breaks', title: 'Reconciliation breaks by stage', words: 'Press M on a card, choose the column with the arrows and press Enter; the board tells you, it does not move your data.', height: 440,
      element: { tag: 'drishti-board', on: { ready: function () { console.log('ready'); } }, attrs: { density: 'compact' }, props: {
        options: { columns: { field: 'stage', order: ['new', 'investigating', 'waiting', 'closed'], labels: { new: 'New', investigating: 'Investigating', waiting: 'Waiting', closed: 'Closed' } },
          lanes: { field: 'region', order: ['Europe', 'Americas'] }, card: { title: 'ref', chips: ['owner', { field: 'age', tone: 'warn' }] }, move: true, label: 'Breaks' },
        rows: [{ id: 'b1', ref: 'BRK-1001', stage: 'new', region: 'Europe', owner: 'A. Novak', age: '2 days' }, { id: 'b2', ref: 'BRK-1002', stage: 'investigating', region: 'Europe', owner: 'L. Ferreira', age: '5 days' },
          { id: 'b3', ref: 'BRK-1003', stage: 'waiting', region: 'Americas', owner: 'M. Silva', age: '9 days' }, { id: 'b4', ref: 'BRK-1004', stage: 'new', region: 'Americas', owner: 'J. Tanaka', age: '1 day' },
          { id: 'b5', ref: 'BRK-1005', stage: 'closed', region: 'Europe', owner: 'R. Okafor', age: '3 days' }] } },
      after: function (el) {
        el.addEventListener('drishti:board-move', function (e) { console.log(e.detail.id, 'to', e.detail.to.column); });
        el.addEventListener('drishti:board-select', function (e) { console.log('picked', e.detail.row.ref); });
      } }]
  });

  demos.push({
    id: 'threads', library: 'drishti-views-threads', title: 'Message threads', about: 'drishti_threads-view.js', types: ['ThreadsOptions'], keys: ['drishti_threads-view.js'], domEvents: ['drishti:ready', 'drishti:threads-select'],
    summary: 'Comments grouped in threads with your own state words. Bodies are shown inert, and J and K walk them.',
    examples: [{ id: 'threads-case', title: 'Comments on a claim', words: 'states gives each of your status words its label and colour.', height: 420,
      element: { tag: 'drishti-threads', on: { ready: function () { console.log('ready'); } }, attrs: { density: 'compact' }, props: {
        options: { states: { open: { label: 'Open', tone: 'warn' }, done: { label: 'Resolved', tone: 'good' } }, label: 'Claim CL-4103' },
        messages: [{ id: 'm1', thread: 'Cause of loss', author: 'R. Okafor', role: 'handler', at: '2026-11-18T09:12:00Z', body: 'The surveyor confirms **water damage** from the roof.', state: 'open' },
          { id: 'm2', thread: 'Cause of loss', author: 'A. Novak', role: 'reviewer', at: '2026-11-18T11:40:00Z', body: 'Please attach the photographs.', state: 'open' },
          { id: 'm3', thread: 'Reserve', author: 'M. Silva', role: 'actuary', at: '2026-11-19T08:05:00Z', body: 'Raise the reserve to 132,000.', state: 'done', labels: ['approved'] }] } },
      after: function (el) { el.addEventListener('drishti:threads-select', function (e) { console.log(e.detail.id); }); } }]
  });

  demos.push({
    id: 'turn', library: 'drishti-events-agui', title: 'Agent turn', about: 'drishti_agui-view.js', types: [], domEvents: ['drishti:ready'],
    summary: 'One run of an agent, streamed: its words and tool calls as they arrive. Feed the protocol events to the reducer.',
    examples: [{ id: 'turn-tool-call', title: 'A question answered with one tool call', words: 'apply takes one protocol event at a time; here the whole run is applied at once.', height: 320,
      element: { tag: 'drishti-turn', on: { ready: function () { console.log('ready'); } }, attrs: { label: 'Stock check' } },
      after: function (el) {
        [{ type: 'RUN_STARTED', threadId: 't1', runId: 'r1' },
          { type: 'TOOL_CALL_START', toolCallId: 'c1', toolCallName: 'warehouse.stock' },
          { type: 'TOOL_CALL_ARGS', toolCallId: 'c1', delta: '{"sku":"AX-200"}' },
          { type: 'TOOL_CALL_END', toolCallId: 'c1' },
          { type: 'TOOL_CALL_RESULT', toolCallId: 'c1', content: '{"onHand":412,"reserved":90}' },
          { type: 'TEXT_MESSAGE_START', messageId: 'm1', role: 'assistant' },
          { type: 'TEXT_MESSAGE_CONTENT', messageId: 'm1', delta: 'There are 322 units of AX-200 free to promise.' },
          { type: 'TEXT_MESSAGE_END', messageId: 'm1' },
          { type: 'RUN_FINISHED', threadId: 't1', runId: 'r1' }].forEach(function (event) { el.reducer.apply(event); });
      } }]
  });


  demos.push({
    id: 'spans-compare', library: 'drishti-tree-compare', title: 'Run comparison', about: 'drishti_compare-view.js', types: ['CompareOptions'], keys: ['drishti_compare-view.js'],
    domEvents: ['drishti:ready', 'drishti:compare-select'],
    summary: 'Two runs side by side: added, removed, slower and faster steps, with only the changes on request.',
    examples: [{ id: 'compare-nightly', title: 'Last night against the night before', words: 'Times are milliseconds from the start of each run.', height: 420,
      element: { tag: 'drishti-spans-compare', on: { ready: function () { console.log('ready'); } }, attrs: { density: 'compact', 'changes-only': false }, props: {
        a: [{ id: 'load', label: 'Load positions', start: 0, end: 4200 }, { id: 'price', label: 'Value positions', start: 4200, end: 9800 }, { id: 'agg', label: 'Aggregate', start: 9800, end: 11200 }, { id: 'report', label: 'Publish report', start: 11200, end: 12000 }],
        b: [{ id: 'load', label: 'Load positions', start: 0, end: 4100 }, { id: 'price', label: 'Value positions', start: 4100, end: 15400 }, { id: 'agg', label: 'Aggregate', start: 15400, end: 16700 }, { id: 'check', label: 'Check limits', start: 16700, end: 17500 }],
        options: { labels: { a: 'Monday', b: 'Tuesday' }, tolerance: 250, label: 'Nightly run' } } },
      after: function (el) { el.addEventListener('drishti:compare-select', function (e) { console.log(e.detail.key, e.detail.change); }); } }]
  });

  demos.push({
    id: 'elements-shell', library: 'drishti-views-shell', title: 'Application shell', about: 'drishti_shell-view.js', types: [], domEvents: ['drishti:ready', 'drishti:shell-command', 'drishti:shell-route'],
    summary: 'The frame of an application: navigation, command line, as-of date, notices and the main region, described by data.',
    examples: [{ id: 'shell-frame', title: 'A warehouse application', words: 'Every action is an event you can cancel; the application decides where to go.', height: 520,
      element: { tag: 'elements-shell', attrs: { mode: 'full' }, on: { ready: function () { console.log('ready'); }, 'shell-command': function (detail) { console.log('command', detail.text); },
        'shell-dismiss': function (detail) { console.log('dismissed', detail.id); } }, props: {
        model: { brand: { name: 'Northwind Logistics' }, user: { name: 'A. Novak' }, rail: { label: 'Sections', items: [{ id: 'stock', label: 'Stock', icon: 'box' }, { id: 'ship', label: 'Shipments', icon: 'truck' }] } },
        page: { title: 'Stock', notices: [{ id: 'n1', text: 'Counts in the Lyon depot are being checked.', tone: 'warn' }] } } } }]
  });

  demos.push({
    id: 'designer-parts', library: 'drishti-designer', title: 'Designer parts', about: 'drishti_shell.js', types: ['ShellOptions', 'LayoutCanvasOptions', 'InspectorOptions', 'YamlPaneOptions'],
    summary: 'The parts of a designer, each an element: frame, palette, canvas, outline, property sheet and YAML pane.',
    examples: [
      { id: 'designer-shell-frame', title: 'The frame of a designer', words: 'Choose the panes you need; the parts go into visual, rail and inspector.', height: 420,
        element: { tag: 'drishti-designer-shell', props: { options: { crumbs: ['Reports', 'Stock'], title: 'Weekly stock', search: 'Search reports', inspector: true, newItems: [{ id: 'report', label: 'Report' }], rail: [{ id: 'palette', label: 'Palette' }] } } },
        after: function (el) { el.component.on('mode', function (m) { console.log(m.mode); }); } },
      { id: 'designer-palette', title: 'A palette of things to add', words: 'Type to filter, then press Enter to add.', height: 320,
        element: { tag: 'drishti-palette', props: { options: { label: 'Visual types', entries: [{ id: 'bar', label: 'Bar chart', category: 'Charts', keywords: ['column'] }, { id: 'line', label: 'Line chart', category: 'Charts' },
          { id: 'card', label: 'Card', category: 'Numbers' }, { id: 'table', label: 'Table', category: 'Tables' }] } } },
        after: function (el) { el.component.on('pick', function (e) { console.log(e); }); } },
      { id: 'designer-canvas', title: 'A grid canvas', words: 'Arrows move the selected item, Shift with arrows sizes it, Delete removes it.', height: 420,
        element: { tag: 'drishti-layout-canvas' },
        after: function (el) {
          const K = Drishti.elements.designer;
          const model = new K.LayoutModel({ cols: 12 });
          model.add([{ id: 'total', label: 'Total stock', x: 0, y: 0, w: 3, h: 2 }, { id: 'trend', label: 'Orders by week', x: 3, y: 0, w: 9, h: 3 }, { id: 'list', label: 'Low stock', x: 0, y: 3, w: 12, h: 3 }]);
          el.options = { model: model, selection: new K.Selection(), rowPx: 40, createItem: function (item) { const d = document.createElement('div'); d.textContent = item.label; return d; } };
        } },
      { id: 'designer-outline', title: 'The structure as a tree', words: 'The same items as a tree: read it, pick one, open a branch.', height: 300,
        element: { tag: 'drishti-outline', props: { options: { label: 'The report', nodes: [{ id: 'page', label: 'Page 1', children: [{ id: 'total', label: 'Total stock', detail: 'card' }, { id: 'trend', label: 'Orders by week', detail: 'line' }, { id: 'list', label: 'Low stock', detail: 'table' }] }] } } } },
      { id: 'designer-inspector', title: 'Properties of the selected item', words: 'schemaFor gives the fields, valuesFor their values; show picks what is inspected.', height: 340,
        element: { tag: 'drishti-inspector', props: { options: {
          schemaFor: function (ids) { return ids.length ? { type: 'object', title: 'Card', properties: { title: { type: 'string', title: 'Title', maxLength: 40 }, type: { type: 'string', title: 'Type', enum: ['bar', 'line', 'card'] } }, required: ['title'] } : null; },
          valuesFor: function () { return { title: 'Total stock', type: 'card' }; } } } },
        after: function (el) { el.component.show(['total']); } },
      { id: 'designer-yaml', title: 'The same model as YAML', words: 'setModel writes the text again; edits are read after a pause.', height: 380,
        element: { tag: 'drishti-yaml-pane', props: { options: { label: 'The report as YAML', height: 300 } } },
        after: function (el) {
          el.component.setModel({ title: 'Weekly stock', visuals: [{ id: 'total', type: 'card', title: 'Total stock' }, { id: 'trend', type: 'line', title: 'Orders by week' }] });
          el.component.on('model', function (m) { console.log(m.model); });
        } }
    ]
  });
}(typeof window !== 'undefined' ? window : globalThis));

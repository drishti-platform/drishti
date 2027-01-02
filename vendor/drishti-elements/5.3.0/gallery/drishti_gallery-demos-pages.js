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
/* The gallery's demos of the painted views and their parts, one descriptor per example: a whole screen described by a ViewModel (the
   drishti-views-spec contract) and drawn by <elements-view>, the dense presentations, page kinds, dataset panels, overlays and table
   tools, the specification's builder, and the inert text frame. All companies and figures are invented. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  const view = (id, title, words, viewModel, more, options) => Object.assign({ id, title, words, height: 460,
    element: { tag: 'elements-view', attrs: { complete: true, label: title }, props: options ? { options, viewModel } : { viewModel } } }, more || {});

  demos.push({
    id: 'views-dense', library: 'drishti-views-dense', title: 'Dense presentations', about: 'drishti_views-present.js', types: [],
    summary: 'A table drawn as figure tiles, a slim line or a row of chips, for screens where space is short. The place of the panel names the presentation.',
    examples: [view('views-tiles', 'Key figures as tiles', 'layout.place names a table panel and how to present it: tiles, line or chips.',
      { contract: '1.5', title: { pill: 'Treasury', id: 'Morning position', with: null }, layout: { place: { kpi: { present: 'tiles' }, fx: { present: 'line' }, jump: { present: 'chips' } } },
        panels: [
          { id: 'kpi', kind: 'table', title: 'Today', data: { columns: ['Measure', 'Value', 'Change'], numeric: [false, true, true], rows: [
            { cells: [{ text: 'Cash balance' }, { text: '412.6m' }, { text: '+3.1%', tone: 'pos' }] }, { cells: [{ text: 'Payments due' }, { text: '88.2m' }, { text: '-1.4%', tone: 'neg' }] },
            { cells: [{ text: 'Funding headroom' }, { text: '126.0m' }, { text: '+0.6%', tone: 'pos' }] }] } },
          { id: 'fx', kind: 'table', title: 'Rates', data: { columns: ['Pair', 'Mid'], numeric: [false, true], rows: [
            { cells: [{ text: 'EUR/USD' }, { text: '1.0842' }] }, { cells: [{ text: 'GBP/USD' }, { text: '1.2718' }] }, { cells: [{ text: 'USD/JPY' }, { text: '151.20' }] }] } },
          { id: 'jump', kind: 'table', title: 'Open', data: { columns: ['Screen'], rows: [{ cells: [{ text: 'Cash ladder' }] }, { cells: [{ text: 'Payment queue' }] }, { cells: [{ text: 'Limits' }] }] } }] })]
  });

  demos.push({
    id: 'views-pages', library: 'drishti-views-pages', title: 'Page kinds', about: 'drishti_pages.js', types: [],
    summary: 'The pieces of a written page: prose with headings, lists and code, grouped panels and an alert that says why something is not there.',
    examples: [view('views-page', 'A policy page with a notice', 'prose blocks are headings, paragraphs and lists; alert names what is wrong in plain words.',
      { contract: '1.5', title: { pill: 'Policy', id: 'Trading limits', with: null }, panels: [
        { id: 'note', kind: 'alert', title: '', data: { is: 'not-yet', tone: 'warn', heading: 'Draft', text: 'This version is awaiting approval and is not yet in force.', hint: 'The approved version is in the policy library.' } },
        { id: 'body', kind: 'prose', title: 'Scope', data: { more: 0, blocks: [
          { is: 'heading', level: 2, spans: [{ text: 'Who the limits apply to' }] },
          { is: 'para', spans: [{ text: 'Every desk that takes market risk has a daily limit. A breach is reported the same day.' }] },
          { is: 'list', ordered: false, items: [[{ is: 'para', spans: [{ text: 'Desk heads acknowledge the limit each quarter.' }] }], [{ is: 'para', spans: [{ text: 'Temporary increases expire after five business days.' }] }]] }] } }] })]
  });

  demos.push({
    id: 'views-makers', library: 'drishti-views-makers', title: 'Dataset panels', about: 'drishti_makers.js', types: [],
    summary: 'Panels that read one dataset: a grid, a chart and a tree drawn from the same rows, so a screen is described once and stays consistent.',
    examples: [view('views-dataset', 'One dataset, three panels', 'datasets holds the rows; each panel names the dataset and the fields it draws.',
      { contract: '1.5', title: { pill: 'Orders', id: 'By region', with: null }, datasets: { orders: {
        fields: [{ name: 'id', type: 'string', label: 'Order' }, { name: 'region', type: 'string', label: 'Region' }, { name: 'country', type: 'string', label: 'Country' }, { name: 'amount', type: 'number', label: 'Amount', fmt: 'compact' }],
        values: [['O-1001', 'Europe', 'France', 125000], ['O-1002', 'Europe', 'Germany', 98000], ['O-1003', 'Europe', 'Spain', 61000], ['O-1004', 'Americas', 'Canada', 142000],
          ['O-1005', 'Americas', 'Brazil', 57000], ['O-1006', 'Asia', 'Japan', 176000], ['O-1007', 'Asia', 'India', 83000], ['O-1008', 'Asia', 'Singapore', 44000]] } },
        panels: [
          { id: 'by-region', kind: 'chart', title: 'Booked by region', span: 5, data: { dataset: 'orders', type: 'bar', x: 'region', y: [{ field: 'amount', label: 'Amount' }] } },
          { id: 'drill', kind: 'tree', title: 'Region and country', span: 7, data: { dataset: 'orders', node: 'country', path: 'region', measures: [{ field: 'amount', label: 'Amount' }] } },
          { id: 'rows', kind: 'grid', title: 'Every order', data: { dataset: 'orders', sort: [{ field: 'amount', desc: true }] } }] }, { height: 720 })]
  });

  demos.push({
    id: 'views-tabletools', library: 'drishti-views-tabletools', title: 'Table tools', about: 'drishti_tabletools.js', types: [],
    summary: 'Turns on a menu on each table heading (sort, hide, pin), a filter funnel per column and a chart of any table, through the paint options.',
    examples: [view('views-table-tools', 'A table with column menus and filters', 'options.tableTools switches the tools on for every table of the view.',
      { contract: '1.5', title: { pill: 'Claims', id: 'Open this week', with: null }, panels: [{ id: 'claims', kind: 'table', title: 'Open claims', data: { columns: ['Claim', 'Type', 'Handler', 'Reserve'], numeric: [false, false, false, true], rows: [
        { cells: [{ text: 'CL-4101' }, { text: 'Property' }, { text: 'R. Okafor' }, { text: '48,200' }] }, { cells: [{ text: 'CL-4102' }, { text: 'Motor' }, { text: 'M. Silva' }, { text: '6,750' }] },
        { cells: [{ text: 'CL-4103' }, { text: 'Liability' }, { text: 'R. Okafor' }, { text: '132,000' }] }, { cells: [{ text: 'CL-4104' }, { text: 'Motor' }, { text: 'J. Tanaka' }, { text: '3,100' }] },
        { cells: [{ text: 'CL-4105' }, { text: 'Property' }, { text: 'M. Silva' }, { text: '18,900' }] }] } }] }, {}, { tableTools: { menus: true, filters: true, chart: true } })]
  });

  demos.push({
    id: 'views-overlays', library: 'drishti-views-overlays', title: 'Dialogs, drawers and row actions', about: 'drishti_overlays-manager.js', types: [],
    summary: 'Actions on the rows of a table ask first and say what happened; a view can open a modal dialog or a drawer over itself.',
    examples: [view('views-row-actions', 'Approve from a row, with a question first', 'An action with confirm opens a dialog; its effects then run (here a notice).',
      { contract: '1.5', title: { pill: 'Approvals', id: 'Waiting for you', with: null }, panels: [{ id: 'queue', kind: 'table', title: 'Requests', data: { rowActions: true, columns: ['Request', 'Raised by', 'Amount'], numeric: [false, false, true], rows: [
        { cells: [{ text: 'PR-2207' }, { text: 'A. Novak' }, { text: '12,400' }], actions: [{ id: 'approve', label: 'Approve', tone: 'ok', confirm: 'Approve purchase request PR-2207?', effects: [{ do: 'notify', text: 'PR-2207 approved', tone: 'ok' }] }] },
        { cells: [{ text: 'PR-2208' }, { text: 'L. Ferreira' }, { text: '3,950' }], actions: [{ id: 'return', label: 'Send back', tone: 'warn', confirm: 'Send PR-2208 back to its author?', effects: [{ do: 'notify', text: 'PR-2208 sent back', tone: 'warn' }] }] }] } }] })]
  });

  demos.push({
    id: 'views-spec', library: 'drishti-views-spec', title: 'The ViewModel builder', about: 'drishti_views-build.js', types: [],
    summary: 'Build a ViewModel in code: each call adds a panel and checks it against the specification, so a mistake fails where it is made.',
    examples: [{ id: 'views-builder', title: 'Build a view, then paint it', words: 'toJSON checks the whole view; the element paints what it returns.', height: 420,
      component: 'drishti-views-spec#ViewBuilder', options: {},
      create: function (host) {
        const vm = Drishti.elements.views_spec.view('Northwind')
          .title('Account', 'Northwind Traders')
          .strip([{ label: 'Balance', text: '48,200' }, { label: 'Overdue', text: '0', tone: 'pos' }])
          .kv('Summary', { fields: [{ label: 'Owner', text: 'A. Novak' }, { label: 'Terms', text: '30 days' }] })
          .table('Invoices', { columns: ['Invoice', 'Amount'], numeric: [false, true], rows: [{ cells: [{ text: 'INV-881' }, { text: '31,000' }] }, { cells: [{ text: 'INV-902' }, { text: '17,200' }] }] })
          .toJSON();
        const el = document.createElement('elements-view');
        el.viewModel = vm;
        host.appendChild(el);
        return { destroy: function () { el.remove(); } };
      } }]
  });

  demos.push({
    id: 'view-element', library: 'drishti-views-core', title: 'The view element', about: 'drishti_views-element.js', types: ['PaintOptions'], domEvents: ['elements-view:painted'],
    summary: '<elements-view> draws a whole screen from a ViewModel: the header strip, panels of many kinds and a layout.',
    examples: [{ id: 'view-overview', title: 'An account screen', words: 'The viewModel is data; the element says when it has painted it.', height: 520,
      element: { tag: 'elements-view', attrs: { complete: true, label: 'Account overview', density: 'compact' }, props: { viewModel: {
        contract: '1.0', title: { pill: 'Account', id: 'Northwind Traders', with: null }, strip: [{ label: 'Balance', text: '48,200', emphasis: true }, { label: 'vs last month', text: '+4.2%', tone: 'pos' }],
        panels: [{ id: 'facts', kind: 'kv', title: 'Summary', span: 4, data: { fields: [{ label: 'Owner', text: 'A. Novak' }, { label: 'Terms', text: '30 days' }] } },
          { id: 'spend', kind: 'hbar', title: 'Spend by category', span: 8, data: { bars: [{ label: 'Hardware', value: 21000, text: '21,000' }, { label: 'Services', value: 18400, text: '18,400' }, { label: 'Travel', value: 8800, text: '8,800' }] } },
          { id: 'trend', kind: 'line', title: 'Orders by month', data: { x: ['Jul', 'Aug', 'Sep', 'Oct', 'Nov'], series: [{ label: 'Orders', values: [42, 48, 45, 57, 61] }], unit: '' } }] } },
        on: { painted: function () { console.log('painted'); } } } },
      { id: 'view-src', title: 'The ViewModel from an address', words: 'src fetches the JSON from your server; here it is a file beside the gallery.', height: 420,
        element: { tag: 'elements-view', attrs: { src: 'drishti_view-sample.json', complete: true, label: 'Depot stock' } } },
      { id: 'view-live-stream', title: 'A screen with a live stream', words: 'live names the events address; frames change only the figures they carry. The stand-in events here send one a second.', height: 460, data: ['orders-view', 'view-events'],
        element: { tag: 'elements-view', attrs: { live: '/api/events', label: 'Live orders', density: 'compact' }, props: { options: { live: { events: { $data: 'view-events' } } }, viewModel: { $data: 'orders-view' } } } }]
  });

  demos.push({
    id: 'inert', library: 'drishti-views-core', title: 'Untrusted text', about: 'drishti_views-inert.js', types: ['InertOptions'], domEvents: ['drishti:inert-truncated'],
    summary: 'Text written by someone else, shown with no script, handler, image load or link.',
    examples: [{ id: 'inert-message', title: 'A message body', words: 'Markdown shapes are drawn; the link and the image are only words.', height: 240,
      element: { tag: 'drishti-inert', attrs: { label: 'Message from a supplier', markup: 'basic', max: 400, role: 'group' },
        props: { text: '# Delivery update\nYour order **ships on Friday**.\n\n- 40 units\n- 2 pallets\n\nTrack it at [this link](http://example.com) <img src=x onerror=alert(1)>' },
        on: { 'inert-truncated': function (detail) { console.log(detail.shown + ' of ' + detail.length); } } } }]
  });
}(typeof window !== 'undefined' ? window : globalThis));

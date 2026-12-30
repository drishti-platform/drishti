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
/* One more example for each input element: every attribute set and every event listened to. The element's own first example supplies the
   properties and samples, so the data lives in one place. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  /* tag -> [attributes, events] */
  const ALL = {
    'drishti-button': [{ label: 'Approve report', disabled: false }, []],
    'drishti-button-group': [{ label: 'Window', mode: 'single', value: '1y' }, []],
    'drishti-switch': [{ label: 'Live prices', value: 'true', disabled: false }, []],
    'drishti-select': [{ label: 'Currency', name: 'currency', placeholder: 'Pick a currency', value: 'USD', native: false, disabled: false }, ['change', 'pick', 'open', 'close']],
    'drishti-combobox': [{ label: 'Counterparty', placeholder: 'Type a name', value: '' }, ['change', 'search', 'error']],
    'drishti-multiselect': [{ label: 'Desks', placeholder: 'All desks', value: '', max: 3 }, ['change', 'open', 'close', 'invalid']],
    'drishti-tree-picker': [{ label: 'Books', placeholder: 'Choose books', value: '' }, ['change', 'open', 'close', 'load-failed']],
    'drishti-nav-list': [{ label: 'Screens', placeholder: 'Filter screens', value: '' }, ['change', 'expand', 'search']],
    'drishti-tabs': [{ label: 'Views', value: '' }, ['change', 'close']],
    'drishti-split': [{ label: 'Panes', step: 20 }, ['resize', 'resized']],
    'drishti-file-drop': [{ label: 'Upload positions', disabled: false }, ['pick', 'refused', 'progress', 'file', 'done', 'cancel']],
    'drishti-date': [{ label: 'Business date', value: '2026-11-05', calendar: 'US', 'as-of': '2026-11-06', placeholder: 'yyyy-mm-dd', min: '2026-01-01', max: '2026-12-31', required: true }, ['change', 'open', 'close', 'invalid']],
    'drishti-date-range': [{ label: 'Trade dates', value: '', calendar: 'US', 'as-of': '2026-11-06', min: '2026-01-01', max: '2026-12-31' }, ['change', 'open', 'close', 'invalid']],
    'drishti-time': [{ label: 'Cut-off', value: '16:00', placeholder: 'HH:mm', min: '07:00', max: '18:00', step: 30, required: true }, ['change', 'invalid']],
    'drishti-datetime': [{ label: 'Valuation cut-off', value: '2026-11-06T16:00', calendar: 'US', min: '2026-11-02T07:00', max: '2026-11-27T18:00', step: 30, required: true }, ['change', 'invalid']],
    'drishti-filter-bar': [{ label: 'Filters', calendar: 'US', 'as-of': '2026-11-06' }, ['change']],
    'drishti-form': [{ label: 'Trade details', value: '' }, ['change', 'step', 'invalid', 'submitted', 'proposed', 'cancel', 'reset']],
    'drishti-column-map': [{ label: 'Match your columns', value: '', disabled: false }, ['change']],
    'drishti-code': [{ label: 'Rule editor', mode: 'yaml', value: 'limit: 5000000' }, ['ready', 'change', 'cursor', 'completed', 'lint']]
  };

  const firstOf = (tag) => {
    for (const demo of demos) {
      for (const example of demo.examples || []) { if (example.element && example.element.tag === tag) { return { demo: demo, example: example }; } }
    }
    return null;
  };

  Object.keys(ALL).forEach((tag) => {
    const found = firstOf(tag) || (tag === 'drishti-filter-bar' ? { demo: demos.find((d) => d.id === 'filter-bar'), example: { data: ['filter-fields'], element: { tag: tag, props: { options: { fields: { $data: 'filter-fields' } } } } } } : null);
    if (!found || !found.demo) { return; }
    const on = {};
    ALL[tag][1].forEach((name) => { on[name] = function (detail) { console.log(detail); }; });
    /* value and disabled are properties of these elements; the rest are attributes */
    const attrs = Object.assign({}, found.example.element.attrs || {}), props = Object.assign({}, found.example.element.props || {});
    /* a split needs its panes when it is made, and an element with attributes is made as it joins the page, before its options arrive:
       so the split's settings go into its options, beside its panes */
    const intoOptions = tag === 'drishti-split';
    if (intoOptions) { props.options = Object.assign({}, props.options || {}); }
    Object.keys(ALL[tag][0]).forEach((name) => { if (intoOptions) { props.options[name] = ALL[tag][0][name]; } else if (name === 'value' || name === 'disabled') { props[name] = ALL[tag][0][name]; } else { attrs[name] = ALL[tag][0][name]; } });
    const element = Object.assign({}, found.example.element, { attrs: attrs, props: props });
    if (ALL[tag][1].length) { element.on = Object.assign({}, element.on || {}, on); }
    const extra = { id: tag.replace('drishti-', '') + '-every-field', title: 'Every attribute and event', words: 'All the attributes this element reads, and a handler for each event (see the console).',
      height: found.example.height, element: element };
    if (found.example.data) { extra.data = found.example.data; }
    found.demo.examples.push(extra);
  });

  const grid = firstOf('drishti-grid');   // the <drishti-grid> custom element's demo
  if (grid) {
    grid.demo.examples.push({ id: 'grid-ready-event', title: 'When the grid is made', words: 'ready hands you the grid, its plain API.', height: grid.example.height, data: grid.example.data,
      element: Object.assign({}, grid.example.element, { on: { ready: function (detail) { console.log('rows', detail.grid.model.rowCount()); } } }) });
  }
}(typeof window !== 'undefined' ? window : globalThis));

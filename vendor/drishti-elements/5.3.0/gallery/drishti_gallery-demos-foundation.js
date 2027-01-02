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
/* The gallery's demos of the foundation and input libraries, one descriptor per example (the single source of what runs and what is
   shown): the buttons, switches and time fields, the icon set, the semantic document table, resizable panels, the key registry, the
   shared formats and limit bars, the framework kits' binding. All figures are invented. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const dataset = (name, spec) => GAL.dataset && GAL.dataset(name, spec);

  dataset('desk-limits', { words: 'today\'s 99% VaR against its limit for eight desks (synthetic)',
    make: () => [['Government bonds', 4.1, 6], ['Interest rate swaps', 8.7, 10], ['Inflation', 1.9, 3], ['Investment grade credit', 5.6, 6],
      ['High yield credit', 4.4, 4], ['G10 spot FX', 2.2, 5], ['Emerging market forwards', 3.8, 4.5], ['Index options', 6.9, 7]]
      .map((r, i) => ({ id: 'D' + (i + 1), desk: r[0], var99: r[1] * 1e6, limit: r[2] * 1e6, change: Math.round((i % 3 - 1) * 210000) })) });

  dataset('limit-table', { words: 'the document table a server sends: columns, numeric flags, rows with cells and a total (synthetic)',
    make: () => ({ columns: ['Desk / book', 'VaR 99%', 'Limit', 'Used'], numeric: [false, true, true, true], expand: 1,
      total: { cells: [{ text: 'All desks' }, { text: '37.6m' }, { text: '45.5m' }, { text: '83%' }] },
      rows: [
        { cells: [{ text: 'Rates' }, { text: '14.7m' }, { text: '19.0m' }, { text: '77%' }], children: [
          { cells: [{ text: 'Government bonds' }, { text: '4.1m' }, { text: '6.0m' }, { text: '68%' }] },
          { cells: [{ text: 'Swaps' }, { text: '8.7m' }, { text: '10.0m' }, { text: '87%', tone: 'warn' }] },
          { cells: [{ text: 'Inflation' }, { text: '1.9m' }, { text: '3.0m' }, { text: '63%' }] }] },
        { cells: [{ text: 'Credit' }, { text: '10.0m' }, { text: '10.0m' }, { text: '100%', tone: 'bad' }], children: [
          { cells: [{ text: 'Investment grade' }, { text: '5.6m' }, { text: '6.0m' }, { text: '93%', tone: 'warn' }] },
          { cells: [{ text: 'High yield' }, { text: '4.4m' }, { text: '4.0m' }, { text: '110%', tone: 'bad' }] }] }] }) });

  demos.push({
    id: 'button', library: 'drishti-inputs-core', title: 'Buttons', summary: 'The one way a screen draws a button: plain, primary, link and bare, toggles that stay pressed, and a segmented group.',
    about: 'drishti_button.js', types: ['ButtonOptions'], domEvents: ['click', 'change'],
    examples: [
      { id: 'button-primary', title: 'A primary action', words: 'The one main action of a screen. The click event carries the browser\'s own event.',
        element: { tag: 'drishti-button', attrs: { label: 'Approve report', variant: 'primary', action: 'approve' },
          on: { click: function () { console.log('approve pressed'); } } } },
      { id: 'button-toggle', title: 'A toggle that stays pressed', words: 'toggle flips pressed on each click; change says the new state.',
        element: { tag: 'drishti-button', attrs: { label: 'Show matured trades' }, props: { options: { label: 'Show matured trades', toggle: true, pressed: false } },
          on: { change: function (detail) { console.log('pressed is now', detail.pressed); } } } },
      { id: 'button-group-window', title: 'A segmented control', words: 'One button of the row is pressed at a time; use it for a few views or time windows.',
        element: { tag: 'drishti-button-group', props: { options: { label: 'Window', mode: 'single', value: '1y',
          buttons: [{ action: '1m', label: '1 month' }, { action: '3m', label: '3 months' }, { action: '1y', label: '1 year' }, { action: '5y', label: '5 years' }] } },
          on: { change: function (detail) { console.log('window', detail.value); } } } }
    ]
  });

  demos.push({
    id: 'switch', library: 'drishti-inputs-core', title: 'Switch', summary: 'An on/off setting that takes effect at once, with words beside it and an optional explanation on ?.',
    about: 'drishti_switch.js', types: ['SwitchOptions'], domEvents: ['change'],
    examples: [
      { id: 'switch-live', title: 'Live prices', words: 'change carries the new value, true or false.',
        element: { tag: 'drishti-switch', attrs: { label: 'Live prices', help: 'Update the table as quotes arrive' },
          on: { change: function (detail) { console.log('live', detail.value); } } } },
      { id: 'switch-off', title: 'Lock a setting', words: 'A disabled switch keeps its value and cannot be turned; set the options again to lock or unlock it.',
        element: { tag: 'drishti-switch', props: { options: { label: 'Include intraday positions', help: 'Locked while the day is closing' } } },
        after: function (el) {
          const lock = Drishti.elements.inputs_core.button(document, { label: 'Lock', onClick: function () { el.options = { label: 'Include intraday positions', disabled: true }; } });
          el.parentNode.appendChild(lock);
        } }
    ]
  });

  demos.push({
    id: 'time-fields', library: 'drishti-inputs-dates', title: 'Time and date-time', summary: 'A time of day read from what people type (1405, 2pm) and a date with a time in a named zone.',
    about: 'drishti_time-picker.js', types: ['TimePickerOptions', 'DateTimePickerOptions'], domEvents: ['change', 'invalid'],
    examples: [
      { id: 'time-cutoff', title: 'A cut-off time', words: 'Offers the day in 30-minute steps between min and max.',
        element: { tag: 'drishti-time', attrs: { label: 'Order cut-off' }, props: { options: { value: '16:00', step: 30, min: '09:00', max: '18:00' } },
          on: { change: function (detail) { console.log(detail.value); } } } },
      { id: 'datetime-cutoff', title: 'A cut-off with its zone', words: 'The zone is named beside the fields; the value is local date and time in it.',
        element: { tag: 'drishti-datetime', attrs: { label: 'Valuation cut-off' }, props: { options: { value: '2026-11-06T16:00', timeZone: 'America/New_York', calendar: 'US', businessOnly: true } },
          on: { change: function (detail) { console.log(detail.value); } } } }
    ]
  });

  demos.push({
    id: 'doc-table', library: 'drishti-tables', title: 'Document table', summary: 'A table of figures a server has already worked out, as a semantic <table>: tree rows, totals and tones. No sorting of its own, every figure as given.',
    about: 'drishti_doc-table.js', types: ['DocTableHooks'],
    examples: [{ id: 'doc-table-limits', title: 'Desk limits, two levels', words: 'The rows and tones are the server\'s; a child row opens with its parent\'s button.', height: 420,
      data: ['limit-table'], component: 'drishti-tables#docTable',
      create: function (host, data) {
        const table = Drishti.elements.tables.docTable(document, data.limitTable);
        host.appendChild(table);
        Drishti.elements.tables.enhanceDocTables(host);
        return { destroy: function () { table.remove(); } };
      } }]
  });

  demos.push({
    id: 'resize-panels', library: 'drishti-resize', title: 'Resizable panels', summary: 'A side panel the reader can widen, declared in the markup: no script of your own, the width is kept.',
    about: 'drishti_resize.js', types: [],
    examples: [{ id: 'resize-side-panel', title: 'A panel with a drag handle', words: 'Drag the bar, or focus it and use the arrow keys; a double click puts it back.', height: 320,
      component: 'drishti-resize#install',
      create: function (host) {
        const box = document.createElement('div');
        box.style.display = 'flex';
        box.style.height = '260px';
        const side = document.createElement('aside');
        side.style.position = 'relative';
        side.style.width = 'var(--d-panel-w, 240px)';
        side.style.borderRight = '1px solid var(--d-border)';
        side.textContent = 'Saved views';
        const handle = document.createElement('div');
        handle.setAttribute('data-resize', 'panel');
        handle.setAttribute('data-resize-key', 'example.views');
        handle.setAttribute('data-resize-min', '180');
        handle.setAttribute('data-resize-max', '420');
        handle.setAttribute('aria-label', 'Resize the saved views panel');
        side.appendChild(handle);
        const main = document.createElement('div');
        main.textContent = 'Main area';
        box.appendChild(side);
        box.appendChild(main);
        host.appendChild(box);
        Drishti.elements.resize.scanResize(box);
        return { destroy: function () { box.remove(); } };
      } }]
  });

  demos.push({
    id: 'icons', library: 'drishti-icons', title: 'Icons', summary: 'The icon set as one-colour SVG that follows the text colour; names by meaning (limit, breach, counterparty) or by Bootstrap Icons id.',
    about: 'drishti_icons.js', types: [],
    examples: [{ id: 'icons-meanings', title: 'Icons beside their words', words: 'An icon is hidden from a screen reader, so always give the words beside it.', height: 260,
      component: 'drishti-icons#iconEl',
      create: function (host) {
        const list = document.createElement('ul');
        ['limit', 'breach', 'counterparty', 'download', 'plus', 'gear-wide-connected'].forEach(function (name) {
          const item = document.createElement('li');
          const svg = Drishti.elements.icons.iconEl(name, document);
          if (svg) { item.appendChild(svg); }
          item.appendChild(document.createTextNode(' ' + name));
          list.appendChild(item);
        });
        host.appendChild(list);
        return { destroy: function () { list.remove(); } };
      } }]
  });

  demos.push({
    id: 'key-registry', library: 'drishti-keys', title: 'Key registry', summary: 'One place for every shortcut of a page: sequences such as G then R, scopes, a list for a help sheet, and a clear error when two bindings claim one key.',
    about: 'drishti_keys.js', types: ['KeyBinding'],
    examples: [{ id: 'keys-shortcuts', title: 'Shortcuts for a risk page', words: 'Focus the box, then press G and R, or /. The list below is what a help sheet shows.', height: 320,
      component: 'drishti-keys#createKeys',
      create: function (host) {
        const keys = Drishti.elements.keys.createKeys();
        const box = document.createElement('input');
        box.setAttribute('aria-label', 'Type a shortcut here');
        const log = document.createElement('p');
        log.setAttribute('role', 'status');
        keys.register({ id: 'go.risk', keys: ['G R'], group: 'Go', description: 'Go to the risk page', typing: true, run: function () { log.textContent = 'Risk page'; } });
        keys.register({ id: 'go.search', keys: ['/'], group: 'Go', description: 'Focus the search box', typing: true, run: function (e) { e.preventDefault(); box.value = ''; log.textContent = 'Search'; } });
        const sheet = document.createElement('ul');
        keys.list().forEach(function (b) {
          const li = document.createElement('li');
          li.textContent = b.keys.join(', ') + ': ' + b.description;
          sheet.appendChild(li);
        });
        host.appendChild(box);
        host.appendChild(log);
        host.appendChild(sheet);
        keys.install(box);
        return { destroy: function () { keys.dispose(); box.remove(); log.remove(); sheet.remove(); } };
      } }]
  });

  demos.push({
    id: 'kit-binding', library: 'drishti-kits', title: 'One binding for every framework', summary: 'bindElement is the single way the React, Vue, Angular and Svelte kits set an element: properties, attributes and onName handlers from one flat object.',
    about: 'drishti_kits-bind.js', types: [],
    examples: [{ id: 'kits-bind-element', title: 'Binding a select by hand', words: 'Use it in a framework that has no kit: give it the element and one object of values.', height: 300,
      component: 'drishti-kits#bindElement',
      create: function (host) {
        const select = document.createElement('drishti-select');
        const log = document.createElement('p');
        log.setAttribute('role', 'status');
        host.appendChild(select);
        host.appendChild(log);
        const binding = Drishti.elements.kits.bindElement(select, {
          label: 'Reporting currency',
          options: { options: ['USD', 'EUR', 'GBP', 'JPY'], value: 'USD' },
          onChange: function (detail) { log.textContent = 'Picked ' + detail.value; }
        });
        return { destroy: function () { binding.release(); select.remove(); log.remove(); } };
      } }]
  });

  demos.push({
    id: 'limit-bars', library: 'drishti-visual', title: 'Limit bars and figure tiles', summary: 'A value against its limit as a short bar with ok, warn and bad bands, the same drawing the grid and charts use.',
    about: 'drishti_bullet.js', types: ['BulletOptions'],
    examples: [{ id: 'limit-bars-desks', title: 'Eight desks against their limits', words: 'Each row is the desk, its bar and the share of the limit used; the colour is never the only sign.', height: 360,
      data: ['desk-limits'], component: 'drishti-visual#bullet',
      create: function (host, data) {
        const table = document.createElement('table');
        const format = Drishti.elements.values.formatNamed;
        data.deskLimits.forEach(function (row) {
          const tr = table.insertRow();
          tr.insertCell().textContent = row.desk;
          tr.insertCell().appendChild(Drishti.elements.visual.bullet(document, {
            value: row.var99, limit: row.limit, label: row.desk + ' VaR', width: 220,
            bands: [{ to: row.limit * 0.7, tone: 'ok' }, { to: row.limit * 0.95, tone: 'warn' }, { to: row.limit * 1.6, tone: 'bad' }] }));
          tr.insertCell().textContent = format('amount0', row.var99);
        });
        host.appendChild(table);
        return { destroy: function () { table.remove(); } };
      } }]
  });
})(typeof window !== 'undefined' ? window : globalThis);

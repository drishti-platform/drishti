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
/* The gallery's demos of the shared states, restricted values, the application pieces (palette, dock, shell, as-of, figures), grid cells,
   colour scales, the filter controls and the region map, one descriptor per example. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const dataset = (name, spec) => GAL.dataset && GAL.dataset(name, spec);

  dataset('desk-series', { words: 'six desks with a VaR limit, 30 days of figures and a notional (invented, seeded)',
    make: () => {
      let seed = 3;
      const next = () => { seed = (seed * 16807) % 2147483647; return seed / 2147483647; };
      return ['Rates', 'Credit', 'FX', 'Equities', 'Commodities', 'Municipals'].map((desk, i) => {
        const limit = 100 + i * 10, var99 = Math.round(limit * (0.5 + next() * 0.65)), trend = [];
        for (let k = 0, v = var99; k < 30; k++) { v = Math.max(5, v + (next() - 0.5) * 12); trend.push(Math.round(v)); }
        return { id: desk, desk: desk, var99: var99, limit: limit, trend: trend, moves: trend.slice(1).map((v, k) => v - trend[k]), last: trend[29], notional: Math.round(200 + next() * 800) };
      });
    } });
  dataset('desk-days', { words: '30 days of a figure for four desks (your rows: desk, day, var)',
    make: () => ['Rates', 'Credit', 'FX', 'Equities'].flatMap((desk, i) => Array.from({ length: 30 }, (x, k) => ({ desk: desk, day: k + 1, var: Math.round(20 + i * 8 + 10 * Math.sin((k + i * 3) / 4)) }))) });
  dataset('desk-regions', { words: 'VaR and MTM of four desks in three regions (invented)',
    make: () => ['Rates', 'Credit', 'FX', 'Equities'].flatMap((desk, i) => ['EMEA', 'APAC', 'Americas'].map((region, k) => ({ desk: desk, region: region, var99: 20 + ((i * 13 + k * 7) % 41), mtm: ((i + 1) * (k + 2) * 37) % 300 - 120 }))) });
  dataset('region-exposure', { words: 'a stand-in for your server: exposure by continent, sub-region or country for a drill level',
    make: (G) => function (level) {
      const R = G.E.maps.WORLD_REGIONS;
      const figure = (code) => { let h = 7; for (let i = 0; i < code.length; i++) { h = (h * 31 + code.charCodeAt(i)) % 997; } return 100 + h; };
      const countries = (s) => R.subregions[s].countries.length * figure(s);
      let rows = [];
      if (level === 'continents') { rows = Object.keys(R.continents).map((code) => ({ code: code, ead: Object.keys(R.subregions).filter((s) => R.subregions[s].continent === code).reduce((n, s) => n + countries(s), 0) })); }
      else if (level.indexOf('CT-') === 0) { rows = Object.keys(R.subregions).filter((s) => R.subregions[s].continent === level).map((code) => ({ code: code, ead: countries(code) })); }
      else if (level.indexOf('SR-') === 0) { rows = R.subregions[level].countries.map((code) => ({ code: code, ead: figure(code) * 3 })); }
      return Promise.resolve(rows);
    } });
  dataset('command-list', { words: 'the pages, commands and words your application registers', make: () => [
    { id: 'go.var', title: 'Go to the VaR page', group: 'Pages', words: ['risk', 'value at risk'], keys: ['G', 'V'] },
    { id: 'go.exposure', title: 'Go to the Exposure page', group: 'Pages' },
    { id: 'cmd.export', title: 'Export the grid as CSV', group: 'Commands', detail: 'The rows now shown', keys: ['Ctrl+E'] },
    { id: 'cmd.theme', title: 'Switch theme', group: 'Commands', words: ['dark', 'light'] },
    { id: 'word.dv01', title: 'DV01', group: 'Words', detail: 'Change in value for one basis point' }] });

  const stateExample = (id, title, words, name, options) => ({ id: id, title: title, words: words, height: 200, component: 'drishti-values#stateBlock',
    options: Object.assign({ name: name }, options), create: function (host, data, options) {
      const el = Drishti.elements.values.stateBlock(document, options.name, options);
      host.appendChild(el);
      return { destroy: function () { el.remove(); } };
    } });
  demos.push({ id: 'states', library: 'drishti-values', title: 'States: empty, loading, error, stale', about: 'drishti_states.js', types: ['StateOptions'],
    summary: 'The states every component shows in place of its content, drawn one way: empty (and why), a loading skeleton, an error with a fix, stale figures with their age, restricted.',
    examples: [
      stateExample('state-error', 'An error with a way out', 'Say what went wrong and give the button that fixes it.', 'error', { text: 'The VaR could not be computed.', detail: 'E-5003', fix: { label: 'Retry', run: function () { console.log('retry'); } } }),
      stateExample('state-loading', 'A loading skeleton', 'Reduced motion keeps it still.', 'loading', {}),
      stateExample('state-stale', 'Stale figures', 'Say since when.', 'stale', { text: 'These figures are old.', since: '12:04', fix: { label: 'Refresh', run: function () { console.log('refresh'); } } }),
      stateExample('state-empty', 'Nothing to show, and why', 'Empty is not an error: say what to change.', 'empty', { text: 'No trades match this filter.' })
    ] });

  demos.push({ id: 'restricted', library: 'drishti-values', title: 'Restricted values and notices', about: 'drishti_restricted.js', types: ['MaskChipOptions', 'Notice'],
    summary: 'A value the reader may not see is {"$masked": true, "reason": "..."}: you register the words of each reason and every component draws the same chip. Notices say facts about the whole panel.',
    examples: [{ id: 'restricted-chip', title: 'A restricted amount and a partial-data notice', words: 'In a copy or an export the cell says "Restricted (desk)", never the value.', height: 200,
      component: 'drishti-values#maskChip', create: function (host) {
        const values = Drishti.elements.values;
        values.registerMaskReasons({ desk: 'your desk may not see this' });
        const notices = values.noticeSlot(document, [{ id: 'partial', text: 'Partial data: 2 of 5 desks answered', tone: 'warn' }]);
        const line = document.createElement('p');
        line.textContent = 'Amount: ';
        line.appendChild(values.maskChip(document, values.restrictedValue('desk'), { words: true }));
        const copy = document.createElement('p');
        copy.textContent = 'In a copy: ' + values.maskText(values.restrictedValue('desk'));
        host.appendChild(notices.el); host.appendChild(line); host.appendChild(copy);
        return { destroy: function () { host.textContent = ''; } };
      } }] });

  demos.push({ id: 'command-palette', library: 'drishti-app', title: 'Command palette', about: 'drishti_command-palette.js', types: ['PaletteCommand'],
    summary: 'Ctrl+K (Cmd+K) opens a fuzzy-searched list of the commands, pages and words a page registers. Keyboard first: Up, Down, Enter, Escape.',
    examples: [{ id: 'palette-open', title: 'Open it and type "vp"', words: 'Press the button or Ctrl+K.', height: 420, data: ['command-list'], component: 'drishti-app#CommandPalette',
      create: function (host, data) {
        let made = null;
        const ready = Drishti.elements.load('drishti-inputs-core').then(function () {
          made = (function () {
            const app = Drishti.elements.app;
            const palette = new app.CommandPalette(document);
            palette.register(data.commandList.map(function (c) { return Object.assign({ run: function () { console.log('run', c.id); } }, c); }));
            const off = app.bindPaletteKey(window, palette);
            const button = Drishti.elements.inputs_core.button(document, { label: 'Open the palette (Ctrl+K)', onClick: function () { palette.open(); } });
            host.appendChild(button);
            return { destroy: function () { off(); palette.destroy(); button.remove(); } };
          }());
        });
        return { ready: ready, destroy: function () { if (made) { made.destroy(); } } };
      } }] });

  demos.push({ id: 'bullet', library: 'drishti-visual', title: 'Bullet (limit) bar', about: 'drishti_bullet.js', types: ['BulletOptions'],
    summary: 'A figure against its limit and the bands behind it: horizontal or vertical, with its words for a screen reader. The grid\'s bullet and bar cells are this drawing.',
    examples: [['bullet-within', 'Within the limit', 82, 'horizontal'], ['bullet-over', 'Over the limit', 118, 'horizontal'], ['bullet-vertical', 'Vertical', 82, 'vertical']].map((x) => ({
      id: x[0], title: x[1], words: 'The limit is 100.', height: 200, component: 'drishti-visual#bullet',
      options: { value: x[2], limit: 100, label: 'VaR 99% 1-day', orientation: x[3], bands: [{ to: 70, tone: 'ok' }, { to: 90, tone: 'warn' }, { to: 130, tone: 'bad' }] },
      create: function (host, data, options) {
        const box = document.createElement('div');
        box.style.width = options.orientation === 'vertical' ? '2em' : '320px';
        box.style.height = options.orientation === 'vertical' ? '160px' : '1.6em';
        box.appendChild(Drishti.elements.visual.bullet(document, options));
        host.appendChild(box);
        return { destroy: function () { box.remove(); } };
      } })) });

  demos.push({ id: 'grid-cells', library: 'drishti-grid-view', title: 'Grid cells: sparkline, bar, bullet', about: 'drishti_cells.js', types: ['CellDrawOptions'],
    summary: 'A column\'s cellRenderer draws a row\'s series as a sparkline, a figure as a bar or a figure against its limit as a bullet. The cell\'s text stays the figure: copy, export and sort use it.',
    examples: [{ id: 'grid-cells-desks', title: 'Desks with their last 30 days', words: 'The renderers come from the grid library.', height: 380, data: ['desk-series'], component: 'drishti-grid-view#Grid',
      create: function (host, data) {
        const G = Drishti.elements.grid_view;
        return new G.Grid(host, { rows: data.deskSeries, getRowId: function (r) { return r.id; }, columns: [{ field: 'desk', header: 'Desk', width: 130 },
          { field: 'var99', header: 'VaR 99% 1d', type: 'number', width: 100 },
          { field: 'var99', id: 'bullet', header: 'Against the limit', width: 180, cellRenderer: G.bulletCell({ limit: 'limit', showValue: false, bands: [{ to: 70, tone: 'ok' }, { to: 90, tone: 'warn' }, { to: 160, tone: 'bad' }] }) },
          { field: 'notional', header: 'Notional', type: 'number', width: 160, cellRenderer: G.barCell({ max: 1000 }) },
          { field: 'last', header: '30 days', type: 'number', width: 150, cellRenderer: G.sparklineCell({ values: 'trend' }) },
          { field: 'last', id: 'winloss', header: 'Up or down', type: 'number', width: 150, cellRenderer: G.sparklineCell({ values: 'moves', kind: 'winloss' }) }] });
      } }] });

  demos.push({ id: 'colour-scale', library: 'drishti-chart-core', title: 'Colour scale', about: 'drishti_chart-scale.js', types: ['ScaleOptions'],
    summary: 'A sequential or diverging scale with a midpoint: the colour of a figure and a legend. The ramps are the theme\'s, so dark and light follow.',
    examples: [['colour-diverging', 'Diverging about zero', 'diverging'], ['colour-sequential', 'Sequential', 'sequential']].map((x) => ({
      id: x[0], title: x[1], words: 'Use colourScale for the cell and legend for the key.', height: 200, component: 'drishti-chart-core#colourScale',
      options: { type: x[2], domain: [-40, 100], midpoint: 0 },
      create: function (host, data, options) {
        const charts = Drishti.elements.chart_core;
        const theme = charts.chartTheme({ element: host });
        const scale = charts.colourScale(Object.assign({ ramp: options.type === 'diverging' ? theme.diverging : theme.sequential, format: function (v) { return String(Math.round(v)); } }, options));
        const note = document.createElement('p');
        note.textContent = 'colour(70) = ' + scale.colour(70) + ', colour(-20) = ' + scale.colour(-20);
        const legend = scale.legend(document);
        host.appendChild(legend); host.appendChild(note);
        return { destroy: function () { legend.remove(); note.remove(); } };
      } })) });

  demos.push({ id: 'small-multiples', library: 'drishti-chart-core', title: 'Small multiples', about: 'drishti_chart-multiples.js', types: ['FacetOptions'],
    summary: 'One chart per member of a field on one shared y scale, with the crosshair linked: point at a day in one panel and every panel shows it.',
    examples: [{ id: 'multiples-desks', title: 'VaR by desk', words: 'facets splits the rows by a field.', height: 520, data: ['desk-days'], component: 'drishti-chart-core#facets',
      create: function (host, data) {
        const made = Drishti.elements.chart_core.facets(host, { kind: 'line', x: { field: 'day', type: 'category' }, y: { field: 'var' }, series: [{ field: 'var' }], data: { rows: data.deskDays } }, 'desk', { columns: 2 });
        return { destroy: function () { made.destroy(); } };
      } }] });

  demos.push({ id: 'grid-rules', library: 'drishti-grid-view', title: 'Grid: rule builder, share link, heat pivot', about: 'drishti_grid-rules.js', types: [],
    summary: 'The conditional-format rule builder, a link that carries a saved view in its fragment, and the heat-cell pivot preset with its marginal totals.',
    examples: [{ id: 'rules-heat-pivot', title: 'A heat pivot of VaR', words: 'Add a rule, or copy a link to the view you set up.', height: 440, data: ['desk-regions'], component: 'drishti-grid-view#Grid',
      create: function (host, data) {
        const G = Drishti.elements.grid_view;
        const bar = document.createElement('div');
        const box = document.createElement('div');
        box.style.height = '340px';
        host.appendChild(bar); host.appendChild(box);
        const grid = new G.Grid(box, Object.assign({ rows: data.deskRegions, getRowId: function (r) { return r.desk + r.region; },
          columns: [{ field: 'desk', header: 'Desk' }, { field: 'region', header: 'Region' }, { field: 'var99', header: 'VaR 99% 1d', type: 'number' }, { field: 'mtm', header: 'MTM', type: 'number' }] }, G.heatPivotPreset(['var99', 'mtm'])));
        bar.appendChild(Drishti.elements.inputs_core.button(document, { label: 'Add a rule…', onClick: function () { G.openRuleBuilder(grid); } }));
        bar.appendChild(Drishti.elements.inputs_core.button(document, { label: 'Copy a link to this view', onClick: function () { console.log(G.shareLink(location.href, grid.getState())); } }));
        return { destroy: function () { grid.destroy(); bar.remove(); box.remove(); } };
      } }] });

  demos.push({ id: 'dock', library: 'drishti-app', title: 'Dock layout', about: 'drishti_dock.js', types: ['DockOptions', 'DockNode'],
    summary: 'Panels in tab groups and splits, kept as a workspace: Split right and down, Close, the splitters by pointer or arrows. The layout is data and a saved one still opens when panels change.',
    examples: [{ id: 'dock-three', title: 'Three panels', words: 'Drag a splitter or use the arrows on it.', height: 360, component: 'drishti-app#Dock',
      create: function (host) {
        const app = Drishti.elements.app;
        const box = document.createElement('div');
        box.style.height = '320px';
        host.appendChild(box);
        const model = app.DockModel.of(['Positions', 'Limits', 'Notes']);
        model.split('Notes', 'row');
        const dock = new app.Dock(box, { model: model, popOut: false, title: function (id) { return id; }, render: function (id) {
          const p = document.createElement('p');
          p.textContent = id + ': the panel\'s own content.';
          return p;
        } });
        model.onChange(function () { console.log(model.toJSON()); });
        return { destroy: function () { dock.destroy(); box.remove(); } };
      } }] });

  demos.push({ id: 'selection-chip', library: 'drishti-app', title: 'Selection chip and history', about: 'drishti_selection-chip.js', types: ['ChipOptions'],
    summary: 'What is selected across the cards of a page as one chip with a Clear, and a history to go back to an earlier selection.',
    examples: [{ id: 'selection-three', title: 'Pick three selections', words: 'Any grid, chart or tree on the same channel publishes here too.', height: 220, component: 'drishti-app#SelectionChip',
      create: function (host) {
        let made = null;
        const ready = Drishti.elements.load('drishti-inputs-core').then(function () {
          made = (function () {
            const app = Drishti.elements.app;
            const chip = new app.SelectionChip(host, { channel: 'example-chip', describe: function (ids) { return ids.length + ' trades: ' + ids.join(', '); } });
            const buttons = [['IRS-1', 'IRS-2', 'FX-9'], ['BND-4'], ['IRS-7', 'IRS-8']].map(function (ids, i) {
              const b = Drishti.elements.inputs_core.button(document, { label: 'Select set ' + (i + 1), onClick: function () { Drishti.elements.kernel.publishSelection('example-chip', ids); } });
              host.appendChild(b);
              return b;
            });
            return { destroy: function () { chip.destroy(); buttons.forEach(function (b) { b.remove(); }); } };
          }());
        });
        return { ready: ready, destroy: function () { if (made) { made.destroy(); } } };
      } }] });

  demos.push({ id: 'what-if', library: 'drishti-inputs-filters', title: 'What-if controls', about: 'drishti_what-if.js', types: ['WhatIfOptions'], domEvents: ['change', 'result', 'error'],
    summary: 'A slider, a stepper or a range for an assumption: your server is asked once the value rests, an answer to an older value is dropped, and a failure shows a Retry.',
    examples: [['what-if-slider', 'A parallel shock by slider', 'slider', 25], ['what-if-stepper', 'By stepper', 'stepper', 25], ['what-if-range', 'A range', 'range', [-25, 25]]].map((x) => ({
      id: x[0], title: x[1], words: 'call asks your server; describe words the answer.', height: 200, component: 'drishti-inputs-filters#WhatIf',
      options: { mode: x[2], label: x[2] === 'range' ? 'Shock range' : 'Parallel shock', min: -100, max: 100, step: 5, value: x[3], debounce: 250 },
      create: function (host, data, options) {
        return new Drishti.elements.inputs_filters.WhatIf(host, Object.assign({
          format: function (v) { return (v > 0 ? '+' : '') + v + ' bp'; },
          call: function (v) { return new Promise(function (ok) { setTimeout(function () { ok(Array.isArray(v) ? v[1] - v[0] : v); }, 150); }); },
          describe: function (r) { return 'VaR 99% 1d at this shock: ' + (12 + Math.abs(r) * 0.05).toFixed(1) + 'm (stand-in)'; } }, options));
      } })) });

  demos.push({ id: 'query-builder', library: 'drishti-inputs-filters', title: 'Query builder', about: 'drishti_query-builder.js', types: ['QueryBuilderOptions', 'QueryField', 'QueryCondition'],
    summary: 'Conditions as chips joined by AND: pick a field, an operator and a value (Enter adds), remove with x or Backspace. The same query is text that can be typed or pasted.',
    examples: [{ id: 'query-desk-var', title: 'Desk and VaR', words: 'change carries the conditions and their text.', height: 260, component: 'drishti-inputs-filters#QueryBuilder',
      create: function (host) {
        const q = new Drishti.elements.inputs_filters.QueryBuilder(host, { label: 'Filter trades',
          fields: [{ id: 'desk', label: 'Desk', type: 'enum', values: ['Rates', 'Credit', 'FX'] }, { id: 'var', label: 'VaR', type: 'number' }, { id: 'name', label: 'Name' }],
          value: [{ field: 'desk', op: 'in', value: ['Rates', 'FX'] }, { field: 'var', op: 'ge', value: 100 }] });
        q.on('change', function (d) { console.log(d.text); });
        return { destroy: function () { q.destroy(); } };
      } }] });

  demos.push({ id: 'map-world-regions', library: 'drishti-chart-map-zoom', title: 'Map: world regions', about: 'drishti_chart-regions.js', types: [],
    summary: 'The world by continent, then sub-regions, countries and a country\'s first-level regions: double-click (or Drill) to go down, the breadcrumb to go up. The figures come from your server.',
    examples: [{ id: 'map-regions', title: 'Exposure by continent', words: 'placeData asks your server for the rows of each level.', height: 480, data: ['region-exposure'], component: 'drishti-maps#Chart',
      create: function (host, data) {
        const el = document.createElement('drishti-chart');
        host.appendChild(el);
        data.regionExposure('continents').then(function (rows) {
          el.spec = { kind: 'map', title: 'Exposure (EAD) by region', level: 'continents', data: { rows: rows }, place: 'code', id: 'code',
            metrics: [{ field: 'ead', title: 'Exposure (EAD)', format: 'money' }], scale: { type: 'quantile', classes: 4 }, drill: 'regions', disclaimer: true };
          el.options = { mapsBase: Drishti.elements.kernel.url('/vendor/echarts/maps/'), placeData: data.regionExposure, height: 440 };
        });
        return { destroy: function () { if (el.chart) { el.chart.destroy(); } el.remove(); } };
      } }] });

  demos.push({ id: 'app-shell', library: 'drishti-app', title: 'Application shell, command line and keys', about: 'drishti_app-shell.js', types: ['ShellOptions', 'ShellBarItem', 'Mnemonic', 'KeyBinding'],
    summary: 'The frame of a screen from options: skip link, top bar with a command line and as-of slot, sub-bar of facts and actions, tabs, footer and notifications. Keys come from one registry. Try: type VAR rates, press Tab, press Enter.',
    examples: [{ id: 'shell-desk', title: 'A desk screen', words: 'Press / to reach the command line.', height: 460, component: 'drishti-app#appShell',
      create: function (host) {
        const app = Drishti.elements.app, keys = Drishti.elements.keys.createKeys();
        const main = document.createElement('p');
        main.textContent = 'The page goes here.';
        const shell = app.appShell(document, { brand: { text: 'Example', href: '#' },
          commandLine: { mnemonics: [{ word: 'VAR', arg: 'desk', title: 'Open the VaR of a desk', go: function (desk) { shell.notify({ text: 'Opening the VaR of ' + (desk || 'all desks'), tone: 'good' }); } }] },
          asOf: { kind: 'date', min: '2026-11-23', max: '2026-11-27' },
          bar: [{ id: 'alerts', label: 'Alerts', icon: '●', count: 3, tone: 'bad', run: function () { console.log('alerts'); } }],
          subBar: { title: 'Rates desk', facts: [{ label: 'Trades', value: '1,204' }, { label: 'Status', value: 'Late', tone: 'warn' }] },
          tabs: [{ id: 'summary', label: 'Summary', href: '#summary' }, { id: 'risk', label: 'Risk', href: '#risk' }], current: 'risk',
          footer: { text: 'Example' }, main: main });
        shell.on('tab', function (e) { shell.setCurrent(e.id); });
        keys.register({ id: 'cmd.focus', keys: ['/'], group: 'Go', description: 'Focus the command line', run: function (e) { e.preventDefault(); shell.commandLine.focus(); } });
        const off = keys.install(document);
        host.appendChild(shell.el);
        return { destroy: function () { off(); keys.dispose(); shell.destroy(); } };
      } }] });

  demos.push({ id: 'as-of', library: 'drishti-app', title: 'As-of control', about: 'drishti_asof.js', aboutWith: ['drishti_asof-model.js'], types: ['AsOfOptions'],
    summary: 'One as-of value ("live" or a date, instant or position) and one control: a Live toggle, a field, a slider, step buttons and Play. Every change is one bus event, asof.changed.',
    examples: [['as-of-dates', 'Business dates', { kind: 'date', min: '2026-11-23', max: '2026-11-27', markers: [{ at: '2026-11-25', label: 'Month end' }] }],
      ['as-of-instants', 'Instants by the hour', { kind: 'instant', min: '2026-11-27T08:00:00Z', max: '2026-11-27T17:00:00Z', step: 'hour' }],
      ['as-of-positions', 'Your own positions', { kind: 'position', positions: [{ id: 'p1', label: 'Open' }, { id: 'p2', label: 'Noon' }, { id: 'p3', label: 'Close' }] }]].map((x) => ({
      id: x[0], title: x[1], words: 'actionsDisabled is true for a past view: switch your writes off.', height: 220, component: 'drishti-app#asOfControl', options: x[2],
      create: function (host, data, options) {
        const app = Drishti.elements.app, values = Drishti.elements.values;
        const bus = Drishti.elements.kernel.createBus();
        const control = app.asOfControl(document, Object.assign({ bus: bus }, options));
        const out = document.createElement('p');
        bus.on(values.ASOF_TOPIC, function (p) { out.textContent = values.asOfLabel(p.value) + (p.actionsDisabled ? ' (read only)' : ''); });
        host.appendChild(control.el); host.appendChild(out);
        return { destroy: function () { control.destroy(); out.remove(); } };
      } })) });

  demos.push({ id: 'figure', library: 'drishti-visual', title: 'Figure tile', about: 'drishti_figure.js', types: ['FigureOptions', 'FigureDelta'],
    summary: 'A KPI tile: label, value, a delta told in an arrow and words as well as a colour, and optionally a sparkline and a meter against a limit.',
    examples: [{ id: 'figure-var', title: 'A risk figure that fell', words: 'goodWhen: \'down\' shows a fall as good.', height: 220, component: 'drishti-visual#figure',
      options: { label: 'VaR 99% 1d', value: '82.4', unit: 'USD m', delta: { value: -2.1, text: '-2.1', label: 'prior day', goodWhen: 'down' }, spark: [90, 88, 91, 87, 84, 82], meter: { value: 82, limit: 100 } },
      create: function (host, data, options) {
        const tile = Drishti.elements.visual.figure(document, options);
        host.appendChild(tile);
        return { destroy: function () { tile.remove(); } };
      } }] });
}(typeof window !== 'undefined' ? window : globalThis));

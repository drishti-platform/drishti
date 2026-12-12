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
/* The gallery's demos of the state kit, the command palette, the bullet bar and the grid's cell drawings (sparkline, bar, bullet). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const fn = (spec) => Object.assign({ library: 'drishti-kernel', kind: 'function', events: [], keys: [], ag: false, sutra: () => null }, spec);
  const done = (el) => ({ target: el, element: el, ready: Promise.resolve(), destroy: () => el.remove() });

  demos.push(fn({
    id: 'states', title: 'States: empty, loading, error, stale', about: 'drishti_states.js', types: ['StateOptions'],
    summary: 'The five states every component shows in place of its content, drawn one way: empty (and why), a loading skeleton, an error with a fix, stale figures with their age, restricted (the reader may not see it). Reduced motion stills the skeleton.',
    extra: [{ name: 'state', control: { kind: 'select', values: ['empty', 'loading', 'error', 'stale', 'restricted'] }, desc: 'The state shown.' },
      { name: 'compact', control: { kind: 'switch' }, desc: 'A row in a list or a cell, not a panel.' }],
    values: { state: 'error', compact: false, text: 'The VaR could not be computed.' },
    examples: [{ title: 'Error with a fix', values: {} }, { title: 'Loading skeleton', values: { state: 'loading' } }, { title: 'Stale', values: { state: 'stale', text: 'These figures are old.' } },
      { title: 'Empty', values: { state: 'empty', text: 'No trades match this filter.' } }],
    mount: function (host, values, ctx) {
      const C = Object.assign({}, ctx.E.kernel, ctx.E.values, ctx.E.visual, ctx.E.keys, ctx.E.app), doc = host.ownerDocument;
      const el = C.stateBlock(doc, values.state, { text: values.state === 'loading' ? undefined : values.text, compact: !!values.compact, since: '12:04', detail: values.state === 'error' ? 'E-5003' : undefined,
        fix: values.state === 'error' || values.state === 'stale' ? { label: values.state === 'error' ? 'Retry' : 'Refresh', run: () => ctx.log('fix', values.state) } : undefined });
      host.appendChild(el);
      return done(el);
    },
    code: () => ({ js: "const block = Drishti.elements.values.stateBlock(document, 'error', {\n  text: 'The VaR could not be computed.',\n  fix: { label: 'Retry', run: () => reload() }\n});\nhost.appendChild(block);", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'restricted', title: 'Restricted values and notices', about: 'drishti_restricted.js', types: ['MaskChipOptions', 'Notice'],
    summary: 'A value the reader may not see is {"$masked": true, "reason": "..."}: the host registers the words of each reason, and every component draws the same chip (dots for the eye, "Restricted: <words>" for a screen reader, "Restricted (<word>)" in a copy). A panel shows the facts about its whole scope as notices: one status line, each announced once.',
    extra: [{ name: 'reason', control: { kind: 'select', values: ['desk', 'role', 'unregistered', ''] }, desc: 'The reason word of the restricted value (the first two are registered by this demo; an unknown one draws the plain mask).' },
      { name: 'words', control: { kind: 'switch' }, desc: 'Show the registered words beside the dots.' },
      { name: 'partial', control: { kind: 'switch' }, desc: 'A notice for the whole panel: partial data.' }],
    values: { reason: 'desk', words: true, partial: true },
    examples: [{ title: 'A registered reason', values: {} }, { title: 'An unknown reason: the plain mask', values: { reason: 'unregistered', words: false } }, { title: 'No notice', values: { partial: false } }],
    mount: function (host, values, ctx) {
      const C = Object.assign({}, ctx.E.kernel, ctx.E.values, ctx.E.visual, ctx.E.keys, ctx.E.app), doc = host.ownerDocument;
      C.registerMaskReasons({ desk: 'your desk may not see this', role: 'your role may not see this' });
      const box = doc.createElement('div');
      const slot = C.noticeSlot(doc, values.partial ? [{ id: 'partial', text: 'Partial data: 2 of 5 desks answered', tone: 'warn' }, { id: 'asof', text: 'As of 10:04' }] : []);
      const line = doc.createElement('p');
      line.appendChild(doc.createTextNode('Amount: '));
      line.appendChild(C.maskChip(doc, C.restrictedValue(values.reason || undefined), { words: !!values.words }));
      const copy = doc.createElement('p');
      copy.textContent = 'In a copy or an export: ' + C.maskText(C.restrictedValue(values.reason || undefined));
      box.appendChild(slot.el); box.appendChild(line); box.appendChild(copy);
      host.appendChild(box);
      return done(box);
    },
    code: () => ({ js: "const core = Object.assign({}, Drishti.elements.values, Drishti.elements.visual, Drishti.elements.keys, Drishti.elements.app);\ncore.registerMaskReasons({ desk: 'your desk may not see this' });   // the host's words\nconst chip = core.maskChip(document, { $masked: true, reason: 'desk' }, { words: true });\nconst notices = core.noticeSlot(document, [{ id: 'partial', text: 'Partial data: 2 of 5 desks answered', tone: 'warn' }]);\nhost.append(notices.el, chip);\ncore.maskText({ $masked: true, reason: 'desk' });   // 'Restricted (desk)' in a copy", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'command-palette', title: 'Command palette', about: 'drishti_command-palette.js', types: ['PaletteCommand'],
    summary: 'Ctrl+K (Cmd+K) opens a fuzzy-searched list of the commands, pages and words a page registers. Keyboard first: Up, Down, Enter, Escape; an ARIA combobox over a listbox; a full-width sheet with 44 px rows on a phone.',
    values: {}, examples: [{ title: 'Open it, type "vp"', values: {} }],
    mount: function (host, values, ctx) {
      const C = Object.assign({}, ctx.E.kernel, ctx.E.values, ctx.E.visual, ctx.E.keys, ctx.E.app), doc = host.ownerDocument;
      const pal = new C.CommandPalette(doc);
      const say = (c) => { ctx.log('run', c.id); };
      pal.register([{ id: 'go.var', title: 'Go to the VaR page', group: 'Pages', words: ['risk', 'value at risk'], keys: ['G', 'V'], run: say },
        { id: 'go.exposure', title: 'Go to the Exposure page', group: 'Pages', run: say },
        { id: 'cmd.export', title: 'Export the grid as CSV', group: 'Commands', detail: 'The rows now shown', keys: ['Ctrl+E'], run: say },
        { id: 'cmd.theme', title: 'Switch theme', group: 'Commands', words: ['dark', 'light'], run: say },
        { id: 'word.dv01', title: 'DV01', group: 'Words', detail: 'Change in value for one basis point', run: say }]);
      const off = C.bindPaletteKey(doc.defaultView, pal);
      const btn = ctx.E.inputs_core.button(doc, { label: 'Open the palette (Ctrl+K)', onClick: () => pal.open() });
      host.appendChild(btn);
      return { target: btn, element: btn, ready: Promise.resolve(), destroy: () => { off(); pal.destroy(); btn.remove(); } };
    },
    code: () => ({ js: "const E = Drishti.elements.app;\nconst palette = new E.CommandPalette(document);\npalette.register({ id: 'go.var', title: 'Go to the VaR page', group: 'Pages', href: '/var' });\nE.bindPaletteKey(window, palette, Drishti.keys);", element: '<!-- Ctrl+K opens it -->' })
  }));

  demos.push(fn({
    id: 'bullet', library: 'drishti-chart-core', title: 'Bullet (limit) bar', about: 'drishti_bullet.js', types: ['BulletOptions'],
    summary: 'A figure against its limit and the bands behind it: horizontal or vertical, over-limit drawn in the bad tone, with its words in the label for a screen reader. The grid\'s bullet and bar cells are this drawing.',
    extra: [{ name: 'orientation', control: { kind: 'select', values: ['horizontal', 'vertical'] }, desc: 'The direction of the bar.' }],
    values: { value: 82, limit: 100, orientation: 'horizontal' },
    examples: [{ title: 'Within the limit', values: {} }, { title: 'Over the limit', values: { value: 118 } }, { title: 'Vertical', values: { orientation: 'vertical' } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
      box.style.width = values.orientation === 'vertical' ? '2em' : '320px';
      box.style.height = values.orientation === 'vertical' ? '160px' : '1.6em';
      box.appendChild(ctx.E.chart_core.bullet(doc, { value: Number(values.value), limit: Number(values.limit), orientation: values.orientation, label: 'VaR 99% 1d',
        bands: [{ to: 70, tone: 'ok' }, { to: 90, tone: 'warn' }, { to: 130, tone: 'bad' }] }));
      host.appendChild(box);
      return done(box);
    },
    code: () => ({ js: "host.appendChild(Drishti.elements.chart_core.bullet(document, {\n  value: 82, limit: 100, label: 'VaR 99% 1d',\n  bands: [{ to: 70, tone: 'ok' }, { to: 90, tone: 'warn' }, { to: 130, tone: 'bad' }]\n}));", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'grid-cells', library: 'drishti-grid-view', title: 'Grid cells: sparkline, bar, bullet', about: 'drishti_cells.js', types: ['CellDrawOptions'],
    summary: 'A column\'s cellRenderer drawing a row\'s series as a sparkline (a line, an area, columns or win/loss squares, with markers and the figures as tooltips), a figure as a bar, a figure against its limit as a bullet. The cell\'s text stays the figure: copy, export and sort use it.',
    values: {}, examples: [{ title: 'VaR by desk', values: {} }],
    mount: function (host, values, ctx) {
      const G = ctx.E.grid_view, doc = host.ownerDocument;
      let seed = 3;
      const rnd = () => { seed = (seed * 16807) % 2147483647; return seed / 2147483647; };
      const rows = ['Rates', 'Credit', 'FX', 'Equities', 'Commodities', 'Munis'].map((desk, i) => {
        const limit = 100 + i * 10, var99 = Math.round(limit * (0.5 + rnd() * 0.65)), trend = [];
        for (let k = 0, v = var99; k < 30; k++) { v = Math.max(5, v + (rnd() - 0.5) * 12); trend.push(Math.round(v)); }
        const moves = trend.slice(1).map((v, k) => v - trend[k]);
        return { id: desk, desk, var99, limit, trend, moves, last: trend[trend.length - 1], notional: Math.round(200 + rnd() * 800) };
      });
      const el = doc.createElement('drishti-grid');
      host.appendChild(el);
      el.options = { rows, getRowId: (r) => r.id, columns: [{ field: 'desk', header: 'Desk', width: 130 },
        { field: 'var99', header: 'VaR 99% 1d', type: 'number', width: 90 },
        { field: 'var99', id: 'bullet', header: 'Against the limit', width: 200, cellRenderer: G.bulletCell({ limit: 'limit', showValue: false, bands: [{ to: 70, tone: 'ok' }, { to: 90, tone: 'warn' }, { to: 160, tone: 'bad' }] }) },
        { field: 'notional', header: 'Notional', type: 'number', width: 180, cellRenderer: G.barCell({ max: 1000 }) },
        { field: 'last', header: '30 days', type: 'number', width: 160, cellRenderer: G.sparklineCell({ values: 'trend' }) },
        { field: 'last', id: 'area', header: 'Area, extremes', type: 'number', width: 160, cellRenderer: G.sparklineCell({ values: 'trend', kind: 'area', markers: 'extremes' }) },
        { field: 'last', id: 'winloss', header: 'Up or down', type: 'number', width: 160, cellRenderer: G.sparklineCell({ values: 'moves', kind: 'winloss' }) }] };
      return { target: el, element: el, ready: Promise.resolve(), destroy: () => { if (el.grid) { el.grid.destroy(); } el.remove(); } };
    },
    code: () => ({ js: "const G = Drishti.elements.grid_view;\ngrid.options = { rows, columns: [\n  { field: 'var99', cellRenderer: G.bulletCell({ limit: 'limit', bands: [{ to: 70, tone: 'ok' }, { to: 90, tone: 'warn' }, { to: 160, tone: 'bad' }] }) },\n  { field: 'notional', cellRenderer: G.barCell({ max: 1000 }) },\n  { field: 'last', cellRenderer: G.sparklineCell({ values: 'trend' }) }\n] };", element: '<drishti-grid id="grid"></drishti-grid>' })
  }));

  demos.push(fn({
    id: 'colour-scale', library: 'drishti-chart-core', title: 'Colour scale', about: 'drishti_chart-scale.js', types: ['ScaleOptions'],
    summary: 'A sequential or diverging scale with a midpoint: the colour of a figure and a legend as an element (low, middle, high). The ramps are the theme\'s, so dark and light follow.',
    extra: [{ name: 'type', control: { kind: 'select', values: ['diverging', 'sequential'] }, desc: 'Sequential or diverging.' }],
    values: { type: 'diverging', midpoint: 0 },
    examples: [{ title: 'Diverging about 0', values: {} }, { title: 'Sequential', values: { type: 'sequential' } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, th = ctx.E.chart_core.chartTheme({ element: host }), div = values.type === 'diverging';
      const sc = ctx.E.chart_core.colourScale({ type: values.type, domain: [-40, 100], midpoint: Number(values.midpoint) || 0, ramp: div ? th.diverging : th.sequential, format: (v) => String(Math.round(v)) });
      const box = ctx.h(doc, 'div', { cls: 'gx-fn' }, [sc.legend(doc), ctx.h(doc, 'p', { cls: 'gx-note', text: 'colour(70) = ' + sc.colour(70) + ', colour(-20) = ' + sc.colour(-20) })]);
      host.appendChild(box);
      return done(box);
    },
    code: () => ({ js: "const scale = Drishti.elements.chart_core.colourScale({ type: 'diverging', domain: [-40, 100], midpoint: 0, ramp: theme.diverging });\nscale.colour(70);\nhost.appendChild(scale.legend(document));", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'small-multiples', library: 'drishti-chart-core', title: 'Small multiples', about: 'drishti_chart-multiples.js', types: ['FacetOptions'],
    summary: 'One chart per member of a field on one shared y scale, with the crosshair linked: point at a day in one panel and every panel shows it.',
    values: {}, examples: [{ title: 'VaR by desk', values: {} }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, C = Object.assign({}, ctx.E.chart_core, ctx.E.chart_kinds, ctx.E.chart_panels, ctx.E.chart_vega, ctx.E.maps, ctx.E.chart_maps), rows = [];
      ['Rates', 'Credit', 'FX', 'Equities'].forEach((d, i) => { for (let k = 0; k < 30; k++) { rows.push({ desk: d, day: k + 1, var: Math.round(20 + i * 8 + 10 * Math.sin((k + i * 3) / 4)) }); } });
      const box = ctx.h(doc, 'div', { cls: 'gx-fn' });
      host.appendChild(box);
      const f = C.facets(box, { kind: 'line', x: { field: 'day', type: 'category' }, y: { field: 'var' }, series: [{ field: 'var' }], data: { rows } }, 'desk', { columns: 2, chart: { echarts: root.echarts } });
      return { target: box, element: box, ready: f.ready, destroy: () => { f.destroy(); box.remove(); } };
    },
    code: () => ({ js: "Drishti.elements.chart_core.facets(host, { kind: 'line', x: { field: 'day' }, y: { field: 'var' }, data: { rows } }, 'desk', { columns: 2 });", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'grid-rules', library: 'drishti-grid-view', title: 'Grid: rule builder, share link, heat pivot', about: 'drishti_grid-rules.js', types: [],
    summary: 'The conditional-format rule builder (a form from a schema: compare with a figure, top share, scale, bars), a link that carries a saved view in its fragment, and the heat-cell pivot preset with its marginal totals.',
    values: {}, examples: [{ title: 'Heat pivot of VaR', values: {} }],
    mount: function (host, values, ctx) {
      const G = ctx.E.grid_view, doc = host.ownerDocument;
      const rows = [];
      ['Rates', 'Credit', 'FX', 'Equities'].forEach((d, i) => ['EMEA', 'APAC', 'Americas'].forEach((r, k) => rows.push({ desk: d, region: r, var99: 20 + ((i * 13 + k * 7) % 41), mtm: ((i + 1) * (k + 2) * 37) % 300 - 120 })));
      const bar = ctx.h(doc, 'div', { cls: 'gx-fn' }, [ctx.E.inputs_core.button(doc, { label: 'Add a rule…', onClick: () => G.openRuleBuilder(el.grid) }),
        ctx.E.inputs_core.button(doc, { label: 'Copy a link to this view', onClick: () => { const l = G.shareLink(doc.defaultView.location.href, el.grid.getState()); ctx.log('shareLink', l.length + ' characters'); } })]);
      const el = doc.createElement('drishti-grid');
      host.appendChild(bar);
      host.appendChild(el);
      el.options = Object.assign({ rows, getRowId: (r) => r.desk + r.region, columns: [{ field: 'desk', header: 'Desk' }, { field: 'region', header: 'Region' },
        { field: 'var99', header: 'VaR 99% 1d', type: 'number' }, { field: 'mtm', header: 'MTM', type: 'number' }] }, G.heatPivotPreset(['var99', 'mtm']));
      return { target: el, element: el, ready: Promise.resolve(), destroy: () => { if (el.grid) { el.grid.destroy(); } bar.remove(); el.remove(); } };
    },
    code: () => ({ js: "const G = Drishti.elements.grid_view;\ngrid.options = Object.assign({ rows, columns }, G.heatPivotPreset(['var99', 'mtm']));\nG.openRuleBuilder(grid.grid);\nconst link = G.shareLink(location.href, grid.grid.getState());\nconst view = G.readSharedView(location.href);", element: '<drishti-grid id="grid"></drishti-grid>' })
  }));

  demos.push(fn({
    id: 'dock', title: 'Dock layout', about: 'drishti_dock.js', types: ['DockOptions', 'DockNode'],
    summary: 'Panels in tab groups and splits, kept as a workspace: Split right and down, Pop out, Close, the splitters by pointer or arrows, Alt+Shift+arrows on a tab. The layout is data (DockModel.toJSON) and a saved one still opens when panels change.',
    values: {}, examples: [{ title: 'Three panels', values: {} }],
    mount: function (host, values, ctx) {
      const C = Object.assign({}, ctx.E.kernel, ctx.E.values, ctx.E.visual, ctx.E.keys, ctx.E.app), doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
      box.style.height = '320px';
      host.appendChild(box);
      const model = C.DockModel.of(['Positions', 'Limits', 'Notes']);
      model.split('Notes', 'row');
      const dock = new C.Dock(box, { model, title: (id) => id, popOut: false, render: (id) => ctx.h(doc, 'p', { text: id + ': the panel\'s own content.', style: { margin: '8px' } }) });
      model.onChange(() => ctx.log('layout', JSON.stringify(model.toJSON()).length + ' characters'));
      return { target: box, element: box, ready: Promise.resolve(), destroy: () => { dock.destroy(); box.remove(); } };
    },
    code: () => ({ js: "const E = Drishti.elements.app;\nconst model = E.DockModel.of(['Positions', 'Limits', 'Notes']);\nnew E.Dock(host, { model, title: (id) => id, render: (id) => panelFor(id) });\nconst keep = E.workspaceStore('risk-desk');\nmodel.onChange(() => keep.save(model));\n// next time: keep.load(['Positions', 'Limits', 'Notes']) || model", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'selection-chip', title: 'Selection chip and history', about: 'drishti_selection-chip.js', types: ['ChipOptions'],
    summary: 'What is selected across the cards of a page as one chip with a Clear, and a history to go back to an earlier selection. It follows the shared selection channel the grid, chart and tree publish on.',
    values: {}, examples: [{ title: 'Pick three selections', values: {} }],
    mount: function (host, values, ctx) {
      const C = Object.assign({}, ctx.E.kernel, ctx.E.values, ctx.E.visual, ctx.E.keys, ctx.E.app), doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
      host.appendChild(box);
      const chip = new C.SelectionChip(box, { channel: 'gallery-chip', describe: (ids) => ids.length + ' trades: ' + ids.slice(0, 2).join(', ') + (ids.length > 2 ? '…' : '') });
      [['IRS-1', 'IRS-2', 'FX-9'], ['BND-4'], ['IRS-7', 'IRS-8']].forEach((ids, i) => box.appendChild(ctx.E.inputs_core.button(doc, { label: 'Select set ' + (i + 1), onClick: () => C.publishSelection('gallery-chip', ids) })));
      return { target: box, element: box, ready: Promise.resolve(), destroy: () => { chip.destroy(); box.remove(); } };
    },
    code: () => ({ js: "const chip = new Drishti.elements.app.SelectionChip(host, { channel: 'trades' });\n// grids, charts and trees linked to 'trades' publish; chip.clear() clears for every card", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'what-if', library: 'drishti-inputs-filters', title: 'What-if controls', about: 'drishti_what-if.js', types: ['WhatIfOptions'],
    summary: 'A slider, a stepper or a range for an assumption: the value is asked of the server once it rests (debounced), an answer to an older value is dropped, and a failure shows a Retry.',
    extra: [{ name: 'mode', control: { kind: 'select', values: ['slider', 'stepper', 'range'] }, desc: 'The control.' }],
    values: { mode: 'slider' },
    examples: [{ title: 'Slider', values: {} }, { title: 'Stepper', values: { mode: 'stepper' } }, { title: 'Range', values: { mode: 'range' } }],
    mount: function (host, values, ctx) {
      const I = ctx.E.inputs_filters, doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
      host.appendChild(box);
      const range = values.mode === 'range';
      const w = new I.WhatIf(box, { mode: values.mode, label: range ? 'Shock range' : 'Parallel shock', min: -100, max: 100, step: 5, value: range ? [-25, 25] : 25, debounce: 250,
        format: (v) => (v > 0 ? '+' : '') + v + ' bp', call: (v) => new Promise((ok) => setTimeout(() => ok(Array.isArray(v) ? v[1] - v[0] : v), 150)),
        describe: (r) => 'VaR 99% 1d at this shock: ' + (12 + Math.abs(r) * 0.05).toFixed(1) + 'm (the gallery\'s stand-in server)' });
      ['input', 'change', 'result'].forEach((n) => w.on(n, (d) => ctx.log(n, JSON.stringify(d.value))));
      return { target: box, element: box, ready: Promise.resolve(), destroy: () => { w.destroy(); box.remove(); } };
    },
    code: () => ({ js: "new Drishti.elements.inputs_filters.WhatIf(host, {\n  mode: 'slider', label: 'Parallel shock', min: -100, max: 100, step: 5, value: 25,\n  format: (v) => v + ' bp',\n  call: (v) => fetch('/api/var?shock=' + v).then((r) => r.json()),\n  describe: (r) => 'VaR: ' + r.var\n});", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'query-builder', library: 'drishti-inputs-filters', title: 'Query builder', about: 'drishti_query-builder.js', types: ['QueryBuilderOptions', 'QueryField', 'QueryCondition'],
    summary: 'Conditions as chips joined by AND: pick a field, an operator and a value (Enter adds), remove with x or Backspace in the empty value. The same query is text that can be typed or pasted.',
    values: {}, examples: [{ title: 'Desk and VaR', values: {} }],
    mount: function (host, values, ctx) {
      const I = ctx.E.inputs_filters, doc = host.ownerDocument, box = ctx.h(doc, 'div', { cls: 'gx-fn' });
      host.appendChild(box);
      const q = new I.QueryBuilder(box, { label: 'Filter trades', fields: [{ id: 'desk', label: 'Desk', type: 'enum', values: ['Rates', 'Credit', 'FX'] }, { id: 'var', label: 'VaR', type: 'number' }, { id: 'name', label: 'Name' }],
        value: [{ field: 'desk', op: 'in', value: ['Rates', 'FX'] }, { field: 'var', op: 'ge', value: 100 }] });
      q.on('change', (d) => ctx.log('change', d.text));
      return { target: box, element: box, ready: Promise.resolve(), destroy: () => { q.destroy(); box.remove(); } };
    },
    code: () => ({ js: "const q = new Drishti.elements.inputs_filters.QueryBuilder(host, { fields: [{ id: 'desk', type: 'enum' }, { id: 'var', type: 'number' }] });\nq.on('change', ({ value, text }) => grid.setFilterModel(toFilter(value)));\nq.setValue('desk = Rates AND var > 100');", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'map-world-regions', library: 'drishti-maps', title: 'Map: world regions', about: 'drishti_chart-regions.js', types: [],
    summary: 'The world by continent, then a continent\'s sub-regions, then a sub-region\'s countries, then a country\'s first-level regions: double-click (or the Drill button) to go down, the breadcrumb to go up. One grouping (world-regions.yaml) is read by the map and by the server, so a figure by region is the server\'s; the map only draws it. The Data table is the alternative.',
    values: {}, examples: [{ title: 'Exposure by continent', values: {} }],
    mount: function (host, values, ctx) {
      const C = Object.assign({}, ctx.E.chart_core, ctx.E.maps), R = C.WORLD_REGIONS, doc = host.ownerDocument;
      const val = (code) => { let h = 7; for (let i = 0; i < code.length; i++) { h = (h * 31 + code.charCodeAt(i)) % 997; } return 100 + h; };
      const rowsFor = (level) => {
        if (level === 'continents') { return Object.keys(R.continents).map((code) => ({ code, ead: R.subregions && Object.keys(R.subregions).filter((s) => R.subregions[s].continent === code).reduce((n, s) => n + R.subregions[s].countries.length * val(s), 0) })); }
        if (/^CT-/.test(level)) { return Object.keys(R.subregions).filter((s) => R.subregions[s].continent === level).map((code) => ({ code, ead: R.subregions[code].countries.length * val(code) })); }
        if (/^SR-/.test(level)) { return R.subregions[level].countries.map((code) => ({ code, ead: val(code) * 3 })); }
        return [];
      };
      const el = doc.createElement('drishti-chart');
      host.appendChild(el);
      el.spec = { kind: 'map', title: 'Exposure (EAD) by region', level: 'continents', data: { rows: rowsFor('continents') }, place: 'code', id: 'code',
        metrics: [{ field: 'ead', title: 'Exposure (EAD)', format: 'money' }], scale: { type: 'quantile', classes: 4 }, drill: 'regions', disclaimer: true };
      el.options = { mapsBase: ctx.mapsBase, placeData: (level) => Promise.resolve(rowsFor(level)), height: 440 };
      return { target: el, element: el, ready: Promise.resolve(), destroy: () => { if (el.chart) { el.chart.destroy(); } el.remove(); } };
    },
    code: () => ({ js: "import { Chart } from '/elements/drishti-chart-core/src/drishti_index.js';   // the library (new Chart(el, spec)); it registers <drishti-chart> too\nconst chart = document.getElementById('chart');\nconst spec = { kind: 'map', level: 'continents', place: 'code', data: { rows: byContinent },   // rows from the server, grouped by the same world-regions.yaml\n  metrics: [{ field: 'ead', format: 'money' }] };\nchart.spec = spec;\nchart.options = { placeData: (level) => fetch('/api/exposure?by=' + level).then((r) => r.json()) };", element: '<drishti-chart id="chart"></drishti-chart>' })
  }));
  demos.push(fn({
    id: 'app-shell', title: 'Application shell, command line and keys', about: 'drishti_app-shell.js', types: ['ShellOptions', 'ShellBarItem', 'Mnemonic', 'KeyBinding'],
    summary: 'The frame of a screen from options: a skip link, the top bar (brand, command line with the host\'s mnemonics, as-of slot, icon row with counts), a sub-bar of facts and actions, link tabs, a footer and notifications. The page\'s state travels in one query parameter. Keys come from one registry: a second claim of a chord in the same scope throws, naming both ids. Try: type VAR rates, press Tab, press Enter; press ? with the focus outside a field.',
    extra: [{ name: 'tab', control: { kind: 'select', values: ['summary', 'risk', 'limits'] }, desc: 'The current tab (aria-current).' }, { name: 'alerts', control: { kind: 'number' }, desc: 'The count beside the Alerts icon.' }],
    values: { tab: 'risk', alerts: 3 },
    examples: [{ title: 'Risk tab, 3 alerts', values: {} }, { title: 'No alerts', values: { alerts: 0, tab: 'summary' } }],
    mount: function (host, values, ctx) {
      const C = Object.assign({}, ctx.E.kernel, ctx.E.values, ctx.E.visual, ctx.E.keys, ctx.E.app), doc = host.ownerDocument;
      const keys = C.createKeys();
      const shell = C.appShell(doc, { brand: { text: 'Example', href: '#' },
        commandLine: { mnemonics: [{ word: 'VAR', arg: 'desk', title: 'Open the VaR of a desk', go: (a) => { shell.notify({ text: 'Opening the VaR of ' + (a || 'all desks'), tone: 'good' }); } },
          { word: 'HOME', title: 'Go home', go: () => ctx.log('go', 'home') }] },
        asOf: { kind: 'date', min: '2026-11-23', max: '2026-11-27' },
        bar: [{ id: 'alerts', label: 'Alerts', icon: '●', count: Number(values.alerts) || 0, tone: 'bad', run: () => ctx.log('bar', 'alerts') }, { id: 'help', label: 'Help', icon: '?', run: () => ctx.log('bar', 'help') }],
        subBar: { title: 'Rates desk', facts: [{ label: 'Trades', value: '1,204' }, { label: 'Status', value: 'Late', tone: 'warn' }], actions: [{ id: 'export', label: 'Export', run: () => shell.notify({ text: 'Exported' }) }] },
        tabs: [{ id: 'summary', label: 'Summary', href: '#summary' }, { id: 'risk', label: 'Risk', href: '#risk' }, { id: 'limits', label: 'Limits', href: '#limits' }], current: values.tab,
        footer: { text: 'Example 2026', items: [{ text: 'Privacy', href: '#privacy' }] }, main: Object.assign(doc.createElement('p'), { textContent: 'The page goes here.' }) });
      shell.on('tab', (e) => { shell.setCurrent(e.id); shell.setState({ tab: e.id }); ctx.log('tab', e.id); });
      shell.asOf.bindKeys(keys, { scope: 'global' });
      keys.register({ id: 'cmd.focus', keys: ['/'], group: 'Go', description: 'Focus the command line', run: (e) => { e.preventDefault(); shell.commandLine.focus(); } });
      const off = keys.install(doc);
      host.appendChild(shell.el);
      return { target: shell.el, element: shell.el, ready: Promise.resolve(), destroy: () => { off(); keys.dispose(); shell.destroy(); } };
    },
    code: () => ({ js: "const core = Object.assign({}, Drishti.elements.values, Drishti.elements.visual, Drishti.elements.keys, Drishti.elements.app);\nconst keys = core.createKeys();\nconst shell = core.appShell(document, {\n  brand: { text: 'Example', href: '/' },\n  commandLine: { mnemonics: [{ word: 'VAR', arg: 'desk', title: 'Open the VaR of a desk', go: (desk) => open(desk) }] },\n  asOf: { kind: 'date', min: '2026-11-23', max: '2026-11-27' },\n  bar: [{ id: 'alerts', label: 'Alerts', icon: '\\u25CF', count: 3 }],\n  tabs: [{ id: 'risk', label: 'Risk', href: '/risk' }], current: 'risk',\n  route: core.routeState(window)            // the page's state in one query parameter\n});\nkeys.register({ id: 'cmd.focus', keys: ['/'], description: 'Focus the command line', run: () => shell.commandLine.focus() });\nkeys.install(document);   // a second claim of a chord in one scope throws, naming both ids\nhost.appendChild(shell.el);", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'as-of', title: 'As-of control', about: 'drishti_asof.js', aboutWith: ['drishti_asof-model.js'], types: ['AsOfOptions'],
    summary: 'One as-of value ("live" or {date, instant, position}) and one control: a Live toggle, a field, a slider with markers, step buttons and keys, Play. Every change is one bus event, asof.changed, with actionsDisabled true for a past view; the host names the headers a call sends.',
    extra: [{ name: 'kind', control: { kind: 'select', values: ['date', 'instant', 'position'] }, desc: 'What the control moves.' }],
    values: { kind: 'date' },
    examples: [{ title: 'Business dates', values: {} }, { title: 'Instants by the hour', values: { kind: 'instant' } }, { title: 'Host positions', values: { kind: 'position' } }],
    mount: function (host, values, ctx) {
      const C = Object.assign({}, ctx.E.kernel, ctx.E.values, ctx.E.visual, ctx.E.keys, ctx.E.app), doc = host.ownerDocument, bus = C.createBus();
      const o = values.kind === 'instant' ? { kind: 'instant', min: '2026-11-27T08:00:00Z', max: '2026-11-27T17:00:00Z', step: 'hour' }
        : values.kind === 'position' ? { kind: 'position', positions: [{ id: 'p1', label: 'Open' }, { id: 'p2', label: 'Noon' }, { id: 'p3', label: 'Close' }] }
          : { kind: 'date', min: '2026-11-23', max: '2026-11-27', markers: [{ at: '2026-11-25', label: 'Month end' }] };
      const asOf = C.asOfControl(doc, Object.assign({ bus: bus }, o));
      const out = doc.createElement('p');
      bus.on(C.ASOF_TOPIC, (p) => { out.textContent = C.asOfLabel(p.value) + (p.actionsDisabled ? ' (read only)' : ''); ctx.log('asof.changed', JSON.stringify(p.value)); });
      host.appendChild(asOf.el); host.appendChild(out);
      return { target: asOf.el, element: asOf.el, ready: Promise.resolve(), destroy: () => { asOf.destroy(); out.remove(); } };
    },
    code: () => ({ js: "const core = Object.assign({}, Drishti.elements.values, Drishti.elements.visual, Drishti.elements.keys, Drishti.elements.app);\nconst asOf = core.asOfControl(document, { kind: 'date', min: '2026-11-23', max: '2026-11-27' });\ncore.bus.on('asof.changed', (p) => {\n  reload(p.value);                   // 'live' or { date }\n  setWritesDisabled(p.actionsDisabled);\n});\nconst api = new core.ApiClient({ asOf: () => asOf.get(), asOfHeaders: (v) => core.asOfHeaders(v, { date: 'X-As-Of' }) });\nhost.appendChild(asOf.el);", element: '<!-- any host element -->' })
  }));

  demos.push(fn({
    id: 'figure', title: 'Figure tile', about: 'drishti_figure.js', types: ['FigureOptions', 'FigureDelta'],
    summary: 'A KPI tile: label, value, a delta told in an arrow and in words as well as a colour, and optionally a sparkline, a meter against a limit or a visual the host draws. A restricted value is the one chip.',
    extra: [{ name: 'restricted', control: { kind: 'switch' }, desc: 'The value is restricted.' }, { name: 'down', control: { kind: 'switch' }, desc: 'The change is down (good when down, as for a risk figure).' }],
    values: { restricted: false, down: true },
    examples: [{ title: 'A risk figure that fell', values: {} }, { title: 'Restricted', values: { restricted: true } }],
    mount: function (host, values, ctx) {
      const C = Object.assign({}, ctx.E.kernel, ctx.E.values, ctx.E.visual, ctx.E.keys, ctx.E.app), doc = host.ownerDocument;
      C.registerMaskReasons({ desk: 'your desk may not see this' });
      const el = C.figure(doc, { label: 'VaR 99% 1d', value: values.restricted ? C.restrictedValue('desk') : '82.4', unit: 'USD m',
        delta: { value: values.down ? -2.1 : 2.1, text: values.down ? '-2.1' : '+2.1', label: 'prior day', goodWhen: 'down' }, spark: [90, 88, 91, 87, 84, 82], meter: { value: 82, limit: 100 },
        notices: [{ id: 'asof', text: 'As of 10:04' }] });
      host.appendChild(el);
      return done(el);
    },
    code: () => ({ js: "const core = Object.assign({}, Drishti.elements.values, Drishti.elements.visual, Drishti.elements.keys, Drishti.elements.app);\nhost.appendChild(core.figure(document, {\n  label: 'VaR 99% 1d', value: '82.4', unit: 'USD m',\n  delta: { value: -2.1, label: 'prior day', goodWhen: 'down' },\n  spark: [90, 88, 91, 87, 84, 82], meter: { value: 82, limit: 100 }\n}));", element: '<!-- any host element -->' })
  }));
}(typeof window !== 'undefined' ? window : null));

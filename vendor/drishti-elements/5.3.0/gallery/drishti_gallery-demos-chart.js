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
/* The gallery's demos of drishti-chart (every kind, the studio, the maps in both modes, linked selection with a grid, live updates, the
   Vega-Lite translator). Each spec is the chart harness's sample of its kind over the same synthetic
   series (drishti_gallery-data.js); the options panel is made from ChartOptions' JSDoc. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const CHART_SCALARS = ['mode', 'density', 'mapMode', 'height', 'asOf', 'mapsBase'];

  function typed(values, names) {
    const o = {};
    names.forEach((n) => { if (values[n] !== undefined && values[n] !== '') { o[n] = values[n]; } });
    return o;
  }

  /** The hooks every chart gets from the gallery: Explain from the stand-in server, downloads kept, a country's rows. */
  function hooks(ctx) {
    return ctx.memo('chart-hooks', () => {
      const maps = ctx.E.chart_maps.geoLoader(ctx.mapsBase);
      return { explain: ctx.data.chartExplain(ctx.E.chart_core.formatterFor('money')), placeData: ctx.data.placeData(maps), samples: null };
    });
  }

  function chartBuild(spec, values, ctx, more) {
    const k = hooks(ctx), S = ctx.data.chart();
    const o = Object.assign({ explain: k.explain, download: ctx.download, mapsBase: ctx.mapsBase }, typed(values, CHART_SCALARS.filter((n) => n !== 'mode' && n !== 'density' && n !== 'mapMode')), more);
    const names = new Map([[k.explain, 'explain'], [ctx.download, 'download'], [k.placeData, 'placeData'], [S.backtest, 'rows'], [S.trades, 'rows'], [S.deskVar, 'rows'],
      [S.deskRegion, 'rows'], [S.scenarios, 'rows'], [S.exposure, 'rows'], [S.dv01, 'rows'], [S.flows, 'rows'], [S.prices, 'rows'], [S.varSteps, 'rows'], [ctx.data.world, 'rows']]);
    if (more && more.samples) { names.set(more.samples, 'samples'); }
    if (spec.data && spec.data.rows && !names.has(spec.data.rows)) { names.set(spec.data.rows, 'rows'); }
    return { tag: 'drishti-chart', ctor: 'Chart', library: 'drishti-chart-core',
      attrs: { mode: values.mode, density: values.density, 'map-mode': values.mapMode }, spec: spec, options: o, jsOptions: typed(values, ['mode', 'density', 'mapMode']),
      names: names, given: Array.from(new Set(names.values())) };
  }

  function mountElement(host, b) {
    const el = host.ownerDocument.createElement(b.tag);
    Object.keys(b.attrs || {}).forEach((k) => { if (b.attrs[k] !== undefined && b.attrs[k] !== null && b.attrs[k] !== '') { el.setAttribute(k, String(b.attrs[k])); } });
    host.appendChild(el);
    el.options = b.options;
    el.spec = b.spec;
    return { target: el, element: el, ready: el.chart ? el.chart.ready : Promise.resolve(), destroy: () => el.remove() };
  }

  function chartDemo(spec) {
    return Object.assign({
      library: 'drishti-chart-core', kind: 'element', about: 'drishti_chart-view.js', types: ['ChartOptions'], events: ['CHART_EVENTS'], keys: ['drishti_chart-view.js'],
      mount: function (host, values, ctx) { return mountElement(host, this.build(values, ctx)); }
    }, spec);
  }


  /* Every chart's spec is written inline; only the rows come from the samples (in your page, your rows). */
  const ex = (id, title, words, spec, more) => Object.assign({ id, title, words, height: 340, element: { tag: 'drishti-chart', attrs: { density: 'compact' }, props: { spec } } }, more || {});
  const rows = (name) => ({ $data: name });
  const TENORS = ['3M', '6M', '1Y', '2Y', '5Y', '10Y', '30Y'];
  const seeded = (seed) => { let x = seed; return () => { x = (x * 16807) % 2147483647; return (x - 1) / 2147483646; }; };
  function makeMore() {
    const rnd = seeded(11), desks = ['Rates', 'FX', 'Credit', 'Equity', 'Commodities', 'Funding'], days = [];
    for (let d = 1; d <= 30; d++) { days.push(String(d).padStart(2, '0')); }
    const usage = [], status = [];
    desks.forEach((desk, i) => days.forEach((day) => {
      const u = Math.max(0, Math.min(1.2, 0.35 + 0.1 * i + (rnd() - 0.5) * 0.6));
      usage.push({ id: desk + day, DESK: desk, DAY: day, USED: Math.round(u * 100) / 100 });
      status.push({ id: desk + day, DESK: desk, DAY: day, STATUS: u > 1 ? 'breach' : u > 0.85 ? 'warning' : 'within' });
    }));
    const sessions = [{ name: 'Asia', from: 0, to: 480 }, { name: 'Europe', from: 480, to: 960 }, { name: 'Americas', from: 960, to: 1440 }];
    const ticks = [];
    for (let i = 0; i < 700; i++) { const m = Math.floor(rnd() * 1440); ticks.push({ id: 'T' + i, MINUTE: m, MOVE: Math.round(Math.abs((rnd() + rnd() + rnd() - 1.5) * 4) * (m % 480 < 30 ? 2.2 : 1) * 100) / 100, PAIR: ['EURUSD', 'USDJPY', 'GBPUSD', 'AUDUSD'][i % 4] }); }
    const clusters = [[-2, -1], [2, 1.5], [0, 3]], points = [];
    for (let i = 0; i < 360; i++) { const c = clusters[i % 3]; points.push({ ID: 'C' + i, X: Math.round((c[0] + (rnd() - 0.5) * 2) * 100) / 100, Y: Math.round((c[1] + (rnd() - 0.5) * 2) * 100) / 100, GROUP: 'G' + (i % 3 + 1), SCORE: Math.round(rnd() * 100) }); }
    const steps = [], field = [];
    for (let q = 1; q <= 6; q++) { for (let i = 0; i < 60; i++) { const t = q / 6; steps.push({ ID: 'S' + q + '-' + i, STEP: q, X: Math.round(((rnd() - 0.5) * 6 * (1 - t) + 2 * t) * 100) / 100, Y: Math.round(((rnd() - 0.5) * 6 * (1 - t) + 1.5 * t) * 100) / 100, SCORE: Math.round((0.5 + 2.5 * t + rnd()) * 100) / 100 }); } }
    for (let x = -3; x <= 3; x += 0.5) { for (let y = -3; y <= 3; y += 0.5) { field.push({ x: x, y: y, value: Math.round((3 * Math.exp(-((x - 2) ** 2 + (y - 1.5) ** 2) / 3) + Math.exp(-((x + 1.5) ** 2 + (y + 1.5) ** 2) / 1.5)) * 100) / 100 }); } }
    const events = [];
    for (let i = 0; i < 24; i++) { events.push({ ID: 'E' + i, AT: Math.floor(rnd() * 360) + 1, COUNT: 1 + Math.floor(rnd() * 9), EFFECT: Math.round((rnd() * 2 - 1) * 100) / 100 }); }
    const path = [];
    for (let i = 0; i < 160; i++) { const a = i / 8; path.push({ STEP: i + 1, X: Math.round(Math.cos(a) * (10 + i / 20) * 100) / 100, Y: Math.round(Math.sin(a) * (10 + i / 20) * 100) / 100, Z: Math.round((i / 4 + Math.sin(a * 3) * 2) * 100) / 100, LOAD: Math.round(Math.sin(i / 15) * 100) / 100 }); }
    return { usage, status, desks, days, sessions, ticks, points, steps, field, events, path };
  }
  let madeMore = null;
  const more = () => madeMore || (madeMore = makeMore());
  function calendarRows() {
    const rows = [];
    const d = new Date(Date.UTC(2026, 0, 2));
    let i = 7;
    while (d.getUTCFullYear() === 2026) {
      if (d.getUTCDay() !== 0 && d.getUTCDay() !== 6) { i = (i * 16807) % 2147483647; rows.push({ day: d.toISOString().slice(0, 10), breaches: i % 7 === 0 ? (i % 3) + 1 : 0 }); }
      d.setUTCDate(d.getUTCDate() + 1);
    }
    return rows;
  }

  [['desk-usage', 'usage', 'limit used by desk and day (your rows)'], ['desk-status', 'status', 'the status of each desk and day (your rows)'], ['fx-ticks', 'ticks', 'FX moves through a day (your rows)'],
    ['client-points', 'points', 'clients placed in a plane, three groups (your rows)'], ['search-steps', 'steps', 'six steps of a search (your rows)'], ['score-field', 'field', 'a score over a grid of the plane (your surface)'],
    ['year-events', 'events', 'events along a year with their effect (your events)'], ['space-path', 'path', 'a path through space with a load (your points)']].forEach((d) => {
    GAL.dataset(d[0], { words: d[2] + ', synthetic', make: () => more()[d[1]] });
  });
  GAL.dataset('limit-breaches', { as: 'breaches', words: 'breaches per business day of 2026, synthetic (your rows)', make: () => calendarRows() });
  GAL.dataset('desk-var-bounds', { as: 'bounds', words: 'VaR by desk with an upper bound per row, synthetic (your rows)', make: (G) => G.data.chart().deskVar.map((r) => Object.assign({}, r, { upper: Math.round(r.today * 1.28) })) });

  const base = { library: 'drishti-chart-core', about: 'drishti_chart-view.js', types: ['ChartOptions'], events: ['CHART_EVENTS'], keys: ['drishti_chart-view.js'] };
  const chartDemoOf = (id, title, summary, examples, over) => Object.assign({}, base, { id, title, summary, examples }, over || {});

  demos.push(chartDemoOf('chart', 'Chart', 'One spec over the vendored ECharts: every general kind, crosshair tooltips, legend toggles, drag to zoom, Explain on any mark, the data table, export and live updates.', [
    ex('chart-bar', 'Bars, grouped', 'series lists the columns drawn side by side.', { kind: 'bar', title: 'VaR by desk, today and yesterday', id: 'id', data: { rows: rows('chart-desk-var') }, x: 'desk', y: { format: 'money' },
      series: [{ field: 'today', name: 'Today' }, { field: 'yesterday', name: 'Yesterday', tone: 'muted' }] }),
    ex('chart-line', 'A line with exceptions and zoom', 'marks flags the points that match a rule; zoom sets the window shown.', { kind: 'line', title: 'Daily P&L against VaR', id: 'date', data: { rows: rows('chart-backtest') }, x: { field: 'date', type: 'time' }, y: { format: 'money' },
      series: [{ field: 'hypothetical', name: 'Hypothetical P&L' }, { field: 'actual', name: 'Actual P&L' }, { field: 'var99', name: 'VaR 99%', negate: true, style: 'dashed', tone: 'bad' }],
      marks: [{ when: 'hypothetical < -var99', as: 'point', tone: 'bad', name: 'Exception' }], zoom: { window: [150, 250] } }),
    ex('chart-area', 'A stacked area', 'series: { by } makes one series per value of a column.', { kind: 'area', title: 'VaR by region, stacked', data: { rows: rows('chart-desk-region') }, x: 'desk', y: { field: 'var', format: 'money' }, series: { by: 'region' }, stack: true }),
    ex('chart-bounds', 'Bars with an upper bound', 'The bound is the row\'s own: one-sided, never summed.', { kind: 'bar', title: 'VaR by desk with its upper bound', id: 'id', x: 'desk', y: { format: 'money' }, data: { rows: rows('desk-var-bounds') },
      series: [{ field: 'today', name: 'VaR today', interval: { high: 'upper', label: 'at most' } }] }),
    ex('chart-percent', 'Stacked to 100%', 'stack: "percent" shows shares.', { kind: 'bar', title: 'VaR by desk and region', data: { rows: rows('chart-desk-region') }, x: 'desk', y: { field: 'var', format: 'money' }, series: { by: 'region' }, stack: 'percent' }),
    ex('chart-ranked', 'Horizontal bars, largest first', 'orient and sort, with a label on each bar.', { kind: 'bar', title: 'VaR today, largest first', data: { rows: rows('chart-desk-var') }, x: 'desk', y: { field: 'today', format: 'money' }, orient: 'horizontal', sort: 'value desc', labels: true, legend: 'none' }),
    ex('chart-scatter', 'A scatter', 'colour splits the points by a column.', { kind: 'scatter', title: 'Trades: MTM against VaR', id: 'ID', data: { rows: rows('chart-trades') }, x: { field: 'VAR', format: 'money', title: 'VaR' }, y: { field: 'MTM', format: 'money', title: 'MTM' }, colour: 'DESK' }),
    ex('chart-bubble', 'Bubbles', 'size names the column that sizes the point.', { kind: 'bubble', title: 'Trades sized by notional', id: 'ID', data: { rows: rows('chart-trades') }, x: { field: 'VAR', format: 'money' }, y: { field: 'MTM', format: 'money' }, size: 'NOTIONAL', colour: 'REGION' }),
    ex('chart-pie', 'A pie', 'category and value name the slices.', { kind: 'pie', title: 'VaR by desk', data: { rows: rows('chart-desk-var') }, category: 'desk', value: { field: 'today', format: 'money' } }),
    ex('chart-donut', 'A donut', 'The same shape with a hole.', { kind: 'donut', title: 'Notional by region', data: { rows: rows('chart-trades') }, category: 'REGION', value: { field: 'NOTIONAL', format: 'money' } }),
    ex('chart-heatmap', 'A diverging heatmap', 'scale: { type: "diverging", mid } colours both sides of the middle.', { kind: 'heatmap', title: 'DV01 by desk and tenor', data: { rows: rows('chart-dv01') }, x: { field: 'tenor', order: TENORS }, y: 'desk', value: { field: 'dv01', format: 'money' }, scale: { type: 'diverging', mid: 0 } }),
    ex('chart-waterfall', 'A waterfall', 'Each step moves the running figure.', { kind: 'waterfall', title: 'P&L attribution', data: { rows: [{ step: 'Opening', v: 4e6 }, { step: 'Carry', v: 0.8e6 }, { step: 'Rates', v: -1.6e6 }, { step: 'FX', v: 0.5e6 }, { step: 'Credit', v: -0.3e6 }, { step: 'Closing', v: 3.4e6 }] },
      category: 'step', value: { field: 'v', format: 'money' } }),
    ex('chart-histogram', 'A histogram with a marker', 'bins sets how many; annotations draw a line.', { kind: 'histogram', title: 'Trade MTM', data: { rows: rows('chart-trades') }, value: { field: 'MTM', format: 'money' }, bins: 18, annotations: [{ type: 'line', axis: 'x', value: 0, label: 'zero', tone: 'muted' }] }),
    ex('chart-boxplot', 'Box plots', 'One box per category.', { kind: 'boxplot', title: 'Trade MTM by desk', data: { rows: rows('chart-trades') }, category: 'DESK', value: { field: 'MTM', format: 'money' } }),
    ex('chart-radar', 'A radar', 'axes and series name the columns of the profile.', { kind: 'radar', title: 'VaR profile by risk class', axes: { field: 'cls' }, value: { field: 'var' }, series: { by: 'desk' },
      data: { rows: [{ desk: 'Rates', cls: 'Rates', var: 21 }, { desk: 'Rates', cls: 'Credit', var: 14 }, { desk: 'Rates', cls: 'FX', var: 9 }, { desk: 'Rates', cls: 'Equity', var: 6 }, { desk: 'Credit', cls: 'Rates', var: 8 }, { desk: 'Credit', cls: 'Credit', var: 25 }, { desk: 'Credit', cls: 'FX', var: 11 }, { desk: 'Credit', cls: 'Equity', var: 7 }] } }),
    ex('chart-violin', 'A violin', 'The shape of a distribution per category.', { kind: 'violin', title: 'Trade MTM distribution by desk', category: { field: 'DESK' }, value: { field: 'MTM', format: 'compact' }, data: { rows: rows('chart-trades') } }),
    ex('chart-ridgeline', 'A ridgeline', 'The same distributions stacked.', { kind: 'ridgeline', title: 'Trade MTM by desk', category: { field: 'DESK' }, value: { field: 'MTM', format: 'compact' }, data: { rows: rows('chart-trades') } }),
    ex('chart-curve', 'A curve on a tenor axis', 'The tenors are placed by their length, whatever order the rows come in.', { kind: 'curve', title: 'USD curve, today and a month ago', x: { field: 'tenor' }, y: { field: 'rate', format: 'pct2' }, series: { by: 'date' },
      data: { rows: [{ date: 'today', tenor: '3M', rate: 0.036 }, { date: 'today', tenor: '1Y', rate: 0.0389 }, { date: 'today', tenor: '2Y', rate: 0.041 }, { date: 'today', tenor: '10Y', rate: 0.047 }, { date: 'a month ago', tenor: '3M', rate: 0.0328 }, { date: 'a month ago', tenor: '1Y', rate: 0.0353 }, { date: 'a month ago', tenor: '2Y', rate: 0.0372 }, { date: 'a month ago', tenor: '10Y', rate: 0.0425 }] } }),
    ex('chart-candlestick', 'Candlesticks', 'open, high, low and close name the columns.', { kind: 'candlestick', title: 'Index, 60 days', data: { rows: rows('chart-prices') }, x: 'date', open: 'open', close: 'close', low: 'low', high: 'high', y: { format: 'price2' } })
  ]));

  demos.push(chartDemoOf('studio', 'Studio mode', 'mode="studio" adds the choosing of the kind and the fields over the chart.', [
    { id: 'chart-studio', title: 'Choose the chart yourself', words: 'The ready event hands you the chart.', height: 460, data: ['chart-trades'],
      element: { tag: 'drishti-chart', attrs: { mode: 'studio', density: 'compact' }, on: { ready: function () { console.log('ready'); } },
        props: { spec: { kind: 'bar', title: 'Net MTM by desk', data: { rows: rows('chart-trades') }, x: 'DESK', y: 'MTM' } } } }
  ], { about: 'drishti_chart-view.js', events: [] }));

  demos.push(chartDemoOf('linked', 'Linked selection', 'A grid and a chart that share a selection through a bus channel: click marks and the grid selects the rows; select rows and the chart outlines them.', [
    ex('chart-linked-grid', 'A grid and a scatter', 'Give both the same channel.', { kind: 'scatter', title: 'Trades: MTM against VaR', id: 'ID', data: { rows: rows('chart-trades') }, x: { field: 'VAR', format: 'money' }, y: { field: 'MTM', format: 'money' }, colour: 'DESK' }, {
      height: 700, data: ['chart-trades'], element: { tag: 'drishti-chart', attrs: { density: 'compact' }, props: { options: { link: { channel: 'gallery-trades' } }, spec: { kind: 'scatter', title: 'Trades: MTM against VaR', id: 'ID', data: { rows: rows('chart-trades') }, x: { field: 'VAR', format: 'money' }, y: { field: 'MTM', format: 'money' }, colour: 'DESK' } } },
      after: (el, data) => {
        const grid = el.parentNode.appendChild(document.createElement('drishti-grid'));
        grid.setAttribute('density', 'compact');
        Drishti.elements.load('drishti-grid-view').then(() => {
          grid.options = { columns: [{ field: 'ID', header: 'Trade' }, { field: 'DESK', header: 'Desk' }, { field: 'MTM', header: 'MTM', type: 'number', format: 'compact' }], rows: data.book.slice(), getRowId: (r) => r.ID, rowSelection: 'multiple', title: 'Trades' };
          Drishti.elements.chart_core.linkGrid(grid.grid, { channel: 'gallery-trades' });
        });
      } })
  ], { about: 'drishti_link.js', events: [] }));

  demos.push(chartDemoOf('chart-live', 'Live chart', 'apply({add, update, remove}) changes rows by id and draws once per throttle window.', [
    ex('chart-live-bars', 'A desk moves each tick', 'update changes a row by its id.', { kind: 'bar', title: 'VaR by desk, live', id: 'id', data: { rows: rows('chart-desk-var') }, x: 'desk', y: { format: 'money' }, series: [{ field: 'today', name: 'Today' }], live: { throttleMs: 200 } }, {
      after: (el) => {
        let n = 0;
        const timer = setInterval(() => {
          if (!el.isConnected) { clearInterval(timer); return; }
          if (el.chart) { n += 1; el.chart.apply({ update: [{ id: 'Rates', today: 9000000 + (n % 5) * 400000 }] }); }
        }, 700);
      } })
  ]));

  demos.push(chartDemoOf('calendar', 'Calendar heatmap', 'A figure per business date on a month grid. A day with no row is hollow, so a day without business never reads as zero.', [
    ex('chart-calendar', 'Limit breaches per day', 'x names the date column.', { kind: 'calendar', title: 'Limit breaches per day', x: { field: 'day' }, value: { field: 'breaches', title: 'Breaches' }, data: { rows: rows('limit-breaches') } }, { height: 240 })
  ]));

  demos.push(chartDemoOf('vega-lite', 'Vega-Lite translated', 'fromVegaLite(vl, {rows}) gives a chart spec and names what it could not translate.', [
    { id: 'chart-vega-translated', title: 'A bar with a colour condition', words: 'Translate once, then set the spec.', height: 340, data: ['chart-trades'],
      element: { tag: 'drishti-chart', attrs: { density: 'compact' }, props: {} },
      after: (el, data) => {
        const out = Drishti.elements.chart_vega.fromVegaLite({ mark: { type: 'bar' }, encoding: { x: { field: 'DESK', type: 'nominal' }, y: { field: 'MTM', type: 'quantitative', title: 'Net MTM' },
          color: { condition: { test: 'datum.MTM < 0', value: '#b3261e' }, value: '#4f7cff' } } }, { rows: data.book });
        el.spec = out.spec;
      } }
  ], { about: 'drishti_chart-vega.js' }));

  const kindDemo = (id, title, about, summary, types, examples) => chartDemoOf(id, title, summary, examples, { about, types: ['ChartOptions'].concat(types) });
  demos.push(kindDemo('chart-tracks', 'Heatmap tracks', 'drishti_chart-tracks.js', 'Strips of cells aligned to a heatmap\'s columns or rows; category cells colour the heatmap by a category.', ['HeatTrack'], [
    ex('chart-heat-tracks', 'Heatmap with tracks', 'tracks name an axis, a title and a value per position.', { kind: 'heatmap', title: 'Limit used by desk and day', id: 'id', data: { rows: rows('desk-usage') }, x: { field: 'DAY', title: 'Day' }, y: 'DESK', value: { field: 'USED', format: 'percent' },
      tracks: [{ axis: 'x', title: 'Month end', values: { 29: 'yes', 30: 'yes' }, tones: { yes: 'warn' } }, { axis: 'y', title: 'Region', values: { Rates: 'EMEA', FX: 'APAC', Credit: 'EMEA', Equity: 'AMER', Commodities: 'AMER', Funding: 'EMEA' } }] }),
    ex('chart-heat-status', 'Category cells', 'value.type "category" colours by the word.', { kind: 'heatmap', title: 'Limit status by desk and day', id: 'id', data: { rows: rows('desk-status') }, x: { field: 'DAY', title: 'Day' }, y: 'DESK', value: { field: 'STATUS', type: 'category', order: ['within', 'warning', 'breach'], tones: { within: 'good', warning: 'warn', breach: 'bad' } }, gap: 0 }),
    ex('chart-heat-overview', 'A wide matrix with its overview', 'zoom.window shows part; the strip shows the whole.', { kind: 'heatmap', title: 'A wide matrix', id: 'id', data: { rows: rows('desk-usage') }, x: { field: 'DAY', title: 'Day' }, y: 'DESK', value: { field: 'USED', format: 'percent' }, zoom: { window: [0, 9] } })
  ]));
  demos.push(kindDemo('chart-matrix', 'Matrix', 'drishti_chart-kinds4.js', 'Category cells in your order of rows and columns, every column kept, tracks over either axis.', [], [
    ex('chart-limit-matrix', 'Limit breaches, desks by day', 'domain keeps the columns that have no breach.', { kind: 'matrix', title: 'Limit breaches', id: 'id', data: { rows: rows('desk-status') }, x: { field: 'DAY', title: 'Day' }, y: { field: 'DESK' }, value: { field: 'STATUS', order: ['within', 'warning', 'breach'], tones: { within: 'good', warning: 'warn', breach: 'bad' } } })
  ]));
  demos.push(kindDemo('chart-segments', 'Segmented scatter and surface', 'drishti_chart-overlays.js', 'A value axis made of named segments with threshold lines, and a surface of values under a scatter.', [], [
    ex('chart-session-segments', 'Moves through the day, by session', 'segments name the parts of the axis; thresholds the lines.', { kind: 'segmented', title: 'FX moves through the day', id: 'id', data: { rows: rows('fx-ticks') }, x: { field: 'MINUTE', title: 'Minute of the day' }, y: { field: 'MOVE', title: 'Move (pips)' },
      segments: [{ name: 'Asia', from: 0, to: 480 }, { name: 'Europe', from: 480, to: 960 }, { name: 'Americas', from: 960, to: 1440 }], thresholds: [{ value: 10, label: 'alert', tone: 'bad' }, { value: 6, label: 'watch', tone: 'warn' }], labelTop: { field: 'PAIR', n: 3 } }),
    ex('chart-score-surface', 'Clients over a score surface', 'surface draws values under the points.', { kind: 'scatter', title: 'Clients over a score surface', id: 'ID', data: { rows: rows('client-points') }, x: { field: 'X', min: -3, max: 3 }, y: { field: 'Y', min: -3, max: 3 }, colour: 'GROUP', surface: { rows: rows('score-field'), cell: [0.5, 0.5] } })
  ]));
  demos.push(kindDemo('chart-brush', 'Rectangle brush', 'drishti_chart-parts.js', 'brush: "rect" on a scatter: a drag selects the points inside and the chart emits brushed.', [], [
    ex('chart-rect-brush', 'Drag a rectangle', 'The selected ids are in the brushed event.', { kind: 'scatter', title: 'Clients: drag to pick a group', id: 'ID', data: { rows: rows('client-points') }, x: 'X', y: 'Y', colour: 'GROUP', brush: 'rect' }, {
      after: (el) => { el.addEventListener('drishti:ready', (event) => { event.detail.chart.on('brushed', (picked) => console.log(picked)); }); } })
  ]));
  demos.push(kindDemo('chart-frames', 'Frames', 'drishti_chart-frames.js', 'frames: {field} steps a field of the rows with a slider and Play; there is no Play when reduced motion is asked for.', ['ChartFrames'], [
    ex('chart-search-frames', 'Six steps of a search', 'Press Play, or move the slider.', { kind: 'scatter', title: 'Six steps of a search', id: 'ID', data: { rows: rows('search-steps') }, x: { field: 'X', min: -3, max: 3 }, y: { field: 'Y', min: -3, max: 3 }, size: 'SCORE', frames: { field: 'STEP', label: 'Step', interval: 900 }, surface: { rows: rows('score-field'), cell: [0.5, 0.5] } })
  ]));
  demos.push(kindDemo('chart-lollipop', 'Lollipop', 'drishti_chart-kinds4.js', 'A stem and a head along one long axis, the head coloured by a category or a number, stretches of the axis as bands.', [], [
    ex('chart-year-events', 'Events along a year', 'bands shade stretches of the axis.', { kind: 'lollipop', title: 'Events along a year', id: 'ID', data: { rows: rows('year-events') }, x: { field: 'AT', title: 'Day of the year' }, y: { field: 'COUNT', title: 'Count' }, length: 366,
      colour: { field: 'EFFECT', scale: 'diverging', title: 'Effect', legend: [{ name: 'hurts', value: -1 }, { name: 'neutral', value: 0 }, { name: 'helps', value: 1 }] }, bands: [{ name: 'Q1 close', from: 80, to: 92 }, { name: 'Q3 close', from: 262, to: 274 }] })
  ]));
  demos.push(kindDemo('chart-trace3d', '3D trace', 'drishti_chart-kinds4.js', 'Points in three dimensions joined in order, coloured by a figure and turned by a drag; flat where WebGL is off.', [], [
    ex('chart-space-path', 'A path through space', 'order names the column that joins the points.', { kind: 'trace3d', title: 'A path coloured by load', id: 'STEP', data: { rows: rows('space-path') }, x: 'X', y: 'Y', z: 'Z', order: 'STEP', colour: { field: 'LOAD', scale: 'diverging', title: 'Load' }, turn: true }, { height: 380 }),
    ex('chart-space-table', 'With a table where WebGL is off', 'fallback: "table".', { kind: 'trace3d', title: 'A path and its table', id: 'STEP', data: { rows: rows('space-path') }, x: 'X', y: 'Y', z: 'Z', order: 'STEP', fallback: 'table' }, { height: 380 })
  ]));

  demos.push({
    id: 'map',
    library: 'drishti-chart-core',
    title: 'Map',
    summary: 'The world to every country\'s first-level regions (Natural Earth, vendored, loaded per country): a choropleth with quantile classes, bubbles, drill by double-click, the breadcrumb back, two modes.',
    about: 'drishti_map-view.js',
    keys: ['drishti_chart-view.js'],
    types: ['ChartOptions'],
    events: ['CHART_EVENTS'],
    examples: [
      {
        id: 'map',
        title: 'The world, ranking ',
        words: 'The world to every country\'s first-level regions (Natural Earth, vendored, loaded per country): a choropleth with quantile classes, bubbles, drill by double-click, the breadcrumb back, two modes.',
        element: {
          tag: 'drishti-chart',
          attrs: { density: 'compact', 'map-mode': 'ranking' },
          props: {
            spec: {
              kind: 'map',
              title: 'Exposure by country of risk',
              data: { rows: { $data: 'world-exposure' } },
              place: 'code',
              id: 'code',
              metrics: [
                { field: 'ead', title: 'Exposure (EAD)', format: 'money' },
                { field: 'pfe', title: 'Peak PFE 95%', format: 'money' },
                { field: 'cpty', title: 'Counterparties', format: 'integer' }
              ],
              scale: { type: 'quantile', classes: 5 },
              drill: 'regions'
            },
            options: {
              explain: { $data: 'chart-explain' },
              download: { $data: 'download' },
              mapsBase: '/vendor/echarts/maps/',
              height: 440,
              placeData: { $data: 'world-place-data' }
            }
          }
        },
        sutra: 'panels:\n  - id: countries\n    kind: map\n    title: Exposure by country of risk\n    region: $.COUNTRY\n    shade: { field: EAD, by: $.COUNTRIES, fmt: compact, label: Exposure }\n# A Sutra panel draws drishti-chart.'
      },
      {
        id: 'map-the-united-states-over-its',
        title: 'The United States over its table ',
        words: 'level: \'USA\' opens the map on the states; map-mode="table" lists the same rows in a table below the map.',
        element: {
          tag: 'drishti-chart',
          attrs: { density: 'compact', 'map-mode': 'table' },
          props: {
            spec: {
              kind: 'map',
              title: 'Exposure by country of risk',
              data: { rows: { $data: 'world-exposure' } },
              place: 'code',
              id: 'code',
              metrics: [
                { field: 'ead', title: 'Exposure (EAD)', format: 'money' },
                { field: 'pfe', title: 'Peak PFE 95%', format: 'money' },
                { field: 'cpty', title: 'Counterparties', format: 'integer' }
              ],
              scale: { type: 'quantile', classes: 5 },
              drill: 'regions',
              level: 'USA'
            },
            options: {
              explain: { $data: 'chart-explain' },
              download: { $data: 'download' },
              mapsBase: '/vendor/echarts/maps/',
              height: 440,
              placeData: { $data: 'world-place-data' }
            }
          }
        },
        sutra: 'panels:\n  - id: countries\n    kind: map\n    title: Exposure by country of risk\n    region: $.COUNTRY\n    shade: { field: EAD, by: $.COUNTRIES, fmt: compact, label: Exposure }\n# A Sutra panel draws drishti-chart.'
      },
      {
        id: 'map-canada-provinces-and-territories',
        title: 'Canada: provinces and territories',
        words: 'level: \'CAN\' opens on the provinces and territories; map-mode="ranking" ranks them beside the map.',
        element: {
          tag: 'drishti-chart',
          attrs: { density: 'compact', 'map-mode': 'ranking' },
          props: {
            spec: {
              kind: 'map',
              title: 'Exposure by country of risk',
              data: { rows: { $data: 'world-exposure' } },
              place: 'code',
              id: 'code',
              metrics: [
                { field: 'ead', title: 'Exposure (EAD)', format: 'money' },
                { field: 'pfe', title: 'Peak PFE 95%', format: 'money' },
                { field: 'cpty', title: 'Counterparties', format: 'integer' }
              ],
              scale: { type: 'quantile', classes: 5 },
              drill: 'regions',
              level: 'CAN'
            },
            options: {
              explain: { $data: 'chart-explain' },
              download: { $data: 'download' },
              mapsBase: '/vendor/echarts/maps/',
              height: 440,
              placeData: { $data: 'world-place-data' }
            }
          }
        },
        sutra: 'panels:\n  - id: countries\n    kind: map\n    title: Exposure by country of risk\n    region: $.COUNTRY\n    shade: { field: EAD, by: $.COUNTRIES, fmt: compact, label: Exposure }\n# A Sutra panel draws drishti-chart.'
      }
    ]
  });

  /* ---------------- a module's own visual types (the custom-visual SDK) ----------------
     The console lists the visuals of the modules hosted now (/api/elements/visuals); the boot script loads each module's library (which
     registers its kinds in drishti-chart's registry) and calls this for each kind: a library entry in the catalogue (once per library)
     and a page for the kind, drawn from the kind's own sample. A module that is off or removed is not listed: its pages are not here. */
  GAL.moduleVisual = function (v, catalogue) {
    const cat = catalogue || GAL.catalogue;
    if (!cat.libraries.some((l) => l.name === v.library)) {
      cat.libraries.push({ name: v.library, title: 'The ' + v.module + " module's library (served while the module is on)",
        requires: ['drishti-kernel', 'drishti-chart-core'], module: v.module, server: 'none', global: 'Drishti.elements.libs[\'' + v.library + '\']',
        bundle: { path: v.script, bytes: 0, lines: 0 }, tests: { node: 0, files: [], browser: [] }, modules: [{ file: v.file, about: v.summary }],
        symbols: [], types: [], constants: {}, changelog: [] });
    }
    if (demos.some((d) => d.id === v.kind)) { return; }
    demos.push(chartDemo({
      id: v.kind, library: v.library, title: v.title, summary: v.summary, about: v.file, moduleVisual: v.module,
      values: { density: 'compact', height: 320 },
      examples: [{ title: v.title, values: {} }],
      build: function (values, ctx) {
        const C = Object.assign({}, ctx.E.chart_core, ctx.E.chart_vega), def = C.kindOf(v.kind), spec = def && def.sample ? def.sample() : { kind: v.kind, data: { rows: [] } };
        return Object.assign(chartBuild(spec, values, ctx), { library: v.library });
      },
      sutra: () => null
    }));
  };
}(typeof window !== 'undefined' ? window : globalThis));

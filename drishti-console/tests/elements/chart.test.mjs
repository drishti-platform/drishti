/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
/* drishti-chart under Node, without a page: the bundle of the chart and the panel charts against the frozen renderer 1.2.0
   (the banking module's risk kinds are its own tests). drishti-chart's
   own tests are in the Drishti Elements project. */
import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import * as C from '../../../vendor/drishti-elements/4.2.0/elements/drishti-chart-panels/src/drishti_index.js';
import * as R from '../../../vendor/drishti-elements/4.2.0/elements/drishti-chart-report/src/drishti_index.js';
import { EventBus } from '../../../vendor/drishti-elements/4.2.0/elements/drishti-kernel/src/drishti_index.js';
import * as fs from 'node:fs';
import { ROOT as ELEMENTS_ROOT } from './pin.mjs';

const require = createRequire(import.meta.url);

test('the bundle: the chart libraries load under Node with the same API', () => {
  const chart = require(`${ELEMENTS_ROOT}/elements/drishti-chart-core/drishti_chart_core.js`);
  assert.equal(chart.library, 'drishti-chart-core');
  assert.equal(typeof chart.Chart, 'function');
  assert.equal(typeof require(`${ELEMENTS_ROOT}/elements/drishti-chart-vega/drishti_chart_vega.js`).fromVegaLite, 'function');
});

// ---- the ViewModel's panel charts (moved from the client renderer 1.2.0): the same series as the frozen builders -------------------
const TOK = { ink: '#111111', muted: '#666666', faint: '#999999', border: '#cccccc', link: '#0b5cad', accent: '#b8860b', neg: '#c0392b', pos: '#1e8449',
  ok: '#27ae60', warn: '#e67e22', bad: '#a93226', surface: '#ffffff', 'bg-2': '#f4f4f4', mono: 'monospace' };
const SIZE = { width: 640, height: 300 };
const showcase = JSON.parse(fs.readFileSync(new URL('../fixtures/view_sutra_all-panels-showcase.json', import.meta.url), 'utf8'));
// the shapes of render_cases.py the showcase lacks
const EXTRA = [
  { kind: 'line', data: { x: ['1M', '3M', '1Y', '5Y'], series: [{ label: 'SOFR', values: [3.9, null, 3.7, 3.6], tone: 'link' }, { label: 'Old', values: [4.0, 3.9, 3.8, 'x'], tone: 'accent' }],
    mark: '5Y', markText: '5Y point 3.60%', unit: '%', step: true, limit: 3.95, limitLabel: 'cap' } },
  { kind: 'surface', data: { x: ['a', 'b'], y: ['r1', 'r2'], z: [[1.0, null], [2.5, 3.0]], min: 1.0, max: 3.0, view: 'heatmap' } },
  { kind: 'scatter', data: { points: [{ x: 1, y: 2, size: 4, xText: '1', yText: '2', group: 'g1', link: { kind: 'book', id: 'B1' } }, { x: 2, y: 1, size: 9, xText: '2', yText: '1', label: 'two', group: 'g2' }],
    groups: ['g1', 'g2'], xLabel: 'X', yLabel: 'Y', sized: true, more: 7 } },
  { kind: 'candlestick', data: { candles: [{ x: '2026-09-01', open: 1, high: 2.5, low: 0.5, close: 2 }, { x: '2026-09-02', open: 2, high: 2, low: 1e-5, close: 1e17 }], volume: false } },
  { kind: 'donut', data: { shape: 'donut', total: '9.0m', bars: [{ label: 'Rates', value: 4.5e6, text: '4.5m' }, { label: 'FX', value: -3e6, text: '−3.0m' }, { label: 'Credit', value: 1.5e6, text: '1.5m' }] } },
  { kind: 'waterfall', data: { unit: 'USD', steps: [1, 2, 3, 4, 5, 6, 7, 8].map((i) => ({ label: 'S' + i, value: i, from: i * (i - 1) / 2, to: i * (i + 1) / 2, text: '+' + i, total: false })) } },
  { kind: 'histogram', data: { bins: [{ from: 0, to: 1, count: 3, label: '0 to 1' }, { from: 1, to: 2, count: 1, label: '1 to 2' }],
    markers: [{ label: 'VaR', value: 0.5, text: '0.5', tone: 'neg' }, { value: 1.5, text: '1.5' }], count: 4, dropped: 2, unit: 'm' } },
  { kind: 'area', data: {} }, { kind: 'waterfall', data: {} }, { kind: 'histogram', data: {} }, { kind: 'scatter', data: {} }, { kind: 'candlestick', data: {} },
  { kind: 'donut', data: {} }, { kind: 'surface', data: {} }];
// a graph panel is drishti-graph's (its own tests: graph.test.mjs, test_elements_graph_browser.py); PanelCharts hands it over
const CHART_KINDS = new Set(['line', 'area', 'waterfall', 'histogram', 'scatter', 'candlestick', 'surface']);
const CASES = showcase.panels.filter((p) => CHART_KINDS.has(p.kind)).map((p) => ({ kind: p.kind, data: p.data })).concat(EXTRA);
const seriesOf = (o) => JSON.parse(JSON.stringify((o.series || []).map((s) => ({ type: s.type, name: s.name == null ? '' : String(s.name), data: s.data || null })),
  (k, v) => (typeof v === 'function' || k === 'bar' ? undefined : v)));   // Elements 3.2 hands a donut's slice its own bar record (the click's evidence): not a point of the series

/** A panel kind's option: the report part's (reportOption of the panel's visual) for the kinds it draws, PanelCharts' own for candlestick and surface. */
const optionOf = (kind, data, view) => {
  if (!C.VIA_REPORT.includes(kind)) { return C.panelOption(kind, data, TOK, SIZE, view); }
  const env = C.panelReportEnv(TOK, SIZE, kind), v = C.panelVisualOf(kind, data, env), built = R.reportOption(v.spec, v.res, env);
  return built && built.option ? built.option : { series: [] };               // a panel with no data: the report part draws words, PanelCharts says so
};

test('panel charts: every kind builds its option, with series for the data it is given', () => {
  assert.ok(CASES.length >= 20);
  assert.deepEqual([...C.PANEL_KINDS], ['line', 'area', 'waterfall', 'histogram', 'scatter', 'candlestick', 'graph', 'donut', 'surface', 'map', 'treemap']);
  assert.deepEqual([...C.VIA_REPORT].sort(), ['area', 'donut', 'histogram', 'line', 'scatter', 'treemap', 'waterfall']);   // the one option builder: the report part
  for (const c of CASES) {
    const views = c.kind === 'surface' ? ['heatmap', '3d'] : [undefined];
    for (const v of views) {
      const mine = optionOf(c.kind, c.data, v);
      assert.deepEqual(seriesOf(mine), seriesOf(optionOf(c.kind, JSON.parse(JSON.stringify(c.data)), v)), c.kind + (v ? ' ' + v : ''));   // the same data, the same series
    }
  }
  assert.throws(() => C.panelOption('sankey', {}, TOK), /no panel chart sankey/);
  assert.throws(() => C.panelOption('graph', {}, TOK), /no panel chart graph/);              // drawn by drishti-graph now
  C.VIA_REPORT.forEach((k) => assert.throws(() => C.panelOption(k, {}, TOK), /no panel chart/, k + ' has no builder of PanelCharts\''));   // drawn by the report part, and by nothing else
  assert.ok(C.labelFit([{ text: 'x' }], SIZE));
  assert.equal(C.escapeTip('<b a="1">&'), '&lt;b a=&quot;1&quot;&gt;&amp;');
});

test('panel charts: the tick formatters run on drishti-core formatCompact (decimal half up, no minus zero)', () => {
  assert.deepEqual([C.panelCompact(1.005), C.panelCompact(9.995e6), C.panelCompact(-0.001), C.panelCompact(1234567), C.panelCompact(NaN)].slice(0, 4), ['1.01', '10m', '0', '1.23m']);
  assert.equal(typeof C.panelLineCompact(12345), 'string');
});

test('panel charts: tokens are read from the view, and the manager draws, links, breaks in words and disposes', async () => {
  const styles = { '--d-ink': ' #111 ', '--d-link': '#00f', '--d-font-mono': ' mono ' };
  const fakeEl = { ownerDocument: { defaultView: { getComputedStyle: () => ({ getPropertyValue: (k) => styles[k] || '' }) } } };
  const t = C.panelTokens(fakeEl);
  assert.equal(t.ink, '#111');
  assert.equal(t.link, '#00f');
  assert.equal(t.mono, 'mono');
  assert.equal(t['bg-2'], '');
  const made = [], clicks = {};
  const engine = {
    getInstanceByDom: (el) => el.__inst || null,
    init: (el, theme, o) => {
      const inst = { el, renderer: o.renderer, option: null, disposed: false, setOption(opt) { if (el.__fail) { throw new Error('bad'); } this.option = opt; },
        on(n, fn) { clicks[el.id] = fn; }, isDisposed() { return this.disposed; }, dispose() { this.disposed = true; el.__inst = null; }, resize() {} };
      el.__inst = inst; made.push(inst); return inst;
    }
  };
  const box = (id, kind, data, fail) => {
    const attrs = { 'data-r-chart': kind };
    return { id, __drishti: { kind, data }, __fail: fail, clientWidth: 600, clientHeight: 280, className: 'chart', textContent: '',
      getAttribute: (k) => (k in attrs ? attrs[k] : null), removeAttribute: (k) => { delete attrs[k]; }, setAttribute: (k, v) => { attrs[k] = v; }, attrs, closest: () => null };
  };
  const els = [box('a', 'scatter', CASES.find((c) => c.kind === 'scatter' && c.data.groups && c.data.groups.length).data), box('b', 'line', { x: ['1'], series: [] }, true), box('c', 'map', { mode: 'world' })];
  const listeners = {};
  const win = { ResizeObserver: null, requestAnimationFrame: (f) => f(), document: { body: {} } };
  const root = { ownerDocument: { defaultView: win }, querySelectorAll: () => els, querySelector: () => null, host: null, firstElementChild: null,
    addEventListener: (n, f) => { listeners[n] = f; }, removeEventListener: (n) => { delete listeners[n]; } };
  const opened = [];
  const pc = new C.PanelCharts(root, { engine: () => Promise.resolve(engine), report: () => Promise.resolve(R), tokensFrom: () => fakeEl, onLink: (l, el) => opened.push([l, el.id]) });
  await pc.draw();
  assert.equal(made[0].renderer, 'svg');
  assert.deepEqual(seriesOf(made[0].option), seriesOf(R.reportOption(C.panelVisualOf('scatter', els[0].__drishti.data).spec, C.panelVisualOf('scatter', els[0].__drishti.data).res, C.panelReportEnv(t, { width: 600, height: 280 }, 'scatter')).option));
  clicks.a({ name: 'g1', seriesIndex: 0, dataIndex: 0 });
  assert.deepEqual(opened, [[{ kind: 'book', id: 'B1' }, 'a']]);
  assert.equal(els[1].textContent, 'No data available');
  assert.equal(els[1].className, 'pnl-empty');
  assert.equal(els[1].attrs['data-r-chart'], undefined);
  assert.equal(els[2].textContent, 'The map did not load');           // no map helper given
  assert.equal(pc.instances().length, 1);
  pc.dispose();
  assert.equal(made[0].disposed, true);
  assert.equal(listeners.click, undefined);
  const none = box('d', 'line', {});
  const pc2 = new C.PanelCharts(Object.assign({}, root, { querySelectorAll: () => [none] }), { engine: () => Promise.reject(new Error('blocked')) });
  await pc2.draw();
  assert.equal(none.textContent, 'Charts are not available');
});


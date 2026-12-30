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
/* Two whole screens. A risk dashboard: one ViewModel, painted, every figure as a server would give it (invented). A what-if: the person
   moves the sizes of three books and the page recomputes historical value at risk and expected shortfall with the maths library, each
   figure marked Preview. Each is a demo descriptor tagged showcase; the figures are synthetic and the names invented. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  /** A small repeatable stream of numbers in [0, 1). */
  function stream(seed) {
    let s = seed;
    return function () { s = (s * 16807) % 2147483647; return s / 2147483647; };
  }
  const round = (v, d) => Math.round(v * Math.pow(10, d)) / Math.pow(10, d);

  function riskView() {
    const rnd = stream(11);
    const days = [], used = [], limit = [];
    for (let i = 0; i < 40; i += 1) {
      days.push('D-' + (39 - i));
      used.push(round(7.4 + 1.6 * Math.sin(i / 6) + rnd() * 0.9, 2));
      limit.push(11);
      if (i >= 38) { used[i] = i === 38 ? 8.28 : 8.62; }
    }
    const desks = [['Rates', 3.4], ['Credit', 2.6], ['Equity', 2.1], ['FX', 1.3], ['Commodity', 0.9]];
    const tenors = ['3M', '1Y', '2Y', '5Y', '10Y', '30Y'];
    const positions = [];
    const names = ['Treasury 10Y', 'Swap 5Y', 'Index future', 'Credit basket', 'EUR/USD forward', 'Gas swap', 'Gilt 30Y', 'Equity option'];
    for (let i = 0; i < 24; i += 1) {
      const desk = desks[i % desks.length][0];
      positions.push(['P-' + (2001 + i), desk, names[(i * 3) % names.length], round((rnd() - 0.45) * 9e6, 0), round(1e5 + rnd() * 7e5, 0), round((rnd() - 0.5) * 2e5, 0)]);
    }
    return {
      contract: '1.5',
      title: { pill: 'Market risk', id: 'Daily overview', with: null },
      strip: [{ label: 'VaR 99% 1 day', text: '8.62m', emphasis: true }, { label: 'vs previous day', text: '+4.1%', tone: 'neg' }, { label: 'Expected shortfall 97.5%', text: '10.94m' },
        { label: 'Limit used', text: '78%' }, { label: 'Back-test exceptions', text: '3 of 250' }],
      datasets: {
        positions: { fields: [{ name: 'id', type: 'string', label: 'Position' }, { name: 'desk', type: 'string', label: 'Desk' }, { name: 'instrument', type: 'string', label: 'Instrument' },
          { name: 'mtm', type: 'number', label: 'Market value', fmt: 'compact' }, { name: 'var', type: 'number', label: 'VaR', fmt: 'compact' }, { name: 'pnl', type: 'number', label: 'P&L today', fmt: 'compact' }], values: positions },
        dv01: { fields: [{ name: 'desk', type: 'string', label: 'Desk' }, { name: 'tenor', type: 'string', label: 'Tenor' }, { name: 'dv01', type: 'number', label: 'DV01' }],
          values: [].concat.apply([], desks.slice(0, 3).map((d) => tenors.map((t) => [d[0], t, round((rnd() - 0.3) * 90, 1)]))) }
      },
      panels: [
        { id: 'trend', kind: 'line', title: 'VaR against the limit, last 40 days', span: 8, data: { x: days, unit: 'EUR m', series: [{ label: 'VaR 99%', values: used, tone: 'accent' }, { label: 'Limit', values: limit, tone: 'neg' }] } },
        { id: 'desks', kind: 'hbar', title: 'VaR by desk (EUR m)', span: 4, data: { bars: desks.map((d) => ({ label: d[0], value: d[1], text: d[1].toFixed(1) })) } },
        { id: 'sensitivity', kind: 'chart', title: 'DV01 by desk and tenor', span: 6, data: { dataset: 'dv01', type: 'heatmap', x: 'tenor', y: [{ field: 'dv01', label: 'DV01' }], by: 'desk' } },
        { id: 'breaches', kind: 'table', title: 'Limits to watch', span: 6, data: { columns: ['Desk', 'Limit', 'Used', 'Status'], numeric: [false, true, true, false], rows: [
          { cells: [{ text: 'Rates' }, { text: '4.0m' }, { text: '85%' }, { text: 'Watch', tone: 'warn' }] }, { cells: [{ text: 'Credit' }, { text: '2.5m' }, { text: '104%' }, { text: 'Breach', tone: 'neg' }] },
          { cells: [{ text: 'Equity' }, { text: '3.0m' }, { text: '70%' }, { text: 'Within', tone: 'pos' }] }] } },
        { id: 'book', kind: 'grid', title: 'Positions', span: 12, data: { dataset: 'positions', sort: [{ field: 'var', desc: true }] } }
      ]
    };
  }

  function bookScenarios() {
    const rnd = stream(29);
    const out = [];
    for (let i = 0; i < 500; i += 1) {
      const shock = () => (rnd() + rnd() + rnd() - 1.5) * (rnd() > 0.97 ? 3 : 1);
      out.push({ id: 'S' + (i + 1), rates: round(shock() * 610, 1), equity: round(shock() * 450, 1), fx: round(shock() * 240, 1) });
    }
    return out;
  }

  GAL.dataset('risk-overview-view', { as: 'riskView', words: 'a whole risk screen as a ViewModel, the figures as your server would give them (your server\'s ViewModel)', make: () => riskView() });
  GAL.dataset('book-scenarios', { as: 'bookPnl', words: '500 synthetic scenario P&L figures, in thousands, of a rates, an equity and an FX book (your scenario vector)', make: () => bookScenarios() });

  demos.push({
    id: 'showcase-risk-dashboard', library: 'drishti-views-kinds', title: 'Risk dashboard', about: 'drishti_views-present.js', types: [], tags: ['showcase'],
    summary: 'A whole market-risk screen from one ViewModel: the strip of figures, the VaR trend against its limit, VaR by desk, sensitivities, limits to watch and the positions.',
    examples: [{ id: 'risk-dashboard', title: 'Daily overview', words: 'One element and one object: the server sends the figures, the page paints them.', height: 1150, data: ['risk-overview-view'],
      element: { tag: 'elements-view', attrs: { complete: true, label: 'Risk dashboard' }, props: { viewModel: { $data: 'risk-overview-view' } } } }]
  });

  demos.push({
    id: 'showcase-what-if', library: 'drishti-math-finance', title: 'What-if: resize the books', about: 'drishti_math-finance.js', types: [], tags: ['showcase'],
    summary: 'Change the size of three books and see historical value at risk and expected shortfall follow, computed in the browser. Every figure is a preview: an official figure is the server\'s.',
    examples: [{ id: 'what-if-books', title: 'Value at risk of a resized portfolio', words: 'Sliders scale each book; the P&L vector is summed again and measured with the server\'s definitions. markPreview writes the word Preview.', height: 640,
      data: ['book-scenarios'], component: 'drishti-math-finance#historicalVar', options: { books: ['rates', 'equity', 'fx'], names: ['Rates', 'Equity', 'FX'], confidence: 0.99 },
      create: function (host, data, options) {
        const M = Drishti.elements.math;
        const F = Drishti.elements.math_finance;
        const make = function (parent, tag, text) {
          const el = parent.appendChild(document.createElement(tag));
          if (text !== undefined) { el.textContent = text; }
          return el;
        };
        const root = make(host, 'div');
        const size = {};
        options.books.forEach(function (book, i) {
          size[book] = 100;
          const label = make(root, 'label', options.names[i] + ' book size (percent) ');
          const slider = make(label, 'input');
          slider.type = 'range';
          slider.min = '0';
          slider.max = '200';
          slider.value = '100';
          const shown = make(label, 'output', ' 100');
          label.style.display = 'block';
          slider.addEventListener('input', function () {
            size[book] = Number(slider.value);
            shown.textContent = ' ' + slider.value;
            update();
          });
        });
        const table = make(root, 'table');
        make(table, 'caption', 'Against the books as they are (thousands)');
        const head = make(make(table, 'thead'), 'tr');
        ['Measure', 'As they are', 'What if'].forEach(function (t) { make(head, 'th', t).scope = 'col'; });
        const body = make(table, 'tbody');
        const measures = [['Value at risk ' + options.confidence * 100 + '%', function (pnl) { return F.historicalVar(pnl, options.confidence, 'INTERPOLATED'); }],
          ['Expected shortfall 97.5%', function (pnl) { return F.expectedShortfall(pnl, 0.975); }]];
        const total = function (sizes) {
          return Float64Array.from(data.bookPnl, function (s) { return options.books.reduce(function (t, b) { return t + s[b] * sizes[b] / 100; }, 0); });
        };
        const current = total({ rates: 100, equity: 100, fx: 100 });
        const cells = measures.map(function (m) {
          const row = make(body, 'tr');
          make(row, 'th', m[0]).scope = 'row';
          make(row, 'td', m[1].call(null, current).toFixed(0));
          const cell = make(row, 'td');
          const value = make(cell, 'span');
          M.markPreview(cell);
          return { measure: m[1], value: value };
        });
        const chart = make(root, 'drishti-chart');   // the <drishti-chart> custom element
        chart.style.display = 'block';
        chart.style.height = '320px';
        const update = function () {
          const pnl = total(size);
          cells.forEach(function (c) { c.value.textContent = c.measure(pnl).toFixed(0); });
          const bins = M.histogram(pnl, 30, -2500, 2500);
          chart.spec = { kind: 'bar', title: 'What-if P&L across the scenarios', data: { rows: Array.from(bins.counts, function (n, i) { return { bin: Math.round(bins.edges[i]), days: n }; }) }, x: 'bin', y: 'days' };
        };
        const ready = Drishti.elements.load(['drishti-chart-core', 'drishti-chart-kinds']).then(update);
        return { ready: ready, destroy: function () { root.remove(); } };
      } }]
  });
}(typeof window !== 'undefined' ? window : globalThis));

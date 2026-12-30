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
/* The gallery's named samples: what an example descriptor reads as data.<name>. A descriptor writes { $data: 'trades' } where a value goes;
   the mounter puts the sample there (made once per page) and the code writer prints data.trades with one comment line saying what the
   reader passes instead. A sample may be a value (rows, columns, series) or a function (a stand-in for a server's hook: an Explain call, a
   search). Every figure is synthetic and seeded (drishti_gallery-data.js). Any demo file may add its own with Drishti.gallery.dataset(). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const registry = (GAL.datasets = GAL.datasets || {});

  /**
   * Registers a named sample.
   * @param {string} name the name a descriptor uses ({ $data: name })
   * @param {{as?: string, words: string, make: function({data: Object, E: Object}): *}} spec as: the name in printed code (data.<as>, default the
   *   camelCase of name); words: what it is and what a real page passes; make: builds it once from the gallery's data and libraries
   * @returns {void}
   */
  GAL.dataset = function (name, spec) {
    if (!/^[a-z][a-z0-9-]*$/.test(name)) { throw new Error('dataset name must be kebab-case: ' + name); }
    if (registry[name]) { throw new Error('dataset registered twice: ' + name); }
    if (!spec || typeof spec.make !== 'function' || !spec.words) { throw new Error('dataset ' + name + ' needs words and make'); }
    const as = spec.as || name.replace(/-([a-z0-9])/g, (m, c) => c.toUpperCase());
    Object.keys(registry).forEach((k) => { if (registry[k].as === as) { throw new Error('datasets ' + k + ' and ' + name + ' print as the same name, data.' + as); } });
    registry[name] = { name: name, as: as, words: spec.words, make: spec.make, selfContained: !!spec.selfContained };   // selfContained: a stand-in a page may carry as its source
  };

  const grid = (E) => Object.assign({}, E.tables, E.grid_model, E.grid_window, E.grid_view, E.grid_live);
  const ds = GAL.dataset;
  ds('trades', { words: '231 synthetic trades: ID, DESK, BOOK, TRADER, REGION, CCY, MTM, VAR, ES, TRADES (your rows)', make: (G) => G.data.trades(231) });
  ds('trades-2000', { words: '2,000 synthetic trades with the same fields (your rows)', make: (G) => G.data.trades(2000) });
  ds('trades-20000', { words: '20,000 synthetic trades with the same fields (your rows)', make: (G) => G.data.trades(20000) });
  ds('trade-columns', { as: 'columns', words: 'the grid columns of the trades: MTM additive, VaR and ES not (your column definitions)', make: (G) => G.data.COLUMNS });
  ds('trade-columns-editable', { as: 'editableColumns', words: 'the same columns with Trader and MTM editable (your column definitions, editable: true where a person may change a value)',
    make: (G) => G.data.COLUMNS.map((c) => (c.field === 'TRADER' || c.field === 'MTM' ? Object.assign({}, c, { editable: true }) : c)) });
  ds('row-id', { as: 'getRowId', words: 'the row identity, (row) => row.ID (your key)', make: () => (r) => r.ID });
  ds('trades-explain', { as: 'explain', words: 'a stand-in for the server\'s Explain call over the 231 trades (your server\'s Explain)',
    make: (G) => G.data.gridExplain(grid(G.E), G.make('trades')) });
  ds('trades-pivot-server', { as: 'serverPivot', words: 'a stand-in server that pivots the 231 trades, VaR diversified per cell (your server\'s pivot call)',
    make: (G) => G.data.serverPivot(grid(G.E), G.make('trades')) });
  const source = (rows, delay, tree) => (G) => G.E.grid_model.memoryDatasource(G.make(rows), tree ? { delay: delay, keyField: 'ID', getTreePath: (r) => ['Bank', r.DESK, r.BOOK, r.ID] } : { delay: delay });
  ds('trades-source', { as: 'datasource', words: 'a stand-in server over the 231 trades, a block at a time (your server\'s datasource; here Drishti.elements.grid_model.memoryDatasource(rows, { delay: 40 }))', make: source('trades', 40) });
  ds('trades-20000-slow-source', { as: 'slowDatasource', words: 'a slow stand-in server (800 ms) over 20,000 trades (your server\'s datasource)', make: source('trades-20000', 800) });
  ds('trades-100000', { words: '100,000 synthetic trades with the same fields (your rows)', make: (G) => G.data.trades(100000) });
  ds('trades-100000-source', { as: 'bigDatasource', words: 'a stand-in server over 100,000 trades, 40 ms an answer (your server\'s datasource)', make: source('trades-100000', 40) });
  ds('trades-tree-source', { as: 'treeDatasource', words: 'a stand-in server answering bank, desk, book and trade a level at a time over 2,000 trades (your server\'s datasource)', make: source('trades-2000', 250, true) });
  ds('trades-tree-slow-source', { as: 'slowTreeDatasource', words: 'the same tree from a slow stand-in server (800 ms an answer)', make: source('trades-2000', 800, true) });
  ds('world-place-data', { as: 'placeData', words: 'a stand-in for your server\'s figures of a drilled-into country\'s regions, (level) => Promise of rows', make: (G) => G.data.placeData(G.E.chart_maps.geoLoader(G.mapsBase || '../vendor/echarts/maps/')) });
  ds('chart-series', { as: 'series', words: 'the chart samples: backtest, scenarios, desks, tenors, exposure, flows, prices (your series)', make: (G) => G.data.chart() });
  ds('world-exposure', { as: 'world', words: 'exposure by country, ISO codes (your figures by place)', make: (G) => G.data.world });
  ds('download', { words: 'a stand-in for saving a file, (name, content) => ... (your page saves or sends it)', make: (G) => G.download || ((name) => console.log('download', name)) });   // the gallery hands its own (its downloads list)
  const chart = (key, words) => ds('chart-' + key.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()), { as: key === 'trades' ? 'book' : key, words: words, make: (G) => G.data.chart()[key] });
  chart('backtest', '250 business days of hypothetical and actual P&L against VaR 99% (your backtest rows)');
  chart('scenarios', '509 scenario P&L figures, id and pnl (your scenario vector)');
  chart('deskVar', 'VaR today and yesterday for six desks (your rows by desk)');
  chart('deskRegion', 'VaR by desk and region (your rows)');
  chart('dv01', 'DV01 by desk and tenor (your sensitivities)');
  chart('exposure', 'an exposure profile by tenor in years, EE and PFE (your profile)');
  chart('varSteps', 'a VaR move explained in steps, step and change (your attribution)');
  chart('trades', '72 synthetic trades: ID, DESK, BOOK, REGION, MTM, VAR, NOTIONAL (your rows)');
  chart('flows', 'flows from regions to desks to collateral, source, target, value (your links)');
  chart('prices', '60 days of open, high, low, close (your prices)');
  ds('chart-explain', { as: 'markExplain', words: 'a stand-in for the server\'s Explain of a mark (your server\'s Explain)',
    make: (G) => G.data.chartExplain((v) => (Math.round(v / 1e5) / 10) + 'm') });
}(typeof window !== 'undefined' ? window : globalThis));

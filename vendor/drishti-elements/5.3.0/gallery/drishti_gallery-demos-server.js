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
/* The gallery's demo of the server-side row model (drishti-grid-server). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const dataset = (name, spec) => GAL.dataset && GAL.dataset(name, spec);

  dataset('server-rows', { words: '240 invented trades standing for what your server holds',
    make: () => Array.from({ length: 240 }, (x, i) => ({ id: 'T-' + (1000 + i), desk: ['Rates', 'FX', 'Credit', 'Equities'][i % 4], ccy: ['USD', 'EUR', 'GBP'][Math.floor(i / 4) % 3], qty: (i * 37) % 500 })) });

  demos.push({ id: 'server-blocks', library: 'drishti-grid-server', title: 'Server-side rows as blocks', about: 'drishti_server-blocks.js', types: [],
    summary: 'Rows arrive in blocks; a small level is read whole and sorted here; select-all is carried as "all except": deselect two rows and the state says so while most rows are not loaded.',
    examples: [{ id: 'server-blocks-select', title: 'Select all but two, without loading all', words: 'memoryDatasource stands in for your server; replace it with a datasource that asks your API.', height: 220,
      data: ['server-rows'], component: 'drishti-grid-server#BlockServerRowModel',
      create: function (host, data) {
        const G = Drishti.elements.grid_model;
        const model = new Drishti.elements.grid_server.BlockServerRowModel({ datasource: G.memoryDatasource(data.serverRows), blockSize: 50, fullBelow: 100 });
        const out = document.createElement('p');
        out.textContent = 'Loading...';
        host.appendChild(out);
        model.ensureRange(0, 59).then(function () {
          model.selectAll();
          model.setSelected('T-1003', false);
          model.setSelected('T-1200', false);
          const state = model.selectionState();
          out.textContent = 'Selection: ' + state.label + ' (' + state.count + ' of ' + model.rowCount() + ' rows)';
        });
        return { destroy: function () { out.remove(); } };
      } }] });
}(typeof window !== 'undefined' ? window : globalThis));

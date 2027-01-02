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
/* The gallery's demo of the decomposition tree (drishti-tree-decomposition). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const dataset = (name, spec) => GAL.dataset && GAL.dataset(name, spec);

  dataset('decomposition-load', { words: 'a stand-in for your server: it answers each split with its figures (your server\'s call)', selfContained: true,
    make: () => function (request) {
      const figures = { '': [29.6, { Rates: 13.4, Commodities: 8.9, Equities: 8.1, Credit: 7.6, FX: 7.2 }], Rates: [13.4, { Americas: 6.7, APAC: 6.2, EMEA: 6.0 }], Commodities: [8.9, { Americas: 5.0, APAC: 3.4, EMEA: 3.2 }] };
      const key = request.path.map((p) => p.value).join('/'), last = request.path[request.path.length - 1];
      const node = figures[key] || (last && figures[last.value]) || [1.5, { One: 1.0, Two: 0.8 }];
      const kids = request.split ? Object.entries(node[1]) : [], sum = kids.reduce((a, k) => a + k[1], 0);
      return Promise.resolve({ node: { value: node[0] * 1e6 }, additive: false, unit: 'money', componentLabel: 'Component',
        children: kids.map((k) => ({ label: k[0], member: k[0], value: k[1] * 1e6, component: k[1] * 1e6 * node[0] / sum, others: false })),
        sumStandalone: kids.length ? sum * 1e6 : undefined, diversification: kids.length ? (sum - node[0]) * 1e6 : undefined });
    } });

  demos.push({ id: 'decomposition', library: 'drishti-tree-decomposition', title: 'Decomposition tree', about: 'drishti_decomposition.js', types: ['DecompositionOptions'], events: [],
    summary: 'One measure split level by level, the reader choosing the dimension at each column head. Every box is the server\'s figure; a split of a measure that does not add says "Σ standalone − diversification = node".',
    examples: [{ id: 'decomposition-var', title: '99% VaR by desk, then region', words: 'Choose Desk at the first column head, then open Rates.', height: 400,
      data: ['decomposition-load'], component: 'drishti-tree-decomposition#Decomposition',
      create: function (host, data) {
        const box = document.createElement('div');
        box.style.height = '360px';
        host.appendChild(box);
        const tree = new Drishti.elements.tree_decomposition.Decomposition(box, { title: '99% VaR',
          splits: [{ field: 'desk', label: 'Desk' }, { field: 'region', label: 'Region' }, { field: 'risk', label: 'Risk class' }], load: data.decompositionLoad });
        return { destroy: function () { tree.dispose(); box.remove(); } };
      } }] });
}(typeof window !== 'undefined' ? window : globalThis));

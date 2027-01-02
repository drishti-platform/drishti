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
/* The gallery's demo of the module switcher (drishti-modules). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const dataset = (name, spec) => GAL.dataset && GAL.dataset(name, spec);

  dataset('person-modules', { words: 'the modules your server says the person has, by family (invented)',
    make: () => [{ id: 'market-risk', title: 'Market risk', family: 'Risk', active: true }, { id: 'credit-risk', title: 'Credit risk', family: 'Risk', active: true },
      { id: 'liquidity', title: 'Liquidity', family: 'Risk', active: true }, { id: 'world-bank', title: 'World Bank', family: 'Public sector', active: true },
      { id: 'genomics', title: 'Genomics', family: 'Life sciences', active: false }] });
  dataset('lenses', { words: 'the lenses the person can switch between', make: () => [{ id: 'risk', title: 'Risk', href: '#risk', current: true }, { id: 'world', title: 'World', href: '#world' }] });

  demos.push({ id: 'module-switcher', library: 'drishti-modules', title: 'Module switcher', about: 'drishti_module-switcher.js', types: ['SwitcherOptions'], events: [], keys: [],
    summary: 'One control for the lenses and the person\'s modules by family: a trigger and a menu with a filter field that takes the typing, My modules at the end, and a note when the host cannot say which modules the person has.',
    examples: [
      { id: 'switcher-modules', title: 'Lenses and modules', words: 'Open the control and type to filter; onPick says what was chosen.', height: 420, data: ['lenses', 'person-modules'], component: 'drishti-modules#ModuleSwitcher',
        create: function (host, data) {
          const sw = new Drishti.elements.modules.ModuleSwitcher(document, { current: { title: 'Risk' }, lenses: data.lenses, modules: data.personModules,
            onPick: function (p) { console.log(p.kind, p.id); }, onMine: function () { console.log('mine'); } });
          host.appendChild(sw.element);
          return { destroy: function () { sw.destroy(); sw.element.remove(); } };
        } },
      { id: 'switcher-unknown', title: 'When the modules are not known', words: 'Say why in a note instead of showing an empty list.', height: 320, data: ['lenses'], component: 'drishti-modules#ModuleSwitcher',
        create: function (host, data) {
          const sw = new Drishti.elements.modules.ModuleSwitcher(document, { current: { title: 'Risk' }, lenses: data.lenses, modules: [], note: 'Modules are not available on this server yet' });
          host.appendChild(sw.element);
          return { destroy: function () { sw.destroy(); sw.element.remove(); } };
        } }
    ] });
}(typeof window !== 'undefined' ? window : globalThis));

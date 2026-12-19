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
/* The gallery's demo of the module model's parts (drishti-modules): the module switcher, one control for the lenses and the person's active modules
   by family, with a filter that takes the typing. The modules are made up. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  const MODULES = [
    { id: 'market-risk', title: 'Market risk', family: 'Risk', active: true }, { id: 'credit-risk', title: 'Credit risk', family: 'Risk', active: true },
    { id: 'liquidity', title: 'Liquidity', family: 'Risk', active: true }, { id: 'world-bank', title: 'World Bank', family: 'Public sector', active: true },
    { id: 'genomics', title: 'Genomics', family: 'Life sciences', active: false }];
  const LENSES = [{ id: 'risk', title: 'Risk', href: '#risk', current: true }, { id: 'world', title: 'World', href: '#world' }];

  demos.push({
    id: 'module-switcher', library: 'drishti-modules', title: 'Module switcher', about: 'drishti_module-switcher.js', kind: 'function', types: ['SwitcherOptions'],
    events: [], keys: [], ag: false, sutra: () => null,
    summary: 'One control for the lenses and the person\'s active modules by family: a trigger and a menu with a filter field that takes the typing, My modules at the end, a quiet note when the host cannot say which modules the person has.',
    extra: [{ name: 'modules', control: { kind: 'switch' }, desc: 'The host knows the person\'s modules (else the note says it does not).' }],
    values: { modules: true }, examples: [{ title: 'Lenses and modules', values: {} }, { title: 'No modules known', values: { modules: false } }],
    mount: function (host, values, ctx) {
      const M = ctx.E.modules, doc = host.ownerDocument, h = ctx.h;
      const box = h(doc, 'div', { cls: 'gx-fn', attrs: { role: 'group', 'aria-label': 'Module switcher' } });
      host.appendChild(box);
      const sw = new M.ModuleSwitcher(doc, Object.assign({ current: { title: 'Risk' }, lenses: LENSES, onPick: (p) => ctx.log('pick', p.kind + ' ' + p.id), onMine: () => ctx.log('mine', '') },
        values.modules ? { modules: MODULES } : { modules: [], note: 'Modules are not available on this server yet' }));
      box.appendChild(sw.element);
      return { target: box, element: box, ready: Promise.resolve(), destroy: () => { sw.destroy(); box.remove(); } };
    },
    code: () => ({ js: "import { ModuleSwitcher } from '/elements/drishti-modules/src/drishti_index.js';\n\nconst sw = new ModuleSwitcher(document, { current: { title: 'Risk' }, lenses, modules, onPick: (p) => open(p.href), onMine: () => openMine() });\nhost.appendChild(sw.element);" })
  });
}(typeof window !== 'undefined' ? window : globalThis));

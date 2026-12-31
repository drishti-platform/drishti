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
/* The minimal page's script (drishti_minimal.html?lib=<name>): it watches the custom elements and the registry points that appear, loads the
   kernel's bundle by a script tag (as every page does), asks the loader for the one library, and leaves a report on window.__minimal:
   { lib, state: 'ready' | 'failed', error, libs, elements, registry, sheets: [{href, rules, draws}] }. A library's sheet "draws" when a rule
   with a class selector (one class or several, .a.b) changes an element's computed style (a sheet of custom properties: when the property is set on the page). */
(function () {
  'use strict';
  const params = new URLSearchParams(location.search);
  const lib = params.get('lib') || 'drishti-kernel';
  const KERNELS = ['drishti-kernel'];
  const report = window.__minimal = { lib: lib, state: 'loading', error: null, libs: [], elements: [], registry: {}, sheets: [] };
  const root = document.getElementById('minimal');

  const define = window.customElements.define.bind(window.customElements);
  window.customElements.define = function (name, ctor, o) { report.elements.push(name); return define(name, ctor, o); };
  window.addEventListener('error', (e) => { report.error = report.error || String(e.message || e.error); });

  function draws(sheet) {
    const rules = Array.prototype.slice.call(sheet.cssRules || []);
    const bare = document.createElement('div');
    document.body.appendChild(bare);
    const base = getComputedStyle(bare);
    let yes = false, tried = 0;
    for (const r of rules) {
      if (yes || tried > 400) { break; }
      if (r.selectorText === ':root' || r.selectorText === ':root, :host') {
        yes = Array.prototype.some.call(r.style, (p) => p.indexOf('--') === 0 && getComputedStyle(document.documentElement).getPropertyValue(p).trim() !== '');
        continue;
      }
      if (!r.selectorText || !/^(\.[\w-]+)+$/.test(r.selectorText) || !r.style || !r.style.length) { continue; }
      tried++;
      const el = document.createElement('div');
      el.className = r.selectorText.slice(1).split('.').join(' ');       // a compound class selector (.a.b) draws on an element with both classes
      document.body.appendChild(el);
      const cs = getComputedStyle(el);
      yes = Array.prototype.some.call(r.style, (p) => p.indexOf('--') !== 0 && cs.getPropertyValue(p) !== base.getPropertyValue(p));
      el.remove();
    }
    bare.remove();
    return yes;
  }

  function finish(state) {
    const E = window.Drishti && window.Drishti.elements;
    report.libs = E ? Object.keys(E.libs || {}) : [];
    report.order = report.libs.slice();                                    // the order the libraries ran in (the registry keeps insertion order)
    const reg = (E && E.registry) || {};
    Object.keys(reg).forEach((p) => { report.registry[p] = Object.keys(reg[p]); });
    report.sheets = Array.prototype.map.call(document.styleSheets, (s) => ({ href: s.href ? new URL(s.href).pathname : '', rules: (s.cssRules || []).length, draws: draws(s) }));
    report.state = state;
    root.setAttribute('data-state', state);
    root.textContent = lib + ': ' + state + (report.error ? ' (' + report.error + ')' : '') + '; libraries on the page: ' + report.libs.join(', ');
  }

  const core = document.createElement('script');
  core.src = '../elements/drishti-kernel/drishti_kernel.js';
  core.onerror = () => { report.error = 'the kernel bundle did not load'; finish('failed'); };
  core.onload = () => {
    const loader = window.Drishti.elements.kernel;
    if (params.get('mode') || params.get('styles')) { loader.configure({ mode: params.get('mode') || 'classic', styles: params.get('styles') || 'link' }); }     // ?mode=module&styles=none: the loader's other settings
    const known = loader.manifest().libraries;
    const wanted = KERNELS.indexOf(lib) >= 0 ? KERNELS.filter((n) => known[n])[0] : lib;    // the kernel alone: its own sheets, nothing else
    const sheets = () => Promise.all(Array.prototype.map.call(document.querySelectorAll('link[rel="stylesheet"]'),
      (l) => (l.sheet ? Promise.resolve() : new Promise((done) => { l.addEventListener('load', done); l.addEventListener('error', done); }))));
    loader.load(wanted).then(sheets).then(() => finish('ready'), (e) => { report.error = String(e && e.message || e); finish('failed'); });
  };
  document.head.appendChild(core);
}());

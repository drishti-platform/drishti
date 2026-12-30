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
/* The example frame's script: finds the example by the address's id among the demos, loads the libraries of the manifest, draws it with
   the one mounter, then reports. window.__example = { id, status: 'loading'|'ready'|'failed', error, problems (the keyboard and ARIA smoke
   check), calls (each on handler's calls by event), logs (what the example wrote to the console) }. The parent hears
   { type: 'drishti-example', id, status, height } (same origin only) to size the frame. */
(function () {
  'use strict';
  const NS = window.Drishti, GAL = NS.gallery, core = NS.elements.kernel;
  const host = document.getElementById('example');
  const p = new URLSearchParams(location.search);
  const id = decodeURIComponent(location.hash.slice(1));
  const state = (window.__example = { id: id, status: 'loading', error: null, problems: null, calls: {}, logs: [], errors: [], firing: false, fired: [] });
  /* the browser's ResizeObserver loop notice is not an error of the page (a box resized while observed is drawn on the next frame) */
  window.addEventListener('error', (e) => { const m = String(e.message || e); if (!/^ResizeObserver loop/.test(m)) { state.errors.push(m); } });
  window.addEventListener('unhandledrejection', (e) => { state.errors.push(String(e.reason && e.reason.message || e.reason)); });
  const theme = p.get('theme');
  if (theme === 'contrast') { document.documentElement.setAttribute('data-gx-contrast', 'high'); core.setTheme('simple-dark', { persist: false }); } else if (theme) { try { core.setTheme(theme, { persist: false }); } catch (e) { /* an unknown theme: the page's own */ } }
  if (p.get('dir') === 'rtl') { document.documentElement.setAttribute('dir', 'rtl'); }
  const log = console.log.bind(console);
  console.log = function () { state.logs.push(Array.from(arguments).map((a) => { try { return typeof a === 'string' ? a : JSON.stringify(a); } catch (e) { return String(a); } }).join(' ').slice(0, 200)); log.apply(null, arguments); };

  function tell() {
    const height = Math.ceil(document.documentElement.scrollHeight);
    try { window.parent.postMessage({ type: 'drishti-example', id: id, status: state.status, height: height }, location.origin === 'null' ? '*' : location.origin); } catch (e) { /* no parent */ }
  }
  function fail(message) {
    state.status = 'failed';
    state.error = message;
    host.textContent = '';
    const m = document.createElement('p');
    m.className = 'gx-example-error';
    m.setAttribute('role', 'alert');
    m.textContent = 'This example could not be drawn: ' + message;
    host.appendChild(m);
    tell();
  }

  const found = GAL.mount.examples().get(id);
  if (!found) { fail('there is no example "' + id + '"'); return; }
  const desc = found.example;
  document.title = desc.title + ' · Drishti Elements';
  /* each handler counted (the browser test fires every event of the descriptor once, with firing set: a handler that needs a real detail is not
     an error then); the counted copy is drawn, the printed code is the descriptor's */
  const counted = Object.assign({}, desc);
  if (desc.element && desc.element.on) {
    counted.element = Object.assign({}, desc.element, { on: {} });
    Object.keys(desc.element.on).forEach((k) => { state.calls[k] = 0; counted.element.on[k] = function (detail, event) {
      state.calls[k] += 1;
      if (!state.firing) { return desc.element.on[k].call(this, detail, event); }
      try { return desc.element.on[k].call(this, detail, event); } catch (e) { state.fired.push(k + ': ' + e.message); return undefined; }   // a test's empty detail
    }; });
  }
  /* every library of the manifest, as the gallery loads them (a row model, a panel or a kind is registered by a library the example does not
     name: the server row model, the chart kinds), each once; one that cannot be loaded is reported, the rest still run */
  const names = Object.keys(core.manifest().libraries).filter((n) => n !== 'drishti-kernel');
  names.reduce((at, n) => at.then(() => core.load(n).catch((e) => { state.errors.push(e.message); })), Promise.resolve()).then(() => {
    host.textContent = '';
    const G = GAL.mount.context({ mapsBase: new URL('../vendor/echarts/maps/', location.href).href });
    if (GAL.mount.fills(desc, G)) { host.classList.add('gx-example-view'); host.style.height = (desc.height || 360) + 'px'; }   // a view fills a box of a known height
    const m = GAL.mount.example(host, counted, G);
    state.mounted = m;
    return Promise.resolve(m.ready).then(() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)))).then(() => {
      state.problems = GAL.code.audit(m.target || host).problems;
      state.events = desc.element ? GAL.code.prepare(desc, G).binds.filter((b) => b.kind === 'on').map((b) => ({ key: Object.keys(desc.element.on).find((k) => k.replace(/^[a-z-]+:/, '').replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()) === b.local), event: b.event })) : [];
      state.status = 'ready';
      host.setAttribute('data-ready', 'true');
      tell();
      if (window.ResizeObserver) { new ResizeObserver(tell).observe(document.documentElement); }
    });
  }).catch((e) => fail(e && e.message ? e.message : String(e)));
}());

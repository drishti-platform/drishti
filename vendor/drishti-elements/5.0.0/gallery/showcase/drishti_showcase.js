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
/* The showcase page: reads the showcase id from the address, loads its file and the libraries of the manifest, then draws every
   panel's example with the one mounter over ONE context (so the panels share their samples: one set of trades), and runs the showcase's wire
   (elements by area, data). Each panel has its source in the five forms (written from its descriptor), "Open in playground" and its gallery
   place; "View source" shows the whole application: every panel's plain form and the wire, as written. window.__showcase reports (the browser
   test reads it): { id, status, problems (the keyboard and ARIA smoke check of the page), errors }. */
(function () {
  'use strict';
  const NS = window.Drishti, GAL = NS.gallery, core = NS.elements.kernel, h = core.h, doc = document;
  const rootEl = doc.getElementById('showcase');
  const p = new URLSearchParams(location.search);
  const id = decodeURIComponent(location.hash.slice(1));
  const state = (window.__showcase = { id: id, status: 'loading', problems: null, errors: [] });
  /* the browser's ResizeObserver loop notice is not an error of the page (a box resized while observed is drawn on the next frame) */
  window.addEventListener('error', (e) => { const m = String(e.message || e); if (!/^ResizeObserver loop/.test(m)) { state.errors.push(m); } });
  const html = doc.documentElement;
  if (p.get('theme') === 'contrast') { html.setAttribute('data-gx-contrast', 'high'); } else if (p.get('theme')) { try { core.setTheme(p.get('theme'), { persist: false }); } catch (e) { /* the page's own */ } }
  if (p.get('dir') === 'rtl') { html.setAttribute('dir', 'rtl'); }
  const FORMS = [['plain', 'JavaScript'], ['react', 'React'], ['vue', 'Vue'], ['angular', 'Angular'], ['svelte', 'Svelte']];
  let form = FORMS.some((f) => f[0] === p.get('fw')) ? p.get('fw') : 'plain';

  function fail(message) {
    state.status = 'failed';
    state.error = message;
    rootEl.textContent = '';
    rootEl.appendChild(h(doc, 'p', { cls: 'sx-error', attrs: { role: 'alert' }, text: 'This showcase could not be drawn: ' + message }));
  }
  function button(label, action, onClick, pressed) {
    const b = h(doc, 'button', { cls: 'sx-btn', attrs: { type: 'button', 'data-action': action, 'aria-pressed': pressed === undefined ? null : String(!!pressed) }, text: label });
    b.addEventListener('click', onClick);
    return b;
  }
  function copy(text) { try { navigator.clipboard.writeText(text).then(() => core.toast({ text: 'Copied', timeout: 1500 }), () => {}); } catch (e) { /* no clipboard */ } }

  /** A code box: the forms as tabs (one Tab stop, arrows inside), the text, Copy. */
  function codeBox(texts, label) {
    const pre = h(doc, 'pre', { cls: 'sx-code', attrs: { tabindex: '0', role: 'tabpanel', 'aria-label': label } });
    const tabs = FORMS.filter((f) => texts[f[0]]);
    const list = h(doc, 'div', { cls: 'sx-tabs', attrs: { role: 'tablist', 'aria-label': label } });
    const show = () => {
      if (!texts[form]) { form = tabs[0][0]; }
      pre.textContent = texts[form];
      pre.setAttribute('data-form', form);
      list.querySelectorAll('[role="tab"]').forEach((b) => { const on = b.dataset.tab === form; b.setAttribute('aria-selected', String(on)); b.setAttribute('tabindex', on ? '0' : '-1'); });
    };
    tabs.forEach((f) => { const b = h(doc, 'button', { cls: 'sx-tab', attrs: { type: 'button', role: 'tab', 'data-tab': f[0] }, text: f[1] }); b.addEventListener('click', () => { form = f[0]; show(); }); list.appendChild(b); });
    core.rovingTabindex(list, { selector: '[role="tab"]', onMove: (b) => { form = b.dataset.tab; show(); } });
    show();
    return h(doc, 'div', { cls: 'sx-codebox' }, [h(doc, 'div', { cls: 'sx-codehead' }, [list, button('Copy', 'copy', () => copy(pre.textContent))]), pre]);
  }

  const index = GAL.allShowcases().find((s) => s.id === id);
  if (!index) { fail('there is no showcase "' + id + '"'); return; }
  if (index.example) {                       // a demo tagged showcase: its one example, full width
    const ex = GAL.mount.examples().get(index.example);
    start({ id: id, title: index.title, summary: index.summary, layout: { columns: 'minmax(0, 1fr)', areas: ['app'] },
      panels: [{ area: 'app', title: index.title, example: index.example, height: ex && ex.example.height }] });
    return;
  }
  const script = h(doc, 'script', { attrs: { src: 'drishti_showcase-' + id + '.js' } });
  script.addEventListener('error', () => fail('its file drishti_showcase-' + id + '.js could not be loaded'));
  script.addEventListener('load', () => start(GAL.showcaseSpecs[id]));
  doc.head.appendChild(script);

  function start(spec) {
    if (!spec) { fail('its file registered no showcase "' + id + '"'); return; }
    const all = GAL.mount.examples();
    const panels = spec.panels.map((x) => Object.assign({}, x, { found: all.get(x.example) }));
    const missing = panels.filter((x) => !x.found).map((x) => x.example);
    if (missing.length) { fail('it names examples the gallery does not have: ' + missing.join(', ')); return; }
    doc.title = spec.title + ' · Drishti Elements';
    /* every library of the manifest, as the gallery and the example frame load them (a row model or a chart kind comes from a library no
       example names) */
    const names = Object.keys(core.manifest().libraries).filter((n) => n !== 'drishti-kernel');
    names.reduce((at, n) => at.then(() => core.load(n).catch((e) => { state.errors.push(e.message); })), Promise.resolve())
      .then(() => draw(spec, panels)).catch((e) => fail(e && e.message ? e.message : String(e)));
  }

  function draw(spec, panels) {
    const G = GAL.mount.context({ mapsBase: new URL('../../vendor/echarts/maps/', location.href).href });
    rootEl.textContent = '';
    const source = h(doc, 'section', { cls: 'sx-source', attrs: { hidden: 'hidden', 'aria-label': 'The source of the whole showcase' } });
    const head = h(doc, 'header', { cls: 'sx-head' }, [
      h(doc, 'a', { cls: 'sx-back', attrs: { href: '../drishti_gallery.html#mode=home' }, text: '← The gallery' }),
      h(doc, 'div', { cls: 'sx-titles' }, [h(doc, 'h1', { text: spec.title }), h(doc, 'p', { cls: 'sx-sum', text: spec.summary || '' })]),
      h(doc, 'span', { cls: 'sx-sp' }),
      button('View source', 'view-source', (e) => { source.hidden = !source.hidden; e.target.setAttribute('aria-pressed', String(!source.hidden)); }, false),
      button('Light / dark', 'theme', () => core.setTheme(core.scheme(core.currentTheme(doc)) === 'light' ? 'terminal' : 'light', { persist: false })),
      button('High contrast', 'contrast', (e) => { const on = html.getAttribute('data-gx-contrast') !== 'high'; if (on) { html.setAttribute('data-gx-contrast', 'high'); } else { html.removeAttribute('data-gx-contrast'); } e.target.setAttribute('aria-pressed', String(on)); }, html.getAttribute('data-gx-contrast') === 'high'),
      button('Right to left', 'dir', (e) => { const on = html.getAttribute('dir') !== 'rtl'; if (on) { html.setAttribute('dir', 'rtl'); } else { html.removeAttribute('dir'); } e.target.setAttribute('aria-pressed', String(on)); }, html.getAttribute('dir') === 'rtl')]);
    const L = spec.layout || { columns: '1fr', areas: panels.map((x) => x.area) };
    const grid = h(doc, 'main', { cls: 'sx-grid', attrs: { 'aria-label': spec.title } });
    grid.style.gridTemplateColumns = L.columns;
    if (L.rows) { grid.style.gridTemplateRows = L.rows; }
    grid.style.gridTemplateAreas = L.areas.map((a) => '"' + a + '"').join(' ');
    rootEl.appendChild(head);
    if (spec.words) { rootEl.appendChild(h(doc, 'p', { cls: 'sx-words', text: spec.words })); }
    rootEl.appendChild(source);
    rootEl.appendChild(grid);
    const els = {}, mounted = [], whole = [];
    panels.forEach((x) => {
      const ex = x.found.example, demo = x.found.demo, i = x.found.index;
      const host = h(doc, 'div', { cls: 'sx-host', attrs: { 'data-example-id': ex.id } });
      if (GAL.mount.fills(ex, G)) { host.classList.add('sx-view'); host.style.height = (x.height || ex.height || 360) + 'px'; }   // a view fills a box of a known height
      const code = h(doc, 'div', { cls: 'sx-panel-code', attrs: { hidden: 'hidden' } });
      const texts = GAL.code.write(ex, G);
      const panel = h(doc, 'section', { cls: 'sx-panel', attrs: { 'aria-label': x.title, 'data-area': x.area } }, [
        h(doc, 'header', { cls: 'sx-panel-head' }, [h(doc, 'h2', { text: x.title }), h(doc, 'span', { cls: 'sx-sp' }),
          button('Source', 'panel-source', (e) => { if (!code.firstChild) { code.appendChild(codeBox(texts, x.title + ', source')); } code.hidden = !code.hidden; e.target.setAttribute('aria-pressed', String(!code.hidden)); }, false),
          h(doc, 'a', { cls: 'sx-link', attrs: { href: '../drishti_gallery.html#mode=docs&c=' + encodeURIComponent(demo.id) + '&tab=page&ex=' + i, 'data-action': 'open-playground' }, text: 'Open in playground' })]),
        code, host]);
      panel.style.gridArea = x.area;
      grid.appendChild(panel);
      const m = GAL.mount.example(host, ex, G);
      mounted.push(m);
      els[x.area] = m.element;
      whole.push('<!-- ' + x.title + ' (example ' + ex.id + ') -->\n' + texts.plain);
    });
    const data = {};
    panels.forEach((x) => Object.assign(data, G.dataOf(x.found.example)));
    if (spec.wire) { spec.wire(els, data); whole.push('<script>\n// the panels joined: elements by area, the shared data\nconst wire = ' + GAL.code.fnText(spec.wire, '') + ';\nwire(elementsByArea, data);\n</script>'); }
    source.appendChild(h(doc, 'h2', { text: 'The whole application' }));
    source.appendChild(codeBox({ plain: whole.join('\n\n') }, 'The whole application'));
    Promise.all(mounted.map((m) => m.ready)).then(() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)))).then(() => {
      state.problems = GAL.code.audit(rootEl).problems;
      state.status = 'ready';
      rootEl.setAttribute('data-ready', 'true');
    });
  }
}());

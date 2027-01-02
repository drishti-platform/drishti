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
/* The gallery : the live documentation of every component, an Elements app drawn with drishti-core.
   Two modes of one component, A the default:
     mode 'playground' : three panes: the searchable list of libraries and components with version and badge; the live component
       with its code tabs (web component, JavaScript, Sutra) written from the object it was given, and the status line
       (size, tests, accessibility); the options generated from the typed JSDoc, the event log;
     mode 'docs' : a documentation page per component: runnable examples with "Open in playground", the API generated from the
       JSDoc, the accessibility contract (the keys and the ARIA smoke check) and the library's changelog.
   Everything it says about a library comes from the catalogue (drishti_catalogue.js, generated with docs/API.md); the demos
   (drishti_gallery-demos*.js) run on the sample data and stand-in server of drishti_gallery-data.js, so the page needs no server and opens
   from the file system too (the maps then cannot read their shapes: a browser refuses file:// reads). The address keeps the state:
   #mode=docs&c=pivot&tab=api&o={"layout":"terminal"} (and &ex=2 for the third example of the Examples tab: each example has a Copy link button). window.__gallery is the instance (the browser test drives it). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const MODES = ['home', 'playground', 'docs'];
  const MODE_LABELS = { home: 'Home', playground: 'Playground', docs: 'Documentation' };
  const DOC_TABS = [['examples', 'Examples'], ['api', 'API'], ['a11y', 'Accessibility'], ['changelog', 'Changelog'], ['page', 'Playground page']];
  const BADGES = { none: ['ok', 'no server needed'], server: ['srv', 'needs a server'], licence: ['lic', 'needs a licensed module'] };
  /* the code tabs of an example written as a descriptor: the five forms (and its Sutra text when it has one) */
  const FORM_TABS = [['plain', 'JavaScript'], ['react', 'React'], ['vue', 'Vue'], ['angular', 'Angular'], ['svelte', 'Svelte']];
  const kebab = (n) => 'drishti:' + n.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase());

  class Gallery {
    /**
     * @param {HTMLElement} el where the gallery lives
     * @param {{mode: string, catalogue: Object, demos: Object[], elements: Object, data: Object, code: Object, mapsBase: string}} o
     */
    constructor(el, o) {
      this.el = el;
      this.doc = el.ownerDocument;
      this.o = o;
      this.E = o.elements;
      this.h = this.E.kernel.h;
      this.cat = o.catalogue;
      this.code = o.code;
      const order = (d) => this.cat.libraries.findIndex((l) => l.name === d.library);
      this.demos = o.demos.filter((d) => this.lib(d.library)).map((d, i) => [d, i]).sort((a, b) => order(a[0]) - order(b[0]) || a[1] - b[1]).map((x) => x[0]);
      this.values = {};
      this.mounted = [];
      this.events = [];
      this.downloads = [];
      this.memoStore = new Map();
      this.audits = {};
      const s = this.readAddress();
      this.mode = MODES.indexOf(s.mode) >= 0 ? s.mode : s.c ? 'playground' : (MODES.indexOf(o.mode) >= 0 ? o.mode : 'home');
      this.id = this.demos.some((d) => d.id === s.c) ? s.c : (this.demo(o.start || 'grid') || this.demos[0]).id;
      this.G = GAL.mount ? GAL.mount.context({ E: this.E, data: o.data, mapsBase: o.mapsBase, download: (name, content) => this.ctx.download(name, content) }) : null;
      this.codeTab = FORM_TABS.some((t) => t[0] === s.fw) ? s.fw : 'plain';
      this.docTab = DOC_TABS.some((t) => t[0] === s.tab) ? s.tab : 'examples';
      this.q = '';
      this.exAt = /^\d+$/.test(s.ex || '') ? { id: this.id, ex: Number(s.ex) } : null;       // a shared link names one example: the page opens on it
      if (s.o && this.demo()) { this.values[this.id] = Object.assign(this.initial(this.demo()), s.o); }
      this.ctx = this.makeContext();
      this.build();
      this.render();
    }

    /* ---- lookups ---- */
    lib(name) { return this.cat.libraries.find((l) => l.name === name) || null; }
    demo(id) { return this.demos.find((d) => d.id === (id || this.id)) || null; }
    module(file) { for (const l of this.cat.libraries) { const m = l.modules.find((x) => x.file === file); if (m) { return { lib: l, module: m }; } } return null; }
    constant(name) { for (const l of this.cat.libraries) { if (l.constants[name]) { return l.constants[name]; } } return []; }
    typeNames(d) { return [].concat(d.library, this.cat.libraries.map((l) => l.name)); }   // the demo's own libraries first, then every one
    typeLibs(d) { return this.typeNames(d).map((n) => this.lib(n)).filter(Boolean); }
    options(d) { return this.code.optionsOf(this.cat, this.typeNames(d), d.types || []); }
    eventNames(d) { return [].concat(...(d.events || []).map((c) => this.constant(c)), d.domEvents || []); }

    described(d) { return !!(GAL.mount && GAL.mount.isDescribed(d)); }

    /** The example the playground draws: the one a shared link named, else the first. */
    exampleIndex(d) { const i = this.exAt && this.exAt.id === d.id ? this.exAt.ex : 0; return d.examples && d.examples[i] ? i : 0; }

    /** A described example with the panel's values put in (they start as the example's own). */
    descriptorOf(d, v, i) { const x = d.examples[i === undefined ? this.exampleIndex(d) : i]; return GAL.mount.withValues(x, v, this.G, d.panel); }

    /** The panel's starting values of a described demo: its first example's own plain values of the typed options and the tag's attributes. */
    describedInitial(d) {
      const x = d.examples[this.exampleIndex(d)], v = {}, plainValue = (y) => y === null || ['string', 'number', 'boolean'].indexOf(typeof y) >= 0;
      if (x.component) { Object.keys(x.options || {}).forEach((k) => { if (plainValue(x.options[k])) { v[k] = x.options[k]; } }); return v; }
      const o = (x.element.props || {})[d.panel || 'options'] || {};
      Object.keys(x.element.attrs || {}).forEach((a) => { if (plainValue(x.element.attrs[a])) { v[a.replace(/-([a-z0-9])/g, (m, c) => c.toUpperCase())] = x.element.attrs[a]; } });
      Object.keys(o).forEach((k) => { if (plainValue(o[k])) { v[k] = o[k]; } });
      return v;
    }

    initial(d) {
      if (this.described(d)) { return this.describedInitial(d); }
      const v = {};
      (d.extra || []).forEach((x) => { const vals = this.extraValues(x) || []; v[x.name] = x.control.kind === 'switch' ? false : vals.length ? vals[0] : ''; });
      return Object.assign(v, d.values || {});
    }
    extraValues(x) { return typeof x.control.values === 'function' ? x.control.values(this.ctx) : x.control.values; }
    valuesOf(d) { if (!this.values[d.id]) { this.values[d.id] = this.initial(d); } return this.values[d.id]; }

    makeContext() {
      const self = this;
      return {
        E: this.E, core: Object.assign({}, this.E.kernel, this.E.values, this.E.visual, this.E.keys, this.E.resize, this.E.app), data: this.o.data, code: this.code, h: this.h, mapsBase: this.o.mapsBase, downloads: this.downloads,
        getRowId: (r) => r.ID,
        download: (name, content) => { self.downloads.push({ name: name, size: content && (content.size || content.length) }); self.log('download', { name: name }); },
        memo: (key, make) => { if (!self.memoStore.has(key)) { self.memoStore.set(key, make()); } return self.memoStore.get(key); },
        log: (name, detail) => self.log(name, detail)
      };
    }

    readAddress() {
      const out = {};
      const take = (s) => new URLSearchParams(s).forEach((v, k) => { out[k] = v; });
      try { take(this.doc.defaultView.location.search.slice(1)); take(this.doc.defaultView.location.hash.slice(1)); } catch (e) { /* no address */ }
      if (out.o) { try { out.o = JSON.parse(out.o); } catch (e) { out.o = null; } }
      return out;
    }

    writeAddress() {
      const w = this.doc.defaultView, d = this.demo();
      const p = new URLSearchParams();
      p.set('mode', this.mode);
      if (this.mode === 'home') { try { w.history.replaceState(null, '', '#' + p.toString()); } catch (e) { /* a file:// page */ } return; }
      p.set('c', this.id);
      if (this.mode === 'docs') { p.set('tab', this.docTab); }
      if (this.codeTab !== 'plain' && d && this.described(d)) { p.set('fw', this.codeTab); }
      if (this.exAt && d && this.exAt.id === d.id && this.exAt.ex) { p.set('ex', String(this.exAt.ex)); }
      if (d) {
        const init = this.initial(d), v = this.valuesOf(d), diff = {};
        Object.keys(v).forEach((k) => { if (v[k] !== init[k]) { diff[k] = v[k]; } });
        if (Object.keys(diff).length) { p.set('o', JSON.stringify(diff)); }
      }
      try { w.history.replaceState(null, '', '#' + p.toString()); } catch (e) { /* a file:// page in some browsers */ }
    }

    /* ---- the frame ---- */
    build() {
      const doc = this.doc, h = this.h;
      this.el.textContent = '';
      this.el.classList.add('gx');
      this.modeGroup = h(doc, 'span', { cls: 'gx-seg' });
      this.modes = new this.E.inputs_core.ButtonGroup(this.modeGroup, { label: 'Mode', mode: 'single', value: this.mode,
        buttons: MODES.map((m) => ({ label: MODE_LABELS[m], variant: 'bare', cls: 'gx-seg-btn', data: { mode: m, value: m } })) });
      this.modes.on('change', (e) => this.setMode(e.value));
      this.themeBtn = this.E.inputs_core.button(doc, { label: 'Light / dark', action: 'theme', onClick: () => this.toggleTheme() });
      const root = doc.documentElement, flag = (name, on) => { if (on) { root.setAttribute(name, 'rtl'); } else { root.removeAttribute(name); } };
      const C = this.E.kernel, isContrast = () => C.currentTheme(doc) === 'contrast';
      // high contrast is the kernel's theme "contrast"; off again, the theme before it comes back
      this.contrastBtn = this.E.inputs_core.button(doc, { label: 'High contrast', action: 'contrast', pressed: isContrast(),
        onClick: () => { const on = !isContrast(); if (on) { this.beforeContrast = C.currentTheme(doc); } C.setTheme(on ? 'contrast' : (this.beforeContrast && this.beforeContrast !== 'contrast' ? this.beforeContrast : 'terminal'), { persist: false }); this.contrastBtn.setAttribute('aria-pressed', String(on)); this.render(); } });
      this.dirBtn = this.E.inputs_core.button(doc, { label: 'Right to left', action: 'dir', pressed: root.getAttribute('dir') === 'rtl',
        onClick: () => { const on = root.getAttribute('dir') !== 'rtl'; flag('dir', on); this.dirBtn.setAttribute('aria-pressed', String(on)); this.render(); } });
      const top = h(doc, 'header', { cls: 'gx-top' }, [h(doc, 'span', { cls: 'gx-brand', text: 'DRISHTI' }), h(doc, 'span', { cls: 'gx-top-title', text: 'Elements · the gallery' }),
        h(doc, 'span', { cls: 'gx-train', text: 'release train ' + this.cat.elements }),
        this.modeGroup, h(doc, 'span', { cls: 'gx-sp' }), this.themeBtn, this.contrastBtn, this.dirBtn]);
      this.search = h(doc, 'input', { cls: 'gx-search', attrs: { type: 'search', placeholder: 'Search components…', 'aria-label': 'Search components' },
        on: { input: (e) => { this.q = e.target.value.trim().toLowerCase(); this.renderNav(); } } });
      this.navList = h(doc, 'div', { cls: 'gx-nav-list' });
      this.nav = h(doc, 'nav', { cls: 'gx-nav', attrs: { 'aria-label': 'Libraries and components' } }, [this.search, this.navList]);
      this.main = h(doc, 'main', { cls: 'gx-main', attrs: { tabindex: '-1' } });
      this.side = h(doc, 'aside', { cls: 'gx-side', attrs: { 'aria-label': 'Options and events' } });
      this.body = h(doc, 'div', { cls: 'gx-body' }, [this.nav, this.main, this.side]);
      this.el.appendChild(top);
      this.el.appendChild(this.body);
    }

    render() {
      this.unmount();
      this.el.setAttribute('data-mode', this.mode);
      this.modes.setValue(this.mode);
      this.renderNav();
      if (this.mode === 'home') { this.renderHome(); } else if (this.mode === 'playground') { this.renderPlayground(); } else { this.renderDocs(); }
      this.writeAddress();
    }

    setMode(mode) { if (MODES.indexOf(mode) >= 0 && mode !== this.mode) { this.mode = mode; this.render(); } }
    select(id) { if (id !== this.id) { this.id = id; this.events = []; this.render(); } }
    toggleTheme() { const C = this.E.kernel; C.setTheme(C.scheme(C.currentTheme(this.doc)) === 'light' ? 'terminal' : 'light', { persist: false }); this.contrastBtn.setAttribute('aria-pressed', 'false'); }

    /** Sets an option (or an example control) of the current component; the component and its code follow. */
    setOption(name, value) {
      const d = this.demo();
      this.valuesOf(d)[name] = value;
      this.log('option', { [name]: value });
      if (this.mode === 'playground') { this.unmount(); this.renderPlayground(); } else { this.render(); }
      this.writeAddress();
    }

    renderNav() {
      const doc = this.doc, h = this.h, q = this.q;
      this.navList.textContent = '';
      const hit = (t) => !q || t.toLowerCase().indexOf(q) >= 0;
      this.cat.libraries.forEach((l) => {
        const items = this.demos.filter((d) => d.library === l.name && (hit(d.title) || hit(l.name) || hit(d.summary || '')));
        if (!items.length) { return; }
        this.navList.appendChild(h(doc, 'section', { cls: 'gx-nav-lib', attrs: { 'aria-label': l.name } }, [
          h(doc, 'h2', { cls: 'gx-nav-head' }, [h(doc, 'span', { text: l.name }), h(doc, 'span', { cls: 'gx-ver', text: this.cat.elements }), this.badge(l.server)]),
          h(doc, 'ul', {}, items.map((d) => {
            const item = this.E.inputs_core.button(doc, { label: d.title, variant: 'bare', cls: 'gx-nav-item', data: { c: d.id }, attrs: { 'aria-current': d.id === this.id ? 'page' : null }, onClick: () => this.select(d.id) });
            item.appendChild(h(doc, 'span', { cls: 'gx-kind', text: d.kind === 'element' ? '</>' : 'fn', attrs: { 'aria-hidden': 'true' } }));
            return h(doc, 'li', {}, [item]);
          }))]));
      });
      if (!this.navList.children.length) { this.navList.appendChild(h(doc, 'p', { cls: 'gx-note', text: 'Nothing matches "' + q + '".' })); }
    }

    badge(server) { const b = BADGES[server] || BADGES.none; return this.h(this.doc, 'span', { cls: 'gx-badge gx-badge-' + b[0], text: b[1] }); }

    hero(d) {
      const doc = this.doc, h = this.h, l = this.lib(d.library), m = d.about ? this.module(d.about) : null;
      return h(doc, 'div', { cls: 'gx-hero' }, [
        h(doc, 'h1', { cls: 'gx-title' }, [d.title, h(doc, 'span', { cls: 'gx-hero-lib', text: l.name + ' ' + this.cat.elements }), this.badge(l.server)]),
        h(doc, 'p', { cls: 'gx-summary', text: d.summary || '' }),
        this.pageLinks(d),
        m && m.module.about ? h(doc, 'details', { cls: 'gx-about' }, [h(doc, 'summary', { text: 'From ' + m.module.file }), this.prose(m.module.about)]) : null]);
    }

    /** The demo's places on the docs site (the site keeps the gallery beside docs/): its component page or feature page, and its API reference. */
    pageLinks(d) {
      const doc = this.doc, h = this.h, x = this.described(d) ? d.examples[0] : null;
      const page = x && x.element ? '../docs/components/' + x.element.tag + '.html' : '../docs/features/' + d.library + '.html';
      return h(doc, 'p', { cls: 'gx-pagelinks' }, [h(doc, 'a', { attrs: { href: page, 'data-link': 'page' }, text: x && x.element ? 'Component page <' + x.element.tag + '>' : 'Feature page' }), ' · ',
        h(doc, 'a', { attrs: { href: '../docs/api/' + d.library + '.html', 'data-link': 'api' }, text: 'API reference' })]);
    }

    prose(text) {
      const doc = this.doc;
      const p = this.h(doc, 'p', { cls: 'gx-prose' });
      this.code.codeSpans(text).forEach((s) => p.appendChild(s.code ? this.h(doc, 'code', { text: s.text }) : doc.createTextNode(s.text)));
      return p;
    }

    /* ---- the landing page (drishti_gallery-home.js) ---- */
    renderHome() {
      this.side.textContent = '';
      this.side.hidden = true;
      this.evlog = null;
      GAL.renderHome(this, this.main);
    }

    /* ---- A: the playground ---- */
    renderPlayground() {
      const doc = this.doc, h = this.h, d = this.demo(), v = this.valuesOf(d);
      this.main.textContent = '';
      this.side.textContent = '';
      this.side.hidden = false;
      this.stage = h(doc, 'div', { cls: 'gx-stage', attrs: { 'data-demo': d.id, role: 'region', 'aria-label': d.title + ', live' } });
      this.status = h(doc, 'div', { cls: 'gx-status', attrs: { role: 'status' } });
      this.main.appendChild(this.hero(d));
      this.main.appendChild(this.stage);
      this.main.appendChild(this.codeBlock(d, v));
      this.main.appendChild(this.status);
      const m = this.mountDemo(d, v, this.stage);
      this.renderStatus(d, m);
      this.side.appendChild(this.optionsPanel(d, v));
      this.evlog = h(doc, 'ol', { cls: 'gx-evlog', attrs: { 'aria-label': 'Events', 'aria-live': 'off' } });
      this.side.appendChild(h(doc, 'section', { cls: 'gx-panel' }, [h(doc, 'h2', { text: 'Events' }), this.evlog]));
      this.renderLog();
      this.side.appendChild(this.docsLinks(d));
    }

    mountDemo(d, values, host, i) {
      const t0 = Date.now();
      let m;
      try {
        m = this.described(d) ? GAL.mount.example(host, this.descriptorOf(d, values, i), this.G) : d.mount(host, values, this.ctx);
      } catch (e) {
        host.appendChild(this.h(this.doc, 'p', { cls: 'gx-error', text: d.title + ' could not be drawn: ' + (e && e.message ? e.message : e) }));
        m = { target: host, element: host, ready: Promise.reject(e), destroy: () => {} };
        m.ready.catch(() => {});   // silent: the demo's own error shows in its frame; this stops an unhandled-rejection report
      }
      m.ms = Date.now() - t0;
      const offs = [];
      const names = this.eventNames(d);
      if (m.target && names.length) {
        names.forEach((n) => { const fn = (e) => { if (n !== 'rendered') { this.log(n, e.detail); } }; m.target.addEventListener(kebab(n), fn); offs.push(() => m.target.removeEventListener(kebab(n), fn)); });
      }
      m.off = () => offs.forEach((f) => f());
      this.mounted.push(m);
      return m;
    }

    unmount() { this.mounted.forEach((m) => { try { m.off(); m.destroy(); } catch (e) { /* already gone */ } }); this.mounted = []; }

    renderStatus(d, m) {
      const doc = this.doc, h = this.h, l = this.lib(d.library), t = l.tests;
      const audit = h(doc, 'span', { cls: 'gx-a11y', text: 'accessibility: checking…' });
      this.status.textContent = '';
      [h(doc, 'b', { text: l.name + ' ' + this.cat.elements }), h(doc, 'span', { text: 'bundle ' + this.code.sizeText(l.bundle.bytes) + ', ' + l.bundle.lines.toLocaleString('en-US') + ' lines; ES modules, no build step' }),
        h(doc, 'span', { text: 'tests: ' + t.node + ' in Node' + (t.browser.length ? ', ' + t.browser.join(', ') : '') + ', this gallery\'s browser file' }), audit,
        h(doc, 'span', { cls: 'gx-ms', text: 'drawn in ' + m.ms + ' ms' })].forEach((x) => this.status.appendChild(x));
      this.checkWhenReady(d, m, (r) => { audit.textContent = 'accessibility: ' + (r.problems.length ? r.problems.length + ' problems' : 'no problems') + ' (keyboard/ARIA smoke check of ' + r.checked + ' elements, ' + r.focusable + ' Tab stops)'; audit.classList.toggle('gx-bad', r.problems.length > 0); });
    }

    checkWhenReady(d, m, done) {
      const w = this.doc.defaultView;
      Promise.resolve(m.ready).catch(() => {}) /* silent: a failed demo is still captured as it shows */.then(() => new Promise((r) => w.requestAnimationFrame(() => w.requestAnimationFrame(r)))).then(() => {
        if (!m.target || !m.target.isConnected) { return; }
        const r = this.code.audit(m.target);
        this.audits[d.id] = r;
        done(r);
      });
    }

    codeTabs(d, i) {
      if (this.described(d)) { const x = d.examples[i === undefined ? this.exampleIndex(d) : i]; return FORM_TABS.concat(x.sutra ? [['sutra', 'Sutra']] : []); }
      return [['element', 'Web component'], ['js', 'JavaScript'], ['sutra', 'Sutra']];
    }

    snippets(d, v, i) {
      if (this.described(d)) {
        try { return this.code.write(this.descriptorOf(d, v, i), this.G); } catch (e) { const t = '// the code could not be written: ' + e.message; return { plain: t, react: t, vue: t, angular: t, svelte: t }; }
      }
      let c;
      if (d.code) { c = d.code(v, this.ctx); } else { c = this.code.elementCode(d.build(v, this.ctx)); }
      const out = { element: c.element || '// a function of ' + d.library + ': see the JavaScript tab', js: c.js || '' };
      const s = d.sutra ? d.sutra(v, this.ctx) : null;
      out.sutra = s || '# No Sutra panel kind draws this yet: use the web component or the JavaScript in a page.';
      return out;
    }

    codeBlock(d, v, i) {
      const doc = this.doc, h = this.h, tabs = this.codeTabs(d, i), code = this.snippets(d, v, i);
      const pid = 'gx-code-panel' + (i === undefined ? '' : '-' + i);
      if (!tabs.some((t) => t[0] === this.codeTab)) { this.codeTab = tabs[0][0]; }
      const pre = h(doc, 'pre', { cls: 'gx-code', attrs: { tabindex: '0', role: 'tabpanel', id: pid, 'aria-label': 'Code', 'data-form': '' } });
      const show = () => {
        pre.textContent = code[this.codeTab] || '';
        pre.setAttribute('data-form', this.codeTab);
        list.querySelectorAll('[role="tab"]').forEach((b) => { const on = b.dataset.tab === this.codeTab; b.setAttribute('aria-selected', String(on)); b.setAttribute('tabindex', on ? '0' : '-1'); });
      };
      const list = h(doc, 'div', { cls: 'gx-tabs', attrs: { role: 'tablist', 'aria-label': 'Code' } }, tabs.map((t) => this.E.inputs_core.button(doc, { label: t[1], variant: 'bare', cls: 'gx-tab', role: 'tab', data: { tab: t[0] }, attrs: { 'aria-controls': pid }, onClick: () => { this.codeTab = t[0]; show(); this.writeAddress(); } })));
      this.E.kernel.rovingTabindex(list, { selector: '[role="tab"]', onMove: (b) => { this.codeTab = b.dataset.tab; show(); this.writeAddress(); } });
      const copy = this.E.inputs_core.button(doc, { label: 'Copy', cls: 'gx-copy', action: 'copy', onClick: () => this.copy(code[this.codeTab]) });
      const box = h(doc, 'section', { cls: 'gx-codebox', attrs: { 'aria-label': 'Code' } }, [h(doc, 'div', { cls: 'gx-codehead' }, [list, copy]), pre]);
      show();
      return box;
    }

    copy(text) {
      const w = this.doc.defaultView;
      const done = () => { this.E.kernel.toast({ text: 'Copied', timeout: 1500 }); this.log('copied', { chars: text.length }); };
      try { w.navigator.clipboard.writeText(text).then(done, done); } catch (e) { done(); }
    }

    optionsPanel(d, v) {
      const doc = this.doc, h = this.h, rows = [];
      const control = (name, ctl, desc, typeText, def) => {
        const id = 'gx-opt-' + d.id + '-' + name;
        let input = null;
        const cur = v[name];
        if (ctl && ctl.kind === 'select') {
          const vals = typeof ctl.values === 'function' ? ctl.values(this.ctx) : ctl.values;
          const unset = cur === undefined || cur === '' ? [{ value: '', label: def !== undefined && def !== null ? '(default ' + def + ')' : '(not set)' }] : [];   // drishti-inputs' Select
          input = this.E.inputs_core.selectElement(doc, { label: name, options: unset.concat(vals.map((x) => ({ value: String(x), label: String(x) }))),
            value: unset.length ? '' : String(cur) }, { id: id, 'data-opt': name });
          input.component.on('change', (e) => this.setOption(name, e.value));
        } else if (ctl && ctl.kind === 'switch') {
          const on = cur === undefined ? this.code.defaultValue(def) === true : !!cur;
          input = h(doc, 'input', { attrs: { id: id, type: 'checkbox', 'data-opt': name, checked: on ? true : null }, on: { change: (e) => this.setOption(name, e.target.checked) } });
        } else if (ctl && (ctl.kind === 'number' || ctl.kind === 'text')) {
          input = h(doc, 'input', { attrs: { id: id, type: ctl.kind === 'number' ? 'number' : 'text', 'data-opt': name, value: cur === undefined ? '' : String(cur), placeholder: def || '' },
            on: { change: (e) => this.setOption(name, ctl.kind === 'number' ? (e.target.value === '' ? undefined : +e.target.value) : e.target.value) } });
        }
        return h(doc, 'div', { cls: 'gx-opt' + (input ? '' : ' gx-opt-code') }, [
          h(doc, 'div', { cls: 'gx-opt-head' }, [input ? h(doc, 'label', { text: name, attrs: { for: id } }) : h(doc, 'span', { cls: 'gx-opt-name', text: name }), input]),
          h(doc, 'div', { cls: 'gx-opt-type', text: typeText + (def !== undefined && def !== null ? ' = ' + def : '') }),
          desc ? h(doc, 'div', { cls: 'gx-opt-desc', text: desc }) : null]);
      };
      (d.extra || []).forEach((x) => rows.push(control(x.name, x.control, x.desc, 'example', undefined)));
      const opts = this.options(d);
      const typedRows = opts.map((p) => control(p.name, p.control, p.desc, p.type + ' · ' + p.from, p.default));
      return h(doc, 'section', { cls: 'gx-panel gx-options' }, [h(doc, 'h2', { text: 'Options' }),
        rows.length ? h(doc, 'h3', { cls: 'gx-sub', text: 'The example' }) : null].concat(rows,
        [opts.length ? h(doc, 'h3', { cls: 'gx-sub', text: 'Options, from the JSDoc of ' + Array.from(new Set(opts.map((p) => p.from))).join(' and ') }) : null], typedRows,
        [opts.length ? h(doc, 'p', { cls: 'gx-note', text: 'Options with no control (objects, functions) are set in code: they are in the code above.' }) : null]));
    }

    docsLinks(d) {
      const doc = this.doc, h = this.h;
      const file = (text, path) => h(doc, 'li', {}, [text + ' ', h(doc, 'code', { text: path })]);
      return h(doc, 'section', { cls: 'gx-panel' }, [h(doc, 'h2', { text: 'Docs' }), h(doc, 'ul', { cls: 'gx-links' }, [
        h(doc, 'li', {}, [this.E.inputs_core.button(doc, { label: 'This component\'s documentation page', variant: 'link', action: 'to-docs', onClick: () => this.setMode('docs') })]),
        file('API reference:', 'docs/API.md'), file('Libraries:', 'docs/LIBRARIES.md'), file('Design:', 'docs/DESIGN.md')])]);
    }

    log(name, detail) {
      let text = '';
      try { text = detail === undefined ? '' : typeof detail === 'string' ? detail : JSON.stringify(detail, (k, x) => (x && x.nodeType ? '<' + x.tagName + '>' : Array.isArray(x) && x.length > 6 ? x.slice(0, 6).concat(['… ' + x.length]) : x)); } catch (e) { text = String(detail); }
      this.events.unshift({ name: name, text: (text || '').slice(0, 160), at: new Date().toISOString().slice(11, 19) });
      this.events.length = Math.min(this.events.length, 60);
      if (this.evlog) { this.renderLog(); }
    }

    renderLog() {
      const doc = this.doc, h = this.h;
      this.evlog.textContent = '';
      if (!this.events.length) { this.evlog.appendChild(h(doc, 'li', { cls: 'gx-note', text: 'Use the component: what it emits appears here.' })); return; }
      this.events.slice(0, 30).forEach((e) => this.evlog.appendChild(h(doc, 'li', {}, [h(doc, 'span', { cls: 'gx-at', text: e.at }), h(doc, 'b', { text: e.name }), h(doc, 'span', { cls: 'gx-detail', text: e.text })])));
    }

    /* ---- B: the documentation page ---- */
    renderDocs() {
      const doc = this.doc, h = this.h, d = this.demo();
      this.main.textContent = '';
      this.side.textContent = '';
      this.side.hidden = true;
      this.evlog = null;
      this.main.appendChild(this.hero(d));
      const panel = h(doc, 'div', { cls: 'gx-docpanel', attrs: { role: 'tabpanel', id: 'gx-doc-panel', tabindex: '0' } });
      const list = h(doc, 'div', { cls: 'gx-tabs gx-doctabs', attrs: { role: 'tablist', 'aria-label': 'Documentation' } }, DOC_TABS.map((t) => this.E.inputs_core.button(doc, { label: t[1], variant: 'bare', cls: 'gx-tab', role: 'tab', selected: t[0] === this.docTab, data: { tab: t[0] }, attrs: { tabindex: t[0] === this.docTab ? '0' : '-1', 'aria-controls': 'gx-doc-panel' }, onClick: () => { if (this.docTab !== t[0]) { this.docTab = t[0]; this.render(); } } })));
      this.main.appendChild(list);
      this.main.appendChild(panel);
      if (this.docTab === 'examples') { this.renderExamples(d, panel); } else if (this.docTab === 'page') { GAL.renderPage(this, d, panel); } else if (this.docTab === 'api') { this.renderApi(d, panel); } else if (this.docTab === 'a11y') { this.renderA11y(d, panel); } else { this.renderChangelog(d, panel); }
    }

    renderExamples(d, panel) {
      const doc = this.doc, h = this.h, l = this.lib(d.library);
      if (this.described(d)) { this.renderDescribedExamples(d, panel); return; }
      (d.examples || [{ title: d.title, values: {} }]).forEach((ex, i) => {
        const v = Object.assign(this.initial(d), ex.values);
        const stage = h(doc, 'div', { cls: 'gx-stage gx-stage-ex', attrs: { 'data-demo': d.id, 'data-example': String(i) } });
        const card = h(doc, 'article', { cls: 'gx-example', attrs: { 'aria-label': ex.title, id: 'gx-ex-' + i } }, [h(doc, 'header', { cls: 'gx-ex-head' }, [h(doc, 'h2', { text: ex.title }), h(doc, 'span', { cls: 'gx-sp' }),
          this.E.inputs_core.button(doc, { label: 'Copy link', action: 'copy-link', title: 'Copy the address of this example', onClick: () => this.copy(this.exampleLink(d, i)) }),
          this.E.inputs_core.button(doc, { label: 'Open in playground', action: 'open-playground', onClick: () => { this.values[d.id] = v; this.mode = 'playground'; this.render(); } })]), stage,
          h(doc, 'pre', { cls: 'gx-code gx-code-ex', text: this.snippets(d, v).js, attrs: { tabindex: '0', 'aria-label': ex.title + ', JavaScript' } }),
          h(doc, 'footer', { cls: 'gx-ex-foot', text: 'runs in the browser · ' + BADGES[l.server][1] })]);
        panel.appendChild(card);
        this.mountDemo(d, v, stage);
      });
      this.showNamedExample(d);
    }

    /** The Examples tab of a described demo: each example live, its words, the five forms with Copy, a link, the playground and its frame page. */
    renderDescribedExamples(d, panel) {
      const doc = this.doc, h = this.h, l = this.lib(d.library), btn = this.E.inputs_core.button;
      d.examples.forEach((ex, i) => {
        const stage = h(doc, 'div', { cls: 'gx-stage gx-stage-ex', attrs: { 'data-demo': d.id, 'data-example': String(i), 'data-example-id': ex.id } });
        if (ex.height) { stage.style.minHeight = ex.height + 'px'; }
        const card = h(doc, 'article', { cls: 'gx-example', attrs: { 'aria-label': ex.title, id: 'gx-ex-' + i } }, [
          h(doc, 'header', { cls: 'gx-ex-head' }, [h(doc, 'h2', { text: ex.title }), h(doc, 'span', { cls: 'gx-sp' }),
            btn(doc, { label: 'Copy link', action: 'copy-link', title: 'Copy the address of this example', onClick: () => this.copy(this.exampleLink(d, i)) }),
            btn(doc, { label: 'Open in playground', action: 'open-playground', onClick: () => { this.exAt = { id: d.id, ex: i }; delete this.values[d.id]; this.mode = 'playground'; this.render(); } }),
            btn(doc, { label: 'Edit the code', action: 'edit-code', title: 'The example as a page you can edit, run in a sandbox', onClick: () => { this.exAt = { id: d.id, ex: i }; delete this.values[d.id]; this.docTab = 'page'; this.render(); } })]),
          ex.words ? this.prose(ex.words) : null, stage, this.codeBlock(d, {}, i),
          h(doc, 'footer', { cls: 'gx-ex-foot', text: 'runs in the browser · ' + BADGES[l.server][1] + ' · example ' + ex.id })]);
        panel.appendChild(card);
        this.mountDemo(d, {}, stage, i);
      });
      this.showNamedExample(d);
    }

    /**
     * Brings the example a shared link names to the top, once every example is on the page (a page still growing cannot scroll that far).
     * The browser's own restoring of the place is off for such a page: after a reload it would undo this.
     */
    showNamedExample(d) {
      const at = this.exAt && this.exAt.id === d.id ? this.exAt.ex : -1, card = this.doc.getElementById('gx-ex-' + at);
      if (!card) { return; }
      this.doc.defaultView.history.scrollRestoration = 'manual';
      card.scrollIntoView({ block: 'start' });
    }

    /** The address of one example of the Documentation page, to copy and share: this page, the component, the Examples tab and the example's place. */
    exampleLink(d, i) {
      const w = this.doc.defaultView, p = new URLSearchParams({ mode: 'docs', c: d.id, tab: 'examples', ex: String(i) });
      return w.location.href.split('#')[0] + '#' + p.toString();
    }

    typeTable(t) {
      const doc = this.doc, h = this.h;
      return h(doc, 'table', { cls: 'gx-table gx-api' }, [h(doc, 'caption', { text: t.name + (t.desc ? ': ' + t.desc : '') + ' (' + t.module + ')' }),
        h(doc, 'thead', {}, [h(doc, 'tr', {}, ['Option', 'Type', 'Default', 'What it does'].map((x) => h(doc, 'th', { text: x, attrs: { scope: 'col' } })))]),
        h(doc, 'tbody', {}, t.props.map((p) => h(doc, 'tr', {}, [h(doc, 'td', {}, [h(doc, 'code', { text: p.name })]), h(doc, 'td', {}, [h(doc, 'code', { text: p.type })]),
          h(doc, 'td', { text: p.default === null || p.default === undefined ? (p.optional ? '' : 'required') : p.default }), h(doc, 'td', { text: p.desc })])))]);
    }

    renderApi(d, panel) {
      const doc = this.doc, h = this.h, ls = this.typeLibs(d);
      (d.types || []).forEach((tn) => { const t = ls.reduce((found, l) => found || l.types.find((x) => x.name === tn), null); if (t) { panel.appendChild(this.typeTable(t)); } });
      const names = this.eventNames(d);
      if (names.length) {
        panel.appendChild(h(doc, 'h2', { text: 'Events' }));
        panel.appendChild(h(doc, 'p', { cls: 'gx-note', text: 'On the component\'s event bus by name, and as DOM events on its element (they bubble).' }));
        panel.appendChild(h(doc, 'table', { cls: 'gx-table gx-api' }, [h(doc, 'thead', {}, [h(doc, 'tr', {}, ['Event', 'DOM event'].map((x) => h(doc, 'th', { text: x, attrs: { scope: 'col' } })))]),
          h(doc, 'tbody', {}, names.map((n) => h(doc, 'tr', {}, [h(doc, 'td', {}, [h(doc, 'code', { text: n })]), h(doc, 'td', {}, [h(doc, 'code', { text: kebab(n) })])])))]));
      }
      const own = this.lib(d.library), mod = d.about;
      const bySource = (file) => [own].concat(this.typeLibs(d)).reduce((found, l) => found.length ? found : l.symbols.filter((s) => s.module === file), []);   // a module is found in the demo's own library (two libraries may each have a module of the same file name), else in the library its types come from now (the bullet bar moved to drishti-visual; an old name that is a pack holds its members' symbols)
      const syms = (d.aboutWith || []).concat([mod]).reduce((all, file) => all.concat(bySource(file)), []);
      if (syms.length) {
        panel.appendChild(h(doc, 'h2', { text: 'Functions and classes of ' + mod }));
        syms.forEach((s) => panel.appendChild(this.symbolBlock(s)));
      }
      panel.appendChild(h(doc, 'p', { cls: 'gx-note', text: 'Generated by tools/docs/elements_api.py from the typed JSDoc of ' + own.name + ' ' + this.cat.elements + ', the same source as docs/API.md (--check fails the build when a public symbol has no typed comment).' }));
    }

    symbolBlock(s) {
      const doc = this.doc, h = this.h;
      const sig = (n, args) => n + '(' + (args || []).join(', ') + ')';
      const fn = (title, x) => h(doc, 'div', { cls: 'gx-sym' }, [h(doc, 'h3', {}, [h(doc, 'code', { text: title })]), x.desc ? this.prose(x.desc) : null,
        x.params && x.params.length ? h(doc, 'ul', { cls: 'gx-params' }, x.params.map((p) => h(doc, 'li', {}, [h(doc, 'code', { text: p.name }), ' ', h(doc, 'span', { cls: 'gx-type', text: p.type }), p.desc ? ' ' + p.desc : '']))) : null,
        x.returns ? h(doc, 'p', { cls: 'gx-returns' }, ['Returns ', h(doc, 'code', { text: x.returns.type }), x.returns.desc ? ': ' + x.returns.desc : '']) : null]);
      if (s.kind === 'class') {
        return h(doc, 'div', { cls: 'gx-class' }, [fn('class ' + s.name, s)].concat(s.methods.map((m) => fn((m.name === 'constructor' ? 'new ' + s.name : (m.static ? 'static ' : '') + s.name + '.' + m.name) + '(' + m.args.join(', ') + ')', m))));
      }
      return fn(s.kind === 'function' ? sig(s.name, s.args) : s.name + (s.type ? ' : ' + s.type : ''), s);
    }

    renderA11y(d, panel) {
      const doc = this.doc, h = this.h;
      panel.appendChild(h(doc, 'h2', { text: 'The keyboard' }));
      (d.keys || []).forEach((file) => { const m = this.module(file); if (m) { panel.appendChild(h(doc, 'pre', { cls: 'gx-keys', text: m.module.about, attrs: { 'aria-label': 'Keys, from ' + file } })); } });
      if (d.functionKeys && this.E.grid_view && this.E.grid_view.FUNCTION_KEYS) {
        panel.appendChild(h(doc, 'table', { cls: 'gx-table' }, [h(doc, 'caption', { text: 'Function keys (the terminal layout\'s bar; FUNCTION_KEYS)' }),
          h(doc, 'thead', {}, [h(doc, 'tr', {}, ['Key', 'Does'].map((x) => h(doc, 'th', { text: x, attrs: { scope: 'col' } })))]),
          h(doc, 'tbody', {}, this.E.grid_view.FUNCTION_KEYS.map((k) => h(doc, 'tr', {}, [h(doc, 'td', {}, [h(doc, 'kbd', { text: k.key })]), h(doc, 'td', { text: k.label })])))]));
      }
      if (!(d.keys || []).length) { panel.appendChild(h(doc, 'p', { text: 'A function: no keys of its own. Every control it draws is a native button or input.' })); }
      panel.appendChild(h(doc, 'h2', { text: 'Roles, names and the smoke check' }));
      const out = h(doc, 'div', { cls: 'gx-audit', attrs: { 'aria-live': 'polite' }, text: 'Checking a live example…' });
      panel.appendChild(out);
      const stage = h(doc, 'div', { cls: 'gx-stage gx-stage-ex', attrs: { 'data-demo': d.id } });
      panel.appendChild(stage);
      const m = this.mountDemo(d, this.initial(d), stage);
      this.checkWhenReady(d, m, (r) => {
        out.textContent = '';
        out.appendChild(h(doc, 'p', { text: (r.problems.length ? r.problems.length + ' problems' : 'No problems') + ' in ' + r.checked + ' elements; ' + r.focusable + ' Tab stops. Roles: ' + Object.keys(r.roles).sort().map((k) => k + ' ' + r.roles[k]).join(', ') + '.' }));
        if (r.problems.length) { out.appendChild(h(doc, 'ul', {}, r.problems.map((p) => h(doc, 'li', { text: p.rule + ': ' + p.what })))); }
        out.appendChild(h(doc, 'p', { cls: 'gx-note', text: 'No axe is vendored: the gallery checks names, roles, ARIA attributes and references, ids, the Tab order and a grid\'s rows on every demo; the browser test adds the keys. Contrast is the theme\'s (Theme tokens).' }));
      });
    }

    renderChangelog(d, panel) {
      const doc = this.doc, h = this.h, l = this.lib(d.library);
      if (!l.changelog.length) { panel.appendChild(h(doc, 'p', { text: 'No entries yet.' })); return; }
      panel.appendChild(h(doc, 'table', { cls: 'gx-table gx-changelog' }, [h(doc, 'thead', {}, [h(doc, 'tr', {}, ['Version', 'Release', 'Changes'].map((x) => h(doc, 'th', { text: x, attrs: { scope: 'col' } })))]),
        h(doc, 'tbody', {}, l.changelog.map((c) => h(doc, 'tr', {}, [h(doc, 'td', { text: c.version || '' }), h(doc, 'td', { text: c.release }), h(doc, 'td', {}, [this.prose(c.text)])])))]));
      panel.appendChild(h(doc, 'p', { cls: 'gx-note', text: 'From the project CHANGELOG (one home): semantic versions per library; a released version never changes; a breaking change only in a new major.' }));
    }

    /** Ends the gallery: every demo unmounted. */
    destroy() { this.unmount(); this.el.textContent = ''; }
  }

  GAL.Gallery = Gallery;
  GAL.MODES = MODES;
  /**
   * Starts the gallery in an element with the page's libraries, catalogue, demos and data.
   * @param {HTMLElement} el
   * @param {Object} [o] mode ('playground', the default, or 'docs'), mapsBase (the map shapes' folder)
   * @returns {Gallery}
   */
  GAL.start = function (el, o) {
    return new Gallery(el, Object.assign({ mode: 'home', catalogue: GAL.catalogue, demos: GAL.demos, elements: NS.elements, data: GAL.data, code: GAL.code }, o));
  };
}(typeof window !== 'undefined' ? window : globalThis));

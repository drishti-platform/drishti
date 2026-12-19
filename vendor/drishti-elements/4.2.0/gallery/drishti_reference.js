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
/* The searchable API reference (drishti_reference.html). It reads the generated catalogue (drishti_catalogue.js: every library's functions,
   classes with their methods, constants, types and each type's options, written from the typed JSDoc), indexes it once and searches it as the
   reader types: every word must be found in a name, the library or the words, a name that starts with the query first. Static and offline: no
   server, no network. The search and the two filters are kept in the address (#q=grid&kind=option&lib=drishti-grid-view). The controls are
   Drishti Elements' own (the kernel's element maker, drishti-inputs-core's button). Drishti.reference holds the pure parts (the tests run them). */
(function (root) {
  'use strict';
  const KINDS = [['', 'Everything'], ['function', 'Functions'], ['class', 'Classes'], ['method', 'Methods'], ['type', 'Types'], ['option', 'Options'], ['constant', 'Constants']];
  const PAGE = 60;

  /** The catalogue as flat entries: {key, name, kind, lib, module, sig, desc, props, hay}. Libraries that are packs of others (legacy) are left out: their members are listed. */
  function entries(catalogue) {
    const out = [];
    const add = (e) => { e.hay = (e.name + ' ' + e.lib + ' ' + (e.module || '') + ' ' + (e.desc || '')).toLowerCase(); e.low = e.name.toLowerCase(); out.push(e); };
    (catalogue.libraries || []).filter((l) => !(l.legacy && l.legacy.length)).forEach((l) => {
      (l.symbols || []).forEach((s) => {
        const args = (s.args || []).join(', ');
        add({ name: s.name, kind: s.kind, lib: l.name, module: s.module, desc: s.desc || '', sig: s.kind === 'function' ? s.name + '(' + args + ')' + (s.returns && s.returns.type ? ' → ' + s.returns.type : '')
          : s.kind === 'constant' ? s.name + (s.type ? ': ' + s.type : '') : 'class ' + s.name, props: null });
        (s.methods || []).forEach((m) => {
          if (m.name === 'constructor') { return; }
          add({ name: s.name + '.' + m.name, kind: 'method', lib: l.name, module: s.module, desc: m.desc || '', props: null,
            sig: (m.static ? 'static ' : '') + s.name + '.' + m.name + '(' + (m.args || []).join(', ') + ')' + (m.returns && m.returns.type ? ' → ' + m.returns.type : '') });
        });
      });
      (l.types || []).forEach((t) => {
        add({ name: t.name, kind: 'type', lib: l.name, module: t.module, desc: t.desc || '', sig: 'type ' + t.name + ' = ' + t.type, props: t.props || [] });
        (t.props || []).forEach((p) => add({ name: t.name + '.' + p.name, kind: 'option', lib: l.name, module: t.module, desc: p.desc || '', props: null,
          sig: p.name + (p.optional ? '?' : '') + ': ' + p.type + (p.default !== null && p.default !== undefined ? ' = ' + p.default : '') }));
      });
      Object.keys(l.constants || {}).forEach((n) => add({ name: n, kind: 'constant', lib: l.name, module: '', desc: 'The values: ' + (l.constants[n] || []).join(', '), sig: n + ' = [' + (l.constants[n] || []).join(', ') + ']', props: null }));
    });
    return out;
  }

  /** The entries a search finds, best first: every word of the query in the entry; a name equal to the query, then one that starts with it, then one that has it. */
  function search(all, query, kind, lib) {
    const words = String(query || '').toLowerCase().split(/\s+/).filter(Boolean);
    const q = words.join(' ');
    const rank = (e) => (e.low === q ? 0 : e.low.indexOf(q) === 0 ? 1 : e.low.indexOf(q) >= 0 ? 2 : 3);
    return all.filter((e) => (!kind || e.kind === kind) && (!lib || e.lib === lib) && words.every((w) => e.hay.indexOf(w) >= 0))
      .map((e, i) => [e, i]).sort((a, b) => (words.length ? rank(a[0]) - rank(b[0]) : 0) || a[1] - b[1]).map((x) => x[0]);
  }

  const api = { entries: entries, search: search, KINDS: KINDS };
  if (typeof module !== 'undefined' && module.exports) { module.exports = api; }
  if (!root || !root.document) { return; }

  const NS = (root.Drishti = root.Drishti || {});
  NS.reference = api;
  const doc = root.document, E = NS.elements, K = E && E.kernel;
  const mount = doc.getElementById('reference');
  if (!mount || !K || !NS.gallery || !NS.gallery.catalogue) { return; }
  const h = K.h;
  const cat = NS.gallery.catalogue;
  const all = entries(cat);
  const libs = (cat.libraries || []).filter((l) => !(l.legacy && l.legacy.length)).map((l) => l.name);
  const state = { q: '', kind: '', lib: '', shown: PAGE };

  const read = () => { const p = new URLSearchParams(root.location.hash.slice(1)); state.q = p.get('q') || ''; state.kind = KINDS.some((k) => k[0] === p.get('kind')) ? p.get('kind') : ''; state.lib = libs.indexOf(p.get('lib')) >= 0 ? p.get('lib') : ''; };
  const write = () => {
    const p = new URLSearchParams();
    ['q', 'kind', 'lib'].forEach((k) => { if (state[k]) { p.set(k, state[k]); } });
    try { root.history.replaceState(null, '', p.toString() ? '#' + p.toString() : root.location.pathname + root.location.search); } catch (e) { /* a file:// page in some browsers */ }
  };
  read();

  const field = (label, input) => h(doc, 'label', {}, [label, input]);
  const box = h(doc, 'input', { attrs: { type: 'search', id: 'rf-q', autocomplete: 'off', spellcheck: 'false', placeholder: 'a name, an option, a word: grid rowModel' } });
  box.value = state.q;
  const kind = h(doc, 'select', { attrs: { id: 'rf-kind' } }, KINDS.map((k) => h(doc, 'option', { text: k[1], attrs: { value: k[0] } })));
  kind.value = state.kind;
  const lib = h(doc, 'select', { attrs: { id: 'rf-lib' } }, [h(doc, 'option', { text: 'Every library', attrs: { value: '' } })].concat(libs.map((n) => h(doc, 'option', { text: n, attrs: { value: n } }))));
  lib.value = state.lib;
  const bar = h(doc, 'div', { cls: 'rf-bar', attrs: { role: 'search' } }, [field('Search', box), field('Kind', kind), field('Library', lib)]);
  const status = h(doc, 'p', { cls: 'rf-note', attrs: { role: 'status', 'aria-live': 'polite' } });
  const list = h(doc, 'ol', { cls: 'rf-list', attrs: { 'aria-label': 'Results' } });
  const more = h(doc, 'div', { cls: 'rf-more' });

  function card(e) {
    const kids = [h(doc, 'h2', {}, [h(doc, 'code', { text: e.name }), h(doc, 'span', { cls: 'rf-kind', text: e.kind })]),
      h(doc, 'p', { cls: 'rf-where', text: e.lib + (e.module ? ' · ' + e.module : '') }), h(doc, 'p', { cls: 'rf-sig' }, [h(doc, 'code', { text: e.sig })])];
    if (e.desc) { kids.push(h(doc, 'p', { cls: 'rf-desc', text: e.desc })); }
    if (e.props && e.props.length) {
      kids.push(h(doc, 'table', { cls: 'rf-props' }, [h(doc, 'thead', {}, [h(doc, 'tr', {}, ['Option', 'Type', 'Default', 'What it does'].map((x) => h(doc, 'th', { text: x, attrs: { scope: 'col' } })))]),
        h(doc, 'tbody', {}, e.props.map((p) => h(doc, 'tr', {}, [h(doc, 'td', {}, [h(doc, 'code', { text: p.name })]), h(doc, 'td', {}, [h(doc, 'code', { text: p.type })]),
          h(doc, 'td', { text: p.default === null || p.default === undefined ? (p.optional ? '' : 'required') : p.default }), h(doc, 'td', { text: p.desc })])))]));
    }
    return h(doc, 'li', { cls: 'rf-item', attrs: { 'data-kind': e.kind } }, kids);
  }

  function draw() {
    const found = search(all, state.q, state.kind, state.lib), shown = found.slice(0, state.shown);
    list.textContent = '';
    shown.forEach((e) => list.appendChild(card(e)));
    status.textContent = found.length === 0 ? 'Nothing found: try fewer words, or the Everything kind.' : found.length + (found.length === 1 ? ' result' : ' results') + (found.length > shown.length ? ', the first ' + shown.length : '') + ' of ' + all.length + ' entries.';
    more.textContent = '';
    if (found.length > shown.length && NS.elements.inputs_core) {
      more.appendChild(NS.elements.inputs_core.button(doc, { label: 'Show ' + Math.min(PAGE, found.length - shown.length) + ' more', action: 'more', onClick: () => { state.shown += PAGE; draw(); } }));
    }
  }
  const change = () => { state.q = box.value.trim(); state.kind = kind.value; state.lib = lib.value; state.shown = PAGE; write(); draw(); };
  box.addEventListener('input', change);
  kind.addEventListener('change', change);
  lib.addEventListener('change', change);

  mount.textContent = '';
  mount.appendChild(h(doc, 'h1', { text: 'Drishti Elements ' + cat.elements + ': API reference' }));
  mount.appendChild(h(doc, 'p', { cls: 'rf-note', text: 'Every function, class, method, type, option and constant of every library, from the typed JSDoc. The address keeps your search, so a result list can be shared. Each library\'s own page is docs/api/<library>.md; the guides are docs/guides/.' }));
  [bar, status, list, more].forEach((n) => mount.appendChild(n));
  E.load('drishti-inputs-core').then(draw, draw);
  draw();
}(typeof window !== 'undefined' ? window : null));

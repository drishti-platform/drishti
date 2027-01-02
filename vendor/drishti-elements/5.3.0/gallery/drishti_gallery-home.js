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
/* The gallery's landing page (mode home, the default when the address names no component): a hero with the counts and one search, the showcases
   (full-width applications), then a card per demo with its thumbnail, grouped by family and filtered by family, library, "new in" the release
   train and the search. A card opens the demo's playground. The thumbnails are pictures of the demos taken by tools/docs/gallery_thumbs.py in a
   browser (gallery/thumbs/, listed with the source they were taken from in drishti_gallery-thumbs.js; never drawn by hand); a demo without one
   shows its family's mark. Everything is drawn with elements and text nodes (no markup strings). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});

  /* the families of the landing page, in order: a library belongs to the first whose test its name passes */
  const FAMILIES = [
    ['grid', 'Grid', /^drishti-(grid|tables)/], ['charts', 'Charts and maps', /^drishti-(chart|maps)/], ['inputs', 'Inputs and forms', /^drishti-inputs/],
    ['trees', 'Trees and timelines', /^drishti-tree/], ['graphs', 'Graphs', /^drishti-graph/], ['linked', 'Linked views', /^drishti-linked/],
    ['views', 'Views and pages', /^drishti-views/], ['events', 'Eventing', /^drishti-events/], ['data', 'Data', /^drishti-data/],
    ['designer', 'Designer', /^drishti-designer/], ['maths', 'Maths (preview)', /^drishti-math/], ['foundation', 'Foundation', /./]
  ];
  const familyOf = (lib) => FAMILIES.find((f) => f[2].test(lib || ''))[0];
  const MARKS = { grid: '▦', charts: '◔', inputs: '⌨', trees: '⋔', graphs: '⬡', linked: '⇄', views: '▤', events: '⚡', data: '⛁', designer: '✎', maths: '∑', foundation: '◇' };

  /** Whether a library is new in the release train (its since is the train's major.minor), or its demo says so. */
  function isNew(g, d) {
    if ((d.tags || []).indexOf('new') >= 0) { return true; }
    const l = g.lib(d.library), mm = String(g.cat.elements).split('.').slice(0, 2).join('.');
    return !!(l && l.since && String(l.since).split('.').slice(0, 2).join('.') === mm);
  }

  /**
   * Draws the landing page into the gallery's main column.
   * @param {Object} g the gallery
   * @param {HTMLElement} main
   * @returns {void}
   */
  GAL.renderHome = function (g, main) {
    const doc = g.doc, h = g.h, btn = g.E.inputs_core.button;
    const f = g.homeFilter = g.homeFilter || { q: '', family: '', library: '', fresh: false };
    const demos = g.demos, examples = demos.reduce((n, d) => n + ((d.examples || []).length || 1), 0);
    const thumbs = GAL.thumbs || {};
    main.textContent = '';
    const search = h(doc, 'input', { cls: 'gx-home-search', attrs: { type: 'search', placeholder: 'Search ' + demos.length + ' demos: a component, a feature, a library…', 'aria-label': 'Search the demos', value: f.q },
      on: { input: (e) => { f.q = e.target.value.trim().toLowerCase(); drawCards(); } } });
    main.appendChild(h(doc, 'section', { cls: 'gx-home-hero', attrs: { 'aria-labelledby': 'gx-home-title' } }, [
      h(doc, 'p', { cls: 'gx-home-kicker', text: 'Drishti Elements ' + g.cat.elements }),
      h(doc, 'h1', { cls: 'gx-home-title', attrs: { id: 'gx-home-title' }, text: 'The gallery' }),
      h(doc, 'p', { cls: 'gx-home-lead', text: g.cat.libraries.length + ' libraries, ' + demos.length + ' demos, ' + examples + ' live examples: every one runs in this page with no server, ' +
        'and shows its code as plain JavaScript, React, Vue, Angular and Svelte.' }),
      search,
      h(doc, 'div', { cls: 'gx-home-cta' }, [
        btn(doc, { label: 'Open the playground', action: 'home-playground', onClick: () => g.setMode('playground') }),
        btn(doc, { label: 'Documentation pages', variant: 'bare', action: 'home-docs', onClick: () => g.setMode('docs') }),
        (GAL.allShowcases ? GAL.allShowcases() : []).length ? btn(doc, { label: 'Showcases', variant: 'bare', action: 'home-showcases', onClick: () => { const s = doc.getElementById('gx-home-showcases'); if (s) { s.scrollIntoView({ block: 'start' }); } } }) : null])]));

    const shows = GAL.allShowcases ? GAL.allShowcases() : [];
    if (shows.length) {
      main.appendChild(h(doc, 'section', { cls: 'gx-home-shows', attrs: { id: 'gx-home-showcases', 'aria-label': 'Showcases' } }, [h(doc, 'h2', { text: 'Showcases' }),
        h(doc, 'p', { cls: 'gx-note', text: 'Whole applications made of the same examples, over one shared set of synthetic data; each panel shows its source.' }),
        h(doc, 'ul', { cls: 'gx-home-showlist' }, shows.map((s) => h(doc, 'li', {}, [h(doc, 'a', { cls: 'gx-home-show', attrs: { href: 'showcase/drishti_showcase.html#' + s.id, 'data-showcase': s.id } }, [
          thumbs['showcase-' + s.id] ? h(doc, 'img', { cls: 'gx-home-thumb', attrs: { src: 'thumbs/showcase-' + s.id + '.jpg', alt: '', loading: 'lazy', width: '320', height: '200' } }) : h(doc, 'span', { cls: 'gx-home-mark', text: '▣', attrs: { 'aria-hidden': 'true' } }),
          h(doc, 'b', { text: s.title }), h(doc, 'span', { cls: 'gx-home-sum', text: s.summary || '' })])])))]));
    }

    const present = FAMILIES.filter((fam) => demos.some((d) => familyOf(d.library) === fam[0]));
    const chips = h(doc, 'div', { cls: 'gx-home-chips', attrs: { role: 'group', 'aria-label': 'Family' } }, [['', 'All']].concat(present.map((x) => [x[0], x[1]])).map((x) =>
      btn(doc, { label: x[1], variant: 'bare', cls: 'gx-chip', pressed: f.family === x[0], data: { family: x[0] }, onClick: () => { f.family = x[0]; GAL.renderHome(g, main); } })));
    const libs = g.cat.libraries.filter((l) => demos.some((d) => d.library === l.name));
    const libSel = h(doc, 'select', { cls: 'gx-home-lib', attrs: { 'aria-label': 'Library' }, on: { change: (e) => { f.library = e.target.value; drawCards(); } } },
      [h(doc, 'option', { attrs: { value: '' }, text: 'Every library' })].concat(libs.map((l) => h(doc, 'option', { attrs: { value: l.name, selected: f.library === l.name ? true : null }, text: l.name }))));
    const fresh = h(doc, 'input', { attrs: { type: 'checkbox', id: 'gx-home-new', checked: f.fresh ? true : null }, on: { change: (e) => { f.fresh = e.target.checked; drawCards(); } } });
    main.appendChild(h(doc, 'div', { cls: 'gx-home-filters' }, [chips, libSel, h(doc, 'label', { cls: 'gx-home-new', attrs: { for: 'gx-home-new' } }, [fresh, ' New in ' + String(g.cat.elements).split('.').slice(0, 2).join('.')])]));
    const count = h(doc, 'p', { cls: 'gx-note gx-home-count', attrs: { role: 'status' } });
    const cards = h(doc, 'div', { cls: 'gx-home-groups' });
    main.appendChild(count);
    main.appendChild(cards);

    function hit(d) {
      if (f.family && familyOf(d.library) !== f.family) { return false; }
      if (f.library && d.library !== f.library) { return false; }
      if (f.fresh && !isNew(g, d)) { return false; }
      if (!f.q) { return true; }
      const text = [d.title, d.summary, d.library, d.id].concat((d.examples || []).map((x) => x.title || '')).join(' ').toLowerCase();
      return f.q.split(/\s+/).every((w) => text.indexOf(w) >= 0);
    }
    function card(d) {
      const fam = familyOf(d.library), t = thumbs[d.id];
      return h(doc, 'li', { cls: 'gx-card' }, [h(doc, 'a', { cls: 'gx-card-link', attrs: { href: '#mode=playground&c=' + encodeURIComponent(d.id), 'data-card': d.id },
        on: { click: (e) => { e.preventDefault(); g.id = d.id; g.events = []; g.mode = 'playground'; g.render(); } } }, [
        t ? h(doc, 'img', { cls: 'gx-card-thumb', attrs: { src: 'thumbs/' + d.id + '.jpg', alt: '', loading: 'lazy', width: '320', height: '200' } })
          : h(doc, 'span', { cls: 'gx-card-thumb gx-card-mark', text: MARKS[fam], attrs: { 'aria-hidden': 'true' } }),
        h(doc, 'span', { cls: 'gx-card-body' }, [
          h(doc, 'span', { cls: 'gx-card-title' }, [d.title, isNew(g, d) ? h(doc, 'span', { cls: 'gx-chip-new', text: 'new in ' + String(g.cat.elements).split('.').slice(0, 2).join('.') }) : null]),
          h(doc, 'span', { cls: 'gx-card-sum', text: d.summary || '' }),
          h(doc, 'span', { cls: 'gx-card-meta' }, [h(doc, 'code', { text: d.library }), ' · ' + ((d.examples || []).length || 1) + ' example' + (((d.examples || []).length || 1) === 1 ? '' : 's')])])])]);
    }
    function drawCards() {
      cards.textContent = '';
      const shown = demos.filter(hit);
      count.textContent = shown.length === demos.length ? demos.length + ' demos' : shown.length + ' of ' + demos.length + ' demos';
      present.forEach((fam) => {
        const mine = shown.filter((d) => familyOf(d.library) === fam[0]);
        if (!mine.length) { return; }
        cards.appendChild(h(doc, 'section', { cls: 'gx-home-group', attrs: { 'aria-label': fam[1], 'data-family': fam[0] } }, [h(doc, 'h2', {}, [fam[1] + ' ', h(doc, 'span', { cls: 'gx-note', text: String(mine.length) })]),
          h(doc, 'ul', { cls: 'gx-cards' }, mine.map(card))]));
      });
      if (!shown.length) { cards.appendChild(h(doc, 'p', { cls: 'gx-note', text: 'No demo matches. Clear the search or pick All.' })); }
    }
    drawCards();
  };
  GAL.homeFamilyOf = familyOf;
}(typeof window !== 'undefined' ? window : null));

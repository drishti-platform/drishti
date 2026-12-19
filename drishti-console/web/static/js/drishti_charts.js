/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
/* A view's panel charts, drawn by drishti-chart (Drishti Elements: PanelCharts, the same component the client renderer draws with). The
   server computes every figure; each panel carries its view model: line and area in data-chart, waterfall, histogram, scatter, candlestick,
   graph, donut and the map in data-xchart (panels.html), a surface in data-surface. Colours come from the theme's tokens, so a theme
   change redraws them. A chart whose data cannot be drawn says "No data available" and leaves the others alone; the "Data" table under
   each chart holds the same numbers for keyboards, screen readers and print. A point, a node or a place that names an entity opens it on
   click, through a link, so a workspace pane routes it like any other. This file only hosts the component: it says where the charts
   are, what each one's data is, and what a click on an entity does. */
(function () {
  'use strict';
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }   // drishti-core's base helper when the page has it; a page without it (the renderer, an embed) keeps the URL as it is
  var SELECTOR = '.chart[data-chart], .xchart[data-xchart], .surface[data-surface]';

  function lib() { return window.Drishti.elements && window.Drishti.elements.chart_panels; }
  /** A container's kind and data, from the attribute the server wrote. */
  function specOf(el) {
    var attr = el.hasAttribute('data-xchart') ? 'data-xchart' : el.hasAttribute('data-surface') ? 'data-surface' : 'data-chart';
    var text = el.getAttribute(attr);
    // the same attribute is the same object: a graph panel is drawn again only for new data (drishti-chart-panels), and a graph that lays itself out
    // changes its box, which draws every panel again; a data object made anew on each read would draw it again for ever
    if (el.__specText === text && el.__spec) { return el.__spec; }
    var data = JSON.parse(text) || {};
    var kind = attr === 'data-surface' ? 'surface' : attr === 'data-chart' ? (el.getAttribute('data-kind') === 'area' ? 'area' : 'line') : el.getAttribute('data-kind');
    el.__specText = text; el.__spec = { kind: kind, data: data };
    return el.__spec;
  }
  function open(el, link, options) {
    if (!link || !link.kind || !link.id) { return; }
    if (options && options.navigate) { options.navigate(link); return; }
    var a = document.createElement('a');
    a.href = window.Drishti.entityHref(link.kind, link.id) || '#';
    a.hidden = true;
    el.appendChild(a);
    a.click();                                   // bubbles: a workspace pane turns it into a selection (drishti_view.js)
    a.remove();
  }
  /** A map's clickable places listed under it, and its note (what is shaded, what is not on the map). */
  function places(el, list, note) {
    var n = el.parentNode && el.parentNode.querySelector('.xmap-note');
    if (n) { n.textContent = note || ''; n.hidden = !note; }
    var ul = el.parentNode && el.parentNode.querySelector('.xmap-list');
    if (!ul) { return; }
    ul.textContent = '';
    list.forEach(function (p) {
      var li = document.createElement('li'), a = document.createElement('a');
      a.className = 'lnk'; a.href = window.Drishti.entityHref(p.link.kind, p.link.id) || '#'; a.textContent = p.name;
      li.appendChild(a);
      if (p.text) { var s2 = document.createElement('span'); s2.className = 'mono'; s2.textContent = p.text; li.appendChild(s2); }
      ul.appendChild(li);
    });
    var det = ul.closest('details');
    if (det) { det.hidden = !list.length; }
  }
  /** The view's container whose box gives the theme (a shadow root's host, else the page). */
  function tokensFrom(root) { return function () { return root && root.host ? root.host : document.documentElement; }; }

  /** init(root, options): draws the panel charts under root (the document or a ShadowRoot) and keeps them right: a theme change (a
      drishti:theme event on root) draws them again, a change of size lays them out again. options.navigate(link) takes an entity click
      (default: a hidden link click, which a workspace pane or the element turns into a selection); options.glUrl the 3D engine (null:
      none). Returns {draw, update, dispose}. */
  function init(root, options) {
    options = options || {};
    var E = lib();
    if (!E) { return { draw: function () {}, update: function () {}, dispose: function () {} }; }
    var gl = null;
    var panels = new E.PanelCharts(root, {
      selector: SELECTOR, attr: 'data-chart', specOf: specOf, relayout: true, tokensFrom: tokensFrom(root),
      engine: function () { return window.echarts ? Promise.resolve(window.echarts) : Promise.reject(new Error('ECharts is not loaded')); },
      gl: options.glUrl === null ? null : function () {
        if (window.echarts && window.echarts.graphicGL) { return Promise.resolve(); }
        gl = gl || window.Drishti.elements.kernel.loadScript(options.glUrl || window.Drishti.elements.kernel.staticUrl('vendor/echarts-gl/echarts-gl.min.js'));
        return gl;
      },
      geo: function () {      // drishti-maps' geo helper, over the vendored shapes (an embed names where they are: Drishti.bi.mapsBase)
        var E = window.Drishti.elements, P = E.maps, given = window.Drishti.bi && window.Drishti.bi.mapsBase;
        // one helper for the folder: every map of the page shares its shapes and its one fetch (a helper without a folder is a new one each time, and each fetched the world again)
        if (P) { return Promise.resolve(P.geoHelper({ base: given || E.kernel.staticUrl('vendor/echarts/maps/') })); }
        return window.drishtiGeo ? Promise.resolve(window.drishtiGeo) : Promise.reject(new Error('drishti-maps is not loaded'));   // the frozen embed v1 loads drishti_geomap.js instead (it goes with that embed)
      },
      graph: function () { var G = window.Drishti.elements.graph_core; return G ? Promise.resolve(G) : window.Drishti.elements.kernel.load('drishti-graph-core'); },   // a graph panel: drishti-graph-core (the page's, or loaded when a view has one)
      report: function () { var R = window.Drishti.elements.chart_report; return R ? Promise.resolve(R) : window.Drishti.elements.kernel.load('drishti-chart-report'); },   // the one option builder of a donut, treemap, scatter, histogram, waterfall, line or area panel: drishti-chart-report (loaded by the first such panel; the loader skips the ECharts the page has)
      onLink: function (link, el) { open(el, link, options); },
      onPlaces: places
    });
    var again = function () { panels.draw(root); };
    var moved = function (e) { if (e.target && e.target.matches && e.target.matches(SELECTOR)) { panels.update(e.target); } };   // a live panel's next point (drishti_view.js)
    root.addEventListener('drishti:theme', again);
    root.addEventListener('drishti:chart-data', moved);
    again();
    return {
      draw: function (scope) { return panels.draw(scope && scope.querySelectorAll ? scope : root); },
      update: function (el) { return panels.update(el); },
      dispose: function () { root.removeEventListener('drishti:theme', again); root.removeEventListener('drishti:chart-data', moved); panels.dispose(); }
    };
  }

  var E0 = lib();
  var api = {
    tokens: function (root) { return E0 ? E0.panelTokens(root && root.host ? root.host : document.documentElement) : {}; },
    labelFit: E0 ? E0.labelFit : null,
    compact: E0 ? E0.panelCompact : null
  };
  var reg = (window.Drishti.modules = window.Drishti.modules || {});
  reg.charts = { init: init, tokens: api.tokens, labelFit: api.labelFit, compact: api.compact };
  var me = document.currentScript;
  if (!(me && me.hasAttribute('data-manual'))) {
    var page = init(document);
    window.Drishti.charts = { draw: page.draw, update: page.update, tokens: api.tokens, labelFit: api.labelFit, compact: api.compact };   // tokens..compact: for the table chart and tests: for the table chart and tests
  }
})();

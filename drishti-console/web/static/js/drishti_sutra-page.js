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
/* A console page drawn from its Sutra (core/sutra_pages.py, templates/sutra_page.html). The server bound the page's Sutra as the person and the
   ViewModel rides in the page; the Drishti Elements painter (drishti-views) draws it. Nothing of the page is drawn here except its head (the
   breadcrumb and the title the Sutra's `page:` asks of its chrome: the console's chrome is the console's). What a page needs code for is not
   written here: a page's host file registers a host kind (Drishti.pageHost.kinds[name] = {paint(body, panel, ctx)}) or a host action
   (Drishti.pageHost.actions[name] = function (effect, where)), and the files a form is given are kept by Drishti.pageHost.files (the painter
   never uploads one; the host's actions read them by the handle the form holds). Names from data go in as text nodes, never as HTML. */
(function (g) {
  'use strict';
  var D = (g.Drishti = g.Drishti || {});
  var root = document.querySelector('[data-sutra-page]');
  var data = document.getElementById('sutra-page-data');
  if (!root || !data) { return; }
  var view = JSON.parse(data.getAttribute('data-view'));
  var statusEl = root.querySelector('[data-sutra-page-status]');
  var kept = {};                         // handle -> File: what the painter's file fields were given
  var count = 0;

  var host = D.pageHost = {
    kinds: {},                           // name -> {paint(body, panel, ctx)}: the host kinds the page's module brings
    actions: {},                         // name -> function (effect, where): the host actions of the page's Sutra
    page: root.getAttribute('data-sutra-page'),
    example: root.getAttribute('data-sutra-example') || '',
    handle: null,
    /** The page's one status line (role=status). */
    say: function (text, bad) { statusEl.textContent = text; statusEl.classList.toggle('bad', !!bad); return statusEl; },
    /** The File a handle names (undefined for a handle the page did not make). */
    file: function (handle) { return kept[handle]; },
    ready: null                          // a promise: the page is drawn
  };

  /* The head the Sutra's `page:` asks for: the breadcrumb and the title. A link of the breadcrumb is a route of the console's one table. */
  function head() {
    var at = root.querySelector('[data-sutra-page-head]'), ask = view.page || {};
    at.textContent = '';
    var crumbs = Array.isArray(ask.breadcrumb) ? ask.breadcrumb : [];
    if (crumbs.length) {
      var nav = document.createElement('nav');
      nav.className = 'crumbs';
      nav.setAttribute('aria-label', 'Breadcrumb');
      crumbs.forEach(function (c, i) {
        if (i) { nav.appendChild(document.createTextNode(' · ')); }
        var to = c && c.link ? D.routeHref(c.link) : null, el = document.createElement(to ? 'a' : 'span');
        if (to) { el.href = to; }
        el.textContent = String((c && c.label) || '');
        nav.appendChild(el);
      });
      at.appendChild(nav);
    }
    var h = document.createElement('h1');
    h.textContent = String(ask.title || (view.title && view.title.id) || '');
    at.appendChild(h);
    (Array.isArray(ask.notices) ? ask.notices : []).forEach(function (n) {
      var p = document.createElement('p');
      p.className = 'asof-banner';
      p.setAttribute('role', 'status');
      p.textContent = String((n && n.text) || '');
      at.appendChild(p);
    });
  }

  function paint() {
    var into = root.querySelector('[data-sutra-page-view]');
    var hooks = D.hostOptions({ actions: host.actions });
    return D.elements.load('drishti-views').then(function () {
      var V = D.elements.views;
      Object.keys(host.kinds).forEach(function (name) { V.registerKind(name, host.kinds[name]); });
      host.handle = V.paint(into, view, {
        shadow: false, header: 'none', headingLevel: 1, panelLevel: 3, validate: 'warn', complete: true,
        links: hooks.links,
        host: Object.assign({}, hooks.host, {
          post: undefined,                                   // a form's effects run here (host actions), not through the entity page's form route
          file: function (file, meta) {                      // the painter hands the host the file and keeps only the handle
            count += 1;
            var handle = 'file:' + count + ':' + String((meta && meta.field) || '') + ':' + file.name;
            kept[handle] = file;
            return Promise.resolve(handle);
          }
        })
      });
      hooks.follow(host.handle);
      return host.handle.ready;
    });
  }

  head();
  /* after every script of the page ran (they are at the end of the body, before this event): the page's host files have registered their kinds and actions */
  function start() {
    host.ready = paint().then(function () { document.dispatchEvent(new CustomEvent('drishti:sutra-page', { detail: { page: host.page } })); },
      function (e) { host.say('This page could not be drawn: ' + (e && e.message ? e.message : 'the painter failed') + '. Reload the page.', true); });
  }
  if (document.readyState === 'loading') { document.addEventListener('DOMContentLoaded', start); } else { start(); }
})(typeof window !== 'undefined' ? window : globalThis);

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
/* My modules (templates/modules/mine.html): mounts drishti-modules' ModuleCards over the server's `mine` the page carries. A switch is the person's own
   activation (MM11): PUT /api/modules/mine/<id> {active}, which the server stores; it changes only what is listed, never what the person may open. */
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
(function () {
  'use strict';
  var root = document.querySelector('[data-my-modules]');
  var M = window.Drishti && window.Drishti.Modules;
  if (!root || !M) { return; }
  var mount = root.querySelector('[data-modules-mount]');
  if (root.getAttribute('data-state') === 'unavailable') {
    mount.appendChild(M.unavailableState(document, { title: 'My modules', needs: 'The server publishes the modules you may use as "mine" in GET /api/v1/modules.', endpoint: 'GET /api/v1/modules' }));
    return;
  }
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }
  var mine = JSON.parse(root.getAttribute('data-mine') || '[]').map(function (m) { return Object.assign({}, m, { landing: m.landing ? drishti_url(m.landing) : m.landing }); });
  var cards = new M.ModuleCards(document, {
    modules: mine,
    selfService: root.getAttribute('data-self-service') !== 'false',
    focus: root.getAttribute('data-focus') || '',
    onToggle: function (m, on) {
      var meta = document.querySelector('meta[name="csrf-token"]');
      return fetch(drishti_url('/api/modules/mine/' + encodeURIComponent(m.id)), {
        method: 'PUT', credentials: 'same-origin', headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': meta ? meta.getAttribute('content') : '' },
        body: JSON.stringify({ active: on })
      }).then(function (r) { return r.json().then(function (b) { if (!r.ok) { throw new Error(b.detail || ('The server refused (' + r.status + ')')); } return b; }); })
        .then(function (b) {
          (b.mine || []).forEach(function (n) { var o = mine.filter(function (x) { return x.id === n.id; })[0]; if (o) { o.active = !!n.active; } });
          return b.text;
        });
    },
    adminHref: root.getAttribute('data-admin') ? root.getAttribute('data-admin-href') : '',
    onOpen: function (m) { if (m.landing) { window.location.href = m.landing; } }
  });
  mount.appendChild(cards.element);
})();

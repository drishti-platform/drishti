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
/* The module switcher in the top bar (templates/terminal/_topbar.html): mounts drishti-modules' ModuleSwitcher over the lenses and the current lens the
   bar carries, and fetches the person's active modules the first time the list is opened (/api/modules/mine), so no page pays for them. A server that does
   not publish `mine` leaves the list to the lenses, with one sentence saying so. Ctrl+K opens it. */
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
(function () {
  'use strict';
  var host = document.querySelector('[data-module-switcher]');
  var M = window.Drishti && window.Drishti.Modules;
  if (!host || !M) { return; }
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }
  var lenses = JSON.parse(host.getAttribute('data-lenses') || '[]');
  var asked = false;
  var sw = new M.ModuleSwitcher(document, {
    current: { title: host.getAttribute('data-current') || '' },
    lenses: lenses,
    modules: [],
    onPick: function (p) { if (p.href) { window.location.href = drishti_url(p.href); } else if (p.kind === 'module') { window.location.href = drishti_url('/go?q=' + encodeURIComponent('MODULE ' + p.id + ' <GO>')); } },
    onMine: function () { window.location.href = drishti_url('/modules'); }
  });
  var open = sw.open.bind(sw);
  sw.open = function () {
    open();
    if (asked) { return; }
    asked = true;
    fetch(drishti_url('/api/modules/mine'), { credentials: 'same-origin', headers: { Accept: 'application/json' } }).then(function (r) {
      return r.ok ? r.json() : Promise.reject(r.status);
    }).then(function (d) { sw.setData({ modules: d.mine || [], note: '' }); }, function () { sw.setData({ note: 'Modules are not available on this server yet' }); });
  };
  host.appendChild(sw.element);
  M.bindSwitcherKey(document, sw);
})();

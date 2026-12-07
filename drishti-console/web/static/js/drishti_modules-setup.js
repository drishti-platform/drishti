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
/* The Shell's guided setup (templates/admin/modules_setup.html): drishti-modules' four steps with the current one marked, and the "not available on this
   server yet" state under a step the server does not answer. */
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
(function () {
  'use strict';
  var root = document.querySelector('[data-modules-setup]');
  var M = window.Drishti && window.Drishti.Modules;
  if (!root || !M) { return; }
  var steps = JSON.parse(root.getAttribute('data-steps') || '[]');
  var at = root.querySelector('[data-setup-steps]');
  at.appendChild(M.guidedSetup(document, { steps: steps, onStep: function (id) {
    var s = root.querySelector('[data-setup-' + (id === 'place' ? 'place' : 'section="setup-' + id + '"') + ']');
    if (s && s.scrollIntoView) { s.scrollIntoView({ block: 'nearest' }); }
  } }));
  root.querySelectorAll('[data-pending]').forEach(function (p) {
    var d = JSON.parse(p.getAttribute('data-pending') || '{}');
    if (p.getAttribute('data-pending-state') === 'error') { d.title = (d.title || 'This part') + ': the server did not answer'; d.needs = p.getAttribute('data-pending-detail'); }
    p.appendChild(M.unavailableState(document, { title: d.title || 'Not available', needs: d.needs }));
  });
})();

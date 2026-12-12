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
/* The host's settings for Drishti Elements (an external component, vendored under static/vendor/drishti-elements/<version>/;
   docs/architecture/THIN_CONSOLE_DESIGN.md), loaded by base.html straight after drishti-core's bundle: the one place the console's
   routes are told to Elements. The live-set client, the grid's pivot link and the data client read these endpoints (with none they
   say the feature is off); the loader learns Drishti's own library (drishti-insight), which lives
   under static/elements/, so a page may load it by name (a module's libraries come with the module). */
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
(function () {
  'use strict';
  var E = window.Drishti && window.Drishti.elements, core = E && E.kernel;
  if (!core || !core.configure) { return; }
  core.configure({ endpoints: { live: '/api/rdp', changes: '/api/changes', pivotPage: '/pivot', capabilities: '/api/v1/data/capabilities' } });
  var own = drishti_url('/static/elements/');          // drishti-kernel installed drishti_url (the console's URL sub-path)
  [['drishti-insight', ['drishti-kernel']]].forEach(function (l) {
    var short = l[0].replace('drishti-', '');
    core.register(l[0], { base: own, bundle: l[0] + '/drishti_' + short + '.js', requires: l[1], module: 'core' });
  });
})();

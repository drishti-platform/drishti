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
/* The Shell's first run on the empty Home (templates/landing.html): drishti-modules' emptyShell, and for an administrator the checklist (Place, Add, Grant,
   Check; the steps whose server side is not built say so). For a person with nothing granted: one sentence and a link to My modules. */
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
(function () {
  'use strict';
  var host = document.querySelector('[data-first-run]');
  var M = window.Drishti && window.Drishti.Modules;
  if (!host || !M) { return; }
  var d = JSON.parse(host.getAttribute('data-first-run-json') || '{}');
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }
  var product = document.body.dataset.product || 'this installation';
  if (d.admin) {
    host.appendChild(M.emptyShell(document, { title: 'No module is installed yet.', body: product + ' is running and is empty on purpose. You add the modules you need; each brings its data, words, screens and help. Nothing is downloaded.',
      actions: [{ label: 'Add modules', href: drishti_url(d.adminHref), primary: true }] }));
    host.appendChild(M.firstRunChecklist(document, { title: 'Get started', intro: 'Four steps from an empty ' + product + ' to a person with a module.',
      items: (d.items || []).map(function (i) { return { id: i.id, text: i.text, done: !!i.done, unavailable: !!i.unavailable, href: i.href ? drishti_url(i.href) : '' }; }) }));
  } else {
    host.appendChild(M.emptyShell(document, { title: 'Nothing is available to you yet.', body: 'Your administrator adds modules and grants them to roles. When one is yours, it appears in My modules.',
      actions: [{ label: 'My modules', href: drishti_url(d.mineHref || '/modules'), primary: true }] }));
  }
})();

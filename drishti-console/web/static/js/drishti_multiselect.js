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
/* A retired name, kept only as a loader. The multi-select is drishti-inputs' MultiSelect (Drishti Elements) since 2.9.11.e; the renderer
   1.2.0, whose released folder never changes, still loads js/multiselect.js before js/controls.js. So this file draws nothing: it adds
   the console's drishti-core and drishti-inputs bundles and the inputs' style sheet to the page (once, in order, before the scripts
   loaded after it), and the controls find the pickers. Deleted with the renderer 1.2.0 (Drishti Elements' docs/DESIGN.md, step 8). */
(function () {
  "use strict";
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }   // drishti-core's base helper when the page has it; a page without it (the renderer, an embed) keeps the URL as it is
  var me = document.currentScript, D = window.Drishti || {};
  if (!me || !me.src || (D.elements && D.elements.inputs_core)) { return; }
  var base = me.src.replace(/js\/(?:drishti_)?multiselect\.js.*$/, "");
  if (D.elements && D.elements.kernel) { base = D.elements.kernel.staticUrl(""); }   // a console page: the vendored Drishti Elements (an embed: its routes beside it)
  var v = /[?&]v=([^&]+)/.exec(me.src), q = v ? "?v=" + v[1] : "";
  try {
    var l = document.createElement("link");
    l.rel = "stylesheet"; l.href = drishti_url(base + "elements/drishti-inputs-core/drishti_inputs-core.css" + q);
    document.head.appendChild(l);
  } catch (e) { /* no style sheet: the pickers still work */ }
  ["elements/drishti-kernel/drishti_kernel.js", "elements/drishti-values/drishti_values.js", "elements/drishti-inputs-core/drishti_inputs_core.js"].forEach(function (p) {
    if (p.indexOf("kernel") > 0 && D.elements && D.elements.kernel) { return; }
    try {
      var s = document.createElement("script");
      s.src = drishti_url(base + p + q);
      s.async = false;
      document.head.appendChild(s);
    } catch (e) { /* a host that allows only its own trusted script URLs: the controls keep plain fields */ }
  });
})();

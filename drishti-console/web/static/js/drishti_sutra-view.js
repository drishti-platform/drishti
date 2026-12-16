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
/* The read-only Sutra page (/sutra/view): the Sutra text in drishti-inputs' CodeEditor (YAML colouring, line numbers), read-only, and the Copy button.
   Without the editor the server's <pre> stays: plain, still readable and copyable. */
/* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis);
(function () {
  'use strict';
  var root = document.querySelector('[data-sutra-view]');
  if (!root) { return; }
  var host = root.querySelector('[data-sv-code]'), pre = root.querySelector('[data-sv-text]'), text = pre.textContent;
  var I = Object.assign({}, window.Drishti && window.Drishti.elements && window.Drishti.elements.inputs_core,
    window.Drishti && window.Drishti.elements && window.Drishti.elements.inputs_code);
  if (I.CodeEditor) {
    host.textContent = '';
    new I.CodeEditor(host, { value: text, mode: 'yaml', readOnly: true, height: 'auto', maxHeight: 640, lineNumbers: true, lineWrapping: false, label: 'The Sutra text' });
  }
  var btn = root.querySelector('[data-sv-copy]');
  btn.addEventListener('click', function () {
    var say = function (t) { btn.lastChild.textContent = ' ' + t; setTimeout(function () { btn.lastChild.textContent = ' Copy'; }, t === 'Copied' ? 1200 : 3500); };
    if (navigator.clipboard) { navigator.clipboard.writeText(text).then(function () { say('Copied'); }, function () { say('Select the text and copy it'); }); }
    else { say('Select the text and copy it'); }     // plain http at a real address has no clipboard
  });
}());

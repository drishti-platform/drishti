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
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window */
/* The phone top bar's two sheets (templates/terminal/_topbar.html, static/css/drishti_phone-bar.css): the menu button opens navigation, the > button the command line, the more
 * button opens as-of / theme / search / account. One sheet at a time; a tap on the scrim, Escape, or a choice closes it and gives the focus back to
 * the button; Tab stays inside the open sheet; the buttons say whether they are expanded. Previous day asks the server for the day before the
 * picked one (the server rolls a weekend or holiday back). */
(function () {
  'use strict';
  var bar = document.querySelector('[data-phone-bar]');
  if (!bar) { return; }
  var scrim = document.querySelector('[data-phone-scrim]'), open = null, opener = null;
  var FOCUS = 'a[href], button:not([disabled]), input:not([disabled]):not([type=hidden]), select, [tabindex]:not([tabindex="-1"])';
  function sheetOf(name) { return document.getElementById(name === 'nav' ? 'tbpNav' : name === 'cmd' ? 'tbpCmd' : 'tbpMore'); }
  // the command sheet holds the page's ONE command form (same ids, same /go, same type-ahead): it is moved in while the sheet is open and back to its place when it closes
  var cmdForm = document.querySelector('form.cmd[data-command]'), cmdHome = cmdForm && cmdForm.parentNode, cmdNext = cmdForm && cmdForm.nextSibling;
  function cmdTo(sheet) {
    if (!cmdForm) { return; }
    if (sheet) { sheet.appendChild(cmdForm); } else if (cmdForm.parentNode !== cmdHome) { cmdHome.insertBefore(cmdForm, cmdNext && cmdNext.parentNode === cmdHome ? cmdNext : null); }
  }
  function buttons() { return bar.querySelectorAll('[data-phone-sheet]'); }
  function close(back) {
    if (!open) { return; }
    open.hidden = true; scrim.hidden = true;
    if (open.id === 'tbpCmd') { cmdTo(null); }
    buttons().forEach(function (b) { b.setAttribute('aria-expanded', 'false'); });
    var o = opener; open = null; opener = null;
    if (back !== false && o) { o.focus(); }
  }
  function show(btn) {
    var s = sheetOf(btn.getAttribute('data-phone-sheet')), same = open === s;
    close(false);
    if (same) { btn.focus(); return; }
    open = s; opener = btn; s.hidden = false; scrim.hidden = false;
    if (s.id === 'tbpCmd') { cmdTo(s); }
    btn.setAttribute('aria-expanded', 'true');
    var first = s.querySelector('.active, ' + FOCUS) || s;   // for the command sheet: the command input
    first.focus();
  }
  buttons().forEach(function (b) { b.addEventListener('click', function () { show(b); }); });
  scrim.addEventListener('click', function () { close(); });
  // Escape closes the open sheet (the one keymap); Tab stays in the sheet and its button (a listener on the sheet and on its buttons, not on the page)
  window.Drishti.keys.register({ id: 'phone.bar.close', keys: ['Escape'], scope: 'dialog', area: 'phone-bar', description: 'Close the menu sheet', typing: true,
    open: function () { return !!open; }, run: function () { close(); return false; } });
  function ring(e) {
    if (!open || e.key !== 'Tab' || e.defaultPrevented) { return; }
    var f = [].slice.call(open.querySelectorAll(FOCUS)).filter(function (x) { return x.getClientRects().length; }).concat([opener]);   // the sheet's controls, then its button: one ring
    var i = f.indexOf(document.activeElement);
    e.preventDefault();
    f[(i + (e.shiftKey ? -1 : 1) + f.length) % f.length].focus();
  }
  [].forEach.call(document.querySelectorAll('.tbp-sheet'), function (x) { x.addEventListener('keydown', ring); });
  buttons().forEach(function (b) { b.addEventListener('keydown', ring); });
  [].forEach.call(document.querySelectorAll('#tbpNav a, #tbpMore [data-theme-choice], #tbpMore [data-find-open]'), function (x) { x.addEventListener('click', function () { close(false); }); });
  var prev = document.querySelector('[data-phone-prev]'), form = document.querySelector('[data-phone-asof]');
  if (prev && form) {
    prev.addEventListener('click', function () {
      var d = new Date((form.d.value || prev.getAttribute('data-current') || new Date().toISOString().slice(0, 10)) + 'T12:00:00Z');
      d.setUTCDate(d.getUTCDate() - 1); form.d.value = d.toISOString().slice(0, 10); form.submit();
    });
  }
  window.addEventListener('resize', function () { if (open && window.innerWidth > 640) { close(false); } });
}());

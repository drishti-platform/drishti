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
/* Add and Remove of a module of the set (Admin -> Modules -> Available and the detail, and the Shell's setup): a click on an Add or Remove button opens one
   small form drawn with Drishti Elements' own helpers (the kernel's h and buttonEl): a reason (required, kept in the audit log), for Add an optional role to
   entitle, and Apply. The page's routes (POST /admin/api/modules/add and /remove) pass the change to the server's module set; its answer is said in its own
   words (a proposal on a production installation, "a cluster refuses" with DRS-1033, a package with a problem), and nothing is drawn as changed that the
   server did not say it changed. */
(function () {
  'use strict';
  var E = window.Drishti && window.Drishti.elements, K = E && E.libs && E.libs['drishti-kernel'];
  if (!K || !document.querySelector('[data-set-add], [data-set-remove]')) { return; }
  var h = K.h, buttonEl = K.buttonEl;
  function csrf() { var m = document.querySelector('meta[name="csrf-token"]'); return m ? m.getAttribute('content') : ''; }
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }

  function post(action, body) {
    return fetch(drishti_url('/admin/api/modules/' + action), {
      method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf() }, body: JSON.stringify(body)
    }).then(function (r) { return r.json().then(function (b) { if (!r.ok) { throw new Error(b.detail || ('The server refused (' + r.status + ')')); } return b; }); });
  }

  function formBox(from) {
    if (from.hasAttribute('data-set-remove')) {                   /* the detail (also drawn in the drawer): the form opens beside the button */
      var next = from.nextElementSibling;
      if (!next || !next.hasAttribute('data-set-form')) { next = h(document, 'div', { cls: 'mod-card', attrs: { 'data-set-form': '' } }); from.parentNode.insertBefore(next, from.nextSibling); }
      return next;
    }
    var scope = from.closest('[data-tab-panel], [data-setup-section]') || document;
    return scope.querySelector('[data-set-form]');
  }

  function open(action, module, from) {
    var box = formBox(from);
    if (!box) { return; }
    var adding = action === 'add';
    var said = h(document, 'p', { cls: 'drishti-moddrawer-said', attrs: { role: 'status', 'aria-live': 'polite' } });
    var why = h(document, 'input', { cls: 'drishti-moddrawer-reason', attrs: { type: 'text', maxlength: '500', placeholder: 'Reason (required, kept in the audit log)', 'aria-label': 'Reason for the change', required: true } });
    var role = adding ? h(document, 'input', { cls: 'drishti-moddrawer-reason', attrs: { type: 'text', maxlength: '120', placeholder: 'Role to entitle (optional)', 'aria-label': 'Role to entitle' } }) : null;
    var go = buttonEl(document, { cls: 'drishti-btn drishti-primary', text: adding ? 'Add' : 'Remove', attrs: { 'data-set-apply': action } });
    var cancel = buttonEl(document, { cls: 'drishti-btn', text: 'Cancel' });
    cancel.addEventListener('click', function () { box.hidden = true; });
    go.addEventListener('click', function () {
      var reason = String(why.value || '').trim();
      if (!reason) { said.textContent = 'A reason is needed.'; said.setAttribute('data-bad', '1'); why.focus(); return; }
      var body = { module: module, reason: reason };
      if (role && String(role.value || '').trim()) { body.entitle = String(role.value).trim(); }
      go.disabled = true;
      post(action, body).then(function (b) {
        said.textContent = String(b.message || (module + (adding ? ' added.' : ' removed.')));
        said.removeAttribute('data-bad');
        said.setAttribute('data-mode', String(b.mode || ''));
        go.disabled = false;
        why.value = '';
      }).catch(function (e) { said.textContent = String(e && e.message ? e.message : e); said.setAttribute('data-bad', '1'); go.disabled = false; });
    });
    box.textContent = '';
    [h(document, 'h3', { text: (adding ? 'Add ' : 'Remove ') + module }),
     h(document, 'label', {}, [h(document, 'span', { text: 'Reason ' }), why])].concat(role ? [h(document, 'label', {}, [h(document, 'span', { text: 'Entitle ' }), role])] : [],
     [h(document, 'div', { cls: 'mod-strip' }, [go, cancel]), said]).forEach(function (n) { box.appendChild(n); });
    box.hidden = false;
    why.focus();
  }

  document.addEventListener('click', function (e) {
    var a = e.target.closest('[data-set-add]');
    if (a) { open('add', a.getAttribute('data-set-add'), a); return; }
    var r = e.target.closest('[data-set-remove]');
    if (r) { open('remove', r.getAttribute('data-set-remove'), r); }
  });
})();

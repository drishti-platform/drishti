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
/* Admin → Modules → Access (templates/admin/modules.html): a click on a cell (a role, or Everyone) of the modules x roles table opens one small form
   drawn with Drishti Elements' own helpers (the kernel's h and buttonEl): Grant or Deny (Everyone: On or Off), a reason (required, kept in the audit log and shown
   in Activity) and Apply. The page's route (POST /admin/api/modules/access) passes the change to the server's one Admin API; the cell and the Activity table
   are then drawn from its answer. A deny of a module that others require says which, once, before it is applied. */
(function () {
  'use strict';
  var table = document.querySelector('[data-access-table]');
  var box = document.querySelector('[data-access-form]');
  var E = window.Drishti && window.Drishti.elements, K = E && E.libs && E.libs['drishti-kernel'];
  if (!table || !box || !K) { return; }
  var h = K.h, buttonEl = K.buttonEl;
  function csrf() { var m = document.querySelector('meta[name="csrf-token"]'); return m ? m.getAttribute('content') : ''; }
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }
  function words(grantee) { return grantee === 'role:*' ? 'Everyone' : 'the role ' + grantee.slice(5); }

  function post(module, grantee, enabled, reason) {
    return fetch(drishti_url('/admin/api/modules/access'), {
      method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf() },
      body: JSON.stringify({ module: module, grantee: grantee, enabled: enabled, reason: reason })
    }).then(function (r) { return r.json().then(function (b) { if (!r.ok) { throw new Error(b.detail || ('The server refused (' + r.status + ')')); } return b; }); });
  }

  /* the table's cell after a change; a grant also grants what the module requires, so those rows are drawn too */
  function draw(module, grantee, enabled, rows) {
    (rows && rows.length ? rows : [module]).forEach(function (id) {
      var tr = table.querySelector('tr[data-access="' + id + '"]');
      if (!tr) { return; }
      var everyone = grantee === 'role:*';
      var td = everyone ? tr.querySelector('[data-everyone]') : tr.querySelector('td[data-role="' + grantee.slice(5) + '"]');
      if (!td) { return; }
      var state = everyone ? (enabled ? 'granted' : 'none') : (enabled ? 'granted' : 'denied');
      td.setAttribute('data-state', state);
      var b = td.querySelector('button');
      if (b) { b.textContent = everyone ? (enabled ? 'on' : 'off') : state; }
      var note = tr.querySelector('[data-access-default]');
      if (note) { note.remove(); }
    });
  }

  function activity(module, grantee, enabled, reason) {
    var body = document.querySelector('[data-activity-table] tbody');
    if (!body) { return; }
    var none = body.querySelector('[data-activity-none]');
    if (none) { none.closest('tr').remove(); }
    var now = new Date().toISOString().slice(0, 19).replace('T', ' ');
    var tr = h(document, 'tr', {}, [h(document, 'td', { cls: 'mono', text: now }), h(document, 'td', { cls: 'mono', text: '' }),
      h(document, 'td', { text: enabled ? 'module-grant' : 'module-deny' }), h(document, 'td', { cls: 'mono', text: module }),
      h(document, 'td', { text: grantee + ' | ' + reason })]);
    body.insertBefore(tr, body.firstChild);
  }

  function open(module, grantee, current) {
    var everyone = grantee === 'role:*';
    var tr = table.querySelector('tr[data-access="' + module + '"]');
    var dependents = ((tr && tr.getAttribute('data-dependents')) || '').split(',').filter(Boolean);
    var said = h(document, 'p', { cls: 'drishti-moddrawer-said', attrs: { role: 'status', 'aria-live': 'polite' } });
    var why = h(document, 'input', { cls: 'drishti-moddrawer-reason', attrs: { type: 'text', maxlength: '500', placeholder: 'Reason (required, kept in the audit log)', 'aria-label': 'Reason for the change', required: true } });
    var choice = null;
    function pick(on, btn, other) {
      choice = on;
      btn.classList.add('drishti-primary'); btn.setAttribute('aria-pressed', 'true');
      other.classList.remove('drishti-primary'); other.setAttribute('aria-pressed', 'false');
      said.textContent = !on && !everyone && dependents.length ? module + ' is required by ' + dependents.join(', ') + ': they keep their own entitlement, but ' + module + ' stops for this role.' : '';
      said.removeAttribute('data-bad');
    }
    var yes = buttonEl(document, { cls: 'drishti-btn', text: everyone ? 'Everyone on' : 'Grant', attrs: { 'data-access-choice': 'grant', 'aria-pressed': 'false' } });
    var no = buttonEl(document, { cls: 'drishti-btn', text: everyone ? 'Everyone off' : 'Deny', attrs: { 'data-access-choice': 'deny', 'aria-pressed': 'false' } });
    yes.addEventListener('click', function () { pick(true, yes, no); });
    no.addEventListener('click', function () { pick(false, no, yes); });
    var go = buttonEl(document, { cls: 'drishti-btn drishti-primary', text: 'Apply', attrs: { 'data-access-apply': '' } });
    var cancel = buttonEl(document, { cls: 'drishti-btn', text: 'Cancel' });
    cancel.addEventListener('click', function () { box.hidden = true; });
    go.addEventListener('click', function () {
      var reason = String(why.value || '').trim();
      if (choice === null) { said.textContent = 'Choose ' + (everyone ? 'on or off' : 'Grant or Deny') + '.'; said.setAttribute('data-bad', '1'); return; }
      if (!reason) { said.textContent = 'A reason is needed.'; said.setAttribute('data-bad', '1'); why.focus(); return; }
      go.disabled = true;
      post(module, grantee, choice, reason).then(function (b) {
        draw(module, grantee, choice, b.rows);
        activity(module, grantee, choice, reason);
        var dep = (b.dependents || []).length ? ' Required by ' + b.dependents.join(', ') + ': their own entitlement is unchanged.' : '';
        said.textContent = module + ' ' + (choice ? 'granted to ' : 'denied to ') + words(grantee) + '.' + dep;
        said.removeAttribute('data-bad');
        go.disabled = false;
        why.value = '';
      }).catch(function (e) { said.textContent = String(e && e.message ? e.message : e); said.setAttribute('data-bad', '1'); go.disabled = false; });
    });
    box.textContent = '';
    [h(document, 'h3', { text: module + ' for ' + words(grantee) }),
     h(document, 'p', { cls: 'text-muted-d', text: 'Now: ' + current + '.' + (everyone ? '' : ' A deny wins over the person\'s other roles.') }),
     h(document, 'div', { cls: 'mod-strip' }, [yes, no]),
     h(document, 'label', {}, [h(document, 'span', { text: 'Reason ' }), why]),
     h(document, 'div', { cls: 'mod-strip' }, [go, cancel]), said].forEach(function (n) { box.appendChild(n); });
    box.hidden = false;
    why.focus();
  }

  table.addEventListener('click', function (e) {
    var b = e.target.closest('[data-access-pick]');
    if (!b || !table.contains(b)) { return; }
    var td = b.closest('td');
    open(b.getAttribute('data-module'), b.getAttribute('data-grantee'), (td && td.getAttribute('data-state')) || 'none');
  });
})();

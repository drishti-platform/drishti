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
(function (g) {
  'use strict';
  /* A value shown once (an action contract's `once`, e.g. a new API token's text). The server sends it only in the confirmed submit answer, as
     the top-level member once: {label, value}. The host takes it out of the answer BEFORE the answer goes anywhere else (the painter, page
     state, application state, events, drafts, history), then shows it in its own dialog: the label, the value in a read-only field, Copy (the
     clipboard on the person's click only), "Copy it now: you won't see it again." and Close. Closing, Escape, or leaving the page (pagehide,
     popstate, hashchange) clears the field and the variable and removes the dialog. Nothing is logged, stored (local or session storage, the
     URL) or kept in a variable after that, and a page cannot reach the dialog: it is the host's, outside the painted page. */
  var D = g.Drishti = g.Drishti || {};
  var open = null;                                         /* the one dialog showing, or null */

  function csrf() { var m = g.document.querySelector('meta[name="csrf-token"]'); return m ? m.getAttribute('content') : ''; }
  function basePath(p) { return typeof g.drishti_url === 'function' ? g.drishti_url(p) : p; }

  /* The answer without `once`, and the value apart: {answer, once} where once is {label, value} or null. Never changes the answer it is given. */
  function strip(answer) {
    if (!answer || typeof answer !== 'object' || !Object.prototype.hasOwnProperty.call(answer, 'once')) { return { answer: answer, once: null }; }
    var out = {};
    Object.keys(answer).forEach(function (k) { if (k !== 'once') { out[k] = answer[k]; } });
    var o = answer.once;
    var once = o && typeof o === 'object' && typeof o.value === 'string' && o.value
      ? { label: typeof o.label === 'string' && o.label ? o.label : 'Shown once', value: o.value } : null;
    return { answer: out, once: once };
  }

  function close() {
    if (!open) { return; }
    var d = open;
    open = null;
    d.field.value = '';
    d.field = null;
    ['pagehide', 'popstate', 'hashchange'].forEach(function (ev) { g.removeEventListener(ev, close); });
    if (d.root) { d.root.removeEventListener('keydown', d.key); }
    if (d.root.parentNode) { d.root.parentNode.removeChild(d.root); }
  }

  function el(tag, cls, text) {
    var e = g.document.createElement(tag);
    if (cls) { e.className = cls; }
    if (text != null) { e.textContent = text; }
    return e;
  }

  /* Shows {label, value} in the host's dialog; a second value closes the first. */
  function show(once) {
    close();
    var root = el('div', 'dg-once');
    root.setAttribute('role', 'dialog');
    root.setAttribute('aria-modal', 'true');
    root.setAttribute('aria-labelledby', 'dg-once-title');
    var box = el('div', 'dg-once-box');
    var title = el('h2', 'dg-once-title', once.label);
    title.id = 'dg-once-title';
    var field = el('input', 'dg-once-value');
    field.type = 'text';
    field.readOnly = true;
    field.value = once.value;
    field.setAttribute('autocomplete', 'off');
    field.setAttribute('spellcheck', 'false');
    field.setAttribute('aria-label', once.label);
    var warn = el('p', 'dg-once-warn', "Copy it now: you won't see it again.");
    var said = el('p', 'dg-once-said');
    said.setAttribute('role', 'status');
    var copy = el('button', 'dg-once-copy', 'Copy');
    copy.type = 'button';
    var done = el('button', 'dg-once-close', 'Close');
    done.type = 'button';
    copy.addEventListener('click', function () {
      if (!open || !open.field) { return; }
      var c = g.navigator && g.navigator.clipboard;
      if (!c || typeof c.writeText !== 'function') { open.field.select(); said.textContent = 'Select the text and copy it.'; return; }
      c.writeText(open.field.value).then(function () { said.textContent = 'Copied.'; }, function () { said.textContent = 'Not copied: select the text and copy it.'; });
    });
    done.addEventListener('click', close);
    box.appendChild(title); box.appendChild(field); box.appendChild(warn); box.appendChild(said); box.appendChild(copy); box.appendChild(done);
    root.appendChild(box);
    var key = function (e) { if (e && e.key === 'Escape') { close(); } };
    open = { root: root, field: field, key: key };
    ['pagehide', 'popstate', 'hashchange'].forEach(function (ev) { g.addEventListener(ev, close); });
    root.addEventListener('keydown', key);
    g.document.body.appendChild(root);
    if (typeof field.focus === 'function') { field.focus(); }
  }

  /* The answer as the rest of the page may see it: `once` taken out and, when it carries a value, shown in the host's dialog. */
  function take(answer) {
    var s = strip(answer);
    if (s.once) { show(s.once); }
    return s.answer;
  }

  /* POSTs to the console's edge for an action (path: 'confirm' or ''), never cached; resolves {ok, status, body} with `once` already taken. */
  function post(name, path, body) {
    var url = basePath('/api/genui/actions/' + encodeURIComponent(name) + (path ? '/' + path : ''));
    return g.fetch(url, { method: 'POST', credentials: 'same-origin', cache: 'no-store',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf() }, body: JSON.stringify(body || {}) })
      .then(function (r) { return r.json().catch(function () { return {}; }).then(function (b) { return { ok: r.ok, status: r.status, body: take(b) }; }); });
  }

  /* the one door to an action's confirm and submit: frozen and not writable, so no other script of the page can put its own in its place */
  var once = Object.freeze({
    strip: strip,
    take: take,
    showing: function () { return !!open; },
    close: close,
    confirm: function (name, body) { return post(name, 'confirm', body); },
    submit: function (name, body) { return post(name, '', body); }
  });
  var had = Object.getOwnPropertyDescriptor(D, 'once');
  if (!had || had.configurable) { Object.defineProperty(D, 'once', { value: once, writable: false, configurable: false, enumerable: true }); }
}(window));

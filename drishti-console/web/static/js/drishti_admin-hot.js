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
/* Admin -> Caches -> Hot memory: pin, unpin, load and evict (admin only; the server audits and refuses in its own words), then reload. */
(function () {
  'use strict';
  var root = document.querySelector('[data-hot]');
  if (!root) { return; }
  var status = root.querySelector('[data-hot-status]');
  function call(method, action, params, done) {
    var q = Object.keys(params).filter(function (k) { return params[k]; }).map(function (k) { return k + '=' + encodeURIComponent(params[k]); }).join('&');
    status.textContent = 'Working…';
    fetch(drishti_url('/admin/api/hot/' + action + (q ? '?' + q : '')), { method: method })
      .then(function (r) { return r.json().then(function (d) { return { ok: r.ok, d: d }; }); })
      .then(function (res) {
        status.textContent = res.ok ? done(res.d) : Drishti.drsMessage(res.d);
        if (res.ok) { window.setTimeout(function () { window.location.reload(); }, 1200); }
      })
      .catch(function (err) { status.textContent = 'Failed: ' + err; });
  }
  function evictText(d) { return 'Evicted ' + d.deleted + ' entries (' + d.marked + ' marked, in use, removed when released).'; }
  root.addEventListener('click', function (e) {
    var b = e.target.closest('[data-hot-act]');
    if (b) {
      var tr = b.closest('[data-hot-row]'), act = b.getAttribute('data-hot-act');
      var p = { target: tr.getAttribute('data-target'), date: tr.getAttribute('data-date') };
      if (act === 'pin') { call('POST', 'pin', p, function (d) { return 'Pinned ' + d.target + ' ' + d.date + ' (' + d.pinned + ').'; }); }
      else if (act === 'unpin') { call('POST', 'unpin', p, function (d) { return 'Unpinned ' + d.target + ' ' + d.date + '.'; }); }
      else if (act === 'evict') {
        p.module = tr.getAttribute('data-module'); p.variant = tr.getAttribute('data-variant');
        if (!window.confirm('Evict ' + p.target + ' ' + p.date + ' (' + (p.variant || 'base') + ') from hot memory? It is rebuilt from the lake when next needed.')) { return; }
        call('DELETE', 'entries', p, evictText);
      }
      return;
    }
    if (e.target.closest('[data-hot-load]')) {
      var t = window.prompt('Target to load (for example var):'); if (!t) { return; }
      var d = window.prompt('Business date (YYYY-MM-DD):'); if (!d) { return; }
      var v = window.prompt('Variant (empty for base):') || '';
      call('POST', 'load', { target: t, date: d, variant: v }, function (r) { return 'Loading ' + r.target + ' ' + r.date + ' (' + r.state + ').'; });
      return;
    }
    if (e.target.closest('[data-hot-delete-filter]')) {
      var f = root.querySelector('[data-hot-filter]'), p2 = {};
      ['module', 'target', 'date', 'variant'].forEach(function (k) { p2[k] = f.elements[k].value; });
      if (!p2.module && !p2.target && !p2.date && !p2.variant) { status.textContent = 'Filter first: name a module, target, date or variant to delete.'; return; }
      if (!window.confirm('Evict every hot entry matching this filter? They are rebuilt from the lake when next needed.')) { return; }
      call('DELETE', 'entries', p2, evictText);
    }
  });
})();

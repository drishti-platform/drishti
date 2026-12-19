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
  function closeLoad() {
    var f = root.querySelector('[data-hot-load-form]');
    if (!f.hidden) { f.hidden = true; var b = root.querySelector('[data-hot-load]'); if (b) { b.focus(); } }
  }
  // Keyboard: Enter in the load form loads, Escape closes it and returns focus to the Load… button.
  root.addEventListener('keydown', function (e) {
    var f = e.target.closest && e.target.closest('[data-hot-load-form]');
    if (!f) { return; }
    if (e.key === 'Escape') { e.preventDefault(); closeLoad(); }
    else if (e.key === 'Enter' && e.target.tagName === 'INPUT') { e.preventDefault(); f.querySelector('[data-hot-load-go]').click(); }
  });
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
      var lf = root.querySelector('[data-hot-load-form]'); lf.hidden = !lf.hidden;
      if (!lf.hidden) { var first = lf.querySelector('input, select'); if (first) { first.focus(); } }
      return;
    }
    if (e.target.closest('[data-hot-load-cancel]')) { closeLoad(); return; }
    if (e.target.closest('[data-hot-load-go]')) {
      var lf2 = root.querySelector('[data-hot-load-form]'), g = function (k) { var el = lf2.elements[k]; return el ? el.value.trim() : ''; };
      if (!g('target') || !g('date')) { status.textContent = 'Name the target and the business date to load.'; return; }
      call('POST', 'load', { target: g('target'), date: g('date'), variant: g('variant'), at: g('at') }, function (r) {
        return r.scheduled ? 'Scheduled ' + r.target + ' ' + r.date + ' at ' + r.at + ' (' + r.scheduled + ').' : 'Loading ' + r.target + ' ' + r.date + ' (' + r.state + ').'; });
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

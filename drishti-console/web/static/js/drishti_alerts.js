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
/* Notifications on every signed-in page: one bell in the top bar counts what is new for you, and each new thing shows as a toast (and a
   system notification when the browser allows). Alerts (rules that fired) and notices (a share sent to you, ARCHITECTURE.md §31, Decision 10)
   arrive on the same live connection; the count starts from the inbox's unread notices (GET /api/inbox/count) and the bell opens the
   inbox (Alt+I does too). The inbox page tells this file when it marks notices read (drishti:unread). Not loaded inside workspace panes. */
(function () {
  'use strict';
  var bell = document.querySelector('[data-bell]');
  if (!bell || !window.Drishti.Channel || document.querySelector('[data-embed]')) { return; }
  var count = 0, badge = bell.querySelector('[data-bell-count]');
  // the toasts: drishti-core's tray (a live region); a burst shows three toasts and one "N more on the bell"
  var tray = new window.Drishti.elements.kernel.ToastTray({ className: 'toasts', max: 3, timeout: 9000,
    more: { href: drishti_url('/inbox'), className: 'toast-a sev-info notice toast-more', html: function (n) { return '<b>+' + n + '</b> more on the bell'; } } });
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }
  function show() { badge.textContent = String(count); badge.hidden = count <= 0; }
  window.Drishti.Channel.subscribe('alerts', { hello: onHello, notice: onNotice, switches: onSwitches, modules: onModules, edit: onEdit });   // on the tab's one live connection (drishti_channel.js)
  // the server's first event on the feed: from here on alerts, notices and write-back edits reach this tab (the bell says so to tests and tools)
  function onHello() { bell.setAttribute('data-alerts-live', ''); }
  fetch(drishti_url('/api/inbox/count'), { headers: { Accept: 'application/json' }, credentials: 'same-origin' })
    .then(function (r) { return r.ok ? r.json() : { unread: 0 }; })
    .then(function (j) { count += (j && j.unread) || 0; show(); })
    .catch(function () { /* the count is a convenience */ });
  document.addEventListener('drishti:unread', function (e) { count = e.detail; });
  /* Admin -> Functions changed what is on (docs/guides/ADMIN_GUIDE.md): a page of a kind now off is drawn again (the server says "not active"),
     the not-active page of a command now on too, and links to a kind now off stop being links at once. Other pages hear it as drishti:switches. */
  function onSwitches(d) {
    var kinds = (d && d.kinds) || [], commands = (d && d.commands) || [];
    var page = document.querySelector('[data-view][data-kind]'), off = document.querySelector('[data-command-off]');
    if ((page && kinds.indexOf(page.getAttribute('data-kind')) >= 0) || (off && commands.indexOf(off.getAttribute('data-command-off')) < 0)) {
      window.location.reload();
      return;
    }
    kinds.forEach(function (k) {
      document.querySelectorAll('a[href^="' + window.Drishti.pagePrefix() + k + '/"]').forEach(function (a) {
        var s = document.createElement('span');
        s.className = 'lnk-off'; s.textContent = a.textContent; s.title = 'Not active: an administrator turned this command off';
        a.replaceWith(s);
      });
    });
    document.dispatchEvent(new CustomEvent('drishti:switches', { detail: d }));
  }
  /* A grant, a deny or the person's own activation changed what they may list (the server's `modules` event, on every node): the console forgets this
     person's cached answer (POST /api/modules/refresh, on every worker) and draws the page again, so menus, type-ahead, Home and My modules follow at once
     instead of after ui.user_cache_seconds. Nothing of the person is kept in the page; other pages hear it as drishti:modules. */
  function onModules(d) {
    var m = document.querySelector('meta[name="csrf-token"]');
    document.dispatchEvent(new CustomEvent('drishti:modules', { detail: d }));
    fetch(drishti_url('/api/modules/refresh'), { method: 'POST', credentials: 'same-origin', headers: { 'X-CSRF-Token': m ? m.getAttribute('content') : '' } })
      .then(function () { if (!document.querySelector('[data-modules-keep]')) { window.location.reload(); } })
      .catch(function () { /* the next page asks again within the cache window */ });
  }
  /* Write-back (ADMIN_GUIDE.md 18.5): your own change's steps as a toast (and to the review sheet that follows it); a change applied to the
     record this page shows says "changed by A. Sinha just now" (the name only for who may see the edit history; the page's live view
     brings the new values, masked for this reader). Everything else hears it as drishti:edit. */
  function onEdit(d) {
    document.dispatchEvent(new CustomEvent('drishti:edit', { detail: d }));
    var page = document.querySelector('[data-view][data-kind]');
    var here = page && ((page.getAttribute('data-kind') === d.kind && page.getAttribute('data-id') === d.entity)
      || (page.getAttribute('data-kind') === d.pageKind && page.getAttribute('data-id') === d.pageId));
    var href = window.Drishti.entityHref(d.kind, d.entity) || window.Drishti.pagePath(d.kind, d.entity);
    if (d.mine && ['applied', 'refused', 'conflicted', 'rejected', 'approved', 'confirmed', 'refused-at-source'].indexOf(d.type) >= 0) {
      var what = { applied: 'was applied', refused: 'was refused', conflicted: 'is conflicted: the record moved', rejected: 'was rejected',
        approved: 'was approved', confirmed: 'was confirmed by the source', 'refused-at-source': 'was refused by the source' }[d.type];
      toast('sev-' + (d.type === 'applied' || d.type === 'approved' || d.type === 'confirmed' ? 'info' : 'warn') + ' notice', href,
        '<b>Your change to ' + esc(d.kind) + ' ' + esc(d.entity) + ' ' + what + '</b>' + (d.reason ? '<br>' + esc(d.reason) : ''));
    }
    if (here && (d.type === 'applied' || d.type === 'withdrawn-overlay' || d.type === 'refused-at-source')) {
      var editing = document.querySelector('section.pnl[data-editing], [data-wb-sheet][open]');
      var words = (d.type === 'applied' ? 'Changed' : 'A correction was withdrawn') + (d.mine ? ' by you' : d.by ? ' by ' + d.by : '') + ' just now';
      // a page whose source streams gets the new values in its live frames; any other page of the current date is drawn again (its
      // values read with your masks), unless you are editing on it: then it says so and leaves your work alone
      if (!editing && !page.hasAttribute('data-live') && !page.hasAttribute('data-static')) {
        try { sessionStorage.setItem('drishti-edit-mark', JSON.stringify({ kind: page.getAttribute('data-kind'), id: page.getAttribute('data-id'), text: words })); } catch (e) { /* a convenience */ }
        window.location.reload();
        return;
      }
      editMark(page, words + (editing ? ': it changed while you edited; check your values before you save' : ''));
    }
  }
  function editMark(page, text) {
    var mark = document.querySelector('[data-edit-mark]');
    if (!mark) {
      mark = document.createElement('p'); mark.className = 'asof-banner'; mark.setAttribute('data-edit-mark', ''); mark.setAttribute('role', 'status');
      page.prepend(mark);
    }
    mark.textContent = text;
  }
  (function () {                                       // the mark of a change that drew this page again
    var page = document.querySelector('[data-view][data-kind]'), m = null;
    try { m = JSON.parse(sessionStorage.getItem('drishti-edit-mark') || 'null'); sessionStorage.removeItem('drishti-edit-mark'); } catch (e) { m = null; }
    if (page && m && m.kind === page.getAttribute('data-kind') && m.id === page.getAttribute('data-id')) { editMark(page, m.text); }
  }());
  function toast(cls, href, html) { tray.show({ className: cls, href: drishti_url(href), html: html }); }
  function onNotice(n) {
    count++; show();
    var alertPath = (n.type === 'alert' || n.type === 'notice') && typeof n.id === 'string' && n.id.charAt(0) === '/' && n.id.charAt(1) !== '/' ? n.id : '';       // an alert on a number: the path it opens
    var run = n.type === 'bi-run' ? String(n.entityId || n.id || '') : '';                 // a BI run finished (ARCHITECTURE.md §28 3.5): it opens where its result is drawn
    var href = run ? drishti_url('/bi/run/') + encodeURIComponent(run) : alertPath ? alertPath : n.shareId ? drishti_url('/share/') + encodeURIComponent(n.shareId) : (n.access && n.kind && n.id && window.Drishti.entityHref(n.kind, n.id) ? window.Drishti.entityHref(n.kind, n.id) : drishti_url('/inbox'));
    var label = run ? (/^Run\b/.test(n.title || '') ? '' : 'Run') : n.type || 'notice';       // "Run finished: …" needs no second "Run"
    toast('toast-a sev-info notice', href, (label ? '<b>' + esc(label) + '</b> ' : '') + esc(n.title) + (n.excerpt ? ' <span class="toast-x">\u201c' + esc(n.excerpt) + '\u201d</span>' : ''));
    if (window.Notification && Notification.permission === 'granted') {
      try { new Notification((document.body.getAttribute('data-product') || document.title) + ' \u00b7 ' + (n.type || 'notice'), { body: n.title }); } catch (err) { /* not available */ }
    }
  }
  window.Drishti.keys.register({ id: 'inbox.open', keys: ['Alt+I'], scope: 'global', group: 'Go to', description: 'Your inbox: what people sent you',
    run: function () { window.location.href = drishti_url('/inbox'); } });
  bell.addEventListener('click', function () {
    if (window.Notification && Notification.permission === 'default') { Notification.requestPermission(); }
  });
})();

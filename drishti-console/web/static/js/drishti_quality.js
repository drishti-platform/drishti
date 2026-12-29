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
/* The inbox page and the no-access page (ARCHITECTURE.md §31, Inbox): marking notices read (one, all, or by opening one), keeping the bell's
/* Data quality (quality.html) and the Issues inbox (issues.html), DATA_QUALITY.md section 6. The pages are drawn by the console from the
   server's quality and issues APIs; this file only acts: Check again, Place a hold, Release (a dialog, a bottom sheet on a phone, with the
   four-eyes note), a rule's words opened in place, and in the inbox the chosen issue in a drawer (facts, actions, thread). Every refusal is
   shown in the server's words; nothing is decided here. */
(function () {
  'use strict';
  function api(method, path, body) {
    var o = { method: method, credentials: 'same-origin', headers: { Accept: 'application/json' } };
    if (body !== undefined) { o.headers['Content-Type'] = 'application/json'; o.body = JSON.stringify(body); }
    return fetch(path, o).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (b) { return { ok: r.ok, status: r.status, b: b }; });
    });
  }
  function problem(r) { return (r.b && (r.b.detail || r.b.code)) || ('The server answered ' + r.status); }
  function say(node, text, bad) { if (node) { node.textContent = text; node.classList.toggle('bad', !!bad); } }
  function el(tag, cls, text) { var e = document.createElement(tag); if (cls) { e.className = cls; } if (text != null) { e.textContent = String(text); } return e; }

  // ---- the Data quality page ----------------------------------------------------------------------------------------------------
  function quality(page) {
    var kind = page.getAttribute('data-kind'), date = page.getAttribute('data-date'), said = page.querySelector('[data-dq-said]');
    var dialog = page.querySelector('[data-dq-dialog]'), pending = null;
    page.querySelectorAll('tr[data-dq-rule]').forEach(function (row) {
      function flip() {
        var more = document.getElementById(row.getAttribute('aria-controls')), open = row.getAttribute('aria-expanded') !== 'true';
        row.setAttribute('aria-expanded', open ? 'true' : 'false');
        if (more) { more.hidden = !open; }
      }
      row.addEventListener('click', function (e) { if (!e.target.closest('a')) { flip(); } });
      row.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); flip(); } });
    });
    var run = page.querySelector('[data-dq-run]');
    if (run) {
      run.addEventListener('click', function () {
        run.disabled = true; say(said, 'Checking ' + kind + ' ' + date + ' again…');
        api('POST', drishti_url('/quality/api/run'), { kind: kind, date: date }).then(function (r) {
          run.disabled = false;
          if (!r.ok) { say(said, problem(r), true); return; }
          say(said, r.b.queued ? 'Queued: the state is "checking" until the run ends. This page shows the result when you open it again.' : 'A run of this date is already going.');
        });
      });
    }
    function ask(title, words, fourEyes, then) {
      if (!dialog) { return; }
      dialog.querySelector('[data-dq-dialog-title]').textContent = title;
      dialog.querySelector('[data-dq-dialog-words]').textContent = words;
      dialog.querySelector('[data-dq-four-eyes]').hidden = !fourEyes;
      dialog.querySelector('[data-dq-ok]').textContent = fourEyes ? 'Ask for release' : title.split(' ')[0];
      say(dialog.querySelector('[data-dq-dialog-said]'), '');
      dialog.querySelector('[data-dq-reason]').value = '';
      pending = then;
      if (dialog.showModal) { dialog.showModal(); } else { dialog.setAttribute('open', ''); }
      dialog.querySelector('[data-dq-reason]').focus();
    }
    function close() { pending = null; if (dialog.close) { dialog.close(); } else { dialog.removeAttribute('open'); } }
    if (dialog) {
      dialog.querySelector('[data-dq-cancel]').addEventListener('click', close);
      dialog.querySelector('[data-dq-form]').addEventListener('submit', function (e) {
        e.preventDefault();
        var why = dialog.querySelector('[data-dq-reason]').value.trim(), out = dialog.querySelector('[data-dq-dialog-said]');
        if (!why) { say(out, 'Give a reason.', true); return; }
        if (pending) { pending(why, out); }
      });
    }
    var place = page.querySelector('[data-dq-place]');
    if (place) {
      place.addEventListener('click', function () {
        ask('Place a hold on ' + kind + ', ' + date, 'While the hold stands, official results of this date are not published. Pages and engine builds still work and carry the Held mark.', false,
          function (why, out) {
            api('POST', drishti_url('/quality/api/holds'), { kind: kind, date: date, reason: why }).then(function (r) {
              if (!r.ok) { say(out, problem(r), true); return; }
              close(); location.reload();
            });
          });
      });
    }
    page.querySelectorAll('[data-dq-release]').forEach(function (b) {
      b.addEventListener('click', function () {
        var fourEyes = page.getAttribute('data-four-eyes') === 'true', id = b.getAttribute('data-dq-release');
        ask('Release the hold on ' + kind + ', ' + date, b.getAttribute('data-dq-hold-words') + '. Releasing lets official results for this date be published; the failed checks stay on record.', fourEyes,
          function (why, out) {
            api('POST', drishti_url('/quality/api/holds/') + encodeURIComponent(id) + '/release', { reason: why }).then(function (r) {
              if (!r.ok) { say(out, problem(r), true); return; }
              close();
              if (r.b && r.b.state === 'releasing') { say(said, 'Asked: the release waits for approval in Approvals.'); }
              location.reload();
            });
          });
      });
    });
  }

  // ---- the Issues inbox ---------------------------------------------------------------------------------------------------------
  function issues(page) {
    var main = page.querySelector('[data-iq-main]'), drawer = page.querySelector('[data-iq-drawer]'), current = null, opener = null;
    var reason = drawer.querySelector('[data-iq-reason]'), actSaid = drawer.querySelector('[data-iq-act-said]'), thread = drawer.querySelector('[data-iq-thread]');
    function fact(dl, name, value) { if (value == null || value === '') { return; } dl.appendChild(el('dt', null, name)); dl.appendChild(el('dd', null, value)); }
    function draw(i) {
      current = i;
      drawer.querySelector('[data-iq-title]').textContent = i.id + ' · ' + i.title;
      drawer.querySelector('[data-iq-badges]').textContent = [i.state, i.severity === 'hold' ? '⛔ hold' : '⚠ warn', i.due ? 'due ' + i.due : '', i.overdue ? 'overdue' : ''].filter(Boolean).join(' · ');
      var dl = drawer.querySelector('[data-iq-facts]'); dl.textContent = '';
      fact(dl, 'Subject', i.kind + ' · ' + i.date + (i.columns && i.columns.length ? ' · ' + i.columns.join(', ') : ''));
      fact(dl, 'Rule', i.rule);
      fact(dl, 'Owner', i.owner || 'nobody yet');
      fact(dl, 'Failing', i.failingWords);
      fact(dl, 'Last seen', i.lastRun ? 'run ' + i.lastRun : '');
      fact(dl, 'Sample keys', (i.sampleKeys || []).join(', '));
      if (i.keysHidden) { fact(dl, 'Sample keys', 'not shown for your access (a row rule of yours on this kind, or a masked column of the rule)'); }
      fact(dl, 'Reason', i.reason);
      fact(dl, 'Waived until', i.waivedUntil);
      fact(dl, 'Opened', (i.openedAtLocal || i.openedAt) + ' by ' + i.openedBy);
      var rows = el('dd'), a = el('a', 'lnk', 'See rows'); a.href = drishti_url('/data?kind=' + encodeURIComponent(i.kind) + '&date=' + encodeURIComponent(i.date));
      rows.appendChild(a); rows.appendChild(document.createTextNode(' (under your access) · '));
      var q = el('a', 'lnk', 'Data quality'); q.href = drishti_url('/quality?kind=' + encodeURIComponent(i.kind) + '&date=' + encodeURIComponent(i.date)); rows.appendChild(q);
      dl.appendChild(el('dt', null, 'Open')); dl.appendChild(rows);
      var live = i.state === 'open' || i.state === 'acknowledged';
      drawer.querySelectorAll('[data-iq-act]').forEach(function (b) {
        var act = b.getAttribute('data-iq-act');
        b.hidden = act === 'reopen' ? live : (!live || (act === 'acknowledge' && i.state !== 'open'));
      });
      say(actSaid, '');
      loadThread();
    }
    function loadThread() {
      thread.textContent = '';
      var t = current.thread || {};
      api('GET', drishti_url('/api/threads/') + encodeURIComponent(t.kind) + '/' + encodeURIComponent(t.id)).then(function (r) {
        var list = Array.isArray(r.b) ? r.b : [];
        thread.dataset.tid = list.length ? list[0].id : '';
        list.forEach(function (th) {
          (th.items || []).forEach(function (c) { thread.appendChild(el('li', null, (c.createdAtLocal || c.createdAt || '') + ' · ' + (c.authorName || c.author || '') + ': ' + (c.body || ''))); });
        });
        if (!thread.children.length) { thread.appendChild(el('li', 'dq-meta', r.ok ? 'No comments yet.' : problem(r))); }
      });
    }
    function open(id, from) {
      opener = from || opener;
      api('GET', drishti_url('/issues/api/') + encodeURIComponent(id)).then(function (r) {
        if (!r.ok) { say(page.querySelector('[data-iq-said]'), problem(r), true); return; }
        page.querySelectorAll('tr[data-iq-row]').forEach(function (tr) { tr.classList.toggle('on', tr.getAttribute('data-iq-row') === id); });
        main.classList.add('open'); drawer.hidden = false; draw(r.b); drawer.focus();
        var u = new URL(location.href); u.searchParams.set('id', id); history.replaceState(null, '', u.toString());
      });
    }
    function shut() {
      main.classList.remove('open'); drawer.hidden = true; current = null;
      var u = new URL(location.href); u.searchParams.delete('id'); history.replaceState(null, '', u.toString());
      page.querySelectorAll('tr.on').forEach(function (tr) { tr.classList.remove('on'); });
      if (opener) { opener.focus(); }
    }
    page.querySelectorAll('[data-iq-open]').forEach(function (b) { b.addEventListener('click', function () { open(b.getAttribute('data-iq-open'), b); }); });
    drawer.querySelectorAll('[data-iq-close]').forEach(function (b) { b.addEventListener('click', shut); });
    drawer.addEventListener('keydown', function (e) { if (e.key === 'Escape') { shut(); } });
    drawer.querySelectorAll('[data-iq-act]').forEach(function (b) {
      b.addEventListener('click', function () {
        if (!current) { return; }
        var act = b.getAttribute('data-iq-act'), body = { reason: reason.value.trim() };
        if (act === 'assign') { var who = window.prompt('Assign ' + current.id + ' to (user name):', current.owner || ''); if (!who) { return; } body.user = who.trim(); }
        if (act === 'waive') { var until = window.prompt('Waive until (yyyy-MM-dd, empty for no end):', ''); if (until === null) { return; } if (until.trim()) { body.until = until.trim(); } }
        if ((act === 'resolve' || act === 'waive' || act === 'reopen') && !body.reason) { say(actSaid, 'Give a reason first.', true); reason.focus(); return; }
        b.disabled = true;
        api('POST', drishti_url('/issues/api/') + encodeURIComponent(current.id) + '/' + act, body).then(function (r) {
          b.disabled = false;
          if (!r.ok) { say(actSaid, problem(r), true); return; }
          reason.value = ''; draw(r.b); say(actSaid, current.id + ' is ' + r.b.state + (r.b.owner ? ', owner ' + r.b.owner : '') + '.');
          var row = page.querySelector('tr[data-iq-row="' + current.id + '"] [data-iq-state]'); if (row) { row.textContent = r.b.state; }
        });
      });
    });
    drawer.querySelector('[data-iq-comment]').addEventListener('submit', function (e) {
      e.preventDefault();
      var text = drawer.querySelector('[data-iq-text]'), t = (current || {}).thread || {};
      if (!current || !text.value.trim()) { return; }
      var tid = thread.dataset.tid, call = tid ? api('POST', drishti_url('/api/thread/') + encodeURIComponent(tid) + '/comments', { body: text.value })
        : api('POST', drishti_url('/api/threads/') + encodeURIComponent(t.kind) + '/' + encodeURIComponent(t.id), { anchor: 'entity', body: text.value, label: current.id });
      call.then(function (r) { if (!r.ok) { say(actSaid, problem(r), true); return; } text.value = ''; loadThread(); });
    });
    var first = page.getAttribute('data-open-id');
    if (first) { open(first, null); }
  }

  var q = document.querySelector('[data-quality]'), i = document.querySelector('[data-issues]');
  if (q) { quality(q); }
  if (i) { issues(i); }
})();

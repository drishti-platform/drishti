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
  /* The board page (/genui/boards/<id>) and My boards (/genui/boards): behaviour only. The ViewModel is the server's, compiled as the reader; the
     Drishti Elements painter (drishti-views) draws it, the banner is drishti-insight's GeneratedBanner, the tabs and the confirm dialog are
     drishti-inputs, the raw data is the records grid (drishti_records.js) reading each table through /api/rdp as the person. The page asks the
     version now and then (a person or an agent publishing the next version of this board shows here without a reload) and draws again only
     when it moved. Nothing is decided here: not an owner, a mask or a row. */
  function drishti_url(p) { var f = g.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }
  var D = (g.Drishti = g.Drishti || {});
  var POLL_MS = 15000;
  try { var asked = parseInt(new URLSearchParams(g.location.search).get('poll'), 10); if (asked >= 500 && asked <= 300000) { POLL_MS = asked; } } catch (e) { /* the default */ }   /* ?poll=<ms>: a test's faster ask */

  function csrf() { var m = document.querySelector('meta[name="csrf-token"]'); return m ? m.getAttribute('content') : ''; }
  function call(method, url) {
    return fetch(url, { method: method, credentials: 'same-origin', headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf() } })
      .then(function (r) { return r.json().catch(function () { return {}; }).then(function (b) { return { ok: r.ok, status: r.status, body: b }; }); });
  }
  /* a board's own API address (drishti_url puts the console's base path in front): api(id, 'raw') */
  function api(board, part) { return drishti_url('/api/genui/boards/' + encodeURIComponent(board)) + (part ? '/' + part : ''); }
  var href = D.linkHref;   /* the one place a Sutra link becomes an address (drishti_app.js) */
  function confirmDelete(what) {
    return D.elements.load('drishti-inputs-forms').then(function () {
      return D.elements.inputs_forms.guardedAction({ title: 'Delete ' + what + '?', intro: 'Every version of this board is removed. This cannot be undone.', reason: 'none',
        actions: [{ id: 'delete', label: 'Delete', tone: 'bad' }] });
    }).then(function (a) { return !!(a && a.ok && a.action === 'delete'); });
  }

  function confirmSave() {
    return D.elements.load('drishti-inputs-forms').then(function () {
      return D.elements.inputs_forms.guardedAction({ title: 'Save as Sutra?', intro: 'The Sutra is proposed for review: a second person approves or rejects it in Approvals, with your question, its hash and the check\'s verdict attached. Until then only you can see this board.', reason: 'none',
        actions: [{ id: 'save', label: 'Propose it', tone: 'good' }] });
    }).then(function (a) { return !!(a && a.ok && a.action === 'save'); });
  }

  /* ---- My boards ---- */
  var list = document.querySelector('[data-genui-list]');
  if (list) {
    list.addEventListener('click', function (e) {
      var b = e.target.closest('[data-genui-delete]');
      if (!b) { return; }
      var id = b.getAttribute('data-genui-delete');
      confirmDelete(b.getAttribute('data-name') || 'this board').then(function (yes) {
        if (!yes) { return; }
        call('DELETE', api(id, '')).then(function (r) {
          if (r.ok || r.status === 404) { var row = b.closest('tr'); if (row) { row.remove(); } }
        });
      });
    });
    return;
  }

  /* ---- one board ---- */
  var root = document.querySelector('[data-genui-board]');
  var carrier = document.getElementById('genui-board-data');
  if (!root || !carrier) { return; }
  var data = JSON.parse(carrier.getAttribute('data-board'));
  var id = root.getAttribute('data-genui-board');
  var bannerHost = root.querySelector('[data-genui-banner]');
  var sutraHost = root.querySelector('[data-genui-sutra]');
  var tabsHost = root.querySelector('[data-genui-tabs]');
  var noteHost = root.querySelector('[data-genui-note]');
  var boardHost = document.createElement('div');
  boardHost.setAttribute('data-genui-view', '');
  var rawHost = document.createElement('div');
  rawHost.setAttribute('data-genui-raw', '');
  var proposed = '';
  var banner = null, handle = null, editor = null, rawDone = false, timer = null, open = false;

  function say(host, cls, text) { host.textContent = ''; var p = document.createElement('p'); p.className = cls; p.setAttribute('role', 'alert'); p.textContent = text; host.appendChild(p); }

  function paint() {
    if (handle) { handle.dispose(); handle = null; }
    boardHost.textContent = '';
    if (!data.view) {
      var f = data.failure || {};
      say(boardHost, 'dg-failed', 'This board could not be drawn for you' + (f.code ? ': ' + f.code + ' ' + (f.detail || '') : '.') + ' Show Sutra still shows what was generated.');
      root.setAttribute('data-genui-state', 'failed');
      return Promise.resolve();
    }
    return Promise.all([D.elements.load('drishti-views-core'), D.elements.load('drishti-views-kinds')]).then(function () {
      /* the host hooks (drishti_app.js hostOptions): routes through the one table; no host action (host.run runs none, gate L4), no form
         sent, no file kept, overlays drawn as the board holds them */
      var hooks = D.hostOptions({});
      handle = hooks.follow(D.elements.views_core.paint(boardHost, data.view, { shadow: false, header: 'full', density: 'comfortable', links: hooks.links, host: hooks.host }));
      handle.on('link', function (e) { var to = href(e.detail && e.detail.link); if (to) { g.location.href = to; } });
      root.setAttribute('data-genui-state', 'drawn');
    });
  }

  function sutraPanel() {
    sutraHost.hidden = !open;
    if (!open) { return; }
    sutraHost.textContent = '';
    var h = document.createElement('div'); h.className = 'dg-sutra-h'; h.textContent = 'Sutra';
    var note = document.createElement('span'); note.textContent = 'read-only · version ' + data.version + ' · hash ' + String(data.hash || '').slice(0, 12);
    h.appendChild(note);
    var body = document.createElement('div'); body.className = 'dg-sutra-b'; body.setAttribute('data-genui-sutra-text', '');
    sutraHost.append(h, body);
    D.elements.load('drishti-inputs-code').then(function () {
      editor = new D.elements.inputs_code.CodeEditor(body, { value: data.sutra, mode: 'yaml', readOnly: true, label: 'The generated Sutra', height: 'auto', minHeight: 80, maxHeight: 480 });
    });
  }

  function bannerOptions() {
    return { state: data.kept ? 'kept' : 'ephemeral', question: data.question, when: data.when, expires: data.expires, open: open, save: !!data.save,
             proposed: proposed, onAction: act };
  }
  function drawBanner() {
    if (banner) { banner.update(bannerOptions()); } else { banner = new D.elements.insight.GeneratedBanner(bannerHost, bannerOptions()); }
  }
  function act(name) {
    if (name === 'show') { open = !open; sutraPanel(); drawBanner(); return; }
    if (name === 'keep') {
      call('POST', api(id, 'keep')).then(function (r) { if (r.ok) { refresh(true); } else { gone(r); } });
    } else if (name === 'save') {
      confirmSave().then(function (yes) {
        if (!yes) { return; }
        call('POST', api(id, 'save')).then(function (r) {
          if (r.ok) { proposed = String(r.body.proposal || 'proposed'); drawBanner(); say(noteHost, 'dg-raw-note', 'Proposed as ' + (r.body.name || 'a Sutra') + ' (' + proposed + '): a second person decides in Approvals, with your question and the check as evidence. Nothing is live until then.'); }
          else { say(noteHost, 'dg-failed', 'This could not be saved as a Sutra: ' + ((r.body && r.body.detail) || 'try again')); }
        });
      });
    } else if (name === 'delete') {
      confirmDelete(data.name || 'this board').then(function (yes) {
        if (!yes) { return; }
        call('DELETE', api(id, '')).then(function (r) {
          if (r.ok || r.status === 404) { g.location.href = drishti_url('/genui/boards'); } else { gone(r); }
        });
      });
    }
  }
  function gone(r) {
    stop();
    say(boardHost, 'dg-gone', r && r.status === 404 ? 'This board is gone: it expired or was deleted.' : 'The board could not be read: ' + ((r && r.body && r.body.detail) || 'try again'));
    root.setAttribute('data-genui-state', 'gone');
  }

  /* The raw data: each table the Sutra reads, through the records grid as the person (their columns, their masks, the server's refusals). */
  function raw() {
    if (rawDone) { return; }
    rawDone = true;
    call('GET', api(id, 'raw')).then(function (r) {
      rawHost.textContent = '';
      var tables = (r.ok && r.body.tables) || [];
      if (!tables.length) { say(rawHost, 'dg-raw-note', r.ok ? 'This board reads no table.' : 'The raw data could not be read.'); return; }
      tables.forEach(function (t) {
        var box = document.createElement('section'); box.className = 'dg-raw-table'; box.setAttribute('data-genui-raw-table', t.table);
        var h = document.createElement('h2'); h.textContent = t.table; box.appendChild(h);
        var host = document.createElement('div'); box.appendChild(host); rawHost.appendChild(box);
        if (t.error || !t.spec) { say(host, 'dg-raw-note', 'The rows of ' + t.table + ': ' + (t.error || 'not available to you') + '.'); return; }
        if (D.records) { D.records.mount(host, { set: t.table, live: false, spec: t.spec, small: true }); } else { say(host, 'dg-raw-note', 'The records grid did not load: reload the page.'); }
      });
    });
  }

  function refresh(force) {
    return call('GET', api(id, '')).then(function (r) {
      if (!r.ok) { gone(r); return; }
      var moved = force || r.body.version !== data.version || r.body.hash !== data.hash;
      data = r.body;
      drawBanner();
      if (moved) { paint(); if (open) { sutraPanel(); } rawDone = false; rawHost.textContent = ''; if (tabs && tabs.value === 'raw') { raw(); } }
    });
  }
  function tick() {
    if (document.hidden) { return; }
    call('GET', api(id, 'version')).then(function (r) {
      if (!r.ok) { if (r.status === 404) { gone(r); } return; }
      if (r.body.version !== data.version) { refresh(false); }
    });
  }
  function stop() { if (timer) { g.clearInterval(timer); timer = null; } }

  var tabs = null;
  Promise.all([D.elements.load('drishti-inputs-core'), D.elements.load('drishti-insight')]).then(function () {
    drawBanner();
    try { if (new URLSearchParams(g.location.search).get('from') === 'fallback') { say(noteHost, 'dg-raw-note', 'The question could not be composed into a view, so this is a plain table of the data that fits it: every column you may read, nothing computed.'); } } catch (e) { /* no note */ }
    sutraPanel();
    tabs = new D.elements.inputs_core.Tabs(tabsHost, { label: 'Board', value: 'board', tabs: [
      { id: 'board', label: 'Board', content: boardHost },
      { id: 'raw', label: 'Raw data', content: rawHost }
    ] });
    tabs.on('change', function (d) { if (d && d.value === 'raw') { raw(); } });
    return paint();
  }).then(function () {
    root.setAttribute('data-genui-ready', 'true');
    timer = g.setInterval(tick, POLL_MS);
  });
  D.genuiBoard = { id: id, refresh: refresh };
})(typeof window !== 'undefined' ? window : globalThis);

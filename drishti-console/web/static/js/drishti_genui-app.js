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
  /* The application screens (/genui/apps): behaviour only. A page is painted by the Drishti Elements painter from the server's ViewModel; the
     review's buttons send the person's decision and words to the console, which forwards them; every rule is the server's. A `host:` effect on
     an action contract is confirmed by the host and submitted as the person (Drishti.serviceAction, through Drishti.once). No code panel is
     mounted here and no code-panel host is loaded. */
  var D = (g.Drishti = g.Drishti || {});
  function csrf() { var m = document.querySelector('meta[name="csrf-token"]'); return m ? m.getAttribute('content') : ''; }
  function say(host, cls, text) { host.textContent = ''; var p = document.createElement('p'); p.className = cls; p.setAttribute('role', 'alert'); p.textContent = text; host.appendChild(p); }

  var pageHost = document.querySelector('[data-genui-page-host]');
  var source = document.querySelector('[data-genui-view]');
  if (pageHost && source && source.getAttribute('data-genui-view')) {
    var shell = document.querySelector('[data-genui-shell]');
    Promise.all([D.elements.load('drishti-views-core'), D.elements.load('drishti-views-kinds')]).then(function () {
      var said = document.querySelector('[data-genui-note]');
      /* a painted host: effect on an action contract: the host's confirmation with the server's words, then the confirmed submit (drishti_app.js
         serviceAction); the answer's words in the page's note */
      var hooks = D.hostOptions({ services: true, say: function (words, tone) { if (said) { say(said, tone === 'bad' ? 'dg-failed' : 'dg-done', words); } } });
      var handle = hooks.follow(D.elements.views_core.paint(pageHost, JSON.parse(source.getAttribute('data-genui-view')),
        { shadow: false, header: 'full', density: 'comfortable', links: hooks.links, host: hooks.host }));
      handle.on('link', function (e) { var to = D.linkHref(e.detail && e.detail.link); if (to) { g.location.href = to; } });
      shell.setAttribute('data-genui-state', 'drawn');
    }).catch(function () {
      say(pageHost, 'dg-failed', 'This page could not be drawn: reload, or read its text in the review.');
      shell.setAttribute('data-genui-state', 'failed');
    });
  }

  var acts = document.querySelector('[data-genui-base]');
  if (!acts) { return; }
  var base = acts.getAttribute('data-genui-base');
  var note = acts.parentNode.querySelector('[data-genui-note]');
  var ASK = {
    approve: { title: 'Approve this version?', intro: 'Everyone who may open the application sees this version. It covers this exact version only.', label: 'Approve', tone: 'good' },
    'delete': { title: 'Delete this draft?', intro: 'The draft is removed. This cannot be undone.', label: 'Delete', tone: 'bad' }
  };
  function confirmed(verb) {
    var a = ASK[verb];
    if (!a) { return Promise.resolve(true); }
    return D.elements.load('drishti-inputs-forms').then(function () {
      return D.elements.inputs_forms.guardedAction({ title: a.title, intro: a.intro, reason: 'none', actions: [{ id: verb, label: a.label, tone: a.tone }] });
    }).then(function (r) { return !!(r && r.ok && r.action === verb); });
  }
  function busy(on) {
    acts.querySelectorAll('button').forEach(function (b) {
      if (on) { b.setAttribute('data-was', b.disabled ? '1' : ''); b.disabled = true; } else { b.disabled = b.getAttribute('data-was') === '1'; }
    });
  }
  function send(verb) {
    var box = document.getElementById('ga-comment');
    var words = box ? box.value.trim() : '';
    if (verb === 'reject' && !words) { say(note, 'dg-failed', 'Say why the proposal is rejected.'); if (box) { box.focus(); } return; }
    confirmed(verb).then(function (yes) {
      if (!yes) { return; }
      busy(true);
      var remove = verb === 'delete';
      fetch(remove ? base : base + '/' + verb, { method: remove ? 'DELETE' : 'POST', credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf() }, body: remove ? undefined : JSON.stringify({ comment: words }) })
        .then(function (r) { return r.json().catch(function () { return {}; }).then(function (b) { return { ok: r.ok, body: b }; }); })
        .then(function (r) {
          if (!r.ok) { busy(false); say(note, 'dg-failed', (r.body.code ? r.body.code + ' ' : '') + (r.body.detail || 'The server did not accept this.')); return; }
          if (remove) { g.location.href = base.replace(/\/api\/genui\/apps\/.*$/, '/genui/apps'); } else { g.location.reload(); }
        }, function () { busy(false); say(note, 'dg-failed', 'The console did not answer; try again.'); });
    });
  }
  acts.addEventListener('click', function (e) {
    var b = e.target.closest('[data-genui-act]');
    if (b && !b.disabled) { send(b.getAttribute('data-genui-act')); }
  });
}(window));

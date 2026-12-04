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
  /* The Ask view (/genui/ask): one POST of the question to the console's /api/genui/ask (the server's Ask loop as the person), then either the board
     opens in place (location.replace: Back returns to the page before the question) or the outcome is said in the server's words, as text only.
     published: the board; fallback: the plain table with the banner (?from=fallback); declined: the sentence; ask: the model's question back, with the
     way to answer it (the command line, filled); refused / switched-off: the words (a role, a rate, the cost cap, no model). Nothing is drawn or decided here. */
  function drishti_url(p) { var f = g.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }
  var root = document.querySelector('[data-genui-ask]');
  if (!root) { return; }
  var question = root.getAttribute('data-genui-ask') || '';
  var status = root.querySelector('[data-genui-status]');
  var out = root.querySelector('[data-genui-outcome]');
  if (!question || !status || !out) { return; }
  function csrf() { var m = document.querySelector('meta[name="csrf-token"]'); return m ? m.getAttribute('content') : ''; }
  function el(tag, cls, text) { var e = document.createElement(tag); if (cls) { e.className = cls; } if (text) { e.textContent = text; } return e; }
  var HEADS = { declined: 'No view for this question', ask: 'One question back', refused: 'Not allowed', 'switched-off': 'Ask is switched off' };
  function show(outcome, message) {
    status.textContent = '';
    out.textContent = '';
    var box = el('div', 'dg-failed');
    box.setAttribute('role', 'alert');
    box.setAttribute('data-genui-outcome-kind', outcome);
    box.appendChild(el('strong', '', HEADS[outcome] || 'No view'));
    box.appendChild(el('p', 'dg-ask-words', message || 'The server gave no words.'));
    if (outcome === 'ask') {
      var a = el('a', 'dg-btn', 'Answer it in the command line');
      a.href = '#'; a.setAttribute('data-fill', 'ask ' + question + ' - ');
      box.appendChild(a);
    }
    out.appendChild(box);
    root.setAttribute('data-genui-state', outcome);
  }
  function run() {
  root.setAttribute('data-genui-state', 'asking');
  status.textContent = 'Composing a view from the data you may read; the server checks it before you see it\u2026';
  fetch(drishti_url('/api/genui/ask'), { method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf() },
    body: JSON.stringify({ question: question }) })
    .then(function (r) { return r.json().catch(function () { return {}; }).then(function (b) { return { ok: r.ok, body: b }; }); })
    .then(function (r) {
      if (!r.ok) { show('refused', (r.body && r.body.detail) || 'The question could not be asked.'); return; }
      var b = r.body || {};
      if ((b.outcome === 'published' || b.outcome === 'fallback') && b.url) {
        g.location.replace(drishti_url(b.url) + (b.outcome === 'fallback' ? '?from=fallback' : ''));
        return;
      }
      show(b.outcome, b.message);
    })
    .catch(function () { show('refused', 'The question could not be asked: the server did not answer.'); });
  }
  /* A model call is spent on a gesture only: the command bar's POST opens this page with data-genui-auto; anything else (a link, the address bar) shows an
     Ask button and waits for the press. */
  if (root.hasAttribute('data-genui-auto')) { run(); return; }
  root.setAttribute('data-genui-state', 'waiting');
  var go = root.querySelector('[data-genui-go]');
  if (go) { go.addEventListener('click', function () { go.disabled = true; run(); }); }
})(typeof window !== 'undefined' ? window : globalThis);

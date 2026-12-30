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
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window */
/* The Events button in the top bar (templates/terminal/_events.html; core/events_join.py; USER_GUIDE.md "Drishti Events"). Present only when
 * the instance joined Drishti Events. The person's two switches, SHARE and RECEIVE, are read and written at the Events server
 * (/api/v1/me/switches, with the person's token from POST /api/events-ticket); a change made anywhere (another tab, another application)
 * arrives on me.drishti-events.switch and is drawn at once. The connection is Drishti Elements' (events_link.connect), opened only while
 * at least one switch is on. The dot and the words say connected, off or unreachable; an unreachable server changes nothing else on the page.
 * Everything here belongs to this page: nothing of the person is kept in a global or in storage. */
(function () {
  'use strict';
  var hosts = Array.prototype.slice.call(document.querySelectorAll('[data-events-switch]'));
  if (!hosts.length) { return; }
  var cfg = hosts[0].dataset;
  var st = { share: false, receive: false, locked: {}, known: false, conn: 'connecting', note: '', token: null, exp: 0 };
  var events = null, retryMs = 15000, retryTimer = null;

  function all(sel) { var out = []; hosts.forEach(function (h) { out.push.apply(out, h.querySelectorAll(sel)); }); return out; }

  function words() {
    if (st.conn === 'unreachable') { return st.note || 'The events server cannot be reached; this console works as before. Trying again.'; }
    if (st.conn === 'connecting') { return 'Connecting…'; }
    if (st.conn === 'off' || (!st.share && !st.receive)) { return 'Off: you share and receive nothing.'; }
    return 'Connected: ' + (st.share && st.receive ? 'sharing and receiving' : st.share ? 'sharing only' : 'receiving only') + '.';
  }

  function dotState() {
    if (st.conn === 'unreachable' || st.conn === 'connecting') { return st.conn; }
    return (st.conn === 'off' || (!st.share && !st.receive)) ? 'off' : st.conn;
  }

  function draw() {
    var w = words(), label = 'Events: ' + w;
    all('[data-events-button]').forEach(function (b) { b.setAttribute('aria-label', label); b.title = label; });
    all('[data-events-dot]').forEach(function (d) { d.setAttribute('data-state', dotState()); });
    all('[data-events-status]').forEach(function (p) { p.textContent = w; });
    ['share', 'receive'].forEach(function (k) {
      var lock = st.locked && st.locked[k];
      all('[data-events-' + k + ']').forEach(function (i) { i.checked = !!st[k]; i.disabled = !st.known || !!lock; i.setAttribute('aria-checked', st[k] ? 'true' : 'false'); });
      all('[data-events-' + k + '-lock]').forEach(function (s) { s.hidden = !lock; s.textContent = lock ? 'Locked: ' + lock : ''; });
    });
  }

  function failed(status, words) { var e = new Error(words); e.status = status; return e; }

  /** The person's token for the Events server, asked of the console (a fresh one a minute before the kept one ends). */
  function ticket(fresh) {
    if (!fresh && st.token && st.exp - Date.now() > 60000) { return Promise.resolve({ token: st.token, expiresAt: st.exp }); }
    return fetch(cfg.eventsTicket, { method: 'POST', credentials: 'same-origin', headers: { Accept: 'application/json' } }).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (b) {
        if (!r.ok || !b.token) { throw failed(r.status, b.error || 'no token'); }
        st.token = b.token; st.exp = Number(b.expiresAt) || 0;
        return { token: b.token, expiresAt: st.exp };
      });
    });
  }

  function switches(method, body) {
    return ticket(false).then(function (t) {
      var h = { Authorization: 'Bearer ' + t.token, Accept: 'application/json' };
      if (body) { h['Content-Type'] = 'application/json'; }
      return fetch(cfg.eventsSwitches, { method: method, mode: 'cors', credentials: 'omit', cache: 'no-store', headers: h, body: body ? JSON.stringify(body) : undefined });
    });
  }

  /** The person's switches as the Events server says them; anything without both words is not a switch state and changes nothing. */
  function apply(s) {
    if (!s || typeof s !== 'object' || typeof s.share !== 'boolean' || typeof s.receive !== 'boolean') { return; }
    st.share = s.share; st.receive = s.receive; st.locked = s.locked && typeof s.locked === 'object' ? s.locked : {}; st.known = true;
    follow();
  }

  /** The connection is open while at least one switch is on, closed when both are off. */
  function follow() {
    if (st.share || st.receive) { open(); } else { shut(); }
    draw();
  }

  function open() {
    if (events) { return; }
    var link = window.Drishti && Drishti.elements && Drishti.elements.events_link;
    if (!link) { unreachable(0, 'Events cannot be used on this page.'); return; }
    st.conn = 'connecting';
    events = link.connect(cfg.eventsUrl, { auth: function (info) { return ticket(!!(info && info.reason !== 'connect')); }, routes: { 'me.>': 'server' },
      worker: false, namespace: 'drishti-console-events' });
    events.on('$events.state', function (m) {
      var s = m && m.data && m.data.state;
      hosts.forEach(function (h) { h.setAttribute('data-events-link', s || ''); });   // the connection's own state word, for support and tests
      if (s === 'open') { st.conn = 'connected'; st.note = ''; retryMs = 15000; }
      else if (s === 'connecting' || s === 'idle') { st.conn = st.conn === 'connected' ? 'connecting' : st.conn; }
      else if (s === 'reconnecting' || s === 'offline' || s === 'refused') { st.conn = 'unreachable'; st.note = ''; }
      draw();
    });
    events.on('me.drishti-events.switch', function (m) { apply(m && m.data); }, { retained: true, scope: 'server' });
  }

  function shut() {
    if (events) { try { events.destroy(); } catch (e) { /* closed */ } events = null; }
    if (st.known) { st.conn = 'off'; }
  }

  function unreachable(status, note) {
    shut();
    st.conn = 'unreachable';
    st.note = status === 401 ? 'Sign in again to use events; this console works as before.' : (note || '');
    draw();
    clearTimeout(retryTimer);
    retryTimer = setTimeout(load, retryMs);
    retryMs = Math.min(retryMs * 2, 300000);
  }

  function load() {
    switches('GET').then(function (r) {
      if (!r.ok) { throw failed(r.status, 'the switches answered ' + r.status); }
      return r.json();
    }).then(apply).catch(function (e) { unreachable(e && e.status, ''); });
  }

  function change(k, on) {
    var body = {}; body[k] = on;
    switches('PUT', body).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (b) {
        if (r.status === 409) { st.locked = Object.assign({}, st.locked); st.locked[k] = b.reason || 'locked by your administrator'; draw(); return; }
        if (!r.ok) { throw failed(r.status, 'the switches answered ' + r.status); }
        apply(b);
      });
    }).catch(function (e) { draw(); unreachable(e && e.status, ''); });
  }

  hosts.forEach(function (h) {
    // with both switches off there is no connection to hear a change made elsewhere: opening the menu reads the switches again
    h.addEventListener('show.bs.dropdown', function () { if (!events && st.conn === 'off') { load(); } });
    h.addEventListener('change', function (e) {
      var t = e.target;
      if (t.hasAttribute('data-events-share')) { change('share', t.checked); }
      else if (t.hasAttribute('data-events-receive')) { change('receive', t.checked); }
    });
  });
  draw();
  load();
})();

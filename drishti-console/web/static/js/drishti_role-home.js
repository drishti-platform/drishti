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
  /* Your Home's behaviour; nothing is drawn here (docs/architecture/ROLE_HOME_SUTRAS.md). The page holds the person's Home as a ViewModel (the
     server bound the Home's Sutra over the home tables as the person and applied the person's own state); the Drishti Elements painter
     (drishti-views) draws it, buttons and all. What a button does comes back here as a host effect: pin, hide, move, snooze and reset are the
     person's own state on the server (POST /api/home/state answers the Home again, the server having checked the action); Explain and Open run
     in place. The picker keeps the start Home, "View as" (an administrator's, offered by the server) another Home for a while, "Arrange my
     Home" switches the grid's arrange mode (drishti_screen-grid.js; the arrangement is /me/arrange/<sutra>), and a figure's click event (the
     Rachana events open0..open7 of core/kpi-strip, open of the lists) runs its command in the terminal. */
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }   // drishti-core's base helper when the page has it; a page without it (the renderer, an embed) keeps the URL as it is
  var root = document.querySelector('[data-role-home]');
  if (!root || !document.getElementById('role-home-data')) { return; }   // a Home the server refused: the page says why, nothing to draw
  var D = (g.Drishti = g.Drishti || {});
  var host = root.querySelector('[data-role-home-view]');
  var data = JSON.parse(document.getElementById('role-home-data').getAttribute('data-home'));
  var handle = null;

  function csrf() {
    var m = document.querySelector('meta[name="csrf-token"]');
    return m ? m.getAttribute('content') : '';
  }

  var href = D.linkHref;   /* the one place a Sutra link becomes an address (drishti_app.js) */

  function homeQuery() { return data && data.home ? '?home=' + encodeURIComponent(data.home) : ''; }   // the actions change the Home on the page (a module's landing is /home/<id>)

  /* A refused action is SAID: the server's sentence in the page's notice row (a refusal is never swallowed into "nothing happens"). */
  var notice = root.querySelector('[data-home-notice]');
  function say(text) {
    if (!notice) { return; }
    notice.textContent = text || '';
    notice.hidden = !text;
  }
  function answered(what) {
    return function (r) {
      if (r.ok) { say(''); return r.json(); }
      return r.json().catch(function () { return {}; }).then(function (b) {
        if (what) { say(what + ' was refused: ' + ((b && (b.detail || b.message)) || ('HTTP ' + r.status))); }
        return null;
      });
    };
  }
  function failed(what) { return function () { if (what) { say(what + ' did not reach the server: try again'); } return null; }; }

  function post(query, body, what) {
    return fetch(drishti_url('/api/home/state' + query), {
      method: 'POST', credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf() },
      body: JSON.stringify(body)
    }).then(answered(what), failed(what));
  }

  function send(action, panel, keys, unnamed) {
    var what = action === 'viewas' ? 'View as ' + (panel || 'your own Home') : action === 'visited' ? '' : 'The action ' + action;   // the visit mark is the page's own: never a notice
    return post(unnamed ? '' : homeQuery(), { action: action, panel: panel || '', keys: keys || [] }, what);
  }

  /* "View as" picks the Home this page shows: sent with no Home named, and a module's landing address (/home/<id>, which names its Home) becomes
     /home, so the Home viewed as is the one shown and kept by the next actions. */
  function viewAs(d) {
    send('viewas', d.value === OWN ? '' : d.value, [], true).then(function (next) {
      if (next && /\/home\/[^/]+\/?$/.test(g.location.pathname) && g.history && g.history.replaceState) { g.history.replaceState(null, '', drishti_url('/home')); }
      again(next);
    });
  }

  function again(next) {
    if (!next) { return; }
    data = next;
    root.setAttribute('data-role-home', next.home);
    root.querySelector('h1').textContent = next.title;
    buttons(root.querySelector('[data-home-viewas]'), root.querySelector('[data-home-viewas-group]'), 'View as', viewAsButtons(next), viewAs);
    buttons(root.querySelector('[data-home-hidden]'), root.querySelector('[data-home-hidden-group]'), 'Hidden', hiddenButtons(next), function (d) { send('show', d.value).then(again); }, true);
    layoutButtons(next);
    paint(next.view);
  }

  /* A templated Home's layouts (cockpit, wall, ...): the person's pick is their own state on the server (action layout). */
  function layoutButtons(d) {
    var list = (d.layouts || []).length > 1 ? d.layouts.map(function (n) {
      return { label: n.charAt(0).toUpperCase() + n.slice(1), value: n, pressed: n === d.layout, title: 'Show the ' + n + ' layout of this Home' };
    }) : [];
    return buttons(root.querySelector('[data-home-layouts]'), root.querySelector('[data-home-layouts-group]'), 'Layout', list, function (x) {
      if (x.value !== data.layout) { fetchLayout(x.value, data.home); }
    });
  }
  function fetchLayout(variant, home) {
    return post(homeQuery(), { action: 'layout', panel: variant, keys: [home] }, 'The ' + variant + ' layout').then(again);
  }

  /* One row of Drishti Elements buttons (a button group); an empty list hides the row. */
  var groups = {};
  function buttons(row, box, label, list, onPick, plain) {
    row.hidden = list.length === 0;
    if (groups[label] && groups[label].destroy) { groups[label].destroy(); groups[label] = null; }
    box.textContent = '';
    if (!list.length) { return Promise.resolve(); }
    return D.elements.load('drishti-inputs-core').then(function () {
      var o = { label: label, mode: plain ? 'none' : 'single', buttons: list.map(function (b) { return { label: b.label, data: { value: b.value }, attrs: { title: b.title || '' } }; }) };
      if (!plain) { o.value = list.filter(function (b) { return b.pressed; }).map(function (b) { return b.value; })[0] || list[0].value; }
      var group = new D.elements.inputs_core.ButtonGroup(box, o);
      if (plain) {        // a plain group raises no event of its own (drishti-inputs ButtonGroup: change in mode single only): each button's click
        group.buttons.forEach(function (el) { el.component.on('click', function () { onPick({ value: el.component.value }); }); });
      } else {
        group.on('change', function (d) { if (d && d.value) { onPick(d); } });
      }
      groups[label] = group;
    });
  }

  /* "View as" is an administrator's: the server says so (viewAs.allowed) and refuses anyone else. The first button is the administrator's own Home. */
  var OWN = '*';
  function viewAsButtons(d) {
    var v = d.viewAs || {};
    if (!v.allowed || (d.homes || []).length < 2) { return []; }
    // pressed: the Home on the page (one named by the address, a module's landing, is shown whatever is viewed as)
    return [{ label: 'My Home', value: OWN, pressed: !v.value && d.home === d.start, title: 'Your own start Home' }].concat(d.homes.map(function (h) {
      return { label: h.title, value: h.home, pressed: d.home === h.home, title: 'Show the Home of ' + h.title };
    }));
  }
  function hiddenButtons(d) {
    return (d.hidden || []).map(function (h) { return { label: 'Show ' + h.title, value: h.id, title: 'Bring ' + h.title + ' back' }; });
  }

  var marking = null;
  function paint(view) {
    if (handle) { handle.dispose(); handle = null; }
    if (marking) { marking.disconnect(); marking = null; }
    host.textContent = '';
    var hooks = D.hostOptions({});
    return Promise.all([D.elements.load('drishti-views-core'), D.elements.load('drishti-views-kinds')]).then(function () {
      handle = D.elements.views_core.paint(host, view, {
        shadow: false, header: 'full', density: view.layout && view.layout.density === 'compact' ? 'compact' : 'comfortable',
        links: hooks.links,
        host: Object.assign({}, hooks.host, { run: run })      /* the Home's own host actions (explain, open, the panel states) */
      });
      hooks.follow(handle);
      handle.on('link', function (e) {
        var to = href(e.detail && e.detail.link);
        if (to) { g.location.href = to; }
      });
      /* a panel whose place says live: true (alerts that come and go) is marked, so the visual snapshots freeze it (tests/snapshots.py); painted
         lazily, so marked as each appears */
      var place = (view.layout && view.layout.place) || {};
      var mark = function () {
        host.querySelectorAll('[data-panel]').forEach(function (s) {
          var id = s.getAttribute('data-panel');
          if (place[id] && place[id].live === true && !s.hasAttribute('data-snapshot-live')) { s.setAttribute('data-snapshot-live', ''); }
        });
      };
      mark();
      if (g.MutationObserver) { marking = new g.MutationObserver(mark); marking.observe(host, { childList: true, subtree: true }); }
      root.dispatchEvent(new CustomEvent('drishti:home-drawn', { bubbles: true, detail: { panels: data.panels } }));
    });
  }

  /* a button of a panel: { do: 'host', action, with: { panel, ... } } */
  function run(effect) {
    var w = effect.with || {}, a = effect.action;
    if (a === 'explain') {
      if (D.Explain && D.Explain.open) { D.Explain.open(w.request || {}, 'formula', host); }
    } else if (a === 'open') {
      if (typeof w.command === 'string' && w.command.trim()) { g.location.href = drishti_url('/go?q=' + encodeURIComponent(w.command.trim())); }
    } else {
      send(a, w.panel, w.keys).then(again);
    }
  }

  var pick = root.querySelector('[data-role-home-pick]');
  if (pick) {
    pick.addEventListener('drishti:change', function () {   // drishti-inputs' Select raises drishti:change, not change
      fetch(drishti_url('/api/home/me'), {
        method: 'PUT', credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf() },
        body: JSON.stringify({ home: pick.value })
      }).then(answered('Choosing ' + pick.value + ' as your Home'), failed('Choosing your Home')).then(function (x) { if (x) { g.location.href = drishti_url('/home'); } });
    });
  }

  var arrange = root.querySelector('[data-role-home-arrange]');
  if (arrange) {
    arrange.addEventListener('click', function () {
      var on = arrange.getAttribute('aria-pressed') !== 'true';
      arrange.setAttribute('aria-pressed', on ? 'true' : 'false');
      root.classList.toggle('is-arranging', on);
      root.dispatchEvent(new CustomEvent('drishti:arrange', { bubbles: true, detail: { on: on } }));
    });
  }

  /* An event the renderer raises from a panel: { name, payload: { command } }. Only commands the Home's own tables carry run. */
  root.addEventListener('rachana:event', function (e) {
    var d = e.detail || {};
    var cmd = d.payload && d.payload.command;
    if (/^(open[0-7]?|open)$/.test(d.name || '') && typeof cmd === 'string' && cmd.trim()) {
      g.location.href = drishti_url('/go?q=') + encodeURIComponent(cmd.trim());
    }
  });

  buttons(root.querySelector('[data-home-viewas]'), root.querySelector('[data-home-viewas-group]'), 'View as', viewAsButtons(data), viewAs);
  buttons(root.querySelector('[data-home-hidden]'), root.querySelector('[data-home-hidden-group]'), 'Hidden', hiddenButtons(data), function (d) { send('show', d.value).then(again); }, true);
  layoutButtons(data);
  paint(data.view).then(function () { send('visited'); });       /* one visit per half hour is kept: "Since you were here" */
  D.roleHome = { root: root, paint: paint };
})(typeof window !== 'undefined' ? window : globalThis);

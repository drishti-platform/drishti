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
/* My data (routes/mydata_routes.py; docs/guides/DATA_GUIDE.md "Declared tables"): the person's declared tables, each with its drift in words, a Refresh that reads the
   file again (a new column is offered, never added silently), an Accept that takes the file's columns as they are now, and a Delete that removes the declaration and
   never the file. Add data opens the one drawer (drishti_adddata.js). Everything is the server's answer; nothing is kept here. */
(function () {
  'use strict';
  var W = window, root = document.querySelector('[data-mydata]');
  if (!root) { return; }
  var rows = root.querySelector('[data-rows]'), msg = root.querySelector('[data-msg]'), admin = root.getAttribute('data-admin') === 'yes';
  function url(p) { return typeof W.drishti_url === 'function' ? W.drishti_url(p) : p; }
  function say(t, bad) { msg.textContent = t || ''; msg.classList.toggle('md-bad', !!bad); }
  function call(method, path) {
    return W.fetch(url('/data/mine/api/' + path), { method: method, credentials: 'same-origin', headers: { Accept: 'application/json' } }).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (j) { if (!r.ok) { throw new Error(j.detail || ('The server answered ' + r.status)); } return j; });
    });
  }
  function cell(tr, text, cls) { var td = document.createElement('td'); if (cls) { td.className = cls; } td.textContent = text; tr.appendChild(td); return td; }
  function ago(iso) {
    if (!iso) { return 'never'; }
    return String(iso).replace('T', ' ').replace(/\.\d+Z?$|Z$/, '').slice(0, 16) + ' UTC';
  }
  function q(t) { return '?scope=' + (t.scope === 'shared' ? 'shared' : 'personal'); }
  function button(label, hook, fn) {
    var b = W.Drishti.elements.inputs_core.button(document, { label: label, cls: 'md-act', attrs: { 'data-act': hook }, onClick: fn });
    return b;
  }
  function draw(tables) {
    rows.textContent = '';
    if (!tables.length) {
      var tr = document.createElement('tr');
      tr.setAttribute('data-none', '');
      cell(tr, 'You have declared no table yet. Add data points a table at a file under a root your administrator approved.', 'text-muted-d').setAttribute('colspan', '7');
      rows.appendChild(tr);
      return;
    }
    tables.forEach(function (t) {
      var tr = document.createElement('tr');
      tr.setAttribute('data-table', t.name);
      var th = document.createElement('th'); th.scope = 'row'; th.className = 'mono'; th.textContent = t.name; tr.appendChild(th);
      cell(tr, t.scope === 'shared' ? 'shared' : 'personal');
      cell(tr, t.root + ' : ' + t.path + ' (' + t.format + ')', 'mono');
      cell(tr, String(Object.keys(t.columns || {}).length));
      cell(tr, ago(t.refreshedAt || t.declaredAt));
      var d = document.createElement('td');
      d.setAttribute('data-drift', '');
      if (t.drifted || (t.drift || []).length) {
        var ul = document.createElement('ul'); ul.className = 'md-drift';
        (t.drift || ['The file changed.']).forEach(function (w) { var li = document.createElement('li'); li.textContent = w; ul.appendChild(li); });
        d.appendChild(ul);
      } else { d.textContent = 'none'; }
      tr.appendChild(d);
      var a = document.createElement('td'); a.className = 'md-actions-cell';
      var mayEdit = t.scope !== 'shared' || admin;
      a.appendChild(button('Preview', 'preview', function () { preview(t); }));
      if (mayEdit) {
        a.appendChild(button('Refresh', 'refresh', function () { refresh(t, false); }));
        if (t.drifted) { a.appendChild(button('Accept the file\'s columns', 'accept', function () { refresh(t, true); })); }
        a.appendChild(button('Delete', 'delete', function () { remove(t); }));
      }
      var u = document.createElement('a'); u.className = 'md-use'; u.href = url('/pivot?source=' + encodeURIComponent('personal:' + t.name)); u.textContent = 'Open in the pivot';
      if (t.scope !== 'shared') { u.setAttribute('data-act', 'pivot'); a.appendChild(u); }
      tr.appendChild(a);
      rows.appendChild(tr);
    });
  }
  function load(thenSay) {
    return call('GET', 'tables').then(function (r) { draw(r.tables || []); if (thenSay) { say(thenSay); } }).catch(function (e) { rows.textContent = ''; say(e.message, true); });
  }
  function refresh(t, accept) {
    say('Reading ' + t.name + ' again…');
    call('POST', 'tables/' + encodeURIComponent(t.name) + '/refresh' + q(t) + (accept ? '&accept=true' : '')).then(function (r) {
      load((r.words || []).join(' ') || (r.fileChanged ? t.name + ' was read again.' : t.name + ': the file has not changed.'));
    }).catch(function (e) { say(e.message, true); });
  }
  function remove(t) {
    if (!W.confirm('Delete the table ' + t.name + '? The file is never touched, but boards that read it stop drawing.')) { return; }
    call('DELETE', 'tables/' + encodeURIComponent(t.name) + q(t)).then(function () { load(t.name + ' is deleted. The file is untouched.'); }).catch(function (e) { say(e.message, true); });
  }
  function preview(t) {
    call('GET', 'tables/' + encodeURIComponent(t.name) + '/preview' + q(t) + '&rows=8').then(function (r) {
      var cols = (r.columns || []).map(function (c) { return c.name; });
      var first = (r.preview || [])[0];
      say(t.name + ' reads ' + (r.preview || []).length + ' rows here; the first: ' + (first ? cols.map(function (c) { return c + ' = ' + first[c]; }).join(', ') : 'none') + '.');
    }).catch(function (e) { say(e.message, true); });
  }
  root.querySelector('[data-add-data]').addEventListener('click', function () {
    W.Drishti.addData.open({ admin: admin, onDone: function (e) { load(e.name + ' is declared.'); } });
  });
  W.addEventListener('dragover', function (e) { if (e.dataTransfer && Array.prototype.indexOf.call(e.dataTransfer.types || [], 'Files') >= 0) { e.preventDefault(); } });
  W.addEventListener('drop', function (e) {
    var f = e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0];
    if (f) { e.preventDefault(); W.Drishti.addData.open({ admin: admin, file: f, fileName: f.name, onDone: function (x) { load(x.name + ' is declared.'); } }); }
  });
  load();
})();

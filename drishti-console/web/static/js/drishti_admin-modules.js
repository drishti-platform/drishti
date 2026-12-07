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
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
/* Admin → Modules (templates/admin/modules.html; mock-ups docs/lenses/mockups/modules/2-admin-modules/a-tabs.html and admin-modules/C.html): the four tabs
   (Installed, Available, Access, Activity), the per-node summary strip, the per-module drawer and the honest "not available on this server yet" state of
   the parts whose server side is not built, all drawn by drishti-modules over the panels the page carries. A click on a module opens its drawer (what it
   is, what each node has, the switch with its required reason); the filter chips set the matrix's own filter box (drishti-grid's console table); the copy
   buttons put the install commands on the clipboard. One page load answers everything: no polling. */
(function () {
  'use strict';
  var root = document.querySelector('[data-admin-modules]');
  if (!root) { return; }
  var said = root.querySelector('[data-modules-said]');
  var M = window.Drishti && window.Drishti.Modules;
  var modules = [];
  try { modules = JSON.parse(root.getAttribute('data-modules-json') || '[]'); } catch (e) { modules = []; }
  var byId = {};
  modules.forEach(function (m) { byId[m.id] = m; });
  var drawer = null;

  function say(text) { if (said) { said.textContent = text; } }
  function csrf() { var m = document.querySelector('meta[name="csrf-token"]'); return m ? m.getAttribute('content') : ''; }
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }

  function show(id) {                              /* without the library: the detail in place, as before */
    root.querySelectorAll('[data-module-detail]').forEach(function (s) { s.hidden = s.getAttribute('data-module-detail') !== id; });
    root.querySelectorAll('tr[data-module]').forEach(function (r) { r.classList.toggle('mod-row-on', r.getAttribute('data-module') === id); });
  }

  function open(id) {
    var m = byId[id];
    if (!m || !drawer) { show(id); return; }
    var facts = root.querySelector('[data-module-detail="' + id + '"] dl');
    var where = M.nodeStrip(document, { nodes: (m.cells || []).map(function (c) { return { id: c.node, fingerprint: c.contentHash, routable: c.state !== 'unknown', agrees: !c.differs }; }), summary: m.state + ' on ' + (m.cells || []).length + (((m.cells || []).length === 1) ? ' node' : ' nodes') });
    drawer.show({ id: m.id, title: m.id, subtitle: m.title, enabled: !!m.enabled,
      sections: [{ title: 'Details', node: facts ? facts.cloneNode(true) : document.createTextNode('') }, { title: 'Where it is', node: where }] });
    root.querySelectorAll('tr[data-module]').forEach(function (r) { r.classList.toggle('mod-row-on', r.getAttribute('data-module') === id); });
  }

  function switchModule(id, on, reason) {
    return fetch(drishti_url('/admin/api/modules/switch'), {
      method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf() },
      body: JSON.stringify({ module: id, enabled: on, reason: reason })
    }).then(function (r) { return r.json().then(function (b) { if (!r.ok) { throw new Error(b.detail || ('The server refused (' + r.status + ')')); } return b; }); })
      .then(function (b) {
        var m = byId[id]; if (m) { m.enabled = !!b.enabled; m.on = !!b.on; }
        root.querySelectorAll('[data-module-detail="' + id + '"] [data-detail-switch]').forEach(function (d) { d.textContent = (b.on ? 'on' : 'off') + (b.switchSource ? ' (' + b.switchSource + ')' : ''); });
        return id + ' is ' + (b.on ? 'on' : 'off') + ' (' + (b.switchSource || 'switch ledger') + '). It takes effect as the server reports.';
      });
  }

  if (M) {
    var strip = root.querySelector('[data-nodestrip]');
    if (strip) { var nodes = JSON.parse(strip.getAttribute('data-nodes') || '[]'); strip.appendChild(M.nodeStrip(document, { nodes: nodes })); }
    root.querySelectorAll('[data-pending]').forEach(function (p) {
      var d = JSON.parse(p.getAttribute('data-pending') || '{}');
      if (p.getAttribute('data-pending-state') === 'error') { d.title = (d.title || 'This part') + ': the server did not answer'; d.needs = p.getAttribute('data-pending-detail'); }
      p.appendChild(M.unavailableState(document, { title: d.title || 'Not available', work: d.work, needs: d.needs, endpoint: d.endpoint }));
    });
    var box = root.querySelector('[data-modules-tabs]');
    if (box) {
      var tabs = Array.prototype.map.call(box.querySelectorAll('[data-tab-panel]'), function (p) {
        var c = p.getAttribute('data-tab-count');
        return { id: p.getAttribute('data-tab-panel'), label: p.getAttribute('data-tab-label'), count: c === null ? undefined : c, panel: p };
      });
      var strip2 = new M.ModuleTabs(document, { tabs: tabs, active: box.getAttribute('data-active') || 'installed', label: 'Modules',
        onChange: function (id) { try { history.replaceState(null, '', '?tab=' + encodeURIComponent(id)); } catch (x) { /* a page that may not rewrite its address */ } } });
      box.appendChild(strip2.element);
    }
    drawer = new M.ModuleDrawer(document, { onSwitch: switchModule, onClose: function () { root.querySelectorAll('tr.mod-row-on').forEach(function (r) { r.classList.remove('mod-row-on'); }); } });
    document.body.appendChild(drawer.element);
    root.querySelectorAll('[data-module-detail]').forEach(function (s) { s.hidden = true; });   /* the drawer carries the detail */
    var wanted = new URLSearchParams(window.location.search).get('module');
    if (wanted && byId[wanted]) { open(wanted); }
  }

  root.addEventListener('click', function (e) {
    var a = e.target.closest('[data-pick]');
    if (a && root.contains(a)) {
      e.preventDefault();
      var id = a.getAttribute('data-pick');
      open(id);
      try { history.replaceState(null, '', '?module=' + encodeURIComponent(id)); } catch (x) { /* a page that may not rewrite its address */ }
      return;
    }
    var c = e.target.closest('[data-copy-fix]');
    if (c) {
      var text = c.getAttribute('data-copy-fix') || '';
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(function () { say('Commands copied.'); }, function () { say('Select the commands and copy them.'); });
      } else { say('Select the commands and copy them.'); }
      return;
    }
    var f = e.target.closest('[data-filter]');
    if (f) {
      root.querySelectorAll('[data-filter]').forEach(function (b) {
        var on = b === f; b.classList.toggle('mod-chip-on', on); b.setAttribute('aria-pressed', on ? 'true' : 'false');
      });
      var q = root.querySelector('.tbl-pg-q');                   // the grid's own filter box
      if (q) { q.value = f.getAttribute('data-filter'); q.dispatchEvent(new Event('input', { bubbles: true })); }
    }
  });
})();

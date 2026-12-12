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
/* Admin → Connectors. The list is server-rendered; this filters it, and runs the editor: a form generated from the chosen plugin's settings
   (secrets accept ${ENV_VAR} or file: references only), a YAML tab, a Test tab (a throwaway instance on the draft), and History (diff and restore).
   The form and the YAML tab edit one draft: leaving a tab converts it through the server (render / parse), so what you see is what is saved.
   Every call is same-origin JSON to /admin/connectors/api/...; a connector's version travels as If-Match; text from the server is only ever put
   in the page as text. Keys: "n" the connector designer (new connector), "/" the filter, arrow keys move between the tabs, Esc closes a dialog. */
(function () {
  'use strict';
  var root = document.querySelector('[data-connectors]');
  if (!root) { return; }
  function $(s, from) { return (from || root).querySelector(s); }
  function $$(s, from) { return Array.prototype.slice.call((from || root).querySelectorAll(s)); }
  function el(tag, attrs, kids) {
    var e = document.createElement(tag);
    Object.keys(attrs || {}).forEach(function (k) {
      if (k === 'text') { e.textContent = attrs[k]; } else if (k === 'class') { e.className = attrs[k]; } else if (attrs[k] !== false && attrs[k] != null) { e.setAttribute(k, attrs[k] === true ? '' : attrs[k]); }
    });
    (kids || []).forEach(function (c) { if (c != null) { e.appendChild(typeof c === 'string' ? document.createTextNode(c) : c); } });
    return e;
  }
  function show(d) { if (d.showModal) { d.showModal(); } else { d.setAttribute('open', ''); } }
  function hide(d) { if (d.close) { d.close(); } else { d.removeAttribute('open'); } }
  function say(node, text, bad) { node.textContent = text; node.classList.toggle('t-bad', !!bad); node.classList.toggle('t-ok', !bad && !!text); }
  function q(s) { return encodeURIComponent(s); }
  function call(method, path, body, headers, query) {
    var o = { method: method, headers: Object.assign({}, headers || {}) };
    if (body !== undefined && body !== null) { o.headers['Content-Type'] = 'application/json'; o.body = JSON.stringify(body); }
    return fetch(drishti_url('/admin/connectors/api' + path + (query || '')), o).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (b) { return { ok: r.ok, status: r.status, body: b }; });
    });
  }
  function why(r) { return window.Drishti.drsMessage ? window.Drishti.drsMessage({ code: r.body.code || ('HTTP ' + r.status), detail: r.body.detail }, 'The request failed') : ((r.body.code ? r.body.code + ' ' : '') + (r.body.detail || 'The request failed')); }

  var msg = $('[data-msg]');
  var known = (root.getAttribute('data-kinds') || '').split(',').filter(Boolean);
  var SECRET_OK = /^(\$\{[A-Za-z_][A-Za-z0-9_]*\}|file:.+)$/;
  var SECRET_KEY = /password|passwd|secret|token|api[-_.]?key|access[-_.]?key|private[-_.]?key|credential/i;

  // ---- the list: filter ---------------------------------------------------------------------------------------------------
  var filter = $('[data-filter]'), none = $('[data-filter-none]'), stateSel = $('[data-state-filter]'), originSel = $('[data-origin-filter]');
  function applyFilter() {
    if (!filter) { return; }               // the detail page has the editor but no list
    var text = filter.value.trim().toLowerCase(), st = stateSel.value, org = originSel.value, shown = 0;
    $$('[data-list] tbody tr[data-conn]').forEach(function (tr) {
      var hit = (!text || tr.textContent.toLowerCase().indexOf(text) >= 0)
        && (!st || (st === 'problem' ? tr.getAttribute('data-has-problem') === 'yes' : tr.getAttribute('data-state') === st))
        && (!org || tr.getAttribute('data-origin') === org);
      tr.hidden = !hit; if (hit) { shown++; }
    });
    none.hidden = shown > 0 || !$('tr[data-conn]');
  }
  [filter, stateSel, originSel].filter(Boolean).forEach(function (n) { n.addEventListener('input', applyFilter); n.addEventListener('change', applyFilter); });

  // ---- confirm ------------------------------------------------------------------------------------------------------------
  var confirmDlg = $('[data-confirm-dialog]');
  function ask(title, text, uses, yesLabel) {
    return new Promise(function (resolve) {
      $('[data-confirm-title]').textContent = title;
      $('[data-confirm-text]').textContent = text;
      var ul = $('[data-confirm-uses]');
      ul.textContent = '';
      (uses || []).forEach(function (u) { ul.appendChild(el('li', { text: u })); });
      $('[data-confirm-yes]').textContent = yesLabel || 'Go ahead';
      var done = false;
      function finish(v) { if (done) { return; } done = true; hide(confirmDlg); resolve(v); }
      $('[data-confirm-yes]').onclick = function () { finish(true); };
      $('[data-confirm-no]').onclick = function () { finish(false); };
      confirmDlg.oncancel = function () { finish(false); };
      show(confirmDlg);
      $('[data-confirm-no]').focus();
    });
  }
  function usesOf(detail) { return (detail.usedBy || []).map(function (u) { return 'pack ' + u.pack + (u.kinds && u.kinds.length ? ' (' + u.kinds.join(', ') + ')' : ''); }); }

  // ---- row actions --------------------------------------------------------------------------------------------------------
  var onDetail = root.hasAttribute('data-detail');
  function reloadSoon(gone) { setTimeout(function () { if (gone && onDetail) { location.href = drishti_url('/admin/connectors'); } else { location.reload(); } }, 600); }
  function fetchDetail(name) { return call('GET', '/' + q(name)); }

  // Feedback on the button itself: stopping a connector takes a few seconds, and the page message may be scrolled out of view.
  function busy(btn, text) {
    if (!btn) { return function () {}; }
    var was = btn.textContent;
    btn.disabled = true; btn.setAttribute('aria-busy', 'true'); btn.textContent = text;
    return function (after) { btn.disabled = false; btn.removeAttribute('aria-busy'); btn.textContent = after || was; };
  }
  function toggle(name, on, btn) {
    fetchDetail(name).then(function (d) {
      if (!d.ok) { say(msg, why(d), true); return; }
      var uses = usesOf(d.body);
      var go = (!on && uses.length) ? ask('Disable ' + name + '?', 'These packs read through it and will show it as unavailable until it is switched on again:', uses, 'Disable')
                                    : Promise.resolve(true);
      go.then(function (yes) {
        if (!yes) { return; }
        say(msg, (on ? 'Enabling ' : 'Disabling ') + name + '…');
        var done = busy(btn, on ? 'Enabling…' : 'Disabling…');
        call('POST', '/' + q(name) + '/enabled', { enabled: on }, {}, uses.length && !on ? '?confirm=true' : '').then(function (r) {
          if (!r.ok) { done(); say(msg, why(r), true); if (btn) { btn.title = why(r); } return; }
          done(on ? 'Disable' : 'Enable');
          if (btn && btn.hasAttribute('data-toggle')) { btn.setAttribute('data-toggle', on ? 'disable' : 'enable'); }
          if (btn && btn.hasAttribute('data-act')) { btn.setAttribute('data-act', on ? 'disable' : 'enable'); }
          say(msg, name + (on ? ' is on.' : ' is off.'));
          reloadSoon();
        });
      });
    });
  }
  function reset(name) {
    fetchDetail(name).then(function (d) {
      if (!d.ok) { say(msg, why(d), true); return; }
      ask('Reset ' + name + ' to the default of pack ' + d.body.template + '?',
        'What you saved here is withdrawn: the pack\'s suggestion and your own site file decide again. Your text is kept in the history and can be restored.', usesOf(d.body), 'Reset').then(function (yes) {
        if (!yes) { return; }
        call('POST', '/' + q(name) + '/reset', null, d.body.etag ? { 'If-Match': d.body.etag } : {}).then(function (r) {
          if (!r.ok) { say(msg, why(r), true); return; }
          say(msg, name + ' is back to the pack\'s default and your site file.');
          reloadSoon();
        });
      });
    });
  }
  root.addEventListener('click', function (e) {
    var b = e.target.closest('button');
    var tr = b && b.closest('tr[data-conn]');
    if (!b || !tr) { return; }
    var name = tr.getAttribute('data-conn');
    if (b.hasAttribute('data-edit')) { openExisting(name, b); }
    else if (b.hasAttribute('data-toggle')) { toggle(name, b.getAttribute('data-toggle') === 'enable', b); }
    else if (b.hasAttribute('data-reset')) { reset(name); }
    else if (b.hasAttribute('data-lifecycle')) { lifecycle(name, b.getAttribute('data-lifecycle'), b); }
  });
  // suspend and resume (docs/architecture/LIFECYCLE.md): audited on the server, shown to the cluster; the page reloads to show the state
  function lifecycle(name, transition, btn) {
    var go = transition === 'suspend' ? ask('Suspend ' + name + '?', 'It stops pulling, and new reads answer "suspended" until it is resumed; reads already running finish. Its offsets, caches and pools are kept.', [], 'Suspend')
                                      : Promise.resolve(true);
    go.then(function (yes) {
      if (!yes) { return; }
      var done = busy(btn, transition === 'suspend' ? 'Suspending…' : 'Resuming…');
      call('POST', '/' + q(name) + '/lifecycle/' + transition).then(function (r) {
        if (!r.ok) { done(); say(msg, why(r), true); return; }
        done();
        say(msg, name + (transition === 'suspend' ? ' is suspended.' : ' is running again.'));
        reloadSoon();
      });
    });
  }

  // ---- the editor ---------------------------------------------------------------------------------------------------------
  // Every field is drishti-inputs' Form: the head (name, plugin, on, words) and a kind to add from the server's schemas
  // (core/admin_forms.py); the plugin's settings a Form built here from the plugin's own description (a fieldset per group, a secret a
  // masked field, a boolean or a list of values a select with the default first, the settings the plugin has no field for as rows).
  var I = window.Drishti.elements.inputs_forms;
  var dlg = $('[data-edit-dialog]'), tabs = $$('[data-tab]', dlg), panes = $$('[data-pane]', dlg);
  var HF = I.formOf($('[data-conn-head]', dlg)), KF = I.formOf($('[data-field-of=kind]', dlg));
  var f = { yaml: $('[data-yaml]') };
  var editMsg = $('[data-edit-msg]'), problemsList = $('[data-problems]'), groupsHost = $('[data-groups]'), chipsHost = $('[data-chips]');
  var plugins = null;                       // name -> {tls, settings:[...]}
  var draft = null;                         // {isNew, name, plugin, enabled, kinds, description, settings{}, etag, template, text}
  var tab = 'form', yamlDirty = false, opener = null;
  var SF = null, keys = {};                 // the settings' Form; a setting's name -> its path in the Form (names have dots)

  function loadPlugins() {
    if (plugins) { return Promise.resolve(plugins); }
    return call('GET', '/plugins').then(function (r) {
      plugins = {};
      ((r.body && r.body.plugins) || []).forEach(function (p) { plugins[p.name] = p; });
      HF.setOptions('plugin', Object.keys(plugins).sort());
      return plugins;
    });
  }
  KF.schema.properties.kind.suggest = known.slice();
  KF.setValue({ kind: '' });

  function setTab(name, focus) {
    tab = name;
    tabs.forEach(function (t) {
      var on = t.getAttribute('data-tab') === name;
      t.setAttribute('aria-selected', on ? 'true' : 'false');
      t.tabIndex = on ? 0 : -1;
      if (on && focus) { t.focus(); }
    });
    panes.forEach(function (p) { p.hidden = p.getAttribute('data-pane') !== name; });
    // History restores a kept file by itself: there is nothing in the draft to test or save on that tab
    $('[data-test]').hidden = name === 'history';
    $('[data-save]').hidden = name === 'history';
  }
  function fieldOf(field) {
    var m = /^settings\.(.+)$/.exec(field || '');
    return m ? keys[m[1]] || null : null;
  }
  // the first failing field is shown, focused and scrolled into view: the form is long and the Save bar is sticky
  function focusField(path) {
    if (!path || tab !== 'form' || !SF) { return; }
    var n = groupsHost.querySelector('[data-setting="' + path.name + '"]');
    if (n) { n.scrollIntoView({ block: 'center' }); }
    SF.focusField(path.path);
  }
  var secretErrors = {};
  function showProblems(list, focusFirst) {
    problemsList.textContent = '';
    var errors = Object.assign({}, secretErrors), first = null;
    (list || []).forEach(function (p) {
      problemsList.appendChild(el('li', { class: p.level === 'error' ? 't-bad' : 't-warn' }, [el('b', { text: (p.level === 'error' ? 'Error' : 'Note') + ' ' }), el('span', { class: 'mono', text: p.field + ': ' }), p.message]));
      var k = fieldOf(p.field);
      if (k && p.level === 'error' && !errors[k.path]) { errors[k.path] = p.message; if (!first) { first = k; } }
    });
    if (SF) { SF.showErrors(errors); }
    if (focusFirst && first) { focusField(first); }
  }

  // draft <-> form
  function readForm() {
    var settings = {}, h = HF.getValue();
    Object.keys(keys).forEach(function (name) {
      var v = String(SF.getField(keys[name].path) || '').trim();
      if (v !== '') { settings[name] = v; }
    });
    (SF ? SF.getField('extra') || [] : []).forEach(function (r) {
      var k = String(r.key || '').trim(), v = String(r.value || '').trim();
      if (k && v !== '') { settings[k] = v; }
    });
    draft.name = String(h.name || '').trim();
    draft.plugin = h.plugin || draft.plugin;
    draft.enabled = h.enabled === true;                                       // unticked: off, never left out
    draft.description = String(h.description || '').trim();
    draft.settings = settings;
    return draft;
  }
  // the proxy the connector uses now (masked by the server) and where it came from, for the Proxy section and the test
  function proxyLine(px) {
    if (px === undefined || px === null) { return 'The site default (drishti.http.proxy.*) applies unless you set proxy.url here, or write proxy: none to go direct.'; }
    if (px.error) { return 'Problem with the proxy settings: ' + px.error; }
    if (!px.enabled) { return 'No proxy: this connector goes direct' + (px.source === 'disabled' ? ' (proxy: none).' : ' (no proxy is configured here or by the site).'); }
    var t = 'Effective proxy: ' + px.url + ', from the ' + px.sourceLabel + (px.username ? '; user ' + px.username + ', password ' + (px.password || 'none') : '') +
      ((px.noProxy || []).length ? '; direct for ' + px.noProxy.join(', ') : '') + '.';
    return px.note ? t + ' ' + px.note + '.' : t;
  }
  function buildForm() {
    if (SF) { SF.destroy && SF.destroy(); }
    var built = window.Drishti.connSettings.build(groupsHost, plugins[draft.plugin], draft.settings, proxyLine(draft.proxy));   // the one settings form (drishti_conn-settings.js)
    SF = built.form;
    keys = built.keys;
    secretErrors = {};
  }
  function chips() {
    chipsHost.textContent = '';
    draft.kinds.forEach(function (k) {
      var rm = el('button', { type: 'button', class: 'conn-chip-x', 'aria-label': 'Remove kind ' + k, text: '×' });
      rm.addEventListener('click', function () { draft.kinds = draft.kinds.filter(function (x) { return x !== k; }); chips(); });
      var odd = known.length > 0 && known.indexOf(k) < 0;
      chipsHost.appendChild(el('span', { class: 'conn-chip mono' + (odd ? ' conn-chip-odd' : ''), title: odd ? 'No loaded pack owns this kind: it is kept, and reads nothing until a pack does' : null }, [k, odd ? el('span', { class: 't-warn', text: ' (no pack owns it)' }) : null, rm]));
    });
  }
  function addKind() {
    var k = String(KF.getField('kind') || '').trim();
    if (k && draft.kinds.indexOf(k) < 0) {
      draft.kinds.push(k); chips();
      if (known.length && known.indexOf(k) < 0) { say(editMsg, 'Note: no loaded pack owns the kind ' + k + '. It is kept, and reads nothing until a pack does.', false); }
    }
    KF.setValue({ kind: '' }); KF.focusField('kind');
  }
  $('[data-kind-add]').addEventListener('click', addKind);
  $('[data-field-of=kind]', dlg).addEventListener('keydown', function (e) { if (e.key === 'Enter' && e.target.matches('[data-kind-in]')) { e.preventDefault(); addKind(); } });

  function fillForm() {
    HF.schema.properties.name.readOnly = !draft.isNew;
    HF.schema.properties.plugin.readOnly = !draft.isNew;
    HF.setValue({ name: draft.name, plugin: draft.plugin, enabled: draft.enabled !== false, description: draft.description || '' });
    $('[data-file-name]').textContent = (draft.name || 'name') + '.yaml';
    chips();
    buildForm();
  }
  HF.on('change', function (e) {
    if (e.path === 'name') { $('[data-file-name]').textContent = (String(e.value || '').trim() || 'name') + '.yaml'; }
    if (e.path === 'plugin') { readForm(); buildForm(); }
  });

  // client-side guard: a credential is only a reference (the server checks too)
  function checkSecrets() {
    var bad = 0, first = null;
    secretErrors = {};
    Object.keys(keys).forEach(function (name) {
      var k = keys[name], n = groupsHost.querySelector('[data-setting="' + name + '"]');
      if (!n || !n.hasAttribute('data-secret')) { return; }
      var v = String(SF.getField(k.path) || '').trim();
      if (v !== '' && !SECRET_OK.test(v)) {
        secretErrors[k.path] = 'A credential is never written into a connector file. Use an environment reference such as ${' + name.replace(/[^A-Za-z0-9]+/g, '_').toUpperCase() + '} or file:/run/secrets/name.';
        bad++; if (!first) { first = k; }
      }
    });
    (SF.getField('extra') || []).forEach(function (r, i) {
      var k = String(r.key || ''), v = String(r.value || '').trim();
      if (SECRET_KEY.test(k) && v !== '' && !SECRET_OK.test(v)) { bad++; secretErrors['extra[' + i + '].value'] = 'A credential: use ${ENV_VAR} or file:/path.'; say(editMsg, k + ' is a credential: use ${ENV_VAR} or file:/path, never the value itself.', true); }
    });
    SF.showErrors(secretErrors);
    if (first) { focusField(first); }
    return bad === 0;
  }

  // tab switching converts the draft through the server
  function toYaml() {
    readForm();
    return call('POST', '/' + q(draft.name || 'draft') + '/render', { plugin: draft.plugin, enabled: draft.enabled, kinds: draft.kinds, description: draft.description, settings: draft.settings }).then(function (r) {
      if (!r.ok) { say(editMsg, why(r), true); return false; }
      f.yaml.value = r.body.text; yamlDirty = false; return true;
    });
  }
  function fromYaml() {
    return call('POST', '/' + q(draft.name || 'draft') + '/parse', { text: f.yaml.value }).then(function (r) {
      if (!r.ok) { say(editMsg, why(r), true); return false; }
      if (!r.body.plugin) { showProblems(r.body.problems); say(editMsg, 'The YAML cannot be read yet; fix it before leaving this tab.', true); return false; }
      draft.plugin = r.body.plugin; draft.enabled = r.body.enabled; draft.kinds = r.body.kinds || []; draft.description = r.body.description || ''; draft.settings = r.body.settings || {};
      if (!plugins[draft.plugin]) { say(editMsg, 'No plugin named ' + draft.plugin + '.', true); }
      fillForm(); showProblems(r.body.problems); yamlDirty = false; return true;
    });
  }
  function go(name, focus) {
    if (name === tab) { return Promise.resolve(); }
    say(editMsg, '');
    var leaving = tab;
    var step = Promise.resolve(true);
    if (leaving === 'form' && (name === 'yaml')) { step = toYaml(); }
    else if (leaving === 'yaml' && yamlDirty && name !== 'yaml') { step = fromYaml(); }
    return step.then(function (ok) {
      if (!ok) { return; }
      setTab(name, focus);
      if (name === 'history') { loadHistory(); }
      if (name === 'yaml' && !focus) { f.yaml.focus(); }
    });
  }
  tabs.forEach(function (t) { t.addEventListener('click', function () { go(t.getAttribute('data-tab')); }); });
  $('[data-tabs]').addEventListener('keydown', function (e) {
    var order = tabs.filter(function (t) { return !t.hidden; }), i = order.indexOf(document.activeElement);
    if (i < 0) { return; }
    var next = e.key === 'ArrowRight' ? (i + 1) % order.length : e.key === 'ArrowLeft' ? (i - 1 + order.length) % order.length : e.key === 'Home' ? 0 : e.key === 'End' ? order.length - 1 : -1;
    if (next >= 0) { e.preventDefault(); go(order[next].getAttribute('data-tab'), true); }
  });
  f.yaml.addEventListener('input', function () { yamlDirty = true; });

  // a draft as the request body: the YAML as typed when that is what was edited, else the form's fields
  function bodyNow() {
    if (tab === 'yaml' || (yamlDirty && tab !== 'form')) { return { text: f.yaml.value }; }
    readForm();
    return { plugin: draft.plugin, enabled: draft.enabled, kinds: draft.kinds, description: draft.description, settings: draft.settings };
  }
  function headName() { return String(HF.getField('name') || '').trim(); }
  function nameNow() { return tab === 'yaml' ? (draft.name || headName()) : (headName() || draft.name); }

  function open(opts) {
    opener = opts.from || null;
    return loadPlugins().then(function () {
      draft = opts.draft;
      yamlDirty = false;
      $('[data-title]').textContent = draft.isNew ? 'New connector' : 'Connector ' + draft.name;
      $('[data-origin-note]').textContent = opts.note || '';
      tabs.filter(function (t) { return t.getAttribute('data-tab') === 'history'; }).forEach(function (t) { t.hidden = draft.isNew || !draft.hasFile; });
      showProblems(opts.problems || []);
      say(editMsg, '');
      $('[data-test-out]').textContent = '';
      $('[data-history]').textContent = '';
      $('[data-diff]').hidden = true;
      fillForm();
      if (opts.yaml != null) { f.yaml.value = opts.yaml; }
      setTab('form');
      if (!dlg.open) { show(dlg); }
      HF.focusField(draft.isNew ? 'name' : 'description');
    });
  }
  function openExisting(name, from) {
    return fetchDetail(name).then(function (r) {
      if (!r.ok) { say(msg, why(r), true); return; }
      var c = r.body;
      var d = { isNew: false, hasFile: !!c.text, name: name, plugin: c.plugin, enabled: c.enabled, kinds: c.kinds || [], description: c.description || '', settings: c.settings || {}, etag: c.etag, template: c.template, text: c.text, proxy: c.proxy };
      var note = c.origin === 'file' ? 'Defined by your site file ' + (c.file || name + '.yaml') + ' (read only here; what you save is kept in the database, over it).' + (c.template ? ' Pack ' + c.template + ' suggests a default; Reset in the list withdraws what you saved.' : '')
        : c.origin === 'pack' ? 'Defined by pack ' + c.template + '. What you save is kept in the database over it; no file is written.'
        : 'Created here and kept in the database; no file is written. Credentials show as *** and must be re-entered as ${ENV_VAR} references.';
      var go2 = c.text ? call('POST', '/' + q(name) + '/parse', { text: c.text }) : Promise.resolve(null);
      return go2.then(function (p) {
        if (p && p.ok && p.body.plugin) {
          d.plugin = p.body.plugin; d.enabled = p.body.enabled; d.kinds = p.body.kinds || []; d.description = p.body.description || ''; d.settings = p.body.settings || {};
        }
        return open({ from: from, draft: d, note: note, problems: (c.problems || []).map(function (x) { return { level: 'warning', field: name, message: x }; }), yaml: c.text });
      });
    });
  }
  var newBtn = $('[data-new]');
  dlg.addEventListener('close', function () { if (opener && document.body.contains(opener)) { opener.focus(); } });
  $('[data-close]', dlg).addEventListener('click', function () { hide(dlg); });

  // ---- test ---------------------------------------------------------------------------------------------------------------
  function renderTest(t) {
    var host = $('[data-test-out]');
    host.textContent = '';
    host.appendChild(el('p', { class: t.ok ? 't-ok' : 't-bad', role: t.ok ? 'status' : 'alert',
      text: t.ok ? 'Reachable: health ' + t.health + ', ' + t.ms + ' ms.' : 'Problem: ' + (t.error || 'not reachable') }));
    if (t.hint) { host.appendChild(el('p', { class: 'conn-hint-box', text: t.hint })); }
    if (t.via) { host.appendChild(el('p', { class: 'text-muted-d', 'data-test-via': true, text: 'The test went ' + t.via + '.' })); }
    else if (t.proxy && t.proxy.enabled) { host.appendChild(el('p', { class: 'text-muted-d', 'data-test-via': true, text: 'The test went direct: ' + (t.proxy.note || 'the target is on the no-proxy list.') })); }
    (t.warnings || []).forEach(function (w) { host.appendChild(el('p', { class: 't-warn', text: 'Note: ' + w })); });
    if (!t.ok || !(t.kinds || []).length) { if (t.ok) { host.appendChild(el('p', { class: 'text-muted-d', text: 'It started and is healthy. It names no kinds to ask about, so nothing was read.' })); } return; }
    var tb = el('tbody');
    t.kinds.forEach(function (k) {
      if (!k.dates.length) { tb.appendChild(el('tr', {}, [el('td', { class: 'mono', text: k.kind }), el('td', { text: '—' }), el('td', { class: 'mono', text: '0' }), el('td', { text: k.note || '' })])); }
      k.dates.forEach(function (d) {
        tb.appendChild(el('tr', {}, [el('td', { class: 'mono', text: k.kind }), el('td', { class: 'mono', text: d.date || '(undated)' }),
          el('td', { class: 'mono ds-num', text: (k.exact ? '' : '≥ ') + window.Drishti.elements.values.formatNumber(Number(d.rows)) }), el('td', { text: k.note || '' })]));
      });
    });
    host.appendChild(el('div', { class: 'tbl-wrap' }, [el('table', { class: 'tbl adm-tbl', 'data-plain': true }, [el('caption', { class: 'visually-hidden', text: 'What the connector holds' }),
      el('thead', {}, [el('tr', {}, ['Kind', 'Business date', 'Rows', ''].map(function (h) { return el('th', { scope: 'col', text: h }); }))]), tb])]));
  }
  $('[data-test]').addEventListener('click', function () {
    if (tab === 'form' && !checkSecrets()) {
      say(editMsg, 'Not tried: a credential holds the value itself. Use a ${ENV_VAR} or file: reference, then test again.', true);
      return;
    }
    var name = nameNow() || 'draft';
    say(editMsg, 'Trying the settings on the real source…');
    go('test').then(function () {
      $('[data-test-out]').textContent = '';
      call('POST', '/' + q(name) + '/test', bodyNow()).then(function (r) {
        if (!r.ok) { say(editMsg, why(r), true); return; }
        say(editMsg, r.body.ok ? 'The connection works.' : 'There is a problem.', !r.body.ok);
        renderTest(r.body);
      });
    });
  });

  // ---- save ---------------------------------------------------------------------------------------------------------------
  function save(confirmed) {
    if (tab === 'form' && !checkSecrets()) { say(editMsg, 'Not saved: a credential holds the value itself. Use a ${ENV_VAR} or file: reference.', true); return; }
    var name = nameNow();
    if (!name) { say(editMsg, 'Give the connector a name.', true); setTab('form'); HF.showErrors({ name: 'Give the connector a name' }); HF.focusField('name'); return; }
    HF.showErrors({});
    var idle = busy($('[data-save]'), 'Saving…');
    say(editMsg, 'Saving…');
    var headers = draft.etag ? { 'If-Match': draft.etag } : {};
    call('PUT', '/' + q(name), bodyNow(), headers, confirmed ? '?confirm=true' : '').then(function (r) {
      if (!r.ok) {
        idle('Save');
        say(editMsg, 'Not saved: ' + why(r), true);
        if (r.status === 409 && /changed since you read it|already exists/.test(r.body.detail || '')) {
          var reload = el('button', { type: 'button', class: 'fk', text: 'Load the current version' });
          reload.addEventListener('click', function () { hide(dlg); openExisting(name, opener); });
          editMsg.appendChild(document.createTextNode(' '));
          editMsg.appendChild(reload);
        }
        if (r.status === 422) { call('POST', '/' + q(name) + '/validate', bodyNow()).then(function (v) { if (v.ok) { showProblems(v.body.problems, true); } }); }
        return;
      }
      var c = r.body, warn = (c.warnings || []);
      showProblems(warn);
      say(editMsg, name + ' is saved' + (c.state ? ' and ' + String(c.state).toLowerCase().replace('not_loaded', 'not started') : '') + (c.problems && c.problems.length ? '. ' + c.problems[0] : '.'), !!(c.problems && c.problems.length && c.state === 'FAILED'));
      draft.etag = c.etag; draft.isNew = false; draft.hasFile = true; draft.name = name;
      reloadSoon();
    });
  }
  $('[data-save]').addEventListener('click', function () { save(false); });

  // ---- history: diff and restore -------------------------------------------------------------------------------------------
  function diffLines(a, b) {
    var x = a.split('\n'), y = b.split('\n'), n = x.length, m = y.length, t = [], i, j;
    for (i = 0; i <= n; i++) { t.push(new Array(m + 1).fill(0)); }
    for (i = n - 1; i >= 0; i--) { for (j = m - 1; j >= 0; j--) { t[i][j] = x[i] === y[j] ? t[i + 1][j + 1] + 1 : Math.max(t[i + 1][j], t[i][j + 1]); } }
    var out = []; i = 0; j = 0;
    while (i < n && j < m) {
      if (x[i] === y[j]) { out.push(['  ', x[i]]); i++; j++; }
      else if (t[i + 1][j] >= t[i][j + 1]) { out.push(['- ', x[i]]); i++; }
      else { out.push(['+ ', y[j]]); j++; }
    }
    while (i < n) { out.push(['- ', x[i++]]); }
    while (j < m) { out.push(['+ ', y[j++]]); }
    return out;
  }
  function showDiff(oldText, label) {
    var pre = $('[data-diff]');
    pre.textContent = '';
    var cur = draft.text || '';
    pre.appendChild(el('span', { class: 'conn-diff-h', text: '--- ' + label + '\n+++ current text\n' }));
    diffLines(oldText, cur).forEach(function (l) {
      pre.appendChild(el('span', { class: l[0] === '+ ' ? 'conn-add' : l[0] === '- ' ? 'conn-del' : 'conn-same', text: l[0] + l[1] + '\n' }));
    });
    pre.hidden = false;
  }
  // when a version was kept, in the zone the page shows (the top bar's "known at" zone), with the zone named: 2026-10-06 05:00:00 EDT
  var zone = root.getAttribute('data-zone') || '';
  function savedAt(h) {
    var m = /^(\d{4})(\d{2})(\d{2})T(\d{2})(\d{2})(\d{2})/.exec(h.id), when = h.at ? new Date(h.at) : (m ? new Date(Date.UTC(+m[1], m[2] - 1, +m[3], +m[4], +m[5], +m[6])) : null);
    if (!when || isNaN(when.getTime())) { return h.id; }
    try {
      var o = { year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false, timeZoneName: 'short' };
      if (zone) { o.timeZone = zone; }
      return new Intl.DateTimeFormat('sv-SE', o).format(when);
    } catch (e) { return when.toISOString().replace('T', ' ').slice(0, 19) + ' UTC'; }
  }
  function loadHistory() {
    var host = $('[data-history]');
    host.textContent = 'Reading the history…';
    call('GET', '/' + q(draft.name)).then(function (r) {
      host.textContent = '';
      if (!r.ok) { say(editMsg, why(r), true); return; }
      draft.text = r.body.text || ''; draft.etag = r.body.etag;
      var hist = r.body.history || [];
      if (!hist.length) { host.appendChild(el('p', { class: 'text-muted-d', text: 'No earlier version yet: the first change keeps the text it replaces.' })); return; }
      var tb = el('tbody');
      hist.forEach(function (h) {
        var view = el('button', { type: 'button', class: 'fk', text: 'Show changes', 'aria-label': 'Show what changed since version ' + h.id });
        var put = el('button', { type: 'button', class: 'fk', text: 'Restore', 'aria-label': 'Restore version ' + h.id });
        view.addEventListener('click', function () {
          call('GET', '/' + q(draft.name) + '/history/' + q(h.id)).then(function (v) { if (v.ok) { showDiff(v.body.text, h.id); } else { say(editMsg, why(v), true); } });
        });
        put.addEventListener('click', function () {
          ask('Restore version ' + h.id + '?', 'It becomes the connector\'s Admin edit and is applied at once, on every node; the current text is kept in the history.', [], 'Restore').then(function (yes) {
            if (!yes) { return; }
            call('POST', '/' + q(draft.name) + '/restore/' + q(h.id), null, draft.etag ? { 'If-Match': draft.etag } : {}, '?confirm=true').then(function (x) {
              if (!x.ok) { say(editMsg, why(x), true); return; }
              say(editMsg, 'Version ' + h.id + ' is back.');
              reloadSoon();
            });
          });
        });
        tb.appendChild(el('tr', {}, [el('td', { class: 'mono', text: savedAt(h) }), el('td', { class: 'mono', text: h.bytes + ' bytes' }), el('td', {}, [view, put])]));
      });
      host.appendChild(el('div', { class: 'tbl-wrap' }, [el('table', { class: 'tbl adm-tbl', 'data-plain': true }, [el('caption', { class: 'visually-hidden', text: 'Kept earlier versions, newest first' }),
        el('thead', {}, [el('tr', {}, ['Saved', 'Size', ''].map(function (h) { return el('th', { scope: 'col', text: h }); }))]), tb])]));
    });
  }

  // ---- keys ---------------------------------------------------------------------------------------------------------------
  function noDialog() { return !dlg.open && !confirmDlg.open; }
  if (newBtn) {
    window.Drishti.keys.register({ id: 'connectors.new', keys: ['N'], scope: 'screen', area: 'admin-connectors', group: 'Connectors', description: 'A new connector',
      when: noDialog, run: function () { window.location.assign(drishti_url('/build/connector/designer')); } });
  }
  if (filter) {
    window.Drishti.keys.register({ id: 'connectors.filter', keys: ['/'], scope: 'screen', area: 'admin-connectors', group: 'Connectors', description: 'Focus the filter',
      when: noDialog, run: function () { filter.focus(); } });
  }

  // links from a pack: ?name=x opens it, ?new=x goes to the connector designer, pre-filled from the pack's suggestion
  var params = new URLSearchParams(location.search);
  if (params.get('name')) {
    openExisting(params.get('name'), null).then(function () {
      if (params.get('tab') === 'history') { go('history'); }
      else if (params.get('tab') === 'test') { $('[data-test]').click(); }
    });
  }
  else if (params.get('new')) { window.location.replace(drishti_url('/build/connector/designer?new=' + q(params.get('new')))); }      // creating is the designer's job: a pack's old link lands there, pre-filled from its suggestion

  // the connector's own page (/admin/connectors/<name>): its buttons reuse the list's actions and the editor
  if (onDetail) {
    var me = root.getAttribute('data-detail');
    root.addEventListener('click', function (e) {
      var b = e.target.closest('button[data-act]');
      if (!b) { return; }
      var act = b.getAttribute('data-act');
      if (act === 'edit') { openExisting(me, b); }
      else if (act === 'history') { openExisting(me, b).then(function () { go('history'); }); }
      else if (act === 'test') { openExisting(me, b).then(function () { $('[data-test]').click(); }); }
      else if (act === 'enable' || act === 'disable') { toggle(me, act === 'enable', b); }
      else if (act === 'reset') { reset(me); }
      else if (act === 'post-action') {               // a module's connector action (core/plugins.py connector_action)
        b.disabled = true;
        fetch(drishti_url(b.dataset.url.replace('{name}', q(me))), { method: 'POST' }).then(function (r) {
          return r.json().catch(function () { return {}; }).then(function (x) { return { ok: r.ok, status: r.status, body: x }; });
        }).then(function (r) {
          b.disabled = false;
          if (!r.ok) { say(msg, why(r), true); return; }
          say(msg, r.body.status === 'applied' ? 'Applied ' + r.body.rows + ' intraday update' + (r.body.rows === 1 ? '' : 's') + ' as batch ' + r.body.batchId
            : 'Nothing to apply: ' + (r.body.status || 'no window waiting'), false);
        });
      }
    });
  }
})();

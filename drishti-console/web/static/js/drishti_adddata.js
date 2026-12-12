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
/* The Add data drawer (docs/guides/DATA_GUIDE.md "Declared tables"; i10b u1): ONE drawer, four steps, for the My data page and for the Rupaka designer's Fields pane.
   1 Source: a root and a file under it. 2 Types: the columns found and a typed preview, each type adjustable. 3 Name: the table's name, personal (shared for an
   administrator only). 4 Done: the result in words, with the first rows as the table reads them. It calls the server's preview endpoints through the console's
   same-origin pass-through (/data/mine/api/...), nothing else; every refusal is the server's words. Built from Drishti Elements (the drawer, the select,
   the buttons); Drishti.addData.open({onDone(entry), onUse(entry), file, fileName, admin}) opens it. A file from the person's computer (chosen in step 1 or dropped on
   the page) is streamed to the person's own upload space (POST /data/mine/api/uploads, the root 'personal'), then read like any file under a root. */
(function () {
  'use strict';
  var W = window, D = W.Drishti;
  var TYPES = ['string', 'integer', 'decimal', 'boolean', 'date', 'timestamp'];
  var NAME = /^[A-Za-z0-9_][A-Za-z0-9_.-]{0,79}$/;
  var STEPS = ['Source', 'Types', 'Name', 'Done'];
  function url(p) { return typeof W.drishti_url === 'function' ? W.drishti_url(p) : p; }
  function el(tag, cls, text, attrs) {
    var e = document.createElement(tag);
    if (cls) { e.className = cls; }
    if (text !== undefined && text !== null) { e.textContent = text; }
    Object.keys(attrs || {}).forEach(function (k) { if (attrs[k] !== null && attrs[k] !== undefined && attrs[k] !== false) { e.setAttribute(k, attrs[k] === true ? '' : String(attrs[k])); } });
    return e;
  }
  function call(method, path, body) {
    var init = { method: method, credentials: 'same-origin', headers: { Accept: 'application/json' } };
    if (body !== undefined) { init.body = JSON.stringify(body); init.headers['Content-Type'] = 'application/json'; }
    return W.fetch(url('/data/mine/api/' + path), init).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (j) {
        if (!r.ok) { var e = new Error(j.detail || ('The server answered ' + r.status)); e.code = j.code; e.status = r.status; throw e; }
        return j;
      });
    });
  }
  function words(n, one, many) { return n + ' ' + (n === 1 ? one : many); }
  function stem(path) { return String(path || '').split('/').pop().replace(/\.(gz|csv|json|jsonl|parquet)$/gi, '').replace(/\.(csv|json|jsonl|parquet)$/gi, '').replace(/[^A-Za-z0-9_.-]+/g, '_').replace(/^[^A-Za-z0-9_]+/, ''); }

  var box = null, state = null, opts = {}, close = null, mine = [];

  function build() {
    var E = W.Drishti.elements, I = Object.assign({}, E.inputs_core, E.inputs_dates, E.inputs_code, E.inputs_forms, E.inputs_filters);
    box = el('aside', 'ad', null, { 'data-adddata': '', hidden: true, role: 'dialog', 'aria-modal': 'true', 'aria-labelledby': 'adTitle' });
    var head = el('header', 'ad-head');
    head.appendChild(el('h2', 'ad-title', 'Add data', { id: 'adTitle' }));
    var x = I.button(document, { label: 'Close', variant: 'link', cls: 'ad-close', attrs: { 'aria-label': 'Close Add data' }, onClick: function () { shut(); } });
    head.appendChild(x);
    box.appendChild(head);
    var ol = el('ol', 'ad-steps', null, { 'aria-label': 'Steps' });
    STEPS.forEach(function (s, i) { ol.appendChild(el('li', '', (i + 1) + ' ' + s, { 'data-step-tab': i + 1 })); });
    box.appendChild(ol);
    ['source', 'types', 'name', 'done'].forEach(function (n, i) { box.appendChild(el('section', 'ad-panel', null, { 'data-step': i + 1, 'data-panel': n, hidden: true })); });
    box.appendChild(el('p', 'ad-msg', '', { 'data-ad-msg': '', role: 'alert' }));
    var foot = el('footer', 'ad-foot');
    foot.appendChild(I.button(document, { label: 'Back', cls: 'ad-back', attrs: { 'data-ad-back': '' }, onClick: function () { go(state.step - 1); } }));
    foot.appendChild(I.button(document, { label: 'Next', variant: 'primary', cls: 'ad-next', attrs: { 'data-ad-next': '' }, onClick: next }));
    box.appendChild(foot);
    document.body.appendChild(box);
    drawSource();
    drawName();
  }

  var $ = function (sel) { return box.querySelector(sel); };
  function say(text, bad) { var m = $('[data-ad-msg]'); m.textContent = text || ''; m.classList.toggle('ad-bad', !!bad); }

  // ---- step 1: a root and a file ---------------------------------------------------------------------------------------------------
  function drawSource() {
    var p = $('[data-panel=source]'), I = W.Drishti.elements.inputs_core;
    p.textContent = '';
    p.appendChild(el('p', 'ad-help', 'Bring a file from your computer, or pick a folder your administrator approved (a root) and the file under it. Parquet, CSV and JSON Lines, each optionally .gz, are read; a file you bring is kept in your own upload space, visible to you only.'));
    p.appendChild(el('p', 'ad-drop-note', '', { 'data-ad-dropnote': '', hidden: true }));
    var up = el('label', 'ad-field', 'A file from your computer');
    state.picker = el('input', 'ad-input', null, { type: 'file', 'data-ad-file': '', accept: '.csv,.tsv,.json,.jsonl,.ndjson,.parquet,.gz' });
    state.picker.addEventListener('change', function () { var f = state.picker.files && state.picker.files[0]; if (f) { uploadFile(f); } });
    up.appendChild(state.picker);
    p.appendChild(up);
    var lab = el('label', 'ad-field', 'Root');
    state.rootBox = I.selectElement(document, { options: [['', 'Reading the roots you may use…']], label: 'Root' }, { 'data-ad-root': '', class: 'ad-select' });
    lab.appendChild(state.rootBox);
    p.appendChild(lab);
    var l2 = el('label', 'ad-field', 'File under the root');
    state.path = el('input', 'ad-input', null, { type: 'text', 'data-ad-path': '', placeholder: 'sales.csv, or macro/2024/*.parquet', autocomplete: 'off', spellcheck: 'false' });
    state.path.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); next(); } });
    l2.appendChild(state.path);
    p.appendChild(l2);
    p.appendChild(el('p', 'ad-help ad-small', 'The path is always under the root: .., an absolute path, ~ and a web address are refused. The root personal is your upload space.'));
  }
  function loadRoots() {
    return call('GET', 'roots').then(function (r) {
      var roots = r.roots || [];
      state.noRoots = !roots.length;
      var opts2 = roots.length ? roots.map(function (x) { return { value: x.name, label: x.name + (x.description ? ' · ' + x.description : '') }; }) : [{ value: '', label: 'No root is open to you' }];
      state.rootBox.component.setOptions(opts2, roots.length ? (state.wantRoot || roots[0].name) : '');
      if (!roots.length) { say('No source root is open to you. An administrator grants a role sources:declare:<root> in Admin, Roles.', true); }
      nav();
    }).catch(function (e) { say(e.message, true); });
  }
  /** Streams a file from the person's computer into their upload space, then reads it as the file under the root personal. The server's words answer a refusal (quota, size, name). */
  function uploadFile(f) {
    if (state.busy) { return Promise.resolve(); }
    busy(true, 'Uploading ' + f.name + '…');
    return W.fetch(url('/data/mine/api/uploads?file=' + encodeURIComponent(f.name)), { method: 'POST', credentials: 'same-origin',
      headers: { 'Content-Type': 'application/octet-stream', Accept: 'application/json' }, body: f }).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (j) {
        if (!r.ok) { var e = new Error(j.detail || ('The server answered ' + r.status)); e.code = j.code; throw e; }
        return j;
      });
    }).then(function (u) {
      state.wantRoot = 'personal';
      state.uploaded = u.name;
      busy(false);
      return inspect('personal', u.name);
    }).catch(function (e) { busy(false); say(e.message, true); });
  }
  function loadMine() {
    return call('GET', 'tables?scope=personal').then(function (r) { mine = (r.tables || []).map(function (t) { return t.name; }); }).catch(function () { mine = []; });
  }

  // ---- step 2: types and the typed preview -------------------------------------------------------------------------------------------
  function drawTypes() {
    var p = $('[data-panel=types]'), I = W.Drishti.elements.inputs_core, ins = state.inspection;
    p.textContent = '';
    p.appendChild(el('p', 'ad-help', 'Format found: ' + ins.format + ', ' + words(ins.size || 0, 'byte', 'bytes') + '. ' + words((ins.columns || []).length, 'column', 'columns') +
      '. Change a type where the guess is wrong; the table keeps the types you set (nothing is guessed at query time).'));
    var t = el('table', 'tbl ad-tbl', null, { 'data-ad-columns': '' });
    t.appendChild(el('caption', 'visually-hidden', 'Columns found and their types'));
    var hr = el('tr');
    ['Column', 'Type', 'First value'].forEach(function (h) { hr.appendChild(el('th', '', h, { scope: 'col' })); });
    t.appendChild(el('thead')).appendChild(hr);
    var tb = el('tbody');
    var first = (ins.preview || [])[0] || {};
    state.types = {};
    (ins.columns || []).forEach(function (c) {
      state.types[c.name] = c.type;
      var tr = el('tr', '', null, { 'data-col': c.name });
      tr.appendChild(el('th', 'ad-col', c.name, { scope: 'row' }));
      var list = TYPES.indexOf(c.type) < 0 ? [c.type].concat(TYPES) : TYPES;
      var s = I.selectElement(document, { options: list.map(function (x) { return [x, x]; }), value: c.type, label: 'Type of ' + c.name }, { 'data-ad-type': c.name, class: 'ad-select' });
      s.addEventListener('change', function () { state.types[c.name] = s.value; tr.classList.toggle('ad-changed', s.value !== c.type); });
      tr.appendChild(el('td')).appendChild(s);
      var v = first[c.name];
      tr.appendChild(el('td', 'ad-sample', v === null || v === undefined ? '' : String(v)));
      tb.appendChild(tr);
    });
    t.appendChild(tb);
    var wrap = el('div', 'tbl-wrap ad-wrap');
    wrap.appendChild(t);
    p.appendChild(wrap);
    p.appendChild(el('h3', 'ad-h', 'Preview'));
    p.appendChild(previewTable(ins.preview || [], (ins.columns || []).map(function (c) { return c.name; }), 'data-ad-preview'));
  }
  function previewTable(rows, cols, hook) {
    var wrap = el('div', 'tbl-wrap ad-wrap'), t = el('table', 'tbl ad-tbl', null, (function () { var a = {}; a[hook] = ''; return a; })());
    t.appendChild(el('caption', 'visually-hidden', 'The first rows'));
    var hr = el('tr');
    cols.forEach(function (c) { hr.appendChild(el('th', '', c, { scope: 'col' })); });
    t.appendChild(el('thead')).appendChild(hr);
    var tb = el('tbody');
    rows.slice(0, 8).forEach(function (r) {
      var tr = el('tr');
      cols.forEach(function (c) { tr.appendChild(el('td', '', r[c] === null || r[c] === undefined ? '' : String(r[c]))); });
      tb.appendChild(tr);
    });
    if (!rows.length) { var e = el('tr'); e.appendChild(el('td', 'text-muted-d', 'The file has no rows.', { colspan: cols.length || 1 })); tb.appendChild(e); }
    t.appendChild(tb);
    wrap.appendChild(t);
    return wrap;
  }

  // ---- step 3: the name and the scope -------------------------------------------------------------------------------------------------
  function drawName() {
    var p = $('[data-panel=name]'), I = W.Drishti.elements.inputs_core;
    p.textContent = '';
    var l = el('label', 'ad-field', 'Name');
    state.name = el('input', 'ad-input', null, { type: 'text', 'data-ad-name': '', autocomplete: 'off', spellcheck: 'false', maxlength: 80 });
    state.name.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); next(); } });
    state.name.addEventListener('input', replaceNote);
    l.appendChild(state.name);
    p.appendChild(l);
    p.appendChild(el('p', 'ad-help ad-small', 'Letters, digits, underscore, dot and dash. A personal table is used as personal:<name> in the pivot and the designers.'));
    var g = el('div', 'ad-scope', null, { 'data-ad-scope': '' });
    p.appendChild(el('p', 'ad-label', 'Who can see it'));
    var buttons = [{ label: 'Personal (only you)', data: { value: 'personal' } }];
    if (state.admin) { buttons.push({ label: 'Shared (everyone who may read shared tables)', data: { value: 'shared' } }); }
    state.scopeGroup = new I.ButtonGroup(g, { label: 'Who can see it', buttons: buttons, mode: 'single', value: 'personal' });
    p.appendChild(g);
    if (!state.admin) { p.appendChild(el('p', 'ad-help ad-small', 'Shared tables are published by an administrator or a steward after review; yours is personal.')); }
    var l3 = el('label', 'ad-field', 'What it holds (optional)');
    state.says = el('input', 'ad-input', null, { type: 'text', 'data-ad-says': '', placeholder: 'one row per sale', maxlength: 200 });
    l3.appendChild(state.says);
    p.appendChild(l3);
    var rep = el('label', 'ad-check', null, { 'data-ad-replace-row': '', hidden: true });
    state.replace = el('input', '', null, { type: 'checkbox', 'data-ad-replace': '' });
    rep.appendChild(state.replace);
    rep.appendChild(el('span', '', ' Replace my table of this name (its types and file are rewritten)'));
    p.appendChild(rep);
    p.appendChild(el('p', 'ad-help ad-small', 'The AI assistant sees names, types and descriptions only. It never sees rows.'));
  }
  function replaceNote() {
    var row = $('[data-ad-replace-row]'), taken = mine.indexOf(state.name.value.trim()) >= 0 && state.scopeGroup.getValue() !== 'shared';
    row.hidden = !taken;
    if (!taken) { state.replace.checked = false; }
  }

  // ---- step 4: the result in words ----------------------------------------------------------------------------------------------------
  function drawDone(entry, rows) {
    var p = $('[data-panel=done]'), cols = Object.keys(entry.columns || {});
    p.textContent = '';
    var scope = entry.scope === 'shared' ? 'It is shared: everyone who may read shared tables sees it.' : 'It is personal: visible to you only.';
    p.appendChild(el('p', 'ad-result', entry.name + ' is ready. ' + words(cols.length, 'column', 'columns') + ' read from ' + entry.path + ' (' + entry.format + ') under the root ' + entry.root + '. ' + scope,
      { 'data-ad-result': '', role: 'status' }));
    (entry.drift || []).forEach(function (d) { p.appendChild(el('p', 'ad-warn', d)); });
    p.appendChild(previewTable(rows || [], cols, 'data-ad-final'));
    var row = el('div', 'ad-actions'), I = W.Drishti.elements.inputs_core;
    if (typeof opts.onUse === 'function') {
      row.appendChild(I.button(document, { label: opts.useLabel || 'Use it', variant: 'primary', attrs: { 'data-ad-use': '' }, onClick: function () { var e = entry; shut(); opts.onUse(e); } }));
    }
    row.appendChild(I.button(document, { label: 'Add another', attrs: { 'data-ad-another': '' }, onClick: function () { reset(); go(1); } }));
    var a = el('a', 'ad-link', 'Open My data', { href: url('/data/mine'), 'data-ad-mydata': '' });
    row.appendChild(a);
    p.appendChild(row);
  }

  // ---- moving between the steps -------------------------------------------------------------------------------------------------------
  function nav() {
    var n = state.step;
    box.querySelectorAll('[data-step]').forEach(function (s) { s.hidden = Number(s.getAttribute('data-step')) !== n; });
    box.querySelectorAll('[data-step-tab]').forEach(function (t) {
      var i = Number(t.getAttribute('data-step-tab'));
      t.className = i === n ? 'on' : (i < n ? 'done' : '');
      if (i === n) { t.setAttribute('aria-current', 'step'); } else { t.removeAttribute('aria-current'); }
    });
    var back = $('[data-ad-back]'), nx = $('[data-ad-next]');
    back.hidden = n === 1 || n === 4;
    nx.hidden = n === 4;
    nx.component.setLabel(n === 3 ? 'Create' : 'Next');
    nx.component.setDisabled(!!state.busy || (n === 1 && !!state.noRoots));
  }
  function focusFirst() {
    var p = box.querySelector('[data-step]:not([hidden])'), f = p && p.querySelector('input:not([type=checkbox]), button, [tabindex="0"], a[href]');
    if (f && f.focus) { f.focus(); }
  }
  function go(n) {
    state.step = Math.max(1, Math.min(4, n));
    say('');
    nav();
    focusFirst();
  }
  function busy(on, words2) { state.busy = on; if (on) { say(words2); } nav(); }

  function next() {
    if (state.busy) { return; }
    if (state.step === 1) { return inspect(); }
    if (state.step === 2) { return go(3); }
    if (state.step === 3) { return create(); }
  }
  function inspect(rootGiven, pathGiven) {
    var root = rootGiven || state.rootBox.value, path = (pathGiven || state.path.value).trim();
    if (rootGiven) { state.path.value = path; }
    if (!root) { say('Pick a root first.', true); return; }
    if (!path) { say('Say which file under the root: for example sales.csv.', true); state.path.focus(); return; }
    busy(true, 'Reading the file…');
    call('POST', 'inspect', { root: root, path: path, rows: 20 }).then(function (r) {
      state.inspection = r; state.root = root; state.file = path;
      busy(false);
      drawTypes();
      state.name.value = state.name.value || stem(path);
      replaceNote();
      go(2);
    }).catch(function (e) { busy(false); say(e.message, true); });
  }
  function create() {
    var name = state.name.value.trim(), scope = state.scopeGroup.getValue() || 'personal';
    if (!NAME.test(name)) { say('Give the table a name: letters, digits, underscore, dot or dash, starting with a letter or digit.', true); state.name.focus(); return; }
    var body = { name: name, root: state.root, path: state.file, scope: scope, types: state.types, says: state.says.value.trim(), replace: !!state.replace.checked };
    busy(true, 'Creating ' + name + '…');
    call('POST', 'tables', body).then(function (entry) {
      return call('GET', 'tables/' + encodeURIComponent(entry.name) + '/preview?rows=8' + (entry.scope === 'shared' ? '&scope=shared' : '')).then(function (pv) { return [entry, pv.preview]; }, function () { return [entry, []]; });
    }).then(function (both) {
      busy(false);
      drawDone(both[0], both[1]);
      go(4);
      if (mine.indexOf(both[0].name) < 0 && both[0].scope !== 'shared') { mine.push(both[0].name); }
      if (typeof opts.onDone === 'function') { opts.onDone(both[0]); }
    }).catch(function (e) { busy(false); say(e.message, true); });
  }
  function reset() {
    state.inspection = null; state.name.value = ''; state.says.value = ''; state.replace.checked = false; state.path.value = ''; state.picker.value = ''; state.uploaded = '';
    $('[data-ad-replace-row]').hidden = true;
  }
  function shut() { if (close) { close(); } }

  /** Opens the drawer. opts: onDone(entry) after a table is created; onUse(entry) adds a "use it" button to the last step; fileName (a file dropped on the page: its name
   *  is offered as the path to look for); admin (may declare a shared table); root (preselect). Returns the drawer's element. */
  function open(o) {
    opts = o || {};
    var E = W.Drishti.elements;
    if (!E || !E.inputs_core || !E.kernel) { throw new Error('The libraries the drawer is built from are not on this page'); }
    if (!box) { state = { step: 1, admin: false }; build(); }
    state.admin = !!opts.admin;
    if (!!opts.admin !== !!(state.scopeGroup && state.scopeGroup.buttons.length > 1)) { drawName(); }
    state.wantRoot = opts.root || '';
    reset();
    if (opts.file && typeof opts.file === 'object') {
      $('[data-ad-dropnote]').hidden = true;
    } else if (opts.fileName) {
      state.path.value = String(opts.fileName);
      var n = $('[data-ad-dropnote]');
      n.hidden = false;
      n.textContent = 'You dropped ' + opts.fileName + '. A browser cannot hand a file to the server from here: pick the root where it already is and check the name below.';
    } else { $('[data-ad-dropnote]').hidden = true; }
    state.step = 1;
    nav();
    loadMine();
    var roots = loadRoots();
    close = E.kernel.openDrawer(box, { initial: state.path, onClose: function () { close = null; } });
    focusFirst();
    if (opts.file && typeof opts.file === 'object') { roots.then(function () { uploadFile(opts.file); }); }
    return box;
  }
  D.addData = { open: open, close: shut, element: function () { return box; } };
})();

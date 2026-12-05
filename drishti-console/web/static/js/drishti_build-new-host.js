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
/* Build workbench, New (/build/new) as a Sutra (web/pages/build_new.sutra.yaml): the host's part of the page. The page's words, forms and example
   table are the Sutra's, drawn by the painter; what needs the browser's files is here, as the page's host kinds and host actions (no page script):
   host kinds  designer.files   JSON files or a folder (choose, drop, list, check)      designer.import   a pack folder or a zip (POST /build/import)
   host actions designer.stage   a schema, stored entities or an existing Sutra the forms gave (kept until Create)
                designer.example an example opened as the person's own copy (POST /build/examples/<name>/open)
                designer.create  the design: POST /build/designs, then the files, the schema, the entities and the auto-design, then go to it
   The files are read in the browser and sent in a request; the console enforces the limits. All text from files goes in as text nodes, never as HTML. */
(function (g) {
  'use strict';
  var D = g.Drishti, P = D.pageHost, F = D.Files;
  if (!P || !F || P.page !== 'build_new') { return; }
  var MB = 1048576;
  var picked = [];                     // [{name, file}] chosen so far by designer.files
  var staged = { schema: null, schemaCount: 5, refs: null, yaml: null, base: '' };   // what designer.stage kept
  var maxSamples = 0, maxFile = 0;     // the limits, as the files kind was given them

  function el(doc, tag, cls, text) {
    var e = doc.createElement(tag);
    if (cls) { e.className = cls; }
    if (text !== undefined && text !== null) { e.textContent = text; }
    return e;
  }
  function json(method, url, body) {
    return fetch(drishti_url(url), { method: method, headers: { 'Content-Type': 'application/json' }, body: body === undefined ? undefined : JSON.stringify(body) })
      .then(function (r) { return (r.status === 204 ? Promise.resolve({}) : r.json()).then(function (j) { return { ok: r.ok, status: r.status, body: j }; }); });
  }
  /** The server's words with its field names turned into the page's (UX-11): 'refs.kind' is the kind of the stored entity. */
  function why(r) {
    var m = D.drsMessage({ code: r.body.code || ('HTTP ' + r.status), detail: r.body.detail }, 'The request failed');
    return m.replace(/'refs\.kind' is required/, 'the kind of the stored entity is required').replace(/'refs\.ids' is required/, 'the id of the stored entity is required');
  }
  function say(text, bad) { return P.say(text, bad); }

  // ---- host kind designer.files: files, a folder, a drop zone ---------------------------------------------------------
  P.kinds['designer.files'] = {
    paint: function (body, panel, ctx) {
      var doc = ctx.doc, o = panel.options || {};
      maxSamples = parseInt(o['max-samples'], 10) || 0;
      maxFile = (parseFloat(o['max-file-mb']) || 0) * MB;
      var drop = el(doc, 'label', 'bs-drop'), input = el(doc, 'input', 'bs-file'), folder = el(doc, 'input', 'bs-file');
      var list = el(doc, 'ul', 'bs-files'), clear = el(doc, 'button', 'btn-pill btn-ghost', 'Clear files'), status = el(doc, 'div', 'bs-status');
      var strong = el(doc, 'b', null, 'Choose files');
      var lead = el(doc, 'span'); lead.appendChild(strong); lead.appendChild(doc.createTextNode(' or drop them here'));
      drop.appendChild(lead);
      drop.appendChild(el(doc, 'span', 'text-muted-d', '.json (one document) or .jsonl (one document per line) · up to ' + o['max-samples'] + ' samples · ' + o['max-file-mb'] + ' MB per file · ' + o['max-total-mb'] + ' MB in all'));
      input.type = 'file'; input.multiple = true; input.accept = '.json,.jsonl,application/json'; input.id = 'bsFiles'; drop.htmlFor = 'bsFiles';
      drop.appendChild(input);
      var pick = el(doc, 'label', 'btn-pill btn-ghost'), actions = el(doc, 'p', 'bs-actions');
      pick.htmlFor = 'bsFolder'; pick.appendChild(doc.createTextNode('Choose a folder '));
      folder.type = 'file'; folder.id = 'bsFolder'; folder.multiple = true; folder.setAttribute('webkitdirectory', ''); folder.setAttribute('directory', '');
      pick.appendChild(folder);
      clear.type = 'button'; clear.hidden = true; list.hidden = true;
      status.setAttribute('role', 'status'); status.setAttribute('aria-live', 'polite'); list.setAttribute('aria-label', 'Files chosen');
      actions.appendChild(pick); actions.appendChild(clear);
      [drop, actions, status, list].forEach(function (n) { body.appendChild(n); });

      function sayHere(text, bad) { status.textContent = text; status.classList.toggle('bad', !!bad); }
      function add(fileList) {
        var p = F.pick(fileList), byName = {};
        picked.concat(p.entries).forEach(function (e) { byName[e.name] = e; });
        picked = Object.keys(byName).map(function (k) { return byName[k]; });
        if (maxSamples && picked.length > maxSamples) { sayHere(picked.length + ' files chosen; at most ' + maxSamples + ' are taken. Choose fewer.', true); }
        else { sayHere(picked.length + ' file' + (picked.length === 1 ? '' : 's') + ' ready' + (p.ignored ? '; ' + p.ignored + ' not .json or .jsonl left out' : '') + '.', false); }
        show();
        check(p.entries);
      }
      /** A file that is not JSON is said at once, by name (the check reads only files under 2 MB; the server reads the rest). */
      function check(entries) {
        entries.forEach(function (e) {
          if (e.file.size > 2 * MB || !e.file.text) { return; }
          e.file.text().then(function (t) {
            try { JSON.parse(/\.jsonl$/i.test(e.name) ? (t.split('\n').filter(function (x) { return x.trim(); })[0] || 'null') : t); e.bad = ''; }
            catch (x) { e.bad = 'is not valid JSON'; }
            show();
            var bad = picked.filter(function (y) { return y.bad; });
            if (bad.length) { sayHere(bad.map(function (y) { return y.name + ' ' + y.bad; }).join('; ') + '. Remove ' + (bad.length === 1 ? 'it' : 'them') + ' or fix ' + (bad.length === 1 ? 'it' : 'them') + '; the design needs at least one readable sample.', true); }
          });
        });
      }
      function show() {
        list.textContent = '';
        picked.forEach(function (e) {
          var li = el(doc, 'li');
          li.appendChild(el(doc, 'span', 'mono', e.name));
          li.appendChild(doc.createTextNode(' · ' + F.mb(e.file.size)));
          if (e.bad) { li.appendChild(el(doc, 'b', 'bad', ' · ' + e.bad)); li.classList.add('bad'); }
          list.appendChild(li);
        });
        list.hidden = clear.hidden = !picked.length;
      }
      input.addEventListener('change', function () { add(input.files); input.value = ''; });
      folder.addEventListener('change', function () { add(folder.files); folder.value = ''; });
      clear.addEventListener('click', function () { picked = []; show(); sayHere(''); });
      ['dragenter', 'dragover'].forEach(function (t) { drop.addEventListener(t, function (e) { e.preventDefault(); drop.classList.add('over'); }); });
      ['dragleave', 'drop'].forEach(function (t) { drop.addEventListener(t, function (e) { e.preventDefault(); drop.classList.remove('over'); }); });
      drop.addEventListener('drop', function (e) { if (e.dataTransfer) { add(e.dataTransfer.files); } });
      show();
      return { dispose: function () { body.textContent = ''; } };
    }
  };

  // ---- host kind designer.import: a pack folder or a zip become designs --------------------------------------------------
  P.kinds['designer.import'] = {
    paint: function (body, panel, ctx) {
      var doc = ctx.doc, TEXT = /\.(ya?ml|json|md)$/i;
      var zipIn = el(doc, 'input', 'bs-file'), dirIn = el(doc, 'input', 'bs-file'), status = el(doc, 'div', 'bs-status'), list = el(doc, 'ul', 'bs-files');
      var zip = el(doc, 'label', 'btn-pill btn-ghost'), dir = el(doc, 'label', 'btn-pill btn-ghost'), actions = el(doc, 'p', 'bs-actions');
      zipIn.type = 'file'; zipIn.id = 'bsZip'; zipIn.accept = '.zip,application/zip'; zip.htmlFor = 'bsZip';
      dirIn.type = 'file'; dirIn.id = 'bsPackFolder'; dirIn.multiple = true; dirIn.setAttribute('webkitdirectory', ''); dirIn.setAttribute('directory', ''); dir.htmlFor = 'bsPackFolder';
      zip.appendChild(doc.createTextNode('Choose a zip ')); zip.appendChild(zipIn);
      dir.appendChild(doc.createTextNode('Choose a pack folder ')); dir.appendChild(dirIn);
      actions.appendChild(zip); actions.appendChild(dir);
      status.setAttribute('role', 'status'); status.setAttribute('aria-live', 'polite'); list.setAttribute('aria-label', 'Designs made'); list.hidden = true;
      [actions, status, list].forEach(function (n) { body.appendChild(n); });
      function sayHere(text, bad) { status.textContent = text; status.classList.toggle('bad', !!bad); }
      function done(r) {
        return r.json().catch(function () { return {}; }).then(function (j) {
          if (!r.ok) { sayHere(D.drsMessage({ code: j.code || ('HTTP ' + r.status), detail: j.detail }, 'The import failed'), true); return; }
          var ds = j.designs || [];
          sayHere('Made ' + ds.length + ' design' + (ds.length === 1 ? '' : 's') + (j.skipped && j.skipped.length ? '; ' + j.skipped.length + ' note' + (j.skipped.length === 1 ? '' : 's') + ' below.' : '.'));
          list.textContent = '';
          ds.forEach(function (d) {
            var li = el(doc, 'li'), a = el(doc, 'a', 'lnk', d.name || d.id), n = (d.samples || []).length;
            a.href = drishti_url('/build/d/' + encodeURIComponent(d.id));
            li.appendChild(a);
            li.appendChild(doc.createTextNode(' · ' + n + ' sample' + (n === 1 ? '' : 's')));
            list.appendChild(li);
          });
          (j.skipped || []).forEach(function (n) { list.appendChild(el(doc, 'li', 'text-muted-d', n)); });
          list.hidden = !list.children.length;
        });
      }
      function post(type, payload) {
        return fetch(drishti_url('/build/import'), { method: 'POST', headers: { 'Content-Type': type, Accept: 'application/json' }, body: payload }).then(done, function () { sayHere('The console could not be reached. Try again.', true); });
      }
      zipIn.addEventListener('change', function (e) {
        var f = e.target.files[0];
        e.target.value = '';
        if (!f) { return; }
        sayHere('Importing ' + f.name + '...');
        f.arrayBuffer().then(function (b) { return post('application/zip', b); });
      });
      dirIn.addEventListener('change', function (e) {
        var files = Array.prototype.slice.call(e.target.files).filter(function (f) { return TEXT.test(f.name); });
        e.target.value = '';
        if (!files.length) { sayHere('That folder has no .yaml, .json or .md files.', true); return; }
        sayHere('Reading ' + files.length + ' files...');
        Promise.all(files.map(function (f) { return f.text().then(function (t) { return { path: f.webkitRelativePath || f.name, text: t }; }); }))
          .then(function (all) { sayHere('Importing...'); return post('application/json', JSON.stringify({ files: all })); });
      });
      return { dispose: function () { body.textContent = ''; } };
    }
  };

  // ---- host actions ----------------------------------------------------------------------------------------------------
  function text(file) { return file.text(); }

  /** designer.stage: a schema, stored entities or an existing Sutra, kept until the design is created. */
  P.actions['designer.stage'] = function (effect) {
    var w = effect.with || {}, file = w.file ? P.file(w.file) : null;
    if (w.source === 'schema') {
      if (!file) { staged.schema = null; say('Choose a schema file first.', true); return; }
      text(file).then(function (t) { staged.schema = JSON.parse(t); staged.schemaCount = parseInt(w.count, 10) || 5; say('The schema ' + file.name + ' is ready: ' + staged.schemaCount + ' synthetic documents will be made.'); })
        .catch(function () { staged.schema = null; say(file.name + ' is not valid JSON.', true); });
    } else if (w.source === 'store') {
      var kind = String(w.kind || '').trim(), ids = String(w.ids || '').split(/[\s,]+/).filter(Boolean);
      staged.refs = kind ? (ids.length ? { kind: kind, ids: ids } : { kind: kind, count: parseInt(w.count, 10) || 5 }) : null;
      say(kind ? 'Stored ' + kind + ' entities are ready.' : 'Give the kind of the stored entities first.', !kind);
    } else if (w.source === 'sutra') {
      staged.base = String(w.registry || '').split(' · ')[0];
      staged.yaml = null;
      if (file) { text(file).then(function (t) { staged.yaml = t; say('The Sutra ' + file.name + ' is ready.'); }); } else { say(staged.base ? 'The Sutra ' + staged.base + ' is ready.' : 'Choose a Sutra from the registry or a .yaml file first.', !staged.base); }
    }
  };

  /** designer.example: an example opens as a new design that is a copy of it. */
  P.actions['designer.example'] = function (effect) {
    var name = String((effect.with || {}).name || '');
    if (!name) { return; }
    say('Opening a copy of ' + name + '...');
    json('POST', drishti_url('/build/examples/') + encodeURIComponent(name) + '/open', {}).then(function (r) {
      if (!r.ok) { say(why(r), true); return; }
      window.location.href = drishti_url(r.body.url);
    }, function () { say('The console could not be reached. Try again.', true); });
  };

  /** designer.create: the design, then its files, schema, entities and auto-design, then the design's page. */
  P.actions['designer.create'] = function (effect) {
    var w = effect.with || {}, start = String(w.start || 'auto');
    say('Reading...');
    var hasData = picked.length || staged.schema || staged.refs;
    if (start === 'auto' && !hasData) { say('Auto-design needs data: choose files, a folder, a schema or stored entities (or pick an example above).', true); return; }
    if (start === 'existing' && !(staged.yaml || staged.base)) { say('Choose the existing Sutra: from the registry, or a .yaml file.', true); return; }
    var body = { name: String(w.name || '').trim(), kind: String(w.kind || '').trim() };
    if (start === 'existing') { if (staged.yaml) { body.sutra = staged.yaml; } else { body.base = staged.base; } }
    if (start === 'empty') { body.empty = true; }
    say('Creating the design...');
    json('POST', '/build/designs', body).then(function (r) {
      if (!r.ok) { throw new Error(why(r)); }
      return run(r.body.id, start);
    }).catch(function (e) { say(e && e.message ? e.message : 'The console could not be reached. Try again.', true); });
  };

  /** The steps after the design exists; a failure names the step and links to the design as it stands. */
  function run(id, start) {
    var url = drishti_url('/build/d/') + encodeURIComponent(id);
    function step(label, r) {
      if (r.ok) { return r; }
      var e = new Error(label + ': ' + why(r));
      e.partial = url;
      throw e;
    }
    var chain = Promise.resolve();
    if (picked.length) {
      chain = chain.then(function () { say('Sending ' + picked.length + ' file' + (picked.length === 1 ? '' : 's') + '...'); return F.read(picked, maxFile); })
        .then(function (files) { return F.send(id, files); }).then(function (r) { return step('The files', r); });
    }
    if (staged.schema) {
      chain = chain.then(function () { say('Generating synthetic samples...'); return json('POST', '/build/designs/' + id + '/samples', { schema: staged.schema, count: staged.schemaCount }); })
        .then(function (r) { return step('The schema', r); });
    }
    if (staged.refs) {
      chain = chain.then(function () { say('Adding the stored entities...'); return json('POST', '/build/designs/' + id + '/samples', { refs: staged.refs }); })
        .then(function (r) { return step('The stored entities', r); });
    }
    if (start === 'auto') {
      chain = chain.then(function () { say('Auto-designing a first screen...'); return json('POST', '/build/designs/' + id + '/autodesign', {}); })
        .then(function (r) { return step('Auto-design', r); });
    }
    return chain.then(function () { window.location.href = url; }, function (e) {
      var line = say(e.message + (e.partial ? ' The design was created: ' : ''), true);
      if (e.partial) { var a = el(document, 'a', 'lnk', 'open it as it stands'); a.href = e.partial; line.appendChild(a); }
    });
  }

  // /build/new?example=<name> (the help centre's "Open as a design"): the same as pressing that example's Open as my copy
  document.addEventListener('drishti:sutra-page', function () { if (P.example) { P.actions['designer.example']({ with: { name: P.example } }); } });
})(typeof window !== 'undefined' ? window : globalThis);

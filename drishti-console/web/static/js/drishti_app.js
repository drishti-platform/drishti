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
/* Console-wide behaviour: theme menu. */
/* One message from a problem: its DRS code once, whether or not the detail already starts with it or repeats it (UX-10). */
window.Drishti.drsMessage = function (p, fallback) {
  p = p || {};
  var code = p.code || 'Error', detail = String(p.detail || fallback || '');
  if (/^DRS-\d+$/.test(code)) { detail = detail.split(code + ': ').join('').split(code + ' ').join('').split(code).join('').trim(); }
  return detail ? code + ': ' + detail : code;
};
/* Where a record of a kind opens: the server's PUBLISHED link map for this person (the page's drishti-links meta, core/links.py), never a pattern of
   ours. {base} is the console itself, {id} the percent-encoded id; null for a kind with no entry, so a cell with no page is text, not a guess. */
window.Drishti.entityHref = function (kind, id) {
  var map = window.Drishti._links;
  if (map === undefined) {
    try { var m = document.querySelector('meta[name="drishti-links"]'); map = JSON.parse((m && m.getAttribute('content')) || '{}'); } catch (e) { map = {}; }
    window.Drishti._links = map;
  }
  var t = kind && Object.prototype.hasOwnProperty.call(map, kind) ? map[kind] : null;
  if (!t || id == null || String(id) === '') { return null; }
  return String(t).split('{base}').join(drishti_url('')).split('{id}').join(encodeURIComponent(String(id)));
};
/* The console's OWN entity page route, as the console's server says it (the drishti-page meta, core/links.py): the base of the page's sub-resources
   (events, panels, forms, history, embeds). It is the route of a page here, never a published address: where a record opens for others is entityHref. */
window.Drishti.pagePath = function (kind, id) {
  var t = window.Drishti._page;
  if (t === undefined) {
    try { var m = document.querySelector('meta[name="drishti-page"]'); t = (m && m.getAttribute('content')) || ''; } catch (e) { t = ''; }
    window.Drishti._page = t;
  }
  if (!t || !kind || id == null) { return ''; }
  return drishti_url(t.split('{kind}').join(encodeURIComponent(String(kind))).split('{id}').join(encodeURIComponent(String(id))));
};
/* The start of every page route of an entity ({kind} not yet filled): a link whose address starts so is one of the console's entity pages. */
window.Drishti.pagePrefix = function () {
  window.Drishti.pagePath('k', 'i');
  return String(window.Drishti._page || '').split('{kind}')[0];
};
/* A Sutra link ({kind, id}) as the console address it opens: a command, a same-site path, or an entity page (through the published map); null when it is none of them. */
window.Drishti.linkHref = function (link) {
  var id = String((link && link.id) || '');
  if (link && link.kind === 'command') { return drishti_url('/go?q=' + encodeURIComponent(id + ' <GO>')); }
  if (link && link.kind === 'href') { return /^\/(?!\/)/.test(id) ? drishti_url(id) : null; }
  return link && link.kind && id ? window.Drishti.entityHref(link.kind, id) : null;
};
/* The one route table (Rachana contract 1.5): a RouteRef {route, args, target} as the console address it opens; null when Drishti has no
   such route or its arguments are missing. A Sutra names routes, never addresses: every painted page turns them into addresses here. */
window.Drishti.ROUTES = Object.freeze({
  board: function (a) { return a.id ? drishti_url('/genui/boards/' + encodeURIComponent(a.id)) : null; },
  boards: function () { return drishti_url('/genui/boards'); },
  ask: function (a) { return drishti_url('/genui/ask' + (a.q ? '?q=' + encodeURIComponent(a.q) : '')); },
  command: function (a) { return a.q ? drishti_url('/go?q=' + encodeURIComponent(a.q + ' <GO>')) : null; },
  search: function (a) { return drishti_url('/search' + (a.q ? '?q=' + encodeURIComponent(a.q) : '')); },
  home: function () { return drishti_url('/home'); },
  root: function () { return drishti_url('/'); },
  item: function (a) { return /^\/(?!\/)/.test(String(a.href || '')) ? drishti_url(String(a.href)) : null; },     /* a same-site path the host itself gave (a list item's own address) */
  help: function (a) { return drishti_url('/help' + (a.page ? '/' + encodeURIComponent(a.page) : '')); }
});
window.Drishti.routeHref = function (ref) {
  if (ref && ref.route === 'entity') { var ea = ref.args && typeof ref.args === 'object' ? ref.args : {}; return window.Drishti.entityHref(ea.kind, ea.id); }   /* an entity route is the published map's, not a console route */
  var make = ref && typeof ref.route === 'string' && Object.prototype.hasOwnProperty.call(window.Drishti.ROUTES, ref.route) ? window.Drishti.ROUTES[ref.route] : null;
  var to = make ? make(ref.args && typeof ref.args === 'object' ? ref.args : {}) : null;
  return to ? to + (ref.anchor ? '#' + ref.anchor : '') : null;      /* the place in the page the address ends at (RouteRef.anchor) */
};
/* The page's own arguments (Rachana level 1.4: args.<id>=<text> in the address), as a bind request carries them. */
window.Drishti.pageArgs = function (search) {
  var out = {};
  try { new URLSearchParams(search == null ? window.location.search : search).forEach(function (v, k) { if (/^args\.[a-z][a-z0-9_-]*$/i.test(k)) { out[k] = v; } }); } catch (e) { /* none */ }
  return out;
};
/* The host hooks a Drishti page gives the Elements painter (drishti-views paint options, contract 1.5), in one place: links.route (the route
   table above), host.allowed (a button's requires: the permissions the page was told the person holds; the server answers them for a
   level 1.4 view), host.run (only the host actions this page runs), host.post (the server's one form answer through the console's
   the entity page's form route, or a refusal on a page that sends no forms), host.file (Drishti keeps no file a form is given: refused),
   overlay (a bind request naming the overlay, overlay=<id>, with the page's args: given a view's JSON address) and follow(handle) (the route
   event: the page goes to the route's address). cfg: {entity: the entity page's own route (Drishti.pagePath) when the page sends forms, bind: the
   view's JSON address when overlays are bound by the server, actions: {name: fn(effect, where)} the host actions the page runs, permissions:
   the permissions the person holds, as the server told the page, services: true on a page whose `host:` effects name action contracts (an
   application page): such an effect goes to Drishti.serviceAction (the host's confirmation with the server's words, then the confirmed submit),
   say: fn(words, tone) where the answer's words are shown}. On such a page (Rachana 1.13) the host also offers: bulk({action, panel, records}) one
   bulk save of a table's held cell changes (Drishti.bulkSave); upload({action, panel, field, file, progress, signal}) a file streamed to the
   contract's door (Drishti.uploadFile); jobCancel({panel, dataset, run}) a run's cancel, confirmed (Drishti.cancelRun); runs({action, state}) the
   runs of a job the person sees (Drishti.jobRuns); notices(kinds) the notice kinds the page listens to, and noticesNow() the person's notices of
   those kinds (Drishti.readNotices); fieldCheck({action, with}) a field's server check (Drishti.fieldCheck). A bind with a notice is not offered:
   the server's page view takes no event. */
window.Drishti.hostOptions = function (cfg) {
  cfg = cfg || {};
  var D = window.Drishti, actions = cfg.actions || {}, held = cfg.permissions || [], args = D.pageArgs();
  var own = function (name) { return typeof name === 'string' && Object.prototype.hasOwnProperty.call(actions, name); };
  function withArgs(url, extra) {
    var u = new URL(url, window.location.origin), all = Object.assign({}, args, extra || {});
    Object.keys(all).forEach(function (k) { if (all[k] != null) { u.searchParams.set(k, all[k]); } });
    return u.pathname + u.search;
  }
  function refused(words) { return { outcome: 'refused', problems: [{ message: words, severity: 'error' }], notice: { id: 'form-refused', text: words, tone: 'bad' } }; }
  var listening = [];
  var o = {
    links: { href: D.linkHref, route: D.routeHref },
    host: {
      allowed: function (name) { return held.indexOf(name) >= 0; },
      run: function (effect, where, ask) {
        if (effect && own(effect.action)) { actions[effect.action](effect, where); return undefined; }
        if (cfg.services && effect && effect.contract && typeof effect.contract === 'object') { return D.serviceAction(effect, Object.assign({}, ask || {}, { say: cfg.say })); }
        return undefined;
      },
      bulk: function (req) { return cfg.services ? D.bulkSave(req, { say: cfg.say }) : Promise.resolve(refused('This page saves no rows.')); },
      upload: function (req) { return cfg.services ? D.uploadFile(req) : Promise.resolve({ refused: true, words: 'This page sends no files.' }); },
      jobCancel: function (req) { return cfg.services ? D.cancelRun(req && req.run, { say: cfg.say }) : Promise.resolve({ refused: true, words: 'This page cancels no runs.' }); },
      runs: function (req) { return cfg.services ? D.jobRuns(req) : Promise.resolve([]); },
      notices: function (kinds) { listening = Array.isArray(kinds) ? kinds.filter(function (k) { return typeof k === 'string'; }) : []; },
      noticesNow: function () { return cfg.services && listening.length ? D.readNotices(listening) : Promise.resolve([]); },
      fieldCheck: function (req) { return cfg.services ? D.fieldCheck(req) : Promise.resolve({ ok: true }); },
      post: function (sent) {
        if (!cfg.entity) { return Promise.resolve(refused('This page sends no forms.')); }
        return fetch(withArgs(cfg.entity.replace(/\/+$/, '') + '/form/' + encodeURIComponent(sent.panel)), { method: 'POST', credentials: 'same-origin',
          headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ trigger: sent.trigger, values: sent.values || {} }) })
          .then(function (r) { return r.json().catch(function () { return {}; }).then(function (b) { return r.ok ? b : refused(D.drsMessage(b, 'The form was not sent.')); }); });
      },
      file: function () { return Promise.reject(new Error('No file a form is given is kept: load it where your data is loaded.')); }
    },
    follow: function (handle) {
      handle.on('route', function (e) { var to = D.routeHref(e.detail && e.detail.route); if (to) { window.location.href = to; } });
      return handle;
    }
  };
  if (cfg.bind) {
    o.overlay = function (id, req) {
      return fetch(withArgs(cfg.bind, Object.assign({}, (req && req.params) || {}, { overlay: id })), { credentials: 'same-origin' })
        .then(function (r) { return r.ok ? r.json() : {}; })
        .then(function (v) { var x = ((v && v.overlays) || []).filter(function (w) { return w && w.id === id; })[0]; return x ? x.panels || [] : []; });
    };
  }
  return o;
};
/* A painted `host:` effect on an action contract (Rachana 1.10 2.18.9, 1.13 2.21): the host asks, the host runs, the server decides. The server's
   confirmation comes first (POST /api/genui/actions/{id}/confirm through Drishti.once: its words, its summary and a single-use token, or its problems);
   the host's own dialog shows the server's words, then the page's own words marked as the page's; only the person's Confirm sends the confirmed
   submit (POST /api/genui/actions/{id} with the same inputs and the token), once, never tried again. A compute contract, and a job whose contract
   says changes: false (2.21.1), are not confirmed: they are submitted at once. `once` never reaches the caller: Drishti.once takes it out of the answer and shows it in its own dialog. Answers {done,
   outcome, answer (the server's FormAnswer), problems, words, job?, output? (a compute's record)}: outcome sent, refused or cancelled (the person said no; nothing was sent).
   effect: {action, with, contract}; o: {pageConfirm?: the page's own words, say?: fn(words, tone)}. */
window.Drishti.serviceAction = function (effect, o) {
  o = o || {};
  var D = window.Drishti, name = effect && typeof effect.action === 'string' ? effect.action : '';
  var input = effect && effect['with'] && typeof effect['with'] === 'object' && !Array.isArray(effect['with']) ? JSON.parse(JSON.stringify(effect['with'])) : {};
  var mode = effect && effect.contract && typeof effect.contract.mode === 'string' ? effect.contract.mode : 'write';
  var said = function (words, tone) { if (words && typeof o.say === 'function') { try { o.say(words, tone); } catch (e) { /* the page's note only */ } } };
  var wordsOf = function (b, fallback) {
    var ps = b && Array.isArray(b.problems) ? b.problems : b && b.answer && Array.isArray(b.answer.problems) ? b.answer.problems : [];
    var list = ps.filter(function (p) { return p && p.message; }).map(function (p) { return (p.field ? p.field + ': ' : '') + p.message; });
    if (list.length) { return list.join(' '); }
    return b && (b.code || b.detail) ? D.drsMessage(b, fallback) : fallback;
  };
  var refused = function (b, fallback) {
    var words = wordsOf(b, fallback);
    said(words, 'bad');
    var problems = b && b.answer && Array.isArray(b.answer.problems) ? b.answer.problems : b && Array.isArray(b.problems) ? b.problems : [{ message: words }];
    return { done: false, outcome: 'refused', answer: b && b.answer ? b.answer : { outcome: 'refused', problems: problems }, problems: problems, words: words };
  };
  if (!/^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*)+$/.test(name) || !D.once) { return Promise.resolve(refused(null, 'This page cannot run that action.')); }
  var send = function (token) {
    var body = { input: input };
    if (token) { body.confirmation = token; }
    return D.once.submit(name, body).then(function (r) {
      var b = r.body || {};
      var answer = b.answer && typeof b.answer === 'object' ? b.answer : null;
      if (!r.ok || !answer || answer.outcome !== 'sent') { return refused(b, 'The server did not take this.'); }
      var change = Array.isArray(b.changes) && b.changes[0] ? b.changes[0] : {};
      var words = (answer.notice && answer.notice.text) || change.words || (change.state === 'awaiting' ? 'Sent for approval.' : 'Done.');
      said(words, 'good');
      var out = { done: true, outcome: 'sent', answer: answer, problems: [], words: words };
      if (b.job) { out.job = b.job; }
      if (change.output && typeof change.output === 'object') { out.output = change.output; }     /* a compute's output record */
      return out;
    }, function () { return refused(null, 'The console did not answer: nothing is known to have been done; look before you try again.'); });
  };
  if (mode === 'compute' || (mode === 'job' && effect.contract.changes === false)) { return send(null); }
  return D.once.confirm(name, { input: input }).then(function (r) {
    var b = r.body || {};
    var token = typeof b.token === 'string' ? b.token : typeof b.confirmation === 'string' ? b.confirmation : '';
    if (!r.ok || b.ok === false || !token) { return refused(b, 'The server did not confirm this.'); }
    var server = String(b.summary || b.confirm || b.words || '').trim();
    var page = typeof o.pageConfirm === 'string' && o.pageConfirm.trim() ? o.pageConfirm.trim().slice(0, 200) : '';
    var preview = page ? [{ id: 'page', text: 'The page says: ' + page, tone: 'info' }] : undefined;
    var ttl = typeof b.expires === 'number' && b.expires > 0 ? Date.now() + b.expires * 1000 : undefined;
    return D.elements.load('drishti-inputs-forms').then(function () {
      return D.elements.inputs_forms.guardedAction({ title: server || 'Confirm this change', intro: server ? 'The server says what this does. It is done only when you confirm.' : '',
        preview: preview, reason: 'none', expiresAt: ttl, actions: [{ id: 'confirm', label: 'Confirm', tone: 'good' }] });
    }).then(function (a) {
      if (!(a && a.ok && a.action === 'confirm')) { return { done: false, outcome: 'cancelled', answer: { outcome: 'cancelled' }, problems: [], words: '' }; }
      return send(token);
    });
  }, function () { return refused(null, 'The console did not answer; try again.'); });
};
/* One bulk save (painter host hook bulk, Rachana 1.13 2.21.6): the records of a table's held cell changes go to the contract's one records input,
   named by the server's own description of the action (GET /api/genui/actions/{id}); then confirmed and submitted as any write
   (Drishti.serviceAction). Answers serviceAction's answer: {outcome, answer, problems, words}. */
window.Drishti.bulkSave = function (req, o) {
  var D = window.Drishti, name = req && typeof req.action === 'string' ? req.action : '';
  var no = function (words) { if (o && typeof o.say === 'function') { o.say(words, 'bad'); } return { done: false, outcome: 'refused', answer: { outcome: 'refused', problems: [{ message: words }] }, problems: [{ message: words }], words: words }; };
  if (!/^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*)+$/.test(name) || !Array.isArray(req.records) || !req.records.length) { return Promise.resolve(no('Nothing to save.')); }
  return fetch(drishti_url('/api/genui/actions/' + encodeURIComponent(name)), { credentials: 'same-origin', cache: 'no-store', headers: { Accept: 'application/json' } })
    .then(function (r) { return r.json().catch(function () { return {}; }).then(function (b) { return { ok: r.ok, body: b }; }); })
    .then(function (r) {
      var inputs = r.ok && Array.isArray(r.body.input) ? r.body.input.filter(function (i) { return i && i.type === 'records'; }) : [];
      if (inputs.length !== 1) { return no(r.ok ? 'This action does not take many rows at once.' : D.drsMessage(r.body, 'The action is not offered to you.')); }
      var w = {};
      w[inputs[0].id] = req.records;
      return D.serviceAction({ action: name, 'with': w, contract: { mode: 'write' } }, { say: o && o.say });
    }, function () { return no('The console did not answer; try again.'); });
};
/* A file for an upload contract (painter host hook upload, Rachana 1.13 2.21.4): streamed as it is to POST /api/genui/actions/{id}/upload with the
   reader's file name, never cached; progress(loaded, total) while it goes up; signal stops it. Answers the server's typed reply {handle, name, bytes,
   mediaType, checks} or {refused: true, words}. The bytes go nowhere else and nothing of the file is kept here. */
window.Drishti.uploadFile = function (req) {
  var D = window.Drishti, name = req && typeof req.action === 'string' ? req.action : '', file = req && req.file;
  if (!/^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*)+$/.test(name) || !file) { return Promise.resolve({ refused: true, words: 'This file cannot be sent from here.' }); }
  return new Promise(function (resolve) {
    var x = new XMLHttpRequest();
    var stop = function () { x.abort(); };
    x.open('POST', drishti_url('/api/genui/actions/' + encodeURIComponent(name) + '/upload?name=' + encodeURIComponent(String(file.name || '').slice(0, 255))));
    x.setRequestHeader('Content-Type', 'application/octet-stream');
    x.setRequestHeader('Cache-Control', 'no-store');
    if (x.upload && typeof req.progress === 'function') { x.upload.onprogress = function (e) { req.progress(e.loaded, e.lengthComputable ? e.total : 0); }; }
    x.onload = function () {
      var b = {};
      try { b = JSON.parse(x.responseText || '{}'); } catch (e) { b = {}; }
      resolve(x.status >= 200 && x.status < 300 && b && typeof b.handle === 'string' ? b : { refused: true, words: D.drsMessage(b, 'The server did not take the file.'), checks: b && b.checks });
    };
    x.onerror = function () { resolve({ refused: true, words: 'The console did not answer; try again.' }); };
    x.onabort = function () { resolve({ refused: true, words: 'Stopped.' }); };
    if (req.signal) { if (req.signal.aborted) { resolve({ refused: true, words: 'Stopped.' }); return; } req.signal.addEventListener('abort', stop); }
    x.send(file);
  });
};
/* A run's cancel (painter host hook jobCancel, 2.21.2): the server's confirmation first (POST /api/genui/runs/{id}/cancel/confirm: its words and a
   single-use token), the host's dialog, then the confirmed cancel, once. Answers {done: true} or {refused: true, words}; the person saying no
   answers {done: false}. */
window.Drishti.cancelRun = function (run, o) {
  var D = window.Drishti, id = typeof run === 'string' ? run : '';
  var say = function (w, t) { if (w && o && typeof o.say === 'function') { o.say(w, t); } };
  if (!/^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$/.test(id)) { return Promise.resolve({ refused: true, words: 'No such run.' }); }
  var post = function (path, body) {
    return fetch(drishti_url('/api/genui/runs/' + encodeURIComponent(id) + path), { method: 'POST', credentials: 'same-origin', cache: 'no-store',
      headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body || {}) })
      .then(function (r) { return r.json().catch(function () { return {}; }).then(function (b) { return { ok: r.ok, body: b }; }); });
  };
  var no = function (b, fallback) { var w = D.drsMessage(b, fallback); say(w, 'bad'); return { refused: true, words: w }; };
  return post('/cancel/confirm').then(function (r) {
    var token = r.body && typeof r.body.token === 'string' ? r.body.token : '';
    if (!r.ok || !token) { return no(r.body, 'The server did not confirm the cancel.'); }
    var server = String(r.body.summary || r.body.confirm || r.body.words || '').trim();
    return D.elements.load('drishti-inputs-forms').then(function () {
      return D.elements.inputs_forms.guardedAction({ title: server || 'Cancel this run?', intro: 'The run stops at its next check.', reason: 'none',
        actions: [{ id: 'cancel-run', label: 'Cancel the run', tone: 'bad' }] });
    }).then(function (a) {
      if (!(a && a.ok && a.action === 'cancel-run')) { return { done: false }; }
      return post('/cancel', { confirmation: token }).then(function (c) {
        if (!c.ok) { return no(c.body, 'The run was not cancelled.'); }
        say('Cancel asked: the run stops at its next check.', 'good');
        return { done: true };
      });
    });
  }, function () { return { refused: true, words: 'The console did not answer; try again.' }; });
};
/* The runs of job actions the person sees (painter host hook runs): GET /api/genui/runs, newest first, by action and state. Answers the rows. */
window.Drishti.jobRuns = function (req) {
  var q = new URLSearchParams();
  if (req && typeof req.action === 'string' && req.action) { q.set('action', req.action); }
  if (req && typeof req.state === 'string' && req.state) { q.set('state', req.state); }
  return fetch(drishti_url('/api/genui/runs' + (q.toString() ? '?' + q.toString() : '')), { credentials: 'same-origin', cache: 'no-store', headers: { Accept: 'application/json' } })
    .then(function (r) { return r.ok ? r.json() : {}; }).then(function (b) { return b && Array.isArray(b.runs) ? b.runs : []; }, function () { return []; });
};
/* The person's notices of these kinds (painter host hook noticesNow): the published read kernel.notices (GET /api/genui/notices), each as the painter
   hears it {id, kind, title, at, fields}, fields parsed from the read's JSON text. */
window.Drishti.readNotices = function (kinds) {
  var want = Array.isArray(kinds) ? kinds : [];
  return fetch(drishti_url('/api/genui/notices'), { credentials: 'same-origin', cache: 'no-store', headers: { Accept: 'application/json' } })
    .then(function (r) { return r.ok ? r.json() : {}; })
    .then(function (b) {
      var rows = b && Array.isArray(b.rows) ? b.rows : [];
      return rows.filter(function (n) { return n && want.indexOf(n.kind) >= 0; }).map(function (n) {
        var fields = {};
        try { fields = typeof n.fields === 'string' ? JSON.parse(n.fields) : (n.fields || {}); } catch (e) { fields = {}; }
        return { id: n.id != null ? String(n.id) : undefined, kind: n.kind, title: n.title || '', at: n.at || '', fields: fields && typeof fields === 'object' ? fields : {} };
      });
    }, function () { return []; });
};
/* A field's server check while typing (painter host hook fieldCheck, 2.21.8): the compute contract submitted at once (Drishti.serviceAction, never
   confirmed), its output record {ok, message?}. A check spares a round trip and decides nothing: the server checks again at the send. */
window.Drishti.fieldCheck = function (req) {
  var D = window.Drishti;
  return D.serviceAction({ action: req && req.action, 'with': (req && req['with']) || {}, contract: { mode: 'compute' } }, {}).then(function (a) {
    if (!a || !a.done) { return { ok: false, message: (a && a.words) || 'The check did not answer.' }; }
    var out = a.output && typeof a.output === 'object' ? a.output : {};
    return { ok: out.ok === true, message: typeof out.message === 'string' ? out.message : '' };
  });
};
/* "Back to where I was" on the not-active page (a command an administrator turned off): the page before, when it was one of ours. */
(function () {                                      /* list attributes the server page wrote: chips (drishti-core) */
  var C = window.Drishti.elements && window.Drishti.elements.values;
  if (C && C.upgradeChips) { C.upgradeChips(document); }
})();
document.addEventListener('click', function (e) {
  var a = e.target && e.target.closest ? e.target.closest('[data-back]') : null;
  if (a && window.history.length > 1 && document.referrer.indexOf(window.location.origin + '/') === 0) { e.preventDefault(); window.history.back(); }
});
(function () {
  'use strict';
  var root = document.documentElement;
  // The theme is Drishti Elements' (Drishti.theme: applies it before first paint, switches from the menu, remembers the pick in this browser, tells
  // the page with drishti:theme). The console adds only this: a signed-in person's pick is kept in their settings, so it follows them to other browsers.
  if (window.Drishti.theme) {
    window.Drishti.theme.onThemeSaved(function (theme) {
      if (!root.hasAttribute('data-signed-in') || root.getAttribute('data-user-theme') === theme) { return undefined; }
      return fetch(drishti_url('/api/settings'), { method: 'PATCH', keepalive: true, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ theme: theme }) })
        .then(function (r) { if (r.ok) { root.setAttribute('data-user-theme', theme); } });
    });
  }

  // Business date: picking a date shows that day's data as a static snapshot. Weekends and holidays roll back to
  // the previous business day on the server; the box says so before it submits.
  // the top bar's form only (an embedded pane has none): one exception here would stop the rest of this file, the
  // workspace's pane keys included
  // The Live toggle: green = live (streaming), red = paused. Pausing keeps the current business date as a static snapshot
  // (the date box stays choosable); resuming goes back to live. The choice is the existing as-of cookie, so it follows the
  // user across pages. A button, so Enter and Space work.
  var liveBtn = document.querySelector('.tbar [data-asof-live]');
  if (liveBtn) {
    liveBtn.addEventListener('click', function () {
      var on = liveBtn.getAttribute('aria-pressed') === 'true';
      var url = on ? liveBtn.getAttribute('data-pause-href') : liveBtn.getAttribute('data-live-href');
      if (on && url.indexOf('d=&') >= 0) { url = url.replace('d=&', 'd=' + new Date().toISOString().slice(0, 10) + '&'); }
      window.location.assign(drishti_url(url));
    });
  }
  // The page's own date fields and long checkbox lists are drishti-inputs' pickers (upgraded in place: the field keeps its name and
  // value, so forms submit as before); the as-of date is a business-date picker keyed by the server's holidays (data-holidays), from the
  // oldest kept date to the current business date, with T-1 and month-end: a weekend or holiday is refused in words, naming the
  // business day before it. A picked date shows that day's data as a static snapshot.
  var I = window.Drishti.elements && window.Drishti.elements.inputs_forms;
  var asof = document.querySelector('form[data-asof]');
  var box = asof ? asof.querySelector('#asofDate') : null;
  if (box && !box.max) { var now = new Date(); box.max = box.getAttribute('data-current') || now.getFullYear() + '-' + String(now.getMonth() + 1).padStart(2, '0') + '-' + String(now.getDate()).padStart(2, '0'); }
  if (I) { I.upgradeFields(document, { offClass: 'qf-dep-off' }); }
  if (asof && box) {
    box.addEventListener('change', function () { if (box.value) { asof.submit(); } });
    // Known at (a picked date only): what the date looked like at that time; a restatement shows as a difference.
    var known = asof.querySelector('[data-asof-known]');
    if (known) { known.addEventListener('change', function () { asof.submit(); }); }
    var knownBtn = asof.querySelector('[data-known-toggle]');
    if (knownBtn && known) {
      knownBtn.addEventListener('click', function () {
        knownBtn.hidden = true; known.hidden = false; known.focus();
        if (known.showPicker) { try { known.showPicker(); } catch (e) { /* not allowed here: typing works */ } }
      });
    }
  }

  // Pack switcher: choose which of your packs to see.
  document.addEventListener('submit', function (e) {
    var f = e.target.closest('[data-packs]');
    if (!f) { return; }
    e.preventDefault();
    var active = [].map.call(f.querySelectorAll('input[name="pack"]:checked'), function (i) { return i.value; });
    if (!active.length) { return; }
    fetch(drishti_url('/api/packs'), { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ active: active }) })
      .then(function (r) { if (r.ok) { location.reload(); } });
  });

  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-packs-all], [data-packs-none]');
    if (!b) { return; }
    var all = b.hasAttribute('data-packs-all');
    b.closest('[data-packs]').querySelectorAll('input[name="pack"]').forEach(function (i) { i.checked = all; });
  });

  // F1: help for the screen you are on.
  // A view's About this page takes F1 first (drishti_about.js); a screen may register its own F1 (Capacity's section of the guide).
  window.Drishti.keys.register({ id: 'help.context', keys: ['F1', 'Alt+Shift+1'], scope: 'global', group: 'Help', description: 'Help for the screen you are on',
    typing: true, run: function () {
      var screen = document.body.getAttribute('data-screen') || 'landing';
      var go = function () { window.location.href = drishti_url('/help/context/' + encodeURIComponent(screen)); };
      var leave = function () {
        var held = window.Drishti.beforeLeave ? window.Drishti.beforeLeave() : null;      // a page with an edit waiting sends it first (UX-22)
        if (held && held.then) { held.then(go, go); } else { go(); }
      };
      // the screen's section in a panel beside the work (drishti_help-drawer.js); F1 again, on a Help page, or a page with edits to send first, the guide
      if (screen !== 'help' && !window.Drishti.beforeLeave && window.Drishti.helpPeek) { window.Drishti.helpPeek.open(screen, leave); } else { leave(); }
    } });

})();

/* In a workspace pane (an embedded page): Alt+0..4 belong to the workspace, which moves the focus between its panes and
   its toolbar (drishti_workspace.js). The pane's document has the keys while it has the focus, so it hands them up, to its own
   origin only; the workspace acts only on messages from its own panes (UX-07). */
(function () {
  'use strict';
  if (window.parent === window || !document.body.classList.contains('embed')) { return; }
  window.Drishti.keys.register({ id: 'workspace.pane.handup', keys: ['Alt+0', 'Alt+1', 'Alt+2', 'Alt+3', 'Alt+4'], scope: 'screen', area: 'workspace-pane',
    group: 'Workspace', description: 'Move to pane 1 to 4 (0: the workspace bar), also from inside a pane', typing: true, capture: true,
    run: function (e, chord) {
      try { window.parent.postMessage({ type: 'drishti:key', n: +chord.slice(-1) }, location.origin); } catch (err) { /* not ours */ }
    } });
})();

/* Server colours (ADR-016): set from data attributes, since the content security policy allows no inline styles. */
(function () {
  'use strict';
  document.querySelectorAll('[data-srv-color]').forEach(function (el) {
    el.style.setProperty('--srv', el.getAttribute('data-srv-color'));
  });
})();

/* The Approvals count (THIN_CONSOLE_DESIGN.md section 8.2): the items waiting for the signed-in person, on the top bar and in the menu entry; asked
   once a page, after the page has drawn. */
(function () {
  'use strict';
  var top = document.querySelector('[data-approvals-top]');
  if (!top) { return; }
  var show = function (j) {
    if (!j || !(j.inbox > 0)) { return; }
    var n = String(j.inbox), soon = j.dueSoon > 0 ? ', ' + j.dueSoon + ' due soon' : '';
    top.textContent = n; top.hidden = false;
    var tool = top.closest('[data-approvals-tool]');
    if (tool) { tool.setAttribute('aria-label', n + ' approvals waiting for you' + soon); tool.classList.toggle('due', j.dueSoon > 0); }
    document.querySelectorAll('[data-approvals-count]').forEach(function (b) { b.textContent = n; b.hidden = false; b.setAttribute('aria-label', n + ' waiting'); });
  };
  var gone = typeof AbortController === 'function' ? new AbortController() : null, timer = 0;
  var ask = function () {
    fetch(drishti_url('/approvals/api/count'), { headers: { Accept: 'application/json' }, credentials: 'same-origin', signal: gone ? gone.signal : undefined })
      .then(function (r) { return r.ok ? r.json() : null; }).then(show).catch(function () { /* the count is a hint: no count, no badge */ });
  };
  // a page left before the count came back cancels it itself: a navigation's own cancel is logged by WebKit as a failed fetch ("access control checks")
  window.addEventListener('pagehide', function () { clearTimeout(timer); if (gone) { gone.abort(); } });
  if (document.readyState === 'complete') { timer = setTimeout(ask, 300); } else { window.addEventListener('load', function () { timer = setTimeout(ask, 300); }); }
})();

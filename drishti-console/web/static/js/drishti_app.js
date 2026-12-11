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
   the permissions the person holds, as the server told the page}. */
window.Drishti.hostOptions = function (cfg) {
  cfg = cfg || {};
  var D = window.Drishti, actions = cfg.actions || {}, held = cfg.permissions || [], args = D.pageArgs();
  var own = function (name) { return typeof name === 'string' && Object.prototype.hasOwnProperty.call(actions, name); };
  function csrf() { var m = document.querySelector('meta[name="csrf-token"]'); return m ? m.getAttribute('content') : ''; }
  function withArgs(url, extra) {
    var u = new URL(url, window.location.origin), all = Object.assign({}, args, extra || {});
    Object.keys(all).forEach(function (k) { if (all[k] != null) { u.searchParams.set(k, all[k]); } });
    return u.pathname + u.search;
  }
  function refused(words) { return { outcome: 'refused', problems: [{ message: words, severity: 'error' }], notice: { id: 'form-refused', text: words, tone: 'bad' } }; }
  var o = {
    links: { href: D.linkHref, route: D.routeHref },
    host: {
      allowed: function (name) { return held.indexOf(name) >= 0; },
      run: function (effect, where) { if (effect && own(effect.action)) { actions[effect.action](effect, where); } },
      post: function (sent) {
        if (!cfg.entity) { return Promise.resolve(refused('This page sends no forms.')); }
        return fetch(withArgs(cfg.entity.replace(/\/+$/, '') + '/form/' + encodeURIComponent(sent.panel)), { method: 'POST', credentials: 'same-origin',
          headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf() }, body: JSON.stringify({ trigger: sent.trigger, values: sent.values || {} }) })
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
/* "Back to where I was" on the not-active page (a command an administrator turned off): the page before, when it was one of ours. */
(function () {                                      /* list attributes the server page wrote: chips (drishti-core) */
  var C = window.Drishti.elements && window.Drishti.elements.core;
  if (C && C.upgradeChips) { C.upgradeChips(document); }
})();
document.addEventListener('click', function (e) {
  var a = e.target && e.target.closest ? e.target.closest('[data-back]') : null;
  if (a && window.history.length > 1 && document.referrer.indexOf(window.location.origin + '/') === 0) { e.preventDefault(); window.history.back(); }
});
(function () {
  'use strict';
  var root = document.documentElement;
  // the themes are the menu's own entries (rendered from the one list of Elements' drishti_themes.json); a page with no menu takes the server's word
  function known(theme) {
    var choices = document.querySelectorAll('[data-theme-choice]');
    return !!theme && (!choices.length || Array.prototype.some.call(choices, function (b) { return b.getAttribute('data-theme-choice') === theme; }));
  }

  function apply(theme) {
    if (!known(theme)) { return; }
    root.setAttribute('data-theme', theme);
    root.setAttribute('data-bs-theme', getComputedStyle(root).colorScheme === 'light' ? 'light' : 'dark');   // the theme's own colour-scheme (the sheet)
    try { localStorage.setItem('drishti.theme', theme); } catch (e) { /* ignore */ }
    if (root.hasAttribute('data-signed-in') && root.getAttribute('data-user-theme') !== theme) {   // follow the user to other browsers
      root.setAttribute('data-user-theme', theme);
      fetch(drishti_url('/api/settings'), { method: 'PATCH', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ theme: theme }) })
        .catch(function () { /* offline: this browser still remembers */ });
    }
    document.querySelectorAll('[data-theme-choice]').forEach(function (b) {
      b.classList.toggle('active', b.getAttribute('data-theme-choice') === theme);
    });
    document.dispatchEvent(new CustomEvent('drishti:theme', { detail: theme }));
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
  var I = window.Drishti.elements && window.Drishti.elements.inputs;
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
      var go = function () { window.location.href = drishti_url('/help/context/' + encodeURIComponent(document.body.getAttribute('data-screen') || 'landing')); };
      var held = window.Drishti.beforeLeave ? window.Drishti.beforeLeave() : null;      // a page with an edit waiting sends it first (UX-22)
      if (held && held.then) { held.then(go, go); } else { go(); }
    } });

  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-theme-choice]');
    if (b) { apply(b.getAttribute('data-theme-choice')); }
  });
  apply(root.getAttribute('data-theme') || root.getAttribute('data-default-theme') || 'terminal');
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

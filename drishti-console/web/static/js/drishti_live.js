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
/* Live views: subscribes to the view on the tab's live channel (drishti_channel.js) and applies each frame's patches in place. Strip cells
   are updated text-and-tone, charts move to new data, other panels are swapped for server-rendered HTML
   (same macros as first paint). A changed value flashes. The top bar shows the server's rolling p99.
   When the source deletes the entity (a Kafka tombstone, a queue's delete message) a "deleted" patch arrives: the view keeps
   its last state, greyed, under a banner saying when it was deleted. A "restored" patch (it came back) repaints the view. */
(function () {
  'use strict';
  var view = document.querySelector('[data-view]');
  if (!view || !window.Drishti.Channel) { return; }
  // a picked business date is a static snapshot: nothing to stream
  if (document.querySelector('[data-asof].asof-past') || view.hasAttribute('data-static')) { return; }
  var liveBox = document.querySelector('[data-live-status]');
  var liveText = document.querySelector('[data-live-text]');
  var strip = document.querySelectorAll('.strip-i dd');
  var first = true;
  var deletedAt = null;   // set once the source deleted the entity: the view then keeps its last state, greyed

  function state(s, text) {
    if (liveBox) { liveBox.setAttribute('data-live-state', s); }
    if (liveText && text) { liveText.textContent = text; }
    if (liveBox && text) { liveBox.title = (liveBox.getAttribute('data-tip') || '') + ' · ' + text; }   // the Live button says the choice and the stream
  }
  function flash(el) { el.classList.remove('flash'); void el.offsetWidth; el.classList.add('flash'); }
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }

  function cellHtml(c) {
    return c.link ? '<a class="lnk" href="' + esc(window.Drishti.entityHref(c.link.kind, c.link.id) || '#') + '">' + esc(c.text) + '</a>' : esc(c.text);
  }

  function applyStrip(p) {
    var dd = strip[p.index];
    if (!dd) { return; }
    dd.innerHTML = cellHtml(p.cell);
    dd.className = dd.className.replace(/\bt-\w+/g, '').trim() + (p.cell.tone ? ' t-' + p.cell.tone : '');
    flash(dd);
  }

  function applyPanel(p) {
    var old = document.getElementById('p-' + p.panel.id);
    if (!old) { return; }
    // a phone's compact (glance) panel keeps its compact form: drishti_phone.js fetches it again (docs/guides/BUILD_GUIDE.md 6)
    if (old.hasAttribute('data-phone-compact') && window.Drishti.phone) { window.Drishti.phone.refresh(p.panel.id); return; }
    if (!p.html) { window.Drishti.view && window.Drishti.view.updateChart(p.panel.id, p.panel.data); return; }
    var chosen = old.querySelector('[role="tab"][aria-selected="true"]');
    var chosenId = chosen ? chosen.id : null;
    var tpl = document.createElement('template');
    tpl.innerHTML = p.html.trim();
    var fresh = tpl.content.firstElementChild;
    // the server renders the Sutra's sizes: keep the user's own (layout mode), and whether they hid the panel
    var mine = /^(c-(span|h)-\d+|pnl-off)$/;
    fresh.className = fresh.className.split(/\s+/).filter(function (c) { return !mine.test(c); })
      .concat(old.className.split(/\s+/).filter(function (c) { return mine.test(c); })).join(' ');
    fresh.setAttribute('data-span', old.getAttribute('data-span') || '12');
    fresh.setAttribute('data-height', old.getAttribute('data-height') || '0');
    fresh.tabIndex = old.tabIndex;
    var keepControls = window.Drishti.controls ? window.Drishti.controls.keepHeader(old) : null;   // a header's controls stay (and keep their focus) through a tick
    old.replaceWith(fresh);
    if (keepControls) { keepControls(fresh); }
    if (window.Drishti.layout) { window.Drishti.layout.decorate(fresh); }
    if (window.Drishti.view) { window.Drishti.view.enhance(fresh); }
    // the reader's tab again, by a click that does not bubble: the tab's own handler selects it, and nothing listening on the page takes a
    // tick for a click of the reader's (an open panel help popover, a pinned tip or a menu stays open through ticks)
    if (chosenId) { var t = document.getElementById(chosenId); if (t) { t.dispatchEvent(new MouseEvent('click', { bubbles: false, cancelable: true })); } }
    fresh.querySelectorAll('tbody td, dd').forEach(function (td) { td.classList.add('live-cell'); });
  }

  function when(iso) {
    var d = new Date(iso);
    return isNaN(d.getTime()) ? String(iso) : d.toLocaleString([], { year: 'numeric', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit', second: '2-digit' });
  }

  function applyDeleted(p) {
    deletedAt = p.at || new Date().toISOString();
    view.classList.add('view-deleted');
    view.setAttribute('data-deleted-at', deletedAt);
    var banner = view.querySelector('[data-deleted-banner]');
    if (!banner) {
      banner = document.createElement('p');
      banner.className = 'asof-banner deleted-banner';
      banner.setAttribute('role', 'alert');
      banner.setAttribute('data-deleted-banner', '');
      var head = view.querySelector('.vhead');
      view.insertBefore(banner, head || view.firstChild);
    }
    banner.innerHTML = '<i class="bi bi-trash" aria-hidden="true"></i> <b class="mono">' + esc(view.dataset.label || view.dataset.id) +
      '</b> was deleted at <time class="mono" datetime="' + esc(deletedAt) + '">' + esc(when(deletedAt)) +
      '</time> by its source. What you see is its last state; it no longer updates.';
    view.querySelectorAll('.pnl, .strip').forEach(function (el) { el.setAttribute('aria-disabled', 'true'); });
    state('deleted', 'Deleted');
  }

  function applyProvenance(p) {
    var note = document.querySelector('.fk-note');
    if (note) { note.textContent = note.textContent.replace(/gen \d+/, 'gen ' + p.provenance.generation); }
    document.dispatchEvent(new CustomEvent('drishti:frame', { detail: { generation: p.provenance.generation } }));   // About this page re-asks when it is open
  }

  // The subscription carries the view's controls (view:trade/T1?ctl.leg=L2), so every frame is built with the reader's choices; a
  // change of a control (drishti_controls.js) moves the subscription, and the first view event of the new one is not a reconnect.
  var base = 'view:' + view.dataset.kind + '/' + view.dataset.id;
  function key(q) { return q ? base + '?' + q : base; }
  var current = '';
  var off = subscribe(window.Drishti.controls ? window.Drishti.controls.query() : '');
  function subscribe(q) {
    current = key(q);
    return window.Drishti.Channel.subscribe(current, {
      view: function () {
        if (!first) { location.reload(); return; }   // reconnected: the server sent a fresh view, so repaint from it
        first = false;
        state('live', 'Live');
      },
      frame: onFrame,
      gone: function () { off(); if (!deletedAt) { state('static', 'Static'); } },
      error: function () { if (!deletedAt) { state('reconnecting', 'Reconnecting…'); } },
      paused: function () { if (!deletedAt) { state('reconnecting', 'Paused while hidden'); } }
    });
  }
  document.addEventListener('drishti:controls', function (e) {
    if (deletedAt || key(e.detail.query) === current) { return; }          // the stream already has these values
    waiting.clear();                                  // patches still held for a draw were built with the values before: never drawn over the new panels
    off(); first = true; off = subscribe(e.detail.query);
  });
  // THE live redraw rule (Drishti.pace, the Elements kernel's one scheduler): strip and panel patches wait here, the newest per target, and
  // are drawn at most once per data-live-min (rupaka.live.min_interval_ms); the control patches (deleted, restored, provenance) are never held
  var waiting = new Map(), painter = null;
  function drawWaiting() {
    var todo = Array.from(waiting.values());
    waiting.clear();
    if (deletedAt) { return; }                        // a deleted view keeps its last state
    todo.forEach(function (p) {
      try {
        if (p.op === 'strip') { applyStrip(p); } else { applyPanel(p); }
      } catch (err) {
        if (window.console) { console.warn('drishti: patch not applied', p.op, err); }
      }
    });
  }
  function hold(p) {
    waiting.set(p.op === 'strip' ? 'strip:' + p.index : 'panel:' + p.panel.id, p);
    if (!painter) { painter = window.Drishti.pace(drawWaiting, { minMs: Number(view.getAttribute('data-live-min')) || 250 }); }
    painter.push(true);
  }
  function onFrame(f) {
    for (var i = 0; i < f.patches.length; i++) {
      var p = f.patches[i];
      if (p.op === 'restored') {
        if (deletedAt) { location.reload(); return; }   // it came back: repaint the whole view from the server
        continue;
      }
      if (p.op === 'deleted') { applyDeleted(p); continue; }
      if (deletedAt) { continue; }                      // a deleted view keeps its last state
      try {
        if (p.op === 'strip' || p.op === 'panel') { hold(p); } else if (p.op === 'provenance') { applyProvenance(p); }
      } catch (err) {
        if (window.console) { console.warn('drishti: patch not applied', p.op, err); }
      }
    }
    if (!deletedAt) { state('live', 'Live, p99 ' + Math.round(f.p99Ms) + ' ms'); }
  }
})();

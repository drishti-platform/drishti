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
/* The one way the console's live tables take the server's row changes: Drishti Elements' LiveDeltaAdapter (drishti-linked-live). The console's
   channel (live:<table>) sends row changes; they are handed to the adapter, which applies them (newer version wins, removes, one write per paint) and
   carries the server's staleSince, which the grid's status chip shows; what it holds is handed on to the grid's live mode (LiveSetGrid) as the rows that changed. No other console script applies row
   changes (tests/test_live_one_path.py). The adapter's frame is the small stand-in below: one entry, the rows the adapter writes. */
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
(function () {
  'use strict';
  var ENTRY = 'rows';

  /** The adapter's library, loaded (the live pages only pay for it). */
  function ready() {
    var E = window.Drishti.elements;
    if (!E || !E.load) { return Promise.reject(new Error(((document.body && document.body.dataset.product) || '').trim() + ' Elements did not load: reload the page.')); }
    return E.load('drishti-linked-live').then(function () { return E.linked_live; });
  }

  /** The redraw interval of the page (data-live-min on the host's page or the body; default 250 ms). */
  function minMs(host) {
    var at = host && host.closest ? host.closest('[data-live-min]') : null;
    return Number((at || document.body).getAttribute('data-live-min')) || 250;
  }

  /** One live table's feed. o: {sub, idOf(doc), asRow(doc), versionOf(doc), host, names}. Answers {load(page), channel}. */
  function create(o, lib) {
    var host = o.host, hh = null, adapter = null, adopting = false, sent = new Map(), total = null, top = [], staleAt = null;
    var slot = { table: { names: o.names || [] }, mode: 'held', request: {}, marks: { version: null, stale: false, historical: false, liveOnly: false } };

    /** The server's staleSince (epoch ms, or null when the source is fresh): the grid's own status chip says it ("STALE since ...", warn tone); this page adds no mark of its own. */
    function stale(at) {
      staleAt = at === null || at === undefined ? null : at;
      if (host) { if (staleAt === null) { host.removeAttribute('data-stale-since'); } else { host.setAttribute('data-stale-since', String(staleAt)); } }
      if (hh) { hh.stale({ staleSince: staleAt }); }
    }

    /** What the adapter holds goes to the grid: the rows whose document is not the one handed on before, and the ids no longer held. */
    function forward(docs) {
      var next = new Map(), ups = [], rem = [], fresh = true;
      docs.forEach(function (d) { next.set(o.idOf(d), d); });
      if (adopting || !hh) { sent = next; return; }
      next.forEach(function (d, id) { var was = sent.get(id); if (was !== d) { if (was) { fresh = false; } ups.push(o.asRow(d)); } });
      sent.forEach(function (d, id) { if (!next.has(id)) { rem.push(id); } });
      sent = next;
      hh.rows({ upserts: ups, removes: rem, countOnly: !rem.length && fresh, top: top, total: total === null ? undefined : total });
    }

    var frame = {
      slotOf: function () { return slot; },
      ingest: function (entry, request, answer) { forward(answer.rows || []); return slot.marks; },
      mark: function (entry, change) { stale(change.staleSince); }
    };
    var noCoordinator = { reask: function () { return 0; } };    // a table of rows has no figure to ask again

    function keyOf(k) { return (Array.isArray(k) ? k : [k]).map(function (x) { return x === null || x === undefined ? '' : String(x); }).join('|'); }
    function entry(doc) { return { id: o.idOf(doc), version: o.versionOf(doc), doc: doc }; }

    /** The console's change of a live table, as the adapter's rows event (an update carries the fields that changed: over the row held). */
    var wire = {
      subscribe: function (ah) {
        return window.Drishti.Channel.subscribe(o.sub, {
          msg: function (m) {
            var p = (m && m.data) || {}, ups = [], rem = (p.remove || []).map(keyOf);
            if (Array.isArray(p.reset)) { if (hh) { hh.resync(); } return; }
            (p.update || []).concat(p.add || []).forEach(function (r) {
              var held = adapter.rows.get(o.idOf(r));
              ups.push(entry(held ? Object.assign({}, held.doc, r) : r));
            });
            if (typeof p.total === 'number') { total = p.total; }
            top = (p.top || []).map(keyOf);
            ah.rows({ upserts: ups, removes: rem });
            if (!ups.length && !rem.length && hh) { hh.rows({ upserts: [], removes: [], countOnly: true, top: top, total: total === null ? undefined : total }); }
          },
          stale: function (m) { ah.stale({ staleSince: m && m.staleSince !== undefined ? m.staleSince : null }); },
          gap: function () { if (hh) { hh.resync(); } },
          gone: function (m) { if (hh) { hh.gone(m); } },
          error: function () { if (hh) { hh.error(); } }
        });
      }
    };
    /** The adapter's frame write goes through the one redraw rule (Drishti.pace): at most one write per data-live-min (rupaka.live.min_interval_ms), always the newest rows. */
    var pacer = window.Drishti.pace ? window.Drishti.pace(function (fn) { fn(); }, { minMs: minMs(host) }) : null;
    adapter = new lib.LiveDeltaAdapter({ frame: frame, coordinator: noCoordinator, clock: null, entry: ENTRY, channel: wire, names: o.names || null,
      paint: pacer ? function (fn) { pacer.push(fn); } : undefined });
    if (host) { host.drishtiLiveAdapter = adapter; }               // the page's adapter (its stats, its pause), for the tests and the page's own controls
    return {
      /** The snapshot (a first read, or the grid's resync): what the adapter holds, with no change handed on. */
      load: function (page) {
        adopting = true;
        try { total = typeof page.total === 'number' ? page.total : (page.rows || []).length; adapter.load({ rows: page.rows || [], seq: page.seq }); } finally { adopting = false; }
        stale(null);
      },
      /** The grid's channel: its handlers are where the adapter's rows go. */
      channel: {
        subscribe: function (h) {
          hh = h;
          if (staleAt !== null) { h.stale({ staleSince: staleAt }); }                 // a mark that came before the grid did
          setTimeout(function () { h.hello({ stream: o.stream, live: true }); }, 0);   // the minimal stream has no hello of its own: subscribed is following
          return function () { hh = null; if (pacer) { pacer.cancel(); } adapter.dispose(); };
        }
      }
    };
  }
  window.Drishti.liveFeed = { ready: ready, create: create };
})();

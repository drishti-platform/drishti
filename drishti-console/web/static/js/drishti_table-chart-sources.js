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
/* Chart any table, the source adapters (docs/guides/RACHANA_REFERENCE.md › Chart any table: the design, section 5.8.4): what each kind of table hands the chart
   dialog (drishti_table-chart.js), which never looks at a table's DOM itself. Every adapter answers the same small interface:
   {identity, title, context, filters, shown, total, approximate, rows() -> Promise<{fields, rows}>, all(settings) -> Promise|null}.
   - records: a Sutra table whose panel offers Pivot: the shown cells, and every row of the panel aggregated by the pivot engine
     (/api/pivot/query on the panel's source) on Chart all N.
   - history: an entity over time, from the raw values history.html writes in data-hx-chart.
   - bi: a BI table or matrix visual, from its last answer (columns with type and masked, rows).
   - dom: any other table, from the cells' text through drishti_colfilter.js's parser (1.5m -> 1,500,000): figures as displayed.
   Masked cells stay the server's mask (•••); the engine never charts them. */
(function () {
  'use strict';
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }   // drishti-core's base helper when the page has it; a page without it (the renderer, an embed) keeps the URL as it is
  var MASK = '•••';
  function CF() { return (window.Drishti.modules || {}).colFilter; }
  function norm(s) { return String(s == null ? '' : s).replace(/\s+/g, ' ').trim(); }

  /** The heading text of a table's columns, without the filter buttons and sort marks drishti_tables.js adds. */
  function headTexts(t) {
    var row = t.tHead && t.tHead.rows.length ? t.tHead.rows[0] : null;
    return row ? Array.prototype.map.call(row.cells, function (h) {
      var c = h.cloneNode(true);
      c.querySelectorAll('button, .cf-btn, .visually-hidden, [aria-hidden="true"]').forEach(function (x) { x.remove(); });
      return { text: norm(c.textContent) || norm(h.getAttribute('title')), masked: !!h.querySelector('.bi-eye-slash') || /\bmasked\b/i.test(h.getAttribute('title') || '') };
    }) : [];
  }
  function unique(names) {
    var seen = {};
    return names.map(function (n, i) {
      var b = n || 'Column ' + (i + 1), k = b, j = 2;
      while (seen[k]) { k = b + ' (' + j++ + ')'; }
      seen[k] = true;
      return k;
    });
  }
  /** A cell's text as a value: null when blank, the mask, an ISO date as text, a number (amounts with k/m/bn, %, separators), or text. */
  function cellValue(text) {
    var t = norm(text), cf = CF();
    if (!t) { return null; }
    if (t.indexOf(MASK) >= 0) { return MASK; }
    var kind = cf ? cf.kindOf(t) : 'text';
    if (kind === 'date') { return t.slice(0, 19); }
    if (kind === 'num') { var v = cf.value(t); return v.n; }
    return t;
  }
  function titleOf(t) {
    var p = t.closest('.pnl, section[data-panel]'), h = p && p.querySelector('.pnl-h h3, h3, h4');
    var tx = norm(h && h.textContent) || norm(t.getAttribute('aria-label')).split(':')[0];
    if (!tx || tx === 'Table') { var h1 = document.querySelector('main h1'); tx = norm(h1 && h1.textContent) || 'Table'; }
    return tx;
  }
  /** Rows of a table a reader has filtered, in words for the status line. */
  function filterWords(filtered) { return filtered ? 'the table’s filters' : ''; }

  // ---- dom: any table, from the cells' text ------------------------------------------------------------------------------------
  function dom(t, o) {
    o = o || {};
    var heads = headTexts(t), names = unique(heads.map(function (h) { return h.text; }));
    var all = function () { return Array.prototype.slice.call(t.tBodies[0] ? t.tBodies[0].rows : []).filter(function (r) { return !r.classList.contains('more'); }); };
    var kept = function () { return (o.visible ? o.visible() : all().filter(function (r) { return !r.__out; })); };
    var more = t.querySelector('tfoot tr.more td');
    var src = {
      kind: 'dom', identity: null, title: o.title || titleOf(t), context: o.context || {}, filters: filterWords(o.filtered),
      shown: kept().length, total: all().length, approximate: true, more: more ? norm(more.textContent) : '',
      rows: function () {
        var list = kept(), n = names.length, ids = new Array(n).fill(0);
        var rows = list.map(function (r) {
          var out = new Array(n);
          for (var i = 0; i < n; i++) {
            var c = r.cells[i];
            out[i] = c ? cellValue(c.textContent) : null;
            if (c && c.querySelector('a[href^="' + window.Drishti.pagePrefix() + '"]')) { ids[i]++; }
          }
          return out;
        });
        var fields = names.map(function (name, i) {
          return { name: name, label: name, masked: heads[i] && heads[i].masked ? true : undefined, id: list.length && ids[i] * 2 >= list.length ? true : undefined };
        });
        return Promise.resolve({ fields: fields, rows: rows });
      },
      all: null
    };
    return src;
  }

  /** Fields named by their labels (as the table heads them), unique; the rows are positional, so only the names change. */
  function byLabel(fields) {
    var names = unique((fields || []).map(function (f) { return f.label || f.name; }));
    return (fields || []).map(function (f, i) { return Object.assign({}, f, { name: names[i], path: f.name }); });
  }

  // ---- the pivot engine: every row aggregated by the server, as the cube the chart engine draws (drishti_pivot-engine.js) -----------------
  function engineCube(source, arrangement, field, fetchJson) {
    var PE = window.Drishti.pivotEngine || (window.Drishti.modules || {}).pivotEngine;
    return PE.query(source, arrangement, field, fetchJson).then(function (cube) { return { cube: cube }; });
  }

  // ---- records: a Sutra table that offers Pivot ------------------------------------------------------------------------------------
  function records(t, o, view, source, fetchJson) {
    var base = dom(t, o), fields = null;
    function catalogue() {
      if (!fields) {
        fields = fetchJson(drishti_url('/api/pivot/catalogue?source=') + encodeURIComponent(source)).then(function (c) {
          var byLabel = {};
          (c.fields || []).forEach(function (f) { byLabel[norm(f.label)] = f.name; byLabel[norm(f.name)] = f.name; });
          return byLabel;
        });
        fields.catch(function () { fields = null; });
      }
      return fields;
    }
    var src = Object.assign({}, base, {
      kind: 'records', identity: source, approximate: !!o.filtered, everyRow: !o.filtered,     // the panel may hold more rows than the table shows
      context: { kind: view.getAttribute('data-kind'), id: view.getAttribute('data-id'), asOf: view.getAttribute('data-page-asof') || null },
      all: o.filtered ? null : function (settings, arrangement) {
        return catalogue().then(function (names) {
          return engineCube(source, arrangement, function (n) { return names[norm(n)] || null; }, fetchJson);
        });
      }
    });
    return src;
  }

  // ---- history: an entity over time ----------------------------------------------------------------------------------------------
  function history(data, o) {
    return { kind: 'history', identity: 'history:' + (data.kind || '') + '/' + (data.shape || 'document'), title: o.title || 'History',
      context: { kind: data.kind, id: data.id }, filters: '', shown: (data.rows || []).length, total: (data.rows || []).length, approximate: false,
      rows: function () { return Promise.resolve({ fields: data.fields || [], rows: data.rows || [] }); }, all: null };
  }

  // ---- bi: a BI table or matrix, from its last answer ------------------------------------------------------------------------------
  function bi(res, o) {
    var cols = (res && res.columns) || [], masked = {};
    cols.forEach(function (c, i) { if (c.masked) { masked[i] = true; } });
    var fields = cols.map(function (c) { return { name: c.name, label: c.label || c.name, type: c.type, masked: c.masked ? true : undefined, id: c.key ? true : undefined }; });
    var rows = ((res && res.rows) || []).map(function (r) { return r.map(function (v, i) { return masked[i] ? MASK : v; }); });
    var total = res && res.rowCount != null ? Math.max(res.rowCount, rows.length) : rows.length;
    return { kind: 'bi', identity: o.identity || null, title: o.title || 'Visual', context: {}, filters: '', shown: rows.length, total: total, approximate: false,
      rows: function () { return Promise.resolve({ fields: fields, rows: rows }); }, all: null };
  }

  /** The adapter for a table the enhancer (drishti_tables.js) holds: records or dom. */
  function forTable(t, o, fetchJson) {
    var panel = t.closest('section.pnl[data-panel]'), view = t.closest('.view[data-view]');
    var link = panel && panel.querySelector('.pv-open a[href*="source=panel"]');
    var source = link ? new URLSearchParams(link.getAttribute('href').split('?')[1] || '').get('source') : null;
    if (source && view && panel.querySelectorAll('table.tbl:not([data-plain])').length === 1) { return records(t, o, view, source, fetchJson); }
    return dom(t, o);
  }

  var api = { forTable: forTable, dom: dom, records: records, history: history, bi: bi, cellValue: cellValue, headTexts: headTexts };
  (window.Drishti.modules = window.Drishti.modules || {}).tableChartSources = api;
  window.Drishti.tableChartSources = api;
})();

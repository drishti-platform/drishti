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
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
/* The pivot screen's Rows view (terminal/pivot.html; rupaka/PIVOT.md): the source's rows on Drishti Elements' server row model (rowModel 'server-blocks',
   the lazy library drishti-grid-server), grouped by the Rows well, asked of the server a block at a time (POST /api/pivot/blocks, the console's relay of
   /api/v1/pivot/blocks; Arrow where the server answers Arrow, JSON where it does not: a group level carries its members as objects and stays JSON).
   A group opens lazily (one request a level), a sort is asked of the server for the open levels only, a small level is read whole. The selection is the
   model's: select-all is carried as "all except these rows" (selectionState), so the rows not loaded are counted; hiding the ticked rows is the model's
   rowModel.applyTransaction on the blocks held (the row-model contract); a set filter's members are the model's members() (the pivot's own count when the source has none).
   Nothing here sorts, filters, groups or adds: every figure is the server's. */
(function () {
  "use strict";
  var P = window.Drishti.PivotScreen, E = window.Drishti.elements;
  var root = document.querySelector("[data-pivot-screen]");
  if (!root || !P || !E) { return; }
  var $ = function (s) { return root.querySelector(s); };
  var API = drishti_url("/api/pivot/blocks");
  var BLOCK = 500;                 // rows a block holds (the server's most is 5,000)
  var FULL_BELOW = 2000;           // a level of at most this many rows is read whole and sorted here
  var AGGS = ["sum", "avg", "min", "max", "count", "count_distinct", "median"];   // what the engine answers (never first or last: a group has no order)
  var state = {on: false, grid: null, busy: null};
  var toggle = $("[data-pv-rows-toggle]"), view = $("[data-pv-rowsview]"), host = $("[data-pvr-grid]"), plain = $("[data-pv-grid]");
  var all = $("[data-pvr-all]"), words = $("[data-pvr-state]"), hide = $("[data-pvr-hide]"), clear = $("[data-pvr-clear]"), wire = $("[data-pvr-wire]");

  function cap(s) { s = String(s || ""); return s.charAt(0).toUpperCase() + s.slice(1); }

  /** The pivot's values as the server's value columns: sum(notional) is {colId: "notional", agg: "sum"}; a measure of the engine's own is not a column. */
  function valuesOf(v) {
    var out = {};
    (v.values || []).forEach(function (x) {
      var m = /^(\w+)\(([^(),]+)\)$/.exec(x.measure || "");
      if (m && AGGS.indexOf(m[1]) >= 0 && m[2]) { out[m[2].trim()] = m[1]; }
    });
    return out;
  }

  /** The source's fields as columns: a field is a group, a value (when the pivot sums, counts... it) and a filter and sort of its own. */
  function columnsOf(c, v) {
    var vals = valuesOf(v), cols = [];
    (c.fields || []).forEach(function (f) {
      var desc = f.description || f.note || "";
      if (/^_|~|\./.test(f.name) || f.hidden || f.masked || /^path /.test(desc)) { return; }
      var num = f.type === "number";
      cols.push({field: f.name, header: f.label ? cap(f.label) : f.name, type: num ? "number" : f.type === "date" ? "date" : "text", canGroup: true,
        canAggregate: !!vals[f.name], agg: vals[f.name] || (num ? "sum" : "count_distinct")});
    });
    return cols;
  }

  /** The field that is the record's business key (the catalogue says so), the id of a row: a selection survives a sort and a refresh. */
  function keyOf(c) {
    var k = (c.fields || []).filter(function (f) { return /business key/i.test(f.note || ""); })[0];
    return k ? k.name : null;
  }

  function say(text) { wire.textContent = text || ""; }

  /** What the person has ticked, in the model's words. */
  function showSelection() {
    var rm = state.grid && state.grid.model.rowModel;
    if (!rm || !rm.selectionState) { return; }
    var s = rm.selectionState(), n = s.count;
    words.textContent = s.label + (s.all && n !== null ? " (" + n + " rows)" : "");
    all.checked = s.all;
    all.indeterminate = !s.all && s.ids.length > 0;
    clear.disabled = !s.all && !s.ids.length;
    hide.disabled = s.all || !s.ids.length;
    state.grid.refresh();
  }

  /** Which way a block came: Arrow where the server answered Arrow, JSON where it did not (a group level carries its members as objects). */
  function watch(ds) {
    var ask = ds.getRows;
    ds.getRows = function (req) {
      return ask.call(ds, req).then(function (a) {
        say((a.frame ? "Arrow" : "JSON") + " · " + (a.kind === "group" ? "group level " + a.level : "rows") + " · " + a.rows.length + " of " + a.rowCount);
        host.setAttribute("data-pvr-wire", a.frame ? "arrow" : "json");
        return a;
      });
    };
    return ds;
  }

  /** The Rows well's fields that are columns here: the grid's row groups. */
  function groupsOf(v, cols) {
    var known = {};
    cols.forEach(function (c) { known[c.field] = 1; });
    return (v.rows || []).filter(function (d) { return known[d]; });
  }

  function build(o) {
    var v = P.view(), c = P.catalogue(), G = Object.assign({}, E.tables, E.grid_model, E.grid_window, E.grid_view, E.grid_live), D = Object.assign({}, E.data_core, E.data_rdp);
    if (!v || !c || !G || !D) { P.notice("The Rows view needs the pivot's source first."); return; }
    var cols = columnsOf(c, v), key = keyOf(c);
    var ds = watch(D.serverSideSource(API, {source: v.source, date: v.date || c.date}));
    if (state.grid) { state.grid.destroy(); state.grid = null; }
    var gr = state.grid = new G.Grid(host, {
      columns: cols, layout: "wells", density: "compact", title: c.title || c.source, label: "The rows of " + (c.title || c.source) + ": arrows move, right arrow opens a group, left closes it",
      rowModel: "server-blocks", datasource: ds, blockSize: BLOCK, fullBelow: o && o.fullBelow !== undefined ? o.fullBelow : FULL_BELOW, clientAggregation: false,
      rowSelection: "none", checkboxes: false,
      getRowId: function (r, i, keys) { return key && r && r[key] !== undefined && r[key] !== null ? String(r[key]) : keys.concat([String(i)]).join("\u001f"); },
      members: function (colId) { return gr.model.rowModel.members(colId, 500).catch(function () { return P.members(colId); }); },
      decorateCell: function (d) { var x = d.kind === "leaf" ? gr.model.rowAt(d.row) : null; return x && gr.model.rowModel.isSelected(x.id) ? {cls: "pvr-picked"} : null; }});
    var rm = gr.model.rowModel;
    rm.events.on("selectionChanged", showSelection);
    host.addEventListener("drishti:cell-clicked", function (e) {      // a leaf row's cell ticks the row; a group row opens with its own control
      var d = e.detail || {}, x = d.kind === "leaf" ? gr.model.rowAt(d.row) : null;
      if (x && x.kind === "leaf") { rm.setSelected(x.id, !rm.isSelected(x.id)); }
    });
    gr.model.setRowGroups(groupsOf(v, cols));
    showSelection();
  }

  /** The ticked rows off the screen: the model's transaction on every level that holds one (the source keeps them; the next open reads them again). */
  function hideTicked() {
    var rm = state.grid.model.rowModel, s = rm.selectionState(), levels = {}, n = 0;
    if (s.all) { return; }
    var want = {};
    s.ids.forEach(function (id) { want[id] = 1; });
    for (var i = 0, total = state.grid.model.rowCount(); i < total; i++) {
      var x = state.grid.model.rowAt(i);
      if (x && x.kind === "leaf" && want[x.id]) { var k = JSON.stringify(x.keys); (levels[k] = levels[k] || {keys: x.keys, remove: []}).remove.push(x.id); }
    }
    Object.keys(levels).forEach(function (k) { n += rm.applyTransaction(levels[k]).remove.length; });
    say(n + (n === 1 ? " row" : " rows") + " hidden on this screen; the source keeps them");
    showSelection();
  }

  /** Opens the view; ``o.fullBelow`` is the most rows a level may have to be read whole (0: every level asked of the server, sorted there). */
  function open(o) {
    if (state.busy) { return state.busy; }
    state.busy = Promise.all([E.load("drishti-grid-server"), E.load("drishti-data-core")]).then(function () {
      state.on = true;
      toggle.setAttribute("aria-pressed", "true");
      plain.hidden = true;
      view.hidden = false;
      build(o);
    }).catch(function (e) { P.notice("The Rows view did not load: " + (e && e.message || e)); }).then(function () { state.busy = null; });
    return state.busy;
  }

  function close() {
    state.on = false;
    toggle.setAttribute("aria-pressed", "false");
    view.hidden = true;
    plain.hidden = false;
    if (state.grid) { state.grid.destroy(); state.grid = null; }
    say("");
    P.redraw();
  }

  toggle.addEventListener("click", function () { if (state.on) { close(); } else { open(); } });
  all.addEventListener("change", function () {
    var rm = state.grid && state.grid.model.rowModel;
    if (rm) { if (all.checked) { rm.selectAll(); } else { rm.deselectAll(); } }
  });
  clear.addEventListener("click", function () { if (state.grid) { state.grid.model.rowModel.deselectAll(); } });
  hide.addEventListener("click", function () { if (state.grid) { hideTicked(); } });

  window.Drishti.PivotRows = {
    open: open, close: close, on: function () { return state.on; },
    gridApi: function () { return state.grid; },
    selection: function () { return state.grid ? state.grid.model.rowModel.selectionState() : null; }
  };
})();

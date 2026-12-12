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
/* The Sutra designer's Grid mode (docs/guides/RACHANA_REFERENCE.md › Screen designer and the Build workbench, section 3.31; core/designer_grid.py). The screen as a spreadsheet: columns
   A, B, C, rows 1, 2, 3, each cell (or merged range) an area of the screen holding panels written as formulas. Picking a cell shows its
   formula in the formula bar; Enter keeps a typed formula (the server reads it; a formula that does not read is shown with its red part
   and the cell keeps what it had); suggestions come from the UI kit, the panels on the page and what they emit. Merge, split, insert and
   delete rows and columns, drag a cell onto another; arrows, Shift+arrows, Enter and Esc. A column's width (12 units across) is set by
   dragging the edge of its header (or the arrow keys on the edge) or typing it on the header. A panel a click opens is a cell of its own
   under its parent's cell (A2a, A2b...: "↳ opens from A2"; one a click in it opens, one step further in: A2a1, A2a2...), picked with a
   click or ArrowDown from the parent (ArrowUp goes back), its formula typed the same way. After every step the live preview is drawn again in place (its panels swapped, no reload) and the grid is read again. */
(function () {
  'use strict';
  var root = document.querySelector('[data-grid]');
  if (!root || !root.dataset.draft) { return; }
  var draft = root.dataset.draft, kind = root.dataset.kind, id = root.dataset.id;
  var sheet = root.querySelector('[data-gd-sheet]'), msg = root.querySelector('[data-gd-msg]'), bar = root.querySelector('[data-gd-formula]');
  var nameBox = root.querySelector('[data-gd-name]'), frame = root.querySelector('[data-gd-preview]');
  var errBox = root.querySelector('[data-gd-error]'), sutra = root.querySelector('[data-gd-sutra]'), info = root.querySelector('[data-gd-info]');
  var nest = root.querySelector('[data-gd-nest]'), nestWrap = root.querySelector('[data-gd-nest-wrap]');
  var state = null, sel = { r: 0, c: 0, kid: null }, anchor = null, rev = 0, input = null;
  var hub = new window.Drishti.elements.designer.DragHub();          // a cell dragged onto another (drishti-designer)

  function el(tag, attrs, kids) {
    var e = document.createElement(tag);
    Object.keys(attrs || {}).forEach(function (k) {
      if (k === 'text') { e.textContent = attrs[k]; } else if (attrs[k] != null && attrs[k] !== false) { e.setAttribute(k, attrs[k] === true ? '' : attrs[k]); }
    });
    (kids || []).forEach(function (c) { if (c) { e.appendChild(typeof c === 'string' ? document.createTextNode(c) : c); } });
    return e;
  }
  function api(method, url, body) {
    return fetch(drishti_url(url), { method: method, credentials: 'same-origin', headers: body ? { 'Content-Type': 'application/json' } : {}, body: body ? JSON.stringify(body) : undefined })
      .then(function (r) { return r.json().catch(function () { return {}; }).then(function (j) { if (!r.ok) { var e = new Error(j.detail || 'Something went wrong'); e.body = j; throw e; } return j; }); });
  }
  function say(t, ok) { msg.textContent = t || ''; msg.className = 'dz-msg' + (ok ? ' dz-ok' : ''); }
  function letters(c) { return (c >= 26 ? String.fromCharCode(64 + Math.floor(c / 26)) : '') + String.fromCharCode(65 + (c % 26)); }
  function ref(r, c) { return letters(c) + (r + 1); }

  /* ---- the cells --------------------------------------------------------------------------------------------------------------- */
  function cells() {
    var out = state.grid.cells.slice();
    if (state.grid.mode === 'flow') {                                       // a row past the end: type a formula to add a panel
      var r = out.length;
      out.push({ ref: ref(r, 0), range: ref(r, 0), r: r, c: 0, rs: 1, cs: 1, area: '', panels: [], formulas: [], formula: '', kept: [], ids: [], titles: [], grid: [], children: [], kids: [] });
    }
    return out;
  }
  function rows() { return state.grid.rows + (state.grid.mode === 'flow' ? 1 : 0); }
  function cellAt(r, c) {
    return cells().filter(function (x) { return x.r <= r && r < x.r + x.rs && x.c <= c && c < x.c + x.cs; })[0];
  }
  function current() {
    var x = cellAt(sel.r, sel.c);
    var k = sel.kid && (x.kids || []).filter(function (q) { return q.ref === sel.kid; })[0];
    return k ? Object.assign({ range: k.ref, r: x.r, c: x.c, rs: x.rs, cs: x.cs, panels: [], kid: true }, k) : x;
  }
  function cellOf() { return cellAt(sel.r, sel.c); }
  function range() {
    if (!anchor) { var x = cellOf(); return { r0: x.r, c0: x.c, r1: x.r + x.rs - 1, c1: x.c + x.cs - 1 }; }
    return { r0: Math.min(anchor.r, sel.r), c0: Math.min(anchor.c, sel.c), r1: Math.max(anchor.r, sel.r), c1: Math.max(anchor.c, sel.c) };
  }

  function draw() {
    var g = state.grid, n = rows();
    sheet.innerHTML = '';
    sheet.style.gridTemplateColumns = '2.6rem ' + g.widths.map(function (w) { return 'minmax(8.5rem, ' + w + 'fr)'; }).join(' ');
    sheet.style.gridTemplateRows = '1.9rem repeat(' + n + ', minmax(5.2rem, auto))';
    sheet.appendChild(el('div', { 'class': 'gd-corner', 'aria-hidden': 'true' }));
    for (var c = 0; c < g.cols; c++) {
      var w = g.mode === 'areas' ? el('button', { type: 'button', 'class': 'gd-w', 'data-gd-width': String(c), title: 'Type this column\'s width, in twelfths of the screen',
        'aria-label': 'Column ' + letters(c) + ' is ' + g.widths[c] + ' of 12 units wide: type a width', text: g.widths[c] + '/12' }) : null;
      var h = el('div', { 'class': 'gd-colh', role: 'columnheader', 'data-gd-col': String(c) }, [letters(c), w ? ' · ' : '', w]);
      if (w) { w.addEventListener('click', typeWidth.bind(null, c)); }
      if (g.mode === 'areas' && c < g.cols - 1) {
        var edge = el('span', { 'class': 'rz-edge', 'data-gd-edge': String(c),
          'aria-label': 'Between columns ' + letters(c) + ' and ' + letters(c + 1) + ': drag, or Left and Right; Home or a double-click: equal' });
        window.Drishti.resize.handle(edge, edgeHandle(c));
        h.appendChild(edge);
      }
      h.style.gridColumn = String(c + 2); h.style.gridRow = '1';
      sheet.appendChild(h);
    }
    for (var r = 0; r < n; r++) {
      var rh = el('div', { 'class': 'gd-rowh', role: 'rowheader', text: String(r + 1) });
      rh.style.gridColumn = '1'; rh.style.gridRow = String(r + 2);
      sheet.appendChild(rh);
    }
    var rg = range();
    cells().forEach(function (x) {
      var picked = x.r <= sel.r && sel.r < x.r + x.rs && x.c <= sel.c && sel.c < x.c + x.cs;
      var inRange = anchor && x.r >= rg.r0 && x.r + x.rs - 1 <= rg.r1 && x.c >= rg.c0 && x.c + x.cs - 1 <= rg.c1;
      var body = [el('span', { 'class': 'gd-ref', text: x.range })];
      if (!x.panels.length) { body.push(el('span', { 'class': 'gd-empty', text: g.mode === 'flow' ? 'type a formula to add a panel' : 'empty' })); }
      x.panels.forEach(function (p, k) {
        body.push(el('strong', { 'class': 'gd-title', text: x.titles[k] }));
        body.push(el('code', { 'class': 'gd-f', text: x.formulas[k] }));
        var notes = [];
        var keeps = (x.kept[k] || []).filter(function (n) { return n !== 'children' || !(x.kids || []).some(function (kd) { return kd.parent === p && kd.level === 1; }); });   // its children show below, as cells
        if (keeps.length) { notes.push('keeps ' + keeps.join(', ')); }
        Object.keys(x.grid[k] || {}).forEach(function (key) { notes.push(key + ' ' + x.grid[k][key]); });
        if (notes.length) { body.push(el('span', { 'class': 'gd-notes', text: notes.join(' · ') })); }
      });
      (x.kids || []).forEach(function (kd) {                                  // a panel a click opens: a cell of its own, under its parent
        var on = sel.kid === kd.ref && x.r <= sel.r && sel.r < x.r + x.rs && x.c <= sel.c && sel.c < x.c + x.cs;
        var kid = el('div', { 'class': 'gd-kid' + (kd.level > 1 ? ' gd-kid2' : '') + (on ? ' gd-sel' : ''), role: 'gridcell', tabindex: on ? '0' : '-1', 'aria-selected': on ? 'true' : 'false',
          'data-gd-cell': kd.ref, 'data-gd-kid': kd.ref, 'aria-label': kd.ref + ', opens from ' + kd.from + (kd.place ? ' (' + kd.place + ')' : '') }, [
          el('span', { 'class': 'gd-ref', text: '↳ ' + kd.ref }), el('strong', { 'class': 'gd-title', text: kd.title }), el('code', { 'class': 'gd-f', text: kd.formula }),
          (kd.kept || []).length ? el('span', { 'class': 'gd-notes', text: 'keeps ' + kd.kept.join(', ') }) : null]);
        kid.addEventListener('click', function (e) { e.stopPropagation(); anchor = null; sel = { r: x.r, c: x.c, kid: kd.ref }; select(true); });
        kid.addEventListener('dblclick', function (e) { e.stopPropagation(); edit(); });
        body.push(kid);
      });
      var cell = el('div', { 'class': 'gd-cell' + (picked ? ' gd-sel' : '') + (inRange ? ' gd-in' : '') + (x.panels.length ? '' : ' gd-blank'), role: 'gridcell',
        tabindex: picked ? '0' : '-1', 'aria-selected': picked || inRange ? 'true' : 'false', 'data-gd-cell': x.ref, 'data-gd-range': x.range }, body);
      cell.style.gridRow = (x.r + 2) + ' / span ' + x.rs; cell.style.gridColumn = (x.c + 2) + ' / span ' + x.cs;
      cell.addEventListener('click', function (e) {
        if (e.shiftKey && state.grid.mode === 'areas') { if (!anchor) { anchor = { r: sel.r, c: sel.c }; } } else { anchor = null; }
        sel = { r: x.r, c: x.c, kid: null }; select(true);
      });
      cell.addEventListener('dblclick', function () { edit(); });
      if (x.panels.length) { hub.draggable(cell, { payload: function () { return { ref: x.ref }; }, label: function () { return x.range; } }); }   // drishti-designer's one drag
      hub.target({ el: cell, accepts: function (d) { return !!d.ref; }, over: function () { cell.classList.add('gd-over'); }, leave: function () { cell.classList.remove('gd-over'); },
        drop: function (px, py, d) { cell.classList.remove('gd-over'); if (d.ref !== x.ref) { sel = { r: x.r, c: x.c, kid: null }; step({ op: 'move', from: d.ref, to: x.ref }); } } });
      sheet.appendChild(cell);
    });
    sutra.textContent = state.yaml || '';
    var flow = g.mode === 'flow';
    root.querySelectorAll('[data-gd-merge], [data-gd-split], [data-gd-insert], [data-gd-delete]').forEach(function (b) { b.hidden = flow; });
    root.querySelector('[data-gd-make]').hidden = !flow;
    root.setAttribute('data-gd-mode', g.mode);
    root.setAttribute('data-gd-rev', String(++rev));
  }

  function select(focus) {
    var x = current(), rg = range();
    sheet.querySelectorAll('.gd-cell, .gd-kid').forEach(function (n) {
      var on = n.getAttribute('data-gd-cell') === x.ref;
      var a = anchor && (function () { var c = cells().filter(function (q) { return q.ref === n.getAttribute('data-gd-cell'); })[0];
        return c && c.r >= rg.r0 && c.r + c.rs - 1 <= rg.r1 && c.c >= rg.c0 && c.c + c.cs - 1 <= rg.c1; })();
      n.classList.toggle('gd-sel', on); n.classList.toggle('gd-in', !!a);
      n.setAttribute('aria-selected', on || a ? 'true' : 'false'); n.setAttribute('tabindex', on ? '0' : '-1');
      if (on && focus) { n.focus(); }
    });
    nameBox.textContent = anchor ? ref(rg.r0, rg.c0) + ':' + ref(rg.r1, rg.c1) : x.range;
    input.setValue(x.formula || '');
    hideError();
    var tables = state.suggest.panels.filter(function (p) { return p.table && x.panels.indexOf(p.index) < 0; });
    nestWrap.hidden = !(!x.kid && x.panels.length === 1 && tables.length);
    nest.component.setOptions([{ value: '', label: '— (its own cell)' }].concat(tables.map(function (p) { return { value: p.id, label: (p.cell || p.id) + ' · ' + p.title }; })), '');
  }

  function edit() { var ls = input.getValue().split('\n'); input.goTo(ls.length, ls[ls.length - 1].length); }

  /* ---- column widths: 12 units across, a header's edge dragged (or Left and Right on it), or a width typed on the header ---------- */
  function units() { return state.grid.widths.map(function (w) { return Math.max(1, Math.round(Number(w))); }); }
  function balanced(ws, c, to) {                                          /* column c to `to` units, its neighbour giving or taking */
    var out = ws.slice(), n = c < out.length - 1 ? c + 1 : c - 1;
    to = Math.round(to);
    if (n < 0 || to < 1) { return null; }
    out[n] += out[c] - to; out[c] = to;
    var sum = out.reduce(function (a, b) { return a + b; }, 0);
    out[n] += 12 - sum;                                                    // the share of 12 kept whole
    return out[n] >= 1 ? out : null;
  }
  function shown(ws) {
    sheet.style.gridTemplateColumns = '2.6rem ' + ws.map(function (w) { return 'minmax(8.5rem, ' + w + 'fr)'; }).join(' ');
    sheet.querySelectorAll('[data-gd-width]').forEach(function (b) { b.textContent = ws[Number(b.getAttribute('data-gd-width'))] + '/12'; });
  }
  function keep(ws) {
    if (!ws || ws.join() === state.grid.widths.join()) { shown(state.grid.widths); return; }
    step({ op: 'widths', widths: ws });
  }
  function edgeHandle(c) {                                               /* the shared resize handle (drishti-core) on a header's edge */
    return {
      axis: 'x',
      start: function () {
        root.setAttribute('data-gd-dragging', '');
        var ws = units();
        return { ws: ws, now: ws, per: sheet.querySelector('[data-gd-col="' + c + '"]').getBoundingClientRect().width / ws[c] };
      },
      move: function (x, dx) { x.now = balanced(x.ws, c, x.ws[c] + Math.round(dx / Math.max(x.per, 8))) || x.now; shown(x.now); },
      end: function (x) { root.removeAttribute('data-gd-dragging'); keep(x.now); },
      key: function (d) { d = d > 0 ? 1 : -1; var ws = balanced(units(), c, units()[c] + d); if (!ws) { say('A column is at least 1 unit wide'); return; } refocus(c, ws); },
      reset: function () { var ws = units(), n = c + 1, sum = ws[c] + ws[n]; ws[c] = Math.ceil(sum / 2); ws[n] = sum - ws[c]; refocus(c, ws); },
      value: function () { return { now: units()[c], min: 1, max: 11 }; }
    };
  }
  function refocus(c, ws) {
    step({ op: 'widths', widths: ws }).then(function () { var n = sheet.querySelector('[data-gd-edge="' + c + '"]'); if (n) { n.focus(); } });
  }
  function typeWidth(c) {
    var b = sheet.querySelector('[data-gd-width="' + c + '"]'), box = el('input', { type: 'number', min: '1', max: '11', step: '1', 'class': 'gd-w-in',
      'data-gd-width-in': String(c), 'aria-label': 'Width of column ' + letters(c) + ', in twelfths', value: String(units()[c]) });
    b.replaceWith(box); box.focus(); box.select();
    var done = false;
    function finish(ok) {
      if (done) { return; }
      done = true;
      var ws = ok ? balanced(units(), c, Number(box.value)) : null;
      if (ok && !ws) { say('A column is 1 to ' + (12 - (state.grid.cols - 1)) + ' units wide here: its neighbour keeps at least 1'); }
      box.replaceWith(b);
      if (ws) { keep(ws); } else { b.focus(); }
    }
    box.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') { e.preventDefault(); finish(true); } else if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); finish(false); }
    });
    box.addEventListener('blur', function () { finish(true); });
  }

  /* ---- steps -------------------------------------------------------------------------------------------------------------------- */
  function step(body) {
    body.kind = kind; body.id = id;
    say('Saving…', true);
    return api('POST', drishti_url('/designer/grid/op/') + encodeURIComponent(draft), body)
      .then(function () { return Promise.all([load(), redraw()]); })
      .then(function () { say('Saved', true); return true; })
      .catch(function (e) {
        say('');
        showError(body.op === 'formula' ? body.text : '', e.body && e.body.start != null ? e.body : null, e.message);
        return false;
      });
  }
  function showError(text, at, why) {
    var bad = root.querySelector('[data-gd-bad]');
    bad.innerHTML = '';
    if (at && text) {
      bad.appendChild(document.createTextNode(text.slice(0, at.start)));
      bad.appendChild(el('mark', { 'class': 'gd-red', 'data-gd-red': '', text: text.slice(at.start, at.end) || ' ' }));
      bad.appendChild(document.createTextNode(text.slice(at.end)));
    }
    bad.hidden = !(at && text);
    root.querySelector('[data-gd-why]').textContent = why;
    errBox.hidden = false;
    input.setInvalid(true);
  }
  function hideError() { errBox.hidden = true; input.setInvalid(false); }

  /* the preview, drawn again in place: the new page's grid swapped into the frame (its scripts set it up), else a reload */
  function redraw() {
    var w = frame.contentWindow, d = frame.contentDocument;
    var url = window.Drishti.pagePath(kind, id) + '?design=' + encodeURIComponent(draft) + '&embed=1';
    return fetch(drishti_url(url), { credentials: 'same-origin', cache: 'no-store', headers: { Accept: 'text/html' } }).then(function (r) { return r.text(); }).then(function (html) {
      var fresh = new DOMParser().parseFromString(html, 'text/html').querySelector('[data-view] .vgrid'), old = d && d.querySelector('[data-view] .vgrid');
      var needsGrid = fresh && fresh.hasAttribute('data-sgrid') && !(w && (w.Drishti || {}).screenGrid);
      var needsWire = fresh && fresh.querySelector('section.pnl[data-wire]') && !(w && (w.Drishti || {}).wire);
      if (!fresh || !old || needsGrid || needsWire) { frame.setAttribute('src', drishti_url(url)); return; }
      var next = fresh.ownerDocument === d ? fresh : d.importNode(fresh, true);
      old.replaceWith(next);
      if ((w.Drishti || {}).screenGrid && next.hasAttribute('data-sgrid')) { (w.Drishti || {}).screenGrid.init(next); }
      if ((w.Drishti || {}).view && (w.Drishti || {}).view.enhance) { (w.Drishti || {}).view.enhance(next); }
      frame.setAttribute('data-gd-rev', String(rev));
    });
  }

  function load() {
    return api('GET', drishti_url('/designer/grid/state/') + encodeURIComponent(draft)).then(function (s) {
      state = s;
      if (sel.r >= rows()) { sel.r = rows() - 1; }
      if (sel.c >= s.grid.cols) { sel.c = s.grid.cols - 1; }
      if (sel.kid && !(cellAt(sel.r, sel.c).kids || []).some(function (k) { return k.ref === sel.kid; })) { sel.kid = null; }
      draw(); select(false);
    });
  }

  /* ---- the formula bar: drishti-inputs' CodeEditor, its completion offering the panels' events, fragments, kinds and parameters --- */
  function context(c) {                                                  /* the word at the cursor and where it sits in its line */
    var v = c.line, at = c.ch, start = at;
    while (start > 0 && /[\w@.\-\/$]/.test(v[start - 1])) { start--; }
    var before = v.slice(0, start).replace(/^\s*[A-Z]{1,2}\d{1,3}(?:[a-z]\d{0,2})?\s*=\s*/, '').replace(/^\s*=/, '');
    var head = (v.match(/^\s*(?:[A-Z]{1,2}\d{1,3}(?:[a-z]\d{0,2})?\s*=\s*)?=?\s*([\w@\/-]+)\(/) || [])[1] || '';
    return { word: v.slice(start, at), start: start, end: at, first: !before.trim(), after: (before.match(/[(,;]\s*$/) || [''])[0], head: head };
  }
  function suggest(c) {                                                  /* @ events anywhere, fragments and kinds first in a line, parameters after ( */
    if (!state) { return []; }
    var cx = context(c), w = cx.word.toLowerCase(), out = [];
    if (cx.word.charAt(0) === '@') {
      var events = function (at, title, emits, what) {
        (emits || []).forEach(function (ev) {
          (ev.fields.length ? ev.fields : ['']).forEach(function (f) {
            out.push({ name: '@' + at + '.' + ev.name + (f ? '.' + f : ''), description: title + ': ' + what + ' (' + ev.name + ')' });
          });
        });
      };
      var kids = state.suggest.kids || [], mine = sel.kid && kids.filter(function (k) { return k.ref === sel.kid; })[0];
      if (mine) { events('parent', mine.up, mine.parent, 'what the parent emitted'); }       /* inside a child cell: its parent first */
      state.suggest.panels.forEach(function (p) { events(p.cell || p.id, p.title, p.emits, 'a click on a row'); });
      kids.forEach(function (k) { events(k.ref, k.title + ' (opens from ' + k.up + ')', k.emits, 'a click on a row'); });
      if (!mine) { out.push({ name: '@parent.', description: 'what the parent panel emitted (a panel a click opens)' }); }
    } else if (cx.first) {
      state.suggest.fragments.forEach(function (f) { out.push({ name: f.ref, insert: f.ref + '(', description: f.summary }); });
      state.suggest.kinds.forEach(function (k) { out.push({ name: k, insert: k + '(', description: 'a panel of kind ' + k }); });
    } else if (cx.after && cx.head) {
      var frag = state.suggest.fragments.filter(function (f) { return f.ref === cx.head || f.ref.split('@')[0].split('/').pop() === cx.head; })[0];
      ((frag && frag.params) || ['id', 'title', 'rows', 'source', 'when']).forEach(function (p) { out.push({ name: p, insert: p + ': ', description: 'a parameter' }); });
    }
    if (!cx.word && !cx.after && !cx.first) { return []; }
    return out.filter(function (o) { return !w || o.name.toLowerCase().indexOf(w) >= 0; }).slice(0, 8)
      .map(function (o) { return Object.assign(o, { insert: o.insert || o.name, kind: 'field', from: cx.start, to: cx.end }); });
  }
  function keepFormula() {                                               /* Enter: the server reads the formula, the cell keeps it */
    var x = current(), text = input.getValue();
    if (text === (x.formula || '')) { select(true); return; }
    step({ op: 'formula', cell: x.ref, text: text }).then(function (ok) { if (ok) { select(true); } });
  }
  input = new window.Drishti.elements.inputs_code.CodeEditor(bar, { mode: 'rachana', lineNumbers: false, lineWrapping: true, height: 'auto', minHeight: 60, maxHeight: 190,
    label: "The cell's formula: Enter keeps it, Shift+Enter a new line (another panel in the cell), Esc goes back", tabLeaves: true,
    complete: suggest, completeAfter: function (before) { return /[(,;]\s*$/.test(before); },
    keys: { Enter: keepFormula, 'Shift-Enter': function () { input.insert('\n'); }, Esc: function () { select(true); } } });   /* Esc: back to the cell, the formula as it was */

  /* ---- the keyboard on the sheet --------------------------------------------------------------------------------------------------- */
  sheet.addEventListener('keydown', function (e) {
    var moves = { ArrowUp: [-1, 0], ArrowDown: [1, 0], ArrowLeft: [0, -1], ArrowRight: [0, 1] }, d = moves[e.key];
    if (d && !e.shiftKey && d[1] === 0) {                                  // down into the panels a click opens, and back up
      var cell = cellOf(), kids = cell.kids || [], at = sel.kid ? kids.map(function (k) { return k.ref; }).indexOf(sel.kid) : -1;
      var to = at + d[0];
      if (kids.length && (to >= 0 && to < kids.length || (at >= 0 && to === -1))) {
        e.preventDefault(); anchor = null;
        sel.kid = to >= 0 ? kids[to].ref : null;
        select(true);
        return;
      }
    }
    if (d) {
      e.preventDefault();
      sel.kid = null;
      var x = cellOf();
      if (e.shiftKey && state.grid.mode === 'areas') { if (!anchor) { anchor = { r: sel.r, c: sel.c }; } } else { anchor = null; }
      var r = d[0] > 0 ? x.r + x.rs : d[0] < 0 ? x.r - 1 : sel.r, c = d[1] > 0 ? x.c + x.cs : d[1] < 0 ? x.c - 1 : sel.c;
      if (e.shiftKey) { r = sel.r + d[0]; c = sel.c + d[1]; }
      if (r >= 0 && r < rows() && c >= 0 && c < state.grid.cols) { sel = { r: r, c: c }; }
      select(true);
    } else if (e.key === 'Enter' || e.key === 'F2') {
      e.preventDefault(); edit();
    } else if (e.key === 'Escape') {
      anchor = null; select(true);
    }
  });

  /* ---- the tools ---------------------------------------------------------------------------------------------------------------------- */
  root.querySelector('[data-gd-merge]').addEventListener('click', function () {
    var rg = range();
    if (!anchor) { say('Pick a range first: Shift+click or Shift+arrows'); return; }
    anchor = null;
    step({ op: 'merge', from: ref(rg.r0, rg.c0), to: ref(rg.r1, rg.c1) });
  });
  root.querySelector('[data-gd-split]').addEventListener('click', function () { step({ op: 'split', cell: cellOf().ref }); });
  root.querySelectorAll('[data-gd-insert]').forEach(function (b) {
    b.addEventListener('click', function () {
      var x = cellOf(), how = b.getAttribute('data-gd-insert');
      var at = { 'row-above': x.r, 'row-below': x.r + x.rs, 'col-left': x.c, 'col-right': x.c + x.cs }[how];
      step({ op: 'insert', axis: how.indexOf('row') === 0 ? 'row' : 'col', at: at });
    });
  });
  root.querySelectorAll('[data-gd-delete]').forEach(function (b) {
    b.addEventListener('click', function () { var axis = b.getAttribute('data-gd-delete'); step({ op: 'delete', axis: axis, at: axis === 'row' ? sel.r : sel.c }); });
  });
  root.querySelector('[data-gd-make]').addEventListener('click', function () { step({ op: 'make-grid' }); });
  nest.addEventListener('drishti:change', function () {                  // drishti-inputs' Select (<drishti-select>)
    var x = current();
    if (nest.value) { step({ op: 'nest', index: x.panels[0], under: nest.value, place: 'detail-below' }); }
  });
  var yamlBtn = root.querySelector('[data-gd-yaml]');
  yamlBtn.addEventListener('click', function () { sutra.hidden = !sutra.hidden; yamlBtn.setAttribute('aria-expanded', String(!sutra.hidden)); yamlBtn.textContent = sutra.hidden ? 'Show the Sutra' : 'Hide the Sutra'; });
  root.querySelector('[data-gd-cancel]').addEventListener('click', function () {
    api('POST', drishti_url('/designer/cancel/') + encodeURIComponent(draft)).finally(function () { location.href = window.Drishti.entityHref(kind, id) || window.Drishti.pagePath(kind, id); });
  });
  root.querySelector('[data-gd-done]').addEventListener('click', function () {
    say('Keeping your page…', true);
    api('POST', drishti_url('/designer/done/') + encodeURIComponent(draft), { kind: kind }).then(function () { location.href = window.Drishti.entityHref(kind, id) || window.Drishti.pagePath(kind, id); })
      .catch(function (e) { say(e.message); });
  });
  load().catch(function (e) { say(e.message); });
})();

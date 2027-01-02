/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY.
 *
 * This file is the proprietary property of Ashutosh Sinha.
 * Copying, use, modification or distribution of this file, via any medium,
 * is not permitted except with the express prior written permission of the
 * copyright holder.
 *
 * See the LICENSE file in the root of this repository.
 */
/* drishti-grid-chrome, the extras (grid parity E35): status items under the grid, the host's own items in the column and cell menus (with submenus), an
   overlay over the rows (loading, an error, the host's own), tooltips of cells and headings, and notes on cells (a corner mark, the note as the tooltip,
   "Add or edit a note" in the cell menu). Nothing here computes a figure: a panel's words are the host's or the model's counts. */
import { buttonEl, tg } from '../../drishti-kernel/src/drishti_index.js';

/** @private the text of a built-in status item */
export function panelText(key, m) {
  if (key === 'rows') { const n = m.rowCount(); return n + (n === 1 ? ' row' : ' rows'); }
  if (key === 'selected') { const n = m.selection.selectedIds().length; return n ? n + ' selected' : ''; }
  if (key === 'filtered') {
    const rm = m.rowModel, shown = rm.filteredCount ? rm.filteredCount() : m.rowCount(), all = Array.isArray(rm.rows) ? rm.rows.length : shown;
    return shown === all ? '' : shown + ' of ' + all + ' rows';
  }
  return '';
}

/**
 * The words of a column's tooltip for a cell, or null.
 * @param {Object} col a normalized column
 * @param {*} value
 * @param {Object} row
 * @returns {?string}
 */
export function tooltipFor(col, value, row) {
  let t = null;
  try {
    if (typeof col.tooltip === 'function') { t = col.tooltip(value, row); }
    else if (typeof col.tooltip === 'string') { t = col.tooltip; }
    else if (col.tooltipField && row) { t = row[col.tooltipField]; }
  } catch (e) { t = null; }
  return t === null || t === undefined || t === '' ? null : String(t);
}

/**
 * The notes of a grid: a map of `rowId` to `{colId: text}`; empty text takes a note away.
 * @param {Object<string, Object<string, string>>} [start]
 * @returns {{get: function(string, string): ?string, set: function(string, string, ?string): void, all: function(): Object, load: function(Object): void}}
 */
export function notesStore(start) {
  let data = {};
  const load = (o) => { data = {}; Object.keys(o || {}).forEach((r) => Object.keys(o[r] || {}).forEach((c) => { if (o[r][c]) { (data[r] = data[r] || {})[c] = String(o[r][c]); } })); };
  load(start);
  return {
    get: (r, c) => (data[r] && data[r][c]) || null,
    set: (r, c, t) => { if (!t) { if (data[r]) { delete data[r][c]; if (!Object.keys(data[r]).length) { delete data[r]; } } } else { (data[r] = data[r] || {})[c] = String(t); } },
    all: () => JSON.parse(JSON.stringify(data)),
    load: load
  };
}

/** @private item ids for the host's items: host:<n>, each with the function that runs it */
function hostItems(list, ctx, runs, kind) {
  return (list || []).filter((it) => {
    if (!it || it.sep || it.visible === undefined) { return true; }
    try { return typeof it.visible === 'function' ? !!it.visible(ctx) : !!it.visible; } catch (e) { return false; }
  }).map((it) => {
    if (!it || it.sep) { return { sep: true }; }
    const id = 'host:' + (runs.size + 1);
    let disabled = false;
    try { disabled = typeof it.disabled === 'function' ? !!it.disabled(ctx) : !!it.disabled; } catch (e) { disabled = true; }
    const out = { id: id, label: String(it.label || it.id || ''), icon: it.icon, key: it.key, disabled: disabled, why: disabled && it.why ? it.why : null };
    if (Array.isArray(it.items)) { out.items = hostItems(it.items, ctx, runs, kind); } else { runs.set(id, () => { if (typeof it.run === 'function') { it.run(ctx); } }); }
    return out;
  });
}

/**
 * Puts the status items, the host's menu items, the overlay, the tooltips and the notes on a grid.
 * @param {Object} view the Grid
 * @returns {{setOverlay: function((?string), Object=): void, setNote: function(string, string, ?string): void, getNotes: function(): Object, panels: ?Element}}
 */
export function attach(view) {
  const m = view.model, doc = view.doc, win = doc.defaultView, o = view.o, sc = view.body.scroller;
  let panels = null, overlay = null, tip = null, tipTimer = 0, runs = new Map();
  const notes = notesStore(o.cellNotes && typeof o.cellNotes === 'object' ? o.cellNotes : null);

  // ---- status items
  const specs = (o.statusItems || []).map((p) => (typeof p === 'string' ? { id: p, key: p } : p)).filter((p) => p && (p.key || typeof p.text === 'function'));
  const drawPanels = () => {
    if (!panels) { return; }
    panels.textContent = '';
    specs.forEach((p) => {
      let text = '';
      try { text = p.key ? panelText(p.key, m) : String(p.text({ view: view, model: m }) || ''); } catch (e) { text = ''; }
      const s = doc.createElement('span'); s.className = 'dg-spanel' + (p.align === 'right' ? ' dg-spanel-right' : ''); s.setAttribute('data-panel', p.id || p.key); s.textContent = text; s.hidden = !text;
      panels.appendChild(s);
    });
  };
  let later = 0;
  const soon = () => { if (!later) { later = win.setTimeout(() => { later = 0; drawPanels(); }, 30); } };
  if (specs.length) { m.on('changed', soon); m.on('filterChanged', soon); }

  // ---- the overlay over the rows
  const setOverlay = (kind, oo) => {
    oo = oo || {};
    if (overlay) { overlay.remove(); overlay = null; }
    view.regions.center.classList.toggle('dg-overlaid', !!kind);
    if (!kind) { return; }
    overlay = doc.createElement('div');
    overlay.className = 'dg-overlay dg-overlay-' + kind;
    overlay.setAttribute('role', kind === 'error' ? 'alert' : 'status');
    if (kind === 'loading') { const sp = doc.createElement('span'); sp.className = 'dg-spinner'; sp.setAttribute('aria-hidden', 'true'); overlay.appendChild(sp); }
    const t = doc.createElement('span'); t.className = 'dg-overlay-text'; t.textContent = oo.text || (kind === 'loading' ? 'Loading' : kind === 'error' ? 'Something went wrong' : '');
    overlay.appendChild(t);
    if (kind === 'custom' && typeof oo.render === 'function') { oo.render(overlay); }
    view.regions.center.appendChild(overlay);
  };

  // ---- tooltips (one element, shown after a short rest on a cell or heading)
  const showTip = (text, at) => {
    if (!tip) { tip = doc.createElement('div'); tip.className = 'dg-celltip'; tip.setAttribute('role', 'tooltip'); tip.id = view.uid + '-celltip'; doc.body.appendChild(tip); }
    tip.textContent = text; tip.hidden = false;
    const r = at.getBoundingClientRect();
    tip.style.setProperty('left', Math.round(Math.min(r.left, win.innerWidth - 260)) + 'px'); tip.style.setProperty('top', Math.round(r.bottom + 4) + 'px');
    at.setAttribute('aria-describedby', tip.id);
  };
  const hideTip = () => { win.clearTimeout(tipTimer); if (tip) { tip.hidden = true; } };
  const wordsAt = (el) => {
    const cell = el.closest ? el.closest('.dg-cell, .dg-hcell') : null;
    if (!cell || cell.dataset.c === undefined || !sc.contains(cell)) { return null; }
    const col = m.shownColumns()[+cell.dataset.c];
    if (!col) { return null; }
    if (cell.classList.contains('dg-hcell')) { return cell.classList.contains('dg-leaf') && col.headerTooltip ? { cell: cell, text: col.headerTooltip } : null; }
    if (cell.dataset.r === undefined) { return null; }
    const id = m.idAt(+cell.dataset.r), note = o.cellNotes && id !== null ? notes.get(String(id), col.id) : null;
    const x = m.rowAt(+cell.dataset.r), row = x && x.kind === 'leaf' ? x.row : null, value = row ? m.cellValue(+cell.dataset.r, +cell.dataset.c) : undefined;
    const t = tooltipFor(col, value, row);
    const text = [t, note ? '📝 ' + note : null].filter(Boolean).join('\n');
    return text ? { cell: cell, text: text } : null;
  };
  sc.addEventListener('mouseover', (e) => {
    const w = wordsAt(e.target);
    hideTip();
    if (w) { tipTimer = win.setTimeout(() => showTip(w.text, w.cell), 350); }
  });
  sc.addEventListener('mouseleave', hideTip);
  sc.addEventListener('keydown', (e) => { if (e.key === 'Escape') { hideTip(); } });
  sc.addEventListener('focusin', (e) => { const w = wordsAt(e.target); if (w) { showTip(w.text, w.cell); } });
  sc.addEventListener('focusout', hideTip);

  // ---- notes
  const markNotes = () => {
    if (!o.cellNotes) { return; }
    const cols = m.shownColumns();
    sc.querySelectorAll('.dg-cell[data-r][data-c]').forEach((c) => {
      const col = cols[+c.dataset.c], id = m.idAt(+c.dataset.r);
      c.classList.toggle('dg-has-note', !!(col && id !== null && notes.get(String(id), col.id)));
    });
  };
  const setNote = (rowId, colId, text) => {
    notes.set(String(rowId), colId, text);
    markNotes();
    view.say(text ? 'Note saved' : 'Note removed');
  };

  // ---- pin a row from the menu (pinRows): the row's data is copied to pinnedTopRows or pinnedBottomRows; a pinned row's context menu unpins it
  const pinned = (where) => (where === 'bottom' ? o.pinnedBottomRows : o.pinnedTopRows) || [];
  const pinRow = (rowId, where) => {
    const id = String(rowId), idOfRow = (r) => String(m.rowModel.getRowId(r, -1));
    o.pinnedTopRows = pinned('top').filter((r) => idOfRow(r) !== id); o.pinnedBottomRows = pinned('bottom').filter((r) => idOfRow(r) !== id);
    if (where === 'top' || where === 'bottom') {
      const i = m.rowModel.idIndex ? m.rowModel.idIndex.get(id) : undefined, row = i === undefined ? null : m.rowModel.rows[i];
      if (!row) { return false; }
      const key = where === 'top' ? 'pinnedTopRows' : 'pinnedBottomRows';
      o[key] = o[key].concat([Object.assign({}, row)]);
    }
    view.body.invalidate(); view.body.schedule();
    view.say(where === 'top' ? 'Row pinned to the top' : where === 'bottom' ? 'Row pinned to the bottom' : 'Row unpinned');
    return true;
  };
  view.pinRow = pinRow;
  if (o.pinRows) {
    sc.addEventListener('contextmenu', (e) => {
      const row = e.target.closest ? e.target.closest('.dg-row.dg-pinned-top, .dg-row.dg-pinned-bottom') : null;
      if (!row || row.classList.contains('dg-grand')) { return; }
      const list = row.classList.contains('dg-pinned-top') ? pinned('top') : pinned('bottom'), data = list[+row.dataset.pinned];
      if (!data) { return; }
      e.preventDefault(); e.stopPropagation();
      const id = m.rowModel.getRowId(data, -1);
      view.menu.open([{ id: 'unpin', label: tg('Unpin the row'), icon: '⇲' }], { x: e.clientX, y: e.clientY, label: tg('Pinned row menu'), theme: view.host, run: () => pinRow(id, null) });
    }, true);
  }

  // ---- the host's menu items, and the note item
  const hook = (kind, ctx, items) => {
    runs = new Map();
    const mine = hostItems(o.menuItems && o.menuItems[kind], ctx, runs, kind);
    if (kind === 'cell' && o.cellNotes && ctx.rowId !== null && ctx.rowId !== undefined) {
      const have = notes.get(String(ctx.rowId), ctx.column);
      const id = 'host:note';
      mine.push({ id: id, label: have ? tg('Edit the note') : tg('Add a note'), icon: '📝' });
      runs.set(id, () => {
        view.menu.open([{ heading: tg('Note on {name}', { name: (m.columns.get(ctx.column) || {}).header }) }, { id: 'note', label: tg('Note'), input: { value: have || '', placeholder: tg('Write a note (empty removes it)') } }],
          { x: ctx.at.x, y: ctx.at.y, label: tg('Cell note'), theme: view.host, run: (x, text) => setNote(ctx.rowId, ctx.column, String(text || '').slice(0, 500)) });
      });
    }
    if (kind === 'cell' && o.pinRows && ctx.rowId !== null && ctx.rowId !== undefined && m.rowModel.idIndex && m.rowModel.idIndex.has(String(ctx.rowId))) {
      runs.set('host:pin-top', () => pinRow(ctx.rowId, 'top')); runs.set('host:pin-bottom', () => pinRow(ctx.rowId, 'bottom'));
      mine.push({ id: 'host:pin-top', label: tg('Pin the row to the top'), icon: '⇱' }, { id: 'host:pin-bottom', label: tg('Pin the row to the bottom'), icon: '⇲' });
    }
    if (mine.length) { items.push({ sep: true }); mine.forEach((x) => items.push(x)); }
  };
  view.menuHooks = (view.menuHooks || []).concat(hook);
  view.hostRun = (id) => { const f = runs.get(id); if (!f) { return false; } f(); return true; };
  view.paintHooks = (view.paintHooks || []).concat(markNotes);
  view.setOverlay = setOverlay;
  view.setNote = setNote;
  view.getNotes = () => notes.all();
  view.onShell((v, R) => {
    if (specs.length) {
      panels = doc.createElement('div'); panels.className = 'dg-statuspanels'; panels.setAttribute('aria-label', tg('Status items'));
      R.center.insertBefore(panels, R.status.nextSibling);
      drawPanels();
    }
    if (overlay) { R.center.appendChild(overlay); }
    R.center.classList.toggle('dg-overlaid', !!overlay);
  });
  if (o.overlay) { if (typeof o.overlay === 'string') { setOverlay(o.overlay); } else { setOverlay(o.overlay.kind || 'custom', o.overlay); } }
  markNotes();
  return { setOverlay: setOverlay, setNote: setNote, getNotes: view.getNotes, get panels() { return panels; } };
}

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
/* drishti-grid-headings, on a drawn grid: a heading is dragged (mouse or pen) to another place, into a pin zone at an edge (pin left, pin right) or onto
   the group well (a row group); Alt+Shift+Left/Right moves the focused cell's column, Alt+Shift+Home / End pins it left / right, Alt+Shift+Down unpins it.
   Locks and the words of a refusal come from drishti_plan.js; a refusal is said on the grid's own status line. A touch screen does not drag
   (its scroll is the page's): the column menu and the keys do the same work. */
import { buttonEl, tg, words } from '../../drishti-kernel/src/drishti_index.js';
import { planMove, applyPlan, stepTarget, canPick } from './drishti_plan.js';

/**
 * Marks the headings of the columns whose data-quality checks failed with a dot; its tooltip and accessible name are the server's words for the
 * column (`columnWords[col]`), else "Checks failed on this column". A summary without columns takes the dots away.
 * @param {Object} view the Grid (drishti-grid-view)
 * @param {?{columns: string[], columnWords: Object<string, string>}} quality the data-quality summary of the answer (marks.quality)
 * @returns {Object<string, string>} column id -> the words of its dot
 */
export function qualityDots(view, quality) {
  const q = quality || {}, cols = Array.isArray(q.columns) ? q.columns : [], said = q.columnWords && typeof q.columnWords === 'object' ? q.columnWords : {}, notes = {};
  cols.forEach((c) => { notes[c] = typeof said[c] === 'string' && said[c] ? said[c] : words('grid.quality.column', 'Checks failed on this column'); });
  view.headNotes = notes;
  view.refresh();
  return notes;
}

/** @private styles that must be set by script (no inline style in the markup): a fixed layer that never takes the pointer */
function layer(el, st) { Object.keys(st).forEach((k) => { el.style.setProperty(k, st[k]); }); }

/** @private the row groups now, outermost first */
export function groupsOf(m) {
  const rm = m.rowModel;
  return ((m.serverSide ? rm.rowGroupCols : rm.groupBy) || []).slice();
}

/**
 * Whether a column may be dropped on the group well, and if not, why in words.
 * @param {Object} m the grid model
 * @param {string} id
 * @returns {{ok: boolean, why: ?string}}
 */
export function canGroup(m, id) {
  const c = m.columns.get(id);
  if (!c) { return { ok: false, why: tg('no column {name}', { name: id }) }; }
  if (m.pivotMode) { return { ok: false, why: tg('A pivot groups by its Rows well') }; }
  if (c.restricted) { return { ok: false, why: tg('Cannot group by {name}: it is restricted for you', { name: c.header || c.id }) }; }
  if (!c.canGroup) { return { ok: false, why: (c.header || c.id) + ' cannot group rows' }; }
  if (groupsOf(m).indexOf(id) >= 0) { return { ok: false, why: tg('Rows are already grouped by {name}', { name: c.header || c.id }) }; }
  return { ok: true, why: null };
}

/**
 * The group well: a bar above the grid with a chip per row group (outermost first), each with a button that takes it off, and a hint while empty.
 * @param {Object} view the Grid
 * @returns {{el: Element, draw: function(): void, drop: function(string): boolean}}
 */
function groupWell(view) {
  const m = view.model, doc = view.doc;
  const el = doc.createElement('div');
  el.className = 'dg-groupwell';
  el.setAttribute('role', 'group');
  el.setAttribute('aria-label', tg('Row groups: drag a heading here to group the rows by it'));
  const draw = () => {
    el.textContent = '';
    const list = groupsOf(m);
    if (!list.length) { const t = doc.createElement('span'); t.className = 'dg-gw-hint'; t.textContent = tg('Drag a heading here to group the rows'); el.appendChild(t); return; }
    list.forEach((id, i) => {
      const c = m.columns.get(id), chip = doc.createElement('span');
      chip.className = 'drishti-chip dg-gw-chip';
      chip.setAttribute('data-col', id);
      const t = doc.createElement('span'); t.textContent = (i ? '› ' : '') + (c ? c.header : id);
      const b = buttonEl(doc, { cls: 'dg-gw-x', text: '×', attrs: { type: 'button', 'aria-label': tg('Stop grouping by {name}', { name: c ? c.header : id }) },
        on: { click: () => { m.setRowGroups(list.filter((x) => x !== id)); view.say('Rows no longer grouped by {name}', { name: c ? c.header : id }); } } });
      chip.append(t, b);
      el.appendChild(chip);
    });
  };
  const drop = (id) => {
    const ok = canGroup(m, id);
    if (!ok.ok) { view.say(ok.why); return false; }
    m.setRowGroups(groupsOf(m).concat(id));
    view.say('Rows grouped by {name}', { name: m.columns.get(id).header });
    return true;
  };
  draw();
  return { el: el, draw: draw, drop: drop };
}

/**
 * Puts the heading drag, the pin zones, the group well and the keys on a grid.
 * @param {Object} view the Grid (drishti-grid-view)
 * @returns {{well: ?Object, move: function(string, number): boolean, pin: function(string, ?string): boolean}}
 */
export function attach(view) {
  const m = view.model, doc = view.doc, win = doc.defaultView, head = view.body.head, sc = view.body.scroller;
  const say = (w, vars) => view.say(w, vars);
  let drag = null, well = null, zones = null, mark = null;

  const run = (id, target, zone, verb) => {
    const plan = planMove(m.columns.all(), id, target, zone);
    if (!plan.ok) { say(plan.why); return false; }
    if (!plan.changed) { return false; }
    const f = m.navigator.focus, fid = f && m.shownColumns()[f.col] ? m.shownColumns()[f.col].id : null;
    applyPlan(m.columns, id, plan);
    if (fid) { const i = m.shownColumns().findIndex((c) => c.id === fid); if (i >= 0) { m.navigator.setFocus(f.row, i); view.afterFocus(false); } }      // the focus stays on its column wherever it went
    const c = m.columns.get(id);
    if (verb) { say(verb); } else { say(plan.pin === 'left' ? 'Moved {name} (pinned left)' : plan.pin === 'right' ? 'Moved {name} (pinned right)' : 'Moved {name}', { name: c.header }); }
    return true;
  };

  const ensureLayers = () => {
    if (zones) { return; }
    const mk = (cls, text) => { const z = doc.createElement('div'); z.className = cls; z.setAttribute('aria-hidden', 'true'); z.textContent = text; layer(z, { position: 'fixed', display: 'none', 'pointer-events': 'none', 'z-index': '30' }); doc.body.appendChild(z); return z; };
    zones = { left: mk('dg-pinzone dg-pinzone-left', 'Pin left'), right: mk('dg-pinzone dg-pinzone-right', 'Pin right'), ghost: mk('dg-hghost', '') };
    mark = mk('dg-hdrop', '');
  };
  const hideLayers = () => { if (zones) { [zones.left, zones.right, zones.ghost, mark].forEach((z) => z.style.setProperty('display', 'none')); } doc.documentElement.classList.remove('dg-heading-dragging'); if (well) { well.el.classList.remove('dg-gw-over'); } };

  /** @private what is under the pointer: a heading (and which side), a pin zone, the group well, or nothing */
  const hit = (e) => {
    const sr = sc.getBoundingClientRect(), hr = head.getBoundingClientRect();
    const inHead = e.clientY >= sr.top && e.clientY <= sr.top + Math.max(hr.height, 24) + 8 && e.clientX >= sr.left && e.clientX <= sr.right;
    if (well) { const w = well.el.getBoundingClientRect(); if (e.clientY >= w.top && e.clientY <= w.bottom && e.clientX >= w.left && e.clientX <= w.right) { return { kind: 'well' }; } }
    if (!inHead) { return { kind: 'none' }; }
    if (e.clientX < sr.left + 36) { return { kind: 'zone', side: 'left' }; }
    if (e.clientX > sr.right - 36) { return { kind: 'zone', side: 'right' }; }
    const els = doc.elementsFromPoint(e.clientX, e.clientY), cell = els.map((x) => (x.closest ? x.closest('.dg-hcell.dg-leaf') : null)).find(Boolean);
    if (!cell) { return { kind: 'none' }; }
    const col = m.shownColumns()[+cell.dataset.c];
    if (!col) { return { kind: 'none' }; }
    const r = cell.getBoundingClientRect();
    return { kind: 'cell', col: col, after: e.clientX > r.left + r.width / 2, rect: r };
  };

  const feedback = (e) => {
    const t = hit(e), g = zones.ghost;
    g.style.setProperty('display', 'block'); g.style.setProperty('left', (e.clientX + 12) + 'px'); g.style.setProperty('top', (e.clientY + 12) + 'px');
    const sr = sc.getBoundingClientRect(), top = sr.top, h = Math.max(head.getBoundingClientRect().height, 24);
    ['left', 'right'].forEach((s) => {
      const z = zones[s];
      layer(z, { display: 'block', top: top + 'px', height: h + 'px', width: '36px', left: (s === 'left' ? sr.left : sr.right - 36) + 'px' });
      z.classList.toggle('dg-over', t.kind === 'zone' && t.side === s);
    });
    mark.style.setProperty('display', 'none');
    if (well) { well.el.classList.toggle('dg-gw-over', t.kind === 'well'); }
    if (t.kind === 'cell') {
      const x = t.after ? t.rect.right : t.rect.left;
      layer(mark, { display: 'block', left: (x - 1) + 'px', top: t.rect.top + 'px', height: t.rect.height + 'px', width: '3px' });
    }
    drag.t = t;
    drag.words = t.kind === 'cell' ? planMove(m.columns.all(), drag.id, { id: t.col.id, after: t.after }, t.col.pinned || null) : null;
    zones.ghost.classList.toggle('dg-refused', !!(drag.words && !drag.words.ok));
  };

  head.addEventListener('pointerdown', (e) => {
    if (e.button !== 0 || e.pointerType === 'touch' || m.pivotMode) { return; }
    if (e.target.closest('.dg-resize, .dg-hmenu, input, button, select, a[href]')) { return; }
    const cell = e.target.closest('.dg-hcell.dg-leaf');
    if (!cell) { return; }
    const col = m.shownColumns()[+cell.dataset.c];
    if (!col || col.system || col.rowNumber) { return; }
    const pick = canPick(col);
    drag = { id: col.id, x: e.clientX, y: e.clientY, on: false, t: null, refused: pick.ok ? null : pick.why };
    const move = (ev) => {
      if (!drag) { return; }
      if (!drag.on) {
        if (Math.abs(ev.clientX - drag.x) + Math.abs(ev.clientY - drag.y) < 6) { return; }
        if (drag.refused) { say(drag.refused); drag = null; win.removeEventListener('pointermove', move); win.removeEventListener('pointerup', up); win.removeEventListener('pointercancel', up); view.body.resized = true; win.setTimeout(() => { view.body.resized = false; }, 0); return; }
        drag.on = true; ensureLayers(); zones.ghost.textContent = col.header; doc.documentElement.classList.add('dg-heading-dragging');
      }
      feedback(ev);
    };
    const up = (ev) => {
      win.removeEventListener('pointermove', move); win.removeEventListener('pointerup', up); win.removeEventListener('pointercancel', up);
      const d = drag; drag = null;
      if (!d || !d.on) { return; }
      const t = d.t || hit(ev);
      hideLayers();
      view.body.resized = true;                                       // the click that follows a drag must not sort
      win.setTimeout(() => { view.body.resized = false; }, 0);
      if (ev.type === 'pointercancel') { return; }
      if (t.kind === 'cell') { run(d.id, { id: t.col.id, after: t.after }, t.col.pinned || null); }
      else if (t.kind === 'zone') { run(d.id, null, t.side, 'Pinned ' + col.header + ' ' + t.side); }
      else if (t.kind === 'well' && well) { well.drop(d.id); }
    };
    win.addEventListener('pointermove', move); win.addEventListener('pointerup', up); win.addEventListener('pointercancel', up);
  });

  const step = (id, dir) => {
    const t = stepTarget(m.columns.visible(), id, dir);
    if (!t) { say(dir < 0 ? '{name} is at the start of its side' : '{name} is at the end of its side', { name: m.columns.get(id).header }); return false; }
    return run(id, t, undefined);
  };
  const pin = (id, side) => run(id, null, side, side ? 'Pinned ' + m.columns.get(id).header + ' ' + side : 'Unpinned ' + m.columns.get(id).header);
  sc.addEventListener('keydown', (e) => {
    if (!e.altKey || !e.shiftKey || e.ctrlKey || e.metaKey || m.pivotMode || !m.navigator.focus) { return; }
    const k = e.key;
    if (['ArrowLeft', 'ArrowRight', 'Home', 'End', 'ArrowDown'].indexOf(k) < 0) { return; }
    if (e.target !== sc && e.target.closest && e.target.closest('.dg-editor')) { return; }
    const col = m.shownColumns()[m.navigator.focus.col];
    e.preventDefault(); e.stopPropagation();
    if (!col) { return; }
    if (k === 'ArrowLeft' || k === 'ArrowRight') { step(col.id, k === 'ArrowLeft' ? -1 : 1); }
    else { pin(col.id, k === 'Home' ? 'left' : k === 'End' ? 'right' : null); }
  }, true);

  if (view.o.groupWell) {
    view.onShell((v, R) => {
      if (!well) { well = groupWell(view); m.on('groupChanged', () => well.draw()); }
      R.center.insertBefore(well.el, v.body.scroller);
      well.draw();
    });
  }
  return { get well() { return well; }, move: step, pin: pin };
}

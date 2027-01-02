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
/* The grid's body as drawn: one scroller with role grid; the heading rows stuck to its top (a pivot's member groups spanning their
   columns, collapsible); the rows the viewport says are in view (virtual rows and columns: a million rows draw the forty on screen);
   pinned columns stuck left and right inside each row, so a row is one element a screen reader reads as one. Cells carry their kind
   (total, ◆ non-additive total, pending server figure, loading block), the range, the focus, conditional formats and the flash of a
   live change. Pointer work: click and Shift+click, drag a range, the context menu, header sort, the column menu, a group's toggle,
   resize and autosize by the handle, the row checkboxes. */
import { h, need, provided, announce, tg } from '../../drishti-kernel/src/drishti_index.js';
import { stateBlock, showState, chipList, isListValue, isMasked, maskChip } from '../../drishti-values/src/drishti_index.js';
import { GridPointer } from './drishti_grid-pointer.js';
import { floatingRow } from './drishti_grid-floating.js';
import { rowHeightRule, fullWidthRule, colSpanOf } from './drishti_grid-layout.js';
import { DENSITIES, classesFor } from '../../drishti-grid-model/src/drishti_index.js';
import { getValue, formatValue } from '../../drishti-grid-model/src/drishti_index.js';
import { headerSpans, pivotColumnLabels, markGroups, isTotalCell, nonAdditiveNote, cfBackground, figureRange, ruleFor, cellLook } from './drishti_grid-ui.js';

const CF_SCAN = 100000;
const POOL_MAX = 400;                                              // row elements kept out of view for the next ones
const ROW_ATTRS = ['role', 'aria-rowindex', 'aria-selected', 'aria-level', 'aria-expanded'];
const CELL_ATTRS = ['role', 'id', 'aria-colindex', 'aria-selected', 'aria-readonly', 'title'];

/**
 * The drawn grid: headings, rows, cells and their pointer work, for a view (drishti_grid-view.js).
 */
/** @private the styles a host's decoration may set on a cell (a conditional format's colours), through the CSSOM */
const DECO_STYLES = ['color', 'background-color', 'font-weight', 'font-style'];

/** @private whether a decoration adds anything to the cell's content */
function deco_has(d) { return !!d && (!!d.before || !!d.content || (d.after !== undefined && d.after !== null && d.after !== '')); }

/** @private class names a host or the server gave, kept to plain words (no markup, no selectors) */
function safeClasses(text) { return String(text).split(/\s+/).filter((t) => /^[A-Za-z][\w-]*$/.test(t)).join(' '); }

export class GridBody extends GridPointer {
  /**
   * @param {Object} view the Grid (drishti_grid-view.js): its model, its display columns, its menus and its Explain
   */
  constructor(view) {
    super();
    this.view = view;
    this.model = view.model;
    const doc = this.doc = view.doc;
    this.uid = view.uid;
    this.scroller = h(doc, 'div', { cls: 'dg-scroll', attrs: { role: 'grid', tabindex: '0', 'aria-multiselectable': 'true', 'aria-label': view.o.label || 'Grid', id: this.uid + '-grid' } });
    this.scroller.style.overflowAnchor = 'none';          // a restored scroll position stays as it was set (the browser would shift it when the sticky group rows above the first row change height)
    this.canvas = h(doc, 'div', { cls: 'dg-canvas', attrs: { role: 'presentation' } });
    this.head = h(doc, 'div', { cls: 'dg-head', attrs: { role: 'rowgroup' } });
    this.area = h(doc, 'div', { cls: 'dg-area', attrs: { role: 'presentation' } });
    this.rows = h(doc, 'div', { cls: 'dg-rows', attrs: { role: 'rowgroup' } });
    this.empty = stateBlock(doc, 'empty', { overlay: true, role: 'presentation' });          // inside the grid: no live role of its own
    this.empty.hidden = true;
    this.area.appendChild(this.rows);
    this.sticky = h(doc, 'div', { cls: 'dg-sticky', attrs: { 'aria-hidden': 'true' } });      // the group rows above the first row in view (stickyGroups), drawn over the body
    this.foot = h(doc, 'div', { cls: 'dg-foot', attrs: { role: 'rowgroup' } });               // the rows pinned under the body (pinnedBottomRows)
    this.canvas.append(this.head, this.area);                      // the sticky and bottom layers join the canvas only when an option asks (a grid without them is as it was)
    this.scroller.append(this.canvas, this.empty);
    this.cfCache = new Map();
    this.openDetails = new Set();    // row indexes whose detail panel is open (closed with the lists when the rows change)
    this.detailPanels = new Map();   // the panel of each (drishti_grid-detail.js), kept while it is open
    this.openLists = new Map();      // 'r:c' of each list cell expanded in place, to the px its row needs
    this.version = 0;
    this.drag = null;
    this.frame = 0;
    this.dirty = true;               // anything but a scroll asked for the paint: every row is drawn again (a scroll alone keeps the rows still in view)
    this.rowEls = null;              // r -> the row element drawn for it, kept while only the scroll position changes
    this.paintKey = '';              // the columns in view, their widths and the heading height at the last paint
    this.pool = [];                  // row elements taken out of view, their plain cells patched in place when a row comes into view
    this.listen();
  }

  /** @private pointer and scroll work, delegated */
  listen() {
    const s = this.scroller, win = this.doc.defaultView;
    s.addEventListener('scroll', () => this.schedule(true));
    s.addEventListener('mousedown', (e) => this.down(e));
    s.addEventListener('mouseover', (e) => this.over(e));
    s.addEventListener('mouseleave', () => this.view.notes.hideTip());
    s.addEventListener('click', (e) => this.click(e));
    s.addEventListener('dblclick', (e) => this.dbl(e));
    s.addEventListener('contextmenu', (e) => this.context(e));
    s.addEventListener('drishti:chips-toggle', (e) => this.listToggled(e));
    this.onUp = () => { if (this.drag) { this.drag = null; this.view.afterRange(); } };
    win.addEventListener('mouseup', this.onUp);
  }

  /**
   * Draws again on the next frame (scrolling, a change of the model). Until it has drawn, the grid's scroller carries
   * ``data-dg-drawing``: the page's settled signal (Drishti.settled) waits for every grid to have drawn (and its server figures to have
   * come in), so a test or a capture never reads a grid half filled.
   * @param {boolean} [scrolled] true from the scroller's scroll event: only the position changed, so the rows still in view are kept
   * @returns {void}
   */
  schedule(scrolled) {
    if (!scrolled) { this.dirty = true; }
    if (this.frame) { return; }
    const win = this.doc.defaultView;
    this.scroller.setAttribute('data-dg-drawing', '');
    this.frame = win.requestAnimationFrame(() => {
      this.frame = 0;
      const pure = !this.dirty;
      try { this.render(pure); } finally { if (!this.frame && !this.figuresPending()) { this.scroller.removeAttribute('data-dg-drawing'); } }
    });
  }

  /**
   * Whether figures asked of the server have not been answered yet (a pivot's server measures): the grid is not finished until they have, and its
   * ``data-dg-drawing`` stays, so a capture never reads a pivot whose cells still say "…". The answer's merge emits ``changed``, which draws again.
   * Blocks of a server-side row model still in flight count too (their rows show as loading placeholders); a block's answer, or its failure,
   * emits ``rowsChanged``, which draws again.
   * @returns {boolean}
   */
  figuresPending() {
    const rm = this.model.rowModel;
    return this.model.asking > 0 || !!(rm && rm.inFlight && rm.inFlight.size > 0);
  }

  /**
   * The data changed: conditional-format ranges are measured again.
   * @returns {void}
   */
  invalidate() { this.version++; this.cfCache.clear(); this.spans = null; this.dirty = true; }

  /**
   * A list cell expanded or collapsed: its row grows to hold every chip (or shrinks back), and the rows below move down (or up), so
   * nothing is covered. The focus stays on the cell's toggle, so the keyboard carries on.
   * @private
   * @param {CustomEvent} e drishti:chips-toggle from a cell's chips
   */
  listToggled(e) {
    const cell = e.target.closest ? e.target.closest('.dg-cell') : null;
    if (!cell || cell.dataset.pinned !== undefined || cell.dataset.r === undefined) { return; }
    const r = +cell.dataset.r, key = r + ':' + cell.dataset.c, vp = this.model.viewport;
    if (e.detail && e.detail.expanded) {
      const chips = cell.querySelector('.drishti-chips');
      this.openLists.set(key, Math.ceil((chips ? chips.offsetHeight : 0) + 8));       // the chips' own height, a little air above and below
    } else { this.openLists.delete(key); }
    this.syncRowHeights(r);
    this.render();
    const again = this.rows.querySelector('.dg-cell[data-r="' + r + '"][data-c="' + cell.dataset.c + '"] .drishti-chips-toggle');
    if (again) { again.focus(); }
  }

  /** @private the detail options when the grid has master-detail rows, else null */
  detailOpts() { const d = this.view.o.detail; return d && (typeof d.render === 'function' || typeof d.load === 'function' || d.grid) ? d : null; }

  /**
   * Opens or closes a leaf row's detail panel (the row grows by the panel's height, the rows below move down).
   * @param {number} r the row
   * @param {boolean} [open] default: toggle
   * @returns {void}
   */
  setDetail(r, open) {
    const d = this.detailOpts(), x = this.model.rowAt(r);
    if (!d || !x || !x.row || !(x.kind === 'leaf' || x.tree) || (d.isMaster && !d.isMaster(x.row))) { return; }
    const now = open === undefined ? !this.openDetails.has(r) : open;
    const part = provided('grid.detail', 'detail');
    if (now && !part) { need('grid.detail', 'detail').then(() => this.setDetail(r, true), () => {}); return; }     // the part loads on first use
    if (now) { this.openDetails.add(r); } else { this.openDetails.delete(r); if (part) { part.dropDetail(this, r); } }
    this.model.viewport.setExtra(r, now ? part.detailHeight(d, this.detailPanels.get(r)) : 0);
    this.render();
    const again = this.rows.querySelector('.dg-dt[data-r="' + r + '"]');
    if (again && this.doc.activeElement !== this.scroller) { again.focus(); }
  }

  /**
   * Moves the focus into a row's open detail panel (Alt+Down on an open row), or back to the row's toggle (Escape or Alt+Up inside the panel).
   * @param {number} r the row
   * @returns {boolean} whether the panel took the focus
   */
  focusDetail(r) {
    const e = this.detailPanels.get(r);
    if (!e) { return false; }
    const inner = e.panel.querySelector('.dg-scroll, button, [href], input, select, textarea, [tabindex]:not([tabindex="-1"])');
    (inner || e.panel).focus();
    return true;
  }

  /** @param {number} r the row whose toggle takes the focus */
  focusMaster(r) { const t = this.rows.querySelector('.dg-dt[data-r="' + r + '"]'); if (t) { t.focus(); } else { this.scroller.focus(); } }

  /** @private the row's extra height: the tallest expanded list cell in it needs, less the usual height */
  syncRowHeights(r) {
    let need = 0;
    this.openLists.forEach((px, key) => { if (+key.split(':')[0] === r) { need = Math.max(need, px); } });
    this.model.viewport.setExtra(r, Math.max(0, need - this.model.viewport.rowHeight));
  }

  /**
   * Every list cell collapses and every row has its usual height again (the rows changed: a sort, a filter, a new answer).
   * @returns {void}
   */
  collapseLists() {
    this.dirty = true;
    if (this.openLists.size) { this.openLists.clear(); }
    this.openDetails.clear();
    const part = provided('grid.detail', 'detail');
    if (part) { Array.from(this.detailPanels.keys()).forEach((r) => part.dropDetail(this, r)); }
    this.model.viewport.clearExtras();
  }

  /** @private the cell (r, display entry) under an event */
  cellOf(e) {
    const c = e.target.closest ? e.target.closest('.dg-cell') : null;
    if (!c || c.dataset.pinned !== undefined || !this.scroller.contains(c)) { return null; }
    return { el: c, r: +c.dataset.r, c: +c.dataset.c };
  }

  // ---- drawing ---------------------------------------------------------------------------------------------------------------------------
  /** @private the heading labels of the shown columns, by level */
  labels(display) {
    const m = this.model;
    if (m.pivotMode) {
      const a = m.answer, L = a ? a.columnDimensions.length : 0, byKey = {};
      (a ? a.columns : []).forEach((e) => { byKey[e.key] = e; });
      const entries = display.map((d) => (d.col.rowHeader ? null : byKey[d.col.colKey] || null));
      const labels = display.map((d, i) => (d.col.rowHeader ? new Array(L).fill('').concat([d.col.header]) : pivotColumnLabels(d.col, entries[i], L)));
      return { labels: labels, entries: entries };
    }
    const grouped = display.some((d) => d.col.group);
    return { labels: display.map((d) => (grouped ? [d.col.group || '', d.col.header] : [d.col.header])), entries: null };
  }

  /** @private (E19) the spans at the top level that name a group which can open and close carry the toggle: a column group's span says its name and state */
  markColumnGroups(row) {
    const cm = this.model.columns, can = cm.collapsibleGroups();
    row.forEach((s) => { if (s.label && can.indexOf(s.label) >= 0) { s.group = { column: true, name: s.label, open: cm.isGroupOpen(s.label) }; } });
  }

  /** @private (E34) the row layout rules of the options, made once */
  layoutRules() {
    if (!this._layoutRules) { const o = this.view.o; this._layoutRules = { height: rowHeightRule(o), full: fullWidthRule(o) }; }
    return this._layoutRules;
  }

  /**
   * @private (E34) the rows whose height a rule gives are taller or shorter than the usual by the difference (the viewport's extras), for every row of a list
   * (up to 100,000), so the scroll stays exact; done again when the rows change
   */
  applyRuleHeights(rh) {
    const rule = this.layoutRules().height, m = this.model, vp = m.viewport;
    if (!rule || m.pivotMode) { return; }
    const key = this.version + '|' + m.rowCount() + '|' + rh;
    if (key === this.ruleKey) { return; }
    this.ruleKey = key;
    const n = Math.min(m.rowCount(), 100000), had = this.ruled || new Set(), now = new Set();
    for (let r = 0; r < n; r++) {
      const x = m.rowAt(r);
      const px = x && x.row && (x.kind === 'leaf' || x.tree) ? rule(x.row, r) : null;
      if (px !== null && px !== rh) { vp.setExtra(r, px - rh); now.add(r); }
    }
    had.forEach((r) => { if (!now.has(r)) { vp.setExtra(r, 0); } });
    this.ruled = now;
  }

  /** @private heading spans per pane (they never cross a pane) */
  paneSpans(disp) {
    const all = disp.all, lab = this.labels(all);
    const parts = { left: [], center: [], right: [] };
    all.forEach((d, i) => parts[d.pane].push(i));
    const out = { left: null, center: null, right: null };
    Object.keys(parts).forEach((p) => {
      const idx = parts[p];
      const sp = headerSpans(idx.map((i) => lab.labels[i]));
      if (lab.entries) { markGroups(sp, idx.map((i) => lab.entries[i])); }
      else if (sp.length > 1) { this.markColumnGroups(sp[0]); }
      out[p] = sp.map((row) => row.map((s) => Object.assign(s, { start: all[idx[s.start]].i, end: all[idx[s.end]].i })));
    });
    const levels = lab.labels.reduce((n, l) => Math.max(n, l.length), 1);
    this.spans = [];
    for (let lv = 0; lv < levels; lv++) { this.spans.push([].concat(out.left[lv] || [], out.center[lv] || [], out.right[lv] || [])); }
    return { out: out, levels: levels };
  }

  /**
   * @private the option fitRows: the host as tall as its rows (up to fitRows of them, then it scrolls), the chrome kept; a small table
   * on a screen takes the room it needs and no more
   */
  fit(headH, rh, W, limit) {
    const host = this.view.host, sc = this.scroller;
    const n = Math.max(1, Math.min(this.model.rowCount(), limit));
    const rowsH = this.model.viewport.rowTop(n);                       // the first n rows at their own heights (a wrapped row is taller)
    const bar = W > sc.clientWidth + 1 ? sc.offsetHeight - sc.clientHeight || 12 : 0;
    const want = Math.ceil(host.offsetHeight - sc.clientHeight + headH + rowsH + bar + 2);
    if (want > 0 && Math.abs(host.offsetHeight - want) > 1) { host.style.height = want + 'px'; }
  }

  /**
   * Draws the headings and the rows in view.
   * @param {boolean} [scrollOnly] true from a paint that only a scroll asked for (nothing else changed since the last one): the headings
   *   and the rows still in view stay as they are, the rows coming into view are made or recycled
   * @returns {void}
   */
  render(scrollOnly) {
    this.dirty = false;
    const m = this.model, v = this.view, vp = m.viewport, doc = this.doc;
    const disp = v.displayColumns();
    const win = doc.defaultView, touch = !!(win && win.matchMedia && win.matchMedia('(pointer: coarse)').matches);
    // rows that open and close (a tree, groups, a pivot) are 45 px tall (44 within the border) on a touch screen (a phone, a tablet), so the twisty is a target a
    // finger can hit (its 44 px width is the sheet's); every other grid keeps its density's height
    const twisty = touch && !!(m.pivotMode || m.rowModel.treeData || (m.rowModel.groupBy && m.rowModel.groupBy.length));
    const base = m.rowHeightPx || DENSITIES[m.density];
    const want = twisty ? Math.max(45, base || 28) : base || vp.rowHeight;
    if (vp.rowHeight !== want) { vp.rowHeight = want; }
    const rh = vp.rowHeight, hrh = touch ? Math.max(44, rh + 4) : rh + 4;   // a heading is a target a finger can hit on a touch screen (44 px)
    const sp = this.paneSpans(disp);
    const grand = this.grandRow(disp);
    const pinned = grand && grand.where === 'top' ? (v.o.pinnedTopRows || []).concat([grand.data]) : v.o.pinnedTopRows || [];
    const bottom = grand && grand.where === 'bottom' ? (v.o.pinnedBottomRows || []).concat([grand.data]) : v.o.pinnedBottomRows || [];
    const floating = !!v.o.filterRow && !m.pivotMode;                    // E24: the row of filter inputs under the headings
    const lines = Math.max(1, Math.min(4, Math.floor(+v.o.headingLines) || 1));   // E19: a heading's text may take this many lines
    const leafH = hrh * lines;
    this.head.classList.toggle('dg-hwrap', lines > 1);
    this.head.style.setProperty('--dg-heading-lines', String(lines));
    const headH = (sp.levels - 1) * hrh + leafH + (floating ? hrh : 0) + pinned.length * rh;
    const footH = bottom.length * rh;
    if (bottom.length && !this.foot.parentNode) { this.canvas.appendChild(this.foot); } else if (!bottom.length && this.foot.parentNode) { this.foot.remove(); }
    if (v.o.stickyGroups && !this.sticky.parentNode) { this.canvas.insertBefore(this.sticky, this.area); } else if (!v.o.stickyGroups && this.sticky.parentNode) { this.sticky.remove(); }
    const W = disp.leftW + disp.centerW + disp.rightW;
    const fitN = v.o.fitRows || (v.o.autoHeight ? (typeof v.o.autoHeight === 'number' ? v.o.autoHeight : 40) : 0);
    if (fitN) { this.fit(headH, rh, W, fitN); }
    vp.resize(Math.max(1, this.scroller.clientWidth), Math.max(rh, this.scroller.clientHeight - headH - footH));
    vp.setRowCount(m.rowCount());
    this.applyRuleHeights(rh);
    vp.scrollTo(this.scroller.scrollTop, Math.abs(this.scroller.scrollLeft));       // RTL: the browser counts scrollLeft from 0 down to a negative
    this.canvas.style.width = W + 'px';
    this.area.style.height = vp.scrollHeight() + 'px';
    this.head.style.height = headH + 'px';
    const rows = vp.rows();
    const cr = vp.columns(disp.offs, disp.leftW + disp.rightW);
    this.window = { rows: rows, cols: cr };
    const centerShown = disp.center.slice(Math.max(0, cr.first), cr.last + 1);
    const lead = disp.center.length && cr.first > 0 ? disp.offs[cr.first] : 0;
    const trail = disp.center.length ? disp.centerW - disp.offs[Math.min(disp.center.length, cr.last + 1)] : 0;
    const pkey = [W, lead, trail, cr.first, cr.last, headH, rh, sp.levels, lines, floating, pinned.length, bottom.length, this.version, grand ? grand.key : ''].join('|');
    const keep = scrollOnly === true && pkey === this.paintKey && !!this.rowEls;
    this.paintKey = pkey;
    // headings
    const here = !keep && floating && doc.activeElement && doc.activeElement.classList && doc.activeElement.classList.contains('dg-finput') ? { col: doc.activeElement.dataset.col, at: doc.activeElement.selectionStart } : null;
    if (!keep) { this.head.textContent = ''; }
    for (let lv = 0; lv < sp.levels && !keep; lv++) {
      const leaf = lv === sp.levels - 1;
      const row = h(doc, 'div', { cls: 'dg-hrow' + (leaf ? ' dg-hleaf' : ''), attrs: { role: 'row', 'aria-rowindex': String(lv + 1) }, style: { height: (leaf ? leafH : hrh) + 'px' } });
      this.headPane(row, sp.out.left[lv] || [], disp, 'left', lv, leaf);
      if (lead) { row.appendChild(h(doc, 'div', { cls: 'dg-gap', attrs: { role: 'presentation' }, style: { width: lead + 'px' } })); }
      const firstI = centerShown.length ? centerShown[0].i : -1, lastI = centerShown.length ? centerShown[centerShown.length - 1].i : -2;
      this.headPane(row, (sp.out.center[lv] || []).filter((s) => s.end >= firstI && s.start <= lastI).map((s) => Object.assign({}, s, { start: Math.max(s.start, firstI), end: Math.min(s.end, lastI) })), disp, 'center', lv, leaf);
      if (trail > 0) { row.appendChild(h(doc, 'div', { cls: 'dg-gap', attrs: { role: 'presentation' }, style: { width: trail + 'px' } })); }
      this.headPane(row, sp.out.right[lv] || [], disp, 'right', lv, leaf);
      this.head.appendChild(row);
    }
    if (floating && !keep) {
      this.head.appendChild(floatingRow(this, disp, centerShown, lead, trail, hrh));
      if (here) {                                                           // a filter typed repaints the grid: the person's caret stays where it was
        const again = this.head.querySelector('.dg-finput[data-col="' + here.col + '"]');
        if (again) { again.focus({ preventScroll: true }); try { again.setSelectionRange(here.at, here.at); } catch (e) { /* silent: an input kind without a caret */ } }
      }
    }
    // rows pinned under the headings (pinnedTopRows: a spreadsheet's header rows), kept in view as the rows scroll
    if (!keep) { pinned.forEach((data, k) => this.head.appendChild(this.pinnedRowEl(data, k, disp, centerShown, lead, trail, rh))); }
    if (!keep) {
      this.foot.textContent = '';
      this.foot.style.height = footH + 'px';
      bottom.forEach((data, k) => this.foot.appendChild(this.pinnedRowEl(data, k, disp, centerShown, lead, trail, rh, 'bottom')));
    }
    this.stickyRows(rows, headH, disp, centerShown, lead, trail, rh, keep);
    // rows: a scroll keeps the rows still in view (their elements as they were) and takes the rest out; any other change draws them all
    // again, from the elements taken out (their plain cells patched, not made)
    this.rows.style.top = rows.offset + 'px';
    this.rows.style.width = W + 'px';
    const focus = m.navigator.focus;
    const flash = v.flash;
    const before = this.rowEls || new Map();
    before.forEach((el, r) => { if (r < rows.first || r > rows.last) { el.remove(); this.recycle(el); before.delete(r); } });
    Array.from(this.rows.children).forEach((el) => { if (before.get(el._dgRow) !== el) { el.remove(); this.recycle(el); } });   // anything else left in the body
    const now = new Map();
    for (let r = rows.first; r <= rows.last; r++) {
      let el = keep ? before.get(r) : null;
      if (!el) {
        const x = m.rowAt(r);
        if (!x) { if (before.has(r)) { before.get(r).remove(); } continue; }
        el = this.rowEl(r, x, disp, centerShown, lead, trail, focus, flash, sp.levels, before.get(r));   // a row keeps its element from one paint to the next
      }
      now.set(r, el);
    }
    let at = this.rows.firstChild;
    now.forEach((el) => { if (el === at) { at = at.nextSibling; } else { this.rows.insertBefore(el, at); } });
    this.rowEls = now;
    flash.settle();
    if (!this.wrapping && this.measureWrapped(rows)) { this.wrapping = true; try { this.render(); } finally { this.wrapping = false; } return; }
    if (flash.active()) { this.view.doc.defaultView.setTimeout(() => this.schedule(), 120); }
    // the grid's names for a reader
    const s = this.scroller;
    s.setAttribute('role', m.pivotMode || (m.rowModel.groupBy && m.rowModel.groupBy.length) || m.rowModel.treeData ? 'treegrid' : 'grid');
    s.setAttribute('aria-rowcount', String(m.rowCount() + sp.levels));
    s.setAttribute('aria-colcount', String(m.shownColumns().length));
    const fid = focus ? this.uid + '-r' + focus.row + '-c' + focus.col : null;
    if (fid && this.view.cellEl(focus.row, focus.col)) { s.setAttribute('aria-activedescendant', fid); } else { s.removeAttribute('aria-activedescendant'); }
    const why = v.emptyText();
    this.empty.hidden = !why;
    if (why) { if (this.empty.textContent !== why) { announce(why); } showState(this.empty, 'empty', { text: why, overlay: true, role: 'presentation' }); }
    if (v.editor) { v.editor.place(); }
    (v.paintHooks || []).forEach((f) => f());                      // a part's marks on the cells drawn (cell notes)
  }

  /**
   * @private the group rows above the first row in view, drawn under the headings (the option stickyGroups, the part drishti-grid-groups): the grid's own
   * rows, drawn from their cells (no figure is computed), hidden from a reader (the rows themselves are the names), a click scrolls to the group
   */
  stickyRows(rows, headH, disp, centerShown, lead, trail, rh, keep) {
    const v = this.view, m = this.model, vp = m.viewport, el = this.sticky;
    const part = v.o.stickyGroups ? provided('grid.band', 'groups') : null;
    if (v.o.stickyGroups && !part && !this.bandAsked) {
      this.bandAsked = true;
      need('grid.band', 'groups').then(() => this.schedule(), () => {});     // the part loads on first use; a page without it keeps the grid as it was
    }
    const top = part && !m.pivotMode ? vp.indexAt(vp.scrollTop) : -1;
    const chain = part && top > 0 ? part.stickyChain(m, top) : [];
    const key = chain.join(',') + '|' + this.paintKey + '|' + this.version;
    if (key === this.stickyKey && keep) { return; }
    this.stickyKey = key;
    el.textContent = '';
    el.style.top = headH + 'px';
    chain.forEach((i, k) => {
      const row = this.rowOfIndexEl(i, k, disp, centerShown, lead, trail, rh);
      el.appendChild(row);
    });
    el.style.height = chain.length * rh + 'px';
  }

  /** @private a sticky group row: the cells of display row i, as text */
  rowOfIndexEl(i, k, disp, centerShown, lead, trail, rh) {
    const doc = this.doc, m = this.model;
    const row = h(doc, 'div', { cls: 'dg-row dg-k-group dg-sticky-row', data: { sticky: String(i) }, style: { height: rh + 'px', top: (k * rh) + 'px' } });
    const cellOf = (d) => {
      const num = d.col.type === 'number' && !d.col.rowHeader;
      const style = { width: d.width + 'px' };
      if (d.pane === 'left') { style[this.view.rtl ? 'right' : 'left'] = disp.leftOffset[d.i] + 'px'; }
      if (d.pane === 'right') { style[this.view.rtl ? 'left' : 'right'] = disp.rightOffset[d.i] + 'px'; }
      return h(doc, 'div', { cls: 'dg-cell dg-' + d.pane + (num ? ' dg-num dg-total' : ''), data: { c: String(d.i) }, style: style },
        [h(doc, 'span', { cls: 'dg-text', text: m.cellText(i, d.i) })]);
    };
    disp.left.forEach((d) => row.appendChild(cellOf(d)));
    if (lead) { row.appendChild(h(doc, 'div', { cls: 'dg-gap', style: { width: lead + 'px' } })); }
    centerShown.forEach((d) => row.appendChild(cellOf(d)));
    if (trail > 0) { row.appendChild(h(doc, 'div', { cls: 'dg-gap', style: { width: trail + 'px' } })); }
    disp.right.forEach((d) => row.appendChild(cellOf(d)));
    ['mousedown', 'mouseover', 'dblclick', 'contextmenu'].forEach((t) => row.addEventListener(t, (e) => e.stopPropagation()));    // the grid's pointer work is for its own cells
    row.addEventListener('click', (e) => {
      e.stopPropagation();
      const vp = this.model.viewport;
      this.scroller.scrollTop = Math.min(vp.rowTop(i), this.scroller.scrollHeight);     // the group's own row comes to the top
      this.schedule(true);
    });
    return row;
  }

  /** @private a row element taken out of view: kept for the next row that comes into view (its plain cells are patched, not made) */
  recycle(el) {
    if (this.pool.length < POOL_MAX && el.classList && !el.classList.contains('dg-has-detail')) { this.pool.push(el); }
  }

  /**
   * @private an element for a row: one from the pool when there is one (every attribute set again, its children taken out so the
   * cells that can be patched are handed to cellEl), else a new one
   * @returns {{row: Element, old: Map}} old: the plain cells of the pooled row, by column
   */
  rowShell(cls, attrs, height, reuse) {
    const doc = this.doc, old = new Map();
    const row = reuse || this.pool.pop();
    if (!row) { return { row: h(doc, 'div', { cls: cls, attrs: attrs, style: { height: height } }), old: old }; }
    Array.from(row.children).forEach((c) => { if (c._dgPlain && c.dataset.c !== undefined) { old.set(c.dataset.c + (c.dataset.pinned === undefined ? '' : 'p'), c); } });
    row.textContent = '';
    Object.keys(row.dataset).forEach((k) => { delete row.dataset[k]; });
    row.className = cls;
    row.style.cssText = '';
    row.style.setProperty('height', height);
    ROW_ATTRS.forEach((a) => { if (attrs[a] !== null && attrs[a] !== undefined && attrs[a] !== false) { row.setAttribute(a, String(attrs[a])); } else { row.removeAttribute(a); } });
    return { row: row, old: old };
  }

  /** @private one pane's heading cells at a level */
  headPane(row, spans, disp, pane, lv, leaf) {
    const doc = this.doc, m = this.model;
    const all = disp.all, byIndex = disp.byIndex;
    let edge = 0;
    const paneCols = pane === 'left' ? disp.left : pane === 'right' ? disp.right : null;
    const offsetOf = (i) => { let o = 0; for (const d of paneCols) { if (d.i === i) { return o; } o += d.width; } return o; };
    const rightOf = (i) => { let o = 0; for (let k = paneCols.length - 1; k >= 0; k--) { o += paneCols[k].width; if (paneCols[k].i === i) { return o - paneCols[k].width; } } return o; };
    spans.forEach((s) => {
      let w = 0;
      for (let i = s.start; i <= s.end; i++) { if (byIndex[i]) { w += byIndex[i].width; } }
      const d = byIndex[s.start];
      const style = { width: w + 'px' };
      if (pane === 'left') { style[this.view.rtl ? 'right' : 'left'] = offsetOf(s.start) + 'px'; }
      if (pane === 'right') { style[this.view.rtl ? 'left' : 'right'] = rightOf(s.end) + 'px'; }
      const cls = 'dg-hcell dg-' + pane + (leaf ? ' dg-leaf' : ' dg-hgroup') + (d && d.col.type === 'number' ? ' dg-num' : '') + (pane === 'right' && s.start === disp.right[0].i ? ' dg-edge' : '') + (d && this.model.filterModel[d.col.id] ? ' dg-hfiltered' : '');
      const cell = h(doc, 'div', { cls: cls, attrs: { role: 'columnheader', 'aria-colindex': String(s.start + 1), 'aria-colspan': s.end > s.start ? String(s.end - s.start + 1) : null }, data: { c: String(s.start) }, style: style });
      if (leaf && d) {
        const col = d.col, sort = this.view.sortOf(d);
        if (sort) { cell.setAttribute('aria-sort', sort === 'asc' ? 'ascending' : 'descending'); }
        if (col.rowHeader || (!m.pivotMode && s.start === (all.find((q) => !q.col.rowNumber) || all[0]).i)) { this.allCheck(cell); }
        const drawn = col.headerRenderer ? col.headerRenderer({ column: col, label: s.label, sort: sort || null, doc: doc }) : null;   // the host's drawing of the label
        const label = h(doc, 'span', { cls: 'dg-hlabel' + (drawn !== null && drawn !== undefined ? ' dg-hdrawn' : ''), text: typeof drawn === 'string' ? drawn : (drawn ? null : s.label) });
        if (drawn && typeof drawn === 'object') { label.appendChild(drawn); }
        cell.appendChild(label);
        if (col.additive === false && col.type === 'number') { cell.appendChild(h(doc, 'span', { cls: 'dg-na', text: '◆', attrs: { title: tg('Not additive: every total is the server\'s own figure for its group'), 'aria-label': tg('not additive') } })); }
        const note = this.view.headNotes && this.view.headNotes[col.id];       // a data-quality dot (drishti-grid-headings qualityDots): its words are its name
        if (note) { cell.appendChild(h(doc, 'span', { cls: 'dg-hnote', text: '●', attrs: { title: note, 'aria-label': note } })); }
        if (sort) { cell.appendChild(h(doc, 'span', { cls: 'dg-sort', text: sort === 'asc' ? '▲' : '▼', attrs: { 'aria-hidden': 'true' } })); }
        const rank = !m.pivotMode && m.sortModel.length > 1 ? m.sortModel.findIndex((x) => x.colId === col.id) + 1 : 0;      // E18: a sort of several columns numbers them
        if (rank > 0) { cell.appendChild(h(doc, 'span', { cls: 'dg-sortn', text: String(rank), attrs: { 'aria-hidden': 'true', title: tg('Sort order {n}', { n: rank }) } })); }
        cell.appendChild(h(doc, 'button', { cls: 'dg-hmenu', text: '☰', attrs: { type: 'button', tabindex: '-1', 'aria-label': tg('Column menu: {name}', { name: s.label }) }, data: { c: String(s.start) } }));
        const rz = h(doc, 'div', { cls: 'dg-resize', attrs: { role: 'presentation', title: tg('Drag to resize; double-click to fit') }, data: { c: String(s.start) } });
        rz.addEventListener('pointerdown', (e) => this.resizeStart(e, d));
        cell.appendChild(rz);
      } else {
        if (s.group) {
          cell.appendChild(h(doc, 'button', { cls: 'dg-ctoggle', text: s.group.open ? '▾' : '▸', attrs: { type: 'button', tabindex: '-1', 'aria-expanded': String(s.group.open), 'aria-label': (s.group.open ? tg('Collapse ') : tg('Expand ')) + s.label }, data: { level: String(lv), key: s.key } }));
        }
        cell.appendChild(h(doc, 'span', { cls: 'dg-hlabel', text: s.label }));
      }
      edge += w;
      row.appendChild(cell);
    });
    return edge;
  }

  /** @private the select-all checkbox in the first heading */
  allCheck(cell) {
    if (!this.view.checkboxes()) { return; }
    const m = this.model;
    const n = m.selection.selectedIds().length;
    const box = h(this.doc, 'input', { cls: 'dg-check', attrs: { type: 'checkbox', tabindex: '-1', 'aria-label': tg('Select all rows') }, data: { all: '1', r: '-1' } });
    let all = m.rowModel.filteredCount ? m.rowModel.filteredCount() : m.rowCount();
    if (m.pivotMode) { all = 0; for (let i = 0; i < m.rowCount(); i++) { if (m.idAt(i) !== null) { all++; } } }
    box.checked = n > 0 && n >= all;
    box.indeterminate = n > 0 && n < all;
    cell.appendChild(box);
  }

  /**
   * @private the grand row (the option grandTotalAt: 'top' or 'bottom'): the figures are the host's (option grandTotal) or the server's (the top
   * level's answer carries grandTotal), drawn as a pinned row with the label in the first column; nothing is summed here
   * @returns {?{where: string, data: Object, key: string}}
   */
  grandRow(disp) {
    const o = this.view.o, where = o.grandTotalAt;
    if (where !== 'top' && where !== 'bottom') { return null; }
    const fig = o.grandTotal || (this.model.rowModel && this.model.rowModel.grandTotal);
    if (!fig || typeof fig !== 'object') { return null; }
    const first = (disp.all.find((d) => !d.col.rowNumber) || {}).col, data = Object.assign({}, fig);
    if (first && (data[first.field] === undefined || data[first.field] === null)) { data[first.field] = typeof o.grandTotalLabel === 'string' ? o.grandTotalLabel : 'Total'; }
    const key = JSON.stringify(data);
    if (this.grandCache && this.grandCache.key === key) { return { where: where, data: this.grandCache.data, key: key }; }   // the same object while the figures are the same
    this.grandCache = { key: key, data: data };
    return { where: where, data: data, key: key };
  }

  /** @private a pinned top row: its cells drawn from its data by each column's format, class and renderer (not part of the rows) */
  pinnedRowEl(data, k, disp, centerShown, lead, trail, rh, where) {
    const doc = this.doc;
    const row = h(doc, 'div', { cls: 'dg-row dg-pinned-' + (where || 'top') + (this.grandCache && data === this.grandCache.data ? ' dg-grand' : ''), attrs: { role: 'row' }, data: { pinned: String(k) }, style: { height: rh + 'px' } });
    const cellOf = (d) => {
      const col = d.col, value = getValue(data, col), text = formatValue(value, col, data);
      const style = { width: d.width + 'px' };
      if (d.pane === 'left') { style[this.view.rtl ? 'right' : 'left'] = disp.leftOffset[d.i] + 'px'; }
      if (d.pane === 'right') { style[this.view.rtl ? 'left' : 'right'] = disp.rightOffset[d.i] + 'px'; }
      const extra = col.cellClass ? col.cellClass(value, data) : null;
      const cell = h(doc, 'div', { cls: 'dg-cell dg-' + d.pane + (col.type === 'number' ? ' dg-num' : '') + (extra ? ' ' + extra : ''),
        attrs: { role: 'gridcell', 'aria-colindex': String(d.i + 1) }, data: { pinned: String(k), c: String(d.i) }, style: style });
      const drawn = col.cellRenderer ? col.cellRenderer({ value: value, text: text, row: data, doc: doc, pinned: k }) : null;
      cell.appendChild(drawn !== null && drawn !== undefined && drawn !== '' ? (typeof drawn === 'string' ? h(doc, 'span', { cls: 'dg-text', text: drawn }) : drawn) : h(doc, 'span', { cls: 'dg-text', text: text }));
      return cell;
    };
    disp.left.forEach((d) => row.appendChild(cellOf(d)));
    if (lead) { row.appendChild(h(doc, 'div', { cls: 'dg-gap', attrs: { role: 'presentation' }, style: { width: lead + 'px' } })); }
    centerShown.forEach((d) => row.appendChild(cellOf(d)));
    if (trail > 0) { row.appendChild(h(doc, 'div', { cls: 'dg-gap', attrs: { role: 'presentation' }, style: { width: trail + 'px' } })); }
    disp.right.forEach((d) => row.appendChild(cellOf(d)));
    row.addEventListener('pointerdown', (e) => {
      const c = e.target.closest('.dg-cell');
      if (c) { this.model.live.emit('pinnedCellClicked', { pinned: k, where: where || 'top', col: +c.dataset.c, columnId: this.model.shownColumns()[+c.dataset.c].id, data: data }); }
    });
    return row;
  }

  /** @private a row's element */
  rowEl(r, x, disp, centerShown, lead, trail, focus, flash, levels, reuse) {
    const doc = this.doc, m = this.model;
    const e = x.kind === 'pivot' ? x.entry : null;
    const expandable = e ? !!e.expandable : x.kind === 'group';
    const expanded = e ? !!e.expanded : !!x.expanded;
    const kind = e ? e.kind : x.kind;
    const id = m.idAt(r);
    const selected = id !== null && m.selection.isSelected(id);
    const cls = 'dg-row dg-k-' + kind + (expandable ? ' dg-parent' : '') + (selected ? ' dg-selected' : '') + (r % 2 ? ' dg-odd' : '');
    const shell = this.rowShell(cls, { role: 'row', 'aria-rowindex': String(r + levels + 1), 'aria-selected': id !== null ? String(selected) : null,
      'aria-level': m.pivotMode || x.kind === 'group' || x.tree || x.depth ? String((x.depth || 0) + 1) : null, 'aria-expanded': expandable ? String(expanded) : null },
    m.viewport.heightOf(r) + 'px', reuse);
    const row = shell.row, old = shell.old;
    row._dgRow = r;
    const o = this.view.o;
    if (x.row && (x.kind === 'leaf' || x.tree) && (o.getRowClass || o.getRowData)) {
      // a host's class and data-* attributes for a leaf's row (a row it highlights; the key a row stands for)
      const rc = o.getRowClass ? o.getRowClass(x.row) : null, rd = o.getRowData ? o.getRowData(x.row) : null;
      if (rc) { row.className += ' ' + rc; }
      if (rd) { Object.keys(rd).forEach((k) => { if (rd[k] !== null && rd[k] !== undefined) { row.dataset[k] = String(rd[k]); } }); }
    }
    if (o.rowRules && x.row && (x.kind === 'leaf' || x.tree)) { const rc = classesFor(o.rowRules, x.row, x.row, r); if (rc) { row.className += ' ' + rc; } }
    const rowKey = e ? 'p:' + e.key : x.kind === 'group' ? 'g:' + (x.path || x.keys || []).join('\u001f') : 'l:' + (x.id !== undefined ? x.id : r);
    const first = disp.all.find((d) => !d.col.rowNumber) || disp.all[0];     // the row-number column is not the one that carries the twisty and the check
    if (x.kind === 'group' && !e && o.groupDisplay === 'wide' && first) {
      // a wide group row: its member and count over the whole width, no figure cells (the footer, or the grand row, carries the figures)
      const W = disp.leftW + disp.centerW + disp.rightW, wd = Object.assign({}, first, { pane: 'left', width: W });
      const wdisp = Object.assign({}, disp, { leftOffset: Object.assign({}, disp.leftOffset, { [first.i]: 0 }) });
      const cell = this.cellEl(r, x, wd, { kind: kind, expandable: expandable, expanded: expanded, first: true, focus: focus, flash: flash, rowKey: rowKey, selected: selected, old: null }, wdisp);
      cell.classList.add('dg-wide');
      if (focus && focus.row === r) { cell.classList.add('dg-focus'); }
      cell.setAttribute('aria-colspan', String(disp.all.length));
      row.classList.add('dg-wide-row');
      row.appendChild(cell);
      return row;
    }
    const fullText = x.row && (x.kind === 'leaf' || x.tree) ? this.layoutRules().full : null;
    const text = fullText ? fullText(x.row, r) : null;
    if (text !== null && first) {
      // E34: a full-width row: the host's text over the whole width, no figure cells
      const W = disp.leftW + disp.centerW + disp.rightW;
      const cell = h(doc, 'div', { cls: 'dg-cell dg-left dg-fullwidth' + (focus && focus.row === r ? ' dg-focus' : ''), attrs: { role: 'gridcell', id: this.uid + '-r' + r + '-c' + first.i, 'aria-colindex': '1', 'aria-colspan': String(disp.all.length) },
        data: { r: String(r), c: String(first.i) }, style: { width: W + 'px', left: '0px' } }, [h(doc, 'span', { cls: 'dg-text', text: text })]);
      row.classList.add('dg-fullwidth-row');
      row.appendChild(cell);
      return row;
    }
    const spanned = new Set();
    const add = (d) => {
      if (spanned.has(d.i)) { return; }
      const span = d.pane === 'right' || m.pivotMode ? 1 : colSpanOf(d.col, x.row && (x.kind === 'leaf' || x.tree) ? x.row : null, r);
      let dd = d;
      if (span > 1) {                                                        // E34: a cell over the columns that follow it in its pane
        const pane = d.pane === 'left' ? disp.left : disp.center, at = pane.indexOf(d);
        const over = pane.slice(at + 1, at + span);
        over.forEach((q) => spanned.add(q.i));
        dd = Object.assign({}, d, { width: d.width + over.reduce((a, q) => a + q.width, 0) });
      }
      const cell = this.cellEl(r, x, dd, { kind: kind, expandable: expandable, expanded: expanded, first: d === first, focus: focus, flash: flash, rowKey: rowKey, selected: selected, old: old.get(String(d.i)) || null }, disp);
      if (span > 1) { cell.setAttribute('aria-colspan', String(span)); cell.classList.add('dg-spans'); }
      row.appendChild(cell);
    };
    disp.left.forEach(add);
    if (lead) { row.appendChild(h(doc, 'div', { cls: 'dg-gap', attrs: { role: 'presentation' }, style: { width: lead + 'px' } })); }
    centerShown.forEach(add);
    if (trail > 0) { row.appendChild(h(doc, 'div', { cls: 'dg-gap', attrs: { role: 'presentation' }, style: { width: trail + 'px' } })); }
    disp.right.forEach(add);
    const dt = this.detailOpts();
    if (dt && this.openDetails.has(r) && x.row) {
      row.classList.add('dg-has-detail');
      const part = provided('grid.detail', 'detail'), panel = part ? part.detailPanel(this, r, x, dt) : null;
      if (panel) { row.appendChild(panel); }
    }
    return row;
  }

  /**
   * @private the rows drawn that have a wrapping column take the height their text needs (a wrapped row is taller than its density's):
   * measured from the drawn text, so a long table stays virtual and only the rows in view are measured.
   * @returns {boolean} whether any row's height changed (the caller draws again with the new heights)
   */
  measureWrapped(rows) {
    if (this.model.pivotMode || !this.model.columns.visible().some((c) => c.wrap)) { return false; }
    const vp = this.model.viewport;
    let changed = false;
    for (let r = rows.first; r <= rows.last; r++) {
      if (this.openLists.size && Array.from(this.openLists.keys()).some((k) => +k.split(':')[0] === r)) { continue; }
      const cells = this.rows.querySelectorAll('.dg-cell.dg-wrap[data-r="' + r + '"]');
      if (!cells.length) { continue; }
      let need = 0;
      cells.forEach((cell) => { const t = cell.querySelector('.dg-text') || cell.firstElementChild; if (t) { need = Math.max(need, t.offsetHeight + 8); } });
      if (vp.setExtra(r, Math.max(0, need - vp.rowHeight))) { changed = true; }
    }
    return changed;
  }

  /** @private a cell's element */
  cellEl(r, x, d, k, disp) {
    const doc = this.doc, m = this.model, col = d.col, c = d.i;
    const style = { width: d.width + 'px' };
    if (d.pane === 'left') { style[this.view.rtl ? 'right' : 'left'] = disp.leftOffset[c] + 'px'; }
    if (d.pane === 'right') { style[this.view.rtl ? 'left' : 'right'] = disp.rightOffset[c] + 'px'; }
    const loading = x.kind === 'loading';
    const text = loading ? '' : m.cellText(r, c);
    const value = loading ? undefined : m.cellValue(r, c);
    const num = col.type === 'number' && !col.rowHeader;
    const total = num && isTotalCell(k.kind, m.pivotMode ? col.kind : null, k.expandable);
    const pending = text === '…' && !k.first;
    let cls = 'dg-cell dg-' + d.pane + (num ? ' dg-num' : '') + (typeof value === 'number' && value < 0 ? ' dg-neg' : '') + (total ? ' dg-total' : '');
    if (total && col.additive === false && !pending) { cls += ' dg-nadd'; }
    if (pending) { cls += ' dg-pending'; }
    if (col.rowNumber) { cls += ' dg-rownum'; }
    if (this.view.find) { const fs = this.view.find.stateOf(r, c); if (fs) { cls += ' ' + fs; } }
    if (col.wrap && x.kind === 'leaf') { cls += ' dg-wrap'; }
    if (loading) { cls += ' dg-loading'; }
    if (d.pane === 'right' && disp.right[0] === d) { cls += ' dg-edge'; }
    if (m.selection.inRange(r, c)) { cls += ' dg-in-range'; }
    let note = null;
    if (x.kind === 'leaf' && col.editable) {
      const mark = m.editing.markOf(x.id, col.id);
      if (m.editing.canEdit(r, c)) { cls += ' dg-editable'; }
      if (mark) { cls += ' dg-' + mark; note = m.editing.noteOf(x.id, col.id) || (mark === 'proposed' ? 'Waiting for a second person to approve' : 'Changed here'); }
    }
    let deco = null;
    if (x.kind === 'pivot' && !col.rowHeader && m.answer) {
      const pc = m.answer.cells[x.entry.key + '|' + col.colKey];
      if (pc && pc.tones && pc.tones[col.measure]) { cls += ' ' + safeClasses(pc.tones[col.measure]); }
      if (pc && pc.notes && pc.notes[col.measure]) { note = String(pc.notes[col.measure]); }
    }
    if (this.view.o.decorateCell && !loading) {
      deco = this.view.o.decorateCell({ row: r, col: c, columnId: col.id, column: col, value: value, text: text, kind: x.kind, entry: x.kind === 'pivot' ? x.entry : null,
        measure: col.measure || null, colKey: col.colKey || null, cell: x.kind === 'pivot' && m.answer ? m.answer.cells[x.entry.key + '|' + col.colKey] || null : null,
        data: x.kind === 'leaf' ? x.row : null, rowHeader: !!col.rowHeader });
      if (deco && deco.cls) { cls += ' ' + safeClasses(deco.cls); }
      if (deco && deco.title) { note = note ? note + '\n' + deco.title : String(deco.title); }
      if (deco && deco.style) { Object.keys(deco.style).forEach((k) => { if (DECO_STYLES.indexOf(k) >= 0 && deco.style[k]) { style[k] = String(deco.style[k]); } }); }
    }
    const blank = x.kind === 'pivot' && col.rowHeader && !loading && /^\(blank\)$/i.test(String(text || '').trim());   // an empty member: (Blank)
    if (x.kind === 'pivot' && col.rowHeader && !loading && !note) {                                     // the full label, its path
      note = x.entry.path && x.entry.path.length ? x.entry.path.map((p) => (p[1] === null || p[1] === undefined || p[1] === '' ? '(Blank)' : p[1])).join(' › ') : x.entry.label || null;
    }
    if (blank) { cls += ' dg-blank'; }
    const focused = k.focus && k.focus.row === r && k.focus.col === c;
    if (focused) { cls += ' dg-focus'; }
    if ((col.cellClass || col.cellStyle || col.cellRules) && !loading && (x.kind === 'leaf' || x.kind === 'group' || x.tree)) {
      const look = cellLook(col, value, x.row || {});
      if (look.cls) { cls += ' ' + look.cls; }
      Object.assign(style, look.style);
    }
    if (num && typeof value === 'number' && !total && !loading) {
      const rule = ruleFor(this.view.formats, { id: col.id, measure: col.measure, source: this.view.sourceOf(col) });
      if (rule) { const bg = cfBackground(rule, value, this.cfRange(d)); if (bg) { style['background-image'] = bg; cls += ' dg-cf'; } }
    }
    if (num && typeof value === 'number') {
      const f = k.flash.seen(k.rowKey + '|' + col.id, value);
      if (f) { cls += ' dg-flash-' + f.dir; style['animation-delay'] = (-f.age) + 'ms'; }
    }
    const leafRow = !loading && x.row && (x.kind === 'leaf' || x.tree) ? x.row : null;   // a leaf's row, or a tree node's own
    const drawn = leafRow && col.cellRenderer && !(deco && deco.content) ? col.cellRenderer({ value: value, text: text, row: leafRow, doc: doc }) : null;
    const drawnNone = drawn === null || drawn === undefined || drawn === '';
    // a cell that is only its text (no checkbox, twisty, chips, renderer, decoration or note mark) can be patched in place
    const plain = !k.first && !deco_has(deco) && !isMasked(value) && drawnNone && !(leafRow && (col.type === 'list' || isListValue(value))) && !blank;
    const attrs = { role: col.rowHeader ? 'rowheader' : 'gridcell', id: this.uid + '-r' + r + '-c' + c, 'aria-colindex': String(c + 1),
      'aria-selected': k.selected || m.selection.inRange(r, c) ? 'true' : null, 'aria-readonly': x.kind === 'leaf' && col.editable && !m.editing.canEdit(r, c) ? 'true' : null,
      title: note };
    const data = x.kind === 'pivot' && !col.rowHeader ? { r: String(r), c: String(c), cell: x.entry.key + '|' + col.colKey } : { r: String(r), c: String(c) };
    const spare = plain && k.old && k.old.firstChild && k.old.childNodes.length === 1 ? k.old : null;
    if (spare) { return this.patchCell(spare, cls, attrs, data, style, text); }
    const cell = h(doc, 'div', { cls: cls, attrs: attrs, data: data, style: style });
    if (plain) { cell._dgPlain = true; }
    if (k.first && !loading) {
      const depth = x.depth || 0;
      if (depth) { cell.style.paddingLeft = (8 + depth * 16) + 'px'; }
      if (this.view.checkboxes() && (m.idAt(r) !== null)) {
        const box = h(doc, 'input', { cls: 'dg-check', attrs: { type: 'checkbox', tabindex: '-1', 'aria-label': tg('Select row') }, data: { r: String(r) } });
        box.checked = !!k.selected;
        cell.appendChild(box);
      }
      const dt = k.first && this.detailOpts();
      if (dt && x.row && (x.kind === 'leaf' || x.tree) && !(dt.isMaster && !dt.isMaster(x.row))) {
        const open = this.openDetails.has(r);
        cell.appendChild(h(doc, 'button', { cls: 'dg-dt', text: open ? '▾' : '▸', data: { r: String(r) },
          attrs: { type: 'button', tabindex: '-1', 'aria-expanded': String(open), 'aria-label': (open ? tg('Close') : tg('Open')) + ' the details of this row' },
          on: { click: (ev) => { ev.stopPropagation(); this.setDetail(r); } } }));
      }
      if (k.expandable) { cell.appendChild(h(doc, 'span', { cls: 'dg-tw', text: k.expanded ? '−' : '+', attrs: { 'aria-hidden': 'true' }, data: { r: String(r) } })); }
      else if (m.pivotMode || (m.rowModel.groupBy && m.rowModel.groupBy.length) || m.rowModel.treeData) { cell.appendChild(h(doc, 'span', { cls: 'dg-tw dg-tw-none', attrs: { 'aria-hidden': 'true' } })); }
    }
    if (deco && deco.before && typeof deco.before === 'object' && deco.before.nodeType) { cell.appendChild(deco.before); }
    if (deco && deco.content && typeof deco.content === 'object' && deco.content.nodeType) {
      const box = h(doc, 'span', { cls: 'dg-text' });
      box.appendChild(deco.content);
      cell.appendChild(box);
    } else if (isMasked(value)) {                                           // a restricted value: the one chip, its words as the label
      cell.appendChild(maskChip(doc, value, { compact: true }));
    } else if (!drawnNone) {
      cell.appendChild(typeof drawn === 'string' ? h(doc, 'span', { cls: 'dg-text', text: drawn }) : drawn);
    } else if (leafRow && (col.type === 'list' || isListValue(value))) {
      // a list attribute: the first chip and a count badge; a click shows every value, growing down over the rows below
      const open = this.openLists.has(r + ':' + c);
      cell.classList.add('dg-list');
      if (open) { cell.classList.add('dg-list-open'); }                     // the row is taller: the chips sit in the cell, nothing is covered
      cell.appendChild(chipList(doc, value, { compact: true, expanded: open, label: col.headerName || col.field }));
    } else { cell.appendChild(h(doc, 'span', { cls: 'dg-text', text: text })); }
    if (blank) {
      const dim = x.entry.path && x.entry.path.length ? x.entry.path[x.entry.path.length - 1][0] : 'this level';
      cell.appendChild(h(doc, 'span', { cls: 'dg-blank-q', text: '?', attrs: { role: 'note', title: tg('(Blank): the rows with no {name} value are kept here, so every total above stays complete', { name: dim }) } }));
    }
    if (deco && deco.after !== undefined && deco.after !== null && deco.after !== '') {
      cell.appendChild(typeof deco.after === 'object' && deco.after.nodeType ? deco.after : h(doc, 'span', { cls: 'dg-after', text: String(deco.after) }));
    }
    return cell;
  }

  /**
   * @private a plain cell taken out of view, made the cell (r, c) is: its class, style, attributes and text set again
   * @returns {Element} the same element
   */
  patchCell(cell, cls, attrs, data, style, text) {
    cell.className = cls;
    cell.style.cssText = '';
    Object.keys(style).forEach((p) => { cell.style.setProperty(p, style[p]); });
    CELL_ATTRS.forEach((a) => { if (attrs[a] !== null && attrs[a] !== undefined && attrs[a] !== false) { cell.setAttribute(a, String(attrs[a])); } else { cell.removeAttribute(a); } });
    cell.dataset.r = data.r;
    cell.dataset.c = data.c;
    if (data.cell !== undefined) { cell.dataset.cell = data.cell; } else { delete cell.dataset.cell; }
    const span = cell.firstChild;
    if (span.textContent !== text) { span.textContent = text; }
    return cell;
  }

  /** @private the figures of a column's leaf cells, for its conditional format (measured once per change of the data) */
  cfRange(d) {
    const key = d.col.id;
    if (this.cfCache.has(key)) { return this.cfCache.get(key); }
    const m = this.model, n = Math.min(m.rowCount(), CF_SCAN), vals = [];
    if (!(m.pivotMode && (d.col.kind === 'total' || d.col.kind === 'grand'))) {
      for (let r = 0; r < n; r++) {
        const x = m.rowAt(r);
        if (!x || (x.kind === 'pivot' ? (x.entry.kind !== 'node' || x.entry.expandable) : x.kind !== 'leaf')) { continue; }
        vals.push(m.cellValue(r, d.i));
      }
    }
    const range = figureRange(vals);
    this.cfCache.set(key, range);
    return range;
  }

  /**
   * Scrolls so the focused cell is in view (after the keys moved it).
   * @returns {void}
   */
  scrollToFocus() {
    const m = this.model, f = m.navigator.focus;
    if (!f) { return; }
    const vp = m.viewport, rh = vp.rowHeight;
    const top = this.scroller.scrollTop, room = vp.height;
    const real = vp.rowTop(f.row), tall = vp.heightOf(f.row);
    if (vp.contentHeight() <= vp.maxScrollHeight) {
      // sticky group rows cover the top of the body: a row scrolled up to stays below them (the chain of a row at the top is as long as its depth)
      const x = this.view.o.stickyGroups && !m.pivotMode ? m.rowAt(f.row) : null, cover = x && typeof x.depth === 'number' ? x.depth * rh : 0;
      if (real - cover < top) { this.scroller.scrollTop = Math.max(0, real - cover); } else if (real + tall > top + room) { this.scroller.scrollTop = real + tall - room; }
    } else if (vp.scrollToRow(f.row) !== null) { this.scroller.scrollTop = vp.scrollTop; }
    const disp = this.view.displayColumns(), d = disp.byIndex[f.col];
    if (d && d.pane === 'center') {
      const left = disp.offs[disp.center.indexOf(d)], vis = this.scroller.clientWidth - disp.leftW - disp.rightW, sg = this.view.rtl ? -1 : 1, sl = this.scroller.scrollLeft * sg;
      if (left < sl) { this.scroller.scrollLeft = left * sg; } else if (left + d.width > sl + vis) { this.scroller.scrollLeft = (left + d.width - vis) * sg; }
    }
  }

  /**
   * Stops listening (the grid is destroyed).
   * @returns {void}
   */
  destroy() {
    this.doc.defaultView.removeEventListener('mouseup', this.onUp);
    if (this.frame) { this.doc.defaultView.cancelAnimationFrame(this.frame); this.frame = 0; }
    this.scroller.removeAttribute('data-dg-drawing');
  }
}

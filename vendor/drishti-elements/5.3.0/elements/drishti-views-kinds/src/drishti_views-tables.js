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
/* The table kinds: table (a document table of cells the producer formatted: sort by a column, a filter box, rows a page at a time, rows
   with children opened and closed, a level's own column heads, subtotals and a total), ladder (the same, the current row marked) and
   pivot (a pivot the producer aggregated: nested rows by their path, the column and grand totals, heat over the values). Sorting reads
   a numeric column's text as a number; nothing is computed or formatted beyond that order. A row with a pick raises the handle's pick
   event (a click or Enter). A patch that replaces the panel keeps the sort, the filter and what was opened.
   With the host's tableTools (paint options): filters puts a funnel on each column heading (the column's values with their counts, a
   search, Select all, and on a number column a condition such as "> 1m" or "<= 250k"; the filters combine across columns and with the
   filter box, and a parent row stays when a child passes); chart opens the rows as shown (filtered, sorted) as a chart in a dialog beside
   the table (drishti-chart's TableChart). */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount, passes, isMasked, maskLabel } from '../../drishti-values/src/drishti_index.js';
import { defineKind } from '../../drishti-views-core/src/drishti_index.js';
import { drawCell, say } from '../../drishti-views-core/src/drishti_index.js';
import { marksOf, hasEffects, clickable } from '../../drishti-views-core/src/drishti_index.js';
import { drawnCell, drawsOf } from '../../drishti-views-core/src/drishti_index.js';
import { PRESENTS, tbtn, keysInPage } from '../../drishti-views-core/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

/** Rows drawn at first, and added by each "Show more". */
export const PAGE_ROWS = 100;

/** The text of a cell for sort, search, condition and chart: a masked cell (contract 1.3) reads as '' whatever text the producer sent. */
export const textOf = (c) => (c && !isMasked(c.masked) && typeof c.text === 'string' ? c.text : '');
/** What a cell is called where a person reads it (a funnel value, a row's aria-label): the mask's words for a masked cell, else its text. */
export const labelOf = (c) => (c && isMasked(c.masked) ? maskLabel(c.masked) : textOf(c));

/**
 * The number a formatted text shows ("1,234.5", "-4.2%", "(1,200)", "12.3m"), or NaN: the order of a numeric column.
 * @param {string} t
 * @returns {number}
 */
export function numberOfText(t) {
  let s = String(t || '').trim();
  if (!s) { return NaN; }
  const neg = /^\(.*\)$/.test(s) || /^[−-]/.test(s);
  s = s.replace(/[(),\s−+-]/g, '');
  const m = /^[^\d.]*([\d.]+)\s*([kmbt%]?)/i.exec(s);
  if (!m) { return NaN; }
  const scale = { k: 1e3, m: 1e6, b: 1e9, t: 1e12 }[m[2].toLowerCase()] || 1;
  const n = parseFloat(m[1]) * scale;
  return neg ? -n : n;
}

const BLANK = '\u0000';
const CONDITION = /^\s*(>=|<=|≥|≤|!=|≠|<>|>|<|=)?\s*(.+?)\s*$/;
const OPS = { '>': 'gt', '<': 'lt', '>=': 'gte', '≥': 'gte', '<=': 'lte', '≤': 'lte', '=': 'equals', '!=': 'notEquals', '≠': 'notEquals', '<>': 'notEquals' };

/**
 * A number column's condition as drishti-core's filter model ("> 1m", "<= 250k", "= 0", "1.5m"), or null when it is not one.
 * @param {string} t
 * @returns {?{type: string, op: string, value: number}}
 */
export function parseCondition(t) {
  const m = CONDITION.exec(String(t || ''));
  if (!m) { return null; }
  const n = numberOfText(m[2]);
  return isNaN(n) ? null : { type: 'number', op: OPS[m[1] || '='], value: n };
}

/**
 * Whether a cell passes a column's filter (tableTools.filters): the values kept (a set of texts, BLANK for an empty cell), a number condition, or both.
 * @param {string} text the cell's text for a condition (a masked cell: '')
 * @param {boolean} numeric whether the column is a number column
 * @param {?{keep?: Set<string>, cond?: Object}} f the column's filter
 * @param {string} [shown] what the cell is called in the funnel (a masked cell: the mask's words); the text when omitted
 * @returns {boolean}
 */
export function cellPasses(text, numeric, f, shown) {
  if (!f) { return true; }
  const t = String(text || '').trim();
  if (f.keep && !f.keep.has((shown === undefined ? t : String(shown).trim()) || BLANK)) { return false; }
  if (f.cond) { const n = numeric ? numberOfText(t) : NaN; return !isNaN(n) && passes(n, f.cond); }
  return true;
}

/** One table, drawn again from its state (sort, filter, open rows, rows shown) when the data or the state changes. */
class TableView {
  constructor(body, panel, ctx, o) {
    this.ctx = ctx;
    this.o = o;
    this.sort = null;
    this.query = '';
    this.open = new Map();
    this.shown = PAGE_ROWS;
    this.chosen = new Set();                                     // select: multi (contract 1.4): the keys of the rows ticked
    this.cf = new Map();                                         // a column's index to its filter (tableTools.filters), kept through patches
    this.hide = new Set();                                       // tableTools.menus: the columns hidden, and the last column pinned (-1: none)
    this.pin = -1;
    const doc = ctx.doc;
    this.box = h(doc, 'div', { cls: 'dv-table' + (o.ladder ? ' dv-ladder' : '') });
    this.filter = h(doc, 'input', { cls: 'dv-filter', attrs: { type: 'search', 'aria-label': say(ctx.messages, 'filterRows'), placeholder: say(ctx.messages, 'filterRows') },
      on: { input: () => { this.query = this.filter.value.trim().toLowerCase(); this.shown = PAGE_ROWS; this.drawRows(); } } });
    this.count = h(doc, 'span', { cls: 'dv-count', attrs: { 'aria-live': 'polite' } });
    this.clearBtn = tbtn(doc, { cls: 'dv-tool-btn dv-cf-clear', text: say(ctx.messages, 'clearFilters'), attrs: { type: 'button' }, on: { click: () => { this.cf.clear(); this.shown = PAGE_ROWS; this.drawHead(); this.drawRows(); } } });
    this.chartBtn = tbtn(doc, { cls: 'dv-tool-btn dv-chart-btn', text: say(ctx.messages, 'chartTable'), attrs: { type: 'button', 'data-chart-table': '', title: say(ctx.messages, 'chartTableTitle') },
      on: { click: () => this.chart() } });
    this.bar = h(doc, 'div', { cls: 'dv-table-bar', attrs: { role: 'search', 'aria-label': say(ctx.messages, 'filterRows') } }, [this.filter, this.count, h(doc, 'span', { cls: 'dv-sp' }), this.clearBtn, this.chartBtn]);
    this.table = h(doc, 'table', { cls: 'dv-tbl' });
    this.thead = h(doc, 'thead');
    this.tbody = h(doc, 'tbody');
    this.tfoot = h(doc, 'tfoot');
    this.cap = h(doc, 'caption', { cls: 'drishti-visually-hidden' });
    this.table.append(this.cap, this.thead, this.tbody, this.tfoot);
    this.scroll = h(doc, 'div', { cls: 'dv-tbl-scroll', attrs: { tabindex: '0', role: 'region', 'aria-label': panel.title || panel.id } }, [this.table]);
    this.more = tbtn(doc, { cls: 'dv-more-btn', attrs: { type: 'button' }, on: { click: () => { this.shown += PAGE_ROWS; this.drawRows(); } } });
    this.note = h(doc, 'p', { cls: 'dv-more' });
    this.box.append(this.bar, this.scroll, this.more, this.note);
    this.tbody.addEventListener('click', (e) => this.onPick(e));
    this.scroll.addEventListener('keydown', (e) => this.onKey(e));
    body.appendChild(this.box);
    this.update(panel);
  }

  update(panel) {
    this.panel = panel;
    const d = panel.data || {};
    this.d = d;
    this.multi = panel.select === 'multi' && !(this.ctx.readOnly && this.ctx.readOnly());      // a past view shows no checkboxes
    this.marks = new Map();                                      // a row that carries effects (contract 1.2) to its place among the marks
    marksOf(panel).forEach((m, i) => { if (hasEffects(m)) { this.marks.set(m, i); } });
    this.columns = list(d.columns).length ? list(d.columns).map(String) : (list(d.levels)[0] && list(list(d.levels)[0].columns)) || [];
    this.numeric = list(d.numeric);
    const acts = (rows) => rows.some((r) => r && typeof r === 'object' && (list(r.actions).length || acts(list(r.children))));
    this.hasActs = d.rowActions === true || acts(list(d.rows));
    this.cap.textContent = d.caption || '';
    const place = this.ctx.place ? this.ctx.place(panel.id) : null;
    this.wraps = this.columns.map((c) => !!place && Array.isArray(place.wrap) && place.wrap.indexOf(c) >= 0);   // layout.place wrap: header labels of the free-text columns that wrap
    this.draws = drawsOf(place, this.columns);                    // layout.place draw hints: a column's cells drawn (spark, bullet, strip, chip, toned)
    const cap = place && Number.isInteger(place.rows) && place.rows > 0 ? place.rows : 0;
    this.scroll.classList.toggle('dv-rows-cap', cap > 0);         // layout.place rows: at most that many rows in the box, then it scrolls inside
    if (cap) { this.scroll.style.setProperty('--dv-show-rows', String(cap)); } else { this.scroll.style.removeProperty('--dv-show-rows'); }
    this.expandDepth = Number.isInteger(d.expand) ? d.expand : 0;
    this.filter.hidden = d.search === false || !list(d.rows).length;                    // on unless the producer says search: false
    this.chartBtn.hidden = !(this.ctx.tools || {}).chart;
    this.cf.forEach((f, i) => { if (i >= this.columns.length) { this.cf.delete(i); } });
    if (this.multi) { const known = new Set(this.rowKeys(true)); this.chosen.forEach((k) => { if (!known.has(k)) { this.chosen.delete(k); } }); }   // a rebind that drops rows drops their ticks
    else { this.chosen.clear(); }
    this.drawHead();
    this.drawRows();
    this.report();
    while (this.tfoot.firstChild) { this.tfoot.removeChild(this.tfoot.firstChild); }
    if (d.total && typeof d.total === 'object') { this.tfoot.appendChild(this.row(d.total, 0, 'dv-total', 'th')); }
    this.note.textContent = typeof d.more === 'string' ? d.more : '';
    this.note.hidden = !this.note.textContent;
  }

  drawHead() {
    const doc = this.ctx.doc, tr = h(doc, 'tr');
    if (this.multi) {
      this.all = h(doc, 'input', { attrs: { type: 'checkbox', 'aria-label': say(this.ctx.messages, 'selectAllLoaded'), 'data-select-all': '' }, on: { change: () => this.chooseAll(this.all.checked) } });
      tr.appendChild(h(doc, 'th', { cls: 'dv-sel', attrs: { scope: 'col' } }, [h(doc, 'label', { cls: 'dv-sel-hit' }, [this.all])]));
    }
    this.columns.forEach((c, i) => {
      const dir = this.sort && this.sort.col === i ? this.sort.dir : null;
      const btn = tbtn(doc, { cls: 'dv-sort', text: c, attrs: { type: 'button', title: say(this.ctx.messages, 'sortBy', { label: c }) },
        on: { click: () => { this.sort = { col: i, dir: dir === 'ascending' ? 'descending' : 'ascending' }; this.drawHead(); this.drawRows(); } } });
      const funnel = (this.ctx.tools || {}).filters ? tbtn(doc, { cls: 'dv-funnel' + (this.cf.has(i) ? ' dv-on' : ''), text: '⏷',
        attrs: { type: 'button', 'data-funnel': String(i), 'aria-haspopup': 'dialog', 'aria-pressed': this.cf.has(i) ? 'true' : 'false', 'aria-label': say(this.ctx.messages, 'filterColumn', { label: c }), title: say(this.ctx.messages, 'filterColumn', { label: c }) },
        on: { click: (e) => this.menu(i, e.currentTarget) } }) : null;
      const hm = (this.ctx.tools || {}).menus ? tbtn(doc, { cls: 'dv-hmenu', text: '\u2630', attrs: { type: 'button', 'data-hmenu': String(i), 'aria-haspopup': 'menu', 'aria-label': say(this.ctx.messages, 'columnMenu', { label: c }) },
        on: { click: (e) => this.hmenu(i, e.currentTarget) } }) : null;
      if (this.hide.has(i)) { return; }
      tr.appendChild(h(doc, 'th', { cls: [this.numeric[i] ? 'dv-num' : '', this.wraps[i] ? 'dv-wrap' : '', i <= this.pin ? 'dv-pin' : ''].filter(Boolean).join(' ') || null, attrs: { scope: 'col', 'aria-sort': dir || null } }, [btn, funnel, hm]));
    });
    if (this.hasActs) { tr.appendChild(h(doc, 'th', { cls: 'dv-ra', attrs: { scope: 'col' } }, [h(doc, 'span', { cls: 'drishti-visually-hidden', text: say(this.ctx.messages, 'rowActions') })])); }
    this.clearBtn.hidden = !this.cf.size;
    this.bar.hidden = this.filter.hidden && this.chartBtn.hidden && this.clearBtn.hidden;
    while (this.thead.firstChild) { this.thead.removeChild(this.thead.firstChild); }
    this.thead.appendChild(tr);
  }

  /** The rows in order: sorted among their siblings, filtered (a parent stays when a child matches, and opens). */
  ordered(rows) {
    const s = this.sort;
    if (!s) { return rows; }
    const num = !!this.numeric[s.col], sign = s.dir === 'descending' ? -1 : 1;
    const key = (r) => textOf(list(r && r.cells)[s.col]);
    return rows.slice().sort((a, b) => {
      if (num) {
        const x = numberOfText(key(a)), y = numberOfText(key(b));
        if (isNaN(x) || isNaN(y)) { return isNaN(x) - isNaN(y); }
        return (x - y) * sign;
      }
      return key(a).localeCompare(key(b), undefined, { numeric: true }) * sign;
    });
  }

  matches(r) {
    if (!this.query && !this.cf.size) { return true; }
    const cells = list(r.cells);
    const own = (!this.query || cells.some((c) => textOf(c).toLowerCase().indexOf(this.query) >= 0))
      && Array.from(this.cf).every(([i, f]) => cellPasses(textOf(cells[i]), !!this.numeric[i], f, labelOf(cells[i])));
    return own || list(r.children).some((k) => this.matches(k));
  }

  /** @private every row's cells, children too (the values a funnel lists) */
  allRows() {
    const out = [], walk = (rows) => rows.forEach((r) => { if (r && typeof r === 'object') { out.push(r); walk(list(r.children)); } });
    walk(list(this.d.rows));
    return out;
  }

  /** A column's funnel menu (values with counts, a condition on a number column, OK, Clear, Cancel): drawn by the makers part, loaded the first time a funnel is opened. */
  menu(col, opener) {
    this.ctx.part('makers').then((M) => M.columnMenu(this, col, opener)).catch((e) => this.ctx.emit('error', { code: 'view.menu', error: e }));
  }

  /** A column's menu (sort, hide, pin: tableTools.menus), drawn by the makers part, loaded the first time one is opened. */
  hmenu(col, opener) {
    this.ctx.part('tabletools').then((M) => M.headMenu(this, col, opener)).catch((e) => this.ctx.emit('error', { code: 'view.menu', error: e }));
  }

  /** @private the rows as shown (filtered and sorted, every page), opened as a chart (tableTools.chart) */
  chart() {
    const rows = this.ordered(list(this.d.rows)).filter((r) => r && typeof r === 'object' && this.matches(r)).map((r) => list(r.cells).map(textOf));
    return this.ctx.chartTable({ title: this.panel.title || '', columns: this.columns.slice(), rows: rows }, this.chartBtn).catch(() => null);   // silent: chartTable already emitted the view's error event
  }

  drawRows() {
    const doc = this.ctx.doc, out = [];
    let all = 0, count = 0;
    const walk = (rows, depth, prefix) => {
      this.ordered(rows).forEach((r, i) => {
        if (!r || typeof r !== 'object' || !this.matches(r)) { return; }
        if (depth === 0) { all++; if (all > this.shown) { return; } }
        count++;
        const id = typeof r.path === 'string' && r.path ? r.path : prefix + i;
        const kids = list(r.children);
        const open = kids.length && (this.query ? true : (this.open.has(id) ? this.open.get(id) : depth < this.expandDepth));
        out.push(this.row(r, depth, null, 'td', kids.length ? { id: id, open: open } : null, id));
        if (open) {
          const lv = list(this.d.levels)[depth + 1];
          if (lv && list(lv.columns).length) { out.push(this.subHead(lv, depth + 1)); }
          walk(kids, depth + 1, id + '/');
          if (r.kidsTotal && typeof r.kidsTotal === 'object') { out.push(this.row(r.kidsTotal, depth + 1, 'dv-subtotal', 'td')); }
        }
      });
    };
    walk(list(this.d.rows), 0, '');
    while (this.tbody.firstChild) { this.tbody.removeChild(this.tbody.firstChild); }
    out.forEach((tr) => this.tbody.appendChild(tr));
    this.box.classList.toggle('dv-tbl-none', !count);
    if (!count) { this.tbody.appendChild(h(doc, 'tr', { cls: 'dv-empty-row' }, [h(doc, 'td', { text: this.d.emptyLabel || say(this.ctx.messages, 'noData'), attrs: { colspan: String(Math.max(1, this.columns.length) + (this.multi ? 1 : 0) + (this.hasActs ? 1 : 0)) } })])); }
    const left = all - Math.min(all, this.shown);
    this.more.hidden = left <= 0;
    this.more.textContent = say(this.ctx.messages, 'showMore', { count: formatCount(Math.min(left, PAGE_ROWS)) });
    this.syncAll();
    if (this.pin >= 0) { this.ctx.part('tabletools').then((M) => M.freeze(this)).catch((err) => { this.count.textContent = say(this.ctx.messages, 'partFailed', { reason: (err && err.message) || 'unknown' }); }); }
    this.count.textContent = this.query ? say(this.ctx.messages, 'rowsMatch', { count: formatCount(all) }) : '';
  }

  subHead(level, depth) {
    const doc = this.ctx.doc;
    return h(doc, 'tr', { cls: 'dv-sub-h', style: { '--dv-depth': String(depth) } }, list(level.columns).map((c, i) => h(doc, 'th', { text: String(c), cls: list(level.numeric)[i] ? 'dv-num' : null, attrs: { scope: 'col' } })));
  }

  row(r, depth, cls, tag, tree, key) {
    const doc = this.ctx.doc, cells = list(r.cells);
    const picks = typeof r.pick === 'string' && r.pick, mark = this.marks.get(r), evr = typeof r.ev === 'string' && r.ev, dr = Number.isInteger(r.drill) ? r.drill : -1;   // drill: a row the drill view opens (its place)
    const dk = keysInPage(this.panel) ? (typeof r.key === 'string' ? r.key : r.path) : null;          // contract 1.13: the row's key in the page (data-dv-key)
    const tr = h(doc, 'tr', { cls: [cls, r.highlight ? 'dv-hl' : '', picks || mark !== undefined || dr >= 0 ? 'dv-pick' : ''].filter(Boolean).join(' ') || null,
      attrs: { 'aria-current': r.highlight && this.o.ladder ? 'true' : null, tabindex: picks || evr || mark !== undefined || dr >= 0 || (this.multi && key !== undefined) ? '0' : null, title: typeof r.crumb === 'string' ? r.crumb : null },
      data: Object.assign({ depth: String(depth) }, picks ? { pick: r.pick } : {}, evr ? { ev: r.ev } : {}, typeof r.path === 'string' && r.path ? { path: r.path } : {}, mark !== undefined ? { mark: String(mark) } : {}, dr >= 0 ? { drow: String(dr) } : {}, typeof dk === 'string' && dk ? { dvKey: dk } : {}),
      style: { '--dv-depth': String(depth) } });
    const n = Math.max(cells.length, this.columns.length);
    if (this.multi) {                                               // the first column: a core-styled checkbox with a 44 px hit area
      const td = h(doc, 'td', { cls: 'dv-sel' });
      if (key !== undefined) {
        const label = labelOf(cells[0]), on = this.chosen.has(key);
        const box = h(doc, 'input', { attrs: { type: 'checkbox', 'aria-label': say(this.ctx.messages, 'selectRow', { label: label }), 'data-select-row': key, checked: on ? '' : null },
          on: { change: () => this.choose(key, box.checked) } });
        box.checked = on;
        td.appendChild(h(doc, 'label', { cls: 'dv-sel-hit' }, [box]));
        if (on) { tr.setAttribute('aria-selected', 'true'); }
      }
      tr.appendChild(td);
    }
    for (let i = 0; i < n; i++) {
      if (this.hide.has(i)) { continue; }
      const td = h(doc, i === 0 && tag === 'th' ? 'th' : 'td', { cls: [this.numeric[i] ? 'dv-num' : '', this.wraps[i] ? 'dv-wrap' : '', i <= this.pin ? 'dv-pin' : ''].filter(Boolean).join(' ') || null, attrs: i === 0 && tag === 'th' ? { scope: 'row' } : null });
      if (i === 0 && tree) {
        const label = labelOf(cells[0]);
        td.appendChild(tbtn(doc, { cls: 'dv-twisty', text: tree.open ? '▾' : '▸',
          attrs: { type: 'button', 'aria-expanded': tree.open ? 'true' : 'false', 'aria-label': say(this.ctx.messages, tree.open ? 'collapseRow' : 'expandRow', { label: label }) },
          on: { click: (e) => { e.stopPropagation(); this.open.set(tree.id, !tree.open); this.drawRows(); } } }));
      }
      const cell = this.draws && this.draws[i] && tag === 'td' ? drawnCell(this.ctx, cells[i], this.draws[i], 'table') : drawCell(this.ctx, cells[i], 'span');
      td.appendChild(cell);
      if (i === 0 && dr >= 0 && r.kids) { td.appendChild(h(doc, 'span', { cls: 'dv-dr-n', text: ' ' + formatCount(r.kids) + ' ▸', attrs: { 'aria-hidden': 'true' } })); }
      if (!this.wraps[i] && cell.textContent && !td.title) { td.title = cell.textContent; }      // a cell the width cuts reads in full on hover
      tr.appendChild(td);
    }
    if (this.hasActs) {
      const td = h(doc, 'td', { cls: 'dv-ra' });
      if (list(r.actions).length) { this.ctx.part('pages').then((P) => P.rowActions(this.ctx, String(this.panel.id), td, r.actions)).catch((err) => { td.textContent = say(this.ctx.messages, 'partFailed', { reason: (err && err.message) || 'unknown' }); }); }
      tr.appendChild(td);
    }
    return tr;
  }

  /** @private every row key, in the order shown, that the filter lets through (the rows loaded) */
  rowKeys(all) {
    const out = [];
    const walk = (rows, prefix) => this.ordered(rows).forEach((r, i) => {
      if (!r || typeof r !== 'object' || (!all && !this.matches(r))) { return; }
      const id = typeof r.path === 'string' && r.path ? r.path : prefix + i;
      out.push(id);
      walk(list(r.children), id + '/');
    });
    walk(list(this.d.rows), '');
    return out;
  }

  /** @private a row is ticked or not (the key is the row's path, else its place) */
  choose(key, on) {
    if (on) { this.chosen.add(key); } else { this.chosen.delete(key); }
    const tr = Array.from(this.tbody.querySelectorAll('input[data-select-row]')).filter((b) => b.getAttribute('data-select-row') === key).map((b) => b.closest('tr'))[0];
    if (tr) { if (on) { tr.setAttribute('aria-selected', 'true'); } else { tr.removeAttribute('aria-selected'); } }       // the box keeps the focus: no redraw
    this.report();
  }

  /** @private the select-all box: every loaded row (those the filter lets through) */
  chooseAll(on) {
    this.rowKeys(false).forEach((k) => { if (on) { this.chosen.add(k); } else { this.chosen.delete(k); } });
    this.report();
    this.drawRows();
  }

  /** @private the header box follows the rows ticked among those loaded */
  syncAll() {
    if (!this.multi || !this.all) { return; }
    const shown = this.rowKeys(false), n = shown.filter((k) => this.chosen.has(k)).length;
    this.all.checked = shown.length > 0 && n === shown.length;
    this.all.indeterminate = n > 0 && n < shown.length;
  }

  /** @private tells the painter the selection (keys in the order shown) and sets the header box */
  report() {
    if (!this.multi) { return; }
    const keys = this.rowKeys(true).filter((k) => this.chosen.has(k));
    this.syncAll();
    if (this.ctx.setSelection) { this.ctx.setSelection(this.panel.id, keys); }
  }

  /** @private the keys of a table: Enter, or Space on a row, picks it (Space ticks a row with a box); Up, Down, Home and End move between the rows that can be picked, the region itself takes the first */
  onKey(e) {
    const k = e.key, t = e.target, rows = Array.from(this.tbody.querySelectorAll('tr[tabindex="0"]')), at = rows.indexOf(t), n = rows.length - 1, up = k === 'ArrowUp' || k === 'End';
    if (k === 'Enter') { this.onPick(e); } else if (k === ' ' && at >= 0) {
      const box = t.querySelector('input[data-select-row]');
      e.preventDefault();
      if (box) { box.click(); } else { this.onPick(e); }
    } else if (/^(ArrowDown|ArrowUp|Home|End)$/.test(k) && n >= 0 && (t === this.scroll || at >= 0)) {
      e.preventDefault();
      rows[at < 0 ? (up ? n : 0) : Math.max(0, Math.min(n, k === 'Home' ? 0 : k === 'End' ? n : at + (up ? -1 : 1)))].focus();
    }
  }

  onPick(e) {
    const tr = e.target && e.target.closest ? e.target.closest('tr[data-pick], tr[data-mark], tr[data-drow]') : null;
    if (!tr || (e.target.closest('button, a, label, input') && e.type === 'click')) { return; }
    if (tr.hasAttribute('data-drow') && this.o.onDrill) { this.o.onDrill(Number(tr.getAttribute('data-drow'))); return; }
    if (tr.hasAttribute('data-pick')) { this.ctx.emit('pick', { panel: this.panel.id, pick: tr.getAttribute('data-pick'), ev: tr.getAttribute('data-ev') || null }); }
    if (tr.hasAttribute('data-mark')) { this.ctx.fire(String(this.panel.id), 'row-click', Number(tr.getAttribute('data-mark'))); }
  }

  dispose() { if (this.popup) { this.popup.close(); } if (this.multi && this.ctx.setSelection) { this.ctx.setSelection(this.panel.id, []); } this.box.remove(); }
}

/**
 * A table drawn into a body (the drill table draws one per level): sort, filter box, paging; `onDrill(place)` is called for a row that carries `drill`.
 * @param {HTMLElement} body
 * @param {Object} panel a PanelView of kind table
 * @param {Object} ctx the painter's context
 * @param {{ladder?: boolean, onDrill?: function(number): void}} [o]
 * @returns {{update: function(Object): void, dispose: function(): void}}
 */
export function tableView(body, panel, ctx, o) { return new TableView(body, panel, ctx, o || {}); }

/**
 * The presentation layout.place asks of a table panel (tiles, line, chips), or null: drawn as a table.
 * @param {Object} ctx the paint's context (its place)
 * @param {Object} panel the specification's PanelView
 * @returns {?string}
 */
export function presentOf(ctx, panel) {
  const at = ctx && ctx.place ? ctx.place(panel.id) : null;
  return panel && panel.kind === 'table' && at && PRESENTS.indexOf(at.present) >= 0 ? at.present : null;
}

/** The Pivot button of a table that names its pivot source, when the host answers an address for it (options.links.pivot). */
function pivotButton(body, panel, ctx) {
  const src = panel.data && panel.data.pivot && typeof panel.data.pivot.source === 'string' ? panel.data.pivot.source : '', href = src ? ctx.pivotHref(src) : null;
  if (!href) { return null; }
  const a = h(ctx.doc, 'a', { cls: 'dv-btn dv-pivot', text: say(ctx.messages, 'pivot'), attrs: { href: href, title: say(ctx.messages, 'pivotTitle', { title: panel.title || panel.id }) } });
  a.addEventListener('click', () => ctx.emit('pivot', { panel: String(panel.id), source: src }));
  const p = h(ctx.doc, 'p', { cls: 'dv-pivot-open' }, [a]);
  body.appendChild(p);
  return p;
}

/** A kind a lazy part draws (the drill table of the makers part, the pivot of the tabletools part): the body is aria-busy and 'drawn' is emitted once the part has drawn it, so a reader that waits for the view to settle sees its cells. */
function lazyKind(make, code, body, panel, ctx, part) {
  let drawn = null, gone = false, latest = panel;
  body.setAttribute('aria-busy', 'true');
  ctx.part((part || 'makers')).then((M) => Promise.resolve(M[make](body, latest, ctx)).then((d) => { if (gone) { d.dispose(); } else { drawn = d; ctx.emit('drawn', { panel: String(panel.id), kind: panel.kind }); } })).catch((e) => ctx.emit('error', { code: code, error: e })).then(() => body.removeAttribute('aria-busy'));
  return { update(p) { latest = p; if (drawn) { drawn.update(p); } }, dispose() { gone = true; if (drawn) { drawn.dispose(); } } };
}

/** A table whose Sutra says levels: one level at a time (breadcrumb, Esc up, parent facts), drawn by the makers part. */
const drillKind = (body, panel, ctx) => lazyKind('drill', 'view.drill', body, panel, ctx);

/** Whether a table's rows can be drawn as a tree: some row has children, none carries a pick, event, drill place or row actions, and the panel is not a multi selection. */
const treeable = (panel) => {
  let kids = false, plain = false;
  const walk = (rows) => list(rows).forEach((r) => { if (r && typeof r === 'object') { kids = kids || list(r.children).length > 0; plain = plain || !!(r.pick || r.ev || Number.isInteger(r.drill) || list(r.actions).length); walk(r.children); } });
  walk(panel.data && panel.data.rows);
  return kids && !plain && panel.select !== 'multi';
};

const tableKind = (ladder) => ({ paint: (body, panel, ctx) => {
  if (!ladder && list(panel.data && panel.data.levels).length) { return drillKind(body, panel, ctx); }
  const how = ladder ? null : presentOf(ctx, panel), treed = !ladder && !how && ctx.tools.tree && treeable(panel);       // tableTools.tree: rows with children as the tree grid or the org chart
  if (how) { return lazyKind('present', 'view.present', body, panel, ctx, 'dense'); }
  const inst = treed ? lazyKind('treeTable', 'view.tree', body, panel, ctx, 'tabletools') : new TableView(body, panel, ctx, { ladder: ladder });
  const btn = pivotButton(body, panel, ctx);
  if (!btn) { return inst; }
  return { update: (p) => { if (typeof inst.update === 'function') { inst.update(p); } }, dispose: () => { btn.remove(); inst.dispose(); }, instance: inst };
} });

/* ---- pivot: rows nested by their path, totals, heat (drawn by the tabletools part, loaded the first time a view has a pivot) ---- */
const pivotKind = { paint: (body, panel, ctx) => lazyKind('pivot', 'view.pivot', body, panel, ctx, 'tabletools') };

defineKind('table', tableKind(false));
defineKind('ladder', tableKind(true));
defineKind('pivot', pivotKind);

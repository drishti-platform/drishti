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
/* The drill table (a table whose Sutra says levels): one level at a time, as the server's drill macro draws it: a breadcrumb, an Up button
   (Esc goes up too), the parent row's values, the level's count and total, "No rows" for an empty level. Each level is a table of its own
   (sorted, filtered and paged like any table: drishti-views' TableView); a row that opens carries its child count. The painter raises
   `drill` with the panel and the level's address ("1.6": the row places from the top) so a host can keep it in its address; a host that
   keeps one answers options.drillAt(panelId) with the address to open first. Drawn by the makers part. */
import { h, buttonEl, tx } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount } from '../../drishti-values/src/drishti_index.js';
import { say } from '../../drishti-views-core/src/drishti_index.js';
import { tableView, cellText } from '../../drishti-views-kinds/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

const isObj = (x) => !!x && typeof x === 'object';

class DrillView {
  constructor(body, panel, ctx) {
    this.ctx = ctx;
    this.box = h(ctx.doc, 'div', { cls: 'dv-drill', on: { keydown: (e) => { if ((e.key === 'Escape' || e.key === 'Backspace') && this.path.length && !(e.target && /^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName))) { e.preventDefault(); this.up(); } } } });
    this.path = [];
    this.inner = null;
    body.appendChild(this.box);
    const at = typeof ctx.drillAt === 'function' ? String(ctx.drillAt(String(panel.id)) || '') : '';
    this.start = at ? at.split('.').map(Number).filter((n) => Number.isInteger(n) && n >= 0) : [];
    this.update(panel);
  }

  update(panel) {
    this.panel = panel;
    this.d = panel.data || {};
    if (this.start) { this.path = this.start; this.start = null; }
    let rows = list(this.d.rows), keep = [];
    for (const i of this.path) { const r = rows[i]; if (!isObj(r)) { break; } keep.push(i); rows = list(r.children); }
    this.path = keep;
    this.draw();
  }

  /** @private the rows opened along the path, from the top */
  trail() {
    const out = [];
    let rows = list(this.d.rows);
    this.path.forEach((i) => { const r = rows[i]; out.push(r); rows = list(r && r.children); });
    return out;
  }

  go(path) {
    this.path = path;
    this.draw();
    this.ctx.emit('drill', { panel: String(this.panel.id), path: path.join('.'), depth: path.length });
    const first = this.box.querySelector('tr[tabindex="0"], .dv-tbl-scroll');
    if (first && first.focus) { first.focus(); }
  }

  up() { if (this.path.length) { this.go(this.path.slice(0, -1)); } }

  draw() {
    const ctx = this.ctx, doc = ctx.doc, m = ctx.messages, d = this.d, levels = list(d.levels), trail = this.trail();
    if (this.inner) { this.inner.dispose(); this.inner = null; }
    while (this.box.firstChild) { this.box.removeChild(this.box.firstChild); }
    const depth = this.path.length, parent = trail[depth - 1] || null;
    const root = String(d.root || this.panel.title || '');
    const crumbs = [{ text: root, path: [] }].concat(trail.map((r, i) => ({ text: String((r && r.crumb) || cellText(list(r && r.cells)[0])), path: this.path.slice(0, i + 1) })));
    const ol = h(doc, 'ol', {}, crumbs.map((c, i) => h(doc, 'li', { attrs: { 'aria-current': i === crumbs.length - 1 ? 'location' : null } },
      [i === crumbs.length - 1 ? c.text : buttonEl(doc, { cls: 'dv-dr-crumb', text: c.text, attrs: { type: 'button' }, on: { click: () => this.go(c.path) } })])));
    const upBtn = buttonEl(doc, { cls: 'dv-dr-up', attrs: { type: 'button', title: say(m, 'drillUpTitle'), 'aria-label': say(m, 'drillUpTitle'), hidden: depth ? null : '' }, on: { click: () => this.up() } }, [h(doc, 'b', { text: tx('Esc') }), ' ' + say(m, 'drillUp')]);
    this.box.appendChild(h(doc, 'nav', { cls: 'dv-dr-crumbs', attrs: { 'aria-label': say(m, 'drillWhere', { title: this.panel.title || this.panel.id }) } }, [ol, upBtn]));
    const lv = depth ? levels[depth - 1] || {} : null;                                // the rows of a level are described by levels[depth - 1] (the top by columns)
    const heads = depth ? list(lv.columns) : list(d.columns), numeric = depth ? list(lv.numeric) : list(d.numeric);
    const rows = depth ? list(parent && parent.children) : list(d.rows);
    const openable = depth < levels.length;                                           // a row at this level has a level below it
    if (depth) {
      const facts = list(parent && parent.cells).map((c, i) => (cellText(c) ? h(doc, 'div', {}, [h(doc, 'dt', { text: String(list(d.columns)[i] || '') }), h(doc, 'dd', { cls: 'dv-mono', text: cellText(c) })]) : null)).filter(Boolean);
      const label = crumbs[crumbs.length - 1].text;
      this.box.appendChild(h(doc, 'dl', { cls: 'dv-dr-parent', attrs: { 'aria-label': label } }, facts));
    }
    const title = depth ? String((lv && lv.title) || say(m, 'drillRows')) : String(this.panel.title || '');
    this.box.appendChild(h(doc, 'p', { cls: 'dv-dr-cap' }, [title + ' ', h(doc, 'span', { cls: 'dv-count', text: formatCount(rows.length) })]));
    if (depth && !rows.length) {
      this.box.appendChild(h(doc, 'p', { cls: 'dv-muted dv-dr-none', attrs: { role: 'status' }, text: say(m, 'drillNone', { noun: String((lv && lv.title) || say(m, 'drillRows')).toLowerCase() }) }));
      return;
    }
    const shown = rows.map((r, i) => {
      if (!isObj(r)) { return r; }
      const o = Object.assign({}, r, { children: undefined, kidsTotal: undefined });
      if (openable) { o.drill = i; o.kids = list(r.children).length; }
      return o;
    });
    const data = { columns: heads, numeric: numeric, rows: shown, search: d.search };
    const total = depth ? parent && parent.kidsTotal : d.total;
    if (total) { data.total = total; }
    if (!depth && d.more) { data.more = d.more; }
    const holder = h(doc, 'div', { cls: 'dv-dr-level' });
    this.box.appendChild(holder);
    this.inner = tableView(holder, { id: this.panel.id, title: title, kind: 'table', data: data }, ctx, { ladder: false, onDrill: (i) => this.go(this.path.concat([i])) });
  }

  dispose() { if (this.inner) { this.inner.dispose(); } this.box.remove(); }
}

/**
 * Draws a table that has levels as a drill table.
 * @param {HTMLElement} body the panel's body
 * @param {Object} panel
 * @param {Object} ctx the painter's context
 * @returns {{update: function(Object): void, dispose: function(): void}}
 */
export function drill(body, panel, ctx) { return new DrillView(body, panel, ctx); }

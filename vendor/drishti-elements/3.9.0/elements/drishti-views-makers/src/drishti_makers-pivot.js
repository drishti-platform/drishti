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
/* The pivot kind (contract 1): rows nested by their path, totals and heat; drawn by the makers part. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount } from '../../drishti-values/src/drishti_index.js';
import { say, drawCell, clickable, tbtn } from '../../drishti-views-core/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

class PivotView {
  constructor(body, panel, ctx) {
    this.ctx = ctx;
    this.open = new Map();
    this.tabular = false;                                  // the reader's layout of nested rows: stepped (indented) or tabular (a column per level)
    this.box = h(ctx.doc, 'div', { cls: 'dv-table dv-pivot' });
    body.appendChild(this.box);
    this.update(panel);
  }

  update(panel) {
    this.panel = panel;
    this.d = panel.data || {};
    this.draw();
  }

  draw() {
    const ctx = this.ctx, doc = ctx.doc, d = this.d, m = ctx.messages;
    const cols = list(d.columns).map(String), rows = list(d.rows);
    const withTotal = rows.some((r) => r && r.total);
    const vals = [];
    rows.forEach((r) => list(r && r.values).forEach((v) => { if (typeof v === 'number' && isFinite(v)) { vals.push(v); } }));
    const lo = typeof d.min === 'number' ? d.min : Math.min.apply(null, vals.length ? vals : [0]);
    const hi = typeof d.max === 'number' ? d.max : Math.max.apply(null, vals.length ? vals : [0]);
    const expand = Number.isInteger(d.expand) ? d.expand : Infinity;
    const thead = h(doc, 'thead');
    const levels = list(d.levels).map(String), nested = levels.length > 1 && rows.some((r) => r && r.group);
    const tab = nested && this.tabular, span = tab ? levels.length : 1;
    const first = levels.length && !tab ? levels.join(' › ') : (d.by || '');
    if (typeof d.across === 'string' && d.across) {
      thead.appendChild(h(doc, 'tr', { cls: 'dv-across' }, [h(doc, 'td', span > 1 ? { attrs: { colspan: String(span) } } : {}), h(doc, 'th', { text: d.across, attrs: { scope: 'colgroup', colspan: String(cols.length) } }), withTotal ? h(doc, 'td') : null]));
    }
    thead.appendChild(h(doc, 'tr', {}, (tab ? levels.map((l) => h(doc, 'th', { text: l, attrs: { scope: 'col' } })) : [h(doc, 'th', { text: first, attrs: { scope: 'col' } })]).concat(cols.map((c) => h(doc, 'th', { cls: 'dv-num', text: c, attrs: { scope: 'col' } })),
      withTotal ? [h(doc, 'th', { cls: 'dv-num', text: say(m, 'total'), attrs: { scope: 'col' } })] : [])));
    const tbody = h(doc, 'tbody');
    const closed = [];
    rows.forEach((r, i) => {
      if (!r || typeof r !== 'object') { return; }
      const path = list(r.path).map(String), depth = Math.max(0, path.length - 1), key = path.length ? path.join('\u0001') : String(i);
      if (closed.some((p) => path.length > p.length && p.every((s, k) => s === path[k]))) { return; }
      const tr = h(doc, 'tr', { cls: r.group ? 'dv-group' : null, data: { depth: String(depth) }, style: { '--dv-depth': String(depth) } });
      const th = h(doc, 'th', { attrs: { scope: 'row' } });
      if (r.group) {
        const open = this.open.has(key) ? this.open.get(key) : depth < expand;
        if (!open) { closed.push(path); }
        th.appendChild(tbtn(doc, { cls: 'dv-twisty', text: open ? '▾' : '▸', attrs: { type: 'button', 'aria-expanded': open ? 'true' : 'false',
          'aria-label': say(m, open ? 'collapseRow' : 'expandRow', { label: r.label || '' }) }, on: { click: () => { this.open.set(key, !open); this.draw(); } } }));
      }
      th.appendChild(h(doc, 'span', { text: typeof r.label === 'string' ? r.label : '' }));
      if (tab) {                                           // tabular: the row's own name sits in the column of its level, the levels before it repeat the path
        const own = Math.min(depth, span - 1);
        for (let k = 0; k < span; k++) {
          if (k === own) { tr.appendChild(th); } else { tr.appendChild(h(doc, 'td', { cls: 'dv-path', text: k < own ? (path[k] || '') : '' })); }
        }
      } else { tr.appendChild(th); }
      const cells = list(r.cells), values = list(r.values);
      for (let c = 0; c < cols.length; c++) {
        const td = h(doc, 'td', { cls: 'dv-num' }, [drawCell(ctx, cells[c], 'span')]);
        this.markCell(td, cells[c], i * cols.length + c);                      // contract 1.2: a cell with a figure is a point-click mark
        const v = values[c];
        if (d.heat === true && typeof v === 'number' && isFinite(v) && hi > lo) {
          td.classList.add('dv-heat');
          td.style.setProperty('--dv-heat', String(Math.round(((v - lo) / (hi - lo)) * 100) / 100));
        }
        tr.appendChild(td);
      }
      if (withTotal) { tr.appendChild(h(doc, 'td', { cls: 'dv-num dv-total' }, [drawCell(ctx, r.total, 'span')])); }
      tbody.appendChild(tr);
    });
    const tfoot = h(doc, 'tfoot');
    if (list(d.totals).length) {
      tfoot.appendChild(h(doc, 'tr', { cls: 'dv-total' }, [h(doc, 'th', { text: say(m, 'total'), attrs: span > 1 ? { scope: 'row', colspan: String(span) } : { scope: 'row' } })].concat(list(d.totals).map((c) => h(doc, 'td', { cls: 'dv-num' }, [drawCell(ctx, c, 'span')])))));
    }
    const table = h(doc, 'table', { cls: 'dv-tbl' }, [thead, tbody, tfoot]);
    while (this.box.firstChild) { this.box.removeChild(this.box.firstChild); }
    if (nested) { this.box.appendChild(this.tools(rows, levels)); }
    this.box.appendChild(h(doc, 'div', { cls: 'dv-tbl-scroll', attrs: { tabindex: '0', role: 'region', 'aria-label': this.panel.title || this.panel.id } }, [table]));
    if (Number.isInteger(d.more) && d.more > 0) { this.box.appendChild(h(doc, 'p', { cls: 'dv-more', text: say(m, 'moreRows', { count: formatCount(d.more) }) })); }
  }

  /** @private open all / close all and the stepped or tabular layout: the reader's own view of the rows the server sent, nothing recomputed */
  tools(rows, levels) {
    const doc = this.ctx.doc, m = this.ctx.messages, keyOf = (r, i) => { const p = list(r.path).map(String); return p.length ? p.join('\u0001') : String(i); };
    const all = (to) => () => { rows.forEach((r, i) => { if (r && r.group) { this.open.set(keyOf(r, i), to); } }); this.draw(); };
    const lay = (to) => () => { this.tabular = to; this.draw(); };
    const b = (text, on, pressed) => tbtn(doc, { cls: 'dv-pivot-tool', text, attrs: Object.assign({ type: 'button' }, pressed === undefined ? {} : { 'aria-pressed': pressed ? 'true' : 'false' }), on: { click: on } });
    return h(doc, 'div', { cls: 'dv-pivot-tools', attrs: { role: 'group', 'aria-label': say(m, 'layoutLabel') } }, [
      b(say(m, 'expandAll'), all(true)), b(say(m, 'collapseAll'), all(false)),
      b(say(m, 'layoutStepped'), lay(false), !this.tabular), b(say(m, 'layoutTabular'), lay(true), this.tabular)]);
  }

  /** @private a cell that is a mark (contract 1.2): its effects run on a click (state), its ev handed to the host (the panel's event) */
  markCell(td, cell, ix) {
    const ev = cell && typeof cell.ev === 'string' ? cell.ev : null;
    const acts = clickable(this.ctx, td, this.panel, 'point-click', ix, cell);
    if (ev === null) { return; }
    if (!acts) {
      td.classList.add('dv-pick');
      td.setAttribute('tabindex', '0');
      td.setAttribute('role', 'button');
    }
    const send = () => this.ctx.emit('point', { panel: this.panel.id, ev: ev });
    td.addEventListener('click', send);
    td.addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); send(); } });
  }

  dispose() { this.box.remove(); }
}

/** A pivot panel drawn into the body: {update(panel), dispose()}. */
export const pivot = (body, panel, ctx) => new PivotView(body, panel, ctx);

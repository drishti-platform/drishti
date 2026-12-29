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
/* The pivot kind (contract 1): rows nested by their path, totals and heat; drawn by the tabletools part (moved from the makers part: the makers bundle is back under its budget). */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount } from '../../drishti-values/src/drishti_index.js';
import { say, drawCell, clickable, tbtn } from '../../drishti-views-core/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

class PivotView {
  constructor(body, panel, ctx) {
    this.ctx = ctx;
    this.open = new Map();
    this.tabular = undefined;                              // the reader's layout (the Sutra's `stepped` until they choose) of nested rows: stepped (indented) or tabular (a column per level)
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
    const measures = list(d.measures).map(String), M = Math.max(1, measures.length), nc = Math.max(1, cols.length);   // no across field: one implicit column
    const onRows = d.valuesOn === 'rows' && M > 1;
    const totalsOf = (r) => (r && Array.isArray(r.rowTotals) ? r.rowTotals : r && r.total ? [r.total] : []);
    const withTotal = rows.some((r) => totalsOf(r).length > 0);
    const vals = [];
    rows.forEach((r) => list(r && r.values).forEach((v) => { if (typeof v === 'number' && isFinite(v)) { vals.push(v); } }));
    const lo = typeof d.min === 'number' ? d.min : Math.min.apply(null, vals.length ? vals : [0]);
    const hi = typeof d.max === 'number' ? d.max : Math.max.apply(null, vals.length ? vals : [0]);
    const expand = Number.isInteger(d.expand) ? d.expand : Infinity;
    const levels = list(d.levels).map(String), nested = levels.length > 1 && rows.some((r) => r && r.group);
    if (this.tabular === undefined) { this.tabular = d.stepped === false; }          // the Sutra's layout; the reader may switch it
    const tab = nested && this.tabular, span = tab ? levels.length : 1;
    const first = levels.length && !tab ? levels.join(' › ') : (d.by || '');
    const th = (text, o) => h(doc, 'th', Object.assign({ text, attrs: Object.assign({ scope: 'col' }, o && o.attrs) }, o && o.cls ? { cls: o.cls } : {}));
    const corner = (rowspan) => (tab ? levels.map((l) => th(l, { attrs: rowspan > 1 ? { rowspan: String(rowspan) } : {} })) : [th(first, { attrs: rowspan > 1 ? { rowspan: String(rowspan) } : {} })])
      .concat(onRows ? [th(say(m, 'measure'), { attrs: rowspan > 1 ? { rowspan: String(rowspan) } : {} })] : []);
    const thead = h(doc, 'thead');
    const paths = list(d.columnPaths).map((p) => list(p).map(String)), twoLevels = paths.length === cols.length && paths.length > 0 && paths[0].length === 2;
    const group = measures.length > 1 && !onRows;                                     // each column holds one cell per measure, side by side
    const heads = [];                                                                  // the header rows, top first, each a list of cells after the corner
    if (twoLevels) {
      const outer = [];
      paths.forEach((p) => { const last = outer[outer.length - 1]; if (last && last.t === p[0]) { last.n++; } else { outer.push({ t: p[0], n: 1 }); } });
      heads.push(outer.map((o) => th(o.t, { cls: 'dv-across', attrs: { scope: 'colgroup', colspan: String(o.n * (group ? M : 1)) } })).concat(withTotal ? [h(doc, 'td', { attrs: group ? { colspan: String(M) } : {} })] : []));
    } else if (typeof d.across === 'string' && d.across && cols.length) {
      heads.push([th(d.across, { attrs: { scope: 'colgroup', colspan: String(cols.length * (group ? M : 1)) } })].concat(withTotal ? [h(doc, 'td', { attrs: group ? { colspan: String(M) } : {} })] : []));
    }
    const names = (cols.length ? twoLevels ? paths.map((p) => p[1]) : cols : []);
    const second = names.map((c) => th(c, { cls: 'dv-num', attrs: Object.assign({ scope: 'col' }, group ? { colspan: String(M) } : {}) }))
      .concat(withTotal ? [th(say(m, 'total'), { cls: 'dv-num', attrs: Object.assign({ scope: 'col' }, group ? { colspan: String(M) } : {}) })] : []);
    const third = group ? (names.length ? names : ['']).concat(withTotal ? [''] : []).reduce((acc) => acc.concat(measures.map((x) => th(x, { cls: 'dv-num' }))), []) : [];
    if (!cols.length && group) {                                                       // no across field: the figures' own headings are the columns
      heads.push(measures.map((x) => th(x, { cls: 'dv-num' })).concat(withTotal ? measures.map((x) => th(say(m, 'total') + ' ' + x, { cls: 'dv-num' })) : []));
    } else {
      heads.push(second.length ? second : (withTotal ? [th(say(m, 'total'), { cls: 'dv-num' })] : []));
      if (third.length) { heads.push(third); }
    }
    const width = span + (onRows ? 1 : 0);
    heads.forEach((cells, i) => thead.appendChild(h(doc, 'tr', i < heads.length - 1 ? { cls: 'dv-across' } : {},
      (i === heads.length - 1 ? corner(1) : [h(doc, 'td', width > 1 ? { attrs: { colspan: String(width) } } : {})]).concat(cells))));
    const tbody = h(doc, 'tbody');
    const closed = [];
    const bottom = tab && d.subtotalsAt === 'bottom';                                  // contract 1.7: a group's figures on a line under its rows (tabular), in tree order
    const owed = [];                                                                   // the open groups whose figure line is still to come
    const under = (next) => {
      while (owed.length) {
        const top = owed[owed.length - 1];
        if (next && next.length > top.path.length && top.path.every((s, k) => s === next[k])) { return; }
        owed.pop(); drawRow(top.r, top.i, 'under');
      }
    };
    const drawRow = (r, i, mode) => {
      const path = list(r.path).map(String), depth = Math.max(0, path.length - 1), key = path.length ? path.join('\u0001') : String(i);
      const cells = list(r.cells), values = list(r.values), tots = totalsOf(r);
      for (let line = 0; line < (onRows ? M : 1); line++) {
        const tr = h(doc, 'tr', { cls: r.group ? 'dv-group' + (mode === 'under' ? ' dv-subtotal-line' : '') : null, data: { depth: String(depth) }, style: { '--dv-depth': String(depth) } });
        if (line === 0) {
          const head = h(doc, 'th', { attrs: Object.assign({ scope: 'row' }, onRows ? { rowspan: String(M) } : {}) });
          if (r.group && mode !== 'under') {
            const open = this.open.has(key) ? this.open.get(key) : depth < expand;
            if (!open) { closed.push(path); } else if (bottom) { owed.push({ r, i, path }); mode = 'head'; }
            head.appendChild(tbtn(doc, { cls: 'dv-twisty', text: open ? '▾' : '▸', attrs: { type: 'button', 'aria-expanded': open ? 'true' : 'false',
              'aria-label': say(m, open ? 'collapseRow' : 'expandRow', { label: r.label || '' }) }, on: { click: () => { this.open.set(key, !open); this.draw(); } } }));
          }
          head.appendChild(h(doc, 'span', { text: typeof r.label === 'string' ? r.label : '' }));
          if (tab) {                                           // tabular: the row's own name sits in the column of its level, the levels before it repeat the path
            const own = Math.min(depth, span - 1);
            for (let k = 0; k < span; k++) {
              if (k === own) { tr.appendChild(head); } else { tr.appendChild(h(doc, 'td', { cls: 'dv-path', attrs: onRows ? { rowspan: String(M) } : {}, text: k < own ? (path[k] || '') : '' })); }
            }
          } else { tr.appendChild(head); }
        }
        if (onRows) { tr.appendChild(h(doc, 'th', { cls: 'dv-measure', text: measures[line] || '', attrs: { scope: 'row' } })); }
        const ms = onRows ? [line] : Array.from({ length: M }, (_, k) => k);
        for (let c = 0; c < nc; c++) {
          ms.forEach((k) => {
            const at = c * M + k, td = h(doc, 'td', { cls: 'dv-num' }, mode === 'head' ? [] : [drawCell(ctx, cells[at], 'span')]);
            if (mode !== 'head') { this.markCell(td, cells[at], i * nc * M + at); }                      // contract 1.2: a cell with a figure is a point-click mark
            const v = values[at];
            if (d.heat === true && typeof v === 'number' && isFinite(v) && hi > lo) {
              td.classList.add('dv-heat');
              td.style.setProperty('--dv-heat', String(Math.round(((v - lo) / (hi - lo)) * 100) / 100));
            }
            tr.appendChild(td);
          });
        }
        if (withTotal) { ms.forEach((k) => tr.appendChild(h(doc, 'td', { cls: 'dv-num dv-total' }, mode === 'head' ? [] : [drawCell(ctx, tots.length > 1 ? tots[k] : tots[0], 'span')]))); }
        tbody.appendChild(tr);
      }
    };
    rows.forEach((r, i) => {
      if (!r || typeof r !== 'object') { return; }
      const path = list(r.path).map(String);
      if (closed.some((p) => path.length > p.length && p.every((s, k) => s === path[k]))) { return; }
      under(path);
      drawRow(r, i, 'row');
    });
    under(null);
    const tfoot = h(doc, 'tfoot');
    const foot = list(d.totals);
    if (foot.length) {
      for (let line = 0; line < (onRows ? M : 1); line++) {
        const cellsOf = onRows ? foot.filter((_, i) => i % M === line) : foot;                // the server's footer as it is: a figure for each column (and the grand total when it wrote one)
        const headCell = line === 0 ? [h(doc, 'th', { text: say(m, 'total'), attrs: Object.assign({ scope: 'row' }, span > 1 ? { colspan: String(span) } : {}, onRows ? { rowspan: String(M) } : {}) })] : [];
        tfoot.appendChild(h(doc, 'tr', { cls: 'dv-total' }, headCell.concat(onRows ? [h(doc, 'th', { cls: 'dv-measure', text: measures[line] || '', attrs: { scope: 'row' } })] : [],
          cellsOf.map((cl) => h(doc, 'td', { cls: 'dv-num' }, [drawCell(ctx, cl, 'span')])))));
      }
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

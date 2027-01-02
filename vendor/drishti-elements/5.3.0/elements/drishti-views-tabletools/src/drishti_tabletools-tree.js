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
/* A table whose rows have children, drawn as drishti-tree's table tree (tableTools.tree): the tree grid (drishti-grid's tree data, with its
   column menus: sort, hide, pin) and the org chart of the same rows, a switch between them, the filter box (the rows that match and their
   ancestors) and the footer. Every cell is the producer's own (its text, tone, links and masks, drawn as the table draws them); nothing is
   computed or summed here, the filter only shows and hides rows. The mode, the open rows and the filter are kept across a rebind.
   Loaded by the makers part the first time a table with children is drawn with the tool on. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { drawCell, toneClass } from '../../drishti-views-core/src/drishti_index.js';
import { cellLabel } from '../../drishti-views-kinds/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';


/**
 * A table's rows as drishti-tree's TableTree: each row after the row it is nested under, a subtotal row as the last child of its parent.
 * @param {Object} panel
 * @param {Object} ctx the painter's context
 * @returns {Object} {headers, numeric, rows, foot}
 */
export function readTree(panel, ctx) {
  const d = panel.data || {}, doc = ctx.doc, cols = list(d.columns).map(String), expand = Number.isInteger(d.expand) ? d.expand : 0, rows = [];
  const add = (r, parent, depth, kids) => {
    const cells = list(r.cells), id = 'r' + rows.length, row = { id: id, parent: parent, depth: depth, label: cellLabel(cells[0]), texts: cols.map((c, i) => cellLabel(cells[i])),
      tones: cols.map((c, i) => (cells[i] && toneClass(cells[i].tone)) || null), cells: cols.map((c, i) => h(doc, 'td', {}, [drawCell(ctx, cells[i], 'span')])),
      kids: kids > 0, open: kids > 0 && depth < expand, highlight: !!r.highlight };
    rows.push(row);
    return id;
  };
  const walk = (rs, parent, depth) => rs.forEach((r) => {
    if (!r || typeof r !== 'object') { return; }
    const kids = list(r.children), id = add(r, parent, depth, kids.length + (r.kidsTotal && typeof r.kidsTotal === 'object' ? 1 : 0));
    walk(kids, id, depth + 1);
    if (r.kidsTotal && typeof r.kidsTotal === 'object') { add(r.kidsTotal, id, depth + 1, 0); }
  });
  walk(list(d.rows), null, 0);
  const foot = [];
  if (d.total && typeof d.total === 'object') { foot.push(list(d.total.cells).map(cellLabel).filter(Boolean).join(' · ')); }
  if (typeof d.more === 'string' && d.more) { foot.push(d.more); }
  return { headers: cols, numeric: cols.map((c, i) => !!list(d.numeric)[i]), rows: rows, foot: foot.filter(Boolean) };
}

/**
 * Draws a table with children as the tree grid or the org chart (loads drishti-tree and its sheets; answers at once, draws when they are there).
 * @param {HTMLElement} body the panel body
 * @param {Object} panel a table PanelView
 * @param {Object} ctx the painter's context
 * @returns {Promise<{update: function(Object): void, dispose: function(): void}>} settled when the first drawing is done
 */
export function treeTable(body, panel, ctx) {
  const box = h(ctx.doc, 'div', { cls: 'dv-tree-table' });
  body.appendChild(box);
  let tp = null, state, latest = panel, gone = false, T = null;
  const draw = () => {
    if (!T || gone) { return; }
    if (tp) { state = tp.getState(); tp.destroy(); }
    const d = latest.data || {};
    tp = new T.TreePanel(box, { tree: readTree(latest, ctx), mode: d.mode === 'org' || d.mode === 'grid' ? d.mode : undefined, label: latest.title || String(latest.id),
      search: d.search !== false, density: ctx.density || 'compact', state: state, onState: (s) => { state = s; } });
  };
  return Promise.all([ctx.library('drishti-tree-grid'), ctx.styles('drishti-tree-grid')]).then((both) => {
    T = both[0];
    draw();
    return { update(p) { latest = p; draw(); }, dispose() { gone = true; if (tp) { tp.destroy(); } box.remove(); } };
  });
}

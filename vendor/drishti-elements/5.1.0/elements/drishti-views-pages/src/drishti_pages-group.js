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
/* The group of contract 1.5: panels nested, once or once per element of the Sutra's each. Each item is a section (titled when the Sutra gave groupTitle) holding its
   panels in their own frames; the layout (stack, columns, grid over twelve columns) is the stylesheet's. Nesting stops at four. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount } from '../../drishti-values/src/drishti_index.js';
import { say } from '../../drishti-views-core/src/drishti_index.js';
import { MAX_NESTING } from '../../drishti-views-kinds/src/drishti_index.js';

/** The painter of the kind group. */
export function groupKind(body, panel, ctx) {
  const doc = ctx.doc, d = panel.data || {}, depth = (ctx.depth || 0) + 1, hl = (ctx.hl || 3) - (panel.title ? 0 : 1);      // hl: the level of the heading above the items (the panel's own, or, with no title, the one above it)
  const layout = ['stack', 'columns', 'grid'].indexOf(d.layout) >= 0 ? d.layout : 'stack';
  const frames = [], box = h(doc, 'div', { cls: 'dv-group dv-group-' + layout, attrs: { 'data-drawn': '' } });
  (Array.isArray(d.groups) ? d.groups : []).forEach((g, i) => {
    if (!g || typeof g !== 'object') { return; }
    const inner = Object.assign(Object.create(ctx), { depth: depth, hl: ctx.pl && !panel.title ? ctx.pl : hl + (g.title ? 2 : 1) }), hid = ctx.uid('g-' + panel.id + '-' + i), sec = h(doc, 'section', { cls: 'dv-group-item', attrs: { 'aria-labelledby': g.title ? hid : null, role: g.title ? 'group' : null } });
    if (g.title) { sec.appendChild(h(doc, 'h' + Math.min(6, ctx.pl && !panel.title ? Math.max(2, ctx.pl - 1) : hl + 1), { cls: 'dv-group-title', text: String(g.title), attrs: { id: hid } })); }
    const grid = h(doc, 'div', { cls: 'dv-group-panels' });
    (Array.isArray(g.panels) ? g.panels : []).forEach((p) => {
      if (!p || typeof p !== 'object') { return; }
      if (depth > MAX_NESTING) { grid.appendChild(h(doc, 'p', { cls: 'dv-muted', text: say(ctx.messages, 'tooDeep') })); return; }
      const f = ctx.frame(inner, p);
      frames.push(f);
      grid.appendChild(f.element);
    });
    sec.appendChild(grid);
    box.appendChild(sec);
  });
  if (Number.isInteger(d.more) && d.more > 0) { box.appendChild(h(doc, 'p', { cls: 'dv-more', text: say(ctx.messages, 'groupMore', { count: formatCount(d.more) }) })); }
  body.appendChild(box);
  return { dispose() { frames.forEach((f) => f.dispose()); box.remove(); } };
}

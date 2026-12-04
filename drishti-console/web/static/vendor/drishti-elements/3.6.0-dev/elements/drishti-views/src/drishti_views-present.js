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
/* A table panel presented another way (layout.place[<panel>].present), for dense screens: tiles (each row a figure tile: label, value,
   change, a sparkline or bullet, a caption), line (each row an inline "label value" in one slim line) and chips (each row a chip after
   the panel's title, a launch bar). The frame is bare (panels.js); the rows' click effects and picks work as a table row's do (a click,
   Enter or Space). Every figure is the producer's text; the draw hints apply as in a table. */
import { h } from '../../drishti-core/src/drishti_index.js';
import { drawCell, cellMask, say } from './drishti_views-cells.js';
import { drawnCell, drawsOf } from './drishti_views-drawn.js';
import { marksOf, hasEffects } from './drishti_views-state.js';

/** The presentations of a table panel. */
export const PRESENTS = Object.freeze(['tiles', 'line', 'chips']);

const list = (x) => (Array.isArray(x) ? x : []);
const textOf = (c) => (c && typeof c.text === 'string' ? c.text.trim() : '');
/** a cell with something to draw: its words, or the one mask chip (a restricted cell is never skipped and never a dash) */
const shown = (c) => !!cellMask(c) || !!textOf(c);

/** One table panel drawn as tiles, a line or chips; drawn again whole on an update. */
export class PresentView {
  /**
   * @param {HTMLElement} body the frame's body
   * @param {Object} panel
   * @param {Object} ctx the paint's context
   * @param {string} how tiles, line or chips
   */
  constructor(body, panel, ctx, how) {
    this.ctx = ctx;
    this.how = how;
    this.box = h(ctx.doc, 'div', { cls: 'dv-present dv-' + how });
    body.appendChild(this.box);
    this.update(panel);
  }

  update(panel) {
    this.panel = panel;
    const d = panel.data || {}, ctx = this.ctx;
    this.columns = list(d.columns).map(String);
    this.draws = drawsOf(ctx.place ? ctx.place(panel.id) : null, this.columns);
    this.marks = new Map();
    marksOf(panel).forEach((m, i) => { if (hasEffects(m)) { this.marks.set(m, i); } });
    while (this.box.firstChild) { this.box.removeChild(this.box.firstChild); }
    const rows = list(d.rows).filter((r) => r && typeof r === 'object');
    if (this.how === 'chips') { this.box.appendChild(h(ctx.doc, 'span', { cls: 'dv-chips-label', text: typeof panel.title === 'string' ? panel.title : '' })); }
    rows.forEach((r) => this.box.appendChild(this[this.how](r)));
    if (!rows.length) { this.box.appendChild(h(ctx.doc, 'span', { cls: 'dv-present-none', text: d.emptyLabel || say(ctx.messages, 'noData') })); }
  }

  /** @private a cell as its column says: drawn, or the plain cell */
  cell(cells, i, where) { return this.draws[i] ? drawnCell(this.ctx, cells[i], this.draws[i], where) : drawCell(this.ctx, cells[i], 'span'); }

  /** @private a row's tile: the label, the value and its change, a sparkline or bullet, the rest as one caption */
  tiles(r) {
    const doc = this.ctx.doc, cells = list(r.cells), n = Math.max(cells.length, this.columns.length);
    const foot = [], caption = [];
    for (let i = 3; i < n; i++) {
      if (!shown(cells[i])) { continue; }
      if (this.draws[i] || cellMask(cells[i])) { foot.push(this.cell(cells, i, 'tile')); } else { caption.push(textOf(cells[i])); }
    }
    const tile = h(doc, 'div', { cls: 'dv-tile' }, [
      h(doc, 'div', { cls: 'dv-tile-l' }, [this.cell(cells, 0, 'tile')]),
      h(doc, 'div', { cls: 'dv-tile-vl' }, [h(doc, 'span', { cls: 'dv-tile-v' }, [this.cell(cells, 1, 'tile')]), n > 2 ? h(doc, 'span', { cls: 'dv-tile-d' }, [this.cell(cells, 2, 'tile')]) : null]),
      foot.length || caption.length ? h(doc, 'div', { cls: 'dv-tile-f' }, foot.concat(caption.length ? [h(doc, 'span', { cls: 'dv-tile-c', text: caption.join(' · ') })] : [])) : null]);
    this.act(tile, r);
    return tile;
  }

  /** @private a row as "label value" in the line (a drawn or non-empty further column after them) */
  line(r) {
    const doc = this.ctx.doc, cells = list(r.cells), n = Math.max(cells.length, this.columns.length), parts = [];
    for (let i = 0; i < n; i++) {
      if (i >= 2 && !shown(cells[i])) { continue; }
      const el = this.cell(cells, i, 'line');
      if (i === 0) { el.classList.add('dv-line-l'); } else if (i >= 2 && !this.draws[i]) { el.classList.add('dv-line-x'); }
      parts.push(el);
    }
    const item = h(doc, 'span', { cls: 'dv-line-item' }, parts);
    this.act(item, r);
    return item;
  }

  /** @private a row as a chip (its first column's words) */
  chips(r) {
    const first = list(r.cells)[0], mask = cellMask(first);
    const chip = h(this.ctx.doc, 'span', { cls: 'dv-lchip', text: mask ? '' : textOf(first) || '—', attrs: { title: typeof r.crumb === 'string' ? r.crumb : null } }, mask ? [drawCell(this.ctx, first, 'span')] : null);
    this.act(chip, r);
    return chip;
  }

  /** @private a row's click: its pick (the pick event) and its effects (row-click), as a table row's */
  act(el, r) {
    const ctx = this.ctx, ix = this.marks.get(r), picks = typeof r.pick === 'string' && r.pick ? r.pick : null;
    if (ix === undefined && !picks) { return; }
    el.classList.add('dv-pick');
    el.setAttribute('tabindex', '0');
    el.setAttribute('role', 'button');
    if (picks) { el.setAttribute('data-pick', picks); }
    if (typeof r.ev === 'string' && r.ev) { el.setAttribute('data-ev', r.ev); }
    if (ix !== undefined) { el.setAttribute('data-mark', String(ix)); }
    const go = () => {
      if (picks) { ctx.emit('pick', { panel: this.panel.id, pick: picks, ev: typeof r.ev === 'string' && r.ev ? r.ev : null }); }
      if (ix !== undefined) { ctx.fire(String(this.panel.id), 'row-click', ix); }
    };
    el.addEventListener('click', (e) => { const a = e.target && e.target.closest ? e.target.closest('a, button') : null; if (a && a !== el) { return; } go(); });
    el.addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); go(); } });
  }

  dispose() { this.box.remove(); }
}

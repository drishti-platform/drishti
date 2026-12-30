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
/* The grid's charts (E30, E31): a chart docked beside or under the grid, linked to the grid's range or to its pivot, with a settings pane. A range chart
   follows the last range (a new range, a change of the rows under it); a pivot chart follows the pivot's answer and, when cross-filter is on, a click on
   a mark filters the grid to that mark's members (the same member filters the pivot panel sets; a second click on it, Escape in the chart or "Clear"
   takes them away). The picture comes down as a PNG or an SVG (image(), the Image button), the chart's own export. The chart is drishti-chart's card, so its
   data table, Explain and full screen are there too. */
import { h, tg } from '../../drishti-kernel/src/drishti_index.js';
import { button } from '../../drishti-inputs-core/src/drishti_index.js';
import { Chart, TABLE_CHART_KINDS } from '../../drishti-chart-core/src/drishti_index.js';
import { PIVOT_CHART_KINDS, pivotChartSpec, markFilters } from './drishti_pivot-chart.js';
import { lastRange, rangeChartSpec } from './drishti_range-chart.js';

let seq = 0;
const WORDS = { bar: 'Bars', line: 'Line', area: 'Area', pie: 'Pie', scatter: 'Scatter' };

/**
 * The charts of one grid. attach(grid, options) makes it (grid.charts); open('range' | 'pivot') docks a chart, close() takes it away.
 */
export class GridCharts {
  /**
   * @param {Object} grid the Grid (drishti-grid-view)
   * @param {{dock: ('right'|'bottom'), mode: ('range'|'pivot'), kind: string, crossFilter: boolean, chart: Object, height: number, download: function}} [o]
   *   dock: where the chart sits (a narrow page puts it under the grid whatever this says); chart: the chart's own options; height: its drawing's height
   */
  constructor(grid, o) {
    this.grid = grid;
    this.model = grid.model;
    this.o = Object.assign({ dock: 'right', crossFilter: true, height: 300 }, o);
    this.doc = grid.host.ownerDocument;
    this.id = 'dgc-' + (++seq);
    this.mode = null;
    this.choice = {};
    this.applied = null;
    this.chart = null;
    this.offs = [];
  }

  /**
   * Docks a chart.
   * @param {('range'|'pivot')} [mode] default: the pivot when the grid is in pivot mode, else the range
   * @param {Object} [choice] the kind, what goes across and the series (range), or the kind, measure and level (pivot)
   * @returns {Promise<void>} when the chart is drawn
   */
  open(mode, choice) {
    this.mode = mode || (this.model.pivotMode ? 'pivot' : 'range');
    this.choice = Object.assign({}, choice);
    if (!this.root) { this.build(); }
    this.root.hidden = false;
    this.root.setAttribute('data-mode', this.mode);
    this.wrap.setAttribute('data-dgc', 'open');
    const m = this.model;
    if (!this.offs.length) {
      this.offs.push(m.events.on('changed', (p) => { if (p && (p.what === 'pivot' || p.what === 'rows' || (p.what === 'selection' && p.which !== 'rows'))) { this.refresh(); } }));
    }
    return this.refresh();
  }

  /** @private the dock: the grid's host inside a wrapper, the panel beside or under it */
  build() {
    const doc = this.doc, host = this.grid.host;
    this.wrap = h(doc, 'div', { cls: 'dgc-dock', attrs: { 'data-dock': this.o.dock } });
    host.parentNode.insertBefore(this.wrap, host);
    this.wrap.appendChild(host);
    host.classList.add('dgc-grid');
    this.title = h(doc, 'h3', { cls: 'dgc-title', text: tg('Chart') });
    this.status = h(doc, 'div', { cls: 'dgc-status', attrs: { role: 'status', 'aria-live': 'polite' } });
    this.settings = h(doc, 'div', { cls: 'dgc-settings', attrs: { role: 'group', 'aria-label': tg('Chart settings') } });
    const bar = (label, act, fn) => button(doc, { label: label, variant: 'bare', cls: 'dgc-btn', data: { act: act }, onClick: fn });
    this.where = bar('Move', 'move', () => this.dockAt(this.o.dock === 'right' ? 'bottom' : 'right'));
    this.chartHost = h(doc, 'div', { cls: 'dgc-chart' });
    this.root = h(doc, 'section', { cls: 'dgc-panel', attrs: { 'aria-label': tg('Grid chart'), id: this.id, tabindex: '-1' } }, [
      h(doc, 'div', { cls: 'dgc-head' }, [this.title, bar('Image', 'image', () => this.chart && this.chart.export('png')), this.where, bar('Close', 'close', () => this.close())]),
      this.settings, this.status, this.chartHost]);
    this.wrap.appendChild(this.root);
    this.root.addEventListener('keydown', (e) => { if (e.key === 'Escape') { if (this.applied) { this.clearFilter(); } else { this.close(); host.focus && host.focus(); } e.stopPropagation(); } });
  }

  /**
   * Puts the chart beside (right) or under (bottom) the grid.
   * @param {('right'|'bottom')} where
   * @returns {void}
   */
  dockAt(where) {
    this.o.dock = where === 'bottom' ? 'bottom' : 'right';
    if (this.wrap) { this.wrap.setAttribute('data-dock', this.o.dock); }
    if (this.chart && this.chart.engine) { this.chart.engine.resize(); }
  }

  /** @private a select with a label, in the settings pane */
  field(label, values, current, onChange, words) {
    const doc = this.doc;
    const sel = h(doc, 'select', { cls: 'dgc-select', attrs: { 'aria-label': label } }, values.map((v) => h(doc, 'option', { text: words ? words(v) : v, attrs: { value: v, selected: v === current } })));
    sel.value = current;
    sel.addEventListener('change', () => onChange(sel.value));
    return h(doc, 'label', { cls: 'dgc-field' }, [h(doc, 'span', { text: label }), sel]);
  }

  /** @private draws the settings pane for what is drawn */
  drawSettings(built) {
    const doc = this.doc, s = this.settings, c = built.choice;
    s.textContent = '';
    if (this.mode === 'pivot') {
      s.appendChild(this.field('Kind', PIVOT_CHART_KINDS.slice(), c.kind, (v) => this.set({ kind: v }), (v) => WORDS[v]));
      s.appendChild(this.field('Value', built.measures, c.measure, (v) => this.set({ measure: v })));
      s.appendChild(this.field('Level', Array.from({ length: built.levels }, (_, i) => String(i + 1)), String(c.level), (v) => this.set({ level: +v })));
      const box = h(doc, 'input', { attrs: { type: 'checkbox', 'aria-label': tg('A mark filters the grid') } });
      box.checked = !!this.o.crossFilter;
      box.addEventListener('change', () => { this.o.crossFilter = box.checked; if (!box.checked) { this.clearFilter(); } });
      s.appendChild(h(doc, 'label', { cls: 'dgc-field dgc-check' }, [box, h(doc, 'span', { text: tg('A mark filters the grid') })]));
    } else {
      s.appendChild(this.field('Kind', TABLE_CHART_KINDS.slice(), c.kind, (v) => this.set({ kind: v }), (v) => WORDS[v]));
      const names = built.fields.map((f) => f.name);
      s.appendChild(this.field('Across', names, c.x, (v) => this.set({ x: v, series: undefined })));
      const box = h(doc, 'div', { cls: 'dgc-series', attrs: { role: 'group', 'aria-label': tg('Series') } });
      built.fields.filter((f) => f.type === 'number' && f.name !== c.x).forEach((f) => {
        const cb = h(doc, 'input', { attrs: { type: 'checkbox', 'aria-label': f.name } });
        cb.checked = c.series.indexOf(f.name) >= 0;
        cb.addEventListener('change', () => this.set({ series: Array.from(box.querySelectorAll('input')).filter((i) => i.checked).map((i) => i.getAttribute('aria-label')) }));
        box.appendChild(h(doc, 'label', { cls: 'dgc-field dgc-check' }, [cb, h(doc, 'span', { text: f.name })]));
      });
      s.appendChild(box);
    }
  }

  /**
   * Changes the reader's choice (kind, across, series, value, level) and draws again.
   * @param {Object} change
   * @returns {Promise<void>}
   */
  set(change) { this.choice = Object.assign({}, this.choice, change); return this.refresh(); }

  /**
   * Draws the chart again from the grid's range or pivot as they are now.
   * @returns {Promise<void>}
   */
  refresh() {
    if (!this.root || this.root.hidden) { return Promise.resolve(); }
    const m = this.model;
    let built, note = '';
    if (this.mode === 'pivot') {
      built = pivotChartSpec(m.answer, this.choice);
      this.members = built.members;
      this.title.textContent = built.spec ? built.spec.title : 'Pivot chart';
      if (!built.spec) { note = m.pivotMode ? 'The pivot has nothing to draw yet.' : 'Turn pivot mode on to chart the pivot.'; }
    } else {
      const r = lastRange(m);
      if (!r) { built = null; note = 'Select a range of cells to chart it.'; this.title.textContent = tg('Range chart'); } else {
        built = rangeChartSpec(m, r, this.choice);
        this.title.textContent = built.spec.title;
        if (built.table.truncated) { note = 'The first ' + built.table.rows.length + ' rows are drawn; ' + built.table.truncated + ' more are in the range.'; }
        if (!built.choice.series.length) { note = 'The range has no number column to draw.'; }
      }
    }
    this.status.textContent = note || (this.applied ? 'Filtering the grid: ' + this.filterText() + '. Escape clears it.' : '');
    this.status.hidden = !this.status.textContent;
    if (built) { this.drawSettings(built); }
    this.chartHost.hidden = !built || !built.spec || (this.mode === 'range' && !built.choice.series.length);
    if (this.chartHost.hidden) { return Promise.resolve(); }
    this.choice = Object.assign({}, this.choice, built.choice);
    const spec = built.spec;
    if (!this.chart) {
      this.chart = new Chart(this.chartHost, spec, Object.assign({ height: this.o.height, download: this.o.download }, this.o.chart));
      this.chart.events.on('markClicked', (ctx) => this.onMark(ctx));
      return this.chart.ready;
    }
    return this.chart.setSpec(spec);
  }

  /** @private a click on a mark: in a pivot chart, filters the grid to its members (the same mark again takes them away) */
  onMark(ctx) {
    if (this.mode !== 'pivot' || !this.o.crossFilter || !this.members) { return; }
    const f = markFilters({ rows: ctx.rows, series: ctx.series }, this.members);
    if (!Object.keys(f).length) { return; }
    if (this.applied && JSON.stringify(this.applied.members) === JSON.stringify(f)) { this.clearFilter(); return; }
    this.clearFilter(true);
    this.filterGrid(f);
  }

  /**
   * Filters the grid to members, {dimension: member}: set filters on those columns (a filter the grid already had on one is put back by clearFilter).
   * @param {Object<string, string>} members
   * @returns {Promise<void>}
   */
  filterGrid(members) {
    const m = this.model, model = Object.assign({}, m.filterModel), before = {};
    Object.keys(members).forEach((d) => {
      const col = m.columns.all().find((c) => c.field === d);
      if (!col) { return; }
      before[col.id] = m.filterModel[col.id] || null;
      model[col.id] = { type: 'set', values: [members[d]] };
    });
    this.applied = { members: members, before: before };
    return Promise.resolve(m.setFilterModel(model)).then(() => this.refresh());
  }

  /** @private the words of the filter in force */
  filterText() { return this.applied ? Object.keys(this.applied.members).map((d) => d + ' = ' + this.applied.members[d]).join(', ') : ''; }

  /**
   * Takes the cross-filter away (the filters the grid had before come back).
   * @param {boolean} [quiet] do not draw (a new filter follows)
   * @returns {Promise<void>}
   */
  clearFilter(quiet) {
    const a = this.applied;
    if (!a) { return Promise.resolve(); }
    this.applied = null;
    const model = Object.assign({}, this.model.filterModel);
    Object.keys(a.before).forEach((id) => { if (a.before[id]) { model[id] = a.before[id]; } else { delete model[id]; } });
    return Promise.resolve(this.model.setFilterModel(model)).then(() => (quiet ? undefined : this.refresh()));
  }

  /**
   * The chart as a picture, not downloaded.
   * @param {('png'|'svg')} [what='png']
   * @returns {?Object} {what, data, file, type, title, summary} or null when no chart is drawn
   */
  image(what) { return this.chart ? this.chart.snapshot(what || 'png') : null; }

  /**
   * Takes the chart away (the grid fills its place again).
   * @returns {void}
   */
  close() {
    this.clearFilter();
    if (this.root) { this.root.hidden = true; this.wrap.setAttribute('data-dgc', 'closed'); }
    this.offs.splice(0).forEach((off) => off());
    if (this.chart) { this.chart.destroy(); this.chart = null; }
    this.grid.host.dispatchEvent(new this.doc.defaultView.CustomEvent('dgc-closed', { bubbles: true }));
  }
}

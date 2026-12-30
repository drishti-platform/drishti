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
/* A chart panel drawn by the report part (the makers part): drishti-chart's report part holds the ONE option builder of a chart (reportOption), and a
   DataChart panel reaches it through panelVisual (drishti-chart:report): its type, fields and the contract-1.7 keys (secondary, split, highlight, tone, selected)
   become the visual and the answer a report page draws, so a report visual and a ViewModel chart are the same picture. The adapter below is the page's side:
   the theme's tokens and palette, the dataset's formats by name, the theme's colour of a tone word, and the marks a click or the keyboard reaches
   (a `point` event with the field and the value: the view's own events carry them on). Nothing is added up here: the rows are the dataset's (combined per
   x, by and split when the panel says agg, as ever) and every tone, flag and highlighted part is a field of them. */
import { h, asList as list } from '../../drishti-kernel/src/drishti_index.js';
import { say } from '../../drishti-views-core/src/drishti_index.js';

const CLASSES = { chart: 'dv-report-chart', empty: 'dv-vis-empty', live: 'dv-visually-hidden', crumb: 'dv-report-crumb', up: 'dv-report-up', here: 'dv-report-here', note: 'dv-report-note', cut: 'dv-report-cut' };

/**
 * The report part's adapter over a chart panel: the theme's tokens and palette, the formats the dataset's fields and the panel's measures name, the marks' callbacks.
 * @param {Object} C drishti-chart
 * @param {Object} ctx the painter's context
 * @param {Object} ds the dataset
 * @param {Object} d the panel's data (DataChart)
 * @param {{mark: function(Object): void, update: boolean}} on
 * @returns {Object} the ReportEnv (drishti-chart's report part)
 */
export function chartEnv(C, ctx, ds, d, on) {
  const th = C.chartTheme({ element: ctx.root, density: ctx.density || 'compact' });
  const t = Object.assign({ mono: 'monospace', 'surface-2': th.tokens.surface || '#fff', 'accent-soft': 'rgba(127,127,127,0.18)' }, th.tokens);
  const named = {};
  list(d.y).concat(list(d.secondary)).forEach((m) => { if (m && m.field) { named[m.field] = m.fmt || (ds.field(m.field) || {}).fmt || null; } });
  const win = ctx.doc.defaultView;
  return { t, palette: th.palette, fmt: (v, name, masked) => (v === null || v === undefined ? (masked ? '•••' : '–') : C.formatterFor(name || undefined)(v)),
    compact: (v) => C.formatterFor('compact')(v), numFmt: (m) => named[m] || (ds.field(m) || {}).fmt || null, label: (f) => (ds.field(f) || {}).label || String(f),
    interactive: true, rolling: {}, classes: CLASSES, echarts: win && win.echarts, update: !!on.update, onMark: on.mark,
    toneColour: (word) => th.tones[word] || null };
}

/**
 * Draws a chart panel with the report part and follows its dataset: the maker of the chart kind for the types the report part draws.
 * @param {Object} R drishti-chart's report part
 * @param {Object} C drishti-chart
 * @param {HTMLElement} box the chart's box
 * @param {Object} panel
 * @param {Object} ds the dataset
 * @param {Object} ctx
 * @param {function(): Object[]} rows the rows to draw now (combined as the panel says)
 * @returns {{component: Object, change: function(): void, destroy: function(): void}}
 */
export function paintChartPanel(R, C, box, panel, ds, ctx, rows) {
  const d = panel.data, id = String(panel.id), doc = ctx.doc;
  let handle = null, gone = false, first = true;
  const draw = () => {
    if (gone) { return; }
    const env = chartEnv(C, ctx, ds, d, { update: !first, mark: (m) => { ctx.emit('point', { panel: id, field: m.field, value: m.value, label: m.label }); } });
    handle = R.drawPanel(box, d, rows(), env, { id, title: panel.title || '' });
    box.setAttribute('data-type', String(d.type || 'bar'));
    first = false;
  };
  try { draw(); } catch (e) {
    box.textContent = '';
    box.appendChild(h(doc, 'p', { cls: 'dv-muted', attrs: { role: 'status' }, text: say(ctx.messages, 'partFailed', { reason: (e && e.message) || 'unknown' }) }));
    ctx.emit('error', { code: 'view.chart', panel: id, error: e });
  }
  return { component: { resize() { if (handle && handle.resize) { handle.resize(); } } }, change: draw, destroy() { gone = true; if (handle) { handle.dispose(); } } };
}

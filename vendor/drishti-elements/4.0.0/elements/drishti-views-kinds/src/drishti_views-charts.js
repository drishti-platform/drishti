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
/* The kinds of charts and maps. line, area, waterfall, histogram, scatter, candlestick, surface, graph, map and hbar's donut are
   drawn by drishti-chart's panel charts (and a graph by drishti-graph): one drawing of each, loaded the first time a view has such a
   panel (drishti-core's loader: a page that shows only words and tables never loads a chart engine). hbar's bars and gauge are drawn
   as elements (a bar's width, a meter). Every chart carries a data table, its text alternative, closed until opened. A map draws with
   drishti-chart's geo part and the vendored shapes (or the host's map helper, options.geo); geo: false turns maps off, in words. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { defineKind } from '../../drishti-views-core/src/drishti_index.js';
import { say, toneClass, linkTo } from '../../drishti-views-core/src/drishti_index.js';
import { marksOf, hasEffects, clickable } from '../../drishti-views-core/src/drishti_index.js';
import { asText as str } from '../../drishti-kernel/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

/** The kinds drawn by drishti-chart's panel charts (hbar only in its donut shape). */
export const CHART_KINDS = Object.freeze(['line', 'area', 'waterfall', 'histogram', 'scatter', 'candlestick', 'surface', 'graph', 'map', 'treemap']);

/* a surface point's place among its marks, row by row: the engine's datum is [column, row, value] (contract 1.2) */
const surfaceIndex = (datum, d) => { const v = Array.isArray(datum) ? datum : datum && datum.value; return Array.isArray(v) ? v[1] * list(d && d.x).length + v[0] : -1; };
const LIMIT_ROWS = 500;
/** The chart kinds whose marks fire point-click (a point, a step, a candle, an x position). */
const POINT_CHARTS = { line: true, area: true, scatter: true, waterfall: true, candlestick: true, treemap: true, surface: true };

/**
 * The rows of a chart's data table: its column heads and rows of text (at most 500 rows).
 * @param {string} kind
 * @param {Object} d the panel's data
 * @param {Object<string, string>} [messages] the view's words over the painter's
 * @returns {{columns: string[], rows: string[][]}}
 */
export function chartTable(kind, d, messages) {
  d = d || {};
  const w = (k) => say(messages, k), unit = (t) => (d.unit ? t + ' (' + d.unit + ')' : t);
  let columns = [], rows = [];
  if (kind === 'line' || kind === 'area') {
    const s = list(d.series);
    columns = [''].concat(s.map((x) => str(x && x.label)));
    rows = list(d.x).map((x, i) => [str(x)].concat(s.map((y) => str(list(y && y.values)[i]))));
  } else if (kind === 'treemap') {
    columns = ['', '', ''];
    rows = list(d.cells).map((c) => [str(c && c.group), str(c && c.label), str(c && (c.text || c.value))]);
  } else if (kind === 'hbar') {
    columns = ['', ''];
    rows = list(d.bars).map((b) => [str(b && b.label), str(b && (b.text || b.value))]);
  } else if (kind === 'waterfall') {
    columns = [w('colStep'), unit(w('colAmount'))];
    rows = list(d.steps).map((s) => [str(s && s.label), str(s && (s.text || s.value))]);
  } else if (kind === 'histogram') {
    columns = [unit(w('colRange')), w('colCount')];
    rows = list(d.bins).map((b) => [str(b && (b.label || b.from)), str(b && b.count)]);
  } else if (kind === 'scatter') {
    const grouped = d.groups !== undefined && d.groups !== null && d.groups !== false && (!Array.isArray(d.groups) || d.groups.length > 0);
    columns = [w('colPoint')].concat(grouped ? [w('colGroup')] : [], [str(d.xLabel || 'x'), str(d.yLabel || 'y')]);
    rows = list(d.points).map((p, i) => [str(p && (p.label || i + 1))].concat(grouped ? [str(p && p.group)] : [], [str(p && (p.xText || p.x)), str(p && (p.yText || p.y))]));
  } else if (kind === 'candlestick') {
    columns = [w('colDate'), w('colOpen'), w('colHigh'), w('colLow'), w('colClose')].concat(d.volume ? [w('colVolume')] : []);
    rows = list(d.candles).map((c) => [str(c && c.x)].concat(['open', 'high', 'low', 'close'].map((k) => str(c && (c[k + 'Text'] || c[k]))), d.volume ? [str(c && (c.volumeText || c.volume))] : []));   // the producer's texts (contract)
  } else if (kind === 'surface') {
    columns = [''].concat(list(d.x).map(str));
    rows = list(d.y).map((y, i) => [str(y)].concat(list(list(d.z)[i]).map(str)));
  } else if (kind === 'graph') {
    columns = ['from', 'to', ''];
    const label = new Map(list(d.nodes).map((n) => [str(n && n.id), str(n && (n.label || n.id))]));
    rows = list(d.edges).map((e) => [label.get(str(e && e.from)) || str(e && e.from), label.get(str(e && e.to)) || str(e && e.to), str(e && e.label)]);
  } else if (kind === 'map') {
    const sh = d.shade || {};
    columns = ['', str(sh.label)];
    rows = list(sh.items).map((it) => [str(it && it.code), str(it && (it.text || it.value))]);
    list(d.points).forEach((pt) => { if (pt) { rows.push([str(pt.label || (pt.lat + ', ' + pt.lon)), str(pt.text || pt.value)]); } });   // contract 1.1: bubbles
  }
  return { columns: columns, rows: rows.slice(0, LIMIT_ROWS) };
}

function dataTable(ctx, kind, d) {
  const doc = ctx.doc, t = chartTable(kind, d, ctx.messages), pts = kind === 'scatter' ? list(d && d.points) : [];
  const table = h(doc, 'table', { cls: 'dv-tbl' }, [h(doc, 'thead', {}, [h(doc, 'tr', {}, t.columns.map((c) => h(doc, 'th', { text: c, attrs: { scope: 'col' } })))]),
    h(doc, 'tbody', {}, t.rows.map((r, n) => h(doc, 'tr', {}, r.map((c, i) => {
      const lk = !i && pts[n] && pts[n].link && pts[n].link.kind && pts[n].link.id ? linkTo(ctx, pts[n].link, c) : null;      // a scatter's point is a link when it names an entity
      return h(doc, i ? 'td' : 'th', lk ? { attrs: { scope: 'row' } } : { text: c, attrs: i ? null : { scope: 'row' } }, lk ? [lk] : undefined);
    }))))]);
  return h(doc, 'details', { cls: 'dv-data' }, [h(doc, 'summary', { text: say(ctx.messages, 'dataTable') }), h(doc, 'div', { cls: 'dv-tbl-scroll' }, [table])]);
}

/** A chart drawn by drishti-chart's panel charts. */
function engineKind(kind) {
  return {
    chart: true,
    paint(body, panel, ctx) {
      const doc = ctx.doc;
      const k = kind === 'hbar' ? 'donut' : kind;
      const el = h(doc, 'div', { cls: 'dv-chart dv-chart-' + k, attrs: { 'data-r-chart': '', 'data-dv-plot': '', role: 'img', 'aria-label': panel.title || panel.id, 'data-view': panel.data.view || null } });
      el.__drishti = { kind: k, data: panel.data };
      let table = dataTable(ctx, kind, panel.data);
      const box = h(doc, 'div', { cls: 'dv-chart-box' }, [el, table]);
      body.appendChild(box);
      let cur = panel;
      let gone = false, extras = null, got = null;
      el.__dvPlaces = (places, note) => { got = [places, note]; if (extras) { extras.places(places, note); } };      // a map's places, from the chart engine
      ctx.part('makers').then((M) => { if (!gone) { extras = M.chartExtras(ctx, kind, box, el, table, cur); if (got) { extras.places(got[0], got[1]); } } }).catch((err) => { if (!gone) { box.insertBefore(h(doc, 'p', { cls: 'dv-chart-foot dv-surface-note', attrs: { role: 'status' }, text: say(ctx.messages, 'partFailed', { reason: (err && err.message) || 'unknown' }) }), el.nextSibling); } });   // the legend, foot, names, entity list and buttons are the makers part's
      const words = (w) => { el.removeAttribute('data-r-chart'); el.className = 'dv-chart-off'; el.textContent = w; };
      if (kind === 'map' && !ctx.can('geo')) { words(say(ctx.messages, 'noMaps')); } else {
        ctx.charts().then((pc) => { if (!gone) { return pc.draw(box); } return null; }).then(() => { if (!gone) { wire(); } })
          .catch(() => { if (!gone) { words(say(ctx.messages, 'noCharts')); } });
      }
      /* a click on a point, a step, a candle or a line's x position fires point-click on that mark (contract 1.2); the engine's click
         names the datum, whose own object (or its index) is the mark's place */
      const wire = () => {
        const win = doc.defaultView, E = win && win.echarts, chart = E && E.getInstanceByDom && E.getInstanceByDom(el);
        if (!chart || el.__dvMarks || !(POINT_CHARTS[kind] || kind === 'hbar')) { return; }
        el.__dvMarks = true;
        chart.on('click', (e) => {
          const marks = marksOf(cur);
          if (!marks.some(hasEffects)) { return; }
          const d = e && e.data ? e.data : null;
          const find = (m) => { let i = marks.indexOf(m); if (i < 0 && m) { const t = JSON.stringify(m); i = marks.findIndex((x) => JSON.stringify(x) === t); } return i; };   // the engine may hold a copy
          const trig = kind === 'hbar' ? 'bar-click' : 'point-click';                // the donut's slices are the bars (contract 1.2)
          let ix = kind === 'hbar' ? find(d && d.bar) : kind === 'scatter' ? find(d && d.point) : kind === 'waterfall' ? find(d && d.step) : kind === 'treemap' ? find(d && d.cell) : kind === 'surface' ? surfaceIndex(d, cur.data) : e.dataIndex;
          if (kind === 'candlestick' && e.seriesIndex > 0) { ix = -1; }
          if (Number.isInteger(ix) && ix >= 0) { ctx.fire(String(cur.id), trig, ix); }
        });
        if (marksOf(cur).some(hasEffects)) { el.classList.add('dv-pick'); }
      };
      return {
        update(p) {
          cur = p;
          el.__drishti = { kind: k, data: p.data };
          const fresh = dataTable(ctx, kind, p.data);
          fresh.open = table.open;
          table.replaceWith(fresh);
          table = fresh;
          if (extras) { extras.update(p, fresh); }
          if (el.hasAttribute('data-r-chart')) { ctx.charts().then((pc) => (gone ? null : pc.update(el))).catch((err) => { if (!gone) { words(say(ctx.messages, 'partFailed', { reason: (err && err.message) || 'unknown' })); } }); }
        },
        dispose() {
          gone = true;
          const win = doc.defaultView, E = win && win.echarts, c = E && E.getInstanceByDom && E.getInstanceByDom(el);
          if (c) { c.dispose(); }
          if (el.__drishtiGraph && el.__drishtiGraph.destroy) { el.__drishtiGraph.destroy(); }
          box.remove();
        }
      };
    }
  };
}

/* ---- hbar: bars scaled to the largest, as elements; the donut shape by the engine ---- */
const bars = {
  paint(body, panel, ctx) {
    if (panel.data.shape === 'donut') { return engineKind('hbar').paint(body, panel, ctx); }
    const doc = ctx.doc, d = panel.data, items = list(d.bars);
    const max = Math.max.apply(null, items.map((b) => Math.abs(Number(b && b.value) || 0)).concat([0]));
    const ul = h(doc, 'ul', { cls: 'dv-bars' }), marks = marksOf(panel);
    items.forEach((b) => {
      b = b || {};
      const share = max > 0 ? Math.abs(Number(b.value) || 0) / max : 0;
      const bar = h(doc, 'span', { cls: ['dv-bar', toneClass(b.tone) || 'dv-t-accent'].join(' '), style: { '--dv-share': String(Math.round(share * 1000) / 1000) } });
      const li = h(doc, 'li', {}, [h(doc, 'span', { cls: 'dv-bar-label', text: str(b.label) }), h(doc, 'span', { cls: 'dv-bar-track' }, [bar]),
        h(doc, 'span', { cls: 'dv-bar-text', text: str(b.text || b.value) })]);
      clickable(ctx, li, panel, 'bar-click', marks.indexOf(b), b);               // a bar that carries effects (contract 1.2)
      if (ctx.selecting && ctx.selecting(panel.id) && str(b.label)) {            // a bar in a panel the ViewModel's selects name sets that control to its label
        const label = str(b.label), go = () => ctx.emit('pick', { panel: panel.id, pick: label, ev: null });
        li.classList.add('dv-pick'); li.setAttribute('data-pick', label); li.setAttribute('role', 'button');
        if (!li.hasAttribute('tabindex')) { li.setAttribute('tabindex', '0'); }
        li.addEventListener('click', go);
        li.addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); go(); } });
      }
      ul.appendChild(li);
    });
    body.appendChild(ul);
    if (typeof d.total === 'string' && d.total) { body.appendChild(h(doc, 'p', { cls: 'dv-more', text: d.total })); }
    return { dispose() { while (body.firstChild) { body.removeChild(body.firstChild); } } };
  }
};

/* ---- gauge: a level out of a maximum ---- */
const gauge = {
  paint(body, panel, ctx) {
    const doc = ctx.doc, d = panel.data, v = Number(d.value), max = Number(d.max) || 0, min = typeof d.min === 'number' && isFinite(d.min) ? d.min : 0;      // contract 1.7: the dial starts at min
    const span = max - min, share = span > 0 && isFinite(v) ? Math.max(0, Math.min(1, (v - min) / span)) : 0;
    const text = typeof d.text === 'string' && d.text ? d.text : str(d.value);
    const own = typeof d.tone === 'string' && d.tone ? toneClass(d.tone) : '';      // contract 1.7: the server's tone; with none a 1.6 view keeps the dial's own 80 and 100 per cent colours
    const meter = h(doc, 'div', { cls: 'dv-gauge', attrs: { role: 'meter', 'aria-valuemin': str(min), 'aria-valuemax': str(max), 'aria-valuenow': isFinite(v) ? str(v) : null,
      'aria-valuetext': text, 'aria-label': typeof d.label === 'string' && d.label ? d.label : (panel.title || panel.id) } },
    [h(doc, 'span', { cls: 'dv-gauge-fill' + (typeof d.tone === 'string' && d.tone ? (own ? ' ' + own : ' dv-t-accent') : share >= 1 ? ' dv-t-bad' : share >= 0.8 ? ' dv-t-warn' : ' dv-t-accent'), style: { '--dv-share': String(Math.round(share * 1000) / 1000) } })]);
    const box = h(doc, 'div', { cls: 'dv-gauge-box' }, [h(doc, 'div', { cls: 'dv-gauge-text', text: text }), meter,
      typeof d.label === 'string' && d.label ? h(doc, 'div', { cls: 'dv-metric-caption', text: d.label }) : null]);
    body.appendChild(box);
    clickable(ctx, box, panel, 'point-click', 0, marksOf(panel)[0]);            // the gauge is one mark (contract 1.2)
    return { dispose() { box.remove(); } };
  }
};

/* ---- bullet (contract 1.2): one figure on a band with its bounds and warning zones, as elements ---- */
const bullet = {
  paint(body, panel, ctx) {
    const doc = ctx.doc, d = panel.data, min = Number(d.min) || 0, max = Number(d.max), span = max > min ? max - min : 1;
    const at = (v) => String(Math.round(Math.max(0, Math.min(1, (Number(v) - min) / span)) * 1000) / 1000);
    const track = h(doc, 'div', { cls: 'dv-bullet', attrs: { role: 'meter', 'aria-valuemin': str(min), 'aria-valuemax': str(max),
      'aria-valuenow': d.value === null || d.value === undefined ? null : str(d.value), 'aria-valuetext': str(d.text), 'aria-label': str(d.label || panel.title || panel.id) } },
    list(d.bands).map((b) => h(doc, 'span', { cls: 'dv-bullet-band ' + (toneClass(b && b.tone) || ''), style: { '--dv-from': at(Math.min(b.from, b.to)), '--dv-to': at(Math.max(b.from, b.to)) } }))
      .concat([d.lower, d.upper].filter((v) => v !== null && v !== undefined).map((v) => h(doc, 'span', { cls: 'dv-bullet-bound', style: { '--dv-at': at(v) } })))
      .concat(d.value === null || d.value === undefined ? [] : [h(doc, 'span', { cls: 'dv-bullet-mark ' + (toneClass(d.tone) || 'dv-t-accent'), style: { '--dv-at': at(d.value) } })]));
    const scale = h(doc, 'div', { cls: 'dv-bullet-scale' }, [h(doc, 'span', { text: str(d.lowerText) }), h(doc, 'span', { text: str(d.upperText) })]);
    const box = h(doc, 'div', { cls: 'dv-gauge-box dv-bullet-box' }, [h(doc, 'div', { cls: 'dv-gauge-text ' + (toneClass(d.tone) || ''), text: str(d.text) }), track, scale,
      d.label || d.caption ? h(doc, 'div', { cls: 'dv-metric-caption', text: str(d.caption || d.label) }) : null]);
    body.appendChild(box);
    return { dispose() { box.remove(); } };
  }
};

CHART_KINDS.forEach((k) => defineKind(k, engineKind(k)));
defineKind('bullet', bullet);
defineKind('hbar', bars);
defineKind('gauge', gauge);

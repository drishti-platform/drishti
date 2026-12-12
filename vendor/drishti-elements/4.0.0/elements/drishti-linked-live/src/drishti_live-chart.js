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
/* The live chart: rows pushed to a Chart are drawn INCREMENTALLY. A line or an area over a time or value axis keeps its series arrays; a push adds the new
   points at the end, drops the points that left the rolling window (by count: live.keep, or by time: live.keepMs, counted from the newest x) and gives the
   engine the new arrays once (setOption in merge mode, no option rebuilt by the kind's builder). All the rows pushed within one paint are ONE apply (never a
   late frame: the last point of the last push is on the chart at the next paint). Anything the increment cannot keep exactly equal to a rebuild (a stack, a
   split by member, sums on a repeated x, an x that does not grow, a map, frames) takes the chart's own path (apply, then a throttled rebuild): it is
   counted in stats.rebuilt, never wrong. The rows are the server's; nothing is added up here. */

import { frameTimer } from './drishti_live-adapter.js';

/** @private the instant of an x the chart reads as time (a Date, epoch ms, or text: a bare day is read as UTC midnight, as the chart's builder does) */
function timeOf(v) {
  if (typeof v === 'number') { return v; }
  if (v instanceof Date) { return v.getTime(); }
  const t = String(v);
  return Date.parse(t.length === 10 ? t + 'T00:00:00Z' : t);
}
const numOf = (v) => { if (v === null || v === undefined || v === '') { return null; } const n = typeof v === 'number' ? v : Number(v); return Number.isFinite(n) ? n : null; };
const fieldName = (e) => (!e ? null : typeof e === 'string' ? e : e.field || null);

/**
 * The incremental drawing of one Chart.
 */
export class LiveChart {
  /**
   * @param {Object} chart a drishti-chart Chart
   * @param {{paint: ?function(function()): *}} [o] paint: the frame timer (default requestAnimationFrame)
   */
  constructor(chart, o) {
    o = o || {};
    this.chart = chart; this._paint = o.paint || frameTimer; this._q = []; this._on = false; this._dead = false;
    this.stats = { pushed: 0, applies: 0, incremental: 0, rebuilt: 0, dropped: 0 };
  }

  /**
   * Rows to add; they are drawn at the next paint with every other row pushed before it.
   * @param {Object[]} rows
   * @returns {void}
   */
  push(rows) { if (this._dead || !rows || !rows.length) { return; } this.stats.pushed += rows.length; this._q.push(rows); this._want(); }

  /**
   * A live delta {add, update, remove} (what LiveDeltaAdapter.onDelta gives): adds are incremental, a change to a held row is the chart's own path.
   * @param {{add: ?Object[], update: ?Object[], remove: ?Array}} d
   * @returns {void}
   */
  delta(d) {
    if (this._dead) { return; }
    if ((d.update && d.update.length) || (d.remove && d.remove.length)) { this.flush(); this._rebuild({ add: d.add, update: d.update, remove: d.remove }); return; }
    this.push(d.add);
  }

  /** @private */
  _want() { if (this._on) { return; } this._on = true; this._paint(() => { this._on = false; this.flush(); }); }

  /**
   * Draws what waits now (one apply).
   * @returns {void}
   */
  flush() {
    if (this._dead || !this._q.length) { return; }
    const rows = [].concat.apply([], this._q);
    this._q = [];
    this.stats.applies++;
    if (!this._increment(rows)) { this._rebuild({ add: rows }); }
  }

  /** @private the chart's own path: its rows change, it draws again throttled */
  _rebuild(tx) {
    const c = this.chart, live = c.spec.live || {};
    this.stats.rebuilt++;
    if (live.keepMs && tx.add && tx.add.length) { const xf = fieldName(c.spec.x), at = (r) => timeOf(r[xf]), newest = tx.add.reduce((m, r) => Math.max(m, at(r)), -Infinity), keep = c.rows.filter((r) => newest - at(r) <= live.keepMs); c.rows.splice(0, c.rows.length, ...keep); }
    c.apply(tx);
  }

  /** @private the series the increment may extend, or null when this chart needs its builder */
  _plan() {
    const c = this.chart, s = c.spec, b = c.built;
    if (!b || !b.option || !c.engine || c.map || (s.kind !== 'line' && s.kind !== 'area')) { return null; }
    const xt = s.x && s.x.type, time = xt === 'time' || xt === 'temporal';
    if (!time && xt !== 'value' && xt !== 'quantitative') { return null; }
    if (s.stack || s.sort || (s.frames && s.frames.field) || s.colourWhen || (s.marks && s.marks.length) || (s.series && s.series.by) || (s.colour && s.colour.field) || s.x.scale === 'log') { return null; }
    const series = b.option.series, want = Array.isArray(s.series) ? s.series.length : 1;
    if (!series || series.length !== want || !series.every((q) => q.type === 'line' && q.field && !q.mark && !q.helper && !q.markArea)) { return null; }
    if (s.series && Array.isArray(s.series) && s.series.some((d) => d.interval)) { return null; }
    return { series: series, time: time, xf: fieldName(s.x) };
  }

  /** @private adds the rows to the series in place; false when the chart must rebuild */
  _increment(rows) {
    const c = this.chart, p = this._plan();
    if (!p || !p.xf || c.rows !== c.drawn) { return false; }
    const live = c.spec.live || {}, idf = c.spec.id || live.key, xs = rows.map((r) => (p.time ? timeOf(r[p.xf]) : numOf(r[p.xf])));
    const head = p.series[0].data, last = head.length ? head[head.length - 1].value[0] : -Infinity;
    for (let i = 0; i < xs.length; i++) { if (!Number.isFinite(xs[i]) || xs[i] <= (i ? xs[i - 1] : last)) { return false; } }
    const base = c.rows.length;
    rows.forEach((r) => c.rows.push(r));
    p.series.forEach((s) => rows.forEach((r, k) => { const v = numOf(r[s.field]); if (v !== null) { s.data.push({ value: [xs[k], v], r: [base + k], ids: [idf && r[idf] !== undefined && r[idf] !== null ? String(r[idf]) : String(base + k)] }); } }));
    let drop = live.keep && c.rows.length > live.keep ? c.rows.length - live.keep : 0;
    if (live.keepMs) { const newest = xs[xs.length - 1]; while (drop < c.rows.length - 1 && newest - (p.time ? timeOf(c.rows[drop][p.xf]) : numOf(c.rows[drop][p.xf])) > live.keepMs) { drop++; } }
    if (drop) {
      c.rows.splice(0, drop); this.stats.dropped += drop;
      p.series.forEach((s) => { let j = 0; while (j < s.data.length && s.data[j].r[0] < drop) { j++; } s.data.splice(0, j); s.data.forEach((d) => { d.r = [d.r[0] - drop]; }); });
    }
    c.engine.setOption({ series: p.series.map((s) => ({ data: s.data })) });
    this.stats.incremental++;
    c.emit('dataUpdated', { added: rows.length, dropped: drop, incremental: true });
    return true;
  }

  /**
   * Stops (what waits is dropped).
   * @returns {void}
   */
  dispose() { this._dead = true; this._q = []; }
}

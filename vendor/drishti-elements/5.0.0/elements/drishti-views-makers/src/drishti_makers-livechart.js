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
/* The live chart panel (Rachana 1.7, SPEC 2.15.8a; mock-up 2 option A): a `chart` panel whose dataset follows a live table and that writes `last`
   ({choicesMs, defaultMs}, the time windows a reader may pick). The panel adds a toolbar over the chart (window chips, Pause, a status chip) and a banner
   when the feed is stale; the drawing is drishti-linked-live's LiveChart (new points added to the series, the points past the window dropped, one paint
   for everything that arrived). The window is counted back from the NEWEST x held, never from the clock of this page, so a feed that stops is never
   extended, and a stale line is drawn grey. Pause is the reader's state (no key): the chart stays as it was and says how many rows came since.
   The rows are the server's; nothing is added up here. LiveWindow below is the logic without a page (Node-tested); liveChart is the page. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { say, rowKey, derive, tbtn } from '../../drishti-views-core/src/drishti_index.js';
import { chartSpec } from '../../drishti-views-kinds/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

/** The most rows a live panel follows (SPEC 2.13: window 1..5,000). */
const MOST = 5000;

/** The instant of an x as milliseconds (a bare day is UTC midnight, as the chart reads it); NaN when it is none. */
export function timeOf(v) {
  if (typeof v === 'number') { return v; }
  if (v instanceof Date) { return v.getTime(); }
  if (v === null || v === undefined) { return NaN; }
  const t = String(v);
  return Date.parse(t.length === 10 ? t + 'T00:00:00Z' : t);
}

/**
 * The windows a chart panel offers (DataChart.last), or null when it offers none.
 * @param {Object} d the panel's data
 * @returns {?{choices: number[], def: number}} choices ascending in milliseconds; def one of them
 */
export function lastChoices(d) {
  const l = d && d.last;
  if (!l || !Array.isArray(l.choicesMs)) { return null; }
  const choices = l.choicesMs.filter((n) => typeof n === 'number' && isFinite(n) && n > 0);
  if (!choices.length) { return null; }
  return { choices: choices, def: choices.indexOf(l.defaultMs) >= 0 ? l.defaultMs : choices[0] };
}

/**
 * The width of a time bucket a chart panel asks for (DataChart.bucketMs, Rachana 1.8, SPEC 2.16.4), or 0. The SERVER buckets the time x and combines the rows of a
 * bucket with the panel's agg on every re-ask: the painter asks with the width and never adds up.
 * @param {Object} d the panel's data
 * @returns {number} milliseconds
 */
export function bucketOf(d) {
  return d && typeof d.bucketMs === 'number' && isFinite(d.bucketMs) && d.bucketMs > 0 ? d.bucketMs : 0;
}

/** A window as the chip says it: 30000 is 30s, 60000 is 1m, 3600000 is 1h. */
export function windowText(ms) {
  if (ms % 3600000 === 0) { return ms / 3600000 + 'h'; }
  if (ms % 60000 === 0) { return ms / 60000 + 'm'; }
  if (ms % 1000 === 0) { return ms / 1000 + 's'; }
  return ms + 'ms';
}

/** The logic of one live chart panel: the rows held by key, the window, the reader's pause and what came since. */
export class LiveWindow {
  /**
   * @param {{x: string, key: string[], ms: number, size: number}} o x the time field, key the row key, ms the window, size the most rows held
   */
  constructor(o) {
    this.x = o.x; this.key = o.key || []; this.ms = o.ms; this.size = Math.min(o.size > 0 ? o.size : MOST, MOST);
    this.held = new Map(); this.paused = false; this.frozen = null; this.behind = 0; this.stale = false;
  }

  /** @private */
  id(r) { return rowKey(r, this.key, -1); }

  /**
   * Applies one table patch ({reset, remove, update, add}).
   * @param {Object} p
   * @returns {{added: Object[], rebuild: boolean}} the rows to draw on the end, and whether the held rows changed in another way
   */
  apply(p) {
    const added = []; let rebuild = false;
    if (!p) { return { added: added, rebuild: false }; }
    if (Array.isArray(p.reset)) { this.held.clear(); p.reset.forEach((r) => this.held.set(this.id(r), Object.assign({}, r))); rebuild = true; }
    list(p.remove).forEach((k) => { if (this.held.delete(Array.isArray(k) ? k.map((v) => (v === null || v === undefined ? '' : String(v))).join('\u001f') : String(k))) { rebuild = true; } });
    list(p.update).forEach((r) => { const id = this.id(r), was = this.held.get(id); if (was) { this.held.set(id, Object.assign({}, was, r)); rebuild = true; } else { this.held.set(id, Object.assign({}, r)); added.push(r); } });
    list(p.add).forEach((r) => { const id = this.id(r); if (this.held.has(id)) { this.held.set(id, Object.assign({}, this.held.get(id), r)); rebuild = true; } else { this.held.set(id, Object.assign({}, r)); added.push(r); } });
    if (this.held.size > this.size) { this.trim(); rebuild = true; }
    if (this.paused) { this.behind += added.length + (rebuild ? 1 : 0); }
    return { added: added, rebuild: rebuild };
  }

  /** @private the oldest rows leave when more are held than the panel follows */
  trim() {
    const all = this.sorted(Array.from(this.held.entries()).map((e) => e[1])), drop = all.length - this.size;
    for (let i = 0; i < drop; i++) { this.held.delete(this.id(all[i])); }
  }

  /** @private rows oldest first (the sort is stable: rows of one instant keep their order) */
  sorted(rows) { return rows.map((r, i) => [r, i, timeOf(r[this.x])]).sort((a, b) => (a[2] === b[2] ? a[1] - b[1] : (isNaN(a[2]) ? -1 : isNaN(b[2]) ? 1 : a[2] - b[2]))).map((e) => e[0]); }

  /** The rows to draw: the window back from the newest x, oldest first; while paused, the rows as they were. */
  rows() {
    const all = this.paused && this.frozen ? this.frozen : this.sorted(Array.from(this.held.values()));
    let newest = -Infinity;
    all.forEach((r) => { const t = timeOf(r[this.x]); if (t > newest) { newest = t; } });
    return newest === -Infinity ? all.slice() : all.filter((r) => { const t = timeOf(r[this.x]); return isNaN(t) || newest - t <= this.ms; });
  }

  /** @param {number} ms the window the reader picked */
  setWindow(ms) { this.ms = ms; }

  /** The reader pauses: the chart keeps the rows it shows. */
  pause() { if (!this.paused) { this.frozen = this.sorted(Array.from(this.held.values())); this.paused = true; this.behind = 0; } }

  /** The reader resumes: the rows that came meanwhile are drawn. */
  resume() { this.paused = false; this.frozen = null; this.behind = 0; }

  /** @returns {string} live, paused or stale: what the status chip says (the reader's pause wins over the feed's state) */
  status() { return this.paused ? 'paused' : this.stale ? 'stale' : 'live'; }
}

/** One chip of the toolbar's window group. */
const chip = (doc, ms, on, onPick) => {
  const b = tbtn(doc, { cls: 'dv-live-win', text: windowText(ms), attrs: { 'aria-pressed': on ? 'true' : 'false', 'data-ms': String(ms) } });
  b.addEventListener('click', () => onPick(ms));
  return b;
};

/**
 * The maker of a chart panel that follows a live table with `last`: the toolbar, the banner and the drishti-linked-live drawing.
 * @param {Object} C drishti-chart
 * @param {HTMLElement} box the chart's box
 * @param {Object} panel
 * @param {Object} ds the dataset (its def.live names the table)
 * @param {Object} ctx the painter's context
 * @returns {Promise<{component: Object, change: function(): void, destroy: function(): void}>}
 */
export function liveChart(C, box, panel, ds, ctx) {
  const d = panel.data, ref = ds.def.live || {}, t = ctx.tables(ref), last = lastChoices(d), doc = ctx.doc;
  if (!t) { throw new Error(say(ctx.messages, 'noTables', { name: String(ref.table) })); }
  const size = ref.window > 0 ? ref.window : MOST, win = new LiveWindow({ x: d.x, key: ds.key, ms: last.def, size: size });
  const q = { x: d.x, by: d.by, split: d.split, y: list(d.y), carry: [], limit: 0 };
  const bar = h(doc, 'div', { cls: 'dv-live-bar', attrs: { role: 'toolbar', 'aria-label': say(ctx.messages, 'liveWindows') } });
  const chips = h(doc, 'span', { cls: 'dv-live-wins', attrs: { role: 'group' } });
  const pz = tbtn(doc, { cls: 'dv-live-pause', attrs: { 'aria-pressed': 'false' } });
  const st = h(doc, 'span', { cls: 'dv-chip dv-live-status', attrs: { role: 'status', 'aria-live': 'polite' } });
  const banner = h(doc, 'p', { cls: 'dv-live-stale dv-hide', attrs: { role: 'status' } });
  const bw = h(doc, 'span', { cls: 'dv-chip dv-live-bucket', text: bucketOf(d) ? say(ctx.messages, 'liveBucket', { width: windowText(bucketOf(d)) }) : '' });
  [st].concat(bucketOf(d) ? [bw] : [], [h(doc, 'span', { cls: 'dv-live-gap' }), chips, pz]).forEach((e) => bar.appendChild(e));
  box.parentNode.insertBefore(bar, box);
  box.parentNode.insertBefore(banner, box);
  let chart = null, live = null, gone = false, timer = null, lastApply = 0, queued = [], dirty = false, schemaTimer = null;
  const paintBar = () => {
    chips.textContent = '';
    last.choices.forEach((ms) => chips.appendChild(chip(doc, ms, ms === win.ms, pick)));
    const s = win.status();
    st.className = 'dv-chip dv-live-status dv-t-' + (s === 'live' ? 'ok' : s === 'paused' ? 'warn' : 'bad');
    st.textContent = say(ctx.messages, s === 'live' ? 'liveOn' : s === 'paused' ? 'livePaused' : 'liveStale') + (s === 'paused' && win.behind ? ' · ' + say(ctx.messages, 'liveBehind', { count: String(win.behind) }) : '');
    pz.textContent = say(ctx.messages, win.paused ? 'liveResume' : 'livePause');
    pz.setAttribute('aria-pressed', win.paused ? 'true' : 'false');
    box.classList.toggle('dv-live-grey', win.stale && !win.paused);
    banner.classList.toggle('dv-hide', !(win.stale && !win.paused));
  };
  const spec = (rows) => {
    const s = chartSpec(d, ds, derive(rows, q)), f = ds.field(d.x);
    if (s.x && f && /date|time/.test(String(f.type))) { s.x.type = 'time'; }
    s.live = { keepMs: win.ms, key: ds.key && ds.key[0] };
    return s;
  };
  const redraw = () => { if (chart && !gone) { chart.setSpec(spec(win.rows())); } };
  const flush = () => {
    timer = null; lastApply = Date.now();
    if (gone || !chart || win.paused) { queued = []; dirty = false; return; }
    if (dirty || !live) { queued = []; dirty = false; redraw(); return; }
    const rows = queued; queued = [];
    if (rows.length) { live.push(rows); }
  };
  const want = () => {                                          // the entry's `every` throttles the drawing; everything that arrived goes in one go
    if (timer !== null) { return; }
    const wait = Math.max(0, (ref.everyMs || 0) - (Date.now() - lastApply));
    timer = ctx.doc.defaultView.setTimeout(flush, wait);
  };
  function pick(ms) { win.setWindow(ms); dirty = true; paintBar(); if (!win.paused) { want(); } else { redraw(); } }
  pz.addEventListener('click', () => { if (win.paused) { win.resume(); dirty = true; want(); } else { win.pause(); } paintBar(); });
  const onPatch = (p) => {
    if (gone) { return; }
    const r = win.apply(p);
    if (!win.paused) { if (r.rebuild) { dirty = true; } else { queued = queued.concat(r.added); } want(); } else { paintBar(); }
  };
  const query = Object.assign({ limit: size, sort: [{ col: d.x, dir: 'desc' }] }, ref.filter ? { filter: ref.filter } : {}, bucketOf(d) ? { bucket: { x: d.x, ms: bucketOf(d) } } : {});   // the server buckets (SPEC 2.16.4)
  let follow = null;
  const read = () => t.page(query).then((page) => {
    if (gone) { return null; }
    win.held.clear(); list(page.rows).slice(0, size).forEach((r) => win.held.set(win.id(r), Object.assign({}, r)));
    return (chart ? Promise.resolve() : start()).then(() => {
      if (gone) { return; }
      if (dirty || queued.length || chart) { dirty = true; want(); }
      if (follow) { follow.stop(); }
      follow = page.version ? t.follow(page.version, Array.from(win.held.values()).map((r) => list(ds.key).map((k) => r[k])), false, onPatch, () => { follow = null; if (!gone) { read(); } }) : null;
    });
  });
  const start = () => ctx.library('drishti-linked-live').then((L) => {
    if (gone) { return; }
    chart = new C.Chart(box, spec(win.rows()), { density: ctx.density || 'compact', height: (panel.height || 0) > 0 ? Math.max(160, panel.height * 32) : 280 });
    live = new L.LiveChart(chart);
    paintBar();
  });
  const schemaOf = () => (typeof t.schema === 'function' ? Promise.resolve().then(() => t.schema()).then((s) => s || null, () => null) : Promise.resolve(null));
  const watch = () => {                                         // the table's state: the feed stopped (stale) or the server paused it
    schemaTimer = ctx.doc.defaultView.setTimeout(() => schemaOf().then((s) => {
      if (gone) { return; }
      const state = s && s.live && s.live.state, was = win.stale;
      win.stale = state === 'stale' || state === 'paused';
      banner.textContent = say(ctx.messages, 'liveStaleLine', { reason: (s && s.live && s.live.reason) || '' });
      if (was !== win.stale) { paintBar(); }
      watch();
    }), ctx.schemaEvery || 15000);
  };
  return read().then(() => {
    paintBar();
    watch();
    return {
      get component() { return chart; },
      change() { /* a live dataset is changed by its table's patches, never by the view's rows op */ },
      destroy() {
        gone = true;
        if (timer !== null) { ctx.doc.defaultView.clearTimeout(timer); }
        if (schemaTimer !== null) { ctx.doc.defaultView.clearTimeout(schemaTimer); }
        if (follow) { follow.stop(); }
        if (live) { live.dispose(); }
        if (chart) { chart.destroy(); }
        bar.remove(); banner.remove();
      }
    };
  });
}

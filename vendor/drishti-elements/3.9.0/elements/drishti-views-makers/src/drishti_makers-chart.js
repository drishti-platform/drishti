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
/* The chrome around a chart (the makers part): the legend (with the limit, and a donut's shares), the foot (mark text, source, more not drawn,
   a candlestick's last and change), the accessible name, a graph's entity list, a surface's Heatmap | 3D buttons and a map's list of places.
   Loaded beside the chart engine the first time a view has a chart, so a page of words and tables never carries it. */
import { h, buttonEl } from '../../drishti-kernel/src/drishti_index.js';
import { say, toneClass, linkTo } from '../../drishti-views-core/src/drishti_index.js';
import { asText as str } from '../../drishti-kernel/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

const SWATCHES = ['link', 'accent', 'ok', 'neg', 'warn', 'bad', 'muted', 'ink'];
const TONES = new Set(SWATCHES.concat(['pos']));
/**
 * The legend of a line or an area of several series (contract 1.2 layers or by), as elements: each series' name and its colour (the
 * series' tone, else the palette's place, as drishti-chart draws it); a bar, an area or a point says so in its swatch's shape.
 */
function legendOf(ctx, kind, d) {
  const doc = ctx.doc, m = ctx.messages;
  if (kind === 'hbar') {                                         // a donut: each label with its amount and its share of the whole
    const ok = list(d && d.bars).filter((b) => b && typeof b.value === 'number');
    const whole = ok.reduce((a, b) => a + Math.abs(b.value), 0) || 1;
    return ok.length ? h(doc, 'ul', { cls: 'dv-legend dv-donut-legend', attrs: { 'aria-label': say(m, 'legend') } }, ok.map((b, i) => h(doc, 'li', {}, [
      h(doc, 'span', { cls: 'dv-sw dv-sw-bar', style: { '--dv-sw': 'var(--d-' + SWATCHES[i % SWATCHES.length] + ')' } }), str(b.label) + ' ',
      h(doc, 'span', { cls: 'dv-mono', text: str(b.text || b.value) + ' · ' + (Math.abs(b.value) / whole * 100).toFixed(1) + '%' })]))) : null;
  }
  const s = (kind === 'line' || kind === 'area') ? list(d && d.series) : [];
  const limit = d && d.limit !== undefined && d.limit !== null && d.limit !== false;
  if (s.length < 2 && !limit) { return null; }
  const items = s.map((x, i) => {
    const tone = x && TONES.has(x.tone) ? x.tone : i > 0 ? SWATCHES[i % SWATCHES.length] : 'link';
    return h(doc, 'li', {}, [h(doc, 'span', { cls: 'dv-sw dv-sw-' + ((x && x.mark) || 'line'), style: { '--dv-sw': 'var(--d-' + tone + ')' } }),
      str(x && x.label) + (x && x.axis === 'right' ? ' (right)' : '')]);
  });
  if (limit) { items.push(h(doc, 'li', {}, [h(doc, 'span', { cls: 'dv-sw dv-sw-limit', style: { '--dv-sw': 'var(--d-bad)' } }), str(d.limitLabel) || say(m, 'limitLabel')])); }
  return h(doc, 'ul', { cls: 'dv-legend', attrs: { 'aria-label': say(m, 'legend') } }, items);
}

/** The foot under a chart: the producer's mark text and its source entity (a link); a scatter's or graph's "more not drawn"; a candlestick's last and change. */
function footOf(ctx, kind, d) {
  const doc = ctx.doc, m = ctx.messages, kids = [];
  d = d || {};
  if (kind === 'line' || kind === 'area') {
    if (typeof d.markText === 'string' && d.markText) { kids.push(h(doc, 'span', { cls: 'dv-mono', text: d.markText })); }
    if (d.source && typeof d.source === 'object' && d.source.id) { kids.push(linkTo(ctx, { kind: d.source.kind, id: d.source.id, mnemonic: d.source.mnemonic || null }, str(d.source.id))); }
  } else if (kind === 'scatter' && d.more) { kids.push(h(doc, 'span', { text: say(m, 'chartMorePoints', { count: d.more }) }));
  } else if (kind === 'graph' && d.more) { kids.push(h(doc, 'span', { text: say(m, 'chartMoreEntities', { count: d.more }) }));
  } else if (kind === 'histogram') {
    const marks = list(d.markers).map((k) => h(doc, 'span', { cls: 'dv-foot-mark' }, [h(doc, 'span', { cls: 'dv-sw ' + 'dv-sw-line', style: { '--dv-sw': 'var(--d-' + (TONES.has(k && k.tone) ? k.tone : 'accent') + ')' } }), str((k && k.label) || say(m, 'markerWord')) + ' ', h(doc, 'span', { cls: 'dv-mono', text: str(k && k.text) })]));
    kids.push.apply(kids, marks);
    kids.push(h(doc, 'span', { cls: 'dv-mono', text: say(m, d.dropped ? 'valuesDropped' : 'valuesLeftOut', { count: d.count || 0, dropped: d.dropped }) }));
  } else if (kind === 'candlestick' && d.last) {
    kids.push(h(doc, 'span', {}, [say(m, 'lastWord') + ' ', h(doc, 'span', { cls: 'dv-mono', text: str(d.last) })]));
    kids.push(h(doc, 'span', { cls: 'dv-mono ' + toneClass(d.tone), text: str(d.change) }));
  }
  return kids.length ? h(doc, 'div', { cls: 'dv-chart-foot' }, kids) : null;
}

/** The accessible name of a chart: the title and what the picture holds, by kind (as the server's macros word it). */
function labelOf(ctx, kind, panel) {
  const d = panel.data || {}, m = ctx.messages, title = panel.title || panel.id, n = (x) => list(x).length;
  let what = '';
  if (kind === 'line' || kind === 'area') { what = list(d.x).map(str).join(', ');
  } else if (kind === 'surface') { what = say(m, 'chartGrid', { rows: n(d.y), cols: n(d.x) });
  } else if (kind === 'hbar') { what = say(m, 'chartShares', { count: list(d.bars).filter((b) => b && typeof b.value === 'number').length, total: str(d.total) });
  } else if (kind === 'waterfall') { const st = list(d.steps), last = st[st.length - 1]; what = say(m, 'chartSteps', { count: st.length }) + (last && last.text ? say(m, 'chartEnding', { text: last.text }) : '');
  } else if (kind === 'histogram') { what = say(m, 'chartValues', { count: d.count || 0, bins: n(d.bins) });
  } else if (kind === 'scatter') { what = say(m, 'chartPoints', { count: n(d.points), x: d.xLabel || 'x', y: d.yLabel || 'y' });
  } else if (kind === 'candlestick') { const cs = list(d.candles); what = say(m, 'chartBars', { count: cs.length }) + (cs.length ? say(m, 'chartFromTo', { from: str(cs[0] && cs[0].x), to: str(cs[cs.length - 1] && cs[cs.length - 1].x) }) : '') + (d.last ? say(m, 'chartLast', { last: d.last }) : '');
  } else if (kind === 'graph') { what = say(m, 'chartGraph', { count: n(d.nodes), relations: n(d.edges) }); }
  return what ? title + ': ' + what : title;
}

/** A graph's entities as a list under the chart (a keyboard reaches each; the focus is badged), as the server's macro lists them. */
function entitiesOf(ctx, d) {
  const doc = ctx.doc, ns = list(d && d.nodes);
  if (!ns.length) { return null; }
  const ul = h(doc, 'ul', { cls: 'dv-links dv-entities' }, ns.map((n) => {
    n = n || {};
    const name = str(n.label || n.id), link = n.link && typeof n.link === 'object' && n.link.kind && n.link.id ? linkTo(ctx, n.link, name) : name;
    return h(doc, 'li', {}, [h(doc, 'span', { cls: 'dv-links-label', text: str(n.group) }), h(doc, 'span', {}, [link, n.focus ? h(doc, 'span', { cls: 'dv-chip', text: say(ctx.messages, 'thisView') }) : null])]);
  }));
  return h(doc, 'details', { cls: 'dv-data dv-entities-box' }, [h(doc, 'summary', { text: say(ctx.messages, 'entities') }), ul]);
}


/**
 * Draws a chart's chrome around its picture and keeps it current.
 * @param {Object} ctx the painter's context
 * @param {string} kind
 * @param {HTMLElement} box the chart's box (the picture, then the data table)
 * @param {HTMLElement} el the picture's element
 * @param {HTMLElement} table the data table (the chrome goes before it; the entity list after)
 * @param {Object} panel
 * @returns {{update(panel, table): void, places(places: Array, note: string): void}}
 */
export function chartExtras(ctx, kind, box, el, table, panel) {
  const doc = ctx.doc, m = ctx.messages;
  let legend = null, foot = null, ents = null, tools = null, placesBox = null, note = null, at = table;
  const swap = (old, now, before) => { if (old && now) { old.replaceWith(now); } else if (old) { old.remove(); } else if (now) { box.insertBefore(now, before); } return now; };
  if (kind === 'surface') {
    const view = () => el.getAttribute('data-view') || 'heatmap';
    const btn = (v, text, title) => buttonEl(doc, { cls: 'dv-tool-btn', text: text, attrs: { type: 'button', 'data-surface-view': v, 'aria-pressed': view() === v ? 'true' : 'false', title: title } });
    const b1 = btn('heatmap', say(m, 'surfaceHeatmap'), say(m, 'surfaceHeatmap')), b2 = btn('3d', say(m, 'surface3d'), say(m, 'surface3dTitle'));
    tools = h(doc, 'div', { cls: 'dv-surface-tools' }, [b1, b2]);
    tools.addEventListener('click', (e) => {
      const b = e.target.closest && e.target.closest('[data-surface-view]');
      if (!b) { return; }
      [b1, b2].forEach((x) => x.setAttribute('aria-pressed', x === b ? 'true' : 'false'));
      el.setAttribute('data-view', b.getAttribute('data-surface-view'));
      ctx.charts().then((pc) => pc.draw(box)).catch((err) => {
        const w = say(m, 'partFailed', { reason: (err && err.message) || 'unknown' });
        const old = box.querySelector('.dv-surface-note');
        if (old) { old.textContent = w; } else { box.insertBefore(h(doc, 'p', { cls: 'dv-chart-foot dv-surface-note', attrs: { role: 'status' }, text: w }), el.nextSibling); }
      });
    });
    box.insertBefore(tools, el);
  }
  if (kind === 'map') {
    note = h(doc, 'p', { cls: 'dv-chart-foot dv-map-note', attrs: { role: 'status', hidden: '' } });
    placesBox = h(doc, 'details', { cls: 'dv-data dv-places', attrs: { hidden: '' } });
  }
  const draw = (p, tbl) => {
    at = tbl;
    const d = p.data || {};
    el.setAttribute('aria-label', labelOf(ctx, kind, p));
    legend = swap(legend, legendOf(ctx, kind, d), at);
    foot = swap(foot, footOf(ctx, kind, d), at);
    if (kind === 'graph') { const e2 = entitiesOf(ctx, d); if (ents && e2) { e2.open = ents.open; ents.replaceWith(e2); ents = e2; } else if (ents) { ents.remove(); ents = null; } else if (e2) { box.appendChild(e2); ents = e2; } }
    if (placesBox) { placesBox.firstChild && (placesBox.firstChild.textContent = say(m, d.mode === 'region' ? 'placesRegion' : 'placesCountry')); }
  };
  draw(panel, table);
  if (note) { box.insertBefore(note, at); box.insertBefore(placesBox, at); }
  return {
    update: draw,
    places(places, text) {
      if (!placesBox) { return; }
      while (placesBox.firstChild) { placesBox.removeChild(placesBox.firstChild); }
      note.textContent = text || '';
      note.hidden = !text;
      if (!list(places).length) { placesBox.hidden = true; return; }
      placesBox.appendChild(h(doc, 'summary', { text: say(m, (panel.data || {}).mode === 'region' ? 'placesRegion' : 'placesCountry') }));
      placesBox.appendChild(h(doc, 'ul', { cls: 'dv-links dv-places-list' }, places.map((pl) => h(doc, 'li', {}, [h(doc, 'span', {}, [pl.link ? linkTo(ctx, pl.link, str(pl.name)) : str(pl.name)]), pl.text ? h(doc, 'span', { cls: 'dv-mono', text: str(pl.text) }) : null]))));
      placesBox.hidden = false;
    }
  };
}

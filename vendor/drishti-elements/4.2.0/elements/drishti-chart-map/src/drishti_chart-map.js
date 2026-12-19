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
/* drishti-chart-map: the map panel of the painter's charts, moved out of drishti-chart-panels (a lazy part). drawMap draws a map panel with a map helper
   (world and region modes, shading, links, bubbles, drill with a crumb back to the world) and resolves with its clickable places and its note.
   PanelCharts asks for it by the point chart.map when the first map panel is drawn. */
import { need, provide } from '../../drishti-kernel/src/drishti_index.js';
import { panelCompact, elementTooltips } from '../../drishti-chart-panels/src/drishti_index.js';

const TOKEN = /\{(iso3|iso2|code)\}/;
const upper = (v) => String(v == null ? '' : v).trim().toUpperCase();

/**
 * Draws a map panel with a map helper; resolves with its clickable places and its note.
 * @param {Object} E the engine (echarts)
 * @param {Object} G the map helper (world, region, find, option, codeOf): drishti-chart's geo part (createGeoHelper) or a host's own
 * @param {HTMLElement} el the chart's container
 * @param {Object} d the map panel's data (mode, region, highlight, shade, link, unit; contract 1.1: points, drawn as the helper's bubbles; contract 1.8: drill,
 *   a click on a shaded country zooms the map to that country's regions and a crumb leads back to the world; the painter asks and works out nothing)
 * @param {Object<string, string>} t panelTokens of the view
 * @param {function(Object): void} onLink a clicked place that names an entity ({kind, id})
 * @param {Object[]} chartsOut the engine instances drawn (the map's is added)
 * @param {?{ia: ?Object, emit: function(Object): void}} [pick] given when the panel has an interact mapping: a click on a shaded place reports the point (when the mapping has by), before any drill
 * @returns {Promise<?{places: Array<{name: string, link: Object, text: string}>, note: string}>} null when a later draw replaced this one
 */
export function drawMap(E, G, el, d, t, onLink, chartsOut, pick) {
  const drilled = d.drill === true && d.mode !== 'region' && typeof el.__drill === 'string' ? el.__drill : null;      // the country the reader zoomed to (the reader's state, never a key)
  if (d.drill !== true) { el.__drill = null; }
  const isRegion = d.mode === 'region' || !!drilled, tick = el.__tick = (el.__tick || 0) + 1;
  const zoom = d.drill === true || pick || el.__crumb ? need('chart.map', 'zoom') : null;                    // the lazy part of a map that drills or picks
  return Promise.all([G.world(), zoom]).then(([w, Z]) => {
    const c = isRegion ? G.find(w, drilled || d.region) : null;
    if (isRegion && !c) { throw new Error('unknown country'); }
    return (isRegion ? G.region(c.iso3) : Promise.resolve(w)).then((geo) => ({ w, geo, Z }));
  }).then(({ w, geo, Z }) => {
    if (tick !== el.__tick) { return null; }
    const link = drilled ? null : d.link, shade = drilled ? Z.regionShade(d.shade, geo) : d.shade, notes = [];       // zoomed in: the country's regions, with their own shading, and the links of the world left behind
    const codeFor = (raw) => { if (isRegion) { return upper(raw); } const f = G.find(w, raw); return f ? f.iso3 : null; };
    const lost = [], items = ((shade && shade.items) || []).map((i) => { const k = codeFor(i.code); if (!k) { lost.push(String(i.code)); } return k ? { code: k, value: i.value, text: i.text } : null; }).filter(Boolean);
    const highlight = d.highlight == null || drilled ? [] : [codeFor(d.highlight)].filter(Boolean);
    if (d.highlight != null && !drilled && !highlight.length) { notes.push('Not on the map: ' + d.highlight); }
    if (drilled && !shade) { notes.push(Z.noRegions(G.find(w, drilled) || { name: drilled })); }
    if (lost.length) { notes.push('Not on the map: ' + [...new Set(lost)].join(', ')); }
    if (shade && shade.note) { notes.push('Not shaded: ' + shade.note); }
    if (items.length) { notes.push('Shaded by ' + ((shade && shade.label) || 'value') + (d.unit ? ' (' + d.unit + ')' : '')); }
    let clickable = null, make = null;
    if (link) {
      const tk = TOKEN.exec(link.template);
      clickable = (link.codes || []).map((x) => (tk && tk[1] === 'iso2' ? codeFor(x) : upper(x))).filter(Boolean);
      make = (place) => {
        const rec = isRegion ? { code: place, iso2: null, iso3: geo.iso3 } : G.find(w, place);
        const v = tk[1] === 'code' ? place : tk[1] === 'iso2' ? rec && rec.iso2 : rec && rec.iso3;
        return v ? { kind: link.kind, id: link.template.replace(TOKEN, v) } : null;
      };
      if (link.note) { notes.push('Nothing to open: ' + link.note); }
    }
    const points = Array.isArray(d.points) && !drilled ? d.points.filter((p) => p && isFinite(Number(p.lat)) && isFinite(Number(p.lon))) : [];
    const bubbles = points.map((p) => ({ lon: Number(p.lon), lat: Number(p.lat), value: Number(p.value) || 0, name: p.label || '', text: p.text || '' }));
    if (points.length) { notes.push(points.length + (points.length === 1 ? ' place' : ' places') + ' as bubbles'); }
    const chart = E.getInstanceByDom(el) || E.init(el, null, { renderer: 'svg' });
    chart.setOption(elementTooltips(G.option({ level: isRegion ? 'region' : 'world', geo, t, items, highlight, clickable, linked: !!(link && !link.note), bubbles,
      legend: shade && shade.label, unit: d.unit || (shade && shade.unit) || '', numText: panelCompact, width: el.clientWidth || 800, height: el.clientHeight || 400 })), true);
    if (!chartsOut.includes(chart)) { chartsOut.push(chart); }
    const redraw = () => drawMap(E, G, el, d, t, onLink, chartsOut);
    const nameOf = (code) => { if (isRegion) { const r = geo.by.code[code]; return r ? r.name : code; } const f = w.by.iso3[code]; return f ? f.name : code; };
    el.__places = { make, clickable, points, drill: d.drill === true && !isRegion ? (code) => { el.__drill = code; redraw(); } : null, shaded: items.map((i) => i.code), pick: pick || null, nameOf, Z };
    if (Z) { Z.mapCrumb(el, d.drill === true ? (drilled ? { name: (w.by.iso3[drilled] || {}).name || drilled, back: () => { el.__drill = null; redraw(); } } : {}) : null); }
    if (!el.__clicks) {
      el.__clicks = true;
      chart.on('click', (p) => {
        const pl = el.__places;
        if (p && p.data && p.data.bubble) {                    // a point's bubble opens the point's link, when it has one
          const hit = pl && pl.points && pl.points.find((x) => (x.label || '') === p.data.name && x.link);
          if (hit) { onLink(hit.link); }
          return;
        }
        const code = G.codeOf(p);
        if (pl && pl.Z) { pl.Z.pickPlace(pl, code); }                                                    // interact.by: the place is the reader's pick, then it drills
        if (code && pl && pl.drill && pl.shaded.includes(code)) { pl.drill(code); return; }             // drill: a shaded country zooms (the places list still opens its link)
        if (code && pl && pl.make && (!pl.clickable || pl.clickable.includes(code))) { const l = pl.make(code); if (l) { onLink(l); } }
      });
    }
    const places = [];
    if (make) {
      const names = nameOf;
      const byCode = {};
      items.forEach((i) => { byCode[i.code] = i; });
      clickable.forEach((code) => { const l = make(code); if (l) { places.push({ name: names(code), link: l, text: byCode[code] ? byCode[code].text : '' }); } });
      places.sort((a, b) => a.name.localeCompare(b.name));
    }
    return { places, note: notes.join(' · ') };
  });
}

provide('chart.map', 'draw', Object.freeze({ drawMap: drawMap }));

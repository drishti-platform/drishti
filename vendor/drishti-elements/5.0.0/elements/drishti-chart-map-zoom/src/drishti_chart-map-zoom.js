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
/* drishti-chart-map-zoom: what a map does when it drills or picks (a lazy part of drishti-chart-map, loaded by the first map that says drill or interact.by): the crumb back
   to the world, the shading of a zoomed country's regions from the ISO 3166-2 items of its shade (the painter adds nothing up), and the report of a clicked place. */
import { h, buttonEl, provide, tx } from '../../drishti-kernel/src/drishti_index.js';

/**
 * The crumb of a map that drills (Rachana 1.8, SPEC 2.16.2): "World > Australia" with the world a button, only while the map is zoomed to a country.
 * @param {HTMLElement} el the map's container (the crumb sits before it)
 * @param {?{name: string, back: function(): void}} zoom the country zoomed to, {} when the map drills but shows the world, null when it does not drill
 * @returns {void}
 */
export function mapCrumb(el, zoom) {
  const doc = el.ownerDocument, old = el.__crumb;
  if (old && old.parentNode) { old.parentNode.removeChild(old); }
  el.__crumb = null;
  if (!zoom || !zoom.back || !el.parentNode) { return; }
  const up = buttonEl(doc, { cls: 'dv-map-up', text: tx('World'), attrs: { 'aria-label': tx('Back to the world') }, on: { click: zoom.back } });
  const nav = h(doc, 'nav', { cls: 'dv-map-crumb', attrs: { 'aria-label': tx('Map level') } }, [up, h(doc, 'span', { cls: 'dv-map-here', text: ' › ' + zoom.name, attrs: { 'aria-current': 'page' } })]);
  el.parentNode.insertBefore(nav, el);
  el.__crumb = nav;
}

/**
 * The shade of a map zoomed to a country: the items whose ISO 3166-2 code is a region of it (SPEC 2.16.2), or null when there is none (zoomed means unshaded, as before).
 * @param {?Object} shade the view's shade
 * @param {Object} geo the country's regions (by.code)
 * @returns {?Object}
 */
export function regionShade(shade, geo) {
  const items = shade && Array.isArray(shade.items) ? shade.items.filter((i) => i && geo.by.code[String(i.code == null ? '' : i.code).trim().toUpperCase()]) : [];
  return items.length ? Object.assign({}, shade, { items }) : null;
}

/**
 * A click on a place: when the panel's interact names a field to filter by (as other than none) and the place is shaded, the painter's point event is given
 * ({field: by[0], value: the place's code, label: its name}) before any drill.
 * @param {Object} pl the map's places ({pick: {ia, emit}, shaded, nameOf})
 * @param {?string} code the clicked place
 * @returns {void}
 */
export function pickPlace(pl, code) {
  const ia = pl.pick && pl.pick.ia, by = ia && ia.as !== 'none' && ia.by != null ? [].concat(ia.by)[0] : null;
  if (by && code && pl.shaded.includes(code)) { pl.pick.emit({ field: by, value: code, label: pl.nameOf(code) }); }
}

/**
 * The note of a map zoomed to a country that has no shaded region: the location field holds countries, not their regions.
 * @param {Object} country the country zoomed to ({name})
 * @returns {string}
 */
export function noRegions(country) { return 'No figures at region level for ' + country.name + ': the location field holds countries, not their regions.'; }

provide('chart.map', 'zoom', Object.freeze({ mapCrumb, regionShade, pickPlace, noRegions }));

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
/* The pane layout model of a studio canvas: ONE set of panes and three arrangements of it, without a page. The panes are fields (the
   tables and columns on offer), passage (the person's words), page (the panel grid), properties (the facts of the selection),
   advanced (the text of the definition) and status (the bar at the foot). An arrangement is a data row that gives every pane a place:
   A "tabs" (passage and page are tabs of one area), B "passage beside" (the default: passage and page side by side), C "command line"
   (the page alone, the passage a dock opened from the command line). The same pane ids are in every arrangement; the width of the
   window changes only the place: on a tablet fields and properties are drawers, on a phone every pane is stacked. layoutFor answers
   what to draw; nextPane answers where the pane-cycling key (F6) goes. No DOM here. */
import { tx } from '../../drishti-kernel/src/drishti_index.js';

/** The panes, in reading order. */
export const PANE_IDS = Object.freeze(['fields', 'passage', 'page', 'properties', 'advanced', 'status']);

/** The arrangements: each pane's place and share of the width (fr) when the window is wide. Places: column, tab, dock, bar. */
export const PANE_ARRANGEMENTS = Object.freeze({
  A: Object.freeze({ id: 'A', get label() { return tx('Tabs'); }, shell: 'studio', panes: Object.freeze({ fields: { place: 'column', fr: 1 }, passage: { place: 'tab', fr: 4 }, page: { place: 'tab', fr: 4 }, properties: { place: 'column', fr: 1.2 }, advanced: { place: 'dock', fr: 0 }, status: { place: 'bar', fr: 0 } }) }),
  B: Object.freeze({ id: 'B', get label() { return tx('Passage beside'); }, shell: 'side-by-side', panes: Object.freeze({ fields: { place: 'column', fr: 1 }, passage: { place: 'column', fr: 1.8 }, page: { place: 'column', fr: 3 }, properties: { place: 'column', fr: 1.2 }, advanced: { place: 'dock', fr: 0 }, status: { place: 'bar', fr: 0 } }) }),
  C: Object.freeze({ id: 'C', get label() { return tx('Command line'); }, shell: 'terminal', panes: Object.freeze({ fields: { place: 'column', fr: 1 }, passage: { place: 'dock', fr: 0 }, page: { place: 'column', fr: 5 }, properties: { place: 'column', fr: 1.2 }, advanced: { place: 'dock', fr: 0 }, status: { place: 'bar', fr: 0 } }) })
});

/** The default arrangement. */
export const PANE_DEFAULT = 'B';

/** The window widths (px) at which the places change: below phone every pane is stacked; below tablet fields and properties are drawers. */
export const PANE_BREAKPOINTS = Object.freeze({ phone: 700, tablet: 1100 });

/** The stacked order on a phone: the words, the page, then what describes them. */
export const PANE_PHONE_ORDER = Object.freeze(['passage', 'page', 'fields', 'properties', 'advanced', 'status']);

/**
 * The size class of a window width.
 * @param {number} width px
 * @returns {string} 'phone', 'tablet' or 'wide'
 */
export function paneSize(width) { return width < PANE_BREAKPOINTS.phone ? 'phone' : width < PANE_BREAKPOINTS.tablet ? 'tablet' : 'wide'; }

/**
 * What to draw: every pane with its place, whether it shows, and the columns.
 * @param {string} arrangement 'A', 'B' or 'C' (anything else is the default)
 * @param {number} width the window width in px
 * @param {{tab?: string, advanced?: boolean, passage?: boolean, drawers?: string[]}} [open] the tab shown in A ('page' or 'passage'), the
 *   advanced dock on or off, the passage dock opened (C), the drawers opened (tablet: at most
 *   ONE shows, the last named; two 340 px drawers would cover a 700 px window)
 * @returns {{arrangement: string, size: string, panes: Array<{id: string, place: string, visible: boolean, fr: number}>, columns: string[], shell: string}}
 */
export function layoutFor(arrangement, width, open) {
  const row = PANE_ARRANGEMENTS[arrangement] || PANE_ARRANGEMENTS[PANE_DEFAULT], o = open || {}, size = paneSize(width), tab = o.tab === 'passage' ? 'passage' : 'page';
  const ids = size === 'phone' ? PANE_PHONE_ORDER : PANE_IDS;
  const panes = ids.map((id) => {
    const p = row.panes[id];
    let place = p.place;
    if (size === 'phone' && id !== 'status') { place = 'stack'; } else if (size === 'tablet' && (id === 'fields' || id === 'properties')) { place = 'drawer'; }
    let visible = true;
    if (id === 'advanced') { visible = !!o.advanced; } else if (place === 'tab') { visible = id === tab; } else if (place === 'dock') { visible = !!o.passage; } else if (place === 'drawer') { visible = (o.drawers || []).slice(-1)[0] === id; }
    return { id, place, visible, fr: place === 'column' || place === 'tab' ? p.fr : 0 };
  });
  const cols = panes.filter((p) => p.place === 'column' || (p.place === 'tab' && p.visible));
  return { arrangement: row.id, size, panes, shell: row.shell, columns: size === 'wide' ? cols.map((p) => p.id + ' ' + p.fr + 'fr') : size === 'tablet' ? cols.filter((p) => p.place !== 'drawer').map((p) => p.id + ' ' + p.fr + 'fr') : [] };
}

/**
 * The pane the cycling key goes to: the panes that show, and the drawers (reaching one opens it), in reading order, round and round.
 * @param {{panes: Array<{id: string, place: string, visible: boolean}>}} layout layoutFor's answer
 * @param {?string} current the pane that has the focus
 * @param {number} [dir=1] 1 forward, -1 back
 * @returns {?string}
 */
export function nextPane(layout, current, dir) {
  const ring = layout.panes.filter((p) => p.id !== 'status' && (p.visible || p.place === 'drawer')).map((p) => p.id);
  if (!ring.length) { return null; }
  const i = ring.indexOf(current), d = dir < 0 ? -1 : 1;
  return ring[i < 0 ? (d > 0 ? 0 : ring.length - 1) : (i + d + ring.length) % ring.length];
}

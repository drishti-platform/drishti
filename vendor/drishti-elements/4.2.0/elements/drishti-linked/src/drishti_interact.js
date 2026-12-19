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
/* The words of the ViewModel that carry linking and the page clock, read as given (Rachana's `interact` on a panel: {as, brush?, by?, group?}, and
   `asOf` on a panel: follow | fixed | a date; Rachana 1.7 adds `to`, the mode per target panel, and `combine`, single or all). Every name the compiler may still rename (the key, its fields, the language level's spelling) is in
   NAMES below, so a rename is one line; nothing here tests a contract or language level. Pure functions. */

/** The ViewModel's names for linking and the clock: the only place this library spells them. */
export const NAMES = { interact: 'interact', as: 'as', brush: 'brush', by: 'by', group: 'group', to: 'to', combine: 'combine', asOf: 'asOf', entry: 'entry', dataset: 'dataset' };

/** The group a panel joins when its mapping names none: the page's one group. */
export const PAGE_GROUP = 'page';

/** What a panel publishes when its mapping says nothing, by kind (the painter's default of each kind; a mapping's `brush` overrides it). */
export const DEFAULT_BRUSH = {
  grid: 'pick', table: 'pick', live: 'pick', chart: 'pick', bar: 'pick', pie: 'pick', heatmap: 'pick', pivot: 'pick', map: 'pick', tree: 'pick', ladder: 'pick', graph: 'pick',
  line: 'x', area: 'x', timeline: 'x', scatter: 'x'
};

/** Kinds that only listen (they have nothing to pick). */
export const LISTEN_ONLY = ['metric', 'kv', 'gauge'];

/**
 * What a panel's `interact` says, resolved.
 * @param {Object} panel a ViewModel panel ({id, kind, interact?, data?})
 * @returns {?{joins: boolean, as: string, brush: ?string, by: string[], group: string, publishes: boolean, to: Object<string, string>, combine: string}} to: the mode this panel's brush has on a named target (filter, highlight or none), else `as`; combine: 'single' (one brush in the group at a time) or 'all'; null: the view says nothing (the panel is not linked)
 */
export function readInteract(panel) {
  const m = panel && panel[NAMES.interact];
  if (m === undefined || m === null) { return null; }
  const as = typeof m === 'string' ? m : m[NAMES.as];
  if (as === 'none' || !as) { return { joins: false, as: 'none', brush: null, by: [], group: PAGE_GROUP, publishes: false, to: {}, combine: 'all' }; }
  const by = m[NAMES.by] === undefined ? [] : [].concat(m[NAMES.by]);
  const listenOnly = LISTEN_ONLY.indexOf(panel.kind) >= 0;
  const brush = listenOnly ? null : (m[NAMES.brush] || DEFAULT_BRUSH[panel.kind] || null);
  const to = {};
  if (m[NAMES.to] && typeof m[NAMES.to] === 'object') { Object.keys(m[NAMES.to]).forEach((k) => { const w = m[NAMES.to][k]; if (w === 'filter' || w === 'highlight' || w === 'none') { to[k] = w; } }); }
  return { joins: true, as: as, brush: brush, by: by, group: m[NAMES.group] || PAGE_GROUP, publishes: !listenOnly && !!brush, to: to, combine: m[NAMES.combine] === 'single' ? 'single' : 'all' };
}

/**
 * The data entry a panel reads: the ViewModel's `PanelView.entry` (the compiler maps panel to base entry; the painter never infers it). A panel of an
 * older view, with no such field, is read by its `data.dataset` reference.
 * @param {Object} panel
 * @param {?string} [given] the host's own entry for a panel whose view carries none (used only then)
 * @returns {?string}
 */
export function entryOf(panel, given) {
  if (!panel) { return given || null; }
  if (typeof panel[NAMES.entry] === 'string' && panel[NAMES.entry]) { return panel[NAMES.entry]; }
  if (given) { return given; }
  return panel.data && typeof panel.data[NAMES.dataset] === 'string' ? panel.data[NAMES.dataset] : null;
}

/**
 * The clock word of a panel's table: follow, fixed or a date (YYYY-MM-DD); null when the Sutra said nothing.
 * @param {Object} panel
 * @returns {?string}
 */
export function clockWordOf(panel) { const w = panel && panel[NAMES.asOf]; return typeof w === 'string' && w ? w : null; }

/** The words of a field's label when the host gives none: `week_no` reads "Week no". */
export const fieldLabel = (f) => { const s = String(f).replace(/[_.]+/g, ' ').trim(); return s ? s.charAt(0).toUpperCase() + s.slice(1) : s; };

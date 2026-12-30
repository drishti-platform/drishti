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
/* The module model's data rules, with no drawing: which modules a list shows (the filter), how they group (by family), what a person types for a
   change (the word MODULE), and the one sentence for a part the server cannot answer yet. The drawing parts read these. */
import { tx } from '../../drishti-kernel/src/drishti_index.js';

/** The sentence every part of the module model shows where its server side is not built yet. */
export const NOT_AVAILABLE = 'Not available on this server yet';

/** The family a module is listed under when its manifest names none. */
export const OTHER_FAMILY = 'other';

/** The families listed first, in this order; every other family follows alphabetically. */
export const FIRST_FAMILIES = ['cross-domain'];

/**
 * @typedef {Object} ModuleEntry
 * @property {string} id the module id (the word MODULE takes it)
 * @property {string} title
 * @property {string} [about]
 * @property {string} [family] one lower-case word (energy, cross-domain)
 * @property {?string} [landing] the address its landing opens, or null
 * @property {boolean} [active] in the person's Drishti now
 * @property {boolean} [pinned] part of the application: stays on
 * @property {string[]} [requires] ids of the modules it needs
 */

/**
 * The family of an entry, lower case, or {@link OTHER_FAMILY}.
 * @param {ModuleEntry} m
 * @returns {string}
 */
export function familyOf(m) {
  const f = m && m.family ? String(m.family).trim().toLowerCase() : '';
  return f || OTHER_FAMILY;
}

/**
 * Whether an entry answers a typed filter: every word of the text is found in its id, title, family or about (case ignored). An empty text
 * matches everything.
 * @param {ModuleEntry} m
 * @param {string} text
 * @returns {boolean}
 */
export function matchesText(m, text) {
  const words = String(text || '').toLowerCase().split(/\s+/).filter(Boolean);
  if (!words.length) { return true; }
  const hay = [m.id, m.title, familyOf(m), m.about].join(' ').toLowerCase();
  return words.every((w) => hay.indexOf(w) >= 0);
}

/**
 * The entries grouped by family, the first families first, the others alphabetical, each group's entries by title.
 * @param {ModuleEntry[]} entries
 * @param {string} [filter] a typed filter
 * @returns {Array<{family: string, modules: ModuleEntry[]}>}
 */
export function groupByFamily(entries, filter) {
  const by = new Map();
  (entries || []).filter((m) => matchesText(m, filter)).forEach((m) => {
    const f = familyOf(m);
    if (!by.has(f)) { by.set(f, []); }
    by.get(f).push(m);
  });
  const rank = (f) => { const i = FIRST_FAMILIES.indexOf(f); return i >= 0 ? i : FIRST_FAMILIES.length; };
  return Array.from(by.keys()).sort((a, b) => rank(a) - rank(b) || (a < b ? -1 : a > b ? 1 : 0))
    .map((f) => ({ family: f, modules: by.get(f).slice().sort((a, b) => String(a.title).localeCompare(String(b.title))) }));
}

/**
 * The text a person types to change a module for themselves (the word MODULE, the server runs it).
 * @param {string} id
 * @param {boolean} [on] true ON, false OFF, absent: the module's landing
 * @returns {string}
 */
export function moduleWord(id, on) {
  return 'MODULE ' + id + (on === undefined ? '' : on ? ' ON' : ' OFF');
}

/**
 * Why a card's switch cannot be used, in a sentence, or null when it can.
 * @param {ModuleEntry} m
 * @param {boolean} selfService whether people may switch modules for themselves here
 * @param {string} [note] a sentence that takes every switch away (the server cannot store a person's activation yet)
 * @returns {?string}
 */
export function switchRefusal(m, selfService, note) {
  if (note) { return note; }
  if (m.pinned) { return m.title + ' is part of this application and stays on'; }
  if (selfService === false) { return 'Switching modules for yourself is turned off on this installation: ask your administrator'; }
  return null;
}

/**
 * The entries the dropdown lists: lenses first (flagged), then the person's active modules by family; each with the address to open.
 * @param {Array<{id: string, title: string, href: string, current?: boolean}>} lenses
 * @param {ModuleEntry[]} modules
 * @param {string} [filter]
 * @returns {Array<{heading: string, items: Array<{kind: string, id: string, title: string, href: ?string, current: boolean, pinned: boolean}>}>}
 */
export function switcherSections(lenses, modules, filter) {
  const out = [];
  const ls = (lenses || []).filter((l) => matchesText({ id: l.id, title: l.title }, filter))
    .map((l) => ({ kind: 'lens', id: l.id, title: l.title, href: l.href || null, current: !!l.current, pinned: false }));
  if (ls.length) { out.push({ heading: tx('Lenses'), items: ls }); }
  groupByFamily((modules || []).filter((m) => m.active), filter).forEach((g) => {
    out.push({ heading: g.family, items: g.modules.map((m) => ({ kind: 'module', id: m.id, title: m.title, href: m.landing || null, current: false, pinned: !!m.pinned })) });
  });
  return out;
}

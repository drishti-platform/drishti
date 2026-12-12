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
/* drishti-views's icons part: THE icon library of Drishti Elements. One set (Bootstrap Icons, MIT: vendor/bootstrap-icons/LICENSE), drawn as aria-hidden SVG
   in the colour of the text beside it, on a 16 by 16 grid. Rachana's closed set of icon names (the one table, spec/1/icons.yaml, copied into
   tools/icons/rachana-icons.yaml) names them semantically; a host may also draw any Bootstrap Icons id in the part's data (the ids of tools/icons/extra-icons.txt).
   Loaded beside the bundle by loadPart('drishti-views', 'icons') the first time something draws an icon (a painter's panel, action, tab or alert; the Shell;
   a host page): a page with no icon never loads it. A name the part does not have draws nothing, and whatever carries an icon keeps its words. */
import { IDS, PATHS } from './drishti_icons-data.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';

/** The part's name. */
export const ICONS_PART = 'icons';

/** Rachana's icon names (the closed set of language level 1.4 and its additions), sorted. */
export const ICON_NAMES = Object.freeze(Object.keys(IDS));

/** Every Bootstrap Icons id the part draws, sorted. */
export const ICON_IDS = Object.freeze(Object.keys(PATHS));

/** Rachana icon name to Bootstrap Icons id: the one table. */
export const ICON_TABLE = IDS;

const own = (o, k) => Object.prototype.hasOwnProperty.call(o, k);

/**
 * The Bootstrap Icons id a name draws as: a Rachana name's id, else the name itself when it is an id the part has; '' for neither.
 * @param {string} name
 * @returns {string}
 */
export function iconId(name) {
  const n = typeof name === 'string' ? name : '';
  if (own(IDS, n)) { return IDS[n]; }
  return own(PATHS, n) ? n : '';
}

/**
 * Whether the part draws a name.
 * @param {string} name a Rachana icon name or a Bootstrap Icons id
 * @returns {boolean}
 */
export function hasIcon(name) { return iconId(name) !== ''; }

/**
 * An icon: an aria-hidden SVG one em square in the colour of the text beside it (fill: currentColor); null for a name the part does not have.
 * The one API of every caller: the painter, the Shell and a host page.
 * @param {string} name a Rachana icon name (limit, breach, counterparty, gene) or a Bootstrap Icons id (gear-wide-connected)
 * @param {Document} [doc] the document that will own it; default the global one
 * @returns {?SVGElement}
 * @example const ic = Drishti.elements.views_icons.iconEl('limit'); button.prepend(ic);
 */
export function iconEl(name, doc) {
  const id = iconId(name), d = doc || (typeof document === 'undefined' ? null : document);
  if (!id || !d) { return null; }
  const NS = 'http://www.w3.org/2000/svg', svg = d.createElementNS(NS, 'svg'), p = d.createElementNS(NS, 'path');
  svg.setAttribute('viewBox', '0 0 16 16');
  svg.setAttribute('width', '1em');
  svg.setAttribute('height', '1em');
  svg.setAttribute('fill', 'currentColor');
  svg.setAttribute('focusable', 'false');
  svg.setAttribute('aria-hidden', 'true');
  svg.setAttribute('class', 'dv-icon');
  svg.setAttribute('data-icon', String(name));
  p.setAttribute('d', PATHS[id]);
  svg.appendChild(p);
  return svg;
}

/**
 * Draws an icon into an (aria-hidden) slot; a name the part does not have removes the slot, so the words beside it stand alone.
 * @param {HTMLElement} slot
 * @param {string} name
 * @returns {boolean} whether the name is drawn
 */
export function icon(slot, name) {
  const svg = iconEl(name, slot.ownerDocument);
  if (!svg) { slot.remove(); return false; }
  slot.appendChild(svg);
  slot.setAttribute('data-icon', String(name));
  return true;
}

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('views.part', 'icons', 'drishti-icons');

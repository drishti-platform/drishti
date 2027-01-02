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
/* drishti-views's pages part: the painters of contract 1.5's documents and states (group, prose, image, alert), the whole-page state and the actions
   of a table's rows. Loaded beside the bundle by need('views.part', 'pages') the first time a view has one of them; a page of contract 1.4
   never loads it. */
import { PAGES_WORDS } from './drishti_pages-words.js';
import { icon } from './drishti_pages-icons.js';
import { alertKind, alertEl, bannerEls } from './drishti_pages-alert.js';
import { groupKind } from './drishti_pages-group.js';
import { proseKind, imageKind } from './drishti_pages-prose.js';
import { rowActions } from './drishti_pages-rows.js';
import { submitBar } from './drishti_pages-submit.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';
export { PAGES_WORDS, icon, alertEl, bannerEls, rowActions, submitBar };

/** The part's name. */
export const PAGES_PART = 'pages';

const PAINTERS = Object.freeze({ group: groupKind, prose: proseKind, image: imageKind, alert: alertKind });

/** The kinds the part draws. */
export const PAGE_KINDS = Object.freeze(Object.keys(PAINTERS));

/**
 * Draws one panel of a page kind into its body.
 * @param {string} kind
 * @param {HTMLElement} body
 * @param {Object} panel
 * @param {Object} ctx the painter's context
 * @returns {{dispose: function(): void}}
 */
export function paint(kind, body, panel, ctx) {
  const f = PAINTERS[kind];
  if (!f) { throw new Error('the pages part draws no kind "' + kind + '"'); }
  return f(body, panel, ctx);
}

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('views.part', 'pages', 'drishti-views-pages');

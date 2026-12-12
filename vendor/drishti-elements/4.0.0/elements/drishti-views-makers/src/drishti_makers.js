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
/* drishti-views's makers part: the pivot kind, the drill table and the painters of the dataset kinds (grid, live, tree, chart) and of the flow kinds (spans, sequence, thread, board),
   loaded beside the bundle by need('views.part', 'makers') the first time a page draws one of them; a page of words, tables and charts of
   contract 1.0 never loads it. */
import { DATA_MAKERS } from './drishti_makers-data.js';
import { FLOW_MAKERS } from './drishti_makers-flow.js';
import { pivot } from './drishti_makers-pivot.js';
import { MAKER_WORDS } from './drishti_makers-words.js';
import { liveChart, LiveWindow, lastChoices, windowText } from './drishti_makers-livechart.js';
import { explorer, asksExplorer, explorerFields, pivotChart, chartSpecOf, EXPLORER_VIEWS } from './drishti_makers-explorer.js';
import { columnMenu } from './drishti_makers-menu.js';
import { drill } from './drishti_makers-drill.js';
import { chartExtras } from './drishti_makers-chart.js';
import { phoneBody, computeStrip } from './drishti_makers-states.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';
export { columnMenu, MAKER_WORDS, pivot, drill, chartExtras, phoneBody, computeStrip, liveChart, LiveWindow, lastChoices, windowText, explorer, asksExplorer, explorerFields, pivotChart, chartSpecOf, EXPLORER_VIEWS };

/** The part's name. */
export const MAKERS_PART = 'makers';

/** Every kind the part draws, with its library and its function. */
export const MAKERS = Object.freeze(Object.assign({}, DATA_MAKERS, FLOW_MAKERS));

/**
 * Draws one panel of a dataset or flow kind: loads the kind's library and its sheets (the host's own libraries first), then its maker.
 * @param {string} kind
 * @param {HTMLElement} box the dataset's host element
 * @param {Object} panel
 * @param {Object} ds the dataset
 * @param {Object} ctx the painter's context
 * @returns {Promise<Object>} {component, change(c), destroy()}
 */
export function make(kind, box, panel, ds, ctx) {
  const m = MAKERS[kind];
  if (!m) { return Promise.reject(new Error('the makers part draws no kind "' + kind + '"')); }
  return Promise.all([ctx.library(m.lib), ctx.styles(m.lib)]).then((both) => m.make(both[0], box, panel, ds, ctx));
}

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('views.part', 'makers', 'drishti-views-makers');

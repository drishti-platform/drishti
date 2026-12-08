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
/* drishti-views's board part (a board of cards in columns and lanes (lane V)); loaded beside the bundle by loadPart('drishti-views', 'board') only when a page draws it. S0 stub: its lane fills it. */

import { Board, BOARD_EVENTS, BOARD_WORDS } from './drishti_board-view.js';
import { BoardModel, OTHER } from './drishti_board-model.js';
import { BOARD_ELEMENT, defineBoardElement } from './drishti_board-element.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';
export { Board, BOARD_EVENTS, BOARD_WORDS, BoardModel, OTHER, BOARD_ELEMENT, defineBoardElement };

/** The part's name. */
export const BOARD_PART = 'board';

/**
 * Registers <drishti-board> in a page (the part calls it when it loads); nothing under Node.
 * @param {Object} root the page's window
 * @returns {void}
 */
export function install(root) { if (root && root.customElements && root.HTMLElement) { defineBoardElement(root.customElements, root); } }

/**
 * The `panel.data` of a `board` panel (ViewModel contract 1.4); `columns` and `counts` are literal, the rest are field names.
 * @typedef {Object} BoardData
 * @property {string} dataset
 * @property {string} id
 * @property {string} column
 * @property {string} title
 * @property {Array<{value: string, label: string}>} columns literal, in order
 * @property {string} [lane]
 * @property {string[]} [chips]
 * @property {string} [measure]
 * @property {string} [fmt]
 * @property {{dataset: string, column: string, count: string, lane?: string}} [counts] the host's column counts when not every card is sent
 */
/**
 * The `panel.data` of a `spans` panel (carried kind; registered with the three new ones in one views module, one loader helper).
 * @typedef {Object} SpansKindData
 * @property {string} dataset
 * @property {string} id
 * @property {string} start
 * @property {string} [end]
 * @property {string} [parent]
 * @property {string} label
 * @property {string} [status]
 * @property {string} [kind]
 * @property {string} [after]
 * @property {'tree'|'gantt'|'timeline'} [mode]
 * @property {Array<{field: string, label?: string, fmt?: string, additive?: boolean}>} [measures]
 * @property {Object<string, string>} [tones]
 */
/**
 * The `panel.data` of a `sequence` panel (`critical` is a boolean field).
 * @typedef {Object} SequenceKindData
 * @property {string} dataset
 * @property {string} id
 * @property {string} from
 * @property {string} [to]
 * @property {string} at
 * @property {string} label
 * @property {string} [kind]
 * @property {string} [status]
 * @property {string} [critical]
 * @property {'time'|'ordinal'} [axis]
 * @property {{dataset: string, id: string, label: string, group?: string}} [participants]
 * @property {Object<string, {label: string, tone?: string, line?: string, end?: string}>} [statuses]
 */

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('views.part', 'board', 'drishti-views-board');

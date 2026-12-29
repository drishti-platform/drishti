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
/* drishti-views's board part (a board of cards in columns and lanes (lane V)); loaded beside the bundle by need('views.part', 'board') only when a page draws it. S0 stub: its lane fills it. */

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
 * @property {string} dataset the dataset of the cards
 * @property {string} id the field that identifies a card
 * @property {string} column the field that says which column a card is in
 * @property {string} title the field with the card's title
 * @property {Array<{value: string, label: string}>} columns literal, in order
 * @property {string} [lane] the field that puts a card in a horizontal lane
 * @property {string[]} [chips] fields shown as chips on a card
 * @property {string} [measure] the field with the card's figure
 * @property {string} [fmt] the format name of that figure
 * @property {{dataset: string, column: string, count: string, lane?: string}} [counts] the host's column counts when not every card is sent
 */
/**
 * The `panel.data` of a `spans` panel (carried kind; registered with the three new ones in one views module, one loader helper).
 * @typedef {Object} SpansKindData
 * @property {string} dataset the dataset of the spans
 * @property {string} id the field that identifies a span
 * @property {string} start the field with the start
 * @property {string} [end] the field with the end
 * @property {string} [parent] the field naming the parent span
 * @property {string} label the field with the words
 * @property {string} [status] the field with the status word
 * @property {string} [kind] the field with the span's type
 * @property {string} [after] the field with the ids it waits for
 * @property {'tree'|'gantt'|'timeline'} [mode] how the spans are arranged
 * @property {Array<{field: string, label?: string, fmt?: string, additive?: boolean}>} [measures] the figures shown beside each span
 * @property {Object<string, string>} [tones] status word to tone
 */
/**
 * The `panel.data` of a `sequence` panel (`critical` is a boolean field).
 * @typedef {Object} SequenceKindData
 * @property {string} dataset the dataset of the events
 * @property {string} id the field that identifies an event
 * @property {string} from the field with the sender
 * @property {string} [to] the field with the receiver
 * @property {string} at the field with the time or order
 * @property {string} label the field with the words on the arrow
 * @property {string} [kind] the field with the kind word
 * @property {string} [status] the field with the status word
 * @property {string} [critical] the boolean field that emphasises an event
 * @property {'time'|'ordinal'} [axis] whether the axis follows real time or equal steps
 * @property {{dataset: string, id: string, label: string, group?: string}} [participants] the dataset of the lifelines and its fields
 * @property {Object<string, {label: string, tone?: string, line?: string, end?: string}>} [statuses] each status word's look
 */

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('views.part', 'board', 'drishti-views-board');

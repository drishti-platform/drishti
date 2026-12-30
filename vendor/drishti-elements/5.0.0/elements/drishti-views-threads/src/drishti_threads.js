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
/* drishti-views's threads part (threaded discussion over a dataset (lane V)); loaded beside the bundle by need('views.part', 'threads') only when a page draws it. S0 stub: its lane fills it. */

import { Threads, THREADS_EVENTS, THREADS_WORDS } from './drishti_threads-view.js';
import { ThreadsModel, THREAD_ROW, timeOf } from './drishti_threads-model.js';
import { THREADS_ELEMENT, defineThreadsElement } from './drishti_threads-element.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';
export { Threads, THREADS_EVENTS, THREADS_WORDS, ThreadsModel, THREAD_ROW, timeOf, THREADS_ELEMENT, defineThreadsElement };

/** The part's name. */
export const THREADS_PART = 'threads';

/**
 * Registers <drishti-threads> in a page (the part calls it when it loads); nothing under Node.
 * @param {Object} root the page's window
 * @returns {void}
 */
export function install(root) { if (root && root.customElements && root.HTMLElement) { defineThreadsElement(root.customElements, root); } }

/**
 * The `panel.data` of a `thread` panel, a dataset kind like `grid` (ViewModel contract 1.4); every value except `markup` and `states` is
 * a field name of the dataset. A row click fires the panel's row event exactly as `grid` does. Bodies are drawn by `inertContent` (no
 * second Markdown code).
 * @typedef {Object} ThreadData
 * @property {string} dataset the dataset of the messages
 * @property {string} id the field that identifies a message
 * @property {string} author the field with the author
 * @property {string} at the field with the time
 * @property {string} body the field with the text
 * @property {string} [thread] the field messages group by
 * @property {string} [role] the field with the author's role
 * @property {string} [state] the field with the state word
 * @property {string} [labels] a list field
 * @property {'plain'|'basic'} [markup] how a body is read
 * @property {Object<string, {label: string, tone?: string}>} [states] each state word's words and colour
 */

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('views.part', 'threads', 'drishti-views-threads');

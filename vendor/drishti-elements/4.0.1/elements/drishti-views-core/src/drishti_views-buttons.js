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
/* The one button maker of the tables and the pivot (drishti-views-kinds, drishti-views-makers). */
import { h } from '../../drishti-kernel/src/drishti_index.js';

/**
 * A button of type "button" with the caller's class, words, attributes and listeners.
 * @param {Document} doc
 * @param {Object} o the options of h(): cls, text, attrs, on
 * @returns {HTMLElement}
 */
export const tbtn = (doc, o) => h(doc, 'button', Object.assign({}, o, { attrs: Object.assign({ type: 'button' }, o.attrs || {}) }));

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
/* drishti-locale-hi: Hindi for every fixed label the libraries and the grid say. A lazy library: importing it defines the words; use() also makes Hindi the
   language of the words said from now on (a component draws in it the next time it draws). English needs no library: each label carries its English text. */
import { provide, defineWords, setLanguage, language } from '../../drishti-kernel/src/drishti_index.js';
import { HI_UI } from './drishti_hi-ui.js';
import { HI_GRID } from './drishti_hi-grid.js';

export { HI_UI } from './drishti_hi-ui.js';
export { HI_GRID } from './drishti_hi-grid.js';

provide('words', 'hi', Object.create(null));          // the language this library provides; defineWords fills its table
defineWords('hi', HI_UI);
defineWords('hi', HI_GRID);

/**
 * Makes Hindi (or again English) the language of the words said from now on.
 * @param {('hi'|'en')} [lang]
 * @returns {string} the language set
 */
export function use(lang = 'hi') { setLanguage(lang); return language(); }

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
/* drishti-grid-words: the grid's word table, a pseudo-locale and sample locales (French; Arabic, right to left), a lazy part: use() defines them and sets the language.
   The grid itself says its words through the kernel's words hook and works without this part. */
import { provide, defineWords, setLanguage, language } from '../../drishti-kernel/src/drishti_index.js';
import { WORD_TABLE, WORD_KEYS } from './drishti_word-table.js';
import { pseudo, pseudoTable } from './drishti_pseudo.js';
import { FR, AR } from './drishti_locales.js';

export { WORD_TABLE, WORD_KEYS } from './drishti_word-table.js';
export { pseudo, pseudoTable } from './drishti_pseudo.js';
export { FR, AR } from './drishti_locales.js';

/** The languages this part can say: pseudo, fr, ar. */
export const LANGUAGES = Object.freeze(['pseudo', 'fr', 'ar']);

/**
 * Defines a language of this part and makes it the language of the words said from now on (a grid draws its menus in it the next time it opens them).
 * @param {('pseudo'|'fr'|'ar'|'en')} lang
 * @returns {string} the language set
 */
export function use(lang) {
  if (lang === 'pseudo') { defineWords('pseudo', pseudoTable(WORD_TABLE)); } else if (lang === 'fr') { defineWords('fr', FR); } else if (lang === 'ar') { defineWords('ar', AR); }
  setLanguage(lang);
  return language();
}

provide('grid.words', 'words', Object.freeze({ use: use, table: WORD_TABLE, keys: WORD_KEYS, pseudo: pseudo, languages: LANGUAGES }));

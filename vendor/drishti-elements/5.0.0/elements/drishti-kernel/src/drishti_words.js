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
/* The words hook (i18n): every library says its words through `words(key, fallback)`, so a locale is a library that provides
   them (point "words", name = the language, value = {key: text}). With no locale on the page the fallback is returned, so nothing
   changes for a page that never sets a language. */
import { provide, provided } from './drishti_registry.js';

const state = { language: 'en' };

/**
 * Adds a language's words (a locale library calls it as it loads); a key already defined keeps its text.
 * @param {string} language for example "fr"
 * @param {Object<string, string>} table key -> text, with {name} places
 * @returns {void}
 */
export function defineWords(language, table) {
  provide('words', language, Object.create(null));
  const have = provided('words', language);
  Object.keys(table).forEach((k) => { if (!(k in have)) { have[k] = table[k]; } });
}

/**
 * The language the words are said in (default "en").
 * @returns {string}
 */
export function language() { return state.language; }

/**
 * Sets the language of the words said from now on.
 * @param {string} language
 * @returns {void}
 */
export function setLanguage(language) { state.language = String(language || 'en'); }

/**
 * A key's text in the current language, then in English, then the fallback, then the key; {name} places filled from `vars`.
 * @param {string} key for example "grid.noRows"
 * @param {string} [fallback] the text the library carries itself
 * @param {Object<string, *>} [vars]
 * @returns {string}
 */
export function words(key, fallback, vars) {
  const pick = (lang) => (provided('words', lang) || {})[key];
  let text = pick(state.language);
  if (text === undefined) { text = pick('en'); }
  if (text === undefined) { text = fallback !== undefined ? fallback : key; }
  return vars ? String(text).replace(/\{(\w+)\}/g, (m, k) => (Object.prototype.hasOwnProperty.call(vars, k) ? String(vars[k]) : m)) : String(text);
}

/**
 * A fixed label of a library in the current language: the key is "ui:" + the English text, which is also the fallback; {name} places
 * filled from `vars`. (The grid's own labels are keyed "grid:".)
 * @param {string} text the English text, for example "Move {name} up"
 * @param {Object<string, *>} [vars]
 * @returns {string}
 */
export function tx(text, vars) { return words('ui:' + text, text, vars); }

/**
 * A fixed label or a composed sentence of the grid in the current language: the key is "grid:" + the English text, which is also the fallback;
 * {name} places filled from `vars` (a sentence built from values is one entry with places, never English pieces joined).
 * @param {string} text the English text, for example "Select all rows" or "Saved {n} changes"
 * @param {Object<string, *>} [vars]
 * @returns {string}
 */
export function tg(text, vars) { return words('grid:' + text, text, vars); }

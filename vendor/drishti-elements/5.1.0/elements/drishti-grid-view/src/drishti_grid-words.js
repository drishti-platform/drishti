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
/* The grid's words and direction (E37). Words: the grid's visible labels are said through the kernel's words hook with the English text itself as the key
   ("grid:Sort ascending"), so nothing changes for a page that never sets a language, a locale library (defineWords) gives a language's table, and a label
   with no entry stays English. The lazy part drishti-grid-words carries the word table (every key with its English), a pseudo-locale for finding what is not
   translated or does not fit, and sample locales. Direction: the option dir (ltr, rtl or auto: the page's or an ancestor's dir, else the language). */
import { words, language } from '../../drishti-kernel/src/drishti_index.js';

const RTL_LANGUAGES = /^(ar|he|iw|fa|ur|ps|sd|yi|dv|ug)(-|_|$)/i;

/**
 * A label in the current language: its entry in the words table keyed "grid:" + the English text, else the English text.
 * @param {string} text the English label
 * @returns {string}
 */
export function tr(text) {
  if (typeof text !== 'string' || !text || language() === 'en') { return text; }
  return words('grid:' + text, text);
}

/**
 * A menu item, its label, heading, note and the reason it is off said in the current language (the item itself when the language is English).
 * @param {Object} it a menu item
 * @returns {Object}
 */
export function trItem(it) {
  if (language() === 'en' || !it || it.sep || it.panel) { return it; }
  const c = Object.assign({}, it);
  ['label', 'heading', 'note', 'why'].forEach((k) => { if (typeof c[k] === 'string') { c[k] = tr(c[k]); } });
  if (c.input && typeof c.input.placeholder === 'string') { c.input = Object.assign({}, c.input, { placeholder: tr(c.input.placeholder) }); }
  return c;
}

/**
 * The direction a grid reads: the option when it says ltr or rtl; else the nearest dir attribute from the element up, else the page's, else the language's.
 * @param {Element} host
 * @param {string} [option] ltr, rtl or auto
 * @returns {('ltr'|'rtl')}
 */
export function directionOf(host, option) {
  if (option === 'rtl' || option === 'ltr') { return option; }
  const near = host && host.closest ? host.closest('[dir]') : null;
  const said = near ? near.getAttribute('dir') : host && host.ownerDocument && host.ownerDocument.documentElement ? host.ownerDocument.documentElement.getAttribute('dir') : null;
  if (said === 'rtl' || said === 'ltr') { return said; }
  return RTL_LANGUAGES.test(language()) ? 'rtl' : 'ltr';
}

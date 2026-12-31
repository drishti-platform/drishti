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
/* The pseudo-locale: every label of the word table with its letters accented and padded about a third longer, in brackets, with {places} and the symbols left alone.
   A grid in the pseudo-language shows at a glance which labels are not said through the words table (they stay plain) and which do not fit when a language is longer. */
const MAP = { a: 'à', b: 'ƀ', c: 'ç', d: 'ð', e: 'é', f: 'ƒ', g: 'ĝ', h: 'ĥ', i: 'î', j: 'ĵ', k: 'ķ', l: 'ļ', m: 'ɱ', n: 'ñ', o: 'ö', p: 'þ', q: 'ɋ', r: 'ŕ', s: 'š', t: 'ţ', u: 'û', v: 'ṽ', w: 'ŵ', x: 'ẋ', y: 'ý', z: 'ž',
  A: 'À', B: 'Ɓ', C: 'Ç', D: 'Ð', E: 'É', F: 'Ƒ', G: 'Ĝ', H: 'Ĥ', I: 'Î', J: 'Ĵ', K: 'Ķ', L: 'Ļ', M: 'Ṁ', N: 'Ñ', O: 'Ö', P: 'Þ', Q: 'Ɋ', R: 'Ŕ', S: 'Š', T: 'Ţ', U: 'Û', V: 'Ṽ', W: 'Ŵ', X: 'Ẋ', Y: 'Ý', Z: 'Ž' };

/**
 * A text in the pseudo-language: [!! ... !!] around accented letters, a third longer; {names} are kept.
 * @param {string} text
 * @returns {string}
 */
export function pseudo(text) {
  const body = String(text).split(/(\{\w+\})/).map((part) => (/^\{\w+\}$/.test(part) ? part : part.replace(/[A-Za-z]/g, (c) => MAP[c] || c))).join('');
  const pad = '~'.repeat(Math.ceil(String(text).replace(/\{\w+\}/g, '').length / 3));
  return '[!! ' + body + ' ' + pad + ' !!]';
}

/**
 * The pseudo-language's table for the grid's word table (language "pseudo").
 * @param {readonly string[]} table the English labels
 * @returns {Object<string, string>}
 */
export function pseudoTable(table) { const out = {}; table.forEach((t) => { out['grid:' + t] = pseudo(t); }); return out; }

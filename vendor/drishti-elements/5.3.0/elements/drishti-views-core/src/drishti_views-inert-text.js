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
/* The inert text: words from a source nobody here trusts (an AI answer, a comment, a news body, streamed output) drawn so that nothing in them
   can act. Nodes are built, never HTML read; a tag in the text is text. No link, image, script, style or handler is ever made: a link is its
   words and its target as text, an image is a placeholder naming it, a character that changes how text is read or hides in it (a bidi
   control, a zero-width or soft-hyphen mark, a control code) is shown as a visible token with its code point. The classes are the
   views' own (css/drishti_views.css, tokens only), so the strict content security policy of a page is untouched. */
import { h, tx } from '../../drishti-kernel/src/drishti_index.js';

/** The characters shown as tokens: bidi controls, zero-width and invisible marks, other control codes (a tab and a newline stay). */
const HIDDEN = /[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F-\u009F­؜᠎​-‏‪-‮⁠-⁤⁦-⁯﻿￹-￻]/;
const HIDDEN_ALL = new RegExp(HIDDEN.source, 'g');
const NAMES = { '202A': 'LRE', '202B': 'RLE', '202C': 'PDF', '202D': 'LRO', '202E': 'RLO', '2066': 'LRI', '2067': 'RLI', '2068': 'FSI', '2069': 'PDI', '200E': 'LRM', '200F': 'RLM',
  '061C': 'ALM', '200B': 'ZWSP', '200C': 'ZWNJ', '200D': 'ZWJ', '2060': 'WJ', 'FEFF': 'BOM', '00AD': 'SHY' };

/**
 * The code point of an invisible character as the words of its token: "U+202E RLO".
 * @param {string} ch
 * @returns {string}
 */
export function hiddenToken(ch) {
  const hex = ch.charCodeAt(0).toString(16).toUpperCase().padStart(4, '0');
  return 'U+' + hex + (NAMES[hex] ? ' ' + NAMES[hex] : '');
}

/**
 * Text as nodes with each invisible character shown as a token (a span of the class dv-inert-mark, its words the token).
 * @param {Document} doc
 * @param {string} text
 * @returns {Node[]}
 */
export function inertText(doc, text) {
  const s = String(text), out = [];
  let at = 0;
  s.replace(HIDDEN_ALL, (ch, i) => {
    if (i > at) { out.push(doc.createTextNode(s.slice(at, i))); }
    out.push(h(doc, 'span', { cls: 'dv-inert-mark', text: '‹' + hiddenToken(ch) + '›', attrs: { title: tx('Hidden character {ch}', { ch: hiddenToken(ch) }) } }));
    at = i + ch.length;
    return ch;
  });
  if (at < s.length) { out.push(doc.createTextNode(s.slice(at))); }
  return out;
}

/**
 * A markup link or image as inert nodes: a link is "words (target)" with the target in its own span; an image is "[image: words]" and its
 * target. Both are spans of text, nothing to follow or load.
 * @param {Document} doc
 * @param {string} src a markup link or image: brackets, then the address in parentheses (an image has a bang before them)
 * @param {boolean} image
 * @returns {HTMLElement}
 */
export function inertLink(doc, src, image) {
  const k = src.indexOf(']('), label = src.slice(image ? 2 : 1, k), target = src.slice(k + 2, -1);
  const kids = [];
  if (image) { kids.push(h(doc, 'span', { cls: 'dv-inert-image' }, [doc.createTextNode('[image'), ...(label ? [doc.createTextNode(': '), ...inertText(doc, label)] : []), doc.createTextNode(']')])); }
  else if (label !== target) { kids.push(...inertText(doc, label)); }
  kids.push(doc.createTextNode(' ('), h(doc, 'span', { cls: 'dv-inert-target' }, inertText(doc, target)), doc.createTextNode(')'));
  return h(doc, 'span', { cls: image ? 'dv-inert-img' : 'dv-inert-link', data: { inert: image ? 'image' : 'link' } }, kids);
}

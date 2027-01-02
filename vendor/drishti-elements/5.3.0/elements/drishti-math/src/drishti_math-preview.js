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
/* drishti-math, the preview marker: the one helper a page uses to label a figure the browser computed. A browser figure is a preview; the
   official figure (stored, exported, reported, used for a limit) is the server's. The marker is the word "Preview" in text (not colour alone),
   with a longer description for assistive technology, and a data attribute a page or a test can find. */

import { tx } from '../../drishti-kernel/src/drishti_index.js';

const PREVIEW_LABEL = 'Preview';
const PREVIEW_DESCRIPTION = 'Computed in the browser as a preview; the official figure comes from the server.';

/** The marker's words in English: the keys of the page's word table (the words hook, tx), which says them in the page's language. */
export const PREVIEW_TEXT = Object.freeze({ label: PREVIEW_LABEL, description: PREVIEW_DESCRIPTION });

/**
 * Marks an element as showing a browser-computed preview: sets data-drishti-preview="true" on it and adds (once) a "Preview" mark after its
 * content, whose title and aria-description carry the longer words. Calling it again changes the words; unmarkPreview takes it away.
 * @param {HTMLElement} el the element showing the figure
 * @param {{label?: string, description?: string}} [o] other words (a translation)
 * @returns {HTMLElement} the mark
 */
export function markPreview(el, o) {
  if (!el || typeof el.appendChild !== 'function') { throw new TypeError('markPreview needs an element'); }
  const words = Object.assign({ label: tx(PREVIEW_TEXT.label), description: tx(PREVIEW_TEXT.description) }, o || {});
  el.setAttribute('data-drishti-preview', 'true');
  let mark = null;
  for (const c of el.children || []) { if (c.classList && c.classList.contains('drishti-preview-mark')) { mark = c; } }
  if (!mark) { mark = el.ownerDocument.createElement('span'); mark.className = 'drishti-preview-mark'; el.appendChild(mark); }
  mark.textContent = words.label;
  mark.setAttribute('title', words.description);
  mark.setAttribute('aria-description', words.description);
  return mark;
}

/**
 * Takes the preview mark away (the element now shows the server's figure).
 * @param {HTMLElement} el
 * @returns {void}
 */
export function unmarkPreview(el) {
  if (!el) { return; }
  el.removeAttribute('data-drishti-preview');
  for (const c of [...(el.children || [])]) { if (c.classList && c.classList.contains('drishti-preview-mark')) { c.remove(); } }
}

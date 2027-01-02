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
/* drishti-extra: the example of a host's own library (gallery/host/). It stands on the kernel alone (requires), keeps to its own folder, and adds
   one thing to the registry: the 'extra.badge' point's 'status-pill', which a page asks for with need('extra.badge', 'status-pill'). Build it with
   (a host reaches this tree's entry by the path to it) python3 tools/elements/build.py --root gallery/host --header config/license-header.txt --elements elements */
import { h, provide } from '../../../../../elements/drishti-kernel/src/drishti_index.js';

/**
 * A status pill: a small rounded label with a tone, readable without colour (the tone is also written in the text).
 * @param {Document} doc the page's document
 * @param {string} text what it says, for example "Settled"
 * @param {'ok'|'warn'|'bad'|'info'} [tone] the tone (default info)
 * @returns {HTMLElement}
 */
export function statusPill(doc, text, tone) {
  const t = ['ok', 'warn', 'bad', 'info'].indexOf(tone) >= 0 ? tone : 'info';
  return h(doc, 'span', { cls: 'extra-pill extra-pill-' + t, attrs: { role: 'status' }, text: String(text) + ' (' + t + ')' });
}

provide('extra.badge', 'status-pill', statusPill);

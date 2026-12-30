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
/* The pages part's way to an icon: the icons part (drishti-views:icons, the one icon library) is loaded the first time anything here draws one. */
import { need, loaded } from '../../drishti-kernel/src/drishti_index.js';

/**
 * Draws an icon into an (aria-hidden) slot once the icons part is in the page; a name it does not have, or a part that does not load, removes the slot.
 * @param {HTMLElement} slot
 * @param {string} name
 * @param {Object} [ctx] the painter's context: its library() gives the part the host supplied (a host that adopts the sheets loads nothing into its page)
 * @returns {void}
 */
export function icon(slot, name, ctx) {
  (ctx && typeof ctx.library === 'function' ? ctx.part('icons') : need('views.part', 'icons').then((lib) => loaded(lib))).then((I) => I.icon(slot, name), () => slot.remove());
}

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
/* drishti-views's dense part: a table panel drawn as tiles, a line or chips (layout.place[panel].present; PresentView), loaded beside the bundle by
   need('views.part', 'dense') the first time a view asks for one. */
import { PresentView } from './drishti_views-present.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';

/** The part's name. */
export const DENSE_PART = 'dense';

/**
 * Draws a table panel as tiles, a line or chips.
 * @param {HTMLElement} body the frame's body
 * @param {Object} panel
 * @param {Object} ctx the painter's context (its place names the presentation)
 * @returns {{update: function(Object): void, dispose: function(): void}} update(panel), dispose()
 */
export function present(body, panel, ctx) { return new PresentView(body, panel, ctx, ctx.place(panel.id).present); }

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('views.part', 'dense', 'drishti-views-dense');

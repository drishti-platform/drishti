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
/* drishti-views's overlays part (contract 1.5, part B): dialogs and drawers over the view (the effects open and close; at most two open; focus held inside and given
   back; Escape and the backdrop as `dismiss` says; the panels bound by the host's options.overlay), the form answer (FormAnswer: the problems at their fields or
   at the form, the notice, the effects), the form fields of password, checklist, radio, file, code and hidden, and an action's menu. Loaded beside the bundle by
   need('views.part', 'overlays') the first time a view opens an overlay, answers a form, draws one of those fields or opens a menu; a view of contract 1.4 never loads it. */
import { OVERLAY_WORDS } from './drishti_overlays-words.js';
import { OverlayManager } from './drishti_overlays-manager.js';
import { answer, apply, noticeEl } from './drishti_overlays-answer.js';
import { prepare } from './drishti_overlays-fields.js';
import { menu } from './drishti_overlays-menu.js';
import { markCard } from './drishti_overlays-card.js';
import { starMenu } from './drishti_overlays-star.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';
export { OVERLAY_WORDS, OverlayManager, answer, apply, noticeEl, prepare, menu, markCard, starMenu };

/** The part's name. */
export const OVERLAYS_PART = 'overlays';

/**
 * The overlay manager of a view handle.
 * @param {Object} handle the ViewHandle
 * @returns {Object} the page's overlay manager
 */
export function overlays(handle) { return new OverlayManager(handle); }

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('views.part', 'overlays', 'drishti-views-overlays');

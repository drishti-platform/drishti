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
/* drishti-events-agui: the AG-UI codec for drishti-events and a turn view (a part of the events family, loaded when a page shows an agent's turn). The codec,
   the JSON Patch of the turn's one state object and the reducer are pure and run in Node; the view and <drishti-turn> are the page's. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { defineTurnElement } from './drishti_agui-element.js';

export { AGUI_TYPES, AGUI_TOPIC, AGUI_MAX_BYTES, checkEvent, decodeEvent, encodeEvent, AguiDecoder, topicOf, toMessage, fromMessage } from './drishti_agui-codec.js';
export { PatchError, PATCH_MAX_OPS, applyPatch, plainCopy } from './drishti_agui-patch.js';
export { TURN_LIMITS, TurnReducer, feedReducer, bindThreads } from './drishti_agui-turn.js';
export { TURN_EVENTS, TURN_WORDS, TurnView, flatten } from './drishti_agui-view.js';
export { TURN_ELEMENT, defineTurnElement } from './drishti_agui-element.js';

/** The part's name. */
export const AGUI_PART = 'agui';

/**
 * Starts drishti-events-agui in a page (the bundle calls it when it loads): defines <drishti-turn>.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { if (root && root.document && root.customElements) { defineTurnElement(root.customElements, root); } }

/* The registry: a page asks for this part by its name, whatever library holds it. */
provide('events.part', AGUI_PART, 'drishti-events-agui');

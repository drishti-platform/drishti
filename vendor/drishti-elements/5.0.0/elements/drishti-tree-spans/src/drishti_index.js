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
/* drishti-tree-spans: a trace, a Gantt chart and a timeline of one shared time axis (a tree grid of names beside the axis). In a page the bundle defines <drishti-spans>. */
import { defineSpansElement } from './drishti_spans-element.js';

export { SPAN_MODES, SPAN_TONES, SpansModel, spanTime, axisTicks } from './drishti_spans-model.js';
export { SPANS_EVENTS, Spans, drawSpanBar, SPAN_ROW_HEIGHTS } from './drishti_spans-view.js';
export { SPANS_ELEMENT, defineSpansElement } from './drishti_spans-element.js';

/**
 * Starts drishti-tree-spans in a page (the bundle calls it when it loads): defines <drishti-spans>.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { if (root && root.document && root.customElements) { defineSpansElement(root.customElements, root); } }

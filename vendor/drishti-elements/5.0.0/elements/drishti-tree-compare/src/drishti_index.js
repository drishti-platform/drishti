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
/* drishti-tree-compare: run compare, two span waterfalls aligned by a matching, with change tones, a changes-only filter and the deltas of figures (a part of the tree family, loaded when a page compares two runs). In a page the bundle defines <drishti-spans-compare>. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { defineCompareElement } from './drishti_compare-element.js';

export { CHANGES, CHANGE_TONES, CHANGE_WORDS, CHANGE_MARKS, CompareModel, matchById } from './drishti_compare-model.js';
export { COMPARE_EVENTS, SpansCompare } from './drishti_compare-view.js';
export { COMPARE_ELEMENT, defineCompareElement } from './drishti_compare-element.js';

/** The part's name. */
export const COMPARE_PART = 'compare';

/**
 * Starts drishti-tree-compare in a page (the bundle calls it when it loads): defines <drishti-spans-compare>.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { if (root && root.document && root.customElements) { defineCompareElement(root.customElements, root); } }

/* The registry: a page asks for this part by its name, whatever library holds it. */
provide('tree.part', COMPARE_PART, 'drishti-tree-compare');

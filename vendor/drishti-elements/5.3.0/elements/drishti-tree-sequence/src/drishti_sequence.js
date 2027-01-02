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
/* drishti-tree's sequence part (a sequence diagram (participants, lifelines, events, statuses; lane T)); loaded beside the bundle by need('tree.part', 'sequence') only when a page draws it. */
import { LINE_STYLES, LINE_ENDS } from '../../drishti-kernel/src/drishti_index.js';
import { Sequence } from './drishti_sequence-view.js';
import { SequenceModel } from './drishti_sequence-model.js';
import { defineSequenceElement } from './drishti_sequence-element.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';

export { SequenceModel, Sequence, defineSequenceElement };

/** The part's name. */
export const SEQUENCE_PART = 'sequence';

/**
 * One participant (a lifeline). Order given is left to right; absent, derived from the events in first-seen order.
 * @typedef {Object} SequenceParticipant
 * @property {string} id a unique name for the participant
 * @property {string} label the words at the head of its lifeline
 * @property {string} [group] participants with the same group fold into one lifeline when `groups: 'folded'`
 */
/**
 * One event (an arrow between two lifelines, or a self event when `to` is absent or equals `from`).
 * @typedef {Object} SequenceEvent
 * @property {string} id a unique name for the event
 * @property {string} from participant id
 * @property {string} [to] the receiving participant's id
 * @property {number} at time (epoch ms) or an ordinal; ties keep input order
 * @property {string} [kind] a host word, a key of `kinds`
 * @property {(string|import('../../drishti-values/src/drishti_index.js').RestrictedValue)} label may be a restricted value
 * @property {string} [status] a host word, a key of `statuses`
 * @property {string} [tone] a SPAN_TONES member
 * @property {string} [link] where the event leads
 * @property {Object<string, (string|number|boolean|null|import('../../drishti-values/src/drishti_index.js').RestrictedValue)>} [values] other figures the host keeps with the event
 */
/**
 * The options of `new Sequence(host, options)` (contract C2 of the wave-2 specs; lane T builds it, drishti-views' `sequence` kind calls it).
 * Host words (kinds, statuses, tones) are data: the library holds no domain vocabulary.
 * @typedef {Object} SequenceOptions
 * @property {SequenceParticipant[]} [participants] the lifelines, left to right
 * @property {SequenceEvent[]} events the arrows
 * @property {'time'|'ordinal'} [axis] default 'ordinal' (equal steps in `at` order)
 * @property {Object<string, {label: string, glyph?: 'arrow'|'open'|'dot'|'square'|'none', opens?: boolean, closes?: boolean}>} [kinds] default one kind, arrow
 * @property {Object<string, {label: string, tone?: string, line?: 'solid'|'dashed'|'dotted', end?: 'arrow'|'cross'|'none'}>} [statuses] each status word's look
 * @property {string[]} [critical] event ids drawn emphasised and listed first in the table alternative
 * @property {'open'|'folded'} [groups] whether groups start folded
 * @property {function(): number} [now] the clock (default: the machine's)
 * @property {string} [unit] the unit of `at`, when it is not epoch milliseconds
 * @property {string} [density] 'comfortable', 'compact' or 'terminal'
 * @property {{throttleMs: number}} [live] default 200
 * @property {number} [height] the view's height in pixels (default 420)
 * @property {string} [label] the name of the list for a screen reader (default "Sequence diagram")
 * @property {function(number): string} [formatTime] a time as text (default: the unit, an ISO time for epoch milliseconds, else the number)
 */
/** The events a Sequence emits. */
export const SEQUENCE_EVENTS = Object.freeze(['select', 'axisChanged', 'groupChanged', 'windowChanged']);
/** Line styles of a status (line style and glyph, never colour alone). */
export const SEQUENCE_LINES = LINE_STYLES;
/** Arrow ends of a status. */
export const SEQUENCE_ENDS = LINE_ENDS;
/** The custom element's tag. */
export const SEQUENCE_ELEMENT = 'drishti-sequence';

/**
 * Defines <drishti-sequence> in a page (a part has no install hook: this runs when the part loads in a window).
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { if (root && root.document && root.customElements) { defineSequenceElement(root.customElements, root); } }

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('tree.part', 'sequence', 'drishti-tree-sequence');

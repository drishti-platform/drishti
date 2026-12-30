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
/* drishti-inputs-more: the controls beyond the everyday ones, for forms that ask for a figure, a shape or a list, and for content that comes in
   parts: a number input with a stepper, a slider of one value or a range, a text input with a mask, a tags input, an accordion and a wizard.
   The four value controls are form-associated: a surrounding <form> submits, resets, disables and checks them like its own fields. The rules
   they share (steps and bounds, masks, tags, a wizard's steps) are in drishti_more-model.js and need no page. */
export { decimalsOf, fitNumber, stepNumber, ratioOf, valueAt, MASK_SLOTS, parseMask, applyMask, caretAfter, keptBefore, maskPlaceholder, splitTags, addTags,
  WizardModel } from './drishti_more-model.js';
export { NumberInput } from './drishti_number-input.js';
export { Slider } from './drishti_slider.js';
export { MaskedInput } from './drishti_masked-input.js';
export { TagsInput } from './drishti_tags-input.js';
export { Accordion } from './drishti_accordion.js';
export { Wizard } from './drishti_wizard.js';
import { registerInputElements, installInputElements } from '../../drishti-inputs-core/src/drishti_index.js';
import { NumberInput } from './drishti_number-input.js';
import { Slider } from './drishti_slider.js';
import { MaskedInput } from './drishti_masked-input.js';
import { TagsInput } from './drishti_tags-input.js';
import { Accordion } from './drishti_accordion.js';
import { Wizard } from './drishti_wizard.js';

const OWN = registerInputElements({ 'drishti-number': NumberInput, 'drishti-slider': Slider, 'drishti-masked': MaskedInput, 'drishti-tags': TagsInput,
  'drishti-accordion': Accordion, 'drishti-wizard': Wizard },
  { always: ['drishti-number', 'drishti-slider', 'drishti-tags'], form: ['drishti-number', 'drishti-slider', 'drishti-masked', 'drishti-tags'] });

/**
 * Starts drishti-inputs-more in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { installInputElements(root, OWN); }

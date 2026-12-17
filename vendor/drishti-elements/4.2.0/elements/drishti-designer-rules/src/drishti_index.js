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
/* drishti-designer-rules: the editor of the Format pane's rules and conditional formats (a lazy part of drishti-designer): a card per rule (a rule on a measure, a
   colour scale, icons, a colour per value), Add a rule, move and remove, and the short form as rows. The value in and out is the JSON the format key already
   holds. The designer's Format pane asks for it by name (need('designer.control', 'rules')) the first time a rules field is drawn. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { RulesEditor } from './drishti_rules-editor.js';
import * as model from './drishti_rules-model.js';

export { RulesEditor } from './drishti_rules-editor.js';
export { OPS, OP_WORDS, KINDS, KIND_WORDS, ICON_SETS, ICON_GLYPHS, kindWord, contrastInk, defaultRule, defaultRow, changeKind, tidy, tidyAll, ruleProblem, rowProblem, listProblem, describe, move } from './drishti_rules-model.js';

/**
 * Draws the editor into a host.
 * @param {HTMLElement} host
 * @param {import('./drishti_rules-editor.js').RulesOptions} o
 * @returns {RulesEditor}
 */
export function mountRules(host, o) { return new RulesEditor(host, o); }

provide('designer.control', 'rules', Object.freeze({ mount: mountRules, RulesEditor: RulesEditor, model: Object.freeze(Object.assign({}, model)) }));

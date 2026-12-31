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
/* drishti-inputs-forms: forms from a schema (validation in words, conditional fields, arrays, steps, named fields, hooks, custom widgets, a four-eyes submit), the
   guarded action, the column-mapping table, and a page's own date fields, time fields and checkbox lists upgraded in place. */
export { ColumnMap } from './drishti_column-map.js';
export { identityMap, mapProblems, typesFit } from './drishti_column-map-rules.js';
export { words, pathParts, getPath, setPath, conditionHolds, conditionProblems, fieldsOf, defaults, fieldProblem, validate, visibleValue, changes,
  parseField, currencyOf, offeredValues } from './drishti_schema.js';
export { Form } from './drishti_form.js';
export { GuardedAction, guardedAction } from './drishti_guarded-action.js';
export { FORM_HOST_SELECTOR, formOf, upgradeForms } from './drishti_form-host.js';
export { defineWidget, defaultWidget, applyHook, dataAttrOf } from './drishti_form-fields.js';
export { upgradeDateInput, upgradeTimeInput, upgradeDateTimeInput, upgradeCheckboxes, upgradeFields } from './drishti_native.js';
import { registerInputElements, installInputElements } from '../../drishti-inputs-core/src/drishti_index.js';
import { Form } from './drishti_form.js';
import { ColumnMap } from './drishti_column-map.js';

const OWN = registerInputElements({ 'drishti-form': Form, 'drishti-column-map': ColumnMap });

/**
 * Starts drishti-inputs-forms in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { installInputElements(root, OWN); }

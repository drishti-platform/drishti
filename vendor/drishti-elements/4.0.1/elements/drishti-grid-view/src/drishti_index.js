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
/* drishti-grid-view: the grid's look. Grid and <drishti-grid> in three layouts (wells, panel, terminal) and three densities, the menus and the
   status bar, the wells UI, the cell editors and the cell drawings, Explain, the rule builder and saved views. */
export { fieldIcon, fieldGroups, pickField, openPicker } from './drishti_grid-fields.js';
export { ViewPicker } from './drishti_grid-views.js';
export { CellEditor } from './drishti_grid-editors.js';
export { VIEW_EVENTS, PHONE_WIDTH, FUNCTION_KEYS, CF_TYPES, headerSpans, pivotColumnLabels, markGroups, isTotalCell, nonAdditiveNote, colourScaleAlpha,
  dataBarWidth, cfBackground, thresholdHit, figureRange, ruleFor, phoneColumns, pivotMeasures, columnMenuItems, cellMenuItems, commandText, parseCommand,
  parseCondition, parseValueList, conditionText, statusItems, cellLook, FlashTracker } from './drishti_grid-ui.js';
export { Menu, Notes } from './drishti_grid-dom.js';
export { sparkline, renderExplain } from './drishti_grid-explain.js';
export { sparklineCell, bulletCell, barCell } from './drishti_cells.js';
export { ruleText, ruleProblems, ruleFormSchema, openRuleBuilder, encodeView, decodeView, shareLink, readSharedView, heatPivotPreset } from './drishti_grid-rules.js';
export { localDrill } from './drishti_grid-actions.js';
export { parseFloating, applyFloating, floatingRow } from './drishti_grid-floating.js';
export { rowHeightRule, fullWidthRule, colSpanOf } from './drishti_grid-layout.js';
export { GridBase } from './drishti_grid-base.js';
export { Grid } from './drishti_grid-view.js';
export { ELEMENT_NAME, defineGridElement } from './drishti_grid-element.js';
import { defineGridElement } from './drishti_grid-element.js';

/**
 * Starts drishti-grid-view in a page (the bundle calls it when it loads; nothing happens without a document): defines <drishti-grid>.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { if (root && root.document && root.customElements) { defineGridElement(root.customElements, root); } }
export { tr, trItem, directionOf } from './drishti_grid-words.js';

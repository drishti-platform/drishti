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
/* drishti-keys: the key registry, the key maps and the grid's keys (Drishti.GridKeys). */
import { GridKeys } from './drishti_keys.js';

export { WORKBENCH, LAYOUT, interpretPanelKey, GridKeys, keyName, normalizeKey, keymap, KEY_SCOPES, Keys, createKeys } from './drishti_keys.js';

/**
 * Starts drishti-keys in a page: the console's older global name for the grid's keys (window.Drishti.GridKeys).
 * @param {Window} root
 * @returns {void}
 */
export function install(root) {
  const D = root.Drishti = root.Drishti || {};
  D.GridKeys = GridKeys;
}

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
/* drishti-modules: the module model's parts. The switcher, My modules cards, the Admin → Modules tabs, drawer and node strip, the first-run setup
   and checklist, and the honest "not available yet" state. */
import { ModuleSwitcher, bindSwitcherKey } from './drishti_module-switcher.js';
import { ModuleCards } from './drishti_module-cards.js';
import { ModuleTabs, ModuleDrawer, nodeStrip, unavailableState } from './drishti_module-admin.js';
import { guidedSetup, firstRunChecklist, emptyShell } from './drishti_first-run.js';
import { NOT_AVAILABLE, familyOf, matchesText, groupByFamily, moduleWord, switchRefusal, switcherSections } from './drishti_module-model.js';

export { NOT_AVAILABLE, familyOf, matchesText, groupByFamily, moduleWord, switchRefusal, switcherSections } from './drishti_module-model.js';
export { ModuleSwitcher, bindSwitcherKey } from './drishti_module-switcher.js';
export { ModuleCards } from './drishti_module-cards.js';
export { ModuleTabs, ModuleDrawer, nodeStrip, unavailableState } from './drishti_module-admin.js';
export { guidedSetup, firstRunChecklist, emptyShell } from './drishti_first-run.js';

/**
 * Starts drishti-modules in a page: the parts under window.Drishti.Modules.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) {
  const D = root.Drishti = root.Drishti || {};
  D.Modules = { NOT_AVAILABLE, familyOf, matchesText, groupByFamily, moduleWord, switchRefusal, switcherSections, ModuleSwitcher, bindSwitcherKey, ModuleCards,
    ModuleTabs, ModuleDrawer, nodeStrip, unavailableState, guidedSetup, firstRunChecklist, emptyShell };
}

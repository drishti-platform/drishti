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
/* drishti-kits: the framework kits of Elements. The entry holds what every kit shares and what a page with no framework uses: the one binding
   (bindElement), the contract of every custom element (KIT_ELEMENTS, generated from the code with docs/WEB_COMPONENTS.md), the Svelte action, the
   grid-cell and heading helpers and the host's menu items. The React and Vue kits are parts of the library, loaded only by a page that uses them (Drishti.elements.kits_react,
   kits_vue; typed entries @drishti/elements/kits/react and /kits/vue). No framework is imported or shipped: the application passes its own. The
   custom elements themselves come from their libraries; a kit only binds them. */
export { KIT_ELEMENTS } from './drishti_kits-table.js';
export { KIT_RESERVED, KIT_PASSED, passedAttributes, kitElement, camelName, kebabName, handlerName, handlerEvent, sortValues, attributeText, markupAttributes, bindElement } from './drishti_kits-bind.js';
export { elementAction, svelteValues, svelteMarkup, svelteHeaderRenderer } from './drishti_kits-action.js';
export { CELL_SWEEP_MS, componentCell, componentHeader, componentEditor } from './drishti_kits-cells.js';
export { hostMenu } from './drishti_kits-menu.js';

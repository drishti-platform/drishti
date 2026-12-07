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
/* drishti-views's shell part: the page chrome (the Shell and <elements-shell>) drawn from a host's shell model and a view's page asks. Loaded beside the bundle by
   loadPart('drishti-views', 'shell') on a page that wants its chrome from Elements; a page without it never loads it (the eager bundle does not carry it). */
import { Shell } from './drishti_shell-view.js';
import { defineShell } from './drishti_shell-element.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';
export { SHELL_WORDS } from './drishti_shell-words.js';
export { Shell, SHELL_MODES, SHELL_EVENTS } from './drishti_shell-view.js';
export { SHELL_ELEMENT, defineShell } from './drishti_shell-element.js';
export { NEAR, nearIcon } from './drishti_shell-icons.js';
export { currentOf } from './drishti_shell-parts.js';

/** The part's name. */
export const SHELL_PART = 'shell';

/**
 * Registers <elements-shell> in a page (the part does it when it loads); nothing under Node.
 * @param {Object} root the page's window
 * @returns {void}
 */
export function install(root) { if (root && root.customElements && root.HTMLElement) { defineShell(root); } }

/**
 * Draws a page's chrome around an element's content: new Shell(el, options).
 * @param {HTMLElement} el
 * @param {import('./drishti_shell-view.js').PageShellOptions} options
 * @returns {Shell}
 */
export function shell(el, options) { return new Shell(el, options); }

install(typeof window !== 'undefined' ? window : null);

/* The registry: the painter and the shell ask for this part by its name, whatever library holds it. */
provide('views.part', 'shell', 'drishti-views-shell');

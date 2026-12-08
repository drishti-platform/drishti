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
/* drishti-resize: resize handles for a page's panels and tables. In a page the bundle starts the component on load (install). */
import { installResize } from './drishti_resize.js';

export { installResize, scanResize, resizeHandle, resetResize } from './drishti_resize.js';

/**
 * Starts the resize component in a page (the bundle calls it when it loads; nothing happens without a document): it binds every
 * data-resize element now and as markup arrives.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) {
  if (root.document && root.requestAnimationFrame) { installResize(root); }
}

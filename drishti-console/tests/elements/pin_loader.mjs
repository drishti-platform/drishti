/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
/* Node's module resolution for the console's own libraries: they import Drishti Elements by the address the pages are served it at
   (static/vendor/drishti-elements/<version>/, mounted by core/elements_pin.py; no such folder exists under static/). This hook sends that address
   to the pinned release tree (pin.mjs): used with  node --import ./register_pin.mjs --test ... */
import { pathToFileURL } from 'node:url';
import { ROOT } from './pin.mjs';

const SERVED = /\/vendor\/drishti-elements\/[^/]+\//;   // the pages' served address (under static/) and a test's path to the tree, whatever version either names

export async function resolve(specifier, context, nextResolve) {
  if (specifier.includes('vendor/drishti-elements/') && context.parentURL) {
    const url = new URL(specifier, context.parentURL);
    const m = SERVED.exec(url.pathname);
    if (m) return nextResolve(pathToFileURL(ROOT + '/' + url.pathname.slice(m.index + m[0].length)).href, context);
  }
  return nextResolve(specifier, context);
}

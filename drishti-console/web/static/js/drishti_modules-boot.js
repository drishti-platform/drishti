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
/* Until the console pins Drishti Elements 3.7.0 (whose drishti-kernel is its own library), drishti-modules takes the 3.6.0 core's helpers (h, buttonEl,
   safeUrl, announce, rovingTabindex) as its kernel. Gone with the pin. */
(function (g) {
  'use strict';
  var E = ((g.Drishti = g.Drishti || {}).elements = g.Drishti.elements || {});
  var libs = (E.libs = E.libs || {});
  if (!libs['drishti-kernel'] && libs['drishti-core']) { libs['drishti-kernel'] = libs['drishti-core']; }
})(typeof window !== 'undefined' ? window : globalThis);

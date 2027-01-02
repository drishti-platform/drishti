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
/* The maths worker (a module worker): runs a function of drishti-math by name off the page's thread, so a large array does not freeze the
   screen. The same functions the page runs without a worker (the table of src/drishti_math-table.js). No code arrives in a message: only a
   name from the table and the arguments. Messages in: {id, name, args}; out: {id, ok: true, result} (typed arrays transferred) or
   {id, ok: false, error: {name, message}}. Started by MathRunner (src/drishti_math-runner.js). A page's policy needs worker-src 'self'. */
import { runByName, wire } from './src/drishti_math-table.js';

self.onmessage = (e) => {
  const m = e.data;
  try {
    const transfer = [];
    const result = wire(runByName(m.name, m.args), transfer);
    self.postMessage({ id: m.id, ok: true, result }, transfer);
  } catch (err) {
    self.postMessage({ id: m.id, ok: false, error: { name: (err && err.name) || 'Error', message: String((err && err.message) || err) } });
  }
};

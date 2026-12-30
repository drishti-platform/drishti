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
/* The data worker's operations a part adds (a library that needs a kernel run off the page's thread): `registerOp(name, fn)`, where
   fn(message, {tableOf}) returns the answer (plain data, or {result, transfer} with a transfer list). The worker file of the library imports its op
   module and then the data worker; DataWorker.run(op, key, payload) calls it in the worker, or on the page's thread when there is no worker: the same
   function, so the same answer either way. */

/** The operations added to the data worker, by name (registerOp fills it; the worker and the page's thread read it). */
export const OPS = new Map();

/**
 * Adds an operation to the data worker (and to the page's thread, for a table held without a worker).
 * @param {string} name
 * @param {function(Object, {tableOf: function(string): Object}): *} fn
 * @returns {void}
 */
export function registerOp(name, fn) { OPS.set(name, fn); }

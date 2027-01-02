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
/* drishti-math, the table of functions a worker may run by name: every function of values whose answer is numbers, typed arrays or plain
   objects of them (a structured clone carries them). The factories whose answer holds functions (the distributions, curve, cholesky, lu, qr)
   and everything taking a function (root finding, minimisation, integration) stay on the page's thread. One table for the worker and for the page's fallback, so both run the same function. */
import { MathError, Matrix, asMatrix, sum, hasNaN, sorted } from './drishti_math-core.js';
import * as stats from './drishti_math-stats.js';
import * as special from './drishti_math-distributions.js';
import * as series from './drishti_math-series.js';
import { ols } from './drishti_math-regression.js';
import { dot, gemm, gemv, solve, leastSquares, symmetricEigen } from './drishti_math-linalg.js';

const PAGE_ONLY = new Set(['normal', 'lognormal', 'studentT', 'chiSquared', 'exponential', 'curve', 'Curve']);

/** @private the callable functions of a module, without the page-only ones and the lists of words */
function callables(mod) {
  const out = {};
  for (const [k, v] of Object.entries(mod)) { if (typeof v === 'function' && !PAGE_ONLY.has(k) && !/^[A-Z]/.test(k)) { out[k] = v; } }
  return out;
}

/** The functions a worker runs by name. */
export const WORKER_FUNCTIONS = Object.freeze(Object.assign({}, callables(stats), callables(special), callables(series), { sum, hasNaN, sorted, ols, dot, gemm, gemv, solve, leastSquares, symmetricEigen }));

/**
 * Runs a function of the table by name (the worker's and the page's one way): a Matrix in the arguments may arrive as a plain
 * {rows, cols, data}; a Matrix in the answer leaves as {matrix: {rows, cols, data}} for the clone, and wire() / unwire() turn it back.
 * @param {string} name
 * @param {Array} args
 * @returns {*}
 */
export function runByName(name, args) {
  const fn = Object.prototype.hasOwnProperty.call(WORKER_FUNCTIONS, name) ? WORKER_FUNCTIONS[name] : null;
  if (!fn) { throw new MathError('no function ' + name + ' runs in the worker' + (PAGE_ONLY.has(name) ? ' (it answers with functions: call it on the page)' : '')); }
  return fn(...(args || []).map((a) => (a && typeof a === 'object' && !ArrayBuffer.isView(a) && !Array.isArray(a) && typeof a.rows === 'number' && a.data ? asMatrix(a) : a)));
}

/**
 * An answer as the worker sends it: a Matrix becomes {matrix: {rows, cols, data}}; the typed arrays met are listed for transfer.
 * @param {*} r
 * @param {ArrayBuffer[]} [transfer]
 * @returns {*}
 */
export function wire(r, transfer) {
  if (r instanceof Matrix) { if (transfer) { transfer.push(r.data.buffer); } return { matrix: { rows: r.rows, cols: r.cols, data: r.data } }; }
  if (ArrayBuffer.isView(r)) { if (transfer && !transfer.includes(r.buffer)) { transfer.push(r.buffer); } return r; }
  if (r && typeof r === 'object') { const o = {}; for (const k of Object.keys(r)) { o[k] = wire(r[k], transfer); } return o; }
  return r;
}

/**
 * The answer back from the wire: {matrix} becomes a Matrix again, objects are frozen as the functions freeze them.
 * @param {*} r
 * @returns {*}
 */
export function unwire(r) {
  if (r && typeof r === 'object' && !ArrayBuffer.isView(r)) {
    if (r.matrix && typeof r.matrix.rows === 'number') { return new Matrix(r.matrix.rows, r.matrix.cols, r.matrix.data); }
    const o = {}; for (const k of Object.keys(r)) { o[k] = unwire(r[k]); } return Object.freeze(o);
  }
  return r;
}

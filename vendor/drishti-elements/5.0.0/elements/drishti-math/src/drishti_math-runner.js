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
/* drishti-math, the worker runner: runs a function of the library by name in the maths worker when the browser has one and the worker file
   loads, else on the page's thread with the same function (never both, never a different answer). One worker, started on first use. */
import { staticUrl, trustedScriptUrl } from '../../drishti-kernel/src/drishti_index.js';
import { MathError } from './drishti_math-core.js';
import { WORKER_FUNCTIONS, runByName, wire, unwire } from './drishti_math-table.js';

/** The worker's file, relative to the static root. */
export const MATH_WORKER = 'elements/drishti-math/drishti_math-worker.js';

/** @private the answer of the page's thread, through the same wire as the worker's (so both give the same shapes) */
function local(name, args) { return unwire(wire(runByName(name, args))); }

/** Runs maths off the page's thread. */
export class MathRunner {
  /**
   * @param {{url?: string, Worker?: function, worker?: boolean}} [o] url: the worker's address (default: the static one); Worker: the class to
   *   start (default the page's); worker: false keeps everything on the page's thread (a page whose policy forbids workers)
   */
  constructor(o) {
    this.o = o || {};
    this.next = 1; this.waiting = new Map(); this.w = null; this.failed = this.o.worker === false;
  }

  /** @private starts the worker the first time it is needed */
  start() {
    if (this.w || this.failed) { return this.w; }
    const W = this.o.Worker || (typeof Worker !== 'undefined' ? Worker : null);
    if (!W) { this.failed = true; return null; }
    try {
      this.w = new W(trustedScriptUrl(this.o.url || staticUrl(MATH_WORKER)), { type: 'module' });   // a TrustedScriptURL where the page requires Trusted Types
      this.w.onmessage = (e) => {
        const p = this.waiting.get(e.data.id);
        if (!p) { return; }
        this.waiting.delete(e.data.id);
        if (e.data.ok) { p.resolve(unwire(e.data.result)); } else { p.reject(e.data.error && e.data.error.name === 'MathError' ? new MathError(e.data.error.message) : new Error(e.data.error ? e.data.error.message : 'the maths worker failed')); }
      };
      this.w.onerror = (ev) => { if (ev && ev.preventDefault) { ev.preventDefault(); } this.giveUp(); };
    } catch (e) { this.w = null; this.failed = true; }
    return this.w;
  }

  /** @private the worker is given up for good; what was waiting is answered on the page's thread */
  giveUp() {
    this.failed = true;
    if (this.w) { try { this.w.terminate(); } catch (e) { /* gone already */ } this.w = null; }
    const waiting = [...this.waiting.values()];
    this.waiting.clear();
    waiting.forEach((p) => {
      if (p.args === null) { p.reject(new MathError('the maths worker stopped and the arrays moved to it are gone: run again')); return; }
      try { p.resolve(local(p.name, p.args)); } catch (e) { p.reject(e); }
    });
  }

  /**
   * Whether a worker does the work (false before the first run when none can start, and after a failure).
   * @returns {boolean}
   */
  usesWorker() { return !this.failed && (!!this.w || !!this.o.Worker || typeof Worker !== 'undefined'); }

  /**
   * The names run() accepts: the functions of values (not the distributions, curve, or anything taking a callback: call those on the page).
   * @returns {string[]}
   */
  names() { return Object.keys(WORKER_FUNCTIONS).sort(); }

  /**
   * Runs a function by name, e.g. run('quantiles', [x, [0.01, 0.99], 'R7']). The arguments are copied to the worker; with transfer true the
   * typed arrays among them are moved instead (faster for large arrays; do not use them after). Resolves with the answer; rejects with a
   * MathError when the function refuses its input or the name is unknown.
   * @param {string} name
   * @param {Array} args
   * @param {{transfer?: boolean}} [o]
   * @returns {Promise<*>}
   */
  run(name, args, o) {
    if (!Object.prototype.hasOwnProperty.call(WORKER_FUNCTIONS, name)) { return Promise.reject(new MathError('no function ' + name + ' runs in the worker')); }
    const w = this.start();
    if (!w) { return new Promise((resolve) => { resolve(local(name, args)); }); }
    const transfer = [];
    if (o && o.transfer) { (args || []).forEach((a) => { if (ArrayBuffer.isView(a) && !transfer.includes(a.buffer)) { transfer.push(a.buffer); } }); }
    const id = this.next++;
    return new Promise((resolve, reject) => {
      this.waiting.set(id, { resolve, reject, name, args: o && o.transfer ? null : args });
      try { w.postMessage({ id, name, args }, transfer); } catch (e) { this.waiting.delete(id); reject(e); }
    });
  }

  /**
   * Stops what is running: the worker is ended (its waiting answers reject) and a new one starts on the next run.
   * @returns {void}
   */
  cancel() {
    if (this.w) { try { this.w.terminate(); } catch (e) { /* gone already */ } this.w = null; }
    const err = new MathError('the maths run was cancelled');
    this.waiting.forEach((p) => p.reject(err));
    this.waiting.clear();
  }

  /**
   * Ends the worker for good.
   * @returns {void}
   */
  destroy() { this.cancel(); this.failed = true; }
}

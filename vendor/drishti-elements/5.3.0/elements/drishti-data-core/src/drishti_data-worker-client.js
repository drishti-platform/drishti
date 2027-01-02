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
/* The page's side of the data worker: decode Arrow IPC bytes into a DataFrame and count bins, in a worker when the browser has one and
   the worker file loads, else on the page's thread with the same functions (never both, never a different answer). */
import { staticUrl, trustedScriptUrl } from '../../drishti-kernel/src/drishti_index.js';
import { DataFrame, fromArrow, arrowLib, ARROW_VENDOR } from './drishti_arrow.js';
import { binCounts } from './drishti_data-compute.js';
import { runQuery, queryable } from './drishti_query.js';
import { vectorParts } from './drishti_vectors.js';
import { OPS } from './drishti_worker-ops.js';

/** The worker's file, relative to the static root. */
export const DATA_WORKER = 'elements/drishti-data-core/drishti_data-worker.js';

/**
 * A DataFrame from what the worker decoded.
 * @param {{names: string[], length: number, columns: Array<{name: string, type: string, data: *}>, meta: Object, bytes: number}} p
 * @returns {DataFrame}
 */
export function frameFromWorker(p) {
  const cols = {};
  p.columns.forEach((c) => { cols[c.name] = { data: c.data, get: (i) => c.data[i], type: c.type }; });
  return new DataFrame({ format: 'arrow', names: p.names, length: p.length, columns: cols, meta: p.meta, bytes: p.bytes });
}

// The worker also holds tables and answers queries (putTable, query, cancelQuery): the filter, sort, group and aggregate kernels of drishti_query.js run in it.
/** Decoding and binning off the page's thread. */
export class DataWorker {
  /**
   * @param {{url: string, Worker: function, arrow: Object, worker: boolean}} [o] url: the worker's address (default: the static one);
   *   worker: false forces the page's thread (a test, a page whose policy forbids workers)
   */
  constructor(o) {
    this.o = o || {};
    this.next = 1;
    this.waiting = new Map();
    this.w = null;
    this.local = new Map();                       // key -> table: what a page's thread answers queries over (no worker)
    const W = this.o.Worker || (typeof Worker !== 'undefined' ? Worker : null);
    if (W && this.o.worker !== false) {
      try {
        this.w = new W(trustedScriptUrl(this.o.url || staticUrl(DATA_WORKER)), { type: 'module' });   // a TrustedScriptURL where the page requires Trusted Types
        this.w.onmessage = (e) => { const p = this.waiting.get(e.data.id); if (p) { this.waiting.delete(e.data.id); if (e.data.ok) { p.resolve(e.data.result); } else { p.reject(new Error(e.data.error)); } } };
        this.w.onerror = () => { this.fail(new Error('the data worker stopped')); };
      } catch (e) { this.w = null; }
    }
  }

  /** @private every waiting request fails and the worker is given up: the page's thread takes over */
  fail(err) { this.waiting.forEach((p) => p.reject(err)); this.waiting.clear(); if (this.w) { this.w.terminate(); this.w = null; } }

  /**
   * Whether a worker is doing the work.
   * @returns {boolean}
   */
  usesWorker() { return !!this.w; }

  /** @private */
  ask(msg, transfer) { return new Promise((resolve, reject) => { const id = this.next++; this.waiting.set(id, { resolve: resolve, reject: reject }); this.w.postMessage(Object.assign({ id: id }, msg), transfer || []); }); }

  /**
   * Arrow IPC bytes as a DataFrame (the bytes are transferred to the worker: do not use them after).
   * @param {ArrayBuffer} buffer
   * @returns {Promise<DataFrame>}
   */
  decode(buffer) {
    if (this.w) {
      return this.ask({ op: 'decode', buffer: buffer, arrow: new URL(staticUrl(ARROW_VENDOR), (typeof location !== 'undefined' ? location.href : undefined)).href }, [buffer]).then(frameFromWorker);
    }
    return arrowLib(this.o.arrow).then((A) => fromArrow(buffer, A));
  }

  /**
   * Counts numbers into equal-width bins (a Float64Array is transferred to the worker: do not use it after).
   * @param {Float64Array} values
   * @param {{bins: number, extent: number[]}} [options]
   * @returns {Promise<{x0: number, width: number, counts: Uint32Array, n: number}>}
   */
  bin(values, options) {
    if (this.w) { return this.ask({ op: 'bin', values: values, options: options }, [values.buffer]); }
    return Promise.resolve(binCounts(values, options));
  }

  /**
   * Hands a table to the worker, one column per message (a column is copied, or shared when its array sits on a SharedArrayBuffer), so no single
   * message holds the page's thread for long. Only columns of numbers, words and booleans are sent (the query kernels read no others). A table
   * put again under the same key replaces the first.
   * @param {string} key
   * @param {import('./drishti_vectors.js').ColumnTable} table
   * @returns {Promise<void>} resolved when every column has been posted
   */
  async putTable(key, table) {
    if (!this.w) { this.local.set(key, table); return; }
    let first = true;
    for (let i = 0; i < table.names.length; i++) {
      const vec = table.vectors[i];
      if (!queryable(vec)) { continue; }
      if (!this.w) { this.local.set(key, table); return; }                       // the worker was given up meanwhile
      this.w.postMessage({ op: 'column', key: key, name: table.names[i], parts: vectorParts(vec), first: first });
      first = false;
      await new Promise((r) => setTimeout(r, 0));                                 // let the page paint between columns
    }
    if (first) { this.w.postMessage({ op: 'column', key: key, name: '', parts: { kind: 'boolean', bits: new Uint8Array(0) }, first: true }); }
  }

  /**
   * Lets the worker forget a table.
   * @param {string} key
   * @returns {void}
   */
  dropTable(key) { this.local.delete(key); if (this.w) { this.w.postMessage({ op: 'drop', key: key }); } }

  /**
   * Filters, sorts and groups a table put with putTable by a specification (drishti_query.js), in the worker, or on the page's thread when there is
   * none. The answer is { view, groups }, or { cancelled: true } when a newer query of the table or cancelQuery superseded this one before it ran.
   * @param {string} key
   * @param {Object} spec
   * @returns {Promise<Object>} the promise carries requestId, for cancelQuery
   */
  query(key, spec) {
    if (this.w) {
      const id = this.next;
      const p = this.ask({ op: 'query', key: key, spec: spec });
      p.requestId = id;
      return p;
    }
    const p = Promise.resolve().then(() => runQuery(this.table(key), spec));
    p.requestId = 0;
    return p;
  }

  /**
   * Runs an operation a library added to the worker (registerOp) over a table put with putTable: in the worker, or on the page's thread when there is
   * none (the operation must be registered on the page too: its library's module does that).
   * @param {string} op the operation's name
   * @param {string} key the table
   * @param {Object} [payload] plain data the operation reads
   * @returns {Promise<*>}
   */
  run(op, key, payload) {
    if (this.w) { return this.ask(Object.assign({}, payload, { op: op, key: key })); }
    return Promise.resolve().then(() => {
      const fn = OPS.get(op);
      if (!fn) { throw new Error('no operation ' + op); }
      const r = fn(Object.assign({}, payload, { op: op, key: key }), { tableOf: (k) => this.table(k) });
      return r && r.transfer ? r.result : r;
    });
  }

  /** @private the page thread's table of a key (no table: an error) */
  table(key) { const t = this.local.get(key); if (!t) { throw new Error('no table ' + key); } return t; }

  /**
   * Asks the worker to skip a query that has not begun (one that is running cannot be stopped; its answer is dropped by whoever asked).
   * @param {Promise} p what query returned
   * @returns {void}
   */
  cancelQuery(p) { if (this.w && p && p.requestId) { this.w.postMessage({ op: 'cancel', target: p.requestId }); } }

  /**
   * Ends the worker.
   * @returns {void}
   */
  destroy() { this.fail(new Error('the data worker was destroyed')); }
}

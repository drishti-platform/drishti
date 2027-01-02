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
/* The page's side of the layout worker: lays a large graph out in a worker when the browser has one and the worker file loads, else
   the caller lays it out on the page's thread with the same functions (never both, never a different picture). A newer request supersedes
   an older one (the older answer is dropped by its id); a worker that fails (an error, a policy that forbids it) is given up once, for good. */
import { staticUrl, trustedScriptUrl } from '../../drishti-kernel/src/drishti_index.js';
import { packLayoutRequest, wireRequest, positionsFromList, positionsFromWire } from './drishti_graph-layout-solve.js';

/** The worker's file, relative to the static root. */
export const GRAPH_LAYOUT_WORKER = 'elements/drishti-graph-core/drishti_graph-layout-worker.js';

/** The size (nodes plus edges) from which a layout goes to the worker, unless the option says otherwise. */
export const LAYOUT_WORKER_THRESHOLD = 3000;

/** Lays graphs out off the page's thread. */
export class LayoutClient {
  /**
   * @param {{url: string, Worker: function}} [o] url: the worker's address (default: the static one); Worker: the class to start (default the page's)
   */
  constructor(o) {
    this.o = o || {};
    this.next = 1; this.latest = 0; this.waiting = new Map(); this.w = null; this.failed = false;
  }

  /** @private starts the worker the first time it is needed */
  start() {
    if (this.w || this.failed) { return this.w; }
    const W = this.o.Worker || (typeof Worker !== 'undefined' ? Worker : null);
    if (!W) { this.failed = true; return null; }
    try {
      this.w = new W(trustedScriptUrl(this.o.url || staticUrl(GRAPH_LAYOUT_WORKER)), { type: 'module' });   // a TrustedScriptURL where the page requires Trusted Types
      this.w.onmessage = (e) => {
        const p = this.waiting.get(e.data.id);
        if (!p) { return; }
        this.waiting.delete(e.data.id);
        if (e.data.id !== this.latest) { p.resolve(null); } else if (e.data.ok) { p.resolve({ positions: e.data.xy ? positionsFromWire(e.data.ids, e.data.xy) : positionsFromList(e.data.positions), frames: e.data.frames || [] }); } else { p.reject(new Error(e.data.error)); }
      };
      this.w.onerror = () => this.fail(new Error('the layout worker stopped'));
    } catch (e) { this.w = null; this.failed = true; }
    return this.w;
  }

  /** @private every waiting request fails and the worker is given up: the page's thread takes over */
  fail(err) { this.failed = true; this.waiting.forEach((p) => p.reject(err)); this.waiting.clear(); if (this.w) { try { this.w.terminate(); } catch (e) { /* gone already */ } this.w = null; } }

  /**
   * Whether a worker can take a request (one exists and has not failed).
   * @returns {boolean}
   */
  usable() { return !this.failed && (!!this.w || !!this.o.Worker || typeof Worker !== 'undefined'); }

  /**
   * Lays a graph out in the worker. Resolves with the positions (a Map) and frames, with null when a newer request superseded this one,
   * and rejects when the worker failed (the caller then lays out on the page).
   * @param {string} name
   * @param {{nodes: Object[], edges: Object[]}} g
   * @param {Object} [lo] the layout's options
   * @returns {Promise<?{positions: Map<string, {x: number, y: number}>, frames: Object[]}>}
   */
  run(name, g, lo) {
    const w = this.start();
    if (!w) { return Promise.reject(new Error('no layout worker')); }
    const id = this.latest = this.next++;
    this.waiting.forEach((p, k) => { if (k !== id) { p.resolve(null); } });
    this.waiting.clear();
    return new Promise((resolve, reject) => { this.waiting.set(id, { resolve, reject }); const q = wireRequest(packLayoutRequest(name, g, lo), id); w.postMessage(q.message, q.transfer); });   // typed arrays moved, not cloned
  }

  /**
   * Ends the worker.
   * @returns {void}
   */
  destroy() { this.fail(new Error('the layout worker was destroyed')); }
}

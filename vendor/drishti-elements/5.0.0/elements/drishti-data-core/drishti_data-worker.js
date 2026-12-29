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
/* The data worker (a module worker): decodes Arrow IPC and counts bins off the page's thread, so a large answer does not freeze the
   screen. The same functions the page uses without a worker: readColumn (drishti_arrow.js) and binCounts (drishti_data-compute.js).
   Messages in: {id, op: 'decode', buffer, arrow}, {id, op: 'bin', values, options}, {op: 'column', key, name, parts, first} (a table's column, one message each),
   {id, op: 'query', key, spec} (the query kernels of drishti_query.js; the newest query of a table supersedes the ones waiting), {op: 'cancel', target}, {op: 'drop', key};
   out: {id, ok, result} or {id, ok: false, error}.
   Typed arrays and the IPC bytes move by transfer, not by copy. Started by DataWorker (src/drishti_data-worker-client.js). */
import { readColumn } from './src/drishti_arrow.js';
import { binCounts } from './src/drishti_data-compute.js';
import { runQuery, answerBuffers } from './src/drishti_query.js';
import { ColumnTable, vectorFromParts } from './src/drishti_vectors.js';
import { OPS } from './src/drishti_worker-ops.js';

/* The tables held for queries: key -> {names, vectors, table}; the queries waiting (the newest of a table is the only one run) and the ones cancelled. */
const tables = new Map(), waiting = [], cancelled = new Set();
let draining = false;

function tableOf(key) {
  const t = tables.get(key);
  if (!t) { throw new Error('the data worker holds no table ' + key); }
  if (!t.table) { t.table = new ColumnTable(t.names, t.vectors); }
  return t.table;
}

/** Runs the waiting queries between messages: a query that a newer one of the same table superseded, or that was cancelled, is answered without running. */
function drain() {
  draining = false;
  while (waiting.length) {
    const m = waiting.shift();
    if (cancelled.delete(m.id) || waiting.some((w) => w.key === m.key)) { self.postMessage({ id: m.id, ok: true, result: { cancelled: true } }); continue; }
    try {
      const r = runQuery(tableOf(m.key), m.spec);
      self.postMessage({ id: m.id, ok: true, result: r }, answerBuffers(r));
    } catch (err) { self.postMessage({ id: m.id, ok: false, error: String((err && err.message) || err) }); }
  }
}

let lib = null;
async function arrow(url) {
  if (lib) { return lib; }
  if (!self.Arrow) { await import(url); }
  if (!self.Arrow) { throw new Error('Arrow JS did not load in the worker'); }
  lib = self.Arrow;
  return lib;
}

self.onmessage = async (e) => {
  const m = e.data;
  try {
    if (m.op === 'decode') {
      const A = await arrow(m.arrow), bytes = new Uint8Array(m.buffer), tb = A.tableFromIPC(bytes), cols = [], transfer = [];
      tb.schema.fields.forEach((f, i) => {
        const vec = tb.getChildAt(i), c = readColumn(vec, f, A);
        let data = c.data;
        if (data instanceof Float64Array && !vec.nullCount) { if (c.copied === false) { data = data.slice(); } transfer.push(data.buffer); }
        else { data = Array.from({ length: vec.length }, (_, k) => c.get(k)); }
        cols.push({ name: f.name, type: c.type, data: data });
      });
      let meta = {};
      try { meta = JSON.parse((tb.schema.metadata && tb.schema.metadata.get('drishti.answer')) || '{}'); } catch (x) { meta = {}; }
      self.postMessage({ id: m.id, ok: true, result: { names: tb.schema.fields.map((f) => f.name), length: tb.numRows, columns: cols, meta: meta, bytes: bytes.byteLength } }, transfer);
    } else if (m.op === 'bin') {
      const r = binCounts(m.values, m.options);
      self.postMessage({ id: m.id, ok: true, result: r }, [r.counts.buffer]);
    } else if (m.op === 'column') {
      let t = tables.get(m.key);
      if (!t || m.first) { t = { names: [], vectors: [], table: null }; tables.set(m.key, t); }
      t.names.push(m.name); t.vectors.push(vectorFromParts(m.parts)); t.table = null;
    } else if (m.op === 'drop') { tables.delete(m.key);
    } else if (m.op === 'query') {
      waiting.push(m);
      if (!draining) { draining = true; setTimeout(drain, 0); }                      // messages that arrived meanwhile are read first: a newer query supersedes this one
    } else if (m.op === 'cancel') { if (waiting.some((w) => w.id === m.target)) { cancelled.add(m.target); }
    } else if (OPS.has(m.op)) {                                                       // an operation a library added (registerOp): run now, answered by transfer where it says
      const r = OPS.get(m.op)(m, { tableOf: tableOf });
      if (r && r.transfer) { self.postMessage({ id: m.id, ok: true, result: r.result }, r.transfer); } else { self.postMessage({ id: m.id, ok: true, result: r }); }
    } else { throw new Error('the data worker has no operation ' + m.op); }
  } catch (err) { self.postMessage({ id: m.id, ok: false, error: String((err && err.message) || err) }); }
};

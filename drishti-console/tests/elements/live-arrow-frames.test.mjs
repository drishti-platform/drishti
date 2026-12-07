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
/* The Arrow form of the live channel (GET /api/v1/rdp/changes with Accept: application/vnd.apache.arrow.stream; the server's
   ArrowFrameEncoder) read in a browser's way: the golden frames the server's ArrowFrameEncoderTest holds byte for byte, decoded here with
   the vendored Arrow JS into the same changes as the JSON form (arrow-frames.json), and their row batches fed to Drishti Elements' Arrow
   streaming ingest (drishti-data-core TableStream, E06) when the vendored Elements has it (or DRISHTI_ELEMENTS_DIR names a checkout).
   decodeFrames is the reference reader of the frame form: u32 length (little-endian), u8 type, body; types 1 schema, 2 upsert,
   3 delete-keys, 4 heartbeat, 5 reset, 6 event (JSON); a batch body is u32 header length, JSON header, one Arrow IPC message. */
import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFileSync, existsSync, readdirSync } from 'node:fs';
import { fileURLToPath, pathToFileURL } from 'node:url';
import path from 'node:path';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const CONSOLE = path.resolve(HERE, '..', '..');
const VENDOR = path.join(CONSOLE, 'web', 'static', 'vendor', 'drishti-elements');
const ELEMENTS = readdirSync(VENDOR).sort((a, b) => a.localeCompare(b, undefined, { numeric: true })).map((v) => path.join(VENDOR, v));
const ARROW = ELEMENTS.map((d) => path.join(d, 'vendor', 'apache-arrow', '21.1.0', 'Arrow.es2015.min.js')).find(existsSync);
const Arrow = createRequire(import.meta.url)(ARROW);
const GOLDEN = path.resolve(CONSOLE, '..', 'kernel', 'drishti-server', 'src', 'test', 'resources', 'live');
const EOS = Uint8Array.of(0xff, 0xff, 0xff, 0xff, 0, 0, 0, 0);
const SAFE = BigInt(Number.MAX_SAFE_INTEGER);

/** JSON text with whole numbers past 2^53 read as their digits (as the server sent them, exactly). */
function parseExact(text) { return JSON.parse(text.replace(/(?<=[:\[,]\s*)(-?\d{16,})(?=\s*[,\]}])/g, '"$1"')); }

function concat(...parts) {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0));
  let at = 0;
  parts.forEach((p) => { out.set(p, at); at += p.length; });
  return out;
}

/** One cell as the JSON form has it: a mask as {$masked, reason?}, a JSON column parsed, a 64-bit integer exact. */
function cell(batch, field, i) {
  const mask = batch.getChild(field.name + '$masked');
  if (mask && mask.get(i) === true) {
    const why = batch.getChild(field.name + '$reason'), reason = why ? why.get(i) : null;
    return reason === null || reason === undefined ? { $masked: true } : { $masked: true, reason: reason };
  }
  const v = batch.getChild(field.name).get(i);
  if (v === null || v === undefined) { return null; }
  if (field.metadata.get('drishti.json') === 'true') { return parseExact(v); }
  if (typeof v === 'bigint') { return v > SAFE || v < -SAFE ? v.toString() : Number(v); }
  return v;
}

/**
 * Reads the frame form into the changes of the JSON form, and the row batches as Arrow JS read them.
 * @param {Uint8Array} bytes
 * @returns {{changes: Object[], batches: Object[], schemas: number}}
 */
export function decodeFrames(bytes) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength), text = new TextDecoder();
  const schema = {}, changes = [], batches = [];
  let at = 0, building = null, schemas = 0;
  while (at + 5 <= bytes.length) {
    const len = view.getUint32(at, true), type = bytes[at + 4], body = bytes.subarray(at + 5, at + 5 + len);
    if (at + 5 + len > bytes.length) { break; }                     // a frame not yet whole: wait for the rest
    at += 5 + len;
    if (type === 4) { continue; }
    if (type === 6) { changes.push(parseExact(text.decode(body))); continue; }
    const h = new DataView(body.buffer, body.byteOffset, body.byteLength).getUint32(0, true);
    const header = parseExact(text.decode(body.subarray(4, 4 + h))), message = body.subarray(4 + h);
    if (type === 1) { schema[header.for] = message; schemas++; continue; }
    const batch = Arrow.tableFromIPC(concat(schema[header.op === 'remove' ? 'keys' : 'rows'], message, EOS)).batches[0];
    const fields = batch.schema.fields.filter((f) => !f.metadata.has('rachana.masked') && !f.metadata.has('rachana.reason'));
    const rows = [];
    for (let i = 0; i < batch.numRows; i++) {
      if (header.op === 'remove') { rows.push(fields.map((f) => cell(batch, f, i))); continue; }
      const row = {};
      fields.forEach((f) => { row[f.name] = cell(batch, f, i); });
      rows.push(row);
    }
    if (header.op !== 'remove') { batches.push(batch); }
    if (header.part === 0) { building = header.frame; }
    (building.data[header.op] = building.data[header.op] || []).push(...rows);
    if (header.part === header.parts - 1) { changes.push(building); building = null; }
  }
  return { changes: changes, batches: batches, schemas: schemas };
}

const bytes = new Uint8Array(readFileSync(path.join(GOLDEN, 'arrow-frames.bin')));
const expected = parseExact(readFileSync(path.join(GOLDEN, 'arrow-frames.json'), 'utf8'));

test('the golden frames read back with Arrow JS as the changes of the JSON form', () => {
  const got = decodeFrames(bytes);
  assert.deepEqual(got.changes, expected);
  assert.equal(got.schemas, 2);                                     // one rows schema, one keys schema: every batch reused them
});

test('a frame cut short is never read as a change', () => {
  const whole = decodeFrames(bytes).changes.length;
  assert.equal(decodeFrames(bytes.subarray(0, bytes.length - 3)).changes.length, whole - 1);
});

/** Drishti Elements' data-core stream reader: the vendored one when it has E06, else a checkout named by DRISHTI_ELEMENTS_DIR. */
function elementsStream() {
  const dirs = [process.env.DRISHTI_ELEMENTS_DIR, ...ELEMENTS.slice().reverse()].filter(Boolean);
  return dirs.map((d) => path.join(d, 'elements', 'drishti-data-core', 'src', 'drishti_stream.js')).find(existsSync);
}

test('Drishti Elements reads the row batches: masks as the restricted cell, exact 64-bit integers, nulls', async (t) => {
  const file = elementsStream();
  if (!file) { t.skip('the vendored Drishti Elements has no Arrow streaming ingest (E06) yet'); return; }
  const { TableStream } = await import(pathToFileURL(file).href);
  const ts = new TableStream({ Arrow: Arrow });
  decodeFrames(bytes).batches.forEach((b) => ts.add(b));
  const table = ts.table();
  const rows = expected.filter((c) => c.t === 'msg').flatMap((c) => [].concat(c.data.reset || [], c.data.update || [], c.data.add || []));
  assert.equal(table.length, rows.length);
  rows.forEach((r, i) => {
    ['ID', 'LEG', 'BOOK', 'QTY', 'BIG', 'LIVE', 'TRADER'].forEach((c) => {
      const got = table.byName.get(c).get(i), want = r[c];
      if (want && want.$masked) { assert.equal(got && got.$masked, true, c + ' of row ' + i); }
      else if (c === 'BIG') { assert.equal(String(got), String(want), c + ' of row ' + i); }   // a column past 2^53 is exact text throughout
      else { assert.deepEqual(got, want, c + ' of row ' + i); }
    });
  });
  assert.ok(!table.names.includes('TRADER$masked'), 'a mask column is not a data column');
});

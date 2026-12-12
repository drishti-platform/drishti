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
/* A zip with each entry stored or deflated (method 8, raw deflate by the platform's CompressionStream, so no library): the same bytes for the
   same entries (a fixed time stamp). Deflate is asynchronous; a context without CompressionStream stores. */
import { crc32, zipStore } from '../../drishti-grid-model/src/drishti_index.js';

/**
 * Raw deflate of bytes, or null where the platform has no CompressionStream.
 * @param {Uint8Array} bytes
 * @returns {Promise<?Uint8Array>}
 */
export async function deflateRaw(bytes) {
  if (typeof CompressionStream === 'undefined') { return null; }
  const out = await new Response(new Blob([bytes]).stream().pipeThrough(new CompressionStream('deflate-raw'))).arrayBuffer();
  return new Uint8Array(out);
}

/**
 * The zip of entries: drishti-grid-model's zipStore, each entry deflated first when it gets smaller.
 * @param {Array<{name: string, data: (Uint8Array|string)}>} files
 * @param {{deflate: boolean}} [o] deflate: compress each entry that gets smaller (default false)
 * @returns {Promise<Uint8Array>}
 */
export async function zipEntries(files, o) {
  const out = [];
  for (const f of files) {
    const raw = typeof f.data === 'string' ? new TextEncoder().encode(f.data) : f.data, d = o && o.deflate ? await deflateRaw(raw) : null;
    out.push(d && d.length < raw.length ? { name: f.name, data: d, method: 8, size: raw.length, crc: crc32(raw) } : { name: f.name, data: raw });
  }
  return zipStore(out);
}

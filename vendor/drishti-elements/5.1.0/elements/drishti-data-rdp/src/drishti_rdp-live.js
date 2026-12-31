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
/* A Data Protocol table as a live set for the grid's LiveSetGrid: rdpLiveSet(source) answers {spec, api, channel}, the three things
   LiveSetGrid takes, from one rdpSource. The snapshot is the source's pages (up to snapshotRows); the channel is the source's keyed patches
   (each updated row merged into the row held, so the grid's row is whole), a resync when the stream cannot continue (the grid reads the
   snapshot again and the channel follows again from its version). Read-only: a table's writes are rdpSource.write. A historical source
   is a static reading (no stream). One client, one stream: the console's own live path is retired when this takes its place. */
import { rdpKeyId } from './drishti_rdp.js';

const TYPE = { integer: 'number', int: 'number', long: 'number', decimal: 'number', number: 'number', float: 'number', double: 'number', date: 'date', timestamp: 'date', list: 'list' };

/**
 * The declaration LiveSetGrid draws, from a table's schema.
 * @param {Object} schema the table's schema document
 * @param {{title: string}} [o]
 * @returns {Object}
 */
export function rdpSpec(schema, o) {
  const key = schema.key || [];
  return { id: schema.name, title: (o && o.title) || schema.title || schema.name, kind: '', key: key[0] || '', groupBy: [], subtotals: [], links: [], editable: false,
    readOnly: 'a table read through the Data Protocol', fields: [], tray: false,
    columns: (schema.columns || []).map((c) => ({ field: c.name, label: c.label || c.name, type: TYPE[String(c.type).split('(')[0]] || 'text', format: c.fmt || undefined,
      restricted: c.masked ? (c.maskReason || true) : undefined })) };
}

/**
 * A Data Protocol source as the three things LiveSetGrid takes.
 * @param {Object} source an rdpSource (live: true to follow its changes)
 * @param {{title: string, snapshotRows: number}} [o]
 * @returns {Promise<{spec: Object, api: Object, channel: Object, source: Object}>}
 */
export function rdpLiveSet(source, o) {
  o = o || {};
  return source.schema().then((schema) => {
    const key = schema.key || [], held = new Map();
    let handlers = null, stop = null, counter = 0, seq = 0;
    const idOf = (row) => rdpKeyId(key, row);
    const follow = () => {
      if (stop || !handlers || !source.capabilities.live) { return; }
      stop = source.subscribe((m) => {
        if (m.type === 'resync') { stop = null; if (handlers && handlers.resync) { handlers.resync(Object.assign({ reason: m.reason }, m.expired ? { expired: true } : {})); } return; }
        if (m.type === 'error') { stop = null; if (handlers && handlers.error) { handlers.error(m.error); } return; }
        seq = m.version ? m.version.seq : seq + 1;
        const upserts = [], removes = [];
        if (Array.isArray(m.reset)) {                                     // PROTOCOL 8.1: reset replaces every row, then remove, update, add
          const keep = new Set(m.reset.map(idOf));
          Array.from(held.keys()).forEach((id) => { if (!keep.has(id)) { removes.push(id); } });
          held.clear();
          m.reset.forEach((r) => { const id = idOf(r); held.set(id, r); upserts.push({ id: id, version: ++counter, seq: seq, doc: r }); });
        }
        (m.update || []).concat(m.add || []).forEach((r) => {
          const id = idOf(r), doc = Object.assign({}, held.get(id) || {}, r);
          held.set(id, doc);
          upserts.push({ id: id, version: ++counter, seq: seq, doc: doc });
        });
        (m.remove || []).forEach((k) => { const id = (Array.isArray(k) ? k : [k]).join('|'); if (held.delete(id)) { removes.push(id); } });
        if (handlers && handlers.rows) { handlers.rows(Object.assign({ upserts: upserts, removes: removes, total: m.total, seq: seq }, m.top ? { top: m.top.map((k) => (Array.isArray(k) ? k : [k]).join('|')) } : {})); }
      });
    };
    const none = () => Promise.resolve({ changes: [] });
    const api = {
      rows: (p) => source.page(Object.assign({}, p && p.sort ? { sort: [{ col: p.sort, dir: p.descending ? 'desc' : 'asc' }] } : {}, { limit: (p && p.limit) || o.snapshotRows || 5000, offset: (p && p.offset) || undefined }))
        .then((page) => {
          held.clear();
          const rows = page.rows.map((r) => { const id = idOf(r); held.set(id, r); return { id: id, version: 0, seq: page.version ? page.version.seq : 0, doc: r }; });
          seq = page.version ? page.version.seq : 0;
          if (handlers) { follow(); }                                          // a stream that ended with a resync follows again from this version
          return { live: !!source.capabilities.live && !page.historical, total: page.total !== null ? page.total : rows.length, seq: seq, rows: rows };
        }),
      row: (id) => (held.has(String(id)) ? Promise.resolve({ id: String(id), version: 0, seq: seq, doc: held.get(String(id)) }) : Promise.reject(new Error('no such row'))),
      edit: () => Promise.reject(new Error('This table is read here; a change goes through the source\'s write.')),
      window: () => Promise.resolve({}),
      history: none,
      mine: none
    };
    const channel = {
      subscribe(h) {
        handlers = h;
        if (h.hello) { Promise.resolve().then(() => h.hello({ stream: 'rdp:' + schema.name, live: !!source.capabilities.live })); }
        follow();
        return () => { handlers = null; if (stop) { stop(); stop = null; } };
      }
    };
    return { spec: rdpSpec(schema, o), api: api, channel: channel, source: source };
  });
}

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
/* The data source, one contract a grid and a chart share: getRows(request) answers a window of rows ({rows, rowCount}) for a request
   that names its rows (startRow, endRow), the sort and filter models (drishti-core's), the quick filter, the row groups and the level
   asked for (groupKeys), the values, and an AbortSignal. drishti-grid's server-side row model takes any source as its datasource; a
   chart reads one with readAll. Sources:

     memorySource(rows)          rows in the page: sorted, filtered, grouped and windowed here
     restSource(url)             a REST service a page at a time: the request POSTed as JSON, or as offset, limit, sort and filter
                                 query parameters (GET)
     serverSideSource(url)       Drishti's own server-side rows (the grid's request as is, POSTed, {rows, rowCount} back)
     arrowSource(url | frame)    an Arrow table (fetched once, rows as views, served from memory), or Arrow pages from a server
     liveSource(source, feed)    any source with a live feed (subscribe): a grid connects both

   Each says what it can do (capabilities: sort, filter, group, pivot, live) so a page knows what a grid may offer. */
import { compareRows, rowFilter, isBlank } from '../../drishti-values/src/drishti_index.js';
import { fetcher } from '../../drishti-kernel/src/drishti_index.js';
import { fetchFrame, arrowLib, fromArrow, ARROW_MEDIA } from './drishti_arrow.js';
import { ColumnTable } from './drishti_vectors.js';
import { runQuery, queryable } from './drishti_query.js';

/**
 * A request for rows (the grid's BlockRequest).
 * @typedef {Object} RowRequest
 * @property {number} startRow the first row wanted (from 0)
 * @property {number} endRow exclusive
 * @property {Array<{colId: string, sort: string}>} [sortModel] the columns sorted, in order
 * @property {Object<string, Object>} [filterModel] the filter of each column
 * @property {string} [quickFilter] the words every row must contain
 * @property {string[]} [rowGroupCols] the columns grouped by, in order
 * @property {string[]} [groupKeys] the group values above the rows wanted
 * @property {Array<{colId: string, agg: string}>} [valueCols] the figures of a group (`agg`; the earlier key `aggFunc` is sent beside it until 6.0.0)
 * @property {AbortSignal} [signal] aborted when the answer is no longer wanted
 */

/**
 * A data source.
 * @typedef {Object} DataSource
 * @property {function(RowRequest): Promise<{rows: Object[], rowCount: number}>} getRows answers one block of rows and the total count
 * @property {{sort: boolean, filter: boolean, group: boolean, pivot: boolean, live: boolean}} capabilities what the source can do; the component offers only that
 * @property {function(function(Object): void): function(): void} [subscribe] live messages (a liveSource)
 */

/**
 * A request with every default filled in.
 * @param {Object} [r]
 * @returns {RowRequest}
 */
export function rowRequest(r) {
  return Object.assign({ startRow: 0, endRow: 100, sortModel: [], filterModel: {}, quickFilter: '', rowGroupCols: [], groupKeys: [], valueCols: [] }, r);
}

function aborted(sig) { if (sig && sig.aborted) { const e = new Error('aborted'); e.name = 'AbortError'; e.aborted = true; throw e; } }

/**
 * Rows in the page as a source: filtered, sorted, grouped (a level's members with their counts and sums) and windowed here.
 * @param {Object[]} rows
 * @param {{delay: number, columns: Array<{id: string, field: string, comparator: Function}>}} [o] delay: ms before answering (a fixture
 *   that behaves like a server); columns: what the quick filter searches (default every property of the first row)
 * @returns {DataSource & {calls: RowRequest[], setRows: function(Object[]): void}}
 */
export function memorySource(rows, o) {
  o = o || {};
  let data = rows || [];
  const calls = [];
  const cols = () => o.columns || (data.length ? Object.keys(data[0]).filter((k) => k !== '$i').map((k) => ({ id: k, field: k })) : []);
  const value = (row, c) => row[c.field || c.id];
  return {
    calls: calls,
    capabilities: { sort: true, filter: true, group: true, pivot: false, live: false },
    setRows(next) { data = next || []; },
    getRows(req) {
      req = rowRequest(req);
      calls.push(req);
      const run = () => {
        aborted(req.signal);
        const columns = cols().slice();
        Object.keys(req.filterModel).forEach((k) => { if (!columns.some((c) => c.id === k)) { columns.push({ id: k, field: k }); } });
        req.rowGroupCols.forEach((k) => { if (!columns.some((c) => c.id === k)) { columns.push({ id: k, field: k }); } });
        const byId = (id) => columns.find((c) => c.id === id) || { id: id, field: id };
        let list = data;
        const test = rowFilter(req.filterModel, req.quickFilter, columns, value);
        if (test) { list = list.filter(test); }
        if (req.groupKeys.length) { list = list.filter((r) => req.groupKeys.every((k, i) => String(r[req.rowGroupCols[i]]) === String(k))); }
        if (req.groupKeys.length < req.rowGroupCols.length) {
          const g = req.rowGroupCols[req.groupKeys.length], m = new Map();
          list.forEach((r) => {
            const key = isBlank(r[g]) ? '' : String(r[g]);
            const e = m.get(key) || { [g]: r[g], childCount: 0 };
            e.childCount++;
            req.valueCols.forEach((v) => { const a = v.agg || v.aggFunc; if (a === 'sum' || !a) { e[v.colId] = (e[v.colId] || 0) + (typeof r[v.colId] === 'number' ? r[v.colId] : 0); } });
            m.set(key, e);
          });
          list = Array.from(m.values());
          const cmp = compareRows(req.sortModel.filter((s) => s.colId === g || req.valueCols.some((v) => v.colId === s.colId)), byId, value) || compareRows([{ colId: g, sort: 'asc' }], byId, value);
          list.sort(cmp);
        } else {
          const cmp = compareRows(req.sortModel, byId, value);
          if (cmp) { list = list.slice().sort(cmp); }
        }
        return { rows: list.slice(req.startRow, req.endRow), rowCount: list.length };
      };
      if (!o.delay) { return Promise.resolve().then(run); }
      return new Promise((resolve, reject) => setTimeout(() => { try { resolve(run()); } catch (e) { reject(e); } }, o.delay));
    }
  };
}

/** @private a fetch of JSON with the server's problem in words */
function getJson(f, url, init) {
  return f(url, init).then((r) => r.text().then((t) => {
    let body = {};
    try { body = t ? JSON.parse(t) : {}; } catch (e) { body = { detail: t.slice(0, 200) }; }
    if (!r.ok) { const e = new Error((body.code ? body.code + ' ' : '') + (body.detail || r.statusText || 'HTTP ' + r.status)); Object.assign(e, { status: r.status, body: body }); throw e; }
    return body;
  }));
}

/**
 * A REST service as a source, a page at a time.
 * @param {string} url
 * @param {{method: ('POST'|'GET'), fetch: Function, headers: Object, map: function(Object, RowRequest): {rows: Object[], rowCount: number}}} [o]
 *   POST (default): the request as JSON; GET: offset, limit, sort (colId:asc,colId:desc) and filter (JSON) as query parameters; map: the
 *   answer to {rows, rowCount} (default: {rows, rowCount} or {items, total})
 * @returns {DataSource}
 */
export function restSource(url, o) {
  o = Object.assign({ method: 'POST' }, o);
  const map = o.map || ((b) => ({ rows: b.rows || b.items || [], rowCount: b.rowCount !== undefined ? b.rowCount : b.total }));
  return {
    capabilities: { sort: true, filter: true, group: o.method === 'POST', pivot: false, live: false },
    getRows(req) {
      req = rowRequest(req);
      const f = fetcher(o.fetch);
      const headers = Object.assign({ Accept: 'application/json' }, o.headers);
      if (o.method === 'GET') {
        const q = new URLSearchParams({ offset: String(req.startRow), limit: String(req.endRow - req.startRow) });
        if (req.sortModel.length) { q.set('sort', req.sortModel.map((s) => s.colId + ':' + s.sort).join(',')); }
        if (Object.keys(req.filterModel).length) { q.set('filter', JSON.stringify(req.filterModel)); }
        if (req.quickFilter) { q.set('q', req.quickFilter); }
        return getJson(f, url + (url.indexOf('?') >= 0 ? '&' : '?') + q.toString(), { headers: headers, signal: req.signal, credentials: 'same-origin' }).then((b) => map(b, req));
      }
      const body = Object.assign({}, req);
      delete body.signal;
      return getJson(f, url, { method: 'POST', headers: Object.assign({ 'Content-Type': 'application/json' }, headers), body: JSON.stringify(body), signal: req.signal, credentials: 'same-origin' }).then((b) => map(b, req));
    }
  };
}

/* serverSideSource's endpoint is Drishti's /api/v1/pivot/blocks. Arrow is asked first (Accept: application/vnd.apache.arrow.stream): the block's rows are the
   record batch (rows as views over the columns, the frame in `frame`) and the rest of the answer (rowCount, kind, level, dim, totals, startRow, exactness,
   notes, provenance, asOfNotices) rides in the schema metadata drishti.answer; an answer that cannot be Arrow is JSON with the same fields, and a page cannot
   tell them apart. Options beyond fetch and headers: source and date (and asOf), sent in every request; arrow: false asks JSON only; Arrow: the Arrow JS. */
/**
 * Drishti's server-side rows as a source: the grid's request POSTed as it is, {rows, rowCount} back (groups and pivots on the server).
 * @param {string} url
 * @param {{fetch: Function, headers: Object, source: string, date: string, asOf: string, arrow: boolean, Arrow: Object}} [o]
 * @returns {DataSource}
 */
export function serverSideSource(url, o) {
  o = o || {};
  const f = fetcher(o.fetch);
  const answer = (b, extra) => Object.assign({ rows: b.rows || [] }, typeof b.rowCount === 'number' ? { rowCount: b.rowCount } : null, extra, { kind: b.kind, level: b.level, dim: b.dim, startRow: b.startRow,
    totals: b.totals, exactness: b.exactness, notes: b.notes, provenance: b.provenance, asOfNotices: b.asOfNotices });
  return {
    capabilities: { sort: true, filter: true, group: true, pivot: false, live: false },
    getRows(req) {
      req = rowRequest(req);
      const body = Object.assign({}, req, o.source ? { source: o.source } : null, o.date ? { date: o.date } : null, o.asOf ? { asOf: o.asOf } : null);
      delete body.signal;
      if (req.rowGroupCols.length > req.groupKeys.length) {             // a group level is sorted by its dimension, childCount or a value column (the server refuses another)
        const dim = req.rowGroupCols[req.groupKeys.length];
        body.sortModel = req.sortModel.filter((x) => x.colId === dim || x.colId === 'childCount' || req.valueCols.some((v) => v.colId === x.colId));
      }
      const headers = Object.assign({ Accept: o.arrow === false ? 'application/json' : ARROW_MEDIA + ', application/json;q=0.9', 'Content-Type': 'application/json' }, o.headers);
      return f(url, { method: 'POST', headers: headers, body: JSON.stringify(body), signal: req.signal, credentials: 'same-origin' }).then((r) => {
        if (r.ok && r.headers && (r.headers.get('content-type') || '').toLowerCase().indexOf(ARROW_MEDIA) >= 0) {
          return arrowLib(o.Arrow).then((A) => r.arrayBuffer().then((buf) => {
            const fr = fromArrow(buf, A);
            return answer(Object.assign({}, fr.meta, { rows: fr.rows() }), { frame: fr });
          }));
        }
        return r.text().then((t) => {
          let b = {};
          try { b = t ? JSON.parse(t) : {}; } catch (e) { b = { detail: t.slice(0, 200) }; }
          if (!r.ok) { const e = new Error((b.code ? b.code + ' ' : '') + (b.detail || b.message || r.statusText || 'HTTP ' + r.status)); Object.assign(e, { status: r.status, body: b }); throw e; }
          return answer(b);
        });
      });
    }
  };
}

/**
 * An Arrow table as a source: fetched once (or given as a DataFrame) and served from memory as row views; with paged, each window is
 * its own request (offset and limit parameters) answered as Arrow.
 * @param {(string|Object)} src a url or a DataFrame
 * @param {{paged: boolean, fetch: Function, Arrow: Object, rowCount: function(Object): number}} [o] rowCount: from a page's frame (default
 *   its meta.rowCount)
 * @returns {DataSource & {frame: function(): Promise<Object>}}
 */
export function arrowSource(src, o) {
  o = o || {};
  if (o.paged) {
    return {
      capabilities: { sort: true, filter: true, group: false, pivot: false, live: false },
      frame: () => Promise.reject(new Error('a paged Arrow source has no single frame')),
      getRows(req) {
        req = rowRequest(req);
        const q = new URLSearchParams({ offset: String(req.startRow), limit: String(req.endRow - req.startRow) });
        if (req.sortModel.length) { q.set('sort', req.sortModel.map((s) => s.colId + ':' + s.sort).join(',')); }
        if (Object.keys(req.filterModel).length) { q.set('filter', JSON.stringify(req.filterModel)); }
        return fetchFrame(src + (src.indexOf('?') >= 0 ? '&' : '?') + q.toString(), { fetch: o.fetch, Arrow: o.Arrow, signal: req.signal })
          .then((fr) => ({ rows: fr.rows(), rowCount: o.rowCount ? o.rowCount(fr) : fr.meta.rowCount }));
      }
    };
  }
  let ready = null, mem = null, table = null;
  const frame = () => ready || (ready = typeof src === 'string' ? fetchFrame(src, { fetch: o.fetch, Arrow: o.Arrow }) : Promise.resolve(src));
  const tableOf = () => frame().then((fr) => table || (table = ColumnTable.fromFrame(fr)));
  // a grouped request is answered by the row source (made only then: the rows are views, one object each); every other request by the query kernels over the columns
  const rowSource = () => frame().then((fr) => mem || (mem = memorySource(fr.rows(), { columns: fr.names.map((n) => ({ id: n, field: n })) })));
  return {
    capabilities: { sort: true, filter: true, group: true, pivot: false, live: false },
    frame: frame,
    table: tableOf,
    getRows(req) {
      req = rowRequest(req);
      if (req.rowGroupCols.length) { return rowSource().then((m) => m.getRows(req)); }
      return tableOf().then((t) => {
        aborted(req.signal);
        const fields = t.names.filter((n) => queryable(t.vector(n))), all = t.names.every((n) => queryable(t.vector(n)));
        const filters = Object.keys(req.filterModel).filter((k) => req.filterModel[k]).map((k) => ({ id: k, field: k, filter: req.filterModel[k] }));
        const sort = req.sortModel.map((x) => ({ field: x.colId, dir: x.sort === 'desc' ? -1 : 1 }));
        if ((req.quickFilter && !all) || [].concat(filters.map((f) => f.field), sort.map((x) => x.field)).some((f) => fields.indexOf(f) < 0)) { return rowSource().then((m) => m.getRows(req)); }
        const r = runQuery(t, { filters: filters, quick: req.quickFilter, quickFields: t.names.map((n) => ({ id: n, field: n })), sort: sort, group: null });
        const part = r.view.subarray(req.startRow, Math.min(req.endRow, r.view.length)), out = new Array(part.length);
        for (let i = 0; i < part.length; i++) { out[i] = t.rowView(part[i]); }
        return { rows: out, rowCount: r.view.length };
      });
    }
  };
}

/**
 * A source with a live feed: getRows from the source, subscribe from the feed (a drishti-events subscription, or any {subscribe}), so a grid connects both.
 * @param {DataSource} source
 * @param {{subscribe: function(function(Object): void): function(): void}} feed
 * @returns {DataSource}
 */
export function liveSource(source, feed) {
  return { capabilities: Object.assign({}, source.capabilities, { live: true }), getRows: (req) => source.getRows(req), subscribe: (fn) => feed.subscribe(fn), source: source, feed: feed };
}

/**
 * Every row a request matches, a page at a time up to a limit (what a chart reads from a source).
 * @param {DataSource} source
 * @param {Object} [req] the sort, filter and groups (startRow and endRow are set here)
 * @param {{pageSize: number, limit: number}} [o] pageSize default 5,000; limit default 100,000 rows
 * @returns {Promise<{rows: Object[], rowCount: number, truncated: boolean}>}
 */
export function readAll(source, req, o) {
  o = Object.assign({ pageSize: 5000, limit: 100000 }, o);
  const out = [];
  const page = (start) => source.getRows(rowRequest(Object.assign({}, req, { startRow: start, endRow: start + o.pageSize }))).then((a) => {
    out.push.apply(out, a.rows);
    const total = a.rowCount !== undefined && a.rowCount !== null ? a.rowCount : (a.rows.length < o.pageSize ? out.length : Infinity);
    if (a.rows.length === o.pageSize && out.length < Math.min(total, o.limit)) { return page(start + o.pageSize); }
    return { rows: out.slice(0, o.limit), rowCount: total === Infinity ? out.length : total, truncated: total > o.limit };
  });
  return page(0);
}

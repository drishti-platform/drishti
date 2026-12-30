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
/* The Rachana Data Protocol client, the one in Elements (protocol v1: spec/1/PROTOCOL.md of Drishti Rachana). rdpSource({base, table})
   is a data source (drishti_sources.js): the grid's block request goes out as a query document (the filter model as the protocol's
   filter tree, never text), the answer's rows come back with their restricted values and the page's notices. What it carries:

     schema, catalogue, base document      the table's columns, key and capabilities (can); the host's mask reasons are registered in
                                           drishti-core (registerMaskReasons) so every component says why a value is restricted
     rows                                  getRows(request): sort, filter, grouping (any depth) and offset windows pushed down when the
                                           table declares them; a table without offset is paged by its cursors, walking on from the last
     restricted columns                    a column the reader may not see is refused for sort, filter and group in words, before the host
                                           is asked (the host refuses too: rdp.forbidden)
     notices                               each answer's notices (facts about the reader's scope), kept in notices() and sent to onNotices
     asOf, historical                      a time or a position read (needs asof), or a version {epoch, seq} read again (needs snapshot,
                                           consistent paging: not historical); an answer that says historical is never followed or written
     capabilities                          a capability the table does not declare is never used (PROTOCOL 2): asof, snapshot, sort,
                                           filter, group, offset, changes, changes.filter, changes.window, write, sample, around, distinct
     sample, distinct                      a sampled edges table (and the host's count of what it did not send), a column's distinct values
     addresses                             only the configured base, on the page's origin or one in `allow` (PROTOCOL 9; rdp.forbidden)
     changes                               subscribe(fn): keyed patches in order of seq, resync on a gap, another epoch or a seq jump
     write                                 a change to a live table with its id (a ULID), answered applied, queued, held or refused

   form                                  Arrow pages where can has arrow (default), else JSON; NDJSON on request
     bridge                                the in-process bridge (PROTOCOL 12) instead of fetch: requests and changes as bridge messages
     follow options                        filter (only matching rows), everyMs (conflated), window({keys, top}) with setWindow(keys, top)
                                         (PROTOCOL 16), a host's own `subscribe`; a read as of a time is never followed

   Transport: fetch (the host's own: cookies and headers are the host's; the client adds none but the ones given) or the bridge. The wire
   (Arrow and NDJSON pages, the bridge, the change stream) is drishti_rdp-wire.js, the one implementation Rachana's runtime uses too. */
import { registerMaskReasons, normalizeNotices, relativeDate } from '../../drishti-values/src/drishti_index.js';
import { fetcher, ulid as newUlid, tx } from '../../drishti-kernel/src/drishti_index.js';
import { rowRequest, arrowLib, ARROW_MEDIA } from '../../drishti-data-core/src/drishti_index.js';
import { RdpError, RdpBridge, rdpArrowPage, rdpNdjsonPage, rdpFollow, rdpHubSubscribe } from './drishti_rdp-wire.js';

/**
 * The rows of a page as objects, from either JSON form (columnar-by-row or objects).
 * @param {Object} page the host's page
 * @returns {Object[]}
 */
export function rdpRows(page) {
  if (Array.isArray(page.rows)) { return page.rows; }
  const cols = page.columns || [], out = [];
  for (const v of page.values || []) { const r = {}; for (let i = 0; i < cols.length; i++) { r[cols[i]] = v[i]; } out.push(r); }
  return out;
}

const col = (name) => ({ col: name });
const lit = (v, type) => (type ? { lit: v, type: type } : { lit: v });
const op = (name, ...args) => ({ op: name, args: args });
const all = (list, name) => (list.length === 1 ? list[0] : op(name || '&&', ...list));
const blank = (c) => op('||', op('is-null', c), op('==', c, lit('')));
const lower = (c) => op('lower', c);
const TEXT = { contains: 'contains', startsWith: 'starts_with', endsWith: 'ends_with' };
const DECIMAL = /^-?[0-9]+(\.[0-9]+)?$/;
const CMP = { equals: '==', notEquals: '!=', lt: '<', lte: '<=', gt: '>', gte: '>=' };

/** One column's filter (the grid's filter model entry) as a filter tree node. */
function nodeOf(id, f, kind) {
  const c = col(id), t = f.type || kind || 'text', o = f.op;
  if (t === 'compound') {
    const parts = (f.conditions || []).filter(Boolean).map((x) => nodeOf(id, x, kind));
    if (!parts.length) { return null; }
    if (parts.some((x) => !x)) { return f.join === 'or' ? null : all(parts.filter(Boolean)); }       // a condition that keeps every row: an or keeps every row, an and the rest
    return all(parts, f.join === 'or' ? '||' : '&&');
  }
  if (t === 'blank' || o === 'blank') { return blank(c); }
  if (o === 'notBlank') { return op('!', blank(c)); }
  if (t === 'set') {
    const items = (f.values || f.excluded || []), real = items.filter((x) => x !== null), hasNull = items.length !== real.length;
    const inList = real.length ? op('in', c, { list: real.map((x) => lit(x)) }) : null;
    if (f.values) { const parts = [inList, hasNull ? op('is-null', c) : null].filter(Boolean); return parts.length ? all(parts, '||') : lit(false); }
    const parts = [inList ? op('!', inList) : null, hasNull ? op('!', op('is-null', c)) : null].filter(Boolean);
    return parts.length ? all(parts) : null;
  }
  if (t === 'list') {
    const vs = (f.values || (f.value === undefined || f.value === null || f.value === '' ? [] : [f.value])).map(String);
    if (!vs.length) { return null; }
    if (o === 'allOf') { return op('all_of', c, { list: vs.map((x) => lit(x)) }); }
    if (o === 'anyOf') { return op('any_of', c, { list: vs.map((x) => lit(x)) }); }
    return op('has', c, lit(vs[0]));
  }
  if (t === 'number' || t === 'date' || t === 'decimal') {
    // PROTOCOL 7: an exact decimal travels as text with type decimal (digits, an optional - and fraction, no exponent), never rounded
    // through a JSON number; a value that is not such text goes as a number
    const v = (x) => (t === 'date' ? lit(relativeDate(x) || String(x).slice(0, 10), 'date') : t === 'decimal' && DECIMAL.test(String(x).trim()) ? lit(String(x).trim(), 'decimal') : lit(Number(x)));
    if ((o || 'equals') === 'between') { return op('&&', op('>=', c, v(f.value)), op('<=', c, v(f.valueTo))); }
    if (!CMP[o || 'equals']) { throw new RdpError(0, { code: 'rdp.query.unsupported', message: tx('no filter "{x}" for a {x2} column', { x: o, x2: t }), operation: String(o) }); }
    return op(CMP[o || 'equals'], c, v(f.value));
  }
  if (f.ignoreAccents) { throw new RdpError(0, { code: 'rdp.query.unsupported', message: tx('a filter that ignores accents is the browser\'s'), operation: String(o) }); }
  const raw = String(f.value === undefined || f.value === null ? '' : f.value), q = f.caseSensitive ? raw : raw.toLowerCase(), cc = f.caseSensitive ? c : lower(c);
  switch (o || 'contains') {
    case 'contains': case 'startsWith': case 'endsWith': return op(TEXT[o || 'contains'], cc, lit(q));
    case 'notContains': return op('!', op('contains', cc, lit(q)));
    case 'equals': return op('==', cc, lit(q));
    case 'notEquals': return op('!=', cc, lit(q));
    default: throw new RdpError(0, { code: 'rdp.query.unsupported', message: tx('no text filter "{x}"', { x: o }), operation: String(o) });
  }
}

/* toRdpFilter is also the ONE converter of a linked page's neutral filter tree to the wire (a host passes it as the coordinator's `toWire`; nobody writes
   a second one): the tree is told apart from a grid model by its shape, and takes only `kinds` of the options. */
/** Whether a value is a neutral filter tree (drishti-linked's own shape): {and: [t...]} | {or: [t...]} | {field, op, value}. */
function isNeutral(t) {
  return !!t && typeof t === 'object' && (Array.isArray(t.and) || Array.isArray(t.or) || (typeof t.field === 'string' && typeof t.op === 'string'));
}

const NEUTRAL_CMP = { eq: '==', ne: '!=', lt: '<', lte: '<=', gt: '>', gte: '>=' };

/** One neutral leaf as a protocol node; null when it keeps every row. A date or decimal column (o.kinds) sends a typed literal, as the grid's does. */
function neutralLeaf(t, kind) {
  const c = col(t.field);
  const v = (x) => (kind === 'date' ? lit(String(x).slice(0, 10), 'date') : kind === 'decimal' && DECIMAL.test(String(x).trim()) ? lit(String(x).trim(), 'decimal') : lit(x));
  if (t.op === 'in' || t.op === 'nin') {
    const items = t.value || [], real = items.filter((x) => x !== null && x !== undefined), hasNull = real.length !== items.length;
    const list = real.length ? op('in', c, { list: real.map(v) }) : null;
    const parts = [list, hasNull ? op('is-null', c) : null].filter(Boolean);
    const inn = parts.length === 0 ? lit(false) : parts.length === 1 ? parts[0] : op('||', ...parts);
    return t.op === 'in' ? inn : parts.length === 0 ? null : op('!', inn);
  }
  if (!NEUTRAL_CMP[t.op]) { throw new RdpError(0, { code: 'rdp.query.unsupported', message: tx('no filter "{op}"', { op: t.op }), operation: String(t.op) }); }
  if (t.value === null && (t.op === 'eq' || t.op === 'ne')) { return t.op === 'eq' ? op('is-null', c) : op('!', op('is-null', c)); }
  return op(NEUTRAL_CMP[t.op], c, v(t.value));
}

/** A neutral tree as a protocol node; null when it keeps every row (a nin of nothing, an or holding such a leaf, an and of them). */
function neutralNode(t, kinds) {
  if (Array.isArray(t.and)) { const k = t.and.map((x) => neutralNode(x, kinds)).filter(Boolean); return k.length === 0 ? null : all(k); }
  if (Array.isArray(t.or)) { const k = t.or.map((x) => neutralNode(x, kinds)); return k.some((x) => !x) || !k.length ? null : all(k, '||'); }
  return neutralLeaf(t, (kinds || {})[t.field]);
}

/**
 * The grid's filter model (and quick filter) as the protocol's filter tree, or null when nothing filters.
 * @param {Object<string, Object>} model column id to its filter (drishti-core's ColumnFilter)
 * @param {{quickFilter: string, quickColumns: string[], kinds: Object<string, string>}} [o] quickFilter: words, each of which must be
 *   in one of quickColumns (text columns); kinds: a column's type when its filter does not name one (text, number, decimal, date, list;
 *   a decimal column's values travel as exact text)
 * @returns {?Object}
 */
export function toRdpFilter(model, o) {
  o = o || {};
  if (isNeutral(model)) { return neutralNode(model, o.kinds); }
  const parts = Object.keys(model || {}).filter((k) => model[k]).map((k) => nodeOf(k, model[k], (o.kinds || {})[k])).filter(Boolean);
  const words = String(o.quickFilter || '').toLowerCase().split(/\s+/).filter(Boolean);
  if (words.length && (o.quickColumns || []).length) {
    words.forEach((w) => parts.push(all(o.quickColumns.map((c) => op('contains', lower(col(c)), lit(w))), '||')));
  }
  return parts.length ? all(parts) : null;
}

/**
 * The sort model as the query's sort list.
 * @param {Array<{colId: string, sort: string}>} sortModel
 * @returns {Array<{col: string, dir: string}>}
 */
export function toRdpSort(sortModel) {
  return (sortModel || []).map((s) => ({ col: s.colId, dir: s.sort === 'desc' ? 'desc' : 'asc' }));
}

/** The kind of each column of a schema, for the filter (text, number, decimal, date, list). */
function kindsOf(s) {
  const kinds = {};
  (s.columns || []).forEach((c) => { kinds[c.name] = /^decimal/.test(c.type) ? 'decimal' : /^(int|integer|number|float|double|long)/.test(c.type) ? 'number' : /^(date|timestamp)/.test(c.type) ? 'date' : c.type === 'list' ? 'list' : 'text'; });
  return kinds;
}

/** A filter given as a ready tree (it has op, col or lit) as it is, a filter model through toRdpFilter, nothing as null. */
function filterOf(f, kinds) {
  if (!f || typeof f !== 'object') { return null; }
  if (isNeutral(f)) { return neutralNode(f, kinds); }
  if (f.op !== undefined || f.col !== undefined || f.lit !== undefined) { return f; }
  return toRdpFilter(f, { kinds: kinds });
}

const textCols = (s) => (s.columns || []).filter((c) => c.type === 'string' && !c.masked).map((c) => c.name);
const AGG = { sum: 'sum', min: 'min', max: 'max', avg: 'avg', count: 'count', distinct: 'distinct', median: 'median' };
const ARROW = ARROW_MEDIA;


/**
 * A ULID, the id of a change (time, then 80 random bits): sending a change again with its id answers the first answer.
 * @param {number} [now] the time in ms (default: now)
 * @returns {string}
 */
export function ulid(now) { return newUlid(now); }

/**
 * A row's key as text: the key values in key order (the id a grid and a remove patch agree on).
 * @param {string[]} key the schema's key columns
 * @param {Object} row
 * @returns {string}
 */
export function rdpKeyId(key, row) { return (key || []).map((k) => String(row[k])).join('|'); }

/**
 * The base address, resolved against the page's origin, when it is on that origin or one the host allows (PROTOCOL 9: a runtime calls only
 * its configured base and the host's allow-list, default the same origin); otherwise rdp.forbidden, before anything is asked.
 * @param {{base: string, origin?: string, allow?: string[]}} o
 * @returns {string} the absolute base, without a trailing slash
 */
function allowedBase(o) {
  const origin = o.origin || (typeof location !== 'undefined' && location && location.origin && location.origin !== 'null' ? location.origin : null);
  let url = null;
  try { url = new URL(String(o.base), origin || undefined); } catch (e) { url = null; }
  const allowed = [origin].concat(o.allow || []).filter(Boolean);
  if (!url || allowed.indexOf(url.origin) < 0) {
    throw new RdpError(0, { code: 'rdp.forbidden', message: tx('The data address {base} is not on the host\'s allow-list.', { base: (url ? url.origin : String(o.base)) }) });
  }
  return url.href.replace(/\/$/, '');
}

/**
 * Refuses an asOf the table cannot read (PROTOCOL 6.4, 2: a reader MUST NOT use a capability the table does not declare): text (a date, a
 * timestamp or a position) needs `asof`; a version {epoch, seq} needs `snapshot`.
 * @param {Object} s the schema document
 * @param {*} v the asOf
 * @returns {void}
 */
function asOfAllowed(s, v) {
  const can = s.can || [], cap = typeof v === 'string' ? 'asof' : 'snapshot';
  if (!can.includes(cap)) {
    throw new RdpError(0, { code: 'rdp.query.unsupported', message: cap === 'asof' ? 'This table cannot be read as of an earlier time.' : 'This table cannot read one snapshot again.', operation: cap });
  }
}

/**
 * A table of a Data Protocol host as a data source.
 * @param {Object} o
 * @param {string} o.base the host's base address
 * @param {string} o.table the table's name
 * @param {Object} [o.query] a fixed part of every query (columns, filter, sort, params): the grid's own is added to it
 * @param {string|{epoch: string, seq: number}} [o.asOf] read as of a date, a timestamp or a host position (text: needs `asof`, the
 *   answer is historical), or the snapshot of a version again (needs `snapshot`: consistent paging, not historical)
 * @param {string} [o.origin] the page's origin (default location.origin; outside a page the base's origin must be given here or in allow)
 * @param {string[]} [o.allow] other origins the base may be on (PROTOCOL 9: default none, the page's own origin only)
 * @param {number} [o.welcomeMs] (bridge) how long baseDocument() waits for the host's welcome (default 2000)
 * @param {boolean} [o.live] follow the table's changes in subscribe (needs `changes`)
 * @param {Function} [o.fetch] the host's fetch
 * @param {Object} [o.headers] extra request headers (a token)
 * @param {function(Object[]): void} [o.onNotices] each answer's notices
 * @param {function(string): void} [o.onRefused] a refusal in words (a restricted column asked to sort, filter or group)
 * @param {string|function(): string} [o.csrf] sent as X-Rachana-CSRF with a write
 * @param {string} [o.form] the row form: 'auto' (default), 'json', 'arrow' or 'ndjson'
 * @param {Object} [o.arrow] the Arrow JS module (default: the page's, else the vendored one, loaded on the first Arrow page)
 * @param {{post: function(Object), listen: function(function): function}} [o.bridge] the in-process bridge (PROTOCOL 12) instead of fetch
 * @param {Object} [o.filter] (live) a filter tree for the change stream: only the matching rows (needs changes.filter)
 * @param {number} [o.everyMs] (live) conflate the change stream to at most one message per everyMs (PROTOCOL 8.4)
 * @param {{keys: Array, top: boolean}} [o.window] (live) a windowed stream: only the patches of the keys the page shows (needs changes.window)
 * @param {{subscribe: function(string, function, Object): *, on: function(string, function): *}} [o.events] a drishti-events hub (duck-typed, nothing imported): the changes follow on the topic rdp.<table> with the hub's resume; wins over `subscribe`, the bridge and the minimal SSE
 * @param {function} [o.subscribe] a host's own change stream: (table, after, onFrame, onError, {filter, everyMs, window}) => stop
 * @returns {Object} a DataSource with schema(), baseDocument(), notices(), historical(), restrictedColumns(), setAsOf(v), write(change),
 *   subscribe(fn) and the capabilities the table declares
 */
export function rdpSource(o) {
  if (!o || !(o.base || o.bridge) || !o.table) { throw new Error('rdpSource needs a base address (or a bridge) and a table'); }
  const base = o.bridge ? '' : allowedBase(o), f = fetcher(o.fetch), table = encodeURIComponent(o.table);
  const bridge = o.bridge ? new RdpBridge(o.bridge) : null, form = o.form || 'auto';
  const past = (v) => typeof v === 'string' && v !== '';             // PROTOCOL 6.4: text is a time or a position; an object a version
  let subId = null;                    // the windowed stream's subscription (its subd frame)
  let asOf = o.asOf || null, schemaP = null, baseP = null, notices = [], historical = false, version = null;
  const cursors = new Map();            // a table without offset: the cursor that starts each offset, per query
  const state = { cursorKey: '' };
  const send = (method, path, body, ok) => bridge ? (path === '' ? Promise.resolve(null) : bridge.request(method, path, body)) : f(base + path, { method: method, credentials: 'same-origin',
    headers: Object.assign({ Accept: 'application/json' }, body !== undefined ? { 'Content-Type': 'application/json' } : {}, o.headers), body: body === undefined ? undefined : JSON.stringify(body) })
    .then((r) => r.text().then((t) => {
      let doc = null;
      try { doc = t ? JSON.parse(t) : null; } catch (e) { doc = { error: { message: t.slice(0, 200) } }; }
      if (r.status !== 200 && !(ok && ok.includes(r.status))) { throw new RdpError(r.status, doc && doc.error); }
      return doc;
    }));
  // PROTOCOL 4: GET {base}/tables/{name}/rows is the one read every host offers; it carries limit, cursor, offset and asOf (text). A read with
  // anything else (a filter, a sort, a group, columns, params, a sample ...) is the query document; over the bridge a read is always a query.
  const PLAIN = ['limit', 'cursor', 'offset', 'asOf'];
  const rowsPath = (query) => {
    if (bridge || !query || Object.keys(query).some((k) => query[k] !== undefined && PLAIN.indexOf(k) < 0) || (query.asOf !== undefined && typeof query.asOf !== 'string')) { return null; }
    const qs = PLAIN.filter((k) => query[k] !== undefined && query[k] !== null).map((k) => k + '=' + encodeURIComponent(String(query[k]))).join('&');
    return '/tables/' + table + '/rows' + (qs ? '?' + qs : '');
  };
  const rowsOf = (query) => {
    const get = rowsPath(query), path = '/tables/' + table + '/query';
    const one = () => send(get ? 'GET' : 'POST', get || path, get ? undefined : query);
    if (form === 'json') { return one(); }
    const ask = (accept) => (get ? f(base + get, { method: 'GET', credentials: 'same-origin', headers: Object.assign({ Accept: accept }, o.headers) })
      : f(base + path, { method: 'POST', credentials: 'same-origin', headers: Object.assign({ Accept: accept, 'Content-Type': 'application/json' }, o.headers), body: JSON.stringify(query) }));
    return self.schema().then((s) => {
      if (form !== 'ndjson') {
        if (!(s.can || []).includes('arrow')) { return one(); }
        const via = (bridge ? bridge.request('POST', path, query, 'arrow') : ask(ARROW).then((r) => (r.status === 200 ? r.arrayBuffer().then((b) => new Uint8Array(b)) : failed(r))))
          .then((bytes) => arrowLib(o.arrow).then((A) => rdpArrowPage(A, bytes)));
        return form === 'auto' ? via.catch(one) : via;
      }
      if (bridge) { return one(); }
      return ask('application/x-ndjson').then((r) => (r.status === 200 ? r.text().then(rdpNdjsonPage) : failed(r)));
    });
  };
  const failed = (r) => r.text().then((t) => { let doc = null; try { doc = t ? JSON.parse(t) : null; } catch (e) { doc = null; } throw new RdpError(r.status, (doc && doc.error) || null); });
  const self = {
    capabilities: { sort: false, filter: false, group: false, pivot: false, live: false },
    /** The host's base document; its maskReasons are registered so every component says why a value is restricted. */
    baseDocument() {
      // over the bridge the base document's facts come in the host's `welcome` (PROTOCOL 12), answered to the `hello`
      if (!baseP) { baseP = (bridge ? bridge.welcome(o.welcomeMs) : send('GET', '')).then((d) => { if (d && d.maskReasons) { registerMaskReasons(d.maskReasons); } return d; }); }
      return baseP;
    },
    /** The table's schema document (columns, key, can); the capabilities of the source follow it. */
    schema() {
      return schemaP || (schemaP = Promise.all([self.baseDocument().catch(() => null) /* silent: no base document means the table's own schema alone is used */, send('GET', '/tables/' + table)]).then((a) => {
        const s = a[1], can = s.can || [];
        self.capabilities = { sort: can.includes('sort'), filter: can.includes('filter'), group: can.includes('group'), pivot: false, live: !!o.live && can.includes('changes') && !past(asOf) };
        return s;
      }));
    },
    /** The notices of the last answer as the notice slot takes them: [{id, text, tone}] (the protocol's muted and ok are info and good). */
    notices() { return notices.slice(); },
    /** Whether the last answer read an earlier point (a historical answer is never followed and never written). */
    historical() { return historical; },
    /** The capabilities (can) of the table, once its schema was read. */
    can() { return schemaP ? schemaP.then((s) => (s.can || []).slice()) : self.schema().then(() => self.can()); },
    /** The version {epoch, seq} the last answer was a snapshot of. */
    version() { return version; },
    /** Reads as of a date, a timestamp or a host position (null: now). Held rows must be asked again by the caller. */
    setAsOf(v) { asOf = v || null; cursors.clear(); if (schemaP) { schemaP = null; return self.schema().then(() => undefined); } return Promise.resolve(); },
    /** The names of the columns this reader may not see (the schema's masked ones). */
    restrictedColumns() { return schemaP ? schemaP.then((s) => (s.columns || []).filter((c) => c.masked).map((c) => c.name)) : self.schema().then(() => self.restrictedColumns()); },
    /** One page of the query document as the host answers it (rows as objects, version, total, next, notices, historical). */
    page(query) {
      if (asOf && !(query && query.asOf)) { query = Object.assign({}, query, { asOf: asOf }); }
      const ask = query && query.asOf ? self.schema().then((s) => { asOfAllowed(s, query.asOf); return rowsOf(query); }) : rowsOf(query);
      return ask.then((p) => {
        notices = normalizeNotices(Array.isArray(p.notices) ? p.notices : []);     // the protocol's muted and ok are the slot's info and good
        historical = !!p.historical;
        if (p.version) { version = p.version; }
        if (o.onNotices) { o.onNotices(notices.slice()); }
        return { rows: rdpRows(p), version: p.version || null, total: typeof p.total === 'number' ? p.total : null, next: p.next || null, notices: notices.slice(), historical: historical, totals: p.totals || null,
          hidden: typeof p.hidden === 'number' ? p.hidden : null, more: p.more === true };
      });
    },
    /**
     * A sampled picture of an edges table (PROTOCOL 6.5): the edges `keep` matches, then the `top` heaviest by `by`; or, with `around`, the edges near a
     * node. A table that lacks `sample` (or `around`) is refused here, before the host is asked. `keep` and `filter` are a filter model or a tree.
     * Answers {rows, hidden, total, version}: hidden is the host's count of the matching edges it did not send (null: not said).
     * @param {{top: number, by: string, keep: Object, around: {node: string, hops: number, dir: string}, filter: Object}} spec top and by together, or around
     * @returns {Promise<{rows: Object[], hidden: ?number, total: ?number, version: ?Object}>}
     */
    sample(spec) {
      spec = spec || {};
      const wantSample = spec.top !== undefined || spec.by !== undefined, wantAround = !!spec.around, bad = (message) => Promise.reject(new RdpError(0, { code: 'rdp.query.invalid', message }));
      if (!wantSample && !wantAround) { return bad('A sample needs top and by, or around.'); }
      if (wantSample && !(spec.top >= 1 && spec.by)) { return bad('A sample is {top: from 1, by: a numeric column}.'); }
      return self.schema().then((s) => {
        const can = s.can || [], need = (op, why) => { if (!can.includes(op)) { throw new RdpError(0, { code: 'rdp.query.unsupported', message: tx('This table cannot be {why}.', { why }), operation: op }); } };
        if (wantSample) { need('sample', 'sampled'); }
        if (wantAround) { need('around', 'read around a node'); }
        const kinds = kindsOf(s), q = {}, filter = filterOf(spec.filter, kinds), fixed = o.query && o.query.filter;      // only the filter of the fixed query: sort, limit and columns are invalid with a sample
        if (filter || fixed) { q.filter = filter && fixed ? op('&&', fixed, filter) : filter || fixed; }
        if (wantSample) { q.sample = { top: spec.top, by: spec.by }; const keep = filterOf(spec.keep, kinds); if (keep) { q.sample.keep = keep; } }
        if (wantAround) { q.around = { node: String(spec.around.node) }; if (spec.around.hops !== undefined) { q.around.hops = spec.around.hops; } if (spec.around.dir) { q.around.dir = spec.around.dir; } }
        return self.page(q).then((p) => ({ rows: p.rows, hidden: p.hidden, total: p.total, version: p.version }));
      });
    },
    /**
     * A column's distinct values (PROTOCOL 6.6), ascending, null last. Needs `distinct` in the table's can; a restricted column is refused in words.
     * Answers {values: [{value, count?}], more}: more is true when values beyond the limit exist.
     * @param {string} column
     * @param {{limit: number, search: string, counts: boolean, filter: Object}} [opts]
     * @returns {Promise<{values: Array<{value: *, count: (number|undefined)}>, more: boolean}>}
     */
    distinct(column, opts) {
      opts = opts || {};
      return self.schema().then((s) => {
        if (!(s.can || []).includes('distinct')) { throw new RdpError(0, { code: 'rdp.query.unsupported', message: tx('This table cannot list distinct values.'), operation: 'distinct' }); }
        if ((s.columns || []).some((c) => c.name === column && c.masked)) {
          const message = 'Cannot list ' + column + ': the column is restricted for you.';
          if (o.onRefused) { o.onRefused(message); }
          throw new RdpError(403, { code: 'rdp.forbidden', message, column, operation: 'distinct' });
        }
        const q = { distinct: Object.assign({ col: column }, opts.limit !== undefined ? { limit: opts.limit } : null, opts.search ? { search: String(opts.search) } : null, opts.counts ? { counts: true } : null) };
        const filter = filterOf(opts.filter, kindsOf(s)), fixed = o.query && o.query.filter;
        if (filter || fixed) { q.filter = filter && fixed ? op('&&', fixed, filter) : filter || fixed; }
        return self.page(q).then((p) => ({ values: p.rows.map((r) => (opts.counts ? { value: r[column], count: r.count } : { value: r[column] })), more: p.more }));
      });
    },
    members(column, q = {}) {
      return self.schema().then((s) => self.distinct(column, { limit: q.limit, filter: toRdpFilter(Object.assign({}, q.filterModel, { [column]: null }), { quickFilter: q.quickFilter, quickColumns: textCols(s), kinds: kindsOf(s) }) }));
    },
    /** Every row the request matches: sort, filter and grouping pushed down; the answer {rows, rowCount, notices, historical}. */
    getRows(req) {
      req = rowRequest(req);
      return self.schema().then((s) => {
        const names = new Set((s.columns || []).map((c) => c.name)), can = s.can || [];
        const masked = new Set((s.columns || []).filter((c) => c.masked).map((c) => c.name));
        const refuse = (what, ids) => {
          const hit = ids.filter((id) => masked.has(id));
          if (!hit.length) { return; }
          const words = (what === 'sort' ? 'Cannot sort by ' : what === 'filter' ? 'Cannot filter on ' : 'Cannot group by ') + hit.join(', ') + ': the column is restricted for you.';
          if (o.onRefused) { o.onRefused(words); }
          throw new RdpError(403, { code: 'rdp.forbidden', message: words, column: hit[0], operation: what });
        };
        refuse('sort', req.sortModel.map((x) => x.colId));
        refuse('filter', Object.keys(req.filterModel).filter((k) => req.filterModel[k]));
        refuse('group', req.rowGroupCols);
        const need = (cap, why) => { if (!can.includes(cap)) { throw new RdpError(0, { code: 'rdp.query.unsupported', message: tx('This table cannot {why}.', { why }), operation: cap }); } };
        if (req.sortModel.length) { need('sort', 'sort'); }
        const kinds = kindsOf(s);
        const quickColumns = textCols(s);
        let filter = toRdpFilter(req.filterModel, { quickFilter: req.quickFilter, quickColumns: quickColumns, kinds: kinds });
        if (filter) { need('filter', 'filter'); }
        const q = Object.assign({}, o.query);
        const level = req.groupKeys.length;
        const grouped = req.rowGroupCols.length > level;
        if (req.rowGroupCols.length && level) {
          // PROTOCOL 7: `x == null` is written is-null (a null group's key)
          const eq = req.groupKeys.map((k, i) => (k === null || k === undefined ? op('is-null', col(req.rowGroupCols[i])) : op('==', col(req.rowGroupCols[i]), lit(k))));
          filter = filter ? op('&&', filter, ...eq) : all(eq);
        }
        if (filter) { q.filter = q.filter ? op('&&', q.filter, filter) : filter; }
        if (req.sortModel.length) { q.sort = toRdpSort(req.sortModel); }
        if (asOf) { asOfAllowed(s, asOf); q.asOf = asOf; }
        if (grouped) {
          need('group', 'group');
          const g = req.rowGroupCols[level];
          q.group = { by: [g], values: [{ name: 'childCount', agg: 'count' }].concat(req.valueCols.filter((v) => AGG[v.agg || v.aggFunc || 'sum']).map((v) => ({ name: v.colId, agg: AGG[v.agg || v.aggFunc || 'sum'], col: v.colId }))) };
          delete q.sort;
          if (req.sortModel.length) { q.sort = toRdpSort(req.sortModel.filter((x) => x.colId === g || req.valueCols.some((v) => v.colId === x.colId))); if (!q.sort.length) { delete q.sort; } }
          return self.page(q).then((p) => ({ rows: p.rows.slice(req.startRow, req.endRow), rowCount: p.rows.length, notices: p.notices, historical: p.historical }));
        }
        q.limit = Math.max(1, req.endRow - req.startRow);
        const key = JSON.stringify([q.filter, q.sort, q.asOf, q.columns]);
        if (can.includes('offset')) {
          q.offset = req.startRow;
          return self.page(q).then((p) => ({ rows: p.rows, rowCount: p.total !== null ? p.total : (p.next ? undefined : req.startRow + p.rows.length), notices: p.notices, historical: p.historical }));
        }
        // no offset: walk the cursors; the cursor that starts a window is kept for the next ask of the same query
        if (state.cursorKey !== key) { cursors.clear(); state.cursorKey = key; }
        let from = 0;
        cursors.forEach((c, at) => { if (at <= req.startRow && at >= from) { from = at; } });
        let restarted = false;
        const walk = (at, cursor) => {
          const doc = Object.assign({}, q, { limit: Math.max(q.limit, 1) });
          if (cursor) { doc.cursor = cursor; }
          return self.page(doc).then((p) => {
            const next = at + p.rows.length;
            if (p.next) { cursors.set(next, p.next); }
            if (next <= req.startRow && p.next) { return walk(next, p.next); }
            const rows = p.rows.slice(Math.max(0, req.startRow - at));
            return { rows: rows, rowCount: p.total !== null ? p.total : (p.next ? undefined : next), notices: p.notices, historical: p.historical };
          }, (e) => {
            // PROTOCOL 6.2: an expired cursor (or one of another query) is rdp.cursor.invalid, 410; the reader starts again from the first page
            if (!cursor || restarted || !(e && e.code === 'rdp.cursor.invalid')) { throw e; }
            restarted = true; cursors.clear();
            return walk(0, null);
          });
        };
        return walk(from, from ? cursors.get(from) : null);
      });
    },
    /**
     * Follows the table's keyed patches after the version of the last answer. fn receives {type: 'patch', reset?, add, update, remove,
     * total?, top?, version} in order of seq (PROTOCOL 8.1 and 16: reset replaces every row held; top lists the keys to insert first),
     * {type: 'resync', reason, expired?} on a gap, another epoch, a seq jump or a stream that cannot replay (the caller reads the rows
     * again; expired: the host took the table away, reading again answers rdp.table.unknown), and {type: 'error', error}. A historical read
     * is not followed; a filter or a window the table does not declare (changes.filter, changes.window) is refused. Returns the function that stops.
     */
    subscribe(fn) {
      if (past(asOf) || historical) { fn({ type: 'error', error: new RdpError(422, { code: 'rdp.asof.live', message: tx('A historical read has no live changes.') }) }); return () => {}; }
      let stopped = false, last = null, stopHook = () => {};
      self.schema().then((s) => {
        if (stopped) { return; }
        const can = s.can || [];
        const lacks = !can.includes('changes') ? ['changes', 'This table has no live changes.']
          : o.filter && !can.includes('changes.filter') ? ['changes.filter', 'This table cannot filter its changes.']        // PROTOCOL 8.2
            : o.window && !can.includes('changes.window') ? ['changes.window', 'This table cannot follow a window of its rows.'] : null;   // 16
        // conflation (everyMs) has no can value: a reader MAY ask for it (PROTOCOL 8.4)
        if (lacks) { fn({ type: 'error', error: new RdpError(0, { code: 'rdp.query.unsupported', message: lacks[1], operation: lacks[0] }) }); return; }
        last = version || s.version || { epoch: '', seq: 0 };
        const resync = (reason, expired) => { if (!stopped) { stopped = true; stopHook(); fn(Object.assign({ type: 'resync', reason: reason }, expired ? { expired: true } : {})); } };
        const handle = (fr) => {
          if (fr.t === 'fidelity') {                                   // the host sends the latest change per row, not every change: a notice, until it is full again
            const reduced = fr.mode !== 'full';
            notices = notices.filter((n) => n.id !== 'rdp.fidelity').concat(reduced ? normalizeNotices([{ id: 'rdp.fidelity', text: tx('Reduced detail: the latest change of each row, not every change.'), tone: 'warn' }]) : []);
            if (o.onNotices) { o.onNotices(notices.slice()); }
            fn({ type: 'notice', notices: notices.slice(), fidelity: fr.mode });
            return;
          }
          if (fr.t === 'gap') { resync('gap', fr.expired === true); return; }
          if (fr.t !== 'msg') { return; }
          if (fr.epoch !== last.epoch) { resync('another epoch'); return; }
          if (fr.seq <= last.seq) { return; }
          if ((fr.first || fr.seq) !== last.seq + 1) { resync('missed changes'); return; }
          last = { epoch: fr.epoch, seq: fr.seq };
          const d = fr.data || {};
          const m = { type: 'patch', add: d.add || [], update: d.update || [], remove: d.remove || [], total: d.total, version: last };
          if (Array.isArray(d.reset)) { m.reset = d.reset; }                         // PROTOCOL 8.1: applied first, replaces every row
          if (Array.isArray(d.top)) { m.top = d.top; }                               // PROTOCOL 16: keys to insert first
          fn(m);
        };
        const opts = { fetch: f, base: base, headers: o.headers, table: o.table, after: last, filter: o.filter, everyMs: o.everyMs, window: o.window, bridge: bridge, subscribe: o.events ? rdpHubSubscribe(o.events) : o.subscribe,
          onFrame: (fr) => { if (fr.t === 'subd') { subId = fr.sub; return; } handle(fr); },
          onError: (e) => { if (!stopped) { fn({ type: 'error', error: e }); } },
          onEnd: () => { if (!stopped) { resync('the stream ended'); } } };
        const stopFollow = rdpFollow(opts);
        stopHook = () => { stopFollow(); };
      }, (e) => { if (!stopped) { fn({ type: 'error', error: e }); } });
      return () => { stopped = true; subId = null; stopHook(); };
    },
    /** Moves the window of a windowed stream (the keys the page shows now, whether it starts at the table's top); after the stream's `subd` frame. */
    setWindow(keys, top) {
      if (!subId) { return Promise.resolve(); }
      if (bridge) { return bridge.window(subId, keys, top); }
      return f(base + '/changes/' + encodeURIComponent(subId) + '/window', { method: 'POST', credentials: 'same-origin', headers: Object.assign({ Accept: 'application/json', 'Content-Type': 'application/json' }, o.headers), body: JSON.stringify({ keys: keys || [], top: !!top }) })
        .then((r) => (r.status === 200 || r.status === 204 ? undefined : failed(r)));
    },
    /**
     * A change to a live table: {key, basedOn, set, reason?, op?, id?} (an id is made). Resolves to {change, state, message, version?}
     * (applied, queued, held, refused); a refusal rejects with an RdpError (rdp.write.forbidden, .conflict, .invalid, .unsupported). A
     * historical read is never written to; a table whose can has no write is refused here (rdp.write.unsupported, PROTOCOL 16).
     */
    write(change) {
      if (past(asOf) || historical) { return Promise.reject(new RdpError(0, { code: 'rdp.write.forbidden', message: tx('A historical read cannot be changed.') })); }
      const body = Object.assign({ op: 'update' }, change || {});
      if (!body.id) { body.id = ulid(); }
      return self.schema().then((s) => {
        if (!(s.can || []).includes('write')) { throw new RdpError(0, { code: 'rdp.write.unsupported', message: tx('This table takes no changes.') }); }
        const token = typeof o.csrf === 'function' ? o.csrf() : o.csrf;
        const headers = Object.assign({}, o.headers, token ? { 'X-Rachana-CSRF': token } : {});
        if (bridge) { return bridge.write(o.table, body); }
        return f(base + '/tables/' + table + '/write', { method: 'POST', credentials: 'same-origin', headers: Object.assign({ Accept: 'application/json', 'Content-Type': 'application/json' }, headers), body: JSON.stringify(body) })
          .then((r) => r.text().then((t) => { let doc = null; try { doc = t ? JSON.parse(t) : null; } catch (e) { doc = null; } if (r.status !== 200) { throw new RdpError(r.status, doc && doc.error); } return doc; }));
      });
    }
  };
  return self;
}

/**
 * Whether a source is a Data Protocol source (it answers schema and notices).
 * @param {*} s
 * @returns {boolean}
 */
export function isRdpSource(s) { return !!s && typeof s.baseDocument === 'function' && typeof s.notices === 'function'; }

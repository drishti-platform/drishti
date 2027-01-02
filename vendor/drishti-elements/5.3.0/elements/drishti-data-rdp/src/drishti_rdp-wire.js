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
/* The wire of the Data Protocol client (protocol v1, PROTOCOL 5, 8, 12, 16): the row forms of a page (Arrow IPC, NDJSON), the in-process
   bridge, and the change stream (filtered, conflated, windowed). rdpSource (drishti_rdp.js) is the one client; Rachana's own transport
   (data_client.js) is retired onto this file, so there is one implementation of each of these. No parser, operator or formatter here:
   every meaning (plan, filter tree, binding) is the host's and the caller's. */
import { segment as coreSegment, tx } from '../../drishti-kernel/src/drishti_index.js';

/** A Data Protocol error: the code (rdp.*), the HTTP status and the host's error object. */
export class RdpError extends Error {
  /** @param {number} status the HTTP status (0: raised here) @param {Object} [error] the host's error object (code, message, ...) */
  constructor(status, error) {
    super((error && error.message) || ('the host answered ' + status));
    this.name = 'RdpError';
    this.status = status;
    this.code = (error && error.code) || 'rdp.internal';
    this.error = error || {};
  }
}

const pad2 = (n) => String(n).padStart(2, '0');
const MAX = 9007199254740992n;

/** One Arrow cell in its JSON form (PROTOCOL 3.1) by the field's rachana.type; the same rules as the JVM's ArrowRows. */
function arrowCell(A, field, x) {
  if (x === null || x === undefined) { return null; }
  const type = field.metadata.get('rachana.type');
  switch (field.typeId) {
    case A.Type.Int: { const b = BigInt(x); return (b > MAX || b < -MAX) ? b.toString() : Number(b); }
    case A.Type.Decimal: {
      const u = A.util.bigNumToBigInt(x), neg = u < 0n, digits = (neg ? -u : u).toString(), sc = field.type.scale;
      if (type === 'integer') { return (u > MAX || u < -MAX) ? u.toString() : Number(u); }
      if (sc <= 0) { return (neg ? '-' : '') + digits; }
      const d = digits.padStart(sc + 1, '0');
      return (neg ? '-' : '') + d.slice(0, d.length - sc) + '.' + d.slice(d.length - sc);
    }
    case A.Type.Date: return new Date(x).toISOString().slice(0, 10);
    case A.Type.Timestamp: return new Date(x).toISOString();
    case A.Type.Time: {
      const ms = Number(x), s = Math.floor(ms / 1000), f = ms % 1000;
      const t = pad2(Math.floor(s / 3600)) + ':' + pad2(Math.floor(s / 60) % 60) + ':' + pad2(s % 60);
      return f ? t + '.' + String(f).padStart(3, '0') : t;
    }
    case A.Type.Utf8: return type === 'list' || type === 'object' ? JSON.parse(x) : x;
    default: return typeof x === 'bigint' ? Number(x) : x;
  }
}

/**
 * An Arrow IPC stream (PROTOCOL 5.2) as the columnar-by-row JSON page the host would have answered (PROTOCOL 5.1), every protocol fact
 * of the schema metadata kept (page.json `arrowSchemaMetadata`): version {epoch, seq, at?}, historical, total, next, notices.
 * A masked cell is {$masked: true}, with its reason when the host gave one (PROTOCOL 3.2: the `<name>$masked` and `<name>$reason`
 * columns are read, never returned as data columns).
 * @param {Object} A the Apache Arrow JS module (vendored; drishti-data's arrowLib)
 * @param {Uint8Array} bytes
 * @returns {Object}
 */
export function rdpArrowPage(A, bytes) {
  const t = A.tableFromIPC(bytes), meta = t.schema.metadata, page = { table: meta.get('rachana.table') || '' };
  // PROTOCOL 2 / 6.4: version is {epoch, seq, at?}; `at` names the point of the host's history the answer read (a position to send back)
  if (meta.has('rachana.epoch') || meta.has('rachana.at')) {
    page.version = { epoch: meta.get('rachana.epoch') || '', seq: Number(meta.get('rachana.seq') || 0) };
    if (meta.has('rachana.at')) { page.version.at = meta.get('rachana.at'); }
  }
  // PROTOCOL 3.2: field metadata rachana.masked = <name> marks the boolean mask column, rachana.reason = <name> the reason column
  const side = (f) => f.metadata.has('rachana.masked') || f.metadata.has('rachana.reason');
  const fields = t.schema.fields.filter((f) => !side(f));
  const by = (k) => new Map(t.schema.fields.filter((f) => f.metadata.has(k)).map((f) => [f.metadata.get(k), t.getChild(f.name)]));
  const masks = by('rachana.masked'), reasons = by('rachana.reason');
  const vecs = fields.map((f) => t.getChild(f.name));
  const masked = (name, i) => {
    const r = reasons.get(name), why = r ? r.get(i) : null;      // the reason where the cell is masked with one, null elsewhere
    return why !== null && why !== undefined && why !== '' ? { $masked: true, reason: String(why) } : { $masked: true };
  };
  page.columns = fields.map((f) => f.name);
  page.values = [];
  for (let i = 0; i < t.numRows; i++) {
    page.values.push(fields.map((f, c) => { const m = masks.get(f.name); return m && m.get(i) === true ? masked(f.name, i) : arrowCell(A, f, vecs[c].get(i)); }));
  }
  if (meta.has('rachana.total')) { page.total = Number(meta.get('rachana.total')); }
  if (meta.has('rachana.next')) { page.next = meta.get('rachana.next'); }
  if (meta.get('rachana.historical') === 'true') { page.historical = true; }     // page.json: the const "true", present only when historical
  if (meta.has('rachana.notices')) {                                              // JSON text of the list (PROTOCOL 5.2, 11)
    try { const n = JSON.parse(meta.get('rachana.notices')); if (Array.isArray(n)) { page.notices = n; } } catch (e) { /* not a list: no notices */ }
  }
  if (meta.has('rachana.hidden')) { page.hidden = Number(meta.get('rachana.hidden')); }       // PROTOCOL 6.5: the host's count of the edges it did not send
  if (meta.get('rachana.more') === 'true') { page.more = true; }                              // 6.6: distinct values beyond the limit exist
  if (meta.has('rachana.totals')) { page.totals = JSON.parse(meta.get('rachana.totals')); }
  if (meta.has('rachana.schema')) { page.schema = JSON.parse(meta.get('rachana.schema')); }
  return page;
}

/**
 * NDJSON text (PROTOCOL 5.3: a header object, then one array of cells per line) as the columnar-by-row JSON page.
 * @param {string} text
 * @returns {Object}
 */
export function rdpNdjsonPage(text) {
  const lines = text.split('\n').filter((l) => l.trim());
  const head = lines.length ? JSON.parse(lines[0]) : {}, page = {};
  Object.keys(head).forEach((k) => { page[k] = head[k]; if (k === 'columns') { page.values = []; } });
  if (!page.values) { page.values = []; }
  lines.slice(1).forEach((l) => { page.values.push(JSON.parse(l)); });
  return page;
}

/** Base64 (a bridge res.arrow buffer in JSON) as bytes; a platform's transferable buffer is used as it is. */
function bytesOf(buffer) {
  if (typeof buffer !== 'string') { return buffer instanceof Uint8Array ? buffer : new Uint8Array(buffer); }
  if (typeof atob === 'function') { const b = atob(buffer), u = new Uint8Array(b.length); for (let i = 0; i < b.length; i++) { u[i] = b.charCodeAt(i); } return u; }
  return new Uint8Array(Buffer.from(buffer, 'base64'));
}

let bridges = 0;                       // request ids are unique per view (PROTOCOL 12), also with two sources on one channel

/**
 * The view's end of the in-process bridge (PROTOCOL 12; a desktop host's web view channel): `hello` first, the host's `welcome` kept
 * (its maskReasons, can and limits: the bridge's base document); requests as bridge messages, each answered once by `res` (or
 * `res.arrow`); subscriptions as `sub` / `unsub`, the host's `msg` frames routed by their `sub` id; `ping` answered by `pong`. Only
 * messages from the given channel are read; a message type not known here is ignored (PROTOCOL 14).
 */
export class RdpBridge {
  /** @param {{post: function(Object), listen: function(function): function}} ch */
  constructor(ch) {
    this.ch = ch; this.n = 0; this.tag = 'v' + (++bridges) + '.'; this.waiting = new Map(); this.subs = new Map();
    this.hello = null; this.welcomeWaiters = [];
    this.stop = ch.listen((m) => this.receive(typeof m === 'string' ? JSON.parse(m) : m));
    ch.post({ rdp: 1, t: 'hello', client: 'drishti-elements', v: 1 });
  }

  /**
   * The host's `welcome` (PROTOCOL 12: {v, can?, limits?, maskReasons?}), or null when none came within ms.
   * @param {number} [ms] how long to wait for it (default 2000)
   * @returns {Promise<?Object>}
   */
  welcome(ms) {
    if (this.hello) { return Promise.resolve(this.hello); }
    return new Promise((ok) => {
      const timer = setTimeout(() => { this.welcomeWaiters = this.welcomeWaiters.filter((w) => w !== done); ok(null); }, typeof ms === 'number' ? ms : 2000);
      const done = (w) => { clearTimeout(timer); ok(w); };
      this.welcomeWaiters.push(done);
    });
  }

  /** @private one message of the host */
  receive(m) {
    if (!m || m.rdp !== 1) { return; }
    if (m.t === 'welcome') {
      // the base document's facts over the bridge (PROTOCOL 12 welcome; 3.2 maskReasons)
      this.hello = { protocol: 'rdp', v: m.v, can: m.can, limits: m.limits, maskReasons: m.maskReasons };
      const w = this.welcomeWaiters; this.welcomeWaiters = [];
      w.forEach((f) => f(this.hello));
    } else if (m.t === 'ping') {
      this.ch.post({ rdp: 1, t: 'pong', ts: m.ts });                 // PROTOCOL 12: liveness, `pong` returns the `ts`
    } else if (m.t === 'res' || m.t === 'res.arrow') {
      const w = this.waiting.get(m.re);
      if (!w) { return; }
      this.waiting.delete(m.re);
      if (m.error) { w.fail(new RdpError(0, m.error)); } else { w.ok(m.t === 'res.arrow' ? bytesOf(m.buffer) : m.body); }
    } else if ((m.t === 'msg' || m.t === 'gap') && this.subs.has(m.sub)) { this.subs.get(m.sub)(m); }   // gap: not in bridge.json; read if a host sends it
  }

  /** @private a request message made from its id */
  send(message) {
    const id = this.tag + (++this.n);
    return new Promise((ok, fail) => { this.waiting.set(id, { ok: ok, fail: fail }); this.ch.post(Object.assign({ rdp: 1, id: id }, message(id))); });
  }

  /**
   * An HTTP-shaped request as its bridge message (tables, a table's schema, its query).
   * @param {string} method the HTTP method it stands for
   * @param {string} path /tables, /tables/{name} or /tables/{name}/query
   * @param {Object} [body] the query document
   * @param {string} [accept] 'arrow' for an Arrow answer
   * @returns {Promise<*>} the body of the answer (Arrow: its bytes)
   */
  request(method, path, body, accept) {
    const m = /^\/tables(?:\/([^/]+)(?:\/(rows|query))?)?$/.exec(path);
    if (!m) { return Promise.reject(new RdpError(0, { code: 'rdp.query.invalid', message: tx('no bridge request for {path}', { path }) })); }
    const table = m[1] ? decodeURIComponent(m[1]) : undefined, t = !m[1] ? 'tables' : m[2] || 'schema';
    return this.send(() => ({ t: t, table: table, body: body, accept: accept }));
  }

  /**
   * Follows a table: frames as the HTTP stream gives them (msg, gap; a `subd` first when windowed).
   * @param {string} table the table
   * @param {{epoch: string, seq: number}} after the position to follow from
   * @param {?Object} filter a filter tree or null
   * @param {number} everyMs conflation (0: none)
   * @param {function(Object): void} onFrame each frame
   * @param {function(Error): void} onError a failure
   * @param {{keys: Array, top: boolean}} [window] a windowed stream
   * @returns {function(): void} stops
   */
  subscribe(table, after, filter, everyMs, onFrame, onError, window) {
    let id = null, live = true;
    this.send((rid) => {
      id = rid;
      this.subs.set(rid, (msg) => onFrame(msg.t === 'gap' ? { t: 'gap', epoch: msg.epoch, seq: msg.seq, recoverable: false, expired: msg.expired === true } : { t: 'msg', epoch: msg.epoch, seq: msg.seq, first: msg.first, data: msg.data }));
      return { t: 'sub', table: table, after: after, filter: filter || undefined, conflate: everyMs ? { everyMs: everyMs } : undefined, window: window };
    }).then((body) => {
      if (!live) { return; }
      if (body && body.recovered === false) { onFrame({ t: 'gap', recoverable: false }); } else if (window) { onFrame({ t: 'subd', sub: id, table: table }); }
    }, (e) => { if (onError) { onError(e); } });
    return () => { live = false; if (id) { this.subs.delete(id); this.ch.post({ rdp: 1, t: 'unsub', id: id }); } };
  }

  /**
   * A write (PROTOCOL 12 `write`, 16): answered by res whose body is {change, state, message, version?}.
   * @param {string} table the table
   * @param {Object} change the change
   * @returns {Promise<Object>} the answer
   */
  write(table, change) { return this.send(() => ({ t: 'write', table: table, body: change })); }

  /**
   * A windowed subscription's window changed (PROTOCOL 16 `win`).
   * @param {string} sub the subscription (its subd frame)
   * @param {Array} keys the keys the page shows
   * @param {boolean} top whether it starts at the table's top
   * @returns {Promise<void>}
   */
  window(sub, keys, top) { return this.send(() => ({ t: 'win', sub: sub, keys: keys || [], top: !!top })).then(() => undefined); }
}

/**
 * The frames of an SSE body as they arrive: events end at a blank line, lines end at CR LF, LF or CR (the SSE grammar), `data:` lines
 * joined; each event's data parsed as JSON. A CR LF split between two chunks is one line end.
 * @param {function(Object): void} onFrame each parsed frame
 * @returns {{push: function(string): void}}
 */
export function sseFrames(onFrame) {
  let buf = '', cr = false;
  return {
    push(text) {
      if (cr && text.charAt(0) === '\n') { text = text.slice(1); }      // the LF of a CR LF split between two chunks
      if (text) { cr = text.endsWith('\r'); }
      buf += text.replace(/\r\n?/g, '\n');
      let i;
      while ((i = buf.indexOf('\n\n')) >= 0) {
        const ev = buf.slice(0, i); buf = buf.slice(i + 2);
        const data = ev.split('\n').filter((l) => l.startsWith('data:')).map((l) => l.slice(l.charAt(5) === ' ' ? 6 : 5)).join('\n');
        if (data) { onFrame(JSON.parse(data)); }
      }
    }
  };
}

/**
 * A drishti-events hub (anything with subscribe(topic, fn, options) and on(topic, fn); nothing is imported) as the `subscribe` hook of rdpFollow:
 * the table on the topic rdp.<table> (PROTOCOL 8.2), each message a frame of the one handler of rdpSource, a resync of the hub for the topic a gap,
 * a change of fidelity a fidelity frame; the hub's own resume is asked for.
 * @param {{subscribe: function(string, function, Object): *, on: ?function(string, function): *}} hub
 * @returns {function(string, Object, function, function, Object): function(): void} the hook
 */
export function rdpHubSubscribe(hub) {
  return (table, after, onFrame, onError, opts) => {
    opts = opts || {};
    const topic = 'rdp.' + String(table).split('.').map((p) => coreSegment(p)).join('.'), so = { from: 'resume', onGap: 'resync' }, offs = [];
    if (opts.filter) { so.meta = { filter: opts.filter }; }
    if (opts.everyMs) { so.conflate = { everyMs: opts.everyMs }; }
    let sub = null;
    try {
      sub = hub.subscribe(topic, (m) => { const meta = m.meta || {}; onFrame({ t: 'msg', epoch: m.epoch !== undefined ? m.epoch : meta.epoch !== undefined ? meta.epoch : after.epoch, seq: m.seq, first: m.first !== undefined ? m.first : meta.first, data: m.data }); }, so);
    } catch (e) { onError(e); return () => {}; }
    if (hub.on) {
      offs.push(hub.on('$events.resync', (m) => { const d = m.data || {}; if (!Array.isArray(d.streams) || d.streams.indexOf(topic) >= 0) { onFrame({ t: 'gap', expired: d.reason === 'expired' }); } }));
      offs.push(hub.on('$events.fidelity', (m) => { const d = m.data || {}; if (d.pattern === topic) { onFrame({ t: 'fidelity', mode: d.mode }); } }));
    }
    return () => { offs.forEach((f) => f()); if (sub.off) { sub.off(); } else if (typeof sub === 'function') { sub(); } };
  };
}

/**
 * The change stream of a table after a position, the frames (`msg`, `gap`, and `subd` of a windowed stream) parsed, in the minimal
 * SSE form (PROTOCOL 8.2) read with fetch, through a host's own subscription, or over the bridge. The plain stream is
 * `GET {base}/changes?table=&after=<epoch>:<seq>` (the form every host with `changes` offers); a filtered (only the matching rows),
 * conflated (at most one message per everyMs, 8.4) or windowed ({keys, top}: only the patches of the keys the page shows, 16) stream
 * is `POST {base}/changes` with those in the body. Which of them the table declares is the caller's check (rdpSource).
 * @param {Object} o {fetch, base, headers, table, after: {epoch, seq}, filter, everyMs, window, bridge, subscribe, onFrame, onError, onEnd}
 * @returns {function(): void} stops
 */
export function rdpFollow(o) {
  const win = o.window ? { keys: o.window.keys || [], top: !!o.window.top } : undefined;
  if (o.subscribe) { return o.subscribe(o.table, o.after, o.onFrame, o.onError, { filter: o.filter || null, everyMs: o.everyMs || 0, window: win }); }
  if (o.bridge) { return o.bridge.subscribe(o.table, o.after, o.filter || null, o.everyMs || 0, o.onFrame, o.onError, win); }
  const ctl = typeof AbortController !== 'undefined' ? new AbortController() : null;
  const after = o.after.epoch + ':' + o.after.seq, post = !!(o.filter || o.everyMs || win);
  const init = post
    ? { method: 'POST', headers: Object.assign({ Accept: 'text/event-stream', 'Content-Type': 'application/json' }, o.headers),
      body: JSON.stringify({ table: o.table, after: after, filter: o.filter || undefined, conflate: o.everyMs ? { everyMs: o.everyMs } : undefined, window: win }) }
    : { method: 'GET', headers: Object.assign({ Accept: 'text/event-stream' }, o.headers) };
  const url = post ? o.base + '/changes' : o.base + '/changes?table=' + encodeURIComponent(o.table) + '&after=' + encodeURIComponent(after);
  o.fetch(url, Object.assign(init, { credentials: 'same-origin', signal: ctl && ctl.signal })).then((r) => {
    if (r.status !== 200) { return r.text().then((t) => { let doc = null; try { doc = t ? JSON.parse(t) : null; } catch (e) { doc = null; } throw new RdpError(r.status, doc && doc.error); }); }
    const reader = r.body.getReader(), dec = new TextDecoder(), sse = sseFrames(o.onFrame);
    const pump = () => reader.read().then((x) => {
      if (x.done) { if (o.onEnd) { o.onEnd(); } return undefined; }
      sse.push(dec.decode(x.value, { stream: true }));
      return pump();
    });
    return pump();
  }).catch((e) => { if (!(ctl && ctl.signal.aborted) && o.onError) { o.onError(e); } });
  return () => { if (ctl) { ctl.abort(); } };
}

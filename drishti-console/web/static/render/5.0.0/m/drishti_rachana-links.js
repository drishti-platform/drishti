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
/* Vendored verbatim from Drishti Rachana (js/packages/rachana/src/links.js, the link resolver of <rachana-view>, PROTOCOL 4.1): fillTemplate, underBase, checkMap, LinkMap.
   Not edited here (one resolver, never a third copy): a change is made in Rachana and this file is replaced from its tag. */
// Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
// Drishti Rachana. Proprietary: see the LICENSE file at the root of this repository.
//
// The link resolver of <rachana-view> (PROTOCOL 4.1; design genui-entity-links 4.2): turns a link of a view, {kind, id}, into the address
// where that record opens, from ONE source: the link map the data host publishes at `GET {base}/links`. No address, no address pattern and no
// default route is written anywhere in a Sutra, a ViewModel, the painter or an application; a host that moves a page changes its map.
//
// Rules: the map is fetched once per view and revalidated with If-None-Match (a 304 keeps the map held); the template has only {base}, {id}
// and {kind}; {id} and {kind} are percent-encoded as one path segment; an address is accepted only when it is http(s) and under the map's
// `base` once the browser's own normalisation has run (so an id of `..` cannot leave it); a kind that is not in the map has no address (the
// painter draws plain text: this module never guesses); `signIn` is handed on for a host that needs it and no token ever enters an address.
// A failed or missing map is an empty map: the view still draws, with its links as text.

const NAMES = new Set(['base', 'id', 'kind']);
const KIND = /^[A-Za-z0-9_.-]{1,64}$/;

/** A value as one path segment: encodeURIComponent, and the five characters it leaves bare too. */
export function segment(value) {
  return encodeURIComponent(String(value)).replace(/[!'()*]/g, (c) => '%' + c.charCodeAt(0).toString(16).toUpperCase());
}

/**
 * Fills a template of the link map.
 * @param {string} template an address with {base}, {id} and {kind} only
 * @param {{base: string, id: *, kind: string}} vars
 * @returns {?string} the address, or null when the template names anything else or a value is missing
 */
export function fillTemplate(template, vars) {
  if (typeof template !== 'string') return null;
  let bad = false;
  const out = template.replace(/\{([^{}]*)\}/g, (m, name) => {
    if (!NAMES.has(name) || vars[name] === undefined || vars[name] === null || vars[name] === '' || (name !== 'base' && /^\.{1,2}$/.test(String(vars[name])))) { bad = true; return ''; }     // a dot segment would be normalised away by the browser
    return name === 'base' ? String(vars.base) : segment(vars[name]);
  });
  return bad || /[{}]/.test(out) ? null : out;
}

/** Whether `address` is http(s) and lies under `base` (the same origin, the base's path as a prefix on a segment boundary), after normalisation. */
export function underBase(address, base) {
  let a, b;
  try { a = new URL(address); b = new URL(base); } catch (e) { return false; }
  if (!/^https?:$/.test(a.protocol) || a.origin !== b.origin) return false;
  const prefix = b.pathname.replace(/\/+$/, '');
  return prefix === '' || a.pathname === prefix || a.pathname.startsWith(prefix + '/');
}

/** A link map document as held: null for one that is not a map this reader understands (links: 1, an http(s) base, kinds). */
export function checkMap(doc) {
  if (!doc || typeof doc !== 'object' || doc.links !== 1 || typeof doc.version !== 'string' || !doc.kinds || typeof doc.kinds !== 'object') return null;
  if (typeof doc.base !== 'string' || !/^https?:\/\/[^\s?#]*[^\s?#/]$/.test(doc.base)) return null;
  const kinds = {};
  for (const k of Object.keys(doc.kinds)) {
    const e = doc.kinds[k];
    if (KIND.test(k) && e && typeof e.address === 'string' && e.address.startsWith('{base}')) kinds[k] = { address: e.address, title: typeof e.title === 'string' ? e.title : undefined };
  }
  return { version: doc.version, base: doc.base, kinds, signIn: doc.signIn && typeof doc.signIn === 'object' ? doc.signIn : null };
}

/** The address a map gives a link, or null. `link` is a LinkView ({kind, id}); `link.from` (the data entry it was read from) is reserved for several hosts and ignored. */
export function addressOf(map, link) {
  if (!map || !link || typeof link !== 'object') return null;
  if (link.from !== undefined) { /* reserved: boards that read several data hosts (design 4.4) pick that host's map here; today one board has one map */ }
  const entry = typeof link.kind === 'string' && Object.prototype.hasOwnProperty.call(map.kinds, link.kind) ? map.kinds[link.kind] : null;
  if (!entry || link.id === undefined || link.id === null || link.id === '') return null;
  const address = fillTemplate(entry.address, { base: map.base, id: link.id, kind: link.kind });
  return address && underBase(address, map.base) ? address : null;
}

/** One map of one data host: `load` fetches and revalidates it, `href(link)` answers synchronously from what is held. */
export class LinkMap {
  /**
   * @param {Object} [o]
   * @param {function} [o.fetch] the fetch of the page (default globalThis.fetch)
   * @param {Object} [o.headers] the headers the data client sends (an Authorization, a CSRF token)
   * @param {string} [o.credentials] default 'same-origin', as the data client's
   */
  constructor(o) {
    o = o || {};
    this.fetch = o.fetch || ((u, i) => globalThis.fetch(u, i));
    this.headers = o.headers || {};
    this.credentials = o.credentials || 'same-origin';
    this.url = null;
    this.etag = null;
    this.map = null;
    this.error = null;
    this.requests = 0;        // network requests made (a 304 counts): what the cache tests read
  }

  get version() { return this.map ? this.map.version : null; }

  get signIn() { return this.map ? this.map.signIn : null; }

  get kinds() { return this.map ? Object.keys(this.map.kinds) : []; }

  /**
   * Fetches `url` (or revalidates the one held) with If-None-Match; a 304 keeps the map, a 200 replaces it, anything else leaves an empty map.
   * Never throws: a host without a map, an unreachable one or a document that is not a map gives no links, and `error` says why.
   * @returns {Promise<{version: ?string, changed: boolean, error: ?string}>}
   */
  async load(url) {
    if (url && url !== this.url) { this.url = url; this.etag = null; this.map = null; }
    if (!this.url) { this.error = 'no link map address'; return { version: null, changed: false, error: this.error }; }
    const before = this.version;
    try {
      this.requests++;
      const r = await this.fetch(this.url, { method: 'GET', credentials: this.credentials,
        headers: Object.assign({ Accept: 'application/json' }, this.headers, this.etag ? { 'If-None-Match': this.etag } : {}) });
      if (r.status === 304 && this.map) {
        this.error = null;
      } else if (r.status === 200) {
        const map = checkMap(JSON.parse(await r.text()));
        if (!map) throw new Error('the document is not a link map');
        const tag = r.headers && r.headers.get ? r.headers.get('ETag') : null;
        this.map = map;
        this.etag = tag || '"' + map.version + '"';
        this.error = null;
      } else {
        this.map = null;
        this.etag = null;
        this.error = 'the link map answered ' + r.status;
      }
    } catch (e) {
      this.map = null;
      this.etag = null;
      this.error = String(e && e.message ? e.message : e);
    }
    return { version: this.version, changed: this.version !== before, error: this.error };
  }

  /** The address of a link (a LinkView), or null: the painter then draws plain text. */
  href(link) { return addressOf(this.map, link); }
}

/**
 * The map of the data host a client reads: the address comes from the base document the client already fetches (`links`), resolved against
 * the data base and refused unless it lies under it (the same origin the data client is allowed to call).
 * @param {RdpTables} client the view's Data Protocol client (rdp.js)
 * @param {LinkMap} map
 * @returns {Promise<{version: ?string, changed: boolean, error: ?string}>}
 */
export async function loadLinkMap(client, map) {
  let doc = null;
  try { doc = await client.baseDocument(); } catch (e) { return { version: null, changed: false, error: String(e && e.message ? e.message : e) }; }
  if (!doc || typeof doc.links !== 'string') { map.map = null; map.etag = null; map.url = null; map.error = null; return { version: null, changed: false, error: null }; }
  let url;
  try {
    const base = new URL(String(client.o.base)), u = new URL(doc.links, base);
    const allowed = [base.origin].concat((client.o.allow || []).map((a) => { try { return new URL(a).origin; } catch (e) { return a; } }));
    if (!/^https?:$/.test(u.protocol) || allowed.indexOf(u.origin) < 0) return { version: null, changed: false, error: 'the link map address is outside the data origins' };
    url = u.href;
  } catch (e) { return { version: null, changed: false, error: 'bad link map address' }; }
  return map.load(url);
}

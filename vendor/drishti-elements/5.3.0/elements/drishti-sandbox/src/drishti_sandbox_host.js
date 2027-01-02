/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha.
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
/* drishti-sandbox, the host library (contract 1.0, sections 2 and 5): DrishtiSandbox mounts one code panel of generated code in a
   sandboxed frame on another site, in a fixed box under a "Generated code" bar. Everything about the panel comes from the server (mount):
   the frame address, the declaration, the review state, the limits; never from the page, never from the frame. The host checks every
   message of the frame (source, opaque origin, rate, size, shape, declared state and events), forwards reads and requests to the server
   (which decides), draws the confirmation of a write in the page itself and runs no effect: a valid emit goes to the painter's one
   effect runner (opts.effects). Any refusal or stop removes the frame and draws the panel's alt with the code and the reason. */
import { h, buttonEl, trapFocus } from '../../drishti-kernel/src/drishti_index.js';

const CONTRACT = '1.0';
const MAJOR = CONTRACT.split('.')[0];
const API_BASE = '/api/genui/sandbox';
/** The most code panels one page holds (O13: the server's setting is 1 to 3; the host counts whatever the page says). */
const PANELS_PER_PAGE = 3;
const STATUS_TTL_MS = 60000;
const DEFAULT_LIMITS = Object.freeze({ startMs: 3000, beatMs: 2000, messageBytes: 1048576, messagesPerSecond: 50, floodDrops: 100,
  oversizeStop: 3, minHeight: 60, maxHeight: 480, gestureMs: 5000, approveDelayMs: 600 });
const WORDS = Object.freeze({
  badge: 'Generated code', reviewed: 'reviewed', notReviewed: 'not reviewed', may: 'What it may do', stop: 'Stop', stopped: 'Stopped',
  reads: 'Reads', asks: 'May ask to', why: 'Why custom code', none: 'nothing', unavailable: 'Generated code is not available here',
  confirmTitle: 'Confirm a change asked for by generated code', approve: 'Approve', cancel: 'Cancel',
});
const SBX = Object.freeze({
  'SBX-100': 'the code layer is off', 'SBX-101': 'no sandbox origin is set', 'SBX-102': 'the sandbox origin is invalid or not another origin',
  'SBX-103': 'this browser is not supported for generated code', 'SBX-105': 'this console origin is not listed for the sandbox',
  'SBX-107': 'the panel is not offered to you', 'SBX-108': 'too many code panels on the page', 'SBX-109': 'the server could not be asked',
  'SBX-200': 'stopped', 'SBX-201': 'the panel did not start in time', 'SBX-202': 'the panel stopped answering', 'SBX-203': 'the frame loaded a second time',
  'SBX-204': 'a frame tried to go where it may not', 'SBX-205': 'too many messages', 'SBX-206': 'messages too large', 'SBX-207': 'the frame stopped the code',
  'SBX-208': 'the frame speaks another contract',
});
const CODE = /^(BR|HOST|REN|SBX|FRAME)-[A-Z0-9]{3,8}$/;
const NAME = /^[a-z][a-z0-9-]{0,39}$/, STATE = /^[a-z][a-zA-Z0-9_-]{0,39}$/, ACTION = /^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*){1,5}$/;
const hasOwn = Object.prototype.hasOwnProperty;

const env = () => globalThis;
const live = new Set();           // the handles standing in this page (SBX-108 and SBX-204 count them)
let statusCache = null;           // { base, at, promise }
let dialogOpen = false;           // one confirmation in the page, whichever panel asked
let violationListening = false;

function isObj(x) { return x !== null && typeof x === 'object' && !Array.isArray(x); }
function isInt(x, lo, hi) { return typeof x === 'number' && Math.floor(x) === x && x >= lo && x <= hi; }
function onlyKeys(o, req, opt) {
  const ks = Object.keys(o);
  return req.every((k) => hasOwn.call(o, k)) && ks.every((k) => req.indexOf(k) >= 0 || (opt || []).indexOf(k) >= 0);
}
function majorOf(c) { return typeof c === 'string' ? c.split('.')[0] : ''; }
function codeOr(r, fallback) { return isObj(r) && CODE.test(String(r.code)) ? r.code : fallback; }
function errorOr(r) { return isObj(r) && typeof r.error === 'string' ? r.error : 'the server answered outside the contract'; }

/**
 * The size of a message as the contract measures it (section 5, H rule 2), stopping as soon as it passes the limit.
 * @param {*} v the message
 * @param {number} limit the size past which counting stops
 * @returns {number} the size in bytes (more than limit when it passed it)
 */
export function messageSize(v, limit) {
  let total = 0, seen = 0;
  const stack = [v];
  while (stack.length) {
    const x = stack.pop();
    if (++seen > 2000000) { return limit + 1; }
    if (typeof x === 'string') { total += x.length * 2; }
    else if (x && typeof x === 'object') {
      if (x instanceof ArrayBuffer || ArrayBuffer.isView(x)) { total += x.byteLength; }
      else { for (const k in x) { if (hasOwn.call(x, k)) { total += k.length * 2; stack.push(x[k]); } } }
    } else { total += 8; }
    if (total > limit) { return total; }
  }
  return total;
}

/**
 * Whether `v` is a value of the declared type (section 5: text, number, boolean, date, and for state list; null for an unset state).
 * @param {string} kind the declared type: 'text', 'number', 'boolean', 'date' or 'list'
 * @param {*} v the value
 * @param {boolean} [isState] whether the value is a state's (list and null allowed)
 * @returns {boolean}
 */
export function typed(kind, v, isState) {
  if (v === null) { return !!isState; }
  switch (kind) {
    case 'text': return typeof v === 'string' && v.length <= 2000;
    case 'number': return typeof v === 'number' && isFinite(v);
    case 'boolean': return typeof v === 'boolean';
    case 'date': return typeof v === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(v);
    case 'list': return !!isState && Array.isArray(v) && v.length <= 200 && v.every((x) => typeof x === 'string' && x.length <= 200);
    default: return false;
  }
}

/**
 * A frame message checked against frameToHost (messages-1); null when it is outside the hop.
 * @param {*} m the message as received
 * @returns {?Object} the message rebuilt field by field, or null
 */
export function checkFrameMessage(m) {
  if (!isObj(m) || typeof m.t !== 'string') { return null; }
  const id = (o) => isInt(o.id, 1, 2147483646);
  const stateVal = (v) => v === null || typeof v === 'boolean' || (typeof v === 'number' && isFinite(v)) || (typeof v === 'string' && v.length <= 2000)
    || (Array.isArray(v) && v.length <= 200 && v.every((x) => typeof x === 'string' && x.length <= 200));
  switch (m.t) {
    case 'hello': return onlyKeys(m, ['t', 'contract', 'mid', 'hash']) && /^1\.[0-9]+$/.test(String(m.contract)) && /^[A-Za-z0-9_-]{22}$/.test(String(m.mid))
      && (m.hash === 'match' || m.hash === 'unavailable') ? m : null;
    case 'beat': case 'ready': return onlyKeys(m, ['t']) ? m : null;
    case 'size': return onlyKeys(m, ['t', 'height']) && typeof m.height === 'number' && m.height >= 0 && m.height <= 100000 ? m : null;
    case 'fault': return onlyKeys(m, ['t', 'code', 'reason']) && /^REN-[0-9]{3}$/.test(String(m.code)) && typeof m.reason === 'string' && m.reason.length <= 120 ? m : null;
    case 'read': return onlyKeys(m, ['t', 'id', 'name', 'window']) && id(m) && NAME.test(String(m.name)) && isObj(m.window) && onlyKeys(m.window, ['start', 'size'])
      && isInt(m.window.start, 0, 100000000) && isInt(m.window.size, 1, 500) ? m : null;
    case 'state.get': return onlyKeys(m, ['t', 'id', 'name']) && id(m) && STATE.test(String(m.name)) ? m : null;
    case 'state.set': return onlyKeys(m, ['t', 'id', 'name', 'value']) && id(m) && STATE.test(String(m.name)) && stateVal(m.value) ? m : null;
    case 'emit': return onlyKeys(m, ['t', 'id', 'event', 'detail']) && id(m) && NAME.test(String(m.event)) && isObj(m.detail) && Object.keys(m.detail).length <= 12 ? m : null;
    case 'request': return onlyKeys(m, ['t', 'id', 'action', 'input', 'gesture']) && id(m) && typeof m.action === 'string' && m.action.length <= 80 && ACTION.test(m.action)
      && isObj(m.input) && Object.keys(m.input).length <= 40 && typeof m.gesture === 'boolean' ? m : null;
    default: return null;
  }
}

function ask(url, body) {
  const init = body === undefined ? { headers: { Accept: 'application/json' } }
    : { method: 'POST', headers: { 'Content-Type': 'application/json', Accept: 'application/json' }, body: JSON.stringify(body) };
  init.credentials = 'same-origin';
  return env().fetch(url, init).then((r) => r.json());
}

function status(base) {
  const t = Date.now();
  if (statusCache && statusCache.base === base && t - statusCache.at < STATUS_TTL_MS) { return statusCache.promise; }
  const promise = ask(base + '/status').then((s) => s, () => null);
  statusCache = { base: base, at: t, promise: promise };
  return promise;
}

function browserOf(nav) {
  const brands = nav && nav.userAgentData && Array.isArray(nav.userAgentData.brands) ? nav.userAgentData.brands : null;
  if (brands) {
    const c = brands.find((b) => b && b.brand === 'Chromium');
    if (c) { return { family: 'chromium', major: parseInt(c.version, 10) }; }
  }
  const m = /Firefox\/(\d+)/.exec(String(nav && nav.userAgent || ''));
  return m ? { family: 'firefox', major: parseInt(m[1], 10) } : null;
}

function refusal(code, reason) { return { ok: false, code: code, reason: reason || SBX[code] || code }; }
function originOf(u) { try { return new URL(u).origin; } catch (e) { return null; } }
function validOrigin(o, here) {
  const u = originOf(o);
  return !!u && u === o && u !== 'null' && u !== here && /^(https:\/\/|http:\/\/(127\.0\.0\.1|localhost|\[::1\])(:|$))/.test(u);
}

function check(base) {
  return status(base).then((s) => {
    if (!isObj(s) || typeof s.ok !== 'boolean') { return refusal('SBX-109'); }
    if (majorOf(s.contract) !== MAJOR) { return refusal('SBX-208'); }
    if (!s.ok) { return refusal(codeOr(s, 'SBX-100'), typeof s.reason === 'string' ? s.reason.slice(0, 200) : undefined); }
    const g = env(), here = g.location && g.location.origin;
    if (!validOrigin(s.origin, here)) { return refusal('SBX-102'); }
    const b = browserOf(g.navigator);
    const listed = b && Array.isArray(s.browsers) && s.browsers.some((x) => isObj(x) && x.family === b.family && isFinite(b.major) && b.major >= x.min);
    if (!listed) { return refusal('SBX-103'); }
    const frameProto = g.HTMLIFrameElement && g.HTMLIFrameElement.prototype;
    if (typeof g.Worker !== 'function' || typeof g.Blob !== 'function' || !g.URL || typeof g.URL.createObjectURL !== 'function' || !frameProto || !('sandbox' in frameProto)) {
      return refusal('SBX-103', 'a feature generated code needs is missing in this browser');
    }
    return { ok: true, origin: s.origin };
  }).catch(() => refusal('SBX-109'));
}

/**
 * Whether generated code can run here: the server's status (cached 60 s for the page), then this browser against the supported list.
 * Never rejects.
 * @param {{apiBase: string}} [opts]
 * @returns {Promise<({ok: true}|{ok: false, code: string, reason: string})>}
 */
function available(opts) {
  return check((opts && opts.apiBase) || API_BASE).then((a) => (a.ok ? { ok: true } : a));
}

function onViolation(ev) {
  if (ev && (ev.effectiveDirective === 'frame-src' || ev.violatedDirective === 'frame-src')) {
    Array.from(live).forEach((x) => x.stopWith('SBX-204'));          // the report names no frame: every code panel of the page stops
  }
}

function limitsOf(answer) {
  const out = {};
  Object.keys(DEFAULT_LIMITS).forEach((k) => {
    const v = answer && answer[k];
    out[k] = isInt(v, 1, 10000000) ? v : DEFAULT_LIMITS[k];
  });
  if (out.maxHeight < out.minHeight) { out.maxHeight = out.minHeight; }
  return Object.freeze(out);
}

/**
 * Mounts one code panel in `container`. Never rejects: a refusal is a handle whose status says why, with the panel's alt drawn.
 * @param {HTMLElement} container
 * @param {{app: string, version: string, page: string, panel: string, store: {get: function(string): *, set: function(string, *): void,
 *   subscribe: function(function(string, *): void): function(): void}, effects: function(string, Object): void,
 *   onStatus: (function(Object): void|undefined), apiBase: (string|undefined)}} opts
 * @returns {Promise<{status: Object, stop: function(string=): void, element: HTMLElement}>}
 */
function mount(container, opts) {
  const g = env(), doc = container.ownerDocument;
  const base = opts.apiBase || API_BASE;
  const names = { app: opts.app, version: opts.version, page: opts.page, panel: opts.panel };
  let snap = Object.freeze({ panel: String(opts.panel || ''), mid: null, ready: false, height: DEFAULT_LIMITS.minHeight, stopped: null, refused: Object.freeze([]), dropped: 0, oversize: 0 });
  const refusedList = [];
  let frame = null, info = null, lim = DEFAULT_LIMITS, helloSeen = false, timers = [], unsubscribe = null, loads = 0, releaseDialog = null;
  let bucket = DEFAULT_LIMITS.messagesPerSecond, bucketAt = Date.now(), drops = [], startedAt = Date.now(), lastBeat = 0;
  const box = h(doc, 'section', { cls: 'drishti-sbx', attrs: { 'aria-label': WORDS.badge } });
  container.appendChild(box);

  function setStatus(patch) {
    snap = Object.freeze(Object.assign({}, snap, patch, { refused: Object.freeze(refusedList.slice(-50)) }));
    if (typeof opts.onStatus === 'function') { try { opts.onStatus(snap); } catch (e) { /* the page's own error */ } }
  }
  function record(t, code, why) {
    refusedList.push(Object.freeze({ t: String(t || ''), code: code, why: String(why || '').slice(0, 200) }));
    if (refusedList.length > 50) { refusedList.shift(); }
    setStatus({});
  }
  function toFrame(m) { if (!snap.stopped && frame && frame.contentWindow) { frame.contentWindow.postMessage(m, '*'); } }   // an opaque origin has no other target
  function reply(id, value) { toFrame({ t: 'reply', id: id, ok: true, value: value }); }
  function refuse(m, code, why) {
    record(m && m.t, code, why);
    if (m && isInt(m.id, 1, 2147483646)) { toFrame({ t: 'reply', id: m.id, ok: false, code: code, error: String(why).slice(0, 200) }); }
  }

  const handle = {
    get status() { return snap; },
    get element() { return box; },
    stop(reason) { stopWith('SBX-200', reason); },
  };
  const entry = { stopWith: (code, reason) => stopWith(code, reason) };

  function stopWith(code, reason) {
    if (snap.stopped) { return; }
    live.delete(entry);
    timers.forEach((t) => g.clearInterval(t)); timers = [];
    g.removeEventListener('message', onMessage);
    if (unsubscribe) { try { unsubscribe(); } catch (e) { /* the store's own error */ } unsubscribe = null; }
    if (frame && frame.parentNode) { frame.parentNode.removeChild(frame); }        // removed, never hidden
    frame = null;
    const why = String(reason || SBX[code] || code).slice(0, 200);
    const alt = (info && info.panel && info.panel.alt) || WORDS.unavailable;
    const state = box.querySelector('.drishti-sbx-state');
    if (state) { state.textContent = WORDS.stopped; }
    const stopBtn = box.querySelector('.drishti-sbx-stop');
    if (stopBtn) { stopBtn.disabled = true; }
    box.appendChild(h(doc, 'div', { cls: 'drishti-sbx-alt', attrs: { role: 'note' } }, [
      h(doc, 'p', { cls: 'drishti-sbx-alt-text', text: alt }),
      h(doc, 'p', { cls: 'drishti-sbx-reason', text: code + ': ' + why }),
    ]));
    setStatus({ stopped: Object.freeze({ code: code, reason: why, at: new Date().toISOString() }), ready: false });
    if (releaseDialog) { releaseDialog(); }
  }

  function drawBar(panel, review) {
    const may = h(doc, 'div', { cls: 'drishti-sbx-may', attrs: { hidden: true } }, [
      h(doc, 'p', { text: WORDS.reads + ': ' + (panel.reads.length ? panel.reads.join(', ') : WORDS.none) }),
      h(doc, 'p', { text: WORDS.asks + ': ' + (panel.actions.length ? panel.actions.map((a) => a.label || a.name).join(', ') : WORDS.none) }),
      h(doc, 'p', { text: WORDS.why + ': ' + panel.why }),
    ]);
    const details = buttonEl(doc, { cls: 'drishti-sbx-details', text: WORDS.may, attrs: { 'aria-expanded': 'false' },
      on: { click: () => { may.hidden = !may.hidden; details.setAttribute('aria-expanded', String(!may.hidden)); } } });
    const stop = buttonEl(doc, { cls: 'drishti-sbx-stop', text: WORDS.stop, on: { click: () => stopWith('SBX-200', 'stopped by the person') } });
    box.appendChild(h(doc, 'div', { cls: 'drishti-sbx-bar' }, [
      h(doc, 'span', { cls: 'drishti-sbx-badge', text: WORDS.badge }),
      h(doc, 'span', { cls: 'drishti-sbx-state', text: review === 'approved' ? WORDS.reviewed : WORDS.notReviewed }),
      details, stop,
    ]));
    box.appendChild(may);
  }

  function clampHeight(x) { return Math.max(lim.minHeight, Math.min(lim.maxHeight, Math.round(x))); }
  function declaredIds() { return Object.keys(info.panel.state.in).concat(Object.keys(info.panel.state.out).filter((k) => !hasOwn.call(info.panel.state.in, k))); }
  function isDeclared(id) { return hasOwn.call(info.panel.state.in, id) || hasOwn.call(info.panel.state.out, id); }
  function current(id) { const v = opts.store.get(id); return v === undefined ? null : Array.isArray(v) ? v.slice() : v; }
  function pushState(id) { if (snap.ready && isDeclared(id)) { toFrame({ t: 'state', name: id, value: current(id) }); } }
  function bind() { const out = {}; declaredIds().forEach((k) => { out[k] = current(k); }); return out; }

  function confirm(m, c) {
    dialogOpen = true;
    const drawnAt = Date.now();
    let expiry = null, release = null, shade = null;
    function close() {
      if (expiry !== null) { g.clearTimeout(expiry); expiry = null; }
      if (shade && shade.parentNode) { shade.parentNode.removeChild(shade); }
      if (release) { release(); release = null; }
      dialogOpen = false; releaseDialog = null;
    }
    function decide(ev, decision) {
      if (!ev || ev.isTrusted !== true || (decision === 'approve' && Date.now() - drawnAt < lim.approveDelayMs)) {
        record('confirm', 'HOST-GESTURE', decision === 'approve' ? 'an Approve that is not a real, late-enough click' : 'not a real input');
        return;
      }
      close();
      ask(base + '/confirm', { token: c.token, decision: decision }).then((r) => {
        if (isObj(r) && r.ok === true && typeof r.done === 'boolean' && ['done', 'cancelled', 'pending-approval'].indexOf(r.status) >= 0) { reply(m.id, { done: r.done, status: r.status }); }
        else { refuse(m, codeOr(r, 'SBX-109'), errorOr(r)); }
      }, () => refuse(m, 'SBX-109', 'the server could not be asked'));
    }
    const cancel = buttonEl(doc, { cls: 'drishti-sbx-cancel', text: WORDS.cancel, on: { click: (ev) => decide(ev, 'cancel') } });
    const approve = buttonEl(doc, { cls: 'drishti-sbx-approve', text: WORDS.approve, on: { click: (ev) => decide(ev, 'approve') } });
    const dlg = h(doc, 'div', { cls: 'drishti-sbx-confirm', attrs: { role: 'dialog', 'aria-modal': 'true', 'aria-label': WORDS.confirmTitle },
      on: { keydown: (ev) => { if (ev.key === 'Escape') { decide(ev, 'cancel'); } } } }, [
      h(doc, 'p', { cls: 'drishti-sbx-confirm-title', text: WORDS.confirmTitle }),
      h(doc, 'p', { cls: 'drishti-sbx-confirm-label', text: String(c.label) }),
      h(doc, 'p', { cls: 'drishti-sbx-confirm-summary', text: String(c.summary) }),
      h(doc, 'div', { cls: 'drishti-sbx-confirm-buttons' }, [cancel, approve]),
    ]);
    shade = h(doc, 'div', { cls: 'drishti-sbx-shade' }, [dlg]);
    doc.body.appendChild(shade);
    release = trapFocus(dlg, { initial: cancel });
    releaseDialog = () => { close(); };
    const ttl = isInt(c.expires, 1, 3600) ? c.expires * 1000 : 60000;
    expiry = g.setTimeout(() => { close(); refuse(m, 'BR-410', 'the confirmation expired'); }, ttl);
  }

  function onMessage(ev) {
    if (snap.stopped || !frame || ev.source !== frame.contentWindow || ev.origin !== 'null') { return; }   // bound to THIS frame, opaque origin
    const t = Date.now();
    bucket = Math.min(lim.messagesPerSecond, bucket + (t - bucketAt) * lim.messagesPerSecond / 1000); bucketAt = t;
    if (bucket < 1) {
      drops.push(t);
      while (drops.length && t - drops[0] > 2000) { drops.shift(); }
      setStatus({ dropped: snap.dropped + 1 });
      if (drops.length >= lim.floodDrops) { stopWith('SBX-205'); }
      return;
    }
    bucket -= 1;
    const raw = ev.data;
    if (messageSize(raw, lim.messageBytes) > lim.messageBytes) {
      setStatus({ oversize: snap.oversize + 1 });
      record(isObj(raw) ? raw.t : '', 'HOST-413', 'message too large');
      if (snap.oversize >= lim.oversizeStop) { stopWith('SBX-206'); }
      return;
    }
    const m = checkFrameMessage(raw);
    if (!m) { refuse(isObj(raw) && isInt(raw.id, 1, 2147483646) ? { t: String(raw.t).slice(0, 20), id: raw.id } : null, 'HOST-400', 'not a bridge message'); return; }
    if (m.t === 'hello') {
      if (helloSeen) { stopWith('SBX-208', 'a second hello'); return; }
      helloSeen = true;
      if (majorOf(m.contract) !== MAJOR) { stopWith('SBX-208'); return; }
      if (m.mid !== info.mid) { stopWith('SBX-208', 'a hello for another mount'); return; }
      return;
    }
    if (m.t === 'fault') { stopWith('SBX-207', m.code + ': ' + m.reason); return; }
    if (!helloSeen) { refuse(m, 'HOST-400', 'a message before hello'); return; }
    const p = info.panel;
    switch (m.t) {
      case 'beat': lastBeat = t; return;
      case 'ready':
        if (snap.ready) { refuse(m, 'HOST-400', 'a second ready'); return; }
        lastBeat = t;
        setStatus({ ready: true });
        declaredIds().forEach(pushState);
        return;
      case 'size': {
        const ht = clampHeight(m.height);
        frame.style.setProperty('height', ht + 'px');
        setStatus({ height: ht });
        return;
      }
      case 'state.get':
        if (!isDeclared(m.name)) { refuse(m, 'HOST-403', 'state not declared: ' + m.name); return; }
        reply(m.id, current(m.name));
        return;
      case 'state.set':
        if (!hasOwn.call(p.state.out, m.name)) { refuse(m, 'HOST-403', 'state not declared as out: ' + m.name); return; }
        if (!typed(p.state.out[m.name], m.value, true)) { refuse(m, 'HOST-422', 'a value of the wrong type for ' + m.name); return; }
        opts.store.set(m.name, Array.isArray(m.value) ? m.value.slice() : m.value);
        reply(m.id, true);
        return;
      case 'emit': {
        const shape = hasOwn.call(p.emits, m.event) ? p.emits[m.event] : null;
        if (!shape) { refuse(m, 'HOST-403', 'event not declared: ' + m.event); return; }
        const want = Object.keys(shape), got = Object.keys(m.detail);
        const ok = want.length === got.length && got.every((k) => hasOwn.call(shape, k) && typed(shape[k], m.detail[k], false));
        if (!ok) { refuse(m, 'HOST-422', 'the detail does not match the event ' + m.event); return; }
        const detail = {};
        got.forEach((k) => { detail[k] = m.detail[k]; });
        try { opts.effects(m.event, Object.freeze(detail)); } catch (e) { /* the painter's own error: the emit was valid */ }
        reply(m.id, true);
        return;
      }
      case 'read':
        ask(base + '/bridge', Object.assign({}, names, { mid: info.mid, call: 'read', name: m.name, window: { start: m.window.start, size: m.window.size }, bind: bind() }))
          .then((r) => {
            if (isObj(r) && r.ok === true && Array.isArray(r.rows) && isInt(r.total, 0, Number.MAX_SAFE_INTEGER)) { reply(m.id, { rows: r.rows, total: r.total }); }
            else { refuse(m, codeOr(r, 'SBX-109'), errorOr(r)); }
          }, () => refuse(m, 'SBX-109', 'the server could not be asked'));
        return;
      case 'request':
        if (m.gesture !== true) { refuse(m, 'HOST-GESTURE', 'a request without a recent real input'); return; }
        if (dialogOpen) { refuse(m, 'HOST-409', 'a confirmation is already open'); return; }
        dialogOpen = true;                                   // held while the server is asked, so a second request cannot slip in
        ask(base + '/bridge', Object.assign({}, names, { mid: info.mid, call: 'request', action: m.action, input: m.input }))
          .then((r) => {
            dialogOpen = false;
            if (snap.stopped) { return; }
            const c = isObj(r) && r.ok === true && isObj(r.confirm) ? r.confirm : null;
            if (c && typeof c.token === 'string' && typeof c.summary === 'string' && typeof c.label === 'string') { confirm(m, c); }
            else { refuse(m, codeOr(r, 'SBX-109'), errorOr(r)); }
          }, () => { dialogOpen = false; refuse(m, 'SBX-109', 'the server could not be asked'); });
        return;
      default:
        refuse(m, 'HOST-400', 'not a bridge message');
    }
  }

  function start(a, r) {
    if (snap.stopped) { return; }
    if (!isObj(r)) { stopWith('SBX-109'); return; }
    if (r.ok !== true) { stopWith(codeOr(r, 'SBX-107'), typeof r.error === 'string' ? r.error : undefined); return; }
    if (majorOf(r.contract) !== MAJOR) { stopWith('SBX-208'); return; }
    const p = r.panel;
    const well = isObj(p) && typeof p.alt === 'string' && typeof p.why === 'string' && Array.isArray(p.reads) && isObj(p.state) && isObj(p.state.in)
      && isObj(p.state.out) && isObj(p.emits) && Array.isArray(p.actions) && typeof r.mid === 'string' && /^[A-Za-z0-9_-]{22}$/.test(r.mid);
    if (!well) { stopWith('SBX-109', 'the server answered outside the contract'); return; }
    info = r;
    // the frame address is the answer's and nothing else: on the origin the status named, never this page's
    let fu = null;
    try { fu = new URL(r.frame); } catch (e) { fu = null; }
    if (!fu || fu.origin !== a.origin || fu.origin === g.location.origin) { stopWith('SBX-102', 'the frame address is not on the sandbox origin'); return; }
    lim = limitsOf(r.limits);
    bucket = lim.messagesPerSecond;
    drawBar(p, r.review);
    const height = clampHeight(isInt(p.height, 0, 100000) ? p.height : lim.minHeight);
    frame = doc.createElement('iframe');
    frame.setAttribute('sandbox', 'allow-scripts');
    frame.setAttribute('credentialless', '');
    frame.setAttribute('referrerpolicy', 'no-referrer');
    frame.setAttribute('title', p.alt);
    frame.setAttribute('loading', 'eager');
    frame.className = 'drishti-sbx-frame';
    frame.style.setProperty('width', '100%');
    frame.style.setProperty('height', height + 'px');
    frame.addEventListener('load', () => { if (++loads > 1) { stopWith('SBX-203'); } });
    g.addEventListener('message', onMessage);
    if (!violationListening && doc.addEventListener) { doc.addEventListener('securitypolicyviolation', onViolation); violationListening = true; }
    unsubscribe = opts.store.subscribe((id) => { if (!snap.stopped) { pushState(id); } });
    startedAt = Date.now();
    timers.push(g.setInterval(() => {
      const t = Date.now();
      if (!snap.ready && t - startedAt > lim.startMs) { stopWith('SBX-201'); }
      else if (snap.ready && t - lastBeat > lim.beatMs) { stopWith('SBX-202'); }
    }, 250));
    frame.src = fu.href;
    box.appendChild(frame);
    setStatus({ mid: r.mid, height: height });
  }

  if (live.size >= PANELS_PER_PAGE) { stopWith('SBX-108'); return Promise.resolve(handle); }
  live.add(entry);
  return check(base)
    .then((a) => {
      if (snap.stopped) { return null; }
      if (!a.ok) { stopWith(a.code, a.reason); return null; }
      return ask(base + '/mount', names).then((r) => start(a, r), () => stopWith('SBX-109'));
    })
    .then(() => handle, () => { stopWith('SBX-109'); return handle; });
}

/** The host API of contract 1.0 (frozen). */
export const DrishtiSandbox = Object.freeze({ contract: CONTRACT, available: available, mount: mount });

/** For tests only: forget the cached status and the page's counts. */
export function resetForTests() { statusCache = null; dialogOpen = false; live.clear(); violationListening = false; }

if (typeof window !== 'undefined' && window && !window.DrishtiSandbox) {
  Object.defineProperty(window, 'DrishtiSandbox', { value: DrishtiSandbox, configurable: false, writable: false });
}

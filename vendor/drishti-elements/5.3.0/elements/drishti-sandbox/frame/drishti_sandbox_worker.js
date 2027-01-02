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
/* drishti-sandbox, the worker prelude (contract 1.0, section 3): the first part of every bundle, run first in the panel's dedicated
   worker. It is NOT trusted and is no boundary (a hostile bundle can ignore it): the boundary is the frame runtime's check, the frame's
   policy, the separate site and the server. It gives generated code one name, `drishti`: h() and render() (a diff that posts render-tree
   patches the frame accepts), measure, focus, size, ready, and the bridge calls (read, state, emit, request). It sends only messages of
   the contract's shapes, so a slip of the generated code is refused here, by a rejected promise, before the frame would end the worker.
   Layers: it claims the Trusted Types name first and removes the nested-worker and peer-connection names. */
(function (self) {
  'use strict';
  var CONTRACT = '1.0';
  var post = self.postMessage.bind(self);
  try { if (self.trustedTypes && self.trustedTypes.createPolicy) { self.trustedTypes.createPolicy('drishti-boot', {}); } } catch (e) { /* taken or absent: a layer only */ }
  ['Worker', 'SharedWorker', 'RTCPeerConnection', 'webkitRTCPeerConnection', 'RTCDataChannel'].forEach(function (k) {
    try { Object.defineProperty(self, k, { value: undefined, configurable: false, writable: false }); } catch (e) { /* a layer only */ }
  });

  var LIMITS = { opsPerPatch: 20000, patchBytes: 1048576, patchesPerSecond: 60, text: 2000 };
  var NAME = /^[a-z][a-z0-9-]{0,39}$/, STATE = /^[a-z][a-zA-Z0-9_-]{0,39}$/, ACTION = /^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*){1,5}$/;
  var MAX_ID = 2147483646;
  var seq = 0, waiting = new Map(), stateFns = [], handlers = new Map(), canvasFns = new Map(), refs = Object.create(null);
  var measures = new Map(), mreq = 0, nextId = 1, tree = null, pending = null, flushAsked = false, cause = null, patchSeq = 0;
  var sentTimes = [], focusNext = [], isReady = false;

  function refused(code, message) { var e = new Error(message); e.code = code; return Promise.reject(e); }
  function call(t, args) {
    if (seq >= MAX_ID) { return refused('REN-400', 'too many calls'); }
    var id = ++seq;
    return new Promise(function (resolve, reject) {
      waiting.set(id, { resolve: resolve, reject: reject });
      var m = { t: t, id: id };
      Object.keys(args).forEach(function (k) { m[k] = args[k]; });
      post(m);
    });
  }
  function newId() { if (nextId > MAX_ID) { throw new Error('the render tree used every id'); } return nextId++; }

  // ------------------------------------------------------------------------------------------------ the render tree
  function flat(c, out) {
    if (c === null || c === undefined || c === false || c === true) { return; }
    if (Array.isArray(c)) { c.forEach(function (x) { flat(x, out); }); return; }
    if (typeof c === 'object') { out.push(c); return; }
    var s = String(c);
    for (var i = 0; i < s.length || i === 0; i += LIMITS.text) { out.push(s.slice(i, i + LIMITS.text)); if (!s.length) { break; } }
  }
  function h(tag, props) {
    var kids = [];
    for (var i = 2; i < arguments.length; i++) { flat(arguments[i], kids); }
    var p = props || {};
    if (tag === 'canvas' && typeof p.onCanvas === 'function' && !p.alt) { var e = new Error('a canvas drawn by the worker needs alt'); e.code = 'REN-420'; throw e; }
    return { tag: String(tag), props: p, children: kids };
  }
  var SPECIAL = { style: 1, on: 1, key: 1, ref: 1, capture: 1, prevent: 1, onCanvas: 1 };
  function attrs(p) {
    var o = {};
    Object.keys(p).forEach(function (k) { if (!SPECIAL[k] && p[k] !== false && p[k] !== undefined && p[k] !== null) { o[k] = p[k]; } });
    return o;
  }
  function evKeys(p) { return p.on ? Object.keys(p.on).sort() : []; }
  function flags(p) { return (p.capture ? 1 : 0) | (p.prevent ? 2 : 0); }

  function mount(v, parent, before, ops) {
    var id = newId();
    if (typeof v === 'string') { ops.push(['t', id, v], ['i', parent, id, before || 0]); return { text: v, id: id }; }
    ops.push(['c', id, v.tag]);
    var a = attrs(v.props), s = v.props.style || {};
    Object.keys(a).forEach(function (k) { ops.push(['a', id, k, a[k]]); });
    Object.keys(s).forEach(function (k) { if (s[k] !== null && s[k] !== undefined) { ops.push(['s', id, k, s[k]]); } });
    var ev = evKeys(v.props);
    if (ev.length) { handlers.set(id, v.props.on); ops.push(['l', id, ev, flags(v.props)]); }
    if (v.props.ref) { refs[v.props.ref] = id; }
    ops.push(['i', parent, id, before || 0]);
    var kids = v.children.map(function (c) { return mount(c, id, 0, ops); });
    if (v.tag === 'canvas' && typeof v.props.onCanvas === 'function') { canvasFns.set(id, v.props.onCanvas); ops.push(['v', id]); }
    return { tag: v.tag, props: v.props, a: a, s: s, ev: ev.join(','), id: id, children: kids };
  }
  function forget(n) { handlers.delete(n.id); canvasFns.delete(n.id); (n.children || []).forEach(forget); }
  function update(o, v, parent, ops) {
    var oText = o.text !== undefined, vText = typeof v === 'string';
    if (oText && vText) { if (o.text !== v) { ops.push(['x', o.id, v]); } return { text: v, id: o.id }; }
    if (!oText && !vText && o.tag === 'canvas' && v.tag === 'canvas' && o.props.key === v.props.key) { return o; }   // the worker owns it
    if (oText !== vText || o.tag !== v.tag || o.props.key !== v.props.key) {
      var n = mount(v, parent, o.id, ops); ops.push(['r', o.id]); forget(o); return n;
    }
    var id = o.id, a = attrs(v.props), s = v.props.style || {};
    Object.keys(a).forEach(function (k) { if (o.a[k] !== a[k]) { ops.push(['a', id, k, a[k]]); } });
    Object.keys(o.a).forEach(function (k) { if (!(k in a)) { ops.push(['a', id, k, null]); } });
    Object.keys(s).forEach(function (k) { if (o.s[k] !== s[k]) { ops.push(['s', id, k, s[k] === undefined ? null : s[k]]); } });
    Object.keys(o.s).forEach(function (k) { if (!(k in s)) { ops.push(['s', id, k, null]); } });
    var ev = evKeys(v.props);
    if (ev.join(',') !== o.ev) { ops.push(['l', id, ev, flags(v.props)]); }
    if (ev.length) { handlers.set(id, v.props.on); } else { handlers.delete(id); }
    if (v.props.ref) { refs[v.props.ref] = id; }
    var kids = [], i;
    for (i = 0; i < v.children.length; i++) { kids.push(i < o.children.length ? update(o.children[i], v.children[i], id, ops) : mount(v.children[i], id, 0, ops)); }
    for (; i < o.children.length; i++) { ops.push(['r', o.children[i].id]); forget(o.children[i]); }
    return { tag: v.tag, props: v.props, a: a, s: s, ev: ev.join(','), id: id, children: kids };
  }
  function opBytes(op) { var n = 0; for (var i = 0; i < op.length; i++) { n += typeof op[i] === 'string' ? op[i].length * 2 + 2 : Array.isArray(op[i]) ? op[i].join('').length * 2 + 16 : 8; } return n; }
  function send(ops) {          // one patch, or several in order when one would pass the frame's limits
    var chunk = [], bytes = 64;
    ops.forEach(function (op) {
      var b = opBytes(op);
      if (chunk.length && (chunk.length >= LIMITS.opsPerPatch || bytes + b > LIMITS.patchBytes * 0.9)) { post({ t: 'patch', seq: ++patchSeq, cause: cause, ops: chunk }); chunk = []; bytes = 64; }
      chunk.push(op); bytes += b;
    });
    if (chunk.length) { post({ t: 'patch', seq: ++patchSeq, cause: cause, ops: chunk }); }
  }
  function flush() {
    flushAsked = false;
    if (!pending && !focusNext.length) { return; }
    var now = Date.now();
    while (sentTimes.length && now - sentTimes[0] > 1000) { sentTimes.shift(); }
    if (sentTimes.length >= LIMITS.patchesPerSecond - 5) { flushAsked = true; setTimeout(flush, 1000 - (now - sentTimes[0]) + 1); return; }   // under the frame's rate
    var ops = [];
    if (pending) { var v = pending; pending = null; tree = tree ? update(tree, v, 0, ops) : mount(v, 0, 0, ops); }
    focusNext.forEach(function (ref) { if (typeof refs[ref] === 'number') { ops.push(['f', refs[ref]]); } }); focusNext = [];   // refs of this render
    if (ops.length) { sentTimes.push(now); send(ops); }
  }
  function render(v) {
    if (!v || typeof v !== 'object' || typeof v.tag !== 'string') { throw new TypeError('render takes one element made by h()'); }
    pending = v; if (!flushAsked) { flushAsked = true; Promise.resolve().then(flush); }
  }

  self.addEventListener('message', function (ev) {
    var m = ev.data || {};
    if (m.t === 'reply' && waiting.has(m.id)) {
      var w = waiting.get(m.id); waiting.delete(m.id);
      if (m.ok) { w.resolve(m.value); } else { var e = new Error(m.error || 'refused'); e.code = m.code; w.reject(e); }
    } else if (m.t === 'state') {
      stateFns.forEach(function (fn) { try { fn(m.name, m.value); } catch (e) { /* the bundle's own error */ } });
    } else if (m.t === 'event') {
      var hs = handlers.get(m.id), fn = hs && hs[m.type];
      if (typeof fn === 'function') { cause = m.seq; try { fn(Object.freeze(m)); } finally { if (pending && sentTimes.length < LIMITS.patchesPerSecond - 5) { flush(); } cause = null; } }
    } else if (m.t === 'canvas') {
      var cf = canvasFns.get(m.id); if (cf) { cf(m.canvas); }
    } else if (m.t === 'measured' && measures.has(m.req)) {
      measures.get(m.req)(m.box); measures.delete(m.req);
    }
  });
  setInterval(function () { post({ t: 'beat' }); }, 500);

  var api = {
    contract: CONTRACT,
    h: h,
    render: render,
    measure: function (ref) {
      var id = refs[ref];
      if (typeof id !== 'number') { return Promise.resolve(null); }
      var r = ++mreq; return new Promise(function (res) { measures.set(r, res); post({ t: 'measure', req: r, id: id }); });
    },
    focus: function (ref) { if (typeof ref === 'string') { focusNext.push(ref); if (!flushAsked) { flushAsked = true; Promise.resolve().then(flush); } } },
    ready: function () { if (!isReady) { isReady = true; post({ t: 'ready' }); } },
    size: function (height) { var n = Number(height); if (isFinite(n) && n >= 0 && n <= 100000) { post({ t: 'size', height: n }); } },
    read: function (name, w) {
      w = w || {};
      var win = { start: w.start === undefined ? 0 : w.start, size: w.size === undefined ? 100 : w.size };
      if (typeof name !== 'string' || !NAME.test(name)) { return refused('REN-400', 'read: not a read name'); }
      if (!(Number.isInteger(win.start) && win.start >= 0 && win.start <= 100000000 && Number.isInteger(win.size) && win.size >= 1 && win.size <= 500)) { return refused('REN-400', 'read: start and size (1 to 500)'); }
      return call('read', { name: name, window: win });
    },
    state: Object.freeze({
      get: function (name) { return typeof name === 'string' && STATE.test(name) ? call('state.get', { name: name }) : refused('REN-400', 'state: not a state name'); },
      set: function (name, value) {
        var okValue = value === null || typeof value === 'boolean' || (typeof value === 'number' && isFinite(value)) || (typeof value === 'string' && value.length <= 2000)
          || (Array.isArray(value) && value.length <= 200 && value.every(function (x) { return typeof x === 'string' && x.length <= 200; }));
        if (typeof name !== 'string' || !STATE.test(name) || !okValue) { return refused('REN-400', 'state: name or value'); }
        return call('state.set', { name: name, value: Array.isArray(value) ? value.slice() : value });
      },
      onChange: function (fn) { if (typeof fn === 'function') { stateFns.push(fn); } },
    }),
    emit: function (event, detail) {
      var d = {}, keys = detail && typeof detail === 'object' ? Object.keys(detail) : [];
      if (typeof event !== 'string' || !NAME.test(event) || keys.length > 12) { return refused('REN-400', 'emit: event or detail'); }
      for (var i = 0; i < keys.length; i++) {
        var x = detail[keys[i]];
        if (!NAME.test(keys[i]) || !(typeof x === 'boolean' || (typeof x === 'number' && isFinite(x)) || (typeof x === 'string' && x.length <= 2000))) { return refused('REN-400', 'emit: detail field ' + keys[i]); }
        d[keys[i]] = x;
      }
      return call('emit', { event: event, detail: d });
    },
    request: function (action, input) {
      var data;
      try { data = JSON.parse(JSON.stringify(input === undefined ? {} : input)); } catch (e) { data = null; }
      if (typeof action !== 'string' || action.length > 80 || !ACTION.test(action) || !data || typeof data !== 'object' || Array.isArray(data) || Object.keys(data).length > 40) {
        return refused('REN-400', 'request: action or input');
      }
      return call('request', { action: action, input: data });
    },
  };
  Object.defineProperty(self, 'drishti', { value: Object.freeze(api), configurable: false, writable: false, enumerable: false });
})(self);

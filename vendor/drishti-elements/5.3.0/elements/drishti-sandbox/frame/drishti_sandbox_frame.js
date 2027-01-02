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
/* drishti-sandbox, the frame runtime (contract 1.0). The SECOND script on the sandbox frame's main thread, after the node builder
   (drishti_sandbox_nodes.js); both are pinned by their hashes in the frame document's policy, and their text never changes per panel (the
   vocabulary and the configuration are data blocks of the document).
   1. checks the worker text against its hash, says hello to the host, starts the worker from a blob (one-name policy, URL revoked);
   2. applies the worker's render-tree patches op by op against closed maps built from the vocabulary (own keys only, no prototype);
   3. forwards only trusted events the tree asked for, from inside the root; relays the bridge calls, rebuilt field by field;
   4. watches the worker (heartbeat, start, rates, sizes) and ends it with terminate() before it says why (fault). No restart.
   Generated code never runs here: it has no DOM. Every node is made by the one node builder (createNodeBuilder of
   drishti_sandbox_nodes.js), which the page's painter loads too, without this file. It starts only in a frame document. Under Node this
   file is a CommonJS module of the checker (createRenderer), for tests. */
(function (G) {
  'use strict';
  // the one node builder: loaded before this file in a frame document (DrishtiSandboxNodes), required under Node
  var N = typeof module === 'object' && module && module.exports ? require('./drishti_sandbox_nodes.js') : G && G.DrishtiSandboxNodes;
  if (!N || typeof N.createNodeBuilder !== 'function') { throw new Error('drishti-sandbox: the frame runtime needs drishti_sandbox_nodes.js loaded first'); }
  var U = N.util, CONTRACT = N.contract, compile = N.compile, createNodeBuilder = N.createNodeBuilder;
  var HTML_NS = U.HTML_NS, MAX_ID = U.MAX_ID, CONTROLS = U.CONTROLS, own = U.own, dict = U.dict, isInt = U.isInt, isId = U.isId, isObj = U.isObj,
    keysAre = U.keysAre, hasOwn = Object.prototype.hasOwnProperty;
  /** The size of a message as the contract measures it: strings and keys 2 bytes a character, buffers their length, anything else 8.
      Stops as soon as it passes the limit (a hostile message is never walked whole). */
  function sizeOf(v, limit) {
    var total = 0, stack = [v], seen = 0;
    while (stack.length) {
      var x = stack.pop();
      if (++seen > 2000000) { return limit + 1; }
      if (typeof x === 'string') { total += x.length * 2; }
      else if (x && typeof x === 'object') {
        if (typeof ArrayBuffer !== 'undefined' && (x instanceof ArrayBuffer || ArrayBuffer.isView(x))) { total += x.byteLength; }
        else { for (var k in x) { if (hasOwn.call(x, k)) { total += k.length * 2; stack.push(x[k]); } } }
      } else { total += 8; }
      if (total > limit) { return total; }
    }
    return total;
  }


  var OP_LENGTH = { c: 3, t: 3, x: 3, i: 4, r: 2, a: 4, s: 4, l: 4, v: 2, f: 2 };

  /**
   * The checker of the render tree under `root`; every node it makes comes from the one node builder. apply(op) answers true, or the
   * reason it refused the op (and then the document is exactly as before the op). Nothing here ends anything: the runtime decides what
   * a refusal costs.
   * @param {Document} doc
   * @param {Element} root
   * @param {Object} C compiled vocabulary (compile)
   * @param {{event: function(Event, number, Object): void, canvas: function(number, Object): void}} hooks
   */
  function createRenderer(doc, root, C, hooks) {
    var L = C.limits, B = createNodeBuilder(doc, C);
    var nodes = new Map(), ids = new Map(), depth = new Map(), fresh = new Set(), handed = new Set(), alts = new Set(), listening = new Map();
    nodes.set(0, root); ids.set(root, 0); depth.set(0, 0);

    function forget(node) {
      var stack = [node];
      while (stack.length) {
        var n = stack.pop(), id = ids.get(n);
        if (id !== undefined && id !== 0) {
          nodes.delete(id); ids.delete(n); depth.delete(id); fresh.delete(id); handed.delete(id); alts.delete(id);
          var spec = listening.get(id);
          if (spec) { spec.types.forEach(function (t) { n.removeEventListener(t, spec.fn, true); }); listening.delete(id); }
        }
        for (var c = n.firstChild; c; c = c.nextSibling) { stack.push(c); }
      }
    }

    function element(id) { var n = nodes.get(id); return isId(id) && n && n.nodeType === 1 ? n : null; }

    function apply(op) {
      if (!Array.isArray(op) || typeof op[0] !== 'string' || !own(OP_LENGTH, op[0]) || op.length !== OP_LENGTH[op[0]]) { return 'op shape'; }
      var k = op[0], id = op[1], n, name, v;
      if (k === 'i') { if (!isInt(id, 0, MAX_ID) || !isId(op[2]) || !isInt(op[3], 0, MAX_ID)) { return 'insert: ids'; } }
      else if (!isId(id)) { return 'id'; }
      switch (k) {
        case 'c': {
          if (nodes.has(id)) { return 'create: id in use'; }
          if (nodes.size - 1 >= L.nodes) { return 'create: node limit'; }
          var el = B.element(op[2]);                // exact case; the namespace comes from the vocabulary, never from the message
          if (typeof el === 'string') { return el; }
          nodes.set(id, el); ids.set(el, id); fresh.add(id);
          return true;
        }
        case 't': {
          if (nodes.has(id)) { return 'text: id in use'; }
          if (typeof op[2] !== 'string') { return 'text: value'; }
          if (nodes.size - 1 >= L.nodes) { return 'text: node limit'; }
          var tn = B.text(op[2]);
          if (typeof tn === 'string') { return tn; }
          nodes.set(id, tn); ids.set(tn, id); fresh.add(id);
          return true;
        }
        case 'x': {
          n = nodes.get(id);
          if (!n || n.nodeType !== 3) { return 'set text: not a text node'; }
          if (typeof op[2] !== 'string' || op[2].length > L.text) { return 'set text: value'; }
          n.data = op[2];
          return true;
        }
        case 'i': {
          var parent = nodes.get(id), child = nodes.get(op[2]), bid = op[3], before = null;
          if (!parent || parent.nodeType !== 1 || !depth.has(id)) { return 'insert: parent not attached'; }
          if (parent !== root && parent.localName === 'canvas' && parent.namespaceURI === HTML_NS) { return 'insert: a canvas has no children'; }
          if (!child || !fresh.has(op[2])) { return 'insert: the child must be new (no move, no re-parent)'; }
          if (depth.get(id) + 1 > L.depth) { return 'insert: depth limit'; }
          if (bid !== 0) { before = nodes.get(bid); if (!isId(bid) || !before || before.parentNode !== parent) { return 'insert: before is not a child of parent'; } }
          parent.insertBefore(child, before);
          fresh.delete(op[2]);
          depth.set(op[2], depth.get(id) + 1);     // a fresh node has no children: only it becomes attached
          return true;
        }
        case 'r': {
          n = nodes.get(id);
          if (!n) { return 'remove: no such node'; }
          forget(n);
          if (n.parentNode) { n.parentNode.removeChild(n); }
          return true;
        }
        case 'a': {
          n = element(id); name = op[2];
          if (!n) { return 'attribute: not an element'; }
          var isCanvas = n.localName === 'canvas' && n.namespaceURI === HTML_NS;
          if (isCanvas && handed.has(id) && (name === 'width' || name === 'height')) { return 'attribute: the canvas belongs to the worker'; }
          v = B.attr(n, name, op[3]);
          if (v === true && isCanvas && name === 'alt') { if (op[3] === null) { alts.delete(id); } else { alts.add(id); } }
          return v;
        }
        case 's': {
          n = element(id);
          if (!n) { return 'style: not an element'; }
          return B.style(n, op[2], op[3]);   // CSSOM, one typed property; never a style attribute, a sheet or cssText
        }
        case 'l': {
          n = element(id);
          var evs = op[2], flags = op[3];
          if (!n) { return 'listen: not an element'; }
          if (!Array.isArray(evs) || evs.length > L.listenEvents || !isInt(flags, 0, 3)) { return 'listen: shape'; }
          var set = Object.create(null);
          for (var j = 0; j < evs.length; j++) {
            if (!own(C.events, evs[j]) || set[evs[j]]) { return 'listen: event'; }
            set[evs[j]] = true;
          }
          var old = listening.get(id);
          if (old) { old.types.forEach(function (t) { n.removeEventListener(t, old.fn, true); }); listening.delete(id); }
          if (evs.length) {
            var rec = { types: evs.slice(), set: set, flags: flags, fn: null };
            rec.fn = function (ev) { hooks.event(ev, id, rec); };
            evs.forEach(function (t) { n.addEventListener(t, rec.fn, { capture: true, passive: !(flags & 2) }); });
            listening.set(id, rec);
          }
          return true;
        }
        case 'v': {
          n = element(id);
          if (!n || n.localName !== 'canvas' || n.namespaceURI !== HTML_NS) { return 'canvas: not a canvas'; }
          if (handed.has(id)) { return 'canvas: already handed over'; }
          if (!alts.has(id)) { return 'canvas: no alt'; }
          if (typeof n.transferControlToOffscreen !== 'function') { return 'canvas: not supported'; }
          handed.add(id);
          hooks.canvas(id, n.transferControlToOffscreen());
          return true;
        }
        case 'f': {
          n = element(id);
          if (!n || !depth.has(id)) { return 'focus: not an attached element'; }
          n.focus({ preventScroll: true });
          return true;
        }
        default: return 'op shape';
      }
    }

    return {
      apply: apply,
      node: function (id) { return nodes.get(id); },
      attached: function (id) { return depth.has(id); },
      listens: function (id, type) { var s = listening.get(id); return !!(s && s.set[type]); },
      count: function () { return nodes.size - 1; },
    };
  }

  // ------------------------------------------------------------------------------------------------ message shapes (messages-1)
  var NAME = /^[a-z][a-z0-9-]{0,39}$/, STATE = /^[a-z][a-zA-Z0-9_-]{0,39}$/, ACTION = /^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*){1,5}$/;
  var CODE = /^(BR|HOST|REN|SBX|FRAME)-[A-Z0-9]{3,8}$/;
  function str(v, re, max) { return typeof v === 'string' && v.length <= max && (!re || re.test(v)); }
  function stateValue(v) {
    if (v === null || typeof v === 'boolean') { return true; }
    if (typeof v === 'number') { return isFinite(v); }
    if (typeof v === 'string') { return v.length <= 2000; }
    if (Array.isArray(v)) { if (v.length > 200) { return false; } for (var i = 0; i < v.length; i++) { if (!str(v[i], null, 200)) { return false; } } return true; }
    return false;
  }
  function copyState(v) { return Array.isArray(v) ? v.slice() : v; }
  function detailOf(d) {
    if (!isObj(d)) { return null; }
    var ks = Object.keys(d), out = {};
    if (ks.length > 12) { return null; }
    for (var i = 0; i < ks.length; i++) {
      var x = d[ks[i]];
      if (!NAME.test(ks[i])) { return null; }
      if (!(typeof x === 'boolean' || (typeof x === 'number' && isFinite(x)) || str(x, null, 2000))) { return null; }
      out[ks[i]] = x;
    }
    return out;
  }
  function windowOf(w) {
    return isObj(w) && keysAre(w, ['start', 'size']) && isInt(w.start, 0, 100000000) && isInt(w.size, 1, 500) ? { start: w.start, size: w.size } : null;
  }
  function plain(v) {          // a copy that holds only data (no prototype, no getter, no function): the action input
    try { return JSON.parse(JSON.stringify(v)); } catch (e) { return undefined; }
  }

  /** A worker message rebuilt from the schema's fields, or null when it is outside workerToFrame (REN-400). */
  function fromWorker(m, harness) {
    if (!isObj(m) || typeof m.t !== 'string') { return null; }
    switch (m.t) {
      case 'beat': case 'ready': return keysAre(m, ['t']) ? { t: m.t } : null;
      case 'size': return keysAre(m, ['t', 'height']) && typeof m.height === 'number' && m.height >= 0 && m.height <= 100000 ? { t: 'size', height: m.height } : null;
      case 'patch':
        return keysAre(m, ['t', 'seq', 'ops'], ['cause']) && isInt(m.seq, 1, Number.MAX_SAFE_INTEGER) && Array.isArray(m.ops)
          && (m.cause === undefined || m.cause === null || isInt(m.cause, -Number.MAX_SAFE_INTEGER, Number.MAX_SAFE_INTEGER)) ? m : null;
      case 'measure': return keysAre(m, ['t', 'req', 'id']) && isId(m.req) && isId(m.id) ? { t: 'measure', req: m.req, id: m.id } : null;
      case 'read': {
        var w = windowOf(m.window);
        return keysAre(m, ['t', 'id', 'name', 'window']) && isId(m.id) && str(m.name, NAME, 40) && w ? { t: 'read', id: m.id, name: m.name, window: w } : null;
      }
      case 'state.get': return keysAre(m, ['t', 'id', 'name']) && isId(m.id) && str(m.name, STATE, 40) ? { t: 'state.get', id: m.id, name: m.name } : null;
      case 'state.set':
        return keysAre(m, ['t', 'id', 'name', 'value']) && isId(m.id) && str(m.name, STATE, 40) && stateValue(m.value)
          ? { t: 'state.set', id: m.id, name: m.name, value: copyState(m.value) } : null;
      case 'emit': {
        var d = detailOf(m.detail);
        return keysAre(m, ['t', 'id', 'event', 'detail']) && isId(m.id) && str(m.event, NAME, 40) && d ? { t: 'emit', id: m.id, event: m.event, detail: d } : null;
      }
      case 'request': {
        var input = isObj(m.input) && Object.keys(m.input).length <= 40 ? plain(m.input) : undefined;
        return keysAre(m, ['t', 'id', 'action', 'input']) && isId(m.id) && str(m.action, ACTION, 80) && isObj(input)
          ? { t: 'request', id: m.id, action: m.action, input: input } : null;
      }
      case 'witness':
        return harness && keysAre(m, ['t', 'what', 'ok'], ['detail']) && str(m.what, null, 80) && typeof m.ok === 'boolean'
          ? { t: 'witness', what: m.what, ok: m.ok, detail: m.detail === undefined ? '' : String(m.detail).slice(0, 2000) } : null;
      case 'harness':
        return harness && keysAre(m, ['t', 'kind', 'data']) && str(m.kind, null, 30) ? { t: 'harness', kind: m.kind, data: plain(m.data) } : null;
      default: return null;
    }
  }

  /** A host message rebuilt (hostToFrame), or null. */
  function fromHost(m, harness) {
    if (!isObj(m) || typeof m.t !== 'string') { return null; }
    if (m.t === 'reply') {
      if (!isId(m.id) || typeof m.ok !== 'boolean') { return null; }
      if (m.ok) { return keysAre(m, ['t', 'id', 'ok', 'value']) ? { t: 'reply', id: m.id, ok: true, value: m.value } : null; }
      return keysAre(m, ['t', 'id', 'ok', 'code', 'error']) && str(m.code, CODE, 20) && str(m.error, null, 200)
        ? { t: 'reply', id: m.id, ok: false, code: m.code, error: m.error } : null;
    }
    if (m.t === 'state') {
      return keysAre(m, ['t', 'name', 'value']) && str(m.name, STATE, 40) && stateValue(m.value) ? { t: 'state', name: m.name, value: copyState(m.value) } : null;
    }
    if (m.t === 'harness-ask' && harness) { return keysAre(m, ['t', 'kind']) && (m.kind === 'audit' || m.kind === 'stats') ? { t: 'harness-ask', kind: m.kind } : null; }
    return null;
  }

  // ------------------------------------------------------------------------------------------------ the runtime of one frame
  var GESTURES = dict(['pointerdown', 'pointerup', 'click', 'dblclick', 'keydown', 'keyup', 'input', 'change']);
  var POINTER = dict(['pointerdown', 'pointermove', 'pointerup', 'pointercancel', 'click', 'dblclick', 'wheel']);

  function start(win) {
    var doc = win.document, perf = win.performance, root = doc.getElementById('root');
    var parentWin = win.parent, worker = null, ended = null, CONFIG, V, C, R, hostOrigin = null;
    var T0 = perf.now(), lastBeat = T0, lastHostBeat = 0, started = false, lastGesture = -Infinity;
    var stats = { patches: 0, ops: 0, refused: 0 }, timer = null;

    function toHost(m) { if (hostOrigin) { try { parentWin.postMessage(m, hostOrigin); } catch (e) { /* the host is gone */ } } }
    function fault(code, reason) {
      if (ended) { return; }
      ended = code;
      if (worker) { try { worker.terminate(); } catch (e) { /* already ended */ } }     // the worker ends first, then the host is told
      if (timer !== null) { win.clearInterval(timer); }
      toHost({ t: 'fault', code: code, reason: String(reason).slice(0, 120) });
    }
    function toWorker(m, transfer) { if (!ended && worker) { worker.postMessage(m, transfer || []); } }

    try {
      CONFIG = JSON.parse(doc.getElementById('drishti-config').textContent);
      V = JSON.parse(doc.getElementById('drishti-vocabulary').textContent);
      hostOrigin = typeof CONFIG.hostOrigin === 'string' && /^https?:\/\/[^/]+$/.test(CONFIG.hostOrigin) ? CONFIG.hostOrigin : null;
      if (!hostOrigin || String(V.contract).split('.')[0] !== CONTRACT.split('.')[0]) { throw new Error('configuration'); }
      C = compile(V, CONFIG.limits || {});
    } catch (e) { fault('REN-500', 'the frame configuration could not be read'); return null; }
    var L = C.limits, cl = CONFIG.limits || {};
    var beatMs = isInt(cl.beatMs, 1000, 60000) ? cl.beatMs : 2000, startMs = isInt(cl.startMs, 500, 60000) ? cl.startMs : 3000;
    var gestureMs = isInt(cl.gestureMs, 0, 60000) ? cl.gestureMs : 5000;
    var harness = CONFIG.harness === true;

    // -------------------------------------------------------------------------------------------- events
    var pending = new Map(), rafAsked = false, evSeq = 0;
    function payload(ev, id, node) {
      var p = { t: 'event', id: id, type: ev.type, seq: ++evSeq };
      if (own(POINTER, ev.type) && typeof ev.clientX === 'number') {
        var rb = root.getBoundingClientRect(), nb = node.getBoundingClientRect();
        var r = function (x) { x = Math.round(x * 10) / 10; return isFinite(x) ? x : 0; };
        p.x = r(ev.clientX - rb.left); p.y = r(ev.clientY - rb.top); p.bx = r(ev.clientX - nb.left); p.by = r(ev.clientY - nb.top);
        p.button = ev.button | 0; p.buttons = ev.buttons | 0;
      }
      if (ev.type === 'keydown' || ev.type === 'keyup') { p.key = String(ev.key).slice(0, L.keyChars); }
      if (ev.type === 'wheel') { p.dx = isFinite(ev.deltaX) ? +ev.deltaX : 0; p.dy = isFinite(ev.deltaY) ? +ev.deltaY : 0; }
      if (ev.shiftKey) { p.shift = true; } if (ev.ctrlKey) { p.ctrl = true; } if (ev.altKey) { p.alt = true; } if (ev.metaKey) { p.meta = true; }
      if ((ev.type === 'input' || ev.type === 'change') && node.namespaceURI === HTML_NS && own(CONTROLS, node.localName)) {
        p.value = String(node.value).slice(0, L.text);
        if (node.localName === 'input' && node.type === 'checkbox') { p.checked = !!node.checked; }
      }
      return p;
    }
    function flushMoves() { rafAsked = false; var list = Array.from(pending.values()); pending.clear(); list.forEach(function (p) { toWorker(p); }); }
    function onEvent(ev, id, rec) {
      var node = R.node(id);
      if (ended || !worker || !ev.isTrusted || ev.currentTarget !== node || !R.listens(id, ev.type) || !root.contains(node)) { return; }
      if (rec.flags & 2) { ev.preventDefault(); }
      if ((rec.flags & 1) && ev.type === 'pointerdown' && typeof node.setPointerCapture === 'function') {
        try { node.setPointerCapture(ev.pointerId); } catch (e) { /* the pointer is gone */ }
      }
      if (own(GESTURES, ev.type)) { lastGesture = perf.now(); }
      if (ev.type === 'pointermove' || ev.type === 'wheel') {      // the newest one per node and animation frame
        pending.set(id + ':' + ev.type, payload(ev, id, node));
        if (!rafAsked) { rafAsked = true; win.requestAnimationFrame(flushMoves); }
        return;
      }
      toWorker(payload(ev, id, node));
    }
    R = createRenderer(doc, root, C, {
      event: onEvent,
      canvas: function (id, offscreen) { toWorker({ t: 'canvas', id: id, canvas: offscreen }, [offscreen]); },
    });

    // -------------------------------------------------------------------------------------------- rates (token buckets of one second)
    var msgBucket = L.messagesPerSecond, patchBucket = L.patchesPerSecond, bucketAt = perf.now();
    function charge(isPatch) {
      var now = perf.now(), dt = Math.max(0, now - bucketAt) / 1000; bucketAt = now;
      msgBucket = Math.min(L.messagesPerSecond, msgBucket + dt * L.messagesPerSecond) - 1;
      patchBucket = Math.min(L.patchesPerSecond, patchBucket + dt * L.patchesPerSecond) - (isPatch ? 1 : 0);
      if (msgBucket < -L.messagesPerSecond) { fault('REN-429', 'message flood'); return false; }
      if (patchBucket < -L.patchesPerSecond) { fault('REN-429', 'patch flood'); return false; }
      return true;
    }

    function onPatch(m) {
      if (m.ops.length > L.opsPerPatch || sizeOf(m, L.patchBytes) > L.patchBytes) { fault('REN-413', 'patch over the size limit'); return; }
      for (var i = 0; i < m.ops.length; i++) {
        var r;
        try { r = R.apply(m.ops[i]); } catch (e) { fault('REN-500', 'an op threw in the renderer'); return; }
        stats.ops++;
        if (r !== true) { stats.refused++; fault('REN-420', 'op ' + i + ' refused: ' + r); return; }
      }
      stats.patches++;
    }

    var RELAY = dict(['read', 'state.get', 'state.set', 'emit', 'request', 'witness', 'harness']);
    function onWorker(ev) {
      if (ended) { return; }
      var raw = ev.data;
      if (!charge(isObj(raw) && raw.t === 'patch')) { return; }
      var m = fromWorker(raw, harness);
      if (!m) { fault('REN-400', 'a message outside the worker set'); return; }
      switch (m.t) {
        case 'beat': lastBeat = perf.now(); return;
        case 'patch': onPatch(m); return;
        case 'ready':
          if (started) { fault('REN-400', 'a second ready'); return; }
          started = true; lastBeat = perf.now(); toHost({ t: 'ready' }); return;
        case 'size': toHost(m); return;
        case 'measure': {
          var n = R.node(m.id), box = null;
          if (n && n.nodeType === 1 && R.attached(m.id) && root.contains(n)) {
            var rb = root.getBoundingClientRect(), nb = n.getBoundingClientRect();
            box = { x: nb.left - rb.left, y: nb.top - rb.top, w: nb.width, h: nb.height };
          }
          toWorker({ t: 'measured', req: m.req, box: box });
          return;
        }
        default:
          if (sizeOf(m, 1048576) > 1048576) { fault('REN-413', 'message over 1 MB'); return; }
          if (m.t === 'request') { m.gesture = perf.now() - lastGesture <= gestureMs; }
          if (own(RELAY, m.t)) { toHost(m); }
      }
    }

    win.addEventListener('message', function (ev) {
      if (ev.source !== parentWin || ended) { return; }
      var m = fromHost(ev.data, harness);
      if (!m) { return; }                        // not of the host's hop: not handled
      if (m.t === 'harness-ask') {
        var data = m.kind === 'stats' ? { patches: stats.patches, ops: stats.ops, refused: stats.refused, nodes: R.count(), ended: ended }
          : (typeof win.__drishtiAudit === 'function' ? win.__drishtiAudit() : { ok: null, why: 'no auditor' });
        toHost({ t: 'harness', kind: m.kind, data: plain(data) });
        return;
      }
      toWorker(m);
    });

    timer = win.setInterval(function () {
      if (ended || !worker) { return; }
      var now = perf.now();
      if (now - T0 > 1000) { revoke(); }
      if (now - lastBeat > beatMs - 500) { fault('REN-408', 'the worker missed its heartbeat'); return; }
      if (!started && now - T0 > startMs) { fault('REN-409', 'the worker sent no ready in time'); return; }
      if (now - lastBeat <= 1000 && now - lastHostBeat >= 450) { lastHostBeat = now; toHost({ t: 'beat' }); }   // only while the worker beats
    }, 100);

    // -------------------------------------------------------------------------------------------- start the worker from the inert text
    var block = doc.getElementById('drishti-bundle'), text = null, expected = block && block.getAttribute('data-sha256');
    try { text = JSON.parse(block.textContent); } catch (e) { text = null; }
    if (typeof text !== 'string' || !/^[0-9a-f]{64}$/.test(String(expected))) { fault('REN-460', 'the worker text is not readable'); return null; }
    var made = null, policy = null;
    if (win.trustedTypes && typeof win.trustedTypes.createPolicy === 'function') {
      try {
        policy = win.trustedTypes.createPolicy('drishti-boot', { createScriptURL: function (u) { if (u !== made) { throw new TypeError('only the bundle'); } return u; } });
      } catch (e) { fault('REN-461', 'the start policy could not be made'); return null; }
    }
    function revoke() { if (made) { win.URL.revokeObjectURL(made); made = null; } }   // once the worker has spoken (or a second has passed)
    function boot(hash) {
      if (ended) { return; }
      toHost({ t: 'hello', contract: CONTRACT, mid: String(CONFIG.mid), hash: hash });
      lastBeat = perf.now(); T0 = lastBeat;
      try {
        made = win.URL.createObjectURL(new win.Blob([text], { type: 'text/javascript' }));
        worker = new win.Worker(policy ? policy.createScriptURL(made) : made, { name: 'drishti-sandbox' });
      } catch (e) { revoke(); fault('REN-461', 'the browser refused to start the worker'); return; }
      worker.onmessage = function (ev) { revoke(); onWorker(ev); };
      worker.onmessageerror = function () { fault('REN-400', 'a message that could not be read'); };
    }
    var subtle = win.crypto && win.crypto.subtle;
    if (subtle && typeof subtle.digest === 'function') {
      subtle.digest('SHA-256', new win.TextEncoder().encode(text)).then(function (d) {
        var hex = Array.prototype.map.call(new Uint8Array(d), function (b) { return (b < 16 ? '0' : '') + b.toString(16); }).join('');
        if (hex !== expected) { fault('REN-460', 'the worker text does not match its hash'); return; }
        boot('match');
      }, function () { boot('unavailable'); });
    } else { boot('unavailable'); }
    return { renderer: R, fault: fault };
  }

  var api = { contract: CONTRACT, compile: compile, createNodeBuilder: createNodeBuilder, createRenderer: createRenderer, fromWorker: fromWorker,
    fromHost: fromHost, sizeOf: sizeOf, start: start };
  var cjs = typeof module === 'object' && module && module.exports;
  if (cjs) { module.exports = api; }
  // the frame runtime starts only in a frame document: framed (its parent another window) and holding both its configuration and its
  // vocabulary; the page-side bundle does not carry this file at all (it loads drishti_sandbox_nodes.js alone)
  var framed = !!(G && G.document && G.document.getElementById && G.parent && G.parent !== G);
  if (!cjs && framed && G.document.getElementById('drishti-config') && G.document.getElementById('drishti-vocabulary')) { start(G); }
})(typeof globalThis !== 'undefined' ? globalThis : typeof window !== 'undefined' ? window : this);

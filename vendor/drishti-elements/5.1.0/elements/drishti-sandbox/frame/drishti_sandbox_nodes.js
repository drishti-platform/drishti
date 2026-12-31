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
/* drishti-sandbox, the one node builder (contract 1.0): the vocabulary as closed maps (compile) and the builder that makes every DOM node
   of a generated screen (createNodeBuilder). It is loaded in two places and is the same file in both:
   - the sandbox frame document, as its FIRST script (pinned by its hash in the frame's policy), before the frame runtime
     (drishti_sandbox_frame.js), which reads it from DrishtiSandboxNodes and renders a worker's patches only through it;
   - the page, through src/drishti_nodes.js (the painter's DrishtiNodes): the page carries the builder and no frame runtime.
   It starts nothing and reads no document. Under Node it is a CommonJS module (the frame runtime requires it, for tests). */
(function (G) {
  'use strict';
  var HTML_NS = 'http://www.w3.org/1999/xhtml', SVG_NS = 'http://www.w3.org/2000/svg';
  var CONTRACT = '1.0';
  var MAX_ID = 2147483646;
  var hasOwn = Object.prototype.hasOwnProperty;
  function own(o, k) { return typeof k === 'string' && hasOwn.call(o, k); }
  function dict(list) { var d = Object.create(null); for (var i = 0; i < list.length; i++) { d[list[i]] = true; } return d; }
  function isInt(x, lo, hi) { return typeof x === 'number' && Math.floor(x) === x && x >= lo && x <= hi; }
  function isId(x) { return isInt(x, 1, MAX_ID); }
  function isObj(x) { return x !== null && typeof x === 'object' && !Array.isArray(x); }
  function keysAre(o, required, optional) {
    var ks = Object.keys(o), i;
    for (i = 0; i < required.length; i++) { if (!hasOwn.call(o, required[i])) { return false; } }
    for (i = 0; i < ks.length; i++) { if (required.indexOf(ks[i]) < 0 && (!optional || optional.indexOf(ks[i]) < 0)) { return false; } }
    return true;
  }
  // ------------------------------------------------------------------------------------------------ the vocabulary, as closed maps
  /**
   * The vocabulary as closed maps (own keys only, no prototype). `extra` widens it for TRUSTED host code only (the painter's own chrome,
   * DrishtiNodes.host): more HTML elements and attributes, data-* names, enum values, class names by pattern, custom elements and
   * listeners. The frame never passes `extra`: its policy is exactly the vocabulary. No policy may name a barred element or attribute
   * (BARRED_TAGS, BARRED_ATTR): compile throws.
   * @param {Object} V the vocabulary (render-vocabulary-1.json)
   * @param {Object} [siteLimits] the site's limits: each may be smaller than the vocabulary's, never larger
   * @param {Object} [extra] {html: {tag: [attr]}, htmlGlobal: [attr], attrTypes: {attr: type}, attrPattern, enums: {name: [value]},
   *   classPattern, customElements: boolean, listeners: boolean, limits: {text, attrChars}}
   * @returns {Object}
   */
  function compile(V, siteLimits, extra) {
    var C = { tags: Object.create(null), atype: Object.create(null), enums: Object.create(null), senums: Object.create(null),
      stype: Object.create(null), re: Object.create(null), limits: Object.create(null) };
    var X = isObj(extra) ? extra : null, hostGlobal = X && Array.isArray(X.htmlGlobal) ? X.htmlGlobal : [];
    Object.keys(V.html).forEach(function (t) { C.tags[t] = { ns: HTML_NS, attrs: dict(V.html[t].concat(V.htmlGlobal, hostGlobal)) }; });
    Object.keys(V.svg).forEach(function (t) { C.tags[t] = { ns: SVG_NS, attrs: dict(V.svg[t].concat(V.svgGlobal)) }; });
    Object.keys(V.attrTypes).forEach(function (k) { C.atype[k] = V.attrTypes[k]; });
    Object.keys(V.enums).forEach(function (k) { C.enums[k] = dict(V.enums[k]); });
    Object.keys(V.styleEnums).forEach(function (k) { C.senums[k] = dict(V.styleEnums[k]); });
    Object.keys(V.style).forEach(function (k) { C.stype[k] = V.style[k]; });
    Object.keys(V.patterns).forEach(function (k) { C.re[k] = new RegExp(V.patterns[k]); });
    C.refuse = new RegExp(V.styleRefuse.pattern, V.styleRefuse.flags || '');
    C.classes = dict(V.classes);
    C.events = dict(V.events);
    C.props = dict(V.propertyAttrs);
    C.prefix = V.idPrefix;
    // the site may make a limit smaller, never larger than the vocabulary's
    Object.keys(V.limits).forEach(function (k) {
      var s = siteLimits && siteLimits[k];
      C.limits[k] = typeof s === 'number' && s > 0 && s < V.limits[k] ? Math.floor(s) : V.limits[k];
    });
    C.classRe = null; C.attrRe = null; C.custom = null; C.listeners = false;
    if (X) { widen(C, V, X, hostGlobal); }
    Object.keys(C.tags).forEach(function (t) {
      if (barredTag(t)) { throw new TypeError('drishti-sandbox: a policy may not name the element ' + t); }
      Object.keys(C.tags[t].attrs).forEach(function (a) { if (barredAttr(a)) { throw new TypeError('drishti-sandbox: a policy may not name the attribute ' + a); } });
    });
    return C;
  }

  /** The host widening of compile (trusted code only). A name the vocabulary has keeps its one type: it is never redefined. */
  function widen(C, V, X, hostGlobal) {
    if (isObj(X.attrTypes)) {
      Object.keys(X.attrTypes).forEach(function (k) {
        if (own(C.atype, k)) { throw new TypeError('drishti-sandbox: the vocabulary already types ' + k); }
        C.atype[k] = String(X.attrTypes[k]);
      });
    }
    hostGlobal.forEach(function (k) { if (!own(C.atype, k)) { throw new TypeError('drishti-sandbox: no type for ' + k); } });
    if (isObj(X.html)) {
      Object.keys(X.html).forEach(function (t) {
        if (own(C.tags, t)) { throw new TypeError('drishti-sandbox: the vocabulary already has ' + t); }
        X.html[t].forEach(function (k) { if (!own(C.atype, k)) { throw new TypeError('drishti-sandbox: no type for ' + k); } });
        C.tags[t] = { ns: HTML_NS, attrs: dict(X.html[t].concat(V.htmlGlobal, hostGlobal)) };
      });
    }
    if (isObj(X.enums)) {
      Object.keys(X.enums).forEach(function (k) {
        var d = Object.create(null), prev = own(C.enums, k) ? Object.keys(C.enums[k]) : [];
        prev.concat(X.enums[k]).forEach(function (v) { d[v] = true; });
        C.enums[k] = d;
      });
    }
    if (typeof X.attrPattern === 'string') { C.attrRe = new RegExp(X.attrPattern); }
    if (typeof X.classPattern === 'string') { C.classRe = new RegExp(X.classPattern); }
    if (X.customElements === true) { C.custom = { ns: HTML_NS, attrs: dict(V.htmlGlobal.concat(hostGlobal)) }; }
    C.listeners = X.listeners === true;
    if (isObj(X.limits)) { ['text', 'attrChars'].forEach(function (k) { if (isInt(X.limits[k], 1, 10000000)) { C.limits[k] = X.limits[k]; } }); }
  }

  // ------------------------------------------------------------------------------------------------ the one node builder (S16-1b)
  // Every DOM node of the render tree AND of the painter's own chrome is made here (DrishtiNodes of drishti_nodes.js loads this file):
  // createElementNS, createTextNode, setAttribute, removeAttribute, style.setProperty and addEventListener, against a compiled policy.
  // Never markup. These lists hold under every policy; the vocabulary names none of them (compile checks it), so for the frame they
  // are a second wall, and for the host they bound what a widening may add.
  var BARRED_TAGS = dict(['a', 'link', 'meta', 'base', 'img', 'picture', 'source', 'iframe', 'frame', 'frameset', 'object', 'embed',
    'applet', 'script', 'noscript', 'style', 'form', 'audio', 'video', 'track', 'template', 'slot', 'portal', 'fencedframe', 'math', 'use',
    'image', 'feimage', 'foreignobject', 'animate', 'animatemotion', 'animatetransform', 'set', 'filter', 'mask', 'pattern', 'marker',
    'symbol', 'switch', 'view', 'cursor', 'svg:script', 'html', 'head', 'body', 'title', 'xmp', 'plaintext', 'noembed', 'noframes',
    'listing', 'dialog', 'area', 'map']);
  var BARRED_ATTR = new RegExp('^(?:on|xlink:|xml|aria-(?:owns|controls|describedby|labelledby|activedescendant|flowto|details|errormessage)$)'
    + '|^(?:href|src(?:set|doc)?|action|formaction|ping|rel|data|poster|background|codebase|cite|manifest|http-equiv|content|style|is|'
    + 'slot|part|nonce|integrity|for|form|list|name|target|download|autofocus|contenteditable|draggable|popover|popovertarget|'
    + 'popovertargetaction|inert|attributename|begin|values|to|from|by|lowsrc|dynsrc|longdesc|usemap|archive|classid|codetype|'
    + 'formtarget|formmethod|formenctype|shadowrootmode|writingsuggestions|command|commandfor|interestfor)$', 'i');
  var CUSTOM_TAG = /^[a-z][a-z0-9]*(?:-[a-z0-9]+)+$/;
  var RESERVED_TAGS = dict(['annotation-xml', 'color-profile', 'font-face', 'font-face-src', 'font-face-uri', 'font-face-format',
    'font-face-name', 'missing-glyph']);
  var LISTEN_NAME = /^[a-z][a-z0-9:._-]{0,63}$/;
  var CONTROLS = dict(['input', 'textarea', 'select', 'option']);
  function barredTag(tag) { return typeof tag !== 'string' || tag.indexOf(':') >= 0 || own(BARRED_TAGS, tag.toLowerCase()); }
  function barredAttr(name) { return typeof name !== 'string' || BARRED_ATTR.test(name); }

  /**
   * The one node builder over a compiled policy. element/text answer a node or the reason they refused; attr/style/listen answer true or
   * the reason, and a refusal changes nothing. build(tag, props, kids) makes a whole element and throws a TypeError on any refusal.
   * @param {Document} doc
   * @param {Object} C compiled policy (compile)
   */
  function createNodeBuilder(doc, C) {
    var L = C.limits;

    function num(v) { return typeof v === 'number' ? (isFinite(v) ? String(v) : null) : v; }

    /** The value to write for attribute `name` of element `tag`, false to remove it, or null when the value is refused. */
    function attrValue(tag, name, v) {
      var kind = C.atype[name];
      if (kind === undefined && C.attrRe && C.attrRe.test(name)) { kind = 'text'; }
      if (typeof v === 'string' && v.length > L.attrChars) { return null; }
      switch (kind) {
        case 'flag': return v === true ? '' : v === false ? false : null;
        case 'text': return typeof v === 'string' && v.length <= L.text ? v : typeof v === 'number' && isFinite(v) ? String(v) : null;
        case 'bool': return v === true || v === 'true' ? 'true' : v === false || v === 'false' ? 'false' : null;
        case 'classes': {
          if (typeof v !== 'string' || v.length > L.classChars) { return null; }
          var toks = v.split(' ').filter(Boolean);
          for (var i = 0; i < toks.length; i++) { if (!own(C.classes, toks[i]) && !(C.classRe && C.classRe.test(toks[i]))) { return null; } }
          return toks.join(' ');
        }
        case 'ident': return typeof v === 'string' && C.re.ident.test(v) ? C.prefix + v : null;
        case 'paint':
        case 'localref': {
          if (typeof v !== 'string') { return null; }
          var m = C.re.localref.exec(v);
          if (m) { return 'url(#' + C.prefix + m[1] + ')'; }
          return kind === 'paint' && C.re.color.test(v) ? v : null;
        }
        case 'inputType':
          if (tag === 'button') { return v === 'button' ? v : null; }
          return typeof v === 'string' && own(C.enums.inputType, v) ? v : null;
        default: break;
      }
      if (typeof kind !== 'string') { return null; }
      var s = num(v);
      if (typeof s !== 'string') { return null; }
      if (own(C.enums, kind)) { return own(C.enums[kind], s) ? s : null; }
      if (own(C.re, kind)) {
        if (!C.re[kind].test(s)) { return null; }
        if (tag === 'canvas' && (name === 'width' || name === 'height') && !(Number(s) >= 1 && Number(s) <= L.canvasSide)) { return null; }
        return s;
      }
      return null;   // a type this runtime does not know: refused
    }

    function styleValue(prop, v) {
      var s = num(v);
      if (typeof s !== 'string' || s.length > L.styleChars || C.refuse.test(s)) { return null; }
      var kind = C.stype[prop];
      if (own(C.senums, kind)) { return own(C.senums[kind], s) ? s : null; }
      if (own(C.enums, kind)) { return own(C.enums[kind], s) ? s : null; }
      if (own(C.re, kind)) { return C.re[kind].test(s) ? s : null; }
      return null;
    }

    /** The policy of an element this builder could have made, else null. */
    function specOf(n) {
      if (!n || n.nodeType !== 1) { return null; }
      if (own(C.tags, n.localName)) { return C.tags[n.localName].ns === n.namespaceURI ? C.tags[n.localName] : null; }
      return C.custom && n.namespaceURI === HTML_NS && CUSTOM_TAG.test(n.localName) && !own(RESERVED_TAGS, n.localName) ? C.custom : null;
    }
    function allowed(spec, name) {
      if (barredAttr(name)) { return false; }
      return own(spec.attrs, name) || !!(C.attrRe && spec.ns === HTML_NS && C.attrRe.test(name));
    }

    function element(tag) {
      if (typeof tag !== 'string' || barredTag(tag)) { return 'create: element not in the vocabulary'; }
      if (own(C.tags, tag)) {
        var el = doc.createElementNS(C.tags[tag].ns, tag);      // the namespace comes from the policy, never from the caller
        if (tag === 'canvas') { el.setAttribute('role', 'img'); }
        return el;
      }
      if (C.custom && CUSTOM_TAG.test(tag) && !own(RESERVED_TAGS, tag)) { return doc.createElementNS(HTML_NS, tag); }
      return 'create: element not in the vocabulary';
    }

    function text(s) {
      if (typeof s === 'number' && isFinite(s)) { s = String(s); }
      if (typeof s !== 'string' || s.length > L.text) { return 'text: value'; }
      return doc.createTextNode(s);
    }

    /** Sets (or with null removes) one attribute. Form controls take value, checked, selected as properties; a canvas' alt is its aria-label. */
    function attr(n, name, value) {
      var spec = specOf(n);
      if (!spec || !allowed(spec, name)) { return 'attribute: not allowed on this element'; }
      var isCanvas = n.localName === 'canvas' && n.namespaceURI === HTML_NS;
      var control = n.namespaceURI === HTML_NS && own(CONTROLS, n.localName) && own(C.props, name);
      if (value === null) {
        if (control) { n[name] = name === 'value' ? '' : false; }
        if (isCanvas && name === 'alt') { n.removeAttribute('aria-label'); } else { n.removeAttribute(name); }
        return true;
      }
      var v = attrValue(n.localName, name, value);
      if (v === null) { return 'attribute: value refused'; }
      if (v === false) {
        if (control) { n[name] = false; }
        n.removeAttribute(name);
        return true;
      }
      if (control) {
        if (name === 'value') { n.value = v; } else { n[name] = true; n.setAttribute(name, ''); }
        return true;
      }
      n.setAttribute(isCanvas && name === 'alt' ? 'aria-label' : name, v);
      return true;
    }

    /** Sets (or with null removes) one style property through the CSSOM; never a style attribute, a sheet or cssText. */
    function style(n, prop, value) {
      if (!specOf(n)) { return 'style: not an element'; }
      if (!own(C.stype, prop)) { return 'style: property not in the vocabulary'; }
      if (value === null) { n.style.removeProperty(prop); return true; }
      var v = styleValue(prop, value);
      if (v === null) { return 'style: value refused'; }
      n.style.setProperty(prop, v);
      return true;
    }

    /** A listener of trusted host code (the host policy only; the frame forwards events through the renderer's `l` op instead). */
    function listen(n, type, fn) {
      if (!C.listeners) { return 'listen: not in this policy'; }
      if (!specOf(n) || typeof type !== 'string' || !LISTEN_NAME.test(type) || typeof fn !== 'function') { return 'listen: shape'; }
      n.addEventListener(type, fn);
      return true;
    }

    function fail(r) { throw new TypeError('drishti-sandbox node builder: ' + r); }
    /**
     * A whole element: props are attribute names (null, undefined and false are skipped), plus `text` (one text node), `style` (an
     * object of style properties) and `on` (an object of listeners; host policy only); kids are nodes or strings (null skipped).
     */
    function build(tag, props, kids) {
      var n = element(tag);
      if (typeof n === 'string') { fail(n + ': ' + String(tag).slice(0, 40)); }
      var p = isObj(props) ? props : {}, r;
      Object.keys(p).forEach(function (k) {
        var v = p[k];
        if (v === null || v === undefined || v === false) { return; }
        if (k === 'text') { r = text(v); if (typeof r === 'string') { fail(r); } n.appendChild(r); return; }
        if (k === 'style') {
          if (!isObj(v)) { fail('style: shape'); }
          Object.keys(v).forEach(function (s) { if (v[s] !== null && v[s] !== undefined) { r = style(n, s, v[s]); if (r !== true) { fail(r + ': ' + s); } } });
          return;
        }
        if (k === 'on') {
          if (!isObj(v)) { fail('listen: shape'); }
          Object.keys(v).forEach(function (e) { r = listen(n, e, v[e]); if (r !== true) { fail(r + ': ' + e); } });
          return;
        }
        r = attr(n, k, v);
        if (r !== true) { fail(r + ': ' + k); }
      });
      (Array.isArray(kids) ? kids : []).forEach(function (c) {
        if (c === null || c === undefined || c === false) { return; }
        if (typeof c === 'string' || typeof c === 'number') { r = text(c); if (typeof r === 'string') { fail(r); } c = r; }
        n.appendChild(c);
      });
      return n;
    }

    return { element: element, text: text, attr: attr, style: style, listen: listen, build: build, allows: function (n, name) { var s = specOf(n); return !!(s && allowed(s, name)); } };
  }

  var api = Object.freeze({ contract: CONTRACT, compile: compile, createNodeBuilder: createNodeBuilder,
    // what the frame runtime shares with the builder (one copy of each check): pure functions and constants, nothing that holds state
    util: Object.freeze({ HTML_NS: HTML_NS, SVG_NS: SVG_NS, MAX_ID: MAX_ID, CONTROLS: CONTROLS, own: own, dict: dict, isInt: isInt, isId: isId,
      isObj: isObj, keysAre: keysAre }) });
  var cjs = typeof module === 'object' && module && module.exports;
  if (cjs) { module.exports = api; }
  // the frame runtime (in a frame document) and drishti_nodes.js (on a page) read it here; defined once, never replaced
  if (G && !G.DrishtiSandboxNodes) { Object.defineProperty(G, 'DrishtiSandboxNodes', { value: api, configurable: false, writable: false }); }
})(typeof globalThis !== 'undefined' ? globalThis : typeof window !== 'undefined' ? window : this);

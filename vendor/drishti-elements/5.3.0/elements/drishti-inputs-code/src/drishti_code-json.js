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
import { tx } from '../../drishti-kernel/src/drishti_index.js';
/* JSON in the code editor: the mode (property, string, number, atom, bracket, error), and what a JSON Schema gives the editor: completion
   of the property names valid at the cursor's path (with the schema's description) and of enum values after a colon, and lint (a parse
   error, then type, required, enum and additionalProperties: false, each with its line). The schema words read are type, properties,
   required, enum, items, additionalProperties, description and a local $ref ("#/$defs/name"); every other word is ignored, and a $ref
   that is not local is never followed (nothing is fetched). Pure: no DOM, no CodeMirror. */

/**
 * The part of a JSON Schema the editor reads for mode json.
 * @typedef {Object} EditorSchema
 * @property {(string|string[])} [type]
 * @property {Object<string, EditorSchema>} [properties]
 * @property {string[]} [required]
 * @property {Array<(string|number|boolean|null)>} [enum]
 * @property {EditorSchema} [items]
 * @property {(boolean|EditorSchema)} [additionalProperties]
 * @property {string} [description]
 * @property {string} [title]
 * @property {string} [$schema]
 * @property {string} [$ref] a local reference (#/$defs/name)
 * @property {Object<string, EditorSchema>} [$defs]
 */

/**
 * The JSON mode: a CodeMirror 5 mode object (startState and token over a StringStream).
 * @returns {{startState: function(): Object, token: function(Object, Object): ?string}}
 */
export function jsonMode() {
  return {
    startState: () => ({}),
    token: (stream) => {
      if (stream.eatSpace()) { return null; }
      if (stream.match(/^"(?:[^"\\]|\\.)*"?/)) { return stream.match(/^\s*:/, false) ? 'property' : 'string'; }
      if (stream.match(/^-?\d+(\.\d+)?([eE][-+]?\d+)?/)) { return 'number'; }
      if (stream.match(/^(true|false|null)\b/)) { return 'atom'; }
      if (stream.match(/^[{}[\]]/)) { return 'bracket'; }
      if (stream.match(/^[,:]/)) { return null; }
      stream.next();
      return 'error';
    }
  };
}

/** @private a schema with a local $ref followed (a bounded number of hops; a remote one is left as it is). */
function resolve(root, s) {
  for (let n = 0; s && typeof s === 'object' && typeof s.$ref === 'string' && n < 20; n++) {
    if (s.$ref.indexOf('#/') !== 0) { return null; }
    s = s.$ref.slice(2).split('/').reduce((o, k) => (o && typeof o === 'object' ? o[k.replace(/~1/g, '/').replace(/~0/g, '~')] : undefined), root);
  }
  return s && typeof s === 'object' ? s : null;
}

/** @private the schema at a path of keys and indices, or null. */
function schemaAt(root, parts) {
  let s = resolve(root, root);
  for (const p of parts) {
    if (!s) { return null; }
    if (typeof p === 'number') { s = resolve(root, Array.isArray(s.items) ? s.items[p] : s.items); } else { s = resolve(root, s.properties && s.properties[p] !== undefined ? s.properties[p] : typeof s.additionalProperties === 'object' ? s.additionalProperties : null); }
  }
  return s;
}

/**
 * Where a cursor is in JSON text: the path to the container it is in, whether a key or a value is expected, the word typed so far and
 * whether that is inside a string. Tolerant: it reads unfinished text.
 * @param {string} text
 * @param {number} offset
 * @returns {{path: Array<(string|number)>, expect: ('key'|'value'), key: ?string, seen: string[], word: string, from: number, inString: boolean, closed: boolean}}
 */
export function jsonContext(text, offset) {
  const stack = [];
  const top = () => stack[stack.length - 1];
  const partOf = (f) => (f.t === 'a' ? f.idx : f.key);
  let i = 0;
  const scalarDone = () => { const f = top(); if (f) { f.state = 'after'; } };
  while (i < offset) {
    const c = text.charAt(i), f = top();
    if (c === ' ' || c === '\n' || c === '\t' || c === '\r') { i++; continue; }
    if (c === '"') {
      let j = i + 1;
      while (j < text.length && text.charAt(j) !== '"' && text.charAt(j) !== '\n') { j += text.charAt(j) === '\\' ? 2 : 1; }
      if (j >= offset) { return finish(stack, text, offset, i + 1, true); }
      const s = text.slice(i + 1, j);
      if (f && f.t === 'o' && f.state === 'key') { f.key = s; f.state = 'colon'; } else { scalarDone(); }
      i = j + 1; continue;
    }
    if (c === ':') { if (f && f.t === 'o') { f.state = 'value'; } i++; continue; }
    if (c === ',') { if (f) { if (f.t === 'o') { if (f.key !== null) { f.seen.push(f.key); } f.key = null; f.state = 'key'; } else { f.idx++; f.state = 'value'; } } i++; continue; }
    if (c === '{' || c === '[') { stack.push({ t: c === '{' ? 'o' : 'a', state: c === '{' ? 'key' : 'value', key: null, idx: 0, seen: [] }); i++; continue; }
    if (c === '}' || c === ']') { stack.pop(); scalarDone(); i++; continue; }
    let j = i; while (j < offset && !/[\s,:{}[\]"]/.test(text.charAt(j))) { j++; }
    if (j >= offset) { return finish(stack, text, offset, i, false); }
    scalarDone(); i = j > i ? j : i + 1;
  }
  return finish(stack, text, offset, offset, false);

  function finish(st, tx, off, from, inString) {
    const f = st[st.length - 1], path = st.slice(0, -1).map(partOf);
    const closed = inString && tx.charAt(off) === '"';
    if (!f) { return { path: [], expect: 'value', key: null, seen: [], word: tx.slice(from, off), from: from, inString: inString, closed: closed }; }
    const key = f.t === 'o' && f.state === 'value' ? f.key : null;
    return { path: path, expect: f.t === 'o' && f.state === 'key' ? 'key' : 'value', key: key, idx: f.t === 'a' ? f.idx : null, container: f.t, seen: f.seen.slice(), word: tx.slice(from, off), from: from, inString: inString, closed: closed };
  }
}

/**
 * Completion at an offset of JSON text, by a schema: the property names valid there (not those already present), or the enum values of
 * the property the cursor is the value of. Entries are CatalogueEntry-shaped ({name, kind, description, insert}) with `from` and `to`
 * (columns of the cursor's line) saying what they replace.
 * @param {Object} schema a JSON Schema (the words read are listed in this file's header)
 * @param {string} text
 * @param {number} offset the cursor's offset in text
 * @returns {Array<{name: string, kind: string, description: string, insert: string, from: number, to: number}>}
 */
export function jsonComplete(schema, text, offset) {
  if (!schema) { return []; }
  const c = jsonContext(text, offset), lineStart = text.lastIndexOf('\n', offset - 1) + 1, from = c.from - lineStart, to = offset - lineStart;
  const word = c.word.toLowerCase();
  if (c.expect === 'key') {
    const s = schemaAt(schema, c.path);
    if (!s || !s.properties) { return []; }
    return Object.keys(s.properties).filter((k) => c.seen.indexOf(k) < 0 && k.toLowerCase().indexOf(word) === 0).map((k) => {
      const d = resolve(schema, s.properties[k]);
      return { name: k, kind: 'property', description: d && d.description ? String(d.description) : (d && d.type ? String(d.type) : ''), insert: c.inString ? k + (c.closed ? '' : '"') : JSON.stringify(k), from: from, to: to };
    });
  }
  const parts = c.key !== null ? c.path.concat([c.key]) : c.container === 'a' ? c.path.concat([c.idx]) : null;
  const s = parts ? schemaAt(schema, parts) : schemaAt(schema, []);
  if (!s || !Array.isArray(s.enum)) { return []; }
  return s.enum.filter((v) => String(v).toLowerCase().indexOf(word.replace(/^"/, '')) === 0 || !word).map((v) => {
    const str = typeof v === 'string';
    return { name: String(v), kind: 'value', description: s.description ? String(s.description) : '', insert: str ? (c.inString ? v + (c.closed ? '' : '"') : JSON.stringify(v)) : JSON.stringify(v), from: from, to: to };
  });
}

/** @private the JSON text read with the offsets of every value and key (an error says where it stopped). */
function parseJson(text) {
  const pos = new Map();
  let i = 0, depth = 0;
  const fail = (m, at) => { const e = new Error(m); e.offset = at === undefined ? i : at; throw e; };
  const ws = () => { while (i < text.length && /\s/.test(text.charAt(i))) { i++; } };
  const key = (p) => JSON.stringify(p);
  const value = (p) => {
    ws();
    const start = i, c = text.charAt(i);
    let v;
    if (++depth > 200) { fail('Too deeply nested'); }
    if (c === '{') {
      i++; v = {}; ws();
      if (text.charAt(i) === '}') { i++; } else {
        for (;;) {
          ws();
          if (text.charAt(i) !== '"') { fail('A property name in double quotes is expected'); }
          const ks = i, k = str(); ws();
          if (text.charAt(i) !== ':') { fail('A colon is expected after the property name'); }
          i++;
          const cp = p.concat([k]);
          pos.set(key(cp) + '#key', { start: ks, end: ks + JSON.stringify(k).length });
          v[k] = value(cp); ws();
          if (text.charAt(i) === ',') { i++; continue; }
          if (text.charAt(i) === '}') { i++; break; }
          fail('A comma or a closing brace is expected');
        }
      }
    } else if (c === '[') {
      i++; v = []; ws();
      if (text.charAt(i) === ']') { i++; } else {
        for (;;) {
          v.push(value(p.concat([v.length]))); ws();
          if (text.charAt(i) === ',') { i++; continue; }
          if (text.charAt(i) === ']') { i++; break; }
          fail('A comma or a closing bracket is expected');
        }
      }
    } else if (c === '"') { v = str(); } else {
      const m = /^(-?\d+(\.\d+)?([eE][-+]?\d+)?|true|false|null)/.exec(text.slice(i));
      if (!m) { fail(i >= text.length ? 'The text ends too soon' : 'A value is expected here'); }
      v = JSON.parse(m[0]); i += m[0].length;
    }
    depth--;
    pos.set(key(p), { start: start, end: i });
    return v;
  };
  const str = () => {
    const s = i; i++;
    while (i < text.length && text.charAt(i) !== '"') { if (text.charAt(i) === '\n') { fail('A string cannot run over a line', s); } i += text.charAt(i) === '\\' ? 2 : 1; }
    if (i >= text.length) { fail('A string is not closed', s); }
    i++;
    try { return JSON.parse(text.slice(s, i)); } catch (e) { return fail('A bad escape in a string', s); }
  };
  try {
    const v = value([]); ws();
    if (i < text.length) { fail('Text after the end of the value'); }
    return { ok: true, value: v, pos: pos, key: key };
  } catch (e) { return { ok: false, error: { message: e.message, offset: e.offset === undefined ? i : e.offset } }; }
}

/** @private line (1-based) and columns of an offset range. */
function place(text, start, end) {
  const before = text.slice(0, start), line = before.split('\n').length, ls = before.lastIndexOf('\n') + 1, le = text.indexOf('\n', start), lineEnd = le < 0 ? text.length : le;
  return { line: line, from: start - ls, to: Math.max(start - ls + 1, Math.min(end, lineEnd) - ls) };
}

const typeOf = (v) => (v === null ? 'null' : Array.isArray(v) ? 'array' : typeof v === 'number' ? (Number.isInteger(v) ? 'integer' : 'number') : typeof v);

/**
 * The problems of JSON text: a parse error (with its line), then, when a schema is given, type, required, enum and additionalProperties:
 * false, each with its line. Blank text has none. Shaped as the editor's LintProblem.
 * @param {?Object} schema a JSON Schema, or none (a parse check only)
 * @param {string} text
 * @returns {Array<{line: number, from: number, to: number, severity: string, message: string}>}
 */
export function jsonLint(schema, text) {
  if (!String(text).trim()) { return []; }
  const r = parseJson(String(text));
  if (!r.ok) { const p = place(text, Math.min(r.error.offset, text.length), r.error.offset + 1); return [{ line: p.line, from: p.from, to: p.to, severity: 'error', message: r.error.message }]; }
  if (!schema) { return []; }
  const out = [], at = (parts, sub) => r.pos.get(r.key(parts) + (sub || '')) || r.pos.get(r.key([])) || { start: 0, end: 1 };
  const say = (parts, message, sub) => { if (out.length < 200) { const a = at(parts, sub), p = place(text, a.start, a.end); out.push({ line: p.line, from: p.from, to: p.to, severity: 'error', message: message }); } };
  const name = (parts) => (parts.length ? parts.map((k, n) => (typeof k === 'number' ? '[' + k + ']' : (n ? '.' : '') + k)).join('') : 'the root');
  const walk = (s, v, parts) => {
    s = resolve(schema, s);
    if (!s || out.length >= 200) { return; }
    const actual = typeOf(v);
    if (s.type !== undefined) {
      const want = [].concat(s.type);
      if (want.indexOf(actual) < 0 && !(actual === 'integer' && want.indexOf('number') >= 0)) { say(parts, name(parts) + tx(' must be ') + want.join(tx(' or ')) + tx(', not ') + actual); return; }
    }
    if (Array.isArray(s.enum) && !s.enum.some((e) => JSON.stringify(e) === JSON.stringify(v))) { say(parts, name(parts) + tx(' must be one of ') + s.enum.map((e) => JSON.stringify(e)).join(', ')); }
    if (actual === 'object') {
      (Array.isArray(s.required) ? s.required : []).forEach((k) => { if (!Object.prototype.hasOwnProperty.call(v, k)) { say(parts, name(parts) + tx(' needs "') + k + '"'); } });
      Object.keys(v).forEach((k) => {
        const own = s.properties && Object.prototype.hasOwnProperty.call(s.properties, k);
        if (own) { walk(s.properties[k], v[k], parts.concat([k])); } else if (s.additionalProperties === false) { say(parts.concat([k]), '"' + k + tx('" is not allowed in ') + name(parts), '#key'); } else if (s.additionalProperties && typeof s.additionalProperties === 'object') { walk(s.additionalProperties, v[k], parts.concat([k])); }
      });
    } else if (actual === 'array' && s.items) { v.forEach((x, n) => walk(Array.isArray(s.items) ? s.items[n] : s.items, x, parts.concat([n]))); }
  };
  walk(schema, r.value, []);
  return out;
}

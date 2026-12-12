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
/* YAML written from plain values (block maps and lists, keys in their order, strings quoted only when they must be, text over several
   lines as a | block), and the lines each path of a YAML text spans, read from its tree (drishti_yaml-read.js), so a designer can
   highlight the selected item's lines and say which item a line belongs to. A path is written as drishti-inputs writes one:
   pages[0].visuals[2].title. A host whose server writes the YAML uses only the ranges; one without a server writes it here. */
import { parseYamlTree } from './drishti_yaml-read.js';
import { isObject } from '../../drishti-kernel/src/drishti_index.js';

const PLAIN = /^[A-Za-z_/$(][^\n#{}[\],"'`]*$/;
const RESERVED = /^(true|false|null|yes|no|on|off|~|-?\d+(\.\d+)?([eE][-+]?\d+)?)$/i;

/**
 * A scalar as YAML.
 * @param {*} v
 * @returns {string}
 */
export function yamlScalar(v) {
  if (v === null || v === undefined) { return 'null'; }
  if (typeof v === 'boolean' || typeof v === 'number') { return String(v); }
  const s = String(v);
  if (s && PLAIN.test(s) && !RESERVED.test(s) && !/\s$/.test(s) && s.indexOf(': ') < 0 && !/:$/.test(s)) { return s; }
  return JSON.stringify(s);
}

/**
 * Plain values as block YAML.
 * @param {*} value an object, a list or a scalar
 * @param {{indent: number}} [o] spaces per level (default 2)
 * @returns {string} the text, ending with a new line
 */
export function dumpYaml(value, o) {
  const step = (o && o.indent) || 2, out = [];
  const pad = (n) => ' '.repeat(n);
  const empty = (v) => (Array.isArray(v) && !v.length) || (isObject(v) && !Object.keys(v).length);
  const inline = (v) => (Array.isArray(v) ? '[]' : '{}');
  function block(s, ind) { s.replace(/\n$/, '').split('\n').forEach((l) => out.push(l ? pad(ind) + l : '')); }
  function map(obj, ind, firstPrefix) {
    Object.keys(obj).forEach((k, i) => {
      const lead = i === 0 && firstPrefix !== undefined ? firstPrefix : pad(ind), v = obj[k], key = yamlScalar(k);
      if (empty(v)) { out.push(lead + key + ': ' + inline(v)); }
      else if (isObject(v)) { out.push(lead + key + ':'); map(v, ind + step); }
      else if (Array.isArray(v)) { out.push(lead + key + ':'); seq(v, ind + step); }
      else if (typeof v === 'string' && v.indexOf('\n') >= 0) { out.push(lead + key + ': |' + (/\n$/.test(v) ? '' : '-')); block(v, ind + step); }
      else { out.push(lead + key + ': ' + yamlScalar(v)); }
    });
  }
  function seq(list, ind) {
    list.forEach((v) => {
      if (empty(v)) { out.push(pad(ind) + '- ' + inline(v)); }
      else if (isObject(v)) { map(v, ind + 2, pad(ind) + '- '); }
      else if (Array.isArray(v)) { out.push(pad(ind) + '-'); seq(v, ind + step); }
      else if (typeof v === 'string' && v.indexOf('\n') >= 0) { out.push(pad(ind) + '- |' + (/\n$/.test(v) ? '' : '-')); block(v, ind + step); }
      else { out.push(pad(ind) + '- ' + yamlScalar(v)); }
    });
  }
  if (isObject(value)) { if (empty(value)) { return '{}\n'; } map(value, 0); } else if (Array.isArray(value)) { if (!value.length) { return '[]\n'; } seq(value, 0); } else { out.push(yamlScalar(value)); }
  return out.join('\n') + '\n';
}

/**
 * The lines (0-based, first and last) each path of a YAML text spans, from its tree: every key of a map and every item of a list.
 * @param {string} text
 * @returns {Map<string, [number, number]>} path -> [first line, last line]
 */
export function yamlRanges(text) {
  const lines = String(text || '').split('\n'), root = parseYamlTree(text), out = new Map();
  let last = lines.length - 1;
  while (last > 0 && !lines[last].trim()) { last--; }
  const startOf = (n) => (n && n.line !== undefined ? n.line : null);
  function walk(node, path, endLine) {
    if (!node || node.t === 'scalar') { return; }
    if (node.t === 'map') {
      node.entries.forEach((e, i) => {
        const next = node.entries[i + 1], to = next ? next.line - 1 : endLine, p = path ? path + '.' + e.key : String(e.key);
        out.set(p, [e.line, trimEnd(e.line, to)]);
        walk(e.value, p, to);
      });
    } else if (node.t === 'seq') {
      node.items.forEach((it, i) => {
        if (!it) { return; }
        const next = node.items.slice(i + 1).find((x) => x && startOf(x) !== null), to = next ? next.line - 1 : endLine, p = path + '[' + i + ']';
        out.set(p, [it.line, trimEnd(it.line, to)]);
        walk(it, p, to);
      });
    }
  }
  function trimEnd(from, to) { while (to > from && (!lines[to] || !lines[to].trim() || /^\s*#/.test(lines[to]))) { to--; } return to; }
  walk(root, '', last);
  return out;
}

/**
 * The deepest path whose lines hold a line (the item a click in the YAML belongs to), or ''.
 * @param {Map<string, [number, number]>} ranges from yamlRanges
 * @param {number} line 0-based
 * @param {function(string): boolean} [only] only paths this accepts (a designer's items: "pages[0].visuals[2]")
 * @returns {string}
 */
export function pathAtLine(ranges, line, only) {
  let best = '', size = Infinity;
  ranges.forEach((r, p) => { if (r[0] <= line && line <= r[1] && (!only || only(p)) && (r[1] - r[0] < size || (r[1] - r[0] === size && p.length > best.length))) { best = p; size = r[1] - r[0]; } });
  return best;
}

/* ---- patch primitives -------------------------------------------------------------------------------------------------------------------
   A designer changes a document by patching the TEXT RANGES of the item it touches, never by dumping the whole document again: the bytes of every
   other line (comments, key order, quoting, the line ending of each line, a BOM, a missing final newline) stay as they were. dumpYaml writes only the
   NEW node (an inserted item, a new value), indented to its place. The five primitives take the text and answer {text} or {error} (the error in
   words; the text is never half-patched):
     setKey(text, path, key, value)     the value of `key` in the map at `path` ('' = the document); added at the end of the map when it is not there
     removeKey(text, path, key)
     insertItem(text, listPath, at, value)   the new item of the list at `listPath`, before item `at` (at = length: at the end); a missing list is made
     removeItem(text, listPath, at)
     moveItem(text, listPath, from, to)      the item `from` ends up at index `to` of the list
   insertItemText / setKeyText take the lines already written (a host that writes its items in its own style). Block style only: a target written in flow
   style ({ } or [ ]), an anchor or an alias on a touched line and a text of several documents are refused in words ("edit it in Advanced"). */

const ADVANCED = ' (edit it in Advanced)';
const ANCHOR = /(^|[\s:,[{-])[&*][A-Za-z0-9_-]+(\s|$)/;

/* The document as lines, each with its own ending: {bom, lines, eols, noFinal, eol}. */
function openDoc(text) {
  const t = String(text === undefined || text === null ? '' : text), bom = t.charCodeAt(0) === 0xFEFF ? '﻿' : '';
  const raw = t.slice(bom.length).split('\n'), noFinal = t.length > bom.length && raw[raw.length - 1] !== '';
  if (raw[raw.length - 1] === '') { raw.pop(); }
  const lines = [], eols = [];
  raw.forEach((l, i) => { const cr = l.endsWith('\r'); lines.push(cr ? l.slice(0, -1) : l); eols.push(i === raw.length - 1 && noFinal ? '' : cr ? '\r\n' : '\n'); });
  return { bom, lines, eols, noFinal, eol: eols.find((e) => e) || '\n' };
}
function splice(d, at, del, items) {
  d.lines.splice(at, del, ...items);
  d.eols.splice(at, del, ...items.map(() => d.eol));
}
function closeDoc(d) { return d.bom + d.lines.map((l, i) => l + (i === d.lines.length - 1 && d.noFinal ? '' : d.eols[i] || d.eol)).join(''); }

function segments(path) {
  const out = [], re = /([^.[\]]+)|\[(\d+)\]/g;
  let m;
  while ((m = re.exec(path || ''))) { out.push(m[2] !== undefined ? Number(m[2]) : m[1]); }
  return out;
}
function nodeAt(root, path) {
  let cur = root;
  for (const s of segments(path)) {
    if (!cur) { return undefined; }
    if (typeof s === 'number') { cur = cur.t === 'seq' ? cur.items[s] : undefined; } else { const e = cur.t === 'map' ? cur.entries.find((x) => x.key === s) : undefined; cur = e ? e.value : undefined; }
  }
  return cur;
}
/* The text the primitives work on: refused when it cannot be patched by lines. */
function readDoc(text) {
  const d = openDoc(text);
  if (d.lines.some((l, i) => i > 0 && /^(---|\.\.\.)(\s|$)/.test(l)) || (d.lines.length && /^\.\.\.(\s|$)/.test(d.lines[0]))) { return { error: 'this text has more than one YAML document' + ADVANCED }; }
  const flat = d.lines.join('\n');
  return { d, root: parseYamlTree(flat), ranges: yamlRanges(flat) };
}
const refuse = (what) => ({ error: what + ADVANCED });
function anchored(d, a, b) {
  for (let i = a; i <= b && i < d.lines.length; i++) { if (ANCHOR.test(d.lines[i].replace(/(^|\s)#.*$/, ''))) { return true; } }
  return false;
}
const indentOf = (l) => l.length - l.replace(/^ +/, '').length;
const emptyFlow = (n) => n && n.flow && ((n.t === 'map' && !n.entries.length) || (n.t === 'seq' && !n.items.length));
function dumpLines(value) { return dumpYaml(value).replace(/\n$/, '').split('\n'); }
function lastLine(d, to) { let e = Math.min(to, d.lines.length - 1); while (e > 0 && !d.lines[e].trim()) { e--; } return e; }

/**
 * setKey with the lines already written (`key: value` and what follows, at column 0): a host that writes its values in its own style.
 * @param {string} text
 * @param {string} path the map ('' = the document), written as yamlRanges writes one: pages[0].panels[1]
 * @param {string} key
 * @param {string[]} lines
 * @returns {{text: string}|{error: string}}
 */
export function setKeyText(text, path, key, lines) {
  const r = readDoc(text);
  if (r.error) { return r; }
  const { d, root, ranges } = r, at = path || '', map = at ? nodeAt(root, at) : root;
  if (!map || map.t !== 'map') { return refuse('there is no mapping at ' + (at || 'the top of the document')); }
  if (map.flow && !emptyFlow(map)) { return refuse(at + ' is written inline ({ })'); }
  const p = (k) => (at ? at + '.' + k : String(k)), hit = map.entries.find((e) => e.key === key);
  const col = map.entries.length && !map.flow ? map.entries[0].ch : at ? (ranges.get(at) ? indentOf(d.lines[ranges.get(at)[0]]) + 2 : 2) : 0;
  const pad = ' '.repeat(col), block = lines.map((l) => (l ? pad + l : l));
  if (hit) {
    const [a, b] = ranges.get(p(key));
    if (anchored(d, a, b)) { return refuse('the line of ' + key + ' holds an anchor or an alias'); }
    block[0] = d.lines[a].slice(0, hit.ch) + block[0].slice(col);               // a key that opens a list item keeps its dash: "- key: v"
    splice(d, a, b - a + 1, block);
    return { text: closeDoc(d) };
  }
  if (emptyFlow(map)) {                                                         // key: {} becomes a block holding the key
    const [a] = ranges.get(at);
    d.lines[a] = d.lines[a].replace(/\s*\{\s*\}\s*(#.*)?$/, (m, c) => (c ? ' ' + c : ''));
    splice(d, a + 1, 0, lines.map((l) => (l ? ' '.repeat(indentOf(d.lines[a]) + 2) + l : l)));
    return { text: closeDoc(d) };
  }
  if (!map.entries.length) { splice(d, at ? ranges.get(at)[0] + 1 : d.lines.length, 0, block); return { text: closeDoc(d) }; }
  const end = lastLine(d, ranges.get(p(map.entries[map.entries.length - 1].key))[1]);
  splice(d, end + 1, 0, block);
  return { text: closeDoc(d) };
}

/**
 * The value of a key of a map, patched into the text: the key's own lines are replaced, or the key is added at the end of the map; every other line keeps its bytes (line endings, BOM, a missing final newline).
 * @param {string} text
 * @param {string} path the map ('' = the document)
 * @param {string} key
 * @param {*} value plain values; only this node is written
 * @returns {{text: string}|{error: string}} the error in words ("edit it in Advanced") when the target is written in flow style, holds an anchor or the text has several documents
 */
export function setKey(text, path, key, value) {
  return setKeyText(text, path, key, dumpLines({ [key]: value }));
}

/**
 * A key of a map taken out of the text (its lines only).
 * @param {string} text
 * @param {string} path the map ('' = the document)
 * @param {string} key
 * @returns {{text: string}|{error: string}}
 */
export function removeKey(text, path, key) {
  const r = readDoc(text);
  if (r.error) { return r; }
  const { d, root, ranges } = r, at = path || '', map = at ? nodeAt(root, at) : root;
  if (!map || map.t !== 'map') { return refuse('there is no mapping at ' + (at || 'the top of the document')); }
  if (map.flow) { return refuse(at + ' is written inline ({ })'); }
  const hit = map.entries.find((e) => e.key === key);
  if (!hit) { return { error: key + ' is not in ' + (at || 'the document') }; }
  const [a, b] = ranges.get(at ? at + '.' + key : key);
  if (anchored(d, a, b)) { return refuse('the line of ' + key + ' holds an anchor or an alias'); }
  if (map.entries.length === 1 && at) { return refuse(key + ' is the only key of ' + at); }
  if (d.lines[a].slice(0, hit.ch).includes('-')) { return refuse(key + ' opens a list item'); }
  splice(d, a, b - a + 1, []);
  return { text: closeDoc(d) };
}

/* The list at a path: its block lines. {node, items:[{from,to}], empty, dash} or {error} (or {missing} when `make`). */
function listAt(r, listPath, make) {
  const { d, root, ranges } = r, node = nodeAt(root, listPath);
  if (!node) { return make ? { missing: true } : { error: 'there is no list at ' + listPath }; }
  if (node.t !== 'seq') { return refuse(listPath + ' is not a list'); }
  if (node.flow && !emptyFlow(node)) { return refuse(listPath + ' is written inline ([ ])'); }
  const items = node.items.map((_, i) => { const [a, b] = ranges.get(listPath + '[' + i + ']'); return { from: a, to: lastLine(d, b) }; });
  return { node, items, empty: !!node.flow, dash: node.items.length && !node.flow ? node.ch : null };
}

/**
 * insertItem with the item's lines already written (the first starts with "- "), at column 0: a host that writes its items in its own style.
 * @param {string} text
 * @param {string} listPath
 * @param {number} at
 * @param {string[]} lines
 * @returns {{text: string}|{error: string}}
 */
export function insertItemText(text, listPath, at, lines) {
  const r = readDoc(text);
  if (r.error) { return r; }
  const { d, ranges } = r, l = listAt(r, listPath, true);
  if (l.error) { return l; }
  if (l.missing) {                                                              // the list does not exist: made at the end of its map
    const cut = segments(listPath), key = cut.pop();
    if (typeof key !== 'string') { return { error: 'there is no list at ' + listPath }; }
    const parent = cut.reduce((p, s) => p + (typeof s === 'number' ? '[' + s + ']' : (p ? '.' : '') + s), '');
    return setKeyText(text, parent, key, [key + ':', ...lines.map((x) => (x ? '  ' + x : x))]);
  }
  if (at < 0 || at > l.items.length) { return { error: 'there is no place ' + at + ' in ' + listPath + ' (it has ' + l.items.length + ' items)' }; }
  const keyLine = ranges.get(listPath), host = keyLine ? keyLine[0] : -1;
  const dash = l.dash !== null ? l.dash : (keyLine ? indentOf(d.lines[host]) + 2 : 0), pad = ' '.repeat(dash), block = lines.map((x) => (x ? pad + x : x));
  if (l.empty) {                                                                // key: [] becomes a block list
    d.lines[host] = d.lines[host].replace(/\s*\[\s*\]\s*(#.*)?$/, (m, c) => (c ? ' ' + c : ''));
    splice(d, host + 1, 0, block);
  } else if (at === 0) { splice(d, l.items[0].from, 0, block); } else { splice(d, l.items[at - 1].to + 1, 0, block); }
  return { text: closeDoc(d) };
}

/**
 * A new item put into a block list of the text, before item `at` (at = the length: at the end); a list that is not there yet is made, an empty `[]` becomes a block list.
 * @param {string} text
 * @param {string} listPath the list, written as yamlRanges writes one: pages[0].panels
 * @param {number} at
 * @param {*} value plain values; only this node is written, indented to its place
 * @returns {{text: string}|{error: string}}
 */
export function insertItem(text, listPath, at, value) {
  return insertItemText(text, listPath, at, dumpLines([value]));
}

/**
 * An item of a block list taken out of the text (its lines only).
 * @param {string} text
 * @param {string} listPath
 * @param {number} at
 * @returns {{text: string}|{error: string}}
 */
export function removeItem(text, listPath, at) {
  const r = readDoc(text), l = r.error ? r : listAt(r, listPath, false);
  if (l.error) { return l; }
  if (l.empty || !l.items[at]) { return { error: 'there is no item ' + at + ' in ' + listPath }; }
  const { from, to } = l.items[at];
  if (anchored(r.d, from, to)) { return refuse('item ' + at + ' of ' + listPath + ' holds an anchor or an alias'); }
  splice(r.d, from, to - from + 1, []);
  return { text: closeDoc(r.d) };
}

/**
 * An item of a block list moved so it ends at index `to`: its lines are cut and put back, nothing else is touched.
 * @param {string} text
 * @param {string} listPath
 * @param {number} from
 * @param {number} to
 * @returns {{text: string}|{error: string}}
 */
export function moveItem(text, listPath, from, to) {
  const r = readDoc(text), l = r.error ? r : listAt(r, listPath, false);
  if (l.error) { return l; }
  if (l.empty || !l.items[from]) { return { error: 'there is no item ' + from + ' in ' + listPath }; }
  if (to < 0 || to >= l.items.length) { return { error: 'there is no place ' + to + ' in ' + listPath }; }
  if (from === to) { return { text: String(text) }; }
  const { d } = r, a = l.items[from];
  if (anchored(d, a.from, a.to)) { return refuse('item ' + from + ' of ' + listPath + ' holds an anchor or an alias'); }
  const block = d.lines.slice(a.from, a.to + 1), target = to < from ? l.items[to].from : l.items[to].to + 1;   // before the item now at `to`, or after it
  if (to > from) { splice(d, target, 0, block); splice(d, a.from, a.to - a.from + 1, []); } else { splice(d, a.from, a.to - a.from + 1, []); splice(d, target, 0, block); }
  return { text: closeDoc(d) };
}

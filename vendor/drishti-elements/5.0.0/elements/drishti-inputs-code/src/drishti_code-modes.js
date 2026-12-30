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
/* The code editor's languages: Rachana expressions (functions, fields in brackets, $paths and @names, strings, numbers, operators,
   and, or, not, if, then, else, true, false, null, comments after //), Rachana YAML (keys, the Rachana-EL markers, F1 to F12) and
   Python (CodeMirror's vendored mode, loaded when asked). A mode here is a CodeMirror 5 mode object (startState and token over a
   StringStream); MiniStream is a stream of one line with the same methods, so tokens() highlights text without CodeMirror (the diff
   view, a read-only snippet) and the modes are tested in Node. */

import { jsonMode } from './drishti_code-json.js';

const RACHANA_WORDS = /^(and|or|not|if|then|else|in|is|between|case|when|end)\b/i;
const ATOMS = /^(true|false|null)\b/i;

/**
 * The Rachana expression mode.
 * @returns {{startState: function(): Object, token: function(Object, Object): ?string, lineComment: string}}
 */
export function rachanaMode() {
  return {
    startState: () => ({ inString: null }),
    token: (stream, state) => {
      if (state.inString) {
        while (!stream.eol()) { const ch = stream.next(); if (ch === '\\') { stream.next(); } else if (ch === state.inString) { state.inString = null; break; } }
        return 'string';
      }
      if (stream.eatSpace()) { return null; }
      if (stream.match('//')) { stream.skipToEnd(); return 'comment'; }
      const ch = stream.peek();
      if (ch === '"' || ch === '\'') { stream.next(); state.inString = ch; return rachanaMode().token(stream, state) || 'string'; }
      if (stream.match(/^\[[^\]]*\]?/)) { return 'variable-2'; }
      if (stream.match(/^[$@][\w.[\]?-]*/)) { return 'variable-2'; }
      if (stream.match(/^-?(\d+\.?\d*|\.\d+)(e[-+]?\d+)?(%|bp|k|m|bn)?\b/i)) { return 'number'; }
      if (stream.match(ATOMS)) { return 'atom'; }
      if (stream.match(/^[A-Za-z_][\w.]*(?=\s*\()/)) { return 'builtin'; }
      if (stream.match(RACHANA_WORDS)) { return 'keyword'; }
      if (stream.match(/^[A-Za-z_][\w.]*/)) { return 'variable'; }
      if (stream.match(/^(<=|>=|<>|!=|==|&&|\|\||[-+*/^%=<>!])/)) { return 'operator'; }
      if (stream.match(/^[()[\]{},]/)) { return 'bracket'; }
      stream.next();
      return 'error';
    },
    lineComment: '//'
  };
}

/**
 * The Rachana YAML mode: comments, keys, quoted strings, numbers, booleans, the Rachana-EL markers ($, @, #index), F1 to F12.
 * @returns {{startState: function(): Object, token: function(Object, Object): ?string, lineComment: string}}
 */
export function yamlMode() {
  return {
    startState: () => ({ inValue: false }),
    token: (stream, state) => {
      if (stream.sol()) { state.inValue = false; }
      if (stream.eatSpace()) { return null; }
      if (stream.peek() === '#' && !stream.match(/^#index/, false)) { stream.skipToEnd(); return 'comment'; }
      if (stream.match(/^"(?:[^"\\]|\\.)*"?/) || stream.match(/^'(?:[^']|'')*'?/)) { return 'string'; }
      if (!state.inValue && stream.match(/^[\w.-]+(?=\s*:)/)) { return 'keyword'; }
      if (stream.match(/^:/)) { state.inValue = true; return 'operator'; }
      if (stream.match(/^[-[\]{},|>]/)) { return 'bracket'; }
      if (stream.match(/^(true|false|null|yes|no)\b/)) { return 'atom'; }
      if (stream.match(/^-?\d+(\.\d+)?\b/)) { return 'number'; }
      if (stream.match(/^[$@][\w.[\]?-]*/) || stream.match(/^#index/)) { return 'variable-2'; }
      if (stream.match(/^F([1-9]|1[0-2])\b/)) { return 'def'; }
      if (stream.match(/^[A-Za-z_][\w-]*/)) { return null; }
      stream.next();
      return null;
    },
    lineComment: '#'
  };
}

/**
 * A compact JavaScript and HTML mode for the Playground's editors: comments, strings, keywords, numbers, tags.
 * @returns {Object} a CodeMirror mode
 */
export function scriptMode() {
  const KEYWORDS = /^(const|let|var|function|return|if|else|for|while|new|class|extends|import|from|export|await|async|try|catch|throw|typeof|null|true|false|this)\b/;
  return {
    startState: () => ({ block: false, tag: false }),
    token: (stream, state) => {
      if (state.block) { if (stream.match(/^.*?\*\//)) { state.block = false; } else { stream.skipToEnd(); } return 'comment'; }
      if (stream.eatSpace()) { return null; }
      if (stream.match(/^\/\*/)) { state.block = true; return 'comment'; }
      if (stream.match(/^\/\/.*/) || stream.match(/^<!--.*?-->/)) { return 'comment'; }
      if (stream.match(/^<\/?[A-Za-z][\w-]*/)) { state.tag = true; return 'tag'; }
      if (state.tag && stream.match(/^\/?>/)) { state.tag = false; return 'tag'; }
      if (stream.match(/^"(?:[^"\\]|\\.)*"?/) || stream.match(/^'(?:[^'\\]|\\.)*'?/) || stream.match(/^`[^`]*`?/)) { return 'string'; }
      if (stream.match(KEYWORDS)) { return 'keyword'; }
      if (stream.match(/^-?\d+(\.\d+)?\b/)) { return 'number'; }
      if (stream.match(/^[{}()[\],;]/)) { return 'bracket'; }
      if (stream.match(/^[A-Za-z_$][\w$]*/)) { return null; }
      stream.next();
      return null;
    },
    lineComment: '//'
  };
}

/** The built-in languages by name: the CodeMirror mode each is, and whether it is ours (defined here) or vendored (loaded). Frozen: a host's own languages are added by registerMode and read with modes(). */
export const MODES = Object.freeze({
  rachana: { cm: 'drishti-rachana', ours: rachanaMode },
  yaml: { cm: 'rachana-yaml', ours: yamlMode },
  json: { cm: 'drishti-json', ours: jsonMode },
  python: { cm: 'python', vendor: 'vendor/codemirror/mode/python/python.js' },
  javascript: { cm: 'drishti-script', ours: scriptMode },
  html: { cm: 'drishti-script', ours: scriptMode },
  text: { cm: null }
});

const EXTRA = new Map();

/**
 * A language of the host's, added beside the built-in ones: a name, the CodeMirror mode name it is (`cm`), and either `ours` (a function
 * that makes a CodeMirror 5 mode object: startState and token over a StringStream, so tokens() and the diff view highlight it too) or
 * `vendor` (a path under vendor/ of a mode file the host serves). The library knows no language but its own built-ins: a host's language
 * (a policy language, a query language) is registered here, never built in. A built-in name cannot be taken.
 * @param {string} name lower-case letters, digits and dashes, starting with a letter
 * @param {{cm: string, ours: (function(): Object), vendor: string, label: string}} def
 * @returns {function(): void} takes the language away again
 * @throws {Error} when the name is a built-in one or not a name, or the definition has no `cm` and no `ours`
 * @example
 * // A small policy language of the host's: keywords permit, forbid, when and unless.
 * registerMode('policy', { cm: 'host-policy', label: 'Policy', ours: () => ({
 *   startState: () => ({}),
 *   token: (stream) => { if (stream.eatSpace()) { return null; } if (stream.match(/^(permit|forbid|when|unless)\b/)) { return 'keyword'; }
 *     if (stream.match('//')) { stream.skipToEnd(); return 'comment'; } stream.next(); return null; }
 * }) });
 * new CodeEditor(host, { mode: 'policy', value: 'permit (principal, action, resource);' });
 */
export function registerMode(name, def) {
  if (!/^[a-z][a-z0-9-]*$/.test(String(name))) { throw new Error('registerMode: "' + name + '" is not a language name (lower-case letters, digits and dashes)'); }
  if (Object.prototype.hasOwnProperty.call(MODES, name)) { throw new Error('registerMode: ' + name + ' is a built-in language and cannot be taken'); }
  if (!def || typeof def.cm !== 'string' || !def.cm || (typeof def.ours !== 'function' && typeof def.vendor !== 'string')) { throw new Error('registerMode: ' + name + ' needs cm (a mode name) and ours (a function) or vendor (a path)'); }
  EXTRA.set(name, Object.freeze({ cm: def.cm, ours: def.ours, vendor: def.vendor, label: def.label || name }));
  return () => { EXTRA.delete(name); };
}

/**
 * Every language now: the built-in ones and the host's registered ones (a fresh object each time).
 * @returns {Object<string, {cm: ?string, ours: (function(): Object|undefined), vendor: (string|undefined), label: (string|undefined)}>}
 */
export function modes() {
  const out = Object.assign({}, MODES);
  EXTRA.forEach((v, k) => { out[k] = v; });
  return out;
}

/**
 * Defines our modes on a CodeMirror (once each), the host's registered ones too.
 * @param {Object} CM the CodeMirror global
 * @returns {void}
 */
export function defineModes(CM) {
  const all = modes();
  Object.keys(all).forEach((k) => { const m = all[k]; if (m.ours && !(CM.modes && CM.modes[m.cm] && CM.modes[m.cm].drishti)) { const f = () => m.ours(); f.drishti = true; CM.defineMode(m.cm, f); CM.modes[m.cm].drishti = true; } });
}

/**
 * A stream over one line with CodeMirror's StringStream methods (what a mode's token reads).
 */
export class MiniStream {
  /**
   * @param {string} line
   */
  constructor(line) { this.string = line; this.pos = 0; this.start = 0; }

  /**
   * At the line's start.
   * @returns {boolean}
   */
  sol() { return this.pos === 0; }

  /**
   * At the line's end.
   * @returns {boolean}
   */
  eol() { return this.pos >= this.string.length; }

  /**
   * The next character, not taken.
   * @returns {?string}
   */
  peek() { return this.string.charAt(this.pos) || undefined; }

  /**
   * Takes the next character.
   * @returns {?string}
   */
  next() { return this.pos < this.string.length ? this.string.charAt(this.pos++) : undefined; }

  /**
   * Takes white space.
   * @returns {boolean} whether any was taken
   */
  eatSpace() { const s = this.pos; while (/[\s ]/.test(this.string.charAt(this.pos)) && this.pos < this.string.length) { this.pos++; } return this.pos > s; }

  /**
   * Takes the rest of the line.
   * @returns {void}
   */
  skipToEnd() { this.pos = this.string.length; }

  /**
   * Takes text that matches (a string or a regular expression anchored with ^), unless consume is false.
   * @param {(string|RegExp)} pattern
   * @param {boolean} [consume=true]
   * @returns {*} the match, or false/null
   */
  match(pattern, consume) {
    if (typeof pattern === 'string') {
      const ok = this.string.substr(this.pos, pattern.length) === pattern;
      if (ok && consume !== false) { this.pos += pattern.length; }
      return ok;
    }
    const m = this.string.slice(this.pos).match(pattern);
    if (m && m.index > 0) { return null; }
    if (m && consume !== false) { this.pos += m[0].length; }
    return m;
  }

  /**
   * The text taken since the token started.
   * @returns {string}
   */
  current() { return this.string.slice(this.start, this.pos); }
}

/**
 * Text as tokens by one of our modes, line by line: [{text, style}] per line (style null for plain text).
 * @param {string} lang a built-in or registered language with a mode of ours (python and text come back plain)
 * @param {string} text
 * @returns {Array<Array<{text: string, style: ?string}>>}
 */
export function tokens(lang, text) {
  const def = modes()[lang], m = def && def.ours ? def.ours() : null;
  const state = m ? m.startState() : null;
  return String(text).split('\n').map((line) => {
    if (!m) { return [{ text: line, style: null }]; }
    const s = new MiniStream(line), out = [];
    let guard = 0;
    while (!s.eol() && guard++ < 10000) {
      s.start = s.pos;
      const style = m.token(s, state);
      if (s.pos === s.start) { s.next(); }
      const t = s.current(), last = out[out.length - 1];
      if (last && last.style === (style || null)) { last.text += t; } else { out.push({ text: t, style: style || null }); }
    }
    return out;
  });
}

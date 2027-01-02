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
/* The gallery's pure parts (no page: they run under Node too): the options panel's controls read from a typedef's JSDoc types, the code
   tabs written from the very object the live component was given (a web component, plain JavaScript, a Sutra panel),
   and the keyboard/ARIA smoke check every demo runs (no axe is vendored: this checks names, roles, ARIA attributes, ids,
   tab order and the grid roles). Drishti.gallery.code. */
(function (root) {
  'use strict';

  /* ---- options from the JSDoc types ---- */

  /**
   * The control a JSDoc type gets in the options panel: a list of literals is a select, boolean a switch, number and string inputs;
   * anything else (objects, functions, arrays) is set in code.
   * @param {string} type
   * @returns {?{kind: string, values: Array<string>}}
   */
  function controlOf(type) {
    const t = String(type || '').trim().replace(/^\((.*)\)$/, '$1');
    if (/^'[^']*'(\s*\|\s*'[^']*')+$/.test(t)) { return { kind: 'select', values: t.split('|').map((x) => x.trim().slice(1, -1)) }; }
    if (t === 'boolean') { return { kind: 'switch', values: [] }; }
    if (t === 'number') { return { kind: 'number', values: [] }; }
    if (t === 'string') { return { kind: 'text', values: [] }; }
    return null;
  }

  /**
   * A typedef that only names a string (`IsoDate`), written bare, imported or nullable, is that string: the option is typed text, so a
   * named text type stays editable.
   * @param {string} type
   * @param {Set<string>} texts the names of the catalogue's string typedefs
   * @returns {string}
   */
  function plainType(type, texts) {
    const m = /^\??(?:import\('[^']*'\)\.)?([A-Za-z_$][\w$]*)$/.exec(String(type || '').trim());
    return m && texts.has(m[1]) ? 'string' : type;
  }

  /**
   * A component's options: the properties of its typedefs in order, each name once (the first typedef that has it wins).
   * @param {Object} catalogue
   * @param {string} library
   * @param {string[]} typeNames
   * @returns {Array<{name: string, type: string, default: ?string, desc: string, from: string, control: ?Object}>}
   */
  function optionsOf(catalogue, library, typeNames) {
    const names = [].concat(library), libs = catalogue.libraries.filter((l) => names.indexOf(l.name) >= 0);
    const seen = new Set(), out = [];
    const texts = new Set(catalogue.libraries.flatMap((l) => l.types.filter((x) => x.type === 'string').map((x) => x.name)));
    (typeNames || []).forEach((tn) => {
      const t = libs.reduce((found, l) => found || l.types.find((x) => x.name === tn), null);
      (t ? t.props : []).forEach((p) => {
        if (seen.has(p.name) || p.name.indexOf('.') >= 0) { return; }
        seen.add(p.name);
        out.push({ name: p.name, type: p.type, default: p.default, desc: p.desc, from: tn, optional: p.optional, control: controlOf(plainType(p.type, texts)) });
      });
    });
    return out;
  }

  /**
   * The value a default text stands for ('wells' to wells, true, 640).
   * @param {?string} d
   * @returns {*}
   */
  function defaultValue(d) {
    if (d === null || d === undefined) { return undefined; }
    const t = String(d).trim();
    if (/^'.*'$/.test(t)) { return t.slice(1, -1); }
    if (t === 'true' || t === 'false') { return t === 'true'; }
    if (/^-?\d+(\.\d+)?$/.test(t)) { return +t; }
    return undefined;
  }

  /* ---- the code, from the object the component was given ---- */
  const IDENT = /^[A-Za-z_$][\w$]*$/;

  /**
   * A value as JavaScript source: objects and arrays laid out, a value the page shares (rows, a hook) by its name.
   * @param {*} v
   * @param {Map<*, string>} [names] values written by name
   * @param {string} [indent]
   * @returns {string}
   */
  function literal(v, names, indent) {
    const ind = indent || '';
    if (names && (typeof v === 'object' || typeof v === 'function') && v !== null && names.has(v)) { return names.get(v, ind); }
    if (v === null) { return 'null'; }
    if (typeof v === 'function') { return names && names.has(v) ? names.get(v) : '() => { … }'; }
    if (typeof v === 'string') { return "'" + v.replace(/\\/g, '\\\\').replace(/'/g, "\\'").replace(/\n/g, '\\n').replace(/\r/g, '\\r').replace(/\u2028/g, '\\u2028').replace(/\u2029/g, '\\u2029') + "'"; }
    if (typeof v !== 'object') { return String(v); }
    const inner = ind + '  ';
    if (Array.isArray(v)) {
      if (!v.length) { return '[]'; }
      const parts = v.map((x) => literal(x, names, inner));
      const one = '[' + parts.join(', ') + ']';
      return one.length + ind.length < 110 && one.indexOf('\n') < 0 ? one : '[\n' + parts.map((p) => inner + p).join(',\n') + '\n' + ind + ']';
    }
    const keys = Object.keys(v).filter((k) => v[k] !== undefined);
    if (!keys.length) { return '{}'; }
    const parts = keys.map((k) => { const x = literal(v[k], names, inner); return IDENT.test(k) && x === k ? k : (IDENT.test(k) ? k : "'" + k + "'") + ': ' + x; });
    const one = '{ ' + parts.join(', ') + ' }';
    return one.length + ind.length < 110 && one.indexOf('\n') < 0 ? one : '{\n' + parts.map((p) => inner + p).join(',\n') + '\n' + ind + '}';
  }

  /**
   * The code tabs of an element demo: the web component and the plain JavaScript, both from the object the gallery mounted.
   * @param {{tag: string, ctor: string, library: string, attrs: Object<string, string>, spec: Object, options: Object, names: Map, given: string[]}} b
   * @returns {{element: string, js: string}}
   */
  function elementCode(b) {
    const short = b.tag.replace(/^drishti-/, '');
    const given = (b.given || []).length ? '// ' + b.given.join(', ') + ': your data and hooks (the gallery passes its sample ones)\n' : '';
    const attrs = Object.keys(b.attrs || {}).filter((k) => b.attrs[k] !== undefined && b.attrs[k] !== null).map((k) => ' ' + k + '="' + b.attrs[k] + '"').join('');
    const set = [];
    if (b.spec) { set.push('el.spec = ' + literal(b.spec, b.names) + ';'); }
    if (b.options && Object.keys(b.options).length) { set.push('el.options = ' + literal(b.options, b.names) + ';'); }
    const lines = ['<' + b.tag + attrs + '></' + b.tag + '>', '<script src="/elements/drishti-kernel/drishti_kernel.js"></script>', '<script>',
      "Drishti.elements.load('" + b.library + "').then(() => {", "  const el = document.querySelector('" + b.tag + "');"];
    if (given) { lines.push('  ' + given.trim()); }
    set.forEach((s) => lines.push('  ' + s.replace(/\n/g, '\n  ')));
    lines.push('});', '</script>');
    const element = lines.join('\n');
    const opts = Object.assign({}, b.options || {}, b.jsOptions || {});
    const args = b.spec ? [literal(b.spec, b.names), literal(opts, b.names)] : [literal(opts, b.names)];
    const js = "import { " + b.ctor + " } from '/elements/" + b.library + "/src/drishti_index.js';\n\n" + given +
      'const ' + short.replace(/-(.)/g, (m, c) => c.toUpperCase()) + ' = new ' + b.ctor + '(document.getElementById(\'' + short + '\'), ' + args.join(', ') + ');';
    return { element: element, js: js };
  }

  /* ---- example descriptors: one source, run by one mounter, printed in five forms ---- */
  const FORMS = ['plain', 'react', 'vue', 'angular', 'svelte'];
  const ALLOWED = ['id', 'title', 'words', 'height', 'data', 'sutra', 'element', 'after', 'component', 'options', 'create', 'tags'];

  /** Whether a value is a sample reference ({ $data: 'trades' }). */
  function isRef(v) { return !!v && typeof v === 'object' && !Array.isArray(v) && typeof v.$data === 'string' && Object.keys(v).length === 1; }

  /**
   * A function's own text, its inner lines moved to an indent (the first line stays where it is put).
   * @param {Function} f
   * @param {string} [indent]
   * @returns {string}
   */
  function fnText(f, indent) {
    let src = String(f);
    if (/^(async\s+)?[\w$]+\s*\(/.test(src) && !/^(async\s+)?function\b/.test(src)) { src = src.replace(/^(async\s+)?/, '$1function '); }   // a method written short
    const lines = src.split('\n');
    if (lines.length === 1) { return lines[0]; }
    const rest = lines.slice(1), pad = rest.filter((l) => l.trim()).reduce((m, l) => Math.min(m, /^ */.exec(l)[0].length), 1e9);
    const last = rest.length ? /^ */.exec(rest[rest.length - 1])[0].length : 0;
    const cut = Math.min(pad, last);
    return [lines[0]].concat(rest.map((l) => (l.trim() ? (indent || '') + l.slice(cut) : ''))).join('\n');
  }

  /**
   * The parameter names and body of a function's text: inlined when the parameters are the expected ones.
   * @param {Function} f
   * @returns {?{params: string[], body: string}}
   */
  function fnParts(f) {
    const t = String(f).trim();
    let m = /^(?:async\s+)?function\s*[\w$]*\s*\(([^)]*)\)\s*\{([\s\S]*)\}$/.exec(t) || /^(?:async\s+)?\(([^)]*)\)\s*=>\s*\{([\s\S]*)\}$/.exec(t);
    if (!m) { m = /^(?:async\s+)?([\w$]+)\s*=>\s*\{([\s\S]*)\}$/.exec(t); }
    if (!m) { return null; }
    const params = m[1].split(',').map((p) => p.trim()).filter(Boolean);
    const lines = m[2].replace(/^\s*\n/, '').replace(/\s+$/, '').split('\n');
    const pad = lines.filter((l) => l.trim()).reduce((x, l) => Math.min(x, /^ */.exec(l)[0].length), 1e9);
    return { params: params, body: lines.map((l) => l.slice(Math.min(pad, l.length))).join('\n') };
  }

  const KNOWN = new Set(('break case catch class const continue debugger default delete do else export extends finally for function if import in instanceof ' +
    'let new return super switch this throw try typeof var void while with yield async await of get set static true false null undefined NaN Infinity ' +
    'arguments globalThis window document console navigator location performance Math Number String Object Array JSON Date Promise Error TypeError ' +
    'RangeError Boolean Map Set WeakMap WeakSet Symbol RegExp Intl BigInt isNaN isFinite parseFloat parseInt encodeURIComponent decodeURIComponent ' +
    'setTimeout clearTimeout setInterval clearInterval requestAnimationFrame cancelAnimationFrame queueMicrotask structuredClone fetch URL ' +
    'URLSearchParams AbortController AbortSignal CustomEvent Event KeyboardEvent MouseEvent HTMLElement Element Node Blob File FileReader ' +
    'TextEncoder TextDecoder Uint8Array Uint16Array Int32Array Float32Array Float64Array ArrayBuffer DataView crypto ResizeObserver ' +
    'IntersectionObserver MutationObserver alert Drishti data').split(' '));

  /**
   * The names a function's text uses that it does not declare and that are not the browser's or Drishti's: what would break when the text is
   * printed alone (a helper of the demo file, a closure variable). A reader's tokens, not a parser: strings, comments and property names skipped.
   * @param {Function|string} f
   * @returns {string[]}
   */
  function freeNames(f) {
    const t = String(f).replace(/\/\*[\s\S]*?\*\//g, ' ').replace(/\/\/[^\n]*/g, ' ')
      .replace(/`(?:\\.|\$\{[^}]*\}|[^`\\])*`/g, (m) => ' ' + (m.match(/\$\{([^}]*)\}/g) || []).join(' ').replace(/[${}]/g, ' ') + ' ')
      .replace(/'(?:\\.|[^'\\])*'|"(?:\\.|[^"\\])*"/g, ' 0 ')
      .replace(/(^|[=(,:;!&|?{}\[]\s*|\breturn\s+|\btypeof\s+)\/(?![*/])(?:\\.|\[[^\]]*\]|[^/\\\n])+\/[gimsuy]*/g, '$1 0 ');
    const declared = new Set();
    const add = (list) => (list.match(/[A-Za-z_$][\w$]*/g) || []).forEach((n) => declared.add(n));
    let m;
    const params = /function\s*[\w$]*\s*\(([^)]*)\)|\(([^()]*)\)\s*=>|([A-Za-z_$][\w$]*)\s*=>|catch\s*\(([^)]*)\)/g;
    while ((m = params.exec(t))) { add((m[1] || m[2] || m[3] || m[4] || '').replace(/=[^,]*/g, '')); }
    const decl = /\b(?:const|let|var|function|class)\s+(\{[^}]*\}|\[[^\]]*\]|[A-Za-z_$][\w$]*)/g;
    while ((m = decl.exec(t))) { add(m[1].replace(/:\s*[A-Za-z_$][\w$]*/g, '')); }
    const multi = /\b(?:const|let|var)\s+[^;]*?,\s*([A-Za-z_$][\w$]*)\s*=/g;
    while ((m = multi.exec(t))) { declared.add(m[1]); }
    const out = [], id = /[A-Za-z_$][\w$]*/g;
    while ((m = id.exec(t))) {
      const before = t.slice(0, m.index), prev = before.replace(/\s+$/, '').slice(-1), after = t.slice(m.index + m[0].length).replace(/^\s+/, '');
      if (/[\w$]/.test(before.slice(-1)) || prev === '.' || (after.charAt(0) === ':' && after.charAt(1) !== ':' && /[{,]/.test(prev))) { continue; }
      if (!KNOWN.has(m[0]) && !declared.has(m[0]) && out.indexOf(m[0]) < 0) { out.push(m[0]); }
    }
    return out;
  }

  /** The names literal() writes by name: a sample reference as data.<as>, a function by its own text. */
  function namer(G) {
    return {
      has: (v) => typeof v === 'function' || isRef(v),
      get: (v, ind) => (typeof v === 'function' ? fnText(v, ind) : 'data.' + datasetOf(G, v.$data).as)
    };
  }

  function datasetOf(G, name) {
    const d = G && G.datasets && G.datasets[name];
    if (!d) { throw new Error('no dataset named "' + name + '" (register it with Drishti.gallery.dataset)'); }
    return d;
  }

  function kitRow(G, tag) {
    const rows = (G && G.kits) || [];
    return rows.find((r) => r.tag === tag) || null;
  }

  const pascal = (s) => String(s).replace(/(^|-)([a-z0-9])/g, (m, d, c) => c.toUpperCase());
  const camel = (s) => String(s).replace(/-([a-z0-9])/g, (m, c) => c.toUpperCase());
  const kebabOf = (s) => String(s).replace(/[A-Z]/g, (c) => '-' + c.toLowerCase());

  /** Every sample a descriptor reads (refs in its values plus its data list), each once, in order. */
  function samplesOf(desc, G) {
    const names = [];
    const walk = (v) => {
      if (isRef(v)) { if (names.indexOf(v.$data) < 0) { names.push(v.$data); } return; }
      if (v && typeof v === 'object') { (Array.isArray(v) ? v : Object.keys(v).map((k) => v[k])).forEach(walk); }
    };
    (desc.data || []).forEach((n) => { if (names.indexOf(n) < 0) { names.push(n); } });
    if (desc.element) { walk(desc.element.attrs); walk(desc.element.props); }
    walk(desc.options);
    return names.map((n) => datasetOf(G, n));
  }

  /**
   * The problems of one descriptor against the shape (the example descriptor of drishti_gallery-code.js) and the kit table: unknown fields, a code field, an element
   * name the kit row does not have, a function that is not printable. Empty when it is sound.
   * @param {Object} desc
   * @param {{kits: Object[], datasets: Object}} G
   * @returns {string[]}
   */
  function checkDescriptor(desc, G) {
    const out = [], id = desc && desc.id;
    if (!desc || typeof desc !== 'object') { return ['not an object']; }
    if (!/^[a-z0-9][a-z0-9-]*$/.test(id || '')) { out.push('id must be kebab-case: ' + id); }
    Object.keys(desc).forEach((k) => { if (ALLOWED.indexOf(k) < 0) { out.push(id + ': field "' + k + '" is not part of a descriptor' + (k === 'code' ? ' (code is printed from the descriptor; a hand-written copy is refused)' : '')); } });
    if (!desc.title) { out.push(id + ': no title'); }
    if (!!desc.element === !!desc.component) { out.push(id + ': give an element or a component, one of the two'); }
    if (desc.element) {
      const e = desc.element, row = kitRow(G, e.tag);
      if (!row) { out.push(id + ': ' + e.tag + ' is not a custom element of the kit table'); } else {
        Object.keys(e.attrs || {}).forEach((a) => { if (row.attributes.indexOf(a) < 0) { out.push(id + ': ' + e.tag + ' has no attribute "' + a + '"'); } });
        Object.keys(e.props || {}).forEach((p) => { if (row.properties.indexOf(p) < 0) { out.push(id + ': ' + e.tag + ' has no property "' + p + '"'); } });
        Object.keys(e.on || {}).forEach((n) => {
          const own = row.events.some((x) => x.replace(/^[a-z-]+:/, '') === n);
          const family = row.events.some((x) => x.indexOf('<') >= 0) || /^drishti-(grid|chart)$/.test(e.tag);
          if (!own && !family) { out.push(id + ': ' + e.tag + ' sends no event "' + n + '"'); }
          if (typeof e.on[n] !== 'function') { out.push(id + ': on.' + n + ' is not a function'); }
        });
      }
      Object.keys(e).forEach((k) => { if (['tag', 'attrs', 'props', 'on'].indexOf(k) < 0) { out.push(id + ': element field "' + k + '" is not part of a descriptor'); } });
      if (desc.create) { out.push(id + ': create belongs to a class component'); }
    }
    if (desc.component) {
      if (!/^[a-z0-9-]+#[A-Za-z_$][\w$]*$/.test(desc.component)) { out.push(id + ': component must be "<library>#<Class>"'); }
      if (typeof desc.create !== 'function') { out.push(id + ': a class component needs create(host, data, options)'); }
    }
    if (desc.after !== undefined && typeof desc.after !== 'function') { out.push(id + ': after must be a function'); }
    const fns = [];
    const walk = (v) => { if (typeof v === 'function') { fns.push(v); } else if (v && typeof v === 'object' && !isRef(v)) { (Array.isArray(v) ? v : Object.keys(v).map((k) => v[k])).forEach(walk); } };
    walk(desc.element || {}); walk(desc.options); [desc.after, desc.create].forEach((f) => { if (f) { fns.push(f); } });
    fns.forEach((f) => {
      const t = String(f);
      if (/\[native code\]/.test(t)) { out.push(id + ': a bound or native function cannot be printed'); }
      const free = freeNames(t);
      if (free.length) { out.push(id + ': a printed function uses ' + free.join(', ') + ', which the printed code does not have (use its parameters, data, Drishti.elements or a sample)'); }
    });
    try { samplesOf(desc, G); } catch (e) { out.push(id + ': ' + e.message); }
    return out;
  }

  /**
   * A descriptor read for writing and mounting: its element row, the bound names in order, its samples.
   * @param {Object} desc
   * @param {{kits: Object[], datasets: Object}} G
   * @returns {Object}
   */
  function prepare(desc, G) {
    const samples = samplesOf(desc, G);
    if (desc.component) {
      const at = desc.component.split('#');
      return { kind: 'class', id: desc.id, library: at[0], cls: at[1], options: desc.options, create: desc.create, samples: samples, height: desc.height || 360 };
    }
    const e = desc.element, row = kitRow(G, e.tag);
    const binds = [];
    Object.keys(e.attrs || {}).forEach((a) => binds.push({ kind: 'attr', attr: a, name: camel(a), value: e.attrs[a] }));
    Object.keys(e.props || {}).forEach((p) => binds.push({ kind: 'prop', name: p, value: e.props[p] }));
    Object.keys(e.on || {}).forEach((n) => {
      const local = n.replace(/^[a-z-]+:/, ''), c = camel(local);
      const own = row ? row.events.find((x) => x.indexOf('<') < 0 && x.replace(/^[a-z-]+:/, '') === local) : null;
      binds.push({ kind: 'on', event: own || 'drishti:' + kebabOf(local), local: kebabOf(local), own: !!own, name: 'on' + c.charAt(0).toUpperCase() + c.slice(1), value: e.on[n] });
    });
    return { kind: 'element', id: desc.id, tag: e.tag, name: row ? row.name : pascal(e.tag), library: row ? row.library : '', binds: binds, after: desc.after, samples: samples, height: desc.height || 360 };
  }

  /**
   * The flat values bindElement is given for a descriptor (attributes camelCased, properties, on<Name> handlers), references still in place or,
   * with resolve, each replaced by its sample.
   * @param {Object} desc
   * @param {{kits: Object[], datasets: Object}} G
   * @param {function(string): *} [resolve] a sample's value by name
   * @returns {Object}
   */
  function flatValues(desc, G, resolve) {
    const m = prepare(desc, G), out = {};
    (m.binds || []).forEach((b) => { out[b.name] = resolve ? fillRefs(b.value, resolve) : b.value; });
    return out;
  }

  /**
   * A value with every sample reference replaced by its sample (a copy; functions and plain values as they are).
   * @param {*} v
   * @param {function(string): *} resolve a sample's value by name
   * @returns {*}
   */
  function fillRefs(v, resolve) {
    if (isRef(v)) { return resolve(v.$data); }
    if (Array.isArray(v)) { return v.map((x) => fillRefs(x, resolve)); }
    if (v && typeof v === 'object') { const o = {}; Object.keys(v).forEach((k) => { o[k] = fillRefs(v[k], resolve); }); return o; }
    return v;
  }

  /** The comment lines that say what data.<name> is (the reader passes their own). */
  function dataLines(m, lead) {
    if (!m.samples.length) { return []; }
    return [lead + 'data: your own values; this example uses the gallery\'s synthetic samples:'].concat(m.samples.map((s) => lead + '  data.' + s.as + ': ' + s.words));
  }

  /**
   * The plain form: the tag in HTML and the one binding, or a class constructed in a host; functions printed from their own text.
   * @param {Object} m prepare()'s answer
   * @param {Object} G
   * @returns {{text: string, bindings: Array<{name: string, kind: string, text: string}>}}
   */
  function writePlain(m, G) {
    const N = namer(G), lines = [], bindings = [];
    if (m.kind === 'class') {
      lines.push('<div id="example" style="height: ' + m.height + 'px"></div>', '<script src="/elements/drishti-kernel/drishti_kernel.js"></script>', '<script>');
      dataLines(m, '// ').forEach((l) => lines.push(l));
      const libs = (G && G.librariesFor) ? G.librariesFor(m.library) : [m.library];          // the libraries the mounter loads (a family's together)
      usedLibraries(m.create, G).forEach((n) => { if (libs.indexOf(n) < 0) { libs.push(n); } });  // and those its create reaches (E.inputs_core...)
      lines.push('Drishti.elements.load(' + (libs.length === 1 ? "'" + libs[0] + "'" : "['" + libs.join("', '") + "']") + ').then(() => {', "  const host = document.getElementById('example');");
      if (m.options !== undefined) { const t = literal(m.options, N, '  '); bindings.push({ name: 'options', kind: 'options', text: t }); lines.push('  const options = ' + t + ';'); }
      const p = fnParts(m.create);
      if (p && p.params.join(',') === ['host', 'data', 'options'].slice(0, p.params.length).join(',') && !/\breturn\b/.test(p.body.replace(/\breturn\s+[^;]*;?\s*$/, ''))) {
        lines.push(p.body.replace(/\breturn\s+/, 'const made = ').split('\n').map((l) => '  ' + l).join('\n'));
      } else { lines.push('  const create = ' + fnText(m.create, '  ') + ';', '  const made = create(host, data' + (m.options !== undefined ? ', options' : '') + ');'); }
      bindings.push({ name: 'create', kind: 'create', text: fnText(m.create, '') });
      lines.push('});', '</script>');
      return { text: lines.join('\n'), bindings: bindings };
    }
    const attrs = m.binds.filter((b) => b.kind === 'attr').map((b) => { const t = attributeText(b.value); return t === null ? '' : t === '' ? ' ' + b.attr : ' ' + b.attr + '=' + quoted(t); }).join('');
    lines.push('<' + m.tag + attrs + '></' + m.tag + '>', '<script src="/elements/drishti-kernel/drishti_kernel.js"></script>', '<script>');
    dataLines(m, '// ').forEach((l) => lines.push(l));
    lines.push("Drishti.elements.load(['" + m.library + "', 'drishti-kits']).then(() => {", "  const el = document.querySelector('" + m.tag + "');");
    const rest = m.binds.filter((b) => b.kind !== 'attr');
    if (rest.length) {
      const parts = rest.map((b) => { const t = literal(b.value, N, '    '); bindings.push({ name: b.name, kind: b.kind, text: t }); return '    ' + b.name + ': ' + t; });
      lines.push('  Drishti.elements.kits.bindElement(el, {', parts.join(',\n'), '  });');
    }
    m.binds.filter((b) => b.kind === 'attr').forEach((b) => bindings.push({ name: b.name, kind: 'attr', text: literal(b.value) }));
    if (m.after) {
      const p = fnParts(m.after);
      if (p && (p.params[0] || 'el') === 'el' && (p.params[1] || 'data') === 'data' && p.params.length <= 2 && !/\breturn\b/.test(p.body)) { lines.push(p.body.split('\n').map((l) => (l ? '  ' + l : l)).join('\n')); } else { lines.push('  (' + fnText(m.after, '  ') + ')(el, data);'); }
      bindings.push({ name: 'after', kind: 'after', text: fnText(m.after, '') });
    }
    lines.push('});', '</script>');
    return { text: lines.join('\n'), bindings: bindings };
  }

  /**
   * The five forms of an example (plain JavaScript, React, Vue, Angular, Svelte), and the Sutra text when it has one, all written from the
   * descriptor: no stored copy. bindings: what the plain form binds, each value's printed text (a test reads them back).
   * @param {Object} desc
   * @param {{kits: Object[], datasets: Object}} G
   * @returns {{plain: string, react: string, vue: string, angular: string, svelte: string, sutra: ?string, bindings: Object[]}}
   */
  function write(desc, G) {
    const m = prepare(desc, G), plain = writePlain(m, G);
    const kits = (root && root.Drishti && root.Drishti.gallery && root.Drishti.gallery.codeKits) || (typeof require === 'function' ? require('./drishti_gallery-code-kits.js') : null);
    if (!kits) { throw new Error('the framework writers (drishti_gallery-code-kits.js) are not loaded'); }
    const tools = { quoted: quoted, literal: literal, namer: namer, fnText: fnText, fnParts: fnParts, attributeText: attributeText, dataLines: dataLines, kebab: kebabOf, camel: camel };
    const out = { plain: plain.text, sutra: desc.sutra || null, bindings: plain.bindings };
    ['react', 'vue', 'angular', 'svelte'].forEach((f) => { out[f] = kits[f](m, G, tools); });
    return out;
  }

  /**
   * What an example uses, for the pages and the coverage guard: attributes, properties, option keys, events and the kit methods its after calls.
   * @param {Object} desc
   * @param {Object} G
   * @returns {{attributes: string[], properties: string[], optionKeys: string[], events: string[], methods: string[]}}
   */
  function coverage(desc, G) {
    const m = prepare(desc, G), out = { attributes: [], properties: [], optionKeys: [], events: [], methods: [] };
    if (m.kind === 'class') {
      out.optionKeys = desc.options && typeof desc.options === 'object' && !isRef(desc.options) ? Object.keys(desc.options) : [];
      return out;
    }
    m.binds.forEach((b) => { if (b.kind === 'attr') { out.attributes.push(b.attr); } else if (b.kind === 'prop') { out.properties.push(b.name); } else { out.events.push(b.event); } });
    const o = desc.element.props && desc.element.props.options;
    out.optionKeys = o && typeof o === 'object' && !isRef(o) ? Object.keys(o) : [];
    const row = kitRow(G, m.tag), text = desc.after ? String(desc.after) : '';
    out.methods = row ? row.methods.filter((x) => new RegExp('\\bel\\.' + x + '\\(').test(text)) : [];
    return out;
  }

  /**
   * The libraries a class example's create reaches by namespace (E.inputs_core, Drishti.elements.events_link): their names when the manifest
   * holds them, so the printed page loads what the example runs on.
   * @param {Function} create
   * @param {Object} G
   * @returns {string[]}
   */
  function usedLibraries(create, G) {
    const k = G && G.E && G.E.kernel, all = k && k.manifest ? k.manifest().libraries || {} : {}, out = [];
    const re = /\b(?:E|elements)\.([a-z][a-z0-9_]*)\b/g, text = typeof create === 'function' ? String(create) : '';
    let hit;
    while ((hit = re.exec(text)) !== null) { const n = 'drishti-' + hit[1].replace(/_/g, '-'); if (all[n] && out.indexOf(n) < 0) { out.push(n); } }
    return out;
  }

  /** An attribute's text in quotes: double, or single when it holds a double quote (a code sample, never markup of a page). */
  function quoted(t) { return t.indexOf('"') < 0 ? '"' + t + '"' : "'" + t + "'"; }

  /** The text an attribute value is written as (the kits' rule: true present, false/null absent). */
  function attributeText(value) {
    if (value === true) { return ''; }
    if (value === false || value === null || value === undefined) { return null; }
    return typeof value === 'object' ? null : String(value);
  }

  /* ---- the keyboard and ARIA smoke check ---- */
  const ROLES = new Set(('alert alertdialog application article banner button cell checkbox columnheader combobox complementary contentinfo definition dialog ' +
    'directory document feed figure form generic grid gridcell group heading img link list listbox listitem log main marquee math menu menubar menuitem ' +
    'menuitemcheckbox menuitemradio meter navigation none note option presentation progressbar radio radiogroup region row rowgroup rowheader scrollbar ' +
    'search searchbox separator slider spinbutton status switch tab table tablist tabpanel term textbox timer toolbar tooltip tree treegrid treeitem').split(' '));
  const ARIA = new Set(('activedescendant atomic autocomplete busy checked colcount colindex colspan controls current describedby description details ' +
    'disabled errormessage expanded flowto haspopup hidden invalid keyshortcuts label labelledby level live modal multiline multiselectable orientation ' +
    'owns placeholder posinset pressed readonly relevant required roledescription rowcount rowindex rowspan selected setsize sort valuemax valuemin ' +
    'valuenow valuetext braillelabel brailleroledescription colindextext rowindextext').split(' '));
  const NAMED = new Set(['button', 'link', 'checkbox', 'switch', 'tab', 'menuitem', 'menuitemcheckbox', 'menuitemradio', 'combobox', 'slider', 'textbox',
    'searchbox', 'spinbutton', 'radio', 'option', 'img', 'dialog', 'treeitem']);

  function hiddenEl(el) {
    for (let e = el; e && e.nodeType === 1; e = e.parentElement) {
      if (e.hidden || e.getAttribute('aria-hidden') === 'true' || e.inert) { return true; }
      const cs = e.ownerDocument.defaultView.getComputedStyle(e);
      if (cs.display === 'none' || cs.visibility === 'hidden') { return true; }
    }
    return false;
  }
  function roleOf(el) {
    const r = el.getAttribute('role');
    if (r) { return r.split(/\s+/)[0]; }
    const t = el.tagName.toLowerCase();
    if (t === 'button' || t === 'summary') { return 'button'; }
    if (t === 'a' && el.hasAttribute('href')) { return 'link'; }
    if (t === 'select') { return 'combobox'; }
    if (t === 'textarea') { return 'textbox'; }
    if (t === 'input') { const ty = (el.getAttribute('type') || 'text').toLowerCase(); return ty === 'checkbox' ? 'checkbox' : ty === 'radio' ? 'radio' : ty === 'range' ? 'slider' : ty === 'number' ? 'spinbutton' : ty === 'search' ? 'searchbox' : ty === 'hidden' ? '' : ty === 'button' || ty === 'submit' ? 'button' : 'textbox'; }
    if (t === 'img') { return 'img'; }
    if (t === 'dialog') { return 'dialog'; }
    return '';
  }

  /**
   * The accessible name of an element as a screen reader finds it (labelledby, label, the label element, its text, title, alt).
   * @param {Element} el
   * @returns {string}
   */
  function nameOf(el) {
    const doc = el.ownerDocument;
    const by = el.getAttribute('aria-labelledby');
    if (by) { const t = by.split(/\s+/).map((id) => { const x = doc.getElementById(id); return x ? x.textContent : ''; }).join(' ').trim(); if (t) { return t; } }
    const al = (el.getAttribute('aria-label') || '').trim();
    if (al) { return al; }
    if (el.id) { const l = doc.querySelector('label[for="' + el.id.replace(/"/g, '\\"') + '"]'); if (l && l.textContent.trim()) { return l.textContent.trim(); } }
    const wrap = el.closest('label');
    if (wrap && wrap.textContent.trim()) { return wrap.textContent.trim(); }
    const tag = el.tagName.toLowerCase();
    if (tag === 'input' || tag === 'select' || tag === 'textarea') { return (el.getAttribute('title') || el.getAttribute('placeholder') || '').trim(); }
    return (el.textContent || el.getAttribute('title') || el.getAttribute('alt') || '').trim();
  }

  /**
   * The keyboard and ARIA smoke check of a component's element: every control named, roles and ARIA attributes valid, ids unique and
   * every id an ARIA attribute names present, no positive tab index, something reachable by Tab, a grid's rows and counts.
   * @param {Element} rootEl
   * @returns {{problems: Array<{rule: string, what: string}>, checked: number, focusable: number, roles: Object<string, number>}}
   */
  function audit(rootEl) {
    const problems = [], roles = {}, ids = {};
    const doc = rootEl.ownerDocument;
    const say = (rule, el, extra) => { if (problems.length < 60) { problems.push({ rule: rule, what: describe(el) + (extra ? ': ' + extra : '') }); } };
    let checked = 0, focusable = 0, interactive = 0;
    const all = [rootEl].concat(Array.from(rootEl.querySelectorAll('*')));
    all.forEach((el) => {
      if (el.namespaceURI !== 'http://www.w3.org/1999/xhtml' || hiddenEl(el)) { return; }
      checked++;
      const explicit = el.getAttribute('role');
      if (explicit) { explicit.split(/\s+/).forEach((r) => { if (!ROLES.has(r)) { say('role', el, 'unknown role "' + r + '"'); } }); }
      const role = roleOf(el);
      if (role) { roles[role] = (roles[role] || 0) + 1; }
      Array.from(el.attributes).forEach((a) => {
        if (a.name.indexOf('aria-') === 0) {
          const n = a.name.slice(5);
          if (!ARIA.has(n)) { say('aria-attribute', el, a.name + ' is not an ARIA attribute'); }
          if (/^(labelledby|describedby|controls|activedescendant|owns|errormessage|details|flowto)$/.test(n) && a.value.trim()) {
            a.value.trim().split(/\s+/).forEach((id) => { if (!doc.getElementById(id)) { say('aria-reference', el, a.name + ' names #' + id + ', which is not in the page'); } });
          }
        }
      });
      if (el.id) { ids[el.id] = (ids[el.id] || 0) + 1; }
      const ti = el.getAttribute('tabindex');
      if (ti !== null && +ti > 0) { say('tabindex', el, 'a positive tabindex (' + ti + ') breaks the Tab order'); }
      const tag = el.tagName.toLowerCase();
      const natural = (tag === 'button' || tag === 'select' || tag === 'textarea' || (tag === 'input' && el.type !== 'hidden') || (tag === 'a' && el.hasAttribute('href'))) && !el.disabled;
      if ((natural && ti !== '-1') || (ti !== null && +ti >= 0)) { focusable++; }
      if (natural || (NAMED.has(role) && role !== 'img' && role !== 'option') || role === 'grid' || role === 'treegrid') { interactive++; }
      if (NAMED.has(role) && !(role === 'option' && el.textContent.trim()) && !nameOf(el)) { say('name', el, 'a ' + role + ' with no accessible name'); }
      if ((role === 'grid' || role === 'treegrid') && !el.querySelector('[role="row"]')) { say('grid', el, 'a ' + role + ' with no rows'); }
      if (el.hasAttribute('aria-rowcount') && !/^-?\d+$/.test(el.getAttribute('aria-rowcount'))) { say('grid', el, 'aria-rowcount is not a whole number'); }
    });
    Object.keys(ids).forEach((id) => { if (ids[id] > 1) { say('id', doc.getElementById(id), 'id "' + id + '" used ' + ids[id] + ' times'); } });
    if (interactive && !focusable) { problems.push({ rule: 'keyboard', what: 'it has controls, and none can be reached with Tab' }); }
    return { problems: problems, checked: checked, focusable: focusable, roles: roles };
  }

  function describe(el) {
    if (!el) { return '?'; }
    const cls = typeof el.className === 'string' && el.className.trim() ? '.' + el.className.trim().split(/\s+/).slice(0, 2).join('.') : '';
    return el.tagName.toLowerCase() + (el.id ? '#' + el.id : '') + cls;
  }

  /**
   * Text with `code` spans as parts, for drawing with elements (never markup).
   * @param {string} text
   * @returns {Array<{code: boolean, text: string}>}
   */
  function codeSpans(text) {
    return String(text || '').split('`').map((t, i) => ({ code: i % 2 === 1, text: t })).filter((p) => p.text);
  }

  /**
   * Bytes in words (98,167 bytes reads "95.9 KB").
   * @param {number} n
   * @returns {string}
   */
  function sizeText(n) { return n >= 1048576 ? (n / 1048576).toFixed(1) + ' MB' : (n / 1024).toFixed(1) + ' KB'; }

  const api = { controlOf: controlOf, optionsOf: optionsOf, defaultValue: defaultValue, literal: literal, elementCode: elementCode,
    FORMS: FORMS, isRef: isRef, fnText: fnText, fnParts: fnParts, checkDescriptor: checkDescriptor, prepare: prepare, flatValues: flatValues, fillRefs: fillRefs,
    write: write, coverage: coverage, samplesOf: samplesOf, freeNames: freeNames, audit: audit, nameOf: nameOf, codeSpans: codeSpans, sizeText: sizeText,
    usedLibraries: usedLibraries };
  if (typeof module !== 'undefined' && module.exports) { module.exports = api; }
  if (root && root.document) { root.Drishti = root.Drishti || {}; root.Drishti.gallery = root.Drishti.gallery || {}; root.Drishti.gallery.code = api; }
}(typeof window !== 'undefined' ? window : null));

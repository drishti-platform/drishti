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
/* The loader: a page (or a domain module) loads a library only when it needs it. drishti-core is on the page already (it carries the
   loader); load('drishti-grid-view') adds the libraries it requires first, then its style sheets, its vendored engine's scripts (ECharts for
   drishti-chart: once, and not when the page has them) and its bundle (?v=<version>, so a new
   version is never read from a stale cache), once each, and resolves with the library's API. Where the files are: the folder
   drishti-core's bundle was loaded from, or configure({base}). The manifest is generated from drishti_elements.json by the build.
   A library ships with a module (a domain library with its module; core: every installation). Where the page says which modules are on for
   the person (configure({modules}), else the page's <meta name="drishti-modules" content="banking economy">), a library of another
   module is refused, and so is every library that requires it; with nothing said (a page without a Drishti server) every library loads.
   A library of the manifest may be a legacy PACK (`legacy`: the fine libraries its one file holds, ahead of the old name's own stub): load()
   of its name fetches that one file, so the libraries it holds are not fetched again; the registry points a library provides
   (`provides`) are what need() follows.
   FETCH TOGETHER, RUN IN ORDER (classic mode, the default): load() adds every script of the closure to the page at once with async = false, in
   dependency order: the browser fetches them in parallel and runs them in the order they were added, so a library never runs before what it
   requires, and ten small libraries cost one round of round trips, not ten. MODULE MODE (configure({ mode: 'module', styles: 'link' | 'none' })):
   load(name) is import() of the library's entry module (the table's `entry`, version-stamped), the module graph orders the run; the module
   namespace is the library's API; styles 'none' adds no <link> (a host that adopts the sheets into shadow roots); the vendored engines'
   classic scripts are still loaded once. */
import { MANIFEST } from './drishti_manifest.js';
import { url } from './drishti_base.js';
import { trustedScriptUrl } from './drishti_trusted.js';

const state = { base: null, staticBase: null, pending: {}, modules: null, endpoints: {}, extra: {}, mode: 'classic', styles: 'link', mods: {}, minified: false };

function root() { return typeof window !== 'undefined' ? window : globalThis; }
function registry() {
  const r = root(), D = r.Drishti = r.Drishti || {}, E = D.elements = D.elements || {};
  E.libs = E.libs || {};
  return E;
}

// Also: mode 'classic' (default: the bundles are added as scripts) or 'module' (load() is import() of each library's entry module); styles
// 'link' (default: each library's sheets are added as <link>) or 'none' (the host adopts the sheets itself).
/**
 * Where the libraries are: base, the elements folder ("/elements/"); staticBase, the static root the style sheets are named from
 * (default: the folder above base); modules, the domain modules on for the person (a library of any other module is refused; null:
 * the page's own meta, or nothing said).
 * endpoints names the addresses of the host's server for the components that talk to one: live (the live-set API), changes (the change
 * history), pivotPage (the page a pivot opens in), capabilities (what the data server offers). A component with no address for what it needs
 * says so in words and does the rest of its work without it.
 * minified true: the bundles and parts of Elements' own libraries load as their minified files (the release tree and `pack --min` hold them).
 * @param {{base: string, staticBase: string, modules: ?string[], endpoints: Object<string, string>, minified: boolean}} o
 * @returns {void}
 */
export function configure(o) {
  if (o.mode !== undefined) {
    if (o.mode !== 'classic' && o.mode !== 'module') { throw new Error("configure: mode is 'classic' or 'module', not " + o.mode); }
    state.mode = o.mode;
  }
  if (o.styles !== undefined) {
    if (o.styles !== 'link' && o.styles !== 'none') { throw new Error("configure: styles is 'link' or 'none', not " + o.styles); }
    state.styles = o.styles;
  }
  if (o.minified !== undefined) { state.minified = !!o.minified; }
  if (o.base) { state.base = o.base.replace(/\/?$/, '/'); }
  if (o.staticBase) { state.staticBase = o.staticBase.replace(/\/?$/, '/'); }
  if (o.endpoints) { Object.assign(state.endpoints, o.endpoints); }
  if (o.modules === null || Array.isArray(o.modules)) { state.modules = o.modules ? o.modules.map(String) : null; }
}

/**
 * An address the host configured (configure({ endpoints })), or '' when it did not.
 * @param {string} name live, changes, pivotPage or capabilities
 * @returns {string}
 */
export function endpoint(name) { return state.endpoints[name] ? url(state.endpoints[name]) : ''; }

// Also: o.esm, the module file below the same folder that is its entry, which module mode imports.
/**
 * Registers a library that lives outside the manifest (a host's own, or a domain module's): the loader loads it, orders it after what it
 * requires and refuses it by the same rules as the manifest's libraries.
 * @param {string} name for example "drishti-extra"
 * @param {{base: string, entry: string, bundle: string, requires: string[], uses: string[], provides: Object<string, string[]>, legacy: string[], css: string[], scripts: string[], module: string}} o base: the folder
 *   holding the bundle (default: the elements folder); bundle: the file below it ("drishti-extra/drishti_extra.js", `entry` is the same
 *   thing under its older name); requires: library names; uses: libraries it may load by name at run time; provides: the registry
 *   points and names it adds as it loads ({"views.kind": ["gauge"]}), which need() follows to it; legacy: the libraries its one file holds (a pack, so they are not fetched again); css and scripts: addresses below the static root; module: the module it belongs to
 * @returns {void}
 */
export function register(name, o) {
  o = o || {};
  const bundle = o.bundle || o.entry;
  if (!bundle) { throw new Error('register ' + name + ': the bundle (the file that registers the library) is required'); }
  state.extra[name] = { bundle: bundle, requires: o.requires || [], uses: o.uses || [], provides: o.provides || {}, legacy: o.legacy || [], css: o.css || [], scripts: o.scripts || [], module: o.module || 'core', own: o.base || null, esm: o.esm || null };
}

function lib(name) { return MANIFEST.libraries[name] || state.extra[name]; }

/**
 * Who provides the names of a registry point, from the manifest and from register(): { name: [libraries] }. Reads the table, loads nothing.
 * @param {string} point for example "tree.layout"
 * @returns {Object<string, string[]>}
 */
export function providerLibraries(point) {
  const out = {};
  Object.keys(MANIFEST.libraries).concat(Object.keys(state.extra)).forEach((n) => {
    const l = lib(n), names = l && l.provides && l.provides[point];
    (names || []).forEach((x) => { (out[x] = out[x] || []).push(n); });
  });
  return out;
}

function modulesOn() {
  if (state.modules) { return state.modules; }
  const doc = root().document;
  const meta = doc && doc.querySelector ? doc.querySelector('meta[name="drishti-modules"]') : null;
  return meta ? String(meta.getAttribute('content') || '').split(/\s+/).filter(Boolean) : null;
}

/**
 * Why a library may not be loaded on this page (its module is not on for the person), or null when it may.
 * @param {string} name for example "drishti-extra"
 * @returns {?string}
 */
export function refused(name) {
  const l = lib(name);
  const mod = l && l.module ? l.module : 'core';
  const on = modulesOn();
  if (mod === 'core' || on === null || on.indexOf(mod) >= 0) { return null; }
  return name + " belongs to the module '" + mod + "', which is not available here: ask your administrator";
}

function base() {
  const b = state.base || registry().base;
  if (!b) { throw new Error('load: the folder of the libraries is not known (the core bundle was not loaded by a script tag, e.g. a JavaScript module import): call configure({ base: "/path/to/elements/" })'); }
  return b;
}
function staticBase() { return state.staticBase || base().replace(/[^/]+\/$/, ''); }

/**
 * The manifest: every library by name, its files and requirements, and the one Elements version.
 * @returns {{elements: string, libraries: Object<string, Object>}}
 */
export function manifest() { return MANIFEST; }

/**
 * The version of Drishti Elements: one for every library (the manifest's `elements`), not Drishti's own.
 * @type {string}
 */
export const ELEMENTS_VERSION = MANIFEST.elements;

/**
 * A library's version: the one Elements version (null when there is no such library).
 * @param {string} name for example "drishti-grid-view"
 * @returns {?string}
 */
export function libraryVersion(name) { const l = lib(name); return l ? MANIFEST.elements : null; }

/**
 * A library and every library it requires, deepest first, each once.
 * @param {string} name
 * @returns {string[]}
 */
export function requirements(name) {
  const out = [];
  const carried = (r) => out.some((p) => (lib(p).legacy || []).indexOf(r) >= 0);        // a pack already in the chain holds it: its file is the library
  const visit = (n, trail) => {
    const l = lib(n);
    if (!l) { throw new Error('there is no library ' + n + ' (it has ' + Object.keys(MANIFEST.libraries).concat(Object.keys(state.extra)).join(', ') + ')'); }
    if (trail.indexOf(n) >= 0) { throw new Error('libraries require each other: ' + trail.concat([n]).join(' -> ')); }
    const held = l.legacy || [];
    l.requires.forEach((r) => { if (held.indexOf(r) < 0 && !carried(r)) { visit(r, trail.concat([n])); } });
    if (out.indexOf(n) < 0) { out.push(n); }
  };
  visit(name, []);
  return out;
}

/**
 * The library's API when it is loaded, else null.
 * @param {string} name
 * @returns {?Object}
 */
export function loaded(name) { return registry().libs[name] || state.mods[name] || null; }

function addCss(doc, href) {
  if (doc.querySelector('link[data-drishti-elements="' + href + '"]')) { return; }
  if (doc.querySelector('link[rel~="stylesheet"][href$="/drishti-elements.css"], link[rel~="stylesheet"][href="drishti-elements.css"]')) { return; }   // a pack's one stylesheet has every library's rules
  const abs = (u) => { try { return new URL(u, doc.baseURI).href.split('?')[0]; } catch (e) { return String(u).split('?')[0]; } };
  const plain = abs(href);                          // the page's own <link href="../css/x.css"> is the same sheet as the loader's address
  const present = Array.prototype.some.call(doc.querySelectorAll('link[rel="stylesheet"]'), (l) => abs(l.getAttribute('href') || '') === plain);
  if (present) { return; }
  const l = doc.createElement('link');
  l.rel = 'stylesheet';
  l.href = href;
  l.setAttribute('data-drishti-elements', href);
  doc.head.appendChild(l);
}

function sheets(l, doc) {
  if (state.styles !== 'none' && doc && doc.head) { l.css.forEach((c) => addCss(doc, staticBase() + c + '?v=' + MANIFEST.elements)); }
}

function folder(l) { return l.own ? l.own.replace(/\/?$/, '/') : base(); }

/* The file to load: a manifest library's minified one when the page asked for it (a host's own library has only what it registered). */
function scriptFile(name, file) { return state.minified && MANIFEST.libraries[name] ? file.replace(/\.js$/, '.min.js') : file; }

/* Starts one library NOW (every script of it is added to the page before this returns), so a whole closure is on the wire together; the
   scripts are async = false, so they run in the order they were added. Resolves with the library's API once it has run. */
function startOne(name) {
  const l = lib(name), r = root();
  const doc = r.document;
  /* the style sheets even when the bundle is on the page already (drishti-core by its script tag): a library is drawn with them */
  if (doc && doc.head && (!loaded(name) || state.base || registry().base)) { sheets(l, doc); }
  if (loaded(name)) { return Promise.resolve(loaded(name)); }
  if (state.pending[name]) { return state.pending[name]; }
  const holder = Object.keys(state.pending).filter((k) => (lib(k).legacy || []).indexOf(name) >= 0)[0];     // a pack on the way holds it: its file is the library
  if (holder) { return state.pending[holder].then(() => loaded(name)); }
  if (!doc) { return Promise.reject(new Error('load: ' + name + ' is not loaded, and there is no page to load it into (under Node: require its bundle)')); }
  const engine = (l.scripts || []).map((src) => loadScript(staticBase() + src));
  const own = new Promise((resolve, reject) => {
    const s = doc.createElement('script');
    s.src = trustedScriptUrl(folder(l) + scriptFile(name, l.bundle) + '?v=' + MANIFEST.elements);
    s.async = false;
    s.setAttribute('data-drishti-library', name);
    s.onload = () => { const api = loaded(name); if (api) { resolve(api); } else { reject(new Error(name + ' loaded but did not register itself')); } };
    s.onerror = () => { reject(new Error('Could not load ' + name + ' ' + MANIFEST.elements + ' from ' + s.src)); };
    doc.head.appendChild(s);
  });
  const p = state.pending[name] = Promise.all(engine.concat([own])).then((all) => { delete state.pending[name]; return all[all.length - 1]; });
  p.catch(() => { delete state.pending[name]; });
  return p;
}

/* Module mode: import() of the library's entry module (the engines' classic scripts first on the wire, in parallel with the import). */
function importOne(name) {
  const l = lib(name), r = root(), doc = r.document;
  sheets(l, doc);
  if (state.mods[name]) { return Promise.resolve(state.mods[name]); }
  if (state.pending[name]) { return state.pending[name]; }
  const entry = l.esm || (l.own ? null : l.entry);
  if (!entry) { return Promise.reject(new Error('load: ' + name + ' has no module entry file (register it with esm: "<path>")')); }
  const engine = (l.scripts || []).map((src) => loadScript(staticBase() + src));
  const addr = url(folder(l) + entry + '?v=' + MANIFEST.elements);
  const p = state.pending[name] = Promise.all(engine.concat([import(/* @vite-ignore */ addr)])).then((all) => {
    delete state.pending[name];
    const ns = all[all.length - 1];
    state.mods[name] = ns;
    return ns;
  });
  p.catch(() => { delete state.pending[name]; });
  return p.catch((e) => { throw new Error('Could not load ' + name + ' ' + MANIFEST.elements + ' from ' + addr + ': ' + (e && e.message || e)); });
}

/**
 * The address of a file under the static root (the vendored engines: "vendor/codemirror/codemirror.js").
 * @param {string} path relative to the static root
 * @returns {string}
 */
export function staticUrl(path) { return staticBase() + String(path).replace(/^\//, ''); }

const scripts = {};

/**
 * Loads a classic script into the page once (a vendored engine a library wraps: ECharts, CodeMirror, Arrow JS); resolves when it has run.
 * A script the page already has (the same address, the query aside) is not loaded again.
 * @param {string} src its address (staticUrl for a vendored file)
 * @returns {Promise<void>}
 */
export function loadScript(src) {
  src = url(src);                                   // a root-absolute address under the console's URL sub-path (drishti_base.js)
  const plain = String(src).split('?')[0];
  if (scripts[plain]) { return scripts[plain]; }
  const doc = root().document;
  if (!doc) { return Promise.reject(new Error('loadScript: there is no page to load ' + src + ' into')); }
  // a script the page itself carries has run (classic scripts block); one this loader added has run once it says so
  if (Array.prototype.some.call(doc.scripts, (x) => (x.getAttribute('src') || '').split('?')[0] === plain && (x.dataset.loaded === '1' || !x.hasAttribute('data-drishti-script')))) { return (scripts[plain] = Promise.resolve()); }
  scripts[plain] = new Promise((resolve, reject) => {
    const s = doc.createElement('script');
    s.src = trustedScriptUrl(src);
    s.async = false;
    s.setAttribute('data-drishti-script', '');
    s.onload = () => { s.dataset.loaded = '1'; resolve(); };
    s.onerror = () => { delete scripts[plain]; reject(new Error('Could not load ' + src)); };
    doc.head.appendChild(s);
  });
  return scripts[plain];
}

/**
 * Adds a style sheet to the page once (a vendored engine's).
 * @param {string} href
 * @returns {void}
 */
export function loadStyle(href) { const doc = root().document; if (doc) { addCss(doc, url(href)); } }

/**
 * Loads a part of a library (a file beside its bundle: drishti-events' inspector), after the library itself; resolves with the part's API.
 * @param {string} name the library ("drishti-events-link")
 * @param {string} part the part ("inspector")
 * @returns {Promise<Object>}
 */
export function loadPart(name, part) {
  const key = name + ':' + part, l = lib(name), p = l && l.parts && l.parts[part];
  if (!p) { return Promise.reject(new Error('loadPart: ' + name + ' has no part ' + part)); }
  if (loaded(key)) { return Promise.resolve(loaded(key)); }
  if (p.alias) {
    return load(name).then(() => load(p.alias)).then((apis) => alias(key, name, part, apis));
  }
  return load(name).then(() => {
    const doc = root().document;
    if (doc && doc.head) { (p.css || []).forEach((c) => addCss(doc, staticBase() + c + '?v=' + MANIFEST.elements)); }
    return loadScript((l.own ? l.own.replace(/\/?$/, '/') + p.file.slice(name.length + 1) : base() + scriptFile(name, p.file)) + '?v=' + MANIFEST.elements);
  }).then(() => {
    if (!loaded(key)) { throw new Error(key + ' loaded but did not register itself'); }
    return loaded(key);
  });
}

function alias(key, name, part, apis) {
  const E = registry();
  if (E.libs[key]) { return E.libs[key]; }
  const union = {};
  apis.forEach((a) => Object.keys(a).forEach((k) => { if (k !== 'library' && k !== 'version' && k !== 'install') { union[k] = a[k]; } }));
  E.libs[key] = E[name.replace(/^drishti-/, '').replace(/-/g, '_') + '_' + part] = Object.freeze(Object.assign({ library: key, version: MANIFEST.elements }, union));
  return E.libs[key];
}

/**
 * Loads libraries (and what they require) into the page, each once; resolves with the API of the one named, or the APIs in order.
 * @param {(string|string[])} names for example "drishti-grid-view"
 * @returns {Promise<(Object|Object[])>}
 * @example Drishti.elements.kernel.load('drishti-grid-model').then((grid) => grid.createGridModel({...}))
 */
export function load(names) {
  const list = Array.isArray(names) ? names : [names];
  let order;
  try { order = []; list.forEach((n) => requirements(n).forEach((x) => { if (order.indexOf(x) < 0) { order.push(x); } })); } catch (e) { return Promise.reject(e); }
  const no = order.map(refused).filter(Boolean);
  if (no.length) { return Promise.reject(new Error(no[0])); }
  const start = state.mode === 'module' ? importOne : startOne;
  return Promise.all(order.map(start)).then(() => Array.isArray(names) ? list.map(loaded) : loaded(names));
}

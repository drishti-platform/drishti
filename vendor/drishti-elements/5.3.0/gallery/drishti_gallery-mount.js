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
/* The one mounter of example descriptors: the gallery, the example frame of the docs pages, the showcases and the browser test all draw an
   example through it, so what a reader sees is what the code tabs print (drishti_gallery-code.js writes them from the same descriptor).
   An element: its attributes written on the tag before it joins the page (an attribute read once is there), then every value bound with the
   kits' one binding (bindElement: properties, on<Name> handlers), then the descriptor's after(el, data). A class component: create(host, data,
   options). Samples ({ $data: name }) come from drishti_gallery-datasets.js, each made once per page. Drishti.gallery.mount. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});

  /* the libraries an example of a family needs beside its own (a chart's kinds are registered by the libraries beside the chart core) */
  const FAMILIES = {
    chart: ['drishti-chart-core', 'drishti-chart-kinds', 'drishti-chart-panels', 'drishti-chart-vega', 'drishti-maps', 'drishti-chart-maps'],
    tree: ['drishti-tree-core', 'drishti-tree-grid', 'drishti-tree-spans', 'drishti-tree-decomposition'],
    graph: ['drishti-graph-core', 'drishti-graph-table'],
    grid: ['drishti-tables', 'drishti-grid-model', 'drishti-grid-window', 'drishti-grid-view', 'drishti-grid-live'],
    inputs: ['drishti-inputs-core', 'drishti-inputs-dates', 'drishti-inputs-code', 'drishti-inputs-forms', 'drishti-inputs-filters', 'drishti-inputs-more']
  };
  const familyOf = (lib) => { const m = /^drishti-(chart|tree|graph|grid|inputs)(?:-|$)/.exec(lib || ''); return m ? m[1] : null; };

  /**
   * The libraries a page of one library needs: its family's set with the library itself (or the library alone).
   * @param {string} library
   * @returns {string[]}
   */
  function librariesFor(library) { const f = familyOf(library); return f ? FAMILIES[f].concat(FAMILIES[f].indexOf(library) < 0 ? [library] : []) : [library]; }

  /**
   * What the mounter and the writer read: the kit table, the samples (each made once) and the gallery's data and libraries.
   * @param {{data?: Object, E?: Object, mapsBase?: string, download?: Function}} [o] mapsBase: the map shapes' folder (the drilled map's stand-in reads it); download: the page's own file hook (the 'download' sample)
   * @returns {{kits: Object[], datasets: Object, data: Object, E: Object, make: function(string): *}}
   */
  function context(o) {
    const E = (o && o.E) || NS.elements, made = new Map();
    const G = { kits: (E.kits && E.kits.KIT_ELEMENTS) || [], datasets: GAL.datasets || {}, data: (o && o.data) || GAL.data, E: E, mapsBase: (o && o.mapsBase) || '', download: (o && o.download) || null, librariesFor: librariesFor };
    G.make = (name) => {
      if (!made.has(name)) {
        const d = G.datasets[name];
        if (!d) { throw new Error('no dataset named "' + name + '"'); }
        made.set(name, d.make(G));
      }
      return made.get(name);
    };
    G.dataOf = (desc) => { const out = {}; GAL.code.samplesOf(desc, G).forEach((s) => { out[s.as] = G.make(s.name); }); return out; };
    return G;
  }

  /**
   * Every example of the demos, by id: { demo, index, example }.
   * @param {Object[]} [demos]
   * @returns {Map<string, {demo: Object, index: number, example: Object}>}
   */
  function examples(demos) {
    const out = new Map();
    (demos || GAL.demos || []).forEach((d) => { if (isDescribed(d)) { d.examples.forEach((ex, i) => out.set(ex.id, { demo: d, index: i, example: ex })); } });
    return out;
  }

  /** Whether a demo is written as descriptors (its examples carry element or component), not as the older build and mount. */
  function isDescribed(d) { return !!(d && Array.isArray(d.examples) && d.examples.length && d.examples.every((x) => x && (x.element || x.component))); }

  /**
   * Whether an example draws a view that fills the box it is given (a grid, a chart, a graph, a tree, a board: elements with mount()), or a
   * class component: such a host gets a fixed height (the descriptor's, default 360) and the element fills it; an input keeps its own height.
   * @param {Object} desc
   * @param {Object} G
   * @returns {boolean}
   */
  function fills(desc, G) {
    if (desc.component) { return true; }
    const row = G.kits.find((r) => r.tag === desc.element.tag);
    return !!(row && row.methods.indexOf('mount') >= 0);
  }

  /** The library that defines an example's element or class. */
  function libraryOf(desc, G) {
    if (desc.component) { return desc.component.split('#')[0]; }
    const row = G.kits.find((r) => r.tag === desc.element.tag);
    return row ? row.library : '';
  }

  /**
   * A descriptor with the options panel's values put in: a name the element has as an attribute goes on the tag, any other into the panel's
   * property (props.options, or the property the demo names); a class component's into its options.
   * @param {Object} desc
   * @param {Object} values name -> value (undefined or '' leaves the descriptor's own)
   * @param {Object} G
   * @param {string} [panel]
   * @returns {Object}
   */
  function withValues(desc, values, G, panel) {
    const keys = Object.keys(values || {}).filter((k) => values[k] !== undefined && values[k] !== '');
    if (!keys.length) { return desc; }
    const out = Object.assign({}, desc);
    if (desc.component) {
      out.options = Object.assign({}, desc.options || {});
      keys.forEach((k) => { out.options[k] = values[k]; });
      return out;
    }
    const e = desc.element, row = G.kits.find((r) => r.tag === e.tag), p = panel || 'options';
    out.element = Object.assign({}, e, { attrs: Object.assign({}, e.attrs || {}), props: Object.assign({}, e.props || {}) });
    out.element.props[p] = Object.assign({}, (e.props || {})[p] || {});
    keys.forEach((k) => {
      const a = k.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase());
      if (row && row.attributes.indexOf(a) >= 0 && !(e.props && e.props[p] && k in e.props[p])) { out.element.attrs[a] = values[k]; } else { out.element.props[p][k] = values[k]; }
    });
    return out;
  }

  /**
   * Draws one example in a host.
   * @param {HTMLElement} host
   * @param {Object} desc the descriptor
   * @param {Object} G context()
   * @returns {{element: Element, target: Element, ready: Promise, destroy: function(): void, flat: ?Object}}
   */
  function example(host, desc, G) {
    const doc = host.ownerDocument, code = GAL.code, data = G.dataOf(desc);
    if (desc.component) {
      const options = desc.options === undefined ? undefined : code.fillRefs(desc.options, G.make);
      host.style.minHeight = (desc.height || 360) + 'px';
      const made = desc.create(host, data, options);
      return { element: host, target: host, flat: null, made: made, ready: Promise.resolve(made && made.ready).catch(() => {}) /* silent: the component shows its own error */,
        destroy: () => { if (made && typeof made.destroy === 'function') { made.destroy(); } host.textContent = ''; } };
    }
    const e = desc.element, el = doc.createElement(e.tag);
    Object.keys(e.attrs || {}).forEach((a) => { const v = e.attrs[a]; if (v === true) { el.setAttribute(a, ''); } else if (v !== false && v !== null && v !== undefined) { el.setAttribute(a, String(v)); } });
    host.appendChild(el);
    const flat = code.flatValues(desc, G, G.make);
    const binding = G.E.kits.bindElement(el, flat);
    if (desc.after) { desc.after(el, data); }
    const c = el.component || el.chart || el.grid || el.graph || el.tree || null;
    return {
      element: el, target: el, flat: flat, binding: binding,
      ready: Promise.resolve(c && c.ready).catch(() => {}) /* silent: a component that failed shows its own error in its frame */,
      destroy: () => { binding.release(); const k = el.component || el.grid || el.chart; if (k && typeof k.destroy === 'function') { k.destroy(); } el.remove(); }
    };
  }
  /** The most sample rows a Playground page writes out (its code and its Data grid); the stage itself draws every row. */
  const PAGE_ROWS = 500;

  /**
   * A server's stand-in written into a page: its own source when its dataset says it is self-contained (`selfContained: true`: it reads
   * nothing outside itself), else null (the note beside it says what it stands for).
   */
  function standIn(f, spec) {
    const src = Function.prototype.toString.call(f);
    return spec && spec.selfContained && !/\[native code\]/.test(src) ? src : 'null';
  }

  /** True when JSON cannot carry a sample into a page: an object holding functions (a datasource, say) or an instance of a class (a columnar table). */
  function holdsFunctions(v) {
    if (!v || typeof v !== 'object' || Array.isArray(v)) { return false; }
    const proto = Object.getPrototypeOf(v);
    return (proto !== Object.prototype && proto !== null) || Object.keys(v).some((k) => typeof v[k] === 'function');
  }


  /**
   * What the Playground page edits for an example: the HTML, and JavaScript that starts with the samples (the first rows as `rows`, which
   * the page's Data grid edits) followed by the plain form's own lines. A sample that is a function (a server's stand-in) is written as its own source when its dataset is self-contained, else null.
   * @param {Object} desc
   * @param {Object} G
   * @returns {?{html: string, js: string, rows: ?Object[], uses: string[]}} null when a sample cannot be written into a page (an object holding functions)
   */
  function pageSource(desc, G) {
    const w = GAL.code.write(desc, G), samples = GAL.code.samplesOf(desc, G);
    if (samples.some((s) => holdsFunctions(G.make(s.name)))) { return null; }   // no editable page: the Examples tab draws it
    let rowsAs = null;
    const parts = samples.map((s) => {
      const v = G.make(s.name);
      if (!rowsAs && Array.isArray(v) && v.length && typeof v[0] === 'object') { rowsAs = s.as; return { line: '  ' + s.as + ': rows' }; }
      return typeof v === 'function' ? { line: '  ' + s.as + ': ' + standIn(v, G.datasets && G.datasets[s.name]), note: s.words } : { line: '  ' + s.as + ': ' + JSON.stringify(v) };
    }).map((p, i, all) => p.line + (i < all.length - 1 ? ',' : '') + (p.note ? '   // ' + p.note : ''));   // the comma before the note, never inside it
    const all = rowsAs ? G.make(samples.find((s) => s.as === rowsAs).name) : null;
    const rows = all ? all.slice(0, PAGE_ROWS) : null;      // the first rows only: a 20,000-row sample written out as code would freeze the page
    const lines = w.plain.split('\n'), open = lines.findIndex((l) => /^Drishti\.elements\.load\(/.test(l));
    const html = lines.slice(0, lines.indexOf('<script src="/elements/drishti-kernel/drishti_kernel.js"></script>')).join('\n');
    const body = lines.slice(open + 1, lines.lastIndexOf('});')).map((l) => l.replace(/^ {2}/, '')).join('\n');
    const js = ['// ---- data ----', 'const rows = ' + JSON.stringify(rows || [], null, 2) + ';', '// ---- end of data ----', '',
      'const data = {', parts.join('\n'), '};', '', body].join('\n');
    const reached = desc.component ? GAL.code.usedLibraries(desc.create, G) : [];   // the libraries a class example's create reaches (E.inputs_core...), as the printed form loads them
    return { html: html, js: js, rows: rows, uses: librariesFor(libraryOf(desc, G)).concat(desc.component ? reached : ['drishti-kits']) };
  }

  GAL.mount = { context: context, example: example, examples: examples, isDescribed: isDescribed, libraryOf: libraryOf, librariesFor: librariesFor,
    withValues: withValues, pageSource: pageSource, fills: fills, FAMILIES: FAMILIES, familyOf: familyOf };
}(typeof window !== 'undefined' ? window : globalThis));

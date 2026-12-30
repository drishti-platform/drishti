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
/* The registry: how a core reaches a feature it never names. A feature library `provide`s something under a point and a name (a view kind,
   a tree layout, a locale's words); the core asks for it by that point and name. `provided` answers with what is on the page now and
   never loads; `need` loads the library the manifest says provides it, then answers. What a library provides is written in its manifest
   (`provides`: {point: [names]}), so the loader knows the provider before it is on the page. The registry holds code and tables, never a
   person's data. It lives on window.Drishti.elements.registry, so two copies of a bundle (a pack and a single library) share one. */
import { load, providerLibraries } from './drishti_loader.js';

function table() {
  const r = typeof window !== 'undefined' ? window : globalThis, D = r.Drishti = r.Drishti || {}, E = D.elements = D.elements || {};
  return (E.registry = E.registry || {});
}

/**
 * A feature library adds something to a point as it loads. The first registration of a name is kept (a bundle loaded twice, or a pack
 * and a single library, register once); `replace` lets a host override on purpose.
 * @param {string} point for example "tree.layout"
 * @param {string} name for example "grid"
 * @param {*} value what the point's owner reads (a function, a table)
 * @param {{replace: boolean}} [o]
 * @returns {boolean} true when the value was stored
 */
export function provide(point, name, value, o) {
  const t = table(), p = t[point] = t[point] || {};
  if (Object.prototype.hasOwnProperty.call(p, name) && !(o && o.replace)) { return false; }
  p[name] = value;
  return true;
}

/**
 * What is on the page under a point and a name now, or undefined. Never loads anything.
 * @param {string} point
 * @param {string} name
 * @returns {*}
 */
export function provided(point, name) {
  const p = table()[point];
  return p && Object.prototype.hasOwnProperty.call(p, name) ? p[name] : undefined;
}

/**
 * Asks for what a point's owner needs: answers at once when it is on the page, else loads the library the manifest says provides it
 * (a host's own, from register({ provides })) and answers with it.
 * @param {string} point
 * @param {string} name
 * @returns {Promise<*>} rejected, in words, when no library provides it
 */
export function need(point, name) {
  const have = provided(point, name);
  if (have !== undefined) { return Promise.resolve(have); }
  const lib = (providerLibraries(point)[name] || [])[0];
  if (!lib) { return Promise.reject(new Error('need ' + point + ' ' + name + ': no library provides it')); }
  return load(lib).then(() => {
    const got = provided(point, name);
    if (got === undefined) { throw new Error('need ' + point + ' ' + name + ': ' + lib + ' loaded but did not provide it'); }
    return got;
  });
}

/**
 * The names known under a point, loaded or not (the manifest's and the page's), in the order first seen.
 * @param {string} point
 * @returns {string[]}
 */
export function providers(point) {
  const out = Object.keys(providerLibraries(point));
  Object.keys(table()[point] || {}).forEach((n) => { if (out.indexOf(n) < 0) { out.push(n); } });
  return out;
}

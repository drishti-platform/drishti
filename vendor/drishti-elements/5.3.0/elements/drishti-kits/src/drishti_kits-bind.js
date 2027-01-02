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
/* drishti-kits, the one binding: the framework kits (React, Vue, Angular, Svelte) and a plain page all bind an Elements custom element through
   bindElement. It reads the element's contract from the kit table (drishti_kits-table.js, generated from the code with docs/WEB_COMPONENTS.md) and
   sorts a flat set of values by name: an on<Name> function listens to the DOM event drishti:<name>, a property of the element is set as a property
   (only when it changed, by identity), an attribute is written as an attribute (true as present, false, null or undefined as absent). No framework
   is imported; nothing touches a window until a binding is made, so every module imports under a server. */
import { KIT_ELEMENTS } from './drishti_kits-table.js';

/**
 * One custom element's contract as the kits read it (a row of the generated table).
 * @typedef {Object} KitElement
 * @property {string} tag the tag name
 * @property {string} name the component name the kits give it (PascalCase of the tag)
 * @property {string} library the library whose install defines it
 * @property {Array<string>} attributes the attributes it watches or reads, not counting those that are also properties
 * @property {Array<string>} properties the properties a kit sets
 * @property {Array<string>} methods its public methods
 * @property {Array<string>} events the DOM events it sends (a name ending in a placeholder in angle brackets is a family)
 */

/**
 * A binding of one element: set gives it the next values, release takes every listener off.
 * @typedef {Object} KitBinding
 * @property {function(Object): void} set applies a changed set of values
 * @property {function(): void} release takes the listeners off (the element keeps its last properties and attributes)
 */

/** Plain HTML attributes a kit passes to the element as they are, with primitive values only (data-* and aria-* too). */
export const KIT_PASSED = Object.freeze(['role', 'title', 'hidden', 'tabIndex', 'lang', 'dir', 'id', 'slot']);

/**
 * The plain attributes a kit component gives the element it draws besides the element's own: style, and data-*, aria-* and the plain HTML
 * attributes of KIT_PASSED with primitive values. The React and Svelte kits both draw them this way.
 * @param {Object} values
 * @returns {Object<string, *>}
 */
export function passedAttributes(values) {
  const p = values || {}, out = {};
  if (p.style) { out.style = p.style; }
  Object.keys(p).forEach((k) => {
    const v = p[k], plain = v === null || ['string', 'number', 'boolean'].indexOf(typeof v) >= 0;
    if (plain && (KIT_PASSED.indexOf(k) >= 0 || /^(data|aria)-/.test(k))) { out[k] = v; }
  });
  return out;
}

/** The names a kit never forwards to the element: the framework's own and the ones each kit passes to the markup itself. */
export const KIT_RESERVED = Object.freeze(['children', 'className', 'class', 'style', 'id', 'key', 'ref', 'slot']);

const BY_TAG = new Map(KIT_ELEMENTS.map((e) => [e.tag, e]));

/**
 * The kit table's row of a tag, or null when Elements defines no such element.
 * @param {string} tag
 * @returns {?KitElement}
 */
export function kitElement(tag) { return BY_TAG.get(String(tag || '').toLowerCase()) || null; }

/**
 * The camelCase form of a kebab name (as-of: asOf).
 * @param {string} name
 * @returns {string}
 */
export function camelName(name) { return String(name).replace(/-([a-z0-9])/g, (m, c) => c.toUpperCase()); }

/**
 * The kebab form of a camelCase name (cellClicked: cell-clicked).
 * @param {string} name
 * @returns {string}
 */
export function kebabName(name) { return String(name).replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()); }

/**
 * The handler name a kit gives a DOM event (drishti:cell-clicked: onCellClicked; elements-view:painted: onPainted).
 * @param {string} event
 * @returns {string}
 */
export function handlerName(event) {
  const n = camelName(String(event).replace(/^[a-z-]+:/, ''));
  return 'on' + n.charAt(0).toUpperCase() + n.slice(1);
}

/**
 * The DOM event a handler name stands for on an element: the element's own event of that handler name when it has one, else drishti:kebab-name
 * (onCellClicked: drishti:cell-clicked). Null when the name is no handler name.
 * @param {string} handler
 * @param {?KitElement} [spec]
 * @returns {?string}
 */
export function handlerEvent(handler, spec) {
  const m = /^on([A-Z][\w]*)$/.exec(String(handler));
  if (!m) { return null; }
  const own = spec && spec.events.find((e) => e.indexOf('<') < 0 && handlerName(e) === handler);
  return own || 'drishti:' + kebabName(m[1].charAt(0).toLowerCase() + m[1].slice(1));
}

/**
 * Sorts a flat set of values for one element: listeners (by DOM event), properties and attributes (by attribute name). Reserved names and values
 * that are none of the three are left out.
 * @param {Object} values
 * @param {?KitElement} spec
 * @returns {{on: Object<string, Function>, props: Object<string, *>, attrs: Object<string, *>}}
 */
export function sortValues(values, spec) {
  const out = { on: {}, props: {}, attrs: {} }, v = values || {};
  const props = spec ? spec.properties : [], attrs = spec ? spec.attributes : [];
  Object.keys(v).forEach((k) => {
    if (KIT_RESERVED.indexOf(k) >= 0) { return; }
    const ev = typeof v[k] === 'function' ? handlerEvent(k, spec) : null;
    if (ev) { out.on[ev] = v[k]; return; }
    if (props.indexOf(k) >= 0) { out.props[k] = v[k]; return; }
    const a = attrs.indexOf(k) >= 0 ? k : kebabName(k);
    if (attrs.indexOf(a) >= 0) { out.attrs[a] = v[k]; }
  });
  return out;
}

/**
 * The text an attribute value is written as: true as present (''), false, null and undefined as absent (null), anything else as its string.
 * @param {*} value
 * @returns {?string}
 */
export function attributeText(value) {
  if (value === true) { return ''; }
  if (value === false || value === null || value === undefined) { return null; }
  return typeof value === 'object' ? null : String(value);
}

/**
 * The attributes a kit writes into the markup when it draws the element (so a server-drawn page has them, and an attribute the element reads once
 * is there when it joins the page): the element's attributes among the values, by attribute name, with their text.
 * @param {Object} values
 * @param {?KitElement} spec
 * @returns {Object<string, string>}
 */
export function markupAttributes(values, spec) {
  const out = {}, attrs = sortValues(values, spec).attrs;
  Object.keys(attrs).forEach((a) => { const t = attributeText(attrs[a]); if (t !== null) { out[a] = t; } });
  return out;
}

/**
 * Binds one Elements custom element to a flat set of values, the way every kit does: onName functions (onCellClicked) listen to drishti:kebab-name (drishti:cell-clicked) and are
 * called with (detail, event); properties are set only when they changed (by identity), after the element is defined, so a value given before
 * the library loaded is not hidden from the element's own setter; attributes are written only when their text changed, and one the binding
 * wrote is taken off again when its value goes away; className (space-separated) adds its classes and takes off only those it added before, so
 * the classes an element gives itself stay. run wraps each handler call (Angular's NgZone.run).
 * @param {Element} el the element
 * @param {Object} [values] the first values
 * @param {{tag?: string, run?: Function}} [opts] tag: the element's tag when el has no localName
 * @returns {KitBinding}
 */
export function bindElement(el, values, opts) {
  const o = opts || {}, tag = o.tag || (el && el.localName) || '', spec = kitElement(tag);
  const run = typeof o.run === 'function' ? o.run : (f) => f();
  const handlers = {}, listeners = {}, written = {}, lastProps = {};
  let classes = [];
  let pending = null, released = false;
  const registry = () => { const d = el && el.ownerDocument, w = d && d.defaultView; return (w && w.customElements) || null; };
  const setProps = (props) => {
    Object.keys(props).forEach((k) => {
      if (props[k] === undefined || (k in lastProps && lastProps[k] === props[k])) { return; }
      lastProps[k] = props[k];
      el[k] = props[k];
    });
  };
  const setClasses = (text) => {
    const want = String(text || '').split(/\s+/).filter(Boolean);
    if (!el.classList) { return; }
    classes.forEach((c) => { if (want.indexOf(c) < 0) { el.classList.remove(c); } });
    want.forEach((c) => { if (!el.classList.contains(c)) { el.classList.add(c); } });
    classes = want;
  };
  const apply = (next) => {
    if (released) { return; }
    const s = sortValues(next, spec);
    setClasses((next || {}).className);
    Object.keys(s.attrs).forEach((a) => {
      const t = attributeText(s.attrs[a]);
      if (t === null) {
        if (written[a] && el.getAttribute(a) !== null && el.removeAttribute) { el.removeAttribute(a); }
        delete written[a];
      } else if (el.getAttribute(a) !== t) { el.setAttribute(a, t); written[a] = true; } else { written[a] = true; }
    });
    Object.keys(written).forEach((a) => { if (!(a in s.attrs) && el.getAttribute(a) !== null && el.removeAttribute) { el.removeAttribute(a); delete written[a]; } });
    Object.keys(listeners).forEach((ev) => { if (!s.on[ev]) { el.removeEventListener(ev, listeners[ev]); delete listeners[ev]; delete handlers[ev]; } });
    Object.keys(s.on).forEach((ev) => {
      handlers[ev] = s.on[ev];
      if (!listeners[ev]) { listeners[ev] = (e) => { const h = handlers[ev]; if (h) { run(() => h(e && e.detail, e)); } }; el.addEventListener(ev, listeners[ev]); }
    });
    const reg = registry();
    if (reg && tag && !reg.get(tag)) {
      pending = Object.assign(pending || {}, s.props);
      reg.whenDefined(tag).then(() => { if (pending && !released) { const p = pending; pending = null; setProps(p); } });
      return;
    }
    const all = Object.assign(pending || {}, s.props);
    pending = null;
    setProps(all);
  };
  apply(values);
  return {
    set: apply,
    release: () => { Object.keys(listeners).forEach((ev) => { el.removeEventListener(ev, listeners[ev]); }); Object.keys(listeners).forEach((ev) => { delete listeners[ev]; delete handlers[ev]; }); released = true; pending = null; }
  };
}

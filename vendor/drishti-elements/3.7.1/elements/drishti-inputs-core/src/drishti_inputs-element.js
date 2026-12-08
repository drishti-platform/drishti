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
/* The web components of drishti-inputs: <drishti-date>, <drishti-date-range>, <drishti-time>, <drishti-datetime>, <drishti-tree-picker>, <drishti-multiselect>,
   <drishti-combobox>, <drishti-select>, <drishti-form>, <drishti-file-drop>, <drishti-filter-bar>, <drishti-code>, <drishti-code-diff> <drishti-switch>, <drishti-button>, <drishti-button-group>, <drishti-split>, <drishti-tabs>, <drishti-nav-list> and <drishti-column-map>. Each is its class drawn into the
   element: options as a property (el.options = {...}), or as attributes for the simple ones (label, calendar, mode, value, readonly);
   el.value reads and sets the value (el.disabled turns a select off and on); el.component is the plain API; events come out as drishti:<name> DOM events (drishti:change).
   No shadow root, so the page's tokens and the library's style sheet reach them.
   The inputs libraries are separate, so each defines its own elements: it registers them here (registerInputElements, as it loads) and defines them
   on the page in its own install (defineInputElementSet). INPUT_ELEMENTS is the table of every one registered so far, whichever libraries are on the page. */

// each inputs library adds its own elements as it loads, so this is every one of the libraries on the page
/** Every element of drishti-inputs and the class it draws. */
export const INPUT_ELEMENTS = {};

/** @private how each element behaves: `always` (draws on connect even with no attributes) and `native` (<drishti-select native>) */
const FLAGS = {};

const ATTRS = ['label', 'calendar', 'mode', 'value', 'readonly', 'as-of', 'placeholder', 'name', 'disabled', 'help', 'variant', 'action'];

/** @private options from the element's attributes */
function fromAttributes(el) {
  const o = {};
  ATTRS.forEach((a) => {
    if (!el.hasAttribute(a)) { return; }
    const v = el.getAttribute(a), key = a === 'readonly' ? 'readOnly' : a === 'as-of' ? 'asOf' : a;
    o[key] = a === 'readonly' || a === 'disabled' ? true : v;
  });
  if (el.hasAttribute('options-json')) { Object.assign(o, JSON.parse(el.getAttribute('options-json'))); }
  return o;
}

/**
 * Adds a library's elements to INPUT_ELEMENTS (it does not define them on a page).
 * @param {Object<string, Function>} table element name -> the class it draws
 * @param {{always?: string[], native?: string[]}} [flags] the names that draw on connect with no attributes, and the one that takes `native`
 * @returns {string[]} the names it added
 */
export function registerInputElements(table, flags = {}) {
  const names = Object.keys(table);
  names.forEach((n) => { INPUT_ELEMENTS[n] = table[n]; FLAGS[n] = { always: (flags.always || []).includes(n), native: (flags.native || []).includes(n) }; });
  return names;
}

/**
 * Defines the named elements (once each) on a registry.
 * @param {CustomElementRegistry} registry
 * @param {Window} win
 * @param {string[]} names
 * @returns {void}
 */
export function defineInputElementSet(registry, win, names) {
  names.forEach((name) => {
    if (registry.get(name)) { return; }
    const Cls = INPUT_ELEMENTS[name], flag = FLAGS[name] || {};
    registry.define(name, class extends win.HTMLElement {
      connectedCallback() { if (!this.component && (this.attributes.length > 1 || this.hasAttribute('options-json') || flag.always)) { this.make(fromAttributes(this)); } }
      make(o) { if (this.component) { this.component.destroy(); } this.component = new Cls(this, flag.native && this.hasAttribute('native') ? Object.assign({ native: true }, o) : o); }   // <drishti-select native>: a pick fires change as a native select's did
      set options(o) { this.make(Object.assign(fromAttributes(this), o)); }
      get options() { return this.component ? this.component.o : null; }
      get value() { return this.component && this.component.getValue ? this.component.getValue() : null; }
      set value(v) { if (this.component && this.component.setValue) { this.component.setValue(v); } }
      get disabled() { return !!(this.component && this.component.o && this.component.o.disabled); }
      set disabled(v) { if (this.component && this.component.setDisabled) { this.component.setDisabled(!!v); } }
      focus(o) { if (this.component && this.component.focus) { this.component.focus(); } else { super.focus(o); } }
      disconnectedCallback() { /* kept: an element moved in the page keeps its component */ }
    });
  });
}

/**
 * What a library's `install` does for its elements: defines them on the page's registry (nothing happens without a document).
 * @param {Window} root
 * @param {string[]} names the library's own elements
 * @returns {void}
 */
export function installInputElements(root, names) {
  if (root && root.document && root.customElements) { defineInputElementSet(root.customElements, root, names); }
}

/**
 * Defines the elements (once each) on a registry.
 * @param {CustomElementRegistry} registry
 * @param {Window} win
 * @returns {void}
 */
export function defineInputElements(registry, win) {
  defineInputElementSet(registry, win, Object.keys(INPUT_ELEMENTS));
}

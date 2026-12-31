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
   <drishti-combobox>, <drishti-select>, <drishti-form>, <drishti-file-drop>, <drishti-filter-bar>, <drishti-code>, <drishti-code-diff> <drishti-switch>, <drishti-button>, <drishti-button-group>, <drishti-split>, <drishti-tabs>, <drishti-nav-list>, <drishti-column-map>, <drishti-number>, <drishti-slider>, <drishti-masked>, <drishti-tags>, <drishti-accordion> and <drishti-wizard>. Each is its class drawn into the
   element: options as a property (el.options = {...}), or as attributes for the simple ones (label, calendar, mode, value, readonly);
   el.value reads and sets the value (el.disabled turns a select off and on); el.component is the plain API; events come out as drishti:<name> DOM events (drishti:change).
   No shadow root, so the page's tokens and the library's style sheet reach them. The elements a library registers as `form` are
   form-associated: a surrounding <form> submits their value under their name, is reset with them, turns them off with a fieldset and
   asks them whether they are valid (each component's formValue and validity, kept in step on every change).
   The inputs libraries are separate, so each defines its own elements: it registers them here (registerInputElements, as it loads) and defines them
   on the page in its own install (defineInputElementSet). INPUT_ELEMENTS is the table of every one registered so far, whichever libraries are on the page. */

import { tx } from '../../drishti-kernel/src/drishti_index.js';

/**
 * A component's value as a surrounding form submits it, the one rule for every form-associated input that has no formValue of its own:
 * nothing (null, empty text, an empty list, false) is not submitted; true is "on" (as a checkbox); a list is one entry per item under the
 * name; a picked option ({value, label}) is its value; a range ({from, to}) is "from/to" (an ISO 8601 interval); anything else is its text.
 * @param {*} v the component's getValue()
 * @param {string} name the element's name (the entries of a list go under it)
 * @param {?Function} FormDataCls the page's FormData (a list needs it; none: the items joined by commas)
 * @returns {(?string|FormData)}
 */
export function formEntry(v, name, FormDataCls) {
  if (v === null || v === undefined || v === '' || v === false) { return null; }
  if (v === true) { return 'on'; }
  if (Array.isArray(v)) {
    if (!v.length) { return null; }
    if (!FormDataCls) { return v.map(String).join(','); }
    const f = new FormDataCls();
    v.forEach((x) => f.append(name, String(x)));
    return f;
  }
  if (typeof v === 'object') {
    if ('value' in v) { return formEntry(v.value, name, FormDataCls); }
    if ('from' in v || 'to' in v) { return v.from || v.to ? (v.from || '') + '/' + (v.to || '') : null; }
  }
  return String(v);
}

// each inputs library adds its own elements as it loads, so this is every one of the libraries on the page
/** Every element of drishti-inputs and the class it draws. */
export const INPUT_ELEMENTS = {};

/** @private how each element behaves: `always` (draws on connect even with no attributes), `native` (<drishti-select native>) and `form` (form-associated) */
const FLAGS = {};

const ATTRS = ['label', 'calendar', 'mode', 'value', 'readonly', 'as-of', 'placeholder', 'name', 'disabled', 'help', 'variant', 'action', 'min', 'max', 'step', 'mask', 'required'];
const BOOLEAN = ['readonly', 'disabled', 'required'];

/** @private options from the element's attributes */
function fromAttributes(el) {
  const o = {};
  ATTRS.forEach((a) => {
    if (!el.hasAttribute(a)) { return; }
    const v = el.getAttribute(a), key = a === 'readonly' ? 'readOnly' : a === 'as-of' ? 'asOf' : a;
    o[key] = BOOLEAN.includes(a) ? true : v;
  });
  if (el.hasAttribute('options-json')) { Object.assign(o, JSON.parse(el.getAttribute('options-json'))); }
  return o;
}

/**
 * Adds a library's elements to INPUT_ELEMENTS (it does not define them on a page).
 * @param {Object<string, Function>} table element name -> the class it draws
 * @param {{always?: string[], native?: string[], form?: string[]}} [flags] the names that draw on connect with no attributes, the one that takes `native`,
 *   and the form-associated ones (their component has getValue, setValue and may have formValue and validity)
 * @returns {string[]} the names it added
 */
export function registerInputElements(table, flags = {}) {
  const names = Object.keys(table);
  names.forEach((n) => { INPUT_ELEMENTS[n] = table[n]; FLAGS[n] = { always: (flags.always || []).includes(n), native: (flags.native || []).includes(n), form: (flags.form || []).includes(n) }; });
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
      static get formAssociated() { return !!flag.form; }
      constructor() { super(); if (flag.form && this.attachInternals) { this.internals = this.attachInternals(); } }
      connectedCallback() { if (!this.component && (this.attributes.length > 1 || this.hasAttribute('options-json') || flag.always)) { this.make(fromAttributes(this)); } }
      make(o) {
        if (this.component) { this.component.destroy(); }
        if (this.internals) { o = Object.assign({}, o); delete o.name; }   // the element itself is the form's field (ElementInternals): no second field of the name (the Select's hidden input)
        this.component = new Cls(this, flag.native && this.hasAttribute('native') ? Object.assign({ native: true }, o) : o);   // <drishti-select native>: a pick fires change as a native select's did
        if (this.internals) { this.initial = this.component.getValue(); this.component.formSync = () => this.toForm(); ['change', 'input', 'invalid'].forEach((n) => this.component.on(n, () => this.toForm())); this.toForm(); }
      }
      /** @private tells the surrounding form the value (formValue, or formEntry of getValue) and whether it is valid (validity, the component's own message, or required and empty) */ toForm() {
        const c = this.component, f = this.internals;
        if (!c || !f) { return; }
        const v = c.formValue ? c.formValue() : formEntry(c.getValue(), this.getAttribute('name') || '', this.ownerDocument.defaultView.FormData);
        f.setFormValue(v === null || v === undefined ? null : v);
        const anchor = c.input || c.button || undefined, said = c.msg && c.msg.textContent;
        const bad = c.validity ? c.validity() : this.classList.contains('di-invalid') && said ? { flags: { badInput: true }, message: said, anchor: anchor }
          : c.o && c.o.required && v === null ? { flags: { valueMissing: true }, message: tx('This field is required'), anchor: anchor } : null;
        if (bad && bad.message) { f.setValidity(bad.flags || { customError: true }, bad.message, bad.anchor || undefined); } else { f.setValidity({}); }
      }
      formResetCallback() { const c = this.component; if (c) { if (c.clearMsg) { c.clearMsg(); } c.setValue(this.initial); this.toForm(); } }   // a reset clears a refusal too
      formDisabledCallback(off) {   // a disabled fieldset: the component's own setDisabled, or its native controls turned off (and only those back on)
        const c = this.component;
        if (!c) { return; }
        if (c.setDisabled) { c.setDisabled(!!off); return; }
        if (off) { this.offByForm = Array.prototype.filter.call(this.querySelectorAll('input, button, select, textarea'), (e) => !e.disabled); this.offByForm.forEach((e) => { e.disabled = true; }); if (c.pop) { c.pop.close(); } }
        else { (this.offByForm || []).forEach((e) => { e.disabled = false; }); this.offByForm = null; }
        this.classList.toggle('di-disabled', !!off);
      }
      formStateRestoreCallback(state) { if (this.component && typeof state === 'string') { this.component.setValue(state); this.toForm(); } }
      set options(o) { this.make(Object.assign(fromAttributes(this), o)); }
      get options() { return this.component ? this.component.o : null; }
      get value() { return this.component && this.component.getValue ? this.component.getValue() : null; }
      set value(v) { if (this.component && this.component.setValue) { this.component.setValue(v); this.toForm(); } }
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

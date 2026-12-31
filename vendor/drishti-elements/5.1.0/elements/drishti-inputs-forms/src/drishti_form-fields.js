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
/* A form's fields, drawn (drishti_form.js holds the state): each field by its widget (text, a number read loosely and shown grouped,
   money with its currency, a select or radios, a row of checkboxes, a checkbox or switch, the date, time, date-and-time and range
   pickers, the multi-select, the combobox, the tree picker, the code editor, a formula (a one-line code editor with the page's
   completion: options.mode, default rachana, and options.complete), a fieldset for an object, repeatable groups for an array of
   objects) or by a custom widget a page defines (defineWidget, or the form's widgets option). A field with a name is submitted by a
   surrounding server form: a native control carries the name, a picker writes hidden inputs. A field's hook puts data attributes on its
   control, so tutorials and tests find it. */
import { tx, attrAllowed } from '../../drishti-kernel/src/drishti_index.js';
import { formatNumber, isMasked, maskChip } from '../../drishti-values/src/drishti_index.js';
import { fieldsOf, getPath, parseField, words, currencyOf, offeredValues } from './drishti_schema.js';
import { DatePicker } from '../../drishti-inputs-dates/src/drishti_index.js';
import { DateRangePicker } from '../../drishti-inputs-dates/src/drishti_index.js';
import { TimePicker, DateTimePicker } from '../../drishti-inputs-dates/src/drishti_index.js';
import { MultiSelect } from '../../drishti-inputs-core/src/drishti_index.js';
import { Combobox } from '../../drishti-inputs-core/src/drishti_index.js';
import { TreePicker } from '../../drishti-inputs-core/src/drishti_index.js';
import { CodeEditor } from '../../drishti-inputs-code/src/drishti_index.js';
import { Select } from '../../drishti-inputs-core/src/drishti_index.js';
import { ColumnMap } from './drishti_column-map.js';
import { upgradeCodeArea } from '../../drishti-inputs-code/src/drishti_index.js';

const WIDGETS = new Map();

/**
 * What a custom widget is given.
 * @typedef {Object} WidgetContext
 * @property {Object} form the Form
 * @property {Object} field the field's schema
 * @property {string} path
 * @property {string} label
 * @property {*} value
 * @property {string} id the id its focusable element should take (the label points at it)
 * @property {boolean} readOnly
 * @property {boolean} required
 * @property {string} describedBy the ids of its help and problem, for aria-describedby
 * @property {function(*): void} set gives the form a new value
 * @property {function(): void} touch marks the field touched (its problem shows)
 */

/**
 * A custom widget: draws a field's control. Returns its element and, as it can, setValue(v), focus(), input (the focusable element)
 * and destroy().
 * @typedef {function(WidgetContext): {el: HTMLElement, setValue: function(*): void, focus: function(): void, input: HTMLElement, destroy: function(): void}} WidgetFactory
 */

/**
 * Defines a widget every form may name in a field's widget (a form's own widgets option wins over it).
 * @param {string} name
 * @param {WidgetFactory} factory
 * @returns {void}
 */
export function defineWidget(name, factory) { WIDGETS.set(name, factory); }

/**
 * A field's widget when the schema names none.
 * @param {Object} fs
 * @returns {string}
 */
export function defaultWidget(fs) {
  if (fs.enum) { return fs.enum.length <= 3 ? 'radio' : 'select'; }
  if (fs.type === 'boolean') { return 'checkbox'; }
  if (fs.type === 'columnmap') { return 'columnmap'; }
  if (fs.type === 'date' || fs.type === 'time' || fs.type === 'datetime' || fs.type === 'daterange' || fs.type === 'money') { return fs.type; }
  if (fs.type === 'array' && fs.items && fs.items.enum) { return 'multiselect'; }
  if (fs.format === 'textarea') { return 'textarea'; }
  if (fs.format === 'code') { return 'code'; }
  return 'text';
}

/**
 * The data attribute a hook name gives ("lookup-go" and "data-lookup-go" are data-lookup-go), lower-cased as the browser does (capitals,
 * _ . and : are taken, as in 5.0.0); null when refused. pathAttr, optionHook and submitHook (code-only options) name their attribute only through it. A name that starts with "on" (any
 * case) reads as an event handler: it is refused with an error, never turned into a data attribute.
 * @param {*} name
 * @returns {?string}
 * @throws {TypeError} when the name starts with "on"
 */
export function dataAttrOf(name) {
  if (typeof name !== 'string' || !name) { return null; }
  if (/^on/i.test(name)) {
    throw new TypeError('drishti-form: the attribute name "' + name.slice(0, 40) + '" starts with "on" (an event handler) and is refused: name a data-* attribute');
  }
  const l = name.toLowerCase(), n = l.indexOf('data-') === 0 ? l : 'data-' + l;   // as 5.0.0: HTML attribute names are case-blind (the browser lower-cases them), so PRICE, TRADE_STATUS or a.b keep working
  return /^data-[a-z0-9_.:-]+$/.test(n) ? n : null;   // a data-* name of these characters is inert by construction (the kernel's attrAllowed is stricter)
}

/**
 * Every attribute name a form's options and schema give, checked before anything is drawn: pathAttr, submitHook, and each field's hook
 * (a name) and optionHook, nested objects and array items included. A name that starts with "on" throws (dataAttrOf).
 * @param {Object} options the form's options
 * @returns {void}
 */
export function checkNames(options) {
  JSON.stringify(options.schema, (k, v) => ((k === 'hook' || k === 'optionHook') && dataAttrOf(v), v));   // every field at any depth
  dataAttrOf(options.pathAttr); dataAttrOf(options.submitHook);
}

/**
 * Puts a field's hook on its control: a name gives data-<name>, an object its attributes.
 * @param {Element} el
 * @param {(string|Object<string, string>)} hook
 * @returns {void}
 */
export function applyHook(el, hook) {
  if (!el || !hook) { return; }
  if (typeof hook === 'string') { const n = dataAttrOf(hook); if (n) { el.setAttribute(n, ''); } return; }
  // the kernel's one attribute check: a hook never sets an on* handler, a style or a name outside the allow-list
  Object.keys(hook).forEach((k) => { if (k === 'class') { String(hook[k]).split(/\s+/).filter(Boolean).forEach((c) => el.classList.add(c)); } else { const a = /^data-/i.test(k) ? dataAttrOf(k) : (attrAllowed(k) ? k : null); if (a) { el.setAttribute(a, hook[k] === true ? '' : String(hook[k])); } } });
}

/**
 * Draws one field into its block (the form keeps the part: {f, wrap, id, widget, input, custom, names}).
 * @param {Object} form the Form
 * @param {{key: string, path: string, field: Object, label: string, required: boolean}} f
 * @returns {HTMLElement}
 */
export function drawField(form, f) {
  const fs = f.field, id = form.id + '-' + f.path.replace(/[^\w]/g, '_'), ro = form.state !== 'editing' || !!fs.readOnly;
  const wrap = form.el('div', { cls: 'di-form-field di-t-' + fs.type, attrs: { [dataAttrOf(form.pathAttr) || 'data-path']: f.path } });
  const part = { f: f, wrap: wrap, id: id, widget: null, input: null, custom: null, names: null };
  form.parts.set(f.path, part);
  const msg = form.el('div', { cls: 'di-msg', attrs: { id: id + '-msg', 'aria-live': 'polite' } });
  const help = fs.description ? form.el('div', { cls: 'di-help', text: fs.description, attrs: { id: id + '-help' } }) : null;
  const described = [help ? id + '-help' : null, id + '-msg'].filter(Boolean).join(' ');
  const label = (forId) => form.el(forId ? 'label' : 'span', { cls: 'di-label' + (f.required ? ' di-label-req' : ''), attrs: forId ? { for: forId, id: id + '-label' } : { id: id + '-label' } }, [f.label]);
  const v = getPath(form.values, f.path), widget = fs.widget || defaultWidget(fs);
  const set = (val) => form.change(f.path, val);
  const touch = () => { form.touched.add(f.path); form.refresh(); };
  const named = (el) => { if (fs.name && el) { el.setAttribute('name', fs.name); } return el; };
  if (isMasked(v) && fs.type !== 'object' && !(fs.type === 'array' && fs.items && fs.items.type === 'object')) {   // a restricted value: the chip, never an input
    part.masked = true;
    const chip = maskChip(form.doc, v, { words: true });
    wrap.append(label(null), form.el('span', { cls: 'di-form-masked' }, [chip]), help || '', msg);
    return wrap;
  }
  if (fs.type === 'object') {
    const box = form.el('fieldset', { cls: 'di-fieldset' }, [form.el('legend', { text: f.label })]);
    if (help) { box.appendChild(help); }
    fieldsOf(fs, f.path).forEach((sub) => box.appendChild(drawField(form, sub)));
    applyHook(box, fs.hook);
    wrap.appendChild(box);
    return wrap;
  }
  if (fs.type === 'array' && fs.items && fs.items.type === 'object') { return drawRepeat(form, f, wrap, msg, help, ro); }
  const factory = (form.o.widgets && form.o.widgets[widget]) || WIDGETS.get(widget);
  const mount = (Cls, opts) => { const host = form.el('div', { cls: 'di-form-widget' }); part.widget = new Cls(host, Object.assign({ label: f.label }, fs.options, opts)); part.names = fs.name ? form.el('span', { cls: 'di-names', attrs: { hidden: true } }) : null; return host; };
  const opts = () => offeredValues(fs.items && fs.items.enum ? Object.assign({}, fs.items, { dependsOn: fs.dependsOn, parents: fs.parents }) : fs, form.values, f.path).map((x) => {
    const all = fs.enum || (fs.items && fs.items.enum) || [], labels = fs.enumLabels || (fs.items && fs.items.enumLabels), i = all.indexOf(x);
    return { value: x, label: labels && i >= 0 ? labels[i] : String(x) };
  });
  let control;
  if (factory) {
    const ret = part.custom = factory({ form: form, field: fs, path: f.path, label: f.label, value: v, id: id, readOnly: ro, required: f.required, describedBy: described, set: set, touch: touch });
    control = ret.el;
    part.input = ret.input || null;
    part.names = fs.name ? form.el('span', { cls: 'di-names', attrs: { hidden: true } }) : null;
    applyHook(part.input || control, fs.hook);
    wrap.append(fs.noLabel ? '' : part.input ? label(part.input.id || id) : label(null), control, help || '', msg);
    if (part.names) { wrap.appendChild(part.names); }
    return wrap;
  }
  switch (widget) {
    case 'checkbox': case 'switch': {
      const box = part.input = named(form.el('input', { attrs: { type: 'checkbox', id: id, role: widget === 'switch' ? 'switch' : null, 'aria-describedby': described, disabled: ro || null,
        value: fs.nameValue !== undefined ? String(fs.nameValue) : 'true' } }));
      box.checked = !!v;
      box.addEventListener('change', () => { set(box.checked); touch(); });
      applyHook(box, fs.hook);
      wrap.append(form.el('label', { cls: 'di-check-label', attrs: { for: id } }, [box, ' ' + f.label]), help || '', msg);
      return wrap;
    }
    case 'checkboxes': {
      control = form.el('div', { cls: 'di-checks', attrs: { role: 'group', 'aria-labelledby': id + '-label', 'aria-describedby': described } });
      const chosen = (Array.isArray(v) ? v : []).map(String);
      opts().forEach((o, i) => {
        const c = named(form.el('input', { attrs: { type: 'checkbox', id: id + '-' + i, value: String(o.value), disabled: ro || null } }));
        const oh = dataAttrOf(fs.optionHook); if (oh) { c.setAttribute(oh, String(o.value)); }
        c.checked = chosen.indexOf(String(o.value)) >= 0;
        c.addEventListener('change', () => { set(Array.from(control.querySelectorAll('input:checked')).map((x) => opts().find((y) => String(y.value) === x.value).value)); touch(); });
        control.appendChild(form.el('label', { cls: 'di-check-label', attrs: { for: id + '-' + i } }, [c, ' ' + o.label]));
      });
      applyHook(control, fs.hook);
      wrap.append(label(null), control, help || '', msg);
      return wrap;
    }
    case 'select': case 'radio': {
      const list = opts();
      if (widget === 'radio') {
        control = form.el('div', { cls: 'di-radios', attrs: { role: 'radiogroup', 'aria-labelledby': id + '-label', 'aria-describedby': described } });
        list.forEach((o, i) => {
          const r = form.el('input', { attrs: { type: 'radio', name: fs.name || id, id: id + '-' + i, value: String(o.value), disabled: ro || null } });
          const oh = dataAttrOf(fs.optionHook); if (oh) { r.setAttribute(oh, String(o.value)); }
          r.checked = v === o.value;
          r.addEventListener('change', () => { if (r.checked) { set(o.value); touch(); } });
          control.appendChild(form.el('label', { cls: 'di-radio', attrs: { for: id + '-' + i } }, [r, ' ' + o.label]));
        });
        applyHook(control, fs.hook);
        wrap.append(label(null), control, help || '', msg);
        return wrap;
      }
      // the library's Select in a <drishti-select> element (el.value and el.component as on any page; its hook is on the element), the
      // empty choice first when the field allows one; a pick also fires change and input on the element, as a native select did
      const box = form.doc.createElement('drishti-select'), empty = fs.allowEmpty !== false;
      box.className = 'di-form-widget';
      const choices = (empty ? [{ value: '', label: fs.emptyLabel || (f.required ? tx('Pick one') : tx('(none)')) }] : []).concat(list.map((o) => ({ value: String(o.value), label: o.label })));
      const has = v !== undefined && v !== null && list.some((o) => String(o.value) === String(v));
      const sel = part.widget = new Select(box, { options: choices, value: has ? String(v) : empty ? '' : undefined, label: f.label, disabled: ro,
        placeholder: !has && !empty && f.required ? tx('Pick one') : undefined });
      box.component = sel;                                     // made here: the element does not make a second one when it joins the page
      part.names = fs.name ? form.el('span', { cls: 'di-names', attrs: { hidden: true } }) : null;
      sel.control.id = id;
      sel.control.setAttribute('aria-describedby', described);
      if (f.required) { sel.control.setAttribute('aria-required', 'true'); }
      sel.on('change', (d) => {
        const o = list.find((x) => String(x.value) === String(d.value));
        set(o ? o.value : undefined); touch();
        ['input', 'change'].forEach((t) => box.dispatchEvent(new form.win.Event(t, { bubbles: true })));
      });
      part.input = sel.control;
      // an aria-label in the hook names the combobox: on the element as well, one field would be two labelled things
      const named = fs.hook && typeof fs.hook === 'object' && fs.hook['aria-label'] !== undefined;
      if (named) { sel.control.setAttribute('aria-label', String(fs.hook['aria-label'])); }
      applyHook(box, named ? Object.fromEntries(Object.entries(fs.hook).filter(([k]) => k !== 'aria-label')) : fs.hook);
      wrap.append(label(id), box, help || '', msg);
      if (part.names) { wrap.appendChild(part.names); }
      return wrap;
    }
    case 'date': control = mount(DatePicker, { value: v, businessOnly: fs.options && fs.options.businessOnly !== undefined ? fs.options.businessOnly : false, required: f.required }); break;
    case 'time': control = mount(TimePicker, { value: v, step: fs.stepMinutes || 15, required: f.required }); break;
    case 'datetime': control = mount(DateTimePicker, { value: v, timeZone: fs.timeZone, step: fs.stepMinutes || 15, required: f.required }); break;
    case 'daterange': control = mount(DateRangePicker, { value: v }); break;
    case 'multiselect': control = mount(MultiSelect, { options: fs.items && fs.items.enum ? opts() : (fs.options || {}).options, value: v || [] }); break;
    case 'combobox': control = mount(Combobox, { value: v === undefined || v === null ? null : { value: v, label: String(v) } }); break;
    case 'columnmap': control = mount(ColumnMap, { value: v, disabled: ro }); break;
    case 'tree': control = mount(TreePicker, { value: v || [] }); break;
    case 'code': control = mount(CodeEditor, { value: v || '', readOnly: ro, height: (fs.options && fs.options.height) || 120 }); break;
    case 'formula': {                                         // a one-line code editor; the input holds the value (upgradeCodeArea)
      const fo = fs.options || {};
      const inp = part.input = named(form.el('input', { cls: 'di-field di-formula', attrs: { id: id, type: 'text', 'data-di-code': fo.mode || 'rachana', 'aria-describedby': described,
        readonly: ro || null, placeholder: fs.placeholder || null, autocomplete: 'off', spellcheck: 'false' } }));
      inp.value = v === undefined || v === null ? '' : String(v);
      inp.drishtiCodeOptions = { complete: fo.complete, label: f.label };
      inp.addEventListener(fs.lazy ? 'change' : 'input', () => set(inp.value === '' ? undefined : inp.value));
      inp.addEventListener('blur', touch);
      Promise.resolve().then(() => { if (inp.isConnected && !inp.drishtiCode) { upgradeCodeArea(inp); } });   // once in the page (a page's observer may be first)
      control = inp;
      break;
    }
    case 'file': {                                            // a file to send: the value is its name; the page reads the input's files
      const inp = part.input = named(form.el('input', { cls: 'di-field di-file', attrs: { id: id, type: 'file', accept: fs.accept || null, multiple: fs.multiple || null, disabled: ro || null,
        'aria-describedby': described, 'aria-required': f.required ? 'true' : null, required: f.required ? true : null } }));
      inp.addEventListener('change', () => { set(inp.files && inp.files.length ? Array.from(inp.files).map((x) => x.name).join(', ') : undefined); touch(); });
      control = inp;
      break;
    }
    case 'range': {                                           // a slider with its value beside it (the schema's minimum, maximum and increment)
      const lo = fs.minimum !== undefined ? fs.minimum : 0, hi = fs.maximum !== undefined ? fs.maximum : 100;
      const inp = part.input = named(form.el('input', { cls: 'di-range', attrs: { id: id, type: 'range', min: String(lo), max: String(hi), step: String(fs.increment || 1), disabled: ro || null, 'aria-describedby': described } }));
      const out = form.el('output', { cls: 'di-range-out', attrs: { for: id } });
      inp.value = String(v === undefined || v === null ? lo : v);
      out.textContent = formatNumber(+inp.value, { maxDecimals: 6, minus: '-' }) + (fs.unit || '');
      inp.addEventListener('input', () => { out.textContent = formatNumber(+inp.value, { maxDecimals: 6, minus: '-' }) + (fs.unit || ''); set(+inp.value); });
      control = form.el('div', { cls: 'di-control di-adorned' }, [inp, out]);
      break;
    }
    case 'textarea': {
      const ta = part.input = named(form.el('textarea', { cls: 'di-field' + (fs.mono ? ' di-mono' : ''), attrs: { id: id, rows: String((fs.options && fs.options.rows) || 3), 'aria-describedby': described, readonly: ro || null,
        placeholder: fs.placeholder || null, maxlength: fs.maxLength ? String(fs.maxLength) : null, spellcheck: fs.mono ? 'false' : null } }));
      ta.value = v === undefined || v === null ? '' : String(v);
      ta.addEventListener(fs.lazy ? 'change' : 'input', () => set(ta.value === '' ? undefined : ta.value));
      ta.addEventListener('blur', touch);
      control = ta;
      break;
    }
    default: {
      const numeric = fs.type === 'number' || fs.type === 'integer' || fs.type === 'money', money = fs.type === 'money';
      const type = ['email', 'password', 'search'].indexOf(fs.format) >= 0 ? fs.format : 'text';
      const inp = part.input = named(form.el('input', { cls: 'di-field' + (numeric ? ' di-num' : '') + (fs.mono ? ' di-mono' : ''), attrs: { id: id, type: type, inputmode: numeric ? 'decimal' : null,
        'aria-describedby': described, readonly: ro || null, placeholder: fs.placeholder || (money ? '1.5m, 250k or 1,000,000' : null), 'aria-required': f.required ? 'true' : null, required: f.required ? true : null,
        autocomplete: fs.autocomplete || (type === 'password' ? 'new-password' : 'off'), maxlength: fs.maxLength ? String(fs.maxLength) : null, spellcheck: fs.mono ? 'false' : null } }));
      if (fs.suggest && fs.suggest.length) {                  // values offered as one types (the browser's own list); any text is still taken
        const dl = form.el('datalist', { attrs: { id: id + '-list' } }, fs.suggest.map((x) => form.el('option', { attrs: { value: String(x) } })));
        inp.setAttribute('list', id + '-list');
        wrap.appendChild(dl);
      }
      const show = (x) => (x === undefined || x === null ? '' : numeric && typeof x === 'number' && !isNaN(x) ? formatNumber(x, { maxDecimals: money ? 2 : 10, minus: '-' }) : String(x));
      inp.value = show(v);
      inp.addEventListener(fs.lazy ? 'change' : 'input', () => {
        const r = parseField(fs, inp.value, f.label);
        part.parseError = r.error ? (fs.parseMessage || r.error) : null;
        set(r.error ? (numeric ? NaN : undefined) : r.value);
      });
      inp.addEventListener('blur', () => { if (!part.parseError && numeric) { inp.value = show(getPath(form.values, f.path)); } touch(); });
      control = inp;
      if (money) {                                            // the currency beside the amount: fixed, or what another field holds
        part.ccy = form.el('span', { cls: 'di-unit', text: currencyOf(fs, form.values, f.path) || '—', attrs: { id: id + '-ccy', title: tx('Currency'), 'data-ccy-of': f.path } });
        inp.setAttribute('aria-describedby', described + ' ' + id + '-ccy');
        control = form.el('div', { cls: 'di-control di-adorned' }, [inp, part.ccy]);
      }
    }
  }
  if (part.widget) {
    part.widget.on('change', (d) => { set(widget === 'combobox' ? (d.value ? d.value.value : undefined) : widget === 'code' ? d.value : (d.value !== undefined ? d.value : d)); touch(); });
    control.setAttribute('aria-describedby', described);
    applyHook(part.widget.input || part.widget.button || control, fs.hook);
  } else {
    applyHook(part.input || control, fs.hook);
  }
  const lab = part.input ? label(id) : label(null);
  if (!part.input && control.firstElementChild) { control.setAttribute('role', 'group'); control.setAttribute('aria-labelledby', id + '-label'); }
  wrap.append(lab, control, help || '', msg);
  if (part.names) { wrap.appendChild(part.names); }
  return wrap;
}

/** @private an array of objects: repeatable groups */
function drawRepeat(form, f, wrap, msg, help, ro) {
  const fs = f.field, list = getPath(form.values, f.path) || [];
  const box = form.el('fieldset', { cls: 'di-fieldset di-repeat' }, [form.el('legend', { text: f.label }), form.el('span', { cls: 'di-count', text: list.length + (list.length === 1 ? tx(' item') : tx(' items')) })]);
  if (help) { box.appendChild(help); }
  list.forEach((item, i) => {
    const p = f.path + '[' + i + ']', name = (fs.items.title || words(f.key).replace(/s$/, '')) + ' ' + (i + 1);
    const group = form.el('div', { cls: 'di-repeat-item', attrs: { role: 'group', 'aria-label': name }, data: { index: String(i) } }, [form.el('div', { cls: 'di-repeat-head' }, [form.el('b', { text: name }), form.el('span', { cls: 'di-sp' }),
      ro ? null : form.el('button', { cls: 'di-btn', text: '↑', attrs: { type: 'button', 'aria-label': tx('Move {name} up', { name }), disabled: i === 0 || null }, on: { click: () => form.moveItem(f.path, i, -1) } }),
      ro ? null : form.el('button', { cls: 'di-btn', text: '↓', attrs: { type: 'button', 'aria-label': tx('Move {name} down', { name }), disabled: i === list.length - 1 || null }, on: { click: () => form.moveItem(f.path, i, 1) } }),
      ro ? null : form.el('button', { cls: 'di-btn', text: tx('Remove'), attrs: { type: 'button', 'aria-label': tx('Remove {name}', { name }), disabled: (fs.minItems && list.length <= fs.minItems) || null }, data: { act: 'remove' }, on: { click: () => form.removeItem(f.path, i) } })])]);
    applyHook(group, fs.itemHook);
    const subs = fieldsOf(fs.items, p);
    subs.forEach((sub) => group.appendChild(drawField(form, subs.length === 1 ? Object.assign({}, sub, { label: name }) : sub)));   // one field an item: it is named as the item
    box.appendChild(group);
  });
  if (!ro) {
    const add = form.el('button', { cls: 'di-btn', text: fs.addLabel || tx('Add ') + (fs.items.title || words(f.key).replace(/s$/, '')).toLowerCase(), attrs: { type: 'button', disabled: (fs.maxItems && list.length >= fs.maxItems) || null }, data: { act: 'add' }, on: { click: () => form.addItem(f.path) } });
    applyHook(add, fs.addHook);
    box.appendChild(add);
  }
  box.appendChild(msg);
  applyHook(box, fs.hook);
  wrap.appendChild(box);
  return wrap;
}

/**
 * Writes a named field's hidden inputs from its value (one per item of a list; a boolean only when on); a hidden field writes none.
 * @param {Object} part
 * @param {*} value
 * @param {boolean} shown
 * @returns {void}
 */
export function writeNames(part, value, shown) {
  const fs = part.f.field;
  if (!fs.name) { return; }
  part.wrap.querySelectorAll('[name]').forEach((e) => { if (!e.closest('.di-names')) { e.disabled = !shown; } });
  if (!part.names) { return; }
  const doc = part.names.ownerDocument;
  part.names.textContent = '';
  if (!shown || value === undefined || value === null || value === '' || value === false) { return; }
  const vals = Array.isArray(value) ? value : typeof value === 'object' ? [value.from ? value.from + '..' + (value.to || '') : ''] : [value === true ? (fs.nameValue !== undefined ? fs.nameValue : 'true') : value];
  vals.forEach((x) => { const i = doc.createElement('input'); i.type = 'hidden'; i.name = fs.name; i.value = String(x); part.names.appendChild(i); });
}

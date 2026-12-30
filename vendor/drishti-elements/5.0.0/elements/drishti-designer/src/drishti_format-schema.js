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
/* The Format pane of a designer, generated from a format schema (Rachana's spec/1/analytic-format: a visual family's properties, each with x-label, x-group,
   x-types, x-hint and sometimes x-control). A family is the resolved shape a host serves: {types, order, properties} (every $ref followed, the allOf members
   merged in). formatSections(family, type) answers the sections of the pane in the family's own order, each a form schema for the Inspector (or a Form): a
   boolean is a checkbox, an enum a choice, a number its range, a nested object a group, and a property that needs a widget of its own (a list of rules, a
   colour per series, a JSON object) a code field holding its JSON text. A property the visual's type does not use is left out. formatValues and formatFrom
   turn the format a panel holds into the form's values and back, so that nothing but a change of the person's reaches the text: an empty field removes its
   key, an object whose keys are all removed goes with them. The two rule controls (rules, conditional) are not JSON text: their field is the rules editor
   (drishti-designer-rules, a lazy part loaded the first time one is drawn), whose value in and out is the list the key holds. */
import { need, h, tx } from '../../drishti-kernel/src/drishti_index.js';
import { defineWidget } from '../../drishti-inputs-forms/src/drishti_index.js';

/** The x-control words whose value has no plain form control: their JSON text is edited in a code field. */
const JSON_CONTROLS = ['json', 'vega-spec', 'series-colours'];
/** The x-control words drawn by the rules editor. */
const RULE_CONTROLS = ['rules', 'conditional'];
/** The name of the Form widget that is the rules editor. */
export const RULES_WIDGET = 'drishti-rules';
const COLOUR = /0-9a-fA-F/;

/** @private one property as a form field (null when the visual's type does not use it). */
function fieldOf(prop, key, type, top, env) {
  if (top && Array.isArray(prop['x-types']) && prop['x-types'].length && type && prop['x-types'].indexOf(type) < 0) { return null; }
  const title = prop['x-label'] || key, f = { title: title };
  if (prop['x-hint']) { f.description = prop['x-hint']; }
  if (prop['x-hook']) { f.hook = prop['x-hook']; }
  const ctl = prop['x-control'];
  if (RULE_CONTROLS.indexOf(ctl) >= 0 && prop.type === 'array') {
    if (ctl === 'conditional') {                   // the short form is shown only for a Sutra that already has it: one way to add a rule (Conditional formatting)
      if (top && env && env.format && typeof env.format === 'object' && !(Array.isArray(env.format[key]) && env.format[key].length)) { return null; }
      f.description = 'Colours this Sutra already has in the short form. Add new ones under Conditional formatting.';
    }
    f.type = 'array'; f.items = { type: 'string' }; f.widget = RULES_WIDGET; f.noLabel = true; f['x-rules'] = ctl;
    f.options = { control: ctl, label: title, measures: (env && env.measures) || [], fields: (env && env.fields) || [], modelMeasures: (env && env.modelMeasures) || null, stateKey: env && env.stateKey ? env.stateKey + '/' + key : '' };
    return f;
  }
  if (JSON_CONTROLS.indexOf(ctl) >= 0 || (prop.type === 'array' && !(prop.items && prop.items.enum)) || (prop.type === 'object' && !prop.properties)) {
    f.type = 'string'; f.widget = 'code'; f.options = { height: 90 }; f['x-json'] = true;
    return f;
  }
  if (prop.type === 'object') {
    f.type = 'object'; f.properties = {};
    Object.keys(prop.properties).forEach((k) => { const sub = fieldOf(prop.properties[k], k, type, false, env); if (sub) { f.properties[k] = sub; } });
    return Object.keys(f.properties).length ? f : null;
  }
  if (prop.type === 'array') { f.type = 'array'; f.widget = 'checkboxes'; f.items = { type: 'string', enum: prop.items.enum }; return f; }
  if (prop.type === 'boolean') { f.type = 'boolean'; if (prop.default !== undefined) { f['x-default'] = prop.default; } return f; }
  f.type = prop.type === 'integer' || prop.type === 'number' ? prop.type : 'string';
  if (Array.isArray(prop.enum)) { f.enum = prop.enum.slice(); f.widget = 'select'; f.emptyLabel = 'default'; }
  ['minimum', 'maximum', 'maxLength', 'pattern'].forEach((k) => { if (prop[k] !== undefined) { f[k] = prop[k]; } });
  if (prop.pattern && COLOUR.test(prop.pattern)) { f.placeholder = '#RRGGBB'; }
  return f;
}

/**
 * The sections of the Format pane of one visual type.
 * @param {{types?: string[], order?: string[], properties: Object<string, Object>}} family the resolved family (a host serves it)
 * @param {string} type the visual type ("bar", "table", "matrix" ...)
 * @param {{measures?: string[], fields?: string[], modelMeasures?: string[], format?: Object, stateKey?: string}} [env] what the rules editor may offer (format: the panel's format; given, the short-form section shows only when it already holds short-form rules; stateKey: names the panel, so a pane drawn again keeps the open card of each rules editor): the visual's measures (what a rule colours), its fields
 *   (what a colour per value colours) and the model's measures (what a rule may be judged on); none: a name is typed
 * @returns {Array<{id: string, title: string, schema: Object, json: string[]}>} schema: an object schema the Inspector draws; json: the keys held as JSON text
 */
export function formatSections(family, type, env) {
  const groups = new Map();
  Object.keys((family && family.properties) || {}).forEach((key) => {
    const prop = family.properties[key], f = fieldOf(prop, key, type, true, env);
    if (!f) { return; }
    const g = prop['x-group'] || 'More';
    if (!groups.has(g)) { groups.set(g, { id: g, title: g, schema: { type: 'object', title: g, properties: {} }, json: [] }); }
    const s = groups.get(g);
    s.schema.properties[key] = f;
    if (f['x-json']) { s.json.push(key); }
  });
  const order = (family && family.order) || [];
  return Array.from(groups.values()).sort((a, b) => {
    const x = order.indexOf(a.id), y = order.indexOf(b.id);
    return (x < 0 ? 1e6 : x) - (y < 0 ? 1e6 : y);
  });
}

/**
 * The values a section's form shows: the panel's format, with the keys held as JSON text written out.
 * @param {?Object} format the panel's `format`
 * @param {{schema: Object, json: string[]}} section a formatSections row
 * @returns {Object}
 */
export function formatValues(format, section) {
  const out = {};
  Object.keys(section.schema.properties).forEach((k) => {
    const v = format ? format[k] : undefined;
    if (v === undefined) { return; }
    out[k] = section.json.indexOf(k) >= 0 ? JSON.stringify(v, null, 1) : JSON.parse(JSON.stringify(v));
  });
  return out;
}

/**
 * What one change of a section's form means for the format: the key and its new value (undefined: remove the key). A key held as JSON text is read; text that is
 * not JSON is a problem in words and writes nothing.
 * @param {Object} section a formatSections row
 * @param {string} path the form's path ("legend", "valueAxis.min")
 * @param {*} value what the field holds now
 * @param {Object} values every value of the form now
 * @returns {{key: string, value: *}|{problem: string}}
 */
export function formatChange(section, path, value, values) {
  const key = String(path).split('.')[0], f = section.schema.properties[key];
  if (!f) { return { problem: path + ' is not a setting of this visual' }; }
  if (f['x-json']) {
    const text = String(value === undefined ? '' : value).trim();
    if (!text) { return { key: key, value: undefined }; }
    try { return { key: key, value: JSON.parse(text) }; } catch (e) { return { problem: f.title + ' is not valid JSON: ' + String(e.message).split('\n')[0] }; }
  }
  const empty = (v) => v === undefined || v === null || v === '' || (Array.isArray(v) && !v.length) || (typeof v === 'number' && isNaN(v));
  const prune = (v) => {                           // an object keeps the keys that are set; none left: no object
    if (!v || typeof v !== 'object' || Array.isArray(v)) { return v; }
    const o = {};
    Object.keys(v).forEach((k) => { const p = prune(v[k]); if (!empty(p) && !(p && typeof p === 'object' && !Array.isArray(p) && !Object.keys(p).length)) { o[k] = p; } });
    return o;
  };
  const v = prune(values[key]);
  return { key: key, value: empty(v) || (v && typeof v === 'object' && !Array.isArray(v) && !Object.keys(v).length) ? undefined : v };
}

/**
 * The Form widget of the rules editor: draws a holder at once, asks for drishti-designer-rules (a lazy part) and mounts the editor in it; the value goes out as the list the
 * key holds. When the part cannot load, the list is a code field of its JSON text, so nothing is lost.
 * @private
 */
function rulesWidget(ctx) {
  const doc = ctx.form.doc, o = ctx.field.options || {}, el = h(doc, 'div', { cls: 'dr-holder', data: { rulesHolder: '' } });
  let editor = null, value = Array.isArray(ctx.value) ? ctx.value : [], gone = false;
  const out = { el: el, input: null, setValue: (v) => { value = Array.isArray(v) ? v : []; if (editor) { editor.setValue(value); } }, focus: () => { if (editor) { editor.focus(); } }, destroy: () => { gone = true; if (editor) { editor.destroy(); } } };
  el.textContent = tx('Loading the rules editor...');
  need('designer.control', 'rules').then((part) => {
    if (gone) { return; }
    el.textContent = '';
    editor = part.mount(el, { control: o.control, value: value, label: o.label, measures: o.measures, fields: o.fields, modelMeasures: o.modelMeasures || undefined, stateKey: o.stateKey || undefined, readOnly: ctx.readOnly,
      document: doc, onChange: (list) => { value = list; ctx.set(list); ctx.touch(); } });
  }, () => {
    if (gone) { return; }
    el.textContent = '';
    const t = h(doc, 'textarea', { cls: 'di-code', attrs: { rows: 5, 'aria-label': (o.label || tx('Rules')) + tx(' as JSON'), disabled: ctx.readOnly || null } });
    t.value = JSON.stringify(value, null, 1);
    t.addEventListener('change', () => { try { const v = JSON.parse(t.value || '[]'); if (Array.isArray(v)) { value = v; ctx.set(v); } } catch (e) { /* not JSON yet: nothing written */ } });
    el.appendChild(h(doc, 'p', { text: tx('The rules editor could not load; the rules are shown as JSON.') }));
    el.appendChild(t);
  });
  return out;
}
defineWidget(RULES_WIDGET, rulesWidget);

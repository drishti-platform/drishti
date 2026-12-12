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
/* The form fields of contract 1.5 (Sutra level 1.4, 2.11.13) that drishti-inputs' Form draws through its own widgets: password (never pre-filled, never kept), checklist
   (any number of the options), radio (every option shown), file (handed to the host, which keeps it and answers a handle: the handle is the value, the painter never
   uploads), code (an editor for the field's language over the inputs' CodeMirror; a language it has no mode for is plain text) and hidden (no control: its value is the
   server's, written into the submit by the painter). Every control is labelled and its problem is linked through aria-describedby by the Form. */
import { h, buttonEl, isObject } from '../../drishti-kernel/src/drishti_index.js';
import { say, formSchema, formValues, formFields } from '../../drishti-views-core/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';


/**
 * The file widget of a form: a file input the host is handed the file from (host.file(file, {accept, field, panel}) answers the handle that is kept as the value).
 * @param {Object} ctx the painter's context
 * @param {string} panelId
 * @returns {function(Object): Object} a drishti-inputs WidgetFactory
 */
export function fileWidget(ctx, panelId) {
  return (wc) => {
    const doc = ctx.doc, accept = list(wc.field.accept).map(String), keep = ctx.hook('file'), m = ctx.messages;
    const input = h(doc, 'input', { cls: 'dv-file-in', attrs: { type: 'file', id: wc.id, accept: accept.join(',') || null, 'aria-describedby': wc.describedBy, 'aria-required': wc.required ? 'true' : null, disabled: wc.readOnly ? '' : null } });
    const note = h(doc, 'span', { cls: 'dv-file-note', text: wc.value ? String(wc.value) : say(m, 'fileNone'), attrs: { 'aria-live': 'polite' } });
    const clear = buttonEl(doc, { cls: 'dv-btn dv-file-x', text: say(m, 'fileClear'), attrs: { hidden: wc.value ? null : '' } });
    const state = { gone: false };
    const none = () => { input.value = ''; note.textContent = say(m, 'fileNone'); clear.hidden = true; wc.set(undefined); wc.touch(); };
    clear.addEventListener('click', () => { none(); input.focus(); });
    input.addEventListener('change', () => {
      const file = input.files && input.files[0];
      if (!file) { none(); return; }
      if (!keep) { none(); note.textContent = say(m, 'fileNoHost'); return; }
      note.textContent = say(m, 'fileKeeping', { name: file.name });
      Promise.resolve().then(() => keep(file, { accept: accept, field: wc.path, panel: panelId })).then((handle) => {
        if (state.gone) { return; }
        if (typeof handle !== 'string' || !handle) { throw new Error('the host answered no handle'); }
        wc.set(handle);
        note.textContent = say(m, 'fileKept', { name: file.name });
        clear.hidden = false;
        wc.touch();
      }).catch((e) => { if (state.gone) { return; } none(); note.textContent = say(m, 'fileFailed'); ctx.emit('error', { code: 'view.file', panel: panelId, error: e }); });
    });
    return { el: h(doc, 'div', { cls: 'dv-file' }, [input, note, clear]), input: input, focus: () => input.focus(), setValue: (v) => { note.textContent = v ? String(v) : say(m, 'fileNone'); clear.hidden = !v; }, destroy: () => { state.gone = true; } };
  };
}

/**
 * What the form is drawn from when it has a field of contract 1.5: the schema (the painter's own, the six types written for the Form), the starting values (a password's
 * never among them), and the widgets of the fields the Form has no widget for.
 * @param {Object} ctx the painter's context
 * @param {Object} panel the form panel
 * @param {Object} I the drishti-inputs library
 * @returns {{schema: Object, value: Object, widgets: Object}}
 */
export function prepare(ctx, panel, I) {
  const schema = formSchema(panel), value = formValues(panel), widgets = {}, modes = typeof I.modes === 'function' ? I.modes() : {}, props = schema.properties;
  formFields(panel).forEach((f) => {
    const s = props[f.id];
    if (!s) { return; }
    const opts = list(f.options).filter(isObject), en = opts.map((o) => String(o.value)), lb = opts.map((o) => String(o.label === undefined || o.label === null ? o.value : o.label));
    ['minLength', 'maxLength', 'minimum', 'maximum'].forEach((k) => { delete s[k]; });
    if (f.type === 'password') { s.type = 'string'; s.format = 'password'; delete value[f.id]; if (Number.isInteger(f.maxLength)) { s.maxLength = f.maxLength; } if (typeof f.pattern === 'string') { s.pattern = f.pattern; } }
    else if (f.type === 'checklist') {
      delete s.enum; delete s.enumLabels;
      s.type = 'array'; s.items = { type: 'string', enum: en, enumLabels: lb }; s.widget = 'checkboxes';
      if (Number.isInteger(f.min)) { s.minItems = f.min; }
      if (Number.isInteger(f.max)) { s.maxItems = f.max; }
    } else if (f.type === 'radio') { s.type = 'string'; s.enum = en; s.enumLabels = lb; s.widget = 'radio'; }
    else if (f.type === 'code') {
      s.type = 'string'; s.widget = 'code';
      const lang = typeof f.language === 'string' ? f.language : '';
      s.options = { mode: modes[lang] ? lang : 'text', height: 160, label: f.label };
      if (Number.isInteger(f.maxLength)) { s.maxLength = f.maxLength; }
    } else if (f.type === 'file') { s.type = 'string'; s.widget = 'file'; s.accept = list(f.accept).map(String); widgets.file = fileWidget(ctx, String(panel.id)); }
    else if (f.type === 'hidden') { delete props[f.id]; schema.order = schema.order.filter((x) => x !== f.id); schema.required = schema.required.filter((x) => x !== f.id); delete value[f.id]; }
  });
  return { schema: schema, value: value, widgets: widgets };
}

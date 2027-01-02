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
/* The line items of a form (Elements 5.3; Rachana level 1.13, 2.21.7, the field type `rows`): a list of records a reader adds, removes and
   reorders. It is a live drishti-form over one array of objects, so the controls, the checks, the keyboard and the words are the form's
   (one way per job); this file turns the field's description into the form's schema, keeps the list within min and max, and shows the
   server's problems (`lines[3].amount`) at their cells. Row rules are the host's to run; their words arrive as problems. The element
   contract is docs/element-contracts/drishti-rows.md */
import { tx } from '../../drishti-kernel/src/drishti_index.js';
import { InputBase } from '../../drishti-inputs-core/src/drishti_index.js';
import { Form, defineWidget } from './drishti_index.js';
import { rowsSchema, rowsProblems, sameRows } from './drishti_rows-model.js';
export { rowsSchema, rowsProblems, sameRows } from './drishti_rows-model.js';

/**
 * A list of records edited in place. Events: change {rows}.
 */
export class Rows extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {Object} options fields, min, max, rows, name, label, itemLabel, readonly, locale (docs/element-contracts/drishti-rows.md)
   */
  constructor(host, options) {
    super(host, options, 'di-rows');
    const o = this.o;
    this.schema = rowsSchema(o, tx('Line'), tx('Lines'));
    const inner = this.el('div', {});
    host.appendChild(inner);
    this.form = new Form(inner, { schema: this.schema, value: { rows: this.cut(o.rows) }, live: true, embedded: true, readOnly: !!o.readonly, locale: o.locale,
      label: this.schema.properties.rows.title });
    inner.addEventListener('drishti:change', (e) => e.stopPropagation());     // the form's own change (its paths) stays inside
    this.form.on('change', (d) => this.changed(d));
  }

  /** @private at most max records; none given: the form starts at min */
  cut(rows) {
    const s = this.schema.properties.rows;
    const list = Array.isArray(rows) ? rows.slice(0, s.maxItems).map((r) => Object.assign({}, r)) : [];
    while (list.length < (s.minItems || 0)) { list.push({}); }
    return list;
  }

  /** @private a cell changed, or a row was added, removed or moved: a moved row's old problems no longer point at it */
  changed(d) {
    if (d.path === 'rows') { this.form.showErrors({}); }
    this.emit('change', { rows: this.getValue() });
  }

  /**
   * The records, in the reader's order.
   * @returns {Object[]}
   */
  getValue() { return (this.form.getValue().rows || []).map((r) => Object.assign({}, r)); }

  /**
   * Replaces the records (a draft, a server's value); the same records again draw nothing, so the reader's place is kept.
   * @param {Object[]} rows
   * @returns {void}
   */
  setRows(rows) {
    const next = this.cut(rows);
    if (sameRows(next, this.getValue())) { return; }
    this.form.setValue({ rows: next });
  }

  /**
   * Same as setRows (the element's value property).
   * @param {Object[]} rows
   * @returns {void}
   */
  setValue(rows) { this.setRows(rows); }

  /**
   * The server's problems by the field's path (`lines[3].amount`, or `lines` for the list), shown at the cells.
   * @param {Object<string, string>} problems
   * @returns {void}
   */
  setProblems(problems) { this.form.showErrors(rowsProblems(problems, this.o.name)); }

  /**
   * Checks every cell and the count, showing each problem.
   * @returns {{ok: boolean, errors: Object<string, string>}} errors by the field's own paths
   */
  validate() {
    const res = this.form.validate(), name = this.o.name || 'rows', errors = {};
    Object.keys(res.errors).forEach((p) => { errors[p.replace(/^rows/, name)] = res.errors[p]; });
    return { ok: res.ok, errors: errors };
  }

  /**
   * Focuses the first cell or button.
   * @returns {void}
   */
  focus() { const t = this.host.querySelector('input, select, textarea, button'); if (t) { t.focus(); } }

  /**
   * Takes the component out of its element.
   * @returns {void}
   */
  destroy() { this.form.destroy(); super.destroy(); }
}

/**
 * The form widget `rows` (level 1.13, 2.21.7): a field that names `widget: 'rows'` (no `items`; its `options` are the Rows options) draws
 * the rows inside the form; defined when this part loads (loadPart('drishti-inputs-forms', 'rows')), so a page loads the part first.
 * @param {Object} c the form's widget context
 * @returns {{el: HTMLElement, setValue: function(Array): void, focus: function(): void, destroy: function(): void}}
 */
export function rowsWidget(c) {
  const el = c.form.el('div', {});
  const r = new Rows(el, Object.assign({ label: c.label, readonly: c.readOnly }, c.field.options, { rows: c.value }));
  r.on('change', (d) => { c.set(d.rows); c.touch(); });
  return { el: el, setValue: (v) => r.setValue(v), focus: () => r.focus(), destroy: () => r.destroy() };
}

defineWidget('rows', rowsWidget);


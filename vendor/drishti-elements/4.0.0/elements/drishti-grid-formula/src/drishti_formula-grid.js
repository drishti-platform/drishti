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
/* The formulas of a grid (E39): calculated columns and cell formulas, over the rows the grid holds. A column with a `formula` is a calculated column (read
   only, a number unless it says otherwise, sorted, filtered, grouped and exported like any column); with the option cellFormulas a cell whose supplied value
   is text that begins with "=" is a formula of its row. Both read the row's other columns, by their id or field, and another row's by its id (NOTIONAL@T7).
   A column that reads a calculated column reads its figure; a formula that reads itself is #CYCLE!. Arithmetic on supplied values only: nothing here prices. */
import { getValue } from '../../drishti-grid-model/src/drishti_index.js';
import { compile, FormulaError } from './drishti_formula.js';

const ERR = /^#(DIV\/0|NAME\?|VALUE|CYCLE|REF|ERR)!?$/;

/** @private the compiled formulas by text (a formula is parsed once, however many rows read it) */
const CACHE = new Map();
function compiled(text) {
  let c = CACHE.get(text);
  if (!c) { c = compile(text); if (CACHE.size > 2000) { CACHE.clear(); } CACHE.set(text, c); }
  return c;
}

/**
 * Makes a grid model's formulas work: sets the value getter of each calculated column, and of every column when cellFormulas is on. Safe to call again
 * (a column set again, a formula changed).
 * @param {Object} model the GridModel
 * @param {{cellFormulas: boolean}} [o]
 * @returns {{formulaOf: function(Object, string): ?string, errors: function(): number}}
 */
export function attach(model, o) {
  const cells = !!((o && o.cellFormulas) || (model.o && model.o.cellFormulas));
  const busy = new Set();                                   // 'rowKey|colId' being evaluated: a formula that reads itself is #CYCLE!
  const ids = new Map();
  let ref = null;                                           // the row being read by get(), set around each evaluation
  const colOf = (name) => model.columns.get(name) || model.columns.all().find((c) => c.field === name || c.header === name) || null;
  const rowById = (id) => {
    const i = model.rowModel.indexOfId(String(id));
    if (i === undefined || i === null || i < 0) { return null; }
    const x = model.rowModel.rowAt(i);
    return x && x.row ? x.row : null;
  };
  const scalar = (row, col) => {
    const v = getValue(row, col);
    if (typeof v === 'string' && ERR.test(v)) { throw new FormulaError(v); }
    return v;
  };
  const evalFormula = (text, row, col) => {
    const key = (ids.get(row) || (ids.set(row, 'r' + ids.size), ids.get(row))) + '|' + col.id;
    if (busy.has(key)) { return '#CYCLE!'; }
    busy.add(key);
    try {
      return compiled(text).run({
        get: (name) => { const c = colOf(name); if (!c) { throw new FormulaError('#NAME?', 'no column ' + name); } return scalar(row, c); },
        getAt: (name, id) => { const c = colOf(name), r = rowById(id); if (!c) { throw new FormulaError('#NAME?', 'no column ' + name); } if (!r) { throw new FormulaError('#REF!', 'no row ' + id); } return scalar(r, c); },
        column: (name) => {
          const c = colOf(name);
          if (!c) { throw new FormulaError('#NAME?', 'no column ' + name); }
          if (c.additive === false && !c.formula) { throw new FormulaError('#VALUE!', name + ' is the server\'s figure: it is not added up here'); }
          return model.rowModel.filteredRows().map((r) => scalar(r, c));
        }
      });
    } finally { busy.delete(key); }
  };
  void ref;
  model.columns.all().forEach((col) => {
    if (col.formula) {
      const text = String(col.formula);
      col.valueGetter = (row) => evalFormula(text, row, col);
      col.editable = false;
      col.calculated = true;
      return;
    }
    if (cells && !col.valueGetter && !col.calculated && col.type !== 'checkbox') {
      const field = col.field;
      col.valueGetter = (row) => { const v = row[field]; return typeof v === 'string' && v.charAt(0) === '=' ? evalFormula(v, row, col) : v; };
      col.hasCellFormulas = true;
    }
  });
  model.formulas = {
    /** The formula text of a cell (a calculated column's, or a cell's own "=..." text), or null. */
    formulaOf: (row, colId) => { const c = model.columns.get(colId); if (!c) { return null; } if (c.formula) { return String(c.formula); } const v = row && row[c.field]; return c.hasCellFormulas && typeof v === 'string' && v.charAt(0) === '=' ? v : null; },
    /** How many cells in the rows shown are an error value. */
    errors: () => { let n = 0; const cols = model.columns.all(); model.rowModel.filteredRows().forEach((r) => cols.forEach((c) => { if (c.calculated || c.hasCellFormulas) { const v = getValue(r, c); if (typeof v === 'string' && ERR.test(v)) { n++; } } })); return n; }
  };
  model.events.emit('changed', { what: 'rows', reason: 'formulas' });
  return model.formulas;
}

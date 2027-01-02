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
/* The row-model contract and its registry: the one small core every row model plugs into. A row model holds a grid's rows and answers
   for their order, filter, groups and open state; the grid asks it for the row at a display index and never asks where the rows live.
   Models register by name (registerRowModel) and a grid picks one by its options (rowModelFor): the option rowModel names one, else the
   registered model whose match(options) is true with the highest priority. This module imports no model, so a page loads only the models
   it uses (the client model, the columnar model, the server model ...); a model registers itself when its module loads and has no other
   side effect. What each model does itself ('here'), leaves to its source ('source') or cannot do (false) is its capabilities; the
   conformance kit (tests/elements/row-model-kit.mjs) runs the same cases over every model that declares them. The registry is the kernel's:
   the point `grid.rowModel` of provide / provided / need (a model library lists its names under `provides` in its manifest, so a page that
   names a model the page has not loaded can need() it).

   The contract (rowModelProblems lists what a model lacks):
     capabilities       { sort, filter, group, aggregate, pivot, tree, live, selectAll, write }   'here' | 'source' | false
     rowCount() · rowAt(i) · indexOfId(id) · ensureRange(first, last)   (a promise: the rows of that range are in)
     setSortModel(m) · setFilterModel(m) · setQuickFilter(q) · setGrouping({rowGroupCols}) · setExpanded(path, open) · expandToLevel(n)
     refresh(reason)
     events             an EventBus: rowsChanged {reason}
     applyTransaction(t) (when write is not false) · members(colId, limit) (when filter is not false) are optional. */

import { provide, provided, providers } from '../../drishti-kernel/src/drishti_index.js';

/** The registry point every row model is provided under (the kernel's registry). */
const POINT = 'grid.rowModel';

/** The capabilities every model states, in order. */
export const ROW_MODEL_CAPABILITIES = Object.freeze(['sort', 'filter', 'group', 'aggregate', 'pivot', 'tree', 'live', 'selectAll', 'write']);

/** The methods every model has. */
export const ROW_MODEL_METHODS = Object.freeze(['rowCount', 'rowAt', 'indexOfId', 'ensureRange', 'setSortModel', 'setFilterModel', 'setQuickFilter',
  'setGrouping', 'setExpanded', 'expandToLevel', 'refresh']);

/**
 * What a model lacks of the contract.
 * @param {Object} model
 * @returns {string[]} words, empty when the model keeps the contract
 */
export function rowModelProblems(model) {
  const out = [];
  if (!model || typeof model !== 'object') { return ['not an object']; }
  ROW_MODEL_METHODS.forEach((m) => { if (typeof model[m] !== 'function') { out.push('no method ' + m); } });
  if (!model.events || typeof model.events.on !== 'function' || typeof model.events.emit !== 'function') { out.push('no events bus'); }
  const caps = model.capabilities;
  if (!caps || typeof caps !== 'object') { out.push('no capabilities'); }
  else {
    ROW_MODEL_CAPABILITIES.forEach((k) => { if (!(k in caps) || [false, 'here', 'source'].indexOf(caps[k]) < 0) { out.push('capability ' + k + ' is not here, source or false'); } });
    if (caps.write && typeof model.applyTransaction !== 'function') { out.push('write capability without applyTransaction'); }
  }
  return out;
}

/** @private the registered spec of a name (a removed one is a null tombstone: the kernel's registry has no remove) */
function specOf(name) { const s = provided(POINT, name); return s || undefined; }

/** @private every registered spec, highest priority first (ties in the order of registration) */
function specs() { return providers(POINT).map(specOf).filter(Boolean).sort((a, b) => b.priority - a.priority); }

/**
 * Registers a row model under a name (a second registration of the name replaces the first).
 * @param {string} name
 * @param {{create: function(Object, Object): Object, match: function(Object): boolean, priority: number, title: string}} spec create(options, columns)
 *   makes the model; match(options) says this model is the one for those options (default: never, the option rowModel must name it);
 *   priority orders matches (higher first, default 0)
 * @returns {void}
 */
export function registerRowModel(name, spec) {
  if (!name || typeof name !== 'string') { throw new Error('a row model needs a name'); }
  if (!spec || typeof spec.create !== 'function') { throw new Error('row model ' + name + ' needs create(options, columns)'); }
  provide(POINT, name, { name: name, create: spec.create, match: spec.match || (() => false), priority: spec.priority || 0, title: spec.title || name }, { replace: true });
}

/**
 * Removes a registered model.
 * @param {string} name
 * @returns {boolean} whether it was registered
 */
export function unregisterRowModel(name) {
  if (!specOf(name)) { return false; }
  provide(POINT, name, null, { replace: true });
  return true;
}

/**
 * The registered models' names, highest priority first.
 * @returns {string[]}
 */
export function rowModelNames() { return specs().map((s) => s.name); }

/** Rows under which the option rowModel 'auto' keeps plain rows (a grid's option autoRows changes it). */
export const AUTO_ROWS = 5000;
/** The distinct share of a text column's values (in the first 1000 rows) above which the column is "mostly unique"; when more than half the text columns are, dictionary encoding repays little. */
export const AUTO_UNIQUE = 0.5;

/**
 * What the option rowModel 'auto' picks for these options, and why (the choice is visible: the grid model's rowModelChoice).
 * Server rows when there is a datasource, plain rows when there are few rows or the text columns are mostly unique or the rows are a tree,
 * columnar rows otherwise (and plain rows when the columnar model is not loaded).
 * @param {Object} o the grid's options
 * @returns {{name: string, reason: string}}
 */
export function autoRowModel(o) {
  if (o.datasource) { return { name: 'server', reason: 'a datasource: the rows are the server\'s' }; }
  if (o.table || o.frame) { return { name: specOf('columnar') ? 'columnar' : 'client', reason: 'the data is held by column' }; }
  if (o.treeData) { return { name: 'client', reason: 'tree data: the client model holds the tree' }; }
  const rows = o.rows || [], limit = o.autoRows === undefined ? AUTO_ROWS : o.autoRows;
  if (rows.length < limit) { return { name: 'client', reason: rows.length + ' rows, under ' + limit }; }
  if (!specOf('columnar')) { return { name: 'client', reason: 'the columnar model is not loaded' }; }
  const first = rows.slice(0, 1000), fields = rows.length ? Object.keys(rows[0]).filter((k) => typeof rows[0][k] === 'string') : [];
  if (fields.length) {
    const unique = fields.filter((k) => new Set(first.map((r) => r[k])).size / first.length > AUTO_UNIQUE).length;
    if (unique / fields.length > 0.5) { return { name: 'client', reason: 'the text columns are mostly unique (' + unique + ' of ' + fields.length + ')' }; }
  }
  return { name: 'columnar', reason: rows.length + ' rows with repeated words' };
}

/**
 * A grid's row model from its options: the one the option rowModel names ('client' plain rows, 'columnar' columns, 'server', 'window',
 * or 'auto': autoRowModel decides), else the highest-priority registered model whose match(options) is true (server-side rows when there
 * is a datasource, columnar rows when that model is loaded and the rows are not a tree, else plain rows). The model carries `choice`
 * {requested, name, reason}.
 * @param {Object} o the grid's options (GridOptions)
 * @param {import('./drishti_columns.js').ColumnModel} columns
 * @returns {Object} a row model
 */
export function rowModelFor(o, columns) {
  o = o || {};
  let spec = null, choice;
  if (o.rowModel !== undefined && o.rowModel !== null) {
    let name = o.rowModel;
    if (name === 'auto') { const a = autoRowModel(o); name = a.name; choice = { requested: 'auto', name: name, reason: a.reason }; }
    else { choice = { requested: String(name), name: String(name), reason: 'named by the option rowModel' }; }
    spec = specOf(name);
    if (!spec) { throw new Error('no row model "' + name + '" is registered (registered: ' + (rowModelNames().join(', ') || 'none') + ')'); }
  } else {
    spec = specs().find((s) => s.match(o)) || null;
    if (!spec) { throw new Error('no registered row model fits these options (registered: ' + (rowModelNames().join(', ') || 'none') + '): load a row model part'); }
    choice = { requested: 'default', name: spec.name, reason: 'the default for these options' };
  }
  let model;
  if (o.pagination) {                                                       // paging is a presenter over whichever model the options pick (a library that provides it)
    const pager = specOf('paged');
    if (!pager) { throw new Error('the option pagination needs the pager row model: load the library that provides it (grid.rowModel \'paged\')'); }
    model = spec !== pager ? pager.create(o, columns) : spec.create(o, columns);
  } else { model = spec.create(o, columns); }
  try { Object.defineProperty(model, 'choice', { value: Object.freeze(choice), enumerable: false, configurable: true, writable: true }); } catch (e) { /* a frozen model keeps no label */ }
  return model;
}

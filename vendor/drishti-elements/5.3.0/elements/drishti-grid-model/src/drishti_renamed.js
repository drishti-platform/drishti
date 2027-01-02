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
/* The earlier spellings of grid options, methods and events: the one table (5.0.0). The grid reads only the new names; where a column
   definition, the grid's options, a saved state or an event subscription enters, an earlier spelling is moved to its new name (the new one
   wins when both are written) and said once through the kernel's deprecated(). tools/elements/migrate.py, the .d.ts @deprecated tags and
   the "Earlier spellings" tables of the documents are generated from RENAMED; there is no second list.
   kind: column (a column definition), grid (the model's options), view (the grid's options), method (a GridModel method), event (a grid
   event; its DOM event is sent under both names until the removal), request (a key of the datasource request the grid sends: both names
   are sent until the removal, and Elements' own readers read the new one). convert: rules, a map of class to rule becomes [{when, class}]. */
import { deprecated } from '../../drishti-kernel/src/drishti_index.js';

/** Every earlier spelling: old, new, kind, since, removed and (for a changed shape) convert. */
export const RENAMED = Object.freeze([
  { old: 'aggFunc', new: 'agg', kind: 'column', since: '5.0.0', removed: '6.0.0' },
  { old: 'enableRowGroup', new: 'canGroup', kind: 'column', since: '5.0.0', removed: '6.0.0' },
  { old: 'enablePivot', new: 'canPivot', kind: 'column', since: '5.0.0', removed: '6.0.0' },
  { old: 'enableValue', new: 'canAggregate', kind: 'column', since: '5.0.0', removed: '6.0.0' },
  { old: 'columnGroupShow', new: 'showWhen', kind: 'column', since: '5.0.0', removed: '6.0.0' },
  { old: 'lockPosition', new: 'fixedPlace', kind: 'column', since: '5.0.0', removed: '6.0.0' },
  { old: 'lockPinned', new: 'fixedPin', kind: 'column', since: '5.0.0', removed: '6.0.0' },
  { old: 'cellClassRules', new: 'cellRules', kind: 'column', since: '5.0.0', removed: '6.0.0', convert: 'rules' },
  { old: 'rowClassRules', new: 'rowRules', kind: 'grid', since: '5.0.0', removed: '6.0.0', convert: 'rules' },
  { old: 'getDataPath', new: 'getTreePath', kind: 'grid', since: '5.0.0', removed: '6.0.0' },
  { old: 'isServerSideGroup', new: 'hasChildren', kind: 'grid', since: '5.0.0', removed: '6.0.0' },
  { old: 'getServerSideGroupKey', new: 'getTreeKey', kind: 'grid', since: '5.0.0', removed: '6.0.0' },
  { old: 'groupDefaultExpanded', new: 'openLevels', kind: 'grid', since: '5.0.0', removed: '6.0.0' },
  { old: 'alignedGrids', new: 'alignWith', kind: 'view', since: '5.0.0', removed: '6.0.0' },
  { old: 'sideBar', new: 'sidePanel', kind: 'view', since: '5.0.0', removed: '6.0.0' },
  { old: 'statusPanels', new: 'statusItems', kind: 'view', since: '5.0.0', removed: '6.0.0' },
  { old: 'floatingFilters', new: 'filterRow', kind: 'view', since: '5.0.0', removed: '6.0.0' },
  { old: 'grandTotalRow', new: 'grandTotalAt', kind: 'view', since: '5.0.0', removed: '6.0.0' },
  { old: 'applyTransaction', new: 'applyChanges', kind: 'method', since: '5.0.0', removed: '6.0.0' },
  { old: 'applyTransactionAsync', new: 'queueChanges', kind: 'method', since: '5.0.0', removed: '6.0.0' },
  { old: 'rowDataUpdated', new: 'rowsChanged', kind: 'event', since: '5.0.0', removed: '6.0.0' },
  { old: 'columnVisible', new: 'columnVisibilityChanged', kind: 'event', since: '5.0.0', removed: '6.0.0' },
  { old: 'aggFunc', new: 'agg', kind: 'request', since: '5.0.0', removed: '6.0.0' }
].map(Object.freeze));

const byKind = (kinds) => RENAMED.filter((r) => kinds.indexOf(r.kind) >= 0);
const COLUMN = byKind(['column']), OPTIONS = byKind(['grid', 'view']), EVENTS = byKind(['event']), METHODS = byKind(['method']);

/**
 * A class rule map ({className: rule}) as the list form [{when: rule, class: className}].
 * @param {Object<string, (Function|import('./drishti_grid-look.js').DataRule)>} map
 * @returns {Array<{when: (Function|import('./drishti_grid-look.js').DataRule), class: string}>}
 */
export function rulesFromMap(map) { return map && typeof map === 'object' && !Array.isArray(map) ? Object.keys(map).map((k) => ({ when: map[k], class: k })) : map; }

/** @private an object with each earlier spelling of the rows moved to its new name (a copy when anything moved); quiet: not said (a ViewModel of
    contract 1.8 or older, whose keys are the contract's own, not the page author's) */
function moved(o, rows, quiet) {
  if (!o || typeof o !== 'object') { return o; }
  let out = o;
  rows.forEach((r) => {
    if (!Object.prototype.hasOwnProperty.call(o, r.old)) { return; }
    if (!quiet) { deprecated(r.old, r.new, r.removed); }
    if (out === o) { out = Object.assign({}, o); }
    if (!Object.prototype.hasOwnProperty.call(o, r.new)) { out[r.new] = r.convert === 'rules' ? rulesFromMap(o[r.old]) : o[r.old]; }
    delete out[r.old];
  });
  return out;
}

/**
 * A column definition with its earlier spellings moved to the new names (the same object when it has none).
 * @param {Object} def
 * @param {boolean} [quiet] true: move without the console line (keys of an older ViewModel contract)
 * @returns {Object}
 */
export function renamedColumn(def, quiet) { return moved(def, COLUMN, quiet); }

/**
 * The grid's options (the model's and the view's) with their earlier spellings moved to the new names (the same object when it has none).
 * Also the pivot options (`pivotOptions`), whose `grandTotalAt` is the view option's.
 * @param {Object} o
 * @param {boolean} [quiet] true: move without the console line (keys of an older ViewModel contract)
 * @returns {Object}
 */
export function renamedOptions(o, quiet) { return moved(o, OPTIONS, quiet); }

/**
 * A wells value ({colId, agg}) with its earlier spelling of the function moved (a saved view written before 5.0.0).
 * @param {Object} v
 * @returns {Object}
 */
export function renamedValue(v) { return moved(v, COLUMN.filter((r) => r.old === 'aggFunc')); }

/**
 * The event's name now: an earlier spelling is said once and answered with its new name.
 * @param {string} name
 * @returns {string}
 */
export function renamedEvent(name) {
  const r = EVENTS.find((x) => x.old === name);
  if (!r) { return name; }
  deprecated(r.old, r.new, r.removed);
  return r.new;
}

/**
 * The earlier name of an event (its DOM event is sent under that name too until the removal), or null.
 * @param {string} name the new name
 * @returns {?string}
 */
export function earlierEvent(name) { const r = EVENTS.find((x) => x.new === name); return r ? r.old : null; }

/**
 * Says once that an earlier method name was called, with its new name and removal from the table.
 * @param {string} old the earlier name of a GridModel or Grid method (a row of kind method)
 * @returns {string} the new name
 */
export function renamedMethod(old) {
  const r = METHODS.find((x) => x.old === old);
  if (!r) { return old; }
  deprecated(r.old, r.new, r.removed);
  return r.new;
}

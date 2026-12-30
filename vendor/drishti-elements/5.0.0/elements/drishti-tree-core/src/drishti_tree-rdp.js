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
/* The tree over a Data Protocol table: rdpChildren(source, {parent}) is the function a Tree takes as `loadChildren`. A node's children are
   the rows whose parent column holds the node's id (an exact set filter, so ids that differ only in case are never mixed); the top
   level is the rows whose parent column is blank (null or empty). The source is passed in and read by what it does (getRows, and
   baseDocument for the check): drishti-tree imports nothing of drishti-data. Rows come back as the data's own rows, which is what
   loadChildren answers; the tree's `data` names the id and parent fields as for any rows. */

/**
 * How the tree asks a table for children.
 * @typedef {Object} RdpChildrenOptions
 * @property {string} parent the column holding the parent's id
 * @property {string} [key] the node's field its children name in `parent` (default: the node's id; a node's own row has it as data[key])
 * @property {number} [pageRows=500] rows asked at a time (every page is read, up to maxPages)
 * @property {number} [maxPages=100] the most pages read for one node (a node with more children than that is cut, and says so)
 */

/**
 * A `loadChildren` for a Tree, over an rdpSource (any object with getRows; the answer {rows, rowCount}). Called with no node (`fn.root()`) it
 * reads the top level.
 * @param {{getRows: function(Object): Promise<{rows: Object[], rowCount: ?number}>}} source
 * @param {RdpChildrenOptions} options
 * @returns {(function(import('./drishti_tree-hooks.js').TreeChildrenRequest): Promise<Object[]>)} the hook; .root() reads the top level
 */
export function rdpChildren(source, options) {
  if (!source || typeof source.getRows !== 'function') { throw new Error('rdpChildren needs a source with getRows (an rdpSource)'); }
  const o = Object.assign({ pageRows: 500, maxPages: 100 }, options);
  if (!o.parent) { throw new Error('rdpChildren needs the parent column'); }
  const ask = (filter) => {
    const out = [];
    const page = (n) => source.getRows({ startRow: n * o.pageRows, endRow: (n + 1) * o.pageRows, filterModel: { [o.parent]: filter } }).then((a) => {
      const rows = (a && a.rows) || [];
      rows.forEach((r) => out.push(r));
      const total = a && typeof a.rowCount === 'number' ? a.rowCount : null;
      if (rows.length < o.pageRows || (total !== null && out.length >= total)) { return out; }
      if (n + 1 >= o.maxPages) { throw new Error('more children than ' + (o.maxPages * o.pageRows) + ': the list is cut'); }
      return page(n + 1);
    });
    return page(0);
  };
  const hook = (req) => {
    if (!req) { return ask({ type: 'blank' }); }
    const id = o.key ? (req.data ? req.data[o.key] : undefined) : req.id;
    if (id === undefined || id === null) { return Promise.resolve([]); }
    return ask({ type: 'set', values: [id] });
  };
  hook.root = () => ask({ type: 'blank' });
  return hook;
}

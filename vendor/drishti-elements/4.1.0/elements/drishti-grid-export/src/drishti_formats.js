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
/* CSV with options, the table of a model, and the server export hook. CSV: separator, quote (all, or only where needed), line ending, decimal
   comma, a heading or none, the byte-order mark. The hook: a host that makes the file on its server (every row, not the rows in the page)
   gives export.server(request) and gets the grid's state as the request; the file comes back as bytes or text. */
import { toCsv } from '../../drishti-values/src/drishti_index.js';

/**
 * The table to export from a grid model (shown columns and rows as shown).
 * @param {{toTable: function(): Object}} model
 * @returns {Object}
 */
export function tableOf(model) { return model.toTable(); }

/** The table as CSV text, with options: drishti-values' toCsv (separator, quote, eol, decimal, heading, bom, formatted). One writer. */
export const toCsvWith = toCsv;

/**
 * The file made by the host's server: the hook gets what the grid shows (the state, the shown columns, the format) and answers with the file.
 * Nothing is made in the page.
 * @param {Object} model a grid model
 * @param {function(Object): (Promise<(string|Uint8Array|Blob)>|string|Uint8Array|Blob)} hook
 * @param {{format: ('xlsx'|'csv'), sheetName: string}} [o]
 * @returns {Promise<(string|Uint8Array|Blob)>}
 */
export async function serverExport(model, hook, o) {
  if (typeof hook !== 'function') { throw new Error('serverExport needs the host\'s function'); }
  o = o || {};
  const state = model.getState();
  return hook({ format: o.format || 'xlsx', sheetName: o.sheetName || 'Data', state: state, columns: model.shownColumns().map((c) => c.field || c.header),
    sort: state.sort, filters: state.filters, rowCount: model.rowCount() });
}

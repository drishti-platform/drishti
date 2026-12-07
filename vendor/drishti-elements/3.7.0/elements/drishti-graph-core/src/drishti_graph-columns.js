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
/* The columns of the graph's node tables and of its CSV export: kept in the core because the export asks for them; the tables (drishti-graph-table) draw them. */
/**
 * The columns of the node tables: label, type, id, the measures, the degree.
 * @param {Object} G the Graph (its type labels and measures)
 * @returns {Object[]} the grid's column definitions
 * @private
 */
export function nodeColumns(G) {
  return [{ field: 'label', header: 'Node', width: 200 }, { field: 'type', header: 'Type', width: 110, valueGetter: (r) => G.typeLabel(r.type) }, { field: 'id', header: 'Id', width: 150 }]
    .concat(G.measureList().map((m) => ({ field: m.field, header: (m.additive === false ? '◆ ' : '') + (m.label || m.field), type: 'number', format: m.format || 'compact', width: 120, additive: m.additive !== false })))
    .concat([{ field: '_degree', header: 'Degree', type: 'number', format: 'integer', width: 80 }]);
}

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

/* Linked selection between components, through the shared event bus: rows selected in a drishti-grid outline their marks in every
   chart and their nodes in every graph or tree on the same channel, and marks, places or nodes clicked select their rows in the grid. A
   grid is linked by its model's typed events (selectionChanged) and its selection model, so no library imports drishti-grid for it; a
   chart, a graph or a tree is linked by its link option ({channel}) and publishes and hears the topic 'ui.selection.<channel>' (selectionTopic) itself; the payload is {channel, ids, source}. The ids are the
   rows' ids (the grid's getRowId, the chart spec's id field, the graph's node ids). */
import { bus as sharedBus } from './drishti_events.js';
import { selectionTopic } from './drishti_topics.js';

let seq = 0;

/**
 * Links a drishti-grid (the Grid, the element's grid, or its GridModel) to a selection channel: its row selection is published, and a
 * selection published by a chart selects the grid's rows.
 * @param {Object} grid
 * @param {{channel: string, bus: Object}} o the channel the charts share; bus default drishti-core's; also coordinator (a drishti-linked
 *   LinkCoordinator, handed in by the page): the grid's selection then goes to its selectIds (channel = group), the old topic is emitted from there;
 *   id: the grid's panel id on it (default made here); panel: {entry, view, ask} for the coordinator when the grid is new to it
 * @returns {function(): void} unlinks
 */
export function linkGrid(grid, o) {
  const model = grid && grid.model ? grid.model : grid, b = (o && o.bus) || sharedBus, channel = o && o.channel, co = (o && o.coordinator) || null;
  if (!model || !model.events || !model.selection) { throw new Error('linkGrid: give a drishti-grid (Grid, the element\'s grid, or its model)'); }
  const me = (o && o.id) || 'grid-' + (++seq);
  let applying = false;
  const off1 = model.events.on('selectionChanged', (p) => {
    if (applying) { return; }
    const ids = (p && p.ids) || [];
    if (co) { co.selectIds(channel, ids, me, o && o.panel); } else { b.emit(selectionTopic(channel), { channel: channel, ids: ids, source: model }); }
  });
  const off2 = b.on(selectionTopic(channel), (p) => {
    if (!p || p.source === model || p.source === me) { return; }
    applying = true;
    try { model.selection.selectAll(p.ids || []); } finally { applying = false; }
  });
  return () => { off1(); off2(); };
}

/**
 * Publishes a selection on a channel (a page's own control, a test).
 * @param {string} channel
 * @param {string[]} ids
 * @param {{bus: Object, source: *}} [o]
 * @returns {void}
 */
export function publishSelection(channel, ids, o) { ((o && o.bus) || sharedBus).emit(selectionTopic(channel), { channel: channel, ids: ids || [], source: (o && o.source) || null }); }

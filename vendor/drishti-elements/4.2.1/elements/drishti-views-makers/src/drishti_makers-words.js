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
/* The words of the makers part's painters (compute strips, chart chrome, the drill table, a surface's buttons, a map's places), added to the painter's
   words when the part loads; a host's own messages still win. */
import { LAZY_MESSAGES } from '../../drishti-views-core/src/drishti_index.js';

/** The words registered. */
export const MAKER_WORDS = Object.assign(LAZY_MESSAGES, {
  computingAt: 'Computing {pct}%',
  staleStrip: 'Stale · {message}',
  staleDefault: '{connector} is recomputing',
  failedBy: '{connector} could not compute this: {message}',
  notComputed: 'Not computed: {message}',
  noReason: 'no reason given',
  requestOf: '(request {id})',
  lastResult: 'showing the last result',
  limitLabel: 'Limit',
  legend: 'Legend',
  entities: 'Entities',
  thisView: 'this view',
  chartSteps: '{count} steps',
  chartEnding: ', ending at {text}',
  chartShares: '{count} shares of {total}',
  chartValues: '{count} values in {bins} bins',
  chartPoints: '{count} points, {x} against {y}',
  chartBars: '{count} bars',
  chartFromTo: ' from {from} to {to}',
  chartLast: ', last {last}',
  chartGrid: '{rows} × {cols} grid',
  chartGraph: '{count} entities, {relations} relations',
  chartMoreEntities: '{count} more entities not drawn',
  chartMorePoints: '{count} more points not drawn',
  valuesLeftOut: '{count} values',
  valuesDropped: '{count} values · {dropped} left out',
  lastWord: 'Last',
  markerWord: 'Marker',
  drillWhere: 'Where you are in {title}',
  drillUp: 'Up',
  drillUpTitle: 'Up one level (Esc)',
  drillNone: 'No {noun}',
  drillRows: 'rows',
  surfaceHeatmap: 'Heatmap',
  surface3d: '3D',
  surface3dTitle: 'Rotate a 3D surface (drag to turn, scroll to zoom)',
  placesCountry: 'Open a country',
  placesRegion: 'Open a region',
  liveWindows: 'Time window',
  liveOn: 'Live',
  livePaused: 'Paused',
  liveStale: 'Stale',
  liveBehind: '{count} new',
  liveBucket: '{width} buckets',
  livePause: 'Pause',
  liveResume: 'Resume',
  liveStaleLine: 'Feed stale. {reason} The line is greyed and not extended; nothing is invented.',
  exLive: 'Live frame',
  exFixed: 'Rows held',
  exView: 'View',
  exGrid: 'Grid',
  exChart: 'Chart',
  exBoth: 'Both',
  exFields: 'Fields',
  exRows: 'Rows',
  exColumns: 'Columns',
  exAdd: 'Add a field to {well}',
  exAddField: '+ field',
  exRemove: 'Remove {field}',
  exChip: '{field}, {well} {place} of {count}. Click or Left moves it toward the front, Right back, Delete removes it',
  exRegrouped: 'Rows: {rows}. Columns: {columns}.',
  exNoChart: 'Nothing to chart yet: put a field on the rows to see its figures here.',
  exChartLabel: 'Chart of {measure} over {count} groups',
  exNoteLive: 'Pivots the followed window (the newest rows the panel holds, at most 5,000), never the whole table. Regrouping is instant; the figures keep ticking.',
  exNoteGrid: 'Pivots the rows held in this view. Regrouping is instant.'
});

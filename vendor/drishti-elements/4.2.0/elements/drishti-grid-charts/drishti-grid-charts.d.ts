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
/* drishti-grid-charts 4.2.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The charts of one grid. attach(grid, options) makes it (grid.charts); open('range' | 'pivot') docks a chart, close() takes it away. */
export declare class GridCharts {
  constructor(grid: Record<string, any>, o?: { dock: ('right' | 'bottom'); mode: ('range' | 'pivot'); kind: string; crossFilter: boolean; chart: Record<string, any>; height: number; download: (...args: any[]) => any });
  /** Docks a chart. */
  open(mode?: ('range' | 'pivot'), choice?: Record<string, any>): Promise<void>;
  /** Puts the chart beside (right) or under (bottom) the grid. */
  dockAt(where: ('right' | 'bottom')): void;
  /** Changes the reader's choice (kind, across, series, value, level) and draws again. */
  set(change: Record<string, any>): Promise<void>;
  /** Draws the chart again from the grid's range or pivot as they are now. */
  refresh(): Promise<void>;
  /** Filters the grid to members, {dimension: member}: set filters on those columns (a filter the grid already had on one is put back by clearFilter). */
  filterGrid(members: Record<string, string>): Promise<void>;
  /** Takes the cross-filter away (the filters the grid had before come back). */
  clearFilter(quiet?: boolean): Promise<void>;
  /** The chart as a picture, not downloaded. */
  image(what?: ('png' | 'svg')): Record<string, any> | null;
  /** Takes the chart away (the grid fills its place again). */
  close(): void;
  [member: string]: any;
}
/** The kinds a pivot is offered as. */
export declare const PIVOT_CHART_KINDS: readonly string[];
/** The members a pivot chart draws on its axes. */
export declare function pivotMembers(answer: Record<string, any>, c?: { level: number }): { categories: Record<string, any>[]; series: Record<string, any>[] };
/** The chart spec of a pivot answer. */
export declare function pivotChartSpec(answer: Record<string, any>, choice?: { kind: string; measure: string; level: number }): { spec: Record<string, any> | null; choice: Record<string, any>; measures: string[]; levels: number; members: Record<string, any> };
/** The member filters a mark stands for: the row dimension's member of its category and, when the pivot has columns, the column dimension's member of its series, as {dimension: member}. */
export declare function markFilters(mark: { rows: Record<string, any>[]; series: string }, members: Record<string, any>): Record<string, string>;
/** The most rows of a range a chart draws. */
export declare const RANGE_CHART_ROWS: number;
/** The last range of a grid model, normalised, or null when there is none. */
export declare function lastRange(model: Record<string, any>): { r1: number; r2: number; c1: number; c2: number } | null;
/** A range's cells as a table of headings and rows (values as the model holds them; a group or pivot row's figures too). */
export declare function rangeTable(model: Record<string, any>, range: { r1: number; r2: number; c1: number; c2: number }): { columns: string[]; rows: any[][]; truncated: number };
/** The chart of a range. */
export declare function rangeChartSpec(model: Record<string, any>, range: { r1: number; r2: number; c1: number; c2: number }, choice?: { kind: string; x: string; series: string[] }): { spec: Record<string, any>; fields: Record<string, any>[]; choice: Record<string, any>; table: Record<string, any> };
/** Gives a grid its charts (grid.charts) and opens one when the options say so. */
export declare function attach(grid: Record<string, any>, options?: Record<string, any>): GridCharts;

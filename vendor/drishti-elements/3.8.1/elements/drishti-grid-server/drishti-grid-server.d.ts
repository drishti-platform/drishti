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
/* drishti-grid-server 3.8.1: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The server-side row model, second form. */
export declare class BlockServerRowModel {
  constructor(o: Record<string, any>);
  /** Whether a level is read whole. */
  isFull(keys: string[]): boolean;
  /** The frame a held block came in (null when the block is not held or its level is read whole). */
  blockFrame(keys: string[], block: number): Record<string, any> | null;
  /** Sorts by a sort model: a full level read unsorted is sorted here, every other level is asked again. */
  setSortModel(m: any[]): void;
  /** Filters by a filter model: only a leaf level read unfiltered is kept (and filtered here); a selection of all rows is cleared. */
  setFilterModel(m: Record<string, any>): void;
  /** Filters by words (see setFilterModel). */
  setQuickFilter(q: string): void;
  /** Sets the row groups (every level is asked again; the selection is cleared). */
  setGrouping(s: Record<string, any>): void;
  /** Drops what is held of a level (or of all) and asks again; a full level becomes partial again. */
  refresh(o?: { keys: string[]; purge: boolean }): void;
  /** Forgets one block (asked again when in view); a block of a full level is the level: the level is asked again. */
  invalidateBlock(keys: string[], block: number): boolean;
  /** Selects every row of the filtered set, loaded or not (carried as "all except": none yet). */
  selectAll(): void;
  /** Clears the selection. */
  deselectAll(): void;
  /** Selects or deselects one row by its id (after select-all it is added to or removed from the exceptions). */
  setSelected(id: string, on?: boolean): void;
  /** Whether a row is selected, loaded or not. */
  isSelected(id: string): boolean;
  /** What is selected, in the form a server can be told: {all, ids (picked one by one), except (after select-all), count (null when the set's size is not known: grouped rows), label ('all', 'all except 2', '3 selected', 'none')}. */
  selectionState(): { all: boolean; ids: string[]; except: string[]; count: number | null; label: string };
  /** Changes the rows held of one level ({keys: [] for the top, default}); rows the model does not hold are not touched, the source is not told. update: rows by id, their fields set; remove: ids; add: rows appended to a level whose end is held (or counted). On a partial level a removed id in a block that is not loaded is ignored, so later loaded blocks can be off by one row until the level is refreshed. */
  applyTransaction(tx: { keys: string[]; add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] }): { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[] };
  /** The values a set filter on a column offers: read from a full, unfiltered top level, else asked of the source's members(column, {limit, filterModel, quickFilter}) (the Data Protocol's distinct), under the other columns' filters. */
  members(colId: string, limit?: number): Promise<any[]>;
  [member: string]: any;
}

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
/* drishti-graph-table 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The graph's tables in its shell. */
export declare class GraphTables {
  constructor(G: Record<string, any>, P: Record<string, HTMLElement>);
  /** The diff was set, changed or cleared: the Changes tab appears or goes. */
  diffChanged(): void;
  /** Draws the current tab's rows again (after a change of the graph or of the selection). */
  refresh(columnsToo?: boolean): void;
  /** The graph's selection on the Nodes table (not sent back to the graph). */
  syncSelection(): void;
  /** Shows or hides the adjacency table (the text alternative). */
  showAdjacency(on: boolean): void;
  /** The density of the tables. */
  setDensity(d: string): void;
  /** Removes the tables. */
  destroy(): void;
  [member: string]: any;
}

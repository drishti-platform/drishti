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
/* drishti-tree-grid 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** One row of a server's tree table. */
export interface TableTreeRow {
  id: string;
  parent: string | null;
  depth: number;
  label: string;
  texts: string[];
  tones: (string | null)[];
  cells: (Element | null)[];
  kids: boolean;
  open: boolean;
  highlight: boolean;
}
/** A server's tree table, read. */
export interface TableTree {
  headers: string[];
  numeric: boolean[];
  rows: TableTreeRow[];
  foot: string[];
}
/** What a table tree keeps between two drawings of the same table (a live patch). */
export interface TreePanelState {
  mode?: string;
  q?: string;
  open?: string[];
}
/** A host's page address for its table trees' filters (treeTables' options.address). */
export interface TreeAddress {
  read: ((a0: string) => string | null);
  write: ((a0: string, a1: string) => void);
}
/** The rows of the grid: one per node (its own row's fields, its path of keys (labels, made unique among siblings), its figures and its children's sums), and a waiting row under a lazy node (__wait: the node's id; its label the words given or why the children failed). */
export declare function gridRows(model: import('../drishti-tree-core/drishti-tree-core').HierarchyModel, o?: { lazyText: string }): { rows: Record<string, any>[]; idByKeys: Map<string, string>; keysById: Map<string, string[]> };
/** The tree grid of a Tree: a drishti-grid Grid over the hierarchy. */
export declare class TreeGrid {
  constructor(host: HTMLElement, tree: Record<string, any>);
  /** The node id of a display row. */
  idOfRow(r: number): string | null;
  /** The grid's open nodes as the model's. */
  syncOpen(): void;
  /** The figures, the shape (a move) or the marks changed: the rows again. */
  refresh(): void;
  /** Redraws the marks (a search, a selection). */
  repaint(): void;
  /** Shows and selects a node's row. */
  select(id: string): void;
  /** The density. */
  setDensity(d: string): void;
  /** Takes the grid down. */
  destroy(): void;
  [member: string]: any;
}
/** The modes of a table tree: the tree grid (the default) and the org chart. */
export declare const PANEL_MODES: readonly string[];
/** Reads a server's tree table (table.tbl-tree: tr[data-depth] rows; the first cell's toggle, .tr-tog, says whether it is open). */
export declare function readTableTree(table: HTMLTableElement): TableTree;
/** Whether a tree is one chain: one top row and every row with at most one row under it (an org chart reads it better than a table). */
export declare function isChain(rows: TableTreeRow[]): boolean;
/** A table tree: the tree grid or the org chart of a server's tree table, with the mode switch and the filter box. */
export declare class TreePanel {
  constructor(host: HTMLElement, options: { tree: TableTree; mode: string; label: string; search: boolean; density: string; fitRows: number; state: TreePanelState; onState: ((a0: TreePanelState) => void) });
  /** Draws the rows in another mode (the open rows and the filter stay). */
  setMode(mode: ('grid' | 'org')): void;
  /** Keeps the rows that match the words and their ancestors (empty: every row). */
  filter(q: string): void;
  /** Opens or closes a row. */
  toggle(id: string, open?: boolean): void;
  /** What the panel keeps for the next drawing of the same table. */
  getState(): TreePanelState;
  /** Takes the panel down. */
  destroy(): void;
  [member: string]: any;
}
/** Draws every server tree table under a scope (table.tbl-tree not yet drawn) as a table tree: the panel goes before the table's wrapper, which stays in the page hidden (print, no scripts). Panels whose table left the page are taken down on the next call. */
export declare function treeTables(scope: ParentNode, options?: { memory: Record<string, TreePanelState>; scope: string; density: string; live: TreePanel[]; address: TreeAddress }): TreePanel[];

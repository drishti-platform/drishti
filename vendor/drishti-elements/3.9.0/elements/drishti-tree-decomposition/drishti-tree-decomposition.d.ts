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
/* drishti-tree-decomposition 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** One column of the answer the host gives. */
export interface DecompositionAnswer {
  node: { value: number | null; component: number | null; note: (string | undefined) };
  children: ({ member: string | null; label: string; value: number | null; component: number | null; others: boolean; note: (string | undefined) })[];
  additive: boolean;
  sumStandalone?: number;
  diversification?: number;
  componentLabel?: string | null;
  unit?: string;
}
/** The options of a decomposition tree. */
export interface DecompositionOptions {
  title: string;
  splits: { field: string; label: string }[];
  load: ((a0: { split: string | null; path: { field: string; value: string }[] }) => Promise<DecompositionAnswer>);
  first?: string[];
  format?: ((a0: number | null, a1: string) => string);
}
/** The tree: the root's column, then one column per open split. */
export declare class Decomposition {
  constructor(host: HTMLElement, options: DecompositionOptions);
  /** Asks column depth anew (its split changed, or its parent was opened), drops those to its right. */
  load(depth: number, split: string | null, path: { field: string; value: string }[]): void;
  /** Opens a member (its children below, by the next unused split or the one already chosen). */
  open(depth: number, index: number): void;
  /** Splits column depth by a dimension. */
  splitBy(depth: number, field: string | null): void;
  /** Draws the whole strip (columns, then the links over them). */
  draw(): void;
  /** Draws again at the size the host now has. */
  resize(): void;
  /** Empties the host. */
  dispose(): void;
  [member: string]: any;
}

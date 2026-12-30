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
/* drishti-views-board 5.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface BoardColumns {
  field: string;
  order: string[];
  labels?: Record<string, string>;
  other?: ('show' | 'hide');
}
/** The options of the board component. */
export interface BoardOptions {
  rows: Record<string, any>[];
  key?: string;
  columns: BoardColumns;
  lanes?: { field: string; order?: string[]; labels?: Record<string, string> };
  card: { title: string; chips?: ((string | { field: string; tone?: string }))[]; measure?: { field: string; format?: ((a0: any) => string) }; link?: string };
  counts?: (Record<string, (number | Record<string, number>)> | ((a0: string, a1: string | null) => number | null));
  paged?: boolean;
  move?: boolean;
  density?: ('comfortable' | 'compact' | 'terminal');
  height?: number;
  words?: Record<string, string>;
  label?: string;
  now?: (() => number);
}
/** The `panel.data` of a `board` panel (ViewModel contract 1.4); `columns` and `counts` are literal, the rest are field names. */
export interface BoardData {
  dataset: string;
  id: string;
  column: string;
  title: string;
  columns: { value: string; label: string }[];
  lane?: string;
  chips?: string[];
  measure?: string;
  fmt?: string;
  counts?: { dataset: string; column: string; count: string; lane?: string };
}
/** The `panel.data` of a `spans` panel (carried kind; registered with the three new ones in one views module, one loader helper). */
export interface SpansKindData {
  dataset: string;
  id: string;
  start: string;
  end?: string;
  parent?: string;
  label: string;
  status?: string;
  kind?: string;
  after?: string;
  mode?: 'tree' | 'gantt' | 'timeline';
  measures?: { field: string; label?: string; fmt?: string; additive?: boolean }[];
  tones?: Record<string, string>;
}
/** The `panel.data` of a `sequence` panel (`critical` is a boolean field). */
export interface SequenceKindData {
  dataset: string;
  id: string;
  from: string;
  to?: string;
  at: string;
  label: string;
  kind?: string;
  status?: string;
  critical?: string;
  axis?: 'time' | 'ordinal';
  participants?: { dataset: string; id: string; label: string; group?: string };
  statuses?: Record<string, { label: string; tone?: string; line?: string; end?: string }>;
}
/** The part's name. */
export declare const BOARD_PART: string;
/** Registers <drishti-board> in a page (the part calls it when it loads); nothing under Node. */
export declare function install(root: Record<string, any>): void;

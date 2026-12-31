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
/* drishti-views-threads 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** One message of a thread, as the component holds it. */
export interface ThreadMessage {
  id: string;
  thread?: string;
  author: (string | import('../drishti-values/drishti-values').RestrictedValue);
  role?: string;
  at: (number | string | Date);
  body: (string | import('../drishti-values/drishti-values').RestrictedValue);
  state?: string;
  labels?: string[];
  link?: string;
}
/** The options of the threads component. */
export interface ThreadsOptions {
  messages: ThreadMessage[];
  states?: Record<string, { label: string; tone?: string; glyph?: string }>;
  markup?: ('plain' | 'basic');
  counts?: (Record<string, number> | ((a0: string) => number | null));
  threadTitle?: ((a0: string) => string);
  composer?: (HTMLElement | ((a0: HTMLElement) => void));
  open?: ('all' | 'last' | string[]);
  density?: ('comfortable' | 'compact' | 'terminal');
  height?: number;
  bodyMax?: number;
  words?: Record<string, string>;
  label?: string;
  now?: (() => number);
}
/** The `panel.data` of a `thread` panel, a dataset kind like `grid` (ViewModel contract 1.4); every value except `markup` and `states` is a field name of the dataset. A row click fires the panel's row event exactly as `grid` does. Bodies are drawn by `inertContent` (no second Markdown code). */
export interface ThreadData {
  dataset: string;
  id: string;
  author: string;
  at: string;
  body: string;
  thread?: string;
  role?: string;
  state?: string;
  labels?: string;
  markup?: 'plain' | 'basic';
  states?: Record<string, { label: string; tone?: string }>;
}
/** The part's name. */
export declare const THREADS_PART: string;
/** Registers <drishti-threads> in a page (the part calls it when it loads); nothing under Node. */
export declare function install(root: Record<string, any>): void;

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
/* drishti-tree-sequence 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** One lifeline as laid out. */
export interface SequenceLifeline {
  id: string;
  x: number;
  label: string;
  folded: boolean;
  group: string | null;
  badge: number;
}
/** One event row as laid out. */
export interface SequenceRow {
  id: string;
  y: number;
  fromX: number;
  toX: number;
  self: boolean;
  line: string;
  end: string;
  glyph: string;
  tone: string | null;
  label: any;
  critical: boolean;
  selected: boolean;
  broken: boolean;
}
/** One participant (a lifeline). Order given is left to right; absent, derived from the events in first-seen order. */
export interface SequenceParticipant {
  id: string;
  label: string;
  group?: string;
}
/** One event (an arrow between two lifelines, or a self event when `to` is absent or equals `from`). */
export interface SequenceEvent {
  id: string;
  from: string;
  to?: string;
  at: number;
  kind?: string;
  label: (string | import('../drishti-values/drishti-values').RestrictedValue);
  status?: string;
  tone?: string;
  link?: string;
  values?: Record<string, (string | number | boolean | null | import('../drishti-values/drishti-values').RestrictedValue)>;
}
/** The options of `new Sequence(host, options)` (contract C2 of the wave-2 specs; lane T builds it, drishti-views' `sequence` kind calls it). Host words (kinds, statuses, tones) are data: the library holds no domain vocabulary. */
export interface SequenceOptions {
  participants?: SequenceParticipant[];
  events: SequenceEvent[];
  axis?: 'time' | 'ordinal';
  kinds?: Record<string, { label: string; glyph?: 'arrow' | 'open' | 'dot' | 'square' | 'none'; opens?: boolean; closes?: boolean }>;
  statuses?: Record<string, { label: string; tone?: string; line?: 'solid' | 'dashed' | 'dotted'; end?: 'arrow' | 'cross' | 'none' }>;
  critical?: string[];
  groups?: 'open' | 'folded';
  now?: (() => number);
  unit?: string;
  density?: string;
  live?: { throttleMs: number };
  height?: number;
  label?: string;
  formatTime?: ((a0: number) => string);
}
/** The part's name. */
export declare const SEQUENCE_PART: string;
/** The events a Sequence emits. */
export declare const SEQUENCE_EVENTS: readonly string[];
/** Line styles of a status (line style and glyph, never colour alone). */
export declare const SEQUENCE_LINES: readonly string[];
/** Arrow ends of a status. */
export declare const SEQUENCE_ENDS: readonly string[];
/** The custom element's tag. */
export declare const SEQUENCE_ELEMENT: string;
/** Defines <drishti-sequence> in a page (a part has no install hook: this runs when the part loads in a window). */
export declare function install(root: Window): void;

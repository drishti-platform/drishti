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
/* drishti-views-spec 3.8.1: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface ViewIssue {
  level: ('error' | 'warning' | 'note');
  code: string;
  path: string;
  message: string;
  fix?: string;
}
export interface ValidateOptions {
  strict?: boolean;
  as?: ('view' | 'frame');
  limits?: { panels: number; strip: number; depth: number };
}
/** The contract the schema describes, major.minor. */
export declare const CONTRACT: string;
/** SHA-256 of the copy this form was made from (the pin). */
export declare const SCHEMA_SHA256: string;
/** The bounds a view is held to whatever its schema says: panels, strip cells, nesting of tabs inside tabs. */
export declare const LIMITS: any;
/** Keys no object of a view or a frame may carry: they would reach an object's prototype. */
export declare const FORBIDDEN_KEYS: readonly string[];
/** Validates a ViewModel (or, with as: 'frame', a frame of its live stream) against the specification: {ok, issues}. ok is false when any issue is an error. Fast enough to run on every load of a view; never run per patch. */
export declare function validate(value: any, o?: ValidateOptions): { ok: boolean; issues: ViewIssue[] };
/** One issue as a line: its path, what is wrong and what to write instead. */
export declare function formatIssue(issue: ViewIssue): string;
/** The record each kind's data is (contract 1). */
export declare const KIND_DATA: any;
/** The stamp of a ViewModel: 1.1 when it has datasets, a grid, tree or chart panel (in tabs too) or a map with points; else 1.0. */
export declare function stampOf(vm: Record<string, any>): string;
/** A ViewModel or frame the builders refused: the problems, each with its path and what to write. */
export declare class ViewError {
  constructor(message: string, issues: Record<string, any>[]);
  [member: string]: any;
}
/** The value with every field contract 1 requires and the producer left out filled in: null where the schema allows it, otherwise the type's empty value (false, 0, '', [], {}); nested records alike; a ViewModel without a contract speaks this painter's (CONTRACT). Nothing is removed or changed. */
export declare function complete(value: any, def: string): any;
/** The ViewModel builder: view(title) answers one. */
export declare class ViewBuilder {
  constructor(title?: string);
  /** The subject of the view ({kind, id}): links and the live topic name it. */
  ref(kind: string, id: string): ViewBuilder;
  /** The title line: its pill, words and the cell beside them. */
  title(pill: string, id?: string, withCell?: Record<string, any>): ViewBuilder;
  /** The mnemonic the view answers to. */
  mnemonic(m: string): ViewBuilder;
  /** The strip of figures ({label, text, tone?, emphasis?, link?}). */
  strip(cells: Record<string, any>[]): ViewBuilder;
  /** A function key ({key, label, action, panel?, link?}). */
  key(k: Record<string, any>): ViewBuilder;
  /** The view's provenance (source, updatedAt, businessDate, live, stale, ...). */
  provenance(p: Record<string, any>): ViewBuilder;
  /** The layout (areas, tabs, sections, the split). */
  layout(l: Record<string, any>): ViewBuilder;
  /** A dataset (contract 1.1): rows (objects) written as values in the order of their fields; the fields guessed from the first rows (name and type) unless given. o: {key, fields: [{name, type, label, fmt}], formats: {field: fmt}, labels: {field: label}}; or o.name, o.arrow, o.pages, o.server (rows null) for a dataset read from elsewhere. */
  dataset(name: string, rows: Record<string, any>[] | null, o?: Record<string, any>): ViewBuilder;
  /** A panel of any kind, checked now: {id?, kind, title?, data, span?, height?, ...}. The id is guessed from the title when missing. */
  panel(p: Record<string, any>): ViewBuilder;
  /** The ViewModel, checked whole (a ViewError when it is not valid). */
  toJSON(): Record<string, any>;
  [member: string]: any;
}
/** A new ViewModel builder. */
export declare function view(title?: string): ViewBuilder;
/** The frame builder: frame(seq) answers one. */
export declare class FrameBuilder {
  constructor(seq?: number);
  /** The view's generation the frame belongs to. */
  generation(g: number): FrameBuilder;
  /** A strip cell at its index. */
  strip(index: number, cell: Record<string, any>): FrameBuilder;
  /** A whole panel again (by its id). */
  panel(panel: Record<string, any>): FrameBuilder;
  /** The view's provenance. */
  provenance(p: Record<string, any>): FrameBuilder;
  /** The view's subject is gone. */
  deleted(at?: string): FrameBuilder;
  /** The view's subject is back. */
  restored(): FrameBuilder;
  /** A dataset's row changes by key (contract 1.1): o = {reset, remove, update, add}. */
  rows(dataset: string, o: { reset: Record<string, any>[]; remove: string[]; update: Record<string, any>[]; add: Record<string, any>[] }): FrameBuilder;
  /** The frame, checked (a ViewError when it is not valid). */
  toJSON(): Record<string, any>;
  [member: string]: any;
}
/** A new frame builder. */
export declare function frame(seq?: number): FrameBuilder;
/** Writes a view's live stream as Server-Sent Events through write(text) (a Node response's write, for one): the read-only form of the events protocol (welcome, subd, then msg frames with a rising seq, ids for resume), or with raw the plain form (events named view and frame). The caller sends the headers (Content-Type: text/event-stream, Cache-Control: no-store). */
export declare function sse(write: ((a0: string) => any), o?: { topic: string; raw: boolean; epoch: string; session: string; heartbeatMs: number; now: (() => number) }): { view: ((a0: Record<string, any>) => void); frame: ((a0: Record<string, any>) => void); piece: ((a0: Record<string, any>) => void); beat: (() => void) };
/** The streaming ops, besides the six of the base protocol (strip, panel, provenance, deleted, restored, rows). */
export declare const STREAM_OPS: readonly string[];
/** What one stream may do (counted by the painter from the first streaming op of a view). */
export declare const STREAM_LIMITS: any;
/** What is wrong with a streaming op, in words (empty: it keeps the contract). Only the shape the painter relies on is checked; a panel's own content is the view contract's (validate). */
export declare function streamProblems(p: Record<string, any>): string[];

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
/* drishti-inputs-runs 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The settings of a bulk bar (docs/element-contracts/drishti-bulk-bar.md). */
export interface BulkBarOptions {
  max?: number;
  actions?: { id: string; label: string }[];
  label?: string;
}
/** The settings of a progress panel (docs/element-contracts/drishti-progress.md): text, numbers, booleans and lists or maps of text only. */
export interface ProgressOptions {
  rows?: Record<string, any>[];
  steps?: string[];
  states?: Record<string, string>;
  cancel?: boolean;
  last?: number;
  label?: string;
  empty?: string;
  every?: number;
}
/** The settings of an upload list (docs/element-contracts/drishti-upload-list.md). */
export interface UploadListOptions {
  accept?: string[];
  multiple?: number;
  maxBytes?: number;
  label?: string;
  hint?: string;
  disabled?: boolean;
}
/** The states a painter knows; any other word is drawn as its own text (an open set). */
export declare const RUN_STATES: readonly string[];
/** The states that end a run, each raising its event once. */
export declare const RUN_ENDS: readonly string[];
/** The most step words a progress panel takes. */
export declare const MAX_STEPS: number;
/** The most runs a progress panel draws, the newest included. */
export declare const MAX_RUNS: number;
export declare function plainText(v: any): void;
/** One run row kept to its shape: text where text is drawn, numbers checked, percent kept to 0..100 (absent: null), the result left as is. */
export declare function normalizeRun(r: Record<string, any>): { id: string; state: string; step: number | null; of: number | null; percent: number | null; words: string; started: string; ended: string; by: string; result: any };
/** The rows of a job: entry kept to their shape, newest first as given, at most `last` of them (1..50). */
export declare function normalizeRuns(rows: Record<string, any>[], last?: number): Record<string, any>[];
/** The step words of a progress panel: 1..12 texts (more are cut at 12; none: null, so the run's words are used). */
export declare function stepWords(steps: any): string[] | null;
/** Remembers each run's state across row updates and says which runs have just ended: an end event once per run, and never for a run that was already ended the first time it was seen (a page opened after the run ended does not react to it). */
export declare class RunWatch {
  constructor();
  /** Takes the newest rows; answers the runs that ended since the last rows, each with the state that ended it. */
  update(runs: Record<string, any>[]): { state: string; run: Record<string, any> }[];
  [member: string]: any;
}
/** The redraw pacer of level 1.5: request() asks for a paint; paints come at most once per animation frame, or once per everyMs when it is above 0. The paint function reads the newest state when it runs, so a skipped request costs nothing and an older answer is never drawn after a newer one. A hidden page has no animation frames: its paint waits until it is shown. */
export declare class Pacer {
  constructor(win: Window, everyMs: number, paint: (() => void));
  /** Asks for a paint (one is pending at a time). */
  request(): void;
  /** Drops a pending paint. */
  cancel(): void;
  [member: string]: any;
}
/** A time as text in the reader's locale (date and time); a value that is not a time is its own text. */
export declare function timeText(v: any, locale?: string): { iso: string; text: string };
/** The most records a bulk contract takes (2.21.6). */
export declare const BULK_MAX: number;
/** The row limit: a whole number in 1..500, else 500. */
export declare function bulkMax(v: any): number;
/** Pending changes by row key, in the order the rows were first changed. */
export declare class Pending {
  constructor(max: number);
  /** One cell's new value; a value equal to the original takes the change back. */
  change(key: string, field: string, value: any, o?: { original: any; version: any }): boolean;
  /** The changed rows to send, one record per row: its key, the changed values and the version it was read at. */
  records(): { key: string; values: Record<string, any>; version: any }[];
  /** Forgets every change. */
  clear(): void;
  /** The cells not saved yet, for the table or grid to mark: [{key, field}] in the order the rows were first changed. */
  cells(): { key: string; field: string }[];
  /** Whether a cell (or, without a field, any cell of the row) is not saved yet. */
  has(key: string, field?: string): boolean;
  [member: string]: any;
}
/** The server's problems against the records sent: those naming `records[i].<field>` go to the cell, the rest are general words. */
export declare function bulkProblems(problems: Record<string, string>, sent: { key: string }[]): { cells: { key: string; field: string; words: string }[]; general: string[] };
/** A reply kept to {handle, name, bytes, mediaType, checks}; everything else (a hash above all) is dropped. */
export declare function replyFacts(reply: Record<string, any>): { handle: string; name: string; bytes: number; mediaType: string; checks: { name: string; ok: boolean; words: string }[] };
/** Why a reply's file is not a value: '' or the failed checks' words; null when it is accepted. */
export declare function refusedWords(facts: { handle: string; checks: any[] }): string | null;
/** The most files a field holds: a whole number from 1; anything else is 1. */
export declare function maxFiles(multiple: any): number;
/** The name endings of an accept list (media types are the server's to check). */
export declare function endings(accept?: string[]): string[];
/** A size in words: 512 B, 1.5 KB, 2 GB. */
export declare function sizeText(bytes: number): string;
/** The size ceiling in bytes: a whole number above 0; anything else is none (0). */
export declare function limitBytes(maxBytes: any): number;
/** The zone's line under its title: ".jsonl, .gz or .zip · up to 2 GB · 4 files at most"; each part only when it applies. */
export declare function zoneHint(ends: string[], limit: number, max: number): string;
/** A card's state in words: sending (with its percent), done, failed (a check failed) or refused. */
export declare function stateWords(kind: ('sending' | 'done' | 'failed' | 'refused'), percent?: number): string;
/** The runs of a job: the newest as a bar or steps, the earlier ones as a list. Events: done {run}, failed {run}, cancelled {run}, cancel {id}. */
export declare class Progress {
  constructor(host: HTMLElement, options: ProgressOptions);
  /** Takes new rows (the live path): the end events are decided now, the paint follows within the cap. */
  setRows(rows: Record<string, any>[]): void;
  /** The host did not cancel the run (refused, or the reader withdrew): Cancel is offered again. */
  cancelRefused(id: string): void;
  /** The rows last given. */
  getValue(): Record<string, any>[];
  /** Same as setRows (the element's value property). */
  setValue(rows: Record<string, any>[]): void;
  /** Moves the focus to Cancel when it is offered (else nothing: the panel has no other control). */
  focus(): void;
  /** Takes the component out of its element and drops a pending paint. */
  destroy(): void;
  [member: string]: any;
}
/** Pending changes and a selection of rows, with their buttons. Events: change {count}, save {records}, discard {}, action {id, keys}. */
export declare class BulkBar {
  constructor(host: HTMLElement, options: BulkBarOptions);
  /** A cell changed (typed, pasted or filled). False when it is not taken: a save is in flight, or a new row past the limit. */
  change(key: string, field: string, value: any, o?: { original: any; version: any }): boolean;
  /** The rows ticked in the table or grid. */
  setSelection(keys: string[]): void;
  /** The server took the save: the changes are forgotten. */
  saved(): void;
  /** The save did not happen (refused, or not confirmed): every change stays. */
  failed(words?: string): void;
  /** The server's problems by `records[i].<field>`: every change stays. Returns the cells for the table or grid to mark. */
  setProblems(problems: Record<string, string>): { cells: { key: string; field: string; words: string }[]; general: string[] };
  /** The pending records. */
  getValue(): Record<string, any>[];
  /** The cells not saved yet ([{key, field}]), for the table or grid to draw its "not saved" marks; they follow every change event. */
  unsaved(): { key: string; field: string }[];
  /** Whether a cell (or, without a field, any cell of the row) is not saved yet. */
  isUnsaved(key: string, field?: string): boolean;
  /** Moves the focus to the first button that stands. */
  focus(): void;
  [member: string]: any;
}
/** Chosen files on their way to the server. Events: send {id, file}, remove {id, handle}, files {files}, refused {name, reason}, ready {ready}. */
export declare class UploadList {
  constructor(host: HTMLElement, options: UploadListOptions);
  /** Takes chosen files (a drop does this). With one file allowed the new one replaces the old; a file of another ending, above the size ceiling or above the most files is a refused card. */
  add(files: File[]): void;
  /** The host's report of bytes sent; ignored for a line that is gone or finished. */
  setProgress(id: string, loaded: number, total?: number): void;
  /** The server's typed reply. A failed check or no handle refuses the file. */
  setReply(id: string, reply: Record<string, any>): boolean;
  /** The server (or the host) refused the file: its words (or its failed checks) are shown and it is never a value. */
  setRefused(id: string, words?: string, checks?: { name: string; ok: boolean; words: string }[]): void;
  /** Drops a card and raises remove {id, handle} (handle '' while it was still going up: the host stops the send; nothing for a file that was never sent). */
  remove(id: string, refocus?: boolean): void;
  /** The accepted replies, in the order of the files. */
  getValue(): { handle: string; name: string; bytes: number; mediaType: string; checks: any[] }[];
  /** Only empty can be set (a handle is the server's to give): drops every card. */
  clear(): void;
  /** Turns the zone and every button off or on. */
  setDisabled(off: boolean): void;
  /** Focuses the drop zone. */
  focus(): void;
  /** Takes the component out of its element. */
  destroy(): void;
  [member: string]: any;
}
/** Starts drishti-inputs-runs in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements. */
export declare function install(root: Window): void;

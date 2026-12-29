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
/* drishti-linked 5.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The ViewModel's names for linking and the clock: the only place this library spells them. */
export declare const NAMES: any;
/** The group a panel joins when its mapping names none: the page's one group. */
export declare const PAGE_GROUP: string;
/** What a panel publishes when its mapping says nothing, by kind (the painter's default of each kind; a mapping's `brush` overrides it). */
export declare const DEFAULT_BRUSH: any;
/** What a panel's `interact` says, resolved. */
export declare function readInteract(panel: Record<string, any>): { joins: boolean; as: string; brush: string | null; by: string[]; group: string; publishes: boolean; to: Record<string, string>; combine: string } | null;
/** The data entry a panel reads: the ViewModel's `PanelView.entry` (the compiler maps panel to base entry; the painter never infers it). A panel of an older view, with no such field, is read by its `data.dataset` reference. */
export declare function entryOf(panel: Record<string, any>, given?: string | null): string | null;
/** The clock word of a panel's table: follow, fixed or a date (YYYY-MM-DD); null when the Sutra said nothing. */
export declare function clockWordOf(panel: Record<string, any>): string | null;
/** The words of a field's label when the host gives none: `week_no` reads "Week no". */
export declare const fieldLabel: any;
/** A context of row ids. */
export declare function keysContext(ids: any[]): { kind: string; ids: any[] };
/** A context of a filter tree. */
export declare function filterContext(tree: Record<string, any>): { kind: string; tree: Record<string, any> };
/** A context of an interval of one field (an end that is null is open). */
export declare function rangeContext(field: string, from: any, to: any): { kind: string; field: string; from: any; to: any };
/** A pick of marks by fields: one value per field, or a list of such picks (several bars): the filter context of "desk in RATES, FX". */
export declare function pickContext(by: string[], picks: any[][]): { kind: string; tree: Record<string, any> };
/** Whether a value is a context of a known kind, well formed. */
export declare function isContext(c: any): boolean;
/** The tree a context stands for on an entry whose rows are keyed by `keyFields`. */
export declare function treeOf(ctx: Record<string, any>, keyFields: string[]): Record<string, any> | null;
/** The AND of trees (nulls left out), flattened; null when there is none. */
export declare function andTrees(trees: (Record<string, any> | null)[]): Record<string, any> | null;
/** A stable text for a tree (the same filter always gives the same text): a cache key and a test of "did it change". */
export declare function treeKey(t: Record<string, any> | null): string;
/** The rows of a table that pass a tree, as a bitmap. A leaf on a field the table lacks passes every row when `lenient` (the field is another entry's; the server applies it), else is refused. A leaf on a masked column is always refused: a brush cannot probe a masked value. */
export declare function bitsOf(table: Record<string, any>, tree: Record<string, any> | null, o?: { lenient: boolean }): import('../drishti-data-core/drishti-data-core').BitSet;
/** The fields a tree names. */
export declare function fieldsOf(t: Record<string, any> | null, into?: Set<string>): Set<string>;
/** A tree without the leaves that cannot apply: a leaf `refuse(field)` names (a masked column, a column the entry lacks) is dropped ALONE, and it passes every row, so the rest of the tree keeps its meaning (in an `and` the leaf goes; an `or` holding such a leaf passes every row, so it goes too). Never zero rows: zero rows would say "no data", which is false. */
export declare function pruneTree(tree: Record<string, any> | null, refuse: ((a0: string) => string | null)): { tree: Record<string, any> | null; dropped: { field: string; code: string }[] };
/** An error code a caller can read: `masked-column` (the field is masked), `unknown-column`. */
export declare class FilterRefused {
  constructor(code: string, field: string);
  [member: string]: any;
}
/** The names of the server's marks: the only place this library spells them (a renamed mark is one line). */
export declare const MARK_NAMES: any;
/** The marks of an answer, normalised and frozen. */
export declare function marksOf(a: Record<string, any> | null): Readonly<{ version: { epoch: number; seq: number } | null; partial: boolean; cap: number | null; rowsSeen: number | null; cut: string | null; reason: string | null; why: string | null; order: string | null; thinned: boolean; thinnedIn: number | null; thinnedOut: number | null; method: string | null; rule: string | null; asOf: string | null; staleSince: number | null; count: number | null; highlighted: string[]; historical: boolean; stale: boolean; liveOnly: boolean; notices: string[]; quality: Record<string, any> | null }>;
/** The data-quality summary of an answer, normalised and frozen, or null when the answer carries none. */
export declare function qualityOf(q: Record<string, any> | null): Readonly<{ state: string | null; warn: number; fail: number; notRun: number; held: boolean; runAt: string | null; holds: ({ id: string | null; reason: string | null; placedBy: string | null; placedAt: string | null; rule: string | null })[]; issues: number; links: { issues: string | null; page: string | null }; columns: string[]; columnWords: Record<string, string> }> | null;
/** The marks with some fields changed (a stale mark set by the coordinator, a partial mark set by the frame when it windows an entry). */
export declare function withMarks(marks: Record<string, any>, change: Record<string, any>): Record<string, any>;
/** Whether two answers are of one snapshot (the same epoch and seq): what makes the figures of one brush agree. */
export declare function sameVersion(a: { epoch: number; seq: number } | null, b: { epoch: number; seq: number } | null): boolean;
/** The marks in words, for a panel's status line (none when nothing is marked). The server's `cut` and `rule` are the words of a partial and a thinned answer, as given; `why` (and `order`) stay on the marks for a tooltip. */
export declare function markWords(m: Record<string, any>): string[];
/** Why an official or sign-off figure cannot be taken from this answer, or null when it can: a partial or thinned answer is refused, never cut. */
export declare function officialRefusal(m: Record<string, any>): string | null;
/** The one clock of a page. */
export declare class PageClock {
  constructor(o?: { value: any; bus: Record<string, any> | null });
  /** Moves the clock; listeners hear one change when the value is different. */
  set(v: any): boolean;
  /** Pauses or resumes. A pause never reads anything again: the value is the same, the page only stops taking live changes. */
  pause(on: boolean): boolean;
  /** Listens to a pause or a resume. */
  onPause(fn: ((a0: Record<string, any>) => void)): (() => void);
  /** Listens to changes. */
  onChange(fn: ((a0: Record<string, any>) => void)): (() => void);
  /** How an entry reads the clock now. */
  resolve(entry: string, word: string | null): { mode: string; value: any; pinned: boolean };
  /** Whether a step of the clock makes the entry read again: an entry that follows it, which is also an entry whose Sutra said nothing (follow is the default). */
  follows(word: string | null): boolean;
  /** Whether an entry cannot be shown at the clock now: the clock is in the past and the table cannot answer as-of. */
  liveOnly(entry: string, word: string | null, capabilities?: { asOf: boolean }): boolean;
  /** Forgets the pins of `fixed` entries (a new page). */
  reset(): void;
  /** Stops listening to the bus. */
  dispose(): void;
  [member: string]: any;
}
/** The one owner of the columns a page's panels show. */
export declare class PageFrame {
  constructor(o?: { limits: Record<string, any> | null; reader: ((a0: Record<string, any>) => Promise<Record<string, any>>) | null });
  /** Declares a data entry of the page. */
  declare(name: string, spec?: { key: string[] | null; cap: number | null; detail: string | null; asOf: string | null; capabilities: Record<string, any> | null; fields: string[] | null; masked: string[] | null }): PageFrame;
  /** The columns of an entry as far as the frame knows: from the table it holds, else from what was declared. Null when unknown (a host table not yet read): a filter on it is then sent and the server's refusal is the drop. */
  columnsOf(name: string): { names: Set<string>; masked: Set<string> } | null;
  /** What was declared for an entry. */
  entry(name: string): Record<string, any> | null;
  /** The declared entries. */
  entries(): string[];
  /** Keeps an answer. The entry's current slot becomes this one. */
  ingest(name: string, request: { query: Record<string, any> | null; asOf: any }, answer: Record<string, any>): Record<string, any>;
  /** The slot an entry now shows. */
  slotOf(name: string): Record<string, any> | null;
  /** Whether the frame already holds the answer of this request (a cache hit, no read). */
  has(name: string, request: { query: Record<string, any> | null; asOf: any }): boolean;
  /** Makes the held answer of an earlier request the entry's current one again (stepping back to a date already read). */
  restore(name: string, request: { query: Record<string, any> | null; asOf: any }): boolean;
  /** Sets one entry's marks (the coordinator marks an answer stale). */
  mark(name: string, change: Record<string, any>): void;
  /** A view over an entry for one panel. */
  view(name: string, o?: { columns: string[] | null; detail: string | null; id: string | null }): FrameView;
  /** The {epoch, seq} of each entry's answer, by entry: the snapshot a brush reads. */
  snapshot(): Record<string, any>;
  /** The bytes of column buffers held. */
  bytes(): number;
  /** Drops everything (sign-out, a change of identity): the frame holds only what this reader may see. */
  dispose(): void;
  [member: string]: any;
}
/** A panel's window over an entry's columns. */
export declare class FrameView {
  constructor(frame: PageFrame, name: string, o?: { columns: string[] | null; detail: string | null; id: string | null });
  /** Sets the filter (hide) and the highlight (mark) of this view. The change event fires when either differs from before. */
  setFilter(f: { filter: Record<string, any> | null; highlight: Record<string, any> | null }): boolean;
  /** The rows held that pass the filter, in the table's order. A windowed entry is not filtered here (the server filters it). */
  indices(): Uint32Array;
  /** The rows held that pass the highlight (a bitmap), or null when nothing is highlighted. */
  highlighted(): Record<string, any> | null;
  /** One row as a small object reading the columns (made when asked; nothing else makes row objects). */
  row(i: number): Record<string, any> | null;
  /** The rows that pass, as views over the columns (no row is copied: a view reads its cells when asked). */
  rows(): Record<string, any>[];
  /** Listens to changes: `change` {reason: filter | data | marks, length}. */
  on(type: string, fn: ((a0: Record<string, any>) => void)): (() => void);
  /** Lets go of the view. */
  dispose(): void;
  [member: string]: any;
}
/** The proposed caps (C1 and the owner's decision of 2026-12-11): rows and bytes per entry, bytes per page. */
export declare const LIMITS: any;
export declare function slotKey(name: any, query: any, asOf: any): void;
/** The one coordinator of a page's linking. */
export declare class LinkCoordinator {
  constructor(o: { frame: Record<string, any>; clock: Record<string, any> | null; debounce: number | null; schedule: (...args: any[]) => any | null; cancel: (...args: any[]) => any | null; toWire: ((a0: Record<string, any>) => any) | null; fallback: Record<string, any> | null; bus: Record<string, any> | null });
  /** Registers a panel. */
  register(panel: Record<string, any>, o?: { entry: string | null; view: Record<string, any> | null; ask: ((a0: Record<string, any>) => Promise<Record<string, any>>) | null; onAnswer: ((a0: Record<string, any>, a1: Record<string, any>) => void) | null }): Record<string, any> | null;
  /** Removes a panel and its brush. */
  unregister(id: string): void;
  /** Publishes a brush of a panel: it replaces the panel's earlier one. */
  publish(id: string, ctx: Record<string, any>): { ok: boolean; reason: string | null };
  /** Clears a panel's brush. */
  clear(id: string, quiet?: boolean): boolean;
  /** Clears several panels' brushes as one step of the history ("No rows match" has a Clear beside it). */
  clearMany(ids: string[]): number;
  /** Clears every brush of a group (Shift+Esc). */
  clearGroup(group?: string): number;
  /** The brushes of a group, by panel. */
  contexts(group?: string | null): Record<string, Record<string, any>>;
  /** What a panel receives: the AND of the other panels' contexts of its group, each resolved with its PUBLISHER's key and then pruned for THIS panel: a leaf on a masked column or on a field the panel's entry lacks is dropped alone (it is neither applied to the held rows nor sent) and listed in `skipped`. An entry whose columns are not known yet (a host table not read) is sent every leaf; the server's refusal is the same drop. */
  filterFor(id: string): { filter: Record<string, any> | null; highlight: Record<string, any> | null; from: string[]; skipped: ({ from: string; field: string | null; code: string })[] };
  /** The marks of a panel's last answer (marksOf), as given: the browser infers none. */
  marksFor(id: string): Record<string, any> | null;
  /** Hears every change of a panel's marks (a painter draws them). */
  onMarks(fn: ((a0: string, a1: Record<string, any>, a2: Record<string, any> | null) => void)): (() => void);
  /** The old selection options (linkGrid, a chart's, graph's or tree's `link: {channel}`) call this instead of the bus: the ids a panel selected on a channel (channel = group). The panel is registered as a publisher on the channel when it is new; no ids clears its brush. The old topic goes out from here. */
  selectIds(channel: string, ids: any[], source: string, o?: { entry: string | null; view: Record<string, any> | null; ask: (...args: any[]) => any | null }): { ok: boolean; reason: string | null };
  /** The old filter option (a filter bar's `channel`) calls this instead of the bus: the bar's model {model, quickFilter}. It is kept per channel, the old topic ui.filter.<channel> goes out from here, and `followFilters` listeners (onFilterModel) hear it. */
  setFilterModel(channel: string, payload: { model: Record<string, any>; quickFilter: string | null }, source: string): void;
  /** The old `followFilters` calls this: hears the filter model of a channel (and gets the current one at once). */
  onFilterModel(channel: string, fn: ((a0: Record<string, any>) => void)): (() => void);
  /** Hears every change of the brushes (a chip strip and the badges draw from it). */
  onChange(fn: ((a0: { type: string; id: string | null; group: string }) => void)): (() => void);
  /** Hears a panel start and stop being asked ("re-asking..."). */
  onAsk(fn: ((a0: string, a1: boolean) => void)): (() => void);
  /** Hears each answer of the server (the painter draws what the answer says: its count, the marks it highlights). */
  onAnswered(fn: ((a0: string, a1: Record<string, any>) => void)): (() => void);
  /** Hears the moment every figure of a change has come back (or been dropped): one call per change, with the change and the server's count. */
  onSettled(fn: ((a0: { change: Record<string, any> | null; rows: number | null; counts: Record<string, number> }) => void)): (() => void);
  /** The brushes as they are now (what a route or a view state keeps). */
  state(): any[];
  /** Puts brushes back (a route read again): what went and what came are emitted and every group is applied again. */
  setState(snap: any[]): void;
  /** Undoes the last change of the brushes. */
  undo(): boolean;
  /** Does the last undone change again. */
  redo(): boolean;
  /** The panels that join a group. */
  panelsOf(group?: string | null): { id: string; title: string; kind: string; publishes: boolean }[];
  /** What a brush does to a panel: the publisher's word for it, and whether the panel can take its fields. */
  effectOn(pubId: string, targetId: string): { effect: string; mode: string | null; fields: string[]; skipped: ({ field: string | null; code: string })[] };
  /** The effect of a brush on every panel of its group, in page order. */
  effectsOf(pubId: string): ({ id: string; title: string; effect: string; mode: string | null; fields: string[]; skipped: Record<string, any>[] })[];
  /** The mode of a brush over the panels it reaches: filter, highlight or mixed. */
  modeOf(pubId: string): string;
  /** A registered panel's mapping and title (what a chip says about the publisher). */
  panelInfo(id: string): { id: string; title: string; kind: string; by: string[]; brush: string | null; group: string; entry: string | null } | null;
  /** A live change on an entry: every figure of the panels on it is asked of the server again (debounced like a brush). The browser adds nothing up; windowed views read the entry again with their filter. Held rows are the live adapter's: it applies the row-level changes itself. */
  reask(entry: string): number;
  /** Runs what is due now instead of waiting for the timer, and resolves when everything asked has been answered or dropped. */
  flush(): Promise<void>;
  /** Stops listening to the clock and drops every panel and brush. */
  dispose(): void;
  [member: string]: any;
}
/** The marks of one panel, drawn: a span of pill buttons (put it beside the title) and an inline note (put it under the heading). */
export declare class MarkPills {
  constructor(doc: Document, o?: { title: string; announce: ((a0: string) => void) | null; now: (() => number) | null; max: number | null });
  /** Draws the marks. */
  set(m: Record<string, any>, o?: { rowListing: boolean; title: string | null }): Record<string, any>[];
  /** Opens the popover for some pills: it takes focus; Esc or Close shuts it and returns focus to the button. */
  open(opener: HTMLElement, list: Record<string, any>[]): HTMLElement;
  /** Closes the popover. */
  close(restore?: boolean): void;
  /** Closes the popover and takes the pills and the note out of the page. */
  dispose(): void;
  [member: string]: any;
}
/** The pills of a panel's marks, in the fixed order. Each is {key, word, number, text, glyph, tone, why, fields}: number is the part a warn pill says without a click; why is the server's words as given (never re-worded); fields are the server's marks as name and value. */
export declare function pillsOf(m: Record<string, any>, o?: { now: number | null }): Record<string, any>[];
/** The words of a data-quality summary (the popover of the held and quality pills): each hold, the counts, the links. */
export declare function qualityWords(q: Record<string, any>): { holds: string[][]; counts: string; links: { href: string; text: string }[] };
/** The sentence the inline note carries for a partial answer: what the cut does and does not touch. */
export declare function partialNote(m: Record<string, any>): string;
/** How long ago, in words ("under 1 min", "4 min", "2 h"). */
export declare function ageText(ms: number): string;
/** The fixed order of the pills. */
export declare const PILL_ORDER: any;
/** The kinds that list rows (the inline note of a partial answer is for these only). */
export declare const ROW_LISTING: any;
/** The pills shown beside a title before "+N". */
export declare const MAX_PILLS: number;
/** A linked painter. */
export declare function linkedPainter(o: { live: (() => void) | null; parts: Record<string, any> | null; coordinator: Record<string, any>; views: ((a0: Record<string, any>) => Record<string, any> | null) | null; ask: ((a0: Record<string, any>) => ((a0: Record<string, any>) => Promise<Record<string, any>>) | null) | null; now: (() => number) | null; announce: ((a0: string) => void) | null; strip: (boolean | { host: Element | null; group: string | null }) | null; labels: ((a0: string) => string) | null; brush: boolean | null }): { coordinator: Record<string, any>; panel: ((a0: Record<string, any>, a1: Record<string, any>) => void); gone: ((a0: string) => void); pills: ((a0: string) => Record<string, any> | null); dispose: (() => void) };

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
/* drishti-grid-live 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface WriteSpec {
  columns: Record<string, { type: string; required: boolean; min: number | null; max: number | null; pattern: string | null; options: { value: any; label: string }[] | null }>;
  reason: ('none' | 'optional' | 'required');
  key: string[];
  version: string | null;
  decides: boolean;
}
export interface LiveSetOptions {
  spec: Record<string, any>;
  api: Record<string, any>;
  channel: { subscribe: ((a0: Record<string, any>) => (() => void)) };
  layout?: ('wells' | 'panel' | 'terminal');
  navigate?: ((a0: string) => void);
  hrefOf?: ((a0: { kind: string; id: string }) => string | null);
  copy?: ((a0: string) => Promise<void>);
  snapshotRows?: number;
  onChart?: ((a0: { title: string; columns: Record<string, any>[]; rows: Record<string, any>[] }) => void);
  keyField?: string;
  rowActions?: ({ label: string; run: ((a0: Record<string, any>) => void) })[];
  offset?: number;
  rows?: Record<string, any>[];
}
/** A feed message. */
export interface LiveMessage {
  type: ('transaction' | 'dataChanged' | 'rows');
  add?: Record<string, any>[];
  update?: Record<string, any>[];
  remove?: string[];
  rows?: Record<string, any>[];
  purge?: boolean;
  keys?: string[];
  blocks?: number[];
}
/** A feed: subscribe(onMessage) gives every message and returns the function that stops it. */
export interface LiveFeed {
  subscribe: ((a0: ((a0: LiveMessage) => void)) => (() => void));
}
/** A feed a page pushes by hand (tests, a page that already has its own connection): push(message) sends one. */
export declare function manualFeed(): LiveFeed & { push: ((a0: LiveMessage) => void) };
/** The grid row's key and version properties (the record's own fields keep their names). */
export declare const ROW_KEY: string;
/** The grid row's version property. */
export declare const ROW_VERSION: string;
/** The most rows the page window names at once (the server's page is 5,000); a set larger than the grid holds is windowed. */
export declare const WINDOW_ROWS: number;
/** A server row as the grid's row: the record's fields, its key and its version. */
export declare function gridRow(r: { id: string; version: number; doc: Record<string, any> }): Record<string, any>;
/** The declaration's columns as the grid's: the key pinned, a status drawn by its value, a list joined, the subtotal columns summed in groups. */
export declare function gridColumns(spec: Record<string, any>, hrefOf?: ((a0: { kind: string; id: string }) => string | null)): Record<string, any>[];
/** The rows a set holds, by key and version. */
export declare class LiveRows {
  constructor();
  /** Holds exactly these rows (a snapshot or a resync). */
  load(rows: Record<string, any>[], total?: number, seq?: number): Record<string, any>[];
  /** Merges one rows event: an upsert replaces a row only when its version is newer (a row not held is added), a remove drops it. */
  merge(ev: { upserts: Record<string, any>[]; removes: string[]; top: string[]; total: number; seq: number }, paged?: boolean): { add: Record<string, any>[]; update: Record<string, any>[]; remove: string[]; stale: number };
  [member: string]: any;
}
/** The ids a stream's window names: the rows in view and a margin, in the order shown; null (the viewer holds every row) when the set fits. */
export declare function windowIds(shown: string[], first: number, last: number, paged: boolean): string[] | null;
/** What a record panel's edit changes: the fields whose value differs from the record, as the edit API names them. */
export declare function editItems(record: Record<string, any>, values: Record<string, any>, fields: Record<string, any>[]): { field: string; from: any; to: any }[];
/** A form schema (drishti-inputs) from the declaration's editable fields: a number, a book code with its pattern, an enum, a reason. A field the server did not send (read-only for this person: the server leaves "fields" out) is not drawn. */
export declare function editSchema(spec: Record<string, any>, record: Record<string, any>): { schema: Record<string, any>; value: Record<string, any> };
/** The Pivot's view for the same set: its kind as the source, the filters as members, the groups as rows and the numeric columns summed. */
export declare function pivotLayout(spec: Record<string, any>, o?: { groupBy?: string[]; filters?: Record<string, string[]>; values?: string[] }): { source: string; view: Record<string, any> };
/** The address of the Pivot for a layout: the kind, the layout and live refresh when the kind is live. The empty string when the host has configured no pivot page (configure({ endpoints: { pivotPage } })). */
export declare function pivotHref(layout: { source: string; view: Record<string, any> }, live: boolean): string;
/** A link of the declaration for a row: {FIELD} replaced by the row's value, encoded. */
export declare function linkFor(link: { label: string; href: string }, row: Record<string, any>): { label: string; href: string };
/** The paths of a record whose value is the mask (shown as masked, never copied). */
export declare function maskedPaths(doc: any, base?: string): string[];
/** What differs between the record as the panel opened it and now: the fields whose value changed. */
export declare function changedFields(then: Record<string, any>, now: Record<string, any>): string[];
/** The one way a page reaches a live set on the server (the console's /api/live): methods answer promises of JSON and reject with an Error that carries the server's code, status and words. */
export declare function httpLiveApi(o: { base?: string; changesUrl?: string; id: string; fetch?: ((...args: any[]) => any) }): { rows: ((...args: any[]) => any); row: ((...args: any[]) => any); edit: ((...args: any[]) => any); window: ((...args: any[]) => any); history: ((...args: any[]) => any); mine: ((...args: any[]) => any) };
/** A column's type from the values it holds: number when every value present is a number, date for ISO dates, else text. */
export declare function inferType(rows: Record<string, any>[], field: string): string;
/** The value at a dotted field of a row: the row's own property of that name first (a flat record), else the nested one. */
export declare function digValue(row: Record<string, any>, field: string): any;
/** The declaration of a static set (a result without a record key): its columns as given or from the first rows' fields (a field starting with an underscore is not a column), never editable, no kind (so no Pivot), no history. */
export declare function staticSpec(o: { rows: Record<string, any>[]; columns?: (string | { field: string; label?: string; type?: string })[]; title?: string; id?: string; links?: { label: string; href: string }[] }): Record<string, any>;
/** The api of a static set: its rows as given (kept in their order), the row's JSON for the panel, no edits, no history. */
export declare function staticApi(rows: Record<string, any>[], keyField?: string): { rows: ((...args: any[]) => any); row: ((...args: any[]) => any); edit: ((...args: any[]) => any); window: ((...args: any[]) => any); history: ((...args: any[]) => any); mine: ((...args: any[]) => any) };
/** The words of a change's state, as a reader would say them. */
export declare function stateWords(state: string, needed?: number): string;
/** Whether a change is still open (the tray lists these). */
export declare function isPending(change: { state: string }): boolean;
/** One change's items in a line: "PRICE 2.11 → 2.125". */
export declare function itemsText(change: { items: { path: string; from: any; to: any }[] }): string;
/** The record panel. */
export declare class RecordPanel {
  constructor(host: HTMLElement, o: { spec: Record<string, any>; api: Record<string, any>; row: Record<string, any>; onSaved: ((a0: Record<string, any>) => void); onClose: (() => void); hrefOf: ((a0: { kind: string; id: string }) => string | null); copy: ((a0: string) => Promise<void>) });
  /** Draws the panel's frame and the tab shown. */
  draw(): void;
  /** Sends the edit on the version the panel opened; the server's answer (applied, queued, waiting for approval) or its refusal (a newer version, no rights) is said in words. */
  submit(values: Record<string, any>): Promise<Record<string, any> | null>;
  /** Copies the record as JSON; a masked field stays the mask (the value was never sent). */
  copyRaw(): Promise<void>;
  /** The grid's row for the record changed (a tick or an edit applied elsewhere). */
  update(row: Record<string, any>): void;
  /** Says when the record moved since the panel opened it (its version is not the one the panel read), with Reload. */
  noteChange(): void;
  /** Opens the record again as it is now (an edit made on the older version would be refused). */
  reload(): void;
  /** Takes the panel away. */
  destroy(): void;
  [member: string]: any;
}
/** The states the status chip shows. */
export declare const LIVE_STATES: readonly string[];
/** A live result set in a grid. */
export declare class LiveSetGrid {
  constructor(host: HTMLElement, o: LiveSetOptions);
  /** The server's staleSince mark: the chip says "STALE since <time>" in the warn tone; null (the source is fresh again) takes it away. The word is the server's: the grid never decides a source is stale by its own clock. */
  setStale(at: number | null): void;
  /** Loads the snapshot, draws the grid and follows the stream. */
  start(): Promise<LiveSetGrid>;
  /** Starts again from a fresh snapshot (the server could not keep up, the connection came back, or a person resumed). */
  resync(): Promise<void>;
  /** Changes fields of rows the page holds (a static set that a page feeds itself: a monitor's ticks): the grid's rows are updated in place and the open record follows. */
  patch(changes: { id: string; fields: Record<string, any> }[]): number;
  /** Pauses the grid (rows that arrive are not applied) or resumes it from a fresh snapshot. */
  pause(on: boolean): void;
  /** Tells the server the page this viewer shows: the ids in view and a margin, or all when the viewer holds the whole set. */
  sendWindow(): Promise<void>;
  /** Groups the rows by a field (none: ungrouped); the subtotal columns follow the ticks. */
  group(field: string): void;
  /** Opens a row's record panel (pinned: it docks beside the grid and stays until it is closed). */
  open(row: Record<string, any>, peeked?: boolean): void;
  /** The quick card of a row: its record panel as a floating card. A panel the person pinned (clicked a cell, used the panel) is never replaced by a hover. */
  peek(row: Record<string, any>): void;
  /** Closes the record panel. */
  close(): void;
  /** The person's changes still open (waiting for an approver, on their way to the source), in the tray. */
  loadTray(): Promise<Record<string, any>[]>;
  /** The filters on the grid as members of the fields they filter (a set filter), for the Pivot. */
  filterMembers(): Record<string, string[]>;
  /** The address of the Pivot for the same kind, filters, grouping and numbers; live when the kind is. */
  pivotAddress(): string;
  /** Hands over to the Pivot (the navigate option, else the page's address is set). */
  toPivot(): void;
  /** Stops following and takes the grid and the panel away. */
  destroy(): void;
  [member: string]: any;
}
/** A ULID: 26 characters, a time (48 bits) then randomness (80 bits), sortable by creation. */
export declare function ulid(now?: number, rnd?: (() => number)): string;
/** What the reader may change, from the table's schema: null when the schema has no `write` (a read-only table: no edit control at all). */
export declare function writeSpec(schema: Record<string, any> | null): WriteSpec | null;
/** The editor a column's rule asks for: number, select, date, checkbox, else text. */
export declare function editorFor(rule: { type: string; options: any[] | null }): string;
/** One value against one column's rules, in the host's words: null when fine. */
export declare function checkRule(name: string, rule: { type: string; required: boolean; min: number | null; max: number | null; pattern: string | null; options: any[] | null }, v: any): string | null;
/** The reason a change needs: required by the table, or for a rejection in the tray (a decision to reject always says why). */
export declare function reasonMode(spec: WriteSpec, set: Record<string, any>): ('none' | 'optional' | 'required');
/** Every problem of a change before it is sent, by column: the rules of the columns set, and the reason. Nothing is sent when any. */
export declare function checkChange(spec: WriteSpec, set: Record<string, any>, reason: string | null): Record<string, string>;
/** The change to send for one row: an update by key, on the version the row shows (the tray: "held"). */
export declare function buildChange(spec: WriteSpec, row: Record<string, any>, set: Record<string, any>, reason: string | null, id: string): { id: string; op: string; key: any[]; basedOn: any; set: Record<string, any>; reason?: string };
/** Which columns of a row the reader may edit now: the write columns, none when the row is read only, never a masked cell. */
export declare function mayEdit(spec: WriteSpec, row: Record<string, any>, column: string, lockedWhy: string | null): boolean;
/** What a host's answer or refusal means for the screen. */
export declare function outcome(answer: any, error: any): { kind: string; message: string; fields: ({ column: string | null; message: string })[]; current: { version: any; by: any; at: any } | null; retry: boolean };
/** Who changed a row and when, in a sentence: the words of a 409. */
export declare function changedWords(current: { version: any; by: any; at: any } | null): string;
/** The state of the changes a reader sent that wait for the table's patch: by row, until a patch names the row (or the row goes). */
export declare class PendingChanges {
  constructor();
  /** The id to send a change with: the one a failed try used when the same change is sent again, else a new one. */
  idFor(key: any[], basedOn: any, set: Record<string, any>, reason: string | null): string;
  /** A definitive answer was seen (not a network failure): the signature's id is not reused. */
  settled(key: any[], basedOn: any, set: Record<string, any>, reason: string | null): void;
  /** Marks a row pending. */
  mark(rowId: string, p: { id: string; state: string; message: string; columns: string[] }): void;
  /** The row's pending change, if any. */
  get(rowId: string): { id: string; state: string; message: string; columns: string[] } | null;
  /** The row's patch arrived (or the row left): the mark goes. */
  arrived(rowId: string): boolean;
  [member: string]: any;
}
/** The live edit of one grid. */
export declare class LiveEdit {
  constructor(host: HTMLElement, o: Record<string, any>);
  /** Makes a column editable by its write rule (cells mode); other columns are returned as they are. */
  column(col: Record<string, any>): Record<string, any>;
  /** The grid options of the edit: the propose hook and Tab to the next editable cell. */
  gridOptions(): Record<string, any>;
  /** Whether a cell of a row may be edited now: a write column, not masked, the row not read only and no change of its own waiting. */
  may(row: Record<string, any>, column: string): boolean;
  /** The editing model's hook: a transaction's cells as one change per row, checked, then sent (or staged until the reason is given). */
  propose(tx: { edits: { rowId: string; colId: string; field: string; value: any }[] }): Promise<void>;
  /** Sends one row's change and shows the answer. */
  send(j: { rowId: string; set: Record<string, any>; cols: Record<string, any> }, reason: string): Promise<Record<string, any>>;
  /** A patch named rows (changed or gone): their pending marks go, and the panel notices a newer version. */
  patched(rowIds: string[]): void;
  /** The rows were read again (a gap, a resync): nothing waits for a patch any more. */
  reset(): void;
  /** The grid's selection changed: beside mode opens the record of the one row selected. */
  select(ids: string[]): void;
  /** Takes the edit down. */
  destroy(): void;
  [member: string]: any;
}
/** The live panel's notices: the paused and stale banners from the table's schema, and "N new" when rows arrive while the page is scrolled down. */
export declare class LiveNotices {
  constructor(host: HTMLElement, o: Record<string, any>);
  /** Shows the table's state: paused (with the reason) or stale; nothing when it is up. */
  state(schema: Record<string, any> | null): void;
  /** Rows arrived above the page: counted while the page is scrolled down. */
  arrived(n: number, scrolled?: number): void;
  /** Takes the notices away. */
  destroy(): void;
  [member: string]: any;
}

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
/* drishti-values 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface AggFunc {
  name: string;
  label: string;
  init: (() => any);
  add: ((a0: any, a1: any) => any);
  merge: ((a0: any, a1: any) => any);
  result: ((a0: any) => any);
  numeric: boolean;
}
export interface ChipsOptions {
  values?: (string | number | boolean)[] | string;
  max?: number;
  compact?: boolean;
  expanded?: boolean;
  label?: string;
}
/** A business date: year, month (1 to 12) and day. */
export interface BusinessDate {
  y: number;
  m: number;
  d: number;
}
/** A table to export. */
export interface ExportTable {
  columns: { header: string; type: string; format: any; width: number }[];
  rows: any[][];
  levels?: number[];
  bold?: boolean[];
}
export interface SortItem {
  colId: string;
  sort: ('asc' | 'desc');
}
export interface ColumnFilter {
  type: ('text' | 'number' | 'date' | 'set' | 'blank' | 'list');
  op?: string;
  value?: (string | number | boolean | null);
  valueTo?: (string | number | boolean | null);
  values?: ((string | number | boolean | null))[];
  excluded?: ((string | number | boolean | null))[];
  caseSensitive?: boolean;
  ignoreAccents?: boolean;
  join?: ('and' | 'or');
  conditions?: ColumnFilter[];
}
export interface NumberOptions {
  decimals?: number;
  maxDecimals?: number;
  grouping?: boolean;
  sign?: ('auto' | 'always' | 'never');
  minus?: string;
  scaleUpTo?: number;
  scale?: number;
  prefix?: string;
  suffix?: string;
  empty?: string;
  locale?: string;
}
export interface CompactOptions {
  decimals?: (number | ((a0: number, a1: string) => number));
  trim?: (boolean | string);
  units?: any[][];
  smallDecimals?: (number | null);
  smallGrouping?: boolean;
  sign?: ('auto' | 'always' | 'never');
  minus?: string;
  prefix?: string;
  empty?: string;
}
/** A value the reader may not see, as it travels. */
export interface RestrictedValue {
  $masked: boolean;
  reason?: string;
}
export interface MaskChipOptions {
  compact?: boolean;
  words?: boolean;
}
export interface Notice {
  id: string;
  text: string;
  tone?: ('info' | 'good' | 'warn' | 'bad');
}
export interface StateOptions {
  text?: string;
  detail?: string;
  fix?: { label: string; run: (() => void); href: string };
  compact?: boolean;
  overlay?: boolean;
  lines?: number;
  role?: string;
  reason?: string;
  since?: string;
}
/** The minus sign every Drishti number uses (U+2212), as the server writes it. */
export declare const MINUS: string;
/** What an empty or missing value reads as on a screen. */
export declare const EMPTY: string;
/** What a value masked for the person reads as (DataNode.MASK on the server). */
export declare const MASK: string;
/** The server's compact units (FormatSpec.compact). */
export declare const COMPACT_UNITS: any;
/** The digits of a number's absolute value as a plain decimal string (never an exponent): the shortest text that reads back as the number, exactly what the server's BigDecimal.valueOf starts from. */
export declare function plainDigits(a: number): string;
/** The absolute value rounded half up to a number of decimals, as text: the decimal rule of the server (BigDecimal HALF_UP). */
export declare function roundHalfUp(v: number, decimals: number): string;
/** Commas every three digits of the whole part of plain digits ("1234567.5" is "1,234,567.5"). */
export declare function group(plain: string, separator?: string): string;
/** A number formatted by the server's rules (FormatSpec.number), with the console's options. */
export declare function formatNumber(v: any, o?: NumberOptions): string;
/** A count in whole numbers with thousands separators (the way every library writes "1,234 rows"): a number's text without decimals. */
export declare function formatCount(n: any): string;
/** A fraction as a percentage (0.1234 reads "12.3%"). */
export declare function formatPercent(v: any, o?: NumberOptions): string;
/** Basis points, as the server's bp1 format: one decimal, a sign always, " bp". The value is in basis points already; pass {scale: 10000} for a fraction (0.0012 reads "+12.0 bp"). */
export declare function formatBasisPoints(v: any, o?: NumberOptions): string;
/** An amount of money: the currency's usual decimals (two for USD, none for JPY) and its symbol before the digits when the locale has one ("$1,234.50"), else the code after ("1,234.50 CHF"). */
export declare function formatCurrency(v: any, currency: string, o?: NumberOptions & { symbol: boolean }): string;
/** A large number in few characters (1,234,567 reads "1.2m"), the server's compact format by default. */
export declare function formatCompact(v: any, o?: CompactOptions): string;
/** Adds or replaces named formats (a pack's or a site's formats.yaml, as the server reads them), for formatNamed. */
export declare function defineFormats(table: Record<string, Record<string, any>>): void;
/** Whether a named format is known (bundled or defined). */
export declare function hasFormat(name: string): boolean;
/** A named format's spec (a copy), or null. */
export declare function namedFormat(name: string): { type: string; decimals: number; grouping: boolean; sign: string; scale: number; suffix: string | null; pattern: string | null } | null;
/** The known named formats. */
export declare function formatNames(): string[];
/** A value by a format spec, exactly as the server's FormatSpec.format: null reads "" (the server's empty), a masked value its mask, text, date (by a Java-style pattern), compact, or a number. */
export declare function formatSpec(spec: { type: string; decimals: number; grouping: boolean; sign: string; scale: number; suffix: string | null; pattern: string | null }, v: any): string;
/** A value by a named format (fmt: amount0, signed2, pct2, compact, dmy, ...), the server's Formats.format: an unknown or missing name shows the value as text. */
export declare function formatNamed(name: string, v: any): string;
/** A formatter function with its options fixed, for a screen's one-line helpers (const money = formatter('compact', {...})). */
export declare function formatter(kind: ('number' | 'percent' | 'bp' | 'compact' | 'currency'), options?: Record<string, any>): ((a0: any) => string);
/** Python's str() of a float, as the server's templates print a raw number: "74.0" for a whole number, exponents from 1e16 and below 1e-4 as Python writes them ("1e+17", "1e-05"). Only for a number the server sent without its text (an older server's candles). */
export declare function formatPythonFloat(x: any): string;
/** The binary sizes of formatBytes, largest first: a kibibyte is 1,024 bytes, as the server and the operating system count files. */
export declare const BYTE_UNITS: any;
/** A size in bytes in few characters: "512 bytes", "12 KB", "3.4 MB", "1.2 GB" (kilobytes whole, larger units with one decimal, half up). */
export declare function formatBytes(v: any, o?: { decimals: (number | ((a0: number, a1: string) => number)); small: string; empty: string }): string;
/** A duration in words a person reads at a glance: under a second in milliseconds ("640 ms"), else seconds with one decimal ("2.4 s"), from a minute minutes and seconds ("3 min 05 s"). */
export declare function formatDuration(ms: any, o?: { empty: string }): string;
/** One unit for a whole column of figures (a pivot's measure): the largest compact unit the column's largest figure reaches, so every figure of the column reads in it ("74.63 m" beside "0.84 m", never "938,400.00" beside "1.12 m"), the unit said once. */
export declare function columnScale(values: any[], units?: any[][]): { unit: string; size: number };
/** A figure in a column's unit (columnScale): two decimals, grouped, the unit after a space; a missing figure is blank, never 0.00. */
export declare function formatScaled(v: any, scale: { unit: string; size: number }, o?: NumberOptions): string;
/** A value read as a business date: ISO text (yyyy-MM-dd, a longer timestamp's first ten characters), a Date (its local calendar day) or a BusinessDate. Anything else, or a day that does not exist (2026-02-30), is null. */
export declare function parseDate(v: any): BusinessDate | null;
/** Days in a month. */
export declare function daysInMonth(y: number, m: number): number;
/** A business date as ISO text, yyyy-MM-dd. */
export declare function isoDate(v: any): string;
/** Today's business date in this browser's calendar, as ISO text. */
export declare function today(now?: Date): string;
/** A date by a server pattern (dd MMM yyyy reads "07 Nov 2026"). yyyy-MM-dd, the default, returns the ISO text unchanged, as the server does; text that is not a date is returned as it is. */
export declare function formatDate(v: any, pattern?: string, o?: { locale: string }): string;
/** A range of business dates in few words, the shared parts once: "3–7 Nov 2026", "28 Oct – 3 Nov 2026", "28 Dec 2025 – 3 Jan 2026"; one day reads as that day. */
export declare function formatDateRange(from: any, to: any, o?: { locale: string }): string;
/** Whether a day is a business day: not a Saturday or Sunday and not one of the holidays. */
export declare function isBusinessDay(v: any, o?: { holidays: string[] }): boolean;
/** The business date n business days from a date (n may be negative; 0 is the date itself, rolled forward when it is not a business day). */
export declare function addBusinessDays(v: any, n: number, o?: { holidays: string[] }): string;
/** The last business day before a date (a report's usual "previous close"). */
export declare function previousBusinessDay(v: any, o?: { holidays: string[] }): string;
/** Business days from one date to another: those after from, up to and including to (negative when to is earlier). */
export declare function businessDaysBetween(from: any, to: any, o?: { holidays: string[] }): number;
/** The English month names, January first. */
export declare const MONTHS: any;
/** Chips over a host element: new Chips(host, {values}); setValues() redraws, toggle() expands or collapses. */
export declare class Chips {
  constructor(host: HTMLElement, options?: ChipsOptions);
  /** Replaces the values and redraws (collapsed). */
  setValues(values: any): void;
  /** Expands (true), collapses (false) or flips; emits drishti:chips-toggle with {expanded}. */
  toggle(open?: boolean): void;
  /** Draws the chips: collapsed, the first few and "+N more ▾" (compact: the first and a count); expanded, every value and "▴ less". */
  render(): void;
  [member: string]: any;
}
/** A list attribute as a chips element (a renderer's or a grid cell's one call). */
export declare function chipList(doc: Document, values: any, options?: ChipsOptions): HTMLElement;
/** A list attribute's values as texts: an array's elements, the JSON text of one read as it, a single value a list of one; blanks left out. */
export declare function listValues(v: any): string[];
/** Whether a value is a list attribute (an array of simple values, or the JSON text of one). */
export declare function isListValue(v: any): boolean;
/** Upgrades the list values a server page wrote (span[data-drishti-chips] holding the list's JSON text) into chips, once each. */
export declare function upgradeChips(root: ParentNode): number;
/** Whether a value is blank (null, undefined, '' or NaN). */
export declare function isBlank(v: any): boolean;
/** The words of a quick search, the one reader of it for every library: lower-cased (or as `fold` makes them), split at spaces, a "quoted phrase" kept as one word (an unclosed quote takes the rest of the text). A row, node or option matches when every word is found in it. */
export declare function searchWords(q: any, fold?: ((a0: string) => string)): string[];
/** Whether folded text holds every word of a search. */
export declare function hasWords(hay: string, words: string[]): boolean;
/** The natural order of two values (blanks are not handled here: see compareRows). */
export declare function compareValues(a: any, b: any): number;
/** A comparator of rows by a sort model: each item in turn, blanks last whatever the direction, the column's own comparator when it has one. */
export declare function compareRows(model: SortItem[], column: ((a0: string) => Record<string, any>), value: ((a0: Record<string, any>, a1: Record<string, any>) => any)): ((a0: Record<string, any>, a1: Record<string, any>) => number) | null;
/** The next sort of a column when its header is clicked: none, ascending, descending, none; with multi (Shift) the column is added to the model, else it replaces it. */
export declare function cycleSort(model: SortItem[], colId: string, multi?: boolean): SortItem[];
/** Whether a value passes a column's filter. */
export declare function passes(v: any, f: ColumnFilter, ctx?: { now: Date }): boolean;
/** A relative date as the day it is now (ISO text), or null when the text is no relative date. */
export declare function relativeDate(text: any, now?: Date): string | null;
/** A test of rows by a filter model and a quick filter, or null when nothing filters. */
export declare function rowFilter(model: Record<string, ColumnFilter>, quick: string, columns: Record<string, any>[], value: ((a0: Record<string, any>, a1: Record<string, any>) => any), ctx?: { now: Date }): ((a0: Record<string, any>) => boolean) | null;
/** A filter model in words, for the line above a grid ("Desk in RATES, FX; Notional > 1000000"). */
export declare function filterWords(model: Record<string, ColumnFilter>, header?: ((a0: string) => string)): string;
/** The rows that pass a filter model (and a quick filter), each filter's column read as the row's property of that name unless a value function says otherwise: what a chart, an in-memory source or a page without a grid uses. */
export declare function filterRows(rows: Record<string, any>[], model: Record<string, ColumnFilter>, o?: { quickFilter: string; columns: { id: string; field: string }[]; value: ((a0: Record<string, any>, a1: Record<string, any>) => any) }): Record<string, any>[];
/** A drawn cell's sort key, read as the console's tables read it: an amount (separators, signs with the true minus or a dash, k, m, mm, b, bn, tn, a trailing % or bp) is a number; an ISO date is its time; anything else is its lower-cased text. The document table sorts by it, as the console's server tables do. */
export declare function textSortKey(text: string): { n: number; s: string };
/** The order of two sort keys (textSortKey): numbers and dates before text, numbers by value, text by code point. */
export declare function compareTextKeys(a: { n: number; s: string }, b: { n: number; s: string }): number;
/** The functions by name. */
export declare const AGG_FUNCS: any;
/** A function by its name (the server's: sum, count, count_distinct, avg ...; median and p0..p100 over the members; wavg with a weight column), or a registered one; null when the browser does not compute it. */
export declare function aggFunc(name: string): AggFunc | null;
/** Registers a host's own aggregation for client-side rows (a named aggregation a column asks for): it is given every member's value of a cell or total and answers the figure; the state is the list of values, so a total is still made from its own members, never from other cells' figures. A built-in name cannot be replaced. The name must be a plain word (it goes into a measure's text, name(FIELD)). */
export declare function registerAggFunc(name: string, fn: ((a0: any[]) => any), o?: { label: string; numeric: boolean }): AggFunc;
/** Forgets a registered aggregation (a grid that registered it is gone). */
export declare function unregisterAggFunc(name: string): boolean;
/** The aggregate of some values by a function (a one-off: a selection's figure, a group's, a chart's category). The mask is never summed: a masked member makes every numeric aggregation (sum, min, max, avg) masked, and a distinct count counts all masks as one value. */
export declare function aggregate(values: Iterable<any>, func: string): any;
/** Whether a value is the Data Protocol's mask ({"$masked": true}): a value the reader may not see. */
export declare function isMasked(v: any): boolean;
/** The aggregate of restricted values: {"$masked": true}, with a reason only when every restricted member names the same one. */
export declare function mergeMasks(values: Iterable<any>): { $masked: true; reason?: string };
/** Registers the words each reason word is shown as ("entitlement" shows "your entitlements do not include this"). A later registration of the same word replaces the earlier. Words are plain text; nothing in a library names a reason. */
export declare function registerMaskReasons(table: Record<string, string>): void;
/** The reasons registered, as a copy. */
export declare function maskReasons(): Record<string, string>;
/** Forgets every registered reason (a page that swaps its host's words, a test). */
export declare function clearMaskReasons(): void;
/** A restricted value: {"$masked": true} with the reason when there is one. */
export declare function restrictedValue(reason?: string): { $masked: true; reason?: string };
/** The reason word of a restricted value, or '' (not restricted, or no reason given). */
export declare function maskReason(v: any): string;
/** The words a reader sees for a restricted value: the registered words of its reason, else '' (an unknown reason is the plain mask: the word itself is never shown, it may be a host's internal name). */
export declare function maskWords(v: any): string;
/** The text of a restricted value for a screen reader and a tooltip: "Restricted" or "Restricted: <words>". */
export declare function maskLabel(v: any): string;
/** The text of a restricted value in a copy or an export: "Restricted (<reason word>)" for a registered reason, else "Restricted". The value itself was never sent, so nothing else can be written. */
export declare function maskText(v: any): string;
/** The one drawing of a restricted value: a chip of dots whose text alternative is "Restricted: <words>". Never throws for a value that is not restricted (it draws the plain mask). */
export declare function maskChip(doc: Document, value: any, o?: MaskChipOptions): HTMLElement;
/** The tones a notice may have. */
export declare const NOTICE_TONES: readonly string[];
/** A list of notices cleaned: entries without an id or words dropped, a repeated id keeps its last, the protocol's and the contract's tones muted and ok are info and good, an unknown tone is info. */
export declare function normalizeNotices(list: any): Notice[];
/** The notices as one line of text (a tooltip, an export header, a log). */
export declare function noticeLine(list: Notice[]): string;
/** A panel's notice slot: one status line (a polite live region) the host puts in the card chrome. set() replaces the list; a notice is drawn in place and announced once, when its id first appears or its words change; an unchanged notice is left alone. */
export declare class NoticeSlot {
  constructor(doc: Document, o?: { label?: string });
  /** Replaces the notices. */
  set(list: Notice[]): NoticeSlot;
  /** The notices now shown. */
  list(): Notice[];
  /** Takes every notice off (the slot hides). */
  clear(): NoticeSlot;
  [member: string]: any;
}
/** A new notice slot with its notices. */
export declare function noticeSlot(doc: Document, list?: Notice[]): NoticeSlot;
/** The five states, in the order a component moves through them. */
export declare const STATES: readonly string[];
/** A skeleton: grey bars that shimmer in the place of content to come (a still block under reduced motion). */
export declare function skeleton(doc: Document, lines?: number): HTMLElement;
/** Fills a block in place with one of the states (the element is kept, so a component's reference and its hidden flag stay). */
export declare function showState(el: HTMLElement, kind: ('empty' | 'loading' | 'error' | 'stale' | 'restricted'), o?: StateOptions): HTMLElement;
/** A new block in one of the states. */
export declare function stateBlock(doc: Document, kind: ('empty' | 'loading' | 'error' | 'stale' | 'restricted'), o?: StateOptions): HTMLElement;
/** Takes the state off a block (it keeps its element, empty). */
export declare function clearState(el: HTMLElement): void;
/** A number from typed or pasted text: 1,250,000.5; −1.5; (2,000); 1.25m, 300k, 2bn; 12.5%; in a locale whose marks differ (de-DE: 1.250.000,5). Null when it does not read. */
export declare function parseNumberText(text: string, locale?: string): number | null;
/** A number as an editor shows it for changing: no grouping, every digit, the locale's decimal mark and the true minus. */
export declare function numberEditText(v: any, locale?: string): string;
/** The table as CSV text. */
export declare function toCsv(t: ExportTable, o?: { formatted: boolean; separator: string; bom: boolean; quote: ('needed' | 'all'); eol: ('crlf' | 'lf'); decimal: string; heading: boolean }): string;
/** Hands the person a file: text, bytes or a data: URL, through a blob link (nothing leaves the page). */
export declare function download(doc: Document, name: string, content: (string | Uint8Array | Blob), type?: string): void;
/** A calendar date as text, YYYY-MM-DD (the one test of it: the as-of's date, a filled series). */
export declare const ISO_DATE: any;
/** The topic the control publishes on. */
export declare const ASOF_TOPIC: string;
/** The value of the present. */
export declare const LIVE: string;
/** The one form of an as-of value: "live", or an object with the keys it has (date, instant, position). A date string or an instant string stands for itself; null, undefined and an empty object mean live. */
export declare function normalizeAsOf(v: any): (string | { date: string; instant: string; position: string });
/** Whether the value is a past view (anything but live). */
export declare function isHistorical(v: any): boolean;
/** Whether two values are the same. */
export declare function asOfEquals(a: any, b: any): boolean;
/** The value in words: "Live", "As of 2026-11-27", "As of 2026-11-27 16:00 UTC", "As of position 4812" (more than one key: joined by "and"). */
export declare function asOfLabel(v: any): string;
/** The value as a person says it, for a time strip and an announcement: "Live", "6 Nov 2026", "6 Nov 2026 16:00 UTC", "position 4812". No "As of": the sentence around it says that. */
export declare function asOfWords(v: any): string;
/** The headers a call carries for a value, named by the host: {date: 'X-As-Of', instant: 'X-Known-At', position: 'X-Position'}. A key the value lacks, or the host did not name, sends nothing; live sends nothing. */
export declare function asOfHeaders(v: any, names: { date: string; instant: string; position: string }): Record<string, string>;

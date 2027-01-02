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
/* drishti-inputs-code 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A lint problem. */
export interface LintProblem {
  line: number;
  from?: number;
  to?: number;
  severity?: ('error' | 'warning' | 'info');
  message: string;
}
export interface CodeEditorOptions {
  value?: string;
  mode?: ('rachana' | 'yaml' | 'json' | 'python' | 'javascript' | 'html' | 'text');
  readOnly?: boolean;
  lineNumbers?: boolean;
  height?: (number | 'auto');
  minHeight?: number;
  maxHeight?: number;
  catalogue?: CatalogueEntry[];
  complete?: ((a0: { word: string; line: string; ch: number; mode: string }) => (Promise<any[]> | any[]));
  lint?: ((a0: string) => (Promise<LintProblem[]> | LintProblem[]));
  jsonSchema?: EditorSchema;
  lintDelay?: number;
  label?: string;
  indentUnit?: number;
  keys?: Record<string, (() => any)>;
  CodeMirror?: ((a0: HTMLElement, a1: Record<string, any>) => Record<string, any>);
  completeAfter?: ((a0: string) => boolean);
  lineWrapping?: boolean;
  tabLeaves?: boolean;
  singleLine?: boolean;
}
/** The options of a CodeDiff. */
export interface CodeDiffOptions {
  original: string;
  value: string;
  mode?: string;
  layout?: ('side' | 'unified');
  labels?: string[];
}
/** The part of a JSON Schema the editor reads for mode json. */
export interface EditorSchema {
  type?: (string | string[]);
  properties?: Record<string, EditorSchema>;
  required?: string[];
  enum?: ((string | number | boolean | null))[];
  items?: EditorSchema;
  additionalProperties?: (boolean | EditorSchema);
  description?: string;
  title?: string;
  $schema?: string;
  $ref?: string;
  $defs?: Record<string, EditorSchema>;
}
/** An entry of the function catalogue (the server's: GET /api/v1/functions, or a page's own). */
export interface CatalogueEntry {
  name: string;
  signature?: string;
  description?: string;
  kind?: string;
  insert?: string;
}
/** The Rachana expression mode. */
export declare function rachanaMode(): { startState: (() => Record<string, any>); token: ((a0: Record<string, any>, a1: Record<string, any>) => string | null); lineComment: string };
/** The Rachana YAML mode: comments, keys, quoted strings, numbers, booleans, the Rachana-EL markers ($, @, #index), F1 to F12. */
export declare function yamlMode(): { startState: (() => Record<string, any>); token: ((a0: Record<string, any>, a1: Record<string, any>) => string | null); lineComment: string };
/** The built-in languages by name: the CodeMirror mode each is, and whether it is ours (defined here) or vendored (loaded). Frozen: a host's own languages are added by registerMode and read with modes(). */
export declare const MODES: any;
/** A language of the host's, added beside the built-in ones: a name, the CodeMirror mode name it is (`cm`), and either `ours` (a function that makes a CodeMirror 5 mode object: startState and token over a StringStream, so tokens() and the diff view highlight it too) or `vendor` (a path under vendor/ of a mode file the host serves). The library knows no language but its own built-ins: a host's language (a policy language, a query language) is registered here, never built in. A built-in name cannot be taken. */
export declare function registerMode(name: string, def: { cm: string; ours: (() => Record<string, any>); vendor: string; label: string }): (() => void);
/** Every language now: the built-in ones and the host's registered ones (a fresh object each time). */
export declare function modes(): Record<string, { cm: string | null; ours: ((() => Record<string, any> | undefined)); vendor: (string | undefined); label: (string | undefined) }>;
/** Defines our modes on a CodeMirror (once each), the host's registered ones too. */
export declare function defineModes(CM: Record<string, any>): void;
/** A stream over one line with CodeMirror's StringStream methods (what a mode's token reads). */
export declare class MiniStream {
  constructor(line: string);
  /** At the line's start. */
  sol(): boolean;
  /** At the line's end. */
  eol(): boolean;
  /** The next character, not taken. */
  peek(): string | null;
  /** Takes the next character. */
  next(): string | null;
  /** Takes white space. */
  eatSpace(): boolean;
  /** Takes the rest of the line. */
  skipToEnd(): void;
  /** Takes text that matches (a string or a regular expression anchored with ^), unless consume is false. */
  match(pattern: (string | RegExp), consume?: boolean): any;
  /** The text taken since the token started. */
  current(): string;
  [member: string]: any;
}
/** Text as tokens by one of our modes, line by line: [{text, style}] per line (style null for plain text). */
export declare function tokens(lang: string, text: string): (({ text: string; style: string | null })[])[];
/** The JSON mode: a CodeMirror 5 mode object (startState and token over a StringStream). */
export declare function jsonMode(): { startState: (() => Record<string, any>); token: ((a0: Record<string, any>, a1: Record<string, any>) => string | null) };
/** Where a cursor is in JSON text: the path to the container it is in, whether a key or a value is expected, the word typed so far and whether that is inside a string. Tolerant: it reads unfinished text. */
export declare function jsonContext(text: string, offset: number): { path: ((string | number))[]; expect: ('key' | 'value'); key: string | null; seen: string[]; word: string; from: number; inString: boolean; closed: boolean };
/** Completion at an offset of JSON text, by a schema: the property names valid there (not those already present), or the enum values of the property the cursor is the value of. Entries are CatalogueEntry-shaped ({name, kind, description, insert}) with `from` and `to` (columns of the cursor's line) saying what they replace. */
export declare function jsonComplete(schema: Record<string, any>, text: string, offset: number): { name: string; kind: string; description: string; insert: string; from: number; to: number }[];
/** The problems of JSON text: a parse error (with its line), then, when a schema is given, type, required, enum and additionalProperties: false, each with its line. Blank text has none. Shaped as the editor's LintProblem. */
export declare function jsonLint(schema: Record<string, any> | null, text: string): { line: number; from: number; to: number; severity: string; message: string }[];
/** The word at a cursor: letters, digits, _, . and a leading $ or @ (a Rachana path); from and to are its columns. */
export declare function wordAt(line: string, ch: number): { word: string; from: number; to: number };
/** What completes a word, best first (at most limit): the name starting with it, then a dotted or camel-case part starting with it, then the name containing it; ties by name. The word is matched without case. */
export declare function completions(catalogue: CatalogueEntry[], word: string, limit?: number): CatalogueEntry[];
/** The text an entry puts in: its insert, or its name with "()" for a function (the cursor goes between them: caret is its place). */
export declare function insertText(e: CatalogueEntry): { text: string; caret: number };
/** The lines that changed from a to b (Myers): equal, delete (a line of a only) and insert (a line of b only), in order. */
export declare function lineDiff(a: string, b: string): ({ op: ('equal' | 'delete' | 'insert'); a: number | null; b: number | null; text: string })[];
/** A diff as side-by-side rows: equal lines on both sides, a run of deletions paired with the insertions after it (a changed line), the rest alone. Each side {n, text, kind} or null. */
export declare function sideBySide(ops: ({ op: string; a: number | null; b: number | null; text: string })[]): ({ left: { n: number; text: string; kind: string } | null; right: { n: number; text: string; kind: string } | null })[];
/** How many lines a diff adds, removes and keeps. */
export declare function diffStats(ops: { op: string }[]): { added: number; removed: number; same: number };
/** CodeMirror on the page: the one given, the page's, or the vendored one loaded now (with its style sheet). */
export declare function ensureCodeMirror(given?: Record<string, any>): Promise<Record<string, any>>;
/** The indentation of a new YAML line after the text before the cursor: the line's own, a list item's content column, two more after a key that opens a block ("key:", "key: |"). */
export declare function yamlIndentAfter(before: string): number;
/** The code editor. Events: change {value, origin} (origin 'setValue' when the page set the text), ready, lint {problems}, completed {entry}, cursor {line, ch} (0-based, as the cursor moves). */
export declare class CodeEditor {
  constructor(host: HTMLElement, options?: CodeEditorOptions);
  /** Lays the editor out again (after it was hidden: a drawer or a tab opened). */
  refresh(): void;
  /** Opens the completions at the cursor (forced: even for an empty word). */
  complete(forced?: boolean): Promise<void>;
  /** Puts a completion in place of the word at the cursor. */
  accept(entry: CatalogueEntry): void;
  /** Asks the lint hook now and draws its problems. */
  runLint(): Promise<LintProblem[]>;
  /** Draws problems: marks under the text, signs in the gutter, the list under the editor. */
  setProblems(problems: LintProblem[]): void;
  /** Puts the cursor at a line (1-based) and column. */
  goTo(line: number, ch?: number): void;
  /** The text. */
  getValue(): string;
  /** Replaces the text. */
  setValue(text: string): void;
  /** Replaces the text where it differs, keeping the cursor, the selection and the scroll (the document changed elsewhere: an undo, the visual side). Answers whether anything changed. */
  updateValue(text: string): boolean;
  /** Marks lines (0-based, inclusive) as the selected item's, and brings them into view; null clears the mark. */
  highlight(from: number | null, to?: number, o?: { scroll: boolean }): void;
  /** The cursor (0-based line and column). */
  cursor(): { line: number; ch: number };
  /** Puts text in place of the selection (at the cursor), as if typed: a key of the page's own (Shift+Enter: a new line). */
  insert(text: string): void;
  /** Marks the text as not valid (aria-invalid on the input, the editor drawn as an error) or valid again: a host's own check (a formula the server could not read). */
  setInvalid(on: boolean): void;
  /** Makes it read-only, or editable. */
  setReadOnly(on: boolean): void;
  /** Puts the keyboard focus in the editor. */
  focus(): void;
  /** Takes the editor out. */
  destroy(): void;
  [member: string]: any;
}
/** A diff of two texts, side by side or unified, highlighted by the language; no CodeMirror needed. Events: none (read-only). */
export declare class CodeDiff {
  constructor(host: HTMLElement, o: CodeDiffOptions);
  /** Draws the diff again (after setTexts or a layout change). */
  render(): void;
  /** Shows two other texts. */
  setTexts(original: string, value: string): void;
  /** The newer text (what the element's value reads). */
  getValue(): string;
  /** Shows another newer text against the same older one (what setting the element's value does). */
  setValue(value: string): void;
  /** How many lines were added, removed and kept. */
  stats(): { added: number; removed: number; same: number };
  [member: string]: any;
}
/** Makes one text area (or one-line input) a code editor (once); answers the editor. */
export declare function upgradeCodeArea(ta: (HTMLTextAreaElement | HTMLInputElement), o?: { mode: string; height: number; complete: ((...args: any[]) => any); completeAfter: ((...args: any[]) => any); lint: ((...args: any[]) => any); keys: Record<string, any> }): CodeEditor;
/** Upgrades every <textarea data-di-code> and <input data-di-code> inside a root (a page, a dialog drawn later). */
export declare function upgradeCodeAreas(root: ParentNode): CodeEditor[];
/** The elements upgradeCodeAreas makes code editors (install's observer looks for them). */
export declare const CODE_AREA_SELECTOR: any;
/** Starts drishti-inputs-code in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements and makes the page's code areas (<textarea data-di-code>) code editors. */
export declare function install(root: Window): void;

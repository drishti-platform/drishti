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
/* drishti-kernel 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A listener: the event's payload and its name. */
export type Listener = (payload: any, type: string) => void;
export interface ToastOptions {
  text?: string;
  html?: string;
  href?: string;
  className?: string;
  attrs?: Record<string, string>;
  action?: { label: string; run: (() => void); className: string };
  timeout?: number;
}
export interface TrackHandlers {
  start?: ((a0: PointerEvent) => (boolean | void));
  move: ((a0: PointerEvent) => void);
  end: ((a0: PointerEvent, a1: boolean, a2: boolean) => void);
}
/** The base: '' (served at /) or '/drishti' (never a trailing slash). setBase() wins over the page's meta (read once: it is in the head, before every script); a worker reads globalThis.DRISHTI_BASE. */
export declare function basePath(): string;
/** Names the base for the libraries where the page has no meta (a host application, a worker); null goes back to the page's. */
export declare function setBase(base: string | null): void;
/** A root-absolute URL of the console under the base: '/api/x' -> '/drishti/api/x'. Anything else (relative, '//host', 'https:', a URL that already carries the base, not a string) comes back as it is, so calling it twice is harmless. */
export declare function url(path: any): any;
/** A path of this page (location.pathname) as the console's routes name it: '/drishti/bi/x' -> '/bi/x'. */
export declare function routePath(pathname?: string): string;
/** In a page: window.drishti_url and window.drishti_route (and Drishti.url, Drishti.routePath, Drishti.basePath) for the console's classic scripts; under a base, a link or form the server drew from data (a menu's href, a guide's link) with a root-absolute URL is put under the base the moment it is used (pressed, focused, submitted), so nothing reaches the host's root. */
export declare function installBase(root: Window): void;
/** Whether a value is a plain object (not null, not a list). */
export declare function isObject(v: any): boolean;
/** A number held between two bounds. */
export declare function clamp(v: number, lo: number, hi: number): number;
/** A whole number as text of a width, with leading zeros (pad(7) is "07"). */
export declare function pad(n: number, width?: number): string;
/** Writes text to the system clipboard when the page has one; a refusal (no permission, no clipboard) is not an error. */
export declare function copyText(win: Window | undefined, text: string): boolean;
/** The fetch to use: the one given, else the page's own, bound to it; null when there is none. */
export declare function fetcher(custom?: (...args: any[]) => any, win?: Record<string, any>): (...args: any[]) => any | null;
/** A fine clock in milliseconds (performance.now where there is one, else the date). */
export declare function now(): number;
/** The live redraw rule: one draw per minMs (250), the newest value. */
export declare function pace(draw: ((a0: any) => void), o?: { minMs: number }): { push: ((a0: any) => void); cancel: (() => void) };
/** Makes an element: classes, text, attributes, data, CSSOM styles (never a style attribute), listeners and children. */
export declare function h(doc: Document, tag: string, p?: { cls: string; text: string; attrs: Record<string, string>; data: Record<string, string>; style: Record<string, string>; on: Record<string, ((a0: Event) => void)> }, children?: ((Node | string | null))[]): HTMLElement;
/** The plain button of drishti-core's own parts (the shell, the as-of control, the command line), which cannot use drishti-inputs' Button: a <button type="button"> made through h. */
export declare function buttonEl(doc: Document, p?: Record<string, any>, children?: ((Node | string | null))[]): HTMLButtonElement;
/** The one HTML escape of Drishti Elements: text made safe for an element's text and for a quoted attribute value (double or single quotes), and for XML text too (SVG, SpreadsheetML). Escapes & < > " ' ; null and undefined are the empty string. */
export declare function escapeHtml(s: any): string;
/** Keeps a floating element inside the window: at (x, y), moved left or up when it would leave it. */
export declare function placeAt(el: HTMLElement, x: number, y: number): void;
/** Places a floating element (position: fixed) under an anchor, or above it when there is no room below, inside the window. */
export declare function placeUnder(el: HTMLElement, anchor: Element, o?: { gap: number; matchWidth: boolean }): void;
/** Whether an attribute name may carry a value from data (the allow-list, data-* and aria-*; never on*, style, src, srcdoc, formaction). */
export declare function attrAllowed(name: string): boolean;
/** The address itself when it is safe in an href (control characters and spaces around it ignored), else null. */
export declare function safeUrl(u: any): string | null;
/** The anchor attributes an address needs: an address on another origin than the page opens in a new tab and carries no opener (target=_blank, rel="noopener noreferrer"); an address of this origin (or a relative one) gets none, so it stays in the same tab. */
export declare function foreignAttrs(doc: Document, href: any): Record<string, string>;
/** What can take focus, in a selector. */
export declare const FOCUSABLE: string;
/** The elements inside a container that take focus by Tab, in order (hidden ones left out). */
export declare function focusable(container: Element): Element[];
/** Keeps Tab and Shift+Tab inside a container until released; focuses its first focusable element (or opts.initial) now, and gives focus back to what had it when released. */
export declare function trapFocus(container: Element, o?: { initial: Element; returnFocus: boolean }): (() => void);
/** Says something to a screen reader without moving focus (one shared live region per politeness, made on first use). */
export declare function announce(text: string, o?: { politeness: ('polite' | 'assertive'); document: Document }): void;
/** The index a key moves to in a roving tabindex: arrows by one (by orientation), Home and End to the ends; null when the key does not move. */
export declare function rovingIndex(index: number, count: number, key: string, o?: { orientation: ('horizontal' | 'vertical' | 'both'); wrap: boolean; columns: number }): number | null;
/** Makes a container's items one Tab stop: the current item has tabindex 0, the others -1; arrows (and Home, End) move between them. */
export declare function rovingTabindex(container: Element, o?: { selector: string; orientation: string; wrap: boolean; columns: number; onMove: ((a0: Element, a1: number) => void) }): { focus: ((a0: number) => void); refresh: (() => void); destroy: (() => void); index: (() => number) };
/** An event bus. */
export declare class EventBus {
  constructor(o?: { onError: ((a0: Error, a1: string) => void) });
  /** Listens to an event ("*": every event; a dotted name with "*" for one segment or a last ">" for the rest: a pattern). */
  on(type: string, fn: Listener): (() => void);
  /** Listens to the next event of a type only. */
  once(type: string, fn: Listener): (() => void);
  /** Stops a listener (or, without one, every listener of the type). */
  off(type: string, fn?: Listener): void;
  /** Tells every listener of the type, then every "*" listener. */
  emit(type: string, payload?: any): number;
  /** How many listeners a type has. */
  count(type: string): number;
  /** Forgets every listener. */
  clear(): void;
  [member: string]: any;
}
/** A new bus. */
export declare function createBus(o?: { onError: ((a0: Error, a1: string) => void) }): EventBus;
/** The bus a page shares. */
export declare const bus: any;
/** The most segments a topic has. */
export declare const MAX_TOPIC_SEGMENTS: number;
/** The most characters a topic has. */
export declare const MAX_TOPIC_LENGTH: number;
/** Says whether text is a topic (concrete: no wildcards). */
export declare function isTopic(topic: any): boolean;
/** Says whether text is a pattern: a topic whose segments may be "*", and whose last segment may be ">". */
export declare function isPattern(pattern: any): boolean;
/** Says whether a name carries a wildcard segment ("*" or ">") and has more than one segment, or is ">": a lone "*" is not a pattern here, it is the bus's "every event". */
export declare function hasWildcard(name: string): boolean;
/** Says whether a topic matches a pattern. */
export declare function topicMatches(pattern: string, topic: string): boolean;
/** Encodes any text as one topic segment: letters, digits, "_", "-" and ":" stay; every other byte of its UTF-8 becomes "~" and two capital hexadecimal digits (so "~" itself is "~7E"); the empty text is "~". */
export declare function segment(text: string): string;
/** The text a segment encodes (the inverse of segment). */
export declare function unsegment(seg: string): string;
/** The channel a filter bar and the grids on it share when none is named. */
export declare const DEFAULT_FILTER_CHANNEL: string;
/** The topic of a linked selection channel: 'ui.selection.<channel>'. Its payload is {channel, ids, source}. */
export declare function selectionTopic(channel: string): string;
/** The topic of a filter channel: 'ui.filter.<channel>' (default channel 'default'). Its payload is {source, model, quickFilter}. */
export declare function filterTopic(channel?: string): string;
/** Links a drishti-grid (the Grid, the element's grid, or its GridModel) to a selection channel: its row selection is published, and a selection published by a chart selects the grid's rows. */
export declare function linkGrid(grid: Record<string, any>, o: { channel: string; bus: Record<string, any> }): (() => void);
/** Publishes a selection on a channel (a page's own control, a test). */
export declare function publishSelection(channel: string, ids: string[], o?: { bus: Record<string, any>; source: any }): void;
/** The default theme (the sheet's :root). */
export declare const DEFAULT_THEME: any;
/** Where a person's last theme is kept in this browser (as the console's start-up script reads it). */
export declare const THEME_STORAGE_KEY: string;
/** The tokens a theme uses for text, each held to 4.5:1 on every ground. */
export declare const TEXT_TOKENS: readonly string[];
/** The grounds text sits on. */
export declare const GROUND_TOKENS: readonly string[];
/** Every theme: its name, light or dark. */
export declare function themes(): { name: string; scheme: string }[];
/** Light or dark. */
export declare function scheme(name: string): ('light' | 'dark');
/** The theme in force on a document (data-theme on <html>, else the default). */
export declare function currentTheme(doc?: Document): string;
/** Puts a theme in force: data-theme on <html>, kept in this browser unless persist is false; tells the page (event drishti:theme). */
export declare function setTheme(name: string, o?: { persist: boolean; document: Document }): void;
/** The theme to show, by ONE rule: an explicit pick now, else the person's preference the host provided (data-user-theme on <html>), else the pick this browser kept, else the host's default (data-default-theme on <html>), else the default of the sheet. A name Elements does not know (or the caller's offered list does not hold) is passed over. */
export declare function chooseTheme(o?: { document: Document; explicit: string; offered: string[] }): string;
/** Registers the ONE optional host hook, called with the theme's name after a person picked it (not when a theme is put in force at page load): the host stores the person's preference (the console calls its settings API). A second registration replaces the first. */
export declare function onThemeSaved(fn: ((a0: string) => any) | null): void;
/** Starts the theme in a page: the menu's marks follow the theme in force (put in force before first paint by drishti_theme-boot.js, or by the Shell), and every element with data-theme-choice="<name>" switches theme when pressed. Nothing changes the theme by itself here. */
export declare function startTheme(doc?: Document): void;
/** A token's value: in a page, as the page's style computes it (on the element given, else <html>); otherwise from the theme table. */
export declare function token(token: string, o?: { theme: string; element: Element }): string;
/** Every token of a theme. */
export declare function tokens(name?: string): Record<string, string>;
/** A colour as red, green, blue (0 to 255) and alpha: #rgb, #rrggbb, rgb() and rgba(). */
export declare function parseColor(c: string): { r: number; g: number; b: number; a: number } | null;
/** WCAG relative luminance. */
export declare function luminance(c: string): number;
/** The WCAG contrast ratio of two colours, 1 to 21. */
export declare function contrastRatio(a: string, b: string): number;
/** Of some colours, the one that reads best on a ground (the first that reaches the minimum, else the highest). */
export declare function readableOn(ground: string, candidates: string[], min?: number): string;
/** The text tokens of a theme that read under 4.5:1 on one of its grounds (opaque colours only): empty when the theme is accessible. */
export declare function contrastProblems(name: string): { text: string; ground: string; ratio: number }[];
/** The policy's name: allow it in the page's CSP (`trusted-types drishti-elements`). */
export declare const TRUSTED_POLICY: string;
/** Sets a function every HTML text passes through before it becomes markup (a host's sanitizer); null removes it. */
export declare function useHtmlSanitizer(fn: ((a0: string, a1: string) => string) | null): void;
/** HTML text made ready for a sink (innerHTML): a TrustedHTML under Trusted Types, else the text. */
export declare function trustedHtml(html: string, why?: string): (string | Record<string, any>);
/** The address of a script file made ready for a script's src: a TrustedScriptURL under Trusted Types, else the text. The page's `script-src` still decides which addresses may load. */
export declare function trustedScriptUrl(src: string): (string | Record<string, any>);
/** Opens a <dialog> as a modal (when it is not open already) and focuses its first field (or opts.focus); focus goes back to what had it when the dialog closes. */
export declare function openDialog(dialog: HTMLDialogElement, o?: { focus: (Element | string); within: Element }): HTMLDialogElement;
/** Closes a <dialog> when it is open. */
export declare function closeDialog(dialog: HTMLDialogElement, value?: string): void;
/** Opens a drawer (any element): shown, marked open (data-open, aria-hidden false), Tab kept inside, Escape and the returned function close it; focus goes back to what had it. */
export declare function openDrawer(el: HTMLElement, o?: { onClose: (() => void); initial: Element; escape: boolean }): (() => void);
/** A tray of toasts. */
export declare class ToastTray {
  constructor(o?: Record<string, any>);
  /** Shows a toast. */
  show(t: ToastOptions): { element: HTMLElement; close: (() => void) } | null;
  [member: string]: any;
}
/** Shows a toast in the page's shared tray (made on first use). */
export declare function toast(t: (ToastOptions | string)): { element: HTMLElement; close: (() => void) } | null;
/** Tracks one pointer from a press until it is let go. */
export declare function trackPointer(e: PointerEvent, h: TrackHandlers, o?: { threshold: number; capture: Element }): { cancel: (() => void) };
/** Where the libraries are: base, the elements folder ("/elements/"); staticBase, the static root the style sheets are named from (default: the folder above base); modules, the domain modules on for the person (a library of any other module is refused; null: the page's own meta, or nothing said). endpoints names the addresses of the host's server for the components that talk to one: live (the live-set API), changes (the change history), pivotPage (the page a pivot opens in), capabilities (what the data server offers). A component with no address for what it needs says so in words and does the rest of its work without it. minified true: the bundles and parts of Elements' own libraries load as their minified files (the release tree and `pack --min` hold them). */
export declare function configure(o: { base: string; staticBase: string; modules: string[] | null; endpoints: Record<string, string>; minified: boolean }): void;
/** An address the host configured (configure({ endpoints })), or '' when it did not. */
export declare function endpoint(name: string): string;
/** Registers a library that lives outside the manifest (a host's own, or a domain module's): the loader loads it, orders it after what it requires and refuses it by the same rules as the manifest's libraries. */
export declare function register(name: string, o: { base: string; entry: string; bundle: string; requires: string[]; uses: string[]; provides: Record<string, string[]>; legacy: string[]; css: string[]; scripts: string[]; module: string }): void;
/** The manifest: every library by name, its files and requirements, and the one Elements version. */
export declare function manifest(): { elements: string; libraries: Record<string, Record<string, any>> };
/** The version of Drishti Elements: one for every library (the manifest's `elements`), not Drishti's own. */
export declare const ELEMENTS_VERSION: string;
/** A library's version: the one Elements version (null when there is no such library). */
export declare function libraryVersion(name: string): string | null;
/** A library and every library it requires, deepest first, each once. */
export declare function requirements(name: string): string[];
/** The library's API when it is loaded, else null. */
export declare function loaded(name: string): Record<string, any> | null;
/** Loads libraries (and what they require) into the page, each once; resolves with the API of the one named, or the APIs in order. */
export declare function load(names: (string | string[])): Promise<(Record<string, any> | Record<string, any>[])>;
/** Loads a part of a library (a file beside its bundle: drishti-events' inspector), after the library itself; resolves with the part's API. */
export declare function loadPart(name: string, part: string): Promise<Record<string, any>>;
/** Why a library may not be loaded on this page (its module is not on for the person), or null when it may. */
export declare function refused(name: string): string | null;
/** The address of a file under the static root (the vendored engines: "vendor/codemirror/codemirror.js"). */
export declare function staticUrl(path: string): string;
/** Loads a classic script into the page once (a vendored engine a library wraps: ECharts, CodeMirror, Arrow JS); resolves when it has run. A script the page already has (the same address, the query aside) is not loaded again. */
export declare function loadScript(src: string): Promise<void>;
/** Adds a style sheet to the page once (a vendored engine's). */
export declare function loadStyle(href: string): void;
/** Who provides the names of a registry point, from the manifest and from register(): { name: [libraries] }. Reads the table, loads nothing. */
export declare function providerLibraries(point: string): Record<string, string[]>;
/** A feature library adds something to a point as it loads. The first registration of a name is kept (a bundle loaded twice, or a pack and a single library, register once); `replace` lets a host override on purpose. */
export declare function provide(point: string, name: string, value: any, o?: { replace: boolean }): boolean;
/** What is on the page under a point and a name now, or undefined. Never loads anything. */
export declare function provided(point: string, name: string): any;
/** Asks for what a point's owner needs: answers at once when it is on the page, else loads the library the manifest says provides it (a host's own, from register({ provides })) and answers with it. */
export declare function need(point: string, name: string): Promise<any>;
/** The names known under a point, loaded or not (the manifest's and the page's), in the order first seen. */
export declare function providers(point: string): string[];
/** Says once per page that an earlier spelling was used, and what to write instead. */
export declare function deprecated(name: string, instead: string, removedIn: string): boolean;
/** The earlier spellings met on this page so far, in order. */
export declare function deprecations(): { name: string; instead: string; removedIn: string }[];
/** Forgets what was met (a test's fresh start). */
export declare function resetDeprecations(): void;
/** Adds a language's words (a locale library calls it as it loads); a key already defined keeps its text. */
export declare function defineWords(language: string, table: Record<string, string>): void;
/** The language the words are said in (default "en"). */
export declare function language(): string;
/** Sets the language of the words said from now on. */
export declare function setLanguage(language: string): void;
/** A fixed label or a composed sentence of the grid in the current language: the key is "grid:" + the English text, which is also the fallback; {name} places filled from `vars` (a sentence built from values is one entry with places, never English pieces joined). */
export declare function tg(text: string, vars?: Record<string, any>): string;
/** A fixed label of a library in the current language: the key is "ui:" + the English text, which is also the fallback; {name} places filled from `vars`. (The grid's own labels are keyed "grid:".) */
export declare function tx(text: string, vars?: Record<string, any>): string;
/** A key's text in the current language, then in English, then the fallback, then the key; {name} places filled from `vars`. */
export declare function words(key: string, fallback?: string, vars?: Record<string, any>): string;
/** The SVG namespace, for every element a library draws with createElementNS. */
export declare const SVG_NS: string;
/** The line styles a line or an edge can have (a status is told by its line and glyph, never colour alone). */
export declare const LINE_STYLES: readonly string[];
/** The ends a line or an edge can have at its target. */
export declare const LINE_ENDS: readonly string[];
/** A value as a list: the array itself, or an empty one for anything else. */
export declare const asList: any;
/** A value as text: empty for null and undefined, else String(v). */
export declare const asText: any;
/** Whether a value is a number that is finite (not NaN, not an infinity, not a numeric string). */
export declare const isFiniteNumber: any;
/** An option as a list or a column offers it: a {value, label} object, or a plain value that is its own label. */
export declare function asOption(o: any): { value: any; label: string };
/** A ULID: 26 characters, a time (48 bits) then randomness (80 bits), sortable by creation. */
export declare function ulid(now?: number, rnd?: (() => number)): string;
/** Starts drishti-kernel in a page (the bundle calls it when it loads; nothing happens without a document): the console's URL sub-path (window.drishti_url, Drishti.url) and window.Drishti.elements.load. */
export declare function install(root: Window): void;

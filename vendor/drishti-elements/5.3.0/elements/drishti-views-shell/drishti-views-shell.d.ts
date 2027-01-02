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
/* drishti-views-shell 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A page of the host by its route (the ViewModel contract's RouteRef). */
export interface ShellRoute {
  route: string;
  args?: Record<string, string>;
  target?: ('same' | 'new');
  anchor?: string;
}
/** One effect of a page action (the ViewModel contract's EffectView). */
export interface ShellEffect {
  do: ('set' | 'toggle' | 'clear' | 'notify' | 'host' | 'open' | 'close');
  state?: string;
  value?: import('../drishti-inputs-core/drishti-inputs-core').JsonValue;
  text?: string;
  tone?: ('ok' | 'warn' | 'bad' | 'accent');
  action?: string;
  with?: Record<string, import('../drishti-inputs-core/drishti-inputs-core').JsonValue>;
  event?: string;
  withEvent?: Record<string, string>;
  overlay?: string;
}
export interface PageShellOptions {
  model: Record<string, any>;
  page?: Record<string, any>;
  mode?: string;
  routes?: Record<string, string>;
  fromParam?: string;
  icon?: (string | ((a0: Document, a1: string) => Node | null));
  mark?: ((a0: Document) => Node);
  links?: { route: ((a0: Record<string, any>) => string | null) };
  allowed?: ((a0: string) => boolean);
  confirm?: ((a0: string) => (boolean | Promise<boolean>));
  messages?: Record<string, string>;
  command?: string;
  commandHint?: string;
  footer?: string;
  rememberTheme?: boolean;
  title?: boolean;
  mainId?: string;
}
/** The words registered. */
export declare const SHELL_WORDS: any;
/** The page chrome from a shell model. */
export declare class Shell {
  constructor(el: HTMLElement, o: PageShellOptions);
  /** Puts a theme in force (remembered in this browser) and marks it in the menu; the theme event tells the host (which may keep it for the person). */
  theme(name: string): boolean;
  /** Draws (again) the whole chrome around the main region. */
  draw(): void;
  /** A new model, page or mode (the next request's, a page that changed what it asks); the main region's content stays. */
  update(next: { model: Record<string, any>; page: Record<string, any>; mode: string }): void;
  /** An element of the chrome a host's own script drives: command (the command line's input), suggestions (its list), date, known, clock. */
  part(name: string): HTMLElement | null;
  /** The count beside a tool (approvals, bell); 0 hides it. */
  setCount(tool: string, n: number): void;
  /** Listens to an event of the Shell (SHELL_EVENTS); the listener receives {type, detail, preventDefault()}. */
  on(name: string, fn: ((a0: Record<string, any>) => void)): (() => void);
  /** Removes the chrome; the main region's content goes back into the element. */
  dispose(): void;
  [member: string]: any;
}
/** The chrome modes, as the Sutra language names them. */
export declare const SHELL_MODES: readonly string[];
/** The events of a Shell (detail in brackets); the cancelable ones stop the Shell's own default (a route of options.routes). */
export declare const SHELL_EVENTS: readonly string[];
/** The element's tag name. */
export declare const SHELL_ELEMENT: string;
/** Defines <elements-shell> in a window's registry (once). */
export declare function defineShell(win: Window): boolean;
/** Near names: an icon-font name to a name of the set. */
export declare const NEAR: any;
/** The name of the set an icon-font name draws as, or '' for none. */
export declare function nearIcon(name: string, names: string[]): string;
/** Which entry of a strip is current: the page's section (a dotted name whose last word, or whose words joined by "-", is the entry's id or tab), else the entry whose address is the path or whose match starts it; -1 for none. */
export declare function currentOf(items: Record<string, any>[], section: string, path: string): number;
/** The part's name. */
export declare const SHELL_PART: string;
/** Registers <elements-shell> in a page (the part does it when it loads); nothing under Node. */
export declare function install(root: Record<string, any>): void;
/** Draws a page's chrome around an element's content: new Shell(el, options). */
export declare function shell(el: HTMLElement, options: PageShellOptions): Shell;

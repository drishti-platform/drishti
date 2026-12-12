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
/* drishti-keys 4.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface KeyBinding {
  id: string;
  keys: (string | string[]);
  scope?: string;
  area?: string;
  group?: string;
  description?: string;
  when?: ((a0: KeyboardEvent) => boolean);
  run: ((a0: KeyboardEvent) => void);
  typing?: boolean;
  capture?: boolean;
}
/** The workbench's scheme of the panel keys. */
export declare const WORKBENCH: string;
/** Layout mode's scheme of the panel keys. */
export declare const LAYOUT: string;
/** A panel key's meaning, or null: {type: 'span', delta} width in columns Shift+Left/Right, - and + {type: 'height', delta} height in rows Shift+Up/Down {type: 'natural'} back to the content's height A {type: 'move', step} one place up (-1) or down (+1) in its column {type: 'column', area} to the main or the side column {type: 'hide'} layout mode: hide or show H, Delete {type: 'remove'} workbench: delete the panel Delete {type: 'select', dir} workbench: 'prev', 'next', 'main', 'side', 'first', 'last' (plain arrows, Home, End) */
export declare function interpretPanelKey(e: { key: string; shiftKey: boolean; altKey: boolean; ctrlKey: boolean; metaKey: boolean }, scheme: string): Record<string, any> | null;
/** The panel keys as a page knows them (window.Drishti.GridKeys). */
export declare const GridKeys: any;
/** A key press as one name: modifiers in the order Ctrl, Alt, Shift, Meta, then the key ("Ctrl+Shift+ArrowLeft", "Space", "A"). "Mod" in a key map stands for Ctrl, or Meta on a Mac. */
export declare function keyName(e: { key: string; ctrlKey: boolean; altKey: boolean; shiftKey: boolean; metaKey: boolean }): string;
/** A name written by a person ("shift+left", "Mod+C") in keyName's form. */
export declare function normalizeKey(name: string, o?: { mac: boolean }): string;
/** A key map: names (in any case, "Mod" for Ctrl or Cmd) to actions; the returned function gives a key press's action, or undefined. */
export declare function keymap(bindings: Record<string, any>, o?: { mac: boolean }): ((a0: KeyboardEvent) => any);
/** The scopes of a key registry, most specific first: a dialog's keys beat a panel's, a panel's a screen's, a screen's the page's. */
export declare const KEY_SCOPES: readonly string[];
/** The key registry: every key a page, a panel or a dialog binds is registered here with its scope, so a clash is found at once (a second claim of a chord in one scope and area throws, naming both ids), the most specific scope wins, and one list() feeds a keys sheet and the command palette. Chords and sequences ("G P") with a time-out between presses. It looks at the key events it is given; install() lends it a document's. Nothing here names a host's keys. */
export declare class Keys {
  constructor(o?: { mac: boolean; timeout: number; scopes: string[]; areaOf: ((a0: Event) => string) });
  /** Registers a binding; the function returned unregisters it. */
  register(b: KeyBinding): (() => void);
  /** What is registered, for a keys sheet and the palette: one row per binding in registration order ({id, keys (as written: "Ctrl+K", "G then P"), scope, area, group, description, typing}). */
  list(): { id: string; keys: string[]; scope: string; area: string; group: string; description: string; typing: boolean }[];
  /** Makes a scope active (a dialog opened, a panel focused); the function returned leaves it. The last scope (global) is always active; a scope is also active for an event whose target sits inside an element with data-keys-scope="<scope>". */
  enter(scope: string): (() => void);
  /** Gives a key event to the registry; true when a binding ran (or a sequence is waiting for its next press). */
  handle(e: KeyboardEvent, capturing?: boolean): boolean;
  /** Forgets a half-pressed sequence. */
  reset(): void;
  /** Listens to a document's key presses (bindings that asked for capture before the page's handlers, the others after, unless a handler already called preventDefault); the function returned stops. */
  install(target: (Document | Window | Element)): (() => void);
  /** Stops listening everywhere and forgets every binding. */
  dispose(): void;
  [member: string]: any;
}
/** A new key registry. */
export declare function createKeys(o?: Record<string, any>): Keys;
/** Starts drishti-keys in a page: the console's older global name for the grid's keys (window.Drishti.GridKeys). */
export declare function install(root: Window): void;

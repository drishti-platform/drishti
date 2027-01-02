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
/* drishti-modules 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface SetupStep {
  id: string;
  title: string;
  about: string;
  state: ('done' | 'current' | 'todo' | 'unavailable');
}
export interface ChecklistItem {
  id: string;
  text: string;
  done?: boolean;
  href?: string;
  run?: (() => void);
  unavailable?: boolean;
}
export interface TabSpec {
  id: string;
  label: string;
  count?: (number | string);
  panel: HTMLElement;
}
export interface DrawerSection {
  title: string;
  rows?: ([string, (string | Node)])[];
  node?: Node;
}
export interface CardsOptions {
  modules?: ModuleEntry[];
  selfService?: boolean;
  focus?: string;
  onToggle?: ((a0: ModuleEntry, a1: boolean) => Promise<(string | { text: string })>);
  onOpen?: ((a0: ModuleEntry) => void);
  switchNote?: string;
  adminHref?: string;
}
export interface ModuleEntry {
  id: string;
  title: string;
  about?: string;
  family?: string;
  landing?: string | null;
  active?: boolean;
  pinned?: boolean;
  requires?: string[];
}
export interface SwitcherOptions {
  current?: { title: string; kind?: string };
  lenses?: { id: string; title: string; href?: string; current?: boolean }[];
  modules?: ModuleEntry[];
  onPick?: ((a0: { kind: string; id: string; title: string; href: string | null }) => void);
  onMine?: (() => void);
  mineLabel?: string;
  note?: string;
}
/** The sentence every part of the module model shows where its server side is not built yet. */
export declare const NOT_AVAILABLE: string;
/** The family of an entry, lower case, or {@link OTHER_FAMILY}. */
export declare function familyOf(m: ModuleEntry): string;
/** Whether an entry answers a typed filter: every word of the text is found in its id, title, family or about (case ignored). An empty text matches everything. */
export declare function matchesText(m: ModuleEntry, text: string): boolean;
/** The entries grouped by family, the first families first, the others alphabetical, each group's entries by title. */
export declare function groupByFamily(entries: ModuleEntry[], filter?: string): { family: string; modules: ModuleEntry[] }[];
/** The text a person types to change a module for themselves (the word MODULE, the server runs it). */
export declare function moduleWord(id: string, on?: boolean): string;
/** Why a card's switch cannot be used, in a sentence, or null when it can. */
export declare function switchRefusal(m: ModuleEntry, selfService: boolean, note?: string): string | null;
/** The entries the dropdown lists: lenses first (flagged), then the person's active modules by family; each with the address to open. */
export declare function switcherSections(lenses: { id: string; title: string; href: string; current?: boolean }[], modules: ModuleEntry[], filter?: string): ({ heading: string; items: ({ kind: string; id: string; title: string; href: string | null; current: boolean; pinned: boolean })[] })[];
/** The module switcher: a trigger button and a menu with a filter field, the lenses and the person's active modules by family, and My modules. */
export declare class ModuleSwitcher {
  constructor(doc: Document, o?: SwitcherOptions);
  /** Replaces what the switcher shows. */
  setData(o: SwitcherOptions): void;
  /** Draws the list for the current filter. */
  draw(): void;
  /** Makes one option the active one. */
  activate(i: number): void;
  /** Opens the list with the filter focused. */
  open(): void;
  /** Closes the list. */
  close(back?: boolean): void;
  /** Opens it when closed, closes it when open. */
  toggle(): void;
  /** Takes the switcher off the page's listeners. */
  destroy(): void;
  [member: string]: any;
}
/** Binds Ctrl+K (Cmd+K on a Mac) on a document to open a switcher with its filter focused. Returns the function that takes the key off. */
export declare function bindSwitcherKey(doc: Document, sw: ModuleSwitcher): (() => void);
/** My modules: the cards, a filter, a status line and the switch on each card. */
export declare class ModuleCards {
  constructor(doc: Document, o?: CardsOptions);
  /** Replaces the modules shown. */
  setModules(modules: ModuleEntry[], o?: { selfService: boolean }): void;
  /** Says a sentence in the status line. */
  say(text: string, bad?: boolean): void;
  /** Draws the cards for the modules and the filter. */
  draw(): void;
  /** Switches one module through the host and says what came back. */
  toggle(m: ModuleEntry, on: boolean, sw: HTMLElement, thenOpen?: boolean): Promise<void>;
  [member: string]: any;
}
/** A tab strip over panels (the ARIA tab pattern: Left, Right, Home, End move, the panel of the selected tab is shown). */
export declare class ModuleTabs {
  constructor(doc: Document, o: { tabs: TabSpec[]; active?: string; onChange?: ((a0: string) => void); label?: string });
  /** Selects a tab. */
  select(id: string, quiet?: boolean): void;
  [member: string]: any;
}
/** The per-module drawer: a side panel (not modal) with sections, a switch action with a required reason, and a close button. */
export declare class ModuleDrawer {
  constructor(doc: Document, o?: { onClose?: (() => void); onSwitch?: ((a0: string, a1: boolean, a2: string) => Promise<(string | undefined)>) });
  /** Shows a module. */
  show(m: { id: string; title: string; enabled: boolean; subtitle?: string; sections: DrawerSection[]; canSwitch?: boolean }): void;
  /** Says a sentence in the drawer. */
  say(text: string, bad?: boolean): void;
  /** Hides the drawer. */
  hide(): void;
  [member: string]: any;
}
/** The per-node summary strip: one chip per node (its name, a "this node" mark, its fingerprint, agree or differs) and the cluster's sentence. */
export declare function nodeStrip(doc: Document, o: { nodes: { id: string; self?: boolean; routable?: boolean; fingerprint?: string; agrees?: boolean }[]; summary?: string }): HTMLElement;
/** The state a part shows where the server cannot answer yet: one sentence, what it needs and the endpoint it will read, so an administrator knows what is missing and nothing is invented. */
export declare function unavailableState(doc: Document, o: { title: string; needs?: string; endpoint?: string; work?: string }): HTMLElement;
/** The four-step strip of the guided setup. */
export declare function guidedSetup(doc: Document, o: { steps: SetupStep[]; onStep?: ((a0: string) => void) }): HTMLElement;
/** The checklist card of the empty Home: a title, how far, and the items in order (done ones struck, the first open one marked next). */
export declare function firstRunChecklist(doc: Document, o: { title: string; intro?: string; items: ChecklistItem[] }): HTMLElement;
/** The empty state of the Shell: a name, one headline and what to do, with the actions as links. */
export declare function emptyShell(doc: Document, o: { title: string; body: string; actions?: { label: string; href: string; primary?: boolean }[] }): HTMLElement;
/** Starts drishti-modules in a page: the parts under window.Drishti.Modules. */
export declare function install(root: Window): void;

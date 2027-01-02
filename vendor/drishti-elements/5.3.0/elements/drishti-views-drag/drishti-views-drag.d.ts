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
/* drishti-views-drag 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** How the layer finds the items of a panel and the places in it. */
export interface DragAdapter {
  items?: string;
  keyOf?: ((a0: Element) => string);
  labelOf?: ((a0: Element) => string);
  slots?: string;
  roving?: boolean;
}
/** The view events of the drag layer, raised as `elements-view:<name>` (the names the 1.13 painter expects). */
export declare const DRAG_EVENTS: readonly string[];
/** A drag type (LEVEL-1.13 2.21.9). */
export declare const DRAG_TYPE: any;
/** What a panel offers to the drag layer, or null when it offers nothing: {panel, kind, title, move: 'board'|'tree'|null, reorder, drag, accepts}. A board offers its move only when its `on.move` list is written (a board of an older view stays as it was); `reorder` is `reorder: true` on a table, grid or ladder; a tree's move is `reparent: true`; `drag` the type it offers; `accepts` the types its `drop` takes (1 to 8). */
export declare function dragFacts(panel: Record<string, any>): { panel: string; kind: string; title: string; move: string | null; reorder: boolean; drag: string | null; accepts: string[] } | null;
/** Whether the items of a panel can be picked up (a move, a reorder or a drag). */
export declare function lifts(facts: Record<string, any> | null): boolean;
/** Where a reorder lands: the key it goes before, '' for the end, or null when it would stay where it is. */
export declare function reorderBefore(keys: string[], key: string, over: string | null, after: boolean): string | null;
/** Whether a target takes a thing of a type, with the words the target shows while it is held over it. */
export declare function takes(type: string | null, accepts: string[], say: ((a0: string, a1: Record<string, any>) => string)): { ok: boolean; words: string };
/** The detail of a view event, in the shape the 1.13 painter reads: move {panel, key, to, lane?, before?} on a board, move {panel, key, parent, before?} on a tree, reorder {panel, key, before?}, drop {panel (the target), type, key, at?}, move-to {panel, key}. An empty optional field is left out. */
export declare function eventDetail(name: string, g: Record<string, any>): Record<string, any>;
/** Whether a key opens "Move to…" on an item: M, Shift+F10 or the menu key (with no other modifier). */
export declare function opensMenu(e: { key: string; shiftKey?: boolean; ctrlKey?: boolean; altKey?: boolean; metaKey?: boolean }): boolean;
/** The drag layer of one painted view. */
export declare class DragLayer {
  constructor(root: Element, options: { emit: ((a0: string, a1: Record<string, any>) => boolean); longPressMs?: number; threshold?: number; edge?: number });
  /** Registers a panel (or registers it again after its facts changed) and marks its items. */
  panel(id: string, el: Element, facts: Record<string, any>, adapter?: DragAdapter): void;
  /** Forgets a panel (it left the view). */
  forget(id: string): void;
  /** Marks a panel's items again after its painter drew them: the hint, the focus order, and every move not yet settled (a pending move is dimmed wherever the host drew the row; a refused one carries its words). */
  refresh(id: string): void;
  /** Takes away a refusal's words (its Dismiss does this). */
  dismiss(panel: string, key: string): void;
  /** Raises a gesture as the host would get it from a drag (a host or a test that drives the layer without a pointer, or "Move to…" when the host wants the same pending look): move {key, to, lane?, before?} or {key, parent, before?}, reorder {key, before?}, drop {panel, type, key, at?}. */
  gesture(panel: string, name: string, gesture: Record<string, any>): boolean;
  /** The host's answer to a move or a reorder. Without a refusal the item stays at its target until the host draws its data (refresh); with one it goes back where it was and carries the server's words and Dismiss. A drop is answered by its item's panel or by the target panel the drop named; a refused drop's copy leaves the target and the item, which never left, carries the words. */
  answer(panel: string, key: string, result?: { refused?: (string | boolean); words?: string }): void;
  /** Takes the layer out of the view. */
  destroy(): void;
  [member: string]: any;
}
/** The way the layer reads a board drawn by drishti-views-board. */
export declare const BOARD_ADAPTER: any;
/** The panels of a ViewModel that offer something to the drag layer, nested groups and sections included: [{facts, panel}]. */
export declare function dragPanels(vm: Record<string, any>): { facts: Record<string, any>; panel: Record<string, any> }[];
/** The actions of a ViewModel that send a selection: [{panel, id, each, max}] (panel: the panel the action is on; each: the panel whose selected rows it sends; max: the input's max, at most 500). */
export declare function eachActions(vm: Record<string, any>): { panel: string; id: string; each: string; max: number }[];
/** Why an action that sends a selection cannot run now, in words, or '' when it can. */
export declare function eachWhy(n: number, max: number): string;
/** Binds the drag layer and the selection gate to a view handle: {root, vm, frames: Map<id, {element}>, emit(name, detail), selected(id), on(name, fn)}. Answers null when no panel offers a drag and no action sends a selection, else {layer, update(vm), answer(panel, key, result), gate(), destroy()}. */
export declare function viewDrag(view: { root: Element; vm: Record<string, any>; frames: Map<string, { element: Element }>; emit: ((a0: string, a1: Record<string, any>) => boolean); selected: ((a0: string) => any[]); on: ((a0: string, a1: (...args: any[]) => any) => (...args: any[]) => any) }): { layer: DragLayer; update: ((a0: Record<string, any>) => void); answer: ((a0: string, a1: string, a2: Record<string, any>) => void); gate: (() => void); destroy: (() => void) } | null;
/** Binds the drag layer to a <drishti-tree> element that offers re-parenting (its `reparent` option, level 1.13 2.21.9): a node row dragged onto another raises drishti:move {panel, key, parent} on the element (parent '' for the top), and the keyboard way drishti:move-to {panel, key}; the row stays dimmed at its target until the page calls answer(key, result). Rows carry data-dv-key (the element sets it). */
export declare function treeDrag(el: Element): { layer: DragLayer; answer: ((a0: string, a1: Record<string, any>) => void); destroy: (() => void) };
/** The part's name. */
export declare const DRAG_PART: string;

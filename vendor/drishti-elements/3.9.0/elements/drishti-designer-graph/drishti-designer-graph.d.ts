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
/* drishti-designer-graph 3.9.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A kind of node. */
export interface NodeKind {
  label: string;
  ports: ({ id: string; dir: ('in' | 'out'); type: string; label: string })[];
  w?: number;
}
/** The width the canvas draws a node with (pixels). */
export declare const NODE_W: number;
/** The height of a node's head (pixels). */
export declare const NODE_HEAD: number;
/** The height of one port row (pixels). */
export declare const PORT_ROW: number;
/** The space under a node's last port row (pixels). */
export declare const NODE_FOOT: number;
/** The step of keyboard moves and the first place of an arranged graph (pixels). */
export declare const GRID_PX: number;
/** The size of a node of a kind. */
export declare function nodeSize(node: Record<string, any>, kinds: Record<string, NodeKind>): { w: number; h: number };
/** Where a port of a node is (the middle of its edge: left for an in port, right for an out port). */
export declare function portPoint(node: Record<string, any>, portId: string, kinds: Record<string, NodeKind>): { x: number; y: number; dir: string } | null;
/** An end of an edge, "node.port", as its two parts (the port is after the last dot). */
export declare function splitEnd(end: string): { node: string; port: string };
/** Operations applied to the text of a YAML document with the patch primitives of drishti-designer (pass the module: `import * as K`), so the text keeps its comments, its key order and every key the designer does not know. Stops at the first operation the text refuses. */
export declare function applyOps(text: string, ops: Record<string, any>[], write: { setKey: ((...args: any[]) => any); removeKey: ((...args: any[]) => any); insertItem: ((...args: any[]) => any); removeItem: ((...args: any[]) => any); moveItem: ((...args: any[]) => any) }): { text: string } | { error: string; op: Record<string, any> };
/** The document. Events: change {how}, ops {ops, how: 'run'|'undo'|'redo', label}, markers {count}. */
export declare class GraphDoc {
  constructor(o: { kinds: Record<string, NodeKind>; stack: import('../drishti-designer/drishti-designer').CommandStack; rule: ((a0: Record<string, any>, a1: Record<string, any>) => string | null); nodes: Record<string, any>[]; edges: Record<string, any>[]; itemPath: Record<string, any> });
  /** Listens to one of its events; answers the function that stops listening. */
  on(name: string, fn: ((a0: Record<string, any>) => void)): (() => void);
  /** Replaces the document (a new file, text edited in the YAML pane): no step, no operation; the stack forgets nothing (the host clears it). */
  load(d: { nodes: Record<string, any>[]; edges: Record<string, any>[] }): void;
  /** The document as plain values (what the YAML holds). */
  toDocument(): { nodes: Record<string, any>[]; edges: Record<string, any>[] };
  /** The node with an id. */
  node(id: string): Record<string, any> | null;
  /** The edge with an id. */
  edge(id: string): Record<string, any> | null;
  /** Whether a node or an edge has the id. */
  has(id: string): boolean;
  /** What an id names. */
  typeOf(id: string): string | null;
  /** The port of an end of an edge, or null. */
  portOf(end: string): { node: Record<string, any>; port: Record<string, any>; kind: NodeKind } | null;
  /** The box of a node. */
  box(id: string): { x: number; y: number; w: number; h: number } | null;
  /** Whether an out port may be joined to an in port, and if not, why (in words). */
  refuse(from: string, to: string, ignoreEdge?: string): string | null;
  /** The ports of a node that can take a connection from a given port (or give one to it), for the keyboard's "choose a port". */
  candidates(end: string, nodeId: string): { end: string; port: Record<string, any> }[];
  /** Adds a node of a kind. */
  addNode(kind: string, at: { x: number; y: number }, extra?: Record<string, any>): string | null;
  /** Takes nodes (and the edges on them) out, or edges. */
  remove(ids: string[]): number;
  /** Moves nodes by an offset (a drag's many moves, or the arrows pressed in a row, are one step: they merge). */
  move(ids: string[], dx: number, dy: number, o?: { merge: boolean }): boolean;
  /** Puts nodes at places (auto layout, align). */
  place(places: Record<string, { x: number; y: number }>, label: string): boolean;
  /** Joins an out port to an in port. */
  connect(from: string, to: string): { ok: boolean; id: string | null; why: string | null };
  /** Moves one end of an edge to another port. */
  reconnect(edgeId: string, end: ('from' | 'to'), target: string): { ok: boolean; why: string | null };
  /** Renames a node. */
  rename(id: string, label: string): boolean;
  /** Lines nodes up on an edge of their box (left, right, top, bottom, center, middle); the layout rules of the grid canvas do the sum. */
  align(ids: string[], edge: string): boolean;
  /** Arranges every node with a layout of drishti-graph (layered left to right by default), as one step. */
  autoLayout(name?: ('layered' | 'radial' | 'circular' | 'force' | 'grouped'), o?: { direction: ('LR' | 'TB'); only: string[] }): boolean;
  /** The host's lint: markers by node or edge id. Replaces the markers; the canvas draws and announces them. */
  setMarkers(byId: Record<string, { level: ('error' | 'warning'); text: string } | { level: string; text: string }[]>): { errors: number; warnings: number };
  /** The counts of the markers now. */
  markerCounts(): { errors: number; warnings: number };
  /** The nodes as the outline takes them: each node with its outgoing connections as children (a connection's id is the edge's). */
  outline(): { id: string; label: string; detail: string; children: Record<string, any>[] }[];
  [member: string]: any;
}
/** The keys of the graph canvas (the designer's scheme with the graph's own on top; a binding set to null is removed). */
export declare const GRAPH_KEYS: any;
/** The canvas. Events: select {ids}, open {id}, status {text}, rendered. */
export declare class GraphCanvas {
  constructor(el: HTMLElement, o: { doc: GraphDoc; selection: import('../drishti-designer/drishti-designer').Selection; hub: import('../drishti-designer/drishti-designer').DragHub; label: string; readOnly: boolean; toolbar: boolean; minimap: boolean });
  /** Listens to one of its events; answers the function that stops listening. */
  on(name: string, fn: ((a0: Record<string, any>) => void)): (() => void);
  /** A node as the canvas draws it now (a drag's preview in place of its place). */
  at(n: Record<string, any>): Record<string, any>;
  /** Draws the document again: nodes made, placed and labelled, edges drawn, markers shown, the minimap. */
  render(): void;
  /** The words a screen reader says on a node: its label and kind, whether it is selected, its connections and its markers. */
  describe(n: Record<string, any>): string;
  /** Says something: on the line under the toolbar and to a screen reader. */
  say(text: string): void;
  /** Adds a node of a kind at a place and selects it (a palette drop, or the palette's Enter). */
  addAt(kind: string, at?: { x: number; y: number }): string | null;
  /** Does a key's action (also the toolbar's). */
  run(a: { type: string }, e?: Event): boolean;
  /** Draws the end handles of the selected connection so a pointer can drag them to another port. */
  drawHandles(): void;
  /** Removes the listeners and the canvas's elements. */
  destroy(): void;
  [member: string]: any;
}

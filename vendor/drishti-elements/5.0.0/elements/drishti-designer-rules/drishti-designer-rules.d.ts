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
/* drishti-designer-rules 5.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface RulesOptions {
  control?: ('rules' | 'conditional');
  value?: any[];
  measures?: string[];
  fields?: string[];
  modelMeasures?: string[];
  label?: string;
  hint?: string;
  readOnly?: boolean;
  bad?: string;
  good?: string;
  stateKey?: string;
  onChange?: ((a0: any[]) => void);
  document?: Document;
}
/** The rules editor of a Format pane: the cards of the rules of one key, drawn into a host, writing the whole list through onChange. */
export declare class RulesEditor {
  constructor(host: HTMLElement, o?: RulesOptions);
  /** The list the editor holds now (a copy, each rule tidied). */
  getValue(): Record<string, any>[];
  /** Shows another list (the document changed: an undo, another panel); nothing is emitted. */
  setValue(v: any[]): void;
  /** Puts the focus on the first control. */
  focus(): void;
  /** Takes the editor out of its host. */
  destroy(): void;
  /** Adds a rule of the chosen kind at the end and puts the focus on its first field. */
  add(): void;
  /** Removes rule i; the focus goes to the same place, or to the add control. */
  remove(i: number): void;
  /** Moves rule i one place (-1 up, 1 down); the focus stays on the same rule's button. */
  shift(i: number, by: number): void;
  [member: string]: any;
}
/** The comparisons of a rule, in the order the format schema lists them (`between` takes a second number, `to`). */
export declare const OPS: ReadonlyArray<string>;
/** The words of each comparison, in the order of OPS. */
export declare const OP_WORDS: ReadonlyArray<string>;
/** The kinds of rule the `rules` key holds. */
export declare const KINDS: ReadonlyArray<string>;
/** The words of each kind, in the order of KINDS. */
export declare const KIND_WORDS: ReadonlyArray<string>;
/** The icon sets a rule of kind icons may name. */
export declare const ICON_SETS: ReadonlyArray<string>;
/** The glyphs of an icon set, low, middle, high (what a preview shows; the viewer draws its own). */
export declare const ICON_GLYPHS: Readonly<Record<string, string[]>>;
/** The words of a rule kind. */
export declare function kindWord(kind: string): string;
/** The text colour that reads on a fill: dark on a light fill, white on a dark one (WCAG relative luminance; the one with the higher contrast ratio). */
export declare function contrastInk(fill: string): string;
/** A new rule of a kind, as the old designer made it: a colour scale from red to green, icons with thresholds 0 and 1,000,000, a colour per value with none yet, a rule "less than 0" in red. `env` names what may be coloured: {measures, fields, bad, good}. */
export declare function defaultRule(kind: string, env?: { measures?: string[]; fields?: string[]; bad?: string; good?: string }): Record<string, any>;
/** A new row of the short form. */
export declare function defaultRow(env?: { measures?: string[]; bad?: string }): Record<string, any>;
/** A rule changed to another kind: the new kind's defaults, keeping what it colours when the new kind can colour it (a colour per value colours a field, the others a measure). */
export declare function changeKind(rule: Record<string, any>, kind: string, env?: Record<string, any>): Record<string, any>;
/** A rule without the keys that say nothing (undefined or an empty text), so the YAML carries only what the rule says. */
export declare function tidy(rule: Record<string, any>): Record<string, any>;
/** A list of rules, each tidied; the same list when it is not a list (a text the document holds in another form is left as it is). */
export declare function tidyAll(list: any): any;
/** What is wrong with a rule, in words, or ''. */
export declare function ruleProblem(r: any): string;
/** What is wrong with one row of the short form, in words, or ''. */
export declare function rowProblem(r: any): string;
/** What is wrong with the whole list (the first problem, with its rule's number), or ''. */
export declare function listProblem(list: any[]): string;
/** A rule in a few words, for the card's heading and a screen reader ("MTM: colour scale", "Notional: icons, arrows", "MTM < 0"). */
export declare function describe(r: any): string;
/** The list moved: the rule at `from` placed at `to` (a new list; the same one when either is out of range). */
export declare function move(list: any[], from: number, to: number): any[];
/** Draws the editor into a host. */
export declare function mountRules(host: HTMLElement, o: RulesOptions): RulesEditor;

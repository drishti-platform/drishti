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
/* drishti-grid-formula 4.2.1: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** Parses a formula to a tree (a plain object). */
export declare function parse(text: string): Record<string, any>;
/** Evaluates a parsed formula. */
export declare function evaluate(tree: Record<string, any>, ctx: { get: ((a0: string) => any); getAt: ((a0: string, a1: string) => any); column: ((a0: string) => any[]) }): any;
/** Compiles a formula once: a function of a context, returning the value or the error code as text (#DIV/0!), never throwing. */
export declare function compile(formula: string): { run: ((a0: Record<string, any>) => any); error: string | null };
/** An error value of a formula (a thrown one is caught where the formula is evaluated). */
export declare class FormulaError {
  constructor(code: string, why?: string);
  [member: string]: any;
}
/** Makes a grid model's formulas work: sets the value getter of each calculated column, and of every column when cellFormulas is on. Safe to call again (a column set again, a formula changed). */
export declare function attach(model: Record<string, any>, o?: { cellFormulas: boolean }): { formulaOf: ((a0: Record<string, any>, a1: string) => string | null); errors: (() => number) };

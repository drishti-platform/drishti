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
/* drishti-grid-formula: calculated columns and cell formulas of a grid (a lazy part a grid loads when a column has a formula or cellFormulas is on). The
   language (parse, evaluate, compile) is pure and testable alone; attach(model) wires it to a grid model. Arithmetic on supplied values only. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { attach } from './drishti_formula-grid.js';
import { parse, evaluate, compile, FormulaError } from './drishti_formula.js';

export { parse, evaluate, compile, FormulaError } from './drishti_formula.js';
export { attach } from './drishti_formula-grid.js';

provide('grid.formula', 'formula', Object.freeze({ attach: attach, compile: compile, parse: parse, evaluate: evaluate }));

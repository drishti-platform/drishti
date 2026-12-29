<!--
  Drishti Elements

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY.

  This file is the proprietary property of Ashutosh Sinha.
  Copying, use, modification or distribution of this file, via any medium,
  is not permitted except with the express prior written permission of the
  copyright holder.

  See the LICENSE file in the root of this repository.
-->

# drishti-grid-formula

The grid's formulas: calculated columns and cell formulas, spreadsheet-style arithmetic over the values the grid was supplied (a parser and evaluator with no eval; no pricing), errors as values (#DIV/0!, #NAME?, #CYCLE!); a lazy part loaded when a column has a formula or cellFormulas is on

Bundle `elements/drishti-grid-formula/drishti_grid_formula.js`, global `Drishti.elements.grid_formula`, declarations `elements/drishti-grid-formula/drishti-grid-formula.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 15,803 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-grid-model`](drishti-grid-model.md) |
| Provides | `grid.formula`: `formula` |

## drishti_formula.js

### `parse(text)`

Parses a formula to a tree (a plain object).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | with or without the leading "=" |

Returns `Object`.

### `evaluate(tree, ctx)`

Evaluates a parsed formula.

| Parameter | Type | Meaning |
|---|---|---|
| `tree` | `Object` | parse()'s result |
| `ctx` | `{get: function(string): *, getAt: function(string, string): *, column: function(string): Array}` | get: a column's value in the row being evaluated (throws FormulaError #NAME? for a name that is no column); getAt: a column's value in the row with an id (#REF!); column: a column's values over the rows that pass the filters |

Returns `*`: a number, text or boolean; throws FormulaError.

### `compile(formula)`

Compiles a formula once: a function of a context, returning the value or the error code as text (#DIV/0!), never throwing.

| Parameter | Type | Meaning |
|---|---|---|
| `formula` | `string` |  |

Returns `{run: function(Object): *, error: ?string}`: error is set when the text does not parse (run then answers #ERR!).

### class `FormulaError`

An error value of a formula (a thrown one is caught where the formula is evaluated).

#### `new FormulaError(code, why)`

| Parameter | Type | Meaning |
|---|---|---|
| `code` | `string` | #DIV/0!, #NAME?, #VALUE!, #CYCLE!, #REF!, #ERR! |
| `[why]` | `string` | the reason in words |

## drishti_formula-grid.js

### `attach(model, o)`

Makes a grid model's formulas work: sets the value getter of each calculated column, and of every column when cellFormulas is on. Safe to call again (a column set again, a formula changed).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object` | the GridModel |
| `[o]` | `{cellFormulas: boolean}` |  |

Returns `{formulaOf: function(Object, string): ?string, errors: function(): number}`.

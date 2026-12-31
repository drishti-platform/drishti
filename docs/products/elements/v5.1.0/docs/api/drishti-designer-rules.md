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

# drishti-designer-rules

The rules editor of a designer's Format pane: the conditional formatting a format schema holds under x-control rules and conditional, as a card per rule (a rule on a measure, a colour scale, icons, a colour per value) with Add a rule, move, remove, a preview and the words of what is wrong, and the 2.1 short form as rows; the value in and out is the JSON the key already holds (loaded only by a Format pane that draws such a key)

Bundle `elements/drishti-designer-rules/drishti_designer_rules.js`, global `Drishti.elements.designer_rules`, declarations `elements/drishti-designer-rules/drishti-designer-rules.d.ts`; layer 1, stability [preview](../POLICY.md#stability-tiers), since 4.0.0, bundle 33,588 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |
| Provides | `designer.control`: `rules` |

## drishti_rules-editor.js

### class `RulesEditor`

The rules editor of a Format pane: the cards of the rules of one key, drawn into a host, writing the whole list through onChange.

#### `new RulesEditor(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[o]` | `RulesOptions` |  |

#### `RulesEditor.getValue()`

The list the editor holds now (a copy, each rule tidied).

Returns `Array&lt;Object&gt;`.

#### `RulesEditor.setValue(v)`

Shows another list (the document changed: an undo, another panel); nothing is emitted.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Array` |  |

Returns `void`.

#### `RulesEditor.focus()`

Puts the focus on the first control.

Returns `void`.

#### `RulesEditor.destroy()`

Takes the editor out of its host.

Returns `void`.

#### `RulesEditor.add()`

Adds a rule of the chosen kind at the end and puts the focus on its first field.

Returns `void`.

#### `RulesEditor.remove(i)`

Removes rule i; the focus goes to the same place, or to the add control.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `void`.

#### `RulesEditor.shift(i, by)`

Moves rule i one place (-1 up, 1 down); the focus stays on the same rule's button.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |
| `by` | `number` |  |

Returns `void`.

## drishti_rules-model.js

### `OPS` : `ReadonlyArray&lt;string&gt;`

The comparisons of a rule, in the order the format schema lists them (`between` takes a second number, `to`).

### `OP_WORDS` : `ReadonlyArray&lt;string&gt;`

The words of each comparison, in the order of OPS.

### `KINDS` : `ReadonlyArray&lt;string&gt;`

The kinds of rule the `rules` key holds.

### `KIND_WORDS` : `ReadonlyArray&lt;string&gt;`

The words of each kind, in the order of KINDS.

### `ICON_SETS` : `ReadonlyArray&lt;string&gt;`

The icon sets a rule of kind icons may name.

### `ICON_GLYPHS` : `Readonly&lt;Object&lt;string, string[]&gt;&gt;`

The glyphs of an icon set, low, middle, high (what a preview shows; the viewer draws its own).

### `kindWord(kind)`

The words of a rule kind.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |

Returns `string`.

### `contrastInk(fill)`

The text colour that reads on a fill: dark on a light fill, white on a dark one (WCAG relative luminance; the one with the higher contrast ratio).

| Parameter | Type | Meaning |
|---|---|---|
| `fill` | `string` | a #RRGGBB colour |

Returns `string`: '#0d0d0d' or '#ffffff' ('' when the fill is not a #RRGGBB colour).

### `defaultRule(kind, env)`

A new rule of a kind, as the old designer made it: a colour scale from red to green, icons with thresholds 0 and 1,000,000, a colour per value with none yet, a rule "less than 0" in red. `env` names what may be coloured: {measures, fields, bad, good}.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `[env]` | `{measures?: string[], fields?: string[], bad?: string, good?: string}` |  |

Returns `Object`.

### `defaultRow(env)`

A new row of the short form.

| Parameter | Type | Meaning |
|---|---|---|
| `[env]` | `{measures?: string[], bad?: string}` |  |

Returns `Object`.

### `changeKind(rule, kind, env)`

A rule changed to another kind: the new kind's defaults, keeping what it colours when the new kind can colour it (a colour per value colours a field, the others a measure).

| Parameter | Type | Meaning |
|---|---|---|
| `rule` | `Object` |  |
| `kind` | `string` |  |
| `[env]` | `Object` |  |

Returns `Object`.

### `tidy(rule)`

A rule without the keys that say nothing (undefined or an empty text), so the YAML carries only what the rule says.

| Parameter | Type | Meaning |
|---|---|---|
| `rule` | `Object` |  |

Returns `Object`.

### `tidyAll(list)`

A list of rules, each tidied; the same list when it is not a list (a text the document holds in another form is left as it is).

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `*` |  |

Returns `*`.

### `ruleProblem(r)`

What is wrong with a rule, in words, or ''.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `*` | a rule |

Returns `string`.

### `rowProblem(r)`

What is wrong with one row of the short form, in words, or ''.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `*` | a row |

Returns `string`.

### `listProblem(list)`

What is wrong with the whole list (the first problem, with its rule's number), or ''.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array` |  |

Returns `string`.

### `describe(r)`

A rule in a few words, for the card's heading and a screen reader ("MTM: colour scale", "Notional: icons, arrows", "MTM &lt; 0").

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `*` | a rule or a row of the short form |

Returns `string`.

### `move(list, from, to)`

The list moved: the rule at `from` placed at `to` (a new list; the same one when either is out of range).

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array` |  |
| `from` | `number` |  |
| `to` | `number` |  |

Returns `Array`.

## drishti_index.js

### `mountRules(host, o)`

Draws the editor into a host.

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `import('./drishti_rules-editor.js').RulesOptions` |  |

Returns `RulesEditor`.

## Types of drishti-designer-rules

### `RulesOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[control]` | `('rules'\|'conditional')` | the key's x-control: rules (default) or conditional, the short form |
| `[value]` | `Array` | the list the key holds |
| `[measures]` | `string[]` | what a rule may colour (the visual's measures); none: a name is typed |
| `[fields]` | `string[]` | what a colour per value may colour (the visual's fields) |
| `[modelMeasures]` | `string[]` | the measures a rule may be judged on ("when this measure"); default: measures |
| `[label]` | `string` | the heading |
| `[hint]` | `string` | a line under the heading |
| `[readOnly]` | `boolean` | show the rules and refuse edits |
| `[bad]` | `string` | the colour a new rule starts with for bad |
| `[good]` | `string` | the colour a new colour scale ends with |
| `[stateKey]` | `string` | names the editor for the host that draws the pane again after a change: the card that was open stays open |
| `[onChange]` | `function(Array): void` | called with the whole list after each change (an empty list when the last rule goes) |
| `[document]` | `Document` | the page the editor is built in (default the window's) |

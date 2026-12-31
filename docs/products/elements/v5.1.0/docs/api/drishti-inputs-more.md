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

# drishti-inputs-more

More controls: a number input with a stepper, a slider of one value or a range, a masked text input, a tags input (the four form-associated), an accordion and a wizard

Bundle `elements/drishti-inputs-more/drishti_inputs_more.js`, global `Drishti.elements.inputs_more`, declarations `elements/drishti-inputs-more/drishti-inputs-more.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 5.0.0, bundle 58,131 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-inputs-core`](drishti-inputs-core.md) |
| Custom elements | `<drishti-accordion>`, `<drishti-masked>`, `<drishti-number>`, `<drishti-slider>`, `<drishti-tags>`, `<drishti-wizard>` |

## drishti_more-model.js

### `decimalsOf(n)`

How many decimals a number is written with (0.25 has 2, 1e-7 has 7, 10 has 0).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `number`.

### `fitNumber(v, o)`

A number within its bounds and on its step (counted from min, or from 0 with no min), rounded to the step's decimals.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `[o]` | `{min?: number, max?: number, step?: number}` | a step of 0 or none keeps any value |

Returns `number`.

### `stepNumber(v, count, o)`

A number moved by a count of steps, then kept within its bounds and on its step.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `?number` | the value now (null: start from min, or 0) |
| `count` | `number` | steps to move (negative: down) |
| `[o]` | `{min?: number, max?: number, step?: number}` |  |

Returns `number`.

### `ratioOf(v, min, max)`

A value's place on a track from 0 to 1 (a value outside the bounds is at an end).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `min` | `number` |  |
| `max` | `number` |  |

Returns `number`.

### `valueAt(ratio, o)`

The value at a place on a track from 0 to 1, on its step.

| Parameter | Type | Meaning |
|---|---|---|
| `ratio` | `number` |  |
| `o` | `{min: number, max: number, step?: number}` |  |

Returns `number`.

### `MASK_SLOTS` : `Object&lt;string, RegExp&gt;`

The characters a mask accepts: 9 a digit, A a letter, * a letter or a digit; \ makes the next character a fixed mark.

### `parseMask(mask)`

A mask read once: each place a slot (with its test) or a fixed mark.

| Parameter | Type | Meaning |
|---|---|---|
| `mask` | `string` | for example "9999-99-99", "AA-999999", "(999) 999-9999" |

Returns `Array&lt;{slot: boolean, test?: RegExp, ch: string}&gt;`.

### `applyMask(mask, typed, o)`

Lays a mask over typed text: the characters that fit the slots are kept in order (fixed marks typed by the person are skipped, others that fit no slot are dropped), the fixed marks are put back up to the last character kept.

| Parameter | Type | Meaning |
|---|---|---|
| `mask` | `string` |  |
| `typed` | `string` | what the field holds or what was pasted |
| `[o]` | `{upper?: boolean}` | upper: letters kept in capitals |

Returns `{text: string, raw: string, complete: boolean, slots: number}`: text: as shown; raw: the characters only; slots: how many the mask has.

### `caretAfter(mask, count)`

Where the caret goes in the masked text so that it stands after the same count of kept characters as before.

| Parameter | Type | Meaning |
|---|---|---|
| `mask` | `string` |  |
| `count` | `number` | kept characters before the caret |

Returns `number`: the caret's place in the shown text.

### `keptBefore(mask, text, at)`

How many of a text's characters before a place are kept by the mask (what the caret stands after).

| Parameter | Type | Meaning |
|---|---|---|
| `mask` | `string` |  |
| `text` | `string` | the shown text |
| `at` | `number` | the caret's place in it |

Returns `number`.

### `maskPlaceholder(mask, blank)`

The text a mask shows before anything is typed: each slot as a place-holder character.

| Parameter | Type | Meaning |
|---|---|---|
| `mask` | `string` |  |
| `[blank='_']` | `string` |  |

Returns `string`.

### `splitTags(text, separators)`

Tags read from typed or pasted text: split at commas, semicolons and new lines (or the given separators), trimmed, empty ones dropped.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[separators]` | `string[]` | default [',', ';', '\n'] |

Returns `string[]`.

### `addTags(list, adding, o)`

Tags added to a list by the rules: a duplicate (in any case) is refused, past max is refused, a tag a check refuses is refused.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `string[]` | the tags now |
| `adding` | `string[]` |  |
| `[o]` | `{max?: number, unique?: boolean, check?: function(string): (string\|boolean\|null), caseSensitive?: boolean}` | check: a reason in words to refuse, or nothing to accept; unique defaults to true |

Returns `{tags: string[], added: string[], refused: Array&lt;{tag: string, why: string}&gt;}`: why: duplicate, max or the check's words.

### class `WizardModel`

The steps of a wizard and where a person may go: the steps before the current one and the next are open; with linear false, any step is (but Finish still asks every step that is not optional to be done).

#### `new WizardModel(steps, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `steps` | `Array&lt;{id: string, optional?: boolean, disabled?: boolean}&gt;` |  |
| `[o]` | `{linear?: boolean, value?: string}` | linear defaults to true |

#### `WizardModel.current()`

The current step's id.

Returns `?string`.

#### `WizardModel.indexOf(id)`

The index of a step, or -1.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `number`.

#### `WizardModel.canGo(id)`

Whether a person may go to a step now: not disabled, and (linear) at or before the current one, or after it with every step between done (the current step's own check is the caller's, before the move).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

#### `WizardModel.go(id)`

Goes to a step when allowed (the current step is marked done when the move is forward).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`: whether it moved.

#### `WizardModel.nextId()`

The id of the next step that is not disabled, or null on the last.

Returns `?string`.

#### `WizardModel.previousId()`

The id of the previous step that is not disabled, or null on the first.

Returns `?string`.

#### `WizardModel.isLast()`

Whether the current step is the last that is not disabled.

Returns `boolean`.

#### `WizardModel.missing(currentDone)`

The steps that must be done before Finish and are not (the current one counts as done when it is checked at Finish).

| Parameter | Type | Meaning |
|---|---|---|
| `[currentDone]` | `boolean` | the current step has just passed its check |

Returns `string[]`.

#### `WizardModel.states()`

Each step's state for drawing: current, done, open (may be gone to) or locked.

Returns `Array&lt;{id: string, state: ('current'\|'done'\|'open'\|'locked'), optional: boolean, disabled: boolean}&gt;`.

## drishti_number-input.js

### class `NumberInput`

A number input with a stepper. Events: change {value}, invalid {text, reason}.

#### `new NumberInput(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `NumberInputOptions` |  |

#### `NumberInput.step(count)`

Moves the value a count of steps (as Up, Down, Page Up and Page Down do), with a change event.

| Parameter | Type | Meaning |
|---|---|---|
| `count` | `number` | steps (negative: down) |

Returns `void`.

#### `NumberInput.getValue()`

The value, or null when the field is empty.

Returns `?number`.

#### `NumberInput.setValue(v)`

Sets the value (kept within the bounds and on the step), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `?(number\|string)` | a number, a text that reads as one, or null to empty the field |

Returns `void`.

#### `NumberInput.formValue()`

The value as a surrounding form submits it: the plain number, or null when empty.

Returns `?string`.

#### `NumberInput.validity()`

Why the value is not valid, for a surrounding form, or null when it is.

Returns `?{flags: Object&lt;string, boolean&gt;, message: string, anchor: HTMLElement}`.

#### `NumberInput.setDisabled(off)`

Turns the input off for use, or back on.

| Parameter | Type | Meaning |
|---|---|---|
| `off` | `boolean` |  |

Returns `void`.

#### `NumberInput.setReadOnly(on)`

Makes the input read-only (shown and focusable, not changed), or editable again.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `NumberInput.focus()`

Moves the focus to the field.

Returns `void`.

## drishti_slider.js

### class `Slider`

A slider of one value or of a range. Events: input {value} while it moves, change {value} when it rests (a key, or the pointer let go).

#### `new Slider(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `SliderOptions` |  |

#### `Slider.getValue()`

The value: a number, or [low, high] for a range.

Returns `(number\|number[])`.

#### `Slider.setValue(v)`

Sets the value (kept within the bounds and on the step; a range's ends put in order), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(number\|string\|Array&lt;(number\|string)&gt;)` |  |

Returns `void`.

#### `Slider.formValue()`

The value as a surrounding form submits it: the number, or "low,high" for a range.

Returns `string`.

#### `Slider.setDisabled(off)`

Turns the slider off for use, or back on.

| Parameter | Type | Meaning |
|---|---|---|
| `off` | `boolean` |  |

Returns `void`.

#### `Slider.setReadOnly(on)`

Makes the slider read-only (shown and focusable, not moved), or movable again.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `Slider.focus()`

Moves the focus to the (first) thumb.

Returns `void`.

## drishti_masked-input.js

### class `MaskedInput`

A text input with a mask. Events: input {value, raw, complete} as it is typed, change {value, raw, complete} when it is left, invalid {text, reason}.

#### `new MaskedInput(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `MaskedInputOptions` |  |

#### `MaskedInput.getValue()`

The value: the masked text, or the characters alone (valueAs 'raw'); empty when nothing is typed.

Returns `string`.

#### `MaskedInput.getRaw()`

The characters typed, without the fixed marks.

Returns `string`.

#### `MaskedInput.isComplete()`

Whether every slot of the mask is filled.

Returns `boolean`.

#### `MaskedInput.setValue(v)`

Sets the value (the characters alone or the masked text), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `?string` |  |

Returns `void`.

#### `MaskedInput.formValue()`

The value as a surrounding form submits it, or null when empty.

Returns `?string`.

#### `MaskedInput.validity()`

Why the value is not valid, for a surrounding form, or null when it is.

Returns `?{flags: Object&lt;string, boolean&gt;, message: string, anchor: HTMLElement}`.

#### `MaskedInput.setDisabled(off)`

Turns the field off for use, or back on.

| Parameter | Type | Meaning |
|---|---|---|
| `off` | `boolean` |  |

Returns `void`.

#### `MaskedInput.setReadOnly(on)`

Makes the field read-only, or editable again.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `MaskedInput.focus()`

Moves the focus to the field.

Returns `void`.

## drishti_tags-input.js

### class `TagsInput`

A tags input. Events: change {value, added, removed}, invalid {text, reason}.

#### `new TagsInput(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `TagsInputOptions` |  |

#### `TagsInput.add(text)`

Adds the tags in a text (split at the separators), by the rules; what is refused is said in words. With a change event when any was added.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string[]`: the tags added.

#### `TagsInput.remove(i, emit)`

Removes the tag at an index.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |
| `[emit]` | `boolean` | tell the page (a change event) |

Returns `void`.

#### `TagsInput.getValue()`

The tags.

Returns `string[]`.

#### `TagsInput.setValue(v)`

Sets the tags (duplicates dropped, the rules not asked), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(string[]\|string)` | a list, or a text split at the separators |

Returns `void`.

#### `TagsInput.formValue()`

The value as a surrounding form submits it: one entry per tag under the element's name, or null when there is none.

Returns `?FormData`.

#### `TagsInput.validity()`

Why the value is not valid, for a surrounding form, or null when it is.

Returns `?{flags: Object&lt;string, boolean&gt;, message: string, anchor: HTMLElement}`.

#### `TagsInput.setDisabled(off)`

Turns the input off for use, or back on.

| Parameter | Type | Meaning |
|---|---|---|
| `off` | `boolean` |  |

Returns `void`.

#### `TagsInput.setReadOnly(on)`

Makes the tags read-only (shown, none added or removed), or editable again.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `TagsInput.focus()`

Moves the focus to the text field.

Returns `void`.

## drishti_accordion.js

### class `Accordion`

An accordion. Events: change {value, id, open}.

#### `new Accordion(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `AccordionOptions` |  |

#### `Accordion.toggle(id, tell)`

Opens or closes a section (single: opening one closes the other).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[tell]` | `boolean` | a person's act: a change event |

Returns `void`.

#### `Accordion.setOpen(id, open, tell)`

Opens or closes a section.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `open` | `boolean` |  |
| `[tell]` | `boolean` | a change event |

Returns `void`.

#### `Accordion.getValue()`

The ids of the open sections, in their order.

Returns `string[]`.

#### `Accordion.setValue(v)`

Opens exactly these sections (single: the first of them), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(string[]\|string)` | ids, or one id |

Returns `void`.

#### `Accordion.panel(id)`

A section's panel element (for a page that fills it itself).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?HTMLElement`.

#### `Accordion.focus()`

Moves the focus to the first heading that is not disabled.

Returns `void`.

## drishti_wizard.js

### class `Wizard`

A wizard. Events: step {value, previous}, refused {value, reason}, finish {value}, cancel {value}.

#### `new Wizard(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `WizardOptions` |  |

#### `Wizard.next()`

Goes to the next step once the current step's check passes.

Returns `Promise&lt;boolean&gt;`: whether it moved.

#### `Wizard.back()`

Goes back a step (no check is asked).

Returns `boolean`: whether it moved.

#### `Wizard.goTo(id)`

Goes to a step: back to any step before, forward (linear) only past done steps, once the current step's check passes.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise&lt;boolean&gt;`: whether it moved.

#### `Wizard.finish()`

Finishes: the current step's check, then every step that is not optional must be done; the event finish.

Returns `Promise&lt;boolean&gt;`: whether it finished.

#### `Wizard.getValue()`

The current step's id.

Returns `?string`.

#### `Wizard.setValue(id)`

Goes to a step without its check and without an event (a page restoring where a person was): every step before it counts as done.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `Wizard.panel(id)`

A step's panel element (made if it was not), for a page that fills it itself.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?HTMLElement`.

#### `Wizard.focus()`

Moves the focus to the current step's heading.

Returns `void`.

## drishti_index.js

### `install(root)`

Starts drishti-inputs-more in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-inputs-more

### `AccordionSection` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` | the heading's words |
| `[content]` | `(string\|Node\|function(): (string\|Node))` | the panel's content; a function is called the first time the section opens |
| `[detail]` | `string` | words after the heading (a count, a state) |
| `[disabled=false]` | `boolean` |  |

### `AccordionOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `sections` | `AccordionSection[]` | the sections in the order they are drawn, each with an id, a heading and its content |
| `[value]` | `string[]` | the ids of the sections open at the start |
| `[single=false]` | `boolean` | one section open at a time |
| `[collapsible=true]` | `boolean` | with single: the open section may be closed, leaving none open |
| `[level=3]` | `number` | the heading level (2 to 6) the sections take in the page's outline |
| `[label]` | `string` | what the sections are, for a screen reader (the group's name) |

### `MaskedInputOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `mask` | `string` | the shape: 9 a digit, A a letter, * a letter or a digit, any other character fixed ("AA-999999", "(999) 999-9999") |
| `[label]` | `string` | what the field holds, for a screen reader ("Account") |
| `[value]` | `string` | the starting value (the characters alone, or the masked text) |
| `[valueAs='text']` | `('text'\|'raw')` | what getValue and a surrounding form give: the masked text, or the characters alone |
| `[upper=false]` | `boolean` | letters kept in capitals |
| `[placeholder]` | `string` | default: the mask with _ for each slot |
| `[help]` | `string` | what the field is for, said after its name; the shape is said after it |
| `[required=false]` | `boolean` | an empty field is not valid |
| `[disabled=false]` | `boolean` | the field is off and left out of the tab order |
| `[readOnly=false]` | `boolean` | shown and focusable, not edited |

### `NumberInputOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | what the number is, for a screen reader ("Notional") |
| `[value]` | `?number` | the starting value; null or none leaves the field empty |
| `[min]` | `number` | the smallest value |
| `[max]` | `number` | the largest value |
| `[step=1]` | `number` | one press of Up or Down, or of a button; a typed value is put on the step (counted from min) |
| `[bigStep]` | `number` | one press of Page Up or Page Down (default ten steps) |
| `[decimals]` | `number` | decimals shown (default: the step's) |
| `[grouping=true]` | `boolean` | commas every three digits when the field is not being typed in |
| `[prefix]` | `string` | before the digits ("$") |
| `[suffix]` | `string` | after the digits (" bp", "%") |
| `[locale]` | `string` | a BCP 47 locale for the decimal and group marks of what is typed and shown |
| `[placeholder]` | `string` | the words shown while the field is empty |
| `[help]` | `string` | what the field is for, said after its name (aria-description) |
| `[required=false]` | `boolean` | an empty field is not valid |
| `[disabled=false]` | `boolean` | the field and its buttons are off |
| `[readOnly=false]` | `boolean` | shown, focusable, not changed |
| `[buttons=true]` | `boolean` | the minus and plus buttons |

### `SliderOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | what the value is ("Confidence level"); a range's thumbs are named "&lt;label&gt;, low" and "&lt;label&gt;, high" |
| `[min=0]` | `number` | the value at the start of the track |
| `[max=100]` | `number` | the value at the end of the track |
| `[step=1]` | `number` | one press of an arrow key; a dragged value is put on the step |
| `[bigStep]` | `number` | one press of Page Up or Page Down (default a tenth of the track, on the step) |
| `[range=false]` | `boolean` | two thumbs: the value is [low, high] |
| `[value]` | `(number\|number[])` | the starting value (a range: [low, high]; default min, or [min, max]) |
| `[decimals]` | `number` | decimals shown (default: the step's) |
| `[prefix]` | `string` | before the digits of the value shown |
| `[suffix]` | `string` | after them (" bp", "%") |
| `[format]` | `function(number): string` | how a value is written (wins over decimals, prefix and suffix) |
| `[ticks]` | `Array&lt;(number\|{value: number, label: string})&gt;` | marks under the track with their words |
| `[showValue=true]` | `boolean` | the value written beside the label |
| `[help]` | `string` | what the slider is for, said after its name (aria-description) |
| `[disabled=false]` | `boolean` | the thumbs are off and left out of the tab order |
| `[readOnly=false]` | `boolean` | shown and focusable, not moved |

### `TagsInputOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | what the tags are, for a screen reader ("Tags") |
| `[value]` | `string[]` | the starting tags |
| `[suggestions]` | `Array&lt;(string\|{value: string, label: string, detail: string})&gt;` | words offered as the person types (any word may still be added unless only is set) |
| `[only=false]` | `boolean` | only the suggestions may be added |
| `[max]` | `number` | the most tags |
| `[unique=true]` | `boolean` | a tag that is already there (in any case) is refused |
| `[check]` | `function(string): ?string` | a reason in words to refuse a tag, or nothing to accept it |
| `[pattern]` | `string` | a regular expression every tag must match (a check of its own, said as "Not allowed: &lt;tag&gt;") |
| `[separators]` | `string[]` | what ends a tag as it is typed or pasted (default comma, semicolon and a new line) |
| `[placeholder]` | `string` | the words shown in the empty text field |
| `[help]` | `string` | what the tags are for, said after the field's name |
| `[required=false]` | `boolean` | no tags is not valid |
| `[disabled=false]` | `boolean` | the field and the tags' remove buttons are off |
| `[readOnly=false]` | `boolean` | the tags are shown, none added or removed |

### `WizardStep` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` | the step's name, in the list and as the panel's heading |
| `[content]` | `(string\|Node\|function(): (string\|Node))` | the step's content; a function is called the first time the step opens |
| `[check]` | `function(): (string\|boolean\|null\|Promise&lt;(string\|boolean\|null)&gt;)` | asked on Next and Finish: words to refuse (or false), nothing or true to go on |
| `[optional=false]` | `boolean` | Finish does not wait for it |
| `[disabled=false]` | `boolean` | skipped |

### `WizardOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `steps` | `WizardStep[]` | the steps in order, each with an id, a label, its content and an optional check |
| `[value]` | `string` | the step to start on |
| `[linear=true]` | `boolean` | a later step opens only when the steps before it are done |
| `[label]` | `string` | what the wizard does, for a screen reader ("New trade") |
| `[level=2]` | `number` | the heading level of a step's name in the page's outline |
| `[words]` | `{back?: string, next?: string, finish?: string, cancel?: string}` | the buttons' words |
| `[cancel=false]` | `boolean` | a Cancel button (event cancel) |

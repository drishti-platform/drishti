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

# drishti-inputs-forms

Forms from a schema with four eyes, the guarded action, column mapping, a page's own fields upgraded

Bundle `elements/drishti-inputs-forms/drishti_inputs_forms.js`, global `Drishti.elements.inputs_forms`, declarations `elements/drishti-inputs-forms/drishti-inputs-forms.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 95,020 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-inputs-core`](drishti-inputs-core.md), [`drishti-inputs-dates`](drishti-inputs-dates.md), [`drishti-inputs-code`](drishti-inputs-code.md) |
| Custom elements | `<drishti-column-map>`, `<drishti-form>` |

## drishti_column-map.js

### class `ColumnMap`

A column mapping. Events: change {value, problems}.

#### `new ColumnMap(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `ColumnMapOptions` |  |

#### `ColumnMap.matchByName()`

Puts every local column on the caller's column of its name, leaving the rest as they are.

Returns `void`.

#### `ColumnMap.getValue()`

The mapping: {local column: caller's column}, without the unmapped.

Returns `Object<string, string>`.

#### `ColumnMap.setValue(v)`

Sets the mapping (no event).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object<string, string>` |  |

Returns `void`.

#### `ColumnMap.problems()`

The problems of the mapping now, in words.

Returns `Array<{name: string, message: string}>`.

#### `ColumnMap.setColumns(columns)`

Replaces the caller's columns (a mapped column that is gone stays in the mapping and is reported).

| Parameter | Type | Meaning |
|---|---|---|
| `columns` | `Array<(string\|{name: string, type: string})>` |  |

Returns `void`.

## drishti_column-map-rules.js

### `identityMap(targets, columns)`

The starting mapping: each local column on the caller's column of the same name; failing that of the same name in any case or without spaces, underscores or hyphens (when exactly one column is such). Local columns with no match are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `targets` | `LocalColumn[]` |  |
| `columns` | `Array<(string\|{name: string, type: string})>` |  |

Returns `Object<string, string>`.

### `mapProblems(spec, value)`

Every problem of a mapping, in words: a required local column not mapped, a column that is not the caller's, a type that does not fit and (with unique) a column used twice.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `{targets: LocalColumn[], columns: Array, unique: boolean}` |  |
| `value` | `Object<string, string>` | local name to the caller's column |

Returns `Array<{name: string, message: string}>`.

### `typesFit(want, have)`

Whether the type of a caller's column fits what a local column expects. Unknown on either side fits; a string accepts anything; a number accepts an integer; a date-time accepts a date; nothing else crosses.

| Parameter | Type | Meaning |
|---|---|---|
| `want` | `string` | the local column's type |
| `have` | `string` | the caller's column's type |

Returns `boolean`.

## drishti_schema.js

### `words(key)`

A key in words: tradeDate and TRADE_DATE read "Trade date".

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |

Returns `string`.

### `pathParts(path)`

A path's parts: "legs[1].notional" is ['legs', 1, 'notional'].

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |

Returns `Array<(string\|number)>`.

### `getPath(obj, path)`

The value at a path.

| Parameter | Type | Meaning |
|---|---|---|
| `obj` | `Object` |  |
| `path` | `string` |  |

Returns `*`.

### `setPath(obj, path, value)`

A copy of obj with the value at a path set (objects and arrays on the way are copied, never changed).

| Parameter | Type | Meaning |
|---|---|---|
| `obj` | `Object` |  |
| `path` | `string` |  |
| `value` | `*` |  |

Returns `Object`.

### `conditionHolds(cond, values, path)`

Whether a condition holds for a field at a path: {field, equals \| notEquals \| in \| notIn \| gt \| gte \| lt \| lte \| truthy \| falsy \| empty}, {all: [...]}, {any: [...]}, {not: {...}}. field is a sibling's key, or "/path" from the root.

| Parameter | Type | Meaning |
|---|---|---|
| `cond` | `Object` |  |
| `values` | `Object` | the whole form's value |
| `path` | `string` | the field the condition belongs to |

Returns `boolean`.

### `conditionProblems(schema)`

What is wrong with the `when` conditions of a schema, read once with the schema: a condition that is not an object, a test that is none of equals, notEquals, in, notIn, gt, gte, lt, lte, truthy, falsy or empty (or all, any, not around others), a missing or non-text `field`, a `field` that is not a field of the form (a name is a sibling of the field; "/a.b" is from the root), `all` and `any` that are not lists. Each problem names the field and says why: a field with such a condition is shown (never silently hidden) and the form lists it.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `FieldSchema` | an object schema |

Returns `Array<{path: string, field: string, message: string}>`.

### `fieldsOf(schema, base)`

The fields of an object schema in order, each with its key, path, label and whether it is required.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `FieldSchema` | an object schema |
| `[base]` | `string` | the object's path |

Returns `Array<{key: string, path: string, field: FieldSchema, label: string, required: boolean}>`.

### `defaults(schema)`

A schema's starting value: every default, objects filled in, arrays at their minItems.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `FieldSchema` |  |

Returns `*`.

### `fieldProblem(field, v, c)`

One field's problem in words, or null (its own rules; not the fields inside it).

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `FieldSchema` |  |
| `v` | `*` |  |
| `c` | `{label: string, required: boolean, values: Object, path: string, labelOf: function(string): string}` |  |

Returns `?string`.

### `validate(schema, values)`

Validates a value against a schema: every shown field's problem, by path.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `FieldSchema` | the form's object schema |
| `values` | `Object` |  |

Returns `{ok: boolean, errors: Object<string, string>}`.

### `visibleValue(schema, values)`

The value without the fields that are hidden (what a form submits).

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `FieldSchema` |  |
| `values` | `Object` |  |

Returns `Object`.

### `changes(before, after, base)`

What changed between two values, leaf by leaf (a four-eyes proposal's diff); a restricted value on either side is left out.

| Parameter | Type | Meaning |
|---|---|---|
| `before` | `*` |  |
| `after` | `*` |  |
| `[base]` | `string` |  |

Returns `Array<{path: string, old: *, value: *}>`.

### `parseField(field, text, label)`

Reads typed text as a field's value: numbers with grouping, a true minus, k, m and bn, percentages; integers; booleans; dates (ISO). Returns {value} or {error} in words.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `FieldSchema` |  |
| `text` | `string` |  |
| `[label]` | `string` |  |

Returns `{value: *, error: ?string}`.

### `currencyOf(field, values, path)`

A money field's currency: its fixed code, or what the field it names holds.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `FieldSchema` |  |
| `values` | `Object` | the whole form's value |
| `path` | `string` | the money field's path |

Returns `string`.

### `offeredValues(field, values, path)`

The values an enum list offers now: those whose parents include a value chosen in the field it depends on (all when none is chosen).

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `FieldSchema` |  |
| `values` | `Object` |  |
| `path` | `string` |  |

Returns `Array`.

## drishti_form.js

### class `Form`

A form from a schema. Events: change {path, value, values}, invalid {errors}, submitted {values, result, action}, proposed {proposal, result}, reset, cancel {values}, step {index, id}.

#### `new Form(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `FormOptions` |  |

#### `Form.render()`

Draws the form again (after an array changed shape); the focus goes back to the field that had it.

Returns `void`.

#### `Form.step()`

The current step (its index), or 0.

Returns `number`.

#### `Form.goTo(i)`

Goes to a step (Back always; forward only through Next, which checks the step's fields).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `void`.

#### `Form.next()`

Checks the current step's fields and, when they hold, goes on.

Returns `boolean`: whether it went on.

#### `Form.refresh()`

Shows and hides fields by their conditions, and shows each touched field's problem.

Returns `void`.

#### `Form.focusField(path)`

Puts the focus on a field.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |

Returns `void`.

#### `Form.validate()`

Validates every shown field (and shows every problem).

Returns `{ok: boolean, errors: Object<string, string>}`.

#### `Form.submit(action)`

Submits: validates, asks the server's checks, then hands the value to onSubmit, or files a proposal when the form has four eyes.

| Parameter | Type | Meaning |
|---|---|---|
| `[action]` | `string` | the named submit action (see the submits option); onSubmit and the events carry it |

Returns `Promise<boolean>`: whether it was submitted (or proposed).

#### `Form.resolveProposal(decision, note)`

The proposal's decision came back: approved keeps the value as the new start; rejected puts the start back. Either way the form is editable again.

| Parameter | Type | Meaning |
|---|---|---|
| `decision` | `('approved'\|'rejected')` |  |
| `[note]` | `string` |  |

Returns `void`.

#### `Form.setField(path, value)`

One field's value set from outside (a page's own control, a server's answer); the field is drawn again.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `value` | `*` |  |

Returns `void`.

#### `Form.setOptions(path, list, labels)`

A list field's values replaced (a server's answer that arrives later: the measures of the model just chosen); the form drawn again, the focus kept. A value no longer offered stays until a person changes it (its check says so).

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` | the field in the schema, an array's item fields by name (filters.field) |
| `list` | `Array` | the values offered |
| `[labels]` | `string[]` | their words |

Returns `void`.

#### `Form.getField(path)`

A field's value.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |

Returns `*`.

#### `Form.getValue()`

The value: the shown fields only.

Returns `Object`.

#### `Form.setValue(v)`

Replaces the value (and the start Reset goes back to).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` |  |

Returns `void`.

#### `Form.reset()`

Puts the start value back.

Returns `void`.

#### `Form.setErrors(errors)`

Problems from elsewhere (a server's answer), by path.

| Parameter | Type | Meaning |
|---|---|---|
| `errors` | `Object<string, string>` |  |

Returns `void`.

#### `Form.setNotes(notes)`

Notes by path that do not stop a submit (a warning: "above the desk limit"), shown where a problem would be when there is none.

| Parameter | Type | Meaning |
|---|---|---|
| `notes` | `Object<string, string>` |  |

Returns `void`.

#### `Form.showErrors(errors)`

Problems from elsewhere shown at once, without marking every field tried (a live check as people type).

| Parameter | Type | Meaning |
|---|---|---|
| `errors` | `Object<string, string>` |  |

Returns `void`.

## drishti_guarded-action.js

### class `GuardedAction`

A guarded action's dialog. Events (host element, drishti:&lt;kebab&gt;): expired {hash}, answered {answer}, cancelled {}.

#### `new GuardedAction(options)`

| Parameter | Type | Meaning |
|---|---|---|
| `options` | `GuardedActionOptions` |  |

#### `GuardedAction.choose(a, main)`

Chooses an action as the person would: checks the fields, the reason and the typed word, then asks the host's hook.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `{id: string, needsReason?: boolean}` |  |
| `[main]` | `boolean` | the main action (the typed word is asked) |

Returns `Promise<GuardedAnswer>`.

#### `GuardedAction.cancel()`

The person walks away.

Returns `Promise<GuardedAnswer>`.

#### `GuardedAction.destroy()`

Takes the dialog away without an answer.

Returns `void`.

#### `GuardedAction.answer()`

The dialog's answer, once.

Returns `Promise<GuardedAnswer>`.

### `guardedAction(options)`

Opens a guarded action and answers when the person has chosen or walked away.

| Parameter | Type | Meaning |
|---|---|---|
| `options` | `GuardedActionOptions` |  |

Returns `Promise<GuardedAnswer>`.

## drishti_form-host.js

### `FORM_HOST_SELECTOR`

The attribute that marks a form host.

### `formOf(host, extra)`

The Form of a host the server drew (made at the first call; later calls answer the same Form).

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | an element with data-schema: {schema, value, options} |
| `[extra]` | `Object` | options added by the page's script: onSubmit and check join a Form already drawn (they are read when it is submitted); widgets too (the fields are drawn again with them, the values kept); other drawing options count only at the first call |

Returns `Form\|null`.

### `upgradeForms(root)`

Every form host under a root made a Form (drishti_app.js does it for each page, with upgradeFields). A form refused (an attribute name starting with "on" in its options or schema) is reported on the console and left undrawn; the other forms are still drawn.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(Document\|HTMLElement)` |  |

Returns `Form[]`.

## drishti_form-fields.js

### `defineWidget(name, factory)`

Defines a widget every form may name in a field's widget (a form's own widgets option wins over it).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `factory` | `WidgetFactory` |  |

Returns `void`.

### `defaultWidget(fs)`

A field's widget when the schema names none.

| Parameter | Type | Meaning |
|---|---|---|
| `fs` | `Object` |  |

Returns `string`.

### `applyHook(el, hook)`

Puts a field's hook on its control: a name gives data-&lt;name&gt;, an object its attributes.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `Element` |  |
| `hook` | `(string\|Object<string, string>)` |  |

Returns `void`.

### `dataAttrOf(name)`

The data attribute a hook name gives ("lookup-go" and "data-lookup-go" are data-lookup-go), lower-cased as the browser does (capitals, _ . and : are taken, as in 5.0.0); null when refused. pathAttr, optionHook and submitHook (code-only options) name their attribute only through it. A name that starts with "on" (any case) reads as an event handler: it is refused with an error, never turned into a data attribute.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `*` |  |

Returns `?string`.

## drishti_native.js

### `upgradeDateInput(input, options)`

Upgrades an `&lt;input type="date"&gt;` to the business-date picker in place (once; a second call answers the same picker). The input becomes a hidden input with its name, id and value; the picker is drawn just after it.

| Parameter | Type | Meaning |
|---|---|---|
| `input` | `HTMLInputElement` |  |
| `[options]` | `UpgradeDateOptions` |  |

Returns `?DatePicker`.

### `upgradeTimeInput(input, options)`

Upgrades an `&lt;input type="time"&gt;` to the time picker in place ("HH:MM"), as upgradeDateInput does a date.

| Parameter | Type | Meaning |
|---|---|---|
| `input` | `HTMLInputElement` |  |
| `[options]` | `{label: string, stepMinutes: number}` | stepMinutes: default the field's step (seconds) in minutes, else 15 |

Returns `?TimePicker`.

### `upgradeDateTimeInput(input, options)`

Upgrades an `&lt;input type="datetime-local"&gt;` to the date-and-time picker in place ("YYYY-MM-DDTHH:MM"; data-time-zone names the zone).

| Parameter | Type | Meaning |
|---|---|---|
| `input` | `HTMLInputElement` |  |
| `[options]` | `{label: string, timeZone: string}` |  |

Returns `?DateTimePicker`.

### `upgradeCheckboxes(group, options)`

Upgrades a group of checkbox labels to the multi-select in place (once). The group stays in the page, hidden, with its checkboxes: the form submits them as before. Each option is a checkbox: its value, and as its label the checkbox's data-text or its label's text.

| Parameter | Type | Meaning |
|---|---|---|
| `group` | `HTMLElement` |  |
| `[options]` | `UpgradeChecksOptions` |  |

Returns `?{picker: MultiSelect, host: HTMLElement, sync: function(): void}`.

### `upgradeFields(root, options)`

Upgrades every `&lt;input type="date"&gt;`, `"time"` and `"datetime-local"` under a root (not those marked data-native) and every group marked `[data-multiselect]` with more than `small` checkboxes (fewer stay a compact row of checkboxes).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(Document\|Element)` |  |
| `[options]` | `{small: number, offClass: string, dates: UpgradeDateOptions}` |  |

Returns `{dates: DatePicker[], checks: Array<Object>, forms: Array<Object>}`: (forms: the server's form hosts made Forms, drishti_form-host.js).

## drishti_index.js

### `install(root)`

Starts drishti-inputs-forms in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## drishti_rows-model.js

### `rowsSchema(o, item, list)`

The form schema of a rows field: one property `rows`, an array of objects. Fields a row does not take are left out (the compiler refuses them: RCH-2336); `required: true` on the field is min 1.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | fields, min, max, required, label, itemLabel |
| `item` | `string` | the default word for one record |
| `list` | `string` | the default words for the list |

Returns `Object`.

### `rowsProblems(problems, name)`

The server's problems as the form's paths: `&lt;name&gt;[3].amount` is `rows[3].amount`, `&lt;name&gt;` is `rows`; other fields' problems are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `problems` | `Object<string, string>` |  |
| `[name]` | `string` | the field's id (default 'rows') |

Returns `Object<string, string>`.

### `sameRows(a, b)`

Whether two lists of records hold the same values (an unset value and an absent key are the same).

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Object[]` |  |
| `b` | `Object[]` |  |

Returns `boolean`.

## drishti_rows.js

### class `Rows`

A list of records edited in place. Events: change {rows}.

#### `new Rows(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `Object` | fields, min, max, rows, name, label, itemLabel, readonly, locale (docs/element-contracts/drishti-rows.md) |

#### `Rows.getValue()`

The records, in the reader's order.

Returns `Object[]`.

#### `Rows.setRows(rows)`

Replaces the records (a draft, a server's value); the same records again draw nothing, so the reader's place is kept.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

#### `Rows.setValue(rows)`

Same as setRows (the element's value property).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

#### `Rows.setProblems(problems)`

The server's problems by the field's path (`lines[3].amount`, or `lines` for the list), shown at the cells.

| Parameter | Type | Meaning |
|---|---|---|
| `problems` | `Object<string, string>` |  |

Returns `void`.

#### `Rows.validate()`

Checks every cell and the count, showing each problem.

Returns `{ok: boolean, errors: Object<string, string>}`: errors by the field's own paths.

#### `Rows.focus()`

Focuses the first cell or button.

Returns `void`.

#### `Rows.destroy()`

Takes the component out of its element.

Returns `void`.

### `rowsWidget(c)`

The form widget `rows` (level 1.13, 2.21.7): a field that names `widget: 'rows'` (no `items`; its `options` are the Rows options) draws the rows inside the form; defined when this part loads (loadPart('drishti-inputs-forms', 'rows')), so a page loads the part first.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `Object` | the form's widget context |

Returns `{el: HTMLElement, setValue: function(Array): void, focus: function(): void, destroy: function(): void}`.

## Types of drishti-inputs-forms

### `LocalColumn` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[type]` | `string` | string, number, integer, boolean, date, datetime or time |
| `[required]` | `boolean` |  |
| `[label]` | `string` |  |

### `ColumnMapOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `targets` | `Array<{name: string, type: string, required: boolean, label: string, description: string}>` | the local columns, in order |
| `columns` | `Array<(string\|{name: string, type: string})>` | the caller's columns |
| `[value]` | `Object<string, string>` | the mapping to start from; local columns left out start on a column of their name when there is one |
| `[autoMatch=true]` | `boolean` | start unmapped local columns on the column of the same name |
| `[unique=false]` | `boolean` | a caller's column may be used for one local column only |
| `[disabled=false]` | `boolean` | every column select is turned off: the mapping is shown and cannot be changed |
| `[label]` | `string` | names the table |
| `[emptyLabel='(not mapped)']` | `string` | the select's words for no column |

### `WidgetContext` : `Object`

What a custom widget is given.

| Name | Type | Meaning |
|---|---|---|
| `form` | `Object` | the Form |
| `field` | `Object` | the field's schema |
| `path` | `string` |  |
| `label` | `string` |  |
| `value` | `*` |  |
| `id` | `string` | the id its focusable element should take (the label points at it) |
| `readOnly` | `boolean` |  |
| `required` | `boolean` |  |
| `describedBy` | `string` | the ids of its help and problem, for aria-describedby |
| `set` | `function(*): void` | gives the form a new value |
| `touch` | `function(): void` | marks the field touched (its problem shows) |

### `WidgetFactory` : `function(WidgetContext): {el: HTMLElement, setValue: function(*): void, focus: function(): void, input: HTMLElement, destroy: function(): void}`

A custom widget: draws a field's control. Returns its element and, as it can, setValue(v), focus(), input (the focusable element) and destroy().

### `FourEyes` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `submit` | `function({values: Object, changes: Array, comment: string, approver: *}): Promise<{id: string, status: string}>` | files the proposal (the server's approvals); its answer is shown |
| `[approvers]` | `(Array\|function(string, AbortSignal): Promise<Array>)` | who may approve (a list or a server search); none: any approver |
| `[requireComment=true]` | `boolean` |  |

### `FormOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `schema` | `import('./drishti_schema.js').FieldSchema` | an object schema |
| `[value]` | `Object` | the starting value (default: the schema's defaults) |
| `[onSubmit]` | `function(Object): (Promise<*>\|*)` | the value, when it is valid (and there are no four eyes) |
| `[check]` | `function(Object): Promise<Object<string, string>>` | the server's checks: problems by path |
| `[fourEyes]` | `FourEyes` | sends the change as a proposal for a second person to approve instead of saving it |
| `[submitLabel='Save']` | `string` | the words on the submit button |
| `[doneText='Saved']` | `string` | what the form says once onSubmit answered ('': nothing, for a page that shows the answer itself, such as a check) |
| `[readOnly=false]` | `boolean` | the values are shown and cannot be changed |
| `[layout='stacked']` | `('stacked'\|'columns'\|'inline')` | inline: the fields side by side in a row (a filter bar's search and lists) |
| `[locale]` | `string` | how numbers are read and shown |
| `[live=false]` | `boolean` | no Save or Reset: each change is the host's at once (a designer's inspector, a property pane) |
| `[embedded=false]` | `boolean` | no &lt;form&gt; element of its own (the fields sit inside a page's server form, which submits the fields that have a name); implies live |
| `[pathAttr='data-path']` | `string` | the data attribute each field's block carries its path in (a page whose own controls use data-path names another); a data-* name (dataAttrOf), else data-path |
| `[actions=true]` | `boolean` | the Save and Reset buttons (false: none, the page has its own) |
| `[steps]` | `Array<{id: string, title: string, description: string}>` | the form in steps: a field's step names one; Back and Next, Next checks the step's fields; the last step submits |
| `[widgets]` | `Object<string, import('./drishti_form-fields.js').WidgetFactory>` | custom widgets by name (a field's widget) |
| `[label]` | `string` | the form's name for a reader (default: the schema's title) |
| `[submitHook]` | `string` | a data attribute on the submit button ("lookup-go" is data-lookup-go), for tutorials and tests |
| `[resetButton=true]` | `boolean` | the Reset button |
| `[cancelLabel]` | `string` | a Cancel button with these words (after Submit; no checks, no validation): it emits cancel {values} and calls onCancel with the values as they are |
| `[onCancel]` | `function(Object): *` | called with the values as they are when the Cancel button is pressed |
| `[submits]` | `Array<{id: string, label: string, tone?: string, primary?: boolean}>` | named submit actions in place of the one button (Approve, Reject, Save draft): each is a button that validates and submits as that action; the primary one (default: the first) is what Enter does; onSubmit(values, id) and the submitted event carry the id |

### `PreviewItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `text` | `string` | what changes ("Switch off the CVA engine") |
| `[detail]` | `string` | more words |
| `[blocks]` | `string[]` | what it stops or breaks ("Blocks the nightly CVA run") |
| `[tone]` | `('info'\|'good'\|'warn'\|'bad')` |  |

### `GuardedActionOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `title` | `string` |  |
| `[intro]` | `string` | a line under the title |
| `[preview]` | `(PreviewItem[]\|Node)` | the changes, or the host's own node |
| `[form]` | `import('./drishti_schema.js').FieldSchema` | an object schema of the fields the action needs |
| `[value]` | `Object` | the form's starting values |
| `[reason='optional']` | `('required'\|'optional'\|'none')` | whether a reason is asked |
| `[reasonLabel='Reason']` | `string` |  |
| `[typedConfirm]` | `string` | a word the person types before the main action is allowed (compared exactly) |
| `[expiresAt]` | `(number\|string)` | when the preview stops being good (ms since the epoch or an ISO time) |
| `[hash]` | `string` | an opaque string given with the preview, sent back unchanged |
| `[actions]` | `Array<{id: string, label: string, tone?: string, needsReason?: boolean}>` | the named actions, the first the main one (default: one, "Apply"); a secondary action skips the typed word and, unless needsReason, the reason |
| `[cancelLabel='Cancel']` | `string` |  |
| `[fourEyes]` | `import('./drishti_form.js').FourEyes` | the main action files a proposal instead |
| `[host]` | `HTMLElement` | where the dialog is placed (default: the page's body) |
| `[now]` | `function(): number` | the clock, in ms (default Date.now), for a test |
| `[run]` | `function(Object): (Promise<*>\|*)` | the host's hook: called with the answer; its result is the answer's result; a throw keeps the dialog open with the words |

### `GuardedAnswer` : `Object`

The answer: ok with what was chosen, or not ok with why.

| Name | Type | Meaning |
|---|---|---|
| `ok` | `boolean` |  |
| `[why]` | `string` | "cancelled" or "expired" when not ok |
| `[action]` | `string` |  |
| `[values]` | `Object` |  |
| `[reason]` | `string` |  |
| `[hash]` | `string` |  |
| `[result]` | `*` |  |

### `UpgradeDateOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[calendar]` | `(string\|Object)` | the business calendar; default: the field's data-calendar, or its data-holidays (dates, comma separated, from the server) as a calendar of their own, else weekends only |
| `[businessOnly]` | `boolean` | only business days; default: the field's data-business attribute |
| `[asOf]` | `string` | the business date T; default: the field's data-current |
| `[shortcuts]` | `boolean` | the business date, T-1 and month-end; default true when businessOnly |
| `[label]` | `string` | default: the field's aria-label or its label's text |
| `[placeholder]` | `string` |  |

### `UpgradeChecksOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | default: the group's aria-label |
| `[offClass]` | `string` | a label with this class is not offered (a dependent list's values that do not apply) |
| `[maxChips]` | `number` |  |
| `[placeholder]` | `string` |  |

### `FormulaFieldOptions` : `Object`

The options of a formula field (widget: 'formula'): a one-line code editor in the field.

| Name | Type | Meaning |
|---|---|---|
| `[mode='rachana']` | `('rachana'\|'yaml'\|'json'\|'python'\|'javascript'\|'html'\|'text')` | the language |
| `[complete]` | `function({word: string, line: string, ch: number, mode: string}): (Promise<Array>\|Array)` | the completion hook (a page's script) |

### `TextareaFieldOptions` : `Object`

The options of a textarea field (widget: 'textarea', or format: 'textarea').

| Name | Type | Meaning |
|---|---|---|
| `[rows=3]` | `number` | the lines shown |

### `FieldSchema` : `Object`

A field of a form schema.

| Name | Type | Meaning |
|---|---|---|
| `type` | `('string'\|'number'\|'integer'\|'money'\|'boolean'\|'date'\|'time'\|'datetime'\|'daterange'\|'array'\|'object'\|'columnmap')` | money: a number shown grouped with its currency; time: "HH:MM"; datetime: "YYYY-MM-DDTHH:MM" in its timeZone |
| `[title]` | `string` | the label (default: the key in words) |
| `[description]` | `string` | help under the field |
| `[default]` | `*` |  |
| `[enum]` | `Array` | the values allowed |
| `[enumLabels]` | `string[]` | words for each value |
| `[minimum]` | `number` |  |
| `[maximum]` | `number` |  |
| `[multipleOf]` | `number` |  |
| `[minLength]` | `number` |  |
| `[maxLength]` | `number` |  |
| `[pattern]` | `string` | a regular expression the whole text must match |
| `[patternMessage]` | `string` | the words when it does not ("a book code such as RT-123") |
| `[format]` | `string` | number: a named display format; string: email, textarea, code |
| `[after]` | `string` | date: a field it must be after |
| `[before]` | `string` | date: a field it must be before |
| `[when]` | `Object` | the condition that shows it |
| `[items]` | `FieldSchema` | array: each item's schema |
| `[minItems]` | `number` |  |
| `[maxItems]` | `number` |  |
| `[uniqueItems]` | `boolean` |  |
| `[properties]` | `Object<string, FieldSchema>` | object: its fields |
| `[required]` | `string[]` | object: the keys that must have a value |
| `[order]` | `string[]` | object: the order of its fields (default: as written) |
| `[widget]` | `string` | how it is drawn: text, textarea, select, radio, checkbox, switch, multiselect, combobox, tree, date, daterange, code, formula (one line, options.mode and options.complete), columnmap. An enum with up to three values is radios and with more a select; widget: 'select' (or 'radio') forces the one you want whatever the count |
| `[options]` | `(import('../../drishti-inputs-core/src/drishti_index.js').ComboboxOptions\|import('../../drishti-inputs-core/src/drishti_index.js').TreePickerOptions\|import('../../drishti-inputs-core/src/drishti_index.js').MultiSelectOptions\|import('../../drishti-inputs-dates/src/drishti_index.js').DatePickerOptions\|import('../../drishti-inputs-dates/src/drishti_index.js').TimePickerOptions\|import('../../drishti-inputs-dates/src/drishti_index.js').DateTimePickerOptions\|import('../../drishti-inputs-dates/src/drishti_index.js').DateRangeOptions\|import('../../drishti-inputs-code/src/drishti_index.js').CodeEditorOptions\|import('./drishti_column-map.js').ColumnMapOptions\|FormulaFieldOptions\|TextareaFieldOptions)` | the widget's own options, by widget: combobox ComboboxOptions (its source), tree TreePickerOptions (its nodes), multiselect MultiSelectOptions, date DatePickerOptions, time TimePickerOptions, datetime DateTimePickerOptions, daterange DateRangeOptions, code CodeEditorOptions, columnmap ColumnMapOptions (targets, columns, unique), formula FormulaFieldOptions, textarea TextareaFieldOptions. What the form sets itself (the value, the label, disabled, readOnly) wins over the same key here. A page's own widget (defineWidget, options.widgets) reads its options by code: a Sutra writes none for it |
| `[readOnly]` | `boolean` |  |
| `[placeholder]` | `string` |  |
| `[currency]` | `string` | money: its currency code (USD), or the key of the field that holds it (a sibling, or "/path") |
| `[timeZone]` | `string` | datetime: the zone named beside it |
| `[stepMinutes]` | `number` | time, datetime: the minutes between the times offered (default 15) |
| `[name]` | `string` | the name a surrounding server form submits the value under (hidden inputs; a native control carries it) |
| `[nameValue]` | `*` | boolean with a name: what is submitted when it is on (default "true") |
| `[hook]` | `(string\|Object<string, string>)` | data attributes on the field's control: "format-title" is data-format-title=""; an object sets each attribute the kernel's attrAllowed accepts (never an on* handler or a style; the hooks tutorials and tests find a field by) |
| `[step]` | `string` | the step (of the form's steps) the field belongs to |
| `[dependsOn]` | `string` | enum lists: the field whose chosen values narrow the values offered (see parents) |
| `[parents]` | `Object<string, string[]>` | enum lists: for each value, the values of dependsOn it goes with |
| `[optionHook]` | `string` | checkboxes and radios: each option's control gets data-&lt;optionHook&gt;="&lt;value&gt;" |
| `[allowEmpty]` | `boolean` | select: false leaves out the empty choice |
| `[emptyLabel]` | `string` | select: the words of the empty choice |
| `[lazy]` | `boolean` | text and numbers: the value changes when the field is left or Enter is pressed, not at each key |
| `[noLabel]` | `boolean` | a custom widget that draws its own label |
| `[addLabel]` | `string` | an array of objects: the words of its Add button |
| `[itemHook]` | `(string\|Object<string, string>)` | an array of objects: data attributes on each item's group (as hook) |
| `[addHook]` | `(string\|Object<string, string>)` | an array of objects: data attributes on its Add button (as hook) |
| `[parseMessage]` | `string` | the words when typed text does not read as the field's type (default: the form's own) |

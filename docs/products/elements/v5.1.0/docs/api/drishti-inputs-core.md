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

# drishti-inputs-core

The everyday controls: buttons, switch, select, multi-select, combobox, tree picker, field picker, file drop, tabs, split pane, lists; InputBase, Popover, Listbox

Bundle `elements/drishti-inputs-core/drishti_inputs_core.js`, global `Drishti.elements.inputs_core`, declarations `elements/drishti-inputs-core/drishti-inputs-core.d.ts`; layer 2, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 118,601 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md) |
| Provides | `inputs.widget`: `Select` |
| Custom elements | `<drishti-button>`, `<drishti-button-group>`, `<drishti-combobox>`, `<drishti-file-drop>`, `<drishti-multiselect>`, `<drishti-nav-list>`, `<drishti-select>`, `<drishti-split>`, `<drishti-switch>`, `<drishti-tabs>`, `<drishti-tree-picker>` |

## drishti_inputs-dom.js

### `uid(prefix)`

A new id for an element of a component ("di-&lt;prefix&gt;-&lt;n&gt;").

| Parameter | Type | Meaning |
|---|---|---|
| `prefix` | `string` |  |

Returns `string`.

### `debounce(fn, ms)`

A function that runs fn once calls stop for ms milliseconds (the last call's arguments); .cancel() drops a pending call, .flush() runs it now.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(...*): void` |  |
| `ms` | `number` |  |

Returns `function(...*): void`.

### class `InputBase`

The base of every input component: the host element, the options, typed events on a bus and on the element.

#### `new InputBase(host, options, cls)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the component fills |
| `options` | `Object` |  |
| `cls` | `string` | the component's class on the host (di-date, di-multiselect ...) |

#### `InputBase.on(name, fn)`

Listens to one of the component's events.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object, string): void` |  |

Returns `function(): void`: stops listening.

#### `InputBase.emit(name, detail)`

Emits an event on the bus and as a DOM event drishti:&lt;kebab-name&gt; on the host (bubbling).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[detail]` | `Object` |  |

Returns `void`.

#### `InputBase.el(tag, p, children)`

Makes an element of this document.

| Parameter | Type | Meaning |
|---|---|---|
| `tag` | `string` |  |
| `[p]` | `Object` | as drishti-core's h |
| `[children]` | `Array` |  |

Returns `HTMLElement`.

#### `InputBase.destroy()`

Takes the component out of its element.

Returns `void`.

### class `Popover`

A floating panel under an anchor (position fixed, in the page's body): a click outside and Escape close it; focus goes back to where it was.

#### `new Popover(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `{cls: string, label: string, role: string, onClose: function(): void, theme: Element}` | theme: the element whose density the panel copies |

#### `Popover.isOpen()`

Whether it is open.

Returns `boolean`.

#### `Popover.open(anchor, content, o)`

Opens the panel under an anchor with its content.

| Parameter | Type | Meaning |
|---|---|---|
| `anchor` | `Element` |  |
| `content` | `Node` |  |
| `[o]` | `{focus: boolean}` | focus: keep the focus where it is (a combobox's field keeps it) |

Returns `HTMLElement`.

#### `Popover.place()`

Places the panel again (its content changed size).

Returns `void`.

#### `Popover.close(refocus)`

Closes the panel.

| Parameter | Type | Meaning |
|---|---|---|
| `[refocus]` | `boolean` | give the focus back to what had it |

Returns `void`.

### class `Listbox`

Options in a list (role listbox): drawn up to a cap, the active one kept by aria-activedescendant on the element that keeps the focus.

#### `new Listbox(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{multiple: boolean, cap: number, label: string, render: function(Object, HTMLElement): void, onPick: function(Object, Event): void, followActive: boolean}` | cap: options drawn at most (default 300); render: draws an option's content into its element (default: its label and detail); followActive: the active option is the selected one (a menu or a command list: aria-selected follows the keys) |

#### `Listbox.render(items, selected, o)`

Draws options.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;{value: *, label: string, detail: string, disabled: boolean, group: string}&gt;` |  |
| `selected` | `function(Object): boolean` | whether an option is selected |
| `[o]` | `{more: number, empty: string}` | more: how many matched beyond these; empty: the words when there are none |

Returns `void`.

#### `Listbox.setActive(i, owner)`

Makes an option the active one (scrolled into view) and tells the focused element.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |
| `[owner]` | `Element` | the element with the focus (its aria-activedescendant) |

Returns `void`.

#### `Listbox.key(e, owner)`

A key from the element with the focus: moves the active option or picks it. Returns whether the key was the list's.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `KeyboardEvent` |  |
| `owner` | `Element` |  |

Returns `boolean`.

### `normalizeOptions(list)`

Options as the components take them: strings, numbers, or {value, label, detail, disabled, group}.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;(string\|number\|Object)&gt;` |  |

Returns `Array&lt;{value: *, label: string, detail: string, disabled: boolean, group: string}&gt;`.

### `searchOptions(items, q)`

Options that match a search, best first: the label that is the word, then the label starting with it, then a word of it starting with it, then containing it; the detail last. Every word of the search must match; items that match nothing are left out (items that are plain strings, numbers or {value} are read as their label and come back as given).

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;{label: string, detail: string}&gt;` |  |
| `q` | `string` |  |

Returns `Array&lt;Object&gt;`.

## drishti_tree.js

### class `TreeModel`

A tree with lazy children, tri-state checks and search.

#### `new TreeModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{nodes: TreeNode[], loadChildren: function(TreeNode): Promise&lt;TreeNode[]&gt;, multiple: boolean, value: string[]}` | multiple default true (false: one node is picked) |

#### `TreeModel.setNodes(nodes)`

Replaces the roots (and everything under them).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `TreeNode[]` |  |

Returns `void`.

#### `TreeModel.node(id)`

A node by id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?TreeNode`.

#### `TreeModel.isBranch(n)`

Whether a node has, or may have, children.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `TreeNode` |  |

Returns `boolean`.

#### `TreeModel.ancestors(id)`

The ids from the root down to a node's parent.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string[]`.

#### `TreeModel.pathLabel(id)`

The path of labels to a node ("Rates › Swaps").

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string`.

#### `TreeModel.toggle(id, open)`

Opens or closes a node; opening an unloaded branch asks the loader for its children.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` | default: the other way |

Returns `Promise&lt;void&gt;`.

#### `TreeModel.ensureChildren(n)`

Loads a node's children when they are not known yet.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `TreeNode` |  |

Returns `Promise&lt;void&gt;`.

#### `TreeModel.stateOf(id)`

A node's state: checked (it or an ancestor is), mixed (something under it is), unchecked.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `('checked'\|'mixed'\|'unchecked')`.

#### `TreeModel.check(id, on)`

Checks or unchecks a node (single: picks it alone). The selection stays compact: a parent whose children are all checked becomes the parent; unchecking under a checked parent checks the parent's other children instead.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[on]` | `boolean` | default: the other way (a mixed node becomes checked) |

Returns `void`.

#### `TreeModel.checkAll(on)`

Checks every root (everything), or nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `TreeModel.getValue(o)`

The selection: compact (a checked node stands for everything under it; the default) or the loaded leaves under it.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{mode: ('compact'\|'leaves')}` |  |

Returns `string[]`.

#### `TreeModel.setValue(ids)`

Sets the selection (ids; ids not loaded yet are kept and apply when they load).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

#### `TreeModel.search(q, server)`

Searches: the loaded nodes whose label or detail holds every word, with their ancestors opened. With a server hook, its answer (nodes with their paths) is merged in first.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |
| `[server]` | `function(string): Promise&lt;Array&lt;{node: TreeNode, path: TreeNode[]}&gt;&gt;` |  |

Returns `Promise&lt;number&gt;`: how many matched.

#### `TreeModel.rows()`

The visible rows, in order: the roots and the children of open nodes (only the search's matches and their ancestors while searching).

Returns `TreeRow[]`.

#### `TreeModel.summary(o)`

The selection in words: "Rates, FX › Spot" or "3 selected" past a few; "Everything" when every root is checked.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{max: number, none: string}` | max: names shown before a count (default 2) |

Returns `string`.

## drishti_tree-picker.js

### class `TreePicker`

A tree picker. Events: change {value, leaves}, open, close, loadFailed {id, error}.

#### `new TreePicker(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `TreePickerOptions` |  |

#### `TreePicker.open()`

Opens the panel (focus in the search field).

Returns `void`.

#### `TreePicker.close()`

Closes the panel.

Returns `void`.

#### `TreePicker.render()`

Draws the tree, the count and the button's words.

Returns `void`.

#### `TreePicker.expand(id, open)`

Opens or closes a node (children from the server the first time).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

#### `TreePicker.checkAll(on)`

Checks everything or nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `TreePicker.getValue(o)`

The checked ids (compact), or the loaded leaves under them.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{mode: ('compact'\|'leaves')}` |  |

Returns `string[]`.

#### `TreePicker.setValue(ids)`

Sets the checked ids.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

#### `TreePicker.setNodes(nodes)`

Replaces the roots.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `import('./drishti_tree.js').TreeNode[]` |  |

Returns `void`.

## drishti_field-picker.js

### class `FieldPicker`

A field picker.

#### `new FieldPicker(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{label: string, title: string, hint: string, groups: function(): PickerGroup[], onPick: function(PickerItem, ?PickerItem, {close: boolean}): void, link: {label: string, run: function(): void}, theme: Element, keys: string}` | groups: asked again after each pick; onPick: the item (and the child picked, else null); link: a button in the foot (Customize ›); keys: the foot's words about the keys |

#### `FieldPicker.isOpen()`

Whether it is open.

Returns `boolean`.

#### `FieldPicker.open(anchor)`

Opens the picker under an anchor.

| Parameter | Type | Meaning |
|---|---|---|
| `anchor` | `Element` |  |

Returns `HTMLElement`: the panel.

#### `FieldPicker.close()`

Closes it.

Returns `void`.

#### `FieldPicker.refresh()`

Draws the items again (after a pick changed them), keeping the search and the active item.

Returns `void`.

## drishti_multiselect.js

### class `MultiSelect`

A multi-select with search, chips and select-all. Events: change {value, added, removed}, open, close.

#### `new MultiSelect(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `MultiSelectOptions` |  |

#### `MultiSelect.open()`

Opens the list.

Returns `void`.

#### `MultiSelect.close()`

Closes the list.

Returns `void`.

#### `MultiSelect.toggle(v)`

Picks or unpicks one value.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `void`.

#### `MultiSelect.selectAll(on)`

Picks every option the search matches (or every option), or none (Clear: every pick, matching or not).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `MultiSelect.render()`

Draws the chips.

Returns `void`.

#### `MultiSelect.getValue()`

The picked values, in the options' order.

Returns `Array&lt;*&gt;`.

#### `MultiSelect.setValue(values)`

Sets the picked values.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array&lt;*&gt;` |  |

Returns `void`.

#### `MultiSelect.setOptions(options)`

Replaces the options (picks that are no longer options are dropped).

| Parameter | Type | Meaning |
|---|---|---|
| `options` | `Array` |  |

Returns `void`.

#### `MultiSelect.focus()`

Puts the keyboard focus in the field.

Returns `void`.

## drishti_combobox.js

### class `TypeAhead`

Options from a source as a person types: debounced, cached, aborted and in order.

#### `new TypeAhead(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{source: (Array\|function(string, AbortSignal): Promise&lt;Array&gt;), debounceMs: number, minChars: number, cacheSize: number, onResult: function({query: string, options: Array, error: ?Error, loading: boolean}): void}` | debounceMs default 200 (0 for a list); minChars default 1 (0 for a list); cacheSize default 50 queries |

#### `TypeAhead.query(q)`

Asks for the options of a query (after the debounce); the answer goes to onResult.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

#### `TypeAhead.abort()`

Aborts the request in flight.

Returns `void`.

#### `TypeAhead.cancel()`

Stops: no answer is given after this.

Returns `void`.

### class `Combobox`

A combobox with type-ahead. Events: change {value, option}, search {query}, error {error}.

#### `new Combobox(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `ComboboxOptions` |  |

#### `Combobox.isOpen()`

Whether the list is open.

Returns `boolean`.

#### `Combobox.close()`

Closes the list.

Returns `void`.

#### `Combobox.pick(it)`

Picks an option.

| Parameter | Type | Meaning |
|---|---|---|
| `it` | `{value: *, label: string}` |  |

Returns `void`.

#### `Combobox.getValue()`

The value ({value, label}) or null.

Returns `?{value: *, label: string}`.

#### `Combobox.setValue(v, emit, option)`

Sets the value.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `?{value: *, label: string}` |  |
| `[emit]` | `boolean` |  |
| `[option]` | `Object` | the option picked (passed on in change) |

Returns `void`.

#### `Combobox.focus()`

Puts the keyboard focus in the field.

Returns `void`.

#### `Combobox.destroy()`

Stops the type-ahead and takes the combobox out.

Returns `void`.

## drishti_select.js

### class `Select`

A single-choice select with keyboard, type-ahead and search. Events: change {value, option} (the value changed), pick {value, option} (a person picked, the same value too), open, close.

#### `new Select(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `SelectOptions` |  |

#### `Select.open(at)`

Opens the list (on the picked option, or the first).

| Parameter | Type | Meaning |
|---|---|---|
| `[at]` | `number` | the option to make active (an index of the list drawn) |

Returns `void`.

#### `Select.close(refocus)`

Closes the list.

| Parameter | Type | Meaning |
|---|---|---|
| `[refocus]` | `boolean` | put the focus back on the control |

Returns `void`.

#### `Select.pick(it)`

Picks an option (a disabled one is refused).

| Parameter | Type | Meaning |
|---|---|---|
| `it` | `{value: *, label: string}` |  |

Returns `void`.

#### `Select.getValue()`

The value picked, or null.

Returns `*`.

#### `Select.getOption()`

The option picked ({value, label, detail, group, disabled}), or null (nothing picked, or a value no option has).

Returns `?Object`.

#### `Select.setValue(v, emit)`

Sets the value: an option's value (the option's own value is kept: "0.99" picks the option 0.99), or one no option has (shown as it is).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `[emit]` | `boolean` | emit change when it changed |

Returns `void`.

#### `Select.setOptions(list, value)`

Replaces the options; the value is kept when an option still has it, else value (when given), else the first enabled option.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array` | as the options option |
| `[value]` | `*` |  |

Returns `void`.

#### `Select.setDisabled(off)`

Turns the select on or off.

| Parameter | Type | Meaning |
|---|---|---|
| `off` | `boolean` |  |

Returns `void`.

#### `Select.focus()`

Puts the keyboard focus on the control.

Returns `void`.

### `selectElement(doc, options, attrs)`

A Select in its own &lt;drishti-select&gt; element, for a screen or a library that draws one in code: the element carries the attributes (an id, a hook, a class, a name), its value and component are as on any page (el.value, el.component, el.disabled, el.focus()), and a pick fires input and change on it as a native select's did. options as the Select's; options.options may be values, [value, label] pairs or objects.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `options` | `SelectOptions` |  |
| `[attrs]` | `Object&lt;string, *&gt;` | attributes of the element (null, undefined and false are left out; true is the empty value) |

Returns `HTMLElement`: the &lt;drishti-select&gt;.

### `selectProperties(box)`

Gives a &lt;drishti-select&gt; element the properties a native select had, read through its component: value, disabled and focus().

| Parameter | Type | Meaning |
|---|---|---|
| `box` | `HTMLElement` |  |

Returns `void`.

## drishti_split-pane.js

### class `SplitPane`

A split pane. Events: resize {sizes: {id: share}, px: {id: px}} (on every move; a drag also emits resized {…} when it ends).

#### `new SplitPane(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `SplitPaneOptions` |  |

#### `SplitPane.getSizes()`

The panes' shares of the container, by id (they add up to one).

Returns `Object&lt;string, number&gt;`.

#### `SplitPane.sizesPx()`

The panes' sizes in px as drawn, by id.

Returns `Object&lt;string, number&gt;`.

#### `SplitPane.setSizes(sizes)`

Sets the shares by id (any numbers; they are scaled to add up to one); a pane left out keeps its share. No event.

| Parameter | Type | Meaning |
|---|---|---|
| `sizes` | `Object&lt;string, number&gt;` |  |

Returns `void`.

#### `SplitPane.pane(id)`

A pane's element, to fill or read.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `(HTMLElement\|null)`.

#### `SplitPane.getValue()`

The value is the shares by id.

Returns `Object&lt;string, number&gt;`.

#### `SplitPane.setValue(v)`

Sets the shares (as setSizes).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object&lt;string, number&gt;` |  |

Returns `void`.

#### `SplitPane.destroy()`

Takes the split out of its element (the panes' content stays in the page's hands: it is removed with the element).

Returns `void`.

## drishti_tabs.js

### class `Tabs`

Tabs. Events: change {value, previous}, close {value} (the tab is removed unless the listener's page keeps it by calling addTab again).

#### `new Tabs(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `TabsOptions` |  |

#### `Tabs.getValue()`

The open tab's id.

Returns `(string\|null)`.

#### `Tabs.setValue(id, tell)`

Opens a tab by id (a disabled or unknown id is ignored).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[tell=false]` | `boolean` | emit change |

Returns `void`.

#### `Tabs.panel(id)`

A tab's panel element.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `(HTMLElement\|null)`.

#### `Tabs.addTab(def, open)`

Adds a tab at the end (an existing id is replaced).

| Parameter | Type | Meaning |
|---|---|---|
| `def` | `TabDef` |  |
| `[open=false]` | `boolean` | open it |

Returns `void`.

#### `Tabs.removeTab(id, quiet)`

Removes a tab; when it was open the next enabled one (or the one before) opens.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[quiet=false]` | `boolean` | no change event for the tab that opens instead |

Returns `void`.

#### `Tabs.setBadge(id, badge)`

Changes a tab's badge (a count or word; empty removes it).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `badge` | `(string\|number)` |  |

Returns `void`.

## drishti_nav-list.js

### class `NavList`

A navigator. Events: change {value, item}, expand {id, open}, search {query, count}.

#### `new NavList(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `NavListOptions` |  |

#### `NavList.toggle(id, open)`

Opens or closes a branch (no argument: turns it).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` |  |

Returns `void`.

#### `NavList.getValue()`

The picked item's id.

Returns `(string\|null)`.

#### `NavList.setValue(id)`

Picks an item by id, without an event (its parents open).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `(string\|null)` |  |

Returns `void`.

#### `NavList.setItems(items)`

Replaces the items.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `NavItem[]` |  |

Returns `void`.

#### `NavList.setQuery(q)`

Sets the search words (the list filters; same as typing).

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

#### `NavList.focus()`

Moves the focus to the search field (or the list when there is none).

Returns `void`.

## drishti_file-drop.js

### class `FileDrop`

A file drop zone. Events: pick {file}, refused {name, reason}, progress {loaded, total, percent}, done {status, body}, cancel.

#### `new FileDrop(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `FileDropOptions` |  |

#### `FileDrop.take(file)`

Takes a file, as a drop does (a page that was handed one).

| Parameter | Type | Meaning |
|---|---|---|
| `file` | `File` |  |

Returns `boolean`: false when its type is not accepted.

#### `FileDrop.takeMany(items)`

Takes many files, as a drop or a folder choice does (multiple: true): the accepted ones are kept, the others refused one by one.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;{file: File, path: string}&gt;` | the files with their paths below the dropped folder |

Returns `number`: how many were accepted.

#### `FileDrop.sendMany(urlOf, headers)`

Sends the picked files one after another, each as the body of a POST to urlOf(item), the bar following the bytes of all of them. Resolves with each answer [{path, status, body}]; stops at the first failure.

| Parameter | Type | Meaning |
|---|---|---|
| `urlOf` | `function({file: File, path: string}): string` |  |
| `[headers]` | `Object&lt;string, string&gt;` |  |

Returns `Promise&lt;Array&lt;{path: string, status: number, body: *}&gt;&gt;`.

#### `FileDrop.send(url, headers)`

Sends the file as the body of a POST, streamed by the browser, the bar following.

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |
| `[headers]` | `Object&lt;string, string&gt;` |  |

Returns `Promise&lt;{status: number, body: *}&gt;`.

#### `FileDrop.showing(name, text)`

The file's line shown in place of the zone.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[text]` | `string` |  |

Returns `void`.

#### `FileDrop.setProgress(loaded, total)`

Moves the bar.

| Parameter | Type | Meaning |
|---|---|---|
| `loaded` | `number` |  |
| `total` | `number` |  |

Returns `void`.

#### `FileDrop.cancel()`

Stops a send under way and shows the zone again.

Returns `void`.

#### `FileDrop.clear()`

Back to the empty zone.

Returns `void`.

#### `FileDrop.setDisabled(on)`

Turns the zone off or on.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `FileDrop.destroy()`

Empties the host, stopping a send under way.

Returns `void`.

### `acceptedName(name, accept)`

True when a name ends with one of the endings (any case; no endings: every name).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[accept]` | `string[]` |  |

Returns `boolean`.

## drishti_switch.js

### class `Switch`

A switch. Events: change {value}.

#### `new Switch(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `SwitchOptions` |  |

#### `Switch.getValue()`

The value: on or off.

Returns `boolean`.

#### `Switch.setValue(v)`

Turns it on or off, without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `boolean` | on |

Returns `void`.

#### `Switch.setLabel(text)`

Changes the words beside the track.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | the words |

Returns `void`.

#### `Switch.setDisabled(off)`

Turns the switch off for use, or back on.

| Parameter | Type | Meaning |
|---|---|---|
| `off` | `boolean` | disabled |

Returns `void`.

#### `Switch.focus()`

Moves the focus to the switch.

Returns `void`.

## drishti_button.js

### class `Button`

A button. Events: click {event}, change {pressed} (a toggle flipped by a click).

#### `new Button(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | a &lt;button&gt; to draw on, or any element to hold a new one |
| `options` | `ButtonOptions` |  |

#### `Button.setLabel(text)`

The words on the button.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

#### `Button.getValue()`

The pressed state of a toggle (false for a button that is not one).

Returns `boolean`.

#### `Button.setValue(on)`

Sets the pressed state, without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `Button.setPressed(on)`

Sets the pressed state (aria-pressed), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `Button.setSelected(on)`

Sets the selected state of a tab (aria-selected), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `Button.setDisabled(off)`

Turns the button off for use, or back on.

| Parameter | Type | Meaning |
|---|---|---|
| `off` | `boolean` |  |

Returns `void`.

#### `Button.focus()`

Moves the focus to the button.

Returns `void`.

#### `Button.destroy()`

Takes the component off its element: the listeners stay on a &lt;button&gt; it drew on, so the button is left as it is.

Returns `void`.

### class `ButtonGroup`

A labelled row of buttons. Events: change {value} (mode single).

#### `new ButtonGroup(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `ButtonGroupOptions` |  |

#### `ButtonGroup.getValue()`

The pressed button's value (mode single).

Returns `string\|null`.

#### `ButtonGroup.setValue(v)`

Presses the button of a value, without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `string` |  |

Returns `void`.

### `button(doc, options)`

Makes a button element in one call.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `options` | `ButtonOptions` |  |

Returns `HTMLButtonElement`: the button; its Button is on .component.

## drishti_inputs-element.js

### `INPUT_ELEMENTS`

Every element of drishti-inputs and the class it draws.

### `registerInputElements(table, flags = {})`

Adds a library's elements to INPUT_ELEMENTS (it does not define them on a page).

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `Object&lt;string, Function&gt;` | element name -&gt; the class it draws |
| `[flags]` | `{always?: string[], native?: string[], form?: string[]}` | the names that draw on connect with no attributes, the one that takes `native`, and the form-associated ones (their component has getValue, setValue and may have formValue and validity) |

Returns `string[]`: the names it added.

### `installInputElements(root, names)`

What a library's `install` does for its elements: defines them on the page's registry (nothing happens without a document).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |
| `names` | `string[]` | the library's own elements |

Returns `void`.

### `defineInputElements(registry, win)`

Defines the elements (once each) on a registry.

| Parameter | Type | Meaning |
|---|---|---|
| `registry` | `CustomElementRegistry` |  |
| `win` | `Window` |  |

Returns `void`.

### `formEntry(v, name, FormDataCls)`

A component's value as a surrounding form submits it, the one rule for every form-associated input that has no formValue of its own: nothing (null, empty text, an empty list, false) is not submitted; true is "on" (as a checkbox); a list is one entry per item under the name; a picked option ({value, label}) is its value; a range ({from, to}) is "from/to" (an ISO 8601 interval); anything else is its text.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the component's getValue() |
| `name` | `string` | the element's name (the entries of a list go under it) |
| `FormDataCls` | `?Function` | the page's FormData (a list needs it; none: the items joined by commas) |

Returns `(?string\|FormData)`.

## drishti_index.js

### `install(root)`

Starts drishti-inputs-core in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-inputs-core

### `ButtonOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | the words |
| `[action]` | `string` | the action's name (data-action) |
| `[variant='plain']` | `('plain'\|'primary'\|'link'\|'bare')` | plain, primary, link or bare |
| `[pressed]` | `boolean` | a toggle's state (aria-pressed); absent: not a toggle |
| `[toggle=false]` | `boolean` | a click flips pressed (otherwise the caller sets it) |
| `[role]` | `string` | the button's role (tab, menuitem ...) |
| `[selected]` | `boolean` | aria-selected, for a tab |
| `[current]` | `boolean` | aria-current |
| `[title]` | `string` | the tooltip |
| `[disabled=false]` | `boolean` | the button cannot be pressed and is left out of the tab order |
| `[cls]` | `string` | extra classes |
| `[data]` | `Object&lt;string,string&gt;` | data-* attributes (without the prefix; letters, digits and - only, else left out) |
| `[attrs]` | `Object&lt;string,string&gt;` | other attributes (aria-controls, tabindex ...); null or undefined values are left out, and so is any name the kernel's attrAllowed refuses (on* handlers, style, src, srcdoc, formaction, names outside its allow-list) |
| `[onClick]` | `function(Event): void` | a click listener |

### `ButtonGroupOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | the group's name (aria-label) |
| `buttons` | `ButtonOptions[]` | each with a value (data-value) in data or action |
| `[mode='none']` | `('none'\|'single')` | single: exactly one button is pressed and a click moves it; none: the buttons are left alone |
| `[value]` | `string` | the pressed button's value in mode single (the value of a button is its data.value, else its action) |
| `[cls]` | `string` | extra classes on the group |

### `ComboboxOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `source` | `(Array&lt;(string\|number\|import('./drishti_inputs-dom.js').ChoiceOption)&gt;\|function(string, AbortSignal): Promise&lt;Array&gt;)` | the options, or a server search: (text, signal) to options |
| `[value]` | `({value: (string\|number\|boolean), label: string}\|'')` | the option picked at the start, as {value, label} |
| `[debounceMs=200]` | `number` | how long typing must pause before a server search is asked, in milliseconds |
| `[minChars=1]` | `number` | the fewest characters typed before the search is asked |
| `[cacheSize=50]` | `number` | recent answers kept by query (0: every search asks again) |
| `[allowFree=false]` | `boolean` | typed text that is not an option is a value of its own |
| `[label]` | `string` | the field's accessible name |
| `[placeholder]` | `string` | the words shown while the field is empty |
| `[renderOption]` | `function(Object, HTMLElement): void` | draws an option's content |
| `[input]` | `HTMLInputElement` | a field of the page to use (wrapped in place) instead of a new one |
| `[suggest=false]` | `boolean` | suggestions only: the field's text is the page's; Enter and Escape with the list closed are not taken |

### `PickerItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[detail]` | `string` | muted words after the label (a hierarchy's levels: Division › Desk › Book) |
| `[icon]` | `string` | a mark before it (⋔ a hierarchy, Σ a measure, Aa a text field) |
| `[note]` | `string` | words on the right (in Rows, above the scope) |
| `[checked]` | `boolean` | its check (undefined: no check) |
| `[disabled]` | `boolean` | shown off; why says the reason |
| `[why]` | `string` |  |
| `[children]` | `PickerItem[]` | shown when it is open |
| `[open]` | `boolean` | its children shown at first |

### `PickerGroup` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `items` | `PickerItem[]` |  |
| `[collapsed]` | `boolean` | closed at first (More fields) |
| `[columns]` | `boolean` | two columns of items (short labels) |

### `FileDropOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label='Drop a file here']` | `string` | the words on the zone |
| `[hint]` | `string` | the second line (default: the accepted types) |
| `[accept]` | `string[]` | name endings taken ('.jsonl', '.tar.gz'); none: any file |
| `[disabled=false]` | `boolean` | nothing can be dropped or picked |
| `[multiple=false]` | `boolean` | many files (and folders, dropped or chosen) in one go: pick carries {files: [{file, path}]}, sendMany() sends them one after another |

### `JsonValue` : `*`

A server's answer to an upload, parsed: any JSON value (null when it is not JSON).

### `ChoiceOption` : `Object`

One choice of a list, given whole.

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `(string\|number\|boolean)` | what is picked (default: the label) |
| `[label]` | `string` | the words shown (default: the value) |
| `[detail]` | `string` | a second line of words, searched too |
| `[group]` | `string` | the heading it sits under |
| `[disabled]` | `boolean` | cannot be picked |

### `MultiSelectOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `options` | `Array&lt;(string\|number\|import('./drishti_inputs-dom.js').ChoiceOption)&gt;` | the choices: plain values or {value, label, detail, group, disabled} |
| `[value]` | `(Array&lt;(string\|number\|boolean)&gt;\|'')` | the picked values |
| `[maxChips=3]` | `number` | chips shown before "+N" |
| `[max]` | `number` | the most that may be picked |
| `[selectAll=true]` | `boolean` | the Select all and Clear buttons |
| `[label]` | `string` | the field's accessible name |
| `[placeholder='Any']` | `string` | the words shown while nothing is picked |

### `NavItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[detail]` | `string` | a second line of words, searched too |
| `[keywords]` | `string` | words searched but never shown (synonyms, ids, the long text of a catalogue entry) |
| `[group]` | `string` | the heading it sits under (top-level items) |
| `[children]` | `NavItem[]` | makes it a branch |
| `[disabled]` | `boolean` |  |

### `NavListOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `items` | `NavItem[]` | the entries of the list, each with an id, a label and optional detail, group and children |
| `[value]` | `string` | the picked item's id |
| `[search=true]` | `boolean` | show the search field |
| `[placeholder]` | `string` | the search field's words |
| `[empty]` | `string` | the words when nothing matches |
| `[label]` | `string` | names the list (aria-label) |
| `[expanded=false]` | `boolean` | branches start open |

### `SelectOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[options]` | `Array&lt;(string\|number\|import('./drishti_inputs-dom.js').ChoiceOption)&gt;` | default: the host's &lt;option&gt; and &lt;optgroup&gt; children |
| `[value]` | `?(string\|number\|boolean)` | the value picked (default: the option marked selected, else the first enabled option; null with placeholder) |
| `[label]` | `string` | the control's accessible name |
| `[placeholder]` | `string` | the words while nothing is picked (and nothing is picked at first) |
| `[search='auto']` | `(boolean\|string)` | the search field in the open list: true, false, or auto (more than searchMin options) |
| `[searchMin=8]` | `number` | the number of options above which search=auto shows the search field |
| `[name]` | `string` | the field's name in a form: &lt;drishti-select&gt; is the field itself; a plain element gets a hidden input of this name |
| `[disabled=false]` | `boolean` | the control cannot be opened or changed |
| `[renderOption]` | `function(Object, HTMLElement): void` | draws an option's content |
| `[native=false]` | `boolean` | a change also fires input and change on the host, as a native select's did (a page's own listeners and delegated handlers keep working); selectElement turns it on, and so does the attribute native on a page's &lt;drishti-select&gt; |

### `SplitPaneDef` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[id]` | `string` | the pane's name (default pane&lt;n&gt;) |
| `[content]` | `(HTMLElement\|string)` | an element put into the pane, or text |
| `[size]` | `number` | its starting share (a number; shares are scaled to add up to one; default: equal) |
| `[min=80]` | `number` | its smallest size in px |
| `[max]` | `number` | its largest size in px |
| `[label]` | `string` | what the separator before it resizes (aria-label), default "Resize &lt;previous&gt; and &lt;this&gt;" |

### `SplitPaneOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[direction='horizontal']` | `('horizontal'\|'vertical')` | horizontal puts the panes side by side |
| `panes` | `SplitPaneDef[]` | at least two |
| `[persistKey]` | `string` | remember the sizes in local storage under this key |
| `[step=10]` | `number` | px one arrow key moves a separator |
| `[label]` | `string` | names the group (aria-label) |

### `SwitchOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | the words beside the track |
| `[help]` | `string` | what the switch does, on its ? (title and aria-description) |
| `[value=false]` | `boolean` | on or off |
| `[disabled=false]` | `boolean` | the switch cannot be turned |

### `TabDef` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[content]` | `(HTMLElement\|string\|function(): (HTMLElement\|string))` | the panel: an element, text or a function called the first time it opens |
| `[badge]` | `(string\|number)` | a small count or word beside the label |
| `[disabled]` | `boolean` |  |
| `[closable]` | `boolean` |  |

### `TabsOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `tabs` | `TabDef[]` | the tabs in order, each with an id, a label and its content |
| `[value]` | `string` | the open tab's id (default the first enabled one) |
| `[orientation='horizontal']` | `('horizontal'\|'vertical')` | tabs in a row (horizontal) or in a column (vertical), which also picks the arrow keys that move |
| `[manual=false]` | `boolean` | arrows only move the focus; Enter or Space opens |
| `[label]` | `string` | names the tablist |

### `TreePickerOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `nodes` | `import('./drishti_tree.js').TreeNode[]` | the roots (with children, or hasChildren for the loader) |
| `[loadChildren]` | `function(Object): Promise&lt;Array&gt;` | a node's children from the server, the first time it opens |
| `[search]` | `function(string): Promise&lt;Array&lt;{node: Object, path: Object[]}&gt;&gt;` | search on the server (else the loaded levels) |
| `[multiple=true]` | `boolean` | several nodes may be ticked; false lets one be picked |
| `[value]` | `string[]` | the checked ids (compact: a node stands for everything under it) |
| `[inline=false]` | `boolean` | the tree in the page rather than in a panel |
| `[label]` | `string` | the field's accessible name |
| `[placeholder='Everything']` | `string` | the words when nothing is checked |

### `TreeNode` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | unique across the tree |
| `label` | `string` |  |
| `[detail]` | `string` | words after the label (a count, a code) |
| `[children]` | `TreeNode[]` | the children when known |
| `[hasChildren]` | `boolean` | the node has children the loader brings (lazy) |
| `[disabled]` | `boolean` |  |

### `TreeRow` : `Object`

A visible row of the tree.

| Name | Type | Meaning |
|---|---|---|
| `node` | `TreeNode` |  |
| `depth` | `number` | 0 for the roots |
| `branch` | `boolean` | whether it has (or may have) children |
| `expanded` | `boolean` |  |
| `state` | `('checked'\|'mixed'\|'unchecked')` |  |
| `status` | `?string` | 'loading' or the error's words while its children are asked for |
| `match` | `boolean` | whether it matched the search |

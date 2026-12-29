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

# drishti-modules

The module model's parts: the module switcher, My modules cards, the Admin tabs, drawer and node strip, the first-run setup and checklist, and the honest 'not available yet' state

Bundle `elements/drishti-modules/drishti_modules.js`, global `Drishti.elements.modules`, declarations `elements/drishti-modules/drishti-modules.d.ts`; layer 1, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 32,103 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |

## drishti_module-model.js

### `NOT_AVAILABLE`

The sentence every part of the module model shows where its server side is not built yet.

### `familyOf(m)`

The family of an entry, lower case, or {@link OTHER_FAMILY}.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `ModuleEntry` |  |

Returns `string`.

### `matchesText(m, text)`

Whether an entry answers a typed filter: every word of the text is found in its id, title, family or about (case ignored). An empty text matches everything.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `ModuleEntry` |  |
| `text` | `string` |  |

Returns `boolean`.

### `groupByFamily(entries, filter)`

The entries grouped by family, the first families first, the others alphabetical, each group's entries by title.

| Parameter | Type | Meaning |
|---|---|---|
| `entries` | `ModuleEntry[]` |  |
| `[filter]` | `string` | a typed filter |

Returns `Array&lt;{family: string, modules: ModuleEntry[]}&gt;`.

### `moduleWord(id, on)`

The text a person types to change a module for themselves (the word MODULE, the server runs it).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[on]` | `boolean` | true ON, false OFF, absent: the module's landing |

Returns `string`.

### `switchRefusal(m, selfService, note)`

Why a card's switch cannot be used, in a sentence, or null when it can.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `ModuleEntry` |  |
| `selfService` | `boolean` | whether people may switch modules for themselves here |
| `[note]` | `string` | a sentence that takes every switch away (the server cannot store a person's activation yet) |

Returns `?string`.

### `switcherSections(lenses, modules, filter)`

The entries the dropdown lists: lenses first (flagged), then the person's active modules by family; each with the address to open.

| Parameter | Type | Meaning |
|---|---|---|
| `lenses` | `Array&lt;{id: string, title: string, href: string, current?: boolean}&gt;` |  |
| `modules` | `ModuleEntry[]` |  |
| `[filter]` | `string` |  |

Returns `Array&lt;{heading: string, items: Array&lt;{kind: string, id: string, title: string, href: ?string, current: boolean, pinned: boolean}&gt;}&gt;`.

## drishti_module-switcher.js

### class `ModuleSwitcher`

The module switcher: a trigger button and a menu with a filter field, the lenses and the person's active modules by family, and My modules.

#### `new ModuleSwitcher(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `SwitcherOptions` |  |

#### `ModuleSwitcher.setData(o)`

Replaces what the switcher shows.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `SwitcherOptions` |  |

Returns `void`.

#### `ModuleSwitcher.draw()`

Draws the list for the current filter.

Returns `void`.

#### `ModuleSwitcher.activate(i)`

Makes one option the active one.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `void`.

#### `ModuleSwitcher.open()`

Opens the list with the filter focused.

Returns `void`.

#### `ModuleSwitcher.close(back)`

Closes the list.

| Parameter | Type | Meaning |
|---|---|---|
| `[back]` | `boolean` | return the focus to the control |

Returns `void`.

#### `ModuleSwitcher.toggle()`

Opens it when closed, closes it when open.

Returns `void`.

#### `ModuleSwitcher.destroy()`

Takes the switcher off the page's listeners.

Returns `void`.

### `bindSwitcherKey(doc, sw)`

Binds Ctrl+K (Cmd+K on a Mac) on a document to open a switcher with its filter focused. Returns the function that takes the key off.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `sw` | `ModuleSwitcher` |  |

Returns `function(): void`.

## drishti_module-cards.js

### class `ModuleCards`

My modules: the cards, a filter, a status line and the switch on each card.

#### `new ModuleCards(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `CardsOptions` |  |

#### `ModuleCards.setModules(modules, o)`

Replaces the modules shown.

| Parameter | Type | Meaning |
|---|---|---|
| `modules` | `import('./drishti_module-model.js').ModuleEntry[]` |  |
| `[o]` | `{selfService: boolean}` |  |

Returns `void`.

#### `ModuleCards.say(text, bad)`

Says a sentence in the status line.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[bad]` | `boolean` | an error |

Returns `void`.

#### `ModuleCards.draw()`

Draws the cards for the modules and the filter.

Returns `void`.

#### `ModuleCards.toggle(m, on, sw, thenOpen)`

Switches one module through the host and says what came back.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `import('./drishti_module-model.js').ModuleEntry` |  |
| `on` | `boolean` |  |
| `sw` | `HTMLElement` |  |
| `[thenOpen]` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

## drishti_module-admin.js

### class `ModuleTabs`

A tab strip over panels (the ARIA tab pattern: Left, Right, Home, End move, the panel of the selected tab is shown).

#### `new ModuleTabs(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{tabs: TabSpec[], active?: string, onChange?: function(string): void, label?: string}` |  |

#### `ModuleTabs.select(id, quiet)`

Selects a tab.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[quiet]` | `boolean` | no change event |

Returns `void`.

### class `ModuleDrawer`

The per-module drawer: a side panel (not modal) with sections, a switch action with a required reason, and a close button.

#### `new ModuleDrawer(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `{onClose?: function(): void, onSwitch?: function(string, boolean, string): Promise&lt;(string\|undefined)&gt;}` | onSwitch(id, on, reason) |

#### `ModuleDrawer.show(m)`

Shows a module.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `{id: string, title: string, enabled: boolean, subtitle?: string, sections: DrawerSection[], canSwitch?: boolean}` |  |

Returns `void`.

#### `ModuleDrawer.say(text, bad)`

Says a sentence in the drawer.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[bad]` | `boolean` |  |

Returns `void`.

#### `ModuleDrawer.hide()`

Hides the drawer.

Returns `void`.

### `nodeStrip(doc, o)`

The per-node summary strip: one chip per node (its name, a "this node" mark, its fingerprint, agree or differs) and the cluster's sentence.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{nodes: Array&lt;{id: string, self?: boolean, routable?: boolean, fingerprint?: string, agrees?: boolean}&gt;, summary?: string}` |  |

Returns `HTMLElement`.

### `unavailableState(doc, o)`

The state a part shows where the server cannot answer yet: one sentence, what it needs and the endpoint it will read, so an administrator knows what is missing and nothing is invented.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{title: string, needs?: string, endpoint?: string, work?: string}` |  |

Returns `HTMLElement`.

## drishti_first-run.js

### `guidedSetup(doc, o)`

The four-step strip of the guided setup.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{steps: SetupStep[], onStep?: function(string): void}` |  |

Returns `HTMLElement`.

### `firstRunChecklist(doc, o)`

The checklist card of the empty Home: a title, how far, and the items in order (done ones struck, the first open one marked next).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{title: string, intro?: string, items: ChecklistItem[]}` |  |

Returns `HTMLElement`.

### `emptyShell(doc, o)`

The empty state of the Shell: a name, one headline and what to do, with the actions as links.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{title: string, body: string, actions?: Array&lt;{label: string, href: string, primary?: boolean}&gt;}` |  |

Returns `HTMLElement`.

## drishti_index.js

### `install(root)`

Starts drishti-modules in a page: the parts under window.Drishti.Modules.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-modules

### `SetupStep` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | place, add, grant or check |
| `title` | `string` |  |
| `about` | `string` | the sentence under the title |
| `state` | `('done'\|'current'\|'todo'\|'unavailable')` |  |

### `ChecklistItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `text` | `string` |  |
| `[done]` | `boolean` |  |
| `[href]` | `string` | where the item goes |
| `[run]` | `function(): void` | or what it does |
| `[unavailable]` | `boolean` | the server part is not built yet |

### `TabSpec` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[count]` | `(number\|string)` | a chip beside the label |
| `panel` | `HTMLElement` | what the tab shows |

### `DrawerSection` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `title` | `string` |  |
| `[rows]` | `Array&lt;[string, (string\|Node)]&gt;` | label and value |
| `[node]` | `Node` | a ready part instead of rows |

### `CardsOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[modules]` | `import('./drishti_module-model.js').ModuleEntry[]` |  |
| `[selfService]` | `boolean` | default true |
| `[focus]` | `string` | a module id to mark (Activate and open) |
| `[onToggle]` | `function(import('./drishti_module-model.js').ModuleEntry, boolean): Promise&lt;(string\|{text: string})&gt;` |  |
| `[onOpen]` | `function(import('./drishti_module-model.js').ModuleEntry): void` | opens the module's landing (the host decides how) |
| `[switchNote]` | `string` | a sentence that disables every switch and is shown as their reason (the server side of switching is not built) |
| `[adminHref]` | `string` | where an administrator manages modules (the link is drawn when given) |

### `ModuleEntry` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the module id (the word MODULE takes it) |
| `title` | `string` |  |
| `[about]` | `string` |  |
| `[family]` | `string` | one lower-case word (energy, cross-domain) |
| `[landing]` | `?string` | the address its landing opens, or null |
| `[active]` | `boolean` | in the person's Drishti now |
| `[pinned]` | `boolean` | part of the application: stays on |
| `[requires]` | `string[]` | ids of the modules it needs |

### `SwitcherOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[current]` | `{title: string, kind?: string}` | what the control shows (default: "No module yet") |
| `[lenses]` | `Array&lt;{id: string, title: string, href?: string, current?: boolean}&gt;` |  |
| `[modules]` | `import('./drishti_module-model.js').ModuleEntry[]` | the person's modules (the active ones are listed) |
| `[onPick]` | `function({kind: string, id: string, title: string, href: ?string}): void` | a lens or a module was chosen |
| `[onMine]` | `function(): void` | "My modules" was chosen |
| `[mineLabel]` | `string` | default "My modules" |
| `[note]` | `string` | one quiet sentence under the list (the host says why the person's modules are missing) |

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

# drishti-kits

The framework kits: a typed component for every custom element in React and Vue 3 (each a part, loaded only when used), a typed standalone directive in Angular and a typed component in Svelte 5 (each a typed entry the application's build compiles), grid cells and editors from a React or Vue component, a Svelte action, and the one binding plain pages use (no framework shipped)

Bundle `elements/drishti-kits/drishti_kits.js`, global `Drishti.elements.kits`, declarations `elements/drishti-kits/drishti-kits.d.ts`; layer 0, stability [stable](../POLICY.md#stability-tiers), since 5.0.0, bundle 28,887 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

## drishti_kits-table.js

### `KIT_ELEMENTS` : `Array&lt;KitElement&gt;`

One row per custom element, by tag.

## drishti_kits-bind.js

### `KIT_RESERVED`

The names a kit never forwards to the element: the framework's own and the ones each kit passes to the markup itself.

### `KIT_PASSED`

Plain HTML attributes a kit passes to the element as they are, with primitive values only (data-* and aria-* too).

### `passedAttributes(values)`

The plain attributes a kit component gives the element it draws besides the element's own: style, and data-*, aria-* and the plain HTML attributes of KIT_PASSED with primitive values. The React and Svelte kits both draw them this way.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Object` |  |

Returns `Object&lt;string, *&gt;`.

### `kitElement(tag)`

The kit table's row of a tag, or null when Elements defines no such element.

| Parameter | Type | Meaning |
|---|---|---|
| `tag` | `string` |  |

Returns `?KitElement`.

### `camelName(name)`

The camelCase form of a kebab name (as-of: asOf).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

### `kebabName(name)`

The kebab form of a camelCase name (cellClicked: cell-clicked).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

### `handlerName(event)`

The handler name a kit gives a DOM event (drishti:cell-clicked: onCellClicked; elements-view:painted: onPainted).

| Parameter | Type | Meaning |
|---|---|---|
| `event` | `string` |  |

Returns `string`.

### `handlerEvent(handler, spec)`

The DOM event a handler name stands for on an element: the element's own event of that handler name when it has one, else drishti:kebab-name (onCellClicked: drishti:cell-clicked). Null when the name is no handler name.

| Parameter | Type | Meaning |
|---|---|---|
| `handler` | `string` |  |
| `[spec]` | `?KitElement` |  |

Returns `?string`.

### `sortValues(values, spec)`

Sorts a flat set of values for one element: listeners (by DOM event), properties and attributes (by attribute name). Reserved names and values that are none of the three are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Object` |  |
| `spec` | `?KitElement` |  |

Returns `{on: Object&lt;string, Function&gt;, props: Object&lt;string, *&gt;, attrs: Object&lt;string, *&gt;}`.

### `attributeText(value)`

The text an attribute value is written as: true as present (''), false, null and undefined as absent (null), anything else as its string.

| Parameter | Type | Meaning |
|---|---|---|
| `value` | `*` |  |

Returns `?string`.

### `markupAttributes(values, spec)`

The attributes a kit writes into the markup when it draws the element (so a server-drawn page has them, and an attribute the element reads once is there when it joins the page): the element's attributes among the values, by attribute name, with their text.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Object` |  |
| `spec` | `?KitElement` |  |

Returns `Object&lt;string, string&gt;`.

### `bindElement(el, values, opts)`

Binds one Elements custom element to a flat set of values, the way every kit does: onName functions (onCellClicked) listen to drishti:kebab-name (drishti:cell-clicked) and are called with (detail, event); properties are set only when they changed (by identity), after the element is defined, so a value given before the library loaded is not hidden from the element's own setter; attributes are written only when their text changed, and one the binding wrote is taken off again when its value goes away; className (space-separated) adds its classes and takes off only those it added before, so the classes an element gives itself stay. run wraps each handler call (Angular's NgZone.run).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `Element` | the element |
| `[values]` | `Object` | the first values |
| `[opts]` | `{tag?: string, run?: Function}` | tag: the element's tag when el has no localName |

Returns `KitBinding`.

## drishti_kits-action.js

### `elementAction(node, values)`

A Svelte action: a drishti-grid tag with use:elementAction={{ options, layout: 'terminal', onCellClicked }}. The values are those of bindElement.

| Parameter | Type | Meaning |
|---|---|---|
| `node` | `Element` |  |
| `[values]` | `Object` |  |

Returns `{update: function(Object): void, destroy: function(): void}`.

### `svelteValues(props)`

The values a Svelte component binds, as a new plain object (so the action sees each change): its props as they are, with class as className (the binding adds and takes off its classes, so the classes an element gives itself stay).

| Parameter | Type | Meaning |
|---|---|---|
| `props` | `Object` |  |

Returns `Object`.

### `svelteMarkup(tag, values)`

The attributes a Svelte component writes on the tag it draws (in the server's markup too): the element's own attributes among the values, and style, data-*, aria-* and the plain HTML attributes (the same as the React kit's markup).

| Parameter | Type | Meaning |
|---|---|---|
| `tag` | `string` |  |
| `values` | `Object` |  |

Returns `Object&lt;string, *&gt;`.

### `svelteHeaderRenderer(svelte, Component)`

A grid column's headerRenderer that draws a Svelte 5 component in the place of the heading's words, with props {label, column, sort}: { field: 'pnl', headerRenderer: svelteHeaderRenderer({ mount, unmount }, PnlHeader) }. The heading keeps its sort mark, menu button and resize edge. Menus: hostMenu(() =&gt; menu) of @drishti/elements/kits reads a $state object anew at each opening.

| Parameter | Type | Meaning |
|---|---|---|
| `svelte` | `{mount: Function, unmount: Function}` | mount and unmount of svelte |
| `Component` | `*` | a Svelte 5 component |

Returns `function(KitHeaderContext): Node`.

## drishti_kits-cells.js

### `CELL_SWEEP_MS`

How often (ms) the cells' and headings' components are looked at while any is up.

### `componentCell(mount)`

A column's cellRenderer from a mount function: each call draws the component into a new span with props {value, text, row, pinned}; a span that has left the page has its component taken down. sweep() looks now (a test's or a host's call).

| Parameter | Type | Meaning |
|---|---|---|
| `mount` | `KitMount` |  |

Returns `{render: function(KitCellContext): Node, sweep: function(): number, count: function(): number}`: render is the cellRenderer.

### `componentHeader(mount)`

A column's headerRenderer from a mount function: each call draws the component into a new span with props {label, column, sort}, in the place of the heading's words (the heading keeps its sort mark, menu button and resize edge); a span that has left the page has its component taken down.

| Parameter | Type | Meaning |
|---|---|---|
| `mount` | `KitMount` |  |

Returns `{render: function(KitHeaderContext): Node, sweep: function(): number, count: function(): number}`: render is the headerRenderer.

### `componentEditor(mount)`

A host editor of the grid (a factory for its editors option) from a mount function: the component is drawn into the editor's box with props {value, row, column, label, initial, commit, cancel, setValue}; setValue(v) gives the value getValue answers when the grid saves (commit saves and closes). destroy takes the component down.

| Parameter | Type | Meaning |
|---|---|---|
| `mount` | `KitMount` |  |

Returns `function(KitEditorContext): {getValue: function(): *, destroy: function(): void}`.

## drishti_kits-menu.js

### `hostMenu(source, call)`

The grid's menuItems option from the host's items, read again each time a menu opens: { columns, menuItems: hostMenu(() =&gt; state.items) }.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `(KitMenuItems\|function(): KitMenuItems)` | the items, or a function answering the newest |
| `[call]` | `function(function(): *): *` | runs each callback (default: calls it), e.g. inside Angular's zone |

Returns `{column: Array&lt;KitMenuItem&gt;, cell: Array&lt;KitMenuItem&gt;}`.

## drishti_kits-react.js

### `reactMarkup(props, spec, ref)`

The props a React component gives the element it draws: the ref, the element's attributes among the props (true as present, false or null left out), style, and data-*, aria-* and the plain HTML attributes with primitive values (passedAttributes). className is not among them: the binding adds and takes off its classes, so React never overwrites the classes the element gives itself.

| Parameter | Type | Meaning |
|---|---|---|
| `props` | `Object` |  |
| `spec` | `?KitElement` |  |
| `ref` | `Object` |  |

Returns `Object`.

### `reactComponent(React, tag, contractOf)`

The React component of one custom element (its tag, or the tag a page registered it under with define({ tag })). Props: the element's attributes (camelCase or as written: asOf or as-of) and properties, onName handlers called with (detail, event), className, style, id, data-* and aria-*. The ref is the element (ref.current.grid, .chart ... once onReady fired).

| Parameter | Type | Meaning |
|---|---|---|
| `React` | `{createElement: Function, forwardRef: Function, useRef: Function, useEffect: Function, useImperativeHandle: Function}` |  |
| `tag` | `string` |  |
| `[contractOf]` | `string` | the tag whose contract to use when tag is another name for it |

Returns `Function`.

### `reactKit(React)`

Every Elements custom element as a React component, by its component name (DrishtiGrid, DrishtiChart, DrishtiSelect, ElementsView ...), and component(tag) for another tag. React is the application's own copy.

| Parameter | Type | Meaning |
|---|---|---|
| `React` | `{createElement: Function, forwardRef: Function, useRef: Function, useEffect: Function, useImperativeHandle: Function}` |  |

Returns `Object&lt;string, Function&gt;`.

### `reactCellRenderer(React, dom, Component)`

A grid column's cellRenderer that draws a React component in each cell, with props {value, text, row, pinned}: { field: 'pnl', cellRenderer: reactCellRenderer(React, { createRoot }, PnlCell) }. Keep the component small: it is drawn once per cell shown.

| Parameter | Type | Meaning |
|---|---|---|
| `React` | `{createElement: Function}` |  |
| `dom` | `{createRoot: Function, flushSync?: Function}` | createRoot of react-dom/client (flushSync of react-dom is not used here) |
| `Component` | `*` | a React component |

Returns `function(KitCellContext): Node`.

### `reactCellEditor(React, dom, Component)`

A grid host editor that draws a React component, with props {value, row, column, label, initial, commit, cancel, setValue}: the grid's option editors: { desk: reactCellEditor(React, { createRoot, flushSync }, DeskEditor) } and the column's editor: 'desk'. The component calls setValue as the value changes and commit() to save; flushSync (of react-dom), when given, draws it before the grid gives it focus.

| Parameter | Type | Meaning |
|---|---|---|
| `React` | `{createElement: Function}` |  |
| `dom` | `{createRoot: Function, flushSync?: Function}` |  |
| `Component` | `*` | a React component |

Returns `function(KitEditorContext): {getValue: function(): *, destroy: function(): void}`.

### `reactHeaderRenderer(React, dom, Component)`

A grid column's headerRenderer that draws a React component in the place of the heading's words, with props {label, column, sort}: { field: 'pnl', headerRenderer: reactHeaderRenderer(React, { createRoot }, PnlHeader) }. The heading keeps its sort mark, menu button and resize edge; a control of the component that should not sort the column stops its click (event.stopPropagation()).

| Parameter | Type | Meaning |
|---|---|---|
| `React` | `{createElement: Function}` |  |
| `dom` | `{createRoot: Function}` | createRoot of react-dom/client |
| `Component` | `*` | a React component |

Returns `function(KitHeaderContext): Node`.

### `useHostMenu(React, items)`

A React hook: the grid's menuItems option from the component's items, read again each time a menu opens, so the newest state, props and callbacks are what the menus show and run; the answer stays the same object across renders. const menuItems = useHostMenu(React, { column: [{ label: 'Chart this column', icon: '📈', run: (ctx) =&gt; chart(ctx.column), visible: (ctx) =&gt; numeric(ctx.column) }] }).

| Parameter | Type | Meaning |
|---|---|---|
| `React` | `{useRef: Function}` |  |
| `items` | `KitMenuItems` |  |

Returns `{column: Array&lt;KitMenuItem&gt;, cell: Array&lt;KitMenuItem&gt;}`.

## drishti_kits-vue.js

### `vueEventName(event)`

The name a Vue component emits a DOM event under (drishti:cell-clicked: cell-clicked).

| Parameter | Type | Meaning |
|---|---|---|
| `event` | `string` |  |

Returns `string`.

### `vueComponent(Vue, tag, opts)`

The Vue 3 component of one custom element. events: the DOM events to emit (default: the element's own, from the contract), each given as a DOM event name (drishti:cell-clicked) or a camelCase event name (cellClicked). The component exposes element().

| Parameter | Type | Meaning |
|---|---|---|
| `Vue` | `{defineComponent: Function, h: Function, ref: Function, onMounted: Function, onBeforeUnmount: Function, watch: Function}` |  |
| `tag` | `string` |  |
| `[opts]` | `{events?: Array&lt;string&gt;, contractOf?: string}` |  |

Returns `Object`.

### `vueKit(Vue)`

Every Elements custom element as a Vue 3 component, by its component name, and component(tag, opts) for another tag or another event list. Register them with app.component(name, kit[name]) or import them where used.

| Parameter | Type | Meaning |
|---|---|---|
| `Vue` | `{defineComponent: Function, h: Function, ref: Function, onMounted: Function, onBeforeUnmount: Function, watch: Function}` |  |

Returns `Object&lt;string, Object&gt;`.

### `vueCellRenderer(Vue, Component, opts)`

A grid column's cellRenderer that draws a Vue component in each cell, with props {value, text, row, pinned}: { field: 'pnl', cellRenderer: vueCellRenderer(Vue, PnlCell, { app }) }. Keep the component small: it is drawn once per cell shown.

| Parameter | Type | Meaning |
|---|---|---|
| `Vue` | `{h: Function, render: Function}` |  |
| `Component` | `*` | a Vue component |
| `[opts]` | `{app?: Object}` | app: the application whose context the cells share |

Returns `function(KitCellContext): Node`.

### `vueCellEditor(Vue, Component, opts)`

A grid host editor that draws a Vue component, with props {value, row, column, label, initial, commit, cancel, setValue}: the grid's option editors: { desk: vueCellEditor(Vue, DeskEditor) } and the column's editor: 'desk'. The component calls setValue as the value changes and commit() to save.

| Parameter | Type | Meaning |
|---|---|---|
| `Vue` | `{h: Function, render: Function}` |  |
| `Component` | `*` | a Vue component |
| `[opts]` | `{app?: Object}` | app: the application whose context the editor shares |

Returns `function(KitEditorContext): {getValue: function(): *, destroy: function(): void}`.

### `vueHeaderRenderer(Vue, Component, opts)`

A grid column's headerRenderer that draws a Vue component in the place of the heading's words, with props {label, column, sort}: { field: 'pnl', headerRenderer: vueHeaderRenderer(Vue, PnlHeader, { app }) }. The heading keeps its sort mark, menu button and resize edge.

| Parameter | Type | Meaning |
|---|---|---|
| `Vue` | `{h: Function, render: Function}` |  |
| `Component` | `*` | a Vue component |
| `[opts]` | `{app?: Object}` | app: the application whose context the headings share |

Returns `function(KitHeaderContext): Node`.

### `vueHostMenu(Vue, source)`

The grid's menuItems option from a ref, a reactive object or a getter of the items, read again each time a menu opens: menuItems: vueHostMenu(Vue, () =&gt; ({ cell: [{ label: 'Open the trade', run: (ctx) =&gt; open(ctx.rowId), disabled: () =&gt; !canOpen.value }] })).

| Parameter | Type | Meaning |
|---|---|---|
| `Vue` | `{unref: Function, toValue?: Function}` |  |
| `source` | `*` | a ref, a reactive object or a function answering the items (KitMenuItems) |

Returns `{column: Array&lt;KitMenuItem&gt;, cell: Array&lt;KitMenuItem&gt;}`.

## Types of drishti-kits

### `KitElement` : `Object`

One custom element's contract as the kits read it (a row of the generated table).

| Name | Type | Meaning |
|---|---|---|
| `tag` | `string` | the tag name |
| `name` | `string` | the component name the kits give it (PascalCase of the tag) |
| `library` | `string` | the library whose install defines it |
| `attributes` | `Array&lt;string&gt;` | the attributes it watches or reads, not counting those that are also properties |
| `properties` | `Array&lt;string&gt;` | the properties a kit sets |
| `methods` | `Array&lt;string&gt;` | its public methods |
| `events` | `Array&lt;string&gt;` | the DOM events it sends (a name ending in a placeholder in angle brackets is a family) |

### `KitBinding` : `Object`

A binding of one element: set gives it the next values, release takes every listener off.

| Name | Type | Meaning |
|---|---|---|
| `set` | `function(Object): void` | applies a changed set of values |
| `release` | `function(): void` | takes the listeners off (the element keeps its last properties and attributes) |

### `KitMount`

A mount function: draws a component into host with these props; answers the function that takes it down.

| Name | Type | Meaning |
|---|---|---|
| `host` | `Element` |  |
| `props` | `Object` |  |

### `KitCellContext` : `Object`

The context the grid gives a column's cellRenderer.

| Name | Type | Meaning |
|---|---|---|
| `value` | `*` | the cell's value |
| `text` | `string` | the value as the grid shows it |
| `row` | `Object` | the row's data |
| `doc` | `Document` | the grid's document |
| `[pinned]` | `*` | the pinned row's place, for a pinned row |

### `KitEditorContext` : `Object`

The context the grid gives a host editor (its editors option).

| Name | Type | Meaning |
|---|---|---|
| `host` | `Element` | where the editor draws |
| `value` | `*` | the cell's value |
| `[row]` | `Object` | the row's data |
| `column` | `Object` | the column |
| `label` | `string` | the accessible name (the column and the row) |
| `[initial]` | `string` | the key that started editing, when one did |
| `commit` | `function(): void` | saves the value and closes the editor |
| `cancel` | `function(): void` | closes the editor without saving |

### `KitHeaderContext` : `Object`

The context the grid gives a column's headerRenderer.

| Name | Type | Meaning |
|---|---|---|
| `column` | `Object` | the column (its id, field, header, type and the rest of its definition) |
| `label` | `string` | the heading's words |
| `sort` | `(string\|null)` | 'asc', 'desc' or null |
| `doc` | `Document` | the grid's document |

### `KitMenuContext` : `Object`

The menu's context: for the column menu {column, header}; for the cell menu {row, rowId, column, at}.

| Name | Type | Meaning |
|---|---|---|
| `column` | `string` | the column's id |
| `[header]` | `string` | the column's heading (the column menu) |
| `[row]` | `number` | the row's place (the cell menu) |
| `[rowId]` | `*` | the row's id (the cell menu) |
| `[at]` | `{x: number, y: number}` | where the menu opened (the cell menu) |

### `KitMenuItem` : `Object`

One item of the host's menu: the grid's own item shape. run is the action; disabled and visible are a value or a function of the menu's context (an item whose visible answers false is left out; one whose disabled answers true is drawn and cannot be chosen, why says why); an item with items opens a submenu; {sep: true} is a line.

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | the words |
| `[icon]` | `string` | a short mark drawn before the words (a character or an emoji) |
| `[key]` | `string` | the key shown beside the words |
| `[run]` | `function(KitMenuContext): void` | what choosing it does |
| `[disabled]` | `(boolean\|function(KitMenuContext): boolean)` |  |
| `[visible]` | `(boolean\|function(KitMenuContext): boolean)` |  |
| `[why]` | `string` | why it is turned off |
| `[items]` | `Array&lt;KitMenuItem&gt;` | a submenu |
| `[sep]` | `boolean` | a line between items |

### `KitMenuItems` : `Object`

The host's items of the two menus.

| Name | Type | Meaning |
|---|---|---|
| `[column]` | `Array&lt;KitMenuItem&gt;` | the column menu's |
| `[cell]` | `Array&lt;KitMenuItem&gt;` | the cell menu's |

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

# drishti-views-shell

The page chrome (the Shell and &lt;elements-shell&gt;) drawn from a host's shell model and a view's page asks

Bundle `elements/drishti-views-shell/drishti_views_shell.js`, global `Drishti.elements.views_shell`, declarations `elements/drishti-views-shell/drishti-views-shell.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 47,002 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-views-core`](drishti-views-core.md) |
| Asks the registry for (needs) | `views.part` |
| Provides | `views.part`: `shell` |
| Custom elements | `<elements-shell>` |

## drishti_shell-words.js

### `SHELL_WORDS`

The words registered.

## drishti_shell-view.js

### class `Shell`

The page chrome from a shell model.

#### `new Shell(el, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the element the chrome fills; what it holds becomes the main region's content |
| `o` | `PageShellOptions` |  |

#### `Shell.theme(name)`

Puts a theme in force (remembered in this browser) and marks it in the menu; the theme event tells the host (which may keep it for the person).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of the model's themes |

Returns `boolean`: whether it was put in force.

#### `Shell.draw()`

Draws (again) the whole chrome around the main region.

Returns `void`.

#### `Shell.update(next)`

A new model, page or mode (the next request's, a page that changed what it asks); the main region's content stays.

| Parameter | Type | Meaning |
|---|---|---|
| `next` | `{model: Object, page: Object, mode: string}` | any of them |

Returns `void`.

#### `Shell.part(name)`

An element of the chrome a host's own script drives: command (the command line's input), suggestions (its list), date, known, clock.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?HTMLElement`.

#### `Shell.setCount(tool, n)`

The count beside a tool (approvals, bell); 0 hides it.

| Parameter | Type | Meaning |
|---|---|---|
| `tool` | `string` |  |
| `n` | `number` |  |

Returns `void`.

#### `Shell.on(name, fn)`

Listens to an event of the Shell (SHELL_EVENTS); the listener receives {type, detail, preventDefault()}.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops listening.

#### `Shell.dispose()`

Removes the chrome; the main region's content goes back into the element.

Returns `void`.

### `SHELL_MODES`

The chrome modes, as the Sutra language names them.

### `SHELL_EVENTS`

The events of a Shell (detail in brackets); the cancelable ones stop the Shell's own default (a route of options.routes).

## drishti_shell-element.js

### `SHELL_ELEMENT`

The element's tag name.

### `defineShell(win)`

Defines &lt;elements-shell&gt; in a window's registry (once).

| Parameter | Type | Meaning |
|---|---|---|
| `win` | `Window` |  |

Returns `boolean`: whether it was defined now.

## drishti_shell-icons.js

### `NEAR`

Near names: an icon-font name to a name of the set.

### `nearIcon(name, names)`

The name of the set an icon-font name draws as, or '' for none.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `names` | `string[]` | the set's names |

Returns `string`.

## drishti_shell-parts.js

### `currentOf(items, section, path)`

Which entry of a strip is current: the page's section (a dotted name whose last word, or whose words joined by "-", is the entry's id or tab), else the entry whose address is the path or whose match starts it; -1 for none.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Object[]` | section tabs or rail entries ({id, tab, href, match}) |
| `section` | `string` | the page's section ('' for none) |
| `path` | `string` | the page's address |

Returns `number`.

## drishti_shell.js

### `SHELL_PART`

The part's name.

### `install(root)`

Registers &lt;elements-shell&gt; in a page (the part does it when it loads); nothing under Node.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Object` | the page's window |

Returns `void`.

### `shell(el, options)`

Draws a page's chrome around an element's content: new Shell(el, options).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `options` | `import('./drishti_shell-view.js').PageShellOptions` |  |

Returns `Shell`.

## Types of drishti-views-shell

### `ShellRoute` : `Object`

A page of the host by its route (the ViewModel contract's RouteRef).

| Name | Type | Meaning |
|---|---|---|
| `route` | `string` |  |
| `[args]` | `Object&lt;string, string&gt;` |  |
| `[target]` | `('same'\|'new')` |  |
| `[anchor]` | `string` | the place in the page, without a # |

### `ShellEffect` : `Object`

One effect of a page action (the ViewModel contract's EffectView).

| Name | Type | Meaning |
|---|---|---|
| `do` | `('set'\|'toggle'\|'clear'\|'notify'\|'host'\|'open'\|'close')` |  |
| `[state]` | `string` |  |
| `[value]` | `JsonValue` |  |
| `[text]` | `string` |  |
| `[tone]` | `('ok'\|'warn'\|'bad'\|'accent')` |  |
| `[action]` | `string` | host: the host's action, a dotted name |
| `[with]` | `Object&lt;string, JsonValue&gt;` | host: its arguments |
| `[event]` | `string` |  |
| `[withEvent]` | `Object&lt;string, string&gt;` |  |
| `[overlay]` | `string` |  |

### `PageShellOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `model` | `Object` | the shell model the host's server built for this request: mode, path, brand, user, menus, section_tabs, rail, section_label (the name of the tabs or the rail, as the host's own pages name them: "Administration"; default: Sections, Section), footer, public_nav, servers, packs, business_date, notices, themes and phone (the same JSON the host's own templates draw) |
| `[page]` | `Object` | what the page asks of its chrome: ViewModel.page ({title, breadcrumb, section, notices, tools, chrome}) |
| `[mode]` | `string` | the mode the request decided (full, bare, embed, print); wins over the page's ask and the model's |
| `[routes]` | `Object&lt;string, string&gt;` | the host's addresses of the chrome's own tools, each a template of {name} words filled and encoded: home, command ({q}), asof ({date}, {known}, {path}), live and pause ({current}, {path}), approvals, bell, server ({id}), servers, signIn, signInHelp, enter; a tool with none is a button that raises its event |
| `[fromParam]` | `string` | the query word that carries the page's address on the home link of someone signed in (none: no address) |
| `[icon]` | `(string\|function(Document, string): ?Node)` | the model's icon names: a class prefix of the host's icon font ('bi bi-', kept as a fallback), or a function; default: the icons part (Bootstrap Icons drawn as SVG), by the name or the nearest name |
| `[mark]` | `function(Document): Node` | the host's brand mark, drawn before the name when the model has no logo |
| `[links]` | `{route: function(Object): ?string}` | a breadcrumb's RouteRef as an address (as the painter's links.route) |
| `[allowed]` | `function(string): boolean` | answers a head tool's requires |
| `[confirm]` | `function(string): (boolean\|Promise&lt;boolean&gt;)` | asks a head tool's confirm question (default: the Shell's own dialog) |
| `[messages]` | `Object&lt;string, string&gt;` | the host's words for any of the Shell's |
| `[command]` | `string` | the command line's text |
| `[commandHint]` | `string` | the command line's placeholder |
| `[footer='auto']` | `string` | auto (none beside a rail), on, off |
| `[rememberTheme=true]` | `boolean` | put the theme this browser kept (or the person's, data-user-theme) in force when the Shell is made |
| `[title=true]` | `boolean` | write page.title (and the product) into the document's title |
| `[mainId]` | `string` | the main region's id, the skip link's target (default: one of this shell's own; a host whose scripts name it passes theirs) |

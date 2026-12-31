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

# drishti-inputs-code

The code editor over the vendored CodeMirror (modes, completion, lint, diff) and a page's code areas made editors

Bundle `elements/drishti-inputs-code/drishti_inputs_code.js`, global `Drishti.elements.inputs_code`, declarations `elements/drishti-inputs-code/drishti-inputs-code.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 52,751 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-inputs-core`](drishti-inputs-core.md) |
| Provides | `inputs.widget`: `CodeEditor` |
| Custom elements | `<drishti-code>`, `<drishti-code-diff>` |

## drishti_code-modes.js

### `rachanaMode()`

The Rachana expression mode.

Returns `{startState: function(): Object, token: function(Object, Object): ?string, lineComment: string}`.

### `yamlMode()`

The Rachana YAML mode: comments, keys, quoted strings, numbers, booleans, the Rachana-EL markers ($, @, #index), F1 to F12.

Returns `{startState: function(): Object, token: function(Object, Object): ?string, lineComment: string}`.

### `MODES`

The built-in languages by name: the CodeMirror mode each is, and whether it is ours (defined here) or vendored (loaded). Frozen: a host's own languages are added by registerMode and read with modes().

### `registerMode(name, def)`

A language of the host's, added beside the built-in ones: a name, the CodeMirror mode name it is (`cm`), and either `ours` (a function that makes a CodeMirror 5 mode object: startState and token over a StringStream, so tokens() and the diff view highlight it too) or `vendor` (a path under vendor/ of a mode file the host serves). The library knows no language but its own built-ins: a host's language (a policy language, a query language) is registered here, never built in. A built-in name cannot be taken.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | lower-case letters, digits and dashes, starting with a letter |
| `def` | `{cm: string, ours: (function(): Object), vendor: string, label: string}` |  |

Returns `function(): void`: takes the language away again.

```js
// A small policy language of the host's: keywords permit, forbid, when and unless. registerMode('policy', { cm: 'host-policy', label: 'Policy', ours: () => ({ startState: () => ({}), token: (stream) => { if (stream.eatSpace()) { return null; } if (stream.match(/^(permit|forbid|when|unless)\b/)) { return 'keyword'; } if (stream.match('//')) { stream.skipToEnd(); return 'comment'; } stream.next(); return null; } }) }); new CodeEditor(host, { mode: 'policy', value: 'permit (principal, action, resource);' });
```

### `modes()`

Every language now: the built-in ones and the host's registered ones (a fresh object each time).

Returns `Object&lt;string, {cm: ?string, ours: (function(): Object\|undefined), vendor: (string\|undefined), label: (string\|undefined)}&gt;`.

### `defineModes(CM)`

Defines our modes on a CodeMirror (once each), the host's registered ones too.

| Parameter | Type | Meaning |
|---|---|---|
| `CM` | `Object` | the CodeMirror global |

Returns `void`.

### class `MiniStream`

A stream over one line with CodeMirror's StringStream methods (what a mode's token reads).

#### `new MiniStream(line)`

| Parameter | Type | Meaning |
|---|---|---|
| `line` | `string` |  |

#### `MiniStream.sol()`

At the line's start.

Returns `boolean`.

#### `MiniStream.eol()`

At the line's end.

Returns `boolean`.

#### `MiniStream.peek()`

The next character, not taken.

Returns `?string`.

#### `MiniStream.next()`

Takes the next character.

Returns `?string`.

#### `MiniStream.eatSpace()`

Takes white space.

Returns `boolean`: whether any was taken.

#### `MiniStream.skipToEnd()`

Takes the rest of the line.

Returns `void`.

#### `MiniStream.match(pattern, consume)`

Takes text that matches (a string or a regular expression anchored with ^), unless consume is false.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `(string\|RegExp)` |  |
| `[consume=true]` | `boolean` |  |

Returns `*`: the match, or false/null.

#### `MiniStream.current()`

The text taken since the token started.

Returns `string`.

### `tokens(lang, text)`

Text as tokens by one of our modes, line by line: [{text, style}] per line (style null for plain text).

| Parameter | Type | Meaning |
|---|---|---|
| `lang` | `string` | a built-in or registered language with a mode of ours (python and text come back plain) |
| `text` | `string` |  |

Returns `Array&lt;Array&lt;{text: string, style: ?string}&gt;&gt;`.

## drishti_code-json.js

### `jsonMode()`

The JSON mode: a CodeMirror 5 mode object (startState and token over a StringStream).

Returns `{startState: function(): Object, token: function(Object, Object): ?string}`.

### `jsonContext(text, offset)`

Where a cursor is in JSON text: the path to the container it is in, whether a key or a value is expected, the word typed so far and whether that is inside a string. Tolerant: it reads unfinished text.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `offset` | `number` |  |

Returns `{path: Array&lt;(string\|number)&gt;, expect: ('key'\|'value'), key: ?string, seen: string[], word: string, from: number, inString: boolean, closed: boolean}`.

### `jsonComplete(schema, text, offset)`

Completion at an offset of JSON text, by a schema: the property names valid there (not those already present), or the enum values of the property the cursor is the value of. Entries are CatalogueEntry-shaped ({name, kind, description, insert}) with `from` and `to` (columns of the cursor's line) saying what they replace.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `Object` | a JSON Schema (the words read are listed in this file's header) |
| `text` | `string` |  |
| `offset` | `number` | the cursor's offset in text |

Returns `Array&lt;{name: string, kind: string, description: string, insert: string, from: number, to: number}&gt;`.

### `jsonLint(schema, text)`

The problems of JSON text: a parse error (with its line), then, when a schema is given, type, required, enum and additionalProperties: false, each with its line. Blank text has none. Shaped as the editor's LintProblem.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `?Object` | a JSON Schema, or none (a parse check only) |
| `text` | `string` |  |

Returns `Array&lt;{line: number, from: number, to: number, severity: string, message: string}&gt;`.

## drishti_code-text.js

### `wordAt(line, ch)`

The word at a cursor: letters, digits, _, . and a leading $ or @ (a Rachana path); from and to are its columns.

| Parameter | Type | Meaning |
|---|---|---|
| `line` | `string` |  |
| `ch` | `number` | the cursor's column |

Returns `{word: string, from: number, to: number}`.

### `completions(catalogue, word, limit)`

What completes a word, best first (at most limit): the name starting with it, then a dotted or camel-case part starting with it, then the name containing it; ties by name. The word is matched without case.

| Parameter | Type | Meaning |
|---|---|---|
| `catalogue` | `CatalogueEntry[]` |  |
| `word` | `string` |  |
| `[limit=50]` | `number` |  |

Returns `CatalogueEntry[]`.

### `insertText(e)`

The text an entry puts in: its insert, or its name with "()" for a function (the cursor goes between them: caret is its place).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `CatalogueEntry` |  |

Returns `{text: string, caret: number}`.

### `lineDiff(a, b)`

The lines that changed from a to b (Myers): equal, delete (a line of a only) and insert (a line of b only), in order.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `string` | the original text |
| `b` | `string` | the new text |

Returns `Array&lt;{op: ('equal'\|'delete'\|'insert'), a: ?number, b: ?number, text: string}&gt;`: a and b are 1-based line numbers.

### `sideBySide(ops)`

A diff as side-by-side rows: equal lines on both sides, a run of deletions paired with the insertions after it (a changed line), the rest alone. Each side {n, text, kind} or null.

| Parameter | Type | Meaning |
|---|---|---|
| `ops` | `Array&lt;{op: string, a: ?number, b: ?number, text: string}&gt;` | lineDiff's answer |

Returns `Array&lt;{left: ?{n: number, text: string, kind: string}, right: ?{n: number, text: string, kind: string}}&gt;`.

### `diffStats(ops)`

How many lines a diff adds, removes and keeps.

| Parameter | Type | Meaning |
|---|---|---|
| `ops` | `Array&lt;{op: string}&gt;` |  |

Returns `{added: number, removed: number, same: number}`.

## drishti_code-editor.js

### `ensureCodeMirror(given)`

CodeMirror on the page: the one given, the page's, or the vendored one loaded now (with its style sheet).

| Parameter | Type | Meaning |
|---|---|---|
| `[given]` | `Object` | a CodeMirror to use |

Returns `Promise&lt;Object&gt;`.

### `yamlIndentAfter(before)`

The indentation of a new YAML line after the text before the cursor: the line's own, a list item's content column, two more after a key that opens a block ("key:", "key: \|").

| Parameter | Type | Meaning |
|---|---|---|
| `before` | `string` |  |

Returns `number`.

### class `CodeEditor`

The code editor. Events: change {value, origin} (origin 'setValue' when the page set the text), ready, lint {problems}, completed {entry}, cursor {line, ch} (0-based, as the cursor moves).

#### `new CodeEditor(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `CodeEditorOptions` |  |

#### `CodeEditor.refresh()`

Lays the editor out again (after it was hidden: a drawer or a tab opened).

Returns `void`.

#### `CodeEditor.complete(forced)`

Opens the completions at the cursor (forced: even for an empty word).

| Parameter | Type | Meaning |
|---|---|---|
| `[forced]` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

#### `CodeEditor.accept(entry)`

Puts a completion in place of the word at the cursor.

| Parameter | Type | Meaning |
|---|---|---|
| `entry` | `import('./drishti_code-text.js').CatalogueEntry` |  |

Returns `void`.

#### `CodeEditor.runLint()`

Asks the lint hook now and draws its problems.

Returns `Promise&lt;LintProblem[]&gt;`.

#### `CodeEditor.setProblems(problems)`

Draws problems: marks under the text, signs in the gutter, the list under the editor.

| Parameter | Type | Meaning |
|---|---|---|
| `problems` | `LintProblem[]` |  |

Returns `void`.

#### `CodeEditor.goTo(line, ch)`

Puts the cursor at a line (1-based) and column.

| Parameter | Type | Meaning |
|---|---|---|
| `line` | `number` |  |
| `[ch]` | `number` |  |

Returns `void`.

#### `CodeEditor.getValue()`

The text.

Returns `string`.

#### `CodeEditor.setValue(text)`

Replaces the text.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

#### `CodeEditor.updateValue(text)`

Replaces the text where it differs, keeping the cursor, the selection and the scroll (the document changed elsewhere: an undo, the visual side). Answers whether anything changed.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `boolean`.

#### `CodeEditor.highlight(from, to, o)`

Marks lines (0-based, inclusive) as the selected item's, and brings them into view; null clears the mark.

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `?number` |  |
| `[to]` | `number` |  |
| `[o]` | `{scroll: boolean}` | scroll: bring the lines into view (default true) |

Returns `void`.

#### `CodeEditor.cursor()`

The cursor (0-based line and column).

Returns `{line: number, ch: number}`.

#### `CodeEditor.insert(text)`

Puts text in place of the selection (at the cursor), as if typed: a key of the page's own (Shift+Enter: a new line).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

#### `CodeEditor.setInvalid(on)`

Marks the text as not valid (aria-invalid on the input, the editor drawn as an error) or valid again: a host's own check (a formula the server could not read).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `CodeEditor.setReadOnly(on)`

Makes it read-only, or editable.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `CodeEditor.focus()`

Puts the keyboard focus in the editor.

Returns `void`.

#### `CodeEditor.destroy()`

Takes the editor out.

Returns `void`.

### class `CodeDiff`

A diff of two texts, side by side or unified, highlighted by the language; no CodeMirror needed. Events: none (read-only).

#### `new CodeDiff(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `CodeDiffOptions` |  |

#### `CodeDiff.render()`

Draws the diff again (after setTexts or a layout change).

Returns `void`.

#### `CodeDiff.setTexts(original, value)`

Shows two other texts.

| Parameter | Type | Meaning |
|---|---|---|
| `original` | `string` |  |
| `value` | `string` |  |

Returns `void`.

#### `CodeDiff.getValue()`

The newer text (what the element's value reads).

Returns `string`.

#### `CodeDiff.setValue(value)`

Shows another newer text against the same older one (what setting the element's value does).

| Parameter | Type | Meaning |
|---|---|---|
| `value` | `string` |  |

Returns `void`.

#### `CodeDiff.stats()`

How many lines were added, removed and kept.

Returns `{added: number, removed: number, same: number}`.

## drishti_code-upgrade.js

### `upgradeCodeArea(ta, o)`

Makes one text area (or one-line input) a code editor (once); answers the editor.

| Parameter | Type | Meaning |
|---|---|---|
| `ta` | `(HTMLTextAreaElement\|HTMLInputElement)` |  |
| `[o]` | `{mode: string, height: number, complete: Function, completeAfter: Function, lint: Function, keys: Object}` | beside the element's own attributes and drishtiCodeOptions |

Returns `CodeEditor`.

### `upgradeCodeAreas(root)`

Upgrades every &lt;textarea data-di-code&gt; and &lt;input data-di-code&gt; inside a root (a page, a dialog drawn later).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `ParentNode` |  |

Returns `CodeEditor[]`.

### `CODE_AREA_SELECTOR`

The elements upgradeCodeAreas makes code editors (install's observer looks for them).

## drishti_index.js

### `install(root)`

Starts drishti-inputs-code in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements and makes the page's code areas (&lt;textarea data-di-code&gt;) code editors.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-inputs-code

### `LintProblem` : `Object`

A lint problem.

| Name | Type | Meaning |
|---|---|---|
| `line` | `number` | 1-based |
| `[from]` | `number` | the first column (0-based; default the line's start) |
| `[to]` | `number` | after the last column (default the line's end) |
| `[severity='error']` | `('error'\|'warning'\|'info')` |  |
| `message` | `string` | in words |

### `CodeEditorOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `string` | the text when the editor is made |
| `[mode='rachana']` | `('rachana'\|'yaml'\|'json'\|'python'\|'javascript'\|'html'\|'text')` | a built-in language, or the name of one the host added with registerMode |
| `[readOnly=false]` | `boolean` | the text is shown and selectable but cannot be edited |
| `[lineNumbers=true]` | `boolean` | a numbered gutter beside the text |
| `[height=200]` | `(number\|'auto')` | px, or 'auto': the editor grows with its text (a formula bar), between minHeight and maxHeight |
| `[minHeight]` | `number` | px, with height 'auto' |
| `[maxHeight]` | `number` | px, with height 'auto' (past it the editor scrolls) |
| `[catalogue]` | `import('./drishti_code-text.js').CatalogueEntry[]` | the functions completion offers |
| `[complete]` | `function({word: string, line: string, ch: number, mode: string}): (Promise&lt;Array&gt;\|Array)` | the completion hook (the server's catalogue); answers CatalogueEntry objects |
| `[lint]` | `function(string): (Promise&lt;LintProblem[]&gt;\|LintProblem[])` | the lint hook (mode json without one: parse errors, and with jsonSchema the schema's problems) |
| `[jsonSchema]` | `import('./drishti_code-json.js').EditorSchema` | a JSON Schema for mode json: completion offers the property names valid at the cursor's path (with the schema's description) and, with Ctrl+Space after a colon, the enum values; lint reports type, required, enum and additionalProperties: false, with line numbers. Read: type, properties, required, enum, items, additionalProperties, description and a local $ref (#/$defs/name); every other word is ignored and a remote $ref is never fetched |
| `[lintDelay=400]` | `number` | ms after typing stops |
| `[label]` | `string` | the editor's accessible name, read by a screen reader |
| `[indentUnit=2]` | `number` | spaces an indent is (Python: 4) |
| `[keys]` | `Object&lt;string, function(): *&gt;` | the page's own keys in the editor, CodeMirror's names ('Ctrl-Enter': run, Esc: close); Tab and Shift-Tab indent and dedent a selection |
| `[CodeMirror]` | `function(HTMLElement, Object): Object` | a CodeMirror to use (default: the vendored one) |
| `[completeAfter]` | `function(string): boolean` | also opens the completions when the text before the cursor passes this test (a YAML key's "kind: ", a path's "$.") |
| `[lineWrapping=false]` | `boolean` | long lines wrap inside the editor instead of scrolling sideways |
| `[tabLeaves=false]` | `boolean` | Tab and Shift+Tab move the focus out of the editor (a small box in a form) instead of indenting |
| `[singleLine=false]` | `boolean` | one line, as a form's text field (a formula, a filter): Enter adds no line (the page's Enter key still runs), a line break pasted or set becomes a space; with height 'auto' it grows as the line wraps |

### `CodeDiffOptions` : `Object`

The options of a CodeDiff.

| Name | Type | Meaning |
|---|---|---|
| `original` | `string` | the older text |
| `value` | `string` | the newer text |
| `[mode]` | `string` | the language that highlights both (as a CodeEditor's mode) |
| `[layout='side']` | `('side'\|'unified')` | side: the two texts in two columns; unified: one column, removed lines above added ones |
| `[labels]` | `string[]` | the two sides' names (default Before, After) |

### `EditorSchema` : `Object`

The part of a JSON Schema the editor reads for mode json.

| Name | Type | Meaning |
|---|---|---|
| `[type]` | `(string\|string[])` |  |
| `[properties]` | `Object&lt;string, EditorSchema&gt;` |  |
| `[required]` | `string[]` |  |
| `[enum]` | `Array&lt;(string\|number\|boolean\|null)&gt;` |  |
| `[items]` | `EditorSchema` |  |
| `[additionalProperties]` | `(boolean\|EditorSchema)` |  |
| `[description]` | `string` |  |
| `[title]` | `string` |  |
| `[$schema]` | `string` |  |
| `[$ref]` | `string` | a local reference (#/$defs/name) |
| `[$defs]` | `Object&lt;string, EditorSchema&gt;` |  |

### `CatalogueEntry` : `Object`

An entry of the function catalogue (the server's: GET /api/v1/functions, or a page's own).

| Name | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[signature]` | `string` | "var(confidence, horizon)" |
| `[description]` | `string` |  |
| `[kind]` | `string` | function, field, keyword, measure |
| `[insert]` | `string` | the text put in (default: the name, with "(" for a function) |

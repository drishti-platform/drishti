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

# drishti-grid-words

The grid's words: the table of every fixed label the grid says (keyed by its English text), a pseudo-locale that marks what is not translated or does not fit, and sample French and Arabic locales; a lazy part

Bundle `elements/drishti-grid-words/drishti_grid_words.js`, global `Drishti.elements.grid_words`, declarations `elements/drishti-grid-words/drishti-grid-words.d.ts`; layer 1, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 10,574 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |
| Provides | `grid.words`: `words` |

## drishti_word-table.js

### `WORD_TABLE`

The English text of every fixed label the grid says (the word table).

### `WORD_KEYS`

The keys of the table as the words hook takes them.

## drishti_pseudo.js

### `pseudo(text)`

A text in the pseudo-language: [!! ... !!] around accented letters, a third longer; {names} are kept.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string`.

### `pseudoTable(table)`

The pseudo-language's table for the grid's word table (language "pseudo").

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `readonly string[]` | the English labels |

Returns `Object&lt;string, string&gt;`.

## drishti_locales.js

### `FR`

French: "grid:" + English text to French.

### `AR`

Arabic (right to left): "grid:" + English text to Arabic.

## drishti_index.js

### `LANGUAGES`

The languages this part can say: pseudo, fr, ar.

### `use(lang)`

Defines a language of this part and makes it the language of the words said from now on (a grid draws its menus in it the next time it opens them).

| Parameter | Type | Meaning |
|---|---|---|
| `lang` | `('pseudo'\|'fr'\|'ar'\|'en')` |  |

Returns `string`: the language set.

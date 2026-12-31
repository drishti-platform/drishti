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
# Languages and right-to-left

Elements says its own words (menu items, button names, messages) through one hook, so a page can give them in another language without changing any component.

## Give the words of a language

Words are a table of key and text. A key you do not define keeps the built-in English. `{name}` places are filled by the component.

```js
const { defineWords, setLanguage } = Drishti.elements.kernel;
defineWords('fr', { 'grid:Sort ascending': 'Trier par ordre croissant' });
setLanguage('fr');          // what is said from now on; open menus are redrawn when opened again
```

A grid's words are keyed `grid:` followed by the English text. The library `drishti-grid-words` holds the whole table of them and sample tables:

```js
Drishti.elements.grid_words.use('fr');     // 'fr', 'ar' (right to left) or 'pseudo'
```

Use `pseudo` while you build: every word becomes longer and marked, so you see what is not translated and what does not fit.

Some components take their words as an option instead (`words` on the board and the threads; `messages` on the view). The option goes over the built-in words for that component only.

## Numbers and dates

`formatNumber`, `formatDate` and the other formatters of `drishti-values` follow the server's rules by default (comma for groups, point for decimals). Pass `locale` (a BCP 47 tag such as `de-DE`) to change the separators and the month and day names.

## Right to left

Set the direction on the page as you would for any HTML:

```html
<html dir="rtl" lang="ar">
```

The grid mirrors itself: column order, pinned columns, scrolling and the resize handle. Its option `dir` (`'ltr'`, `'rtl'` or `'auto'`, the default) overrides the page: `auto` uses the nearest `dir` attribute, else the language set with `setLanguage`.

Other components follow the page's direction for text and layout. Chart axes keep their reading direction. Check your own screens in both directions, and try the Arabic sample.

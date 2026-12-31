<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  This file is the confidential and proprietary property of Ashutosh Sinha.
  Unauthorised copying, use, modification, distribution or disclosure of this
  file, via any medium, is strictly prohibited except with the express prior
  written permission of the copyright holder.

  See the LICENSE file in the root of this repository for the full terms.
-->
<!-- help
kind: tutorial
track: start
minutes: 20
level: beginner
-->
# Tutorial 3 · Query by form

Find entities by filling in boxes, not by writing a search. You will combine a choice of region, an income group and a range of growth and inflation, read the search the form wrote for you, turn it into a regular expression, and then keep the search: name it, watch it as a live monitor, or schedule it ([the reports tutorial, Part E](../guides/rupaka/DISTRIBUTION_AND_ALERTS.md)).

## Time to complete

About 20 minutes.

## Before you start

[Tutorial 1](01-first-15-minutes.md), Steps 1 to 4, done (demo lakes built, server and console running, signed in). The form belongs to the `world-economy` pack (`modules/external_data/packs/world-economy`), and searches the economies of the demo lakes.

## What you will learn

- the inputs a form offers and what each one asks: text and its operators, numbers, dates, choices;
- why a long list of values is **one dropdown with tick boxes**, and a short one a row of tick boxes;
- the search the form writes, and how to copy or edit it;
- regular expressions, and what the safe engine refuses and why;
- saving a search under a name and as a live monitor.

## Step 1 · Open the form

**In the UI.** Type `FORM world-economy economy` and press Enter (or **Views**, **Forms**, **World economy**, then **Economy**).

![The empty form for economies: a box, a list or tick boxes for each field](img/t03/01-empty-form.jpg)

You should see a form headed **World economy** with the kind **Economy** selected and a box, a list or a set of tick boxes for each field people search by: the economy id, name, ISO3 code, region, income group, GDP (USD bn), GDP per capita, real growth, inflation, unemployment and debt to GDP. Each kind of
field has its input:

| The field holds | The input |
|---|---|
| text (a name, an ISO3 code) | a box, an operator (equals, contains, starts with, matches regex) and *Match case* |
| a number (`GROWTH`, `GDP_USD_BN`) | an operator (`≥`, `≤`, between, `=`) and a box |
| a date (a central bank's `LAST_MOVE_DATE`) | on, between, before, after, or *relative* (`last 30 days`, `month to date`) |
| one of **a few** values | a row of tick boxes |
| one of **many** values (region, income group) | **one dropdown** that shows *All*, one value, or `2 selected: A, B` |
| a list of ids (`ECONOMY_ID`) | a box where you paste ids separated by spaces, commas or lines |

Leave a field empty and it takes no part in the search. Below the fields choose how to sort and how many to show. The form of a kind with text fields (here the name and the ISO3 code) offers the text operators.

**From the command line.** The form is the pack's `form:` (in `modules/external_data/packs/world-economy/pack.yaml`), and the server serves it with the values the data holds:

```yaml
form:
  economy:
  - { path: ECONOMY_ID, label: Economy id, type: id }
  - { path: NAME, label: Name, type: text }
  - { path: REGION_NAME, label: Region, type: enum }
  - { path: GROWTH, label: Real growth (%), type: number }
  # ... and the rest
```

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" 'http://localhost:18480/api/v1/forms/world-economy?kind=economy' \
    | python3 -c "import json,sys; [print(f['path'], f['type'], f['operators'], len(f.get('values') or [])) for f in json.load(sys.stdin)['form']['fields']]"
```

You should see one line for each field of the form: its path, its type, its operators and how many values the data offers for it (a choice field lists them, a number field none).

## Step 2 · Say what you want

Fill in:

![The Region dropdown: a filter box and a tick box for each value](img/t03/03-checkbox-dropdown.jpg)

![The form filled in: Europe & Central Asia, High income, growth at least 2, inflation at most 3](img/t03/02-filled.jpg)

1. **Region**: open the dropdown, type `europe` in its filter and tick `Europe & Central Asia`.
2. **Income group**: tick `High income`.
3. **Real growth (%)**: operator `≥`, `2`.
4. **Inflation (%)**: operator `≤`, `3`.

You should see, inside a dropdown, a box to filter the values as you type, **Select all** and **Clear** (they act on the values the filter leaves), and a tick box for each value. The arrow keys move, Space ticks, a letter jumps to a value, Enter or Esc closes.
When it is closed it reads `All`, the value, or `2 selected: ...`. Press **Search** (or Enter).

**From the command line,** the values a dropdown offers are the ones the data holds; list them for the two choice fields (the server answers in the same call as Step 1):

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" 'http://localhost:18480/api/v1/forms/world-economy?kind=economy' \
    | python3 -c "import json,sys; [print(f['path'], f['values'][:3]) for f in json.load(sys.stdin)['form']['fields'] if f['path'] in ('REGION_NAME','INCOME_NAME')]"
```

You should see the first three values of `REGION_NAME` and `INCOME_NAME`, as the dropdowns list them.

**The YAML.** A field with `type: enum` (see the `form:` block of Step 1) is a dropdown of the data's values when there are many and a row of tick boxes when there are few; nothing in the file lists the values, so a new region in the data appears by itself.

## Step 3 · Read the search it wrote

You should see the form fold to **one line of your criteria** so the table gets the room.
Under it is **the search this form made**, in the grammar of Search by value, in the shape:

![The results: the form folded to one line, the command the form made, the count and the table](img/t03/04-results.jpg)

```text
ECON where REGION_NAME = 'Europe & Central Asia' and INCOME_NAME = 'High income' and GROWTH >= 2 and INFLATION <= 3 limit 100
```

then a line saying how many economies match, and the table: click a heading to sort, a funnel to filter a
column, an id to open the economy. **Copy** puts the command on the clipboard (paste it into the command line); **Edit as text** opens it in the search box. Click the one-line
summary, press **Show form** or `Alt+F` to unfold the form with every box as you left it. Everything you filled in is in the page's address, so bookmark it or send it to a
colleague; `Alt+←` from an economy returns here with the results.

**From the command line.** The server turns the same criteria into the command, and the command into the answer (the page makes exactly these two calls):

```bash
curl -s -X POST -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' http://localhost:18480/api/v1/forms/world-economy/economy/compile -d '{"limit": 100, "criteria": [
    {"path": "REGION_NAME", "op": "in", "values": ["Europe & Central Asia"]}, {"path": "INCOME_NAME", "op": "in", "values": ["High income"]},
    {"path": "GROWTH", "op": ">=", "values": ["2"]}, {"path": "INFLATION", "op": "<=", "values": ["3"]}]}'
curl -s -G -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/search --data-urlencode "q=ECON where REGION_NAME = 'Europe & Central Asia' and GROWTH >= 2 limit 100" \
    | python3 -c "import json,sys; d=json.load(sys.stdin); print(d['matched'], 'of', d['scanned'], 'economies match')"
```

You should see the first call answer with `{"command": "ECON where ..."}`, the command the form writes, and the second print how many economies match.

**The YAML.** None for this step; the command is built from the criteria and the field types of the `form:` block (Step 1).

## Step 4 · A regular expression

Press **Edit as text**: the command opens in the search box. Replace the conditions with a regular expression over the name:

![ECON where matches(NAME, ...) finds Canada and Germany](img/t03/06-regex.jpg)

![DRS-4010: back-references are not offered](img/t03/07-regex-refused.jpg)

```text
ECON where matches(NAME, '^(Canada|Germany)$') limit 100
```

You should see two economies, Canada and Germany: the `$` anchors the end, so a name that only starts like them does not match. On a form with a text field the
same is the operator *matches regex*. The regex engine is a safe one: it cannot run for ever whatever the pattern. It reads classes (`[A-Z]`, `\d`), groups, `|`,
`* + ? {n,m}`, `^` and `$`. Try a back-reference, `ECON where matches(NAME, '(a)\1')`.

You should see a message in an amber box: `DRS-4010 back-references are not offered (they cannot be matched in linear time)`. Back-references, look-around and `\b` are refused
for that reason, patterns over 200 characters too (`DRS-4010`), and a pattern that takes over 50 ms on one value stops with `DRS-4011`.

**From the command line:**

```bash
curl -s -G -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/search --data-urlencode "q=ECON where matches(NAME, '(a)\1') limit 100"
```

You should see a 400 problem answer whose `detail` starts `DRS-4010 back-references are not offered` and whose `code` is `DRS-4010`.

**The YAML.** None; the regular expression lives in the search text. The limits (200 characters, 50 ms a value) are the defaults of the server JVM properties `drishti.search.regex.max-pattern` and `drishti.search.regex.timeout-ms`.

## Step 5 · Keep the search

Go back to the results of Step 3. Under the table are four ways to keep it.

![Save as named search, Watch as a monitor, Schedule a report and Share link](img/t03/05-save-and-watch.jpg)

![Saved. Find it under your saved searches](img/t03/08-saved-search.jpg)

![The monitor: one card for each economy](img/t03/09-monitor.jpg)

You should see a box with a button **Watch as a monitor**, a link **Schedule a report**, a box **name this search** with **Save as named search**, and **Share link**. Type
`Steady growth in Europe` in the name box and press **Save as named search**.

You should see `Saved. Find it under your saved searches.` The search now appears under *Your saved searches* on the forms home and under the form, with its criteria. Next, name the
monitor `Europe growth watch` and press **Watch as a monitor**.

You should see a monitor page: a list with one card for each of the first 50 results, each showing that economy's strip. The
monitor is kept under your account. **Add an entity** adds a row (type `ECON ECON-CAN`), **×** removes one, **Delete monitor** removes the list. **Share link** copies the
form's address, which opens the same form with the same criteria for anyone who may see the pack. **Schedule a report** is the reports tutorial, Part E. (On the demo lakes the cards change when
a day is loaded; a live source would make them tick.)

**From the command line,** a saved search is one of the signed-in user's preferences, and a monitor is a named list of entities (one to 50) under `/api/v1/me/monitors`:

```bash
curl -s -X PUT -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' http://localhost:18480/api/v1/me/monitors/europe-growth-watch \
    -d '{"entities": [{"kind": "economy", "id": "ECON-DEU"}, {"kind": "economy", "id": "ECON-FRA"}]}'
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/me/monitors
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/me/settings | python3 -c "import json,sys; print(json.load(sys.stdin).get('savedSearches'))"
```

You should see the first call answer with the two entities, the second list `europe-growth-watch` (and `Europe growth watch` once you made it in the page), and the third your saved searches, each with a name and a path that starts `/form/` or `/s?`. `DELETE /api/v1/me/monitors/<name>` removes a monitor.

**The YAML.** None; saved searches and monitors are rows of your own preferences, not files. The form they were made from is the pack's `form:` block (Step 1).

## Next steps

- [Tutorial 2 · Look up anything](02-look-up-anything.md): mnemonics, type-ahead, links, a past date, Compare.
- [USER_GUIDE.md](../guides/USER_GUIDE.md): the search grammar and the form, as reference.

## If something goes wrong

| You see | Do this |
|---|---|
| *0 economies match* | the conditions together match nothing: loosen one (clear a field with `Esc` and search again) |
| *slower: not indexed* beside a field | the source does not keep it as a column, so documents are read to answer: fine for thousands, slow for millions |
| `DRS-4004` naming a field | the search names a field the economies do not have: names are the document's own, in UPPER_SNAKE (`GROWTH`, `REGION_NAME`) |
| `DRS-4010` or `DRS-4011` | the regular expression is refused or too slow; simplify it |
| a value is missing from a dropdown | the lists are built from the data the pack knows; ask the pack's author to add it |

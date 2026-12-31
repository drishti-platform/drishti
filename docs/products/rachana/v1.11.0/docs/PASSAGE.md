<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# The strict passage pipeline

A dashboard can be described in words in a file kept beside it, `<name>.brief.md` (the passage). The strict pipeline turns a passage into Sutra with **no model**:
it is pure Java code in the module `rachana-brief` (`java/rachana-brief`), one copy, with conformance vectors a second implementation must pass. A free-prose
planner that uses a model is a separate, optional capability and is not part of this module.

```
passage --read--> Design Brief 2 --bind (with Offer 2)--> Binding Plan 1 --guard--> compose --> Sutra edit (JSON ops, or a whole text)
```

| Step | Where | What |
|---|---|---|
| read | `brief.read.StrictReader` | passage + `Vocabulary` (the names the person may use) to a Design Brief 2. No binder, no Offer, no AI, no HTTP client is imported (`BriefModuleGuardTest`) |
| values | `brief.Brief`, `brief.plan.Plan`, `brief.offer.Offer` | typed values, canonical JSON (`Canon`: keys sorted, no floats, SHA-256 digest of the text without its `digest`), JSON schemas under `brief/schema/` |
| names | `brief.offer.OfferVocabulary` | an Offer as the flat names the reader binds: exact name (case and surrounding space ignored), plus the aliases a fragment library declares for itself. No synonyms, no fuzzy search |

## The grammar

```
passage = [ front ] { line }          front: --- / key: value / --- ; keys model, models (1 to 3), theme, title
# Page                                 up to 8 pages
## Section                             up to 40 panels in a section
- word: phrase                         one panel, control or sentence
any other line                         a prose panel, never bound
word    = bar column line area pie donut scatter heatmap treemap waterfall histogram map table matrix card kpi gauge
        | fragment <library/name or alias> | filter | text
phrase  = measures [ by fields ] [ split by field ] { , modifier } [ as "title" ]
modifier = top N | bottom N | sorted by name [asc|desc] | where cond { and cond } | last N days | last N business days | over window
cond    = field is value | field is not value | field in v, v | field > >= < <= number or date | field between v and w
```

* A name is matched by the **longest offered name** at that position, so it may hold spaces, brackets and the words `by` and `and`; double quotes bypass the keywords.
  Two offered names that tie, or a name that matches nothing, is a **question** with up to three candidates; nothing is chosen. Nothing is dropped silently: every
  line the reader cannot bind is a finding (an `RMK-` code, `RmkCodes`) and a question.
* A value (`where` and `in`) is written as in the passage (quote it if it holds ` and ` or a comma) and is checked against the field's type only (a number, a date as
  `YYYY`, `YYYY-MM` or `YYYY-MM-DD`, a boolean); its existence in the data is not checked.
* `over` takes a window of the closed `period` list, written out from `RelativeDates`: `today`, `yesterday`, `previous-business-day`, `this-week`, `this-month`,
  `month-to-date`, `last-month`, `year-to-date`; `last N days` and `last N business days` set `periodN`.
* There is no `layout` key: the arrangement of the panes is a per-user preference. The reader reports it (`RMK-803`) and ignores it. There are no coordinates: panel sizes
  are defaults by word, applied by the composer.

## Binding, composing and answering

`Binder` takes a Brief 2 and the Offer and gives a plan (one entry per slot: exact from the file, inferred by a rule, chosen by the person, a question, unbound or left out) and a report. `Guard` refuses a plan that names anything the Offer does not have (RMK-501) or that hides an inferred entry. `Composer` writes the analytic Sutra; `PassageService.compose` answers with either the whole text (empty document, or "take the passage") or one list of ops `{op, path, key?, at?, from?, to?, value?}` in the Elements yaml-write names, which the host applies as one change. A panel whose body no longer matches the hash in its `doc.passage` was changed on the canvas: it stays (keep mine) until the person takes the passage. A stale `textDigest` is refused with words. `PassageService.answer` takes the person's choices (a question id and a candidate id) and gives ready, review, questions or refused. Vectors for the ops are in `vectors/ops`.

## Describe, and what a patch does with pages and order

`Describe` writes a panel as the strict line that composes back to it: fixed templates (`word: measures by fields split by field, where ..., top N, sorted by X dir as "title"`). The line is read again, bound and composed against the same Offer, and it is the answer only when the panel has the same body hash (id, section and span are the canvas's and are not compared; `ignored` says when one differs). Anything the grammar cannot say (an unknown key, a kind without a word, two split fields, a title with a quote) and any name the Offer no longer has is a stated absence (RMK-812 with the words), never a guess. The line comes with its paragraph digest, the one a compose of that paragraph records. Relative windows live on page controls, not on the panel, so they are not part of a panel's line.

A patch treats the pages like this: a page the passage no longer has stays as it is (the page and its panels are the person's to delete); a paragraph moved to another page moves its panel (remove, insert) when the panel is still as the passage made it, and is a conflict when the canvas changed it (taking the passage moves it); paragraphs in another order give `moveItem` ops, so the panels keep their place among those the canvas added.

## The `RMK-` codes

Codes are stable, never reused and only added (`RmkCodes` is the register; the 8xx are the strict reader's and the Studio's). Every refusal and finding carries one with its sentence.

| Code | Meaning |
|---|---|
| RMK-305 | a text was cut at its length limit |
| RMK-306 | an unknown key, table or column was ignored |
| RMK-307 | more pages, sections or panels than the limit; the rest is left out |
| RMK-401 | the name is not in your catalogue |
| RMK-406 | a literal does not fit the field's type |
| RMK-407 | the line is left out |
| RMK-501 | a name in the Sutra or the plan is not in the Offer |
| RMK-801 | the line starts with a word the passage grammar does not have |
| RMK-802 | the phrase of the line does not follow the grammar |
| RMK-803 | the passage front matter has no layout key (the arrangement is the person's preference); ignored |
| RMK-804 | two offered names match equally; none is chosen |
| RMK-805 | the name matches nothing the Offer has |
| RMK-806 | the relative window is not one of the closed list |
| RMK-807 | the passage names no model and the Offer has more than one |
| RMK-808 | the text changed since the passage was read; read it again |
| RMK-809 | an answer names a question that does not exist |
| RMK-810 | the panel was changed on the canvas since the passage made it |
| RMK-811 | the answer names an id that was not offered as a candidate |
| RMK-812 | the panel has no line in the passage grammar |
| RMK-813 | the text cannot take a patch from a passage (it does not read, is below language 1.7, has a top-level panels list or another model) |
| RMK-814 | the request holds a text but not the digest of the text it was read from; it is refused rather than guessed |

## Conformance vectors and freeze

`java/rachana-brief/src/test/resources/vectors/strict/`: `offer.json` and, per case, `NAME.passage.md` and the `NAME.brief.json` it must read to, byte for byte.
`freeze/names.txt` holds every name of the three contracts (properties by path, closed-list members, `RMK-` codes): names only grow within a major. Both are regenerated
(never edited by hand) with `-Drachana.vectors.write=true`.

## Evaluation (no model)

`eval/passage/*.tasks.json` holds the strict tiers; `PassageEvalTest` (module `rachana-brief`) runs them through the pipeline against one Offer (`Fixtures.worldEconomics`) and scores them with plain assertions:

| Tier | Tasks | A task passes when |
|---|---|---|
| T7 strict form | 20 | the passage composes with no model, the text compiles and has the panels it names |
| T1 one panel | 15 | one line gives one composed, compiling panel |
| T5 ambiguous | 5 | a name two things share (or a missing model) is a question with candidates and is never written into the text |
| T6 cannot be answered | 5 | no such measure or field, an unknown word, a field of another model, a malformed line: no panel for it, never `ready`, and the line is said (a finding or a question) |

Every task runs twice with the same bytes, and the report equals `eval/passage/results.json` (state and answer digest per task); regenerate it with `-Drachana.vectors.write=true`, so a changed line is a reviewed diff.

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
# Data quality

Drishti checks each kind's data after every load, says the result on every screen that shows the data, and can stop an official
result from being published while an input is in doubt. This guide covers the rules, the checks, the data hold, the issues, what an
engine reports, the screens, the command line and the API, and the settings.

- [1. In one page](#1-in-one-page)
- [2. Rules](#2-rules)
- [3. When the checks run](#3-when-the-checks-run)
- [4. The data hold](#4-the-data-hold)
- [5. Issues](#5-issues)
- [6. Screens, command line and API](#6-screens-command-line-and-api)
- [7. Settings](#7-settings)
- [8. What an engine reports](#8-what-an-engine-reports)
- [9. Access](#9-access)
- [10. Known limitations](#10-known-limitations)

The worked example is [tutorial 33](../tutorials/33-data-quality-checks-and-holds.md).

## 1. In one page

| Piece | What it is |
|---|---|
| Rule | A line of a kind's data contract (`validation:`), or one the contract's `fields:` implies. Each has a name, a word (`required`, `unique`, ...) and what a failure does: `warn` or `hold` |
| Check | One pass over a kind's rows of a business date, reading only the columns the rules name. Counts, never values; up to 20 sample keys per rule |
| Result | One row per rule and run: `pass`, `warn`, `fail` (a hold rule failed) or `not-run` (the rule could not run, with the reason). Kept 400 days |
| State | A kind on a date: `passed`, `warned`, `failed`, `held`, `checking` or `not-checked` |
| Data hold | A kind on a date held: official results that read it are not published. Pages and builds still work |
| Issue | One per kind, date and rule that failed: `open`, `acknowledged`, `resolved` or `waived`, with an owner and a due date |

**Every rule a pack ships warns.** A site decides which rules hold, in its own override file (section 2.3). Nothing is held until a
site says so.

## 2. Rules

### 2.1 The rule words

The rules are the data contract's `validation:` list (`modules/<module>/packs/<pack>/contracts/<kind>.contract.yaml`). Each rule may
also carry `name` (default `<word>:<field>`), `on-fail` (`warn`, the default, or `hold`) and `tolerance`.

| Word | Checks | Keys |
|---|---|---|
| `required` | Each field named is filled (counted per field: one result per field) | `fields` |
| `unique` | The key is seen once (with `per`: once per that column) | `key`, `per` |
| `enum` | The value is one of the list | `field`, `values` |
| `pattern` | The regular expression is found in the value; its anchors decide how much it covers (`^CP-` a prefix, `^[A-Z]{2}$` the whole value) | `field`, `pattern` |
| `range` | The value is a number from `min` to `max` | `field`, `min`, `max` |
| `type` | The value is of the type (`integer`, `amount`, `date`, `boolean`) | `field`, `type` |
| `link` | The value names a row of the other kind (by its key) on the date | `field`, `kind` |
| `row-count` | The rows read: against the load's announced rows, against the mean of earlier dates within a band, or within `min`/`max` | `against` (`announced`, `previous`), `dates`, `band`, `min`, `max` |
| `total` | The sum of a field (optionally by one field) against another kind's sum on the date, or the previous date's | `field`, `by`, `kind`, `other-field`, `other-by`, `against: previous` |
| `vector-length` | Checked by the engine that reads the vectors; its intake reports it (section 8) | `field` |

An empty value is the `required` rule's to count: `enum`, `pattern`, `range`, `type` and `link` pass it.

The `counterparty` kind of the `core` pack (`modules/reference_data/packs/core/contracts/counterparty.contract.yaml`) ships the first
four rules below; the rest show the other words on its fields:

```yaml
validation:
  - { rule: required, fields: [COUNTERPARTY_ID, NAME, RATING, COUNTRY] }
  - { rule: unique, key: [COUNTERPARTY_ID], per: business_date }
  - { rule: pattern, field: COUNTERPARTY_ID, pattern: "^CP-" }
  - { rule: link, field: ECONOMY, kind: economy }
  - { rule: pattern, field: COUNTRY, pattern: "^[A-Z]{2}$" }
  - { rule: enum, field: TYPE, values: [Bank, Corporate, Hedge fund, Insurer, Exchange, Pension fund, Sovereign fund, Asset manager,
                                        Municipality, Internal, Clearing broker, Custodian] }
  - { rule: type, field: NET_MTM, type: amount }
  - { rule: row-count, against: announced, tolerance: 0.001 }
  - { rule: row-count, name: volume, against: previous, dates: 5, band: 20% }
```

### 2.2 Rules the fields imply

From the contract's `fields:` list Drishti adds, unless a `validation:` rule says the same:

- `required:<field>` for each field whose `presence` is `required`;
- `pattern:<field>` and `enum:<field>` for a field's own `pattern` or `enum`;
- `schema:required`: every required column is in the source;
- `schema:extra`: the source keeps no column the contract does not name (always a warn).

A tolerance is a share of the rows checked (`0.001`: one row in a thousand may fail), or for `total` an amount or a percent.

### 2.3 The site's override

A site changes the shipped rules in one file per pack, `<data>/quality/config/<pack>.yaml` (`core.yaml` for `counterparty`) (`drishti.quality.dir`). The pack's own
files are never written. Per kind: who an issue goes to, and per rule `on-fail`, `tolerance` or `enabled: false`.

```yaml
kinds:
  counterparty:
    owner: drishti-dev-admin
    rules:
      unique:COUNTERPARTY_ID: { on-fail: hold }
      link:ECONOMY: { on-fail: hold }
      required:RATING: { enabled: false }
```

The file is read again when it changes. A rule name the contract does not have is listed as a problem (`drishti.py quality rules counterparty`),
never an error. A shipped contract that says `on-fail: hold` fails the contract check: a pack only warns.

## 3. When the checks run

- **After each ready load.** The load's steps gain a step `quality` after `verify`: the checks of the kind and date are queued and
  the announce call answers at once. A newer load of the same kind and date replaces a queued run. The state is `checking` until the
  run ends.
- **On ask.** "Check again" on the Data quality page, `drishti.py quality run counterparty 2026-12-24`, or `POST /api/v1/quality/run`
  (the permission `quality:run`).
- **From an engine.** An engine's findings are kept as results of the kind and date (section 8).
- **From the load expectations.** A load that is late, missing or failed opens an issue (rule `load:expected`); the load landing
  resolves it.

A run reads the day once: every row rule of the kind is counted in the same pass, over the columns the rules name. A `link` rule also
reads the other kind's keys; a `total` rule the other kind's sums. A rule that cannot run is `not-run` with the reason (a column the
source does not have, a field inside a record, the run's time limit, more keys than the limit); it never passes and never holds.

## 4. The data hold

A data hold is placed when a `hold` rule fails (one hold per kind and date), or by a person with `quality:hold`. While it stands:

- an official result that reads the kind on that date is **not published**: the result is still captured, its record says
  `not published: DRS-4091 ...` with the hold, and the audit log has the refusal; the next capture after the release publishes it;
- pages, grids, pivots and builds work as before, with the **Held** pill on every answer of the kind and date.

The hold is released:

- **by a person** with `quality:release`, with a reason (the Data quality page, `drishti.py quality release <id> --reason "..."`, or
  waiving the issue of the hold rule). With `drishti.quality.release.four-eyes: true` the release waits in **Approvals** (kind
  `data-hold`) for a second person who neither placed the hold nor asked for its release;
- **by itself** when a reload of the date passes every hold rule (a hold placed by a person stays until a person releases it).

The data hold is not the legal hold of records ([USER_GUIDE.md](USER_GUIDE.md)): the two are separate.

## 5. Issues

One issue per kind, date and rule. A failing rule opens it (or updates it: the failing count and the sample keys of the newest run);
the rule passing again resolves it by itself; a resolved issue that fails again reopens.

| Action | Who | Notes |
|---|---|---|
| Acknowledge | `issues:manage` | "Someone is on it" |
| Assign | `issues:manage` | The owner is told in the inbox |
| Resolve | `issues:manage` | A reason is required |
| Waive | `issues:manage` (and `quality:release` for a hold rule) | A reason; optionally until a date: a failure after it reopens the issue. Waiving the issue of a hold rule releases the hold |
| Reopen | `issues:manage` | A reason is required |
| Open by hand | `issues:manage` | A title, the kind and date |

An issue is due 1 business day after it opens for a hold rule and 5 for a warn rule (`drishti.quality.issue.due.*`). The owner of an
overdue issue is told once a day. Each issue has a discussion thread, the same as a record's.

## 6. Screens, command line and API

**On every answer.** A panel, grid or card whose kind and date are held shows the **Held** pill; one whose checks failed shows
"3 checks failed". The pill opens the rules in words, the hold's reason and who placed it, and links to the issues and the rows.

**Data quality page** (Watch → Data quality, `/quality?kind=<kind>&date=<date>`). The kind and date, **Check again** and **Place a
hold…**; a red banner for each data hold with **Release…**; the last ten business dates, each with its glyph (✓ pass, ⚠ warn, ✗ fail,
⊘ not run); one table of the rules (kind, on fail, result, failing, limit and the last ten dates), where a row opens the rule in words and
its sample of failing keys (left out, with the counts, when a row rule of yours or a masked column touches the rule); and the history of the date (checks, holds placed and
released). Release asks for a reason in a dialog (a sheet at the bottom on a phone); with four-eyes on it says the release goes to
Approvals. With no kind named, the page lists the data holds in place on the kinds you may open.

**Issues inbox** (Watch → Issues, `/issues`). Chips for open and acknowledged, mine, overdue, resolved and waived; one table, overdue
first (Id, Title, Kind, Date, Severity, State, Owner, Due). Choosing an issue opens it in a drawer beside the table, which narrows so the
State column stays in view (on a phone the drawer is the whole screen, with **← Issues** back): its subject, rule, owner, failing count,
sample keys (or why they are hidden), **See rows**, **Data quality**, the actions your permissions allow, and the thread, where you can
write to the people on the issue. Esc closes the drawer. A refusal is shown in the server's words.

**Command line** ([CLI_REFERENCE.md](CLI_REFERENCE.md)):

```text
drishti.py quality state counterparty 2026-12-24        # exit 1 when held or failed
drishti.py quality results counterparty 2026-12-24
drishti.py quality rules counterparty
drishti.py quality run counterparty 2026-12-24
drishti.py quality holds [--kind counterparty] [--all]
drishti.py quality hold counterparty 2026-12-24 --reason "the feed looks short"
drishti.py quality release H-MJ3K2-1 --reason "checked with the data owner"
drishti.py issues list [--state open] [--kind counterparty] [--mine]
drishti.py issues show ISS-42
drishti.py issues acknowledge|resolve|waive|reopen ISS-42 --reason "..."  [--until 2027-01-15]
drishti.py issues assign ISS-42 --to drishti-dev-admin
```

**API**: the routes below, each described in the [API reference](API_REFERENCE.md):

| Route | What |
|---|---|
| `GET /api/v1/quality/state?kind=&date=` | The state with its counts and holds |
| `GET /api/v1/quality/results?kind=&date=` (or `from`, `to`, `rule`) | The newest result of each rule, or the trend |
| `GET /api/v1/quality/rules?kind=` | The rules with the site's changes, and any problem |
| `POST /api/v1/quality/run` `{kind, date}` | Check again |
| `GET /api/v1/quality/holds` | The data holds |
| `POST /api/v1/quality/holds` `{kind, date, reason}` | Place a hold |
| `DELETE /api/v1/quality/holds/{id}?reason=` | Release a hold (or ask, with four-eyes) |
| `GET /api/v1/issues?state=&kind=&mine=` | The issues |
| `GET /api/v1/issues/{id}` | One issue |
| `POST /api/v1/issues` `{kind, date, title, severity}` | Open one by hand |
| `POST /api/v1/issues/{id}/{acknowledge|resolve|waive|reopen|assign}` `{reason, user, until}` | Act on one |

Refusals: `DRS-4091` (an official publish refused by a data hold), `DRS-4092` (a hold cannot be placed or released), `DRS-4093` (an
issue action not allowed in its state), `DRS-4094` (a check cannot be run).

## 7. Settings

Every setting is in [CONFIGURATION.md](../admin/CONFIGURATION.md) under `drishti.quality.*`: `enabled`, `dir`, `threads`,
`run.timeout`, `link.max-rows`, `unique.max-keys`, `rules.max`, `results.keep-days`, `hold.enabled`, `release.four-eyes`,
`issue.due.hold`, `issue.due.warn`.

The four permissions are granted to roles in **Admin → Roles**: `quality:run`, `quality:hold`, `quality:release`, `issues:manage`.
Administrators hold all four.

## 8. What an engine reports

An engine already refuses or leaves out the rows it cannot use (a vector of the wrong length, a scenario that failed to price). It
reports those counts as findings, and Drishti keeps each one as a result of the kind and date (rule `engine:<name>`): an issue when
rows were left out, the issue resolved when none are.

- **A module in Java** calls `kernel.quality().report(new Finding(kind, date, rule, onFail, checked, failing, words, sampleKeys))`
  (kernel API 1.2).
- **An engine** (Java or a worker) adds findings to its answer: `Answer.findings` (engine API 0.1.12). A Python worker puts them in
  `Result.meta["findings"]`; `contract.finding(kind, date, rule, checked, failing, words, sample_keys)` builds one.
- **Before an official publish** a module calls `kernel.quality().requirePublishable(inputKinds, date)`; it throws `Kernel.Refused`
  (`DRS-4091`) while an input is held or still being checked.

For example, an engine of a domain module reports the morning run's unusable input rows under its own rule on the kind it reads, or the
groups it was asked for that have no rows on the date.

## 9. Access

- A person sees a kind's results, holds and issues only if they may open the kind. Otherwise the issue does not exist for them.
- The counts, measured figure, limit, words and sample keys of a result, and the failing count and sample keys of an issue, are shown
  only to a reader no row rule or limit touches on the kind, whose node grants on an engine reading the kind (if it names any) are every
  node, and no mask touches on the rule's columns. Every other reader sees the state,
  the rule's name and its columns, with `countsHidden: true` and words that say why: a run counts every row of the kind and date, not only
  theirs, and a figure over a masked column is that column's data.
- The mark on every answer (the pills) is the same for every reader, so it carries no row count and no figure: the state, how many rules
  are in each state, the holds, and the columns of failed rules with the rule's name.
- A hold placed by a rule or an engine finding gives as its reason the rule's name only ("the rule unique:COUNTERPARTY_ID failed"), never the
  rule's result words. A person's hold keeps the person's reason.
- An engine's finding names no column (the engine reports rows it refused, not a column's rule), so the mask test does not apply to it:
  its words and sample keys are shown whole to a reader no row rule or limit touches, and hidden from a row-ruled or limited reader like
  any result. An engine writes its finding's words with counts and names only, never a value of a row.
- Notices (the inbox) carry ids, the kind, the date and the rule: never a count, a key or a value.
- A load's row counts (rows, rejected, entities, the steps' words and the counts of its summary) are counts of every row of the kind and
  date: the loads list and a load leave them out for a reader with a row rule or limit on the kind, and load notices go only to people who
  may open the kind whole.

## 10. Known limitations

- Fields inside a record or list (`NETTING_SETS[].AGREEMENT`) are not checked by the quality engine: the rule is `not-run`, and the reader of
  the kind checks them.
- `unique` counts the rows as stored. Copies of one key on one date within a single load are kept once by the loader (the latest wins,
  [CLI_REFERENCE.md](CLI_REFERENCE.md) section 7.3) and counted in the load's summary as `duplicates`, not by `unique`; `unique` counts
  a key stored more than once, for example by loads in `append` mode.
- Data quality notices go to the inbox only; they are not emailed.
- A data hold stops official publishes only; scheduled sends and subscriptions are not held.
- Results and issues are not yet readable as data kinds (pivot, BI); use the API or the pages.

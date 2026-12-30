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

# Data quality: badge, Data quality page and Issues mock-ups

Three screens, two variants each, self-contained HTML (open in a browser; `#light` for the light theme). Each file draws the same
screen twice: in a phone frame (390 px) and a desktop frame. Sample figures only. A PNG of each sits beside it.

| Screen | A | B |
|---|---|---|
| 1. Held / quality pill and its popover on a panel, a grid header and a home card | `1A-pills-popover.html`: two pills in the existing corner-pill set (Held first, then "3 checks failed"), the existing popover (bottom sheet on a phone), a dot on each column header a failed rule names, the same pill in a home card's frame | `1B-combined-pill-banner.html`: one combined pill, an inline hold line under the heading, a tabbed popover (Hold / Checks / Issues), a count chip per column header, a coloured top edge on a home card |
| 2. Data quality page of one kind and date, hold banner, release dialog | `2A-banner-and-rules.html`: kind and date pickers, "Check again", a red hold banner with Release, a strip of the last 10 business dates, one rules table (result, failing, limit, trend), history; release as a dialog (a sheet on a phone) with the four-eyes note | `2B-cards-and-action-bar.html`: four counters (fail, warn, not run, pass), rule cards grouped by result, the hold in a sticky bottom bar that opens the release form in place |
| 3. Issues inbox and one issue's detail | `3A-inbox-grid-drawer.html`: filter chips (open + acknowledged, mine, overdue, resolved, waived), one grid over the data issues, detail in a side drawer (full screen on a phone) with state, owner, due, "See rows", actions and the thread | `3B-cards-by-due-timeline.html`: issue cards grouped by due (overdue, today, later), detail page with a state track and one timeline of state changes and comments |

Recommended: **1A** (it is the existing mark-pill set and popover with two more pills; no new pattern), **2A** (one table reads
faster than cards for six to two hundred rules; the dialog makes the reason and four-eyes step explicit), **3A** (a plain grid over
a data issue is drawn by a library Sutra, no bespoke list; the drawer keeps the inbox in view on a desktop).

**Chosen: 1A, 2A, 3A.** In 3A on a desktop the drawer pushes the grid (the grid narrows) so the State column stays readable; it never covers it. Pills keep glyph + word, never colour alone. The B variants are not built.

## Build checklist (after the pick)

- [x] Server stamps `marks.quality` (state, warn, fail, held, runAt, issues) beside the stale stamp; pages infer nothing.
- [ ] Elements drishti-linked: `held` (danger, "Held") and `quality` (warn, "N checks failed") first in `PILL_ORDER`; glyph + word, never colour alone; popover lists failed rules in words, the hold's reason and placer, links "Open issues", "See rows", "Data quality".
- [ ] Grid header dot on columns a failed rule names (tooltip = the rule in words); no per-cell marks.
- [ ] Card frames show the same pill.
- [x] Issues (3A): the detail drawer pushes the grid on a desktop; State column stays visible; full screen on a phone.
- [x] Data quality and Issues pages (`/quality`, `/issues`) are drawn from the quality and issues APIs (records of their own for quality results and data issues come later, with their access rules); actions only through those APIs; refusals in the server's words.
- [ ] "See rows" opens the Data view under the reader's row rules and masks; a reader with a row rule on the kind or a masked column of the rule sees no count, figure or key (the server sends `countsHidden: true`).
- [ ] Dark and light themes, phone width, keyboard operable (popover takes focus, Esc closes), static asset names `drishti_*`.
- [x] One browser test at phone width (`drishti-console/tests/test_quality_phone_browser.py`).

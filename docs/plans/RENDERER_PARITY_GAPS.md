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

# Renderer parity gaps: the console's panel macros against the client painter

Status: a burn-down list, proposed work; the gaps it names are not built yet.

The oracle is `drishti-console/web/templates/_macros/panels.html` (and `view.html`, `phone.html`); the painter is Drishti Elements' `drishti-views`
(vendored at `drishti-console/web/static/vendor/drishti-elements/3.6.0-dev/elements/drishti-views/src/`, called `P:` below) behind the renderer's host part
(`web/static/render/3.5.1/m/`). `tests/test_render_parity_browser.py` passes for every captured view, edge case and 104 of 112 pack Sutras (the
other 8 are not bound by a server built without the funds/gleif/us-equities modules: an environment limit, not parity); it compares texts, entity links
and chart series only, so every gap below is one it cannot see. Four are now measured by `test_the_known_parity_gaps_are_exactly_the_open_ones`
(marked **T**), whose `KNOWN_GAPS` set shrinks as each closes.

**Where fixes live.** Drishti holds no Elements source (`ELEMENTS_IN_DRISHTI.md`; vendored trees are never edited). Every painter gap is closed in the
drishti-elements repository (a develop lane there, a new release, then re-vendoring), so this lane's code change is the measurement, not a patch of
the vendored tree. Size: S under an hour, M a few hours, L a day or more. Impact: H = a GenUI fragment of a computed or denied panel, M = a
common panel kind, L = rare or console chrome.

| # | macro (panels.html) | painter file:line | gap | fix | size | GenUI impact |
|---|---|---|---|---|---|---|
| 1 | no_data (denied) | P panels.js:104 | macro explains why in words by reason (masked, role, not active, kind); painter says "No access" and the raw reason **T** | map the four reasons to words in `say()` messages (denied.hidden, .role, .off, .kind) | S | H: every masked or role-limited fragment |
| 2 | compute_state (computing) | P panels.js:108, :73 | macro: progress bar and percent, connector, "showing the last result"; painter: "Computing..." only, a chip when a result exists **T** | draw a strip with `progress.done/of`, connector, hasResult over the last result | M | H: risk measure, exposure and other computed fragments |
| 3 | compute_state (failed, refused) | P panels.js:110 | painter drops the last result and the connector and request id ("var-engine could not compute this ... (request r-4)") **T**; refused without text says nothing of why | words with connector and requestId; keep the last result under the alert when hasResult | M | H |
| 4 | compute_state (stale) | P panels.js:84 | macro: amber strip with the message; painter: a chip "Stale" with a tooltip | the strip with `compute.message` | S | M |
| 5 | cell_text (external URL) | P cells.js:131 (drawCell) | macro: `a.lnk.ext` (target _blank, rel noopener noreferrer nofollow, title) for an http(s) text; painter prints it as text **T** | drawCell: an http(s) text without spaces becomes an anchor through `safeHref` | S | H: sources, filings, feeds |
| 6 | cell_text (list value) | P cells.js:128 | macro draws a list text as chips; painter takes only a string text (a list prints as a dash) | drawCell: array text becomes chips (the `dv-chip` of the board) | S | M |
| 7 | cell_text (inactive) | P cells.js:117 | macro adds "not active" words and a tooltip; painter has only the tone class (colour is the whole signal; the oracle lists this as INTENTIONAL "inactive-words") | add the words visually hidden plus a title for the inactive tone | S | M (accessibility) |
| 8 | fields / table cells (`data-path`) | P tables.js:325 | cells and rows carry `data-path` on the console (the explain and lineage hooks read it); painter has no equivalent | emit `data-path` on rows, cells and metric values | S | M: hover provenance in a host page |
| 9 | table (`ev` rows) | P tables.js:322 | macro rows with `ev` get tabindex 0 and aria-selected; painter gives tabindex only to `pick` rows | same for `ev` | S | L |
| 10 | table (`search`) | P tables.js:149 | macro: search unless `search: false`; painter: search only when `search: true` (a default that differs) | decide one default in the contract, then align | S | M |
| 11 | drill (levels) | P tables.js:238 | macro: one level at a time, breadcrumb, Esc up, `?dr.<panel>=` address, parent facts, level count and total, "No rows" per level; painter opens children inline with sub-headings and subtotals | an optional `drill` presentation of the table kind (breadcrumb and level walk) | L | M |
| 12 | pivotable / pivot_link | none | macro adds a Pivot button to /pivot?source=; painter has no such affordance | a host option `links.pivot(source)` the painter draws as a button | S | M |
| 13 | provenance (Sutra link) | P words.js:212 | macro links "Sutra name vN" to the designer when it is on; painter prints the text (the existing designer test only compares /v/ links) | draw the Sutra as a link when `links.sutra` is given | S | L |
| 14 | chart (legend, limit) | P charts.js:104 | macro legend shows for more than one series or a limit, with the limit's label; painter legend only for 2+ line or area series, no limit entry | include `limit` and `limitLabel` in `legendOf` | S | M |
| 15 | chart (foot) | none | macro foot: `markText` and the source entity link; painter draws neither | a foot line from `markText` and `source` (a link) | S | M |
| 16 | chart (aria-label) | P charts.js:109 | macro label names the x values (or grid size, counts, "N points, x against y"); painter's is the title only | build the label per kind | S | M (accessibility) |
| 17 | surface | P charts.js:109 (`data-view`) | macro Heatmap / 3D toggle buttons; painter has the view attribute but no toggle | two toggle buttons | M | L |
| 18 | donut | P charts.js:96 | macro: a legend of the labels with amount and share in per cent; painter: the data table only | legend of label, text, share for the donut shape | S | M |
| 19 | waterfall, histogram, scatter, candlestick data tables | P charts.js:46-69 | macro tables carry the unit in the head ("Amount (USD)", "Range (m)"), the histogram markers, "N values, M left out", scatter "N more points not drawn" and a Group column, candlestick Last and change foot | extend `chartTable` and add the footnotes | M | M |
| 20 | graph | P charts.js:70 | macro lists the entities as links with a "this view" badge for the focus; painter has relations only, entities open only by a click on a mark (not reachable by keyboard) | an Entities list under the chart | M | M (accessibility) |
| 21 | geomap | P charts.js:75 | macro: a places list ("Open a country") and a status note for keyboards; painter: click only | the list and the note | M | L |
| 22 | timeline | P words.js:193 | painter sorts by date; macro keeps the producer's order; wording "earlier events not shown" against "N more events" | agree one order in the contract; one wording | S | L |
| 23 | metric | P words.js:68 | macro shows `value.label`, links and the aria group name with the change; painter omits the label (shows the caption instead, which the macro lacks) | draw the label; add the aria-label | S | M |
| 24 | phone (spark, list, compact, Show all) | P layout.js:132 (order only) | macro draws the server's phone tier: sparkline with last value and change, short list, "Show all" button; painter only orders panels for a phone | draw `phone.spark`, `phone.list` and the Show all button (a host event fetches the whole panel) | L | M |
| 25 | panel (`hidden` -> pnl-off) | P panels.js:94 | the painter ignores a hidden panel flag (unverified: the case is not in the edge cases) | confirm with a case, then `hidden` on the frame | S | L |
| 26 | panel (refresh, wire, form, prov hooks) | none | `data-refresh`, `data-wire`, `data-form`, `data-prov` are console script hooks; the painter's live path does this by streams | none: console chrome, kept INTENTIONAL | - | - |
| 27 | panel chrome (help, download, key codes) | P panels.js:60 | help and download menus are console chrome (INTENTIONAL "console-chrome"); code and key are drawn | none | - | - |

Measured again against Elements 3.6.0-dev (the i9d dev pin, docs/plans/I9D_DEV_PINS.md): rows 1 (denied words, the `denied-why` probe) and 5
(external links, the `external-link` probe) are closed; the other probes are open as listed. The pack Sutra
`examples/pivot-row-groups` drew none of its pivot cells for the comparison: the makers part draws a pivot after the painter's first paint and the page was read in between. Closed in Elements 287ad95 (the panel is `aria-busy` until drawn, then emits `drawn`) and in the harness (the closed rows are opened after the page has settled).

Counts: 27 rows; 24 painter gaps (7 compute and denied states and cells words: rows 1-7; 3 hooks and navigation: 8-13; 8 chart parts: 14-21; 3 kind
details: 22-24; 1 unverified: 25), 2 intentional (26, 27); 4 gaps measured by tests (1, 2, 3, 5); 3 are accessibility only (7, 16, 20).

Order of work in the Elements lane: 1, 2, 3, 5, 6 (GenUI states and sources) then 7, 16, 20 (accessibility), 8, 12, 13 (host hooks), the chart parts, then 11 and 24.
Each closing removes its probe from `KNOWN_GAPS` and adds a probe for the next.

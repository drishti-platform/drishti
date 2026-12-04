<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL.
-->

# Gap forecast: every open shadow gap by root cause and by the step expected to close it

Status: a forecast for i9d, proposed; nothing here is built until the gaps it lists are closed.

Measured on the 1,388 gaps of `drishti-console/tests/shadow/gaps/` (Elements 3.6.0-dev pin, 2026-12-04). Every gap is tagged by script
(`drishti-console/tests/gap_forecast.py`; run it for the tables below, `--other` lists any gap no rule explains: none today). The tags are rules, read in
order, over the gap's family, page, kind and text; one rule asks the shadow's own ViewModel whether the text or route is there at all (see "How the
tags were made"). This is a forecast, not a measurement: the confidence of each bucket is stated.

## 1. The forecast table

By expected closer:

| Closer | Gaps | Confidence that it closes them |
|---|---:|---|
| H2 (host runs Sutra 1.4: route links, args, `page:`) | 238 | route links 191: high; page h1 and title line 47: medium (see risk 2) |
| Shell + `page.section` | 273 | medium: closes only if the harness reads the tabs where the Shell draws them (risk 1) |
| S1 (12 real compiled shadow Sutras) | 61 | low to medium: the stand-ins left these out; a real Sutra includes them only if its author does |
| painter fix (Elements) | 247 | each item below; none closes by itself |
| host hook (Drishti) | 11 | one small hook |
| Sutra / library fragment | 4 | small |
| accept (migration only) | 554 | not closable by a step; recommended accept (section 3) |
| **all** | **1,388** | |

By family and closer:

| Family | H2 | S1 | Shell+section | painter | host | fragment | accept | total |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| build-designer | 21 | 29 | 0 | 36 | 0 | 1 | 349 | 436 |
| entity-view | 25 | 0 | 0 | 152 | 11 | 0 | 177 | 365 |
| terminal-lists | 141 | 2 | 0 | 26 | 0 | 3 | 0 | 172 |
| bi | 2 | 6 | 112 | 8 | 0 | 0 | 28 | 156 |
| admin | 2 | 4 | 106 | 3 | 0 | 0 | 0 | 115 |
| banking | 3 | 6 | 55 | 3 | 0 | 0 | 0 | 67 |
| help | 25 | 6 | 0 | 7 | 0 | 0 | 0 | 38 |
| personal | 6 | 7 | 0 | 6 | 0 | 0 | 0 | 19 |
| state-pages | 6 | 0 | 0 | 1 | 0 | 0 | 0 | 7 |
| genui | 4 | 1 | 0 | 2 | 0 | 0 | 0 | 7 |
| auth-embed | 3 | 0 | 0 | 3 | 0 | 0 | 0 | 6 |
| **all** | 238 | 61 | 273 | 247 | 11 | 4 | 554 | 1,388 |

By root cause: tool-surface 376, section-tabs-in-main 273, route-link-missing 191, other 177 (the per-panel help link), real-painter-difference 137,
heading-outline 97, stand-in-shadow-artefact 62, landmark 30, title 13, state-words 13, form-label 10, prose-unpainted 6, row-action 3. The causes `prose-unpainted` and
`row-action` are small now: the 1.5 painter already draws `alert`, `prose`, `group` and `row-actions`; the earlier tables over-stated them.

The big picture: 1,126 of the 1,388 (81 per cent) are mechanical, already named steps or recommended accepts (H2 238, Shell 273, S1 61, accept 554); the genuinely open work for a
renderer lane is 258 gaps in 12 items, most of them small.

## 2. The real list: painter fixes and host hooks (what a renderer lane works on now)

Size: S under an hour, M a few hours, L a day or more. Repo: E = drishti-elements (`drishti-views` and parts; the vendored tree is never edited), D = Drishti
(the console).

| # | Fix item | Gaps | Where | Size | Notes |
|---|---|---:|---|---|---|
| R1 | Heading levels: the painter draws the screen title as `h2.dv-title` and a panel title as `h3`; the pages use `h1` and `h2`. A host option (a base level) or the `page:` title drawn as `h1`. | 63 (and up to 34 page-h1 gaps now filed under H2) | E | S | Verified in `drishti_views-screen.js:60`, `drishti_views-panels.js:63`. The h1 part may need the Shell instead (risk 2). |
| R2 | Landmarks: `form`, `search` (a search bar), `navigation` (breadcrumb, pagination), a named `region`. The painter gives `role=search` only to the shell's command bar. | 19 | E | S | One accessibility rule for the pages part. |
| R3 | Tree and grid parts in the painter's table: the Org chart / Tree grid switch and the Data toggle, column menus, the row filter, pivot/tab buttons. The console draws tables with children through `drishti-tree` and the grid; the painter's table is plain. | 74 | E | L | The only large item. Either the painter adopts the tree/grid parts for tables with children, or the shadow Sutras for those tables are accepted as plain. The 5 edge cases that show it are all one panel shape. |
| R4 | Chart words: x labels of the data table behind a chart, graph status line ("6 nodes · 5 edges"), caption words. RENDERER_PARITY_GAPS rows 16, 19, 20. | 34 | E | M | Largely accessibility text. |
| R5 | State words of denied, role-limited, off, stale and partial panels (RENDERER_PARITY_GAPS rows 1 to 4). | 13 | E | M | The four reasons into words; the amber stale strip; "Partial" and "behind". |
| R6 | Provenance links: the source connector link and the "Sutra name vN" link, as host options (`links.connector`, `links.sutra`; parity row 13). | 17 | E (draw) + D (supply) | S + S | Two halves: the painter draws what the host supplies. |
| R7 | Panel code and key chips ("CRV · F4", "MRG · F3"). | 10 | E | S | `pnl-code` of the console frame. |
| R8 | Field labels and required marks of forms (sign-in, reports, search, build home). | 10 | E | S | |
| R9 | Row and header buttons with a disabled reason (Delete not on yourself, New user, Filter). | 3 | E | S | Mostly drawn by 1.5; three remain. |
| R10 | Drill levels (`?dr.drill=`; parity row 11). | 2 | E | L | Rare; recommend accept (section 3). |
| R11 | Prose and caption stragglers (one markdown, one table word). | 2 | E | S | |
| R12 | The entity page's `complementary | Context` aside (the view frame). | 11 | D | S | A host hook of the page frame, or a Shell part; one gap per entity page. |

Order for a lane today: R1, R2, R8, R9, R11 (all S, E; about 100 gaps, a day), then R5, R4, R7, R6 (M and S; 74 gaps), R12 (S, D), then R3 (L, 74 gaps)
with an owner decision first. R10 is not worth doing.

## 3. Recommended accepts (migration only)

| Group | Gaps | Reason |
|---|---:|---|
| Per-panel "?" help link on every entity-view panel (`/help/panels#kind`) | 177 | Console panel chrome the macro omits in embeds (`not embed`); RENDERER_PARITY_GAPS row 27 already marks it INTENTIONAL. The Help link is a console affordance, not content of a Sutra. If the owner wants it, it is an S host option, not 177 separate fixes. |
| Designer intake, "New screen": the example-card catalogue (245 texts) | 245 | The Sutra catalogue the designer draws as cards; a data-driven list the stand-in replaced with one host kind. A Sutra could draw it, at the cost of a fragment nobody will use again; the page is a tool. |
| Designer intake, "New screen": the five ways to bring data, pack import, prose and file pickers | 104 | A script-driven form (tool surface, matrix row 14); the shadow names the host kind with a text alternative. The real screen stays the designer's own. |
| BI runs live tables (headers, Accept, Dismiss, Cancel, the live marker, "·") | 26 + 1 | Script-filled live tables; the server-drawn skeleton is tabs and a heading. Same family as the designer. |
| BI usage "engine details" toggle | 1 | A disclosure of counters, host-drawn. |
| Total | 554 | |

Not recommended for accept even though they look like tools: the Delta/pivot workbench and the BI explorer are not in this set (no capture); when they are
shadowed they will join this list.

## 4. Forecast of the count after H2 + S1

Assumptions, made explicit: (a) H2's route links and its h1/title closes as planned; (b) the Shell draws the tabs and the harness compares them where
the Shell draws them; (c) S1 closes about 60 per cent of the stand-in omissions.

| Scenario | Count after | How |
|---|---:|---|
| Best | 816 | every mechanical bucket closes (1,388 minus H2 238, Shell 273, S1 61) |
| Central | about 860 | route links 191 close, h1 and title 47 at 60 per cent, tabs 273 close, S1 at 60 per cent |
| Worst | about 1,200 | route links close; the tabs stay (risk 1), h1 and title stay (risk 2), S1 closes nothing |

Of the central 860, 554 are the recommended accepts and about 300 are the real list above. If the owner accepts section 3 and the renderer lane does
R1, R2, R5 to R9, R11 and R12, what is left is R3 and R10 (76), the shortfall of S1 and of the h1 (about 45) and small residue: roughly 100 to 150 gaps.

## Risks and uncertainty

1. **The section tabs close by a harness decision, not only by the Shell.** In Jinja they are drawn inside `main#main` (273 gaps read there); the
   Shell draws them outside the page's main region, so the "main" comparison still misses them. They close when the comparison reads the tabs from the
   Shell's side (the shell family already compares everything but main) or when the section tabs are accepted as chrome. This is an S change to
   `page_shadow.py`; it is the largest single swing in the forecast.
2. **The h1.** The painter draws the screen title as `h2`; whether `page:` gives the Shell an `h1` or the painter needs a base-level option (R1) is not
   settled. The 47 h1 and title gaps are filed under H2 on the assumption that it does.
3. **S1 is hopeful.** The 61 stand-in omissions (the default-password alert of Users, the "All alerts" and "All subscriptions" links of Reports, the
   build home tiles' words, the table headers of Ad-hoc scopes, the help scope line) are things the hand-written stand-ins never expressed. A compiled
   Sutra includes them only if written to; S1 should be reviewed against this list.
4. **Entity-view causes are by rule, not by diff.** The family has no captured page; the rules are written from the gap texts and the console macros
   (the help link is `panels.html:403`; Org chart, Tree grid and column menus come from `drishti-tree` and the grid). Not drawn and compared again.
5. **Some `real-painter-difference` items may be accepted instead:** R3 and R10 for cost.

## How the tags were made

- `gap_forecast.py` reads every gap file, tags it by rules in order (section tabs first, then page title and headings, landmarks, per-family rules, route
  links, forms, actions, states, texts) and, for the stand-in omission rule, builds each shadow's ViewModel from the committed captures (`page_shadow`) and
  asks whether the gap's text or route appears in it. No server, no build, no browser is needed; the entity family has no ViewModel to ask and is tagged
  by rule alone.
- **Spot checks (21).** The captured Jinja page and the stand-in's ViewModel were opened and read, and the painter source consulted; the pages were not
  redrawn in a browser. Checked:
  1. `admin/users` tabs: 28 `href` and labels in `nav.adm-tabs` inside `main`, equal to the 28 link and 28 text gaps;
  2. `admin/users` default-password alert (`role=alert`): absent from the stand-in;
  3. `bi/runs_admin`: Jinja has the headings, two script-filled tables, filter form; the stand-in is one `host_kind`;
  4. `bi/runs_admin` h1 live marker is a span in the h1 (title gap);
  5. `personal/reports`: the "Reports" nav has five links; the stand-in has three route links and not "All subscriptions" or "All alerts";
  6. `personal/reports`: the three links the stand-in has are route links with labels (so their gaps are the missing address);
  7. `personal/alerts_all`: "My alerts" link in the panel header absent from the stand-in;
  8. `help/section`: "only this section · all of Help" absent from the stand-in;
  9. `help/index`: "Most used" is a `links` panel of route links;
  10. `state-pages/explain`: one `explain` host kind with route action "Back to the screen": the gap is the address;
  11. `banking/admin_scopes`: the intro prose is in the stand-in (a markdown panel); only tabs and the filter/headers differ;
  12. `bi/usage`: the engine counters are in a `json-tree`; "duckdb" is present;
  13. `terminal/search`: the help text is in the stand-in; "Make the search" is not;
  14. `terminal/form_index`: pack and kind chips are route links with their field counts;
  15. painter: screen title `h2.dv-title`, panel title `h3` (heading gaps, R1);
  16. painter: `role=search` only in the shell command bar (landmark gaps, R2);
  17. painter: `pages-links.js` draws a route link without a host address as a button (the 191 link gaps);
  18. console macros: `pnl-help` is `/help/panels#kind`, omitted when embedded (the 177);
  19. console and Elements: "Org chart", "Tree grid" and "Column menu" come from `drishti-tree` and the grid (R3);
  20. `build/new`: 245 of 330 texts are `id@version · kind` example cards, 18 long prose, 67 short labels: intake;
  21. `build/home`: the stand-in omits the tile and recent-work words (29 of its gaps).
- Rules that could be wrong are marked in "Risks". The forecast should be re-run after each step; the numbers move, the rules need not.

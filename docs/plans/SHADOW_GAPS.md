<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL.
-->

# Shadow gaps: the measured burn-down list for i9d

What the Jinja pages show that their shadow Sutras do not, measured by the shadow-render harness (lanes D1 to D3). Each number is the length of an exact gap
file under `drishti-console/tests/shadow/gaps/<family>/`; the test fails when a gap appears or closes, so this table is regenerated, never edited by hand
(`DRISHTI_TEST_SHADOW_RECORD=1 pytest drishti-console/tests/test_page_shadow_families_browser.py`, then count). Capability rows are those of the capability matrix
in the i9d design (section 2); "painter" is the Elements painter for level 1.4 (lane E2 and its successors), "Sutra" the level 1.4 grammar, "host" a hook the host
(the console) answers, "server" a datum the server must give.

## How the measurement was made

- **Recording.** The page walk, run with the capture hook on, recorded 88 pages: each page's context, the shell model and, new in D3, the page the console drew (the Jinja
  side). The hook now wraps `TemplateResponse` of the class every environment is made from, so the pages that module-parts draw in their own environments
  (the Genomics module's two) are recorded too; the banking pages were already recorded. Three pages the walk cannot open are made two ways:
  `test_page_capture_extra_browser.py` (not found, sign-in) and `page_capture_synth.py` (GenUI's pages and the embed sign-in, rendered offline by the console's
  own templates).
- **Committed set.** 23 captures, 1.5 MB gzipped (budget 3 MB): one to three representative pages per family under `tests/fixtures/pages/*.json.gz`, built from the
  full recording by `page_capture_pack.py`. The full recording (about 90 pages, 40 MB) stays local and is refreshed by one command (see `page_capture.py`).
- **Comparison.** The recorded Jinja page, with its scripts off, is read in `main#main` (the shell family reads everything else); the shadow is drawn through the client
  renderer on a made-up origin. Parts compared: title, texts, links, controls, actions, states, heading outline and landmarks. A gap is something the Jinja page shows that the
  shadow does not; texts a page script would add are not compared (that is a host kind, matrix row 14).
- **Honest by construction.** The shadows use level 1.4 constructs (`alert`, `group`, `prose`, `row-actions`, cell `sub`, `link: {route}`, `page:`, `overlays:`). The vendored
  painter predates them, so they paint as gaps now; they close when the 1.4 painter is vendored. Nothing here was accepted: `shadow/accepted.json` is empty.

## Totals by family and kind

| Family | Pages | Total | texts | links | actions | controls | states | a11y-heading | a11y-landmark | title |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| entity-view | 13 | 446 | 132 | 198 | 53 | 5 | 19 | 15 | 12 | 12 |
| state-pages | 3 | 15 | 7 | 3 | 0 | 0 | 1 | 3 | 1 | 0 |
| terminal-lists | 2 | 356 | 188 | 139 | 2 | 3 | 0 | 21 | 3 | 0 |
| help | 2 | 58 | 23 | 27 | 0 | 0 | 0 | 5 | 3 | 0 |
| personal | 2 | 26 | 12 | 6 | 0 | 3 | 0 | 3 | 2 | 0 |
| admin | 2 | 126 | 58 | 56 | 6 | 0 | 1 | 2 | 3 | 0 |
| auth-embed | 2 | 10 | 3 | 1 | 0 | 2 | 1 | 2 | 1 | 0 |
| genui | 2 | 10 | 2 | 2 | 1 | 0 | 1 | 2 | 2 | 0 |
| bi | 2 | 156 | 84 | 58 | 1 | 0 | 0 | 9 | 3 | 1 |
| build-designer | 2 | 436 | 357 | 23 | 4 | 15 | 0 | 32 | 4 | 1 |
| banking | 2 | 67 | 32 | 29 | 1 | 0 | 0 | 3 | 2 | 0 |
| shell | 3 | 79 | 15 | 18 | 29 | 6 | 0 | 0 | 11 | 0 |
| **all** | 37 | 1785 | 913 | 560 | 97 | 34 | 23 | 97 | 47 | 14 |

`entity-view` is lane D1's (13 pages, painter 3.5.1 gaps). `title` also counts `title-place`. Gaps per page are in the gap files; the pages in the committed set are
the ones listed in `page_capture_pack.py` (`COMMITTED`, `SHELL_PAGES`). The mails are out of scope (server substitution).

## Causes, mapped to their homes

| # | Cause | Where it shows (measured) | Home | Capability row |
|---|---|---|---|---|
| 1 | **Section tabs and rail are drawn inside the page's main area** by `admin/_nav.html` and the BI rail, so they are page content in Jinja and chrome in the shadow. | admin 105 of 126 gaps are the tab labels and links; bi 110 of 156; banking 54 of 67 (`admin/scopes`) | Shell component draws `shell.section_tabs` and `shell.rail`; Sutra `page.section` names the current one | 3, 4 |
| 2 | **Route links paint no address.** Shadows link by route (`link: {route, args}`); the vendored painter knows entity links and plain URLs only. | links: 560 in all; terminal-lists 139, bi 58, admin 56, help 27 | painter (row 9) and a host hook: the console owns the route table and builds the address | 9 |
| 3 | **Whole-page states and prose are unpainted kinds.** `alert` (state in words, hint, code, links), `prose` (documents), `group` (nested panels, once per element) draw nothing yet. | texts in state-pages, help, personal, auth-embed, genui; most of build-designer's 357 texts are the long prose of `build/new` | painter 1.4: `alert`, `prose`, `group`; core fragments `page-state`, `article` | 6, 8, 15 |
| 4 | **Row actions and header buttons.** Per-row Edit, Reset password, Disable, Delete (disabled with a reason), header New user. | actions: admin 6, shell 29 (menus), entity-view 53; row-level ones are inside the table gaps | painter: `row-actions`, disabled with a reason; Sutra `requires:` with a reason | 11, 18 |
| 5 | **Heading outline and page title.** The page's `h1` comes from `page:`/the title line, the `h2` of a panel from its title; the painter draws panel titles at one level and the page title in its own frame. | a11y-heading: 97 (every family: the page h1 and each section h2) | Sutra `page:` title (row 4); painter heading levels (row 23) | 4, 23 |
| 6 | **Landmarks.** `form`, `search` (a search bar), `navigation` (breadcrumb, tabs, "Where you are") and `contentinfo`/`banner` are named by the templates; the painter names few. | a11y-landmark: 47 | painter (form and search regions) and the Shell (banner, navigation, contentinfo, skip link) | 3, 23 |
| 7 | **The chrome itself.** The top bar, mega menus, the business date, the server and theme menus, the account menu, the live indicator and the footer are Jinja; the shadow shows the model's parts as plain lists. | shell: 79 gaps over three pages (29 buttons, 18 links, 15 texts, 11 landmarks, 6 controls) | Elements `Shell` fed by the shell model (lane E4); closes when the part draws it | 3, 20, 21 |
| 8 | **Forms.** Field labels, required marks, a hidden field, a select and its options, a check list. | controls: 34 (build-designer 15, personal 3, auth-embed 2, terminal-lists 3) | painter inputs and form field types (row 12); search and filter controls (row 13) | 12, 13 |
| 9 | **Tool surfaces.** Pages a script fills (BI runs, Explain, VaR report grid, designer intake) are shown as a host kind with a text alternative; only their server-drawn skeleton is compared. | bi_runs_admin 90 gaps (mostly the tabs and h1), var_reports 3 | module kind manifest with options, events and a text alternative (row 14) | 14 |
| 10 | **Long conditional prose.** Texts the template writes between elements, with inline code and links, that a markdown panel flattens. | build/new 357 texts; terminal-lists form index (field counts and chips as links) 188 | `prose` with inline spans, a `plural()` function in templates (row 17), cell `sub` | 8, 11, 17 |

## By family

**state-pages (3 pages, 15 gaps).** Confirm-post, Explain, Not found. The alert's words and the "Not now" link are the whole gap: causes 2, 3 and 5. Closes with the
painter's `alert` and route links.

**terminal-lists (2 pages, 356).** Search is near-closed (15: the schedule and export links, the h1). The form index is 341: the pack groups, the chips with their
field counts and their links (causes 2, 3, 10). It is the best candidate for `group` with `each`.

**help (2 pages, 58).** The hub and a section: tiles and rows are route links and headings (causes 2, 5). The article page (`help/guide.html`) needs `prose` (cause 3); it is NOT shadowed:
the capture hook keeps at most 4000 characters of a text, so a guide's captured body is cut and could not be compared with the full page. Lifting that limit for one
page (or choosing a short article) is the first step of the help migration.

**personal (2 pages, 26).** Reports and All alerts: the form, the table and the notes are painted; what is left is links, h1/h2 and three field labels.

**admin (2 pages, 126).** Users and API tokens: 105 of the gaps are the section tabs (cause 1); the rest are row actions and the h1 (causes 4, 5).

**auth-embed (2 pages, 10).** Sign in and the embed sign-in: the alert and the form's heading and landmark (causes 3, 5, 6, 8).

**genui (2 pages, 10).** Ask and My boards, rendered offline (the module is off in the walk): a few words and the h1 (causes 3, 5).

**bi (2 pages, 156).** BI usage and BI runs: the admin tabs (cause 1), the h2 outline of the usage tables (cause 5), the engine's `details` (cause 3).

**build-designer (2 pages, 436).** Build home (63) and New screen (373): the long prose of New screen (cause 10) and the five intake ways, a skeleton the designer
scripts run (cause 9).

**banking (2 pages, 67).** Ad-hoc scopes (64: the admin tabs, cause 1, and the basket table's words) and VaR reports (3: the h1, an h2 and the help link: the
rest of the page is host kinds).

**shell (3 pages, 79).** The chrome of the home page (full top bar), of an Admin page (the tab strip) and of a BI page (the rail). Closes with the Shell.

## What closes what (the order of the burn-down)

1. The 1.4 painter (kinds `alert`, `group`, `prose`; route links; row actions; heading and landmark roles): causes 2, 3, 4, 5, 6, 8, 10: most of the 1,260 gaps outside the entity view and the shell.
2. The Shell part and the `page:` block (cause 1, 5, 7): the section tabs alone are 270 gaps, and the whole shell family.
3. Host kind manifests (cause 9): the tool pages' skeleton and text alternatives.
4. Server data: none found. No gap in this set asks for a datum the server does not already give.

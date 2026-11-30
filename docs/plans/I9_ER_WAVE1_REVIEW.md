<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti platform. Proprietary: see LICENSE. -->
# i9 Wave 1 release-readiness review: Drishti Elements 3.4 and Drishti Rachana 1.2

Read-only review, 2026-11-30 06:20 EST. Nothing was built, run or committed; both repositories were fetched and read from a throwaway
worktree (removed). Plan: [I9_ELEMENTS_RACHANA_PLAN.md](I9_ELEMENTS_RACHANA_PLAN.md).

| Repository | Branch head reviewed | Last tag | Version in the tree |
|---|---|---|---|
| drishti-elements | `origin/i9/elements-3.4` = `origin/i9/rdp-source` = **97551ca** (2026-11-28 19:38) | v3.3.2-ide3 (fe5df54) | 3.4.0-SNAPSHOT |
| drishti-rachana | `origin/i9/rachana-1.2` = `origin/i9/r4` = **fa1ea325** (2026-11-28 19:33) | v1.1.2 (c18c71d4) | 1.2.0-SNAPSHOT / 1.2.0.dev0 |

**Verdict: neither is ready to tag.** Elements 3.4: 4 blockers. Rachana 1.2: 3 blockers (one is the pin order itself).
B = blocks the tag, F = fix or state as carried before the tag, N = note.

## 1. Findings

| # | Sev | Repo | Finding | Evidence |
|---|---|---|---|---|
| 1 | **B** | Elements | **No green run on the head, and the last runs were red.** `test_views_controls_browser::test_the_controls_are_drawn_in_their_places...` fails ("held in the first paint": the grid moved 195 → 290 px when the components came) in both logs of the integration day; nothing was run after the two later commits (63ab9ca buttons, 97551ca rdp-wire) | `~/drishti-bench-scratch/e5-full.log` (14:22: 2 failed, 209 passed; the other is the 10,000-a-second budget test, probably load), `elint-run.log` (14:40: 1 failed, 126 passed, a partial run). No Elements log is newer |
| 2 | **B** | Elements | **The branch does not hold the released line.** It forks from 9d704c4 (v3.3.2) through develop; the 8 commits of v3.3.2-ide1..ide3 (README rewrite, docs reshuffle, IDE launchers) are missing. A tag from this branch would undo them | `git log 97551ca..v3.3.2-ide3` = 8 commits. Changed on both sides: `README.md`, `CHANGELOG.md`, `docs/API.md`, `docs/DESIGN.md`, `docs/VIEWS.md`, `gallery/drishti_catalogue.js`; `docs/VIEWS_DESIGN.md` was deleted there and edited here; 5 more docs deleted there still exist here |
| 3 | **B** | Elements (and Rachana) | **The Arrow page drops every protocol addition of Wave 1.** `rdpArrowPage` reads `rachana.masked` only: a `<name>$reason` column (field metadata `rachana.reason`) is returned as an ordinary data column and the cell is `{$masked: true}` without its reason; `rachana.at`, `rachana.historical` and `rachana.notices` are not read, so an Arrow answer has no `version.at`, is never `historical` and has no notices | PROTOCOL 3.2, 5.2; `page.json` `arrowSchemaMetadata`. `drishti_rdp-wire.js` `rdpArrowPage` (reads table, epoch, seq, total, next, totals, schema). It is a copy of Rachana's `data_client.js` `arrowPage`, which has the same gap; only the Python checker reads them (`protocol_check.py:136-172`) |
| 4 | **B** | Elements | **Step 0b's schema was never taken in: the painter is still contract 1.2.** `CONTRACT = "1.2"`, pin 038ea4bb. drishti-views reads `historical` and `PanelView.notices`, but never `ViewModel.maskReasons` (no `registerMaskReasons` from a view) and never `Cell.masked`; views cells print the plain `MASK`. A 1.3 ViewModel paints (unknown fields are notes; errors under `strict`), but a mask's reason never reaches the reader through the painter | `drishti-views/src/drishti_views-schema.js:21`, `spec/drishti_viewmodel.pin.json`, `tests/support/fire_cases.json`; no `maskChip`/`maskText` in `drishti-views/src` or `drishti-inputs/src`; `drishti_views-data.js:59` |
| 5 | **B** | Rachana | **Library `core` 1.2.0 has two contents.** v1.1.2 shipped `core` 1.2.0 (seven screen fragments); the head changes four fragments and the manifest under the same version | `git diff v1.1.2 fa1ea325 -- libraries/core`: `data-table`, `record-card`, `tabbed-views`, `tree-table` `.v1.fragment.yaml`, `MANIFEST.sha384`, `core.rachana-lib.yaml` (`version: 1.2.0` on both sides). Must be `core` 1.3.0 |
| 6 | **B** | Rachana | **Vendored Elements is `3.4.0-dev` at 63ab9ca**, one commit before the head (no rdp-wire) and untagged. Pin order: Elements v3.4.0 first, then re-vendor | `js/vendor/README.md`, `drishti-elements-pack.json` (`"elements": "3.4.0-dev"`); 20 files name the folder (list in step R2) |
| 7 | **B** | Rachana | **No full verify on the head.** Last full green `./mvnw verify` is the integration head 09faf12a, before R4; the R4 head ran only `-rf :rachana-guards` (green after two red tries), though R4 changed `java/pom.xml` and `rachana-server/pom.xml` | `rchint-verify.log` (18:58 BUILD SUCCESS, 09faf12a); `r4-verify.log`, `r4-verify2.log` red; `r4-verify3.log` 19:33 `rc=0`, four lanes green |
| 8 | F | Elements | **`rdpFollow` always POSTs `{base}/changes`.** The minimal form is `GET {base}/changes?table=&after=`; POST is for a filtered, conflated or windowed stream. A host with only the GET form (and the conformance adapter's path) is never reached. `data_client.js` uses GET (EventSource) for the plain stream | PROTOCOL 4, 8.2, 15; `drishti_rdp-wire.js` `rdpFollow`; `data_client.js:210-226` |
| 9 | F | Elements | **Capabilities used without being declared** ("a reader MUST NOT"): `asOf` is sent without `asof`; `filter`, `everyMs`, `window` in follow without `changes.filter` / `changes.window`; `write` without `write`. Checked today: sort, filter, group, offset, changes, arrow. A version `{epoch, seq}` as `asOf` (`snapshot`) is treated as historical | PROTOCOL 2, 6.4; `drishti_rdp.js` `getRows`, `subscribe`, `write` |
| 10 | F | Elements | **Bridge:** `welcome` is ignored and `baseDocument()` resolves null over the bridge, so `maskReasons` are never registered there; `ping` is not answered; `gap` is read although `bridge.json` has no such message (harmless) | PROTOCOL 12; `RdpBridge.receive`, `rdpSource` `send` |
| 11 | F | Elements | **No allow-list:** any `base` is called. PROTOCOL 9: only the configured base and the host's allow-list (default same origin). `DataClient` refuses with `rdp.forbidden`; that check must exist before `data_client.js` retires | `rdpSource` (no origin check); `data_client.js` constructor |
| 12 | F | Elements | **Patch and error details lost:** a patch's `top` (16) is dropped; `reset` becomes a resync; a gap's `expired` is not passed on; `rdp.cursor.invalid` (410) does not restart the cursor walk; a decimal filter value goes as a JSON number (no `type: decimal`, section 7); a null group key is `== {lit: null}`, not `is-null`; the SSE reader splits on LF LF only | `drishti_rdp.js` `subscribe.handle`, `getRows`, `nodeOf`; `rdpFollow` |
| 13 | F | Elements | **Transport scope:** `GET /tables/{name}/rows`, the one read a host MUST offer, is never used (always `POST /query`); changes never travel over drishti-events (`rdp.<table>` topics, 8.2), only the minimal SSE form, the bridge or a host hook. Not a defect against `data_client.js`, but it is what ELM-011 asked | PROTOCOL 1, 8.2 |
| 14 | F | Elements | **`rdpSource` was never run against the protocol.** Its tests are fakes written from the code (`rdp.test.mjs`, `rdp-wire.test.mjs`, one browser test). ELM-011's acceptance is "passes the conformance vectors as a client". Findings 3 and 8 to 12 are what such a run finds | commit 97551ca; no use of Rachana's reference host in `tests/` for rdp |
| 15 | F | Elements | **Plan items neither built nor written as carried:** L15 (`when` shape check in `Form`), L16 (status chip on tree nodes), `spans` as a views kind, the views dataset form `{rdp: ...}`, the tree `loadChildren` adapter, the mask chip in views and inputs (finding 4), the notice option on grid, chart, graph and tree chrome (ELM-004: only the core slot, views panels and the live lane have it) | no diff in `drishti-tree/src` but the spans files; no `when` change in `drishti_form.js`; no `rdp` or `spans` in `drishti-views/src`; CHANGELOG 3.4.0 names none |
| 16 | F | Both | **M2 "one client" is not met.** Rachana keeps `data_client.js` (420 lines), stated in its CHANGELOG; Elements then copied its wire into `drishti_rdp-wire.js`, so two copies exist until Rachana moves. Rachana's sentence "`rdpSource` has no Arrow or NDJSON pages, bridge ..." is false once 3.4.0 is vendored | Rachana CHANGELOG 1.2.0 first entry; `rachana_view.js:31`, `screen_host.js:11` |
| 17 | F | Rachana | **Two existing conformance cases were edited** (the rule is "added, never edited"): `live/readers.yaml` (a hidden row's change was an empty patch, now no message) and `problem/state.yaml` (`url: true` no longer RCH-2023); `FROZEN.sha384` moved. Both follow owner decisions (D33, RCH-002), but a v1 host that passed 1.1.2 (Drishti's bridge) must be checked again | `git diff v1.1.2 fa1ea325 -- conformance` |
| 18 | F | Both | **Release texts.** Elements: README "today **3.3.2**" and the `dist/drishti-elements-3.3.2` path; CHANGELOG keeps "## 3.3.3 (unreleased)" under 3.4.0 (3.3.3 is folded in, never tagged); `-SNAPSHOT` in the manifest, every bundle, the catalogue and API.md. Rachana: README "core, built, 1.1.0 (34 fragments)"; `(unreleased)`; `-SNAPSHOT` / `.dev0` | `README.md:77,82`; `CHANGELOG.md:20,82`; Rachana `README.md:133` |
| 19 | F | Elements | A panel notice of tone `ok` (contract 1.3) is drawn as `info`: the painter does not map `ok` to `good` (`rdpSource` does) | `drishti_restricted.js:132`, `drishti_views-panels.js:78` |
| 20 | F | Rachana | `tools/release/release.py` runs `mvnw clean verify` with no `-Dmaven.repo.local` (rule: never write `~/.m2`) and refuses any branch but `main` | `release.py:64-66` |
| 21 | N | Both | **Contract 1.3 is append-only (checked):** 3 new definitions (`Masked`, `Notice`, `AsOf`), 5 new optional properties (`ViewModel.maskReasons`, `asOf`, `historical`; `Cell.masked`; `PanelView.notices`), nothing removed, no `required` changed. No existing golden or example changed; conformance: 7 files added, 2 edited (finding 17). `Request.forPainter("1.2")` leaves the additions out. `protocol_pending.yaml` is empty | script over `spec/1/viewmodel.schema.json` at both commits; `rachana-compat` SUCCESS in `rchint-verify.log` |
| 22 | N | Both | **Clean:** licence header on every file changed since the tags (generated bundles apart); no source file over 2,500 lines (largest 966; only generated bundles, API.md and schema data are above); no CDN address; every Elements asset is `drishti_`; hand-made button guard lowered to 164; every commit is ajsinha, no attribution lines |
| 23 | N | Both | Stale lane worktrees to remove once merged: `drishti-lanes/elements-34` (0e604ee, 23 behind), `rachana-12`, `rachana-r1` (and the older `rachana-11`, `-111-build`, `-112`, `-examples`) |

### Plan items (section 4 of the plan)

| Lane | State | Evidence |
|---|---|---|
| 0a protocol words, contract 1.3 schema | done | 78f1e452, 9d3e3a47; PROTOCOL 3.2, 6.4, 9.1, 11 |
| 0b core mask chip, notice slot, `restricted` | done, **except "the contract schema taken in"** (finding 4) | 0e604ee |
| E1 core | done; L12 toast sheet, L13 `groupOrder` present | a40bcc3 |
| E2 events | done | fc1e6da |
| E3 graph | done | 1643f8b |
| E4 spans | done as a component; not a views kind; **L16 missing** | 1a6b312 |
| E5 views + inputs | done; **L15 missing**; no chip in views cells | 6421323 |
| E6 data + grid | `rdpSource`, `toRdpFilter`, `rdpLiveSet`, D-E3 done; adapters and `{rdp:}` missing; protocol findings 3, 8 to 14 | 605d2bb, 97551ca |
| R1 protocol | done; 164 protocol cases on three hosts | 11b94759, 606b8ab3, b333e5d1 |
| R2 compiler | done (`requires`, `url: true`, `profile-keys: pass`, contract 1.3) | 3793d0b6 |
| R3 libraries | done; version clash (finding 5) | 4b3f0fed; D-R5 shipped in v1.1.2 |
| R4 view | Worker, `as-of`, `registerKind` done; **`data_client.js` not retired** (carried in the CHANGELOG) | fa1ea325 |
| RCH-007 pair table | not written (index repository `COMPATIBILITY.md`); licence in force | step P1 |

### Vyuha requests Wave 1 claims (`vyuha-labs/docs/design/drishti-enhancement-requests.md`, P0)

| Closed as asked | Partly: say so to Vyuha | Not in Wave 1 by decision |
|---|---|---|
| ELM-001, 002, 005, 006, 007, 008, 009, 010, 012, 013; RCH-001, 002, 003, 007 (licence, tags) | **ELM-003** (no chip in views cells or read-only form fields); **ELM-004** (no notice option on grid, chart, graph, tree); **ELM-011** (no client conformance run, no `{rdp:}` dataset, no tree adapter, no drishti-events transport, Arrow reasons lost); **RCH-004** (painter half: finding 4; no painter vectors); **RCH-006** (client not shared with ELM-011; "fallback allowed") | RCH-005 (D34, no Rust) |

## 2. Gate commands and their last result

| Repo | The gate | Last result |
|---|---|---|
| Elements | `python3 tools/run_tests.py -n 8` (Node tests, pytest parallel, budget tests alone; a skip fails), plus the rendered gallery sweep in both themes | **red** on 2026-11-28 14:22 and 14:40, before the last two commits; never run on 97551ca |
| Rachana | `cd java && ./mvnw -B clean verify` (Java tests, then the lanes conformance, protocol, pytest, browser of `tools/gate/verify_lanes.py`) | full green on 09faf12a (18:58); on fa1ea325 only `-rf :rachana-guards` green |

## 3. Release steps, in order (after the Drishti release frees the machine)

Work in lane worktrees under `~/IdeaProjects/drishti-lanes/`, never in the host folder's clones. Heavy commands through
`~/.cache/drishti-lanes/heavy.sh`. Commits as `git -c user.name=ajsinha -c user.email=ajsinha@gmail.com`. No tag and no push to
main without a passing Fable gate and the owner's OK.

**Elements 3.4.0 (first)**

- E1. `elements-34` worktree: fast-forward to `origin/i9/elements-3.4` (97551ca); `git merge v3.3.2-ide3` and resolve README, CHANGELOG,
  DESIGN, VIEWS (move the 3.4 text of `VIEWS_DESIGN.md` into DESIGN / VIEWS, keep the deletions); API.md and the catalogue are regenerated.
- E2. Fix findings 3, 4 and 8 to 12 (and 19); decide 13 and 15 with the owner: build, or write each as carried in the CHANGELOG.
- E3. Take in the contract: `python3 tools/views/gen.py --sync <rachana worktree at its 1.2 head> --commit <hash>` and
  `node tools/views/fire_fixture.mjs --pin <hash>`; `CONTRACT` becomes 1.3.
- E4. Version commit: `"elements": "3.4.0"` in `elements/drishti_elements.json`; `python3 tools/elements/build.py`;
  `python3 tools/docs/elements_api.py` and `elements_catalogue.py`; CHANGELOG "## 3.4.0 (date)" with the 3.3.3 entries folded in;
  README version and counts from the file system.
- E5. Verify: `heavy.sh python3 tools/run_tests.py -n 8` must end "every pass green, nothing skipped" (finding 1 fixed, not skipped);
  the gallery sweep in both themes (`~/drishti-bench-scratch/elements-gallery-check/check_gallery.py`); `rdpSource` against Rachana's
  reference host (finding 14).
- E6. Fable gate, owner's OK; merge to `main`, `git tag v3.4.0`, push; `python3 tools/elements/cli.py dist`.

**Rachana 1.2.0 (second)**

- R1. Lane worktree on `origin/i9/rachana-1.2` (fa1ea325).
- R2. Re-vendor from the tag: at v3.4.0 run `python3 tools/elements/cli.py pack --libs core,views,events,chart,grid,graph,tree,data
  --data --label 3.4.0`; `git mv js/vendor/drishti-elements/3.4.0-dev js/vendor/drishti-elements/3.4.0`, copy the pack over it; replace
  `3.4.0-dev` in: `js/vendor/README.md`, `java/pom.xml` (`drishti.elements.version`), `java/rachana-server/pom.xml`,
  `python/pyproject.toml`, `python/src/drishti_rachana/assets.py`, `python/tests/test_forms_live_assets.py`, `rachana_view.js`,
  `rachana-cli/src/build.js`, `site.js`, `rachana-cli/README.md`, `rachana-studio/src/studio.html`, `tools/sajha/spa/index.html`, the
  five `js/packages/rachana/test/*.html`, `docs/IN_YOUR_APP.md`, `RACHANA_IN_FLASK.md`, `RACHANA_IN_SPA.md`.
- R3. Library `core` to 1.3.0 (`rachana lib build`: exports, MANIFEST); fix `arrowPage` (finding 3) or move `<rachana-view>` onto
  `rdpSource` and delete `data_client.js` (finding 16; owner's choice, else reword the CHANGELOG sentence and carry it).
- R4. Version commit: 1.2.0 in the poms (`./mvnw -Pjs versions:set -DnewVersion=1.2.0`), the Facade, the conformance runner, the four
  `package.json`, `pyproject.toml` and `uv.lock`; `python3 tools/js/build_js.py`; committed bundles and `SHA256SUMS`; CHANGELOG
  "## v1.2.0 (date)"; README (`core` 1.3.0, the fragment count, Elements 3.4.0).
- R5. Verify, full and from the root: `cd java && heavy.sh ./mvnw -B -Dmaven.repo.local=$HOME/drishti-bench-scratch/<lane>-m2 clean verify`.
- R6. Fable gate, owner's OK; merge to `main`; `MAVEN_ARGS=-Dmaven.repo.local=...` then `python3 tools/release/release.py 1.2.0 --dry-run`,
  then without `--dry-run` (it tags v1.2.0 locally and writes `dist/rachana-1.2.0-pinned.zip`); push the tag.

**After both**

- P1. Index repository: the pair row in `COMPATIBILITY.md` (Rachana 1.2.0, Elements 3.4.0, ViewModel contract 1.3, Data Protocol v1)
  and `platform.yaml`.
- P2. Drishti's own bridge against the edited cases: `rachana conformance protocol --base <url> --with-live` (finding 17), in Drishti's lane.
- P3. Remove the merged lane worktrees (note 23); a line to Vyuha on the partly closed items.

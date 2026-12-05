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
# i9d dev pins (not releases)

Status: not built into a release; the pins stand until the products tag, then this file is deleted.

Between releases the i9d integration branch (`i9d/develop`) builds against development states of Rachana and Drishti Elements, so GenUI and
the host hooks can be wired to Rachana language level 1.4 (ViewModel contract 1.5) before those products tag. Every place a pin touches is
the same as for a release pin (the `Pin Rachana 1.4.2` commit 8f83007be4 lists them); the version strings say they are dev pins. Before the
i9d tag each pin is replaced by the product's release (version, tag, docs folder, vendored tree) and this file is deleted.

| Product | Pinned as | Source | What it holds |
|---|---|---|---|
| Rachana | `1.5.0-i9d-SNAPSHOT` (`drishti.rachana.version` in the root `pom.xml`) | drishti-rachana, branch `i9d/domain-libs`, commit `86c40022` (the jars in `i9d-m2` were installed at 20:48 on 2026-12-04, from a clean clone of that commit with only the pom versions changed, `-pl '!rachana-guards'`: level 1.4 landmarks (`landmark: {role, label}` on any panel), `submit` for the controls (one button or a list, each applying the controls it names), a table's `caption` and `Table.rowActions` for a table with no row to show its actions, a panel's `code` as a template; before it the pin was `3c480b0d`: starting values and the `text` control, then `8deebe2c`, `1de8bd0e`) | language 1.4 complete with level mixing (reference links, cell route links, anchors, `string`/`join`, host-kind placement), ViewModel contract 1.5, core library 1.5.0, the domain libraries, the `ViewBuilder` host seams (host `ScreenWire`, `Request.withLinked`, `withBinds`/`BindRunner`), the GenUI kit 0.3.0 (`describe_links`, RGK-135) |
| Drishti Elements | `3.6.0-dev` (`drishti.elements.version`; `drishti-console/web/static/vendor/drishti-elements/3.6.0-dev/`) | drishti-elements, branch `i9d/elements-parity`, commit `2405a5d` | the painter of contract 1.5 (page, overlays, form answers, route links, landmarks, submit buttons, captions), the Shell, the icon library, the tree tools (`tableTools.tree`), parity fixes P1 to P7; the pinned schema copy and fire cases are at Rachana `86c40022` |

## How the Rachana jars were made

The poms of a clean clone of `1850faa2` (first built at `69adbb5d`, rebuilt at `50b88a87`: the polished libraries on the new doc keys, the plan push-down fix for columns read only by `sub`, templates and row actions; rebuilt at `1850faa2`: the three `ViewBuilder` host seams lane H1 delegates through) were set to `1.5.0-i9d-SNAPSHOT` (13 files, the version element only; nothing else changed) and
`./mvnw -o clean install -DskipTests` installed them into the lane's own Maven repository `$HOME/drishti-bench-scratch/i9d-m2` (seeded from
`i9c-m2`; `~/.m2` and `i9c-m2` untouched). The product's own constants (`Facade.VERSION`, `Cases.VERSION`) still say 1.4.2.

## The copies

- Product documents: `tools/docs/product_docs.yaml` pins tags `v1.5.0-i9d-SNAPSHOT` and `v3.6.0-dev` (no such tags exist); the copies under
  `docs/products/rachana/v1.5.0-i9d-SNAPSHOT/` and `docs/products/elements/v3.6.0-dev/` were read with
  `tools/docs/product_docs.py --ref rachana=50b88a87 --ref elements=0391ecd` (the documents are not re-read for these pins; the next docs wave does); Help, the docs corpus and the guides link those folders.
- GenUI shared cases (`kernel/drishti-server/src/test/resources/genui/check_cases.json`, `ranking_cases.json`, `drishti_shapes.json`): the
  kit's files at `50b88a87` are the same as at v1.4.2 (compared), so nothing was copied; their source note names this pin.
- Elements: the tree `tools/elements/cli.py dist` built in a fresh clone of `2405a5d` (VENDOR.md's procedure), Drishti's own libraries
  (drishti-insight, drishti-<app>) and the render folder (`render/3.6.0-dev/`) rebuilt against it; the module ranges say `>=3.6 <4`.

## Not moved by a dev pin

- CI (`.github/workflows/fast.yml`, `windows.yml`) still checks out Rachana `v1.4.2`: a branch head cannot give the dev version's jars; CI
  moves with the release tag.
- The installed `.dmod` files of a lane are build products: rebuild them (`python tools/drishti.py build modules`) after the module ranges
  changed.
- The host's language level is its own decision, not a pin's: it is 1.4 since lane H2 (`DrishtiRachana.LEVEL`); the packs' Sutras keep their declared 1.2
  and 1.3 and the pack generators stay at 1.3. A host at 1.4 does not start against Rachana v1.4.2, which is why CI waits for the Rachana 1.5.0 tag.

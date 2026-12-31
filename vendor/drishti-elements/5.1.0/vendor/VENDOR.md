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
# Vendored front-end libraries

Everything Drishti Elements loads is served from the release tree: no CDN, no external URL. Each library keeps its licence file beside it.

| Library | Version | Licence | Where | In git | Loaded by |
|---|---|---|---|---|---|
| **axe-core** (accessibility checks; used by the tests only, never loaded by a page and not part of a release) | 4.10.2 (`axe.min.js` sha256 `c24f097bd2f451d4f933e8bc7d8d539f8672a2ebcb5cc9f9f3eec8ca9470a0c1`) | MPL-2.0 (`LICENSE`, `LICENSE-3RD-PARTY.txt`; Copyright Deque Systems, Inc.), unchanged | `axe-core/` | yes | tests/test_elements_a11y_browser.py |
| Apache ECharts (local changes: `echarts/PATCHED.md`) | 6.1.0 | Apache-2.0 (`LICENSE`, `NOTICE`; `LICENSE-d3` for the d3 code it bundles) | `echarts/` | yes | drishti-chart |
| **Natural Earth** country boundaries, 1:110m scale (the map visual: countries only, no tiles, no CDN) | 5.1 (nvkelso/natural-earth-vector, `ne_110m_admin_0_countries`) | Public domain (naturalearthdata.com/about/terms-of-use) | `echarts/maps/world-countries.json` (176,138 bytes: coordinates rounded to 2 decimals, properties reduced to `name`, `iso2`, `iso3`; 177 features) | yes | drishti-chart's `map` kind and its geo part (`drishti_chart-geohelper.js`: the map helper of drishti-views' map panels, loaded the first time a view has a map); fetched on first use, `/embed/v1/world-countries.json` for the `<drishti-report>` element |
| **Natural Earth** admin-1 (states, provinces, counties), 1:10m scale, simplified (the map's regions: a click on a country opens its regions) | 5.1 (nvkelso/natural-earth-vector, `ne_10m_admin_1_states_provinces`) | Public domain (naturalearthdata.com/about/terms-of-use) | `echarts/maps/regions/<ISO3>.json` (251 files, about 7 MB in all, the largest under 200 KB; made by `tools/maps/build_regions.py`, see `regions/README.md`) and `echarts/maps/world-points.json` (the countries too small for the 1:110m shapes, one point each) | yes | a map that opens a country, and a view's map panel of one country's regions (`mode: region`: the United States' states with Alaska and Hawaii as insets, Canada's provinces and territories, every other country's first-level regions) through the geo part; each file is fetched the first time that country is drawn; `/embed/v1/regions/<ISO3>.json` for the elements |
| **World regions** (the grouping of countries into sub-regions and continents: the map's world-regions level and a host's own server may read the same table) | Natural Earth 5.1 admin-0 map units, fields `REGION_UN` and `SUBREGION`, derived by `tools/maps/build_world_regions.py` into `data/world-regions.yaml` | Public domain (naturalearthdata.com/about/terms-of-use). **Not** the UN Statistics Division's M49 list: its terms of reuse are not plainly public domain, so the grouping is derived from Natural Earth's own fields | `compute/drishti-rachana/src/main/resources/world-regions.yaml` (the one home; the chart's `drishti_world-regions.js` is generated from it) | yes | the map, the server |
| ECharts GL (one local change: `echarts-gl/PATCHED.md`) | 2.1.0 | BSD-3-Clause (`LICENSE`) | `echarts-gl/` | yes | drishti-chart's 3D trace (loaded the first time one is drawn) |
| CodeMirror 5 (npm `codemirror@5.65.21`, tarball sha1 `cacf320606c5450ad3b3da34bb9c666afec21068`; `codemirror.js` sha256 `e98aac5ffa07bae58acd4ff07c4293059f8921c0ae0eba506929d8c6f41c9288`; the last 5.x) | 5.65.21 | MIT | `codemirror/` | yes | Studio, Build |
| **Bootstrap Icons** (the ONE icon library of Elements: Rachana's icon names and every id Drishti's shell and console draw; the font file is the source, the outlines are read from it by `tools/icons/build_icons.py` with the standard library and written as SVG path data on a 16 by 16 grid; nothing from it is loaded by a page) | Bootstrap Icons 1.13.2 (npm `bootstrap-icons`, tarball sha1 `5f77e89f4bc80940185a3f1dab1b4878b9119b9c`; `bootstrap-icons.woff` sha256 `24929e8a44da027588f833d4e82240ee734bd65bf962b08b0545af58a9ce80fa`, the same font file as Drishti's console): 2,078 icon names | MIT (`LICENSE`, Copyright The Bootstrap Authors) | `bootstrap-icons/` (the font `bootstrap-icons.woff`, its name table `bootstrap-icons.css`, the licence; 123,384 bytes of font, not shipped) | yes | drishti-views' icons part (`drishti_views-icons.js`: 237 outlines, loaded the first time something draws an icon: the painter's panels, actions, tabs and alerts, the Shell, a host page's `iconEl(name)`); data in `elements/drishti-icons/src/drishti_icons-data.js` |
| **Apache Arrow JS 21.2.0** (read big tables as Arrow where a host serves them) | 21.2.0 (npm `apache-arrow`, published 2026-07-21; tarball sha1 `3adc16eb816202687782065836cda6092ff7db51`; file sha256 `4d60150a8a5ab2f62322fb5aeb4e867039ef5be674cb65e687c68a30fab070bb`) | Apache-2.0 (`LICENSE`, `NOTICE` beside it; the licence text lists the code bundled into it) | `apache-arrow/21.2.0/Arrow.es2015.min.js` (the package's ES2015 UMD build, `window.Arrow`; its `# sourceMappingURL` comment removed) | yes, 192,519 bytes (51,442 gzip -9) | drishti-data-core (`ARROW_VENDOR`), loaded only when a page reads Arrow |
| terser (the minifier of the build; `tools/vendor/terser/terser.cjs`, sha256 `4fff1001598642bc5019957a5f31bb4da972508a74d213d9ec64371efa802b97`; from the system package `node-terser` 5.46.1-4, unchanged) | 5.46.1 | BSD-2-Clause (`LICENSE`) | `tools/vendor/terser/` | yes | the build (`build.py`, `dist`, `pack --min`); no page |
| @jridgewell source-map 0.3.2, gen-mapping 0.3.2, trace-mapping 0.3.17, sourcemap-codec 1.4.14, resolve-uri 3.1.0, set-array 1.1.2 (terser's source maps; from the system package `node-ampproject-remapping`, unchanged) | as listed | MIT (`jridgewell/LICENSE`) | `tools/vendor/terser/jridgewell/` | yes | the build; no page |

**Apache Arrow JS: updating and checking.** `npm i --ignore-scripts apache-arrow@<v>` in an empty folder outside the repository, copy `Arrow.es2015.min.js` without its last line (`//# sourceMappingURL=...`), `LICENSE.txt` as `LICENSE` and `NOTICE.txt` as `NOTICE` into `apache-arrow/<v>/`, and change `ARROW_VENDOR` in `drishti-data-core`. `grep -E 'https?://'` over the folder must find only the licence URL in the file's header comment (no source map, no worker, no remote fetch).

## Algorithms and published constants used (no third-party code copied)

Elements' own sources were scanned (foreign copyright lines, "adapted from", pasted snippets, minified code): none found. Two places use a
published method, written independently: the **Equal Earth** projection's four polynomial coefficients (Šavrič, Patterson and Jenny, 2018,
*International Journal of Geographical Information Science*; d3-geo-projection, BSD-3, publishes the same constants) in
`elements/drishti-maps/src/drishti_chart-geo.js`, and the standard **CRC-32** (IEEE 802.3) table in the zip writer of
`elements/drishti-grid-model/src/drishti_export.js`. Constants and algorithms are not code; they are credited here so the notices stay complete.

## The notice file of a release

`tools/elements/dist.py` writes `THIRD-PARTY-NOTICES.txt` at the root of the release tree from the table above: each library's name, version and
licence, then every licence, NOTICE and PATCHED.md text under `vendor/`. A folder under `vendor/` that no row names stops the distribution.
A product that vendors the release tree ships the file with it.

Beside it, `tools/elements/sbom.py` writes `drishti-elements.cdx.json`, the software bill of materials (CycloneDX 1.5, JSON): one component
per library (its bundle's SHA-256 and SHA-384, the libraries it requires and the vendored rows it loads) and one per row of the table above
(version, licence, the npm package URL where the row names one, the path and a digest of it, whether the release ships it, and a pointer to
`PATCHED.md` where it was changed). It reads this table with the same reader as the notices; `tests/test_elements_sbom.py` checks the two agree.
`python3 tools/elements/sbom.py --out <file>` writes the bill of the repository as it stands, without a build. A changed vendored file carries a notice at its top that it was changed
(`echarts/PATCHED.md`, `echarts-gl/PATCHED.md`).

## Licence policy

Only these licences are vendored: MIT, Apache-2.0, BSD-2-Clause, BSD-3-Clause, ISC, SIL OFL 1.1, MPL-2.0 (unmodified), public domain or CC0, PSF.
Anything else (GPL, AGPL, LGPL, SSPL, CC-BY-NC, CC-BY-ND, the Commons Clause, BUSL, or an unknown licence) is refused by
`tests/test_vendor_licences.py`. Every folder here has a row above, its licence file beside it, and Apache-2.0's NOTICE where upstream
ships one (ECharts, Apache Arrow JS).

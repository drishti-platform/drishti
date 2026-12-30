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
# Versions, stability, deprecation and support

This page is the promise an application that uses Drishti Elements can plan on. It applies from 5.0.0. It says nothing about the right to
use Elements: that is in [LICENSE](../LICENSE).

## One version

Every library has the same version, `major.minor.patch` (semantic versioning): the `elements` key of
[elements/drishti_train.json](../elements/drishti_train.json). A released version never changes: the same version is the same bytes.

| Release | May contain | An application on a stable name |
|---|---|---|
| patch (5.0.x) | fixes, security updates of a vendored engine | upgrades without a change |
| minor (5.x) | additions, new deprecations | upgrades without a change |
| major (6.0) | removal of names deprecated long enough, other breaking changes, each listed in the CHANGELOG with what to do | reads the CHANGELOG first |

## Stability tiers

Each library's manifest (`elements/<library>/drishti_library.json`, key `stability`) says one tier. The tier is printed on the library's page of
the [reference](API.md), in [LIBRARIES.md](LIBRARIES.md) and in the release's `drishti-elements.json`.

| Tier | What it means |
|---|---|
| `stable` | The public interface is covered by this promise: exported names, the options and events documented in the reference, custom element tags and their attributes, the library's name and bundle file. |
| `preview` | Ready to use, still settling. It may change in a minor release; the CHANGELOG says what changed. Pin an exact version. |
| `internal` | Loaded by another library, not for an application to name. It may change or go in any release. |

**From preview to stable.** A preview library becomes stable after one minor release in which its interface did not change and its browser,
accessibility (axe), right-to-left and phone tests ran green; the CHANGELOG of that release says so. A library made stable names those four
tests in the stable tier's gate (`tests/test_elements_policy.py`), which fails when one is missing, and a stable library requires no preview
library. `drishti-inputs-more` and `drishti-kits` are stable from their first release, 5.0.0, on that gate.

Not part of the interface in any tier: names that start with `_` or are marked private, the DOM a component draws and its class names (except
the parts documented in [WEB_COMPONENTS.md](WEB_COMPONENTS.md)), the layout of `src/` below a library's entry, the text of messages, and the
bytes of the bundles. Design tokens (`--d-*`) that [Theming](topics/theming.md) names are public.

## Upgrade promise

- **At most one major release a year.**
- **A name is deprecated for at least two minor releases before a major removes it.** In that time it keeps working.
- **The previous major gets fixes for 12 months** after the next major: security updates and fixes of defects that stop an application working.
  New features go into the current major only.

A security problem that cannot be fixed without a breaking change is the one exception: it is fixed at once, and the CHANGELOG says what broke.

## How a name is deprecated

1. The CHANGELOG entry of the minor release names it, what replaces it and the earliest major that removes it.
2. The reference page of the library says the same beside the name; where the name is an option or a call a page makes, it warns once in the
   browser console.
3. `tools/elements/migrate.py --scan <folder>` lists the places in an application that still use a name in its table.
4. A major release removes it, at least two minor releases later. The names deprecated now are in [Earlier spellings](#earlier-spellings).

## Support

- **What is supported:** the newest release of the current major, and of the previous major for 12 months.
- **Questions and defects:** the repository's issue tracker. Say the version, the browser and the smallest page that shows the problem.
- **Security problems:** privately, as [SECURITY.md](../SECURITY.md) says.

## Browsers

Elements is written for the current and previous major versions of Chrome, Edge, Firefox and Safari, desktop and mobile. The browser tests run on Chromium (Chrome and Edge) and on Firefox (`tools/run_tests.py --engines firefox`); Safari (WebKit) is not tested. What each run covers is in [ACCESSIBILITY.md](ACCESSIBILITY.md#results).

## Earlier spellings

A name that a later release replaces keeps working as an **earlier spelling** until the major release named in the table, and says so
once per page in the browser console (the kernel's one deprecation channel). Where both spellings are written, the new one wins. A saved
state or view written with an earlier spelling reads the same and is written back with the new one. `python3 tools/elements/migrate.py
--scan <folder>` lists every earlier spelling in an application (finding `old-option`); `--table` prints this table.

<!-- earlier-spellings: generated by tools/elements/renamed.py --write -->
| Earlier spelling | Write instead | Kind | Works until |
|---|---|---|---|
| `aggFunc` | `agg` | column definition | 6.0.0 |
| `enableRowGroup` | `canGroup` | column definition | 6.0.0 |
| `enablePivot` | `canPivot` | column definition | 6.0.0 |
| `enableValue` | `canAggregate` | column definition | 6.0.0 |
| `columnGroupShow` | `showWhen` | column definition | 6.0.0 |
| `lockPosition` | `fixedPlace` | column definition | 6.0.0 |
| `lockPinned` | `fixedPin` | column definition | 6.0.0 |
| `cellClassRules` | `cellRules` (a list of `{when, class}`; the map is converted) | column definition | 6.0.0 |
| `rowClassRules` | `rowRules` (a list of `{when, class}`; the map is converted) | grid option (model) | 6.0.0 |
| `getDataPath` | `getTreePath` | grid option (model) | 6.0.0 |
| `isServerSideGroup` | `hasChildren` | grid option (model) | 6.0.0 |
| `getServerSideGroupKey` | `getTreeKey` | grid option (model) | 6.0.0 |
| `groupDefaultExpanded` | `openLevels` | grid option (model) | 6.0.0 |
| `alignedGrids` | `alignWith` | grid option (view) | 6.0.0 |
| `sideBar` | `sidePanel` | grid option (view) | 6.0.0 |
| `statusPanels` | `statusItems` | grid option (view) | 6.0.0 |
| `floatingFilters` | `filterRow` | grid option (view) | 6.0.0 |
| `grandTotalRow` | `grandTotalAt` | grid option (view) | 6.0.0 |
| `applyTransaction` | `applyChanges` | GridModel and Grid method | 6.0.0 |
| `applyTransactionAsync` | `queueChanges` | GridModel and Grid method | 6.0.0 |
| `rowDataUpdated` | `rowsChanged` (DOM `drishti:rows-changed`) | grid event | 6.0.0 |
| `columnVisible` | `columnVisibilityChanged` (DOM `drishti:column-visibility-changed`) | grid event | 6.0.0 |
| `aggFunc` | `agg` | key of the datasource request (both are sent until the removal) | 6.0.0 |
<!-- /earlier-spellings -->

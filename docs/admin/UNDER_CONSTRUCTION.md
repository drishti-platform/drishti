<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# Under construction: what depends on work not built yet

Generated from [`config/under-construction.yaml`](../../config/under-construction.yaml) by `tools/under_construction.py` (do not edit by
hand; `--check` fails when this page is stale or the registry names a place that does not exist).

Some figures, panels, menu items and pages depend on engines or decisions that are not built yet: a figure that is stored rather than
computed, or a contract still to come. The registry lists each one with the release that builds it and how a person meets it until then:

- **under-construction**: shown, with the words *Under construction* (a chip) in place of its value;
- **hidden**: left out.

The data stays where it is; only what is displayed changes. **One mechanism:** the server rewrites a kind's Sutra when it is matched to a
document (strip items and kv or table columns by their bind, panels by their id), so the console, the phone display, pivots and the client
renderer read the same answer (the figure's tone is `uc`, drawn as the chip); the console reads the same file for its menu items and help
pages. A new item that depends on unbuilt work is registered in the same change
([BUILD_GUIDE.md, Unbuilt work](../guides/BUILD_GUIDE.md#unbuilt-work-the-under-construction-registry)).

Settings: `drishti.under-construction.file` (server, `DRISHTI_UNDER_CONSTRUCTION_FILE`, default `./config/under-construction.yaml`, else the
file beside the packs folder) and `under_construction.file` (console, default `../config/under-construction.yaml`).


| Item | What | Treatment | Built in | Where it shows |
|---|---|---|---|---|
| **counterparty-stored-net-mtm**: The counterparty master's stored net MTM: the computed one, from the trade valuations, is shown beside it and stays | field | under-construction | decided by the product owner (computed, or lifted from stored data) | the `counterparty` page: `$.NET_MTM`, `@.NET_MTM`, `$src.NET_MTM - $.NET_MTM` |
| **flight-cluster-end-to-end**: Arrow Flight on a three-node cluster, end to end (endpoints on every node, a node stopped mid-read, a VaR stream through an intraday batch): not measured yet; the single-node reads, the stream, Stop and resume are run (tutorial 17) | test | under-construction | a later heavy run (needs a three-node scratch cluster) | [docs/guides/INTEGRATION_GUIDE.md#213-testing](../../docs/guides/INTEGRATION_GUIDE.md#213-testing) |
| **approvals-access-kinds**: The Approvals queue's access kinds: users and roles, API keys, captures, pack changes and admin configuration as four-eyes items (today each takes effect at once, by an administrator, audited); the queue and its API take a new kind as one more ApprovalSource | decision | under-construction | 2.9.11.j | [docs/guides/USER_GUIDE.md#approvals](../../docs/guides/USER_GUIDE.md#approvals); [docs/architecture/THIN_CONSOLE_DESIGN.md#82-one-approvals-queue](../../docs/architecture/THIN_CONSOLE_DESIGN.md#82-one-approvals-queue) |
| **approvals-effect-on-risk**: A correction's effect if approved, in risk numbers: a scope's VaR and limit use before and after (the mock-up's example); today the effect is the impact service's list of what reads the record downstream | decision | under-construction | 2.9.11.k | [docs/guides/USER_GUIDE.md#approvals](../../docs/guides/USER_GUIDE.md#approvals) |
| **platform-alert-lifecycle-shared**: A platform alert's acknowledgement, owner and snooze are kept in the memory of the member it opened on: a restart forgets them (the alert itself opens again if it still holds), and another member of a cluster does not see them | decision | under-construction | 2.9.11.i | [docs/guides/USER_GUIDE.md#alerts](../../docs/guides/USER_GUIDE.md#alerts) |
| **explain-pivot-workbook**: Explain › Workbook for a pivot cell's move: the steps are on the screen and in the API; no live-formula workbook yet | panel | under-construction | a later release (the pivot playground) | [docs/architecture/THIN_CONSOLE_DESIGN.md#83-one-explain-for-every-number](../../docs/architecture/THIN_CONSOLE_DESIGN.md#83-one-explain-for-every-number) |
| **explain-more-kinds**: Explain for a BI measure, a Sutra metric or an FRTB-SA figure: no explainer of these kinds is registered yet (GET /api/v1/explain/kinds lists the ones that are: var, exposure, pivot); FRTB-SA keeps its own step-by-step explanation on its page | panel | under-construction | 2.9.11.g (the Build home's rest) | [docs/architecture/THIN_CONSOLE_DESIGN.md#83-one-explain-for-every-number](../../docs/architecture/THIN_CONSOLE_DESIGN.md#83-one-explain-for-every-number) |
| **build-home-model-lineage**: The Build home's lineage of a semantic model's tables and of a Sutra's pack: the tables editor's object list names a table's connector but not a model's tables (that answer is BI's, changed by bi-delete); a model shows what uses it, not yet what it uses | field | under-construction | 2.9.11.g (the Build home's rest) | [docs/guides/USER_GUIDE.md#the-build-home-everything-you-build-in-one-place](../../docs/guides/USER_GUIDE.md#the-build-home-everything-you-build-in-one-place) |
| **config-editor-cluster**: Admin -> Configuration on a cluster: proposals are kept by the server the console asks (its data folder, not replicated), an approved server key is written to that server's application.local.yaml only, and a console key by the approving console only; the other nodes are changed by hand until the cluster's settings are one replicated document | decision | under-construction | 2.9.11.i | [docs/guides/OPERATIONS_GUIDE.md#62-admin--configuration-the-configuration-editor](../../docs/guides/OPERATIONS_GUIDE.md#62-admin--configuration-the-configuration-editor) |
| **reporting-currency-setting**: The everyday tier's reporting currency: no setting holds it today (the VaR and exposure pages start in USD, then the person's last choice); a site-wide reporting currency joins the everyday tier when it exists | decision | under-construction | 2.9.11.k | [docs/guides/OPERATIONS_GUIDE.md#62-admin--configuration-the-configuration-editor](../../docs/guides/OPERATIONS_GUIDE.md#62-admin--configuration-the-configuration-editor) |
| **super-scale-lake**: The super-scale lake design (tables by year, range maps, a loader fleet, slices owned across servers) for 500 GB of JSON a day kept seven years: a design in ARCHITECTURE.md, not built; one server and the S3 pipeline of CLUSTER_GUIDE.md section 13 are what runs | engine | under-construction | not scheduled | [docs/architecture/ARCHITECTURE.md#3212-super-scale-design-not-built](../../docs/architecture/ARCHITECTURE.md#3212-super-scale-design-not-built) |
| **lakehouse-catalog-readers**: Reading a lakehouse beyond storage paths: Delta by Unity Catalog name (catalog.schema.table, credential vending, grants), Delta Sharing, and plain tables without the id/doc shape read directly; today a Delta table is read by storage path, or as Iceberg through the catalog's REST endpoint, or through a Drishti-shaped copy | engine | under-construction | not scheduled | [docs/guides/DATA_LAKE_GUIDE.md#102-not-supported](../../docs/guides/DATA_LAKE_GUIDE.md#102-not-supported) |
| **sutra-write-actions**: A Sutra's own write actions (an action naming a connector's writes: template, a role list and an approval): a panel's form: with save: is how a screen writes, and the connector's writes: template is reached through its save.command | decision | under-construction | not scheduled | [docs/guides/RACHANA_REFERENCE.md#11-actions-that-write-write-back](../../docs/guides/RACHANA_REFERENCE.md#11-actions-that-write-write-back) |
| **table-chart-server-items**: Charting any table: saved chart settings on the server, promotion of a chart to a Sutra chart panel, Open in BI, Chart all N through BI runs and the records endpoint for every table (for=chart); the chart dialog keeps its settings for the tab | decision | under-construction | not scheduled | [docs/guides/RACHANA_REFERENCE.md#chart-any-table-the-design](../../docs/guides/RACHANA_REFERENCE.md#chart-any-table-the-design) |
| **public-sector-further-sources**: Further public-sector feeds: the IMF (internal only), UN SDG and population data, ECB and Bank of England statistics, the BIS, BLS, BEA and Census, Eurostat, US Treasury Fiscal Data, USAspending, FDIC and FFIEC, OSFI returns, the CFPB; each would join as a feed of an existing pack or a new pack of the module | engine | under-construction | not scheduled | [docs/guides/WORLD_DATA_GUIDE.md#2010-later-sources](../../docs/guides/WORLD_DATA_GUIDE.md#2010-later-sources) |

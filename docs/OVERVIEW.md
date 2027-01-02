<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# Drishti 2027.1: overview

Drishti gives live, explainable analytics on the data you already have. It connects to data where it lives (Delta and Iceberg lakes,
files, databases, streams), aggregates on demand for the scope you choose, and explains every figure: where it came from, how it was
calculated and why it moved. It never invents a number: it shows what its sources supply and says what is missing. Screens, reports and
dashboards are described in one grammar (Rachana), not coded, and are served to many people at once with roles, masks, four eyes and an
audit trail, on one machine or a cluster.

Drishti 2027.1.0 is released with **limited availability**: for internal and partner sites. Read the
[known limitations](KNOWN_LIMITATIONS.md) before you install it.

## The parts

| Part | What it does |
|---|---|
| The server and the console | read the data, apply access rules, compute and show the screens |
| Rachana and Elements | the grammar screens are written in, and the JavaScript libraries that draw them |
| Drishti Lake | one storage API over Delta, Iceberg, PostgreSQL and Aerospike |
| Modules | everything specific to a field: data shapes, measures, screens and rules, installed and removed by an administrator |

## Product modules and sample modules

A **product** module is supported. A **sample** module shows how a field is built on Drishti: it runs on sample or public data, and comes
with no support promise. Do not rely on a figure from a sample module for a decision or a report.

| Product module | Where it comes from |
|---|---|
| `reference_data`, `market_data`, `external_data`, `news_and_events` | the framework |
| `banking`, `trading_systems` | Drishti Banking |
| `rupaka` (business intelligence) | Drishti Rūpaka |

Every other module is a sample: all of the Drishti Modules catalogue (including the SA-CCR, SA-CVA and large-exposures engines) and
Drishti Genomics.

## Where to go next

| To | Read |
|---|---|
| Install it | [Install](INSTALL.md) |
| Move from the s16 release | [Upgrade from s16](UPGRADE.md) |
| See what changed | [Release notes](../RELEASE_NOTES.md) |
| Know what it does not do | [Known limitations](KNOWN_LIMITATIONS.md) |
| Use it | [User guide](guides/USER_GUIDE.md), [tutorials](tutorials/README.md) |

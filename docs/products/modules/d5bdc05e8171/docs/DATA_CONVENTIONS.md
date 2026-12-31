<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  See the LICENSE file in the root of this repository for the full terms.
-->
# Data conventions for module data

The rules every module's `DATA_GUIDE.md` builds on. A DATA_GUIDE states only what is specific to its module and links here for the rest.
Everything here is the convention every module follows, the framework's existing pattern (as seen in the stock `market_data` module).

## 1. The pattern: JSONL, then Delta, then the connector

1. **Generators and refresh scripts write JSONL only** (`.jsonl`, committed test data as `.jsonl.gz`): one JSON object per line,
   UTF-8, no CSV, no Parquet, no JSON arrays. Generating and loading are separate steps: generator -> JSONL -> loader -> Delta.
2. **Test data** lives in the module at `${module.dir}/data/testdata/<domain>/<kind>/<kind>.<YYYY-MM-DD>.jsonl.gz` (the loader reads the business date from `<kind>.<YYYY-MM-DD>`, or `--as-of`; timestamps carry a UTC offset or `Z`), one small file per
   business date.
3. **The loader** (the framework's `build_demo_lakes` step, or the module's own loader tool) builds **Delta** tables under the lake root
   `${lake.root}` (a named `[lake.<name>]` section of the app's `.ini`). Iceberg is a parity alternative; nothing here is Delta-only.
4. **The connector** is a `delta` connector declared in the module's pack, enabled by the lake switch, with the table's `domain`, its
   `layout` columns and the type-ahead index settings. Packs are tested with the demo connector **off**.
5. **Public data** is refreshed by one standalone script per source (`tools/refresh_<source>.py`);
   the script writes into the test-data layout above. Never one combined script.

## 2. Table naming, keys and the business date

- A Delta table is named `<domain>.<kind>` (for example `geography.country`); its folder is `${lake.root}/<domain>/<kind>/`.
- Every record kind has a **business key** (named in the DATA_GUIDE) and a record id with a fixed prefix (`GEO-C-...`), as in the
  framework's contracts (`key:`, `id-pattern:`).
- Column names are UPPER_SNAKE. Every table has the system columns **`business_date`** (date; the partition column), **`source`**
  (text; where the row came from) and **`loaded_at`** (timestamp; when the loader wrote it). Rows are never updated in place.
- **Partitioning:** by `business_date`. Reference tables are loaded as **dated snapshots** (a full set of rows per refresh date);
  series tables are loaded **per business day** (new rows only).
- **History (as-of):** a query asks for a business date and gets the table as it stood then (the latest snapshot on or before that
  date for reference tables). Reference rows that are valid over a period also carry `VALID_FROM` and `VALID_TO` (null = open).

- **Module ids:** module ids use only lower-case letters, digits and `_`, with at least one letter; a module whose logic is entirely Python has an id ending in `_py` (e.g. `energy_analytics_py`) and its catalogue row carries `language: python`.

## 3. Contracts

Each kind has a machine-readable `contracts/<kind>.contract.yaml` in the module's pack, with the framework's keys: `kind`,
`mnemonic`, `pack`, `version`, `class`, `status`, `title`, `description`, `source`, `grain`, `key`, `id-pattern`, `dated-by`,
`cadence`, `binding-hint` (lake table and test-data folder) and `fields`. Each field has `name`, `type`, `presence`
(`required` or `optional`), `description`, `example`, and where it applies `unit`, `pattern`, `enum` and `link` (the kind a reference
points at). The DATA_GUIDEs describe the contracts as: **presence** (R required, O optional), **type**, **pattern** and
**cadence**. Types used: `id`, `text`, `code`, `date`, `timestamp`, `amount` (decimal; its unit is stated), `integer`, `flag`
(true/false), `record` and `record list` (nested JSON), `geometry-ref` (a reference to a boundary object, not inline geometry).
Unknown facts are marked `review` in the contract, never invented.

## 4. Joins across modules

A column that points at another module's kind is a **link** (`link:` in the contract) holding that kind's id, not a copy of its
attributes. Module dependencies are declared in `module.yaml` `requires:` (hard) or the data `needs.yaml` with `required: false`
(optional): a module still starts when an optional kind is not bound, and the feature that needs it says which data was not found.
The shared keys: country = ISO 3166-1 alpha-2 (`COUNTRY_ISO2`); admin-1 = ISO 3166-2 (`ADMIN1_ISO`); time zone = IANA name; currency =
ISO 4217. Geography owns the country, admin-1, city and time-zone kinds.

## 5. Public versus internal-only

Every public source is listed with its licence and terms in the module's DATA_GUIDE. **The licences and terms listed in the
documents are a summary: check each source's current terms before its data is committed or shipped.**
Data whose terms forbid redistribution is "internal only": used only in local demos, switched off in shipped bundles, and
cleared before any external or client use.
No real personal data is ever committed. Customer data is never committed.

## 6. Sample data

Synthetic data comes from seeded generators (fixed seed, deterministic, JSONL), not from files copied from a customer. Sample sizes
are small enough for a laptop; larger profiles are generated on demand and never committed.

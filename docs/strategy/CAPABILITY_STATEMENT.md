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
# Capability statement

> **Internal.** What Drishti does well today, what it lacks, what is planned and how to pitch it. It names no other company's
> product. It is shown in the in-product Help to administrators only.

**Status: product description** (internal; owner: the product owner; reviewed at every release).

## Contents

1. [Position](#1-position)
2. [The five strongest differentiators](#2-the-five-strongest-differentiators)
3. [The five biggest gaps](#3-the-five-biggest-gaps)
4. [Pitches](#4-pitches)
5. [Built today against planned](#5-built-today-against-planned)
6. [General data and analytics](#6-general-data-and-analytics)
7. [Packaging and go-to-market](#7-packaging-and-go-to-market)
8. [Keeping it current](#8-keeping-it-current)

## 1. Position

Drishti is a self-hosted, config-driven data terminal with business intelligence and on-demand risk on top. A short YAML grammar
(Rachana, written as Sutras), domain packs and an inference engine turn any connected data into linked, live, keyboard-driven
screens; Rūpaka adds models, reports and boards on the same data; and the risk engines compute the risk measure, the tail measure,
the stressed risk measure and counterparty exposure (EE, exposure profile, EEPE) **for any scope a person can type, from the
trade-level inputs the bank's pricing engines already produce**, with contributions that add up, explanations of every number and of
every day's change, and a pre-trade what-if.

In a bank it sits **between the pricing engines and the people**: it takes the place of a risk aggregation cube or of the aggregation
and reporting layer of an enterprise risk system, and it complements the trading platforms and pricing libraries it reads from. Outside
finance it is a domain grammar for organisations that want one governed, on-premises, explainable view of their own data. It is young:
one author, no reference client, no certifications. The standardised-capital method is built (not certified); regulatory capital IMA,
the standardised exposure method and the valuation-adjustment family are planned, not built.

## 2. The five strongest differentiators

1. **Risk for any scope, computed when asked.** The risk measure, the tail measure, the stressed risk measure and exposure for the bank,
   a desk, a counterparty, a stored portfolio, a rule, an ad-hoc basket or any set algebra of them (`BANK - DESK:CREDIT`), drilled to the
   trade, with diversification and netting applied rather than summed away. **Measured:** 1,000,000 positions and 15,000 portfolios on
   one server with a 6 GB heap answered 183, 138 and 124 requests a second with 50, 100 and 200 users and no failure
   ([BENCHMARK](../admin/BENCHMARK.md)).
2. **Every number explains itself.** "How this number was built" on every figure; the day's change explained (split into steps with
   their drivers, as a waterfall, a matrix and sentences); the playground with a formula workbook that recomputes the figure in a
   spreadsheet; the official end-of-day record with its inputs' versions; a data contract for every kind. The person who has to defend a
   number sees its arithmetic.
3. **One grammar for every domain.** Screens are paragraphs of YAML, not programs; packs bring an industry; the core knows none. The
   same product serves a risk desk, a market-data team, public economic data and the example packs (logistics and retail). Editions
   and lenses (Risk, Trading, Market, World) turn one install into a focused product without a fork.
4. **Open storage, light footprint.** Delta Lake and Apache Iceberg (local disk, S3) read and written by Drishti's own engines without
   Hadoop; JSON Lines in, open tables out; a bank's existing lake tables readable in place. One server and one console; SQLite by
   default, PostgreSQL for production; runs offline and air-gapped; on Windows with Java and Python only (no executable); every
   front-end asset vendored, no CDN, a strict content security policy.
5. **Terminal-grade UX and BI on the same data.** A command line with type-ahead, function keys, live ticking with measured latency,
   links across systems, history and "known at" for any past business day, a phone display with configured tiers, and BI (models,
   reports, boards, governance) that drills from a chart into the record. AI is optional, off by default and provider-neutral.

## 3. The five biggest gaps

1. **No pricing models and no market-data content of its own.** Drishti consumes P&L vectors, scenario PVs and exposure paths; it does
   not price a trade. A bank without a capable upstream engine cannot use the risk side alone.
2. **Most capital engines are planned, not built:** regulatory capital IMA, the standardised exposure method, the valuation-adjustment
   family and wrong-way risk. The standardised-capital method (sensitivities, default risk charge, residual risk add-on) is built, with
   its playground, but not certified; an initial-margin model is not offered.
3. **No institutional proof:** no reference client, never deployed at a supervised institution, no SOC 2 or ISO 27001, no model
   validation pack, no regulator acceptance, one author and no support organisation.
4. **Scale proof is single-server.** 1,000,000 positions is measured on one workstation; the three-node cluster is measured at 200,000
   positions only, and its contribution queries were slower than one server's. A large bank will ask for a cluster run at its own size,
   on its own hardware.
5. **Ecosystem depth.** Fewer connectors than the large platforms; BI authoring is lighter than a dedicated BI product (one grammar for
   measures, no visual query editor, no custom-visual marketplace, no publish-to-web); no SaaS offering, no community, no partner
   network.

## 4. Pitches

**First pitch (now): "the explainable risk aggregation layer over the engines you already have."** For a market risk department (or a
counterparty risk team) that has P&L vectors or scenario PVs from its trading systems, an in-house library or a vendor engine, and
that answers ad-hoc scope questions by spreadsheet or by re-running a batch. Offer a pilot on the bank's own vectors, on its own
servers: the risk measure, the tail measure and the stressed risk measure for any scope, backtesting with the traffic light, the day's
change explained, the playground workbook for model validation, and the regulatory tables. It complements the trading platform and
replaces an aggregation cube or a spreadsheet layer. Do not lead with capital.

**Long-term pitch (after the planned releases): "one risk data platform, computed from trade-grain inputs, explained to the cent."**
Market risk, counterparty risk, capital and oversight on one open lake, while the bank keeps its pricing engines. Outside finance:
**the domain-grammar terminal and BI for regulated organisations** that want on-premises, explainable views of any data.

## 5. Built today against planned

- **Today**: built, released and documented (the guides say how).
- **Planned**: in the agreed release plan ([the release notes](../../RELEASE_NOTES.md)), proposed and not started. The themes to come,
  in order: *counterparty engines* (standardised exposure method, the counterparty cube, the exposure playground); *performance*;
  *oversight* (breaches and escalation, the board pack, market-data checks); *regulatory reporting*; *native performance*;
  *valuation adjustments and wrong-way risk*; *advanced market risk* (regulatory capital IMA, pre-trade pricing); *executive* (the
  CRO and CIO lenses, liquidity, capital, climate).

A planned item is a design, not a promise to a customer: nothing in the plan starts without the product owner's go.

## 6. General data and analytics

What Drishti brings to any data:

- **Domain grammar packs**: an industry arrives as a pack, with meanings and contracts, not as a project.
- **One config-driven grammar across domains**: screens, BI items, editions and lenses are all YAML, reviewed and versioned.
- **Explainable figures**: provenance on every view, "how this number was built", playground workbooks, data contracts.
- **Lenses and editions**: one install, four focused products today (Risk, Trading, Market, World), white-labelled from configuration.
- **Open formats**: Delta and Iceberg, JSON Lines in, published tables out.
- **Light footprint**: one server and one console; SQLite by default, PostgreSQL for production.
- **Offline and on-premises**: vendored assets, no CDN, offline public-data snapshots.
- **Windows without an executable**: Java and Python only.

| Gap | Effect | Mitigation |
|---|---|---|
| Ecosystem size | no marketplace, partners or third-party content | lead with packs we write; pick one channel partner |
| Connector breadth | 19 connector plugins | JDBC, REST, files, S3 and Kafka cover most; the connector SPI is documented |
| Visual authoring depth | analysts used to a dedicated BI product miss its formula language, query editor and custom visuals | position BI as "on the same data as the terminal"; the measures cookbook in the Rachana reference maps common measure formulas |
| No SaaS | trials need an install | the demo runs offline on a laptop |
| Community | no forum, no open source, no users helping users | documentation depth (guides, tutorials) partly substitutes |
| Certifications | SOC 2, ISO 27001 absent | on-premises only, until a company exists |
| Public data licences | some public-data content is internal-only | demo with licence-clean packs for external audiences |

## 7. Packaging and go-to-market

- **Risk is sold as enterprise licences plus implementation**, not per user. Drishti's natural unit is the **edition and its scale**
  (positions, legal entities and nodes), with a pilot price for one department.
- **General analytics is sold per user or per capacity elsewhere**, with free tiers. Drishti has no SaaS; for general analytics the
  offer is a site licence for on-premises use, priced against the internal tools team it replaces.
- **Editions are the packaging already built**: Risk, Trading, Market and World, each a configuration of one product. Planned lenses
  (Oversight, CRO, CIO) are natural premium tiers.
- **What not to do:** publish prices before a reference client exists; bundle pricing models we do not own.

Go-to-market:

1. **Lead with a department, not the enterprise.** A market risk department with its own vectors; a four-to-six-week pilot on its own
   data and servers, judged on three things: any-scope answers, the day's change explained, and the validator's workbook.
2. **Partner with a pricing house** that produces vectors and paths; Drishti aggregates, explains and shows them. A partner supplies
   credibility, support and the model-validation story Drishti lacks.
3. **Lakehouse as a channel.** For a bank with a Delta or Iceberg lake, "risk and the terminal on your lake, no copy" is a short sentence.
4. **Build institutional proof in parallel with features.** A company, SOC 2 readiness, a validation pack per metric and a cluster
   benchmark at the client's size are as much on the critical path as regulatory capital.
5. **Outside finance, sell packs.** Each new industry is a pack with its own tutorial and data contract; lead with a pack that has
   licence-clean public data.

## 8. Keeping it current

Reviewed at every release: the measured figures come from [BENCHMARK](../admin/BENCHMARK.md), the built and planned lists from the
release notes. This page names no other company's product; comparisons with named products are not kept in the repository.

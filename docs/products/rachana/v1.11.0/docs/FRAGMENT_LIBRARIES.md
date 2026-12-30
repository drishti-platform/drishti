<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Fragment libraries: finding, using and writing them

A **fragment** is a typed, documented piece of screen: you give it tables and options, it gives back panels. A **library** is a folder
of fragments with a manifest. This guide covers what ships, how a fragment describes itself, how a person or an AI agent finds the
right one, and how SAJHA serves the libraries to agents. The normative rules are in [the specification](../spec/1/SPEC.md) (section
2.5 for fragments and libraries) and [LEVEL-1.4.md](../spec/1/LEVEL-1.4.md) (2.11.18 for the discovery keys). Writing and packing a
library with `rachana lib` is in [WRITING_SUTRAS.md](WRITING_SUTRAS.md#libraries-and-rachana-lib).

## 1. The ten libraries

The reference of every fragment (parameters, example, where it is used) is generated per library in [fragments/](fragments), with the machine-readable
[fragment-catalogue.json](fragment-catalogue.json); agents read [GENUI_AGENT_GUIDE.md](GENUI_AGENT_GUIDE.md).

| Library | Holds | Fragments | Recipes | Vocabulary |
|---|---|---|---|---|
| `core` | figures, records, tables, basic charts, forms, states and history, for any domain | 46 | 0 | no |
| `finance` | trading, P&L, market risk, limits, counterparty and collateral, market data, funds | 57 | 0 | no |
| `market-risk` | risk measures through time, by desk and by driver, backtest exceptions, P&L explain | 9 | 1 | yes |
| `credit-risk` | counterparty exposure, concentration, rating quality, impairment stages, loss parameters | 10 | 1 | yes |
| `liquidity` | liquidity ratios, the buffer and the flows behind it, funding gaps, stress survival | 7 | 1 | yes |
| `treasury` | interest rate gaps, earnings and value sensitivity, balance sheet, margin, funding maturities | 8 | 1 | yes |
| `regulatory` | capital ratios, risk-weighted assets, large exposures, limit breaches, regulatory returns | 8 | 1 | yes |
| `genomics` | variants, genes, cohorts, samples, association results, call-set quality (research display only) | 35 | 6 | yes |
| `ops` | runs, plans, health, problems, approvals, tasks | 7 | 0 | no |
| `ai` | conversations, calls, evaluations, answers and their sources | 5 | 0 | no |

Every figure arrives as data; no fragment computes a risk number. The folder of each library holds its `README.md` (every fragment's
parameters), `fragments/`, `examples/` (a Sutra per fragment on synthetic data) and `goldens/` (the compiled view each example must
keep producing). The libraries declare no dependency on one another. A Sutra names the libraries it uses:

```yaml
rachana: 1.4
sutra: counterparty-exposure
version: 1
libraries: [credit-risk@1]
title: { id: "'Counterparty exposure'" }
data:
  cpty:
    rows:
      - { CPTY_NAME: Northwind Bank, EXPOSURE: 82000000 }
      - { CPTY_NAME: Alder Energy, EXPOSURE: 64000000 }
panels:
  - use: credit-risk/counterparty-exposure-table@1
    with:
      rows: { from: $.cpty, columns: { counterparty: CPTY_NAME, exposure: EXPOSURE } }
```

`credit-risk@1` is a constraint on the major version. `rows: { from, columns }` is the column mapping: the fragment's own column names
on the left, yours on the right. Check it with `node js/packages/rachana-cli/bin/rachana.js lint <file> --libs libraries`.

## 2. How a fragment describes itself: the `doc` block

Every fragment starts with a `doc:` block. It is read by people, by Studio's palette and by the search that agents use.

```text
doc:
  summary: One sentence: what it shows.
  description: A paragraph on how it behaves.
  category: variants                    # one of the library's categories
  tags: [histogram, rare variants]
  use-when:  [ "The situations it fits." ]
  avoid-when: [ "The nearby case it does not fit: use library/other-fragment." ]
  data:
    table: rows
    in-words: "One row per variant: its allele frequency."
    sample-row: { af: 0.0021 }
  example: { use: genomics/allele-frequency-chart@1, with: { rows: { from: "$.variants", columns: { af: AF } } } }
  questions:                            # 1 to 8, four words or more each
    - "How rare are the variants in this call set?"
  combines-with:
    - { fragment: genomics/variant-table, how: the variants behind each bin }
  see-also: [genomics/callset-qc-tiles]
  status: stable                        # draft | stable | deprecated
  keywords: [allele frequency, spectrum, rare]
```

| Key | Use |
|---|---|
| `summary`, `description` | what it is, in words a reader needs before choosing |
| `use-when`, `avoid-when` | when to pick it and the better fragment when not; search warns when a request uses the words of an `avoid-when` |
| `data` | the table's shape in words and one sample row; the search matches it against the caller's columns |
| `example` | a ready `use:` with a column mapping |
| `questions` | questions a user would ask that the fragment answers; the strongest search signal |
| `combines-with` | partners that sit well beside it; `see-also` names alternatives |
| `status`, `replaced-by` | a `draft` or `deprecated` fragment is not offered by search but still compiles and paints; `replaced-by` names the successor |
| `kind` | `fragment` (default) or `recipe` |
| `keywords`, `tags`, `category` | extra search words and grouping |

`rachana lib build` checks the block (`RCH-2093`). The gate `rachana lib gate` checks the library's structure; two further gates need
the ranker (section 4).

## 3. Recipes: whole pages from slots

A **recipe** is a page template: a typed fragment whose `panels:` place **slots**. Each slot's `doc` lists, in `see-also`, the
fragments that fill it, the first being the default. The data reaches the slot fragments directly, so a recipe takes no tables of its
own. The libraries hold eleven: `credit-risk/counterparty-360-page`, `market-risk/desk-risk-page`, `liquidity/liquidity-overview-page`,
`treasury/alm-overview-page`, `regulatory/capital-overview-page` and six in `genomics` (`gene-overview-page`, `cohort-overview-page`,
`cohort-compare-page`, `variant-detail-page`, `association-study-page`, `qc-report-page`).

```text
- use: credit-risk/counterparty-360-page@1
  slots:
    head:    [ { use: finance/counterparty-card@1,  with: { ... } } ]
    profile: [ { use: finance/exposure-profile@1,   with: { ... } } ]
    limits:  [ { use: finance/limit-gauge@1,        with: { ... } } ]
```

Fill the slots you want; leave a slot out and its place is not drawn. The page's arguments, title and empty state belong to the Sutra
that holds the recipe (`libraries/credit-risk/examples/counterparty-360-page.sutra.yaml` is a whole one).

## 4. Finding the right fragment: the ranker

One ranker serves every client: the GenUI kit's `search_fragments` tool, Studio and the library gates. It is deterministic. It uses no
embedding model, no network and no randomness: the same request on the same libraries gives the same answer.

**What it reads.** Each fragment is indexed by its name, `keywords`, `questions`, `summary`, `use-when`, `tags`, `category` and
`description`, weighted in that order of strength (name 5, keywords and questions 3, summary, use-when and tags 2, category 1.5,
description 1). Rarer words weigh more. A request close to one of a fragment's `questions` gets a bonus.

**Vocabulary.** A library may hold `vocabulary.yaml`, the words of its domain written once:

```text
terms:
  counterparty:
    doc: Counterparty
    synonyms: [cpty, obligor, borrower]
    columns: [CPTY, CPTY_NAME, OBLIGOR]
```

A synonym or abbreviation in a request is read as its term. A term of a library counts more inside that library. The `columns` are the
spellings a host table is likely to use, so a caller's table matches without a mapping guess. Fragment parameters name their term in
the column doc (`(term: exposure-amount)`).

**What it keeps out.** A fragment is not offered when its matched words carry less than a fifth of the request's weight, or less than
half when the request names a term of another library that this fragment's own library lacks. A question of another domain that shares
a word or two returns nothing. Draft and deprecated fragments never appear.

**Data shape.** When the caller gives its tables (column names and types, never rows), each fragment's table parameter is compared with
them: compatible types, name affinity, and coverage of the required columns. The result carries a `fit` with the column mapping and
a ready `use:`. A fragment whose fit covers every required column is offered even when few words match.

**Recipes first for a page.** A request that says page, dashboard, overview, layout, cockpit, workspace, review or monitor ranks
matching recipes 1.5 times higher, and a recipe result lists its slots with the suggested fragment of each. Every result carries its
`combines-with`.

**Filters.** `library`, `category`, `kind` (`fragment` or `recipe`) and the operator's list of allowed libraries. `limit` sets how
many results (default 10).

**Gates.** From the kit: `python -m drishti_rachana_genui.gates <libraries folder> [library ...]`; it exits 1 on a failure.

- **LG10 retrieval:** every question of a fragment finds that fragment in the first three results of a search within its library.
- **LG11 distinctness:** two fragments of a library with the same data shape and close doc words fail unless each names the other in
  its `avoid-when`.

Run them whenever you add a fragment: they are how a library stays searchable as it grows.

### In a host's designer

Rachana Studio lists every fragment of the libraries it was given under Fields, one heading per library with its count (`core (12)`), and one search box. Choosing a fragment
shows its card at the top of Properties: the summary, the description, the `use-when` list, the tags and keywords, and a small preview painted from the fragment's base golden view
(a fragment with no golden says so). Under the card, **Parameters** is the form of the fragment's typed parameters, with "Only rows where" filter rows for a table parameter (written as a
new `data:` entry with a `where:`; **Advanced** shows the YAML that Insert will write). After **Insert** the check line says "no problem found" or names the first three problems.
Which libraries a person is offered is the host's decision. See [Rachana Studio](WRITING_SUTRAS.md#rachana-studio).

## 5. How SAJHA uses the libraries

All MCP tools for agents live in SAJHA as the plug-in `rachana-genui` (`tools/sajha/`). It adds six tools; SAJHA itself is unchanged.

| Tool | Does |
|---|---|
| `describe_data` | the tables the user may read: names, columns, types, never rows; a column's `ref` when the data host marks one |
| `search_fragments` | the ranker of section 4 over the installed libraries; results carry the doc, the shape, the fit and a ready `use:` |
| `get_fragment` | one fragment's whole interface: doc, parameters, slots, events, an example Sutra on synthetic data |
| `check_sutra` | the kit's rules and the compiler; problems at exact positions with the expected names; a `check_token` when clean |
| `publish_ui` | publishes a checked Sutra as a live board, fetching rows as the user |
| `describe_links` | the data host's link map (for hosts and debugging, not for the model) |

Each tool's contract is [tools/sajha/docs/TOOLS.md](../tools/sajha/docs/TOOLS.md); installing the plug-in and its settings are
[tools/sajha/INSTALL.md](../tools/sajha/INSTALL.md) and [tools/sajha/README.md](../tools/sajha/README.md); the agent's workflow
is [tools/sajha/docs/GENUI_GUIDE.md](../tools/sajha/docs/GENUI_GUIDE.md); the design is [GENUI_KIT.md](GENUI_KIT.md).

**Which libraries are loaded.** The plug-in reads `RACHANA_LIBS`, a path-separated list of library folders or `.rlib` files (default
the plug-in's own `libraries/` folder). `RACHANA_GENUI_ALLOWED_LIBRARIES` narrows what any agent may use; empty means every library
found. The catalogue is built in memory from the doc blocks and cached by a hash of the libraries' contents; nothing is fetched at run
time. Install only the domains a SAJHA serves: a deployment that never loads `genomics` never offers it, and its search results are
smaller and sharper.

**Who may call what.** SAJHA's policy files grant or deny each of the six tools per user, key or role and rate-limit them. Seeing a
fragment grants no data: `publish_ui` fetches rows as the user with that user's rights, or names a Data Protocol host that applies its
own row rules. With `RACHANA_GENUI_BACKEND=drishti` the tools call a Drishti server with the user's token, and it answers with the
fragments, tables and contracts that user may see.

**The agent's sequence** (the full text is GENUI_GUIDE):

1. `describe_data` with the user's words: the tables and their columns.
2. `search_fragments` with the question **and** those tables; `kind: recipe` first when the user asks for a page rather than one figure.
3. `search_fragments` again for slots still empty, then `get_fragment` only where a card is not enough.
4. Write the Sutra with each `use:` exactly as search gave it; declare the lowest `rachana:` level the fragments need.
5. `check_sutra`; change only the lines named, taking names from `expected`; at the third failure stop and tell the user.
6. `publish_ui` with the token and the table sources, never rows.

An agent never invents a fragment name (an unknown name is `RGK-121`), never writes HTML or addresses (`RGK-130`, `RGK-135`) and
never adds up a risk figure itself.

## 6. Writing a library

1. Write the manifest (`<name>.rachana-lib.yaml`) and each fragment (`fragments/<name>.v1.fragment.yaml`) with its `doc:` block, parameters and panels.
2. Give every fragment one to eight `questions`, an `avoid-when` that names the neighbour it is mistaken for, and a `data.sample-row`.
3. Put the domain's words in `vocabulary.yaml` and name the term in each column's doc.
4. Add an example Sutra under `examples/` and its golden under `goldens/`.
5. Run `rachana lib build`, then the gates (`rachana lib gate`, then `python -m drishti_rachana_genui.gates`), then pack with `rachana lib pack`
   and sign with `rachana lib sign`.

A fragment major is append-only: its output is frozen once released, so a page published against `finance@1` paints the same after a
library update. Put a change of output in a new major and mark the old one `deprecated` with `replaced-by`.

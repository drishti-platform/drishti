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

# Packs and screens


> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

A **domain pack** teaches Drishti an industry: its kinds of entity, the commands that open them, how they link, how their screens look,
a vocabulary, sample data, roles, the connectors its data comes through, a guide. It is configuration and content: no Java and no Python
the server runs. A **Sutra** is one screen of a pack: a YAML layout in Drishti's screen grammar, Rachana. This guide is for the person who
**builds** them. It builds a help-desk pack end to end with real commands and the real output they gave, covers modelling, generating a
pack from a JSON Schema or from JSON Lines, writing Sutras from the first panel to a tested screen, forms that let people edit records,
and everything around a pack: inheritance, tests, versions, the registry, deploying, the packs that ship and phones.

Who reads what:

| You are | Read |
|---|---|
| a user or administrator: which packs ship, turning them on and off, who sees which | [section 31](#31-the-packs-that-ship-turning-them-on-who-sees-which) |
| writing a pack by hand | sections [1](#1-what-a-pack-is) to [7](#7-modelling-content-vocabulary-about-text-help-facts-roles-calc) |
| turning JSON files or a schema into a pack without writing files | sections [8](#8-the-pack-designer-create--new-pack) to [10](#10-a-pack-from-json-lines-pack-new), [a source for an existing kind](#89-a-source-for-an-existing-kind), [tutorial 19, Part A](../tutorials/19-build-a-pack-and-a-screen.md#part-a--build-a-pack-from-your-data) |
| writing the screens (Sutras) | sections [11](#11-what-a-sutra-is-and-when-one-applies) to [27](#27-common-mistakes-and-their-messages); every key, panel option, format and function is in [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md), the workbench's manual in [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#screen-designer-and-the-build-workbench) |
| letting people edit records on a screen | [section 28](#28-forms-letting-people-edit-records); what happens to a change after that (submitting, approval, Admin → Edits) is in [ADMIN_GUIDE.md › 28 Write-back and approvals](ADMIN_GUIDE.md#28-write-back-and-approvals-switch-on-and-run) |
| connecting a pack to a database, a lake or a queue | [DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors), [DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md) and the per-connector pages they list |
| changing Drishti's own code | [DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md) |

Contents:

- **Packs by hand**: [1. What a pack is](#1-what-a-pack-is) · [2. The worked example](#2-the-worked-example-a-help-desk-pack) ·
  [3. Build it, step by step](#3-build-it-step-by-step) · [4. `pack.yaml`, key by key](#4-packyaml-key-by-key) ·
  [5. Modelling data](#5-modelling-data-large-kinds-several-systems-derived-kinds-samples) ·
  [6. Sutras over deep documents](#6-sutras-over-deep-documents) · [7. Modelling content](#7-modelling-content-vocabulary-about-text-help-facts-roles-calc)
- **Packs from data**: [8. From a JSON Schema](#8-the-pack-designer-create--new-pack) · [9. A deep JSON](#9-a-deep-json-from-one-file-to-a-deployed-pack) ·
  [10. From JSON Lines](#10-a-pack-from-json-lines-pack-new)
- **Screens**: [11. What a Sutra is](#11-what-a-sutra-is-and-when-one-applies) · [12. Your first Sutra](#12-your-first-sutra-an-economy) ·
  [13. Rachana-EL](#13-rachana-el-step-by-step) · [14. A fuller economy view](#14-a-fuller-economy-view-built-step-by-step) · [15. Matching](#15-matching-several-sutras) ·
  [16. Saving](#16-saving-a-sutra-the-workbench-and-governance) · [17. How packs ship Sutras](#17-how-packs-ship-sutras-folders-blocks-fragments-coverage) ·
  [18. Labels](#18-labels-and-other-things-to-know) · [19. Panel kinds](#19-the-panel-kinds) · [20. `source:`](#20-reading-other-entities-source) ·
  [21. Row groups](#21-expandable-row-groups-pivot-by-lists-and-tree-tables) · [22. Dates, live data, controls](#22-dates-live-data-imperfect-data-and-controls) ·
  [23. Inference](#23-sutra-and-inference-together) · [24. Testing](#24-testing-expectyaml-sutra-lint-sutra-test-and-pack-check) ·
  [25. The Build workbench](#25-the-build-workbench) · [26. Checklist](#26-checklist) · [27. Common mistakes](#27-common-mistakes-and-their-messages)
- **Forms**: [28. Letting people edit records](#28-forms-letting-people-edit-records)
- **Around the pack**: [29. Inheritance, versions, the registry, live reload, deploy](#29-around-the-pack-inheritance-versions-the-registry-live-reload-deploy) ·
  [30. Generated packs and the README standard](#30-generated-packs-and-the-readme-standard) ·
  [31. The packs that ship](#31-the-packs-that-ship-turning-them-on-who-sees-which) · [32. Designing for phones](#32-designing-for-phones)

Two packs have guides of their own: the funds and ETFs pack ([WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md): FUND, HELD, TRACK, the look-through,
the contracts of `fund`, [`fund-holder`](../contracts/packs/funds.md#example-funds-fund-holder) ([contract](../contracts/packs/funds.md#held-funds-holding-a-company-fund-holder)) and [`index-funds`](../contracts/packs/funds.md#example-funds-index-funds) ([contract](../contracts/packs/funds.md#track-funds-tracking-an-index-index-funds)), sources, licences and the refresh script) and the computed groupings and analytics
(LEIG, LEIC, SIC, ECG, the USEQ ratios, PXH: [README.md](rupaka/README.md)).

## 1. What a pack is

A pack is one folder under `config/packs/<domain>/`. The folder name is the pack's name. Here is the finished help-desk pack of this
guide, `docs/guides/examples/pack/helpdesk/`:

```text
helpdesk/
├── pack.yaml                    the manifest: kinds, commands, links, columns, roles, alerts, connectors, console extras
├── sutras/
│   └── ticket.v1.sutra.yaml     a layout (a Sutra) for tickets
├── tests/
│   └── ticket/                  sample tickets and expect.yaml: what `sutra test` checks about the Sutra
├── config/
│   ├── semantics.yaml           field-name hints and labels for inference
│   ├── formats.yaml             a number format of the pack ("30 h")
│   ├── about.yaml               what a ticket is and what its fields mean (About this page)
│   ├── workspaces.yaml          a starter workspace
│   └── help.yaml                the pack's card in the help centre
├── guides/
│   └── helpdesk.md              the guide that card opens
├── python/
│   └── queue-by-status.py       a Calc snippet (runs in the user's browser, not on the server)
└── samples/
    ├── catalog.jsonl            the list of sample entities (kind, id, title, subtitle)
    ├── ticket.jsonl             the sample tickets, one JSON document a line
    ├── agent.jsonl
    └── client.jsonl
```

A shipped pack, `modules/external_data/packs/world-economy/`, uses the same parts:

```text
world-economy/
├── pack.yaml                    13 kinds, 13 mnemonics, 3 connectors (two Delta stores and a derived kind)
├── sutras/                      13 Sutras, in folders for people: economics/ politics-and-society/
├── tests/                       12 folders of sample documents and expect.yaml, and help-coverage.txt
├── config/                      about.yaml, formats.yaml
├── contracts/                   one data contract per kind
├── samples/                     catalog.jsonl and one <kind>.jsonl per kind
└── README.md                    generated: what the pack holds, every kind's fields, its sources
```

**Attribute names are UPPER_SNAKE.** Every shipped pack names every attribute the way production systems write them (`ECONOMY_ID`,
`GDP_USD_BN`, `ZERO_RATE`), and so does the help-desk pack (`TICKET_ID`, `AGE_HOURS`). Nothing in Drishti requires it (a
document's fields are whatever your source holds), but one convention across packs keeps link fields, searches, BI datasets and About text
consistent, and it is what the generators and `pack new` write.

Words used throughout:

| Word | Meaning | Example |
|---|---|---|
| **kind** | a type of entity; a kind belongs to exactly one pack | `ticket`, `agent`, `economy` |
| **mnemonic** | the short command that opens a kind | `TKT` opens a `ticket` |
| **id** | one entity's identifier | `TKT-1001` |
| **Sutra** | a layout for a kind, one YAML file starting `rachana: 1.2` | `sutras/ticket.v1.sutra.yaml` |
| **block** | panels several Sutras share, one YAML file starting `rachana: 1.2` with `block:` | `sutras/common/<name>.v1.block.yaml` |
| **connector** | a configured source of data; a site resource (one file in `config/connectors/`) that the pack names, and may suggest a template for | `agent-totals` (a derived one) |
| **route** | which connector answers a kind | `agent-load: agent-totals` |
| **template** | a pack's suggestion for a connector, read in place and merged in memory with the site's override | the `connectors:` mapping of a shipped pack |
| **union** | several connectors serving one kind together, each holding its own part | two connectors serving one kind, each holding its own table |
| **inference** | the layout Drishti works out from a document when no Sutra matches | the agent view below |

A pack with only `pack.yaml` and `samples/` already works: inference lays out every kind. Everything else makes it better, and each piece is
optional.

## 2. The worked example: a help-desk pack

Four kinds: **ticket** (`TKT`), **agent** (`AGT`), **client** (`CLI`) and **agent-load** (`LOAD`), a *derived* kind: nothing stores it, the
server sums each agent's open tickets. The pack has links with badges, impact (F8), pick-list columns and Pivot, two roles, an alert suggestion,
a vocabulary, About text, a Sutra with tests, a guide, a starter workspace and monitor, a Calc snippet, a file connector for real data and a
signed registry entry. It uses every part of a pack except the lake layout ([section 5.1](#51-large-kinds-the-lake-layout)).

The finished pack is in the repository. Open it beside this guide:

| Part | File |
|---|---|
| manifest | [pack.yaml](examples/pack/helpdesk/pack.yaml) |
| Sutra and its tests | [ticket.v1.sutra.yaml](examples/pack/helpdesk/sutras/ticket.v1.sutra.yaml), [tests/ticket/](examples/pack/helpdesk/tests/ticket/expect.yaml) |
| vocabulary | [semantics.yaml](examples/pack/helpdesk/config/semantics.yaml), [formats.yaml](examples/pack/helpdesk/config/formats.yaml) |
| About this page | [about.yaml](examples/pack/helpdesk/config/about.yaml) |
| samples | [catalog.jsonl](examples/pack/helpdesk/samples/catalog.jsonl) and `samples/ticket.jsonl`, `agent.jsonl`, `client.jsonl` |
| guide and starters | [helpdesk.md](examples/pack/helpdesk/guides/helpdesk.md), [help.yaml](examples/pack/helpdesk/config/help.yaml), [workspaces.yaml](examples/pack/helpdesk/config/workspaces.yaml) |

It is not in `config/packs/`, so no server loads it by accident. To follow along, build it yourself in `config/packs/helpdesk/` (steps 1 to 15),
or copy the finished folder there.

**A scratch server to try things on.** Every step ends with something you can see. Use a scratch server and console on ports of their own, with
the shipped packs plus the one you are writing (`DRISHTI_PACKS`: [section 31.2](#312-turning-packs-on); the start-up recipe, the token and the
run configurations are in [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#2-install-and-run-on-one-machine)). Keep the demo source on (`DRISHTI_DEMO_ENABLED=true`, the default): it serves
the pack's `samples/`. Security is off unless you turn it on, so the `curl` lines below need no token; on a server with security on add
`-H "Authorization: Bearer $DRISHTI_TOKEN"`.

Run these from the Drishti folder (the repository root, or the install folder of a release).

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
DRISHTI_PORT=18996 DRISHTI_PACKS=default,helpdesk \
  java -jar lib/drishti-server-*-exec.jar
DRISHTI_SERVER=http://127.0.0.1:18996 DRISHTI_CONSOLE_PORT=17996 python3 drishti-console/run_drishti_web.py
```

The commands below use `B=http://localhost:18996/api/v1` for the server's API. **Packs follow the folder while the server runs:** a change to
`pack.yaml`, `config/` or `samples/` is picked up within a few seconds, checked with the loaded packs and swapped in; a bad edit keeps the last
good version running and shows on Admin → Packs. A pack folder copied into `config/packs/` of a running server is loaded too, without naming it in
`DRISHTI_PACKS`. No change needs a restart ([section 29.6](#296-live-reload-the-packs-folder-is-watched)).

## 3. Build it, step by step

This is the pack **by hand**, to show every file. If your data is JSON Lines or has a JSON Schema you do not need to write these files:
**Create → New pack** and `drishti.py pack make` ([section 8](#8-the-pack-designer-create--new-pack)) or `drishti.py pack new`
([section 10](#10-a-pack-from-json-lines-pack-new)) turn a schema or a folder into a pack, and [tutorial 19, Part B](../tutorials/19-build-a-pack-and-a-screen.md#part-b--design-a-screen-in-the-workbench)
designs its screen. Each step says what to type and what you should see; the outputs were produced by running the steps on the finished pack
(your ticking numbers may differ a little: the ticket's age walks up and down).

### 3.1 Step 1: create the folders

```bash
mkdir -p config/packs/helpdesk/{samples,sutras,tests/ticket,guides,config,python}
```

### 3.2 Step 2: the smallest working manifest

`config/packs/helpdesk/pack.yaml`. Every file in the repository carries the copyright header: copy the comment block from the top of any shipped
`pack.yaml`, or run `python3 tools/license_headers.py --fix` when you are done.

```yaml
pack: helpdesk                    # must equal the folder name
version: 0.1.0                    # X.Y.Z
code: HELP                        # typed alone, opens the pack's overview
title: Help desk
description: Support tickets, the agents who work them and the clients who raise them.

kinds: [ticket, agent, client]    # the kinds this pack owns; no other loaded pack may own them

mnemonics:                        # what users type
  TKT: { kind: ticket, label: Ticket }
  AGT: { kind: agent,  label: Agent }
  CLI: { kind: client, label: Client }

graph:
  id-patterns:                    # a bare id is recognised by its prefix
    - { pattern: "^TKT-", kind: ticket }
    - { pattern: "^AGT-", kind: agent }
    - { pattern: "^CLI-", kind: client }

console:
  examples:                       # shown on /t
    - ["TKT TKT-1001", "An open ticket · history, agent and client"]
    - ["AGT AGT-07", "An agent · inferred"]
```

Only `pack` is required; every key is in [section 4](#4-packyaml-key-by-key). Choose kinds and mnemonics no shipped pack uses (`economy`, `ECON`,
`counterparty` and `CPTY` are taken): two packs may not own one kind, and two unrelated packs may not define one mnemonic differently.

### 3.3 Step 3: sample data

The built-in `demo` source serves every loaded pack's `samples/` folder, so the pack works before there is a real data store.
`samples/catalog.jsonl` lists every sample (`kind` and `id` are required; `title` and `subtitle` are what the type-ahead shows):

```json
[
  { "kind": "ticket", "id": "TKT-1001", "title": "TKT-1001", "subtitle": "Ticket · Cannot sign in · High" },
  { "kind": "ticket", "id": "TKT-1002", "title": "TKT-1002", "subtitle": "Ticket · Invoice missing · Normal" },
  { "kind": "ticket", "id": "TKT-1003", "title": "TKT-1003", "subtitle": "Ticket · Export fails · Low" },
  { "kind": "agent",  "id": "AGT-07",   "title": "AGT-07",   "subtitle": "Agent · Priya N. · Identity" },
  { "kind": "client", "id": "CLI-ACME",   "title": "CLI-ACME",   "subtitle": "Client · Acme Freight Ltd" },
  { "kind": "client", "id": "CLI-GLOBEX", "title": "CLI-GLOBEX", "subtitle": "Client · Globex Retail plc" }
]
```

and `samples/<kind>.jsonl` holds the documents of a kind, **one document a line**, in the catalogue's order, each with a `_meta` block
([section 5.4](#54-samples)). `samples/ticket.jsonl`:

```json
{"TICKET_ID":"TKT-1001","SUBJECT":"Cannot sign in","STATUS":"Open","PRIORITY":"High","ASSIGNEE":"AGT-07","CLIENT":"CLI-ACME","CLIENT_NAME":"Acme Freight Ltd","AGE_HOURS":30,"HISTORY":[{"DATE":"2026-09-28","EVENT":"Opened by client"},{"DATE":"2026-09-29","EVENT":"Assigned to AGT-07"},{"DATE":"2026-09-30","EVENT":"Client replied"}],"_meta":{"source":"helpdesk","generation":1,"live":true,"walk":{"AGE_HOURS":1}}}
{"TICKET_ID":"TKT-1002","SUBJECT":"Invoice missing","STATUS":"Waiting on client","PRIORITY":"Normal","ASSIGNEE":"AGT-07","CLIENT":"CLI-GLOBEX","CLIENT_NAME":"Globex Retail plc","AGE_HOURS":6,"HISTORY":[{"DATE":"2026-09-30","EVENT":"Opened by client"}],"_meta":{"source":"helpdesk","generation":1,"live":false}}
{"TICKET_ID":"TKT-1003","SUBJECT":"Export fails on large files","STATUS":"Closed","PRIORITY":"Low","ASSIGNEE":"AGT-07","CLIENT":"CLI-ACME","CLIENT_NAME":"Acme Freight Ltd","AGE_HOURS":52,"HISTORY":[{"DATE":"2026-09-26","EVENT":"Opened by client"},{"DATE":"2026-09-28","EVENT":"Closed: fixed in 4.2"}],"_meta":{"source":"helpdesk","generation":1,"live":false}}
```

`"live": true` with `"walk": {"AGE_HOURS": 1}` makes the age tick while someone watches the ticket: a live view with no code.
`samples/agent.jsonl` holds one agent and `samples/client.jsonl` two clients, written the same way
(`{"AGENT_ID":"AGT-07","NAME":"Priya N.","TEAM":"Identity","OPEN_TICKETS":2,"SHIFT":"EMEA early",…}`,
`{"CLIENT_ID":"CLI-ACME","NAME":"Acme Freight Ltd","TIER":"Gold","COUNTRY":"GB",…}`). A catalogue entry with no document is skipped.

**Never rely on the demo connector to serve a pack's data.** The `demo` source is for building a pack on your own machine; a cluster runs with
it off (`DRISHTI_DEMO_ENABLED=false`), and every page whose data only `samples/` holds then fails with `DRS-1001 no source holds …`. A pack
that ships data puts it on the standard pattern of [step 16](#317-step-16-real-data-a-connector-and-a-route); `samples/` then keeps only a few
reference documents for the README and the guide.

### 3.4 Step 4: load it

Start the scratch server with `helpdesk` in `DRISHTI_PACKS`, or copy the folder into the packs folder of a running server. Check that it loaded:

```bash
B=http://localhost:18996/api/v1
curl -s $B/packs | python3 -c 'import json,sys; [print(p["name"], p["version"]) for p in json.load(sys.stdin) if p["name"]=="helpdesk"]'
```

```text
helpdesk 0.1.0
```

If the server stopped instead (or, on a running server, Admin → Packs shows the pack *refused*), the message says why: a typo in a folder name,
a kind another pack owns, a clash with an unrelated pack ([OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#211-building-and-starting)). The console needs no
restart: it asks the server which packs are on.

### 3.5 Step 5: open it (inference only)

In the terminal (`/t`) type `TK`: the dropdown offers `TKT` *Ticket*. Type `TKT TKT-1001` and press Enter. There is no Sutra yet, so
**inference** lays the ticket out. See what it did for the agent, which will never get a Sutra here:

```bash
curl -s $B/views/agent/AGT-07 | python3 -c '
import json,sys; v=json.load(sys.stdin)
print([(s["label"], s["text"]) for s in v["strip"]]); print([(p["id"], p["kind"]) for p in v["panels"]])'
```

```text
[('Agent ID', 'AGT-07'), ('Name', 'Priya N.'), ('Team', 'Identity'), ('Open tickets', '2'), ('Shift', 'EMEA early')]
[('built', 'provenance'), ('refs', 'links')]
```

*How this view was built* says `inference only`; inference turned `OPEN_TICKETS` into *Open tickets* and led with the id field. `TKT TKT-100`
is a **pick list** (`3 of 3 tickets match`), and a bare `TKT-1001` opens the ticket because of the `^TKT-` pattern. How inference decides is in
[RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#inference-the-screens-drishti-draws-with-no-sutra).

### 3.6 Step 6: links and badges

Add to `graph:` in `pack.yaml`:

```yaml
  fields:                         # a field whose value is another entity's id becomes a link
    ASSIGNEE: { kind: agent,  label: Assigned agent }
    CLIENT:   { kind: client, label: Client }
  badges:                         # Rachana-EL, evaluated on the TARGET of the link
    agent:  "$.OPEN_TICKETS + ' open'"
    client: "$.TIER"
```

Save, wait a few seconds for the reload (or press Retry now in Admin → Packs) and open `TKT TKT-1001`. *Linked entities* now lists the agent and
the client, with their badges. The view-model answer (`curl -s $B/views/ticket/TKT-1001`, the `links` panel):

```text
{'label': 'Assigned agent', 'text': 'AGT-07', 'link': {'kind': 'agent', 'id': 'AGT-07', 'mnemonic': 'AGT'}, 'badge': '2 open', 'status': 'resolved'}
{'label': 'Client', 'text': 'CLI-ACME', 'link': {'kind': 'client', 'id': 'CLI-ACME', 'mnemonic': 'CLI'}, 'badge': 'Gold', 'status': 'resolved'}
```

A link field name means **one kind everywhere**: if another loaded pack also declares a `CLIENT` field for a different kind, the pack is refused.
The shipped packs claim `COUNTERPARTY`, `BOOK`, `LEGAL_ENTITY`, `ECONOMY`, `NEWS_ID` and many
more; pick names that fit your domain and are not taken.

A link field links from **every kind's documents** unless it says otherwise. When the name is generic and other packs' documents carry it with
other codes, add `scope: pack`: the field is then a link only in the documents of the declaring pack's own kinds. World-economy does this for
`JURISDICTION` (its values are `JUR-` ids), so a gleif entity's `JURISDICTION` (`US-DE`) shows as text instead of a link to nothing:

```yaml
  fields:
    JURISDICTION: { kind: jurisdiction, label: Country, scope: pack }   # pack: this pack's kinds only; all (the default): every kind
```

### 3.7 Step 7: impact (F8)

Add under `graph:`:

```yaml
  impact:
    follow: [CLIENT]                        # roll dependents up through these link fields
    measures: { ticket: "$.AGE_HOURS" }     # Rachana-EL per dependent kind, summed per group
    formats:  { ticket: amount0 }
```

Save, wait for the reload, open `AGT AGT-07` and press `F8`. The same answer from the API (`curl -s $B/impact/agent/AGT-07`, condensed):

```text
level 1  ticket  TKT-1001 (30)  TKT-1002 (6)  TKT-1003 (52)   total 88
level 2  client  CLI-ACME, CLI-GLOBEX                         via "CLIENT"
```

Tickets depend on the agent directly (they name her in `ASSIGNEE`), with their ages summed; the clients roll up through the tickets' `CLIENT`
field. That answers *which clients are affected if Priya is off sick?* Impact finds dependents through the sources' reverse lookups; the demo
source has them, as do the file, lake and database connectors. See [USER_GUIDE.md](USER_GUIDE.md#f8--impact).

### 3.8 Step 8: pick-list columns and Pivot

```yaml
columns:                          # key fields beside each id in pick lists and searches
  ticket: [SUBJECT, STATUS, PRIORITY, ASSIGNEE, AGE_HOURS]
  agent:  [NAME, TEAM, OPEN_TICKETS]
  client: [NAME, TIER, COUNTRY]

pivot:                            # Pivot on the kind's search results
  ticket:
    fields: [STATUS, PRIORITY, ASSIGNEE, CLIENT, AGE_HOURS]
    rows: [ASSIGNEE]
    columns: [STATUS]
    values: [{ field: AGE_HOURS, agg: sum }]
```

`TKT TKT-100` now answers with exactly those five columns and a `pivot` block for Pivot. The server's reply to `TKT STATUS=open` lists them with
their labels, the field the command names first:

```bash
curl -s -G $B/search --data-urlencode 'q=TKT STATUS=open' | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d["columns"]); print(d["labels"])'
```

```text
['$.STATUS', '$.SUBJECT', '$.PRIORITY', '$.ASSIGNEE', '$.AGE_HOURS']
{'$.STATUS': 'Status', '$.SUBJECT': 'Subject', '$.PRIORITY': 'Priority', '$.ASSIGNEE': 'Agent', '$.AGE_HOURS': 'Age (h)'}
```

(*Agent* and *Age (h)* come from the vocabulary of step 10.) Details: [`columns`](#43-columns-the-key-fields-of-a-pick-list) and
[`pivot`](#44-pivot-pivot-on-search-results).

### 3.9 Step 9: roles, field masks and an alert suggestion

```yaml
roles:
  support:      { kinds: [ticket, agent, client, agent-load] }               # opens the pack's kinds, nothing else
  support-lead: { kinds: [ticket, agent, client, agent-load], raw: true, calc: true }   # sees every field unmasked, may use Calc

alerts:
  - kind: ticket
    name: "Open more than a day"
    when: "$.AGE_HOURS > 24 && $.STATUS != 'Closed'"
    severity: warn
    message: "${$.TICKET_ID}: open ${fmt($.AGE_HOURS, 'age0')} (${$.CLIENT_NAME})"
```

Roles take effect when sign-in is on; they appear in *Admin → Roles* marked **built-in**. The difference between `support` and `support-lead` is
`raw`: a role without it sees every field named in the site's `drishti.security.redact` as `•••`. Masks are a site setting, not a pack key, so a
pack can say who is exempt but not what is hidden ([section 7.5](#75-roles-and-field-masks)). The alert appears in the Alert dialog of every
ticket: open `TKT TKT-1001`, click **Alert**, and pick *Open more than a day*.

### 3.10 Step 10: vocabulary

`config/formats.yaml` (a format of your own) and `config/semantics.yaml` (hints inference and labels use):

```yaml
# config/formats.yaml
formats:
  age0: { type: number, decimals: 0, suffix: " h" }
```

```yaml
# config/semantics.yaml
roles:                              # a field-name pattern (case ignored) → how inference shows such fields
  - { role: age, pattern: "HOURS$", fmt: age0, weight: 80 }
  - { role: label, pattern: "PRIORITY|TEAM|TIER|SHIFT", weight: 64 }
labels:                             # field → label, everywhere (strips, tables, pick-list headings)
  AGE_HOURS: Age (h)
  ASSIGNEE: Agent
  HOURS_OPEN: Hours open
  OLDEST_HOURS: Oldest (h)
idFields: ["TICKET_ID", "AGENT_ID", "CLIENT_ID"]
```

Save and wait for the reload. The age reads `30 h` and the pick-list column is headed *Age (h)* ([section 7.1](#71-vocabulary-labels-formats-and-inference-hints)).

### 3.11 Step 10b: About this page, what a ticket is

Every view has an *About this page* drawer (`?`). It already says where the data came from and why the page looks as it does; the sentence at the
top and the meaning of each field are yours to write, in `config/about.yaml`:

```yaml
about: 1
kinds:
  ticket:
    title: Support ticket
    about: >-
      ${$.TICKET_ID} ("${$.SUBJECT}") is a ${lower($.PRIORITY)}-priority ticket for ${$.CLIENT_NAME}, ${lower($.STATUS)} for
      ${$.AGE_HOURS} hours and assigned to ${$.ASSIGNEE}.
    glossary:
      AGE_HOURS:
        term: Age
        means: Hours since the ticket was opened. It keeps counting while the ticket is open.
        unit: hours
      PRIORITY:
        term: Priority
        means: How soon the team has promised to look at it.
        values:
          High: Within four working hours
          Normal: Within one working day
          Low: Within five working days
      # … SUBJECT, STATUS (with its values), ASSIGNEE, CLIENT, HISTORY.DATE and HISTORY.EVENT the same way
```

Save, wait for the reload and press `?` on `TKT TKT-1001`: the drawer's first section reads *TKT-1001 ("Cannot sign in") is a high-priority ticket
for Acme Freight Ltd, open for 30 hours and assigned to AGT-07.*, and the glossary explains each field the screen shows. The same from the API
(`curl -s $B/views/ticket/TKT-1001/explain`, condensed):

```text
"about": {"pack": {"name": "helpdesk", "title": "Help desk"}, "kindTitle": "Support ticket",
          "text": "TKT-1001 (\"Cannot sign in\") is a high-priority ticket for Acme Freight Ltd, open for 30 hours and assigned to AGT-07."}
"glossary": [{"key": "PRIORITY", "label": "Priority", "shownIn": ["strip"], "term": "Priority", "means": "How soon the team has promised to look at it.",
              "values": {"High": "Within four working hours"}, "origin": "helpdesk:glossary.PRIORITY"}, …]
```

The sentence is a template over the ticket, so it changes when the ticket does; a value's meaning is shown for the value on the page (`High`
only). The keys, rules and checks are in [section 7.2](#72-about-text-and-glossary); `drishti.py pack about-check config/packs/helpdesk` lists
every field a Sutra shows that has no glossary entry (step 17).

### 3.12 Step 11: a Sutra, the layout you want

Inference is a good start; a **Sutra** fixes the layout. `sutras/ticket.v1.sutra.yaml`: the copyright header as `#` comments, then:

```yaml
rachana: 1.2
sutra: ticket
version: 1
description: A support ticket with its history, agent and client.
match: { kind: ticket, priority: 10 }
title: { pill: "Ticket", id: $.TICKET_ID, with: $.CLIENT_NAME }
strip:
  - { label: Subject, bind: $.SUBJECT }
  - { label: Status, bind: $.STATUS, tone: status }
  - { label: Priority, bind: $.PRIORITY }
  - { label: Age, bind: $.AGE_HOURS, fmt: age0, emphasis: true }
  - { label: Agent, bind: "link($.ASSIGNEE, 'agent')" }
  - { label: Client, bind: "link($.CLIENT, 'client')" }
panels:
  - id: history
    kind: ladder
    title: History
    code: HIST
    key: F2
    rows: $.HISTORY
    highlight: "#index == size($.HISTORY) - 1"
    columns:
      - { label: Date, bind: "@.DATE", fmt: date }
      - { label: Event, bind: "@.EVENT" }
  - { id: built, kind: provenance, title: How this view was built }
  - { id: refs, kind: links, title: Linked entities, code: REFS, area: right }
keys: { F7: "link($.ASSIGNEE, 'agent')", F9: raw }
```

Pack Sutras are watched: the server picks the file up within about a second, no restart. Check it:

```bash
curl -s $B/sutras/problems
```

```text
{}
```

Open `TKT TKT-1001`: the strip reads *Subject Cannot sign in · Status Open · Priority High · Age 30 h · Agent AGT-07 · Client CLI-ACME*.

![The ticket, laid out by the Sutra: a title with the client, six figures, a History ladder with the latest event lit, links with badges](img/packs/04-ticket-view.jpg)

*How this view was built* now says `Sutra ticket v1 + inference`. A mistake (`kind: ladderr`) is reported with its line and the view keeps the last
good version ([OPERATIONS_GUIDE.md › A Sutra is broken](OPERATIONS_GUIDE.md#202-a-sutra-is-broken-or-an-edit-does-not-show)). Writing Sutras is
taught in sections [11](#11-what-a-sutra-is-and-when-one-applies) to [27](#27-common-mistakes-and-their-messages). You can design the Sutra in the
**Build workbench** instead of by hand and export it into your pack as a fragment ([section 25](#25-the-build-workbench)).

### 3.13 Step 12: put the Sutra under test

A Sutra that renders today can break with next month's data. `tests/<sutra>/` holds sample documents and an `expect.yaml`; `sutra test` renders
the Sutra against every sample and checks the expectations, with no server and no port:

```text
tests/ticket/cases.jsonl          two cases, one a line: {"case": "TKT-1001", "document": {...}}
tests/ticket/expect.yaml
```

```yaml
noErrors: true            # no panel in an error state on any sample (the default)
nonEmpty: [history]       # these panels must render with data on every sample
```

```bash
java -jar lib/drishti-server-*-exec.jar sutra test config/packs/helpdesk --junit target/sutra-tests.xml
```

```text
     ticket: help coverage 8/8 (100%)
ok   config/packs/helpdesk/sutras/ticket.v1.sutra.yaml (2 samples)
```

Exit code `0`. *Help coverage* is the share of the fields the Sutra shows that `config/about.yaml` explains (8 of 8 once the glossary of step 10b
is complete). `target/sutra-tests.xml` is JUnit XML for your CI. Now break the expectation on purpose (`nonEmpty: [history, timeline]`):

```text
ticket / TKT-1001: panel timeline is not in the Sutra
ticket / TKT-1002: panel timeline is not in the Sutra
     ticket: help coverage 8/8 (100%)
FAIL config/packs/helpdesk/sutras/ticket.v1.sutra.yaml (2 samples)
```

Exit code `1`. A mistake in the Sutra itself fails `sutra lint`, with the line:

```text
PROBLEM config/packs/helpdesk/sutras/ticket.v1.sutra.yaml
config/packs/helpdesk/sutras/ticket.v1.sutra.yaml:30 RCH-2021 unknown panel kind 'ladderr'; expected one of kv, table, tabs, line, area, hbar, ladder, links, status, provenance, markdown, gauge, surface, waterfall, histogram, scatter, candlestick, graph, timeline, pivot, metric, map, grid, tree, chart, live, treemap, bullet, form
```

Every testing command and convention is in [section 24](#24-testing-expectyaml-sutra-lint-sutra-test-and-pack-check).

### 3.14 Step 13: guide, help card, starters

`guides/helpdesk.md` describes the subject (not the sample records) and has a **Finding things** section; `config/help.yaml` puts it in the help
centre and makes it the guide F1 opens on the terminal; `config/workspaces.yaml` offers a starter workspace ([section 7.3](#73-guides-and-help)).
Then in `pack.yaml`:

```yaml
console:
  examples:
    - ["TKT TKT-1001", "An open ticket · history, agent and client"]
    - ["AGT AGT-07", "An agent · inferred"]
    - ["LOAD AGT-07", "A derived kind · the agent's open tickets summed"]
  workspaces: config/workspaces.yaml
  help: config/help.yaml
  monitors:
    Queue watch: [ { kind: ticket, id: TKT-1001 }, { kind: ticket, id: TKT-1002 } ]
```

Within a minute the help centre has a card *The help-desk pack*, *Views → Workspaces* offers *Ticket desk*, and *Views → Monitors* offers *Queue watch*.

![The pack's guide in the help centre](img/packs/03-pack-help-guide.jpg)

### 3.15 Step 14: a derived kind

*How many tickets does each agent have open, and for how long?* No source holds that; the server computes it. Add to `pack.yaml`:

```yaml
kinds: [ticket, agent, client, agent-load]
mnemonics:
  LOAD: { kind: agent-load, label: Agent workload (derived from tickets) }
connectors:
  agent-totals:
    plugin: derived
    kinds: [agent-load]
    settings:
      refresh: 30s
      agent-load:
        from: ticket
        group-by: $.ASSIGNEE            # one agent-load entity per assignee
        where: $.STATUS != 'Closed'
        id-field: AGENT
        members: TICKET_IDS
        fields:
          TICKET_COUNT: count
          HOURS_OPEN: sum $.AGE_HOURS
          OLDEST_HOURS: max $.AGE_HOURS
routes:
  agent-load: agent-totals
```

and `TICKET_IDS: { kind: ticket, label: Ticket }` under `graph.fields`, so the members show as links, and
`agent-load: [TICKET_COUNT, HOURS_OPEN, OLDEST_HOURS]` under `columns`. Save and wait for the reload: the connector `agent-totals` runs as the pack's template
([section 4.8](#48-connectors-the-pack-names-them-the-site-owns-them)) and computes the kind.
Type `LOAD AGT-07`:

```bash
curl -s $B/views/agent-load/AGT-07 | python3 -c 'import json,sys; print([(s["label"], s["text"]) for s in json.load(sys.stdin)["strip"]])'
```

```text
[('Agent', 'AGT-07'), ('Derived from', 'ticket'), ('Hours open', '36'), ('Oldest (h)', '30 h'), ('Ticket count', '2'), ('Member count', '2')]
```

![LOAD AGT-07: Hours open 36, Oldest 30 h, Ticket count 2, summed from the open tickets](img/packs/05-derived-load.jpg)

TKT-1003 is closed, so it is not a member: 30 + 6 = 36 hours over two tickets. The first computation runs within `refresh` of the reload, so a
`LOAD AGT-07` typed in the first seconds may still say *no source holds agent-load/AGT-07*. The connector is healthy
(`agent-totals ['agent-load'] UP`). Every option is in [section 5.3](#53-derived-kinds-entities-computed-from-other-kinds).

### 3.16 Step 15: a Calc snippet

Calc is Python in the user's browser (`Alt+C` on a view). A pack switches it on for its kinds and may ship starter code. In `pack.yaml`:

```yaml
python:
  enabled: true
```

and `python/queue-by-status.py` (three comment lines, then the code; the copyright header above them is not shown to the user):

```python
# title: Hours open by status
# description: The ticket's own age and status as a one-row DataFrame, to start a queue analysis from.
# kinds: ticket

import pandas as pd
pd.DataFrame([{"status": view.doc["STATUS"], "hours": view.doc["AGE_HOURS"]}])
```

Only roles with `calc: true` see Calc (here `support-lead`). More in [section 7.6](#76-calc-python-snippets).

### 3.17 Step 16: real data, a connector and a route

**Data a pack ships: the standard pattern.** Every document a shipped pack serves follows one pattern, whatever its origin (generated, or
published public data such as the us-equities and gleif packs):

1. the documents as gzipped JSON Lines under `data/testdata/<pack>/<kind>/`, named by the load rules
   ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo) section 5.2): `<table>.<YYYY-MM-DD>.jsonl.gz`, a
   file a business day (the first the snapshot, then each day's changes), or one dated snapshot the same on every day, or a tar of
   `<table>/<YYYY-MM-DD>/` folders where a date is several files; each dataset listed in `data/testdata/testdata.yaml` with its pack, kind,
   Delta connector and key (`tools/testdata/publicsnap.py` writes the public-data ones, a domain application's own generator the rest; never by hand);
2. `python3 tools/drishti.py lake demo` (or `drishti.py lake demo-all`) builds them into the demo lake;
3. a Delta connector in the pack's `pack.yaml` serves them (`plugin: delta`, its `domain`, the kinds, `layout.<kind>.columns` for the fields
   searches and the search form filter on, `layout.<kind>.type-ahead` for the columns a name is found by; a pack's layout decides which kinds are searchable: `layout.<kind>.search: true` (or a type-ahead) keeps a kind's ids in the search index, and a kind the layout does not name is not searched).

**Data a feed fills daily** (the economy module's public-sector packs: [WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md#205-the-feeds)) is never
committed: the pack's Delta connector reads the lake its feed loads (`settings.lake: worldlake`, the feed file's `lake: worldlake` and a
`datasets:` entry of the pack and kind), and `samples/` keep only a few reference documents. `PacksServedWithoutDemoTest` fails the build when a
kind of a shipped pack has neither: no Delta connector with committed data, and none reading a lake an enabled feed fills with the kind.

Real tickets live somewhere else; here, the ticketing system exports each business day's tickets as one JSON Lines file, the layout the `file`
plugin reads ([the file connector](../../docs/connectors/types/file/README.md)):

```text
data/files/helpdesk/2026-10-16/ticket.jsonl      one ticket a line, the day's export
```

```json
{"TICKET_ID": "TKT-2001", "SUBJECT": "Password reset loop", "STATUS": "Open", "PRIORITY": "High", "ASSIGNEE": "AGT-07", "CLIENT": "CLI-GLOBEX", "CLIENT_NAME": "Globex Retail plc", "AGE_HOURS": 3, "HISTORY": [{"DATE": "2026-10-16", "EVENT": "Opened by client"}]}
```

Then name the connector, give it a template, and route tickets to it:

```yaml
connectors:
  agent-totals: { … as in step 14 … }
  helpdesk-store:
    plugin: file
    kinds: [ticket]
    settings:
      root: ${HELPDESK_FILES_ROOT:${drishti.data.dir}/files}   # <root>/<domain>/<yyyy-mm-dd>/<kind>.jsonl
      domain: helpdesk
      id-field: TICKET_ID           # a plain document per line: its id is this field
      rescan-seconds: 30
routes:
  agent-load: agent-totals
  ticket: helpdesk-store            # tickets are read from this connector first
```

Save. When the pack reloads, `helpdesk-store` runs as the pack's template; no file is written to `config/connectors/`. Check the connector, then open `TKT TKT-2001`:

```bash
curl -s $B/sources | python3 -c 'import json,sys; [print(s["name"], s["kinds"], s["health"]) for s in json.load(sys.stdin)["sources"] if s["name"]=="helpdesk-store"]'
```

```text
helpdesk-store ['ticket'] UP
```

*How this view was built* names `helpdesk-store` as the source, for business date 2026-10-16; the strip reads *Subject Password reset loop · Status
Open · Priority High · Age 3 h · Agent AGT-07 · Client CLI-GLOBEX*. The route makes `helpdesk-store` answer tickets first; a ticket it does not hold
is looked for in the other sources, so the sample tickets still open from the demo source. `TKT AGE_HOURS < 10` now finds a sample and the
exported ticket together:

```text
2 [('TKT-1002', 6), ('TKT-2001', 3)]
```

The derived `LOAD` kind reads tickets through the normal routing, so it counts the exported ones too (at its next `refresh`). Three things worth
knowing before you point a connector at real files:

- **The site's keys win, the template supplies the rest.** A site file `config/connectors/helpdesk-store.yaml` or an Admin edit holds only the keys
  it changes, so a change to the template in `pack.yaml` reaches every key the site did not override. To withdraw what was saved in Admin, run
  `drishti.py connector reset helpdesk-store` (or *Reset* in Admin → Connectors); the template and the site file decide again and the withdrawn text stays in the connector's history.
- **A dated file is the whole day.** For a business date that has a `<date>/ticket.jsonl`, that file alone answers; an undated
  `<domain>/ticket.jsonl` serves only the dates that have no dated file.
- **A line without the id is skipped and counted**, and Health says so: `UP (1 unreadable line in 2026-10-16/ticket.jsonl (line 1: no id
  ("id" in a row, or the id-field "id" in a plain document)))` is what a missing `id-field` looks like.

For a database, a lake, Kafka or S3 only the `plugin` and `settings` change; see the connector pages. A site can point the connector elsewhere
without touching the pack: put `root:` in a site file `config/connectors/helpdesk-store.yaml` (or edit it in Admin → Connectors), and the running server restarts
that one connector. The finished example pack in the repository leaves this step out, so that it needs no data folder.

### 3.18 Step 17: check it, and publish it

```bash
python3 tools/license_headers.py --fix                                  # a header on every new file
python3 tools/drishti.py pack check config/packs/helpdesk --tail 3
python3 tools/drishti.py pack about-check config/packs/helpdesk
```

```text
== helpdesk: sutra lint: exit 0
ok      config/packs/helpdesk/sutras/ticket.v1.sutra.yaml
== helpdesk: sutra test: exit 0
     ticket: help coverage 8/8 (100%)
ok   config/packs/helpdesk/sutras/ticket.v1.sutra.yaml (2 samples)

== helpdesk: 0 field(s) shown without glossary text in 0 Sutra(s); 0 placeholder TODO text(s) in config/about.yaml
```

With only two glossary entries, `about-check` exits `1` and names the gaps: `ticket.v1: SUBJECT, STATUS, ASSIGNEE, CLIENT, HISTORY.DATE,
HISTORY.EVENT`. Then sign it and publish it to a registry ([section 29.1](#291-a-signed-pack-registry-publishing-and-installing)):

```bash
python3 tools/drishti.py pack keygen --out <keys folder>/acme          # once per publisher
python3 tools/drishti.py pack publish config/packs/helpdesk --registry /srv/drishti-registry \
    --key <keys folder>/acme.pem --publisher acme
```

```text
private key: <keys folder>/acme.pem (keep it secret; it signs packs)
public key:  MCowBQYDK2VwAyEAcYvYL5cL9D3XYx6w49WZ4oAnDrhjAfRT95Twju2ug+A=
servers trust it with:  drishti.packs.registry.trusted-keys.<publisher>: <public key>

published helpdesk 0.1.0 (10424 bytes, sha256 1661eb4570b9…) signed by acme
```

An administrator trusts the publisher's key and presses **Install** in *Admin → Packs*:

![Admin → Packs, From the registry: helpdesk 0.1.0 by acme, trusted, with an Install button](img/packs/01-admin-packs-registry.jpg)

![After Install: installed 0.1.0, loaded 0.1.0, with Roll back](img/packs/02-registry-installed.jpg)

The server checked the archive's SHA-256 and signature, unpacked it, and put it to use at once, without a restart; the pack is on:

![The helpdesk row of Admin → Packs after the install](img/packs/02b-helpdesk-pack-row.jpg)

Last, [verify the pack](#295-verifying-a-pack): Admin → Health, `sutras/problems`, the CLI, and the checklist.

### 3.19 What you built, key by key

| Step | Key or file | What the user gets |
|---|---|---|
| 2 | `pack`, `version`, `code`, `title`, `description`, `kinds`, `mnemonics`, `graph.id-patterns`, `console.examples` | `TKT TKT-1001`, `TKT-1001` alone, suggestions, `HELP` for the pack's overview |
| 3 | `samples/catalog.jsonl`, `samples/<kind>.jsonl` | data with no database, a live ticking age |
| 6 | `graph.fields`, `graph.badges` | links between tickets, agents and clients, with badges |
| 7 | `graph.impact` | F8 on an agent: tickets, then clients |
| 8 | `columns`, `pivot` | useful pick lists and Pivot |
| 9 | `roles`, `alerts` | access control, `raw`, Calc rights; one-click alert rules |
| 10 | `config/formats.yaml`, `config/semantics.yaml` | `30 h`, *Age (h)* |
| 10b | `config/about.yaml` | a sentence about the ticket and the meaning of its fields in the *About this page* drawer |
| 11 | `sutras/` | the layout you designed |
| 12 | `tests/` | the Sutra under CI |
| 13 | `guides/`, `console.help`, `console.workspaces`, `console.monitors` | help card, F1, starters |
| 14 | `connectors` (`derived`), `routes` | an entity computed from others |
| 15 | `python` | Calc and a starter snippet |
| 16 | `connectors` (`file`), `routes` | real data |
| 17 | `pack check`, `pack about-check`, the registry | CI checks; install, upgrade, roll back |

## 4. `pack.yaml`, key by key

### 4.1 Every key at a glance

Only `pack` is required; a pack with nothing else loads and does nothing. Keys not listed are ignored. Values may use `${VARIABLE:default}`,
resolved from the environment when the server starts (`root: ${HELPDESK_FILES_ROOT:${drishti.data.dir}/files}`).

| Key | Read by | One-line example | What it does | Details |
|---|---|---|---|---|
| `pack` | server | `pack: helpdesk` | The pack's name; must equal the folder name | |
| `sample` | server | `sample: true` | Marks the pack as a demonstration: an administrator can hide sample packs from business users | [31.5](#315-sample-packs) |
| `loads` | server | `loads: { … }` | Which kinds the ETL is expected to land each business day, by when, and who is told | [DATA_GUIDE.md](DATA_GUIDE.md#6-configuration-reference) |
| `code` | server | `code: HELP` | Typed alone, opens the pack's overview (`/p/<pack>`); must not equal a mnemonic | [31.6](#316-pack-codes) |
| `version` | server | `version: 1.2.0` | **X.Y.Z**; shown in About, Admin → Health and Admin → Packs, checked by deploys and the registry | [29.4](#294-versioning-a-pack) |
| `title`, `description` | both | `title: Help desk` | The pack's name and paragraph in menus, help and admin pages | |
| `extends` (or `requires`) | server | `extends: [market_data, core]` | Inherit everything from these packs | [29.3](#293-inheritance) |
| `kinds` | server | `kinds: [ticket, agent]` | The kinds this pack owns | |
| `mnemonics` | server | `TKT: { kind: ticket, label: Ticket }` | The commands | [4.5](#45-reserved-command-words) |
| `graph.id-patterns` | server | `- { pattern: "^TKT-", kind: ticket }` | Recognise a bare id's kind | step 2 |
| `graph.fields` | server | `ASSIGNEE: { kind: agent, label: Assigned agent }` | Turn a field's value into a link (`scope: pack`: in this pack's kinds only, so unrelated packs may use one field name) | step 6 |
| `graph.badges` | server | `agent: "$.OPEN_TICKETS + ' open'"` | Text shown beside a link, read from the target | step 6 |
| `graph.impact` | server | `follow: [CLIENT]`, `measures: { ticket: "$.AGE_HOURS" }` | What F8 rolls up and sums | step 7 |
| `columns` | server | `ticket: [SUBJECT, STATUS, PRIORITY]` | Key fields in pick lists and searches | [4.3](#43-columns-the-key-fields-of-a-pick-list) |
| `pivot` | server | `ticket: { rows: [PRIORITY], columns: [STATUS] }` | A Pivot on the kind's search results and pick lists | [4.4](#44-pivot-pivot-on-search-results) |
| `form` | server | `ticket: [ { path: AGE_HOURS, type: number } ]` | The search form of each kind (`FORM <pack>`) | [4.6](#46-form-the-search-form-of-a-kind) |
| `history` | server | `equity: { chart: [PRICE] }` | How a kind looks over time; never needed, any dated kind has a history | [4.7](#47-history-a-kind-over-time) |
| `roles` | server | `support: { kinds: [ticket, agent] }` | Roles this pack adds | [7.5](#75-roles-and-field-masks) |
| `python` | server | `python: { enabled: true }` | Calc on this pack's kinds, and starter snippets | [7.6](#76-calc-python-snippets) |
| `connectors` | server | `[helpdesk-store]`, or `helpdesk-store: { plugin: file, … }` | The connectors the pack reads through: a list names site connectors; a mapping names them **and** suggests each one's definition | [4.8](#48-connectors-the-pack-names-them-the-site-owns-them) |
| `connectors` (mapping) | server | `helpdesk-store: { plugin: file, … }` | The pack's connector names, each with its suggested definition | [4.8](#48-connectors-the-pack-names-them-the-site-owns-them) |
| `routes` | server | `ticket: helpdesk-store` | Which connector answers a kind | [4.8](#48-connectors-the-pack-names-them-the-site-owns-them) |
| `dataload` | server | `dataload.yaml` | The pack's own inbox routing rules (a file inside the pack's folder, the format of `config/dataload.yaml`); a rule that names no `pack:` belongs to this pack, so it is matched only while the pack is switched on, and its files wait in the inbox (with the reason in words) while it is off | [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md) |
| `mappings` | server | `ticket: mappings/ticket.yaml` | A kind's map (native fields to canonical, files inside the pack's folder): the `map:` of a connector the pack declares with that one kind and no `map:` of its own; a connector may also write `map: ${pack.dir}/mappings/x.yaml`, `${pack.dir}` being the pack's folder | [4.8](#48-connectors-the-pack-names-them-the-site-owns-them) |
| `ingest` | tooling | `ticket: { key: TICKET_ID, date: BUSINESS_DATE, flatten: { FIRST_EVENT: HISTORY[0].EVENT } }` | The id and business date of each kind for `data ingest --pack`, `lake build --pack` and `pack check`; `flatten`: values inside lists written as plain fields and columns. Ignored by the server | [5.1](#51-large-kinds-the-lake-layout) |
| `alerts` | server | `- { kind: ticket, name: …, when: "$.AGE_HOURS > 24" }` | Suggested alert rules | step 9 |
| `sutras`, `formats`, `semantics`, `samples`, `about` | server | `sutras: sutras` | Where the pack's folders and files are | below |
| `console.examples` | console | `- ["TKT TKT-1001", "An open ticket"]` | Example commands on `/t` and the landing page | |
| `console.workspaces` | console | `workspaces: config/workspaces.yaml` | Starter workspaces (a `templates:` map), offered on `/w` | |
| `console.help` | console | `help: config/help.yaml` | Help-centre cards and F1 targets | [7.3](#73-guides-and-help) |
| `console.monitors` | console | `Queue watch: [ { kind: ticket, id: TKT-1001 } ]` | Starter monitors, offered on `/m` | |

Five keys say where the pack's folders are. All are optional, relative to the pack folder; a folder or file that does not exist is skipped.

| Key | Default | What is there |
|---|---|---|
| `sutras` | `sutras` | Sutras (`*.sutra.yaml`) and shared blocks (`*.block.yaml`), scanned recursively; any other `.yaml`, `.yml` or `.sutra.md` file there is reported (`DRS-2004`) |
| `formats` | `config/formats.yaml` | extra named formats |
| `semantics` | `config/semantics.yaml` | inference hints: `roles:`, `labels:`, `acronyms:` and `idFields:` |
| `samples` | `samples` | sample documents for the built-in `demo` source (`catalog.jsonl`, `<kind>.jsonl`) |
| `about` | `config/about.yaml` | the words of the *About this page* drawer ([7.2](#72-about-text-and-glossary)) |

### 4.2 The `world-economy` manifest, annotated

Abridged; the file is generated by `tools/packgen/world/make.py`, and its connectors and derived kinds are in
[section 5.2](#52-several-source-systems-for-one-kind) and [section 5.3](#53-derived-kinds-entities-computed-from-other-kinds).

```yaml
pack: world-economy             # REQUIRED. Must equal the folder name, or the pack is refused.
domain: external_data           # the module that owns the pack (docs/architecture/KERNEL_AND_MODULES.md)
version: 1.0.0                  # X.Y.Z. Shown on About, Admin → Health and Admin → Packs.
code: WRLD                      # typed alone: the pack's overview
title: World economy            # display name (pack switcher, help, About). Default: the pack name.
description: >-                 # one paragraph for About and the help centre
  Real public economic data for about 200 economies …
extends: []                     # inherit other packs' kinds, links, roles, connectors … (section 29.3)

kinds: [economy, macro-indicator, economic-forecast, labour-market, fiscal-position, country-group, …]   # the kinds this pack OWNS
sutras: sutras                  # where the Sutras are (the default); read recursively

mnemonics:                      # the commands. MNEMONIC: { kind, label }
  ECON:  { kind: economy, label: Economy }                 # "ECON ECON-IND <GO>" opens kind economy, id ECON-IND
  MACRO: { kind: macro-indicator, label: Macro indicator }
  ECG:   { kind: country-group, label: Country group }
  # … one line per kind

graph:                          # how entities link to each other
  id-patterns:                  # a bare id typed on its own is recognised by a regex
    - { pattern: "^ECON-", kind: economy }
  fields:                       # a document field whose value is an id of another kind becomes a link
    ECONOMY:      { kind: economy, label: Economy }
    INCOME_GROUP: { kind: country-group, label: Income group }
    MEMBER_ECONOMIES: { kind: economy, label: Economies }   # a list of ids: each one a link

connectors:                     # the names and their templates
  macro-store: { plugin: delta, kinds: [economy, macro-indicator, …], settings: { … } }
  macro-groupings: { plugin: derived, kinds: [country-group], settings: { … } }
routes:
  economy: macro-store
  country-group: macro-groupings
  # … one line per kind
```

### 4.3 `columns`: the key fields of a pick list

When a command names several entities (`ECON ECON-A`, `CPTY north`, `ECON INCOME_NAME=High income`), the user gets a **pick list**: one row per
entity. `columns:` says which fields of each kind appear beside the id, in order (document paths, as in a search; `INDEX.NAME` works too):

```yaml
columns:
  counterparty: [NAME, RATING, SECTOR, COUNTRY_OF_RISK, UEN]
  economy: [NAME, REGION_NAME, INCOME_NAME, GDP_USD_BN, GROWTH, INFLATION]
```

With such columns, `ECON ECON-A <GO>` shows one row for each economy whose id starts so: the id, then *Name*, *Region name*, *Income name*, *GDP USD bn*, *Growth* and *Inflation*.

How the columns are chosen:

1. the fields the command itself uses, in the order they appear (`ECON INCOME_NAME=High income order by GDP_USD_BN desc` puts *Income name* and *GDP USD bn* first);
2. then the kind's `columns:`, skipping any already shown;
3. if the kind has no `columns:`, the first plain (non-list, non-object) fields of the first document, leaving out `id` and fields starting with `_`,
   up to six columns in all.

Headings come from the label taxonomy (`labels:` in a pack's `semantics.yaml`, else the name in words: *GDP USD bn*). A path may be written `GROWTH`
or `$.GROWTH`. Choose five to ten fields that tell rows apart at a glance: a type, a direction or status, an amount, a date, an owner. A child pack may
give a parent's kind other columns; the more specific pack wins. In a **generated** pack, set the columns in the generator, never in `pack.yaml`
(`COLUMNS` in `tools/packgen/<domain>/make_packs.py`; `columns=` of a `PackSpec`). Check what the server uses for a kind:

```bash
curl -s -G $B/search --data-urlencode 'q=ECON limit 1' | python3 -c 'import json,sys; print(json.load(sys.stdin)["columns"])'
```

You should see `['$.NAME', '$.REGION_NAME', '$.INCOME_NAME', '$.GDP_USD_BN', '$.GROWTH', '$.INFLATION']`.

### 4.4 `pivot`: Pivot on search results

A kind's search results and pick lists can offer **Pivot**, the pivot screen on the kind ([PIVOT.md](rupaka/PIVOT.md),
[USER_GUIDE.md](USER_GUIDE.md#pivot-slice-a-table-your-way)). It is offered **only** for the kinds a pack names under `pivot:`:

```yaml
pivot:                          # KIND: true, or { fields, rows, columns, values, filters, heat, chart }
  economy:
    fields: [REGION_NAME, INCOME_NAME, YEAR, GDP_USD_BN, POPULATION_M]
    rows: [REGION_NAME]
    columns: [INCOME_NAME]
    values: [{ field: GDP_USD_BN, agg: sum }]
    filters: [YEAR]
```

The value is the same as a Sutra's [`pivot` option](RACHANA_REFERENCE.md#pivot-pivot-on-a-table-or-ladder), except that fields are **document
paths** (`INDEX.NAME`), never expressions (`bind` is refused). `pivot: { economy: true }` offers the kind's `columns:` as the fields; `false` (or no
entry) offers nothing. The arrangement is the view the pivot screen opens with.

The pivot is computed by the server's pivot engine over every row of the kind on the business date (not only the page shown), through the kind's
connector, or directly from a Delta or Iceberg table's Parquet files when every field is a column the connector keeps
([section 5.1](#51-large-kinds-the-lake-layout)), so choose fields the connector's `layout.<kind>.columns` lists. Fields the user's role may not see
are not read at all. A site may set a declaration itself as `drishti.search.pivot.<kind>` (`true` or a JSON string). A declaration the server cannot
read is logged (*no Pivot for economy: …*) and that kind offers no Pivot; a value that is neither `true`, `false` nor a mapping stops the pack from
loading. A Sutra's tables opt in on their own (`pivot:` on the panel).

### 4.5 Reserved command words

The console owns ten command words: `ADMIN`, `BI`, `DATA`, `DATAMAP`, `EXPORT`, `FORM`, `FUNC`, `MODULE`, `RUPAKA` (the alias of `BI`) and `WHAT`. A pack may not
define a mnemonic with any of those names, in any case: the pack loader refuses it (`pack 'x' defines the mnemonic 'BI', which is a reserved command
word (ADMIN, BI, DATA, DATAMAP, EXPORT, FORM, FUNC, MODULE, RUPAKA, WHAT): choose another`) and `drishti.py pack check` fails the same way.

### 4.6 `form`: the search form of a kind

`FORM <pack> <GO>` opens a form for a pack's kinds: one input per field, typed, which the server compiles to the ordinary search
(`ECON where GDP_USD_BN between 100 and 500 ...`) and runs as any search, so masks, kinds per role and packs per user apply. A kind with no `form:`
entry gets one **inferred**: the kind's search columns, the fields its Sutras' `match.where` reads and the plain fields of their strip, typed from
sample values and from the field's name, labelled with the `term` from `config/about.yaml`. An example for the `economy` kind:

```yaml
form:
  economy:                            # a kind of this pack; a list of fields, or {calendar: USNY, fields: [...]}
    - { path: ECONOMY_ID, label: Economy id, type: id, group: Identity, order: 1, help: "One or many: paste a list. ECON-A* is any id starting ECON-A." }
    - { path: REGION_NAME, label: Region, type: enum, group: Identity, order: 2 }
    - { path: INCOME_NAME, label: Income group, type: enum, group: Identity, order: 3 }
    - { path: GDP_USD_BN, label: GDP (USD bn), type: amount, group: Output, order: 4, operators: [">=", "<=", between, "="], help: "Amounts take k, m and bn: 250k, 1.5m, 2bn." }
    - { path: INFLATION, label: Inflation, type: number, group: Prices, order: 5 }
```

| Key of a field | Meaning |
|---|---|
| `path` | The document path searched (`GDP_USD_BN`, `INDEX.NAME`, `SECTORS[0].SHARE`); a `$.` in front is dropped. Required |
| `label` | The heading; by default the path in words |
| `type` | `text`, `number`, `amount`, `date`, `enum`, `id` or `bool` (default `text`) |
| `operators` | Which operators the person may choose, the first being the default; all of the type's when left out |
| `default` | What the input starts with |
| `order`, `group` | Position (lower first), and a heading the field sits under |
| `help` | One line shown under the field |
| `required` | The form cannot be submitted without it |
| `hidden` | Not offered as an input; kept so a saved or shared search can use it. A required hidden field needs a `default` |
| `values` | For an `enum`: the values offered. Left out, the values found in the data (and the glossary's `values`) |
| `depends` | For an `enum`: another field; only the values that occur with the values chosen there are offered |

| Type | Input | Operators (first is the default) |
|---|---|---|
| `text` | a text box and a *Match case* box | `equals`, `contains`, `starts`, `regex` |
| `number`, `amount` | one box, or two for `between`; amounts take `250k`, `1.5m`, `2bn` | `=`, `between`, `>`, `<`, `>=`, `<=` |
| `date` | a date picker, two for `between`, or a relative range as text | `on`, `between`, `relative` (`today`, `last 5 business days`, `next 3 business days`, `this month`, `year to date` …), `before`, `after` |
| `enum` | a tick box for each known value | `in` |
| `id` | a box to paste a list of ids; `ECON-A*` is any id starting `ECON-A` | `in` |
| `bool` | Any, Yes, No | `is` |

Business-day ranges run on the server's calendar, or on the calendar a kind names (`economy: { calendar: USNY, fields: [...] }`). A field the kind's
source does not keep as a column is marked **slower: not indexed**. `pack check` reads the section and names the kind and field of any mistake
(`pack.yaml form.economy.fields[2] (GDP_USD_BN): type 'money' is not one of text, number, ...`). In a generated pack, set it in the generator (`columns` and `form_overrides` for packbuild). `pack new`, `pack make` and *New pack* write a `form:` from the
samples or schemas. A change proposed from the workbench's Form tab is kept on the server, once approved, in front of the pack's own `form:`
until the pack carries it ([The Form tab](RACHANA_REFERENCE.md#the-form-tab)).

### 4.7 `history`: a kind over time

`ECON ECON-ABW 30 <GO>` shows the economy over the last 30 business days it has data; `EQ EQ-CSCA 3M` shows the equity's last three months as a chart
with its high, low and change ([DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#2-history-queries-an-entity-over-time)). **Any kind read
from a dated store has a history without this key**: a table of its top-level fields, its lists and objects shown as counts, the cells that changed
from the day before marked. `history:` only shapes it, per kind:

```yaml
history:
  economy:                                  # an example for the world-economy pack
    exclude: [_meta]                        # never shown
    ignore-changes: [PROVENANCE]            # shown, but a change here is not "a change"
    parts: [GROWTH_PATH, SECTORS]           # top-level lists shown as counts (default: every list or object)
    default-days: 30                        # the range when none is named (at most max-days)
  country-group: {enabled: false}           # a derived kind: no history (DRS-1012)
  equity:                                   # modules/market_data/packs/market_data/pack.yaml
    chart: [{path: PRICE, format: price2}]  # the market shape: a chart and the headline numbers (at most 4 fields)
    columns: [PRICE, {path: CHANGE_1D, format: pct2}, {path: MARKET_CAP, format: compact}, BETA, NAME, EXCHANGE, CURRENCY]
    series: {path: HISTORY, date: DATE, value: CLOSE}   # used when no source keeps daily documents
```

| Key | Default | Rule |
|---|---|---|
| `enabled` | `true` | `false`: the kind has no history (`DRS-1012`) |
| `shape` | `market` when `chart` is set, else `document` | |
| `columns` | the kind's `columns`, then every top-level scalar | a top-level path, or `{path \| expr, label, format}` (`expr` is Rachana-EL) |
| `exclude`, `ignore-changes`, `parts` | none; every top-level list or object for `parts` | lists of paths |
| `chart`, `headline` | none; the first `chart` field | numeric fields, at most 4; the headline is the field the change, high and low are taken on |
| `series` | none | `{path, date, value \| values}`: a list inside the newest document with a date per item |
| `default-days`, `max-days` | the server's `drishti.history.*` settings | `max-days` can only lower the server's |

Unknown keys are warnings; a wrong value is an error (`DRS-2061`) that `sutra lint <pack-dir>` and the deploy check report; on a running server the
pack shows the problem on Admin → Packs and in Health and the kind keeps its default history. Every day's row is masked exactly as the kind's view is.
What the shipped packs declare: market-data `equity`, [`equity-index`](../contracts/packs/market_data.md#example-market_data-equity-index) ([contract](../contracts/packs/market_data.md#eqx-equity-index-equity-index)), [`fx-spot`](../contracts/packs/market_data.md#example-market_data-fx-spot) ([contract](../contracts/packs/market_data.md#fx-fx-spot-rate-fx-spot)), [`ir-curve`](../contracts/packs/market_data.md#example-market_data-ir-curve) ([contract](../contracts/packs/market_data.md#crv-interest-rate-curve-ir-curve)), [`credit-curve`](../contracts/packs/market_data.md#example-market_data-credit-curve) ([contract](../contracts/packs/market_data.md#cds-credit-curve-credit-curve)),
`commodity`, `bond`, [`inflation-index`](../contracts/packs/market_data.md#example-market_data-inflation-index) ([contract](../contracts/packs/market_data.md#inf-inflation-index-inflation-index)) as market charts.

### 4.8 Connectors: the pack names them, the site owns them

A connector is a **site resource**: one YAML file in `config/connectors/` whose file name is the connector's name (`config/connectors/macro-store.yaml`
is `macro-store`). A pack does not carry connection settings that bind a site; it **names** what it reads through and routes its kinds. The file's
reference is [DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors). From the `world-economy` pack (abridged):

```yaml
pack: world-economy
extends: []
kinds: [economy, macro-indicator, economic-forecast, jurisdiction, party, …]

connectors:                     # a mapping NAME: { plugin, enabled?, kinds, settings }: the names, and the pack's TEMPLATES
  macro-store:
    plugin: delta               # which source plugin: delta, jdbc, aerospike, kafka, s3, rest, file, feeds, derived, …
    enabled: ${DRISHTI_LAKE_ENABLED:true}
    kinds: [economy, macro-indicator, economic-forecast]
    settings:                   # passed to the plugin as-is (credentials only as ${ENV})
      lake: demo
      lake-tables: macro.economy,macro.macro-indicator,macro.economic-forecast
  civic-store:
    plugin: delta
    kinds: [jurisdiction, party, office-holder, election]
    settings: { lake: demo, lake-tables: civic.jurisdiction,civic.party,civic.office-holder,civic.election }

routes:                         # KIND: CONNECTOR — which connector answers each kind
  economy: macro-store
  jurisdiction: civic-store
  # … one line per kind
```

A pack names its connectors as a mapping, each with the definition it suggests (the form `pack new` writes):

```yaml
connectors:                                         # what to suggest if the site has none yet
  macro-store: { plugin: delta, kinds: [economy], settings: { lake: demo, lake-tables: macro.economy } }
routes: { economy: macro-store }
```

- **A template is read where it is.** The server writes no connector file: each connector your pack names runs as its template, with
  the site's override over it (`config/connectors/<name>.yaml`, only the keys the site changed). A later version of your pack changes every
  key the site did not override ([DATA_GUIDE.md section 9, Connector layers](DATA_GUIDE.md#connector-layers)). *Reset* (Admin →
  Connectors, or `drishti.py connector reset <name>`) removes the override.
- **Kinds go through `routes:`.** How a connector file's `kinds:` adds to and narrows the routes is stated once, in
  [DATA_GUIDE.md section 9, How packs and files fit together](DATA_GUIDE.md#96-how-packs-and-files-fit-together). A connector is
  therefore reusable by other packs.
- **Shared connectors.** Connectors are per data domain, not per pack: the lake is laid out as `<root>/<domain>/<kind>/`, and several packs may name
  the same connector. If two related packs suggest different templates under one name, the more specific pack's template is written; two unrelated
  packs suggesting different definitions of one name is an error. Admin → Connectors shows which packs use a connector and asks before the site
  switches it off or deletes it.
- **Several connectors for one kind.** Connectors with `union: true` that serve the same kind are read together, each holding its own part
  ([section 5.2](#52-several-source-systems-for-one-kind)).
- **A name nobody defined is not a failure of the pack.** The pack loads; its kinds answer `DRS-1011` (connector not configured), Admin → Health shows
  `connectorsNotConfigured`, and Admin → Packs → **Data source** offers a **Create** link pre-filled from your template.
- **Archives carry names and templates only.** `pack make`, `pack bundle` and Deploy archive never ship a site's settings; the deploy preview lists the
  connectors the site lacks, and **Create connectors** writes their files from your templates.
- **Precedence**, highest first: the
  connector file (its `${VARIABLE}` placeholders read the environment), the pack's template ([CONFIGURATION.md](../admin/CONFIGURATION.md)). `drishti.py connector list|get|apply|test|reset`
  ([CLI_REFERENCE.md](CLI_REFERENCE.md#connector-list-get-apply-delete-test-plugins-enable-disable-reset-history)) does from a terminal what Admin →
  Connectors does.

![Admin -> Packs -> Data source: the pack's connectors, one not configured, with Edit and Create links](img/connector_files/07-pack-connectors.jpg)

**Checklist for a pack author:**

1. List every connector the pack reads through in `connectors:`, and route every kind that is not served by the demo `samples` in `routes:`.
2. Give each a template with settings that work on a developer machine (`${VAR:default}` for paths and URLs, under `${drishti.data.dir}` for folders).
3. Never write a literal credential, not even in a template: use `${ENV_VAR}` or `file:/path` (the server refuses a literal in a connector file).
4. Do not rename a connector in a later version unless you must: the site's file is named after it.
5. Start a scratch server on an empty `config/connectors/` and check that Admin → Health shows no `connectorsNotConfigured`.
6. Your template is only the first suggestion: changes in a later version reach no edited site file; say what a site must change in the pack's guide.

### 4.9 What becomes of each key

The server turns the manifest into ordinary settings, at the lowest precedence (anything the site sets overrides a pack). Knowing this helps when
you read logs or override something:

| `pack.yaml` | Becomes |
|---|---|
| `kinds` | `drishti.packs.kinds.<pack>[i]` |
| `mnemonics.TKT` | `drishti.commands.mnemonics.TKT.kind` / `.label` |
| `graph.id-patterns` | `drishti.graph.id-patterns[i]` |
| `graph.fields.ASSIGNEE` | `drishti.graph.fields.ASSIGNEE.kind` / `.label` (`scope: pack`: `.from[i]`, the pack's kinds) |
| `graph.badges.agent` | `drishti.graph.badges.agent` |
| `graph.impact.*` | `drishti.graph.impact.follow[i]`, `.measures.<kind>`, `.formats.<kind>` |
| `roles.support` | `drishti.security.roles.support.kinds[i]`, `.raw`, `.author`, `.admin`, `.approve`, `.calc` |
| `connectors.x` (mapping) | a **template** for the connector `x`, read in place under the site's override (`config/connectors/x.yaml`) |
| `connectors: [x]` (list) | the name `x`: the pack reads through the site connector `x` |
| `routes.kind` | `drishti.sources.routes.<kind>` |
| `columns.ticket` | `drishti.search.columns.ticket[i]` |
| `pivot.ticket` | `drishti.search.pivot.ticket` (`true`, or the mapping as JSON) |
| `sutras`, `formats`, `semantics` | added to `drishti.rachana.pack-dirs`, `drishti.rachana.pack-formats-files`, `drishti.inference.pack-semantics-files` |
| `samples` | added to `drishti.sources.plugins.demo.settings.dirs` |

`alerts`, `form` and `console` are read directly from the manifest.

## 5. Modelling data: large kinds, several systems, derived kinds, samples

### 5.1 Large kinds: the lake layout

A kind with millions of entities a day is stored so that readers never load a whole day. The pack declares, on its Delta
connector, which document fields are also stored as columns, and how the table is sorted. An example for a large `event` kind:

```yaml
connectors:
  event-store:
    plugin: delta
    enabled: ${DRISHTI_LAKE_ENABLED:true}
    kinds: [event]
    settings:
      root: ${DRISHTI_DELTA_ROOT:${lake.data.dir:${drishti.data.dir}}/delta/demo}
      domain: events
      table: { event: event }          # the kind's table under <root>/events/ (default: the kind's name)
      source-name: event-store         # the name in provenance and Health
      layout:
        event:
          columns: [EVENT_ID, EVENT_TYPE, STATUS, EVENT_DATE, OWNER, REGION, AMOUNT]
          sort-by: id               # each business day sorted by id, cut into files of file-rows
          file-rows: 250000
          row-group-rows: 1000      # the Python writers only; lake build sizes row groups in bytes
```

- **The writers follow it.** `drishti.py lake build` (and `lake demo`, which calls it for every table) writes `id`, the document (`doc`),
  `business_date`, the partition columns it is given (`--partition-by EVENT_TYPE` for the event table) and one column per promoted field (a
  nested path such as `INDEX.NAME` is the column `INDEX__NAME`; numbers as `float64`, everything else as text). A site's own loader (Spark,
  Databricks) writes the same columns; `drishti.py lake maintain relayout` rewrites an existing table into the layout a day at a time.
- **The server uses it.** Opening an event reads one row group of one file. Type-ahead indexes the id column alone. Searches, pick lists, the search
  form's drop-downs, derived kinds, impact (F8) and BI datasets read the columns, over every event of the day, without parsing a document; a query
  on a field that is not a column reads documents. Field masks apply to column values exactly as to documents.
- **Health tells you.** A table that lacks a declared column shows in Admin → Health:
  `UP (not laid out as the pack declares: event (5 of 7 columns); searches read documents)`.
- **Choose the columns** a desk searches and lists by: the pick-list `columns:`, the `pivot` and `form` fields, the fields in alerts, impact measures
  and derived kinds, and the link fields reverse lookups follow (`OWNER`, `REGION`). Repeated values compress to almost nothing.
- **Flattened fields.** A value inside a list (the first item's amount) cannot be a promoted column as it stands. The pack's `ingest` block names
  such values, and `lake build --pack` writes each as a plain field of the document and a promoted column:

  ```yaml
  ingest:
    event:
      key: EVENT_ID                    # lake build --pack needs no --key
      flatten:
        AMOUNT: ITEMS[0].AMOUNT
        ITEM_NAME: ITEMS[0].ITEM.NAME
  ```

  A field the document already has is never replaced. A table that exists keeps its columns: rebuild it (`--mode replace`, or a new lake) to add
  flattened columns. (`layout.<kind>.flatten` on a Delta connector is read the same way.)
- **Business dates.** Each table is partitioned by `business_date`; `lake build` writes one date per run (`--as-of`) or the dates a field names
  (`--date`), and a later run for the same date replaces it. The data-load signal tells a server a date landed
  ([DATA_GUIDE.md](DATA_GUIDE.md#1-telling-drishti-new-data-has-landed)).

Every
option of `lake build`, `lake demo` and `lake maintain` is in [CLI_REFERENCE.md](CLI_REFERENCE.md).

### 5.2 Several source systems for one kind

Production rarely has one system of record for a kind. A kind may be served from several systems, kept apart from the source to the screen:

1. **One schema.** Every system's documents have the same top-level attributes, nested the same way, with a field such as `SOURCE_SYSTEM` saying where each
   came from. An extract that names an attribute otherwise is mapped on load.
2. **Ids unique across systems.** An id opens one document whichever system holds it.
3. **One table and one connector per system**, each partitioned by `business_date`, each with `union: true` and its own `table:`;
   the partition and promoted field names are the same in every table. A system's load touches only its own table.
4. **One kind.** All the connectors serve the kind, so a read finds a document in whichever holds it, and a search, a type-ahead, the form's drop-downs
   and a BI table read them together ([DATA_GUIDE.md section 8](DATA_GUIDE.md#83-several-connectors-for-one-kind-a-union)). The route names
   one of them; the union is read whole whichever it names.
5. **One Sutra for each combination of the fields that tell the cases apart**, matching on them, with sub types as `when:` panels and the shared panels in blocks
   ([section 17](#17-how-packs-ship-sutras-folders-blocks-fragments-coverage)); **Sutra coverage** proves every combination has exactly one.
6. **Derived pages across systems.** A derived kind over the shared kind gathers its members from every system
   ([section 5.3](#53-derived-kinds-entities-computed-from-other-kinds)).

**Ids are text.** An id is a string in the test data and samples. A real extract that writes an id as a JSON number is read as its text (`"1000008"`, never `1000008.0`); text ids
keep their leading zeros; no id prefix or shape is assumed.

### 5.3 Derived kinds: entities computed from other kinds

A derived kind is a kind no source holds: the server computes it from another kind by grouping and adding up. A pack declares one as a connector of
the built-in plugin `derived` and routes the kind to it. The `world-economy` pack ships one for its country groups (`ECG`), shortened:

```yaml
connectors:
  macro-groupings:
    plugin: derived
    kinds: [country-group]
    settings:
      refresh: 60s              # rebuild age, only when a source cannot say its data's version (default 30s)
      country-group:
        from: economy           # the kind it is built from (read through the normal routing)
        group-by: $.REGION_GROUP  # Rachana-EL over a member: its group, which is the derived entity's id
        also-group-by:          # a member also lands in these groups
          income: $.INCOME_GROUP
          world: "'ECG-WLD'"
        id-field: GROUP_ID      # a field holding the key besides `id` (default: id only)
        members: MEMBER_ECONOMIES   # the members' ids, sorted (default: members)
        max-members: 100000     # members listed (and rows); the counts and totals cover every member
        rows-field: ROWS        # where the per-member rows go (default: rows)
        fields:
          ECONOMIES: count
          GDP_USD_BN: sum $.GDP_USD_BN
          INFLATION: median $.INFLATION
          YEARS: distinct $.YEAR
        rows:                   # optional: one row per member, for the page's tables
          ECONOMY_ID: $.ECONOMY_ID
          ECONOMY: $.NAME
          GDP_USD_BN: $.GDP_USD_BN
        sort:
          ROWS: GDP_USD_BN desc
routes:
  country-group: macro-groupings
```

- **Keys.** Each value of `group-by` is one entity (a member whose `group-by` is empty, or whose `where` is false, counts in no group). The document
  has `id`, the `id-field`, `derivedFrom` (*Derived from*), each field, the members' ids (at most `max-members`), `memberCount` (*Member count*) and the
  rows when declared.
- **Fields.** `count`; `sum`, `avg`, `min`, `max`, `median` over an expression (missing values and values that are not numbers are skipped);
  `distinct` (the sorted distinct values); `first` (the first member's value, members in id order). **`where`** keeps only the members that count.
- **Beyond grouping.** `also-group-by` puts a member in further groups (a region, `'ALL'`); `then` works fields out over the page (a ratio, a
  weighted average); `sort` orders a list field; `tree` builds the group's own hierarchy from a parent column; `unlisted` keeps a page over everything
  to its figures; `search-fields` lets the type-ahead find a group by a page field. The gleif, us-equities and world-economy packs compute LEIG, LEIC,
  SIC and ECG this way ([README.md](rupaka/README.md); every setting in
  [the derived connector's README](../connectors/types/derived/README.md)).
- **Links.** Declare the members field under `graph.fields` (`MEMBER_ECONOMIES: { kind: economy, label: Economies }`); an `id-field` that is already a link field
  links the derived entity to its key's.
- **Business dates and `today()`.** A picked date is computed from that date's members, so a derived kind has history wherever its members do.
  `today()` in a field's expression is the date the pages are computed for.
- **Cost and rebuilds.** One computation reads every member once per business date, shared by every reader and by all the derived kinds of the
  connector built on the same kind; it reads the columns where the source keeps every field it needs, else the day's documents in one pass. Every
  `version-check` the computation asks the sources for their data's version; a new version (a load) rebuilds it in the background while the old pages
  serve.
- **Where the pages live.** `store: disk` (the default) writes each member's key and row to a sorted store under `<data dir>/derived/<connector>` and keeps only each
  group's totals in the heap, so the pages are complete at any number of members, kept across restarts. `store: heap` builds every page in memory; `max-stream` bounds the members it keeps, and Health says
  DEGRADED when it cuts.
- **Failures.** Health shows `DOWN` with the reason when a computation fails; one that runs out of memory fails cleanly (DEGRADED, the old pages
  serving). Admin → Caches → Purge (or `drishti.py server caches purge macro-groupings`) drops the pages. A missing `group-by`, an unknown aggregate, an
  expression that does not parse or a kind built from itself puts the connector under *failed to start* in Admin → Health. Settings:
  [the derived connector's README](../connectors/types/derived/README.md).
- **Everything else is a kind like any other**: a mnemonic, a Sutra (or inference), roles, alerts, a form and pick-list columns. It shows in search
  (`ECG ECONOMIES > 50`) and the type-ahead.

### 5.4 Samples

The built-in `demo` source serves every enabled pack's `samples/` folder (when `DRISHTI_DEMO_ENABLED` is `true`, the default). `samples/catalog.jsonl`
lists every sample (`kind` and `id` needed; `title` and `subtitle` for the type-ahead):

```json
[
 { "kind": "economy", "id": "ECON-ABW", "title": "ECON-ABW", "subtitle": "Economy · Aruba" },
 { "kind": "economy", "id": "ECON-AFG", "title": "ECON-AFG", "subtitle": "Economy · Afghanistan" }
]
```

`samples/<kind>.jsonl` holds the documents of one kind, **one document a line**, in the catalogue's order; each is the document itself plus a `_meta`
block that becomes its provenance (shown in *How this view was built* and in `F9`):

```json
{"TICKET_ID":"TKT-1001", …,"_meta":{"source":"helpdesk","generation":1,"live":true,"walk":{"AGE_HOURS":1}}}
```

A line's id is its catalogue entry: the entry at its position when the document holds that id as a top-level value, else the first top-level value
the catalogue lists as an id of the kind. A kind whose file would pass 50 MB is split into `samples/<kind>.part-001.jsonl`, `part-002` …
(`--sample-part-mb N` of the generators and `pack new`). One `samples/<kind>/<id>.json` file per document is read too.

| `_meta` key | Meaning |
|---|---|
| `source` | the name shown as the source system |
| `generation` | a version number shown with the source |
| `live` | `true`: the document ticks while someone watches it |
| `walk` | `{ field: step }`: numeric fields, top level or a dotted path into the document (`HISTORY.0.HOURS`), that random-walk on each tick by a normal draw whose standard deviation is `step`; a step of 1 or more keeps whole numbers |

An entry with no document is skipped; one whose path would lead outside the pack's `samples/` folder is skipped too.

**Samples, test data and lakes are three things.** `samples/` is a small, hand-checked set that makes the pack work on its own;
`data/testdata/` is the committed, production-sized test data the demo lakes are built from; the lakes are what the connectors read. With the demo
source on, a sample answers before the lake for an id both hold.


### 5.5 Modelling deep documents: nested lists

A source often holds a record as a tree: the **record**, its **parts**, each part's **sub-parts**, with its **events** beside them. Keep that shape in the document: a flat
list of every sub-part with a part number loses what belongs to what, and a Sutra can show the nesting directly. The `economy` documents of `world-economy` carry lists of
records (`GROWTH_PATH`, `GDP_PATH`, `SECTORS`); [section 9](#9-a-deep-json-from-one-file-to-a-deployed-pack) takes a deeper document to a pack. Rules that keep such a document honest:

1. **Write what the extract writes.** Missing values as the system spells them (mostly `""`, a few `null`, `0` for amounts), numbers that arrive as
   text left as text; Sutras read them with `nonblank(...)`. A real extract can have zero amounts and empty events: the screen must still read.
2. **Leave out what does not exist.** A part with no sub-parts has an empty list.
3. **Signs mean something.** A signed amount keeps its sign in the document; a payment ladder nets by date on that sign.
4. **Every part has its id**, so events, Compare and the side-by-side tabs can name them.
5. **Size.** A deep document may be tens of kilobytes. That is fine for a view; keep local test data small (10,000 documents
   or fewer on a laptop).

Show it with one `tabs` panel with `each:` over the list and `layout: columns`, each tab holding its terms and its sub-parts as a tree table
([section 6.3](#63-tables-and-tabs-over-nested-arrays)). For more than a handful of parts, use a `table` of the parts with `children`.

## 6. Sutras over deep documents

Real documents are trees. Rachana reads any depth with the same short paths. The examples below run against an `economy` such as **`ECON-ABW`** (lists of
records one level down: `GROWTH_PATH`, `GDP_PATH`, `SECTORS`); the same constructs serve a document of any depth. To follow along:

1. Open **Create → New screen**, bring the stored entity `economy` `ECON-ABW`, and start from *an empty Sutra*.
2. Open the **YAML** tab to write, and the **Design** tab to see the result; the left pane's *shape* lists every path of the document.

The path, filter and function basics are in [section 13](#13-rachana-el-step-by-step); this section is about how they behave **deep in a tree**.

### 6.1 The shape of the document

The part of `ECON-ABW` that the examples read (abridged):

```json
{
  "ECONOMY_ID": "ECON-ABW", "NAME": "Aruba", "YEAR": "2024", "GDP_USD_BN": 4.16759,
  "GROWTH_PATH": [ { "YEAR": "2015", "GROWTH": 3.61148 }, { "YEAR": "2016", "GROWTH": 1.23434 }, … ],
  "GDP_PATH": [ { "YEAR": "2015", "GDP": 2.96291 }, … ],
  "SECTORS": [ { "SECTOR": "Services", "SHARE": 76.2798 }, { "SECTOR": "Industry", "SHARE": 10.8379 }, … ]
}
```

Missing values are written the way extracts write them: mostly an empty text `""`, sometimes `null`.

### 6.2 Paths and filters deep in a tree

A path goes as deep as the data (`$.SECTORS[0].SHARE` is *76.2798*), and a filter picks elements by content
rather than position (`$.SECTORS[?@.SECTOR == 'Industry'][0].SHARE` is *10.8379* wherever the sector sits in the list): both are tabled in
[section 13](#13-rachana-el-step-by-step). Try one: add `- { label: Services share, bind: "$.SECTORS[?@.SECTOR == 'Services'][0].SHARE", fmt: pc1 }`
to the strip in the YAML tab and press **Ctrl+Enter**: you should see *Services share: 76.3%*. A path that runs into a branch the document does
not have (`$.SECTORS[40]`; a key the extract left out) is simply empty: the cell shows a dash, a panel with nothing to show says
*No data available*, and the rest of the view renders.

### 6.3 Tables and tabs over nested arrays

`rows` can point at an array anywhere in the tree (an array inside an array element too); inside the rows, `@` is the current row:

```yaml
- id: growth
  kind: ladder
  title: Growth by year
  rows: $.GROWTH_PATH
  highlight: "#index == size($.GROWTH_PATH) - 1"     # the latest year
  columns:
    - { label: Year, bind: "@.YEAR" }
    - { label: Growth, bind: "@.GROWTH", fmt: pc2, tone: sign }
```

You should see the ten yearly rows, the last one highlighted. To list only some, filter the rows:
`rows: "$.GROWTH_PATH[?@.GROWTH < 0]"`.

A `tabs` panel repeats a layout for every element of an array. Inside, `@` is that element, including everything nested inside it. A tab can hold
whole panels with `panels:`, side by side with `layout: columns`:

```yaml
- id: parts
  kind: tabs
  title: Parts
  each: $.PARTS
  layout: columns
  tabTitle: "'Part ' + @.PART_ID"
  panels:
    - id: part-line
      kind: line
      title: Profile
      rows: "@.POINTS"
      x: DATE
      y: VALUE
    - id: part-items
      kind: table
      rows: "@.ITEMS"
      children: "@.SUBITEMS"          # an item that has sub-items opens to them (omit this for a plain table)
      columns:
        - { label: Item / sub-item, bind: "nonblank(@.ITEM_ID, @.SUBITEM_ID)" }
        - { label: Value, bind: "@.VALUE" }
```

A panel inside a tab is a `kv`, `status`, `table`, `ladder`, `hbar`, `markdown`, `metric`, `line`, `area` or `timeline`, needs an `id`, and cannot have
`span`, `height` or Pivot ([Panels inside a tab](RACHANA_REFERENCE.md#panels-inside-a-tab)).

### 6.4 A whole Sutra over a nested document

A Sutra in which every path reaches into a nested branch; a document without one of them shows a dash, not an error:

```yaml
rachana: 1.2
sutra: economy-paths
version: 1
match: { kind: economy, priority: 1 }
strip:
  - { label: Latest growth, bind: "last($.GROWTH_PATH).GROWTH", fmt: pc2, tone: sign }
  - { label: First year, bind: "first($.GDP_PATH).YEAR" }
panels:
  - { id: growth, kind: line, title: Growth, rows: $.GROWTH_PATH, x: YEAR, y: GROWTH }
  - { id: sectors, kind: hbar, title: Sectors, rows: $.SECTORS, label: SECTOR, value: SHARE, fmt: pc1 }
  - { id: built, kind: provenance, title: How this view was built }
keys: { F9: raw }
```

Why `priority: 1`: the `economy` Sutra of the pack matches with priority 10, so it stays the default view; this one lays out
only economies no higher-priority Sutra matches. To make it the default where analysts work, give it a higher priority in that installation.

### 6.5 When inference meets a tree

With no Sutra, inference also walks the tree. Open `economy` / `ECON-ABW` with *auto-design* as the start and you get, among others: a `table` or `line` of each list of
records, and `kv` panels for the document's own fields. Keep what is useful, delete the rest, and add labels and keys
([Inference](RACHANA_REFERENCE.md#inference-the-screens-drishti-draws-with-no-sutra)).

!!! tip "Finding the path"
    Press **F9** on any view to see its raw JSON. In the workbench, the **shape** in the left pane lists the document the Sutra
    reads. A path is exactly the keys you see there, joined with dots, with `[n]` for list positions.

## 7. Modelling content: vocabulary, About text, help, facts, roles, Calc

### 7.1 Vocabulary: labels, formats and inference hints

Two optional files teach every screen the pack's words. They are read when the pack loads (and again whenever packs change) and join the site's
configuration at the lowest precedence; a more specific pack's entry wins over a parent's. `config/formats.yaml` names formats a Sutra can use as
`fmt:` (`age0: { type: number, decimals: 0, suffix: " h" }`; every key of a format and the built-in ones are in
[RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#formats)). `config/semantics.yaml` has four parts:

| Part | What it does | Example |
|---|---|---|
| `roles` | a field-name **regex** (case ignored) → how *inference* shows such fields (`role`, `fmt`, `tone`, `weight` for the strip, `dateOnly`), tried before the core roles | `{ role: age, pattern: "HOURS$", fmt: age0, weight: 80 }` shows `AGE_HOURS` as `30 h` |
| `labels` | field → label, **everywhere** (strips, tables, pick-list headings, a Sutra that gives no label) | `AGE_HOURS: Age (h)` |
| `acronyms` | words kept in capitals when a field is put in words (`NET_MTM` → *Net MTM*) | `core` lists `MTM`, `PV`, `DV01`, `valuation-adjustment`, `master-agreement` … |
| `idFields` | document fields that hold the id, so inference leads with it | `["TICKET_ID", "AGENT_ID", "CLIENT_ID"]` |

The roles only steer **inference**; labels reach both ([RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#adding-hints-for-your-pack)). A `labels` entry is
global to the server: `STATUS: Ticket status` would relabel `STATUS` in every loaded pack. Name labels for fields that are yours (`AGE_HOURS`), and
give a Sutra's strip entry an explicit `label:` for the shared ones.

### 7.2 About text and glossary

The *About this page* drawer (`?` on a view; [how a user reads it](USER_GUIDE.md#about-this-page)) always shows where the data came from and why the
layout is what it is. What only **you** can say is what a kind is and what its figures mean: the pack's optional `config/about.yaml`.

![The drawer on an economy, with the world-economy pack's text](img/about/04-economy.jpg)

From `modules/external_data/packs/world-economy/config/about.yaml` (generated; shortened):

```yaml
about: 1                           # the file's version, required
vocabulary:                        # entries to reuse, each under a name of your choosing
  gdp_growth:
    term: Real GDP growth
    means: Annual percentage growth rate of GDP at market prices based on constant local currency, so inflation is removed.
    unit: '% a year'
kinds:
  economy:                         # a kind of this pack, or of a pack it extends
    title: Economy
    about: >-                      # the sentence at the top of the drawer: a ${...} template over the document
      ${$.NAME} (${$.REGION_NAME}) had a GDP of ${fmt($.GDP_USD_BN, 'amount0')} billion USD in ${$.YEAR}; real GDP grew ${fmt($.GROWTH, 'pc2')}.
    guide: world-data-guide        # slug[#anchor] of the pack's guide, linked from the drawer
    glossary:                      # one entry per field, keyed by its path (dots between names)
      GROWTH: { use: "gdp_growth" }   # reuse a vocabulary entry
      GDP_PER_CAPITA:
        term: GDP per capita
        means: GDP divided by the mid-year population, in current US dollars.
        unit: USD
        note: Not adjusted for differences in prices between countries.
```

| Key | Where | Rule |
|---|---|---|
| `about` (file) | top | required, `1` (`DRS-2040` otherwise) |
| `vocabulary.<name>` | top | `<name>` is a name without dots |
| `kinds.<kind>` | top | the kind must belong to this pack or a pack it `extends` (`DRS-2041`) |
| `title` | kind | plain text |
| `about` | kind, `panels.<id>` | a template of `${...}` expressions, compiled when the pack loads (`DRS-2042`, with line and column) |
| `guide` | kind | `slug[#anchor]` of a help-centre guide |
| `glossary.<key>` | kind | an entry or `{ use: <name> }`; the key is a field path, dots between names, arrays not a step (`GROWTH_PATH.YEAR`); `use` must name a visible `vocabulary` entry (`DRS-2043`) |
| `term`, `means`, `unit`, `sign`, `note` | entry | plain text, at most `drishti.about.max-text` characters each (`DRS-2044`); never evaluated |
| `formula` | entry | shown as written; a derived kind's own fields get theirs automatically |
| `values` | entry | the meaning of each value of an enumerated field, shown for the value on the page |
| `panels.<id>` | kind | `{ about }`: a note for that panel (`DRS-2046` warns when no Sutra of the kind has the id) |

Unknown keys are errors (`DRS-2040`). A broken entry is left out (the view and the drawer still work) and is reported with file, line and column on the
admin *Sutras* page and in `GET /api/v1/sutras/problems`, under `<pack>/<file>`.

**What the template sees.** `about` text is rendered over the document **as the person asking may see it**: a field named in
`drishti.security.redact` reads `•••` for a role without `raw`; do not put values in a glossary entry. An expression that fails renders `—` and is
counted, never shown as an error. A rendered text is capped at `drishti.about.max-rendered` characters. Formats are the pack's named formats.

![For a viewer the masked growth reads as the mask in the sentence (a demo: shipped setups do not mask `GROWTH`)](img/about/05-viewer-masked.jpg)

**Inheritance.** The catalogue is built from every loaded pack's file in the order `extends` defines, most specific pack first. A child can replace any
entry by its key and cannot delete one; there is no inheritance between kinds. Put a shared word in the lowest pack that owns the concept (`GDP_USD_BN` in
`world-economy`) as a `vocabulary` entry, and point to it with `use:`. A field's entry is found in the kind's `glossary` of the most specific pack, then a
`vocabulary` entry with the field's last name, then, for a derived kind, the entry generated from its definition, then nothing
([About this page](RACHANA_REFERENCE.md#about-this-page-the-design-of-context-help)). The explain answer
(`GET /api/v1/views/<kind>/<id>/explain`) lists each shown field's entry with its `origin` (`helpdesk:glossary.PRIORITY`).

**Translations.** `config/about.<lang>.yaml` beside `about.yaml` (`fr`, `fr-CA`) has the same shape and strict parse and is laid over the English file
**key by key**: whatever it does not translate stays English. For a regional tag the plain language fills in before English. The language of an
answer is `?locale=` on the explain request, else the user's *Language of help text*, else the browser's `Accept-Language`. 

**Generated packs.** A generated pack's `config/about.yaml` is copied from a hand-kept source in the generator folder
(`tools/packgen/<generator>/about.yaml`): edit that source and regenerate. A pack built on public data
has its refresh script in `tools/loaders/common/` ([WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md#198-writing-a-feed)).

**Check it.** Load the pack: a file with a problem lists it (`DRS-2040` to `DRS-2044`). Press `?` on an entity, also as a user whose role is not `raw`.
`sutra lint modules/<module>/packs/<pack>` warns (`DRS-2046`, `DRS-2047`) about a `panels.<id>` that matches no panel and each field a Sutra shows that
has no glossary entry (`ticket.v1.sutra.yaml:15 warning DRS-2047 field 'ASSIGNEE' is shown but has no glossary entry (kinds.ticket.glossary in
config/about.yaml, or a vocabulary entry)`); `sutra test` reports *help coverage n/m*; `drishti.py pack about-check` lists the gaps and exits `1`
while any remain; `pack check --strict` fails on them; `expect.yaml` takes `help: { coverage: 0.9, about: true }`. The Build workbench's **About** tab
writes and previews this text over your samples and exports it as `config/about.yaml` in the pack fragment
([The About tab](RACHANA_REFERENCE.md#the-about-tab)); it is a draft until you put the file in the pack.

### 7.3 Guides and help

A pack's help appears in the help centre (`/help`) next to the core guides. `config/help.yaml`, from the help-desk pack:

```yaml
guides:
  - { slug: helpdesk-pack, category: get-started, title: "The help-desk pack", kind: guide, icon: headset,
      file: guides/helpdesk.md, summary: "Tickets, agents and clients." }
contextual:                     # optional: which guide F1 opens on a screen
  terminal: helpdesk-pack
```

| Key | Meaning |
|---|---|
| `slug` | the guide's address: `/help/helpdesk-pack`. Unique across all packs |
| `category` | the help section the guide joins, in its group *From the packs*: a section id of `drishti-console/config/help.yaml` (`get-started`, `data`, `build`, …); the shipped packs use `data` |
| `title`, `summary`, `icon` | the card; `icon` is a Bootstrap Icons name without the `bi-` prefix |
| `kind` | `guide` or `tutorial`: the badge beside the title |
| `file` | the Markdown file, relative to the pack folder |

Screens for `contextual` include `landing`, `terminal`, `view`, `studio`, `workspace`, `monitor`, `alerts`, `impact`, `admin`, `account` and `help`.
Write the guide in Markdown with the copyright header comment at the top. Describe the subject (what each kind is, how they link, where the data comes
from) rather than listing sample records, and include a **Finding things** section with the commands that work for every kind of the pack
([pick lists](USER_GUIDE.md#pick-lists-when-a-command-names-several-entities)):

| Command | Does |
|---|---|
| `CPTY <id> <GO>` | Opens that counterparty. A bare identifier works too: its prefix (`CP-…`) tells Drishti the kind |
| `CPTY <start of an id> <GO>` | A pick list: one match opens, several give a table with the kind's key fields. `*` is a wildcard; case never matters |
| `CPTY <field>=<value> <GO>` | Lists by field value (`CPTY COUNTRY_OF_RISK=US`). Compare with `<` and `>`, combine with `and`, sort with `order by <field> desc` |
| `CPTY <GO>` | Lists every counterparty |

Links to other help documents with a relative path (`[the build guide](BUILD_GUIDE.md)`) open inside the help centre.

### 7.4 Facts for Home

A pack can give the console's Home page **Did you know** facts ([USER_GUIDE.md](USER_GUIDE.md#home-the-fact-of-the-day)): surprising things its data
says on the business date. They live in `config/facts.yaml` (no `pack.yaml` key: the server reads the file when it is there) and carry no numbers:
each fact fetches what it needs from the engines and records as the user, on the server, and the console only draws the result; picks the row that makes the point, and says when the point holds. Shipped
example: `modules/external_data/packs/funds/config/facts.yaml`.

```yaml
facts: 2                                   # 2: expressions are Rachana-EL
items:
  - id: most-held-company                  # letters, digits, hyphens; unique in the file
    domain: Funds and companies            # the tile's label
    needs: [us-equities]                   # other packs it needs (its own pack always); one off for the user: not shown
    steps:                                 # run in order; each binds its result to the name in `as`
      - { as: found, search: "HELD where PCT_OF_SHARES > 0 order by TOTAL_VALUE desc limit 1" }
      - { as: co, let: "first(found.rows).values" }                    # a value
    when: "co['$.PCT_OF_SHARES'] >= 10"    # what makes it surprising; false: not shown today
    text: "{co['$.FUNDS']|int} of the largest US funds hold {co['$.NAME']}, and together they own **{co['$.PCT_OF_SHARES']|pctv2}** of its shares."   # **…** is drawn highlighted
    why: "Index funds buy every company of their index in proportion to its size; …"
    picture: { type: share, label: "of {co['$.NAME']}'s shares", value: "co['$.PCT_OF_SHARES']", of: "100", format: pct2, caption: "Held by the pack's funds, as filed" }
    open: "HELD {co['$.TICKER']}"            # the command the primary button opens
    what: Held by funds                    # the WHAT term (docs/knowledge/glossary.yaml)
    knowledge: world.md#companies-funds-and-etfs-a-worked-example-on-the-demo-data     # "Read more": a Knowledge page and anchor
```

| Step | Fetches or computes |
|---|---|
| `search: "<query>"` | a structured search (`HELD where PCT_OF_SHARES > 0 order by TOTAL_VALUE desc limit 1`): `{rows: [{ref, values: {"$.FIELD": …}}]}` |
| `raw: {kind, id}` | one record as stored: `{data: {…}}` |
| `each: <list>` on a fetch | once per element (`it` in its templates; at most `limit`, 100 by default, 500 at most): a list of `{it, ans}` |
| `let: <expression>` | a value |
| `pick: <list>`, `where`, `order` | the first row by `order` (largest first; `desc: false` for smallest) among those `where` keeps; none: the fact is not shown |

**Expressions** are Rachana-EL, the one expression language of the platform, run by the server over one record
whose fields are the names bound by earlier steps (and `asOf`): `a.b`, `a['$.X']`, `a[0]`, `xs[?id == $.row.parent]` (a filter: inside it a bare
name is a field of the element, so an earlier step's result is `$.name`), `first`, `flatten`, `map(xs, lambda x: x.f)`, `sort`, `take`, `sum`,
`ratio`, `upper`, `&&`, `||`, `!`, `a ?? b`, `c ? x : y` and the fact functions `pairs(xs)` (every pair of a list), `common(a, b, key)` (how many
keys two lists share) and `overlap(a, b, key, weight)` (for each key both lists hold, the smaller weight, added up). Reading is forgiving: a
missing key, a division by zero and a comparison with nothing give nothing, so missing data hides the fact instead of failing. **Templates** fill
`{expression}` or `{expression|format}`: `money`, `int`, `num1`, `num2`, `pct`/`pct1`/`pct2` (a ratio), `pctv`/`pctv1`/`pctv2` (a value already in
percent), `signpct`, `times`; an empty field hides the sentence. **Pictures:** `bars` (2 to 6 bars, each `label`, `value`, `format`, `tone`: `base`,
`alert` or `muted`), `share` (`value` of `of`) and `line` (`values`, optional `labels` and `mark`).

The server reads each pack's file when the pack is on for the person, compiles every expression and text when it reads it (a fact with a problem is
left out and logged), runs the facts as the person, and keeps the result per person, business date and set of packs for six hours as the
`home_fact` home table (`ID`, `PACK`, `DOMAIN`, `TEXT`, `WHY`, `CAPTION`, `PICTURE_KIND`, `PICTURE` rows, `OPEN`, `WHAT`, `KNOWLEDGE`); `GET /api/v1/homes/facts`
answers it to the landing, and a Home Sutra may bind it. A module may add fetches of its own by a `FactSource`; `search` and `raw` are the kernel's. A fact slower than ninety seconds is left out of that
answer. `FactServiceTest` holds the shipped facts to their recorded answers, word for word.

### 7.5 Roles and field masks

A pack can add roles. A role says which kinds its holder may open and what else they may do:

```yaml
roles:
  entity-analyst: { kinds: [lei-entity, lei-group, lei-relationship, lei-country, lei-mapping], raw: true }    # gleif
  support:        { kinds: [ticket, agent], calc: true }                                                       # a help-desk pack
```

| Field | Meaning |
|---|---|
| `kinds` | the kinds the role may open; `"*"` means all. Links to other kinds show disabled, with the reason |
| `raw` | sees every field: nothing in `drishti.security.redact` is masked for the role |
| `author` | may use the Build workbench and propose Sutras |
| `approve` | may approve Sutra proposals |
| `admin` | may administer users |
| `calc` | may use Calc ([USER_GUIDE.md](rupaka/CALC.md#9-roles-who-may-use-calc)) |

The core always has `viewer`, `author`, `approver` and `admin`. Roles are given to users by an administrator
([ADMIN_GUIDE.md](ADMIN_GUIDE.md)); they take effect when security is on. A pack's roles appear in *Admin → Roles* marked
**built-in**, read-only: change them in the pack (or its generator); an administrator can also define new roles there, with *Add every kind of a
pack* buttons ([USER_GUIDE.md](ADMIN_GUIDE.md#292-admin--roles-what-a-role-may-do)). Roles work on top of packs ([section 31.4](#314-who-sees-which-pack)).

**Field masks.** What is hidden is **site** configuration, not a pack key: `drishti.security.redact` names fields, and a role without `raw` sees every
such field as `•••` on every path that shows or computes from its value (raw JSON, views, search, Impact, the type-ahead, alert rules, Calc, the
workbench's previews, BI datasets). A pack decides *who is exempt* and *which kinds a role may open*; the site decides *which fields are sensitive*.
Write your pack so that it works with any set of masked fields (a test against sample documents always sees unmasked values). A `redact` entry with
dots names a field by the end of its path (`lifecycle.timeline.description`); masks work on fields, so a sensitive value copied into free text stays
readable unless the site turns on `drishti.security.mask-copies` (a site that masks the help desk's `CLIENT_NAME` should, because `HISTORY` events may
name the client). Names match in any case and convention (`clientId` masks `CLIENT_ID`); an entry that names no field of the loaded packs is
logged at start-up as `DRS-6011`. The site's `drishti.security.redact` list is the one place to see which fields a site masks. Packs that carry personal or confidential fields should say so in their guide. Settings:
[CONFIGURATION.md](../admin/CONFIGURATION.md) (`drishti.security`); what masks deliberately do not hide: [DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md).

### 7.6 Calc: Python snippets

Calc is a Python panel on any view (`Alt+C`): code that runs in the user's browser, reads the screen and Drishti with the user's own rights, and
draws tables and charts ([USER_GUIDE.md](rupaka/CALC.md)). A pack decides whether its kinds offer it, and may ship starters:

```yaml
python:
  enabled: true                 # Calc on the views of this pack's kinds
  snippets:                     # optional starters, offered in the panel's Snippets list
    - title: Open hours, summed from the screen
      description: The queue's tickets as a DataFrame, hours open by status.
      kinds: [agent-load]      # where it is offered; none: every kind of this pack
      code: |
        tickets = view.tables["Open tickets"]
        tickets.groupby("Status", as_index=False)["Hours"].sum()
  dir: python                   # optional: the folder of snippet files (default python/)
```

Longer snippets read better as files: `python/<name>.py`, in name order after the inline ones, each starting with three comment lines (after the
copyright header, which is not shown). From `docs/guides/examples/pack/helpdesk/python/queue-by-status.py`:

```python
# title: Hours open by status
# description: The ticket's own age and status as a one-row DataFrame, to start a queue analysis from.
# kinds: ticket

import pandas as pd
pd.DataFrame([{"status": view.doc["STATUS"], "hours": view.doc["AGE_HOURS"]}])
```

| Rule | |
|---|---|
| Where Calc is offered | on a view whose kind is owned by a pack with `python.enabled: true`, to users with a role with `calc` |
| Which snippets a view lists | from every active pack that enables Calc: those naming the view's kind in `kinds`, and those naming no kind from the pack that owns it |
| Limits | a file over 64 KB is skipped; at most 100 snippets a pack |
| When changes apply | when the pack reloads |
| Roles | give the pack's analyst roles `calc: true`; otherwise Calc is offered only to roles that have it elsewhere |

The shipped `core` and `market_data` packs enable Calc with starter snippets in their `python/` folders, written by their generator.
Every one, with the sample entity it runs on, is in [USER_GUIDE.md › Snippet catalogue](rupaka/CALC.md#18-snippet-catalogue).

### Unbuilt work: the under-construction registry

**Rule:** a figure, panel, menu item, help page, contract or decision that depends on work not built yet (a figure the data holds that nothing computes yet) is registered in `config/under-construction.yaml` in the same change that adds it, with the release that builds it and its treatment:
`under-construction` (shown, the words *Under construction* in place of its value) or `hidden`. Never a number that looks computed and is not.
Register a Sutra's figure by its kind and `bind` (strip items, kv and table columns) or a whole panel by its `id`; a menu item by its id; a help page
by its slug. Then run `python3 tools/under_construction.py` (it writes [UNDER_CONSTRUCTION.md](../admin/UNDER_CONSTRUCTION.md); `--check` fails when
a place it names does not exist). The server rewrites the Sutra when it is matched, the console hides or marks the menu items and help pages, and the
data stays in the lake. When the engine is built, remove the item in the change that ships it.

```yaml
  - id: ticket-sla-figures
    what: field
    about: "SLA hours and breach flag: stored, not computed by an SLA engine"
    release: next
    treatment: under-construction
    sutras:
      - kind: ticket
        binds: [$.SLA_HOURS, $.BREACHED]
        panels: [sla]
```

## 8. The Pack designer: Create → New pack

You have **JSON Lines files** (a set of records, one file per source system or one per day) and want a pack: its kinds, one
screen (Sutra) per kind or per combination of discriminator columns, its data binding, tests and a module to deploy. **Create → New pack**
(`/build/pack/designer`) is a workspace for that, with the same engine as the command line
(`drishti.py pack new`): the files go up to the server, **every record is read there**, and what it finds is shown at once.

```text
.jsonl / .jsonl.gz / .ndjson files or a folder ── upload ──▶ the server reads every record (tools/packgen/packprofile.py)
        │                                                     kinds, fields, one Sutra per discriminator combination, ID check, dates
        ▼
Design: a Sutra's YAML beside its live screen on real rows, drawn again as you edit
        ▼
Finalize: the module written, its pack linted and tested, packed as a .dmod, the eighteen checks
        ▼
Install: the download and the words that say how to install it (a file and a restart)
```

### 8.1 The six steps

The left rail lists the steps with a one-line summary of each (rows read, kind and discriminators, the connector, Sutras and their checks, checks
passed, deployed or not); click one to go there. Starting a pack needs the **author** power, deploying a module an administrator. At phone width the
rail becomes a row above the step.

**1. Data.** Drop `.jsonl`, `.jsonl.gz` or `.ndjson` files, a folder of them, or choose them. Each file is uploaded to a workspace on the server
(a folder under the console's data folder, removed after `builder.pack_designer_ttl_hours` untouched) and then **every record of every file is
analysed there**, with progress (rows read, seconds); the work runs as a job of its own that you can cancel. Nothing is sampled: the counts below are
the files' true counts. A workspace is resumed in the same browser tab.

**2. Kind and keys.** *Kind* names the records of every file (files `ticket_a.jsonl`, `ticket_b.jsonl` are the kind `ticket` when you say so;
blank, each file's name is its kind). *Discriminators* are the columns whose values tell the records apart, **any combination**: every combination
present becomes one Sutra, listed with its row count and share, a **rare** mark on a combination that is a tiny part of the data, and the Sutra name.
*ID* is the key column; it is checked for duplicates **over the whole of every file** (one entity per ID per business date) and the result is said in
words. *Business date* is the column holding the date, or none: then each file's name carries it (`ticket.2026-07-08.jsonl.gz`). The columns are
inferred from the data first (the same candidates `drishti.py data profile` shows); change any and press **Apply and read again**, which reads the files
again with your choice and redraws the combinations. *Child tables* has a switch for each array of records of the kind (`HISTORY`, `ATTACHMENTS`): on, the
array becomes a kind of its own, one row per element (section 8.1.4).

**3. Source.** Pack name (lower-case letters, digits, `-`), title, version, a *kind prefix* (put before every kind, so a kind another module provides
is not taken: such a clash is refused when the module is made), the files root, and the connector. By default a **file connector** `<name>-files` is
made; with *Write the records to the files store* on, the uploaded records are written to `<files root>/<name>/<date>/<kind>.jsonl` so the connector
can read them. An existing connector may be named instead. At Deploy the binding goes through the one bindings path: the file connector is saved on
the server (Admin → Connectors) and each kind's binding is proposed to **Admin → Data bindings**, where a second administrator approves it.

**4. Design.** The list on the left holds every Sutra with its rows and a **check badge** (`8/8`: the server's checker, every panel against the real
rows of the combination); in the middle the Sutra's YAML in the code editor; on the right its **live screen**, drawn by the server from the YAML on one
of the combination's **real rows** (choose the row). Edit the YAML and the screen is drawn again after a short pause, with the badge updated and the
Sutra marked *edited*; a YAML the server refuses shows its problems in place of the screen. Edits are kept for the module.

**5. Finalize.** **Make the module** runs `pack new`'s write: the pack (kinds, contracts, your Sutras, samples, tests, About text), the module around it
(`module.yaml`, needs, console page routes, docs), `sutra lint` and `sutra test`, then `module pack` and `module verify --conformance`: the **eighteen conformance
checks** are listed as they pass. The `.dmod` can be downloaded.

**6. Install.** A module is a file and a restart: **Download the .dmod**, copy it into the server's modules folder (the folder beside the server's jar; on a cluster into every node's, one node after another) and restart the server; Admin → Modules lists it once it is running. **Propose the data binding** proposes the binding of the new module's kinds to Admin → Data bindings (a second administrator approves it).

### 8.1.1 The same on the command line

```bash
python3 tools/drishti.py pack new data/jsonl --name my-pack --kind ticket --key TICKET_ID --match STATUS,PRIORITY \
    --date BUSINESS_DATE --kind-prefix my- --deploy
```

`--dry-run` reads every record and prints the plan; `--sutra-edits FILE` (a JSON `{sutra name: YAML}`) replaces drafted Sutras, which is what the designer
sends. Both routes run `tools/packgen/module_from_jsonl.py`; the page runs it as the job `tools/packgen/designer_job.py`.

### 8.1.2 Settings

`builder.pack_designer_max_mb` (uploaded bytes per workspace, 4096), `builder.pack_designer_max_files` (500), `builder.pack_designer_ttl_hours` (72),
`builder.pack_designer_jobs_per_user` (2 running jobs), `builder.pack_designer_workers` (processes reading the files; 0: the tool's default)
and `builder.tools_dir` (the repository's `tools/` folder the job runs from).

### 8.1.3 From JSON Schema

A pack from **JSON Schema** files is the command line's: `drishti.py pack make --schema` and `drishti.py sutra design --schema` (rules in 8.2 to 8.4 and
8.6 to 8.8 below, with their quick start):

```bash
# schemas alone: samples are synthetic, every Sutra is checked, one folder comes out
python3 tools/drishti.py pack make --schema docs/guides/examples/schemas --name desk-pack --yes

# schemas plus real documents: real samples win, the schemas add labels, descriptions and links
python3 tools/drishti.py pack make --schema docs/guides/examples/schemas docs/guides/examples/schemas/data --name desk-pack --store files --yes
```

> **Real data wins.** A schema says what a document *may* be; real documents say what it *is*. Where both are given the key must be unique in the
> data, the business date is found in the data, a field the schema does not know is reported, and every Sutra is tested on real documents.

### 8.1.4 Child tables: an array of records as a kind of its own

A document often holds **arrays of records**: an order's `LINES`, its `SHIPMENTS`. The parent's screen shows such an array as a sub-table, which is
enough to read one order; to add up lines across orders ("quantity by line currency") or to ask for "orders having any line in EUR", the array is
made a **child kind**: `LINES` of `order` becomes the kind `order-line`, one row per element, with

| | What it is | Example |
|---|---|---|
| its own **id** | the parent's id, `:`, then the element's natural key when every element has a unique one named like an id (`LINE_ID`), else its index in the array | `LINE_KEY` = `O00012:2` |
| a **link** to the parent | the parent's id field, carrying the parent's id (a bare `id` key becomes `<KIND>_ID`) | `ORDER_ID` = `O00012` |
| its **promoted columns** | the link first, then the element's own fields, as for any kind | `ORDER_ID`, `LINE_ID`, `CURRENCY`, `QUANTITY` |
| its **own table** | written by the same loader in the same run, beside the parent, under the parent's business date | `<files root>/<pack>/2026-11-03/order-line.jsonl`, `<lake>/<pack>/order-line/` |
| its **own Sutra** | one entity screen per line, its `ORDER_ID` a link back to the order (beside the title and on F7) | `order-line-default` |
| a **BI relationship** | a model in the site's `tables/<pack>/` relating every line to its order, many-to-one and both ways | section 1.3 of [TABLES_AND_MODELS.md](rupaka/TABLES_AND_MODELS.md#13-relationships-and-how-a-question-joins) |

The parent is unchanged: it keeps the whole array in its document and its screen still shows it as a sub-table.

**Which arrays.** Automatically, every top-level array of records with at least **2 elements on average** in the first rows (`--child-min-avg N`; `0`
turns it off), or by choice: `--child LINES,SHIPMENTS` (or per kind `order=LINES;quote=TICKS`), `--child none` for none. In the designer, step 2
(**Kind and keys**) lists each array of the kind under **Child tables** with its average, the child kind it would be and its natural key, and a
switch: switch it on or off and press **Apply and read again**; every record is read again and the child kind appears in the kind list, with its rows,
id check and Sutra. A child kind's own step 2 says whose rows it is.

**One profiler, every loader, every store.** The full pass (`tools/packgen/packprofile.py`) explodes each parent's array as it reads the parent, so the child kind's
rows, fields, dates and id check are the whole files', not a sample; its id is checked within each parent. Every loader that writes the parent
writes the child rows by the rules of the pack's `ingest:` block (below), into the parent's own store: Delta, Iceberg or the files store. The Python
loaders (`tools/ingest_jsonl.py`: `pack new --load`, the designer's *Write the records to the store*, `data ingest --pack` with `--lake`,
`--store iceberg --lake` or `--store files --root`; and `lake build --pack`, with `--format iceberg` too) split by one function
(`tools/packgen/childkinds.py`), the parallel loader (`lake build --engine java`, or `LakeLoad` with `source.pack`) by its Java reading of the same block
(`ChildKinds`), both checked against one fixture ([DATA_LAKE_GUIDE section 5.7](DATA_LAKE_GUIDE.md#57-child-kinds)). A folder already laid out for the file connector is not read in place when there are child kinds: the
records go to the files store. The pack says it all in its `ingest:` block, which `drishti.py pack check` checks:

```yaml
ingest:
  order: { key: ORDER_ID, date: BUSINESS_DATE }
  order-line: { key: LINE_KEY, child-of: { kind: order, field: LINES, link: ORDER_ID, natural: LINE_ID } }
graph:
  fields:
    ORDER_ID: { kind: order, label: Order }       # a line's ORDER_ID opens its order; BI reads it as a ready-made relationship
```

`--dry-run` prints the child kinds planned before anything is written:

```bash
python3 tools/drishti.py pack new orders.jsonl --name book --kind economy --key ECONOMY_ID \
    --match ORDER_TYPE --kind-prefix my- --child LINES,SHIPMENTS --dry-run
```

It prints, for each child kind, the array it comes from, its rows and fields, its id check (unique within each parent), its link to the parent, the binding it would
propose and the BI model and tables it would write.

The BI model (`<site>/tables/<pack>/<pack>.model.yaml`, with a table per kind beside it) relates `order_line.ORDER_ID` to `order.ORDER_ID`
(`cardinality: many-to-one, direction: both`) and has a count per kind and a sum of each numeric column: *Order line QUANTITY* by
`order_line.CURRENCY` sums every line once, by `order.ORDER_TYPE` joins each line to its order, and a filter on `order_line.CURRENCY` keeps the
orders having any such line, each counted once (`kernel/drishti-server/src/test/java/com/ash/drishtiplatform/framework/server/analytics/host/query/ChildTablesModelTest.java`).
Only top-level arrays become child kinds; an array inside an element (a line's checkpoints) stays in the child row and is a sub-table of its screen.

### 8.2 The rules, one by one

Every decision is shown with its reason in the page's cards and in the command line's summary, and can be changed there (page), with a flag or with an
annotation (anywhere).

**The kind** is the name of the thing a document describes, in this order: `x-drishti-kind` at the top of the schema; the schema's `title` when it is
at most three words (`"grouping"` → `grouping`, `"TradeConfirmation"` → `trade-confirmation`); the last segment of `$id`; the file name. Kinds are
letters, digits and `. _ -` (up to 64); two schemas giving one kind get `-2` and a warning. A JSON Lines file with no schema becomes a kind named after
its file (`trades.jsonl` is first matched to a schema kind: `trade`, `trades` and `Trades` all fit). A kind belongs to one pack: if the server already
runs a pack that defines the kind, the page says so and refuses to go on until you rename it, unless the new pack **is** that pack (a new version).

**The key** names one document and becomes the id in the title and pick lists:

1. a property with `x-drishti-role: key` (or `x-drishti-key: true`);
2. otherwise the top-level string or integer properties named `id`, `_id`, `*Id`, `*_id`, `*Key`, `uuid`, or with `format: uuid`, in any case
   (`TRADE_ID`, `trade_ref` too), **required** ones first and, with real documents, only those **unique** in them; an integer id is a label, never an
   amount or a total;
3. of those, in order: one named `id`; one named `<kind>Id` or `<kind>_id`; one named after what such a document usually is (`TRADE_ID`, `dealId`,
   before a `TRANSACTION_ID` that changes on every amendment); the **only** one that does not refer to another kind of the batch;
4. several left: **ambiguous**; the first is used, the card is amber, and the command line **asks** in a terminal (`--yes` takes the first). Choose with
   `x-drishti-role: key`, `--key kind=FIELD` or the card. None at all: the page will not go on, and `pack make` stops and says `--key`.

**Links** go into `pack.yaml` under `graph.fields`. A field is a link when it has `x-drishti-link: <kind>` (or the card says so); when it is a string
(or array of strings) named `<kind>Id`, `<kind>_id`, `<kind>Ids`, `<kind>Key`, `<kind>Ref` … for **another kind of the batch**, or named exactly like one
(`book`); or when, with real documents, at least 90% of its distinct values (three or more) are keys of another kind. A link field name means one kind
everywhere, so the page warns when one name is used for two kinds.

**Labels and words.** A field's label is `x-drishti-label`, else `title`, else the name made readable (`tradeDate` → *Trade date*, `TRADE_ID` →
*Trade ID*, `mtm` → *MTM*), plus ` (unit)` from `x-drishti-unit`. A panel's title is the array or object field's title; the Sutra's `description`
the kind's (or variant's) description. *About this page* gets the kind's `description` as its sentence (`${$.tradeId}: A bilateral derivative trade …`)
and a glossary entry for every field the Sutra shows (`title` the term, `description` the meaning, `x-drishti-unit`, `x-drishti-values`). A field with
no description gets `TODO: what this field means.`, so the coverage checks (`DRS-2045` to `2047`) name it: fix it in the schema and generate again.

**Formats.** `x-drishti-format: <name>` is always applied (`money` is `amount2`, `percent` is `pct2`, or any named format); `format: date` or
`date-time` is `date`; a number between 0 and 1 (`minimum`/`maximum`) or unit `%` is `pct2`. These three override the auto-designer's own choice; a
guess from the name (`pnl`, `mtm`, `delta` → `signed0`; `price`, `rate`, `amount`, `notional` → `amount2`; else `amount0`; integers `amount0` except
years, versions and counts) does not.

**Enumerations and statuses.** A property with `enum` is a dimension; one named `status`, `state`, `stage`, `phase` or `lifecycle` is a **status**:
first in the strip, coloured by the status tone. Every enumerated top-level field is listed as a dropdown control suggestion in the plan and in
`MANIFEST.json`; `x-drishti-control: radio|dropdown|text` records another.

**Arrays and maps.** The auto-designer decides panel kinds from the samples' shape; the schema makes sure the samples have it: an **array of objects**
gets 2 or 3 rows in every sample (a table, a ladder or tabs); a **nested object** becomes a group of fields (its numbers can reach the strip); a **map
of numbers** (`additionalProperties: {type: number}`) gets keys from `propertyNames.enum` or `x-drishti-keys`, else `1M 3M 6M 1Y 2Y 5Y 10Y`, so it
can become a curve or bars; an array of numbers gets three values.

**The strip** holds up to six figures (`--strip N`, *Figures in the strip*): the first status field; numbers, required and described first, ties by
depth then schema order; one required date. `x-drishti-strip: true|false` forces a field in or out, `x-drishti-importance: N` adds to its weight;
references, years and versions are not figures. The first figure is emphasised.

**Splitting a kind into several Sutras.** One Sutra per variant or per value, each with its own `match.where` and its own samples:

- **`oneOf` / `anyOf` of objects with a discriminator** (`discriminator.propertyName`, `x-drishti-discriminator`, or a property every branch fixes to a
  different `const`): one Sutra per branch (`instrument-bond`, `instrument-equity`), each tested on documents of its own branch.
- **A match column**: `x-drishti-match: true`, the card's *Split into Sutras by*, or `--match`. A column named like a type (`PRODUCT_TYPE`,
  `productType`, `recordType`, `assetClass`) with 2 to 40 values is chosen by itself; a second column (under *Advanced*) makes the cross product (up to 40).
- Otherwise **one Sutra** per kind, `<kind>-default`.

With real data, every row of every file is counted: N types make exactly N Sutras, each designed from its own type's rows, and a catch-all
`<kind>-default` at priority 1 is added only when some rows have no value in the split column (the card says how many). 

**The business date** partitions real data by day: `x-drishti-role: date`; else a date field named like a business date (`businessDate`, `asOf`,
`reportingDate`, `date`, `valuationDate`, `tradeDate`); else the one required date field. Real documents with **no business-date field** (the book as
it is now) are a **snapshot**: the pack writes `ingest: {key: TRADE_ID, snapshot: true}`, and every load is stored under the day it is loaded
(`--as-of 2026-10-16` loads under another day; `--date kind=FIELD` files each document under its own date). With a date field the tool writes one
file per business date (`<kind>.<YYYY-MM-DD>.jsonl.gz`), which loads by the [load rules](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo).
Schemas alone with no date: no dated store; the pack serves its samples.

**Mnemonic and connectors.** The mnemonic is the initials of a multi-word kind or its first three letters, made unique within the batch and against
the packs on the server. A kind with real, dated data gets a `file` or `delta` connector named `<pack>-store`; the pack names it and suggests its
definition ([section 4.8](#48-connectors-the-pack-names-them-the-site-owns-them)):

```yaml
routes: {trade: desk-pack-store}         # which connector answers each kind
connectors:                              # the logical names the pack reads through, with the connection settings as its suggestion
  desk-pack-store:
    plugin: delta
    settings: {root: "${DRISHTI_DELTA_ROOT:${lake.data.dir:${drishti.data.dir}}/delta/demo}", domain: desk-pack, ...}
```

**Reported rather than decided:** unresolved `$ref`s (an open object), a schema file that is not JSON or YAML, kinds with the same name, an ambiguous
key, a link to a kind not in the batch, fields in real documents the schema does not describe, fields with no description, Sutras tested on synthetic
samples only.

### 8.3 Annotations: `x-drishti-*`

Put these on a property (or the top of the schema). Both spellings work: `"x-drishti-role": "key"` and `"x-drishti": {"role": "key"}`. Unknown ones are
ignored.

| Annotation | On | Meaning |
|---|---|---|
| `x-drishti-kind` | top | the kind's name |
| `x-drishti-role` | property | `key` (the id), `date` (the business date), `match` (a split column) |
| `x-drishti-key` | property | `true`: the key |
| `x-drishti-link` | property | the kind this field refers to |
| `x-drishti-match` | property | `true`: split the kind by this field's values |
| `x-drishti-discriminator` | `oneOf` | the property that tells the branches apart |
| `x-drishti-label` | property | the label (overrides `title`) |
| `x-drishti-unit` | property | the unit, shown in the label and the glossary (`USD`, `bp`, `%`) |
| `x-drishti-format` | property | a named Sutra format, always applied |
| `x-drishti-hidden` | property | `true`: leave it out of the Sutra and the glossary |
| `x-drishti-strip` | property | `true` always in the strip, `false` never |
| `x-drishti-importance` | property | an integer added to the field's weight when ordering the strip |
| `x-drishti-keys` | map | the keys of a numeric map in synthetic samples (`["1M", "3M", "1Y"]`) |
| `x-drishti-values` | enum | `{value: meaning}` for the glossary |
| `x-drishti-control` | enum | the suggested control: `dropdown`, `radio` or `text` |

The example `trade` schema, shortened:

```json
{
  "title": "Trade",
  "description": "A trade between two parties, booked in one book.",
  "required": ["tradeId", "counterpartyId", "bookId", "status", "notional", "currency", "tradeDate"],
  "properties": {
    "tradeId":        {"type": "string", "description": "The trade identifier."},
    "counterpartyId": {"type": "string", "description": "The counterparty the trade is with."},
    "status":         {"type": "string", "enum": ["PENDING", "LIVE", "MATURED", "CANCELLED"]},
    "productType":    {"type": "string", "enum": ["IRS", "FXS", "FUT"], "x-drishti-match": true},
    "notional":       {"$ref": "#/$defs/money", "title": "Notional", "x-drishti-unit": "USD"},
    "curve":          {"type": "object", "additionalProperties": {"type": "number"}, "x-drishti-keys": ["1M", "3M", "1Y", "5Y"]}
  }
}
```

**What is read from a schema:** `title`, `description`, `$id`; `type` (also a list with `"null"`), `format`, `pattern`, `minimum`, `maximum`,
`minLength`; `properties`, `required`; `$ref` to `#/$defs/x`, `#/definitions/x`, `#` or another file of the batch (a recursive `$ref` stops at an open
object); `allOf` (merged); `oneOf`, `anyOf` (objects: variants; `[X, null]`: X; consts: an enum); `enum`, `const`; `items`, `prefixItems` (first);
`additionalProperties`, `patternProperties`, `propertyNames.enum`; `examples`, `example`, `default` (synthetic values; whole-document `examples` become
tests); `discriminator.propertyName`. `if/then`, `not`, `dependentSchemas`, `unevaluatedProperties` and remote `$ref`s are ignored (a remote `$ref` warns).

### 8.4 Samples and tests: real, example, synthetic

Each Sutra has its own samples, up to the count you choose (5 by default): **real** documents matching its `where`, spread over the key
(`sample-N.json`); the schema's own whole-document `examples` that match it (`sample-example-N.json`); **synthetic** documents made from the schema, only
to make up the count (at least two for a Sutra with no real match; `sample-synthetic-N.json`). Synthetic documents are **deterministic**, valid against
the schema's types, enums, ranges, patterns (`^[A-Z]{3}$` gives `ABC`) and formats, and their keys and links **agree across kinds** (`TRA-0001` links to
`COU-0001`, which exists in `samples/`). They are **marked synthetic** everywhere (file name, page, README, `MANIFEST.json`'s `syntheticSutras`, the
catalogue's subtitle): they prove a Sutra renders, nothing about your data. Each Sutra's `tests/<sutra>/expect.yaml` is `noErrors: true`, plus
`nonEmpty: [details]` for a specific Sutra.

### 8.5 Samples to a pack: the designer

Real documents reach a pack through the Pack designer (8.1): it reads JSON Lines only, and the schema rules above apply to `pack make --schema`.

### 8.6 The command line

| Option | Meaning |
|---|---|
| `--schema FILE\|DIR ...` | the schemas; a folder takes its `*.schema.json` / `*.schema.yaml`, else every `.json` / `.yaml` in it. A `.jsonl` file or folder after it is data |
| `INPUT ...` | JSON Lines files or folders |
| `--kind K` | rename the kind of **one** schema (several: use `x-drishti-kind`) |
| `--key`, `--date`, `--match` | `FIELD` for every kind or `kind=FIELD,kind2=FIELD2` (`--match` as `kind=a,b;kind2=c`); `--match none` makes one Sutra per kind |
| `--mnemonic` | `kind=MN,kind2=M2` |
| `--count N` / `--samples N` | samples per Sutra (`sutra design` / `pack make`), default 5 |
| `--strip N` | figures in the strip, default 6 |
| `--store delta\|files`, `--connector NAME`, `--code`, `--description`, `--title`, `--version`, `--out`, `--force` | as in `pack make` |
| `--yes` | never ask which field is the key |

One schema's Sutras, printed (stdout is the Sutras, separated by `---`; with `--out DIR` they are written under `DIR/<kind>/`, their samples under
`DIR/tests/<sutra>/`, and `sutra lint` runs on the result):

```text
$ python3 tools/drishti.py sutra design --schema docs/guides/examples/schemas/instrument.schema.json --yes
instrument: key instrumentId (named <kind>Id, required); date (none); match type; 3 Sutra(s); synthetic samples
  warning: no real documents for instrument: their previews and tests use synthetic samples generated from the schema, marked synthetic
  warning: instrument: 4 field(s) have no description (About-this-page text will say TODO): instrumentId, type, maturity, ticker
drafting 3 Sutra(s) with one `sutra design --each` run ...
```

```yaml
rachana: 1.2
sutra: instrument-bond
version: 1
description: "Instrument documents where Type BOND. Generated from instrument.schema.json."
match: { kind: instrument, where: "$.type == 'BOND'", priority: 10 }
title: { pill: "Instrument · ${$.type}", id: "$.instrumentId" }
strip:
  - { label: "Coupon", bind: "$.coupon", fmt: "pct2", emphasis: true }
panels:
  - id: details
    kind: kv
    title: "Details"
    key: "F2"
    columns:
      - { label: "Name", bind: "$.name" }
      - { label: "Type", bind: "$.type" }
      - { label: "Coupon", bind: "$.coupon", fmt: "pct2" }
      - { label: "Maturity", bind: "$.maturity", fmt: "date" }
  - id: built
    kind: provenance
    title: "How this view was built"
  - id: coupon
    kind: metric
    title: "Coupon"
    area: right
    value: "$.coupon"
    fmt: "pct4"
  ...
```

Its strip holds the bond's own figure (`coupon`, `pct2` because the schema says so); the equity branch has `dividendYield` and `ticker` and no `coupon`.
A whole pack, schemas and real documents:

```text
$ python3 tools/drishti.py pack make --schema docs/guides/examples/schemas docs/guides/examples/schemas/data \
      --name desk-pack --store files --yes
book: key bookId (named <kind>Id, required); date businessDate; match (none); 1 Sutra(s); synthetic samples
counterparty: key id (named id, required, unique in all 5 sample documents); date (none); match (none); 1 Sutra(s); links parentId->counterparty; real samples: 5
instrument: key instrumentId (named <kind>Id, required); date (none); match type; 3 Sutra(s); synthetic samples
trade: key tradeId (named <kind>Id, required, unique in all 30 sample documents); date tradeDate; match productType; 3 Sutra(s); links counterpartyId->counterparty, bookId->book; real samples: 30
  warning: no real documents for book, instrument: their previews and tests use synthetic samples generated from the schema, marked synthetic
  warning: book: 3 field(s) have no description (About-this-page text will say TODO): businessDate, createdBy, createdAt
  warning: counterparty: 3 field(s) have no description (About-this-page text will say TODO): headOffice.city, parentId, email
  warning: instrument: 4 field(s) have no description (About-this-page text will say TODO): instrumentId, type, maturity, ticker
  warning: trade: 2 field(s) have no description (About-this-page text will say TODO): executedAt, terms.index
  warning: trade: fields in the samples that the schema does not describe: extra
drafting 8 Sutra(s) with one `sutra design --each` run ...
  trade 2026-03-01: 10 rows -> data/build/desk-pack-1.0.0/data/files/desk-pack/2026-03-01/trade.jsonl
  trade 2026-03-02: 10 rows -> data/build/desk-pack-1.0.0/data/files/desk-pack/2026-03-02/trade.jsonl
  trade 2026-03-03: 10 rows -> data/build/desk-pack-1.0.0/data/files/desk-pack/2026-03-03/trade.jsonl
kind                business date        rows
trade               2026-03-01             10
trade               2026-03-02             10
trade               2026-03-03             10
total rows: 30

== pack check
== desk-pack: sutra lint: exit 0
== desk-pack: sutra test: exit 0

== pack bundle
bundled desk-pack 1.0.0: 66 files
  data/build/desk-pack-1.0.0/bundle/desk-pack-1.0.0.tar.gz
  sha256 6c9a2b925676f946740e95b870056731199217acb2dbf73e4a2297a89559d643

== pack verify
verify data/build/desk-pack-1.0.0/bundle/desk-pack-1.0.0.tar.gz: desk-pack 1.0.0
  checksums ok
  schema    ok
  server    ok
  sutra     ok
verified

pack make: data/build/desk-pack-1.0.0
  8 Sutra(s) for 4 kind(s) (4 tested on synthetic samples only); pack check passed, pack verify passed
next: read data/build/desk-pack-1.0.0/README.txt; to start a server on this folder alone, the lines of its step 3; on a running one, copy data/build/desk-pack-1.0.0/pack/<name> into its packs folder and the server checks it and loads it by itself (no restart)
```

The trade's three Sutras are its three `productType` values (`trade-irs`, `trade-fxs`, `trade-fut`); the instrument's are `instrument-bond`,
`instrument-equity` (the `oneOf` variants) and `instrument-default`. The example schemas are camel case; the same run on UPPER_SNAKE schemas finds the
same keys, dates, matches and links. The `extra` field of `trades.jsonl` is reported, shown in the Sutra and given a `TODO` glossary entry. Exit codes:
0, 1 (made but a check failed), 2 (usage: no key, a missing file, the folder exists without `--force`).

### 8.7 The pack that comes out

The folder `pack make` writes ([CLI_REFERENCE.md](CLI_REFERENCE.md#quickest-path-pack-make)) holds `README.txt`, `pack/<name>/`, `data/` (only when real,
dated documents were given), `bundle/`, `config/` and `MANIFEST.json` (per kind the key and why, the date, the match
fields, the number of Sutras and the links; `controls`, `syntheticSutras`, the warnings, the bundle's checksum and `checks`). In the pack:

```text
pack/desk-pack/
├── pack.yaml                 kinds, mnemonics, columns, graph.fields (the links); connectors, routes and ingest when real dated data was given
├── sutras/<kind>/<sutra>.v1.sutra.yaml
├── tests/<sutra>/            sample-N.json / sample-example-N.json / sample-synthetic-N.json and expect.yaml
├── samples/                  documents per kind and catalog.jsonl, so the pack opens before any data source
├── config/about.yaml         About this page: a sentence per kind, a glossary entry per shown field
└── README.md                 what was generated, which Sutras are synthetic, next steps
```

`config/about.yaml` (the start; real output), the words from the schema's descriptions and `TODO` where there were none:

```yaml
about: 1
kinds:
  book:
    title: Book
    about: '${$.bookId}: A book: the unit the records are grouped in.'
    glossary:
      bookId:
        term: Book ID
        means: Book code.
      dv01:
        term: DV01
        means: Rate sensitivity per basis point.
      businessDate:
        term: Business date
        means: 'TODO: what this field means.'
```

The designer's limits (`builder.pack_designer_*`) are in [CONFIGURATION.md](../admin/CONFIGURATION.md); a request over a limit is refused with `413 DRS-5005`.

### 8.8 Troubleshooting

| You see | Meaning |
|---|---|
| *Another pack on the server already defines the kind* | rename the kind on its card, or name the pack as the one that defines it (a new version) |
| *no key could be chosen* | no field looks like an id: mark one with `x-drishti-role: key`, `--key`, or the card |
| a card in amber, *ambiguous key* | several fields look like ids; choose |
| *no date field ... no dated store* | none named like a business date; choose one on the card to get a dated store |
| *no real documents ... synthetic* | no data was given for that kind; the Sutra is tested on documents made from the schema |
| *fields in the samples that the schema does not describe* | the schema is behind the data; they appear in the Sutra with a `TODO` entry |
| *$ref points at a schema that is not in this batch* | add that file to the batch |
| a Sutra *refused by the server* | the Sutra tab shows the located problems; usually a field name that is not a valid path |
| *501 packbundle.py is not available* | the console cannot find `tools/` (`builder.tools_dir`); the page still plans and previews |
| *429 DRS-5005* | too many preview jobs running: cancel one |
| *N types → N + 1 Sutras* on the card | some rows have no type; the extra one is the catch-all, for the rows the card counts |
| a field shown as *TODO* everywhere | blank in every row read: it is hidden; a field blank in some rows is shown where it has a value |
| Load data: *types with no Sutra* | rows whose type the pack was not built with; they are stored and open with the catch-all if there is one: make the pack again from a file that has them |
| *DRS-1001 no source holds deals-counterparty/...* right after a load | the pages per value are rebuilt by the load; check the load result's steps say the pack's `-pages` connector was refreshed |

### 8.9 A source for an existing kind

The designer's second mode. The kinds offered, and their contracts, come from the packs this server process's settings read, so an application's modules beside the framework offer theirs. A file from a source system that is not yet in Drishti is, most of the time, not a new kind: it is another
source of a kind that exists (`economy`, say). After the files are read (step 1), the page asks what they are: **A new kind** (steps 2 to 6 above) or
**A source for an existing kind**, with the kinds whose fields overlap the file's fields suggested first. For a source the steps are
Data, **Map**, **Layout**, Finalize and Deploy.

- **Map.** Name the system in upper case (`MYSYS`). The server reads every record again and proposes, for each field of the kind, the native
  field that fits, with a confidence and the evidence (the names, the types, the values; a value map such as `N` to `NO` where the kind
  has an enum). The grid shows the kind's fields in rows: change a native field in its cell, remove one, or give a constant (`= value`), then
  **Propose again**. The native fields no kind field takes are listed under the grid: the module shows them on the kind's page.
- **Layout.** *Its own table*: one table for each system, always; *a shared
  table + where* only reads a table a site already lands several systems in (`where: SOURCE_SYSTEM = '<SYS>'`); optionally a Kafka
  listener, off until the site sets its servers.
- **Finalize.** The pack `<system>` is written, checked and bundled: `pack.yaml` (the connectors, `mappings:`, `dataload:`), the map (`mappings/`) and the inbox rule
  (`dataload.yaml`: `<system>-*.jsonl*`, the date from the name). **Install** is
  step 6: the download.

The native fields no kind field takes stay in the stored row, as the system sent them: Raw JSON shows them, and a Sutra added to the source pack can show them
(a source pack has no page section of its own).
A source connector with a `where`, `map` or `set` serves its rows shaped to every reader, engines included: a vector column (P&L vectors)
is then read row by row by a module's engine rather than as a view of the stored table (a module's vector loaders read vectors only as
views: give them a connector without a shape), and a switched-off system's connector serves nothing.

The same on the command line: `drishti.py pack new --source-for <kind> --system MYSYS <file>` prints
the map, `--map-edits` fixes it, `--deploy` copies the pack to the site's packs folder.

## 9. A deep JSON, from one file to a deployed pack

A source system's export is often **one large JSON array** with no schema: each element a record, its parts inside it, each part's sub-parts inside that,
names in `UPPER_SNAKE`, blanks written as `""`, and no field that says which day the file describes. Several record types may share the file and one column
tells them apart. This section takes such a file to a deployed pack with its data, every step in the browser, with the command line and the YAML beside it. The
example file is `orders.json`: each element an order (`ORDER_ID`, `ORDER_TYPE`, `CUSTOMER`, `REGION`, `QUANTITY`), with `LINES[]` inside it, each line's `SHIPMENTS[]`
inside that, and `EVENTS[]` beside the lines.

Never put a real export's values in a pack, a test, a sample or a screenshot: **Anonymise samples** (below) exists for that.

### 9.1 Read the file (Create → New pack, step 1)

Drop `orders.json` on the **Data** step. It is uploaded to the server and **every row is read there**, the columns that could tell record types apart are counted over the whole file, and the fields' presence, the types and the size of every array at every depth are profiled; a few real documents of each combination are kept to draw its screen.

**Anonymise samples** is on by default for data files: before anything leaves the browser's sample, names and ids are replaced the same way
everywhere (`CUST-0007`), digits by other digits of the same length, amounts scaled; dates and short vocabularies are kept, so the
design is the same. Turn it off only for data you may share.

### 9.2 The card (step 2)

Without choosing anything the card shows:

- **Split into Sutras by a type column** (`ORDER_TYPE`, with each type's count): one Sutra for each type, the rare type there with its true count. A catch-all
  appears only when some rows have no type.
- **Key field**: the field named like the id of the record and unique in all documents.
- **Business date**: *Snapshot: the day the file is loaded* when no field is the day of the file (dates that differ from record to record are not). Choose one if every document carries its own day.
- **Pages for each value**: fields that several records share (`CUSTOMER`, `REGION`, an index found inside the lines) are offered; each ticked one becomes a kind of its
  own, built by the server from the records (a derived kind), linked both ways.
- **Fields**: `UPPER_SNAKE` read as words; a field blank in every row is hidden; a field filled in a few rows shows its *Filled* share.

The same plan from the command line, where every choice has a flag:

```bash
python3 tools/drishti.py pack make orders.json --name book --kind economy --store files --yes
# --match COL          another type column
# --key ORDER_ID       --date FIELD (instead of a snapshot)       --as-of 2026-10-16 (the day a snapshot is stored under)
# --related none       no pages per value; --related CUSTOMER,REGION for these only
# --no-anonymise       keep the samples as they are
```

### 9.3 Pack, preview, deploy (steps 3 to 5)

Name the pack `book` and press Next. The preview drafts the Sutras and the page kinds against the server and checks each one.

Step 5 downloads the pack or deploys it. What comes out, in `pack.yaml` (shortened):

```yaml
pack: book
kinds: [orders, orders-customer, orders-region]
routes: {orders: book-store, orders-customer: book-pages, orders-region: book-pages}
ingest:
  orders: {key: ORDER_ID, snapshot: true}      # no business-date field: stored under the day it is loaded
connectors:
  book-store:                                  # the File connector the data goes into
    plugin: file
    kinds: [orders]
    settings:
      root: ${DRISHTI_FILES_ROOT:${drishti.data.dir}/files}
      domain: book
  book-pages:                                  # the pages per value, built from the orders
    plugin: derived
    kinds: [orders-customer, orders-region]
    settings:
      orders-customer:
        from: orders
        group-by: $.CUSTOMER
        fields: {count: count, totalQuantity: sum $.QUANTITY, regions: distinct $.REGION}
graph:
  fields:
    CUSTOMER: {kind: orders-customer, label: Customer}
    REGION: {kind: orders-region, label: Region}
```

The pack also carries one Sutra for each type and each page kind, anonymised samples and tests; the BI model of 9.7 goes to the site's tables folder (`drishti.tables.root`, `config/tables/<domain>/`).

### 9.4 Load the data (Admin → Packs → book → Load data)

Choose the same `orders.json` and press **Load the file**. It is streamed from the browser to the server (up to `drishti.loads.upload-max-mb`), written
into `book-store` under the business date (a snapshot: today's, or the day you choose; a day loaded again is replaced), and **every row is checked**
against the pack's Sutras: *types with no Sutra* and *fields no Sutra shows* are listed with their counts. Then the load is announced like any other
([DATA_GUIDE.md](DATA_GUIDE.md#1-telling-drishti-new-data-has-landed)): caches are dropped (the pages per value are rebuilt), the day is verified, alerts
and subscriptions run. The same from a script, or offline:

```bash
# over REST, with a token that has packs:admin (a JSON array or JSON Lines)
curl -sS -X POST "http://HOST:18480/api/v1/admin/packs/book/data?kind=orders&date=2026-10-16" \
     -H "Authorization: Bearer $DRISHTI_TOKEN" -H "Content-Type: application/json" --data-binary @orders.json
# offline, into the File connector's folder (JSON Lines)
python3 tools/drishti.py data ingest --from orders.jsonl --pack data/build/book-1.0.0/pack/book --store files --root /path/to/files --as-of 2026-10-16
```

### 9.5 A document

Type the pack's mnemonic and an id (`ORD 100004 <GO>`, or a customer's name, and pick the order). The page shows the **strip**, the fields the order fills, the
parts side by side with their own terms, a tab for each part drilling down level by level, the events, and a timeline of the dates of every part
(`flatten($.LINES[*].SHIPMENTS)`). A type with no parts has no panel for them.

### 9.6 Drill down: line → shipment → checkpoints

In a tab for each line, choose a shipment's link: the breadcrumb reads *Orders 100004 › Line 2 › Shipment 5000119 › Checkpoints*, the shipment's values sit above as a ticket, and its
checkpoints fill the table. Keyboard: ↑ ↓ to a row, Enter or → to open,
**Esc**, Backspace or ← to go up; the browser's Back goes up too, and the address keeps the level and the tab. The Sutra behind it (shortened):

```yaml
  - id: lines-shipments
    kind: tabs
    title: Shipments by line
    each: "$.LINES"
    tabTitle: "'Line ' + @.LINE_ID"
    panels:
      - id: lines-shipments-rows
        kind: table
        title: Shipments
        rows: "@.SHIPMENTS"
        crumb: "'Shipment ' + @.SHIPMENT_ID"
        root: "'Orders ' + $.ORDER_ID + ' › ' + 'Line ' + @.LINE_ID"
        empty: "No shipments"
        columns:
          - { label: "Dispatch date", bind: "@.DISPATCH_DATE", fmt: "date" }
          - { label: "Quantity", bind: "@.QUANTITY", fmt: "amount2", total: true }
          - { label: "Checkpoints", bind: "size(@.CHECKPOINTS)", fmt: "amount0" }
        levels:
          - rows: "@.CHECKPOINTS"
            title: "Checkpoints"
            crumb: "'Checkpoint ' + @.CHECKPOINT_ID"
            columns:
              - { label: "Time", bind: "@.AT", fmt: "date" }
              - { label: "Place", bind: "@.PLACE" }
```

Any array whose elements hold arrays is drawn this way, to any depth. `levels`, `crumb`, `root` and `empty` are in
[RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#levels-drill-down-level-by-level).

### 9.7 A page per value, the phone, and BI

The customer link opens the page of the derived kind: how many orders, the total quantity, how many regions, and every order (filter, sort, page). On a phone
the same order stacks: the strip in two columns, panels one under another, the function keys along the bottom, nothing wider than the screen.

For analysis the pack ships a **BI model** with a table of the table layer for every level, each row carrying the keys above it, so a shipment can be
counted by its order's customer ([README.md](rupaka/README.md)):

```yaml
# config/tables/book/book-orders.model.yaml, in the site's tables folder (shortened)
rachana: 3
model: book-orders
tables:
  orders: {table: book.orders_orders, role: dimension}
  lines: {table: book.orders_lines, role: fact}                  # grain: $.LINES[*]
  shipments: {table: book.orders_shipments, role: fact}          # grain: $.LINES[*].SHIPMENTS[*], with ^.LINE_ID
relationships:
  - {from: lines.id, to: orders.id}
  - {from: shipments.id, to: orders.id}
measures:
  Line quantity: {expr: sum(lines.QUANTITY), format: amount0}
  Shipments: {expr: count(shipments)}
```

```bash
python3 tools/drishti.py bi mq --model book-orders@1 --select orders.ORDER_TYPE --measures "Line quantity,Shipments" --server http://HOST:18480 --token-file my-token.txt
```

The generated screen is generic: anything computed from the document (a valuation, a netted schedule) needs an engine or a hand-written Sutra on top of the generated one.

## 10. A pack from JSON Lines: `pack new`

`drishti.py pack new` turns existing data (one JSON document per line, or the loader envelope `{"kind","id","doc"}`) into a **content module**
without writing a generator: the pack (kinds, contracts, one Sutra per value combination of the fields you name, samples, tests, a form, an About
skeleton, a README), the data binding and a checked `.dmod`. Input is one or more `.jsonl`, `.jsonl.gz`, `.ndjson` or `.json` array files and folders
of them (`-r` for subfolders); the kind is the file's name unless `--kind` is given. It uses the `sutra design --each` command of the server's exec jar
(build the server first; `--jar`/`--java` to choose). Every option is in [CLI_REFERENCE.md](CLI_REFERENCE.md#pack-new-a-content-module-from-json-lines);
shipping a finished pack as a versioned, checksummed bundle (`pack bundle`, `verify`, `deploy`, `rollback`) is in
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#8-deploy-promote-and-roll-back-by-copying).

Worked example: the help-desk samples of [section 2](#2-the-worked-example-a-help-desk-pack), copied into a folder `jsonl/` (`ticket.jsonl`, `client.jsonl`):

```bash
python3 tools/drishti.py pack new jsonl/ --name my_pack --title "My pack" \
    --key ticket=TICKET_ID,client=CLIENT_ID --match ticket=STATUS \
    --samples 3 --fallback --no-binding
```

The command prints the documents and kinds it read, one line for each Sutra it drafts (the kind, the group of values it matches, the documents and
samples, the Sutra's name), runs `sutra lint` and `sutra test`, packs the module and checks it. `--dry-run` prints the plan and writes nothing.
`ticket` and `client` are free only on a server without the help-desk pack. What it writes:

```text
modules/my_pack/
  module.yaml               the module: kinds, pack, pages, data needs, docs
  packs/my_pack/
    pack.yaml               code and mnemonics (initials; --mnemonic kind=ABC to choose), columns, form, ingest
    contracts/              one contract per kind: every field seen, its types and presence
    sutras/ticket/          one Sutra per value of STATUS and ticket-default (.v1.sutra.yaml)
    sutras/client/          client-default.v1.sutra.yaml
    tests/<sutra>/          the samples of each Sutra and expect.yaml
    samples/                catalog.jsonl, ticket.jsonl, client.jsonl (--catalog-samples, 25 a kind by default)
    config/about.yaml       TODO glossary entries for every field the Sutras show
    generated/              the base `pack regenerate` merges your edits against (keep it with the pack)
    README.md
  data/needs.yaml           the kinds the site must bind
  console/plugin.yaml       one page per function
  docs/                     README, help.yaml, guide, tutorial
dist/my_pack-1.0.0.dmod     the checked package (--deploy drops it into the server's modules folder)
```

Without `--no-binding` it also binds each kind in the site's `config/bindings.yaml` to a file connector
(`config/connectors/<name>-files.yaml`), or to the one `--connector` names.

**What each generated Sutra shows**, from the data's shape (the server's auto-designer; the same rules draft Build's auto-design):

| The data | The screen |
|---|---|
| the id, a link to a party | the title: `id: $.TICKET_ID`, `with: link($.CLIENT, 'client')` (a party first: client, issuer, owner); F7/F8 open the links |
| key figures | the strip, in the order of `drishti.builder.key-figures` (name patterns for a currency, a side, an amount, a value, a quantity, dates, a status); a figure not at the top comes from the first record of a list (`first($.LEGS).NOTIONAL`); `strip-max` 8 |
| top-level fields | **Details**: every field with a value in the samples (up to `details-max`), grouped by `detail-groups` (identity, product, parties), then links, dates and amounts; links open their entity, a list of plain values (`["CFTC", "EMIR"]`) reads as one line |
| a nested object | its own section of labelled values (`SLA_TERMS` -> *SLA terms*) |
| a list of records holding lists (at most `tabs-max`) | tabs, side by side for up to three: *Terms* (with the record's nested objects, `INDEX.NAME` -> *Index name*), per inner list a chart (amounts by date as a ladder, a notional or balance as a step line: *Notional profile*) and a table (*Cash flows and resets*, opening to the inner list, first column *Flow / reset*), and a chart of the innermost dated values (*Resets (rate)*, shown only when there are any); plus the inner list across all records (*Cash flows, every leg*) |
| a list of dated amounts with a label | a table (dates first, amounts signed with a total), a ladder of the amounts by date (by month past 24 dates) on the right, a timeline (`EVENT_TYPE` as the label) |

Labels come from the field names in the house style (`DUE_DATE` -> *Due date*, with the packs' acronyms);
formats from names and values: dates, amounts, signed amounts, rates as percentages (`pct4`), prices and rates above 1 to four places
(`price4`). A field blank (`""`) in some records and a number or a date in others, or a decimal written as text (`"2332.9131"`), is typed
by its values; a field blank in every sample is left out. The generated screens are scored against hand-built Sutras (panel kinds, sub-tables of the arrays, charts of the dated
amounts, key strip, title, keys), with `sutra lint` and `sutra test` passing; what a screen cannot match is what its data
does not carry (a figure that is always null, a list that is always empty).

- **`--name` is the module's id and the pack's name**: lower-case letters, digits and `_`, no hyphen. `--out` chooses the module folder (default
  `modules/<name>`); `--force` replaces one that exists.
- **Kinds must be free.** A kind a shipped module owns (`economy`, `counterparty`, …) cannot be owned twice; the plan lists such kinds and the run
  stops unless you give `--kind-prefix` (or `--allow-shared-kinds` for a server without that module).
- **`--key`, `--date`, `--match`** are dotted paths, one value for every kind or per kind (`--match ticket=STATUS,PRIORITY;client=TIER`).
  A match value is quoted by type in the generated `where` (`$.STATUS == 'Open'`, `$.SIZE == 3`, `$.LIVE == true`); a document lacking a match
  field forms a `$.F == null` group (`--skip-missing` leaves it out). `--min-docs`, `--priority` (default 10), `--fallback` (adds `<kind>-default`,
  priority 1), `--name-prefix` and `--samples N` (deterministic; with `--date` spread across dates, newest first). What is not given is inferred and printed with the reason.
- **`--date`** names the business-date field: it is kept out of the match and recorded in the `ingest:` block.
- **Where the data is read from.** The file connector reads the input folder itself when it is laid out `<domain>/<date>/<kind>.jsonl`;
  otherwise the files store, which `--load` fills (`<files root>/<name>/<date>/<kind>.jsonl`, `--files-root DIR`).
- **New days later:** `drishti.py data ingest --from new/ticket.jsonl --pack modules/my_pack/packs/my_pack --store files --root <files root>` adds
  the documents (`--mode append`, the default for Delta and files; `overwrite-dates` replaces only the dates in the input, the only mode of
  `--store iceberg`; `--dry-run` prints counts per kind and date); a running server picks the new data up at its next refresh, or at once with
  the data-load signal. `--lake` writes a Delta lake instead. For large exports, `drishti.py lake build` streams the input with flat memory
  ([CLI_REFERENCE.md](CLI_REFERENCE.md)).
- **New data, new shapes:** `drishti.py pack regenerate` drafts Sutras, About text and tests from the new data and three-way merges them into the pack
  against `generated/`, keeping your edits. Pack the module again with `drishti.py module pack`.
- **Version rule.** `version:` is **X.Y.Z** (optionally `-pre-release` and `+build`, such as `2.0.0-rc.1`); `pack bundle`, `pack make --version`,
  Create → New pack and the server's deploy check refuse anything else. For your own JSON Lines files the New pack page's default source is the **File
  connector** (set its `root`).

### 10.1 After `pack make`: the folder, verify, preview, deploy, history and rollback

[Tutorial 19, Step 7](../tutorials/19-build-a-pack-and-a-screen.md#step-7--the-same-from-the-command-line-pack-make) runs `pack make` on the desk quotes; this is what it leaves and what to do with it.

This is the folder it made:

```text
$ find build/desk-quotes -maxdepth 3
build/desk-quotes
build/desk-quotes/bundle
build/desk-quotes/bundle/desk-quotes-1.2.0.manifest.json
build/desk-quotes/bundle/desk-quotes-1.2.0.tar.gz
build/desk-quotes/bundle/desk-quotes-1.2.0.tar.gz.sha256
build/desk-quotes/config
build/desk-quotes/config/drishti-site.yaml
build/desk-quotes/data
build/desk-quotes/data/delta
build/desk-quotes/data/delta/desk-quotes
build/desk-quotes/MANIFEST.json
build/desk-quotes/pack
build/desk-quotes/pack/desk-quotes
build/desk-quotes/pack/desk-quotes/config
build/desk-quotes/pack/desk-quotes/generated
build/desk-quotes/pack/desk-quotes/pack.yaml
build/desk-quotes/pack/desk-quotes/README.md
build/desk-quotes/pack/desk-quotes/samples
build/desk-quotes/pack/desk-quotes/sutras
build/desk-quotes/pack/desk-quotes/tests
build/desk-quotes/README.txt
```

The pack it made, `build/desk-quotes/pack/desk-quotes/pack.yaml`, names the kind, its mnemonic and the columns a search shows, and routes the kind to its own Delta store:

```yaml
pack: desk-quotes
version: 1.2.0
code: DQ
kinds:
- desk-quote
mnemonics:
  DQ:
    kind: desk-quote
    label: Desk quote
columns:
  desk-quote: [INSTRUMENT, CURRENCY, BID, ASK, MID, VENUE, AS_OF]
connectors:
- desk-quotes-store
routes:
  desk-quote: desk-quotes-store
```

On this server that store reads `<data>/delta/desk-quotes`, which is empty until you copy `build/desk-quotes/data/delta/desk-quotes` there (Admin → Health then lists
`desk-quotes-store` as `DOWN: cannot reach ...`); the quotes keep being served by the `desk-quotes` connector of tutorial 15, which serves the same kind.

Verify the bundle, as a colleague would before deploying it:

```text
$ python3 tools/drishti.py pack verify build/desk-quotes/bundle/desk-quotes-1.2.0.tar.gz
verify build/desk-quotes/bundle/desk-quotes-1.2.0.tar.gz: desk-quotes 1.2.0
  checksums ok
  schema    ok
  server    ok
  sutra     ok
verified
```

Ask the server what a deploy would do, without doing it (`--preview` discards the upload):

```text
$ python3 tools/drishti.py server packs deploy build/desk-quotes/bundle/desk-quotes-1.2.0.tar.gz --preview
archive desk-quotes-1.2.0.tar.gz (4559 bytes, sha256 2ef97e13fb4c877c...)
  ok    archive         4559 bytes, sha256 2ef97e13fb4c877c...
  ok    checksum        matches the sha256 you gave
  warn  signature       not signed; sign it with a publisher key listed in drishti.packs.registry.trusted-keys to prove where it came from
  ok    unpack          20 files, 16 KB; no path leaves the pack folder, no links
  ok    pack.yaml       desk-quotes 1.2.0
  ok    manifest        19 files listed; every checksum matches; nothing unlisted
  ok    server version  needs >=2.2.0, this is 2.6.7
  ok    sutra lint      2 Sutra file(s) passed
  ok    sutra test      2 Sutra file(s) passed
  ok    dependencies    extends no other pack

Preview: desk-quotes 1.0.0 (loaded) -> 1.2.0 (newer)
  CHANGE (1)
    version                    desk-quotes   1.0.0 -> 1.2.0
  summary: 1 change

preview only: nothing was deployed
```

You should see the checks again and a **Preview** that says `desk-quotes 1.0.0 (loaded) -> 1.2.0 (newer)` with the changes counted. (This output was captured with a 1.0.0 that
was itself made by `pack make`, so only the version differs; after the page's 1.0.0 the preview also lists `sutra added desk-quote-reuters` under SELECTION and the changed
Sutra and glossary under CHANGE.) Then deploy it for real, look at the history, roll back and look again:

```text
$ python3 tools/drishti.py server packs deploy build/desk-quotes/bundle/desk-quotes-1.2.0.tar.gz
archive desk-quotes-1.2.0.tar.gz (4559 bytes, sha256 2ef97e13fb4c877c...)
  ok    archive         4559 bytes, sha256 2ef97e13fb4c877c...
  ok    checksum        matches the sha256 you gave
  warn  signature       not signed; sign it with a publisher key listed in drishti.packs.registry.trusted-keys to prove where it came from
  ok    unpack          20 files, 16 KB; no path leaves the pack folder, no links
  ok    pack.yaml       desk-quotes 1.2.0
  ok    manifest        19 files listed; every checksum matches; nothing unlisted
  ok    server version  needs >=2.2.0, this is 2.6.7
  ok    sutra lint      2 Sutra file(s) passed
  ok    sutra test      2 Sutra file(s) passed
  ok    dependencies    extends no other pack

Preview: desk-quotes 1.0.0 (loaded) -> 1.2.0 (newer)
  CHANGE (1)
    version                    desk-quotes   1.0.0 -> 1.2.0
  summary: 1 change

deployed desk-quotes 1.2.0 (replacing 1.0.0): Applied now; no restart.
```

```text
$ python3 tools/drishti.py server packs history --pack desk-quotes --limit 6
  when (UTC)           action    pack         version  replaced  by
  -------------------  --------  -----------  -------  --------  -----------------
  2026-10-17 21:42:46  deploy    desk-quotes  1.2.0    1.0.0     drishti-dev-admin
  2026-10-17 21:41:43  rollback  desk-quotes  1.0.0    1.1.0     drishti-dev-admin
  2026-10-17 21:41:43  deploy    desk-quotes  1.1.0    1.0.0     drishti-dev-admin
  2026-10-17 21:41:01  deploy    desk-quotes  1.0.0              drishti-dev-admin
  kept for rollback, desk-quotes: 1.0.0, 1.1.0
```

```text
$ python3 tools/drishti.py server packs rollback desk-quotes --version 1.0.0
rolled desk-quotes back to 1.0.0 (replacing 1.2.0): Applied now; no restart.
```

```text
$ python3 tools/drishti.py server packs history --pack desk-quotes --limit 3
  when (UTC)           action    pack         version  replaced  by
  -------------------  --------  -----------  -------  --------  -----------------
  2026-10-17 21:42:47  rollback  desk-quotes  1.0.0    1.2.0     drishti-dev-admin
  2026-10-17 21:42:46  deploy    desk-quotes  1.2.0    1.0.0     drishti-dev-admin
  2026-10-17 21:41:43  rollback  desk-quotes  1.0.0    1.1.0     drishti-dev-admin
  kept for rollback, desk-quotes: 1.2.0, 1.1.0
```

You should see the rollback recorded and the pack back at `1.0.0`. A **breaking** change (a kind or mnemonic removed or renamed) makes `deploy` stop with exit 1 until you add `--accept-breaking`.

## 11. What a Sutra is, and when one applies

A **Sutra** is one YAML file, `<name>.v<N>.sutra.yaml`, that holds one layout: which panels to draw, in which order, bound to which parts of a JSON
document. Its first key is always `rachana: 1.2`, the Rachana language level it is written in. It says nothing about pixels or code. One Sutra
lays out a whole *family* of entities: every economy, or every economy of one income group. Sections 11 to 27 teach Sutras by doing, against the demo
lakes; every key, option, format, tone, function and problem code is in [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md), and twelve small working Sutras
with their own documents, together using every panel kind, are in [examples](examples/README.md) (in the workbench, Create → New screen → Examples opens
each as your own copy).

**What you need:** the quick-start stack of [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#2-install-and-run-on-one-machine) (the demo lakes built with `drishti.py lake demo`, the server on
`http://localhost:18480` with the shipped packs, the console on `http://localhost:17480`); for the command-line checks, `curl`, `python3` and a personal
API token with the scope `design:write` (**My account → API tokens**):

```bash
export DRISHTI=http://localhost:18480/api/v1
AUTH="Authorization: Bearer $DRISHTI_TOKEN"
```

When you open an entity (`ECON ECON-ABW <GO>`, or `/v/economy/ECON-ABW`), Drishti:

1. fetches its document (here from the `macro-store` Delta connector of the `world-economy` pack);
2. looks for a Sutra whose `match.kind` is the entity's kind and whose `where` condition holds, highest `priority` first;
3. if it finds one, lays out the view by it and lets **inference** fill only what it leaves out; if none, lays out the whole view by inference
   ([RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#inference-the-screens-drishti-draws-with-no-sutra)).

The bottom panel of every view, *How this view was built*, tells you which case applied. So does the API:

```bash
curl -s -H "$AUTH" $DRISHTI/views/economy/ECON-ABW | python3 -c "import json,sys; print(json.load(sys.stdin)['provenance']['layout'])"
```

You should see `Sutra economy v1 + inference`. You write a Sutra when inference is not good enough: when the identifier, the headline figures, the
formats or the choice of chart should be what a person who knows the domain would choose.

### 11.1 Anatomy at a glance

```yaml
rachana: 1.2                           # the language version, always first
sutra: economy                       # name: lower-case kebab
version: 1
description: "An economy: output, growth, prices, jobs and debt."
match: { kind: economy, where: "$.INCOME_GROUP == 'ECG-HIC'", priority: 10 }
title: { pill: "Economics · Economy", id: $.ECONOMY_ID, with: $.NAME }
strip: [ ... up to eight header figures ... ]
controls: [ ... up to twelve choices the reader makes ... ]
panels: [ ... the panels, in reading order (or { use: <block> } for shared ones) ... ]
keys: { F7: "link($.REGION_GROUP, 'country-group')", F8: impact, F9: raw }
```

| Part | What it does |
|---|---|
| `rachana` | The Rachana language level, `1.2` to `1.7` (`1.2` for everything in this guide). Without it, or with one this server does not read, the file is refused (`DRS-2009`); a retired level (`1.0`, `1.1`) is refused too, naming Rachana 0.12's `rachana upgrade`, which moves it to 1.2 |
| `sutra`, `version` | The identity, `name@version`, unique. Keep old versions: saved views and history reproduce with the version they used |
| `description`, `notes` | Plain text for people (not Markdown): one paragraph, and longer notes for the next author and the reviewer. Never change the view |
| `match` | Which documents this Sutra lays out: a `kind`, an optional `where` over the document, and a `priority` ([section 15](#15-matching-several-sutras)) |
| `title` | The title line: a `pill`, the identifier (`id`), and `with` (usually the name, or a link) |
| `strip` | The header figures, at most eight. `emphasis: true` highlights the one the desk watches |
| `controls` | Dropdowns, date ranges, sliders the reader sets; panels read them as `ctl.<id>` ([section 22.4](#224-controls-let-the-reader-choose)) |
| `panels` | The body. Each has an `id`, a `kind` and the options of that kind; `area: right` puts one in the side column; `{ use: <name>@1 }` inserts a shared block |
| `keys` | Function keys: `F2`-`F12` go to panels (a panel's own `key:`), links (`link(...)`), `impact` (F8) or `raw` (F9) |

A Sutra lives in a Sutra folder of a pack (`modules/<module>/packs/<pack>/sutras/`, any sub-folders) or of the site (`./sutras`, setting
`drishti.rachana.dirs`). Problems report the file's own line and column. Every key and its default: [the reference](RACHANA_REFERENCE.md#top-level).

## 12. Your first Sutra: an economy

### 12.1 Look at the data

Always start from the document itself: open `ECON ECON-ABW <GO>` and press **F9** (*Raw JSON*), or
`curl -s -H "$AUTH" $DRISHTI/entities/economy/ECON-ABW/raw | python3 -m json.tool`. Under `data` (shortened):

```json
{
  "ECONOMY_ID": "ECON-ABW",
  "NAME": "Aruba",
  "ISO3": "ABW",
  "REGION_NAME": "Latin America & Caribbean",
  "INCOME_NAME": "High income",
  "CAPITAL": "Oranjestad",
  "YEAR": "2024",
  "GDP_USD_BN": 4.16759,
  "GDP_PER_CAPITA": 38590.6,
  "GROWTH": 6.81078,
  "INFLATION": 4.25746,
  "DEBT_TO_GDP": 64.8,
  "GROWTH_PATH": [ { "YEAR": "2015", "GROWTH": 3.61148 }, { "YEAR": "2016", "GROWTH": 1.23434 }, … ],
  "GDP_PATH": [ { "YEAR": "2015", "GDP": 2.96291 }, … ],
  "SECTORS": [ { "SECTOR": "Services", "SHARE": 76.2798 }, { "SECTOR": "Industry", "SHARE": 10.8379 }, … ],
  "REGION_GROUP": "ECG-LCN",
  "INCOME_GROUP": "ECG-HIC",
  "FISCAL": "FISC-ABW",
  "OUTLOOK": "FCST-ABW-WEO"
}
```

Read it the way a Sutra will: `$` is this whole document, `$.NAME` is `Aruba`, `$.SECTORS[0].SECTOR` is `Services`, `$.GROWTH_PATH` is a
list of objects, and `$.GROWTH_PATH[0].YEAR` is `2015`. A path names fields exactly (`$.gdp_usd_bn` is empty).

### 12.2 The smallest Sutra that works, and its preview

```yaml
rachana: 1.2
sutra: economy-mine
version: 1
match: { kind: economy, priority: 20 }
panels:
  - id: identity
    kind: kv
    title: Identity
    columns:
      - { label: Name, bind: $.NAME }
      - { label: Capital, bind: $.CAPITAL }
```

`sutra:` is lower-case letters, digits and hyphens, starting with a letter; `version:` a plain integer; `priority: 20` puts it ahead of the `world-economy` pack's
`economy` Sutra (priority 10); `kind: kv` is a label/value grid, and each column's `bind` says where its value comes from.

**In the UI.** Open **Create → New screen**, bring `ECON-ABW` as a stored entity (kind `economy`; [Start: bring data](RACHANA_REFERENCE.md#31-start-bring-data))
and choose *an empty Sutra*. In the **YAML** tab replace the text with the YAML above and press **Ctrl+Enter**. The **Design** tab shows a view titled
`ECON-ABW` with one panel, *Identity*: `Name Aruba`, `Capital Oranjestad`. A preview always uses the text in the editor,
whatever its `match` says, and writes no file.

**From the command line.** The preview is one call, `POST /api/v1/studio/preview` with the YAML, a kind and an id (`design:write` scope):

```bash
python3 -c "import json,sys; print(json.dumps({'yaml': open(sys.argv[1]).read(), 'kind': 'economy', 'id': 'ECON-ABW'}))" \
    economy-mine.v1.sutra.yaml > preview.json
curl -s -H "$AUTH" -H 'Content-Type: application/json' --data @preview.json $DRISHTI/studio/preview \
  | python3 -c "import json,sys; v=json.load(sys.stdin); [print(p['id'], [(f['label'], f.get('text')) for f in p['data'].get('fields', [])]) for p in v['panels']]"
```

You should see `identity [('Name', 'Aruba'), ('Capital', 'Oranjestad')]`.

![The YAML tab with a refused edit: the Problems tab names the code, the line and the reason](img/sutras/s01-yaml-problems.jpg)

If the text has a problem, the **Problems** tab lists each one with its code, line and reason (`DRS-2021 line 7: unknown panel kind 'ladderr'`); click one
to jump to the line, and the design keeps its last good Sutra. The preview call answers `422` with the same list
([section 27](#27-common-mistakes-and-their-messages)).

### 12.3 A title, a description, a strip

```yaml
title: { pill: "Economy · ${$.REGION_NAME}", id: $.ECONOMY_ID, with: $.NAME }
description: Economies for the analysts.
notes: |
  Where an economy stands: output, growth, prices and debt, and its sectors.
  Priority 20 puts it ahead of the world-economy pack's own economy Sutra (priority 10).
strip:
  - { label: Real growth, bind: $.GROWTH, fmt: pc2, tone: sign, emphasis: true }
  - { label: Inflation, bind: $.INFLATION, fmt: pc2 }
  - { label: Debt / GDP, bind: $.DEBT_TO_GDP, fmt: pc1 }
  - { label: GDP (USD bn), bind: $.GDP_USD_BN, fmt: amount0 }
  - { label: GDP per capita, bind: $.GDP_PER_CAPITA, fmt: compact }
  - { label: Sectors, bind: "size($.SECTORS) + ' sectors, ' + fmt(sum($.SECTORS, 'SHARE'), 'amount0') + ' % of GDP'" }
```

- The title line is `[pill] ID with <something>`. `pill` is a **template**: `${…}` is replaced by the value of an expression. You should see
  `[Economy · Latin America & Caribbean] ECON-ABW with Aruba`. Without a `title:` the identifier is `$.id`, else the entity's own id.
- `description` is one paragraph; the workbench, the catalogue and the *About this page* drawer show it as written. Text that has to change with the
  entity belongs in the pack's `config/about.yaml` ([section 7.2](#72-about-text-and-glossary)). `notes` is longer text for the next author and for
  reviewers, a YAML block (`notes: |`). A panel can have its own `description`. None of these change the view; `notes:` followed by a list is
  `DRS-2012 'notes' is plain text`.
- The strip: you should see `Real growth 6.81%` (highlighted, in the positive colour), `Inflation 4.26%`, `Debt / GDP 64.8%`, `GDP (USD bn) 4`, `GDP per capita 38.6k`
  and `Sectors` with the count and the total. `fmt: pc2` gave two decimals and a percent sign; `fmt: compact` reads `38.6k`; `tone: sign` coloured it; `size`,
  `sum`, `fmt` and `+` make the last figure (an expression in double
  quotes for YAML, text inside it in single quotes). The formats a pack knows are in [formats](RACHANA_REFERENCE.md#formats). Use `emphasis: true` once.

### 12.4 Key/value panels, written and inferred

```yaml
  - id: identity
    kind: kv
    title: Identity and classification
    key: F2
    columns:
      - { label: ISO code, bind: $.ISO3 }
      - { label: Income group, bind: $.INCOME_NAME }
      - { label: Region, bind: "link($.REGION_GROUP, 'country-group')" }
      - { label: Debt / GDP, bind: $.DEBT_TO_GDP, fmt: pc1 }
  - id: external
    kind: kv
    title: External position
    area: right
    rows: $.PROVENANCE
```

You should see *Identity and classification* with `ISO code ABW`, `Income group High income`, `Region ECG-LCN` (a link: `link(id, kind)` makes any
value navigable) and `Debt / GDP 64.8%`; and on the right *External position* listing the fields of `PROVENANCE`. The second panel lists no columns: `rows: $.PROVENANCE` points it at an object, and inference fills one
field per scalar, labelled from the field names in words. That picks up new fields when the source adds them, but shows raw values with no format: list
columns when you want to choose labels, order and formats.

`key: F2` binds F2 to the panel; `area: right` puts it in the side column. `span: 6` (of a 12-column grid) makes a panel half as wide and `height: 8`
gives it a fixed height; users may also arrange a view for themselves in layout mode (`Alt+L`), which never changes the Sutra
([keys every panel takes](RACHANA_REFERENCE.md#keys-every-panel-takes)).

### 12.5 A table with links and totals, and a chart

```yaml
  - id: sectors
    kind: table
    title: "Sectors (${size($.SECTORS)})"
    key: F3
    rows: $.SECTORS
    columns:
      - { label: Sector, bind: "@.SECTOR" }
      - { label: Share of GDP, bind: "@.SHARE", fmt: pc1, total: true }
  - id: by-sector
    kind: hbar
    title: Output by sector
    key: F4
    area: right
    rows: $.SECTORS
    label: SECTOR
    value: SHARE
    fmt: pc1
```

Inside a table, `@` is the current row. You should see `Sectors (n)`, one row for each sector, `Services` first with `76.3%`, and a `Total` row. `link: true` on a column
makes its values links when the packs declare their ids' kind; a column bound to a plain path whose last field ends in `_ID` or `_REF` is
linked without it. A table can also offer its rows as an interactive pivot: `pivot: true` (or `pivot: { fields, rows, values }`) gives the panel a
**Table | Pivot** switch ([the pivot option](RACHANA_REFERENCE.md#pivot-pivot-on-a-table-or-ladder)).

For an `hbar` (and a `line` or `area`), `label` and `value` are **field names** of each row, written exactly as the document writes them: not
expressions (no `@.`), and `sector` would not find `SECTOR`. You should see one bar per sector, `Services` the longest. The key bar shows
`F4 Output by`: a panel key is labelled with the first two words of the title, cut at ` (` or ` · `, so write titles whose first words make sense alone.

### 12.6 Linked entities, provenance and keys: the whole Sutra

```yaml
rachana: 1.2
sutra: economy-mine
version: 1
description: Economies for the analysts.
match: { kind: economy, priority: 20 }
title: { pill: "Economy · ${$.REGION_NAME}", id: $.ECONOMY_ID, with: $.NAME }
strip:
  - { label: Real growth, bind: $.GROWTH, fmt: pc2, tone: sign, emphasis: true }
  - { label: Inflation, bind: $.INFLATION, fmt: pc2 }
  - { label: Debt / GDP, bind: $.DEBT_TO_GDP, fmt: pc1 }
  - { label: GDP (USD bn), bind: $.GDP_USD_BN, fmt: amount0 }
panels:
  - id: identity
    kind: kv
    title: Identity and classification
    key: F2
    columns:
      - { label: ISO code, bind: $.ISO3 }
      - { label: Income group, bind: $.INCOME_NAME }
      - { label: Region, bind: "link($.REGION_GROUP, 'country-group')" }
  - id: sectors
    kind: table
    title: "Sectors (${size($.SECTORS)})"
    key: F3
    rows: $.SECTORS
    columns:
      - { label: Sector, bind: "@.SECTOR" }
      - { label: Share of GDP, bind: "@.SHARE", fmt: pc1, total: true }
  - { id: built, kind: provenance, title: How this view was built }
  - { id: by-sector, kind: hbar, title: Output by sector, key: F4, area: right, rows: $.SECTORS, label: SECTOR, value: SHARE, fmt: pc1 }
  - { id: refs, kind: links, title: Linked entities, code: REFS, area: right }
keys: { F7: "link($.REGION_GROUP, 'country-group')", F8: impact, F9: raw }
notes: |
  Where an economy stands: output, growth, prices and debt, and its sectors.
  Priority 20 puts it ahead of the world-economy pack's own economy Sutra (priority 10).
```

`links` lists every entity the document refers to, found from the packs' reference fields: the region group, the income group, the fiscal position and the IMF
outlook. `provenance` says how the view was built (`Layout Sutra economy-mine v1 + inference`, a
fingerprint of the document's shape, the source). `keys` adds function keys that are not panels; panel keys and these share F1-F12, and F1 is the
console's help. You should see the key bar `F2 Identity and`, `F3 Sectors`, `F4 Output by`, `F7 Country group`, `F8 Impact`, `F9 Raw JSON`.
Preview it against another economy (`ECON-USA`): the same layout serves every economy.

## 13. Rachana-EL step by step

Every `bind`, `rows`, `where` and `highlight` is a Rachana-EL expression. The step-by-step build-up (paths, `@` and `#index`, filters and projection, functions, formats and tones, conditions) is [Rachana, Writing Sutras, 13. Rachana-EL, step by step](https://github.com/drishti-platform/drishti-rachana/blob/v1.11.0/docs/WRITING_SUTRAS.md#13-rachana-el-step-by-step), on a small order document. In Drishti the document to try it on is the economy `ECON-ABW`: look at it with `curl -s -H "$AUTH" $DRISHTI/entities/economy/ECON-ABW/raw | python3 -m json.tool` (its shape is in [section 6.1](#61-the-shape-of-the-document)). Every function is in [FUNCTIONS.md](FUNCTIONS.md) and the [reference](RACHANA_REFERENCE.md#functions).

## 14. A fuller economy view, built step by step

Now a bigger layout, on the economy of section 12. Open the workbench on it (Create → New screen, the stored entity `economy` `ECON-ABW`, an empty Sutra)
and grow the Sutra one block at a time in the YAML tab, previewing each. The title, strip and tables are those of [section 12](#12-your-first-sutra-an-economy).

### 14.1 Charts: the economy's own data

```yaml
panels:
  - id: growth
    kind: line
    title: Real GDP growth, % a year
    key: F2
    rows: $.GROWTH_PATH
    x: YEAR
    y: GROWTH
  - id: gdp
    kind: area
    title: GDP, USD bn
    key: F3
    area: right
    rows: $.GDP_PATH
    x: YEAR
    y: GDP
```

You should see a line of ten yearly growth figures and, on the right, the GDP path. `x` and `y` are field names of each row, written as the document writes them.
A chart may also read another entity's data: [section 20](#20-reading-other-entities-source).

### 14.2 Panels for one group: `when:`

Some entities of a kind read differently. Keep **one** Sutra for the kind and show a group's own panels with `when:`, an expression over the document;
when it is not true the panel is left out, with no empty box:

```yaml
  - id: high-income
    kind: kv
    title: "High-income economy"
    when: "$.INCOME_GROUP == 'ECG-HIC'"
    columns:
      - { label: "GDP per capita", bind: "$.GDP_PER_CAPITA", fmt: compact }
  - id: other-income
    kind: kv
    title: "Other income groups"
    when: "$.INCOME_GROUP != 'ECG-HIC'"
    columns:
      - { label: "Income group", bind: "$.INCOME_NAME" }
```

`ECON-ABW` has the panel `high-income` and no `other-income`; an economy of another income group the other way round. The coverage matrix
([section 17](#17-how-packs-ship-sutras-folders-blocks-fragments-coverage)) lists which `when` panels each combination shows.

### 14.3 Placing panels: `layout:` and phones

Without `layout:` panels flow (main column, `area: right` column, `span` and `height`); to place them yourself draw the screen as named areas, or group panels in folding sections, and give each heavy panel a phone tier: see [Rachana, Writing Sutras, 9. Layout](https://github.com/drishti-platform/drishti-rachana/blob/v1.11.0/docs/WRITING_SUTRAS.md) and [section 32](#32-designing-for-phones).

Put the blocks of 14.1 and 14.2 under one `panels:` and you have a complete view. The [reference's annotated example](RACHANA_REFERENCE.md#a-complete-example-annotated)
is a layout with every line commented, and `modules/external_data/packs/world-economy/sutras/economics/economy.v1.sutra.yaml` is the one the server uses,
built from fragments of the UI kit.

## 15. Matching several Sutras

Many Sutras can apply to one kind. The engine takes the latest version of each Sutra of the kind, tries them by `priority` (highest first, equal
priorities in name order), and uses the first whose `where` holds. There is no automatic "most specific wins": give the special case a higher priority.

```yaml
# economy-small.v1.sutra.yaml: small high-income economies get a short layout
match: { kind: economy, where: "$.INCOME_GROUP == 'ECG-HIC' && $.POPULATION_M < 1", priority: 30 }

# economy-high.v1.sutra.yaml: every other high-income economy
match: { kind: economy, where: "$.INCOME_GROUP == 'ECG-HIC'", priority: 20 }

# economy-fallback.v1.sutra.yaml: any economy at all
match: { kind: economy, priority: 0 }
```

| Document | `economy-small` (30) | `economy-high` (20) | `economy-fallback` (0) | Chosen |
|---|---|---|---|---|
| `ECG-HIC`, 25 million people | `where` false | `where` true | not reached | `economy-high` |
| `ECG-HIC`, 0.1 million people | `where` true | not reached | not reached | `economy-small` |
| `ECG-LCN`, 40 million people | false | false | no `where`: true | `economy-fallback` (or, without it, the pack's `economy` at priority 10) |
| an `economy` with no `INCOME_GROUP` | false (a missing field compares false, never an error) | false | true | `economy-fallback` |

Always name every field that tells the cases apart: a Sutra that says only `$.POPULATION_M < 1` would take documents of other income groups too. Good
conditions are cheap and read stable fields; they run for every view and on every live tick. Give
every kind a catch-all with a low priority, so a document of an unexpected shape still gets a layout you chose. The full rule:
[Matching](RACHANA_REFERENCE.md#matching-choosing-a-sutra-for-a-document).

**Checking which Sutra applies.** *How this view was built* names the winner; **Admin → Packs → \<pack\> → Sutra coverage** lists every combination of
the data with the Sutra that lays it out; and the Sutras of a kind with their conditions:

```bash
curl -s -H "$AUTH" $DRISHTI/sutras | python3 -c "
import json, sys
for s in json.load(sys.stdin):
    if s['kind'] == 'economy': print(s['priority'], s['name'], s['where'])"
```

![The workbench Summary tab: what the Sutra applies to, its priority, the strip and each panel](img/sutras/s03-match-summary.jpg)

In the workbench the **Summary** tab states what the Sutra *applies to* before you save it. A preview ignores `match`, so to see a Sutra win against its
siblings, publish it and open entities in the terminal, or read `GET /api/v1/sutras`.

**Versions.** To change a published Sutra, publish the next version (`economy-high.v2.sutra.yaml` with `version: 2`) and keep version 1 on disk. Matching
uses only the **latest** version of each name; the older one stays readable (`GET /api/v1/sutras/economy-high/1/source`), so you can compare or roll back by
removing version 2. Two files may not define the same `name@version` (`DRS-2028`).

## 16. Saving a Sutra: the workbench and governance

Designing is open to everyone; **saving to the registry** is the author right with studio saving on (`drishti.rachana.studio-save`, env
`DRISHTI_STUDIO_SAVE`), and with governance on a save is a **proposal**. Check what this server lets you do: `curl -s -H "$AUTH"
$DRISHTI/studio/settings` answers `{"save": true, "approve": true, "review": true, "author": true}` for the seeded administrator.

1. In the workbench, type a note for the reviewer (*What changed?*) and press **Submit for review** (or **Ctrl+S**). The Sutra is checked as it stands;
   with problems nothing is submitted. Otherwise the status line says `Submitted counterparty-mine v1 for review as <id>`
   ([Saving and proposing](RACHANA_REFERENCE.md#322-saving-and-proposing)).
2. An approver opens **Views → Approvals** (`/approvals`), sees the proposal with a diff against the live version, and approves or rejects it (a
   rejection needs a reason). Panel blocks that only changed place are listed as moves, with the remaining edits as a line diff.
3. With security on and `drishti.governance.four-eyes` on (the default), the author cannot approve their own proposal (`DRS-2007`). If someone changed
   the live Sutra after you proposed, approval is refused (`DRS-2006`): propose again from the live version (the workbench's *base moved* flow).
4. On approval the file is written to `<first site Sutra directory>/<domain>/<name>.v<N>.sutra.yaml` (here
   `./sutras/studio/counterparty-mine.v1.sutra.yaml`, unless the Sutra says `domain:`) and goes live at once.

From the command line the same proposal is one call with the YAML as the body (`design:write`); an approver answers with
`POST /api/v1/approvals/sutra/{id}/approve` (`design:approve`):

```bash
curl -s -H "$AUTH" -H 'Content-Type: text/yaml' --data-binary @counterparty-mine.v1.sutra.yaml $DRISHTI/sutras
```

You should see `202` and `{"proposal": {"id": …, "name": "counterparty-mine", "version": 1, "status": "pending"}}`. With governance off the button reads
**Save** and publishes directly ([Governance](RACHANA_REFERENCE.md#governance)).

You can also skip the workbench: put the file in a Sutra directory (`drishti.rachana.dirs`, `./sutras` by default; env `DRISHTI_SUTRAS`). The server
notices within a quarter of a second; an invalid file is reported and, if it had a valid version before, that version stays live
(`curl -s -H "$AUTH" $DRISHTI/sutras/problems` prints `{}` when everything loaded). Only `*.sutra.yaml` and `*.block.yaml` files are read; any other
`.yaml` file in a Sutra directory, and a Markdown Sutra (`*.sutra.md`), is reported as `DRS-2004` with the fix: rename the YAML file, or convert the
Markdown one with `python3 tools/rachana/md_to_yaml.py sutras/ --delete` (its prose becomes `notes:`).

**Editing outside the workbench.** Any editor that reads JSON Schema can complete and check a Sutra as you type. The server publishes the schema of the
language, with this server's kinds and format names filled in (`GET /api/v1/rachana/schema`: title `Rachana Sutra, language 1`, required
`['rachana', 'sutra', 'version', 'match']`). With the YAML extension of VS Code, a first line

```text
# yaml-language-server: $schema=http://localhost:18480/api/v1/rachana/schema
```

gives completion of keys, panel kinds, options, formats and kinds (on a server with security on, save the schema to a file once and point the comment
at the file). The server's checks remain the final word: `sutra lint` before you commit, `GET /api/v1/sutras/problems` after the file is live.

## 17. How packs ship Sutras: folders, blocks, fragments, coverage

A pack's Sutras live in `sutras/` (or the folder its `sutras:` key names), in sub-folders of your choosing. **Folders are for people only**: the
directory is read recursively and Drishti infers nothing from a folder name ([Folders mean nothing](RACHANA_REFERENCE.md#folders-mean-nothing)). The
`world-economy` pack keeps:

```text
modules/external_data/packs/world-economy/sutras/
  economics/             economy, macro-indicator, economic-forecast, labour-market, fiscal-position, country-group, region-economy
  politics-and-society/  jurisdiction, party, office-holder, election, region, social-indicator
```

Each Sutra is a title, a strip and its panels, most of them fragments of the Drishti UI kit (below). The shipped `economy` Sutra, shortened:

```yaml
rachana: 1.3
sutra: economy
version: 1
description: "An economy: output, growth, prices, jobs, debt and external balance, and output by sector, from World Bank, IMF and CIA data."
match: { kind: economy, priority: 10 }
title: { pill: Economics · Economy, id: $.ECONOMY_ID }
strip:
  - { label: Economy, bind: $.NAME }
  - { label: GDP (USD bn), bind: $.GDP_USD_BN, fmt: amount0 }
  - { label: Real growth, bind: $.GROWTH, fmt: pc2, tone: sign, emphasis: true }
  - …
panels:
  - { use: series-line@1, with: { id: growthPath, title: "Real GDP growth, % a year", key: F2, rows: $.GROWTH_PATH, x: YEAR, y: GROWTH, fmt: pc2 } }
  - { use: ranked-bars@1, with: { id: sectors, title: "Output by sector, % of GDP", key: F3, area: right, rows: $.SECTORS, label: SECTOR, value: SHARE, fmt: pc1 } }
  - { use: source-footer@1 }
keys: { F7: "link($.REGION_GROUP, 'country-group')", F8: impact, F9: raw }
```

- **Shared blocks.** `{ use: <name>@1, with: { <param>: <value> } }` is replaced by the panels of `<name>.v1.block.yaml` in the pack, with every `%{param}` in it
  filled in (the block's default when `with:` omits it). A block is a file `<name>.v<N>.block.yaml` with `block:`,
  `version:`, `params:` (each with its default) and `panels:` ([Shared panel blocks](RACHANA_REFERENCE.md#shared-panel-blocks-use)). Change a block and
  every Sutra that uses it changes; write `<name>.v2.block.yaml` when some must not follow, and move them one at a time.
- **Sub types** are `when:` panels in the kind's one Sutra ([section 14.2](#142-panels-for-one-group-when)), never a Sutra of their own, so every
  document matches exactly one Sutra.
- **The coverage matrix.** **Admin → Packs → \<pack\> → Sutra coverage** (`GET /api/v1/packs/{name}/coverage?kind=<kind>`) lists every combination of the
  fields the Sutras match on in the data, with how many documents, an example id, the Sutra that lays it out and the `when` panels it shows, flagging *none*
  (laid out by inference) and *several* (two Sutras tie: raise one's priority):

  ```bash
  curl -s -H "$AUTH" $DRISHTI/packs/<pack>/coverage | python3 -c "
  import json, sys
  k = json.load(sys.stdin)['kinds'][0]
  print(k['kind'], k['combinations'], 'combinations, none', k['none'], 'several', k['several'])"
  ```

- **Generated Sutras.** A Sutra that begins `# Generated by tools/packgen/... Edit the generator, not this file.` is rewritten by its generator: change the
  generator's input and run it ([section 30](#30-generated-packs-and-the-readme-standard)).
- **Pack rules.** A pack's Sutras load when the pack is enabled, alongside the site's. A pack that `extends:` another may redefine a parent's Sutra with
  the same `name@version`. A site file with the same `name@version` as a pack's keeps the site's and reports the pack's as `DRS-2028`; to change a pack's
  layout for your site, prefer a new name with a higher priority, or a higher version.

### 17.1 Fragments and docstrings

A Sutra's panels need not be written out. The **fragment library** holds generic, parameterised panels named after what they show: the **Drishti UI
kit** (`config/ui-kit/fragments`, `drishti.ui-kit.dir`), which the server and `sutra lint|test` always load whatever packs are enabled, so every Sutra may
use them like a shared block:

```yaml
# modules/market_data/packs/market_data/sutras/market_data/ir-curve.v1.sutra.yaml
panels:
  - { use: curve-overview@1, with: { curve-code: CRV, curve-key: F2, table-key: F3 } }    # the zero-rate line, then the pillars
  - { use: series-line@1, with: { id: forwards, title: "1Y forward rates (%)", area: right, rows: $.FORWARDS, x: TENOR, y: RATE, fmt: price2 } }
  - { use: data-provenance@1 }
  - { use: linked-entities@1 }
```

The kit holds `series-line`, `curve-table`, `curve-overview` (a composite of the two), `field-list`, `ranked-bars`, `cashflow-ladder`, `event-timeline`,
`key-figure`, `linked-entities`, `data-provenance`, `explainer-note`, `measure-table`,
`region-map`, `source-footer` (data source, how the view was built, linked entities), `row-picker` (a table whose rows, clicked, fire an event: the
master of a master-detail screen) and others the listing below names). What each one shows, its parameters with their types and defaults, and examples are in its docstring:
`curl -s localhost:18480/api/v1/ui-kit | jq '.fragments[] | {ref, summary}'`. The kit also holds icons, images, logos and the brand
([The Drishti UI kit](RACHANA_REFERENCE.md#3a-the-drishti-ui-kit)).

**Your pack's own fragments are namespaced.** A fragment or block in your pack's `sutras/` is `<pack>/<name>@N` (`us-equities/company-card@1`) and also
answers to its plain name. Do not name one like a kit fragment: the kit's wins the plain name, and loading warns (`DRS-2048 warning: pack us-equities's
key-figure has the name of a Drishti UI kit fragment: the kit's wins; use us-equities/key-figure@1 for the pack's`). The pack fragments that ship: us-equities'
`annual-financials`, `company-card`, `filing-card` and `filing-list`; gleif's `entity-card` and `entity-list`; funds' `holder-list`; news-and-markets' `quote-ranges`, `price-bars`,
`headlines`, `headline-pipeline` and `snapshot-note`.

**Writing a fragment.** A file `<name>.v<N>.fragment.yaml` with `fragment: <name>`, `version`, `params:` (each with its default; an empty default `''`
leaves an optional key such as `code`, `key` or `area` out), `panels:` whose text reads `%{param}`, and a complete **`doc:`**:

```yaml
rachana: 1.2
fragment: ranked-bars
version: 1
description: "Horizontal bars, one a row, labelled and sized by a value: the largest contributors at a glance."
params: { id: bars, title: By contribution, rows: $.ROWS, label: LABEL, value: VALUE, fmt: signed0, code: '', key: '', area: '' }
doc:
  summary: "Horizontal bars, one a row, labelled and sized by a value: the largest contributors at a glance."
  description: >-
    One horizontal bar a row of a list, labelled by one field and sized by another. Bars keep the order of the list.
  params:
    id:    { type: id, default: bars, meaning: "The panel id, unique on the screen" }
    title: { type: text, default: By contribution, meaning: "The title over the bars" }
    rows:  { type: expression, default: $.ROWS, meaning: "The list of rows, one bar each" }
    label: { type: field, default: LABEL, meaning: "The field of a row naming its bar" }
    value: { type: field, default: VALUE, meaning: "The field of a row giving its bar length" }
    fmt:   { type: format, default: signed0, meaning: "The named format of the value" }
    code:  { type: key, default: '', meaning: "The panel's mnemonic code; none when empty" }
    key:   { type: key, default: '', meaning: "The function key that brings the panel forward; none when empty" }
    area:  { type: area, default: '', meaning: "main (the default when empty) or right" }
  emits: []
  expects: []
  examples:
    - { use: ranked-bars@1, with: { id: by-book, title: "P&L by book", rows: $.BY_BOOK, label: BOOK, value: PNL, key: F2 } }
  since: "2.7.0"
panels:
  - id: %{id}
    kind: hbar
    title: "%{title}"
    code: %{code}
    key: %{key}
    area: %{area}
    rows: %{rows}
    label: %{label}
    value: %{value}
    fmt: %{fmt}
```

The docstring is checked strictly (`DRS-2055`; a fragment without a complete one is not loaded, so its uses fail with `DRS-2048`): a one-line `summary`
(at most 120 characters), a `description`, every parameter under `doc.params` with `type` (`text`, `expression`, `field`, `format`, `key`, `area`, `id`,
`number`, `boolean`, `kind`, `columns`), `default` (the same as under `params:`) and `meaning`, and none it does not declare; `emits` and `expects`
(the events its panels fire, and that its panels read `@parent`); at least one example that uses this fragment with declared parameters (written with
the plain name, even for a pack's own); `since`.

- **A list as a parameter (`columns`).** Declare it with a list default (`columns: []`), document it as `type: columns`, and write `columns: %{columns}` in
  the panel; the Sutra passes the columns as a table panel writes them. A text parameter is filled in as written: quote it in the fragment
  (`title: "%{title}"`) when a value may start with `@`, a quote or a brace.

  ```yaml
    - use: helpdesk/ticket-table@1
      with:
        title: "Tickets (${size($.TICKETS[?oneOf(@.STATUS, ctl.status)])} of ${$.TICKET_COUNT})"
        code: TKT
        key: F2
        where: "oneOf(@.STATUS, ctl.status)"
        columns:
          - { label: Ticket, bind: "link(@.TICKET_ID, 'ticket')" }
          - { label: Hours, bind: "@.HOURS", fmt: amount0, total: true }
  ```

- **Composite fragments.** A fragment may use other fragments at a **pinned** version and pass parameters explicitly; it lists them under `doc.uses`. At
  most three fragments deep, no cycles (`DRS-2048`):

  ```yaml
  fragment: curve-overview
  params: { rows: $.POINTS, curve-title: Zero rates (%), ... }
  doc: { uses: [series-line@1, curve-table@1], ... }
  panels:
    - use: series-line@1
      with: { title: "%{curve-title}", rows: "%{rows}", ... }
    - use: curve-table@1
      with: { rows: "%{rows}", ... }
  ```

- **A Sutra's docstring.** A Sutra carries a `doc:` too (`summary`, `description`, `params` for its controls, `emits`, `expects`, `examples` as URLs or
  commands that open it, `since`). It is a warning, shown on request: `sutra lint <pack> --docs` prints an incomplete one and counts the Sutras without
  one (`warning DRS-2055 19 of 20 Sutras have no doc: block`); the run still passes. Write one whenever you touch a Sutra.
- **Generated Sutras use fragments.** The pack generators turn a panel into a kit fragment use only when the fragment draws it exactly (a plain line →
  `series-line@1`, plain bars → `ranked-bars@1`, a key/value list over an object → `field-list@1`, a curve's pillars → `curve-table@1`, provenance and
  links → `data-provenance@1` / `linked-entities@1`, the source and licence last → `source-footer@1`); anything else stays written in place. Lint a pack
  (`sutra lint modules/market_data/packs/market_data`) or the whole root (`sutra lint config/packs`): each pack folder loads its fragments under its own
  namespace either way, and a pack may use another pack's fragment by its qualified name when both are linted together.
- **Changing a fragment.** Never change what a released version draws: write `name.v2.fragment.yaml` and move Sutras one at a time; to prove a move
  changes nothing, compare the view models before and after for a full and a masked reader.

## 18. Labels and other things to know

**Labels: name what you must, the rest names itself.** Every strip item and column may have a `label`. Leave it out and the label is the field it reads,
in words (`@.PAYMENT_DATE` → **Payment date**). First match wins: `label:` in the Sutra; the pack taxonomy (`labels:` in the pack's
`config/semantics.yaml`); the global taxonomy (the core semantics, or the site's replacement file); the field name in words, with the packs' `acronyms:`
spelled right (`UEN` → **UEN**, `GDP_PER_CAPITA` → **GDP per capita**). So write a `label:` only where this
layout needs different words, and fix a label that is wrong everywhere in the taxonomy, not in thirty Sutras ([Labels](RACHANA_REFERENCE.md#labels)).
What a field *means* is the pack's `config/about.yaml` ([section 7.2](#72-about-text-and-glossary)).

- **A field missing from one document is not an error.** The cell is empty; a panel whose data is missing says *No data available* (or its `empty:`
  words). One Sutra can serve documents with optional parts.
- **Empty text is not nothing.** Extracts write a missing value as `""`; `nonblank(...)` treats it as missing, `coalesce(...)` does not.
- **A markdown panel shows plain text**: `**bold**` is not rendered inside a panel. Explanations for maintainers belong in `description` and `notes`.
- **Sizes are not fixed.** `highlight: "#index == size($.HISTORY) - 1"` lights the last row of any length; `#index == 19` lights row 20 only.
- **Options that are field names take no `@.`:** `x: TENOR`, `label: ID`, `value: GDP_USD_BN` on a `line`, `area` or `hbar`, written exactly as the
  document writes the field. Options that are expressions take full paths: `rows: $.POINTS`. The later chart kinds (`waterfall` to `pivot`) take a
  field name, a dotted path or an `@` expression.

## 19. The panel kinds

There are 22 panel kinds. Each has one catalogue entry in [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#panels-the-twenty-two-kinds-and-developing-a-new-one):
what it shows, when to use it, its key options, what it does when its data is empty, in error, masked or live, a complete YAML and a screenshot. Pick a
kind by what you need to show:

| You want to show | Kind | You want to show | Kind |
|---|---|---|---|
| fields as label/value pairs | [`kv`](RACHANA_REFERENCE.md#kv) | one number against a maximum | [`gauge`](RACHANA_REFERENCE.md#gauge) |
| one big figure with its change | [`metric`](RACHANA_REFERENCE.md#metric) | a grid over two axes | [`surface`](RACHANA_REFERENCE.md#surface) |
| rows, with totals and "N more" | [`table`](RACHANA_REFERENCE.md#table) | steps from a start to an end | [`waterfall`](RACHANA_REFERENCE.md#waterfall) |
| a dated schedule, the next row lit | [`ladder`](RACHANA_REFERENCE.md#ladder) | a distribution with marker lines | [`histogram`](RACHANA_REFERENCE.md#histogram) |
| one layout per element, as tabs or side by side | [`tabs`](RACHANA_REFERENCE.md#tabs) | two measures per row | [`scatter`](RACHANA_REFERENCE.md#scatter) |
| a curve over an axis | [`line`](RACHANA_REFERENCE.md#line) | daily bars with volume | [`candlestick`](RACHANA_REFERENCE.md#candlestick) |
| bands against a limit | [`area`](RACHANA_REFERENCE.md#area) | entities and their relations | [`graph`](RACHANA_REFERENCE.md#graph) |
| bars scaled to the largest, or a donut | [`hbar`](RACHANA_REFERENCE.md#hbar) | dated events in order | [`timeline`](RACHANA_REFERENCE.md#timeline) |
| the entities the document points to | [`links`](RACHANA_REFERENCE.md#links) | a total by one field across another | [`pivot`](RACHANA_REFERENCE.md#pivot) |
| states coloured by meaning | [`status`](RACHANA_REFERENCE.md#status) | a note with values in it | [`markdown`](RACHANA_REFERENCE.md#markdown) |
| how the view was built | [`provenance`](RACHANA_REFERENCE.md#provenance) | a country on the map, or its regions | [`map`](RACHANA_REFERENCE.md#map) |

The other chart kinds work like those of section 14: `waterfall`, `histogram`, `scatter`, `candlestick` (daily bars), `graph`, `pivot`, `metric` and `map`. To see
them working together, open an [example](examples/README.md) in the workbench, or the shipped Sutras: `world-economy`'s `economy` (a map, lines and bars) and
`country-group` (controls), `market_data`'s vol surfaces. A new panel kind of your own: [Developing a panel kind](RACHANA_REFERENCE.md#developing-a-panel-kind). The Rachana language names seven more kinds
(`grid`, `tree`, `chart`, `live`, `treemap`, `bullet`, `form`), which `sutra lint` accepts and lists in its *unknown panel kind* message; they are described in the
vendored [Rachana panel kinds](../products/rachana/v1.11.0/docs/PANEL_KINDS.md).

## 20. Reading other entities: `source:`

A document usually points at others: an economy at its region, a curve at its currency. `source:` lets a panel read
the **linked** entity's document instead of this one, so `$` inside that panel's options is the other entity:

```yaml
panels:
  # a table of the economies of the same region, read from the economy's region group
  - id: peers
    kind: table
    title: Economies of the same region
    source: "link($.REGION_GROUP, 'country-group')"
    rows: $.ROWS
    columns:
      - { label: Economy, bind: "@.ECONOMY" }
      - { label: GDP (USD bn), bind: "@.GDP_USD_BN", fmt: amount0 }
      - { label: Growth, bind: "@.GROWTH", fmt: pc2, tone: sign }

  # bars of the largest economies of its income group, again from a link
  - id: income
    kind: hbar
    title: "The largest economies of its income group"
    source: "link($.INCOME_GROUP, 'country-group')"
    rows: $.TOP_ECONOMIES
    label: ECONOMY
    value: GDP_USD_BN
```

Previewed on an economy, you should see its region's economies in the table and the ten largest of its income group as bars. The runnable version is the linked-sources example.

- `source` is an expression that gives a `link(id, kind)`. Then write `rows`, `each` and the other options as if the linked document were the page's own;
  `@` is still the row. The title line still reads this entity.
- The linked entity is read through the **same sources, business date and field masks** as the page. A kind the viewer may not open is not fetched: the
  panel says *no access to <kind>*. A missing link leaves the panel empty with a reason; a slow one lets the other panels draw first.
- A `line` with a `source` also refreshes live when the linked entity changes; other kinds refresh with the view. `links` and `provenance` do not take
  `source`. Entities of a pack that is not enabled cannot be read, so `sutra test` needs the same `DRISHTI_PACKS` as the server.

### 20.1 Fragments, events, children, refresh and forms

Pack screens are written with fragments that talk to each other through events
([Sutra Next](RACHANA_REFERENCE.md#sutra-next-fragments-events-children-sources-layout-and-forms)), shortened here:

```yaml
panels:
  - use: row-picker@1                      # a UI-kit fragment, name@version; a pack's own is pack/name@N
    with: { id: economies, title: Economies of the group, rows: $.ROWS, event: open, key: ECONOMY_ID, ref: ECONOMY_ID }
    refresh: 30                            # fetched again every 30 s (or { every: 30, user-can-pause: false })
    form: { key: economy_id, edit: beside, new: drawer, fields: [ ... ] }      # people may edit (section 28)
    children:                              # what a click on a row opens, under the row
      - place: expand-row
        source: { pack: world-economy, kind: economy, id: "@parent.open.id" }     # read the clicked economy: $src
        panels:
          - use: series-line@1
            with: { id: gdp, title: "GDP of ${@parent.open.id}", rows: $src.GDP_PATH, x: YEAR, y: GDP }
  - id: economy                            # another record, filled when a row is picked
    kind: kv
    area: right
    waits: Pick an economy to see its figures
    source: { pack: world-economy, kind: economy, id: "@economies.open.ref" }
    columns: [ { label: Name, bind: $src.NAME }, { label: Region, bind: $src.REGION_NAME } ]
  - { use: data-provenance@1 }
```

- **Events and sources.** A panel `emits` an event (`open` on a row click, with a payload); another panel reads it as `@economies.open.ref` and, through its
  own `source:` written as a mapping (`{ pack, kind, id | where | search }`, read as `$src`), any enabled pack's kind; until then it says its `waits:`
  text. A child reads its parent's event as `@parent.open.<field>` (places: under the row, beside, below, as tabs). Problems are `DRS-2057`; children
  nest at most three deep (`DRS-2056`) ([Events, sources and children](RACHANA_REFERENCE.md#events-sources-and-children-sutra-next),
  [Sources over several packs](RACHANA_REFERENCE.md#6-sources-over-several-packs)).
- **Refresh and freshness.** `refresh:` on a panel, a use or the whole Sutra; each panel says how fresh it is and the reader may pause or slow it
  ([Live panels](RACHANA_REFERENCE.md#9-live-panels-refresh-control-and-freshness)).
- **Forms.** `form:` lets people edit a table's records beside it, in its cells or in a New drawer ([section 28](#28-forms-letting-people-edit-records)).

You rarely need to write these by hand: the **Sutra designer** ([section 25](#25-the-build-workbench)) writes them from plain choices, and
[tutorial 19 (the Sutra designer)](../tutorials/19-build-a-pack-and-a-screen.md#on-a-live-page-the-sutra-designer) builds such a screen step by step.

## 21. Expandable row groups: pivot `by` lists and tree tables

Two opt-in features let rows hold rows: a **pivot** with a `by` list (nested groups with subtotals) and a **tree table** (`children`); `expand` sets how many levels open first. How to write them, with an example of each: [Rachana, Panel kinds, Row groups](https://github.com/drishti-platform/drishti-rachana/blob/v1.11.0/docs/PANEL_KINDS.md#row-groups-pivot-by-lists-and-tree-tables). In Drishti, when each level is a different thing use `levels`
([levels](RACHANA_REFERENCE.md#levels-drill-down-level-by-level)); runnable versions: [pivot-row-groups](examples/README.md#pivot-row-groups) and [tree-table](examples/README.md#tree-table). Do not confuse the **`pivot` panel kind** with the **`pivot:` option** that gives a table a user-driven Pivot.

## 22. Dates, live data, imperfect data and controls

### 22.1 Dates

Nothing to write. The top bar's business date applies to every read; a Sutra never mentions dates, and the same layout shows today's data or any past
business day's snapshot (the footer says which). Dates *in* the document are data: format them with `fmt: date` or `dmy`, compare them as ISO text
(`@.PAYMENT_DATE < today()`), count days with `days(from, to)`. `today()` is the business date the view is built for, so "still to come" answers for the
date the reader picked.

### 22.2 Live data

When the source streams, strip figures and table cells update in place; nothing to declare ([DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#1-live-updates)).
After a Sutra changes on disk every cached layout is dropped, so the next tick uses the new one. A source that does not stream can be fetched again:
`refresh: 30` (or `{ every: 30, user-can-pause: false }`) on a panel, a use or the Sutra; the reader may pause or slow it, never speed it past `every` or
the console's `views.refresh_min_seconds`.

### 22.3 Imperfect data

A missing field shows a dash; a panel with no data says *No data available* (or its `empty:` text); a value of the wrong type is shown as text; an
extract's empty text is nothing to `nonblank`. A Sutra never breaks a screen, which is also why a misspelt path is silent: preview against a thin
document and a rich one, and read the Tests tab's *empty* cells.

### 22.4 Controls: let the reader choose

A Sutra may declare up to 12 **controls** (`controls:` beside `panels:`): dropdowns, a multi-select, a date range, a slider, a top-N, a search box. Panels
read the values as `ctl.<id>`. Controls only choose: they never write data. The keys, the eleven kinds, the relative dates and the problem codes
(`DRS-2034` to `DRS-2039`) are in [Controls](RACHANA_REFERENCE.md#controls). A Sutra over the country groups of `world-economy` (kind `country-group`, command `ECG`), trimmed:

```yaml
controls:
  - { id: year, kind: dropdown, label: Year, options: "$.YEARS", placement: header, panel: economies }
  - { id: minGdp, kind: slider, label: GDP at least (USD bn), min: 0, max: "max($.ROWS[*].GDP_USD_BN)", step: 10, placement: header, panel: economies }
panels:
  - id: economies
    kind: table
    title: "Member economies (${size($.ROWS)})${ctl.year ? ' · ' + ctl.year : ''}"
    rows: $.ROWS
    where: "(ctl.year == '' || @.YEAR == ctl.year) && (ctl.minGdp == '' || @.GDP_USD_BN >= ctl.minGdp)"
  - id: gdp
    kind: hbar
    title: GDP by economy
    rows: $.TOP_ECONOMIES
    on-select: { by: economy, field: ECONOMY, filter: [economies] }
    label: ECONOMY
    value: GDP_USD_BN
```

Declaring controls, reading `ctl.<id>` in `where`, `limit`, `rows` and `title`, the value of each kind and `on-select` (a click on a bar or row sets a control): [Rachana, Writing Sutras, 10. Controls](https://github.com/drishti-platform/drishti-rachana/blob/v1.11.0/docs/WRITING_SUTRAS.md#10-controls-letting-the-reader-choose). A reference to a control the Sutra does not declare is `DRS-2036`; a default that does not fit the kind is `DRS-2039`.

**Try it.** Open `ECG ECG-WLD <GO>`: the table lists the member economies; choose a year and set the slider, and the title gains `· <year>` and the
rows narrow. From the command line, with the values in the address:

```bash
curl -s -H "$AUTH" "$DRISHTI/views/country-group/ECG-WLD?panels=economies&ctl.year=2024&ctl.minGdp=1000" \
  | python3 -c "import json,sys; p=json.load(sys.stdin)['panels'][0]; print(p['title'], len(p['data']['rows']))"
```

**View state.** The values live in the address (`?ctl.year=2024&ctl.minGdp=1000`, written once the reader has set one), so a link or the Share
button reproduces the screen; `remember: user` keeps the last choice in the browser. A sent share keeps the control values and the column filters
(`f.<panel>.<column>`), up to `drishti.collab.share.max-view-state` characters; the recipient opens the same view under their own rights. The search form of
a kind (`FORM world-economy <GO>`) is not a Sutra feature: it is the pack's `form:` section ([section 4.6](#46-form-the-search-form-of-a-kind)).

**When a Sutra is not enough.** A Sutra is a fixed layout everyone sees. For a one-off question about the screen in front of you, `Alt+C` opens Calc,
Python in the browser with the view's document and tables loaded ([CALC.md](rupaka/CALC.md)); for questions across many
entities, use BI ([NOTEBOOK_AND_PYTHON.md](rupaka/NOTEBOOK_AND_PYTHON.md)).

## 23. Sutra and inference together

A Sutra says what matters; inference fills in only what it leaves out:

- a `table` or `ladder` with `rows:` and no `columns:` gets columns from the data;
- a `kv` with `rows:` and no `columns:` gets the fields of the object ([section 12.4](#124-keyvalue-panels-written-and-inferred));
- the body of a `tabs` panel with no columns gets the fields of the first element;
- a label nobody wrote reads as the field's name in words ([section 18](#18-labels-and-other-things-to-know)).

Inference never adds to columns you wrote: list one column and the panel shows exactly what you listed. *How this view was built* says
`Sutra ticket v1 + inference` whenever inference helped, and an *inferred* tag on a panel says why; a document no Sutra matches is laid out entirely
by inference ([the rules and their scoring](RACHANA_REFERENCE.md#sutra-and-inference-together)). To start a Sutra from what inference made, use the
workbench's **auto-design** ([Auto-design](RACHANA_REFERENCE.md#37-auto-design-and-its-alternatives)) or `sutra design` and `sutra gen`
([CLI_REFERENCE.md](CLI_REFERENCE.md)).

## 24. Testing: `expect.yaml`, `sutra lint`, `sutra test` and `pack check`

Four layers, from the cheapest; the first three need no server.

| Layer | Command | What it proves |
|---|---|---|
| Sutra lint | `sutra lint modules/<module>/packs/<pack>` (or the whole `config/packs`) | every Sutra and block parses and its keys, expressions and panel options are valid (`DRS-…` codes with the line); help warnings |
| Sutra tests | `sutra test modules/<module>/packs/<pack>` | each Sutra renders against the samples in `tests/<sutra>/` with no panel in error, the panels `expect.yaml` names are filled, and the help coverage |
| Both, for CI | `drishti.py pack check modules/<module>/packs/<pack> [--strict] [--junit DIR]` | lint and test in one command, exit `0` / `1` / `2` |
| A scratch server | the [checklist](#295-verifying-a-pack) | links resolve, connectors are up, commands open, the guide renders |

`sutra lint` and `sutra test` are commands of the server's exec jar (`java -jar lib/drishti-server-*-exec.jar sutra …`); `pack check`
finds the jar itself (`--jar`, else `<home>/lib`). Both read the pack overlay of the checkout they run in (`<data>/packs/added.yaml`), so run them where it
names only packs that exist (or set `DRISHTI_DATA_DIR` to an empty folder). Every command and option (`--junit`, `--out` snapshots, the shape and design
commands) is in [CLI_REFERENCE.md, Testing Sutras](CLI_REFERENCE.md#testing-sutras-expectyaml-the-tests-convention-and-ci).

**`tests/` and `expect.yaml`:**

```text
modules/<module>/packs/<pack>/tests/<sutra>/        one folder per Sutra, named by the Sutra's name (the `sutra:` line)
    cases.jsonl                    the cases, one a line: {"case": "TKT-1001", "document": {...}} (the kind comes from the Sutra's match.kind)
    expect.yaml                    optional
```

```yaml
noErrors: true            # no panel in an error state on any sample (the default)
nonEmpty: [history]       # these panels must render with data on every sample
help: { coverage: 0.9, about: true }   # optional: the share of shown fields with a glossary entry, and that `about` renders
samples:                  # optional: more expectations for one sample
  TKT-1002.json: { nonEmpty: [history] }
```

Any other key in `expect.yaml` is a usage error (exit `2`), so a typo cannot silently pass. Without a `tests/<sutra>/` folder a Sutra is reported
`skip (no samples)`, which is not a failure. Choose samples that differ: a ticket with one history entry and one with many, a closed one, one with a
missing field. A shipped pack also keeps `tests/help-coverage.txt`, a ratchet the help coverage may not fall below. `pack check` runs the lint and the tests of a pack's Sutras (`--tail 2` keeps the last two lines of each step), for example
`python3 tools/drishti.py pack check modules/market_data/packs/market_data --tail 2`.

**In CI:**

```sh
drishti.py pack check config/packs/helpdesk --strict --junit build/reports          # lint + test, help warnings fail, JUnit XML
java -jar drishti-server-exec.jar sutra preview config/packs/helpdesk --out target/snapshots   # HTML snapshots to attach as build artifacts
```

Publish the JUnit files with your CI's report step. A Sutra whose panels read other entities with `source:` needs those entities' packs enabled for the
run (`DRISHTI_PACKS=…` in the job). The Build workbench writes the same layout when you export a fragment, so an exported fragment passes `sutra test`
unchanged.

**In this repository's build.** Every shipped pack is checked on every build: the loader's rules
(`PackLoaderTest`), every pack's Sutras parsing with unique `name@version` (`PackSutrasTest`), `sutra test` over every pack with a
`tests/` folder (`SutraCliTest`), every Sutra surviving missing fields, wrong types and flipped shapes (`ImperfectDataTest`), every shipped BI item reading only what the packs serve
(`ShippedExamplesPacksTest`), every documented example previewing (`ExamplePreviewTest`, `ConnectorExamplesTest`), the generators' `--check`, and the
copyright header (`LicenseHeaderTest`). Running them is in [DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md). A pack of your own outside this repository gets the
same guarantees from `pack check` in its CI and the checklist on a scratch server.

### 24.1 The same checks from the command line: `sutra lint` and `sutra preview`

The workbench's Problems tab (tutorial 19, Step 12) runs these checks; a CI job runs them from the command line. Put the Sutra and one document side by side and lint it (save the Sutra of [section 12.6](#126-linked-entities-provenance-and-keys-the-whole-sutra) as `economy-test/economy-mine.sutra.yaml` and the raw JSON of `ECON-ABW` as `economy-test/economy-mine.json`):

```bash
python3 tools/drishti.py sutra lint economy-test/economy-mine.sutra.yaml
```

```text
$ python3 tools/drishti.py sutra lint economy-test/economy-mine.sutra.yaml
ok      economy-test/economy-mine.sutra.yaml
economy-test/economy-mine.sutra.yaml:15 warning DRS-2047 field 'GDP_USD_BN' is shown but has no glossary entry (kinds.economy.glossary in config/about.yaml, or a vocabulary entry)
economy-test/economy-mine.sutra.yaml:15 warning DRS-2047 field 'DEBT_TO_GDP' is shown but has no glossary entry (kinds.economy.glossary in config/about.yaml, or a vocabulary entry)
...
[exit 0]
```

You should see `ok economy-test/economy-mine.sutra.yaml` and a list of warnings, one per field the screen shows, `DRS-2047 field 'GDP_USD_BN' is shown but has no glossary entry`: the screen works, but nothing yet says what its fields mean. (Lint is quiet by
default about help text: exit 0; `--strict` makes these warnings fail the run.)

```text
$ python3 tools/drishti.py sutra lint --strict economy-test/economy-mine.sutra.yaml
ok      economy-test/economy-mine.sutra.yaml
economy-test/economy-mine.sutra.yaml:15 warning DRS-2047 field 'GDP_USD_BN' is shown but has no glossary entry (kinds.economy.glossary in config/about.yaml, or a vocabulary entry)
economy-test/economy-mine.sutra.yaml:15 warning DRS-2047 field 'SECTORS.SECTOR' is shown but has no glossary entry (kinds.economy.glossary in config/about.yaml, or a vocabulary entry)
[exit 1]
```

`preview` renders every sample and reports panels in error:

```text
$ python3 tools/drishti.py sutra preview desk-test/desk-book.sutra.yaml
desk-book / desk-book.json: 1 panels, 0 in error
```

You should see `1 panels, 0 in error`.

## 25. The Build workbench

You can write every Sutra in this guide in a text editor. The **Build workbench** (**Create → New screen**) is the same language with the engine in the
loop: the screen you see is the real one, every edit is an operation the server applies to the Sutra text (your comments and key order are kept), and
the checks run as you type. Its full manual is [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#screen-designer-and-the-build-workbench); a guided build is
[tutorial 19, Part B](../tutorials/19-build-a-pack-and-a-screen.md#part-b--design-a-screen-in-the-workbench).

| You are doing | In the workbench | Section |
|---|---|---|
| starting from data, a schema, an example or an existing Sutra | **Create → New screen** | [§1](RACHANA_REFERENCE.md#31-start-bring-data) |
| changing a live page in plain words (move, hide, columns, what a click opens, refresh, let people edit), or a screen from one line | the **Sutra designer** (`ui.designer`): **Customize** on the page, **Describe**, **Outline**, **Grid** | [§31](RACHANA_REFERENCE.md#331-the-sutra-designer-customize-describe-outline-and-grid), [tutorial 19 (the Sutra designer)](../tutorials/19-build-a-pack-and-a-screen.md#on-a-live-page-the-sutra-designer) |
| writing the YAML by hand, with completion and a check as you type | the **YAML** tab (or **Split**, with the screen beside it) | [§9](RACHANA_REFERENCE.md#39-the-yaml-tab-the-split-view-and-the-summary) |
| seeing what is wrong, with the code and the line | the **Problems** tab | [§10](RACHANA_REFERENCE.md#310-problems) |
| checking every panel against every sample | the **Tests** tab: ok / empty / error / no access | [§11](RACHANA_REFERENCE.md#311-tests-as-you-type) |
| trying a layout on a document that is not a sample | **Preview with a file…** | [§12](RACHANA_REFERENCE.md#312-preview-with-a-file) |
| reading what the Sutra applies to, its strip and panels | the **Summary** tab | [§9](RACHANA_REFERENCE.md#39-the-yaml-tab-the-split-view-and-the-summary) |
| comparing with the live version, rebasing when it moved | **Versions** | [§21](RACHANA_REFERENCE.md#321-diff-and-versions) |
| going live | **Submit for review**, then an approver | [§22](RACHANA_REFERENCE.md#322-saving-and-proposing) |

![The Tests tab: every panel against every sample; an empty cell is a field the sample lacks](img/sutras/s04-tests-tab.jpg)

![The draft inference makes of a document, beside a short Sutra on the same document](img/sutras/s05-inference-vs-sutra.jpg)

![Preview with a file: the design drawn against a document that is not one of its samples](img/sutras/s02-preview.jpg)

(The pictures are taken on the all-panels showcase example, whose own document is a small camel-case bond.) Two things the workbench does not do for
you: a preview ignores `match`, so it never tells you whether this Sutra wins ([section 15](#15-matching-several-sutras)); and a green Tests tab means
your *samples* render, not that every real document will: keep a thin sample.

### 25.1 Pack fragments from the Build workbench

Design a Sutra in the workbench (from JSON samples, a JSON Schema, or an existing Sutra) and **ship** it as a pack fragment: *Ship → Export as a pack
fragment* downloads a zip you can put in `config/packs/` ([Pack fragments: export and import](RACHANA_REFERENCE.md#324-pack-fragments-export-and-import)).
An export of the help-desk ticket Sutra:

![The Ship menu of the workbench: export as a pack fragment, import a pack, read-only link](img/packs/06-workbench-export.jpg)

```text
ticket-view/pack.yaml
ticket-view/sutras/studio/ticket.v1.sutra.yaml
ticket-view/tests/ticket/cases.jsonl
ticket-view/tests/ticket/expect.yaml
ticket-view/samples/ticket.jsonl
ticket-view/samples/catalog.jsonl
ticket-view/README.md
```

A design with About text also writes `ticket-view/config/about.yaml` and an `about:` line in the `pack.yaml`. The generated `pack.yaml` is a **stub** (the
kind, a mnemonic suggestion, an id pattern from the id field of your samples), and `expect.yaml` records what `sutra test` found on your samples:

```yaml
pack: ticket-view
version: 0.1.0
code: TICK
title: "Ticket view"
kinds:
- ticket
sutras: sutras
mnemonics:
  TICK:
    kind: ticket
    label: "ticket"
graph:
  id-patterns:
  - pattern: "^TICK-"
    kind: ticket
```

```yaml
noErrors: true
nonEmpty:
- "history"
- "built"
- "refs"
```

From a fragment to a pack: **rename it** (the folder name, `pack:` and the title; set the real `version` and `code`); **fix the stub** (the mnemonic your
users type, `TKT` not `TICK`; an id pattern matching your real ids; add links, columns, roles and connectors as in [section 3](#3-build-it-step-by-step);
`kinds:` must be a kind no other pack owns); **keep the tests** and add a sample for each shape your data really has; **load it** from
*Admin → Packs → Load*, or list it in `DRISHTI_PACKS`.

The other way round: *New screen → Or import a pack* takes a zip or a folder (any pack) and turns each `*.sutra.yaml` into a design, with the pack's
`tests/` and `samples/` documents as its samples. Use it to revise a shipped pack's Sutra in the workbench, then bring the new version back as a fragment
(or propose it, for the live registry: *Ship → Propose* puts it through review). Stored-entity samples are references, not data, so they are not
exported; export from synthetic or uploaded samples.

## 26. Checklist

Before you propose a Sutra:

- `match.where` names the source system and the product type (or whatever makes the family), and `priority` is higher than any general Sutra for the
  kind; a low-priority catch-all exists.
- A product's sub types are `when:` panels in its one Sutra, and the coverage matrix shows *one* Sutra for every combination.
- Panels another product shares come from a block or fragment (`use:`), not a copy.
- The strip leads with what the reader checks first, and has at most eight figures.
- Every panel a user reaches often has a `key` (F2–F6); F7 opens the parent entity, F8 impact, F9 raw JSON.
- Money has `fmt: signed0` or `amount0`, and `tone: sign` where the sign matters; rates `pct4`, prices `price4`.
- Missing values from an extract are tested with `nonblank`, not `coalesce`.
- Labels are left to the taxonomy unless the Sutra needs different words.
- `source:` expressions give a `link(id, kind)`, and the packs of those kinds are enabled where the Sutra runs.
- `description` says what the layout is for; `notes` say why it is what it is.
- Heavy panels have a phone tier.
- It previews against a thin document and a rich one; the Tests tab has no *error* and every `nonEmpty` panel is *ok*.
- `tests/<sutra>/` has samples and an `expect.yaml`, and `sutra lint` and `sutra test` pass.
- Problems is empty (`GET /api/v1/sutras/problems` returns `{}` after the file is live).

## 27. Common mistakes and their messages

All the problems of a file are reported at once. `sutra lint` and the server log give `<file>:<line> <code> <message>`; the workbench lists them as
`<code> line <n>: <message>`, and `GET /api/v1/sutras/problems` as a map from file to problems with line and column. Every message below is what
`sutra lint` printed for the mistake. The server, the workbench and `GET /api/v1/sutras/problems` write the codes of the Rachana language as `DRS-`;
`sutra lint` and `sutra test` print the same number with Rachana's own prefix (`RCH-2021` for `DRS-2021`). The full list of codes is in the [reference](RACHANA_REFERENCE.md#problem-codes).

| You wrote | You see | Fix |
|---|---|---|
| `bind: @.ID` (unquoted) | `DRS-2001 YAML syntax: while scanning for the next token found character '@' that cannot start any token. (Do not use @ for indentation)` | quote it: `bind: "@.ID"` |
| `highlight: #index == 0` | no error, and no row is highlighted (`#` starts a YAML comment) | `highlight: "#index == 0"` |
| `version: "2"` | `DRS-2020 version must be a positive integer up to 2147483647, not '2'` | `version: 2` |
| `sutra: Economy_Mine` | `DRS-2020 name 'Economy_Mine' must be lower-case kebab, 2-64 characters` | `sutra: economy-mine` |
| no `match:` | `DRS-2010 missing 'match' mapping with at least 'kind'` | `match: { kind: economy }` |
| `pannels:` | `DRS-2011 unknown key 'pannels' in top level` | `panels:` |
| `version:` written twice | `DRS-2033 duplicate key 'version' (first written at line 3): YAML would keep only the last, so write each key once` | one of each key |
| `kind: ladderr` | `DRS-2021 unknown panel kind 'ladderr'; expected one of kv, table, tabs, line, area, hbar, ladder, links, status, provenance, markdown, gauge, surface, waterfall, histogram, scatter, candlestick, graph, timeline, pivot, metric, map, grid, tree, chart, live, treemap, bullet, form` | `kind: ladder`; the first 22 kinds of that list are the ones this guide and the reference document ([section 19](#19-the-panel-kinds)) |
| a `table` without `rows` | `DRS-2022 'table' panel 'sets' needs option 'rows'` | add `rows: $.SECTORS` |
| `limit: 5` on a `ladder` | `DRS-2023 option 'limit' is not valid for 'ladder' panels` | use a `table`, or drop `limit` |
| `body:` on a `kv` | `DRS-2023 only 'tabs' panels take a 'body'` | make it `kind: tabs` with `each:` |
| two panels with `id: sets` | `DRS-2024 duplicate panel id 'sets'` | rename one |
| `key: F3` on a panel and in `keys:` too | `DRS-2025 function key F3 is used twice` | one key per action |
| `key: F13` | `DRS-2025 'F13' is not a function key (F1-F12)` | `F2`–`F12` |
| nine strip items | `DRS-2026 the strip holds at most 8 figures, found 9` | move some into a `kv` panel |
| `area: left` | `DRS-2027 area 'left' is not 'main' or 'right': name areas in layout.areas first` | `area: right`, or name the area under `layout.areas` |
| `span: 13` | `DRS-2030 span must be a whole number from 1 to 12 (columns of the 12-column grid), not '13'` | `span: 12` (or leave it out) |
| `pivot: { rows: [REGION] }` on a table with columns `@.ID` and `@.SHARE` | `DRS-2031 pivot rows name 'REGION', which is not one of its fields (ID, SHARE)` | use a name the message lists, or add the field to `fields` |
| `{ id: group, kind: graph, title: Group, regions and income groups, … }` | `DRS-2023 option 'regions and income groups' is not valid for 'graph' panels` (in `{ }` a comma ends the value) | quote it: `title: "Group, regions and income groups"` |
| `where: "@.ID == ctl.set"` with no control `set` | `DRS-2036 'ctl.set' reads a control the Sutra does not declare (it has no controls:)` | declare the control ([22.4](#224-controls-let-the-reader-choose)) |
| `{ use: ranked-bars@3 }` | `DRS-2048 no block ranked-bars@3 (blocks: …)` | a version that exists, or `use: ranked-bars` for the newest |
| saving `economy@1` from the workbench | `DRS-2028 economy@1 is already defined in …/modules/external_data/packs/world-economy/sutras/economics/economy.v1.sutra.yaml` | new name, or `version: 2` |
| no `rachana:` line | `DRS-2009 missing 'rachana: 1' (the Rachana language version) at the top` | add `rachana: 1.2` as the first key |
| `rachana: 2` | `DRS-2009 'rachana: 2' is not a language version this server reads (it reads 1)` | `rachana: 1.2` |
| `notes:` followed by a list | `DRS-2012 'notes' is plain text` | `notes: \|` and indented text |
| `economy-mine.v1.sutra.md` (a Markdown Sutra) | `DRS-2004 Markdown Sutras are no longer read (Sutras are YAML): convert it with python3 tools/rachana/md_to_yaml.py … --delete` | run the converter |
| `economy-mine.yaml` in a Sutra folder | `DRS-2004 a Sutra file is named <name>.v<N>.sutra.yaml; rename economy-mine.yaml` | `economy-mine.v1.sutra.yaml` |
| `bind: "size($.SECTORS, 'SHARE')"` | `DRS-2101 expression 'size($.SECTORS, 'SHARE')': size takes 1 argument(s), got 2 at 0` | `sum($.SECTORS, 'SHARE')` |
| `bind: "ceil(@.SHARE)"` | `DRS-2101 expression 'ceil(@.SHARE)': unknown function 'ceil'; known: abs, accrued, acos, … (alphabetical) at 0` | `ceiling`; the names are in [FUNCTIONS.md](FUNCTIONS.md) |
| a panel `title: "Sets ${size($.SECTORS)"` | `DRS-2101 template 'Sets ${size($.SECTORS)': unclosed '${' at 5` | close the brace |
| `bind: $.gdp_usd_bn` | no error; the cell is empty | the field is `GDP_USD_BN`: names are exact; preview catches these |
| `label: id` on an `hbar` over rows with `ID` | no error; no bars | `label: ID`: field names are exact on `line`, `area` and `hbar` |
| `where: "$.INCOME_GROUP == 'ecg-hic'"` | no error; the Sutra never matches (`ECG-HIC` ≠ `ecg-hic`) | `lower($.INCOME_GROUP) == 'ecg-hic'`, or the case the data uses |
| `where: "matches($.ECONOMY_ID, '^ECON-\d+$')"` | `DRS-2001 YAML syntax: … found unknown escape character d(100)`; without the YAML double quotes, no error and never true (Rachana-EL reads `\d` as the letter `d`) | `'^ECON-[0-9]+$'` |
| `fmt: compact` on a gauge | the gauge reads `0.5` | leave `fmt` out (the gauge shows value ÷ max as `48%`) |
| a status field without `label` | the label reads `null` | give every status field a `label` |
| a form's rule reading a field it does not have | `DRS-2058 rule 'hourz <= 40' reads 'hourz', which is not a field of the form` | [section 28.6](#286-checking-a-form) |

## 28. Forms: letting people edit records

A panel's `form:` lets people change the records it shows, or start new ones, without leaving the screen. Three ways in, chosen in the Sutra:

| Way | Write | What people get |
|---|---|---|
| A form beside the table | `edit: beside` | Click a row: a form opens beside the table with typed fields |
| The table's cells | `edit: cells` | A ✎ marks the editable columns; people type into the cells, like a spreadsheet |
| A guided drawer | `new: drawer` | **New** opens a drawer over the dimmed page, one step at a time |

Saving keeps a **draft** for each person, on the server. A form whose Sutra has `save:` also **submits** the draft as a change (a correction kept beside
the source, an owned record, or an amendment sent through a connector, after approval where the policy asks): drafts, submitting, approval, Admin →
Edits and switching write-back on are in [ADMIN_GUIDE.md › 28 Write-back and approvals](ADMIN_GUIDE.md#28-write-back-and-approvals-switch-on-and-run). This section is the author's side: declaring the form. The design is
[Forms and data entry](RACHANA_REFERENCE.md#10-forms-and-data-entry); every key is in [Forms](RACHANA_REFERENCE.md#forms-form-on-a-panel).

### 28.1 A form beside the table

A panel of the help-desk pack's tickets carries this form: open a queue and click a ticket.

```yaml
panels:
  - use: row-picker@1
    with: { id: tickets, rows: $.TICKETS, key: TICKET_ID, ... }
    form:
      title: Edit ticket
      key: ticket_id                       # the field that names a record
      edit: beside
      fields:
        - { id: ticket_id, label: Ticket, bind: TICKET_ID, readonly: true, reason: "set by the help desk", new: false }
        - { id: client, label: Client, bind: CLIENT, type: lookup, readonly: true, required: true, options: { ... } }
        - { id: hours, label: Hours booked, bind: HOURS_BOOKED, type: number, min: 0, required: true }
        - { id: due_date, label: Due, bind: DUE_DATE, type: date, min: today, required: true }
        - { id: status, label: Status, bind: STATUS, type: enum, options: [Open, Waiting on client, Closed], editable-by: [team-lead] }
        - { id: comment, label: Comment, bind: COMMENT, type: textarea, max-length: 500, placeholder: Reason for the change }
      rules:
        - { rule: "hours <= 40", severity: warn, fields: [hours],
            message: "Above 40 hours: a second approver is needed." }
        - { rule: "not (hours > 40 and empty(comment))", fields: [comment],
            message: "Say why the ticket is above 40 hours: the second approver reads it." }
```

What people see:

- **Typed fields.** A number or an amount of money takes `40,000`, `40k` or `1.5m`; a date opens the date picker; an enum is a list; a lookup is a
  list of what its source offers; `textarea` is several lines.
- **Locked fields say why.** `readonly: true` shows the value with "(read-only: set by the booking system)", or "(locked: you can view, not change)" when
  there is no `reason`. A field whose `editable-by` names roles the person does not hold is locked the same way. A masked field says **Hidden for you**
  and is never editable.
- **Messages in words, under the field.** An error (`severity: error`, the default) stops the draft; a warning (`severity: warn`) is said and kept with
  it.
- **Draft · not saved** while there are changes; **Save draft** keeps them; **Discard** throws them away (and the saved draft too). Leaving the page with
  changes not saved asks first. A panel being edited is not refreshed under the person's hands.

### 28.2 Money, a date and time, a linked record, a worked-out default

The same form has four fields of the richer kinds:

```yaml
        - id: client
          label: Raised by
          bind: CLIENT
          type: entity                        # a linked record of another pack's kind
          readonly: true
          reason: "the client is fixed once the ticket is raised"
          step: who
          options: { source: { pack: helpdesk, kind: client }, label: NAME }
        - { id: budget, label: Budget, bind: BUDGET, type: money, currency: currency, min: 0, required: true, fmt: amount0 }
        - { id: currency, label: Currency, bind: CURRENCY, type: enum, options: [USD, EUR, GBP, JPY, CHF, CAD, AUD] }
        - { id: fee, label: Callout fee, bind: FEE, type: money, currency: currency, min: 0, default: "=budget * 0.001" }
        - { id: raised_at, label: Raised, bind: RAISED_AT, type: datetime, tz: Europe/London }
```

- **`money`** is an amount and its currency. People type `1.5m`, `250k`, `2bn` or `1,000,000`; it shows grouped once they leave the field. The currency
  is fixed (`currency: USD`) or the one another field holds (`currency: currency`, which changes as people pick a currency). A value that does not read
  says *Budget is an amount (1,000,000, 1.5m or 250k)*.
- **`datetime`** is a date and a time (`2026-10-23T14:05`) with the browser's picker; the time zone (`tz`, UTC when absent) is shown beside it and with
  the value (*2026-10-23 14:05 Europe/London*). `min` and `max` are a date and time or `today`.
- **`entity`** links the record to a record of any pack's kind: a search box over the records of `options.source` (a `where` or a `search` narrows them),
  read as the viewer may see them. Type part of a name or an id, pick with the arrows and Enter; the record's **id** is kept and its **label** shown
  (*Acme Freight Ltd · CLI-ACME*), with **Open** beside it. The box searches the server as people type (`/api/v1/forms/lookup`), so every record of
  the kind can be found; a record whose kept value is masked is never offered. On saving, the server reads the kept id once: an unknown one is refused
  (*Raised by: no client 'CLI-NOWHERE' was found*).
- **`default`** starts a new record: a value (`default: Open`), or an expression written `=...` over the other fields (`=budget * 0.001`), worked out
  as people type (*Worked out: budget * 0.001 · type to change it*) until they type over it. The server fills it too when a new record leaves the field
  empty.

### 28.3 Editing in the cells

A ticket's work log is edited straight in the table; what the user sees and the keys are [USER_GUIDE.md › Editing in the cells](USER_GUIDE.md#editing-in-the-cells). The panel declares it:

```yaml
  - id: worklog
    kind: table
    rows: $.WORKLOG
    columns:
      - { label: Day, bind: "@.DAY" }
      - { label: Planned, bind: "@.PLANNED", fmt: compact }
      - { label: Spent, bind: "@.SPENT", fmt: compact }
    form:
      key: day
      edit: cells
      fields:
        - { id: day, label: Day, bind: DAY, readonly: true, reason: "the days are set by the rota" }
        - { id: planned, label: Planned, bind: PLANNED, type: number, min: 0, required: true, fmt: amount0 }
        - { id: spent, label: Spent, bind: SPENT, type: number, readonly: true, reason: "measured by the time sheet" }
      rules:
        - { rule: "planned >= spent", fields: [planned], message: "The plan is below what is already spent: raise it, or ask the owner first." }
        - { rule: "planned <= spent * 3", severity: warn, fields: [planned], message: "More than three times what is spent: the team lead reviews it." }
```

A field edits the column whose `bind` names the same record field (`PLANNED` edits the column bound to `@.PLANNED`). A `readonly` field has a `reason`, a rule with `severity: warn` warns without blocking, and the draft, its tint, its review bar and its keys are the console's (USER_GUIDE, above).

### 28.4 New records in a guided drawer

```yaml
    form:
      new: drawer
      new-label: New ticket
      steps: [ { id: who, label: Who }, { id: what, label: What }, { id: check, label: Check } ]
      fields:
        - id: client
          type: lookup
          step: who
          options:
            source: { pack: helpdesk, kind: client, where: "nonblank(@.NAME)" }
            value: CLIENT_ID               # what is kept
            label: NAME                    # what is shown beside it
            carry: [HOURS_LIMIT, HOURS_USED]   # what the hints read: client.HOURS_LIMIT
        - { id: hours, type: number, step: what, ... }
      hints:
        - { label: "hours used after this ticket", value: "client.HOURS_USED + hours", of: "client.HOURS_LIMIT", fmt: amount0, step: what }
```

**New ticket** opens the drawer; the page stays visible behind it, dimmed. **Next** checks the step's fields first ("Client is required"); a done
step is ticked; **Back** returns; the last step (Check) shows what was entered and every message. A hint is worked out as people type: "hours used after
this ticket: 102 of 120 (85%)". **Save as draft** keeps it from any step. A field is asked in the drawer unless it says `new: false`; a
`readonly` field is one a record keeps once it exists, so the drawer may set it. A lookup's choices are read as the viewer: an entity whose value is
masked is not offered, and a carried value that is masked makes the hint say *Hidden for you*.

### 28.5 The expressions

Rules and hints use a small expression language, the same in the browser and on the server: [Rachana, Writing Sutras, 11. Forms, the rule language](https://github.com/drishti-platform/drishti-rachana/blob/v1.11.0/docs/WRITING_SUTRAS.md#11-forms-letting-people-edit-records). A rule that reads a lookup's carried value is checked in the browser only; the server checks it again when it writes.

### 28.6 Checking a form

`sutra lint` and the editor check a form as `DRS-2058`, in words: an unknown key, a type, a `min` that is not a number for a number field, a `step` or
`key` that names nothing, a rule that reads a field the form does not have (`rule 'hourz <= 40' reads 'hourz', which is not a field of the
form`), a pattern that is not a regular expression, a money field without its currency (or a `currency` that is neither a code nor a field), a `tz` that
is not a time zone, a `default` expression that reads a missing field. The JSON schema (`/api/v1/rachana/schema`) describes `form:` for editors.

### 28.7 With the Sutra designer

- **Customize › Let people edit**: pick a table, *in a form beside it* or *in its cells* (or *not at all*), tick the columns people may edit, and *start
  new ones in a guided drawer*; **Set** writes the `form:` (the first column names the record and is read-only). Each column is *as guessed* or what you
  pick: text, a number, money, a date, a date and time, or a linked record (offered when the packs say the column names one, such as CLIENT). The
  guess: a number format or a name like BUDGET is a number, money when the table has a CURRENCY column too; a date format or `*_DATE` a date; `*_AT` or
  `*_TIME` a date and time; a column the packs link a linked record.
- **Describe**: `TKT TKT-1001 · click a ticket → history · edit tickets beside · new ticket in a drawer` (or `edit tickets in the cells`) gives the
  tickets the form above, with the lookup and the hint. A money amount is in the tickets' own currency when they carry one, else USD.

See [The Sutra designer](RACHANA_REFERENCE.md#331-the-sutra-designer-customize-describe-outline-and-grid).

## 29. Around the pack: inheritance, versions, the registry, live reload, deploy

### 29.1 A signed pack registry: publishing and installing

Packs can be published to a **registry** and installed from Admin → Packs, with a version history and a rollback. Every archive is signed; a server
installs only what a publisher it trusts signed. `drishti.py pack keygen|publish|verify` call `tools/packreg/packreg.py`.

1. **Make a signing key** once per publisher (it needs `openssl`): `drishti.py pack keygen --out <keys folder>/acme` (output in
   [step 17](#318-step-17-check-it-and-publish-it)).
2. **Publish a pack** to a registry folder (put it on a web server or a shared drive): `drishti.py pack publish config/packs/helpdesk --registry
   /srv/drishti-registry --key <keys folder>/acme.pem --publisher acme`. The folder then has `helpdesk-0.1.0.zip` and `index.json`. Publishing the same
   folder again makes the same archive, byte for byte: bump `version:` for each release; old versions stay in the registry.
3. **Trust the publisher on a server**, and point it at the registry:

   ```yaml
   drishti:
     packs:
       registry:
         url: https://packs.example.com/drishti/     # or a folder: /srv/drishti-registry
         trusted-keys:
           acme: MCowBQYDK2VwAyEAcYvYL5cL9D3XYx6w49WZ4oAnDrhjAfRT95Twju2ug+A=
   ```

4. **Install.** Admin → Packs shows **From the registry**: every pack version, its publisher (*trusted* or *not trusted*), and what is installed and loaded
   here. **Install** (or `drishti.py pack install`) downloads the archive and checks its SHA-256, its signature, that its files stay inside the pack, and
   that its `pack.yaml` names the same pack and version; then it is unpacked into `<data>/packs/installed/<name>/` and loaded at once. Installing another
   version upgrades; **Roll back** puts the replaced version back. Installed packs are looked for before the shipped ones, so an installed `world-economy` 1.1.0
   replaces the shipped `world-economy`.

Check a registry from the command line:

```bash
python3 tools/drishti.py pack verify --registry /srv/drishti-registry --publisher acme \
    --public-key MCowBQYDK2VwAyEAcYvYL5cL9D3XYx6w49WZ4oAnDrhjAfRT95Twju2ug+A=
```

```text
ok   helpdesk 0.1.0
```

| Refused because | Message (Admin → Packs) |
|---|---|
| the publisher's key is not in `trusted-keys` | `refused to install 'x': its publisher 'y' is not trusted on this server` |
| the archive changed after it was indexed | `… its SHA-256 is …, the index says …` |
| it was signed with another key | `… its signature does not verify with y's key` |
| a file would land outside the pack (`../`) | `… it has a file outside the pack: …` |
| `pack.yaml` names another pack or version | `… its pack.yaml says …, the index says …` |
| the registry is plain `http:` | `plain http registries are refused` |

### 29.2 Loading a pack while the server runs

Admin → Packs → **Load** brings in a pack that is on disk but not loaded, without anyone touching the machine and **without a restart**. Every way a pack
changes while the server runs (Load, Unload, a deploy, a registry install or rollback, an edit in the packs folder) takes the same path:

1. The server runs the same check it runs at start-up on the loaded packs plus the new one (inheritance, clashes, the manifest, the YAML files the pack
   points at). A pack that would not load is refused with the reason, and nothing changes. So **a pack that loads on your scratch server loads on
   theirs**: test with the packs the site runs.
2. For Load, it records the pack in the **pack overlay**, `<data>/packs/added.yaml` (`DRISHTI_PACKS_OVERLAY`), which the server imports at every start:

   ```yaml
   # Packs loaded by an administrator from Admin → Packs. Written by the Drishti server: change them there.
   # Read at every start, together with drishti.packs.enabled.
   drishti:
     packs:
       added:
         - helpdesk
   ```

3. It puts the pack to use **now**: its kinds, mnemonics (the command line, type-ahead and menus), Sutras and connectors (a template runs as the connector,
   under the site's override, and the connector starts); then the roles, the link graph, search columns and pivots, forms, formats, semantic hints, About
   pages, guides, routes and the demo source's folders. Each is built first from the new packs; if one cannot be used the whole change is refused and
   nothing is swapped. A request sees the old settings or the new ones, never a mixture.

**Unload** does the same in reverse for a pack loaded here; packs named in `DRISHTI_PACKS` stay. A pack another loaded pack extends cannot be unloaded.
Unloading stops the connectors only that pack used (their files stay), and a view open for one of its kinds says **pack removed** (`DRS-1002`). Both are
audited (`pack-loaded`, `pack-unloaded`). The API: `POST /api/v1/admin/packs/{name}/load` and `…/unload`; the answer lists what was `loaded`, `reloaded`
and `unloaded`, and any `problems` by pack.

### 29.3 Inheritance

`extends: [a, b]` means: this pack has everything `a` and `b` have (their kinds, mnemonics, id patterns and link fields, badges, roles, connectors and
routes, Sutras and blocks, labels and formats, About vocabulary, samples, alert suggestions, workspaces and help), and turning this pack on turns them on
too. When two **related** packs define the same thing differently, **the more specific definition wins**, for every user:

1. a child wins over its parents;
2. among parents, **the rightmost wins**: with `extends: [core, market_data]`, `market_data` beats `core`;
3. a pack reached through several parents counts once, below all of them (C3 linearisation, the rule Python uses to order classes).

**The order for the shipped packs** (`core: []`, `market_data: [core]`; every other shipped pack extends nothing): `market_data` → `core`: the pack first, then its parent.

On the shipped packs nothing is overridden: *Admin → Health* lists `overrides: []`.

**Overriding a parent.** Say your site wants `FX` to read "FX rate (site)" and the FX spot rates read from its own PostgreSQL connector, without editing
the shipped pack. Create config/packs/my-site/pack.yaml:

```yaml
pack: my-site
version: 1.0.0
title: My site
extends: [market_data]
mnemonics:
  FX: { kind: fx-spot, label: FX rate (site) }             # same name as the parent's: replaces it
connectors:
  site-rates-db:
    plugin: jdbc
    kinds: [fx-spot]
    settings:                                                # your own SQL (query mode); see the jdbc connector's page
      url: ${SITE_RATES_JDBC_URL}                            # e.g. jdbc:postgresql://db:5432/rates
      user: ${SITE_RATES_DB_USER}
      password: ${SITE_RATES_DB_PASSWORD}
      query.fx-spot: select doc::text as json from rates.entities where kind = 'fx-spot' and id = :id   # the document is the column json
routes:
  fx-spot: site-rates-db                                    # replaces market_data's route
```

The connector is a template (a literal password would be refused): the server reads it in place and merges the site's override in memory. Start the server
with `DRISHTI_PACKS=my-site` (or copy the folder in): `market_data` and `core` come with it. *Admin → Health* (and
`overrides` in `GET /api/v1/admin/health`) lists every override, one per line:

```text
mnemonic FX: my-site overrides market_data
route fx-spot: my-site overrides market_data
```

**A child of two parents.** Four small packs, the ones `PackLoaderTest` builds and checks on every build:

```yaml
# config/packs/base/pack.yaml
pack: base
kinds: [curve]
mnemonics: { CRV: { kind: curve, label: Curve } }
roles: { viewer: { kinds: [curve] } }
graph: { badges: { curve: "'base'" } }
```

```yaml
# config/packs/left/pack.yaml
pack: left
extends: [base]
kinds: [item]
mnemonics: { ITM: { kind: item, label: Left item } }
roles: { trader: { kinds: [item] } }
graph: { badges: { curve: "'left'" } }
```

```yaml
# config/packs/right/pack.yaml
pack: right
extends: [base]
kinds: [quote]
mnemonics: { ITM: { kind: item, label: Right item } }
roles: { clerk: { kinds: [item, quote] } }
```

```yaml
# config/packs/child/pack.yaml
pack: child
extends: [left, right]
kinds: [note]
roles: { viewer: { kinds: [curve, item, note] } }
```

With `DRISHTI_PACKS=child` (and no shipped pack), the order is `child → right → left → base`:

| Defined by | Thing | Result | Why |
|---|---|---|---|
| `left` and `right` | mnemonic `ITM` | label *Right item* | rightmost parent wins |
| `left` and `right` | role `clerk` | kinds `[item, quote]` | rightmost parent wins |
| `base` and `child` | role `viewer` | kinds `[curve, item, note]` | the child wins over everything |
| `base` and `left` | badge for `curve` | `'left'` | `left` is more specific than `base` |
| `base` only | mnemonic `CRV` | `curve` | inherited untouched |

The override report includes `mnemonic ITM: right overrides left` and `role viewer: child overrides base`. With `DRISHTI_PACKS=left,right` instead,
`left` and `right` are **unrelated**, and their different `ITM` stops the server:

```text
mnemonic ITM is defined by both pack 'left' and pack 'right', which do not inherit from each other; declare it identically, or make one pack extend the other
```

Two packs may disagree only when some pack has said which of them it prefers, by listing both in its `extends:`.

| Thing | A more specific pack may |
|---|---|
| mnemonic, link field, badge, role, connector, route | define the same name again; its definition replaces the parent's |
| Sutra | ship a Sutra with the same `name` and `version` (it replaces the parent's), or another name with a higher `match.priority` |
| block | ship a block with the same name and a higher version, and `use:` it |
| labels and formats | define the same label or format |
| impact measures and formats | define the same kind |
| About entries | replace an entry by its key ([section 7.2](#72-about-text-and-glossary)) |

Two rules never bend: **a kind belongs to exactly one pack** (a child re-lays a parent's kind out with a Sutra, it cannot redefine it); and **unrelated
packs may not disagree** (two packs that both extend `core` but not each other may not define one role differently).

### 29.4 Versioning a pack

**The pack's `version`** (**X.Y.Z**, optionally `-pre-release` and `+build`) is a label: shown on About, *Admin → Health* and *Admin → Packs*, and used by
the registry, the deploy check and the install checks; nothing in the pack depends on it. Raise it whenever the pack changes
(`curl -s $B/packs | python3 -c 'import json,sys; [print(p["name"], p["version"]) for p in json.load(sys.stdin)]'` shows what a server runs).
**Sutras carry their own versions** ([section 15](#15-matching-several-sutras)). `drishti.py pack diff OLD NEW` says what changed between two versions
(folders or bundles) and marks removed or renamed kinds and mnemonics as **BREAKING**.

| You changed | It takes effect |
|---|---|
| a Sutra or block (`sutras/`) | within about a second, on every server reading that folder |
| `pack.yaml` (any key), `config/formats.yaml`, `config/semantics.yaml`, `config/about.yaml` | within a few seconds (`drishti.packs.poll`), all swapped in live; a bad edit keeps the last good version. A connector template change reaches every key the site did not override ([section 4.8](#48-connectors-the-pack-names-them-the-site-owns-them)) |
| `samples/` | within a few seconds (the demo source is restarted on its new folders) |
| `console:` keys, `guides/`, `config/help.yaml`, `config/workspaces.yaml` | in the console within a minute |
| data behind a connector | at once, or at the connector's next rescan |

**Before you rename a kind, a mnemonic, an attribute or a link field**: saved monitors, workspaces, alert rules and BI items refer to kinds, fields and
ids, so a rename leaves them pointing at nothing. Add the new name and keep the old one for a release where you can.

### 29.5 Verifying a pack

After any change, one minute on a scratch server tells you the pack is sound.

| Where | Look for |
|---|---|
| *Admin → Packs* | the pack, its version, **on**; *Needed by* shows what builds on it; its own page shows its kinds, Sutras, Sutra coverage and connectors |
| *Admin → Health* | the pack **OK**, with its kinds, Sutras and connectors; no Sutra problems, no connector down or not configured, and only the *Overrides* you expect |
| `HELP` (the pack's `code`) on the command line | the pack's overview: every kind you may open, its mnemonic, how many entities the sources hold, an example, the key fields |
| *Help → Help centre* | the pack's guide card |

```bash
B=http://localhost:18996/api/v1
curl -s $B/sutras/problems                                  # {}
curl -s $B/admin/health | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d["overrides"]); print([(p["name"], p["status"], p["version"]) for p in d["packs"] if p["name"]=="helpdesk"])'
curl -s $B/packs/HELP/overview | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d["name"], d["code"], [(k["mnemonic"], k["count"]) for k in d["kinds"]])'
curl -s $B/sources | python3 -c 'import json,sys; [print(s["name"], s["kinds"], s["health"]) for s in json.load(sys.stdin)["sources"] if s["name"] in ("helpdesk-store", "agent-totals")]'
python3 tools/drishti.py pack check config/packs/helpdesk --tail 1
```

The output for the finished help-desk pack, with the file connector of step 16 on:

```text
{}
[]
[('helpdesk', 'OK', '0.1.0')]
helpdesk HELP [('TKT', 4), ('AGT', 1), ('CLI', 2), ('LOAD', 1)]
agent-totals ['agent-load'] UP
helpdesk-store ['ticket'] UP
== helpdesk: sutra lint: exit 0
ok      config/packs/helpdesk/sutras/ticket.v1.sutra.yaml
== helpdesk: sutra test: exit 0
ok   config/packs/helpdesk/sutras/ticket.v1.sutra.yaml (2 samples)
```

`[]` is the list of overrides. The four counts are the entities each kind has for the business date: three sample tickets and the exported one.

**The checklist:**

1. `sutras/problems` prints `{}`, and `pack check` passes (`--strict` too, if you keep every shown field explained).
2. *Admin → Health* shows the pack **OK**, the overrides you expect and no others, and no connector *down* or *not configured*; `ls config/connectors`
   has a file for each connector the pack names.
3. Each `console.examples` command opens, and its *How this view was built* names a Sutra (or says `inference only` where you meant it to).
4. `<MN> <GO>` for each mnemonic gives a pick list with sensible columns; the type-ahead offers the mnemonics; `FORM <code>` opens a usable form.
5. The links of one entity of each kind resolve, and F8 on a central entity lists what depends on it.
6. A role without `raw` sees `•••` for the fields the site masks, and the views still make sense.
7. The guide renders in the help centre and its links open; `?` on a view shows your About sentence.
8. The pack's **version** is bumped, and the registry archive (`pack verify --registry`) is current.

### 29.6 Live reload: the packs folder is watched

The server watches `drishti.packs.dir` (and `drishti.packs.installed-dir`) the way it watches Sutras and connector files: `drishti.packs.watch` is `auto`
(file events, with a poll every `drishti.packs.poll` as the safety net), `poll`, or `off` (only Admin → Packs acts). A burst of changes (a copy in
progress) is acted on once the folder has been quiet for `drishti.packs.reload-debounce`; one reload runs at a time. Copying the help-desk pack into
`config/packs/` of a running server loads it within about ten seconds.

| What you do in the folder | What happens, with no restart |
|---|---|
| **Add** a pack folder (one with a `pack.yaml`) | Checked together with the loaded packs, then loaded and remembered in the overlay. A folder that does not check out is not loaded; Admin → Packs and Health say why, and it is tried again |
| **Edit** `pack.yaml`, `about.yaml`, a Sutra or a sample | Checked again and swapped in; a mnemonic you renamed stops working under its old code. A template change reaches every connector key the site did not override |
| **Make a bad edit** (invalid YAML, a kind another pack owns, a missing parent) | **The last good version keeps running.** The problem shows on the pack's row in Admin → Packs and on Health (DEGRADED), and in the audit log (`pack-problem`). Fix the file and it clears |
| **Delete** a pack folder | The pack is unloaded; connectors only it used stop; open views of its kinds say *pack removed*. If another loaded pack extends it, it stays as last loaded until that one goes. If `DRISHTI_PACKS` names a deleted pack, the server will not start until that is changed |

**A pack that was refused is tried again by itself.** A refusal can go away without anyone touching the pack's own folder (the pack it clashed with is
unloaded, the pack it extends is added, a connector file appears). Every refused pack is listed as **failing** and checked again as soon as something it
may depend on changes, and on a schedule with exponential backoff (`drishti.retry.packs.*`: [CONFIGURATION.md](../admin/CONFIGURATION.md#retry-settings),
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#138-retries-what-failed-is-tried-again-by-itself)). Admin → Packs shows *failed — next retry in 20 s (attempt 3)* and
the last error; **Retry now** (or `POST /api/v1/admin/retry/packs`, `packs:admin` scope) checks at once. With `drishti.packs.watch: off` nothing retries
on a timer: use Retry now. Every change is audited (`pack-loaded`, `pack-reloaded`, `pack-unloaded`, `pack-problem`, `pack-recovered`).

### 29.7 Deploying an archive, history and roll back

Each is written up step by step, with pictures, in [OPERATIONS_GUIDE.md, section 9](OPERATIONS_GUIDE.md#9-admin--packs-deploy-an-archive-history-and-roll-back).

- **Deploy an archive.** Upload a `.tar.gz` made by `drishti.py pack bundle` or `pack make` (the pack only, never data) on Admin → Packs. The server checks
  the checksums and manifest, that no path leaves the pack folder, the server version it needs, the Sutras (lint and tests), the packs it extends, and an
  optional signature by a trusted publisher; shows what it **changes** from the running version (breaking first: kinds or mnemonics removed or renamed);
  and, once you confirm, swaps it into `drishti.packs.installed-dir`, keeps the version it replaces and puts the new version to use at once. If the pack
  cannot be used, the old files are put back. A pack may carry BI items in `config/rupaka/` inside its folder; deploying imports them into the shared
  workspace `packs` ([README.md](rupaka/README.md)).
- **History and roll back.** Every deployment, rollback and reverted attempt is listed, with the kept versions (`drishti.packs.deploy.keep-versions`) and
  a **Roll back to this** button; `shipped` goes back to the copy that ships with the server.
- **Data source.** Per loaded pack, a read-only view of the connectors it names: each one's state, plugin, the kinds this pack takes from it, and what
  defines it (a connector file, the pack's template, or nothing: *not configured*, with a **Create** link). **Edit** goes to Admin → Connectors.

The same from the terminal: `drishti.py server packs deploy|history|rollback|datasource get`
([CLI_REFERENCE.md](CLI_REFERENCE.md#server-packs-deploy-history-rollback-and-datasource)); a personal API token needs the `packs:admin` scope.

### 29.8 Upgrading and removing a pack

**Upgrading a pack on a running installation:**

1. Read the pack's change notes, and run `drishti.py pack diff OLD NEW` for renamed kinds, mnemonics, attributes or link fields (saved monitors,
   workspaces, alert rules and BI items refer to them).
2. Replace the folder `modules/<module>/packs/<name>/` with the new version (for a checkout: `git pull`), or deploy its archive from Admin → Packs. Parents
   it now extends load with it.
3. No restart: the server notices the new folder within the poll interval (or press Retry now). A refused pack keeps its last good version.
4. Check *Admin → Health*: the new version, no Sutra problems, its connectors up and none *not configured* (a new version may name a connector this site
   has no file for yet: create it in Admin → Connectors). A site's own connector files and Admin overrides are not changed by an upgrade, and every key they leave out follows the new template; a pack switched off stays off.
5. Open one of its example commands from `/t`.

**Removing a pack:** prefer *Uninstall…* (Admin → Packs or Admin → Artifacts), which first lists what depends on the pack (packs that extend it,
connectors only it uses, BI datasets and reports over its kinds, monitors, alert rules, subscriptions, workspaces, shares, embed hosts), refuses while
anything does and offers *Disable instead*, and otherwise moves the folder to `<data>/uninstalled/`, where it can be restored for 30 days
([OPERATIONS_GUIDE.md section 10](OPERATIONS_GUIDE.md#10-admin--artifacts-install-and-uninstall-safely)). Deleting its folder (or Unload) works too; a pack
named in `DRISHTI_PACKS` can only be disabled in Artifacts. To hide a pack without removing it, switch it off ([section 31.3](#313-switching-packs-off-and-on-admin--packs)).

## 30. Generated packs and the README standard

### 30.1 How the shipped packs are generated

The shipped packs are **generated**: a Python program writes their `pack.yaml`, Sutras, samples, guides and help cards from one description. Each
generated file says so near the top (`# Generated by tools/packgen/<domain>/make_packs.py from the taxonomy. Edit the generator, not this file.`).

| Packs | Generator |
|---|---|
| `world-economy` | `tools/packgen/world/make.py` (economics and politics halves, real public data through `tools/realdata/`), on the common builder `tools/packgen/common/packbuild.py` |
| the test data (`data/testdata/`) | `tools/testdata/publicsnap.py` (the public-data snapshots); an application's own generator for its synthetic data |
| the example packs in `examples/packs/` | `tools/packgen/<area>/make.py`, on the same builder with `retired=True` |
| `news-and-markets` | hand-written; its samples come from `modules/news_and_events/packs/news-and-markets/tools/make_samples.py` |

The generators build documents with short internal names and turn them into UPPER_SNAKE at one boundary,
`tools/packgen/common/upper.py`; a new field in a generator is written in UPPER_SNAKE without more work. The connectors that build their own documents
(the public feeds) write UPPER_SNAKE too, as do the Python sources of the news-and-markets feed.

**Never edit a generated file by hand.** A hand edit is lost the next time the generator runs, and before that it fails the build: every generator runs in
check mode (`python3 tools/packgen/world/make.py --check`); the packbuild generators refuse files they did not write
(`<pack> pack out of date; run tools/packgen/<area>/make.py. stale=[] extra=[…]`).

**Changing a generated pack, step by step.**

1. Find the generator named in the file's comment (for `world-economy`: `tools/packgen/world/make.py`).
2. Change its input.
3. Run the generator without `--check`: `python3 tools/packgen/world/make.py`.
4. `git diff` shows exactly the files the change touched.
5. Wait for the reload and look at the result in the console.
6. Commit the generator **and** the files it wrote, together.

**Changing a pack you do not own.** To change a shipped pack for your site without touching its files:

| You want | Do this |
|---|---|
| A different layout for one kind | A Sutra with a higher `version` or priority in the site Sutra folder (`./sutras`, `DRISHTI_SUTRAS`), or designed in the Build workbench |
| Other mnemonics, labels, columns, connectors or routes | A small pack of your own that `extends` the shipped one ([section 29.3](#293-inheritance)) |
| A connector pointed elsewhere, or switched off | Its connector file, `config/connectors/<name>.yaml` (or Admin → Connectors, `drishti.py connector apply`), applied without a restart ([DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors)) |
| A pack hidden from everyone | *Admin → Packs* → **Switch off** ([section 31.3](#313-switching-packs-off-and-on-admin--packs)) |

### 30.2 Writing your own generator

A pack with many kinds and many consistent documents is better **generated**: you describe kinds and documents in a short Python script, and the common
pack builder (`tools/packgen/common/packbuild.py`) checks them and writes the manifest, Sutras, samples, guide, help card and (optionally) a Delta Lake. Describe the pack with
a `PackSpec` (its name, title, description, the packs it requires, the kinds of each data domain, example commands and the generator's own path) and call `build()`;
`tools/packgen/world/make.py` is the worked example, and `--check` fails when the files differ from what the script would write. Before writing anything the builder checks
that every id field matches its document, every link resolves (to this pack or, through `external_ids`, to a pack it requires) and every path a Sutra's header reads is present.
For a handful of kinds, writing the pack by hand is simpler, and for existing data `pack new` is quicker.

### 30.3 The README standard

Every pack has a `README.md` in its folder: one or two pages that say what the pack holds, for people, for the console (Admin → Packs → the pack, and the
pack's overview) and for AI (`GET /api/v1/packs/{pack}/readme`). It is **generated**, never edited: `tools/packgen/common/readme.py` reads `pack.yaml`,
the samples, the Sutras and `config/about.yaml`, and adds a short hand-written **intro**, the `intro:` block of the pack's `config/about.yaml`. `tools/test_readmes.py` fails when a pack has no README, a
missing or invalid front matter, an empty section, a kind missing from *Data structures*, or a README its generator would write differently.

```markdown
---
pack: library                 # the folder's name
version: 1.0.0
code: LIBS
title: Library
summary: One line.
kinds: [book-copy, loan]
commands: {BKC: book-copy, LOAN: loan, LIBS: pack overview}
depends-on: {packs: [core], connectors: [library-store], plugins: [delta], settings: [DRISHTI_LAKE_ENABLED]}
sources:
- {name: The library's catalogue, licence: Proprietary, internal-only: false, used-for: book-copy}
refresh: tools/loaders/common/library.py      # or the generator, when the data has no refresh script
generated-by: tools/packgen/library/make.py
---
# The library pack
## What it is
## Data structures            # per kind: ### `kind`, its id rule, a field table (Field | Type | Example | Description),
                              # nested structures by path (LEGS[].CASH_FLOWS[]) and the links to other kinds
## Screens and commands
## Data sources and licences
## Enabling and dependencies
## Refreshing the data
## See also
```

**Where the words come from.** Types and examples from the samples (up to 4,000 documents a kind; a field present in only part of them says so), ids
from the catalogue and `graph.id-patterns`, links from `graph.fields`, descriptions from `config/about.yaml` glossaries, then the Sutras' labels, then
the intro's `fields:`. A kind without samples lists the fields its screens show. **The intro**, the `intro:` block of the pack's `config/about.yaml` (for a pack whose `about.yaml` a generator writes: that generator's own about source,
`tools/packgen/<generator>/about.yaml`), holds what cannot be read from the files:

```yaml
intro:
  summary: One line about the pack.
  generator: tools/packgen/library/make.py
  sources:
  - name: The library's catalogue
    licence: Proprietary
    internal-only: false
    used-for: book-copy, loan
  fields:
    loan:
      _: One loan of one copy to one member.          # a line under the kind's heading
      DUE: The day the copy is due back
  sections:
    What it is: Two or three sentences: what the pack is for and who uses it.
    Data sources and licences: Anything the table of sources does not say (an internal-only source and why).
```

Any of the seven sections may have intro text; it comes before the generated part. A generator calls `readme.render_pack(pack_dir, files=out)` with the
files it is about to write and adds `README.md` to them (so its `--check` covers it); a pack without a generator runs
`python3 tools/packgen/readme.py <pack>`, and `python3 tools/packgen/readme.py --all --check` checks every pack.

**Every command needs a data contract too.** Each kind that has a mnemonic gets `contracts/<kind>.contract.yaml` in the pack: its class and status,
source, grain, key, dating, cadence, storage, every field (type, presence, unit, description, example, values, link) and its validation rules
([docs/contracts/README.md section 16](../contracts/README.md#16-contracts-of-every-command)). Unlike the README, a contract is drafted once and then owned
by people: `drishti.py contract bootstrap <kind> --write` reads the pack, its samples and test data, its glossary and its Sutras, and lists what it
inferred under `review` to confirm; `drishti.py contract docs` regenerates the pages; `drishti.py contract check` fails when a mnemonic has no contract, a
contract is invalid, or the samples and test data drift from it, so regenerating samples with new fields means updating the contracts in the same change.

**Every pack guide ends with its data contracts and its data retrieval.** A generator that writes a pack's guide appends
`guide_data.sections(pack_dir)` (`tools/packgen/common/guide_data.py`): *Data contracts*, every kind's contract with every column, and *Data retrieval*,
where each kind's data comes from (an external source with its licence, internal-only flag and refresh script; a generator of synthetic data; or a
Drishti engine), how it reaches the lake, checking and offline. The origin is configured in `tools/packgen/common/data_retrieval.yaml`. A pack without a
guide generator is kept by `python3 tools/packgen/common/guide_data.py` (`--check`). External sources are documented on the
[External data](WORLD_DATA_GUIDE.md) page.

## 31. The packs that ship: turning them on, who sees which

Drishti's core knows no industry. Everything that belongs to one industry (the commands, the screens, the sample data, the lakes, the help pages, the BI
datasets) arrives in a pack. This section is for users and administrators as much as for authors.

### 31.1 The packs that ship

Each pack's README (what it holds, every kind's fields, its sources and licences, how to enable and refresh it) and its data contracts are the reference;
this table is the map. Every shipped pack is on by default, less any a module's manifest lists as off by default (`drishti.packs.enabled` is `default`); name packs in `DRISHTI_PACKS` to load only those.

| Pack | Module | Code | Extends | Mnemonics | Try | README |
|---|---|---|---|---|---|---|
| `core` | reference_data | `CORE` | none | `CPTY` `GRP` `ISS` `CCP` `LE` `BOOK` `DESK` `TRDR` `CAL` `CLR` | `CPTY <id> <GO>` | [core](../../modules/reference_data/packs/core/README.md) |
| `gleif` | reference_data | `GLEIF` | none | `LEI` `LEIG` `LEIR` `LEIC` `LEIM` | `LEIG ALL` | [gleif](../../modules/reference_data/packs/gleif/README.md) |
| `market_data` | market_data | `MKT` | `core` | `CRV` `REPO` `FX` `FXF` `FXV` `IRV` `CPV` `EQ` `EQX` `DIV` `EQV` `CDS` `INF` `INFC` `CMD` `CMDC` `CMDV` `FIX` `BND` `CORR` | `FX <id> <GO>` | [market_data](../../modules/market_data/packs/market_data/README.md) |
| `world-economy` | external_data | `WRLD` | none | `ECON` `MACRO` `FCST` `LABR` `FISC` `ECG` `REGE` `JUR` `PARTY` `OFFC` `ELEC` `REGN` `SOCI` (real public data; the IMF part is for internal demonstrations only) | `ECON ECON-IND` | [world-economy](../../modules/external_data/packs/world-economy/README.md) |
| `world-development` | external_data | `WDEV` | none | `WDI` `WDIS` | `WDI <id> <GO>` | [world-development](../../modules/external_data/packs/world-development/README.md) |
| `central-banks` | external_data | `CBNK` | none | `CBANK` `CBSER` | `CBANK <id> <GO>` | [central-banks](../../modules/external_data/packs/central-banks/README.md) |
| `national-statistics` | external_data | `STCAN` | none | `NSTAT` | `NSTAT <id> <GO>` | [national-statistics](../../modules/external_data/packs/national-statistics/README.md) |
| `oecd` | external_data | `OECDP` | none | `OECD` `OECDS` | `OECD <id> <GO>` | [oecd](../../modules/external_data/packs/oecd/README.md) |
| `us-equities` | external_data | `USEQS` | none | `USEQ` `IDX` `SIC` `EDGAR` `FILING` `FACT` `PXH` (prices live only and internal) | `USEQ AAPL`, `IDX SP500` | [us-equities](../../modules/external_data/packs/us-equities/README.md) |
| `funds` | external_data | `FUNDS` | none | `FUND` `HELD` `TRACK` (after `us-equities`; [WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md)) | `FUND QQQ`, `HELD AAPL` | [funds](../../modules/external_data/packs/funds/README.md) |
| `news-and-markets` | news_and_events | `NWMK` | none | `TOPIC` `NEWS` `CO` `QUOTE` (a sample pack; its quotes and headlines are loaded by the news-and-markets feed, off as shipped) | `TOPIC TOPIC-FED` | [news-and-markets](../../modules/news_and_events/packs/news-and-markets/README.md) |
| `official-news` | news_and_events | `ONEWS` | none | `PRESS` `PREL` | `PRESS <id> <GO>` | [official-news](../../modules/news_and_events/packs/official-news/README.md) |
| `gdelt-events` | news_and_events | `GDLT` | none | `GDELT` | `GDELT <id> <GO>` | [gdelt-events](../../modules/news_and_events/packs/gdelt-events/README.md) |
| `compute-demo` (`examples/packs/`) | none | `CMPD` | none | `PBOOK` `PSTRIP` `PSUM` `PSUMJ` (a sample pack for reactive connectors; [tutorial 25](../tutorials/25-computed-panels.md)) | `PSUM …` | [compute-demo](../../examples/packs/compute-demo/README.md) |

**Links between packs.** A `core` counterparty carries its country of risk and two link fields that open other packs when they are on: `ECONOMY`
(`ECON-<alpha-3>`, its economy in `world-economy`) and `NEWS_ID` (its headlines in `news-and-markets`). A pack never has to list `core` or `market_data`: the
packs that extend them bring them in.

| You want | `DRISHTI_PACKS=` |
|---|---|
| Everything on by default | `default` (the default) |
| Reference and market data only | `market_data` (brings `core`) |
| The public economy data | `world-economy,world-development,central-banks,national-statistics,oecd` |
| US equities and their LEIs | `us-equities,gleif` |
| The 200 largest US funds and ETFs too | the line above plus `,funds` |

**Example packs.** `examples/packs/` holds example packs that are not shipped in the images. Name the folder in `drishti.packs.extra-dirs`
(`DRISHTI_PACKS_EXTRA_DIRS=examples/packs`) and the pack in `DRISHTI_PACKS`.

### 31.2 Turning packs on

The server reads `drishti.packs.enabled` from `DRISHTI_PACKS` (a comma-separated list; default `default`). Packs are looked for in `drishti.packs.dir`
(`DRISHTI_PACKS_DIR`, default `./config/packs`), then in `drishti.packs.extra-dirs`, and in the modules that are on.

1. Start the server with the packs you want (or the IDE run configuration **Drishti: run server (built-in samples)** with a settings file of yours naming `drishti.packs.enabled` after its profile;
   [IDE_GUIDE.md](IDE_GUIDE.md)):

   ```bash
   export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
   DRISHTI_PACKS=world-economy java -jar lib/drishti-server-*-exec.jar
   ```

2. Check what loaded (with security on, add an API token: [DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md)):

   ```bash
   curl -s http://localhost:18480/api/v1/packs -H "Authorization: Bearer $DRISHTI_TOKEN" \
     | python3 -c 'import json,sys; [print(p["name"], p["version"]) for p in json.load(sys.stdin)]'
   ```

   You see one line per loaded pack that is switched on, parents included. *Admin → Packs* lists every pack with its status, and *Admin → Health* each pack with what it extends,
   its kinds, Sutras, connectors and problems.
3. Open the terminal (`/t`) and type a command from the new pack, for example `ECON ECON-IND <GO>`.

The console needs no setting: it asks the server which packs are on. If you moved the packs folder, set `DRISHTI_PACKS_DIR` (and
`DRISHTI_PACKS_EXTRA_DIRS`) for both processes. A pack's contents become **lowest-precedence** configuration: anything the site sets overrides it. The
server **refuses to start**, with a message naming the packs, when a listed pack folder or its `pack.yaml` is missing
(`pack 'x' not found at config/packs/x/pack.yaml (required by 'y')`), `pack:` does not match the folder name, packs extend each other in a cycle, two
packs own the same kind (`kind ticket is defined by both pack 'a' and pack 'b'`), or two **unrelated** packs define the same mnemonic, link
field, badge, role, connector or route differently.

### 31.3 Switching packs off and on (Admin → Packs)

`DRISHTI_PACKS` decides which packs the server **loads**. Once it runs, an administrator can switch any loaded pack **off** for everyone, and back **on**,
without a restart, on *Admin → Packs* (`/admin/packs`):

| Status | Meaning | What an admin can do |
|---|---|---|
| **on** | Loaded and in use | **Switch off** (unless another switched-on pack needs it) |
| **off** | Loaded, but switched off for everyone | **Switch on** |
| **not loaded** | A folder under `config/packs/` that `DRISHTI_PACKS` did not name | **Load** ([section 29.2](#292-loading-a-pack-while-the-server-runs)) |
| **refused** | Could not be loaded, with the reason and the retry state | fix it, or **Retry now** |

Switching off, at every user's next click: the pack's kinds cannot be opened (`DRS-5002`) and links to them show disabled; its mnemonics, suggestions,
examples, guides, starter workspaces and monitors disappear; `GET /api/v1/packs` stops listing it. Its Sutras are no longer offered for their kind;
its connectors are stopped (the pack's own, not one another pack names),
its inbox rules are not matched (the files wait in the inbox) and the Help pages that name it (`pack:` in a `help.yaml` page) leave Help. Everything stays loaded,
so switching it back on is instant. **A pack that a switched-on pack builds on cannot be switched off** (*Needed by …: switch those off first*;
`DRS-5001 'market_data' is needed by [<pack>]; switch those off first`); **switching a pack on switches on everything it builds on**;
a pack that is not loaded cannot be switched on. The choice is kept in the switches ledger (`drishti_switch`, in the identity database), survives restarts, reaches the
other servers sharing that database within `drishti.identity.refresh-seconds`, and is audited (`pack-enabled`, `pack-disabled`). For programs:
`GET /api/v1/admin/packs` lists each pack with `loaded`, `enabled` and `requiredBy`; `PUT /api/v1/admin/packs/<name>` with `{"enabled": false}`
switches one ([API_REFERENCE.md](API_REFERENCE.md)).

### 31.4 Who sees which pack

Four lists decide what a user sees; each narrows the one before it:

| List | Set by | Meaning |
|---|---|---|
| **Loaded** | `DRISHTI_PACKS`, at start-up (and **Load**) | what the server runs (the listed packs and their parents) |
| **Switched on** | an administrator, for everyone (*Admin → Packs*) | which loaded packs are in use |
| **Assigned** | an administrator, per user (*Admin → Users*) | what this user may use. A user never given a list gets `drishti.packs.default-for-users` (`DRISHTI_DEFAULT_PACKS`; empty means every switched-on pack). An **empty list** (`"packs": []`) means no pack: every kind answers `DRS-5002` |
| **Active** | the user, with the pack menu in the top bar | which of their assigned packs they want to see now |

Example: the server loads every shipped pack; an admin switches `news-and-markets` off; Priya is assigned `world-economy`, `market_data` and
`news-and-markets`; she ticks only `world-economy`. Priya sees the economy kinds and nothing of news and
markets, because it is off for everyone.

**To assign packs to a user:** *Admin → Users* → **Edit** (or **New user**), tick the packs under **Packs** (none means *default packs*), **Save**; the
user's row shows the list, the change is audited, and at the user's next click their pack menu lists only those packs. The API takes a `packs` list on
`POST /api/v1/admin/users` and `PUT /api/v1/admin/users/<name>` ([ADMIN_GUIDE.md](ADMIN_GUIDE.md)). **To choose which packs you see**
(any user with more than one): the round box tool in the top bar, tick the packs, **Apply**; the choice is saved to your account
(`GET`/`PUT /api/v1/me/packs`). **Enforcement is on the server**: a kind owned by a pack that is not active for you cannot be opened, and its mnemonics,
suggestions, examples, starter workspaces, guides and alert suggestions disappear. A user who may see `market_data` may also open the kinds of the packs
it extends. Roles work on top of packs ([section 7.5](#75-roles-and-field-masks)).

### 31.5 Sample packs

A pack that exists to demonstrate Drishti is marked `sample: true`. The shipped ones are **compute-demo** and **news-and-markets** (its Google News and
Yahoo Finance connectors are off as shipped, the Yahoo endpoint is unofficial and restricted, and names and tickers leave the network when they are on:
internal demonstrations only); `logistics` in `examples/packs/` is a sample too. `world-economy` carries real public data and is not a
sample. Who sees sample packs is `drishti.packs.samples`
(`DRISHTI_PACKS_SAMPLES`):

| Mode | Who sees sample packs |
|---|---|
| `visible` (default) | Everyone with the pack assigned, as any pack |
| `developers` | Only users with the **author** or **admin** power; for everyone else they are filtered exactly as a pack switched off |
| `hidden` | Nobody. Sample packs are not loaded (unless a loaded pack extends one), and the connectors only they use do not start |

Once your own packs exist, set `developers`. On Admin → Packs sample packs carry a **Sample** badge, and a *Sample packs* section offers **Hide samples
from business users**, *Show samples to everyone* and *Hide samples from everyone*; the choice is saved on the server, **overrides** the property until
you press *Use the configuration*, applies at once and is audited (`pack-samples`; the API: `GET`/`PUT /api/v1/admin/packs/samples`). Sample
*documents* (every pack's `samples/`) are a different thing ([section 5.4](#54-samples)).

### 31.6 Pack codes

Every shipped pack has a short `code:` (the table in 31.1); typed alone on the command line it opens the pack's overview: every kind you may open, its
mnemonic, how many the sources hold for the business date, an example and the key fields; each row's mnemonic opens that kind's pick list. Typing the
pack's name works too. Below the kinds the page shows the pack's README (its summary, its sources and, folded, the *Data structures* of the kinds you may
open). The same answer as JSON, for the `world-economy` pack:

```bash
curl -s localhost:18480/api/v1/packs/WRLD/overview -H "Authorization: Bearer $DRISHTI_TOKEN" | python3 -c '
import json,sys; d=json.load(sys.stdin); print(d["name"], d["code"], [(k["mnemonic"], k["count"], k["example"]) for k in d["kinds"]])'
```

```text
world-economy WRLD [('ECON', <count>, 'ECON-IND'), …]
```

### 31.7 The demo lakes: where the packs read their data

Every kind of the shipped packs (except live news headlines and quotes) is served by a **Delta connector**: a folder of Delta tables, one per kind, under
`<root>/`, the root `${DRISHTI_DELTA_ROOT:<data>/delta}`:

| Connector | Pack |
|---|---|
| `reference-store` | core |
| `gleif-store`, `gleif-groupings` (derived) | gleif |
| `market-store` | market_data |
| `macro-store`, `civic-store`, `macro-groupings` (derived) | world-economy |
| `development-store`, `centralbank-store`, `statistics-store`, `oecd-store` | world-development, central-banks, national-statistics, oecd |
| `us-equities-store`, `us-equities-groupings` (derived) | us-equities |
| `funds-store` | funds |
| `news-store`, `officialnews-store`, `gdelt-store` | news-and-markets, official-news, gdelt-events |

The committed test data (`data/testdata/`, sixty business days of the reference and market datasets and a snapshot of every public pack) becomes those tables with one command
(or the IDE run configuration **Drishti: build demo lakes**):

```bash
python3 tools/drishti.py lake demo
```

The command prints each table as it is written and ends with `Demo lake ready: …`.

By default the sixty days are moved to end on today's business date, so every page opens on data; `--as-of data` keeps the test
data's own dates. Start the server with the samples off so that every page reads the lakes: the run configuration **Drishti: run server (demo)**, or
`DRISHTI_DEMO_ENABLED=false`. Running `lake demo` again while a server runs is safe: it sends the data-load signal for every table and date it wrote, and a
running server also sees each rebuilt Delta date by itself. The steps and timings are in [data/testdata/README.md](../../data/testdata/README.md); every
option in [CLI_REFERENCE.md](CLI_REFERENCE.md).

**news-and-markets and world-economy offline.** A demonstration often runs with no internet; both packs then work from the repository. news-and-markets'
quotes and headlines are computed live, so the repository keeps a **real snapshot** of them (`data/testdata/news-and-markets/quote/` and `news/`,
captured through the pack's own connectors by `drishti.py testdata capture-market`), which `lake demo` builds into `news/quote` and `news/news` for
`news-store`; every page reads the same documents as live, a quote's *As of* and the headlines' *Fetched* end in *(snapshot captured <date>)*, and the
pages add a **Snapshot** note. The data belongs to its providers and is shown for demonstration only. world-economy is already offline: all thirteen kinds
are real figures captured when the pack was built ([WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md#the-world-economy-data-in-detail); refresh with
`drishti.py feed run world-economy`). **Offline mode** (`DRISHTI_OFFLINE=true`, set by the run configuration **Drishti: run server (demo)**) never
starts the public-data `feed` connectors, so nothing waits on the network
([CONFIGURATION.md](../admin/CONFIGURATION.md#drishtioffline--offline-mode-no-internet)). Refresh the snapshot on a machine with internet:
`drishti.py testdata capture-market` (about four minutes), then `drishti.py lake demo`, and commit `data/testdata`
([data/testdata/README.md](../../data/testdata/README.md#the-market-snapshot-news-and-markets-offline)).

### 31.8 What Admin → Packs shows about a pack

Each pack title on **Admin → Packs** links to its own page, `/admin/packs/<name>`:

![One pack: status, kinds with mnemonics, Sutras, connectors, loads and history](img/connector_files/12-pack-detail.jpg)

The title, version, code, description, the **Sample** badge, who changed the pack and when, and the status (**on**, **off**, **not loaded** or
**refused**, with the reason and the retry state). Under it: what the pack **builds on** and what **needs** it; the **kinds with their mnemonics**, a
link that opens a record of each kind and one to `FORM <pack>` for the kind with its form fields; the **Sutras** with their versions and **Open in
Build**; the **Sutra coverage** of a kind whose Sutras match on its fields; the **connectors it names**, a name nothing defines flagged **missing** with
**Create**; how many kinds carry About text; today's **data-load expectations** and the last load; and the pack's **deploy history** with **Roll back to
this**. A Sutra that does not parse is listed as `file:line:column DRS-2010 message` (the pack stays on, the Sutra is not in use); a `pack.yaml` with a
syntax error says `<pack>/pack.yaml has a syntax error at line L, column C: ...` and is not retried until the file changes. The page notices changes on disk
within seconds and offers **Refresh**; on a phone each pack is a card. Server side: `GET /api/v1/admin/packs/{name}/detail` and
`GET /api/v1/packs/{name}/coverage?kind=<kind>`.

### 31.9 BI over the packs' kinds, and data loads

Every kind of every pack you may open is a BI **dataset** named `pack.<pack>.<kind>` (`pack.world-economy.economy`), certified by its pack, read-only, versioned
with the pack, its columns, keys, meanings and masks taken from the pack ([README.md](rupaka/README.md)); every BI model is rooted in packs
([ARCHITECTURE.md](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)). `config/rupaka/` holds the BI samples over the packs
(the reports `world-economics` and `region-economics`), and a test checks that each reads only
what the packs serve.

A pack can say which kinds its ETL is expected to land each business day, by when, and who is told, in a `loads:` section (an administrator can override
it from Admin → Packs → *Data loads*). The ETL announces each batch with one call (`POST /api/v1/packs/{pack}/loads` or `drishti.py data landed`);
Drishti refreshes, verifies, evaluates alert rules and notifies, and flags a late batch on Admin → Health
([DATA_GUIDE.md](DATA_GUIDE.md#6-configuration-reference)).

**What stays in the core**, whatever packs are on: the engine (sources, the view pipeline, Rachana and Rachana-EL, inference, the entity graph, live
updates, identity, BI); neutral formats and semantic roles; the `viewer`, `author`, `approver` and `admin` roles and the powers a role can hold; Calc's
runtime; the generic help.

## 32. Designing for phones

On a phone a page does not get every panel. Each panel has a **phone tier**, set in configuration, never in code. The `phone:` keys of a Sutra are in
[RACHANA_REFERENCE.md › Phone](RACHANA_REFERENCE.md#phone-what-goes-to-a-phone); what the reader sees is in [USER_GUIDE.md › On a phone](USER_GUIDE.md#on-a-phone).

### 32.1 Phone tiers: must, glance, more, desk

The four tiers (`must`, `glance`, `more`, `desk`), the compact options and the kind defaults: [Rachana, Writing Sutras, Phone tiers](https://github.com/drishti-platform/drishti-rachana/blob/v1.11.0/docs/WRITING_SUTRAS.md#phone-tiers).

- A page always has a **must** panel: with none configured, its first panel is must.
- A **tablet** (640 to 1000 px) keeps the page's layout less the desk panels, which wait under *More on this page*. A **desktop** is unchanged, and *Show
  everything* gives a phone the whole page for the session.
- Masks, roles and entitlements are unchanged: a tier never shows what the viewer may not see.
- The **device class** is the `X-Drishti-Device` header (`phone`, `tablet`, `desk`), else the `drishti-device` cookie the browser keeps from its width
  (phone below 640 px), set at load and on rotation; never the user agent. A workspace pane or an embedded page never sets it. `ui.phone.enabled: false`
  (`DRISHTI_UI_PHONE`) gives every screen every panel.
- The phone page reads: the Sutra's summary line, the must panels, the glance panels, *More on this page*, *On desktop*. A screen's `phone.order` arranges
  must and glance; *more* rows keep the desktop order. *Why these panels* lists each panel with its tier and the layer that set it.

### 32.2 Where the tier is set: the layers

Each panel's tier is resolved by the console from the view model, **the most specific layer winning**:

| Layer (most general first) | Where | Who |
|---|---|---|
| 1. Kind default | built in: `kv`, `status`, `metric`, `gauge` must; tables, charts, bars, timelines, links, maps and tabs glance; `provenance`, `markdown`, `surface`, `graph` more; `pivot` desk; `ui.phone.kinds` changes a kind's default for the site (`{ table: more, map: desk }`) | Drishti, administrator |
| 2. Fragment | the fragment's `doc.phone` (put on every panel it brings) | pack author |
| 3. Sutra | `phone:` on a panel or a use, and the screen's `phone: { order, default, summary }` | pack or screen author |
| 4. Site | `ui.phone.rules` in the console's `application.yaml`: `[{ kind: provenance, tier: desk }, { panel: "*contrib*", max: more }]` (keys `panel`, `kind`, `title`, `sutra`, `entity` as globs; `tier` or `max`) | administrator |
| 5. Pack | `ui.phone.packs`: `{ market_data: [{ panel: "*history*", tier: more }] }`, for the entity kinds the pack owns | administrator |
| 6. Lens | the lens file's `phone: { rules, pages }` (`config/lenses/<module>/<lens>.yaml`) | administrator |

A `max:` from the site, a pack or a lens **caps** every layer: a Sutra cannot make a capped panel must. That is how a site protects phone performance.

**Shipped defaults.** Every UI-kit fragment that draws a panel carries `doc.phone`: a ticket and key figures must;
tables, ladders, bars, timelines, maps and charts at a glance; provenance, notes and links under *More*. A generated pack's phone defaults come from its generator (`tools/packgen/<domain>/phone_display.py`). Give
every fragment you write that draws a table or a chart a `doc.phone`.

**Compact forms.** A glance panel is cut on the console before it is sent: a table's first N rows in its chosen columns and sort, a chart as a sparkline
with its last value and change, the first N bars, events, links or figures, the first tab, a map as a list of its places. The phone downloads only must
and glance panels in that form.

### 32.3 Beyond Sutra pages

The same tiers apply to pages that are not Sutra pages, set and capped by `ui.phone.pages.<page>`, a lens's `phone.pages.<page>` and a landing's
`home.phone` (`{ <page>: { tiles: { max: glance } } }`):

| Page | Phone default |
|---|---|
| Lens landings | the command line, the tiles and the first card must; other tables at a glance; charts, maps and quick links under *More* |
| BI reports | the report's `phone` layout (under `layouts`), and `phone: desk` on a visual |
| Admin → Capacity | the four states and what breaks first must; the headroom bars at a glance; this server beside the plan and growth under *More*; editing the plan, the JVM arguments, the command line, the sliders and the download on the desktop |
| Admin pages, designers, the Build workbench | desk, with a short *Open on desktop* page |

On a phone the bar keeps its five menus as finger-sized buttons; Domains opens as a list with a heading per column.

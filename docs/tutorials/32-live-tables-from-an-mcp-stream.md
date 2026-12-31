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
<!-- help
kind: tutorial
track: data
minutes: 20
level: advanced
-->
# Tutorial 32 · A live table from an MCP stream

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

An MCP server such as **SAJHA** can serve a *streaming tool*: a call opens a subscription and returns a cursor and a first bounded result; further reads give the next ones. Drishti can follow such a tool as a **live table**, the third
source behind the one live-table interface (the kinds and Kafka are the other two): the page reads the state view first, then keyed changes. The host holds the subscription, never the browser, and the cursor never leaves the
server. It is **off as shipped** at three levels, and **off is a state, not an error**. In this tutorial you switch the MCP client on, bind a feed in the server's file, declare the live table that names it, open the page, read the five
states of a feed, and see who may read and what Health says. Each step shows the UI, the command line and the YAML. The reference is [ADMIN_GUIDE.md section 27.2.8](../guides/ADMIN_GUIDE.md#2728-live-tables-from-mcp-streaming-tools)
and the example file `sajha-streams.yaml.example` of the Drishti AI checkout (in the `mcp` folder of its config).

## Time to complete

About 25 minutes.

## Before you start

- The server running ([tutorial 1, steps 1 and 2](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on)) with Drishti AI installed (the MCP client is its part), signed in as an administrator; a token with administrator rights for the command line (`DRISHTI_TOKEN`).
- An MCP server with a streaming tool: SAJHA (`sajhamcpserver`) 8.22 or later, with an API key (`SAJHA_API_KEY`). The examples use a tool named `fx_quotes_stream` that takes a `book` argument and serves rows with a `symbol` and a `last`; name your own tool and columns.
- Without such a server every step up to Step 4 still works: the table is declared and empty, with the reason in words.

## What you will learn

- the three switches (`drishti.mcp.enabled`, `streams.enabled`, the tool on `streams.allowed-tools`) and what each off state says;
- how a feed is bound in the server file's `streams:` mapping and named by a live-table declaration;
- the five states a feed shows: live, waiting, stale, off, and closed after the linger;
- who the host calls as, what the policy and the audit see, and who may read the table;
- what Health and `describe_data` say about a feed.

## Step 1 · Switch the MCP client on and connect the server

**On the server.** The MCP client is off as shipped. Turn it on and give the server file its credential through the environment (a literal credential in the file is refused):

```bash
export SAJHA_API_KEY=...                       # a SAJHA API key (Admin > API keys in SAJHA)
DRISHTI_AI_ENABLED=true DRISHTI_MCP_ENABLED=true java -jar lib/drishti-server-*-exec.jar
```

**The YAML.** One file per server in the folder `drishti.mcp.dir` (`DRISHTI_MCP_DIR`, default `<config>/mcp`), watched and reloaded live. Copy `sajha.yaml.example` of the Drishti AI checkout as `sajha.yaml` into the `mcp` folder of your config:

```yaml
transport: streamable-http
url: http://<SAJHA host address>:3002/mcp    # SAJHA's server.port
timeout: 30s
headers:
  X-API-Key: ${SAJHA_API_KEY}
allowed-tools: [fx_quotes_stream, sajha_stream_read, sajha_stream_close]   # when not empty it lists the two shared tools too
```

**In the UI.** Admin → Health shows **AI: on**. **On the command line**, list what the server serves (an administrator's call):

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/admin/mcp/sajha/tools
```

**You should see** the tools you allowed, among them `fx_quotes_stream`, `sajha_stream_read` and `sajha_stream_close`. A server is connected on first use; a failure to connect is retried by itself (`drishti.retry.mcp.*`) and
`GET /api/v1/admin/ai` lists it with the next retry.

## Step 2 · Bind the feed in the server file

A feed is bound in the **host's configuration**, never in a Sutra: a `streams:` mapping inside the same server file.

```yaml
# config/mcp/sajha.yaml (beside url, headers, allowed-tools)
streams:
  enabled: true           # default false: while false no stream tool is called
  allowed-tools: [fx_quotes_stream]   # exact tool names the host may follow; empty: none
  max-feeds: 8            # live tables opened from this server since the start
  poll: 2s                # read interval (long polls are used while the server allows them)
  linger: 60s             # a feed with no reader closes after this
  tables:                 # feed name -> tool and fixed arguments (argument values are text)
    fx-quotes: { tool: fx_quotes_stream, arguments: { book: G10 } }
```

**In the UI.** Nothing to open yet. **From the command line.** Save the file; the server reloads it (`GET /api/v1/admin/ai` lists the server and its state, as in Step 1).

**You should see** nothing yet on a page: no stream tool is called until a reader arrives. The file is reloaded when saved; a feed name that is the name of one of Drishti's own kinds is refused (kinds are never served through an MCP server).

## Step 3 · Declare the live table

The declaration names the feed in both `snapshot:` and `stream:`; it goes to the folder of the site's own declarations (`drishti.live-sets.dir`, default `<config>/blotters`):

```yaml
# config/blotters/fx-quotes.live.yaml
rachana: 1
live-table: fx-quotes
snapshot: mcp:fx-quotes
stream: mcp:fx-quotes
key: [symbol]
columns: [{ name: symbol, type: string }, { name: last, type: number }]
```

A declaration that names `mcp:<feed>` in only one of the two, or two different feeds, is **set aside at load** with those words (DRS-9307; the Admin pages list it, [ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md#2728-live-tables-from-mcp-streaming-tools)); a table that is declared and cannot be fed is never an error.

**In the UI.** The table is listed where tables are chosen (for example the `/live` pages). **From the command line**, list the tables:

**You should see** `fx-quotes` in `GET /api/v1/rdp/tables`:

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/rdp/tables | python3 -c "import json,sys; print([t['name'] for t in json.load(sys.stdin)])"
```

## Step 4 · Open the page

**In the UI.** Open `/live/fx-quotes`. The first reader opens one upstream subscription, shared by every reader; the page shows the state view, then keyed changes.

![The fx-quotes live table following the feed](img/mcp-feeds/01-live.jpg)
*(screenshot filled in the heavy run: `python3 tools/docs/screenshots.py --guide mcpfeeds`)*

**From the command line**, read the table's current rows (the same route every table has):

```bash
curl -s -X POST -H "Authorization: Bearer $DRISHTI_TOKEN" -H "Content-Type: application/json" -d '{"limit": 5}' http://localhost:18480/api/v1/rdp/tables/fx-quotes/query
```

**YAML.** The page reads the declaration of Step 3; it sets nothing more. A busy feed does not flood the page: it redraws at most four times a second and shows the newest value of each row.

**You should see** one row per `symbol`, updating as events arrive. An event is a whole row by the key; a `tombstone` is a deletion; a second copy of an event is dropped; a gap (retention, a log reset) or an expired subscription reads the
state view again and the readers resync. A state view over SAJHA's 200 rows or 32 KB is refused in words, never shown partly: narrow the feed (the tool's arguments) or raise `streams.limits.max_state_rows` in SAJHA.

## Step 5 · Read the states

A page shows the feed's state as one chip, and the table's paused words say why:

| State | Chip | Means |
|---|---|---|
| live | none | the feed answers |
| waiting | Feed waiting | the source is unreachable now, or the tool did not open a stream; or the feed was closed after the linger and opens when a page reads the table again (*no reader*) |
| stale | Feed stale | no answer from the server for 30 seconds |
| off | Feed off | MCP off (`drishti.mcp.enabled=false`), a server that is not available, `streams.enabled` false, a tool that is not on `streams.allowed-tools`, more feeds than `max-feeds`, or a refusal of the gateway's policy: the table stays declared and empty with `off: ...` as its words |

![A feed that is off: the table declared, empty, with its reason](img/mcp-feeds/02-feed-off.jpg)
*(screenshot filled in the heavy run)*

**Try it.** **YAML:** set `streams.enabled: false` in the SAJHA server file of Step 2 and save; **In the UI:** reload the page. **From the command line:** `curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/admin/health` shows the figure `mcp-feeds` of Step 7.

**You should see** the table empty and the chip **Feed off** with `off: ...` naming the setting. Set it back and reload. Then stop SAJHA: the chip says **Feed waiting**, then **Feed stale** after 30 seconds without an answer. Start it
again: the feed resumes by itself. Close the page and wait `linger`: the feed closes, and opens again when a page reads the table.

## Step 6 · Who calls, who may read

**Who calls.** The host, as the user `mcp-feeds` with the role `mcp-feeds` and the feature `mcp-feeds`, through the same gateway as every MCP call: the policy (`drishti.mcp.server-roles`, `tool-roles`, `server-features`) and the audit see exactly that. A server that restricts roles, tools or
features must name `mcp-feeds` where it should be allowed. The credential is the server file's (an `${ENV}` header); SAJHA decides what it may read. The access log (`mcp` events) records a feed's opens, closes and failures, not each successful read.

**Who may read.** A feed table is a live table like any other: a person opens it when a role of theirs may open the table's kind (the declaration's `kind:`, else its name; grant it in the role like any kind), and the kind's row rules and masks apply to its rows. A person without the
role is refused as for any other table; nothing per person is held by the feed.

**In the UI.** Admin → Audit log. **From the command line:** `curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" "http://localhost:18480/api/v1/admin/audit?limit=200"`. **YAML.** The policy keys named above (`drishti.mcp.server-roles`, `tool-roles`, `server-features`) in the settings, and the role of the person in Admin → Roles.

**You should see**, in Admin → Audit log, the `mcp` lines for the user `mcp-feeds` when a feed opens and closes, and no line per read. Keep secrets out of a tool's error text: a feed's reason words carry up to 160 characters of SAJHA's own error text, shown to readers of the table.

## Step 7 · Health and GenUI

**In the UI.** Admin → Health carries the figure **mcp-feeds**:

*(Picture pending: Admin, Health: the mcp-feeds figure.)*

**On the command line:**

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/admin/health | python3 -c "import json,sys; print(json.dumps(json.load(sys.stdin).get('mcp-feeds'), indent=2))"
```

**You should see** `feeds` (each feed the host has opened, with its `state`, since when and why) and `degraded`: empty while every feed that is on is live, one reason per feed while one is waiting or stale. A feed that is off by configuration, or closed with no reader, is no fault.
**YAML.** None: this step only reads. GenUI's `describe_data` says the same as `feed: {state, since}` (`live`, `waiting`, `stale`, `off`), the state only: never an event, a row or the tool behind it.

## Next steps

- [ADMIN_GUIDE.md section 27.2](../guides/ADMIN_GUIDE.md#272-the-mcp-client-other-servers-tools-behind-drishtis-policy): the MCP client, its policy and the SAJHA connection.
- [GENUI_GUIDE.md](../guides/GENUI_GUIDE.md): `describe_data` and the feed state.
- [USER_GUIDE.md, Live results and blotters](../guides/USER_GUIDE.md): the live-table declaration in full.

## If something goes wrong

| You see | Because | Do |
|---|---|---|
| **Feed off**, `off: MCP is off (drishti.mcp.enabled)` | the MCP client is off as shipped | start with `DRISHTI_MCP_ENABLED=true` (and `drishti.ai.enabled`) |
| **Feed off**, a setting or tool named | `streams.enabled` is false, or the tool is not on `streams.allowed-tools`, or `max-feeds` is reached | correct `streams:` in the server file |
| **Feed off**, a policy refusal | the server file restricts roles, tools or features | name `mcp-feeds` in `server-roles`, `tool-roles` or `server-features` |
| **Feed waiting** | the server is unreachable, or the tool opened no stream, or the feed closed after its linger | check the URL and the key; open the page again |
| **Feed stale** | no answer for 30 seconds | check SAJHA; the feed resumes by itself |
| the declaration is set aside | `snapshot:` and `stream:` name different feeds, or only one names one | name the same `mcp:<feed>` in both |
| the table is refused in words about 200 rows or 32 KB | the state view is above SAJHA's limit | narrow the tool's arguments, or raise `streams.limits.max_state_rows` in SAJHA |

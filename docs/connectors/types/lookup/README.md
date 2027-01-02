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
---
connector: lookup
category: built-in
summary: Live lookup of ONE id by a person who asks for it - the pack function fetches it from the outside source named in the notice, and later reads are answered from memory and a cache table in a lake, never from the web.
capabilities:
- fetch
settings:
- internal-ok
- function
- cache-lake
- cache-kind.*
- cache-table.*
- source.*
- fresh.*
- stale-max.*
- keep
- budget
- max-inflight
- memory-size
- not-found
- hosts.*
- rate.*
- max-bytes.*
- write.*
- notice.*
- note.*
auth: The person needs the lookup permission and the kind open to them; the outside source's own key, if it has one, is a setting of that source (<source>.*), read from the environment.
licence: Part of the Drishti compute module (drishti-compute); it fetches through the host's web-get function, with no client library of its own.
windows: Works the same on Windows (pure Java).
doc: docs/guides/WORLD_DATA_GUIDE.md
---
# The lookup connector

Built-in plugin `lookup` (`compute/drishti-compute/src/main/java/com/ash/drishtiplatform/framework/compute/lookup/LookupSourcePlugin.java`).
It is generic and knows nothing about news. A pack declares a connector of this plugin and routes its lookup kinds to it. The
news-and-markets pack's quotes and headlines are the first users (`QUOTE-<ticker>`, `NEWS-<name>`).

## What it reads

In the read chain of its kinds it answers from what earlier lookups fetched, never from the web. It looks in memory first, then in
its own cache table in a lake (read through the server's routing, as the cache kind `cache-kind.<kind>`). An answer younger than
`fresh.<kind>` is served as it is. An older one is served marked `STALE` with its age, but never past `stale-max.<kind>`. Otherwise it
answers empty, so the next store in the chain (a snapshot) answers. A read never throws.

The web is reached only by an explicit lookup of one id, by a person who holds the lookup permission (`POST /api/v1/lookup/{kind}/{id}`;
`GET /api/v1/lookup/offer?id=` says beforehand what is offered and why not). The pack function (`function`) runs as the pack's own code
in a compute pool. It fetches through the host's `host/web-get@1`, which holds this connector's allow-list (`hosts.<source>`) and limits
(`rate.<source>.*`). There is one fetch per id at a time, and the whole lookup has `budget` to finish. The answer goes into memory and is
written behind into the cache table. Search, lists, BI, badges, engines, exports, peers and an assistant's tool calls never fetch.

## Settings

<!-- settings:begin -->
| Setting | Type | Default | Meaning |
|---|---|---|---|
| `internal-ok` | boolean |  | **Required.** The terms acknowledgement: without true the connector does not start, and says why (the news-and-markets pack: DRISHTI_NEWS_LOOKUP_INTERNAL_OK) |
| `function` | string |  | **Required.** The pack function that looks one id up, <pack>/<name>@<version> (news-and-markets/lookup@1); it runs as the pack's own code in a compute pool |
| `cache-lake` | string |  | **Required.** The lake the host writes the looked-up documents into (newslake) |
| `cache-kind.*` | string |  | Per kind: the kind its cache table is read as through the routing (cache-kind.quote: lookup-quote) |
| `cache-table.*` | string |  | Per kind: its cache table, <domain>.<kind> of the cache lake (cache-table.quote: news.lookup-quote) |
| `source.*` | string |  | Per kind: the source its pack function asks (source.quote: quotes); the source's own settings are <source>.* (base-url, language, ...) |
| `fresh.*` | duration | `10m` | Per kind: an answer this young is served without asking again (quote 60s, news 10m) |
| `stale-max.*` | duration | `7d` | Per kind: an older answer is served marked STALE with its age, never past this (quote 1d) |
| `keep` | duration | `7d` | The stale-max of a kind that names none |
| `budget` | duration | `8s` | A whole lookup; then the person reads why not |
| `max-inflight` | int | `4` | Fetches this node runs at once (single-flight per id counts one); one more is refused in words, never queued behind a slow service |
| `memory-size` | int | `500` | Documents kept in memory on each node |
| `not-found` | duration | `10m` | An id the service does not know is not asked again for this long |
| `hosts.*` | list |  | Per source: the allow-list of host/web-get@1 (default: the host of <source>.base-url) |
| `rate.*` | string |  | rate.<source>.per-minute and .per-day (per node), rate.per-user-minute (per person) |
| `max-bytes.*` | int |  | Per source: the largest answer read (quotes 262144, news 1048576) |
| `write.*` | string |  | write.every (30s) and write.rows (50): the cache rows are written behind in one commit |
| `notice.*` | string |  | Per source: its terms, said in the notice a person reads before a lookup (after where the typed name goes) |
| `note.*` | string |  | note.off and note.offline: the line a not-held answer carries while the connector is off or offline ({id} and {name} filled in) |

Every connector also takes `source-name`, `mode.*`, `domain`, `stale-after`, `union` (docs/guides/DATA_GUIDE.md section 9).
<!-- settings:end -->

## Data structure

The connector holds no data of its own beyond what lookups fetched. Each looked-up document is kept in memory (`memory-size` per node)
and written behind (`write.every`, `write.rows`) into the cache table of its kind, `cache-table.<kind>` in the lake `cache-lake`
(such as `news.lookup-quote` in `newslake`). It is read back through the routing as `cache-kind.<kind>` (such as `lookup-quote`). A
cache row is the document the pack function returned.

## Examples

The news-and-markets pack's connector (`modules/news_and_events/packs/news-and-markets/pack.yaml`), shortened:

```yaml
news-lookup:
  plugin: lookup
  enabled: ${DRISHTI_NEWS_LOOKUP_ENABLED:false}
  kinds: [news, quote]
  settings:
    internal-ok: ${DRISHTI_NEWS_LOOKUP_INTERNAL_OK:false}
    function: news-and-markets/lookup@1
    cache-lake: newslake
    cache-kind.quote: lookup-quote
    cache-table.quote: news.lookup-quote
    source.quote: quotes
    fresh.quote: 60s
    stale-max.quote: 1d
    budget: 8s
    rate.quotes.per-minute: 30
```

Ask for one id: `POST /api/v1/lookup/quote/QUOTE-TSLA`, the command word `LOOKUP QUOTE-TSLA <GO>`, or
`python3 tools/drishti.py doctor --server <url> --lookup-probe QUOTE-TSLA`.

## Troubleshooting

| What you see | Why | What to do |
|---|---|---|
| The connector is not running, and Health says the terms are not acknowledged | `internal-ok` is not `true` | Set it (the pack: `DRISHTI_NEWS_LOOKUP_INTERNAL_OK=true`) after reading the source's terms |
| No Look up live button | The offer says why: the connector is off, the site is offline, you lack the lookup permission, or the source is paused | Read `GET /api/v1/lookup/offer?id=<id>`; grant the permission to a role in Admin → Roles |
| A lookup is refused in words | `max-inflight` lookups are running, or a `rate.*` limit is reached | Ask again later; raise the limit only within the source's terms |
| An answer is marked `STALE` | It is older than `fresh.<kind>` and no one asked again | Look it up again; past `stale-max.<kind>` it is not served at all |
| A lookup runs out of time | The source answered slower than `budget` | Check the source's host is on `hosts.<source>` and reachable |

## Security

Three switches keep it off: offline mode (the plugin is in `drishti.offline.plugins`), the connector's `enabled`, and `internal-ok`, the
terms acknowledgement. Without `internal-ok: true` the connector does not start, and says why. Before a lookup, the person reads the
notice: where the typed id goes and the source's terms (`notice.<source>`).

## See also

- [WORLD_DATA_GUIDE.md](../../../guides/WORLD_DATA_GUIDE.md), "Live lookup"
- [API_REFERENCE.md](../../../guides/API_REFERENCE.md), the lookup offer and the lookup permission

<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# news: official press releases, news and quotes, world events

For the person who keeps the news and events lake fresh. Same machinery, same commands and same daily routine as
[external/README.md](../external/README.md) (read its "daily routine", "scheduling", "when something goes wrong" and "how to check it worked"; they are
not repeated here). This page says what the three news feeds load, what is special about them, and how to run them.
Depth: [WORLD_DATA_GUIDE.md](../../../docs/guides/WORLD_DATA_GUIDE.md) sections 19 and 20.

On Linux write `python3`; on Windows `py -3.13` and `\` in paths. `PY` below stands for that interpreter.

## What it loads

| Feed | What it pulls | Lake | Tables written | Runs (local) | Licence / use |
|---|---|---|---|---|---|
| `official-news` | press releases of central banks and regulators (Fed, SEC, US Federal Register, ECB, Bank of Canada, Bank of England, OSFI, Canada Gazette) by RSS or API | `newslake` | `release-source`, `press-release` | daily 19:00 | per publisher, see below |
| `news-and-markets` | Google News headlines and Yahoo quotes with daily history, worked out by `headlines.py` and `quotes.py` | `newslake` | `quote`, `news` | daily 07:30 | **internal only** |
| `gdelt-events` | GDELT 1.0 daily event files reduced to events and tone by country and CAMEO category (about 7 MB zipped a day, streamed, never kept) | `newslake` | `event-country` | daily 04:30 | free with a citation |

Source code: `official_news.py`, `news_and_markets.py` (with its two sources `headlines.py` and `quotes.py`, and their shared reader `webread.py`), `gdelt_events.py` in this folder (`countries.json`: ISO3 to country name, Natural
Earth, public domain). The shared helpers for the public-sector feeds are in [common/](../common/README.md) (`publicsector.py`).
Each feed is declared in `config/feeds/<feed>.yaml` with a generated page `config/feeds/<feed>.md`.

## Prerequisites (once)

Python, the server jar and Java 25, and the contact in `DRISHTI_FEEDS_USER_AGENT`: exactly as in
[external/README.md](../external/README.md#prerequisites-once). No key is needed. `news-and-markets` reads the web itself with
`headlines.py` and `quotes.py`: no server is started. Their settings (address, edition, limits, aliases) are in the feed file
(`config/feeds/news-and-markets.yaml`, `options.news` and `options.quotes`; the prices' in `config/feeds/yahoo-prices.yaml`,
`options.quotes`); `DRISHTI_NEWS_URL` and `DRISHTI_YFINANCE_URL` name a mirror. Each source answers `health()` (up, or down with the reason), said at the end of a run.

## The daily routine

```text
Linux     PY tools/drishti.py feed run official-news --dry-run
          PY tools/drishti.py feed run official-news
          PY tools/drishti.py feed run gdelt-events
          PY tools/drishti.py feed run news-and-markets
Windows   py -3.13 tools\drishti.py feed run official-news --dry-run
          py -3.13 tools\drishti.py feed run official-news
          py -3.13 tools\drishti.py feed run gdelt-events
          py -3.13 tools\drishti.py feed run news-and-markets
```

Each prints a closing line (`feed ok exit=0 feed=... rows=... loaded=...`). Or all enabled feeds, news included: `feed run --all`.
Schedule them with `feed schedule --cron | --systemd | --windows`; they run at the times above.

- **A day**, **several days**, **again:** `--date 2026-11-06` and `--since 2026-10-20` as for every feed. GDELT is incremental: each run
  reads the days after the last one processed (a day's file is complete about 06:00 UTC the next morning, so the 04:30 local run
  may get yesterday); the same date again replaces it whole.
- **Offline:** `--offline` uses the download cache only.
- **Choose what is pulled:** the publishers of `official-news` are the `options.sources` of `config/feeds/official-news.yaml`; add, remove
  or mark a source `internal-only` there (a copy kept with your site's settings via `--config DIR`), not in code.

## How to check it worked

`PY tools/drishti.py feed status` (exit 1 when a feed's last run failed), `PY tools/drishti.py lake status --lake newslake` for rows per
table and date, Admin → Data loads → Feeds, and the pages of the packs (`press-release`, `event-country`, `news`, `quote`).

## When something goes wrong

The exit codes and the general table are in [external/README.md](../external/README.md#when-something-goes-wrong-exit-codes-and-fixes). Specific to news:

| You see | It means | Do this |
|---|---|---|
| a publisher's feed times out or returns nothing | that RSS source is down or moved | the other publishers still load; run again later; the closing line counts what was pulled |
| GDELT: fewer days than expected | the newest day's file is not published yet | run again after about 06:00 UTC |
| `news-and-markets`: no quotes | the web refused or timed out (the closing `health quote: down (…)` line says why) | run again later; behind a proxy, set `proxy` under `options.quotes` and `options.news`, or name a mirror in `DRISHTI_YFINANCE_URL` and `DRISHTI_NEWS_URL` |
| a screen says a quote or headlines are *not held* | the name or ticker is outside the feed's list, or the feed has not run | add it to the feed's scope (`feed run news-and-markets -- --scope MSFT,NEWS-Bitcoin`) and check that `news-feed-store` is on (as shipped; `DRISHTI_NEWS_FEED_ENABLED`) |
| exit 2 *internal-only ... committed folder* | internal data would go into the repository | load into the data folder (the default); `--internal-ok` only with `--snapshot` for an internal demo |

## Licences and internal-only data

- **Internal only, never redistributed:** Google News headlines and Yahoo quotes (`news-and-markets`); and, in `official-news`, the
  Bank of England, OSFI and the Canada Gazette Parts I and II (non-commercial or internal use without permission). They load into your own
  lakes like everything else; they must not leave your organisation.
- **Free with attribution:** ECB and Bank of Canada releases, GDELT (cite "The GDELT Project").
- **Public domain:** the Fed, the SEC and the Federal Register.
- The licence and the `internal-only` flag of each source are in its feed file, in every dated `manifest.json` and in `feed list`.

## The committed demo data (`--snapshot`)

`feed run official-news --snapshot` and `feed run gdelt-events --snapshot` keep the latest data of a live run as the packs' committed demo
data, `data/testdata/official-news/<kind>/` and `data/testdata/gdelt-events/<kind>/` (dated gzipped JSON Lines, listed in `data/testdata/testdata.yaml`);
`drishti.py lake demo` writes them into `newslake`, which the packs' connectors read. What `feed run news-and-markets` loads
(`newslake`, `news/quote` and `news/news`) is read by the pack's `news-feed-store`, on as shipped and asked before the committed snapshot.
The snapshot's quotes and headlines are captured by `drishti.py testdata capture-market` (internal use only, Yahoo and Google News terms), its lists of companies and topics
by `modules/news_and_events/packs/news-and-markets/tools/make_samples.py`. `data/testdata/README.md` has the table of every file, its rows,
source, date and refresh command.

## The two sources of news-and-markets: ids, settings, how the documents are worked out

`headlines.py` (Google News RSS) and `quotes.py` (Yahoo Finance's chart endpoint) work out the documents of the `news`, `quote` and
`price-history` kinds; `webread.py` is their shared reader (time and size limits, retries, a proxy, health). The feed loads what they
answer into the lake, and the packs' stores read it: the server never calls out. A name or ticker outside the feed's list is **not
held** until it is added to the feed's scope (`feed run news-and-markets -- --scope TSLA,NEWS-Bitcoin`; `feed run yahoo-prices --
--scope TSLA`).

**Ids.** `NEWS-<name>[@<language>-<COUNTRY>][~all]`: the name with underscores for spaces (at most 120 characters), an optional edition
(`@ja-JP`) and `~all` to switch the relevance filter off for that read. `QUOTE-<symbol>` (`PX-<symbol>` for prices): the symbol 1 to 15
letters, digits and `. ^ = -` (`QUOTE-BRK-B`, `QUOTE-^GSPC`), upper-cased. Anything else names nothing and is never sent; a symbol
Yahoo does not know (404) is not held.

**Settings.** In the feed file: `options.news` and `options.quotes` of `config/feeds/news-and-markets.yaml`, `options.quotes` of
`config/feeds/yahoo-prices.yaml`. A value may be `${NAME:default}` (the environment variable `NAME` when set).

| Setting | Source | Default | Meaning |
|---|---|---|---|
| `base-url` | both | Google News RSS search; Yahoo's chart endpoint | The address asked (`DRISHTI_NEWS_URL`, `DRISHTI_YFINANCE_URL` name a mirror) |
| `user-agent` | both | a browser-like one | The `User-Agent` header; Yahoo refuses an empty one |
| `timeout-seconds` | both | `10` | One HTTP attempt (1 to 120) |
| `max-bytes` | both | `2000000` | Largest response accepted |
| `retries`, `retry-initial`, `retry-max`, `retry-factor`, `retry-jitter` | both | `2`; `300ms`, `3s` (news), `400ms`, `4s` (quotes); `2`; `0.2` | Repeats of a request the web refused for now (a connection failure, a timeout, 429, 5xx), with a growing wait |
| `proxy` | both | the environment's | An outbound HTTP proxy (`http://` or `https://`); health names its host only |
| `cache-ttl-seconds` | both | `600` (news), `60` (quotes) | How long one run reuses an answer; `0` never |
| `cache-max-entities`, `cache-max-symbols` | news, quotes | `200`, `100` | Answers kept in one run (least recently used leave first) |
| `language`, `country` | news | `en`, `US` | The edition (`hl`, `gl`, `ceid=<country>:<language>`) |
| `query-template` | news | `{name}` | The search text; `"{name}" when:7d` narrows to the last week |
| `relevance` | news | `title` | `title`: keep headlines naming the entity or an alias; `off`: keep all |
| `allow-sources`, `deny-sources` | news | none | Comma lists of publishers (case-insensitive): only these, never these |
| `aliases.<Name_with_underscores>` | news | none | Other names of an entity, comma separated (written by the pack's `tools/make_samples.py`) |
| `max-items` | news | `10` | Headlines per entity (1 to 100) |
| `range`, `interval` | quotes | `6mo`, `1d` | History span (`1mo` … `max`) and bar size (`1m` … `3mo`; Yahoo limits intraday bars to short ranges) |
| `benchmark` | quotes | none | The symbol beta and correlation are measured against (`SPY` for the prices) |
| `id-prefix`, `kind` | both | `NEWS-`, `news`; `QUOTE-`, `quote` | The prefix of the ids and the kind written |

**How the headlines are chosen.** Each step reports what it kept and dropped, and the document carries the report (`PIPELINE`), so a
reader can see why a headline is not there.

| Step | What it does | Setting |
|---|---|---|
| fetch | `GET <base-url>?q=<query>&hl=<language>&gl=<COUNTRY>&ceid=<COUNTRY>:<language>` | `base-url`, `language`, `country`, `query-template` |
| parse | RSS 2.0 into items: title (the trailing ` - Publisher` removed), publisher, link (http or https only), time, snippet (tags removed, a repeat of the title dropped); a DOCTYPE or an entity is refused | `max-bytes` |
| relevance | keep an item only if its **title** names the entity or one of its aliases, as whole words, ignoring case and accents | `relevance`, `aliases.<Name>` |
| sources | drop a publisher on the deny list; with an allow list, keep only those | `deny-sources`, `allow-sources` |
| order | newest first; items without a usable date last | |
| duplicates | the same address, or the same normalised headline from the same publisher, is kept once (the newest) | |
| limit | at most this many | `max-items` |

`NEWS-x` and `NEWS-x~all` share one web call. A name nothing is written about is a valid document with `COUNT: 0`.

**How a quote's figures are worked out.**

| Field | From |
|---|---|
| `PRICE` | `meta.regularMarketPrice`, else the last close of the history |
| `PREVIOUS_CLOSE` | `meta.previousClose` when present; else, for daily bars, the close before the last bar; else `meta.chartPreviousClose` |
| `CHANGE`, `CHANGE_PCT` | `PRICE - PREVIOUS_CLOSE`, and that over `PREVIOUS_CLOSE` as a percent (`0.84` means 0.84 %) |
| `MARKET_STATE` | `meta.marketState` when given; else `REGULAR` when now lies in the regular trading period, `CLOSED` when not, `UNKNOWN` without one |
| `HISTORY` | one bar per timestamp; a bar without a close is skipped; dates in the exchange's time zone (`yyyy-MM-dd`, with `HH:mm` for intraday bars) |
| `DAY_RANGE`, `FIFTY_TWO_WEEK_RANGE` | the low and high as text, `188.90 – 192.30` |
| `ANALYTICS` | from `HISTORY`'s closes: the 1, 3 and 6 month and whole-period returns, the annualised volatility of the daily log returns, the largest drawdown, and beta and correlation against `benchmark` ([the analytics guide](../../../docs/guides/rupaka/GROUPINGS_AND_ANALYTICS.md#15-the-pxh-analytics)) |

A number that is not a number, or a field of the wrong type, is read as missing; an answer that is not a chart or is not JSON is an
error, never a half-empty quote.

**Health and errors.** Each source answers `health()`: `up`, or `down` with the reason, said at the end of a run. A failure that waiting
can fix is repeated (`retries`), then tried again by the run after 5, 10, 20 and 40 s; any other status (403), a response over
`max-bytes` or an unreadable answer fails at once and the run goes on with the next id (exit 2: the rest is written).

## Rate limits and caches

`pause` seconds between requests (1 to 2), three retries (2, 4, 8 s, or the server's `Retry-After`). Downloads are cached `cache-hours`
(12) in `data/datafeeds/<feed>/cache/`, so a run that broke resumes. The GDELT day files are streamed and not kept.

## Per-type guides

One page per feed with the daily command, the schedule, late and replaced days, the checks and the reference: [docs/guides/loads/README.md](../../../docs/guides/loads/README.md) ([official news](../../../docs/guides/loads/load-official-news.md), [news and quotes](../../../docs/guides/loads/load-news-and-markets.md), [GDELT events](../../../docs/guides/loads/load-gdelt-events.md)).

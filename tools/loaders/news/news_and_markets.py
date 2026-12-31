# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL.
#
# This file is the confidential and proprietary property of Ashutosh Sinha.
# Unauthorised copying, use, modification, distribution or disclosure of this
# file, via any medium, is strictly prohibited except with the express prior
# written permission of the copyright holder.
#
# See the LICENSE file in the root of this repository for the full terms.

"""Refresh the news-and-markets pack's offline snapshot: listed companies' quotes (Yahoo Finance) and headlines (Google News).

    python3 tools/drishti.py feed status news-and-markets
    python3 tools/drishti.py feed run news-and-markets --dry-run
    python3 tools/drishti.py feed run news-and-markets --snapshot             a snapshot in <data>/datafeeds/sources/news-and-markets/testdata
    python3 tools/drishti.py feed run news-and-markets --snapshot --internal-ok  replace the committed snapshot in data/testdata
    python3 tools/drishti.py feed run news-and-markets --snapshot -- quote --years 5 --scope TSLA,NVDA,NEWS-TESLA

It wraps tools/testdata/capture_market.py: the documents are worked out by the pack's two Python sources (quotes.py and
headlines.py, the news_and_events module's Python part: modules/news_and_events/python), so they have exactly the shape the pack's Sutras read; no server and no Java are needed. Their settings are the feed
file's (config/feeds/news-and-markets.yaml, options.news and options.quotes). Both sources forbid redistribution
(Yahoo's terms; headlines belong to their publishers), so they are internal only: the committed data/testdata is written only
with --internal-ok (the owner chose a committed snapshot for the offline demo machine, 2026-10-17). After a refresh into
data/testdata, run `python3 tools/drishti.py lake demo`. Guide: docs/guides/WORLD_DATA_GUIDE.md.
"""
from __future__ import annotations

import argparse
import gzip
import json
import sys
from datetime import date
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent / "common")]
import pullkit as B  # noqa: E402

sys.path.insert(0, str(B.ROOT / "tools" / "testdata"))
sys.path.insert(0, str(B.ROOT / "tools"))
import capture_market as CM  # noqa: E402

PACK = CM.PACK
COMMITTED = B.ROOT / "data" / "testdata"
RANGES = (1, 2, 5, 10)          # the history ranges the quote source accepts (years)


class Quotes(B.Source):
    name, title, pack = "quote", "Yahoo Finance quotes and daily history (quotes.py)", PACK
    url, licence = "https://finance.yahoo.com", "Yahoo terms of service: personal use, no redistribution"
    licence_url, use = "https://legal.yahoo.com/us/en/yahoo/terms/otos/index.html", B.INTERNAL
    why_internal = "Yahoo's terms forbid redistributing its prices; kept as a dated demo snapshot only"
    scope_help = "more tickers (TSLA) or quote ids (QUOTE-TSLA)"

    def ids(self, run: B.Run) -> list[str]:
        return [x if x.startswith("QUOTE-") else f"QUOTE-{x.upper()}" for x in run.scope if not x.startswith("NEWS-")]


class News(B.Source):
    name, title, pack = "news", "Google News RSS headlines (headlines.py)", PACK
    url, licence = "https://news.google.com", "Headlines and links belong to their publishers"
    licence_url, use = "https://policies.google.com/terms", B.INTERNAL
    why_internal = "the headlines belong to their publishers; shown for demonstration only"
    scope_help = "more topics or companies as news ids (NEWS-TESLA, NEWS-TESLA~all)"

    def ids(self, run: B.Run) -> list[str]:
        return [x for x in run.scope if x.startswith("NEWS-")]


SOURCES = [Quotes(), News()]


def history_range(run: B.Run) -> str:
    """--years / --since as the connector's range (the smallest it accepts that covers it): 1y, 2y, 5y, 10y, else max."""
    years = run.a.years or ((date.today().year - run.a.since + 1) if run.a.since else 1)
    return next((f"{r}y" for r in RANGES if years <= r), "max")


def snapshot_counts(testdata: Path, stamped: bool = True) -> dict:
    """kind -> (file, documents, problems): the written snapshot read back; ids unique and sorted, every document stamped."""
    out = {}
    for kind, (key, _src) in CM.KINDS.items():
        files = sorted(f for f in (testdata / PACK / kind).glob(f"{kind}.*.jsonl.gz"))     # <kind>.<YYYY-MM-DD>.jsonl.gz
        if not files:
            continue
        with gzip.open(files[-1], "rt", encoding="utf-8") as fh:
            docs = [json.loads(line) for line in fh if line.strip()]
        ids = [str(d.get(key)) for d in docs]
        problems = []
        if ids != sorted(set(ids)):
            problems.append("ids not unique and sorted")
        if stamped and any(not d.get("SNAPSHOT") for d in docs):
            problems.append("a document is not stamped as a snapshot")
        out[kind] = (files[-1], len(docs), problems)
    return out


def refresh(a, log=print) -> int:
    selected = B.pick(SOURCES, a.sources)
    if a.out:
        out = Path(a.out).expanduser().resolve()
    else:
        out = COMMITTED if a.internal_ok else B.data_dir() / "datafeeds" / "sources" / PACK / "testdata"
    B.guard_out(selected, out, a.internal_ok)
    if B.is_committed(out) and out != COMMITTED.resolve():
        raise B.Refusal(f"refused: {out} is inside the repository; the committed snapshot lives in {COMMITTED} only")
    run = B.Run(PACK, a, out, log)
    if not a.out and not a.internal_ok:
        log(f"note: quotes and headlines may not be redistributed, so the snapshot goes to {out}; --internal-ok replaces data/testdata")
    extra = {s.name: s.ids(run) for s in selected}
    if getattr(a, "offline", False) and not a.dry_run:
        raise B.Refusal("refused: offline. Quotes and headlines are read from the web; the lake keeps serving the last snapshot")
    cap = argparse.Namespace(range=history_range(run), delay=a.delay, feed_file=str(CM.FEEDS / f"{PACK}.yaml"),
                             only=",".join(s.name for s in selected), testdata=str(out), packs=str(B.ROOT / "config" / "packs"),
                             dry_run=a.dry_run, quiet=False, extra=extra, feed_run=getattr(a, "feed_run", False))
    if a.dry_run:
        log(f"dry run: {PACK}, sources {cap.only}, history {cap.range}, -> {out}" + (f", --scope adds {extra}" if any(extra.values()) else ""))
        return CM.run(cap, say=log)
    rc = CM.run(cap, say=log)
    a.skipped = cap.skipped                  # what could not be fetched: the feed's run summary says which and why
    if rc == 1:
        return 1
    man, counts = B.Manifest(PACK), snapshot_counts(out, stamped=not cap.feed_run)
    bad = []
    for s in selected:
        f, n, problems = counts.get(s.name, (None, 0, ["nothing written"]))
        where = f"{s.url} ({'quotes' if s.name == 'quote' else 'headlines'}.py)"
        man.record(s, [where], {"rows": n, "range": cap.range}, out)
        all_skipped = f is None and any(what.startswith(f"{s.name} ") for what, _ in a.skipped)     # nothing to check: already said
        bad += [f"{s.name}: {p}" for p in problems] if not (a.no_check or all_skipped) else []
        log(f"{s.name}: {n} documents in {f}")
    man.finish(out, [c[0] for c in counts.values()], sys.argv[1:], rc == 0 and not bad)
    for b in bad:
        log(f"check: {b}")
    if out == COMMITTED.resolve():
        log("next: python3 tools/drishti.py lake demo (rebuilds news/quote and news/news from the snapshot)")
    return 2 if bad else 0                   # something was captured: a ticker or name that failed is said, not a failed run


def extra_args(r: argparse.ArgumentParser) -> None:
    r.add_argument("--delay", type=float, default=2.0, help="seconds between calls, at least 2 (default 2)")


def main(argv: list[str] | None = None) -> int:
    a = B.parser("news_and_markets.py", __doc__, SOURCES, extra=extra_args).parse_args(argv)
    try:
        if a.command == "status":
            for kind, (f, n, _p) in snapshot_counts(COMMITTED).items():
                print(f"committed snapshot {kind}: {f.name}, {n} documents, {B.human(f.stat().st_size)}")
            return B.status(PACK, SOURCES, Path(a.cache) if a.cache else B.data_dir() / "datafeeds" / "sources" / "cache" / PACK,
                            "data/testdata with --internal-ok; else <data>/datafeeds/sources/news-and-markets/testdata")
        return refresh(a)
    except B.Refusal as e:
        print(e, file=sys.stderr)
        return 3


# ---------------------------------------------------------------- the feed (config/feeds/news-and-markets.yaml)

import packscript as PS  # noqa: E402


class NewsAndMarketsFeed(PS.PackFeed):
    """`drishti.py feed run news-and-markets`: listed companies' quotes (Yahoo) and headlines (Google News), INTERNAL USE ONLY,
    worked out by the pack's Python sources (quotes.py, headlines.py) and loaded into newslake.
    `--snapshot --internal-ok` replaces the committed offline snapshot in data/testdata."""
    module, pack, prog = sys.modules[__name__], PACK, "news_and_markets.py"
    data_subdir = None
    loading = False                          # True while a run pulls for the lake: those documents are not a snapshot

    def pull(self, run):
        self.loading = True
        try:
            super().pull(run)
        finally:
            self.loading = False

    def call(self, run, a) -> int:
        a.feed_run = self.loading
        return super().call(run, a)

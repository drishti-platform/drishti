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

"""The shipped feeds (config/feeds/) run against their recorded caches (tools/loaders/common/tests/fixtures/), never the network: each writes
its datasets as dated JSONL.gz under data/datafeeds/<feed>/<date>/, a re-run gives the same bytes, and the internal-only ones refuse a
committed snapshot without --internal-ok. gleif's own feed test is in test_gleif.py."""
from __future__ import annotations

import gzip
import json
import shutil
import sys
import zipfile
from datetime import date
from pathlib import Path

import pytest

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parent), str(HERE.parents[1] / "external"), str(HERE.parents[1] / "news")]
import feedbase as FB  # noqa: E402
import feedrunner as R  # noqa: E402

FX = HERE / "fixtures"
DAY = date(2026, 11, 7)


@pytest.fixture(autouse=True)
def data(tmp_path, monkeypatch):
    d = tmp_path / "data"
    monkeypatch.setenv("DRISHTI_DATA_DIR", str(d))
    sys.path.insert(0, str(HERE.parents[2] / "lake"))
    import lakeconfig                                    # an override another test leaked would send the feed's files elsewhere
    leaked = lakeconfig._OVERRIDE
    lakeconfig._OVERRIDE = ""
    try:
        yield d
    finally:
        lakeconfig._OVERRIDE = leaked


def run(name, *args, offline=True, **kw):
    logs = []
    o = R.RunOptions(business_date=DAY, load="none", offline=offline, extra_args=list(args), **kw)
    rc, entry = R.run_feed(FB.load_spec(name), o, log=logs.append)
    return rc, entry, logs


def rows(data, feed, table, day="2026-11-07"):
    with gzip.open(data / "datafeeds" / feed / day / f"{table}.{day}.jsonl.gz", "rt", encoding="utf-8") as fh:
        return [json.loads(x) for x in fh]


@pytest.mark.needs_jar
def test_us_equities_feed_from_the_recorded_cache(tmp_path, data):
    cache = tmp_path / "cache"
    shutil.copytree(FX / "us_equities", cache)
    rc, entry, logs = run("us-equities", "--cache", str(cache))
    assert rc == 0, logs
    assert {"us-company", "index-membership", "filing", "financial-fact"} <= set(entry["datasets"])
    assert {d["TICKER"] for d in rows(data, "us-equities", "us-company")} == {"AAPL", "MSFT"}
    first = (data / "datafeeds" / "us-equities" / "2026-11-07" / "us-company.2026-11-07.jsonl.gz").read_bytes()
    assert run("us-equities", "--cache", str(cache))[0] == 0
    assert (data / "datafeeds" / "us-equities" / "2026-11-07" / "us-company.2026-11-07.jsonl.gz").read_bytes() == first


@pytest.mark.needs_jar
def test_funds_feed_from_the_recorded_cache(tmp_path, data):
    cache = tmp_path / "cache"
    shutil.copytree(FX / "funds", cache)
    rc, entry, logs = run("funds", "--cache", str(cache), "--max-age", "100000")
    assert rc == 0, logs
    assert set(entry["datasets"]) == {"fund", "fund-holder", "index-funds"}
    assert {d["TICKER"] for d in rows(data, "funds", "fund")} == {"VOO", "QQQ", "DIA"}


def _market_cache(tmp_path) -> Path:
    c = tmp_path / "cache"
    (c / "ecb-fx").mkdir(parents=True)
    with zipfile.ZipFile(c / "ecb-fx" / "eurofxref-hist.zip", "w") as z:
        z.writestr("eurofxref-hist.csv", (FX / "ecb_hist.csv").read_text())
    for src, dest in (("sofr.json", "sofr/sofr.json"), ("estr.csv", "estr/estr.csv"), ("ust_2026.csv", "us-treasury/par-yield-2026.csv")):
        (c / dest).parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(FX / src, c / dest)
    return c


def test_market_data_feed_keeps_each_documents_own_date(tmp_path, data):
    rc, entry, logs = run("market_data", "--since", "2026", "--cache", str(_market_cache(tmp_path)))
    assert rc == 0, logs
    assert set(entry["datasets"]) == {"fx-spot", "ir-curve", "rate-fixing"}
    assert len(entry["dates"]) >= 1 and all(d <= "2026-11-07" for d in entry["dates"])           # dated: source (each AS_OF)
    day = entry["dates"][-1]
    man = json.loads((data / "datafeeds" / "market_data" / day / "manifest.json").read_text())
    assert man["licence"]["redistribution"] == "attribution" and all(f["rows"] > 0 for f in man["files"])


def test_market_data_has_no_snapshot(data):
    rc, entry, _ = run("market_data", snapshot=True)
    assert rc == FB.REFUSED and "synthetic" in entry["error"]


@pytest.mark.needs_jar
def test_yahoo_prices_feed_is_internal_only_and_off(tmp_path, data):
    spec = FB.load_spec("yahoo-prices")
    assert spec.internal_only and not spec.enabled
    cache = tmp_path / "cache"
    shutil.copytree(FX / "us_equities", cache)
    (cache / "prices").mkdir()
    (cache / "prices" / "PX-AAPL.json").write_text(json.dumps({"PRICE_ID": "PX-AAPL", "HISTORY": [{"DATE": "2026-11-06", "CLOSE": 1.0}]}))
    rc, entry, logs = run("yahoo-prices", "--cache", str(cache), "--scope", "AAPL")
    assert rc == 0, logs
    assert [d["PRICE_ID"] for d in rows(data, "yahoo-prices", "price-history")] == ["PX-AAPL"]
    assert entry["internalOnly"] is True
    rc, entry, _ = run("yahoo-prices", snapshot=True)
    assert rc == FB.REFUSED


@pytest.mark.needs_jar
def test_world_economy_feed_emits_each_kind_of_the_built_pack(tmp_path, data):
    """The world-economy build writes a pack whose samples are one undated <kind>.jsonl a kind; each becomes its dataset."""
    import feedbase
    spec = FB.load_spec("world-economy")
    feed = FB.feed_class(spec)(spec)
    r = feedbase.FeedRun(spec, DAY, log=lambda *_: None)
    samples = tmp_path / "samples"
    samples.mkdir()
    (samples / "party.jsonl").write_text('{"PARTY_ID": "PARTY-ARG-01", "NAME": "Union for the Homeland"}\n')
    (samples / "catalog.jsonl").write_text('{"x": 1}\n')                                      # not a dataset: left out
    feed.emit_undated(r, samples)
    files = r.finish()
    assert [(f["table"], f["rows"], f["businessDate"]) for f in files] == [("party", 1, "2026-11-07")]
    assert spec.internal_only and spec.lake == "worldlake"


@pytest.mark.needs_jar
def test_internal_only_snapshots_need_internal_ok(data):
    rc, entry, _ = run("world-economy", snapshot=True)
    assert rc == FB.REFUSED and "--internal-ok" in entry["error"]


@pytest.mark.needs_jar
def test_news_and_markets_dry_run_names_its_sources(data):
    rc, entry, logs = run("news-and-markets", dry_run=True)
    assert rc == 0 and entry["status"] == "dry-run"
    assert any("internal only" in x for x in logs)


def test_market_data_is_incremental_by_day(tmp_path, data):
    """The second run loads nothing it loaded before: only business dates after the state's last one; --since loads them again."""
    cache = _market_cache(tmp_path)
    rc, first, logs = run("market_data", "--cache", str(cache))
    assert rc == 0 and first["files"] >= 1, logs
    state = json.loads((data / "datafeeds" / "market_data" / "state.json").read_text())
    assert {d: state["datasets"][d]["last"] for d in ("fx-spot", "ir-curve", "rate-fixing")} and max(first["dates"]) in {v["last"] for v in state["datasets"].values()}
    rc, again, logs = run("market_data", "--cache", str(cache))
    assert rc == 0 and again["files"] == 0 and again["rows"] == 0, logs
    rc, back, _ = run("market_data", "--cache", str(cache), since=date(2026, 1, 1))
    assert rc == 0 and back["files"] == first["files"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


# ---- a ticker or name that cannot be fetched is skipped, the rest load (a stand-in for the web) -------------------------------------------

def _stand_in(monkeypatch, quote=None, news=None):
    """One local stand-in for both sources; `quote` and `news` map a symbol or a name to the (status, body, type) it answers instead."""
    import fakeweb
    import capture_market as CM
    quote, news = quote or (lambda s: None), news or (lambda q: None)

    class Some(fakeweb.FakeWeb):
        def quote(self, symbol):
            return quote(symbol) or super().quote(symbol)

        def news(self, q):
            return news(q) or super().news(q)

    fake = Some()
    monkeypatch.setenv("DRISHTI_YFINANCE_URL", fake.quote_url)
    monkeypatch.setenv("DRISHTI_NEWS_URL", fake.news_url)
    orig = CM.run
    monkeypatch.setattr(CM, "run", lambda a, **kw: orig(a, sleep=lambda _s: None, **kw))          # no politeness gaps against a stand-in
    monkeypatch.setattr(CM.time, "sleep", lambda _s: None)
    return fake


NOT_FOUND = (404, b'{"chart":{"result":null,"error":{"code":"Not Found","description":"No data found"}}}', "application/json")
REFUSED_403 = (403, b"no", "application/rss+xml")


@pytest.fixture
def stand_in_path():
    sys.path.insert(0, str(HERE.parents[1] / "news" / "tests"))
    sys.path.insert(0, str(HERE.parents[2] / "testdata"))


def test_a_ticker_that_fails_is_skipped_and_the_rest_load(data, monkeypatch, stand_in_path):
    fake = _stand_in(monkeypatch, quote=lambda s: NOT_FOUND if s == "MSFT" else None, news=lambda q: REFUSED_403 if "Microsoft" in q else None)
    try:
        rc, entry, logs = run("news-and-markets", offline=False)
    finally:
        fake.close()
    assert rc == 0 and entry["status"] == "ok", logs
    quotes = {d["QUOTE_ID"] for d in rows(data, "news-and-markets", "quote")}
    assert "QUOTE-AAPL" in quotes and "QUOTE-MSFT" not in quotes and len(quotes) == 19
    skipped = "\n".join(entry["skipped"])
    assert "quote QUOTE-MSFT: " in skipped and "does not know" in skipped and "news NEWS-Microsoft: " in skipped and "403" in skipped
    assert any("skipped (the rest loaded)" in x for x in logs) and any(x.startswith("  quote QUOTE-MSFT: ") for x in logs), logs


def test_what_the_feed_loads_is_not_stamped_as_the_shipped_snapshot(data, monkeypatch, stand_in_path):
    fake = _stand_in(monkeypatch)
    try:
        rc, _entry, logs = run("news-and-markets", offline=False)
    finally:
        fake.close()
    assert rc == 0, logs
    for table in ("quote", "news"):
        for d in rows(data, "news-and-markets", table):
            assert "SNAPSHOT" not in d and "SNAPSHOT_CAPTURED_AT" not in d and "SNAPSHOT" not in d["PROVENANCE"], d
            assert "snapshot" not in str(d.get("AS_OF") or d.get("FETCHED_AT")) and d["PROVENANCE"]["FEED"] and "demo lake" not in str(d), d


def test_a_whole_source_failing_still_loads_the_other(data, monkeypatch, stand_in_path):
    fake = _stand_in(monkeypatch, quote=lambda s: (403, b"no", "application/json"))
    try:
        rc, entry, logs = run("news-and-markets", offline=False)
    finally:
        fake.close()
    assert rc == 0 and set(entry["datasets"]) == {"news"}, logs
    assert sum(x.startswith("quote ") for x in entry["skipped"]) == 20


def test_every_ticker_failing_fails_the_run_and_says_why(data, monkeypatch, stand_in_path):
    fake = _stand_in(monkeypatch, quote=lambda s: (403, b"no", "application/json"), news=lambda q: REFUSED_403)
    try:
        rc, entry, logs = run("news-and-markets", offline=False)
    finally:
        fake.close()
    assert rc == FB.FAILED and "QUOTE-AAPL" in entry["error"] and "403" in entry["error"], entry


def test_yahoo_prices_skips_a_ticker_that_fails(data, monkeypatch, stand_in_path):
    fake = _stand_in(monkeypatch, quote=lambda s: NOT_FOUND if s == "MSFT" else None)
    try:
        rc, entry, logs = run("yahoo-prices", "--scope", "ACME,MSFT", offline=False)
        assert rc == 0, logs
        assert [d["QUOTE_ID"] for d in rows(data, "yahoo-prices", "price-history")] == ["PX-ACME"]
        assert entry["skipped"] and "PX-MSFT" in entry["skipped"][0]
        rc, entry, logs = run("yahoo-prices", "--scope", "MSFT", offline=False)
        assert rc == FB.FAILED and "PX-MSFT" in entry["error"], entry
    finally:
        fake.close()

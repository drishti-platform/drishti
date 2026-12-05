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

"""One live smoke per shipped feed, against its real source, for a person to run by hand (`--live`; never in a drill): a small pull into a
scratch data folder (DRISHTI_DATA_DIR under pytest's temporary folder), written as dated JSONL.gz, nothing loaded. Set
DRISHTI_FEEDS_USER_AGENT to your organisation's contact if you run them in production (the default names the owner's).

    python3 -m pytest tools/loaders/common/tests/test_live.py --live -k market-data
"""
from __future__ import annotations

import sys
from datetime import date, timedelta
from pathlib import Path

import pytest

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parent), str(HERE.parents[1] / "external"), str(HERE.parents[1] / "news")]
import feedbase as FB  # noqa: E402
import feedrunner as R  # noqa: E402

# per feed: the source's arguments that keep the smoke small (a feed not listed runs as configured)
SMALL = {
    "gleif": ["api", "--scope", "NAME:moody,CAP:5"],
    "us-equities": ["--scope", "AAPL"],
    "funds": ["--scope", "FUNDS:3,HOLDINGS:50"],
    "market-data": ["estr"],
    "world-economy": ["worldbank", "--no-imf", "--scope", "NY.GDP.MKTP.CD"],
    "news-and-markets": ["news", "--scope", "NEWS-TESLA"],
    "yahoo-prices": ["--scope", "AAPL"],
}
# per feed: options overridden as --set would, for the feeds whose selection is their options (the public-sector feeds)
SMALL_SETS = {
    "world-development": {"countries": ["CAN", "USA"], "years": 3, "indicators": [{"code": "SP.POP.TOTL", "field": "POPULATION", "unit": "persons"}]},
    "central-banks": {"history-days": 30, "series": [{"source": "boc", "code": "V39079", "bank": "BOC", "unit": "%"}]},
    "national-statistics": {"history-years": 1, "vectors": [{"vector": 2062815, "title": "Unemployment rate", "unit": "%"}]},
    "oecd": {"countries": ["CAN"], "start-period": "2026-01"},
    "official-news": {"keep-per-source": 3},
    "gdelt-events": {"backfill-days": 1, "rows-per-day": 5000},
}
# per feed: the feeds whose output it reads, run first with these options (world-economy reads WDI from world-development, its one
# fetcher: two countries, the gdp code the smoke's build needs)
BEFORE = {
    "world-economy": {"world-development": {"countries": ["IND", "USA"], "years": 3, "series-from": "", "aggregates": ["WLD"],
                                            "indicators": [{"code": "NY.GDP.MKTP.CD", "field": "GDP", "unit": "current USD"}]}},
}


@pytest.mark.live
@pytest.mark.parametrize("feed", sorted(s.name for s in FB.all_specs()))
def test_live_smoke(feed, tmp_path, monkeypatch):
    monkeypatch.setenv("DRISHTI_DATA_DIR", str(tmp_path / "data"))
    spec = FB.load_spec(feed)
    logs: list[str] = []
    for before, sets in BEFORE.get(feed, {}).items():     # a feed that reads another's output: that one first, small
        rc, _ = R.run_feed(FB.load_spec(before), R.RunOptions(business_date=date.today() - timedelta(days=1), load="none", sets=sets),
                           log=logs.append)
        assert rc == 0, "\n".join(logs[-30:])
    o = R.RunOptions(business_date=date.today() - timedelta(days=1), load="none", extra_args=SMALL.get(feed, []),
                     sets=SMALL_SETS.get(feed, {}))
    rc, entry = R.run_feed(spec, o, log=logs.append)
    assert rc == 0, "\n".join(logs[-30:])
    assert entry["files"] >= 1 and entry["rows"] > 0, entry


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

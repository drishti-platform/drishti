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
"""The Python sources against what the Java connectors answered. The committed snapshot of the news-and-markets pack
(data/testdata/news-and-markets/quote and news) was captured through the Java connectors, so every figure in it that is worked
out from other fields of the same document is a recorded answer: the Python rules must give the same, to the last digit.

    quote   ANALYTICS from HISTORY; DAY_RANGE and FIFTY_TWO_WEEK_RANGE from their lows and highs; CHANGE and CHANGE_PCT from
            PRICE and PREVIOUS_CLOSE; the order of the fields
    news    every kept headline names the entity or an alias; newest first; no duplicate; BY_SOURCE and COUNT from ITEMS; the
            steps' counts add up; the order of the fields"""
import gzip
import json
import pathlib

import pytest

import headlines as H
import quotes as Q
import webread as W

SNAPSHOT = pathlib.Path(__file__).resolve().parents[4] / "data" / "testdata" / "news-and-markets"
STAMPED = ["SNAPSHOT", "SNAPSHOT_CAPTURED_AT"]              # added by the capture, after the source's own fields


def docs(kind: str) -> list[dict]:
    files = sorted((SNAPSHOT / kind).glob(f"{kind}.*.jsonl.gz"))
    if not files:
        pytest.skip(f"NEED the committed snapshot: {SNAPSHOT / kind}")
    with gzip.open(files[-1], "rt", encoding="utf-8") as fh:
        return [json.loads(line) for line in fh if line.strip()]


def test_every_recorded_quote_has_the_figures_python_works_out():
    quotes = docs("quote")
    assert len(quotes) >= 20
    for d in quotes:
        rows = [{"date": h["DATE"], "close": h["CLOSE"]} for h in d["HISTORY"]]
        assert W.upper_snake_keys(Q.analytics(rows, None, "")) == d["ANALYTICS"], d["QUOTE_ID"]
        assert Q.shown_range(d["DAY_LOW"], d["DAY_HIGH"]) == d["DAY_RANGE"], d["QUOTE_ID"]
        assert Q.shown_range(d["FIFTY_TWO_WEEK_LOW"], d["FIFTY_TWO_WEEK_HIGH"]) == d["FIFTY_TWO_WEEK_RANGE"], d["QUOTE_ID"]
        if d["PREVIOUS_CLOSE"] is not None:
            assert d["CHANGE"] == d["PRICE"] - d["PREVIOUS_CLOSE"], d["QUOTE_ID"]
            assert d["CHANGE_PCT"] == (d["PRICE"] - d["PREVIOUS_CLOSE"]) / d["PREVIOUS_CLOSE"] * 100, d["QUOTE_ID"]
        assert list(d)[0] == "QUOTE_ID" and list(d)[-2:] == STAMPED
        assert all(list(h) == ["DATE", "OPEN", "HIGH", "LOW", "CLOSE", "VOLUME"] for h in d["HISTORY"])


def test_a_python_quote_has_the_recorded_fields_in_the_recorded_order(fake):
    mine = Q.Quotes({"base-url": fake.quote_url, "range": "1y"}).document("QUOTE-ACME")
    recorded = docs("quote")[0]
    assert list(mine) == [k for k in recorded if k not in STAMPED]
    assert list(mine["ANALYTICS"]) == list(recorded["ANALYTICS"])
    assert list(mine["PROVENANCE"]) == [k for k in recorded["PROVENANCE"] if k != "SNAPSHOT"]
    assert {k: type(v) for k, v in mine.items() if v is not None} == {k: type(recorded[k]) for k, v in mine.items() if v is not None}


def test_every_recorded_news_document_follows_the_python_steps():
    news = docs("news")
    assert len(news) >= 70
    for d in news:
        id_ = d["NEWS_ID"]
        names = d["ALIASES"] + [d["ENTITY"]]
        if d["RELEVANCE_FILTER"] == "on":
            assert all(any(H.mentions(i["TITLE"], n) for n in names) for i in d["ITEMS"]), id_
        published = [i["PUBLISHED"] for i in d["ITEMS"] if i["PUBLISHED"]]
        assert published == sorted(published, reverse=True), id_
        seen: set = set()
        counts: dict = {}
        for i in d["ITEMS"]:
            keys = ("L|" + i["LINK"], "T|" + i["SOURCE"].lower() + "|" + H.fold(i["TITLE"]))
            assert not seen.intersection(keys), id_
            seen.update(keys)
            counts[i["SOURCE"] or "(unknown)"] = counts.get(i["SOURCE"] or "(unknown)", 0) + 1
            assert i["LINK"].startswith(("https://", "http://")) and "<" not in i["SNIPPET"] and len(i["SNIPPET"]) <= 301, id_
        assert d["BY_SOURCE"] == [{"COUNT": n, "SOURCE": s} for s, n in sorted(counts.items(), key=lambda e: -e[1])], id_
        assert d["COUNT"] == len(d["ITEMS"]) == d["PIPELINE"][-1]["KEPT"], id_
        kept = d["FETCHED"]
        for step in d["PIPELINE"]:
            assert step["KEPT"] + step["DROPPED"] == kept and list(step) == ["STEP", "DROPPED", "KEPT"], id_
            kept = step["KEPT"]
        assert (d["PIPELINE"][0]["STEP"] == "relevance") == (d["RELEVANCE_FILTER"] == "on"), id_


def test_a_python_news_document_has_the_recorded_fields_in_the_recorded_order(fake):
    mine = H.Headlines({"base-url": fake.news_url}).document("NEWS-Acme")
    recorded = docs("news")[0]
    assert list(mine) == [k for k in recorded if k not in STAMPED]
    assert list(mine["ITEMS"][0]) == list(recorded["ITEMS"][0]) and list(mine["BY_SOURCE"][0]) == list(recorded["BY_SOURCE"][0])
    assert list(mine["PROVENANCE"]) == [k for k in recorded["PROVENANCE"] if k != "SNAPSHOT"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

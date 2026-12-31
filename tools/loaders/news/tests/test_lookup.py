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
"""The live lookup's Python part (modules/news_and_events/python/news_lookup/entry.py) on recorded-shape answers: the id checks, the
opener over the host call, every answer the host can give, and the same document as the feed for the same bytes. No JVM, no network."""
import io
import json
import socket
import urllib.request

import pytest

import fakeweb
import headlines as H
import quotes as Q
from news_lookup import entry as L

SETTINGS = {"news": {"base-url": "https://news.google.com/rss/search", "language": "en", "country": "US", "max-items": 15,
                     "aliases.Acme": "Acme Corp"},
            "quotes": {"base-url": "https://query1.finance.yahoo.com/v8/finance/chart", "range": "6mo", "interval": "1d"}}


@pytest.fixture()
def host():
    return fakeweb.Replay()


def look(host, kind, id_, settings=SETTINGS):
    limit = L.LIMITS[kind]["max-bytes"]
    return L.run(kind, id_, settings, L.host_opener(host.call, L.SOURCES[kind], limit))


# ---- the id checks: nothing is asked of the host for an id that cannot be looked up

@pytest.mark.parametrize("kind,id_", [("quote", "QUOTE-"), ("quote", "QUOTE-WAYTOOLONGTICKER"), ("quote", "QUOTE-A B"), ("quote", "QUOTE-$X"),
                                       ("quote", "MSFT"), ("news", "NEWS-"), ("news", "NEWS-" + "x" * 81), ("news", "Bitcoin"),
                                       ("listed-company", "CO-AAPL")])
def test_an_id_that_cannot_be_looked_up_asks_nothing(host, kind, id_):
    out = look(host, kind, id_) if kind in L.LIMITS else L.run(kind, id_, SETTINGS, host.call)
    assert out["status"] == "refused" and out["why"] and out["doc"] is None
    assert host.calls == []


def test_the_checks_accept_the_shapes_of_the_pack():
    assert L.check("quote", "QUOTE-BRK.B") is None and L.check("quote", "QUOTE-^GSPC") is None and L.check("quote", "QUOTE-EURUSD=X") is None
    assert L.check("news", "NEWS-Bitcoin") is None and L.check("news", "NEWS-" + "x" * 80) is None


# ---- a quote

def test_a_quote_is_the_pack_document_from_one_host_call(host):
    out = look(host, "quote", "QUOTE-ACME")
    assert out["status"] == "ok" and out["source"] == "quotes"
    doc = out["doc"]
    assert doc["QUOTE_ID"] == "QUOTE-ACME" and doc["SYMBOL"] == "ACME" and len(doc["HISTORY"]) == 298
    assert doc["ANALYTICS"]["VOLATILITY"] is not None and doc["ANALYTICS"]["BETA"] is None       # no benchmark set: one GET only
    assert len(host.calls) == 1
    call = host.calls[0]
    assert call["ref"] == "host/web-get@1" and call["source"] == "quotes" and call["max_bytes"] == 262_144
    assert call["url"].startswith("https://query1.finance.yahoo.com/v8/finance/chart/ACME?range=6mo&interval=1d")


def test_a_benchmark_is_a_second_host_call_and_gives_beta(host):
    settings = {**SETTINGS, "quotes": {**SETTINGS["quotes"], "benchmark": "ACME"}}
    out = look(host, "quote", "QUOTE-ACME", settings)
    assert out["status"] == "ok" and out["doc"]["ANALYTICS"]["BETA"] == pytest.approx(1.0)
    settings = {**SETTINGS, "quotes": {**SETTINGS["quotes"], "benchmark": "LONGB"}}
    host.recorded["quotes"]["LONGB"] = {"status": 200, "type": "application/json", "body": fakeweb.long_body("LONGB").decode()}
    host.calls.clear()
    assert look(host, "quote", "QUOTE-ACME", settings)["status"] == "ok" and len(host.calls) == 2


def test_a_quote_with_gaps_and_a_near_empty_answer_still_read(host):
    gaps = look(host, "quote", "QUOTE-GAPS")["doc"]
    assert gaps["PRICE"] == 191.5 and len(gaps["HISTORY"]) == 4                 # the bar without a close is left out
    thin = look(host, "quote", "QUOTE-THIN")
    assert thin["status"] == "ok" and thin["doc"]["PRICE"] == 10.125


def test_an_unknown_symbol_is_unknown_in_words(host):
    out = look(host, "quote", "QUOTE-NOPE")
    assert out["status"] == "unknown" and out["why"] == "the quote service knows no NOPE" and out["doc"] is None


@pytest.mark.parametrize("symbol,words", [("BUSY", "HTTP 503"), ("LIMITED", "HTTP 429"), ("DENIED", "HTTP 403"), ("BAD", ""),
                                          ("BIG", "larger than 262144"), ("SLOW", "did not answer within 4 s"),
                                          ("AWAY", "not on the allow-list")])
def test_every_failure_is_an_answer_in_words_never_an_exception(host, symbol, words):
    out = look(host, "quote", "QUOTE-" + symbol)
    assert out["status"] == "failed" and out["doc"] is None and words in out["why"]


def test_a_transient_status_is_tried_once_more_and_a_permanent_one_is_not(host):
    look(host, "quote", "QUOTE-BUSY")
    assert len(host.calls) == 2                                                  # 503: one retry (LIMITS retries 1)
    host.calls.clear()
    look(host, "quote", "QUOTE-DENIED")
    assert len(host.calls) == 1                                                  # 403: no retry
    host.calls.clear()
    look(host, "quote", "QUOTE-SLOW")
    assert len(host.calls) == 1                                                  # the host's refusal: no retry


# ---- headlines

def test_headlines_are_the_pack_document(host):
    out = look(host, "news", "NEWS-Acme")
    assert out["status"] == "ok" and out["source"] == "news"
    doc = out["doc"]
    assert doc["NEWS_ID"] == "NEWS-Acme" and doc["ENTITY"] == "Acme" and doc["EDITION"] == "en-US"
    assert doc["COUNT"] >= 1 and all(i["LINK"].startswith("https://") for i in doc["ITEMS"])
    assert host.calls[0]["max_bytes"] == 1_048_576 and "q=Acme" in host.calls[0]["url"]


def test_undated_repeated_and_accented_headlines(host):
    doc = look(host, "news", "NEWS-Many_Café")["doc"]
    titles = [i["TITLE"] for i in doc["ITEMS"]]
    assert len(titles) == len(set(titles)) and any("résumé" in t for t in titles)
    assert any(i["PUBLISHED"] == "" for i in doc["ITEMS"]) or doc["COUNT"] <= 15


def test_a_name_with_no_headlines_is_an_empty_answer_not_a_failure(host):
    out = look(host, "news", "NEWS-Quiet")
    assert out["status"] == "ok" and out["doc"]["COUNT"] == 0


@pytest.mark.parametrize("name,words", [("Limited", "HTTP 429"), ("Forbidden", "HTTP 403"), ("Broken", "")])
def test_headline_failures_are_words(host, name, words):
    out = look(host, "news", "NEWS-" + name)
    assert out["status"] == "failed" and words in out["why"]


# ---- the feed and the lookup: one reader, the same document for the same bytes

class _Plain:
    """An opener the feed would use (urllib's shape) over the same recorded bytes."""

    def __init__(self, host):
        self.host = host

    def __call__(self, req, timeout=None):
        rec = self.host.answer_for(req.full_url)
        return io.BytesIO(rec["body"].encode("utf-8"))


def _without_time_of_call(doc):
    d = json.loads(json.dumps(doc))
    d.get("PROVENANCE", {}).pop("CACHED_FOR", None)
    return d


def test_the_feed_and_the_lookup_give_equal_documents_for_the_same_bytes(host):
    fixed = lambda: L.datetime(2026, 12, 30, 15, 0, tzinfo=L.timezone.utc)   # noqa: E731
    for kind, id_, cls, key in (("quote", "QUOTE-ACME", Q.Quotes, "quotes"), ("news", "NEWS-Acme", H.Headlines, "news")):
        looked = L.run(kind, id_, SETTINGS, L.host_opener(host.call, L.SOURCES[kind], L.LIMITS[kind]["max-bytes"]), now=fixed)["doc"]
        fed = cls(SETTINGS[key], opener=_Plain(host), now=fixed).document(id_)
        assert _without_time_of_call(looked) == _without_time_of_call(fed)


# ---- the opener over the host call, and the pack function's row

def test_the_opener_turns_a_status_into_urllib_error_and_a_refusal_into_a_permanent_web_error(host):
    op = L.host_opener(host.call, "quotes", 1000)
    with pytest.raises(Exception) as e:
        op(urllib.request.Request("https://query1.finance.yahoo.com/v8/finance/chart/NOPE"))
    assert getattr(e.value, "code", None) == 404
    with pytest.raises(L.W.WebError) as e:
        op(urllib.request.Request("https://query1.finance.yahoo.com/v8/finance/chart/ACME"))      # over 1000 bytes: the host refuses
    assert e.value.permanent and "larger than 1000" in str(e.value)


def test_the_pack_function_answers_one_row(host):
    pa = pytest.importorskip("pyarrow")

    class Ctx:
        call = staticmethod(host.call)

    table = L.lookup(Ctx(), "quote", "QUOTE-ACME", json.dumps(SETTINGS))
    assert table.num_rows == 1 and table.column_names == ["STATUS", "DOC", "WHY", "SOURCE"]
    assert table["STATUS"][0].as_py() == "ok" and json.loads(table["DOC"][0].as_py())["SYMBOL"] == "ACME"
    bad = L.lookup(Ctx(), "quote", "QUOTE-NOPE", json.dumps(SETTINGS))
    assert bad["STATUS"][0].as_py() == "unknown" and bad["DOC"][0].as_py() == ""


def test_the_lookup_names_no_person_and_opens_no_socket(host, monkeypatch):
    def refuse(*a, **k):
        raise AssertionError("the lookup opened a socket")
    monkeypatch.setattr(socket.socket, "connect", refuse)
    out = look(host, "quote", "QUOTE-ACME")
    assert out["status"] == "ok"
    assert all(set(c) == {"ref", "url", "source", "accept", "max_bytes"} for c in host.calls)  # the id's address and limits only: no viewer


def test_the_no_network_guard_refuses_an_outside_address():
    s = socket.socket()
    try:
        with pytest.raises(OSError, match="never use the network"):
            s.connect(("192.0.2.1", 80))
    finally:
        s.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

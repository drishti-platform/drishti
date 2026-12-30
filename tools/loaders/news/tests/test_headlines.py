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
"""headlines.py against a local stand-in for Google News RSS: the five steps, the id's parts, the request, the cache, the
limits and the refusals. The cases and their expected answers are those the pack's documents have always had."""
import pytest

import headlines as H
import webread as W


def source(fake, **extra):
    s = {"base-url": fake.news_url, "timeout-seconds": "1", "retry-initial": "10ms", "retry-max": "50ms", "deny-sources": "Blog Spam",
         "aliases.Acme": "Acme Corp"}
    s.update({k.replace("_", "-") if not k.startswith("aliases") else k: v for k, v in extra.items()})
    return H.Headlines(s)


def titles(doc):
    return [i["TITLE"] for i in doc["ITEMS"]]


def test_filters_deduplicates_sorts_and_normalises(fake):
    d = source(fake).document("NEWS-Acme")
    # 7 usable items: 3 "opens new plant" (one exact duplicate, one same headline from the same publisher), 1 unrelated, 1 denied, 1 FT, 1 Guardian
    assert d["FETCHED"] == 7
    assert titles(d) == ["The wider Acme story: profits", "ACME names a new chief executive", "Acme opens new plant!"]
    first = d["ITEMS"][0]
    assert (first["SOURCE"], first["LINK"], first["PUBLISHED"]) == ("The Guardian", "https://n.example/e1", "2026-10-09 18:45 UTC")
    assert "<" not in d["ITEMS"][1]["SNIPPET"] and "&nbsp;" not in d["ITEMS"][1]["SNIPPET"]
    assert d["RELEVANCE_FILTER"] == "on" and d["COUNT"] == 3 and d["EDITION"] == "en-US" and d["ALIASES"] == ["Acme Corp"]
    assert [s["STEP"] for s in d["PIPELINE"]] == ["relevance", "sources", "duplicates", "limit"]
    assert d["PIPELINE"][0] == {"STEP": "relevance", "DROPPED": 1, "KEPT": 6}
    assert len(d["BY_SOURCE"]) == 3 and all(set(r) == {"COUNT", "SOURCE"} for r in d["BY_SOURCE"])
    assert list(d) == ["NEWS_ID", "ENTITY", "ALIASES", "EDITION", "RELEVANCE_FILTER", "COUNT", "FETCHED_AT", "ITEMS", "BY_SOURCE", "PIPELINE",
                       "FETCHED", "PROVENANCE"]
    assert list(d["PROVENANCE"]) == ["FEED", "FETCHED", "CACHED_FOR", "TERMS"] and d["PROVENANCE"]["FEED"] == "Google News RSS (127.0.0.1)"


def test_relevance_can_be_off_per_read_and_aliases_count(fake):
    p = source(fake)
    assert "Markets rally on Friday" in titles(p.document("NEWS-Acme~all"))
    assert "Why Acme shares fell" not in titles(p.document("NEWS-Acme~all"))                 # the deny list still applies
    assert titles(source(fake, query_template="Acme").document("NEWS-Zed")) == []             # the feed is about Acme, the entity is Zed
    assert titles(source(fake, query_template="Acme", **{"aliases.Zed": "Acme"}).document("NEWS-Zed"))   # an alias names the entity
    assert "Markets rally on Friday" in titles(source(fake, relevance="off").document("NEWS-Acme"))


def test_allow_list_and_max_items_apply(fake):
    p = source(fake, allow_sources="financial times,the guardian", max_items="1")
    assert titles(p.document("NEWS-Acme")) == ["The wider Acme story: profits"]


def test_the_request_is_shaped_and_encoded(fake):
    source(fake, language="de", country="DE", max_items="5").document("NEWS-Banco_Santander@es-ES")
    assert fake.last_query == "q=Banco+Santander&hl=es&gl=ES&ceid=ES%3Aes"


def test_the_result_is_cached_per_entity_for_the_ttl(fake):
    p = source(fake, cache_ttl_seconds="60")
    p.document("NEWS-Cached")
    p.document("NEWS-Cached")
    p.document("NEWS-Cached~all")                                    # a different filter, the same web call
    assert fake.calls["Cached"] == 1 and p.stats() == {"entities": 1, "webCalls": 1, "cacheHits": 2}
    none = source(fake, cache_ttl_seconds="0")
    none.document("NEWS-Uncached")
    none.document("NEWS-Uncached")
    assert fake.calls["Uncached"] == 2


def test_the_cache_is_bounded(fake):
    p = source(fake, cache_max_entities="2")
    for name in ("B1", "B2", "B3"):
        p.document("NEWS-" + name)
    assert p.stats()["entities"] == 2
    p.purge()
    assert p.stats()["entities"] == 0


def test_an_xxe_attempt_is_refused_and_reads_nothing(fake):
    p = source(fake)
    with pytest.raises(OSError, match="not a readable RSS"):
        p.document("NEWS-Evil")
    assert p.health()["status"] == "down"


def test_an_oversized_body_is_refused_without_retry(fake):
    with pytest.raises(OSError, match="larger than max-bytes"):
        source(fake, max_bytes="100000").document("NEWS-Huge")
    assert fake.calls["Huge"] == 1


def test_a_slow_response_times_out_then_retries(fake):
    p = source(fake, retries="1")
    with pytest.raises(OSError, match="timed out"):
        p.document("NEWS-Slow")
    assert fake.calls["Slow"] == 2 and p.health()["status"] == "down"


def test_a_server_error_is_retried_and_then_succeeds(fake):
    p = source(fake, retries="2")
    assert titles(p.document("NEWS-Flaky"))
    assert fake.calls["Flaky"] == 3 and p.health()["status"] == "up"
    assert titles(source(fake, retries="1").document("NEWS-Limited"))        # one 429 then ok


def test_a_server_that_keeps_failing_reports_down_until_it_recovers(fake):
    p = source(fake, retries="0", cache_ttl_seconds="60")
    with pytest.raises(OSError, match="HTTP 403"):
        p.document("NEWS-Forbidden")
    h = p.health()
    assert h["status"] == "down" and h["note"].startswith("HTTP 403") and h["address"] == "127.0.0.1"
    assert fake.calls["Forbidden"] == 1                              # a 403 is not repeated
    p.document("NEWS-Acme")
    assert p.health()["status"] == "up" and "note" not in p.health()


def test_an_older_answer_is_served_when_the_web_fails(fake):
    p = source(fake, retries="0", cache_ttl_seconds="0")
    before = p.document("NEWS-Later")
    p.address = lambda q: fake.news_url + "?q=Forbidden"            # the web now refuses
    after = p.document("NEWS-Later")
    assert titles(after) == titles(before) and p.health()["status"] == "down"


def test_garbage_is_an_error_not_an_empty_answer(fake):
    with pytest.raises(OSError, match="not a readable RSS"):
        source(fake, retries="0").document("NEWS-Broken")


def test_an_id_of_another_kind_or_no_name_is_not_held(fake):
    p = source(fake)
    assert p.document("OTHER-1") is None and p.document("NEWS-") is None and p.document("NEWS-___") is None
    assert p.document("NEWS-" + "x" * 121) is None and p.document("news-Acme") is not None


def test_bad_settings_fail_at_start_with_their_name(fake):
    for key, value in (("base-url", "ftp://x"), ("max-items", "0"), ("relevance", "maybe"), ("retry-initial", "soon"), ("proxy", "socks://x")):
        with pytest.raises(W.SettingsError, match=key):
            H.Headlines({"base-url": fake.news_url, key: value})


def test_health_is_up_before_the_first_call_and_never_names_a_proxy_user(fake):
    p = H.Headlines({"base-url": fake.news_url, "proxy": "http://someone:secret@proxy.example:3128"})
    h = p.health()
    assert h["status"] == "up" and h["proxy"] == "proxy.example" and "secret" not in str(h)


def test_text_rules():
    assert H.fold("Société  Générale!") == "societe generale" and H.mentions("The ACME-plant opens", "acme plant")
    assert not H.mentions("Acmes plant", "Acme") and not H.mentions("anything", "  ")
    assert H.clean("<b>a</b>&nbsp;&lt;i&gt;b&lt;/i&gt; &amp; c") == "a b & c"
    assert W.upper_snake("fiftyTwoWeekLow") == "FIFTY_TWO_WEEK_LOW" and W.upper_snake("return1m") == "RETURN_1M"
    assert W.upper_snake("ALREADY_SO") == "ALREADY_SO" and W.upper_snake("_meta") == "_meta" and W.upper_snake("bySource") == "BY_SOURCE"
    assert W.url_encode("a b~c*d/é") == "a+b%7Ec*d%2F%C3%A9"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

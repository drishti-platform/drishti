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
"""quotes.py against a local stand-in for Yahoo's chart endpoint: the quote, the history, the figures, the cache, the limits and
the refusals. The cases and their expected answers are those the pack's documents have always had."""
import math
from datetime import date, timedelta

import pytest

import quotes as Q
import webread as W


def source(fake, **extra):
    s = {"base-url": fake.quote_url, "timeout-seconds": "1", "retry-initial": "10ms", "retry-max": "50ms"}
    s.update({k.replace("_", "-"): v for k, v in extra.items()})
    return Q.Quotes(s)


def history(closes):
    start = date(2026, 1, 2)
    return [{"date": str(start + timedelta(days=i)), "close": c} for i, c in enumerate(closes)]


def test_a_quote_and_its_history_are_parsed(fake):
    d = source(fake, range="1mo").document("QUOTE-acme")
    assert (d["QUOTE_ID"], d["NAME"], d["EXCHANGE"], d["SYMBOL"]) == ("QUOTE-ACME", "ACME Corporation", "NasdaqGS", "ACME")
    assert d["PRICE"] == 191.5 and d["PREVIOUS_CLOSE"] == 189.0 and d["CHANGE"] == 2.5       # the bar before, not the chart's range start
    assert 1.32 < d["CHANGE_PCT"] < 1.33
    assert d["DAY_RANGE"] == "188.90 – 192.30" and d["FIFTY_TWO_WEEK_RANGE"] == "140.10 – 199.60"
    assert d["VOLUME"] == 51234567 and d["MARKET_CAP"] is None and d["MARKET_STATE"] == "CLOSED"
    assert len(d["HISTORY"]) == 4 and d["HISTORY"][3]["CLOSE"] == 191.5                      # the bar without a close is skipped
    assert d["HISTORY"][0] == {"DATE": "2026-09-21", "OPEN": 180.0, "HIGH": 183.0, "LOW": 179.0, "CLOSE": 182.0, "VOLUME": 1000.0}
    assert d["AS_OF"] == "2026-09-25 10:13 America/New_York" and d["HISTORY_RANGE"] == "1mo" and d["INTERVAL"] == "1d"
    assert fake.last_query == "range=1mo&interval=1d"
    assert list(d) == ["QUOTE_ID", "SYMBOL", "NAME", "EXCHANGE", "CURRENCY", "INSTRUMENT_TYPE", "PRICE", "PREVIOUS_CLOSE", "CHANGE", "CHANGE_PCT",
                       "DAY_LOW", "DAY_HIGH", "FIFTY_TWO_WEEK_LOW", "FIFTY_TWO_WEEK_HIGH", "VOLUME", "MARKET_CAP", "MARKET_STATE", "AS_OF",
                       "HISTORY", "DAY_RANGE", "FIFTY_TWO_WEEK_RANGE", "HISTORY_RANGE", "INTERVAL", "ANALYTICS", "PROVENANCE"]
    assert list(d["ANALYTICS"]) == ["OBSERVATIONS", "RETURN_1M", "RETURN_3M", "RETURN_6M", "RETURN_PERIOD", "VOLATILITY", "MAX_DRAWDOWN",
                                    "BENCHMARK", "BETA", "CORRELATION"]
    assert list(d["PROVENANCE"]) == ["FEED", "FETCHED", "CACHED_FOR", "TERMS"] and d["PROVENANCE"]["FETCHED"].endswith("Z")


def test_another_prefix_kind_and_a_benchmark(fake):
    p = source(fake, id_prefix="PX-", kind="price-history", benchmark="spy", range="1y")
    d = p.document("PX-ACME")
    assert d["QUOTE_ID"] == "PX-ACME" and d["ANALYTICS"]["BENCHMARK"] == "SPY" and d["ANALYTICS"]["BETA"] is None   # four common dates
    assert fake.calls["SPY"] == 1 and p.settings.kind == "price-history"
    assert source(fake, benchmark="not a symbol!").settings.benchmark == ""


def test_an_unknown_symbol_is_not_held_and_health_stays_up(fake):
    p = source(fake)
    assert p.document("QUOTE-NOPE") is None and p.document("QUOTE-NOPE") is None
    assert fake.calls["NOPE"] == 1 and p.health()["status"] == "up"                         # the "no" is remembered too
    assert p.document("QUOTE-bad symbol!") is None and p.document("OTHER-1") is None         # never sent to Yahoo


def test_bad_json_an_odd_shape_and_an_oversized_body_are_errors(fake):
    p = source(fake, max_bytes="100000", retries="0")
    with pytest.raises(OSError, match="not readable JSON"):
        p.document("QUOTE-BAD")
    assert p.health()["status"] == "down"
    with pytest.raises(OSError, match="not a Yahoo chart answer"):
        p.document("QUOTE-ODD")
    with pytest.raises(OSError, match="larger than max-bytes"):
        p.document("QUOTE-BIG")
    assert fake.calls["BIG"] == 1


def test_a_slow_response_times_out_then_retries(fake):
    with pytest.raises(OSError, match="timed out"):
        source(fake, retries="1").document("QUOTE-SLOW")
    assert fake.calls["SLOW"] == 2


def test_server_errors_and_rate_limits_are_retried_a_client_error_is_not(fake):
    p = source(fake, retries="2")
    assert p.document("QUOTE-FLAKY")["PRICE"] == 191.5 and fake.calls["FLAKY"] == 3
    assert source(fake, retries="1").document("QUOTE-LIMITED")["PRICE"] == 191.5
    with pytest.raises(OSError, match="HTTP 403"):
        p.document("QUOTE-DENIED")
    assert fake.calls["DENIED"] == 1


def test_the_cache_is_per_symbol_timed_and_bounded(fake):
    p = source(fake, cache_ttl_seconds="60", cache_max_symbols="2")
    p.document("QUOTE-C1")
    p.document("QUOTE-C1")
    assert fake.calls["C1"] == 1
    p.document("QUOTE-C2")
    p.document("QUOTE-C3")
    assert p.stats()["symbols"] == 2
    none = source(fake, cache_ttl_seconds="0")
    none.document("QUOTE-C4")
    none.document("QUOTE-C4")
    assert fake.calls["C4"] == 2


def test_bad_settings_fail_at_start_with_their_name(fake):
    for key, value in (("range", "forever"), ("interval", "3s"), ("base-url", "file:///etc"), ("cache-max-symbols", "many")):
        with pytest.raises(W.SettingsError, match=key):
            Q.Quotes({"base-url": fake.quote_url, key: value})


def test_returns_volatility_and_drawdown_from_the_closes():
    c = [100.0 + i for i in range(130)]                      # a steady rise: 100 to 229
    c[60] = 80.0                                             # one fall: from 159's high to 80
    a = Q.analytics(history(c), None, "")
    assert a["observations"] == 130 and a["beta"] is None and a["volatility"] > 0
    assert a["return1m"] == pytest.approx(229.0 / 208 - 1, abs=1e-6) and a["return6m"] == pytest.approx(229.0 / 103 - 1, abs=1e-6)
    assert a["returnPeriod"] == pytest.approx(1.29, abs=1e-6) and a["maxDrawdown"] == pytest.approx(80.0 / 159 - 1, abs=1e-6)


def test_beta_is_the_covariance_over_the_benchmarks_variance():
    bench, twice = [100.0], [50.0]
    for i in range(1, 40):
        r = (-0.01 if i % 3 == 0 else 0.008) + (i % 7) * 0.001
        bench.append(bench[-1] * math.exp(r))
        twice.append(twice[-1] * math.exp(2 * r))            # twice the benchmark's log return every day
    a = Q.analytics(history(twice), history(bench), "SPY")
    assert a["beta"] == pytest.approx(2.0, abs=1e-5) and a["correlation"] == pytest.approx(1.0, abs=1e-5)
    assert a["benchmark"] == "SPY" and a["return3m"] is None  # forty closes: no three-month return
    assert Q.analytics([], None, None) == {"observations": 0, "return1m": None, "return3m": None, "return6m": None, "returnPeriod": None,
                                           "volatility": None, "maxDrawdown": None, "benchmark": "", "beta": None, "correlation": None}


def test_odd_answers_are_read_defensively():
    now = Q.datetime(2026, 9, 25, tzinfo=Q.timezone.utc)
    with pytest.raises(OSError, match="no chart result"):
        Q.parse_chart(b'{"chart":{"result":[]}}', "1d", now)
    with pytest.raises(OSError, match="Yahoo says: busy"):
        Q.parse_chart(b'{"chart":{"error":{"code":"Busy","description":"busy"}}}', "1d", now)
    with pytest.raises(Q.UnknownSymbol):
        Q.parse_chart(b'{"chart":{"error":{"code":"not found"}}}', "1d", now)
    with pytest.raises(OSError, match="no price"):
        Q.parse_chart(b'{"chart":{"result":[{"meta":{"symbol":"X"}}]}}', "1d", now)
    with pytest.raises(OSError, match="not readable JSON"):
        Q.parse_chart(b'{"chart":{"result":[{"meta":{"regularMarketPrice":NaN}}]}}', "1d", now)
    q = Q.parse_chart(b'{"chart":{"result":[{"meta":{"regularMarketPrice":"12","shortName":"S","marketState":"PRE"},"timestamp":[60,"x",120.5],'
                      b'"indicators":{"quote":[{"close":[1.5,2.5,3.5]}]}}]}}', "5m", now)
    assert q["price"] == 1.5 and q["name"] == "S" and q["marketState"] == "PRE" and q["previousClose"] is None and q["change"] is None
    assert q["history"] == [{"date": "1970-01-01 00:01", "open": None, "high": None, "low": None, "close": 1.5, "volume": None}]
    assert q["asOf"] == "" and Q.shown_range(48.925, None) == "" and Q.shown_range(48.925, 49.345) == "48.93 – 49.35"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

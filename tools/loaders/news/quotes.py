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
"""The quote and price history of a listed symbol from Yahoo Finance's public chart endpoint (no key): the quote kind of the
news-and-markets pack and the price-history kind of the us-equities pack, worked out when asked.

    from quotes import Quotes
    source = Quotes(settings)                    # the pack's connector settings (pack.yaml, connectors.yfinance.settings)
    doc = source.document("QUOTE-AAPL")          # the document the pack's Sutras read; None for a symbol Yahoo does not know
    source.health()                              # up or down, since when, why

The answer is read defensively: every field is optional, a number that is not a number is a missing number, and an answer of
another shape is an error, never a half-empty quote. From the daily closes the document also carries (ANALYTICS):

    RETURN_1M, RETURN_3M, RETURN_6M   the simple return over the last 21, 63 and 126 trading days (empty when the history is shorter)
    RETURN_PERIOD                     over the whole history
    VOLATILITY                        the standard deviation of the daily log returns, annualised by the square root of 252
    MAX_DRAWDOWN                      the largest fall from a running high to a later close, as a negative fraction
    BETA, CORRELATION                 against the benchmark's closes on the same dates (setting benchmark); empty without one
                                      or with 20 common dates or fewer

Unofficial and restricted: the endpoint is not a supported API and Yahoo's terms limit its use. Internal demonstration only,
never production or redistribution; nothing runs until a person runs the feed with the network allowed."""
from __future__ import annotations

import json
import math
import re
import threading
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from decimal import ROUND_HALF_UP, Decimal

import webread as W

SOURCE = "yfinance"
RANGES = ("1d", "5d", "1mo", "3mo", "6mo", "1y", "2y", "5y", "10y", "ytd", "max")
INTERVALS = ("1m", "2m", "5m", "15m", "30m", "60m", "90m", "1h", "1d", "5d", "1wk", "1mo", "3mo")
YEAR_DAYS, MIN_COMMON = 252, 20
_SYMBOL = re.compile(r"[A-Za-z0-9.^=\-]{1,15}")


class UnknownSymbol(OSError):
    """Yahoo does not know the symbol."""


@dataclass(frozen=True)
class Settings:
    base_url: str
    range: str
    interval: str
    timeout: int
    cache_ttl: int
    cache_max: int
    max_bytes: int
    user_agent: str
    retries: int
    id_prefix: str
    kind: str
    source_name: str
    benchmark: str

    @staticmethod
    def of(s: dict) -> "Settings":
        base = W.http_address(s, SOURCE, "https://query1.finance.yahoo.com/v8/finance/chart")
        rng, interval = W.pick(s, "range", "6mo"), W.pick(s, "interval", "1d")
        if rng not in RANGES:
            raise W.SettingsError(f"yfinance: range must be one of {sorted(RANGES)}, not {rng}")
        if interval not in INTERVALS:
            raise W.SettingsError(f"yfinance: interval must be one of {sorted(INTERVALS)}, not {interval}")
        bench = str(s.get("benchmark") or "").strip()
        return Settings(
            base[:-1] if base.endswith("/") else base, rng, interval, W.whole(s, SOURCE, "timeout-seconds", 10, 1, 120),
            W.whole(s, SOURCE, "cache-ttl-seconds", 60, 0, 86400), W.whole(s, SOURCE, "cache-max-symbols", 100, 1, 100000),
            W.whole(s, SOURCE, "max-bytes", 2_000_000, 1000, 50_000_000),
            W.pick(s, "user-agent", "Mozilla/5.0 (compatible; drishti-yfinance-connector)"), W.whole(s, SOURCE, "retries", 2, 0, 10),
            W.pick(s, "id-prefix", "QUOTE-"), W.pick(s, "kind", "quote"), W.pick(s, "source-name", "yfinance"),
            bench.upper() if _SYMBOL.fullmatch(bench) else "")


# ---------------------------------------------------------------- Yahoo's chart answer

def _num(node, field: str) -> float | None:
    return _number(node.get(field)) if isinstance(node, dict) else None


def _number(v) -> float | None:
    return float(v) if isinstance(v, (int, float)) and not isinstance(v, bool) and math.isfinite(v) else None


def _at(arr, i: int) -> float | None:
    return _number(arr[i]) if isinstance(arr, list) and i < len(arr) else None


def _whole(v, default: int = 0) -> int:
    if isinstance(v, bool):
        return default
    if isinstance(v, (int, float)) and math.isfinite(v):
        return int(v)
    try:
        return int(str(v).strip()) if isinstance(v, str) else default
    except ValueError:
        return default


def _text(v, default: str = "") -> str:
    """A value as text: absent or null gives the default, a list or an object nothing."""
    if v is None:
        return default
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, (dict, list)):
        return ""
    return str(v)


def _reject(token: str):
    raise ValueError(f"not a JSON number: {token}")


def _local(epoch: int, offset: int) -> datetime:
    return datetime.fromtimestamp(epoch, timezone(timedelta(seconds=offset)))


def parse_chart(body: bytes, interval: str, now: datetime) -> dict:
    """The quote (camelCase keys, `history` oldest first) of a chart answer; UnknownSymbol when Yahoo says Not Found."""
    try:
        root = json.loads(body.decode("utf-8"), parse_constant=_reject)
    except (ValueError, UnicodeDecodeError) as e:
        raise OSError(f"the response is not readable JSON: {type(e).__name__}") from None
    chart = root.get("chart") if isinstance(root, dict) else None
    if not isinstance(chart, dict):
        raise OSError("the response is not a Yahoo chart answer")
    err = chart.get("error")
    if isinstance(err, dict):
        code = _text(err.get("code"))
        desc = _text(err.get("description"), code)
        if code.lower() == "not found":
            raise UnknownSymbol(desc)
        raise OSError(f"Yahoo says: {desc}")
    result = chart.get("result")
    if not isinstance(result, list) or not result or not isinstance(result[0], dict) or not isinstance(result[0].get("meta"), dict):
        raise OSError("the response holds no chart result")
    r = result[0]
    meta = r["meta"]
    offset = _whole(meta.get("gmtoffset"))
    history = _history(r, interval, offset)
    price = _num(meta, "regularMarketPrice")
    if price is None and history:
        price = history[-1]["close"]
    if price is None:
        raise OSError("the response holds no price")
    previous = _num(meta, "previousClose")
    if previous is None and interval == "1d" and len(history) >= 2:
        previous = history[-2]["close"]
    if previous is None:
        previous = _num(meta, "chartPreviousClose")
    t = _whole(meta.get("regularMarketTime"))
    return {
        "symbol": _text(meta.get("symbol")), "name": _text(meta.get("longName"), _text(meta.get("shortName"))),
        "exchange": _text(meta.get("fullExchangeName"), _text(meta.get("exchangeName"))), "currency": _text(meta.get("currency")),
        "instrumentType": _text(meta.get("instrumentType")), "price": price, "previousClose": previous,
        "change": None if previous is None else price - previous,
        "changePct": None if previous is None or previous == 0 else (price - previous) / previous * 100,
        "dayLow": _num(meta, "regularMarketDayLow"), "dayHigh": _num(meta, "regularMarketDayHigh"),
        "fiftyTwoWeekLow": _num(meta, "fiftyTwoWeekLow"), "fiftyTwoWeekHigh": _num(meta, "fiftyTwoWeekHigh"),
        "volume": _num(meta, "regularMarketVolume"), "marketCap": _num(meta, "marketCap"), "marketState": _market_state(meta, now),
        "asOf": "" if t == 0 else _local(t, offset).strftime("%Y-%m-%d %H:%M") + " " + _text(meta.get("exchangeTimezoneName")),
        "history": history,
    }


def _history(r: dict, interval: str, offset: int) -> list[dict]:
    ts = r.get("timestamp")
    if not isinstance(ts, list):
        return []
    quotes = (r.get("indicators") or {}).get("quote") if isinstance(r.get("indicators"), dict) else None
    quote = quotes[0] if isinstance(quotes, list) and quotes and isinstance(quotes[0], dict) else {}
    daily = interval.endswith(("d", "wk", "mo"))
    out = []
    for i, stamp in enumerate(ts):
        close = _at(quote.get("close"), i)
        whole = isinstance(stamp, int) and not isinstance(stamp, bool) or isinstance(stamp, float) and stamp.is_integer()
        if close is None or not whole:
            continue                                              # a bar without a close (a holiday, a gap) is skipped
        out.append({"date": _local(int(stamp), offset).strftime("%Y-%m-%d" if daily else "%Y-%m-%d %H:%M"),
                    "open": _at(quote.get("open"), i), "high": _at(quote.get("high"), i), "low": _at(quote.get("low"), i),
                    "close": close, "volume": _at(quote.get("volume"), i)})
    return out


def _market_state(meta: dict, now: datetime) -> str:
    given = _text(meta.get("marketState"))
    if given:
        return given
    period = meta.get("currentTradingPeriod")
    regular = period.get("regular") if isinstance(period, dict) and isinstance(period.get("regular"), dict) else {}
    start, end = _whole(regular.get("start")), _whole(regular.get("end"))
    if start == 0 or end == 0:
        return "UNKNOWN"
    return "REGULAR" if start <= int(now.timestamp()) < end else "CLOSED"


# ---------------------------------------------------------------- returns, volatility and beta

def _round(v: float) -> float:
    return math.floor(v * 1e6 + 0.5) / 1e6


def _closes(rows) -> dict[str, float]:
    """date (its first ten characters) -> close, in date order; rows without a date or a positive close are left out."""
    out = {}
    for row in rows or []:
        d, v = row.get("date"), row.get("close")
        if d is not None and isinstance(v, (int, float)) and not isinstance(v, bool) and v > 0:
            out[str(d)[:10]] = float(v)
    return dict(sorted(out.items()))


def _log_returns(c: list[float]) -> list[float]:
    return [math.log(c[i] / c[i - 1]) for i in range(1, len(c))]


def _covariance(x: list[float], y: list[float]) -> float:
    """The sample covariance (n - 1); the variance when both are the same."""
    n = min(len(x), len(y))
    if n < 2:
        return 0.0
    mx, my = sum(x[:n]) / n, sum(y[:n]) / n
    return sum((x[i] - mx) * (y[i] - my) for i in range(n)) / (n - 1)


def _back(c: list[float], days: int) -> float | None:
    return None if len(c) <= days else _round(c[-1] / c[-1 - days] - 1)


def analytics(history, benchmark, benchmark_symbol: str | None) -> dict:
    """The figures of the module's text from `history` (rows of date and close), and of it against `benchmark` (or None)."""
    px = _closes(history)
    c = list(px.values())
    r = _log_returns(c)
    high, worst = -math.inf, 0.0
    for x in c:
        high = max(high, x)
        worst = min(worst, x / high - 1)
    beta = corr = None
    if benchmark is not None:
        bx = _closes(benchmark)
        common = [d for d in px if d in bx]
        if len(common) > MIN_COMMON:
            ra, rb = _log_returns([px[d] for d in common]), _log_returns([bx[d] for d in common])
            va, vb, cov = _covariance(ra, ra), _covariance(rb, rb), _covariance(ra, rb)
            beta = None if vb == 0 else _round(cov / vb)
            corr = None if vb == 0 or va == 0 else _round(cov / math.sqrt(va * vb))
    return {"observations": len(c), "return1m": _back(c, 21), "return3m": _back(c, 63), "return6m": _back(c, 126),
            "returnPeriod": None if len(c) < 2 else _round(c[-1] / c[0] - 1),
            "volatility": None if len(r) < 2 else _round(math.sqrt(_covariance(r, r)) * math.sqrt(YEAR_DAYS)),
            "maxDrawdown": _round(worst) if c else None, "benchmark": benchmark_symbol or "", "beta": beta, "correlation": corr}


def shown_range(low, high) -> str:
    """Low and high as "355.64 – 359.50"; empty when either is missing. Each is rounded from its shortest decimal form, halves
    up (48.925 shows as 48.93), which is how the lake's captured quotes were written."""
    if not all(isinstance(v, (int, float)) and not isinstance(v, bool) for v in (low, high)):
        return ""
    return " – ".join(str(Decimal(repr(float(v))).quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)) for v in (low, high))


# ---------------------------------------------------------------- the source

class Quotes:
    """A symbol's quote, read from the web when asked and kept for cache-ttl-seconds; a symbol Yahoo does not know is
    remembered as unknown for that time, and an older answer is served when the web fails. `opener` and `sleep` are for tests."""

    def __init__(self, settings: dict | None = None, opener=None, sleep=None, now=lambda: datetime.now(timezone.utc)):
        raw = {str(k): v for k, v in (settings or {}).items()}
        self.settings = Settings.of(raw)
        s = self.settings
        kw = {"sleep": sleep} if sleep else {}
        self.web = W.Web(SOURCE, raw, "application/json", s.timeout, s.max_bytes, s.user_agent, s.retries, ("400ms", "4s"),
                         opener=opener, **kw)
        self.cache = W.Cache(s.cache_max, s.cache_ttl)
        self._health = W.Health(s.base_url, self.web.proxy)
        self._lock = threading.RLock()
        self.now = now
        self.cache_hits = self.web_calls = 0
        self.last_update: datetime | None = None

    def symbol(self, id_: str) -> str | None:
        """The symbol an id names (QUOTE-aapl gives AAPL); None when the id is not one of ours."""
        prefix = self.settings.id_prefix
        if id_[:len(prefix)].lower() != prefix.lower():
            return None
        symbol = id_[len(prefix):].strip()
        return symbol.upper() if _SYMBOL.fullmatch(symbol) else None

    def _results(self, symbol: str) -> tuple[dict | None, datetime]:
        s = self.settings
        with self._lock:
            held = self.cache.get(symbol)
            if held and held[1]:
                self.cache_hits += 1
                return held[0]
            self.web_calls += 1
            try:
                try:
                    body = self.web.get(f"{s.base_url}/{W.url_encode(symbol)}?range={s.range}&interval={s.interval}")
                    got = (parse_chart(body, s.interval, self.now()), self.now())
                except UnknownSymbol:
                    got = (None, self.now())                      # remembered: asking again would only repeat the answer
                except W.WebError as e:
                    if e.status != 404:
                        raise
                    got = (None, self.now())
            except OSError as e:
                self._health.down(str(e))
                if held:
                    return held[0]
                raise
            self.cache.put(symbol, got)
            self.last_update = got[1]
            self._health.up()
            return got

    def document(self, id_: str) -> dict | None:
        symbol = self.symbol(id_)
        if symbol is None:
            return None
        s = self.settings
        quote, at = self._results(symbol)
        if quote is None:
            return None
        bench = None
        if s.benchmark == symbol:
            bench = quote["history"]
        elif s.benchmark:
            try:
                other = self._results(s.benchmark)[0]
                bench = other["history"] if other else None
            except OSError:
                bench = None                                      # the figures without beta: the page still opens
        doc = {"quoteId": s.id_prefix + symbol, **quote,
               "dayRange": shown_range(quote["dayLow"], quote["dayHigh"]),
               "fiftyTwoWeekRange": shown_range(quote["fiftyTwoWeekLow"], quote["fiftyTwoWeekHigh"]),
               "historyRange": s.range, "interval": s.interval, "analytics": analytics(quote["history"], bench, s.benchmark),
               "provenance": {"feed": "Yahoo Finance public chart endpoint (unofficial)",
                              "fetched": at.astimezone(timezone.utc).isoformat().replace("+00:00", "Z"), "cachedFor": f"{s.cache_ttl} s",
                              "terms": "Sample and internal demonstration use only; not for production or redistribution"}}
        return W.upper_snake_keys(doc)

    def health(self) -> dict:
        return self._health.to_dict()

    def stats(self) -> dict:
        return {"symbols": len(self.cache), "webCalls": self.web_calls, "cacheHits": self.cache_hits}

    def purge(self) -> None:
        self.cache.clear()

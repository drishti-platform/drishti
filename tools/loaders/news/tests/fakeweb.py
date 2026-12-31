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
"""Local stand-ins for Google News RSS and Yahoo's chart endpoint, so no test ever leaves the machine. What is asked decides
the answer, and the calls are counted so a test can see the cache and the retries work.

    news    Acme a normal feed (duplicates, a publisher to deny, items that do not name the entity), Evil an XXE attempt, Huge
            a body over the limit, Slow a response slower than the timeout, Flaky two 503s then a feed, Limited one 429 then
            a feed, Forbidden a 403, Broken text that is not XML
            Many forty headlines of twelve publishers (some undated, some repeated, accents in the names)
    quotes  ACME a quote with five daily bars (one without a close), NOPE Yahoo's not-found (HTTP 404), BAD text that is not
            JSON, ODD JSON of another shape, BIG a body over the limit, SLOW, FLAKY, LIMITED and DENIED as above; LONG and SPY
            three hundred daily bars each (enough for every figure, and for beta of one against the other), THIN an answer
            with almost nothing in it

The long answers are made by a fixed rule, never by chance: the same bytes on every run and for every reader."""
from __future__ import annotations

import threading
import time
import urllib.parse
from collections import Counter
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

SLOW_SECONDS = 2.0


def _esc(s: str) -> str:
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def _item(title: str, link: str, date: str, source: str, description: str) -> str:
    return (f"<item><title>{_esc(title)} - {_esc(source)}</title><link>{_esc(link)}</link><pubDate>{date}</pubDate><description>"
            f"{_esc(description)}</description><source url=\"https://{source.lower().replace(' ', '-')}.example\">{_esc(source)}</source></item>")


def news_feed(name: str) -> bytes:
    items = [
        _item(f"{name} opens new plant", "https://n.example/a1", "Mon, 05 Oct 2026 09:00:00 GMT", "Reuters", f"{name} opens new plant - Reuters"),
        _item(f"{name} opens new plant", "https://n.example/a1", "Mon, 05 Oct 2026 09:00:00 GMT", "Reuters", "same story, same address"),
        _item(f"{name} opens new plant!", "https://n.example/a2", "Mon, 05 Oct 2026 10:00:00 GMT", "Reuters",
              "same headline from the same publisher, a new address"),
        _item("Markets rally on Friday", "https://n.example/b1", "Tue, 06 Oct 2026 08:30:00 GMT", "Bloomberg", "mentions nobody we look for"),
        _item(f"Why {name} shares fell", "https://n.example/c1", "Wed, 07 Oct 2026 12:00:00 GMT", "Blog Spam", "a publisher on the deny list"),
        _item(f"{name.upper()} names a new chief executive", "https://n.example/d1", "Thu, 08 Oct 2026 07:15:00 GMT", "Financial Times",
              f"<a href=\"x\">{name} names a new chief</a>&nbsp;&nbsp;<font color=\"#6f6f6f\">Financial Times</font>"),
        _item(f"The wider {name} story: profits", "https://n.example/e1", "Fri, 09 Oct 2026 18:45:00 GMT", "The Guardian", "profits up"),
        _item(f"Item without a safe link {name}", "javascript:alert(1)", "Fri, 09 Oct 2026 18:45:00 GMT", "Nobody", "x"),
    ]
    return (f"<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\"><channel><title>{name} - Google News</title>"
            + "".join(items) + "</channel></rss>").encode("utf-8")


def quote_body(symbol: str) -> bytes:
    """Five daily bars ending at 191.50 after 189.00; the third has no close. Market cap is absent, as it usually is."""
    d = 1_790_000_000
    return ('{"chart":{"result":[{"meta":{"currency":"USD","symbol":"%s","exchangeName":"NMS","fullExchangeName":"NasdaqGS",'
            '"instrumentType":"EQUITY","regularMarketTime":%d,"gmtoffset":-14400,"exchangeTimezoneName":"America/New_York",'
            '"regularMarketPrice":191.5,"regularMarketDayHigh":192.3,"regularMarketDayLow":188.9,"regularMarketVolume":51234567,'
            '"fiftyTwoWeekHigh":199.6,"fiftyTwoWeekLow":140.1,"chartPreviousClose":150.0,"longName":"%s Corporation",'
            '"currentTradingPeriod":{"regular":{"start":1,"end":2}}},"timestamp":[%d,%d,%d,%d,%d],"indicators":{"quote":[{'
            '"open":[180.0,182.0,184.0,187.0,189.2],"high":[183.0,185.0,188.0,190.0,192.3],"low":[179.0,181.0,183.0,186.0,188.9],'
            '"close":[182.0,184.5,null,189.0,191.5],"volume":[1000,2000,null,4000,51234567]}]}}],"error":null}}'
            % (symbol, d + 4 * 86400, symbol, d, d + 86400, d + 2 * 86400, d + 3 * 86400, d + 4 * 86400)).encode("utf-8")


def many_feed(name: str) -> bytes:
    """Forty headlines: twelve publishers, every fifth undated, every seventh a repeat of the one before, every third not naming
    the entity, accents and an ampersand in the titles."""
    publishers = ["Reuters", "Le Monde", "Süddeutsche Zeitung", "The Guardian", "Nikkei", "El País", "Bloomberg", "AP", "FT", "CNBC", "BBC", "WSJ"]
    items = []
    for i in range(40):
        source = publishers[(i * 5) % len(publishers)]
        subject = name if i % 3 else "Markets"
        title = f"{subject} résumé {i // 7 if i % 7 == 6 else i}: prices & plans"
        day, hour = 1 + (i * 11) % 27, (i * 7) % 24
        date = "" if i % 5 == 4 else f"{['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'][(day + 2) % 7]}, {day:02d} Oct 2026 {hour:02d}:{(i * 13) % 60:02d}:00 GMT"
        items.append(_item(title, f"https://m.example/{i // 7 if i % 7 == 6 else i}", date, source, f"{title} {source} " + "word " * (i * 3)))
    return (f"<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\"><channel><title>{_esc(name)}</title>"
            + "".join(items) + "</channel></rss>").encode("utf-8")


def long_body(symbol: str, bars: int = 300) -> bytes:
    """`bars` daily bars from a fixed rule (a different walk for each symbol), with two gaps; the previous close is the bar before."""
    seed = sum(ord(c) * (i + 1) for i, c in enumerate(symbol)) % 2_147_483_647 or 1
    d, price = 1_760_000_000, 50.0 + seed % 150
    stamps, opens, highs, lows, closes, volumes = [], [], [], [], [], []
    for i in range(bars):
        seed = (seed * 48271) % 2_147_483_647
        step = (seed / 2_147_483_647 - 0.5) * 0.04 + (0.0006 if symbol != "SPY" else 0.0003)
        open_, price = price, price * (1 + step)
        stamps.append(d + i * 86400)
        gap = i in (17, 143)
        opens.append(repr(open_))
        highs.append(repr(max(open_, price) * 1.004))
        lows.append(repr(min(open_, price) * 0.996))
        closes.append("null" if gap else repr(price))
        volumes.append("null" if gap else str(1_000_000 + seed % 9_000_000))
    return ('{"chart":{"result":[{"meta":{"currency":"USD","symbol":"%s","exchangeName":"NYQ","fullExchangeName":"NYSE","instrumentType":"EQUITY",'
            '"regularMarketTime":%d,"gmtoffset":-18000,"exchangeTimezoneName":"America/New_York","regularMarketPrice":%s,'
            '"regularMarketDayHigh":%s,"regularMarketDayLow":%s,"regularMarketVolume":%s,"fiftyTwoWeekHigh":%s,"fiftyTwoWeekLow":%s,'
            '"marketCap":123456789012,"shortName":"%s Short","currentTradingPeriod":{"regular":{"start":1,"end":2}}},'
            '"timestamp":[%s],"indicators":{"quote":[{"open":[%s],"high":[%s],"low":[%s],"close":[%s],"volume":[%s]}]}}],"error":null}}'
            % (symbol, stamps[-1] + 3600, closes[-1], highs[-1], lows[-1], volumes[-1], repr(max(float(h) for h in highs)),
               repr(min(float(x) for x in lows)), symbol, ",".join(map(str, stamps)), ",".join(opens), ",".join(highs), ",".join(lows),
               ",".join(closes), ",".join(volumes))).encode("utf-8")


THIN = b'{"chart":{"result":[{"meta":{"symbol":"THIN","chartPreviousClose":9.875},"timestamp":[1790000000],"indicators":{"quote":[{"close":[10.125]}]}}]}}'


class FakeWeb:
    """Both stand-ins on one local port: /rss/search and /v8/finance/chart/<symbol>."""

    def __init__(self, port: int = 0):
        self.calls: Counter = Counter()
        self.last_query = ""
        fake = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):                           # quiet
                pass

            def do_GET(self):                                       # noqa: N802  (the handler's name)
                url = urllib.parse.urlsplit(self.path)
                fake.last_query = url.query
                if url.path == "/rss/search":
                    key = urllib.parse.parse_qs(url.query).get("q", [""])[0]
                    status, body, kind = fake.news(key)
                else:
                    key = url.path.rsplit("/", 1)[-1]
                    status, body, kind = fake.quote(key)
                self.send_response(status)
                self.send_header("Content-Type", kind)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                try:
                    self.wfile.write(body)
                except OSError:
                    pass                                            # the reader gave up (the slow answers)

        self.server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
        self.server.daemon_threads = True
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.base = f"http://127.0.0.1:{self.server.server_address[1]}"
        self.news_url, self.quote_url = self.base + "/rss/search", self.base + "/v8/finance/chart"

    def _common(self, key: str, upper: str, good: bytes):
        self.calls[key] += 1
        n = self.calls[key]
        if upper == "SLOW":
            time.sleep(SLOW_SECONDS)
            return 200, good
        if upper == "FLAKY":
            return (503, b"busy") if n <= 2 else (200, good)
        if upper == "LIMITED":
            return (429, b"slow down") if n == 1 else (200, good)
        return None

    def news(self, q: str):
        kind = "application/rss+xml"
        hit = self._common(q, q.upper(), news_feed(q))
        if hit:
            return (*hit, kind)
        if q == "Evil":
            return 200, (b'<?xml version="1.0"?><!DOCTYPE rss [<!ENTITY xxe SYSTEM "file:///etc/hostname">]>'
                         b"<rss><channel><item><title>&xxe;</title><link>https://e.example/1</link></item></channel></rss>"), kind
        if q == "Huge":
            return 200, b"<rss><channel><!-- " + b"x" * 300_000 + b" --></channel></rss>", kind
        if q == "Forbidden":
            return 403, b"no", kind
        if q == "Broken":
            return 200, b"this is not xml <<<", kind
        if q.startswith("Many"):
            return 200, many_feed(q), kind
        return 200, news_feed(q), kind

    def quote(self, symbol: str):
        kind = "application/json"
        hit = self._common(symbol, symbol, quote_body(symbol))
        if hit:
            return (*hit, kind)
        if symbol == "NOPE":
            return 404, b'{"chart":{"result":null,"error":{"code":"Not Found","description":"No data found, symbol may be delisted"}}}', kind
        if symbol == "BAD":
            return 200, b"<html>not json", kind
        if symbol == "ODD":
            return 200, b'{"hello":"world"}', kind
        if symbol == "BIG":
            return 200, b'{"chart":{"pad":"' + b"x" * 300_000 + b'"}}', kind
        if symbol == "DENIED":
            return 403, b"{}", kind
        if symbol in ("LONG", "SPY"):
            return 200, long_body(symbol), kind
        if symbol == "THIN":
            return 200, THIN, kind
        return 200, quote_body(symbol), kind

    def close(self) -> None:
        self.server.shutdown()
        self.server.server_close()


class Replay:
    """The host's ``host/web-get@1`` as the live lookup's tests see it: answers from recorded/lookup.json (recorded shapes, made-up
    figures), chosen by the symbol or the name the address asks for. ``call`` has the signature of ``ctx.call``; the host's limit on the
    size and its refusals (a time-out, a redirect off the allow-list) are raised in the host's words, as ctx.call raises them."""

    def __init__(self, path=None):
        import json
        import pathlib
        where = pathlib.Path(path) if path else pathlib.Path(__file__).resolve().parent / "recorded" / "lookup.json"
        self.recorded = json.loads(where.read_text(encoding="utf-8"))
        self.calls: list[dict] = []

    def answer_for(self, url: str) -> dict:
        parts = urllib.parse.urlsplit(url)
        if "/chart/" in parts.path:
            symbol = urllib.parse.unquote(parts.path.rsplit("/", 1)[-1])
            return self.recorded["quotes"].get(symbol) or {"status": 200, "type": "application/json", "body": quote_body(symbol).decode()}
        q = urllib.parse.parse_qs(parts.query).get("q", [""])[0]
        return self.recorded["news"].get(q) or {"status": 200, "type": "application/rss+xml", "body": news_feed(q).decode()}

    def call(self, ref: str, frames_=None, **params):
        import base64
        import json
        self.calls.append({"ref": ref, **params})
        rec = self.answer_for(params["url"])
        if "refuse" in rec:
            raise RuntimeError(rec["refuse"])
        body = rec["body"].encode("utf-8") + b" " * int(rec.get("pad-bytes", 0))
        host = urllib.parse.urlsplit(params["url"]).hostname
        if len(body) > int(params.get("max_bytes") or 1_048_576):
            raise RuntimeError(f"HST-4505: the answer from {host} is larger than {params.get('max_bytes')} bytes")
        out = {"status": rec["status"], "type": rec.get("type", ""), "body": base64.b64encode(body).decode("ascii"), "bytes": len(body)}
        if rec.get("retry-after"):
            out["retryAfter"] = rec["retry-after"]
        return json.dumps(out)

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

"""The live lookup of news and quotes (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup") over the real server, its Python worker and the
console (tests/news_stack.py), never the internet: the sources are the local stand-in of tools/loaders/news/tests/fakeweb.py (made-up
answers in the recorded shapes, calls counted).

As shipped the lookup is off. A not-held quote's page says only that no source holds it, with no button; LOOKUP <id> says the lookup is off,
in the server's words.

With the lookup on, compute on and the terms acknowledged, the API answers what is offered. Then, in Chromium, a not-held quote's page
shows the notice of where the typed name goes and Look up live. The button does nothing until the notice is ticked. Then it fetches
once and opens the answer. Reading it again fetches nothing. The answer is written behind to newslake. For an id the committed snapshot also holds, the
lookup's answer comes first.

Skipped when Playwright, Chromium, the built server jar or the captured snapshot is missing, or a scratch port is in use. Never run with
pytest -n."""
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import expect, sync_playwright  # noqa: E402

import news_stack  # noqa: E402

sys.path.insert(0, str(news_stack.ROOT / "tools" / "loaders" / "news" / "tests"))
import fakeweb  # noqa: E402 - the local stand-in of both sources

S = news_stack.SERVER


@pytest.fixture(scope="module")
def lookup(request, tmp_path_factory):
    """One real server and console per set-up: ``off`` as shipped (no lake), ``on`` with the lookup switched on over the demo lake and the
    local stand-in of both sources. Both use the same ports, so pytest ends one before it starts the other. Yields (stack, stand-in)."""
    for port in (news_stack.SERVER_PORT, news_stack.CONSOLE_PORT):
        if news_stack.listening(port):
            pytest.skip(f"port {port} is in use: stop whatever listens there")
    on = request.param == "on"
    if on and not list((news_stack.ROOT / "data" / "testdata" / "news-and-markets" / "quote").glob("*.*.jsonl.gz")):
        pytest.skip("no captured market snapshot in data/testdata (tools/testdata/capture_market.py)")
    web, env, shared = None, None, None
    if on:
        from var_stack import shared_folder
        shared = shared_folder(tmp_path_factory)
        web = fakeweb.FakeWeb()
        env = {"DRISHTI_NEWS_LOOKUP_ENABLED": "true", "DRISHTI_NEWS_LOOKUP_INTERNAL_OK": "true",
               "DRISHTI_NEWS_URL": web.news_url, "DRISHTI_YFINANCE_URL": web.quote_url,
               "DRISHTI_COMPUTE_ENABLED": "true", "DRISHTI_PYTHON": os.environ.get("DRISHTI_PYTHON") or sys.executable,
               "DRISHTI_COMPUTE_FILE": str(news_stack.ROOT / "config" / "compute" / "compute.yaml")}
    stack = news_stack.Stack(tmp_path_factory.mktemp("lookupstack"), lake=on, shared=shared, env=env)
    try:
        try:
            stack.start()
        except FileNotFoundError as e:
            pytest.skip(str(e))
        yield stack, web
    finally:
        stack.close()
        if web:
            web.close()


@pytest.fixture(scope="module")
def browser():
    with sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001
            testenv.missing(f"needs Playwright's Chromium: {str(e)[:100]}")
        yield b
        b.close()


def _json(path: str, method: str = "GET", timeout: float = 30):
    req = urllib.request.Request(S + path, method=method, data=b"" if method == "POST" else None)
    return json.load(urllib.request.urlopen(req, timeout=timeout))


@pytest.mark.parametrize("lookup", ["off"], indirect=True)
def test_as_shipped_the_lookup_is_off_and_says_so(lookup, browser):
    offer = _json("/api/v1/lookup/offer?id=QUOTE-ACME")
    assert offer["lookup"] is False and "DRISHTI_NEWS_LOOKUP_ENABLED" in offer["why"], offer
    page = browser.new_page(viewport={"width": 1400, "height": 1000})
    page.goto(news_stack.CONSOLE_URL + "/v/quote/QUOTE-ACME")
    expect(page.locator("body")).to_contain_text("no source holds quote/QUOTE-ACME")   # the off feature does not advertise itself here
    expect(page.locator("[data-lookup-why]")).to_have_count(0)
    expect(page.locator("[data-lookup-go]")).to_have_count(0)
    page.goto(news_stack.CONSOLE_URL + "/go?q=" + urllib.parse.quote("LOOKUP QUOTE-ACME <GO>"))
    expect(page.locator("[data-lookup-words]")).to_contain_text("DRISHTI_NEWS_LOOKUP_ENABLED")
    expect(page.locator("[data-lookup-go]")).to_have_count(0)
    page.close()


@pytest.mark.parametrize("lookup", ["on"], indirect=True)
def test_a_live_answer_after_the_notice_fetched_once_and_kept(lookup, browser):
    stack, web = lookup
    status = _json("/api/v1/lookup")
    assert status["connectors"]["news-lookup"]["health"] == "UP", status                   # the connector runs, its pool is there
    offer = _json("/api/v1/lookup/offer?id=QUOTE-ACME")
    assert offer["lookup"] and offer["offered"] and offer["kind"] == "quote", offer
    assert "sends \"ACME\" to 127.0.0.1" in offer["notice"] and "Yahoo's terms" in offer["notice"], offer

    page = browser.new_page(viewport={"width": 1400, "height": 1000})
    page.goto(news_stack.CONSOLE_URL + "/v/quote/QUOTE-ACME")                 # not held: nothing was fetched by the read
    notice = page.locator("[data-lookup-offer]")
    expect(notice).to_contain_text("Your typed name leaves the site.")
    expect(notice).to_contain_text("sends \"ACME\"")
    assert web.calls["ACME"] == 0, web.calls
    expect(page.locator("[data-lookup-ack]")).to_have_attribute("required", "")  # the notice is ticked before the first lookup
    page.locator("[data-lookup-go]").click()                                  # not ticked: the form is not sent
    assert page.url.endswith("/v/quote/QUOTE-ACME") and web.calls["ACME"] == 0, (page.url, web.calls)
    page.locator("[data-lookup-ack]").check()
    page.locator("[data-lookup-go]").click()
    page.wait_for_url("**/v/quote/QUOTE-ACME", timeout=30000)
    expect(page.locator("body")).to_contain_text("191.5", timeout=20000)      # the stand-in's last close
    expect(page.locator("[data-lookup-go]")).to_have_count(0)
    assert web.calls["ACME"] == 1, web.calls
    page.reload()                                                             # read again: from the cache, nothing fetched
    expect(page.locator("body")).to_contain_text("191.5")
    page.close()
    raw = urllib.request.urlopen(S + "/api/v1/entities/quote/~/raw?id=QUOTE-ACME", timeout=20).read().decode()
    assert "lookup" in raw and "191.5" in raw, raw[:400]
    assert web.calls["ACME"] == 1, web.calls

    snap = _json("/api/v1/lookup/quote/QUOTE-AAPL", method="POST")           # an id the committed snapshot also holds
    assert snap.get("status") == "ok", snap
    raw = urllib.request.urlopen(S + "/api/v1/entities/quote/~/raw?id=QUOTE-AAPL", timeout=20).read().decode()
    assert "191.5" in raw and "lookup" in raw, raw[:400]                     # the lookup's answer before the snapshot's

    cache = Path(stack.tmp) / "server" / "data" / "delta" / "newslake" / "news" / "lookup-quote" / "_delta_log"
    until = time.monotonic() + 90                                             # written behind: one commit per 30 s or 50 rows
    while time.monotonic() < until and not (cache.is_dir() and any(cache.glob("*.json"))):
        time.sleep(2)  # wait-ok: the server writes the lake behind the answer (no page signal); polls for the commit file
    assert cache.is_dir() and any(cache.glob("*.json")), f"no lookup-quote rows in newslake: {_json('/api/v1/lookup')}"
    assert _json("/api/v1/lookup")["connectors"]["news-lookup"]["stats"]["fetches"] == 2


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

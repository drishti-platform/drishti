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

"""The news-and-markets sample pack in Chromium, over the real server and console (tests/news_stack.py: ports 18993 and 17993). The server never
calls out: quotes and headlines are loaded by the news-and-markets feed, and until it has run the demo lake's committed snapshot answers. A company
page shows its quote, its price chart and its headlines with links that open the article in a new tab; a topic page shows the headlines, the count
by source and the steps that chose them. With no lake the same pages still open and say where the data comes from. Over the demo lake the two
kinds are read from news-store (the feed's own store, news-feed-store, is on as shipped but empty until the feed has run), with a snapshot note; offline mode (DRISHTI_OFFLINE=true)
changes nothing. Skipped when Playwright, Chromium or the built server jar is missing, or a scratch port is in use. Never run with pytest -n."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import expect, sync_playwright  # noqa: E402

import news_stack  # noqa: E402

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]


def _stack(tmp_path_factory, offline=False, lake=False):
    """A stack of this test's own (home, data and connectors in a scratch folder; the shared lake is only read), closed after it. Started by the
    fixtures below: building the lake (first ask of a run on a new checkout) and starting the server are set-up, with the set-up's time limit
    (testlimits.py), not part of the test's 120 s."""
    for port in (news_stack.SERVER_PORT, news_stack.CONSOLE_PORT):
        if news_stack.listening(port):
            pytest.skip(f"port {port} is in use: stop whatever listens there")
    stack = None
    try:
        shared = None
        if offline or lake:
            from var_stack import shared_folder
            shared = shared_folder(tmp_path_factory)
        stack = news_stack.Stack(tmp_path_factory.mktemp("newsstack"), offline=offline, lake=lake, shared=shared)
        stack.start()
    except FileNotFoundError as e:
        pytest.skip(str(e))
    except BaseException:
        if stack is not None:          # a start that fails or runs out of time leaves no server on the ports for the next test
            stack.close()
        raise
    yield stack
    stack.close()


def _need_snapshot(kind):
    """The captured market snapshot is committed (tools/testdata/capture_market.py): a checkout without it fails."""
    assert list((news_stack.ROOT / "data" / "testdata" / "news-and-markets" / kind).glob("*.jsonl.gz")), f"no captured {kind} snapshot in data/testdata"


@pytest.fixture
def no_lake_stack(tmp_path_factory):
    yield from _stack(tmp_path_factory)


@pytest.fixture
def lake_stack(tmp_path_factory):
    _need_snapshot("news")
    yield from _stack(tmp_path_factory, lake=True)


@pytest.fixture
def offline_stack(tmp_path_factory):
    _need_snapshot("quote")
    yield from _stack(tmp_path_factory, offline=True)


@pytest.fixture(scope="module")
def browser():
    with sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001
            testenv.missing(f"needs Playwright's Chromium: {str(e)[:100]}")
        yield b
        b.close()


def test_with_no_lake_the_pages_open_and_say_where_the_data_comes_from(no_lake_stack, browser):
    stack = no_lake_stack
    import json
    import urllib.parse
    import urllib.request

    problems = json.load(urllib.request.urlopen(news_stack.SERVER + "/api/v1/sutras/problems", timeout=10))
    assert problems == {}, problems                                                # every Sutra of the pack is valid
    found = urllib.request.urlopen(news_stack.SERVER + "/api/v1/command/suggest?q=" + urllib.parse.quote("CO google"), timeout=10).read().decode()
    assert "CO-GOOGL" in found, found                                              # an alias finds the company
    page = browser.new_page(viewport={"width": 1400, "height": 1000})
    page.goto(news_stack.CONSOLE_URL + "/v/listed-company/CO-AAPL")
    expect(page.locator(".strip")).to_contain_text("AAPL")
    expect(page.locator("#p-note")).to_contain_text("news-and-markets feed")
    expect(page.locator("#p-note")).to_contain_text("not held until it is added to the feed's scope")
    expect(page.locator("#p-headlines tbody tr")).to_have_count(0)
    page.close()


def test_the_shipped_state_serves_the_snapshot_from_its_store(lake_stack, browser):
    """The shipped state over the demo lake: no connector of the pack reaches the internet (the live lookup is off); news and quote are read from news-store (the
    committed snapshot), and the feed's own store, on as shipped, is healthy and empty. A name the lake does not hold is not held."""
    import json
    import urllib.error
    import urllib.request

    stack = lake_stack
    listed = json.load(urllib.request.urlopen(news_stack.SERVER + "/api/v1/admin/connectors", timeout=10))["connectors"]
    state = {c["name"]: c["state"] for c in listed}
    assert state["news-store"] == "RUNNING" and state["news-feed-store"] == "RUNNING", state
    health = {c["name"]: str(c.get("health")) for c in listed}["news-feed-store"]
    assert health.startswith("UP") and "no such folder" not in health, health
    found = urllib.request.urlopen(news_stack.SERVER + "/api/v1/search?q=NEWS&limit=1000", timeout=20).read().decode()
    answer = json.loads(found)
    assert answer["rows"] and not answer["partial"] and not answer["failed"] and "no such folder" not in found, answer
    # every news store reads the lake; the one other news plugin is the lookup connector, off as shipped
    others = {c["name"]: c["state"] for c in listed if c["name"].startswith("news") and c["plugin"] != "lake"}
    assert set(others) == {"news-lookup"} and others["news-lookup"] != "RUNNING", listed
    view = json.load(urllib.request.urlopen(news_stack.SERVER + "/api/v1/views/news/NEWS-Federal_Reserve", timeout=20))
    assert view["ref"]["id"] == "NEWS-Federal_Reserve"
    with pytest.raises(urllib.error.HTTPError) as not_held:                    # outside the feed's list: not held, and nothing is fetched
        urllib.request.urlopen(news_stack.SERVER + "/api/v1/entities/quote/~/raw?id=QUOTE-NOTHELD", timeout=20)
    assert not_held.value.code == 404, not_held.value.code
    page = browser.new_page(viewport={"width": 1400, "height": 1000})
    page.goto(news_stack.CONSOLE_URL + "/v/news-topic/TOPIC-FED")
    expect(page.locator("#p-headlines tbody tr").first).to_be_visible(timeout=20000)
    assert page.locator("#p-headlines tbody tr").count() > 0
    expect(page.locator("#p-bySource")).to_be_visible()
    expect(page.locator("#p-pipeline")).to_contain_text("relevance")
    page.goto(news_stack.CONSOLE_URL + "/v/listed-company/CO-AAPL")
    expect(page.locator("#p-quote")).to_contain_text("USD")
    assert page.locator("#p-headlines tbody tr").count() > 0
    link = page.locator("#p-headlines tbody tr").first.locator("a.ext")
    expect(link).to_have_attribute("target", "_blank")
    expect(link).to_have_attribute("rel", "noopener noreferrer nofollow")
    page.close()


def test_offline_mode_serves_the_captured_snapshot(offline_stack, browser):
    import json
    import urllib.request

    stack = offline_stack
    listed = json.load(urllib.request.urlopen(news_stack.SERVER + "/api/v1/admin/connectors", timeout=10))["connectors"]
    state = {c["name"]: c["state"] for c in listed}
    assert state["news-store"] == "RUNNING", state                             # a store is no internet plugin: offline mode leaves it on
    assert not any(c.get("problems") for c in listed if c["name"].startswith("news")), listed
    page = browser.new_page(viewport={"width": 1400, "height": 1000})
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.add_init_script("window.__csp = []; document.addEventListener('securitypolicyviolation', e => window.__csp.push(e.violatedDirective + ' ' + e.blockedURI));")
    page.goto(news_stack.CONSOLE_URL + "/v/listed-company/CO-AAPL")
    expect(page.locator("#p-quote")).to_contain_text("USD")
    expect(page.locator("#p-quote")).to_contain_text("snapshot captured")      # As of ... (snapshot captured <date>)
    expect(page.locator("#p-history")).to_be_visible()
    expect(page.locator("#p-history canvas, #p-history svg").first).to_be_visible()
    # the whole year of closes is drawn, and it ends at the quote's own price (wave C housekeeping: one snapshot, two panels that agree)
    drawn = page.evaluate("""() => { const c = [...document.querySelectorAll('#p-history div')].map(d => window.echarts && echarts.getInstanceByDom(d)).find(Boolean);
        if (!c) return null; const o = c.getOption(); return { x: o.xAxis[0].data.length, y: o.series[0].data.map(v => v && typeof v === 'object' ? v.value : v) }; }""")
    assert drawn and drawn["x"] >= 200 and len(drawn["y"]) == drawn["x"] and all(v is not None for v in drawn["y"]), drawn and drawn["x"]
    price = float(page.locator("#p-quote").inner_text().split("Price")[1].split()[0].replace(",", ""))
    last = drawn["y"][-1][-1] if isinstance(drawn["y"][-1], list) else drawn["y"][-1]
    assert abs(float(last) - price) < 0.01, (last, price)
    assert page.locator("#p-headlines tbody tr").count() > 0
    expect(page.locator("#p-headlines a.ext").first).to_have_attribute("target", "_blank")
    page.screenshot(path=str(stack.tmp / "company-offline.png"))

    page.goto(news_stack.CONSOLE_URL + "/v/quote/QUOTE-MSFT")
    expect(page.locator("#p-snapshot")).to_contain_text("Snapshot captured")
    expect(page.locator("#p-snapshot")).to_contain_text("Yahoo Finance")
    assert page.locator("#p-bars tbody tr").count() >= 200                    # about a year of daily bars

    page.goto(news_stack.CONSOLE_URL + "/v/news-topic/TOPIC-FED")
    assert page.locator("#p-headlines tbody tr").count() > 0
    expect(page.locator("#p-bySource")).to_be_visible()
    expect(page.locator("#p-note")).to_contain_text("captured snapshot")            # the note says what is shown, not that the tables are empty
    page.screenshot(path=str(stack.tmp / "topic-offline.png"))

    page.goto(news_stack.CONSOLE_URL + "/v/news/NEWS-Federal_Reserve")
    expect(page.locator("#p-snapshot")).to_contain_text("Google News")
    assert page.evaluate("window.__csp") == [] and errors == [], (page.evaluate("window.__csp"), errors)
    page.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

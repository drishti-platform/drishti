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

"""Drishti*net end to end in a real browser (CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, sections 11.1 and 17): three built servers and a console given server a alone
(tests/net_stack.py). The console learns b and c; a trade only c holds opens through a with the same page c would give; Explain on Admin → Net
names the route the request actually took; draining the node that answers a shared trade moves that traffic to the other holder; with a
stopped, the console moves to another server within 10 s, the open page reloads its data, its live view carries on and the next search works,
with no new sign-in. Needs the built server jar and Playwright's Chromium (skipped otherwise); one cluster at a time (a lock)."""
import json
import time
import urllib.request

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from net_stack import CONSOLE_URL, HOST, NO_HOST, NetStack, get, url  # noqa: E402
from test_live_tabs_browser import COUNT_TICKS  # noqa: E402
from test_live_tabs_browser import browser  # noqa: E402,F401 - the shared browser fixture

pytestmark = pytest.mark.needs_jar


class Ticks:
    """The open page's live ticks, summed over its documents. A page whose live stream reconnects is drawn again by a reload (drishti_live.js:
    "reconnected: the server sent a fresh view, so repaint from it"), as it does when its console moves off a stopped server; the reload starts
    the page's own count again, and an evaluate that lands while it navigates finds no page ("Execution context was destroyed"). Such a read
    waits for the new document and reads it; a count lower than the last is a new document, whose ticks are added to the earlier ones."""

    def __init__(self, page):
        self.page, self.base, self.last = page, 0, 0

    def __call__(self):
        try:
            n = self.page.evaluate(COUNT_TICKS)
        except Exception as e:  # noqa: BLE001 - only the navigation's own error is waited out
            if "Execution context was destroyed" not in str(e) and "navigat" not in str(e):
                raise
            self.page.wait_for_load_state("load")
            n = self.page.evaluate(COUNT_TICKS)
        if n < self.last:
            self.base += self.last
        self.last = n
        return self.base + n


@pytest.fixture(scope="module")
def cluster(tmp_path_factory):
    if not HOST:
        pytest.skip(NO_HOST)
    try:
        stack = NetStack(tmp_path_factory.mktemp("net-stack")).start()
    except FileNotFoundError as e:
        pytest.skip(str(e))
    yield stack
    stack.close()


def traffic(name: str) -> dict:
    with urllib.request.urlopen(url(name) + "/api/v1/net/traffic", timeout=5) as r:
        return json.loads(r.read())


def test_the_console_learns_the_cluster_from_one_server(browser, cluster):
    page = browser.new_page()
    deadline = time.time() + 30
    while time.time() < deadline:
        page.goto(CONSOLE_URL + "/admin/net")
        if all(url(n) in page.locator("[data-console-servers]").inner_text() for n in ("a", "b", "c")):
            break
        time.sleep(1)
    text = page.locator("[data-console-servers]").inner_text()
    assert all(url(n) in text for n in ("a", "b", "c")), text
    assert "discovered" in text and "configured" in text
    page.close()


def test_a_trade_only_c_holds_opens_through_a_and_explain_names_that_route(browser, cluster):
    page = browser.new_page()
    page.goto(CONSOLE_URL + "/v/trade/MX-00003")
    assert "MX-00003" in page.content()
    assert "DRS-" not in page.locator("main").inner_text()
    status, direct = get(url("c"), "/api/v1/views/trade/MX-00003")
    assert status == 200
    assert any(c["peer"] == "drishti-c" and c["kind"] == "trade" and c["what"] == "data" for c in traffic("a")["recent"])
    page.goto(CONSOLE_URL + "/admin/net?tab=routing")
    page.locator("[data-ex-kind]").fill("trade")
    page.locator("[data-ex-id]").fill("MX-00003")
    page.locator("[data-explain-form] button[type=submit]").click()
    page.locator("[data-explained]").wait_for(state="visible")
    assert page.locator("[data-ex-route]").inner_text() == "answered here"
    assert "drishti-c" in page.locator("[data-ex-data]").inner_text()
    page.close()


def test_a_drain_moves_the_traffic_to_the_other_holder(browser, cluster):
    def holder_of_shared() -> str:
        get(url("b"), "/api/v1/views/trade/SHARED-1")
        last = [c for c in traffic("b")["recent"] if c["what"] == "data" and c["detail"] == "SHARED-1" and c["outcome"] == "ok"]
        return last[0]["peer"]
    first = holder_of_shared()
    assert first in ("drishti-a", "drishti-c")
    drain = urllib.request.Request(url(first[-1]) + "/api/v1/net/drain", method="POST")
    urllib.request.urlopen(drain, timeout=5).read()
    time.sleep(3)                                              # the drain spreads with gossip
    try:
        assert holder_of_shared() != first
    finally:
        urllib.request.urlopen(urllib.request.Request(url(first[-1]) + "/api/v1/net/undrain", method="POST"), timeout=5).read()


def test_stopping_a_moves_the_console_to_another_server_and_the_page_live_view_and_search_carry_on(browser, cluster):
    page = browser.new_page()
    # held on b (the demo's samples tick there), relayed through a, where the console is. A netting set, not a trade: the stack's file feed is a
    # real source of trades, and demo rows never answer beside real ones (SourceRouter: demo and real data never mix)
    page.goto(CONSOLE_URL + "/v/netting-set/NS-NORTH-01")        # its strip shows MTM figures, which move with each tick
    page.wait_for_timeout(1500)
    ticks = Ticks(page)
    before = ticks()
    deadline = time.time() + 20
    while ticks() <= before and time.time() < deadline:
        page.wait_for_timeout(250)
    assert ticks() > before, "the live view did not tick before the stop"
    t0 = time.time()
    stopping = cluster.stop("a", wait=False)                    # timed from the stop, not from the process's exit (see NetStack.stop)
    moved, status, body = None, 0, ""
    time.sleep(0.5)                                             # the stop signal reaches a; an answer a gave before it does not count
    while time.time() - t0 < 30:
        try:
            status, body = get(CONSOLE_URL, "/v/trade/CLY-00001", timeout=3)
        except OSError as e:                                     # a read timed out while the console was still on a
            status, body = 0, repr(e)
        if status == 200 and "CLY-00001" in body:
            moved = time.time() - t0
            break
        time.sleep(0.2)
    at_move = ticks()
    deadline = time.time() + 45                                 # the old stream breaks when a's graceful shutdown ends (30 s at most); it reconnects
    while ticks() <= at_move + 2 and time.time() < deadline:
        page.wait_for_timeout(250)
    ticking = ticks() > at_move + 2
    cluster.reap(stopping)
    after_exit = ticks()
    deadline = time.time() + 20
    while ticks() <= after_exit + 2 and time.time() < deadline:
        page.wait_for_timeout(250)
    assert ticking and ticks() > after_exit + 2, "the open page's live view stopped ticking after the move"
    assert moved is not None and moved < 10, f"the console took {moved} s to move; last answer {status}: {body[-600:]}"
    print(f"net: the console moved off a stopped server in {moved:.1f} s; the open page kept ticking (repainted by its reconnect)")
    page.reload()
    assert "NS-NORTH-01" in page.content()
    # the search's rows as the page's own download gives them (the page draws its rows in the browser, from the live result set)
    status, body = get(CONSOLE_URL, "/export/search.jsonl?q=" + urllib.request.quote("TRD where BOOKING_SYSTEM = 'CALYPSO' limit 200"))
    assert status == 200 and "CLY-00001" in body and "MX-00003" not in body, body[-600:]           # the next search answers, from b's data
    snap = json.loads(get(CONSOLE_URL, "/admin/net/api/members")[1]).get("console", {})
    assert snap.get("active") != url("a")
    page.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

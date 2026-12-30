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


"""Data quality and the Issues inbox at phone width (390 px), in Chromium, the console in-process against a stand-in server: no page is
wider than the screen (the rules table scrolls inside its card), Release opens the dialog with the four-eyes note and Esc closes it, and
an issue opens full screen with a way back to the list (on a desktop the drawer pushes the table instead). Light and terminal themes."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import threading
import time

import pytest

from conftest import CONSOLE, FakeBackend

sync_api = pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_live_tabs_browser import _free_port  # noqa: E402

HOLD = {"id": "H-1", "kind": "trade", "date": "2026-12-24", "rule": "trade id unique", "runId": "R-9", "reason": "214 keys seen more than once",
        "placedBy": "rule", "placedAt": "2026-12-24T11:12:00Z", "state": "held", "releasedBy": None, "releasedAt": None, "releaseReason": None}
RULES = [{"name": f"a rule with a long name that names its columns {i}", "rule": "pattern", "onFail": "warn", "fields": ["COUNTERPARTY_LEGAL_NAME"],
          "implied": False, "words": "COUNTERPARTY_LEGAL_NAME matches a long pattern"} for i in range(8)]
ISSUE = {"id": "I-1", "title": "Row count against the announced count failed", "kind": "trade", "date": "2026-12-18", "rule": "row count", "columns": [],
         "severity": "hold", "state": "open", "owner": None, "due": "2026-12-23", "overdue": True, "failingWords": "214 rows fail",
         "sampleKeys": [], "keysHidden": True, "openedBy": "rule", "openedAt": "2026-12-18T11:12:00Z", "lastRun": "R-7",
         "thread": {"kind": "trade", "id": "issue:I-1"}}


class QualityBackend(FakeBackend):
    async def quality_state(self, kind, date, ident):
        return {"kind": kind, "date": date, "state": "held", "warn": 8, "fail": 1, "notRun": 0, "pass": 0, "runAt": "2026-12-24T11:12:00Z",
                "held": True, "fourEyes": True, "holds": [HOLD]}

    async def quality_rules(self, kind, ident):
        return {"kind": kind, "owner": "ops", "problems": [], "rules": RULES}

    async def quality_results(self, kind, ident, date="", start="", end="", limit=500):
        return {"results": [{"runId": "R-9", "date": "2026-12-24", "loadId": "L-1", "rule": r["name"], "ruleKind": "pattern", "onFail": "warn",
                             "state": "warn", "checked": 248310, "failing": 12345, "value": 12345, "limit": "0", "words": "12,345 failing",
                             "fields": r["fields"], "sampleKeys": [], "keysHidden": True, "source": "load", "at": "2026-12-24T11:12:00Z"} for r in RULES]}

    async def quality_holds(self, kind, date, ident, active=True):
        return {"holds": [HOLD]}

    async def issues_list(self, ident, state="", kind="", mine=False, limit=200):
        return {"issues": [ISSUE]}

    async def issue(self, id_, ident):
        return ISSUE


@pytest.fixture(scope="module")
def url():
    import uvicorn

    from core.app import create_app
    from core.config import load_settings

    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = QualityBackend()
    port = _free_port()
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.monotonic() + 15
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)
    assert server.started
    yield f"http://127.0.0.1:{port}"
    server.should_exit = True
    thread.join(10)


@pytest.fixture(scope="module")
def browser():
    with sync_api.sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001 - no browser installed
            testenv.missing(f"Chromium is not installed: {e}")
        yield b
        b.close()


def _phone(browser, theme):
    ctx = browser.new_context(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
    pg = ctx.new_page()
    errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.add_init_script(f"document.addEventListener('DOMContentLoaded', () => document.documentElement.setAttribute('data-theme', '{theme}'))")
    return ctx, pg, errors


def _no_side_scroll(pg):
    wide = pg.evaluate("document.documentElement.scrollWidth - window.innerWidth")
    assert wide <= 1, f"{wide} px of horizontal scroll"


@pytest.mark.parametrize("theme", ["light", "terminal"])
def test_the_data_quality_page_fits_a_phone_and_release_asks_a_reason(url, browser, theme):
    ctx, pg, errors = _phone(browser, theme)
    try:
        pg.goto(url + "/quality?kind=trade&date=2026-12-24")
        pg.wait_for_selector("[data-dq-hold='H-1']")
        assert "Held" in pg.inner_text("[data-dq-hold='H-1']")
        _no_side_scroll(pg)
        pg.click("tr[data-dq-rule]")                                    # a rule opens its words in place
        assert pg.is_visible("tr.dq-more") and "not shown for your access" in pg.inner_text("tr.dq-more")
        pg.click("[data-dq-release='H-1']")
        assert pg.is_visible("[data-dq-dialog]") and pg.is_visible("[data-dq-four-eyes]")
        assert pg.inner_text("[data-dq-ok]") == "Ask for release"
        box = pg.eval_on_selector("[data-dq-dialog]", "d => d.getBoundingClientRect().width")
        assert box <= 391, box                                          # a sheet as wide as the phone, no wider
        pg.click("[data-dq-ok]")
        assert "reason" in pg.inner_text("[data-dq-dialog-said]").lower()  # no reason: nothing is sent
        pg.keyboard.press("Escape")
        assert not pg.is_visible("[data-dq-dialog]")
        _no_side_scroll(pg)
        assert not errors, errors
    finally:
        ctx.close()


@pytest.mark.parametrize("theme", ["light", "terminal"])
def test_an_issue_opens_full_screen_on_a_phone_with_a_way_back(url, browser, theme):
    ctx, pg, errors = _phone(browser, theme)
    try:
        pg.goto(url + "/issues")
        pg.wait_for_selector("[data-iq-row='I-1']")
        _no_side_scroll(pg)
        pg.click("[data-iq-open='I-1']")
        pg.wait_for_selector("[data-iq-drawer]:not([hidden])")
        assert not pg.is_visible("[data-iq-table]")                     # full screen: the list steps aside
        assert "not shown for your access" in pg.inner_text("[data-iq-facts]") and "overdue" in pg.inner_text("[data-iq-badges]")
        assert pg.is_visible("[data-iq-act='acknowledge']") and not pg.is_visible("[data-iq-act='reopen']")
        _no_side_scroll(pg)
        pg.click(".iq-back")
        assert pg.is_visible("[data-iq-table]") and not pg.is_visible("[data-iq-drawer]")
        assert pg.evaluate("document.activeElement && document.activeElement.getAttribute('data-iq-open')") == "I-1"
        assert not errors, errors
    finally:
        ctx.close()


def test_on_a_desktop_the_drawer_pushes_the_table(url, browser):
    ctx = browser.new_context(viewport={"width": 1280, "height": 800})
    pg = ctx.new_page()
    try:
        pg.goto(url + "/issues?id=I-1")
        pg.wait_for_selector("[data-iq-drawer]:not([hidden])")
        table = pg.eval_on_selector(".iq-list", "t => t.getBoundingClientRect().right")
        drawer = pg.eval_on_selector("[data-iq-drawer]", "d => d.getBoundingClientRect().left")
        assert pg.is_visible("[data-iq-table]") and table <= drawer + 1      # side by side: the drawer never covers the State column
    finally:
        ctx.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

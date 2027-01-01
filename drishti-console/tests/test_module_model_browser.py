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

"""The module model's screens in Chromium (docs/lenses/mockups/modules/): the switcher in the top bar (opened with Ctrl+K, filtered by typing, a pick opens the
landing), My modules as cards whose switches change the person's own activation, Admin -> Modules as four tabs with the unavailable parts said in words and the drawer, the
Shell's setup page, and the phone widths. A stand-in server answers; run it through ~/.cache/drishti-lanes/heavy.sh."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import threading
import time

import pytest

from conftest import CONSOLE, BackendError, FakeBackend
from wb_live import open_ready  # noqa: E402

sync_api = pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_live_tabs_browser import _free_port  # noqa: E402

MINE = {"modules": [{"id": "geography", "title": "Geography", "domain": "geography", "landing": "/home/geography"}], "off": [], "lenses": [],
        "mine": [{"id": "geography", "title": "Geography", "about": "Countries and cities", "family": "cross-domain", "landing": "/home/geography", "active": True,
                  "pinned": False, "requires": []},
                 {"id": "energy", "title": "Energy markets", "about": "Power and gas", "family": "energy", "landing": "/home/energy", "active": True, "pinned": True,
                  "requires": ["geography"]},
                 {"id": "aml", "title": "AML", "about": "Alerts", "family": "financial-crime", "landing": None, "active": False, "pinned": False, "requires": []}],
        "selfService": True}


AVAILABLE = {"folders": ["/srv/modules"], "available": [
    {"id": "retail", "title": "Retail sales", "version": "0.1.0", "fileName": "retail.dmod", "short": "abcd1234", "requires": ["geography"], "addable": True, "problem": None},
    {"id": "cluster", "title": "Cluster only", "version": "1.0.0", "fileName": "cluster.dmod", "short": "ffff0000", "requires": [], "addable": True, "problem": None},
    {"id": "stale", "title": "Stale", "version": "0.0.1", "fileName": "stale.dmod", "short": "00001111", "requires": [], "addable": False, "problem": "built for another kernel"}]}
ACCESS = {"roles": ["analyst", "trader"], "modules": [{"id": "geography", "policy": "always", "entitled": [], "denied": [], "everyone": True, "rows": True, "dependents": []},
                                                    {"id": "energy", "policy": "on", "entitled": ["analyst"], "denied": ["trader"], "everyone": False, "rows": True, "dependents": []}]}


class Stand(FakeBackend):
    """A server that has the module set and the access view (MM08, MM10); module ``cluster`` is refused as a cluster refuses."""
    async def modules_mine(self, ident=None):
        return MINE

    async def admin(self, method, path, ident, body=None, **params):
        if path == "/modules/available":
            return AVAILABLE
        if path == "/modules/access":
            return ACCESS
        if path in ("/modules/add", "/modules/remove"):
            if body["module"] == "cluster":
                raise BackendError(409, "DRS-1033", "a cluster takes modules from a restart of every node: nothing was changed")
            return {"module": body["module"], "mode": "applied", "message": body["module"] + (" added to the set" if path.endswith("add") else " removed from the set")}
        return await super().admin(method, path, ident, body, **params)


@pytest.fixture(scope="module")
def url():
    import uvicorn

    from core.app import create_app
    from core.config import load_settings

    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = Stand()
    port = _free_port()
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.monotonic() + 15
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)   # wait-ok: the console thread starting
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


def _open(browser, url, path, width=1366, height=900, wait="body"):
    ctx = browser.new_context(viewport={"width": width, "height": height}, is_mobile=width < 500, has_touch=width < 500)
    pg = ctx.new_page()
    errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    open_ready(pg, url + path, wait)
    return ctx, pg, errors


def test_the_switcher_opens_with_ctrl_k_filters_and_lists_the_active_modules_by_family(url, browser):
    ctx, pg, errors = _open(browser, url, "/t", wait="[data-module-switcher] .drishti-modsw-trigger")
    try:
        pg.keyboard.press("Control+k")
        pg.wait_for_selector(".drishti-modsw-menu:not([hidden])")
        assert pg.evaluate("document.activeElement.classList.contains('drishti-modsw-filter')")
        pg.wait_for_function("() => document.querySelectorAll('.drishti-modsw-item[data-kind=module]').length === 2")
        heads = pg.eval_on_selector_all(".drishti-modsw-head", "e => e.map(x => x.textContent)")
        assert heads.index("cross-domain") < heads.index("energy") and "financial-crime" not in heads     # AML is not active
        pg.keyboard.type("ene")
        pg.wait_for_function("() => document.querySelectorAll('.drishti-modsw-item').length === 1")
        assert "Energy markets" in pg.inner_text(".drishti-modsw-list")
        pg.keyboard.press("Escape")
        assert not pg.is_visible(".drishti-modsw-menu")
        assert not errors, errors
    finally:
        ctx.close()


def test_my_modules_shows_cards_with_working_switches(url, browser):
    ctx, pg, errors = _open(browser, url, "/modules?open=aml", wait="[data-module-cards] .drishti-modcard")
    try:
        assert pg.eval_on_selector_all(".drishti-modcard", "e => e.length") == 3
        assert "MM11" not in pg.inner_text("[data-cards-said]")
        assert pg.eval_on_selector_all(".drishti-modsw-switch", "e => e.some(x => !x.disabled)")
        assert pg.is_visible('[data-module="geography"] a.drishti-modcards-open')
        assert not errors, errors
    finally:
        ctx.close()
    ctx, pg, errors = _open(browser, url, "/modules", 390, 844, wait="[data-module-cards] .drishti-modcard")
    try:
        assert pg.evaluate("document.documentElement.scrollWidth - window.innerWidth") <= 1
    finally:
        ctx.close()


def test_admin_modules_tabs_are_wired_to_the_server_and_a_click_opens_the_drawer(url, browser):
    ctx, pg, errors = _open(browser, url, "/admin/modules", wait="[role=tab]")
    try:
        assert pg.eval_on_selector_all("[data-unavailable]", "e => e.length") == 0                 # no tab says "not available": the server answers every part
        pg.click("[role=tab][data-tab=available]")
        assert pg.is_visible('[data-available="retail"]') and "built for another kernel" in pg.inner_text("[data-tab-panel=available]")
        assert pg.eval_on_selector_all('[data-set-add="stale"]', "e => e.length") == 0           # a package with a problem has no Add
        pg.click("[role=tab][data-tab=access]")
        assert pg.is_visible('[data-access="energy"] [data-role="analyst"][data-state="granted"]')
        pg.click("[role=tab][data-tab=activity]")
        assert pg.is_visible("[data-activity-table]")
        pg.click("[role=tab][data-tab=installed]")
        assert pg.is_visible("[data-nodestrip]")
        pg.click('[data-pick="' + 'bank' + 'ing"]')
        pg.wait_for_selector("[data-module-drawer]:not([hidden])")
        pg.fill(".drishti-moddrawer-reason", "")
        pg.click("[data-switch-to]")
        assert "A reason is needed" in pg.inner_text(".drishti-moddrawer-said")
        assert not errors, errors
    finally:
        ctx.close()


def test_add_needs_a_reason_says_the_servers_answer_and_a_clusters_refusal_in_words(url, browser):
    ctx, pg, errors = _open(browser, url, "/admin/modules?tab=available", wait="[data-available-table]")
    try:
        pg.click('[data-set-add="retail"]')
        pg.wait_for_selector("[data-set-form]:not([hidden])")
        pg.click("[data-set-apply=add]")
        assert "A reason is needed" in pg.inner_text("[data-set-form]")
        pg.fill("[data-set-form] .drishti-moddrawer-reason >> nth=0", "new desk")
        pg.click("[data-set-apply=add]")
        pg.wait_for_function("() => document.querySelector('[data-set-form]').innerText.includes('retail added to the set')")
        pg.click('[data-set-add="cluster"]')
        pg.fill("[data-set-form] .drishti-moddrawer-reason >> nth=0", "try")
        pg.click("[data-set-apply=add]")
        pg.wait_for_function("() => document.querySelector('[data-set-form]').innerText.includes('nothing was changed')")
        assert pg.get_attribute("[data-set-form] .drishti-moddrawer-said", "data-bad") == "1"
        assert not errors, errors
    finally:
        ctx.close()


def test_the_setup_page_marks_each_step_from_the_servers_answers(url, browser):
    ctx, pg, errors = _open(browser, url, "/admin/modules/setup", wait=".drishti-setup")
    try:
        steps = pg.eval_on_selector_all(".drishti-setup-step", "e => e.map(x => x.getAttribute('data-state'))")
        assert steps == ["done", "current", "done", "current"]
        assert pg.eval_on_selector_all("[data-unavailable]", "e => e.length") == 0
        assert pg.is_visible('[data-setup-section=add] [data-set-add="retail"]') and pg.is_visible("[data-setup-access]")
        assert not errors, errors
    finally:
        ctx.close()


def test_the_setup_page_fits_a_phone(url, browser):
    ctx, pg, errors = _open(browser, url, "/admin/modules/setup", 390, 844, wait=".drishti-setup")
    try:
        assert pg.evaluate("document.documentElement.scrollWidth - window.innerWidth") <= 1
        assert not errors, errors
    finally:
        ctx.close()


def test_the_admin_modules_page_fits_a_phone_with_its_tabs(url, browser):
    ctx, pg, errors = _open(browser, url, "/admin/modules", 390, 844, wait="[role=tab]")
    try:
        assert pg.evaluate("document.documentElement.scrollWidth - window.innerWidth") <= 1
        assert pg.is_visible("[role=tab][data-tab=installed]")
        assert not errors, errors
    finally:
        ctx.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

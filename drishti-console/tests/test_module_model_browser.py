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

from conftest import CONSOLE, FakeBackend

sync_api = pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_live_tabs_browser import _free_port  # noqa: E402

MINE = {"modules": [{"id": "geography", "title": "Geography", "domain": "geography", "landing": "/home/geography"}], "off": [], "lenses": [],
        "mine": [{"id": "geography", "title": "Geography", "about": "Countries and cities", "family": "cross-domain", "landing": "/home/geography", "active": True,
                  "pinned": False, "requires": []},
                 {"id": "energy", "title": "Energy markets", "about": "Power and gas", "family": "energy", "landing": "/home/energy", "active": True, "pinned": True,
                  "requires": ["geography"]},
                 {"id": "aml", "title": "AML", "about": "Alerts", "family": "financial-crime", "landing": None, "active": False, "pinned": False, "requires": []}],
        "selfService": True}


class Stand(FakeBackend):
    async def modules_mine(self, ident=None):
        return MINE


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
    pg.goto(url + path)
    pg.wait_for_selector(wait)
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


def test_admin_modules_tabs_say_what_is_not_built_and_a_click_opens_the_drawer(url, browser):
    ctx, pg, errors = _open(browser, url, "/admin/modules", wait="[role=tab]")
    try:
        pg.click("[role=tab][data-tab=available]")
        assert "Not available on this server yet" in pg.inner_text("[data-tab-panel=available]")
        assert "GET /api/v1/admin/modules/available" in pg.inner_text("[data-tab-panel=available]")
        pg.click("[role=tab][data-tab=access]")
        assert "MM10" in pg.inner_text("[data-tab-panel=access]")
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


def test_the_setup_page_marks_place_done_and_the_rest_not_available(url, browser):
    ctx, pg, errors = _open(browser, url, "/admin/modules/setup", wait=".drishti-setup")
    try:
        steps = pg.eval_on_selector_all(".drishti-setup-step", "e => e.map(x => x.getAttribute('data-state'))")
        assert steps == ["done", "unavailable", "unavailable", "unavailable"]
        assert pg.eval_on_selector_all("[data-unavailable]", "e => e.length") == 3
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

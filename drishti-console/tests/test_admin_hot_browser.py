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

"""i12 H-b: Admin > Caches > Hot memory in Chromium, in-process console against the stand-in server: the budgets line, the Load form with its
schedule field (mouse and keyboard: Enter loads, Escape closes and returns focus), the table's keyboard reach, and a 375 px phone with no
sideways scroll in the light and terminal themes."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import threading
import time

import pytest

from conftest import CONSOLE, FakeBackend

sync_api = pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_live_tabs_browser import _free_port  # noqa: E402


@pytest.fixture(scope="module")
def url():
    import uvicorn

    from core.app import create_app
    from core.config import load_settings

    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = FakeBackend()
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


def _open(browser, url, **ctx_args):
    ctx = browser.new_context(**ctx_args)
    pg = ctx.new_page()
    errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(url + "/admin/caches/hot")
    pg.wait_for_selector("[data-hot-budgets]")
    return ctx, pg, errors


def _fill_load(pg, target, date, at=""):
    pg.fill("[data-hot-load-fields] input[name=target]", target)
    pg.evaluate("d => window.Drishti.elements.inputs_forms.formOf(document.querySelector('[data-hot-load-fields]')).setField('date', d)", date)
    if at:
        pg.fill("[data-hot-load-fields] input[name=at]", at)


def test_budgets_and_load_form_with_schedule(url, browser):
    ctx, pg, errors = _open(browser, url)
    try:
        text = pg.inner_text("[data-hot-budgets]")
        assert "resident 512.0 MB" in text and "disk 40 GB" in text and "keep 10% free" in text, text
        assert pg.is_hidden("[data-hot-load-form]")
        pg.click("[data-hot-load]")
        assert pg.is_visible("[data-hot-load-form]")
        assert pg.is_visible("[data-hot-load-fields] input[name=at]")                          # the schedule field
        pg.click("[data-hot-load-go]")                                                          # required fields empty: no request
        assert "target and the business date" in pg.inner_text("[data-hot-status]")
        seen = []
        pg.on("request", lambda r: seen.append((r.method, r.url)) if "/admin/api/hot/load" in r.url else None)
        _fill_load(pg, "var", "2026-12-31", "2026-12-31T22:00:00Z")
        with pg.expect_response(lambda r: "/admin/api/hot/load" in r.url) as resp:
            pg.click("[data-hot-load-go]")
        assert resp.value.ok
        assert "at=2026-12-31T22%3A00%3A00Z" in seen[-1][1] and "target=var" in seen[-1][1] and "date=2026-12-31" in seen[-1][1], seen
        assert not errors, errors
    finally:
        ctx.close()


def test_keyboard_load_and_escape(url, browser):
    ctx, pg, errors = _open(browser, url)
    try:
        pg.focus("[data-hot-load]")
        pg.keyboard.press("Enter")                                                              # the button opens the form, focus lands in it
        assert pg.is_visible("[data-hot-load-form]")
        assert pg.evaluate("document.activeElement.closest('[data-hot-load-form]') !== null")
        pg.keyboard.press("Escape")
        assert pg.is_hidden("[data-hot-load-form]")
        assert pg.evaluate("document.activeElement.hasAttribute('data-hot-load')")             # focus returns to Load...
        pg.keyboard.press("Enter")
        _fill_load(pg, "var", "2026-12-31")
        with pg.expect_response(lambda r: "/admin/api/hot/load" in r.url) as resp:
            pg.focus("[data-hot-load-fields] input[name=target]")
            pg.keyboard.press("Enter")                                                          # Enter in a field loads
        assert resp.value.ok
        # every row action is a real button, reachable by Tab
        assert pg.locator("[data-hot-row] button[data-hot-act]").count() == 4
        assert pg.evaluate("[...document.querySelectorAll('[data-hot-row] button')].every(b => b.tabIndex >= 0)")
        assert not errors, errors
    finally:
        ctx.close()


@pytest.mark.parametrize("theme", ["light", "terminal"])
def test_hot_tab_fits_a_phone(url, browser, theme):
    ctx = browser.new_context(viewport={"width": 375, "height": 812}, is_mobile=True, has_touch=True)
    pg = ctx.new_page()
    errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.add_init_script(f"document.addEventListener('DOMContentLoaded', () => document.documentElement.setAttribute('data-theme', '{theme}'))")
    try:
        pg.goto(url + "/admin/caches/hot")
        pg.wait_for_selector("[data-hot-budgets]")
        pg.tap("[data-hot-load]")
        assert pg.is_visible("[data-hot-load-fields] input[name=at]")
        wide = pg.evaluate("document.documentElement.scrollWidth - window.innerWidth")
        assert wide <= 1, f"{wide} px of horizontal scroll"
        assert not errors, errors
    finally:
        ctx.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

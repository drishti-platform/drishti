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

"""The Help home, a head's page, an inner page and the Tutorials head in a real browser (the S15 Help centre; help/index.html,
section.html, guide.html, tutorials.html, static/js/drishti_help.js and drishti_help-drawer.js), dark and light:
- the home: the search box, the tasks, the modules, the heads to browse, with no script error;
- a head opens its page; its rows filter as you type (a group with none left folds away), Enter searches that head only;
- an address /help#cat-<id> opens that head (an old section id the head that holds it now);
- an inner page: the rail with the current head, "on this page", previous and next;
- F1 on a screen opens the screen's section beside the work, F1 again the guide; on a Help page F1 opens the guide;
- a visitor who is not signed in reads every running engine's guides (Help is documentation), but not Administer;
- on a phone (390 px): search first, the rail folded into "Browse Help", nothing scrolls sideways, rows and tiles a finger tall.
DRISHTI_HELP_SHOTS=<folder> saves screenshots. Skipped when Playwright or its Chromium is missing."""
import os
from pathlib import Path

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_live_tabs_browser import browser, console_url  # noqa: E402,F401 - the shared fixtures

pytestmark = pytest.mark.browser
THEMES = ("terminal", "light")
SHOTS = os.environ.get("DRISHTI_HELP_SHOTS")
TILES = ["get-started", "use", "analyse", "administer", "build-modules", "build-apps", "reference", "tutorials", "whats-new"]


@pytest.fixture(scope="module")
def public_console():
    """A console nobody is signed in to (the auth gate answers no one): Help as a signed-out visitor sees it."""
    import threading
    import time

    import uvicorn

    from conftest import CONSOLE
    from core import engines
    from core.app import create_app
    from core.config import load_settings
    from test_live_tabs_browser import TickingBackend, _free_port

    engines.reset()
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = TickingBackend()

    async def nobody(cookie, _backend):
        return None
    app.state.auth.current = nobody
    port = _free_port()
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2))
    threading.Thread(target=server.run, daemon=True).start()
    deadline = time.monotonic() + 15
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)
    assert server.started, "the public console did not start"
    yield f"http://127.0.0.1:{port}"
    server.should_exit = True


@pytest.mark.parametrize("width", (1280, 390))
def test_a_signed_out_visitor_reads_every_running_engines_help(browser, public_console, width):
    """Help is documentation, not data (product owner, 2026-11-03): the running engines' guides and tutorials are open to a visitor who
    is not signed in; Administer is not offered."""
    ctx = _context(browser, width, "light")
    page = ctx.new_page()
    try:
        page.goto(public_console + "/help", wait_until="load")
        tiles = page.locator("[data-help-tiles] .hub-tile").evaluate_all("els => els.map(e => e.dataset.section || e.dataset.tool)")
        assert "analyse" in tiles and "administer" not in tiles, tiles
        page.goto(public_console + "/help/section/analyse", wait_until="load")
        for slug in ("bi-pivot", "bi-reports", "bi-live", "bi-distribution"):
            assert page.locator(f".sec-rows a[href='/help/{slug}']").count() == 1, slug
        page.locator(".sec-rows a[href='/help/bi-pivot']").click()
        page.wait_for_url("**/help/bi-pivot")
        assert page.locator(".help-article").is_visible()
        assert page.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth + 1")
    finally:
        ctx.close()


def _context(browser, width, theme):
    phone = width < 640
    ctx = browser.new_context(viewport={"width": width, "height": 844 if phone else 900}, is_mobile=phone, has_touch=phone)
    ctx.add_init_script(f"try {{ localStorage.setItem('drishti.theme', '{theme}'); }} catch (e) {{}}")
    return ctx


def _shot(page, name, full=False):
    if SHOTS:
        Path(SHOTS).mkdir(parents=True, exist_ok=True)
        page.screenshot(path=str(Path(SHOTS) / f"{name}.png"), full_page=full)


@pytest.mark.parametrize("theme", THEMES)
def test_the_home_a_head_an_inner_page_and_the_tutorials(browser, console_url, theme):
    ctx = _context(browser, 1440, theme)
    page = ctx.new_page()
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    try:
        page.goto(console_url + "/help", wait_until="load")
        assert page.locator("[data-help-q]").is_visible()
        assert page.locator("[data-help-tasks] li").count() >= 5
        tiles = page.locator("[data-help-tiles] .hub-tile").evaluate_all("els => els.map(e => e.dataset.section).filter(x => x)")
        assert tiles[:len(TILES)] == TILES and "knowledge" in tiles, tiles
        _shot(page, f"01-home-{theme}", full=True)
        page.locator("[data-help-tiles] a[data-section='build-apps']").click()
        page.wait_for_url("**/help/section/build-apps")
        assert page.locator("[data-help-pair]").count() >= 1                    # each guide beside its tutorial
        _shot(page, f"02-head-{theme}")
        box = page.locator("[data-help-filter]")
        box.fill("embed")
        page.wait_for_timeout(100)
        assert page.locator("[data-help-row]:visible").count() >= 1
        box.fill("nothing matches this at all")
        page.wait_for_timeout(100)
        assert page.locator("[data-help-none]").is_visible()
        box.fill("pack")
        box.press("Enter")
        page.wait_for_url("**/help/search?**")
        assert "section=build-apps" in page.url and page.locator("[data-section-search]").is_visible()
        page.goto(console_url + "/help/cluster", wait_until="load")
        assert page.locator(".hc-rail [data-head='administer'][aria-current]").is_visible()
        assert page.locator("[data-help-toc] li").count() >= 1
        assert page.locator("a[rel=prev]").is_visible() and page.locator("a[rel=next]").is_visible()
        _shot(page, f"03-inner-{theme}")
        page.goto(console_url + "/help/tutorials", wait_until="load")
        assert page.locator("[data-help-paths] [data-path]").count() >= 4
        assert page.locator("[data-track='start'] a").count() >= 3
        _shot(page, f"04-tutorials-{theme}", full=True)
        assert not errors, errors
    finally:
        ctx.close()


def test_a_section_address_opens_its_section(browser, console_url):
    ctx = _context(browser, 1280, "terminal")
    page = ctx.new_page()
    try:
        page.goto(console_url + "/help#cat-analytics", wait_until="load")       # an old section id: the head that holds it
        page.wait_for_url("**/help/section/analyse", timeout=10000)
        page.goto(console_url + "/help/bi-pivot", wait_until="load")   # an old page address: still the page
        assert page.locator(".help-article").is_visible()
        page.locator(".help-crumbs a[href='/help/section/analyse']").first.click()
        page.wait_for_url("**/help/section/analyse")
    finally:
        ctx.close()


def test_f1_shows_the_screens_help_beside_the_work_then_the_guide(browser, console_url):
    ctx = _context(browser, 1280, "terminal")
    page = ctx.new_page()
    try:
        for start, screen in (("/help", "help"), ("/t", "terminal")):
            target = page.request.get(console_url + f"/help/context/{screen}", max_redirects=0).headers["location"].split("#")[0]
            assert target.startswith("/help/") and target != "/help/", target
            page.goto(console_url + start, wait_until="load")
            page.locator("body").click(position={"x": 5, "y": 400})
            page.keyboard.press("F1")
            if screen != "help":
                page.locator(".hc-peek [data-help-peek-open]").wait_for()
                _shot(page, "05-f1-panel")
                page.keyboard.press("Escape")
                assert page.locator(".hc-peek").count() == 0
                page.keyboard.press("F1")
                page.locator(".hc-peek [data-help-peek-open]").wait_for()
                page.keyboard.press("F1")
            page.wait_for_url("**" + target + "**", timeout=10000)
    finally:
        ctx.close()


@pytest.mark.parametrize("theme", THEMES)
def test_the_help_centre_on_a_phone(browser, console_url, theme):
    ctx = _context(browser, 390, theme)
    page = ctx.new_page()
    try:
        page.goto(console_url + "/help", wait_until="load")
        page.wait_for_timeout(300)
        s = page.evaluate("""() => {
          const d = document.documentElement, q = document.querySelector('[data-help-q]').getBoundingClientRect();
          const tiles = [...document.querySelectorAll('[data-help-tiles] .hub-tile')];
          return {sw: d.scrollWidth, vw: d.clientWidth, qTop: q.top, tileTop: tiles[0].getBoundingClientRect().top,
                  lefts: [...new Set(tiles.map(t => Math.round(t.getBoundingClientRect().left)))],
                  small: [...document.querySelectorAll('.hub-chip, .hub-tile, .hc-tasks a')].map(e => e.getBoundingClientRect().height).filter(h => h < 43.5).length};
        }""")
        assert s["sw"] <= s["vw"] + 1, s                                          # nothing scrolls sideways
        assert s["qTop"] < s["tileTop"], s                                        # search first
        assert len(s["lefts"]) == 1, s                                            # the tiles in one column
        assert s["small"] == 0, s
        _shot(page, f"06-phone-home-{theme}")
        page.goto(console_url + "/help/cluster", wait_until="load")
        assert page.locator("[data-help-rail]").get_attribute("open") is None      # the rail is folded
        page.locator(".hc-rail-sum").tap()
        assert page.locator(".hc-rail [data-head='use']").is_visible()
        assert page.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth + 1")
        page.locator(".hc-rail-sum").tap()
        _shot(page, f"07-phone-inner-{theme}")
    finally:
        ctx.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

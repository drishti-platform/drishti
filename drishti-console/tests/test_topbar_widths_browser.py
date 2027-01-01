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

"""The top bar at desktop widths (1024 to 1920 px) on the terminal, a BI page and a view: no two of its controls (brand, command
line, business date, Live, the five menus, the tools) overlap, and the page never scrolls sideways. Regression for the Views menu
sitting over the business-date box at 1280 to 1440 px once the bar had five menus. Skipped when Playwright is not installed."""
import pytest
from playwright.sync_api import Error as PlaywrightError

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_live_tabs_browser import browser, console_url  # noqa: E402,F401 - the shared browser fixtures

WIDTHS = (1024, 1101, 1280, 1366, 1440, 1600, 1920)
PAGES = ("/t", "/bi/catalogue", "/v/trade/IRS-48213")

BOXES = r"""() => {
  const sel = '.tbar-brand, .tbar .cmd, .tbar .asof, .tbar-menu-btn, .tbar-tools > *';
  const out = [];
  for (const e of document.querySelectorAll(sel)) {
    const r = e.getBoundingClientRect();
    if (r.width < 1 || r.height < 1) continue;
    out.push([(e.className || e.tagName).toString().slice(0, 30) + ' ' + (e.getAttribute('title') || e.textContent || '').trim().slice(0, 14), r.left, r.top, r.right, r.bottom]);
  }
  const d = document.documentElement;
  return {boxes: out, sw: d.scrollWidth, vw: d.clientWidth};
}"""


def _clash(a, b):
    return min(a[3], b[3]) - max(a[1], b[1]) > 1 and min(a[4], b[4]) - max(a[2], b[2]) > 1


@pytest.mark.parametrize("width", WIDTHS)
def test_top_bar_controls_never_overlap(browser, console_url, width):
    ctx = browser.new_context(viewport={"width": width, "height": 800})
    page = ctx.new_page()
    problems = []
    try:
        for url in PAGES:
            page.goto(console_url + url, wait_until="load")
            page.evaluate("(o) => window.Drishti.settled(o)", {"quiet": 100, "timeout": 10000})   # the top bar drawn: the page's settled signal, not a pause
            s = page.evaluate(BOXES)
            bx = s["boxes"]
            assert len(bx) >= 6, f"{url} @ {width}: the top bar did not draw ({len(bx)} controls)"
            for i, a in enumerate(bx):
                for b in bx[i + 1:]:
                    if _clash(a, b):
                        problems.append(f"{url} @ {width}: '{a[0]}' overlaps '{b[0]}'")
            if s["sw"] > s["vw"] + 1:
                problems.append(f"{url} @ {width}: page scrolls sideways ({s['sw']} in {s['vw']})")
    finally:
        ctx.close()
    assert not problems, "\n".join(problems)


@pytest.fixture(scope="module")
def lens_consoles():
    """One console per lens of the recorded installation answer (the subject lenses: their bar carries the module switcher and the lens's own
    menus, the widest the bar gets), each on a free port over the stand-in server."""
    import threading
    import time

    import uvicorn

    import server_answers
    from conftest import CONSOLE
    from core.app import create_app
    from core.config import load_settings
    from test_live_tabs_browser import TickingBackend, _free_port

    out, servers = {}, []
    for name in ("market", "world"):
        app = create_app(load_settings(CONSOLE / "config"))
        app.state.backend = TickingBackend()
        server_answers.follow(app, {"product": f"Drishti {name.title()}", "edition": {"name": name, "title": f"Drishti {name.title()}"}})
        port = _free_port()
        server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2))
        threading.Thread(target=server.run, daemon=True).start()
        deadline = time.monotonic() + 15
        while not server.started and time.monotonic() < deadline:
            time.sleep(0.05)
        assert server.started, f"the {name} console did not start"
        # a freshly started console answers its first page and scripts once before a browser asks: the first width's page under a busy
        # machine otherwise met a cold console whose settled script had not run (Drishti.settled not a function)
        import urllib.request
        for path in ("/t", "/static/js/drishti_settled.js"):
            with urllib.request.urlopen(f"http://127.0.0.1:{port}{path}", timeout=60) as r:
                assert r.status == 200, f"the {name} console answered {path} with {r.status}"
        servers.append(server)
        out[name] = f"http://127.0.0.1:{port}"
    yield out
    for server in servers:
        server.should_exit = True


@pytest.mark.parametrize("width", WIDTHS)
def test_top_bar_controls_never_overlap_on_a_lens(browser, lens_consoles, width):
    """A subject lens's bar (brand, module switcher, command line, business date, the lens's menus, tools): the business date never runs over
    the Views and Domains buttons at 1280 and 1600 px; the bar gives way at the brand's name, then the command line."""
    ctx = browser.new_context(viewport={"width": width, "height": 800})
    page = ctx.new_page()
    problems = []
    try:
        for name, url in lens_consoles.items():
            page.goto(url + "/t", wait_until="load")
            page.wait_for_function("() => typeof (window.Drishti || {}).settled === 'function'", timeout=10000)   # the signal's script has run
            page.evaluate("(o) => window.Drishti.settled(o)", {"quiet": 100, "timeout": 10000})   # the top bar drawn: the page's settled signal, not a pause
            s = page.evaluate(BOXES)
            for i, a in enumerate(s["boxes"]):
                for b in s["boxes"][i + 1:]:
                    if _clash(a, b):
                        problems.append(f"{name} @ {width}: '{a[0]}' overlaps '{b[0]}'")
            if s["sw"] > s["vw"] + 1:
                problems.append(f"{name} @ {width}: page scrolls sideways ({s['sw']} in {s['vw']})")
    finally:
        ctx.close()
    assert not problems, "\n".join(problems)


@pytest.mark.parametrize("url", ["/t", "/v/trade/IRS-48213", "/bi/catalogue"])
def test_a_top_bar_menu_stays_open_until_the_person_closes_it(browser, console_url, url):
    """A menu opened with a click stays open (a page's own refresh, a live tick or a stray click handler must not close it)."""
    page = browser.new_page(viewport={"width": 1366, "height": 900})
    try:
        page.goto(console_url + url, wait_until="load")
        btn = page.locator('.tbar-menu-btn[data-bs-toggle="dropdown"]').first
        btn.click()
        try:
            page.evaluate("(o) => window.Drishti.settled(o)", {"quiet": 1500, "timeout": 10000})   # the page quiet for 1.5 s (its own refresh and live ticks have run): the settled signal
        except PlaywrightError as e:    # a page with live ticks never is quiet for 1.5 s: it kept changing, which is the very thing the menu must survive
            assert "kept changing" in str(e), e
        assert btn.get_attribute("aria-expanded") == "true", "the menu closed by itself"
        assert page.locator(".tbar .dropdown-menu.show").count() == 1
    finally:
        page.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

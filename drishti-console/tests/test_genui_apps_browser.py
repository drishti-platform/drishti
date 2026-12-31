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

"""The application screens in Chromium (**UNRUN until the drill window allows browsers**; the routes and words are covered without one by
test_genui_apps.py): the shell's pages and banner and the review's cards at desk and phone width with no sideways scroll, no console error and no
content-policy violation; Approve asks first and then sends one request; Reject without words sends nothing."""
import threading
import time

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
pytest.importorskip("uvicorn")
from playwright.sync_api import sync_playwright  # noqa: E402

import testenv  # noqa: E402
from conftest import CONSOLE, FakeBackend  # noqa: E402
from core.app import create_app  # noqa: E402
from core.config import load_settings  # noqa: E402
from detached_console import free_port  # noqa: E402
from test_genui_apps import APP, NEW, serve  # noqa: E402

VIOLATIONS = "window.__csp = []; document.addEventListener('securitypolicyviolation', e => window.__csp.push(e.violatedDirective + ' ' + e.blockedURI));"
PHONE = {"width": 390, "height": 800}


@pytest.fixture(scope="module")
def site():
    import uvicorn
    app = create_app(load_settings(CONSOLE / "config"))
    server, calls = FakeBackend(), []
    with pytest.MonkeyPatch.context() as mp:
        serve(server, mp, calls, view={"title": {"pill": "Page", "id": "breaches"}, "panels": [], "layout": {}})
        app.state.backend = server
        port = free_port()
        u = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning"))
        t = threading.Thread(target=u.run, daemon=True)
        t.start()
        deadline = time.monotonic() + 30
        while not u.started and time.monotonic() < deadline:
            time.sleep(0.1)   # wait-ok: the server thread is starting
        assert u.started
        yield f"http://127.0.0.1:{port}", calls
        u.should_exit = True
        t.join(10)


@pytest.fixture(scope="module")
def browser():
    with sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001
            testenv.missing(f"needs Playwright's Chromium: {str(e)[:100]}")
        yield b
        b.close()


def opened(browser, site, path, size=None):
    pg = browser.new_page(viewport=size or {"width": 1366, "height": 900})
    pg.add_init_script(VIOLATIONS)
    errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(site[0] + path)
    pg.errors = errors
    return pg


def clean(pg):
    assert pg.evaluate("window.__csp") == [] and pg.errors == []
    assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")


@pytest.mark.parametrize("size", [None, PHONE], ids=["desk", "phone"])
@pytest.mark.parametrize("path", ["/genui/apps", f"/genui/apps/{APP}?version={NEW}", f"/genui/apps/{APP}/review/{NEW}"], ids=["list", "shell", "review"])
def test_each_screen_fits_and_breaks_no_policy(browser, site, path, size):
    pg = opened(browser, site, path, size)
    if "?version=" in path:
        pg.wait_for_selector("[data-genui-shell][data-genui-state='drawn']", timeout=15000)
    clean(pg)
    pg.close()


def test_approve_asks_first_and_reject_needs_words(browser, site):
    calls = site[1]
    pg = opened(browser, site, f"/genui/apps/{APP}/review/{NEW}")
    before = len([c for c in calls if c[0] == "POST" and c[1].endswith(("/approve", "/reject"))])
    pg.click("[data-genui-act='reject']")
    pg.wait_for_selector("[data-genui-decision] [role='alert']", timeout=10000)
    pg.click("[data-genui-act='approve']")
    pg.get_by_role("dialog").wait_for(timeout=10000)                 # Elements' guarded action: a modal <dialog> (its role is the element's own)
    assert len([c for c in calls if c[0] == "POST" and c[1].endswith(("/approve", "/reject"))]) == before
    pg.get_by_role("dialog").locator("button", has_text="Approve").click()
    for _ in range(100):                                              # the decision is posted, then the page reloads
        if len([c for c in calls if c[0] == "POST" and c[1].endswith(("/approve", "/reject"))]) > before:
            break
        pg.wait_for_timeout(100)
    assert [c[1].rsplit("/", 1)[1] for c in calls if c[0] == "POST" and c[1].endswith(("/approve", "/reject"))][before:] == ["approve"]
    clean(pg)
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

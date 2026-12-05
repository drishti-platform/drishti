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

"""The board page in Chromium (routes/genui_routes.py, js/drishti_genui-board.js; GenUI design 4.1 to 4.5, D8, D13, addendum). **UNRUN until the
drill** (no environment with Playwright and the console's dependencies together when it was written; the same behaviour is covered without a browser
by test_genui_board.py). The console is served in this process in front of the tests' stand-in server (a board the person owns, one that is not
theirs, a raw table whose columns are masked for them): the board is painted by Drishti Elements' painter with the banner above it; the next version
shows without a reload (the page asks the version; ``?poll=<ms>``, at least 500, makes that fast); Show Sutra opens the Sutra read-only; Raw data
mounts the records grid per table; Keep removes the expiry; Delete asks first and leaves; a board that is not theirs is the console's 404; and no
page breaks the content policy."""
import copy
import json
import threading
import time

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
pytest.importorskip("uvicorn")
from playwright.sync_api import expect, sync_playwright  # noqa: E402

import testenv  # noqa: E402
from conftest import CONSOLE, FIXTURES, FakeBackend  # noqa: E402
from core.app import create_app  # noqa: E402
from core.backend import BackendError  # noqa: E402
from core.config import load_settings  # noqa: E402
from detached_console import free_port  # noqa: E402

BOARD = "k3J9xQmZ2vLw8RaT5uYbNc"
STRANGERS = "z9Y8xW7vU6tS5rQ4pO3nMl"
SUTRA = "rachana: 1.2\nsutra: desk-var\nversion: 1\n"
VIEW = json.loads((FIXTURES / "view_trade_IRS-48213.json").read_text(encoding="utf-8"))
VIOLATIONS = "window.__csp = []; document.addEventListener('securitypolicyviolation', e => window.__csp.push(e.violatedDirective + ' ' + e.blockedURI));"


class Server(FakeBackend):
    """GenUI on, one board of this person (versions move by the test), another person's board, and a raw table with a masked column."""

    def __init__(self):
        super().__init__()
        self.version, self.kept, self.deleted = 1, False, False

    def summary(self):
        return {"board": BOARD, "version": self.version, "kept": self.kept, "name": "desk-var", "fragments": [], "tables": ["var_by_desk"], "sutra_hash": "h%d" % self.version,
                "created_at": "2026-12-03T09:41:00Z", "updated_at": "2026-12-03T09:50:00Z", "sutra": SUTRA, "question": "VaR by desk vs limit", "versions": [],
                **({} if self.kept else {"expires_minutes": 1380})}

    async def _send(self, method, path, ident=None, **kw):
        bare = path.partition("?")[0]
        if bare == "/genui/tables":
            return {"tables": [], "more": False}
        if bare.startswith("/genui/boards/") and bare.endswith("/version"):
            if self.deleted:
                raise BackendError(404, "DRS-404", "board not found")
            return {"version": self.version}
        if bare.startswith("/genui/boards/"):
            bid, _, tail = bare[len("/genui/boards/"):].partition("/")
            if bid != BOARD or self.deleted:
                raise BackendError(404, "DRS-404", "board not found")
            if tail == "view":
                v = copy.deepcopy(VIEW)
                v["title"]["id"] = "version %d" % self.version
                return v
            if method == "PUT":
                self.version, self.kept = self.version + 1, bool(kw["json"].get("keep"))
                return self.summary()
            if method == "DELETE":
                self.deleted = True
                return {"board": BOARD, "deleted": True}
            return self.summary()
        if bare == "/genui/boards":
            return {"boards": [], "count": 0}
        if bare == "/rdp/tables/var_by_desk":
            return {"name": "var_by_desk", "title": "VaR by desk", "key": ["DESK"], "columns": [{"name": "DESK", "type": "string"}, {"name": "VAR", "type": "decimal", "masked": True}]}
        if method == "POST" and bare == "/rdp/tables/var_by_desk/query":
            return {"columns": [{"name": "DESK"}, {"name": "VAR", "masked": True}], "values": [["RATES", "***"], ["FX", "***"]], "total": 2}
        return await super()._send(method, path, ident, **kw)


@pytest.fixture(scope="module")
def site():
    import uvicorn
    app = create_app(load_settings(CONSOLE / "config"))
    server = Server()
    app.state.backend = server
    port = free_port()
    u = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning"))
    t = threading.Thread(target=u.run, daemon=True)
    t.start()
    deadline = time.monotonic() + 30
    while not u.started and time.monotonic() < deadline:
        time.sleep(0.1)   # wait-ok: the server thread is starting
    assert u.started
    yield f"http://127.0.0.1:{port}", server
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
    base, _ = site
    pg = browser.new_page(viewport=size or {"width": 1366, "height": 900})
    pg.add_init_script(VIOLATIONS)
    errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(base + path)
    pg.errors = errors
    return pg


def ready(pg):
    pg.wait_for_selector("[data-genui-ready='true'] .dv-view", timeout=15000)


def test_the_board_is_painted_with_the_banner_above_and_no_policy_violation(browser, site):
    base, server = site
    server.version, server.kept, server.deleted = 1, False, False
    pg = opened(browser, site, f"/genui/boards/{BOARD}")
    ready(pg)
    banner = pg.locator("[data-generated-banner]")
    text = banner.text_content()                                          # the DOM text: CSS draws the label in capitals
    assert "Generated; not reviewed" in text and "VaR by desk vs limit" in text and "expires in 23 h" in text
    assert pg.locator("[data-genui-view] .dv-btn").count() >= 0 and pg.locator("[data-genui-view] .dv-view").count() == 1
    assert pg.evaluate("window.__csp") == [] and pg.errors == []
    assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")
    pg.close()


def test_the_next_version_shows_without_a_reload(browser, site):
    base, server = site
    server.version, server.kept, server.deleted = 1, False, False
    pg = opened(browser, site, f"/genui/boards/{BOARD}?poll=500")
    ready(pg)
    assert "version 1" in pg.locator("[data-genui-view]").inner_text()
    server.version = 2                                                   # an agent publishes the next version of the board
    expect(pg.locator("[data-genui-view]")).to_contain_text("version 2", timeout=15000)   # auto-waits; the page's CSP forbids string eval
    pg.close()


def test_show_sutra_opens_the_generated_sutra_read_only(browser, site):
    base, server = site
    server.version, server.kept, server.deleted = 1, False, False
    pg = opened(browser, site, f"/genui/boards/{BOARD}")
    ready(pg)
    assert pg.locator("[data-genui-sutra]").is_hidden()
    pg.click("[data-generated-action='show']")
    pg.wait_for_selector("[data-genui-sutra]:not([hidden]) [data-genui-sutra-text] .CodeMirror", timeout=15000)   # CodeMirror is mounted (its text area is empty)
    expect(pg.locator("[data-genui-sutra] .CodeMirror-code")).to_contain_text("desk-var", timeout=10000)
    assert pg.locator("[data-generated-action='show']").get_attribute("aria-expanded") == "true"
    assert pg.evaluate("window.__csp") == []
    pg.close()


def test_raw_data_is_the_records_grid_with_the_masks_the_server_gives_this_reader(browser, site):
    base, server = site
    server.version, server.kept, server.deleted = 1, False, False
    pg = opened(browser, site, f"/genui/boards/{BOARD}")
    ready(pg)
    pg.click("[role=tab][data-tab='raw']")
    pg.wait_for_selector("[data-genui-raw-table='var_by_desk'] [data-records-ready='true']", timeout=15000)
    text = pg.locator("[data-genui-raw-table='var_by_desk']").inner_text()
    assert "RATES" in text and "***" in text, "the masked column stays masked: the console shows what the server sent"
    assert pg.evaluate("window.__csp") == []
    pg.close()


def test_keep_removes_the_expiry_and_delete_asks_first_then_leaves(browser, site):
    base, server = site
    server.version, server.kept, server.deleted = 1, False, False
    pg = opened(browser, site, f"/genui/boards/{BOARD}")
    ready(pg)
    pg.click("[data-generated-action='keep']")
    expect(pg.locator("[data-generated-banner]")).to_contain_text("Kept", timeout=10000)
    assert server.kept and pg.locator("[data-generated-action='keep']").count() == 0
    pg.click("[data-generated-action='delete']")
    pg.wait_for_selector("button[data-act='guarded'][data-action='delete']")
    assert not server.deleted, "nothing is deleted before the person confirms"
    pg.click("button[data-act='guarded'][data-action='delete']")
    pg.wait_for_url("**/genui/boards", timeout=10000)
    assert server.deleted
    pg.close()


def test_a_board_that_is_not_theirs_is_the_consoles_not_found(browser, site):
    base, server = site
    server.deleted = False
    pg = browser.new_page()
    r = pg.goto(f"{base}/genui/boards/{STRANGERS}")
    assert r.status == 404 and "VaR by desk" not in pg.content() and "Generated; not reviewed" not in pg.content()
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

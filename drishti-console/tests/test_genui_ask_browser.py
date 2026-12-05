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

"""The Ask entry in Chromium (routes/genui_routes.py, js/drishti_genui-ask.js, js/drishti_genui-board.js, js/drishti_command.js; GenUI design 4.1 option B, 4.2, D4, D9,
D11, D13 and the addendum). **UNRUN until the drill** (the same behaviour is covered without a browser by test_genui_ask.py). With Ask available, typing ``ask <question>`` in
the command line opens the generated view in place of the page (Back returns to it), under the banner "Generated; not reviewed"; Show Sutra opens the Sutra read-only; the
raw data keeps the server's masks; Keep removes the expiry; Save as Sutra asks first and then says the Sutra is proposed (nothing is live); an ASK outcome shows the model's
question back. With the model off the bar offers no ``ask`` row, no hint, and the words are not taken as a command."""
import json
import threading
import time

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
pytest.importorskip("uvicorn")
from playwright.sync_api import sync_playwright  # noqa: E402

import testenv  # noqa: E402
from conftest import CONSOLE, FIXTURES, FakeBackend  # noqa: E402
from core.app import create_app  # noqa: E402
from core.backend import BackendError  # noqa: E402
from core.config import load_settings  # noqa: E402
from detached_console import free_port  # noqa: E402

BOARD = "k3J9xQmZ2vLw8RaT5uYbNc"
SUTRA = "rachana: 1.2\nsutra: desk-var\nversion: 1\ndoc:\n  summary: s\n  description: d\n"
VIEW = json.loads((FIXTURES / "view_trade_IRS-48213.json").read_text(encoding="utf-8"))
VIOLATIONS = "window.__csp = []; document.addEventListener('securitypolicyviolation', e => window.__csp.push(e.violatedDirective + ' ' + e.blockedURI));"
WORDS_ASK = "Which table do you mean: var_by_desk or limit_use?"


class Server(FakeBackend):
    """GenUI on; Ask on or off; the answer to the next question is set by the test; one board of this person; a raw table with a masked column."""

    def __init__(self, ask_on):
        super().__init__()
        self.ask_on, self.kept, self.saved, self.next = ask_on, False, 0, "published"

    def summary(self):
        return {"board": BOARD, "version": 1, "kept": self.kept, "name": "desk-var", "fragments": [], "tables": ["var_by_desk"], "sutra_hash": "h1", "created_at": "2026-12-03T09:41:00Z",
                "updated_at": "2026-12-03T09:50:00Z", "sutra": SUTRA, "question": "VaR by desk", "versions": [], **({} if self.kept else {"expires_minutes": 1380})}

    async def _send(self, method, path, ident=None, **kw):
        bare = path.partition("?")[0]
        if bare == "/genui/tables":
            return {"tables": [], "more": False}
        if bare == "/genui/ask":
            if not self.ask_on:
                raise BackendError(404, "DRS-404", "not found")
            if method == "GET":
                return {"available": True}
            if self.next == "ask":
                return {"outcome": "ask", "message": WORDS_ASK, "rounds": 2, "checks": 0}
            return {"outcome": "published", "message": "Here is the view.", "rounds": 3, "checks": 1, "board": BOARD}
        if bare.startswith("/genui/boards/"):
            bid, _, tail = bare[len("/genui/boards/"):].partition("/")
            if bid != BOARD:
                raise BackendError(404, "DRS-404", "board not found")
            if tail == "view":
                return VIEW
            if tail == "version":
                return {"version": 1}
            if tail == "save":
                self.saved += 1
                return {"proposal": {"id": "P-7", "name": "desk-var", "version": 1, "status": "pending"}, "board": BOARD}
            if method == "PUT":
                self.kept = bool(kw["json"].get("keep"))
            return self.summary()
        if bare == "/rdp/tables/var_by_desk":
            return {"name": "var_by_desk", "title": "VaR by desk", "key": ["DESK"], "columns": [{"name": "DESK", "type": "string"}, {"name": "VAR", "type": "decimal", "masked": True}]}
        if method == "POST" and bare == "/rdp/tables/var_by_desk/query":
            return {"columns": [{"name": "DESK"}, {"name": "VAR", "masked": True}], "values": [["RATES", "***"], ["FX", "***"]], "total": 2}
        return await super()._send(method, path, ident, **kw)


def _serve(ask_on):
    import uvicorn
    app = create_app(load_settings(CONSOLE / "config"))
    server = Server(ask_on)
    app.state.backend = server
    port = free_port()
    u = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning"))
    t = threading.Thread(target=u.run, daemon=True)
    t.start()
    deadline = time.monotonic() + 30
    while not u.started and time.monotonic() < deadline:
        time.sleep(0.1)   # wait-ok: the server thread is starting
    assert u.started
    return f"http://127.0.0.1:{port}", server, u, t


@pytest.fixture(scope="module")
def site():
    base, server, u, t = _serve(True)
    yield base, server
    u.should_exit = True
    t.join(10)


@pytest.fixture(scope="module")
def site_off():
    base, server, u, t = _serve(False)
    yield base, server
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


def opened(browser, base, path):
    pg = browser.new_page(viewport={"width": 1366, "height": 900})
    pg.add_init_script(VIOLATIONS)
    errors = []
    pg.on("pageerror", lambda e: errors.append(str(e)))
    pg.goto(base + path)
    pg.errors = errors
    return pg


def ask(pg, text):
    box = pg.locator("[data-command] .cmd-input")
    box.click()
    box.fill(text)


def test_ask_opens_the_view_in_place_with_the_banner_show_sutra_raw_data_keep_and_save(browser, site):
    base, server = site
    server.kept, server.saved, server.next = False, 0, "published"
    pg = opened(browser, base, "/reports")
    ask(pg, "ask VaR by desk for the last 10 days vs limit")
    pg.wait_for_selector("[data-command] .cmd-list [role=option]:has-text('ask')", timeout=10000)
    pg.keyboard.press("Enter")
    pg.wait_for_url(f"**/genui/boards/{BOARD}", timeout=20000)                       # the page replaced itself with the board
    pg.wait_for_selector("[data-genui-ready='true'] .dv-view", timeout=15000)
    banner = pg.locator("[data-generated-banner]")
    assert "Generated; not reviewed" in banner.text_content()          # the DOM text: CSS draws it in capitals
    for action in ("show", "keep", "save", "delete"):
        assert pg.locator(f"[data-generated-action='{action}']").count() == 1, action
    pg.click("[data-generated-action='show']")
    pg.wait_for_selector("[data-genui-sutra]:not([hidden]) [data-genui-sutra-text] .CodeMirror, [data-genui-sutra]:not([hidden]) textarea")
    pg.click("[role=tab][data-tab='raw']")
    pg.wait_for_selector("[data-genui-raw-table='var_by_desk'] [data-records-ready='true']", timeout=15000)
    assert "***" in pg.locator("[data-genui-raw-table='var_by_desk']").inner_text(), "the masked column stays masked"
    pg.click("[data-generated-action='keep']")
    from playwright.sync_api import expect
    expect(pg.locator("[data-generated-banner]")).to_contain_text("Kept", timeout=10000)   # auto-waiting: a string predicate is evaluated, which the CSP refuses
    assert server.kept
    pg.click("[data-generated-action='save']")
    pg.wait_for_selector("button[data-act='guarded'][data-action='save']")
    assert server.saved == 0, "nothing is proposed before the person confirms"
    pg.click("button[data-act='guarded'][data-action='save']")
    expect(pg.locator("[data-generated-banner]")).to_contain_text("Proposed", timeout=10000)
    assert server.saved == 1 and pg.locator("[data-generated-action='save']").count() == 0
    assert "Nothing is live" in pg.locator("[data-genui-note]").inner_text()
    assert pg.evaluate("window.__csp") == [] and pg.errors == []
    pg.go_back()                                                                     # back returns to the page the question was asked from
    pg.wait_for_url("**/reports", timeout=10000)
    pg.close()


def test_an_ask_outcome_shows_the_models_question_back(browser, site):
    base, server = site
    server.next = "ask"
    pg = opened(browser, base, "/genui/ask?q=VaR%20by%20desk")
    pg.wait_for_selector("[data-genui-go]")                                           # a link asks nothing: the person presses Ask
    assert pg.locator("[data-genui-outcome-kind]").count() == 0
    pg.click("[data-genui-go]")
    pg.wait_for_selector("[data-genui-outcome-kind='ask']", timeout=15000)
    assert WORDS_ASK in pg.locator("[data-genui-outcome]").inner_text()
    assert pg.locator("[data-genui-outcome] a[data-fill]").count() == 1
    assert pg.evaluate("window.__csp") == []
    server.next = "published"
    pg.close()


def test_with_the_model_off_the_bar_offers_no_ask_row_and_no_page(browser, site_off):
    base, server = site_off
    pg = opened(browser, base, "/reports")
    ask(pg, "ask VaR by desk")
    pg.wait_for_timeout(600)   # wait-ok: the type-ahead's debounce (60 ms) and one answer
    listing = pg.locator("[data-command] .cmd-list").inner_text() if pg.locator("[data-command] .cmd-list").count() else ""
    assert "Generated" not in listing and "model composes" not in listing and "ask <question>" not in listing
    r = pg.goto(base + "/genui/ask?q=VaR")
    assert r.status == 404
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

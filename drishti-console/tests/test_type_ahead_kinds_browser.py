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

"""The command line's type-ahead for EVERY kind, in a real browser, one generic path: typing ``<CODE> <id prefix>`` character by character shows the
ids of that kind that match, and the list narrows with each character (TRD 1, TRD 12, TRD 122; CPTY CP-H, ...; BNDL BN-AUR ...). A stand-in server
answers as the real one does (the ids of the kind that contain what follows the mnemonic). Playwright through the shared browser fixture."""
import socket
import threading
import time

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from conftest import CONSOLE  # noqa: E402
from test_admin_connectors_browser import ConnectorBackend  # noqa: E402
from test_live_tabs_browser import browser  # noqa: E402,F401 - the shared browser fixture

KINDS = {"TRD": ("trade", [f"{p}{n}" for p in ("1000", "CLY-3000", "MX-2000") for n in range(100, 140)] + ["1001220", "1001221"]),
         "CPTY": ("counterparty", ["CP-ALDERSHOT", "CP-AURORA", "CP-HALCYON", "CP-HARBORPT", "CP-HARBOURLINE-LDN", "CP-HOUSE", "CP-NORTHBRIDGE"]),
         "BNDL": ("bundle", ["BN-ALDERSHOT-FRA", "BN-ALDERSHOT-LDN", "BN-AURORA-FRA", "BN-AURORA-LDN", "BN-AURORA-NY", "BN-HOUSE-NY"]),
         "BOOK": ("book", ["BOOK-RATES-1", "BOOK-RATES-2", "BOOK-FX-1"])}


def _free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


class KindsBackend(ConnectorBackend):
    """The server's suggest: ``<CODE> <text>`` gives the ids of the code's kind that contain the text, those that start with it first."""

    async def suggest(self, q, user, limit=None):
        parts = q.replace("<GO>", "").lstrip().split(None, 1)
        code = parts[0].upper() if parts else ""
        if code not in KINDS:
            return []
        kind, ids = KINDS[code]
        text = (parts[1] if len(parts) > 1 else "").strip().lower()
        hits = [i for i in ids if i.lower().startswith(text)] + [i for i in ids if text in i.lower() and not i.lower().startswith(text)]
        return [{"type": "entity", "mnemonic": code, "kind": kind, "id": i, "title": i, "subtitle": f"{kind} · store", "complete": f"{code} {i}"}
                for i in hits[:limit or 200]]


@pytest.fixture(scope="module")
def kinds_console():
    import uvicorn

    from core.app import create_app
    from core.config import load_settings

    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = KindsBackend()
    port = _free_port()
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.monotonic() + 15
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)
    assert server.started, "the console did not start"
    yield f"http://127.0.0.1:{port}"
    server.should_exit = True
    thread.join(10)


def _shown(page, code, prefix):
    """The ids the dropdown lists once it has answered for exactly this text."""
    want = f"{code} {prefix}".strip().lower()
    page.wait_for_function("""(w) => { const i = document.querySelector('[data-command] .cmd-input'); const l = document.querySelector('[data-command] .cmd-list');
        return i && i.value.trim().toLowerCase() === w && !l.hidden && l.querySelector('[role=option]'); }""", arg=want, timeout=5000)
    page.wait_for_timeout(250)          # wait-ok: the debounce window of the suggest call: a later answer for the same text would replace this one (no page signal marks it)
    return [t.split("\n")[1].strip() for t in page.locator("[data-command] .cmd-list [role=option]").all_inner_texts() if "\n" in t]


@pytest.mark.parametrize("code,steps", [("TRD", ["1", "12", "122"]), ("CPTY", ["CP-", "CP-H", "CP-HAR"]), ("BNDL", ["BN-", "BN-A", "BN-AUR"]), ("BOOK", ["BOOK-", "BOOK-R"])])
def test_typing_a_mnemonic_and_an_id_prefix_shows_ids_that_narrow(browser, kinds_console, code, steps):
    page = browser.new_page()
    page.goto(kinds_console + "/admin/connectors")
    box = page.locator("[data-command] .cmd-input")
    box.click()
    box.type(code + " ")
    counts = []
    typed = ""
    for ch in "".join(steps[-1:]):
        box.type(ch)
        typed += ch
        if typed in steps:
            ids = _shown(page, code, typed)
            assert ids, f"{code} {typed}: no id is offered"
            kind_ids = KINDS[code][1]
            assert all(i in kind_ids for i in ids), ids
            assert all(typed.lower() in i.lower() for i in ids), (typed, ids)                   # every id offered matches what is typed
            counts.append(len(ids))
    assert counts == sorted(set(counts), reverse=True), f"{code}: the list does not narrow at every character typed: {counts}"
    page.close()


@pytest.mark.parametrize("width", [1280, 1400])
def test_no_id_is_cut_in_the_dropdown_on_a_laptop_width(browser, kinds_console, width):
    """The command box is narrow in a crowded top bar (120 to 170 px at these widths): the drop-down must not be as narrow, or the ids are cut
    before the characters that were typed last (TRD 122 shows CLY-30001: nothing seems to narrow)."""
    page = browser.new_page(viewport={"width": width, "height": 800})
    page.goto(kinds_console + "/admin/connectors")
    box = page.locator("[data-command] .cmd-input")
    box.click()
    box.type("CPTY CP-H")
    _shown(page, "CPTY", "CP-H")
    cut = page.evaluate("""() => { const l = document.querySelector('[data-command] .cmd-list'), lr = l.getBoundingClientRect();
        return [...l.querySelectorAll('[role=option] .sg-t')].filter(e => e.scrollWidth > e.clientWidth + 1 || e.getBoundingClientRect().right > lr.right - 1).map(e => e.textContent); }""")
    assert cut == [], f"ids cut at {width} px: {cut}"
    page.close()


def test_a_list_that_is_not_whole_says_so_under_the_list(browser, kinds_console, monkeypatch):
    from core.backend import Suggestions

    async def suggest(self, q, user, limit=None):
        found = Suggestions([{"type": "entity", "mnemonic": "TRD", "kind": "trade", "id": "100100", "title": "100100", "complete": "TRD 100100"}])
        found.failed = [{"source": "lake", "reason": "found by id only"}]
        return found

    monkeypatch.setattr(KindsBackend, "suggest", suggest)
    page = browser.new_page()
    page.goto(kinds_console + "/admin/connectors")
    box = page.locator("[data-command] .cmd-input")
    box.click()
    box.type("TRD 1")
    line = page.locator("[data-command] .cmd-list [data-partial]")
    line.wait_for(timeout=5000)
    assert line.inner_text() == "Not the whole list: lake: found by id only"
    assert line.count() == 1
    page.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

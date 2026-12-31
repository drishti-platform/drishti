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

"""The kernel page words (routes/terminal_routes.py PAGE_WORDS): what a Home's panels, cards and alerts run opens its page, for a Java or a
Python module's Home alike; an administrator's page is said to be one to anyone else; no pack or module may take the words."""
from types import SimpleNamespace
from urllib.parse import unquote

from core import edition
from routes import terminal_routes as t


def _to(word, rest=(), admin=True):
    req = SimpleNamespace(state=SimpleNamespace(identity=SimpleNamespace(is_admin=admin, user="u")))
    return unquote(t.page_word_redirect(req, word, list(rest)).headers["location"])


def test_every_page_word_opens_its_page():
    assert {w: _to(w) for w in t.PAGE_WORDS} == {"HEALTH": "/admin/health", "LOADS": "/admin/loads", "FEEDS": "/admin/loads/feeds",
                                                 "ALERTS": "/alerts", "APPROVALS": "/approvals", "MODULES": "/modules"}
    assert _to("LOADS", ["market_quote"]) == "/admin/loads?kind=market_quote"


def test_an_administrators_page_is_said_to_be_one():
    assert _to("HEALTH", admin=False).startswith("/t?error=HEALTH is for administrators")
    assert _to("ALERTS", admin=False) == "/alerts" and _to("APPROVALS", admin=False) == "/approvals"


def test_the_words_are_reserved_everywhere():
    import re
    from pathlib import Path
    root = Path(__file__).resolve().parents[2]
    java = (root / "kernel/drishti-module-runtime/src/main/java/com/ash/drishtiplatform/framework/module/runtime/KernelFacts.java").read_text()
    packs = (root / "kernel/drishti-packs/src/main/java/com/ash/drishtiplatform/framework/packs/PackLoader.java").read_text()
    tools = (root / "tools/drishti.py").read_text()
    for w in t.PAGE_WORDS:
        assert w in edition.WORDS, w
        for name, text in (("KernelFacts", java), ("PackLoader", packs), ("tools/drishti.py", tools)):
            assert re.search(rf'RESERVED_WORDS[^;]*"{w}"', text, re.S), f"{w} is not reserved in {name}"


def test_a_home_card_runs_the_word_through_go(client):
    r = client.get("/go", params={"q": "APPROVALS <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/approvals", r.headers.get("location")


def test_a_command_the_person_may_not_open_is_said_not_searched(client, backend, monkeypatch):
    from conftest import BackendError

    async def refuse(text, ident=None):
        raise BackendError(403, "DRS-5002", "DRS-5002 u may not open trade entities")
    monkeypatch.setattr(backend, "command", refuse)
    r = client.get("/go", params={"q": "TRD 1000001 <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and unquote(r.headers["location"]) == "/t?error=DRS-5002 u may not open trade entities", r.headers["location"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

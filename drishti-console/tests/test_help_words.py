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
"""HELP <WORD> (core/help_words.py): a reserved command word; HELP opens Help, HELP KEYS the keys page, HELP <WORD> the page that explains
the command, a word with no page a search; the command line and the type-ahead agree."""
from core.edition import WORDS


def test_help_is_a_reserved_word_of_the_console():
    assert "HELP" in WORDS


def test_help_alone_keys_and_a_word(client):
    assert client.get("/go", params={"q": "HELP <GO>"}, follow_redirects=False).headers["location"] == "/help"
    r = client.get("/go", params={"q": "HELP FUNC <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/help/word/FUNC"
    page = client.get("/help/word/FUNC", follow_redirects=False)
    assert page.status_code == 303 and page.headers["location"].startswith("/help/")
    assert client.get(page.headers["location"]).status_code == 200
    assert client.get("/help/word/KEYS", follow_redirects=False).headers["location"] == "/help/keys"
    assert client.get("/help/word/zzqq", follow_redirects=False).headers["location"] == "/help/search?q=zzqq"


def test_the_word_api_and_the_map_the_checks_walk(client):
    assert client.get("/help/api/word/WHAT").json()["href"].startswith("/help/")
    assert client.get("/help/api/word/ZZQQ").status_code == 404
    targets = client.get("/help/api/targets").json()
    assert {"pages", "contextual", "words", "downloads", "tools"} <= set(targets)
    assert "FUNC" in targets["words"] and "WHAT" in targets["words"]
    for href in list(targets["words"].values())[:40] + targets["tools"]:
        assert client.get(href).status_code == 200, href


def test_the_type_ahead_offers_help_and_its_words(client):
    out = client.get("/api/search", params={"in": "command", "q": "HELP FU"}).json()
    titles = [s["title"] for s in out["items"]]
    assert "HELP FUNC" in titles
    alone = client.get("/api/search", params={"in": "command", "q": "HELP"}).json()
    assert any(s.get("href") == "/help" for s in alone["items"])


def test_the_keys_page_lists_the_registry_and_the_words(client):
    r = client.get("/help/keys")
    assert r.status_code == 200 and "the-command-line" in r.text and "<kbd>F1</kbd>" in r.text and "<code>HELP</code>" in r.text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

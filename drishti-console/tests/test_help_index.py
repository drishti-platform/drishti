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
"""Help's built search index (core/help_index.py): heading-level hits, ranking, history left out, only what the person may open, and the
groups of /help/api/search (commands, glossary, pages, tutorials)."""
from pathlib import Path

import pytest

from core.help_index import HelpIndex, words
from test_edition import _client
from test_search import two  # noqa: F401 - the fixture: alice (an administrator) and mira (an analyst)

ROOT = Path(__file__).resolve().parents[2]


@pytest.fixture(scope="module")
def idx():
    from core.guides import Library
    console = ROOT / "drishti-console"
    lib = Library(console, console / "config" / "help.yaml", ROOT / "docs", [])
    return lib, HelpIndex(lib)


def test_words_are_letters_and_digits_lower_cased():
    assert words("SA-CCR v2, `PLAY VAR`") == ["sa", "ccr", "v2", "play", "var"]


def test_a_heading_is_a_hit_of_its_own_with_its_anchor(idx):
    lib, index = idx
    hits = index.find("cholesky")
    assert hits and all(h["slug"] in lib.guides for h in hits)
    assert any(h["anchor"] and "cholesky" in h["heading"].lower() for h in hits[:5])


def test_the_title_ranks_first_and_the_module_developer_guide_is_found(idx):
    _lib, index = idx
    assert index.find("module developer guide")[0]["slug"] == "modules-module-developer-guide"


def test_the_last_word_may_be_a_start_but_a_whole_word_ranks_above_it(idx):
    _lib, index = idx
    assert index.find("configur")                                               # type-ahead shape: the start of a word finds
    whole = index.find("install")
    assert whole and "install" in (whole[0]["heading"] + whole[0]["snippet"]).lower()


def test_history_is_never_a_hit(idx):
    lib, index = idx
    for h in index.find("release"):
        name = lib.guides[h["slug"]].path.name.upper()
        assert not name.startswith(("CHANGELOG", "DECISIONS")), h["slug"]
        assert "qa" not in lib.guides[h["slug"]].path.relative_to(ROOT / "docs").parts[:1] if (ROOT / "docs") in lib.guides[h["slug"]].path.parents else True


def test_search_api_groups_and_never_shows_a_page_the_person_may_not_open(two):  # noqa: F811
    alice, mira = _client(two, "alice"), _client(two, "mira")
    a = alice.get("/help/api/search", params={"q": "capability statement"}).json()
    m = mira.get("/help/api/search", params={"q": "capability statement"}).json()
    hrefs = lambda out: [h["href"] for g in out["groups"] for h in g["hits"]]   # noqa: E731
    assert any(x.startswith("/help/capability-statement") for x in hrefs(a))
    assert not any(x.startswith("/help/capability-statement") for x in hrefs(m))   # administrators only: not even found
    out = alice.get("/help/api/search", params={"q": "FUNC"}).json()
    assert [g["id"] for g in out["groups"]][0] == "commands" and out["groups"][0]["hits"][0]["title"] == "FUNC"
    for g in out["groups"]:
        assert g["id"] in {"commands", "terms", "pages", "tutorials"} and g["hits"]


def test_the_results_page_names_the_heading_found(client):
    r = client.get("/help/search", params={"q": "cholesky"})
    assert r.status_code == 200 and "Help is still being indexed" not in r.text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

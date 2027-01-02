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

"""Knowledge (docs/knowledge/): WHAT, the reserved word (alone the home; a term, its long name or a synonym its glossary entry; other
words a search of the Knowledge pages), its type-ahead, the help centre's Knowledge section and the "What does this mean?" links."""
from __future__ import annotations

from pathlib import Path

import pytest
import yaml

from core.knowledge import Glossary, anchor

CONSOLE = Path(__file__).resolve().parent.parent
DOCS = CONSOLE.parent / "docs"


@pytest.mark.parametrize("typed,where", [("WHAT <GO>", "/what"), ("what", "/what"), ("WHAT LEI <GO>", "/what?q=LEI"),
                                         ("What yield curve", "/what?q=yield%20curve")])
def test_the_reserved_word_what_goes_to_knowledge(client, typed, where):
    r = client.get("/go", params={"q": typed}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == where


@pytest.mark.parametrize("words,target", [
    ("yield curve", "/help/knowledge-data#term-interest-rate-curve"),
    ("Yield   Curves?", "/help/knowledge-data#term-interest-rate-curve"),
    ("legal entity identifier", "/help/knowledge-data#term-lei"),
    ("lei", "/help/knowledge-data#term-lei"),
    ("LEI", "/help/knowledge-data#term-lei"),
    ("gdp", "/help/knowledge-world#term-gdp"),
    ("ETF", "/help/knowledge-world#term-etf"),
    ("net asset value", "/help/knowledge-world#term-nav"),
    ("GOOGL", "/help/knowledge-world#term-share-class")])
def test_what_a_term_opens_its_glossary_entry(client, words, target):
    r = client.get("/what", params={"q": words}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == target
    page, _, frag = target.removeprefix("/help/").partition("#")
    assert f'id="{frag}"' in client.get(f"/help/{page}").text


def test_what_alone_opens_the_knowledge_home_and_it_lists_the_pages(client):
    r = client.get("/what", follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/help/knowledge"
    home = client.get("/help/knowledge").text
    for slug in ("knowledge-data", "knowledge-world"):
        assert f'href="/help/{slug}"' in home
    assert 'href="/help/knowledge-data#term-lei"' in home      # the glossary A to Z links each entry


def test_what_other_words_search_only_the_knowledge_pages(client):
    page = client.get("/what", params={"q": "ownership tree"})
    assert page.status_code == 200 and "data-what-search" in page.text
    assert 'href="/help/knowledge-data"' in page.text
    assert 'href="/help/world-data-guide"' not in page.text                     # the guides are a link away, not in the hits
    assert 'action="/what"' in page.text


def test_what_in_the_type_ahead_offers_the_home_then_the_terms(client):
    s = client.get("/api/search", params={"in": "command", "q": "WHAT"}).json()["items"]
    assert s[0]["mnemonic"] == "WHAT" and s[0]["href"] == "/help/knowledge" and s[0]["complete"] == "WHAT "
    s = client.get("/api/search", params={"in": "command", "q": "what interest rate cu"}).json()["items"]
    assert s[0]["complete"] == "WHAT Interest rate curve" and s[0]["href"] == "/help/knowledge-data#term-interest-rate-curve"
    s = client.get("/api/search", params={"in": "command", "q": "WHAT zzz qqq"}).json()["items"]
    assert s == [{"mnemonic": "WHAT", "title": "Search the Knowledge pages for zzz qqq", "subtitle": "No term of the glossary is called that",
                  "complete": "WHAT zzz qqq", "href": "/what?q=zzz%20qqq", "type": "what", "group": "command"}]


def test_the_glossary_matches_terms_names_and_synonyms_and_no_word_twice():
    g = Glossary(DOCS)
    assert g.find("LEI").term == "LEI" and g.find("legal entity identifier").term == "LEI"
    assert g.find("yield curves").term == "Interest rate curve" and g.find("gdp").term == "GDP"
    assert g.find("") is None and g.find("no such thing at all") is None
    seen = {}
    for e in g.entries():
        for w in e.words:
            assert seen.setdefault(w, e.term) == e.term, (w, seen[w], e.term)
    assert anchor("SA-CCR") == "term-sa-ccr"


def test_knowledge_is_a_section_of_the_help_centre_with_every_knowledge_page(client):
    """Knowledge is one of the eight tiles of the help centre (2.9.11.a, mock-up help-hub/A), its home first, every page of docs/knowledge."""
    catalogue = yaml.safe_load((CONSOLE / "config" / "help.yaml").read_text())
    sec = next(s for s in catalogue["sections"] if s["id"] == "knowledge")
    pages = [g for grp in sec["groups"] for g in grp["guides"]]
    assert pages[0]["slug"] == "knowledge"
    assert {g["doc"] for g in pages} == {"knowledge/README.md"} | {f"knowledge/{p.name}" for p in (DOCS / "knowledge").glob("*.md")
                                                                   if p.name != "README.md"}
    index = client.get("/help").text
    assert 'href="/help/section/knowledge"' in index
    page = client.get("/help/section/knowledge").text
    assert page.index('href="/help/knowledge"') < page.index('href="/help/knowledge-data"')


def test_every_what_does_this_mean_target_opens_its_section(client):
    targets = yaml.safe_load((CONSOLE / "config" / "help.yaml").read_text())["knowledge"]
    assert {"us-company", "fund", "fund-holder", "index-funds"} <= set(targets)
    for key, target in targets.items():
        page, _, frag = target.partition("#")
        r = client.get(f"/help/{page}")
        assert r.status_code == 200, key
        if frag:
            assert f'id="{frag}"' in r.text, key


def test_a_view_of_a_kind_with_a_knowledge_page_carries_the_link(client, monkeypatch):
    assert "data-what-link" not in client.get("/v/trade/IRS-48213").text           # no Knowledge target for the kind: no link
    monkeypatch.setitem(client.app.state.templates.env.globals["KNOWLEDGE"], "trade", "knowledge-data#term-kind")
    page = client.get("/v/trade/IRS-48213").text
    assert 'href="/help/knowledge-data#term-kind" data-what-link' in page and "What does this mean?" in page


def test_knowledge_is_in_the_help_menu_once(client):
    page = client.get("/t").text
    assert page.count('class="mega-item" href="/what"') == 1 and "WHAT &lt;term&gt;" in page      # listed once in the menu: the sitemap (2.9.11.e)
    assert page.count('class="tbp-item" href="/what"') == 1                                         # and once in the phone top bar's navigation sheet, which reads the same sitemap


def test_a_page_listed_in_two_sections_keeps_its_term_anchors_in_knowledge(tmp_path):
    """A module's Knowledge page is often also one of its Help pages: the same file, whole. Whichever renders first (the Help page, as
    the warm-up does), the Knowledge page keeps the term anchors a glossary link lands on."""
    from core.guides import Library

    (tmp_path / "terms.md").write_text("# Terms\n\n## Words\n\n- **Yield**: what it pays.\n", encoding="utf-8")
    catalogue = tmp_path / "help.yaml"
    catalogue.write_text(yaml.safe_dump({"sections": [
        {"id": sid, "groups": [{"title": "t", "guides": [{"slug": slug, "title": "Terms", "doc": "terms.md"}]}]}
        for sid, slug in (("demo", "module-terms"), ("knowledge", "knowledge-terms"))]}), encoding="utf-8")
    library = Library(CONSOLE, catalogue, tmp_path, sections=[{"id": "demo", "name": "Demo"}, {"id": "knowledge", "name": "Knowledge"}])
    assert 'id="term-yield"' not in library.render("module-terms")["html"]
    assert 'id="term-yield"' in library.render("knowledge-terms")["html"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

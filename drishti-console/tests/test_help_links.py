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

"""Every link in the help centre goes somewhere (DOC-18), and headings get GitHub's anchors (DOC-19).

The crawl starts at /help, follows every in-help link to every guide it reaches, and fails on a link the help
centre cannot open, a guide that does not render, or an anchor the target page does not have.
"""
import html
import re

import pytest

_HREF = re.compile(r'<a\b[^>]*\bhref="([^"]*)"[^>]*>')
_UNAVAILABLE = re.compile(r'data-unavailable="([^"]*)"')
_ID = re.compile(r'\bid="([^"]+)"')


def _crawl(client):
    pages, todo, dead = {}, ["/help"], []
    while todo:
        path = todo.pop()
        if path in pages:
            continue
        r = client.get(path)
        pages[path] = r
        if r.status_code != 200:
            continue
        for tag in _HREF.finditer(r.text):
            gone = _UNAVAILABLE.search(tag.group(0))
            if gone:
                dead.append(f"{path}: {html.unescape(gone.group(1))}")
                continue
            target = html.unescape(tag.group(1)).split("#")[0]
            if target.startswith("/help/") and not target.startswith(("/help/search", "/help/context", "/help/reference/")) and target not in pages:
                todo.append(target)
    return pages, dead


@pytest.mark.slow_test(seconds=400, reason="crawls every Help page reachable from /help: with every repository's documents about 700 pages (measured ~90 s alone)")
def test_every_link_in_the_help_centre_opens_a_guide_and_every_anchor_exists(client):
    pages, dead = _crawl(client)
    assert not dead, f"{len(dead)} in-help links go nowhere:\n" + "\n".join(sorted(dead))
    bad = [p for p, r in pages.items() if r.status_code != 200]
    assert not bad, f"guides that do not open: {bad}"
    ids = {p: set(_ID.findall(r.text)) for p, r in pages.items()}
    broken = []
    for p, r in pages.items():
        for tag in _HREF.finditer(r.text):
            href = html.unescape(tag.group(1))
            if "#" not in href:
                continue
            target, anchor = href.split("#", 1)
            target = target or p
            if anchor and target.startswith("/help/") and target in ids and anchor not in ids[target]:
                broken.append(f"{p}: {href}")
    assert not broken, f"{len(broken)} anchors the target guide does not have:\n" + "\n".join(sorted(broken))
    assert len(pages) >= 40


def test_headings_get_the_same_anchors_as_on_github():
    from core.guides import github_slug

    assert github_slug("Delta — Delta Lake") == "delta--delta-lake"
    assert github_slug("<code>drishti.pivot</code> — the Pivot tab") == "drishtipivot--the-pivot-tab"
    assert github_slug("Step 13 · (optional) Turn on sign-in") == "step-13--optional-turn-on-sign-in"
    assert github_slug("Alt+C · Calc, Python on a view") == "altc--calc-python-on-a-view"
    assert github_slug("Waves 12–21 · capability roadmap after 1.10") == "waves-1221--capability-roadmap-after-110"
    assert github_slug("Rates &amp; FX") == "rates--fx"
    assert github_slug("Ünïcode Straße_x") == "ünïcode-straße_x"


def test_a_double_hyphen_anchor_from_a_repository_document_works_in_the_app(client):
    assert 'id="delta--delta-lake"' in client.get("/help/configuration").text          # the heading "`delta` — Delta Lake"
    linked = 0
    for slug in ("operations", "data-guide"):
        page = client.get(f"/help/{slug}")
        if page.status_code != 200:
            continue
        hrefs = set(re.findall(r'href="(/help/[^"#]+)#delta--delta-lake"', page.text))
        for h in hrefs:
            linked += 1
            assert 'id="delta--delta-lake"' in client.get(h).text, h
    assert linked, "a repository document's link to the Delta section opens in the app"


def test_the_bring_your_data_index_is_in_the_help():
    from pathlib import Path
    text = (Path(__file__).resolve().parents[1] / "config" / "help.yaml").read_text(encoding="utf-8")
    assert "doc: bring-your-data/README.md" in text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_a_module_packages_copy_of_a_shipped_guide_keeps_its_links(tmp_path):
    """A module package carries docs/guides/rupaka/X.md as guides/X.md: its relative links resolve as they stand beside the shipped original,
    so a packaged module's Help page draws no dead link (the clean-room install's doors check)."""
    from pathlib import Path
    from core import guides
    here = Path(__file__).resolve().parents[1]
    lib = guides.Library(here, here / "config" / "help.yaml", here.parent / "docs")
    copy = tmp_path / "market_data" / "guides" / "GROUPINGS_AND_ANALYTICS.md"
    copy.parent.mkdir(parents=True)
    copy.write_text((here.parent / "docs" / "guides" / "rupaka" / "GROUPINGS_AND_ANALYTICS.md").read_text(encoding="utf-8"), encoding="utf-8")
    body = lib.fragment(copy)
    assert "data-unavailable" not in body, re.findall(r'data-unavailable="([^"]+)"', body)


def test_a_module_package_file_the_consoles_copy_does_not_carry_is_named_not_a_dead_link(tmp_path):
    """The console keeps a module's parts it shows (module.yaml, console/, docs/, guides/...), not its packs: a guide's link to
    ../../packs/<pack>/README.md names that package file; a link into a folder the copy does carry that is not there stays a dead link."""
    from pathlib import Path
    from core import guides
    here = Path(__file__).resolve().parents[1]
    lib = guides.Library(here, here / "config" / "help.yaml", here.parent / "docs")
    part = tmp_path / "shop" / "1.0.0"
    (part / "docs" / "bring-your-data").mkdir(parents=True)
    lib.packages.add(part.resolve())                 # the part's folder, as the module's Help hands its pages over (module_parts._help: package)
    page = part / "docs" / "bring-your-data" / "orders.md"
    page.write_text("# Orders\n\nSee [the pack](../../packs/shop-orders/README.md) and [gone](../missing.md).\n", encoding="utf-8")
    body = lib.fragment(page)
    assert 'title="In the module package: packs/shop-orders/README.md"' in body and ">the pack</span>" in body
    assert re.findall(r'data-unavailable="([^"]+)"', body) == ["../missing.md"]


def test_a_link_to_a_guide_hidden_from_the_person_is_drawn_closed(client, monkeypatch):
    """A page is rendered once for everyone; a guide it links to that this person is not shown (another edition's, a module or pack that
    is off) answers 404 for them, so the link is drawn disabled with the reason, as any door closed to them is (routes/help_routes.hidden_links)."""
    from routes import help_routes
    page = client.get("/help/build-guide")
    assert page.status_code == 200
    linked = sorted(set(re.findall(r'<a [^>]*href="/help/([\w-]+)[#"]', page.text)) - {"build-guide"})
    assert linked, "the page links no other guide"
    hide = linked[0]
    shown = help_routes.visible
    monkeypatch.setattr(help_routes, "visible", lambda request, g: g.slug != hide and shown(request, g))
    again = client.get("/help/build-guide").text
    assert not re.search(rf'<a [^>]*href="/help/{hide}[#"]', again), hide
    assert f'data-why="{help_routes.HIDDEN_GUIDE}"' in again
    assert all(re.search(rf'<a [^>]*href="/help/{s}[#"]', again) for s in linked[1:3])      # the others stay links


def test_a_module_help_page_names_its_package_folder(tmp_path):
    """Each page of a module's Help carries the folder of its part (``package``): the help centre tells a file the copy does not carry
    from a broken link by it, without reading the part's files for a marker."""
    from core import module_parts
    (tmp_path / "docs").mkdir()
    (tmp_path / "docs" / "a.md").write_text("# A\n", encoding="utf-8")
    (tmp_path / "docs" / "help.yaml").write_text("sections:\n  - id: shop\n    pages:\n      - {file: a.md, title: A}\n", encoding="utf-8")
    out = module_parts._help("shop", "Shop", tmp_path, {"docs": {"help": "docs/help.yaml"}})
    page = out["sections"][0]["groups"][0]["guides"][0]
    assert page["package"] == str(tmp_path) and page["doc"] == str((tmp_path / "docs" / "a.md").resolve())

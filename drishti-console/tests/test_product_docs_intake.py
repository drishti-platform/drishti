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
"""The one intake of the other repositories' documents (tools/docs/product_docs.py): globs, the listing rules (head, group, parent,
kind, a kept address, PDFs as downloads), the pictures a page shows, and the committed copy is what the pins and rules make."""
import importlib.util
import io
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("product_docs", ROOT / "tools" / "docs" / "product_docs.py")
pd = importlib.util.module_from_spec(spec)
spec.loader.exec_module(pd)


def test_globs():
    assert pd.glob_re("docs/*.md").match("docs/A.md") and not pd.glob_re("docs/*.md").match("docs/x/A.md")
    assert pd.glob_re("docs/**/*.md").match("docs/A.md") and pd.glob_re("docs/**/*.md").match("docs/x/y/A.md")
    assert pd.selected(["docs/A.md", "docs/ROADMAP.md", "src/B.md"], {"include": ["docs/*.md"], "exclude": ["docs/ROADMAP.md"]}) == ["docs/A.md"]


def test_pictures_a_page_shows_are_found():
    text = "![a](img/a.png) <img src=\"../b.jpg\"> ![c](https://x/c.png) ![d](img/missing.png)"
    assert pd.pictures("docs/G.md", text, {"docs/img/a.png", "b.jpg"}) == ["docs/img/a.png", "b.jpg"]


def test_the_listing_rules():
    p = {"repo": "drishti-x", "tag": "v1.0.0", "help": [
        {"glob": "docs/T.md", "head": "tutorials", "group": "X", "kind": "tutorial", "track": "build-apps"},
        {"glob": "docs/G.md", "head": "build-apps", "group": "X"},
        {"glob": "docs/api/*.md", "head": "reference", "group": "API", "parent": "docs/G.md"},
        {"glob": "decks/*.pdf", "head": "get-started", "group": "Overviews"}]}
    pages = {"docs/api/a.md": b"# a\n", "docs/G.md": b"---\nkind: guide\ncommands: [X]\n---\n# The guide\n", "docs/T.md": b"# Try it\n",
             "decks/O.pdf": b"%PDF"}
    out = pd.listing("x", p, pages, [])
    heads = {s["id"]: s for s in out["sections"]}
    guide = heads["build-apps"]["groups"][0]["guides"][0]
    assert guide["title"] == "X: The guide" and guide["children"][0]["slug"] == "x-api-a" and guide["kind"] == "guide"
    assert heads["tutorials"]["groups"][0]["guides"][0]["track"] == "build-apps"
    assert out["downloads"][0]["file"] == "products/x/v1.0.0/decks/O.pdf" and "reference" not in heads


def test_the_committed_copy_is_what_the_pins_and_rules_make():
    out = io.StringIO()
    assert pd.run(check=True, out=out) == 0, out.getvalue()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

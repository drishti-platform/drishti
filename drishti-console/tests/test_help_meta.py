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
"""The page model, the tutorials by track, the generated tool pages and the downloads (core/help_meta.py, routes/help_api_routes.py), and
F1 on every screen (tools/docs/help_coverage.py)."""
import importlib.util
from pathlib import Path

from core import help_meta

ROOT = Path(__file__).resolve().parents[2]


def _tool(name):
    spec = importlib.util.spec_from_file_location(name, ROOT / "tools" / "docs" / f"{name}.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def test_every_screen_has_a_page_of_help_that_exists():
    covered, total, gaps = _tool("help_coverage").report()
    assert not gaps, "\n".join(gaps)
    assert covered == total >= 80


def test_a_page_with_no_screen_of_its_own_is_on_its_sitemap_item():
    console = ROOT / "drishti-console"
    assert help_meta.screen_of(console, "/admin/caches") == "caches"
    assert help_meta.screen_of(console, "/admin/caches/hot") == "hot-memory"     # the longest address wins
    assert help_meta.screen_of(console, "/nowhere-at-all") == ""


def test_the_page_model(client):
    m = client.get("/help/api/page/modules-module-developer-guide").json()
    assert m["title"] == "Module Developer Guide" and m["source"]["product"] == "modules" and m["release"]
    assert m["breadcrumb"][0] == {"name": "Help", "href": "/help"} and m["next"] and m["toc"]
    assert set(m) >= {"slug", "head", "head_name", "kind", "audience", "commands", "screen", "prev", "next", "related", "pdf", "tutorial"}
    assert client.get("/help/api/page/no-such-page").status_code == 404


def test_tutorials_by_track(client):
    tracks = client.get("/help/api/tutorials").json()["tracks"]
    names = [t["track"] for t in tracks]
    assert names == [t for t, _n in help_meta.TRACKS if t in names] and "build-apps" in names and "build-modules" in names
    card = tracks[0]["cards"][0]
    assert {"slug", "title", "minutes", "level", "ready", "missing"} <= set(card)


def test_a_tutorials_needs_are_met_or_name_the_fix():
    class R:
        class state:
            person = {"enabled-packs": ["core"]}
    st = help_meta.needs_state(R(), {"packs": ["core", "no-such-pack"], "data": ["trade"]})
    assert not st["ready"] and st["missing"] == [{"what": "pack", "id": "no-such-pack", "fix_href": "/admin/artifacts", "fix_command": ""}]


def test_troubleshooting_and_downloads(client):
    r = client.get("/help/troubleshooting")
    assert r.status_code == 200 and 'href="/help/' in r.text
    pdfs = help_meta.downloads(ROOT / "docs")
    assert pdfs and all(d["href"].endswith(".pdf") for d in pdfs)
    got = client.get(pdfs[0]["href"])
    assert got.status_code == 200 and got.headers["content-type"] == "application/pdf" and got.content[:4] == b"%PDF"
    assert client.get("/help/download/../../config/help.yaml").status_code == 404


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

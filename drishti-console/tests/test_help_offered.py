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

"""What Help offers a person who is not an administrator: a head with roles: (Administer) is never offered in a list, a search, the
Tutorials head, the Keys and commands page or a page model's links, though its pages open by a direct link; a page the edition hides is
not drawn in the F1 panel either."""
import json

import pytest

from core.auth import Identity

ADMIN_TUTORIALS = ("docs-tutorials-15-connect-your-data", "docs-tutorials-22-a-cluster-of-three")


@pytest.fixture
def plain(client, monkeypatch):
    async def viewer(cookie, _backend):
        return Identity("pat", "Pat", ("viewer",), None)
    monkeypatch.setattr(client.app.state.auth, "current", viewer)
    return client


def test_the_administer_tutorials_are_listed_for_an_administrator_only(client, plain):
    page = plain.get("/help/tutorials").text
    api = json.dumps(plain.get("/help/api/tutorials").json())
    for slug in ADMIN_TUTORIALS:
        assert f"/help/{slug}" not in page, slug
        assert f'"{slug}"' not in api, slug
        assert plain.get(f"/help/{slug}").status_code == 200, slug          # a direct link still opens it


def test_the_page_api_names_no_closed_head_in_its_links(plain):
    m = plain.get("/help/api/page/deployment-qa").json()
    assert m["breadcrumb"] and not [c for c in m["breadcrumb"] if c["href"] == "/help/section/administer"], m["breadcrumb"]
    from core.guides import Guide  # noqa: F401 - the page model's links are slugs of guides
    for link in [m.get("prev"), m.get("next"), *(m.get("related") or [])]:
        if link:
            g = plain.get(f"/help/api/page/{link['slug']}").json()
            assert g.get("head") != "administer", link


def test_a_word_of_an_administer_page_is_not_offered_but_its_link_opens(plain, monkeypatch, tmp_path):
    from core import help_words
    from routes import help_api_routes
    monkeypatch.setattr(help_words, "_sources", lambda request, lib: [("test", {"ZZADMIN": "deployment-qa"})])
    monkeypatch.setattr(help_words, "_allowed", lambda request, w: True)
    keys = tmp_path / "help-keys.json"
    keys.write_text(json.dumps({"keys": [], "words": ["ZZADMIN"]}), encoding="utf-8")
    monkeypatch.setattr(help_api_routes, "KEYS_FILE", keys)
    found = plain.get("/help/api/search", params={"q": "ZZADMIN"}).json()
    assert not [g for g in found["groups"] if g["id"] == "commands"], found
    assert "ZZADMIN" not in plain.get("/help/keys").text
    r = plain.get("/help/word/ZZADMIN", follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/help/deployment-qa"


def test_the_f1_panel_does_not_draw_a_page_the_edition_hides(client, monkeypatch):
    from core import under_construction
    r = client.get("/help/peek/func")
    assert r.status_code == 200, r.text[:300]
    target = client.get("/help/context/func", follow_redirects=False).headers["location"][len("/help/"):].partition("#")[0]
    shown = under_construction.Registry.help_hidden
    monkeypatch.setattr(under_construction.Registry, "help_hidden", lambda self, slug: slug == target or shown(self, slug))
    assert client.get("/help/peek/func").status_code == 404


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

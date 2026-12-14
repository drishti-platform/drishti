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


"""The shell model (i9d lane D2, core/shell_model.py): the one server-built description of the page chrome. Per-role menus (what a person
may see is decided on the server and carried by the model), the brand from configuration only, the chrome modes, the model filled in the
harness capture (tests/page_capture.py), and a guard that the chrome templates read only the model for these values."""
from __future__ import annotations

import json
import re
from types import SimpleNamespace

import pytest

import server_answers
from conftest import CONSOLE
from core import shell_model
from page_capture import Recorder
from test_edition import _app, _client, _people

TEMPLATES = CONSOLE / "web" / "templates"
#: the templates that draw the chrome: they read the shell model for the brand, the menus, the footer, the tabs, the rail, the person
CHROME = ("base.html", "_footer.html", "_nav_public.html", "_theme_menu.html", "terminal/_topbar.html", "admin/_nav.html", "rupaka/shell.html")
#: the values the model owns: a chrome template must not read these from the context or call the helpers behind them
BRAND = re.compile(r"\{\{[^}]*\b(PRODUCT|TAGLINE|COPYRIGHT|NOTICE|LOGO|FAVICON|APPLE_TOUCH_ICON|DEFAULT_THEME)\b")
HELPERS = re.compile(r"\b(top_bar_menus|footer_links|admin_tabs|bi_rail|lens_links|server_notice|server_about|pack_switcher|SERVERS?)\b")


def _capture(app, tmp_path, path: str, user: str = "alice") -> dict:
    """The shell of the capture of the page at ``path`` (the harness's own hook, on this app's template environment)."""
    rec = Recorder(tmp_path)
    rec.install(app.state.templates)
    assert _client(app, user).get(path).status_code == 200
    files = list(tmp_path.glob("*.json"))
    assert files, "the harness captured nothing"
    return next(json.loads(p.read_text(encoding="utf-8")) for p in files if json.loads(p.read_text(encoding="utf-8"))["shell"].get("menus"))["shell"]


def _hrefs(shell: dict) -> set[str]:
    return {i["href"] for m in shell["menus"] for c in m["columns"] for i in c["items"]}


def test_the_model_is_filled_in_the_capture(backend, monkeypatch, tmp_path):
    shell = _capture(_app(backend, monkeypatch), tmp_path, "/t")
    for key in ("mode", "path", "brand", "user", "menus", "section_tabs", "rail", "section_label", "footer", "public_nav", "servers", "packs",
                "business_date", "notices", "themes", "phone", "inputs"):
        assert key in shell, key
    assert shell["mode"] == "full" and shell["menus"] and shell["themes"] and shell["footer"]["links"]
    assert shell["user"]["signed_in"] and shell["user"]["display"] and shell["brand"]["product"]
    assert shell["phone"]["menus"] == [{"label": m["label"], "icon": m["icon"], "active": m["active"]} for m in shell["menus"]]


def test_each_role_gets_the_menus_the_server_decides(backend, monkeypatch, tmp_path):
    app = _app(backend, monkeypatch)
    _people(app, monkeypatch, {"admin1": ("admin",), "viewer1": ("viewer",)})
    admin = _capture(app, tmp_path / "a", "/t", "admin1")
    viewer = _capture(app, tmp_path / "v", "/t", "viewer1")
    assert admin["user"]["admin"] is True and viewer["user"]["admin"] is False
    assert admin["user"]["roles"] == ["admin"] and viewer["user"]["roles"] == ["viewer"]
    assert any(h.startswith("/admin/") for h in _hrefs(admin)) or any(t["href"].startswith("/admin/") for t in admin["section_tabs"])
    assert not any(t["href"].startswith("/admin/") for t in viewer["section_tabs"]), "a viewer was offered Admin tabs"
    assert not [h for h in _hrefs(viewer) if h.startswith("/admin/")], "a viewer was offered Admin in the menus"


def test_the_current_item_is_marked_on_the_server(backend, monkeypatch, tmp_path):
    shell = _capture(_app(backend, monkeypatch), tmp_path, "/t")
    items = [i for m in shell["menus"] for c in m["columns"] for i in c["items"]]
    on = [i for i in items if i["active"]]
    assert all(i["href"] == "/t" or (i["match"] and "/t".startswith(i["match"])) for i in on)
    assert {m["label"] for m in shell["menus"] if m["active"]} == {m["label"] for m in shell["menus"] for c in m["columns"] for i in c["items"] if i["active"]}


def test_the_brand_comes_from_configuration_only(backend, monkeypatch, tmp_path):
    app = _app(backend, monkeypatch)
    assert app.state.editions.follow(server_answers.branded(product="Acme Insight", tagline="Acme tagline", copyright="(c) Acme Ltd"))
    shell = _capture(app, tmp_path, "/t")
    assert shell["brand"]["product"] == "Acme Insight" and shell["brand"]["tagline"] == "Acme tagline"
    assert shell["brand"]["copyright"] == "(c) Acme Ltd" and shell["footer"]["name"] == "Acme Insight" and shell["footer"]["fine"] == "(c) Acme Ltd"
    html = _client(app).get("/t").text
    assert 'data-product="Acme Insight"' in html and "Acme tagline" in html
    source = (CONSOLE / "core" / "shell_model.py").read_text(encoding="utf-8")
    assert not re.search(r"(?<![\w.-])Drishti(?![\w-])", re.sub(r'(?m)^#.*$|""".*?"""', "", source, flags=re.S)), "shell_model.py writes the product's name"


def test_the_chrome_modes():
    def request(path):
        return SimpleNamespace(url=SimpleNamespace(path=path))
    assert shell_model.mode_of(request("/t"), {}) == "full"
    assert shell_model.mode_of(request("/embed/view/x"), {}) == "embed"
    for asked in ("bare", "print", "embed", "full"):
        assert shell_model.mode_of(request("/t"), {"chrome": asked}) == asked
    assert shell_model.mode_of(request("/t"), {"chrome": "fancy"}) == "full", "an unknown mode is not taken"
    assert set(shell_model.MODES) == {"full", "bare", "embed", "print"}


def _visible(text: str) -> str:
    return re.sub(r"\{#.*?#\}", "", text, flags=re.S)


@pytest.mark.static
@pytest.mark.parametrize("name", CHROME)
def test_the_chrome_templates_read_only_the_model(name):
    text = _visible((TEMPLATES / name).read_text(encoding="utf-8"))
    text = "\n".join(l for l in text.split("\n") if "block title" not in l)       # a page's own title block says its own title
    assert not BRAND.search(text), f"{name} reads a brand value from the context: read shell_model().brand"
    assert not HELPERS.search(text), f"{name} calls a menu helper or reads the shell's inputs: read shell_model()"
    assert "shell_model()" in text, f"{name} does not read the shell model"


@pytest.mark.static
def test_the_model_is_registered_once_and_built_by_render():
    assert 'globals["shell_model"]' in (CONSOLE / "core" / "app.py").read_text(encoding="utf-8")
    assert "shell_model.build(" in (CONSOLE / "routes" / "common.py").read_text(encoding="utf-8")


def test_the_section_is_named_as_the_consoles_own_pages_name_it():
    """Where the menus are built (core/menus.py) the model says which strip the page is in: the Shell gives it as the accessible name of the tabs or the rail."""
    from core import menus
    tabs = [{"href": "/admin/users", "match": "/admin/users"}, {"href": "/admin/roles", "match": ""}]
    rail = [{"href": "/bi/workspace", "match": "/bi/workspace"}, {"href": "/bi/runs", "match": ""}]
    assert menus.section_label("/admin/users", tabs, rail) == "Administration"
    assert menus.section_label("/admin/roles/new", tabs, rail) == "Administration"
    assert menus.section_label("/bi/runs", tabs, rail) == "Business intelligence"
    assert menus.section_label("/t", tabs, rail) == ""
    assert menus.section_label("/t", [], []) == ""


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

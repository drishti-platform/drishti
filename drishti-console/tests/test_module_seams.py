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
"""The four seams a module contributes through (KERNEL_AND_MODULES.md, the module's console part), read through the hosted-part resolver
(core/module_parts.py): Pivot presets (``console/pivot-presets.yaml``), Knowledge pages and glossary (``docs/knowledge/``), in-context pages
and menu entries (``in-context:`` / ``menus:`` of ``console/plugin.yaml``) and Admin pages (``admin-pages:``). Over the SDK archetype's
module ``greeter``: the kernel alone shows only the framework's entries; with the module on its own appear; off, they are gone; an Admin
page is an administrator's only; a name the kernel owns keeps the kernel's."""
from __future__ import annotations

import re
from pathlib import Path
from types import SimpleNamespace

from core import menus, packs, pivot_presets
from core.knowledge import Glossary
from module_parts_fake import Registry
from test_module_parts import _console

PLUGIN = """format: 2
routes:
  - {id: hello, path: "/hello/{name}", page: hello.html, function: GREETER, title: "Hello"}
  - {id: board, path: "/board", page: hello.html, title: "Board"}
menus:
  - {menu: help, label: "Say hello", route: hello, params: {name: world}, icon: emoji-smile, desc: "The greeter module's page"}
  - {menu: help, label: "Greeter board", route: board, icon: emoji-smile}
in-context:
  /m/greeter/board: "the Greeter board admin tab"
admin-pages:
  - {id: greeter-board, label: "Greeter board", route: board, desc: "Who was greeted"}
api:
  proxy:
    - GET /greeting/{name}
"""
PRESETS = """presets:
  greet:
    title: Greetings cube
    word: GCUBE
    source: greeter-greeting
    lens: greeter
"""
GLOSSARY = """domains:
  hello: { page: hello.md, title: Greetings }
terms:
  - { term: HELLOWORLD, name: hello world, synonyms: [salutation], domain: hello, meaning: "What the greeter module says first." }
"""
HELLO_MD = "# Greetings\n\nThe greeter module's Knowledge page.\n\n## Glossary\n\n- **HELLOWORLD**: The first words.\n"
EXTRA = {"console/plugin.yaml": PLUGIN.encode(), "console/pivot-presets.yaml": PRESETS.encode(),
         "docs/knowledge/hello.md": HELLO_MD.encode(), "docs/knowledge/glossary.yaml": GLOSSARY.encode()}
CONSOLE = Path(__file__).resolve().parent.parent


def _on(client, backend, monkeypatch, tmp_path):
    reg = Registry(EXTRA)
    reg.state = "active"
    c = _console(client, tmp_path, reg, backend, monkeypatch)
    # a call outside a request (the glossary's lookups, packs.admin_pages) asks core/modules.py for the modules state and the person's answer
    # of the calling context: the process default (the NEWEST app's) and whatever an earlier test of this worker left bound. This test's app's
    # state and no person, put back after it, so the module's contributions do not depend on what ran before in the worker
    from core import modules as _mods
    mine = c.app.state.editions.modules
    monkeypatch.setattr(_mods, "state", lambda: mine)
    monkeypatch.setattr(_mods, "person", lambda: None)
    c.get("/t")                                                                       # the console learns the module (its parts refresh)
    return reg, c


def _menu_hrefs(page: str) -> list[str]:
    return re.findall(r'class="mega-item[^"]*" href="([^"]+)"', page)


def test_presets_the_kernel_alone_has_none_and_a_module_brings_its_own(client, backend, monkeypatch, tmp_path):
    assert pivot_presets.get("greet") is None and pivot_presets.command(["GCUBE"]) is None
    reg, c = _on(client, backend, monkeypatch, tmp_path)
    parts = [c.app.state.module_parts.part("greeter")]
    assert parts[0] is not None and set(parts[0].presets) == {"greet"}
    assert pivot_presets.get("greet", parts).word == "GCUBE" and pivot_presets.get("greet", parts).source == "greeter-greeting"
    assert pivot_presets.command(["GCUBE", "BY", "DESK"], parts) == "/pivot?preset=greet&text=BY+DESK"
    assert pivot_presets.command(["GCUBE"]) is None                                    # the kernel's own list is untouched
    assert "Greetings cube" in c.get("/pivot?preset=greet").text
    reg.state = "off"
    c.get("/t")
    assert "Greetings cube" not in c.get("/pivot?preset=greet").text                   # off: the preset is gone (the plain Pivot opens)


def test_a_name_or_word_the_kernel_owns_keeps_the_kernels(monkeypatch):
    kernel = {"mine": pivot_presets.Preset("mine", "Kernel", "KW", "s", "", "source", "pivot")}
    monkeypatch.setattr(pivot_presets, "presets", lambda: kernel)
    one = SimpleNamespace(id="a", presets={"mine": {"title": "Module", "word": "ZZ"}, "other": {"title": "Other", "word": "KW"}, "fine": {"word": "FW"}})
    two = SimpleNamespace(id="b", presets={"fine": {"title": "Second", "word": "FW2"}, "again": {"word": "FW"}})
    out = pivot_presets.merged([one, two])
    assert set(out) == {"mine", "fine"} and out["mine"].title == "Kernel" and out["fine"].title == "fine"   # kernel first, then module-id order


def test_knowledge_glossary_and_pages(client, backend, monkeypatch, tmp_path):
    g = client.app.state.glossary
    assert g.find("helloworld") is None and all(e.folder == g.dir for e in g.entries())
    reg, c = _on(client, backend, monkeypatch, tmp_path)
    e = c.app.state.glossary.find("salutation")
    assert e is not None and e.term == "HELLOWORLD" and e.page == "hello.md" and e.folder.name == "knowledge" and e.folder != g.dir
    assert [x.term for x in c.app.state.glossary.starting("hello")] == ["HELLOWORLD"]
    where = c.get("/what?q=hello+world", follow_redirects=False)                       # WHAT <term>: the module's page, at the term's anchor
    assert where.status_code == 303 and where.headers["location"].endswith("-hello#term-helloworld"), where.headers
    assert "The greeter module" in c.get(where.headers["location"].split("#")[0]).text
    assert "knowledge-greeter-hello" in c.get("/help/section/knowledge").text          # the Knowledge section lists its page
    home = c.get("/what", follow_redirects=False).headers["location"]
    assert "What the greeter module says first." in c.get(home).text                    # the Knowledge home's glossary holds the module's term
    assert "What the greeter module says first." not in c.get("/help/knowledge-greeter-hello").text
    link = re.search(r'href="(/help/knowledge-greeter-hello)#([^"]+)"', c.get(home).text)
    assert link and link.group(2) == "term-helloworld", "the Knowledge home links the module's term by its anchor"
    assert f'id="{link.group(2)}"' in c.get(link.group(1)).text, "the module's page has the anchor the link names: the click lands on the term"
    reg.state = "off"
    c.get("/t")
    assert c.app.state.glossary.find("salutation") is None
    assert "knowledge-greeter-hello" not in c.get("/help/section/knowledge").text
    assert "What the greeter module says first." not in c.get(home).text


def test_the_kernels_term_wins_a_clash(tmp_path):
    docs = tmp_path / "docs"
    (docs / "knowledge").mkdir(parents=True)
    (docs / "knowledge" / "glossary.yaml").write_text("domains: {d: {page: d.md, title: D}}\nterms:\n  - {term: PFE, domain: d, meaning: kernel}\n")
    mk = tmp_path / "m" / "docs" / "knowledge"
    mk.mkdir(parents=True)
    (mk / "glossary.yaml").write_text("domains: {m: {page: m.md, title: M}}\nterms:\n  - {term: pfe, domain: m, meaning: module}\n  - {term: NEW, domain: m, meaning: module}\n")
    part = SimpleNamespace(id="m", version="1", knowledge=mk)
    parts = SimpleNamespace(ordered=lambda shown=None: [part] if shown is None or shown("m") else [])
    assert [(e.term, e.meaning) for e in Glossary(docs, parts, lambda mid: True).entries()] == [("PFE", "kernel"), ("NEW", "module")]
    assert [e.term for e in Glossary(docs, parts, lambda mid: False).entries()] == ["PFE"]


def test_in_context_and_menu_pages(client, backend, monkeypatch, tmp_path):
    kernel = menus.spec_of(CONSOLE, client.app.state.editions)
    reg, c = _on(client, backend, monkeypatch, tmp_path)
    spec = menus.spec_of(CONSOLE, c.app.state.editions, [c.app.state.module_parts.part("greeter")])
    assert spec["in-context"]["/m/greeter/board"] == "the Greeter board admin tab"
    assert "/m/greeter/board" not in (kernel.get("in-context") or {})                   # the kernel's own spec is not changed
    items = {it["id"]: it for m in spec["menus"] for col in m.get("columns") or [] for it in col.get("items") or []}
    assert items["greeter-say-hello"]["href"] == "/m/greeter/hello/world" and items["greeter-greeter-board"]["href"] == "/m/greeter/board"
    assert items["greeter-admin-greeter-board"]["href"] == "/m/greeter/board"
    assert "/m/greeter/board" in _menu_hrefs(c.get("/t").text)                          # the top bar draws it


def test_admin_pages_are_an_administrators_and_go_with_the_module(client, backend, monkeypatch, tmp_path):
    assert 'href="/m/greeter/board"' not in client.get("/admin/users").text
    reg, c = _on(client, backend, monkeypatch, tmp_path)
    tabs = c.get("/admin/users").text
    assert 'href="/m/greeter/board"' in tabs and "Greeter board" in tabs                # an administrator: the tab after the kernel's
    reg.state = "off"
    c.get("/t")
    assert 'href="/m/greeter/board"' not in c.get("/admin/users").text


def test_a_person_who_is_no_administrator_is_offered_no_module_admin_page(client, backend, monkeypatch, tmp_path):
    reg, c = _on(client, backend, monkeypatch, tmp_path)
    state = SimpleNamespace(person={"admin-pages": ["users"]}, identity=SimpleNamespace(is_admin=False))
    assert packs.admin_pages(SimpleNamespace(state=state, app=c.app)) == ["users"]
    state = SimpleNamespace(person={"admin-pages": ["users"]}, identity=SimpleNamespace(is_admin=True))
    assert packs.admin_pages(SimpleNamespace(state=state, app=c.app)) == ["users", "greeter-board"]

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

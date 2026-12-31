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

"""The doors check's own rules (tools/doors_check.py), without a stack: what is a dead end, what is a door said not to be the person's, the dead link
(href "#") and the links it never follows. The check itself runs against a real stack in doctor --acceptance and the drill legs."""
import doors_check as d


def test_a_dead_end_is_where_a_dead_click_lands():
    assert d.dead_end("http://c/?home=none", "/home/sa_cva_py"), "a Home asked for, the product's landing given"
    assert d.dead_end("http://c/?home=none", "/go?q=MODULE%20sa_cva_py"), "MODULE <id> asks for the module's landing"
    assert not d.dead_end("http://c/?home=none", "/?from=/var"), "the brand link opens the product's landing: not a dead end"
    assert d.dead_end("http://c/t?error=cannot%20read%20command%20LOADS", "/go?q=LOADS")
    assert d.dead_end("http://c/modules?open=sa_cva_py", "/home/sa_cva_py")
    assert not d.dead_end("http://c/m/sa_cva_py/play", "/go?q=CVAPLAY")
    assert d.dead_end("http://c/playgrounds?missing=SACVA", "/go?q=PLAY%20SACVA"), "a measure asked for, no playground opened"
    assert not d.dead_end("http://c/playgrounds", "/go?q=PLAY"), "PLAY alone lists the playgrounds"


def test_a_door_that_is_not_the_persons_must_say_so_in_the_gates_words():
    assert d.GATE_WORDS.search("doors-check-none may not open saccr-ead entities")
    assert d.GATE_WORDS.search("VRES is not available to you: ask your administrator")
    assert not d.GATE_WORDS.search("cannot read command 'LOADS'; type <MNEMONIC> <ID> <GO>")


def test_links_a_dead_hash_and_what_is_never_followed():
    p = d.Links()
    p.feed('<nav><a href="#">Dead</a><a href="#" data-menu-toggle>Menu</a><a href="/m/x/y">Y</a></nav><a href="/home/x" aria-disabled="true">Off</a>')
    dead = [a for a in p.out if a["href"] == "#" and not a["js"] and not a["disabled"]]
    assert [a["text"] for a in dead] == ["Dead"] and p.out[2]["nav"] and not p.out[3]["nav"] and p.out[3]["disabled"]
    for href in ("/logout", "/api/v1/x", "/lens/risk", "/static/a.css", "/data/export.xlsx", "/home/landing/desk"):
        assert d.skip_link(href), href
    assert not d.skip_link("/m/sa_cva_py/play") and not d.skip_link("/home/sa_cva_py")


def test_a_homes_panel_commands_are_found_wherever_they_sit():
    view = {"panels": [{"actions": [{"do": "host", "action": "open", "with": {"command": "LOADS trade"}}]}, {"rows": [{"cmd": "SACVA X-1"}]}]}
    assert d.commands_in(view, []) == ["LOADS trade", "SACVA X-1"]


def test_the_ordinary_role_is_the_one_named_else_the_first_the_site_has():
    class Admin:
        def api(self, path, body=None, method=None):
            return 200, ["admin", "viewer", "market-risk"]
    assert d.site_role(Admin(), "") == "market-risk"
    assert d.site_role(Admin(), "trader") == "trader"
    assert d.role_of({"DRISHTI_DOORS_ROLE": " quant "}) == "quant"


def test_the_table_counts_reds_and_renders_one_line_each():
    t = d.Table()
    t.add("admin", "sa_cva_py", "viewas", "sa_cva_py", "POST", False, 400, "HTTP 400: no Home sa_cva_py is offered to you")
    t.add("admin", "sa_cva_py", "home", "sa_cva_py", "/home/sa_cva_py", True, 200)
    out = d.render(t)
    assert out.splitlines()[0].startswith("[RED] admin") and out.splitlines()[-1].startswith("FAIL doors: 1 of 2 open, 1 red")


def test_help_rows_open_every_target_and_refuse_what_is_not_the_persons():
    import doors_help as h

    class O:
        console = "http://c"
        pages = {"/help/a": (200, '<a href="/help/b#x">x</a>'), "/help/b": (200, '<h2 id="y">'), "/help/keys": (200, "ok"),
                 "/help/section/module-sa_cva_py": (404, ""), "/help/context/home": (200, "home")}

        def page(self, p):
            if p.startswith("/go?q="):
                return 200, "http://c/help/var", ""
            c, b = self.pages.get(p, (200, "") if p.startswith("/help/") and p.rsplit("/", 1)[-1] in h.ADMINISTER else (404, ""))
            return c, "http://c" + p, b

    t = d.Table()
    mine = {"pages": ["/help/a", "/help/b"], "contextual": {"home": "/help/b#y"}, "words": {"VAR": "/help/var"}, "tools": ["/help/keys"]}
    everyone = {"pages": mine["pages"] + ["/help/section/module-sa_cva_py", "/help/admin"]}
    h.rows(O(), d.Who("role:market-risk", False), t, mine, everyone)
    reds = [(r["kind"], r["door"]) for r in t.reds()]
    assert reds == [("help-anchors", "/help/a -> /help/b#x")], reds          # /help/b has no id="x"
    kinds = {r["kind"] for r in t.rows}
    assert kinds == {"help-pages", "help-anchors", "help-f1", "help-words", "help-tools", "help-off", "help-admin"}
    assert sum(1 for r in t.rows if r["kind"] == "help-admin") == len(h.ADMINISTER) + 2 and len(h.ADMINISTER) == 47


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def _fake_stack(monkeypatch, delete_status):
    deleted = []

    class FakeOpener:
        def __init__(self, console, server, user, roles=(), secret=""):
            self.user = user

        def sign_in(self, password):
            return None

        def page(self, path):
            return 200, "http://c" + path, ""

        def api(self, path, body=None, method=None):
            if method == "DELETE":
                deleted.append(path.rsplit("/", 1)[1])
                return delete_status, None
            return 200, {}

    def boom(*a, **k):
        raise RuntimeError("a check person's pass failed")

    monkeypatch.setattr(d, "Opener", FakeOpener)
    monkeypatch.setattr(d, "distribution", lambda o: {})
    monkeypatch.setattr(d, "site_role", lambda o, wanted: "viewer")
    monkeypatch.setattr(d, "make_person", lambda admin, user, roles: "pw")
    monkeypatch.setattr(d, "page_lenses", lambda page: [])
    monkeypatch.setattr(d, "check_person", boom)
    return deleted


def test_every_check_account_is_deleted_even_when_a_pass_fails(monkeypatch):
    import pytest
    deleted = _fake_stack(monkeypatch, 204)
    with pytest.raises(RuntimeError):
        d.run("http://c", "http://s", secret="s", password="p")
    assert deleted == [d.CHECK_PREFIX + "admin"]


def test_a_check_account_that_is_not_deleted_is_a_red_row(monkeypatch):
    _fake_stack(monkeypatch, 500)
    monkeypatch.setattr(d, "check_person", lambda *a, **k: None)
    monkeypatch.setattr(d, "playgrounds", lambda *a, **k: None)
    monkeypatch.setattr(d, "help_pass", lambda *a, **k: None)
    monkeypatch.setattr(d, "mine", lambda o: {"modules": []})
    t = d.run("http://c", "http://s", secret="s", password="p")
    red = [r for r in t.reds() if r["kind"] == "cleanup"]
    assert {r["door"] for r in red} == {d.CHECK_PREFIX + n for n in ("admin", "role", "none")}
    assert all(r["http"] == 500 for r in red)


def test_a_lens_the_list_hides_is_a_warning_never_a_red():
    t = d.Table()
    d.hidden_lenses(t, {"id": "drishti.banking", "all": False, "lenses": {"offered": ["risk"], "hidden": ["sa_cva_py", "sa_ccr_py"]}}, True)
    t.add("admin", "banking", "home", "risk", "/home/risk", True, 200)
    assert not t.reds() and [r["door"] for r in t.warnings()] == ["sa_cva_py", "sa_ccr_py"]
    assert all(r["ok"] and r["state"] == "warning: hidden by the lens list drishti.lenses (distribution drishti.banking)" for r in t.warnings())
    out = d.render(t)
    assert "warnings (2, not red):" in out and "[WARN] admin" in out and "[RED]" not in out
    assert out.splitlines()[-1].startswith("PASS doors: 3 of 3 open, 2 warnings")
    j = d.as_json(t)
    assert j["reds"] == 0 and [r["door"] for r in j["warnings"]] == ["sa_cva_py", "sa_ccr_py"] and len(j["rows"]) == 3
    none = d.Table()
    d.hidden_lenses(none, {}, False)
    assert not none.warnings() and none.rows[0]["state"].startswith("skipped: no token secret")


def test_doctor_does_not_count_a_warning_as_a_red():
    import doctor

    class Runner:
        @staticmethod
        def role_of(env):
            return ""

        @staticmethod
        def run(*a, **k):
            t = d.Table()
            d.hidden_lenses(t, {"id": "drishti.banking", "lenses": {"hidden": ["sa_cva_py"]}}, True)
            return t

    out = doctor.module_doors("http://c", "http://s", "admin", "p", env={}, runner=Runner)
    assert not [a for a in out if a["level"] == "fail"] and any(a["level"] == "ok" for a in out)
    assert [a["name"] for a in out if a["level"] == "warn"] == ["door sa_cva_py lens sa_cva_py"]


def test_a_listed_lens_without_its_module_is_a_warning_row():
    t = d.Table()
    d.hidden_lenses(t, {"id": "drishti.banking", "lenses": {"notices": ["Lens sa_cva_py is listed but its module is not installed"]}}, True)
    assert not t.reds() and [(r["module"], r["door"]) for r in t.warnings()] == [("sa_cva_py", "sa_cva_py")]
    assert t.warnings()[0]["state"] == "warning: Lens sa_cva_py is listed but its module is not installed (drishti.lenses (distribution drishti.banking))"
    assert "[WARN]" in d.render(t) and d.render(t).splitlines()[-1].startswith("PASS doors")

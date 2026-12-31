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


def test_a_link_drawn_disabled_with_the_servers_words_is_read_as_such():
    p = d.Links()
    p.feed('<nav><span class="link-off mega-item" aria-disabled="true" data-why="you may not read trades" title="you may not read trades">Trade blotter'
           '</span></nav><span class="link-off" aria-disabled="true">x</span><a href="/home">Home</a>')
    assert p.off == [{"why": "you may not read trades", "nav": True, "text": "you may not read trades"}, {"why": "", "nav": False, "text": ""}]
    assert [a["href"] for a in p.out] == ["/home"], "a disabled link is never followed"


def test_a_link_out_of_drishti_is_open_only_when_drawn_as_external():
    p = d.Links()
    p.feed('<nav><a href="https://example.org/g" target="_blank" rel="noopener noreferrer" data-external>Guide</a>'
           '<a href="https://example.org/g" target="_blank" rel="noopener noreferrer">Guide <span>opens outside Drishti</span></a>'
           '<a href="https://example.org/g" target="_blank" rel="noopener noreferrer">Looks internal</a>'
           '<a href="https://example.org/g" target="_blank" rel="noopener">No noreferrer</a>'
           '<a href="http://example.org/g" target="_blank" rel="noopener noreferrer" data-external>Plain http</a></nav>')
    faults = [d.outside_fault(a) for a in p.out]
    assert faults[0] == "" and faults[1] == ""
    assert "internal link" in faults[2] and "new tab" in faults[3] and "not https" in faults[4]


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
    assert sum(1 for r in t.rows if r["kind"] == "help-admin") == len(h.ADMINISTER) + 2 and len(h.ADMINISTER) >= 40


def test_the_administer_guides_come_from_the_help_sources():
    import doors_help as h
    text = """sections:
  - id: use
    groups:
      - guides:
          - { slug: user-guide, title: U }
  - id: administer
    groups:
      - guides:
          - { slug: configuration, title: C, children: [
              { slug: configuration-how, title: H },
              { slug: configuration-server, title: S } ] }
          - { slug: capability-statement, roles: [admin], title: Secret }
          - { slug: cluster, title: K }
knowledge:
  - { slug: not-a-section }
"""
    assert h.administer_slugs(text) == ("configuration", "configuration-how", "configuration-server", "cluster")
    assert {"deployment-qa", "configuration", "stores-aerospike", "load-market-data", "operations-start", "benchmark"} <= set(h.ADMINISTER)
    assert "capability-statement" not in h.ADMINISTER


class _Page:
    """A console that answers one status and body for every address."""
    console = "http://c"

    def __init__(self, code, body=""):
        self.code, self.body, self.landed = code, body, ""

    def page(self, p):
        return self.code, "http://c" + p, self.body


def test_a_403_on_a_door_the_person_was_offered_is_red():
    ok, c, why = d.opened(_Page(403, "<p>may not open saccr</p>"), "/m/sa_ccr_py/capital", "", person_admin=False)
    assert not ok and c == 403 and "was offered" in why, "offered (their own landing, menu entry, card or word) and refused: the offer is wrong"
    ok, _, why = d.opened(_Page(403, "may not open saccr"), "/m/sa_ccr_py/capital", "", person_admin=False, offered=False)
    assert ok and why.startswith("not-for-you"), "a door not offered to them answers the gate: said, green"
    assert not d.opened(_Page(403), "/bi/catalogue", "", person_admin=True)[0]


def test_two_modules_naming_one_playground_measure_is_a_fault():
    rows = [{"module": "sa_cva_py", "kind": "playground", "id": "CVA"}, {"module": "cva_two", "kind": "playground", "id": "cva"},
            {"module": "sa_ccr_py", "kind": "playground", "id": "CCR"}, {"module": "sa_ccr_py", "kind": "playground", "id": "CCR"}]
    assert d.play_clashes(rows) == {"CVA": ["cva_two", "sa_cva_py"]}, "one module naming a measure twice is its own C19 fault, not ambiguity"


def test_the_servers_doors_table_missing_unknown_and_a_measure_clash_are_red():
    class O:
        def api(self, path, body=None, method=None):
            assert path == "/api/v1/modules/doors"
            return 200, {"doors": [
                {"module": "sa_cva_py", "kind": "menu", "id": "Desk", "state": "missing", "reason": "the route desk is not declared", "fix": "declare it"},
                {"module": "sa_cva_py", "kind": "lens", "id": "sa_cva_py", "state": "open", "address": "/lens/sa_cva_py"},
                {"module": "market_data", "kind": "lens", "id": "market", "state": "open", "address": "/lens/market"},
                {"module": "a", "kind": "playground", "id": "VAR", "state": "open"}, {"module": "b", "kind": "playground", "id": "VAR", "state": "open"},
                {"module": "sa_ccr_py", "kind": "landing", "id": "route:capital", "state": "unknown", "reason": "the search of saccr did not answer"}]}
    t = d.Table()
    d.server_doors(O(), d.Who("admin", True), t)
    assert [(r["kind"], r["door"]) for r in t.reds()] == [("menu", "Desk"), ("landing", "route:capital"), ("playground", "PLAY VAR")]
    assert t.warnings() == [], "a lens the lens list hides is told once, by hidden_lenses, from the server's own list"


def test_without_the_token_secret_the_real_administrators_home_state_is_never_changed():
    class Real:
        console, server, landed, csrf = "http://c", "http://s", "", ""
        posted = []

        def api(self, path, body=None, method=None):
            return (200, {"modules": [{"id": "m", "landing": "/home/m"}]}) if path == "/api/v1/modules" else \
                (200, {"homes": [{"home": "m"}, {"home": "desk"}]}) if path == "/api/v1/homes" else (200, {})

        def page(self, p):
            home = p.rsplit("/", 1)[-1] if p.startswith("/home/") else "m"
            return 200, "http://c" + p, f'<div data-role-home="{home}"></div>'

        def post(self, path, body=None, form=None):
            self.posted.append(path)
            return 200, "http://c" + path, "{}"

        def call(self, url, data=None, headers=None, method=None, timeout=120):
            self.posted.append(url)
            return 200, url, "{}"
    o, t = Real(), d.Table()
    d.check_person(o, d.Who("admin", True, mutate=False), t, ["risk"], {})
    assert o.posted == [], o.posted
    assert any(r["state"].startswith("skipped: no token secret") for r in t.rows)


def test_without_the_token_secret_the_lists_the_server_refuses_are_red_and_said():
    class NoSecret:
        console, server, landed, csrf = "http://c", "http://s", "", ""

        def api(self, path, body=None, method=None):
            return 401, {"detail": "no token"}

        def page(self, p):
            return 200, "http://c" + p, '<div data-role-home="administrator"></div>'

        def post(self, path, body=None, form=None):
            raise AssertionError("nothing is changed")

        def call(self, url, data=None, headers=None, method=None, timeout=120):
            raise AssertionError("nothing is changed")
    o, t = NoSecret(), d.Table()
    d.check_person(o, d.Who("admin", True, mutate=False), t, [], {})
    d.server_doors(o, d.Who("admin", True, mutate=False), t)
    reds = [r for r in t.reds() if r["kind"] == "list"]
    assert [r["door"] for r in reds] == ["modules", "Homes", "doors table"], reds
    assert all("token secret is missing" in r["why"] and r["http"] == 401 for r in reds)
    assert d.render(t).splitlines()[-1].startswith("FAIL doors"), "nothing checked is never a pass"


def test_every_word_a_homes_measures_list_names_is_a_word_its_module_or_the_kernel_has():
    """The Economist's list names the external_data module's FCST, MACRO and LABR (not the retired WEO, FRED, ECO); every Home's list, each word
    a mnemonic of a pack of its module (or a module it builds on) or one of the kernel's page words."""
    import re
    import yaml
    root = d.HERE.parent
    kernel = set(re.findall(r'"([A-Z]+)"', re.search(r"RESERVED_WORDS = Set\.of\(([^;]+)\);", (root / "kernel/drishti-module-runtime/src/main/java/com/ash/"
                 "drishtiplatform/framework/module/runtime/KernelFacts.java").read_text(encoding="utf-8")).group(1)))
    words: dict[str, set] = {}
    for f in (root / "modules").glob("*/packs/*/pack.yaml"):
        words.setdefault(f.parts[-4], set()).update((yaml.safe_load(f.read_text(encoding="utf-8")) or {}).get("mnemonics") or {})
    everyone = set().union(*words.values())
    economist = yaml.safe_load((root / "config/homes/external_data/economist.measures.yaml").read_text(encoding="utf-8"))
    listed = [m["mnemonic"] for m in economist["mnemonics"]]
    assert listed[:3] == ["FCST", "MACRO", "LABR"] and not {"WEO", "FRED", "ECO"} & set(listed)
    assert {"FCST", "MACRO", "LABR", "ECON"} <= words["external_data"], "the Economist's first three are the external_data module's own words"
    for f in (root / "config/homes").glob("*/*.measures.yaml"):
        for m in (yaml.safe_load(f.read_text(encoding="utf-8")) or {}).get("mnemonics") or []:
            assert m["mnemonic"] in everyone | kernel, f"{f.relative_to(root)} names {m['mnemonic']}: no pack of a module and no kernel page word has it"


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

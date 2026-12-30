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


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

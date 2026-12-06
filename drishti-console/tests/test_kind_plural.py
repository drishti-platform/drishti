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
"""The count line of the search page and of the form's results names the kind in the plural by one rule ("6 of 6 economies match")."""
import jinja2
import pytest

from conftest import CONSOLE
from core import kind_plural


@pytest.mark.parametrize("kind,one,many", [
    ("economy", "economy", "economies"), ("country-group", "country group", "country groups"), ("trade", "trade", "trades"),
    ("index", "index", "indexes"), ("party", "party", "parties"), ("day", "day", "days"), ("match", "match", "matches"),
    ("news", "news", "newses"), ("fx-spot", "fx spot", "fx spots"), ("", "", "")])
def test_the_kind_has_one_plural_rule(kind, one, many):
    assert kind_plural.kind_plural(kind) == many
    assert kind_plural.kind_count_name(kind, 1) == one
    assert kind_plural.kind_count_name(kind, 6) == many


def test_the_filter_reads_in_a_template():
    env = jinja2.Environment()
    kind_plural.install(env)
    t = env.from_string("{{ n }} of {{ n }} {{ kind | kind_for(n) }} match")
    assert t.render(n=6, kind="economy") == "6 of 6 economies match"
    assert t.render(n=1, kind="economy") == "1 of 1 economy match"


@pytest.mark.static
def test_the_two_count_lines_use_the_filter_and_no_page_adds_a_bare_s():
    for page in ("terminal/search.html", "terminal/form.html"):
        text = (CONSOLE / "web" / "templates" / page).read_text(encoding="utf-8")
        assert "kind_for(data.scanned)" in text, page
        assert "{{ '' if data.scanned == 1 else 's' }}" not in text and "}}s{% else %}" not in text, page


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

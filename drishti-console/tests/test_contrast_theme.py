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

"""The console under the theme `contrast` (High contrast). The theme and its colours are Drishti Elements' (the theme menu already offers it);
drishti_contrast.css only points the console's and Bootstrap's own variables at those colours and takes the gradient washes off. So: the sheet
is served and linked after the gradients, every rule of it applies to that theme alone, it names no colour of its own, and what it paints
reads at 7:1."""
import re
from pathlib import Path

import pytest

from core.themes import IDS
from test_contrast import _ratio, _rules, _theme, TOKENS

SHEET = Path(__file__).resolve().parent.parent / "web" / "static" / "css" / "drishti_contrast.css"
SCOPE = ':root[data-theme="contrast"]'


def test_the_theme_is_offered(client):
    assert "contrast" in IDS
    assert 'data-theme-choice="contrast"' in client.get("/?home=none").text


def test_the_sheet_is_served_and_linked_after_the_gradients(client):
    html = client.get("/?home=none").text
    assert html.index("drishti_gradients.css") < html.index("drishti_contrast.css")
    assert client.get("/static/css/drishti_contrast.css").status_code == 200


@pytest.mark.static
def test_every_rule_applies_to_the_contrast_theme_alone():
    rules = _rules(SHEET.read_text(encoding="utf-8"))
    assert rules
    assert [sel for sel, _ in rules if not sel.startswith(SCOPE)] == []


@pytest.mark.static
def test_colours_come_only_from_tokens_the_theme_has():
    css = re.sub(r"/\*.*?\*/", "", SHEET.read_text(encoding="utf-8"), flags=re.S)
    assert not re.search(r"#[0-9a-fA-F]{3,8}\b|\b(rgb|rgba|hsl|hsla)\(", css)
    used = set(re.findall(r"var\((--d-[a-z0-9-]+)", css))
    assert used and not {u for u in used if not re.search(re.escape(u) + r"\s*:", TOKENS)}, "a token the sheet names is defined nowhere"


@pytest.mark.static
def test_what_the_sheet_paints_reads_at_seven_to_one():
    t = _theme("contrast")
    pairs = [("on-fill", "fill"), ("on-fill", "fill-strong"), ("on-color", "bad"), ("bad", "bg"), ("bad", "surface"),
             ("ink", "bg-2"), ("ink", "surface-2"), ("faint", "surface-2"), ("link", "bg")]
    low = [(a, b, round(_ratio(t[a], t[b]), 2)) for a, b in pairs if _ratio(t[a], t[b]) < 7]
    assert not low, low


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

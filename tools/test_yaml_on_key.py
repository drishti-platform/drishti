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

"""A page's key ``on:`` is the boolean true to SnakeYAML (YAML 1.1). GenUI code reads page maps that may come from it, so a file that
looks the key up by its name must read the boolean too; a file whose maps come from JSON (string keys) is named below."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
GENUI = ROOT / "capabilities" / "drishti-cap-genui" / "src" / "main" / "java"
LOOKS_UP = re.compile(r'(get|containsKey|equals)\("on"\)|"on"\.equals\(')
FROM_JSON = {"CodePanels.java": "the compile's stored declaration, read from JSON"}


def test_every_genui_reader_of_a_page_s_on_also_reads_the_boolean_the_yaml_reader_makes_of_it():
    looking = {f.name: text for f in GENUI.rglob("*.java") if LOOKS_UP.search(text := f.read_text(encoding="utf-8"))}
    assert set(FROM_JSON) < set(looking), sorted(looking)
    assert [n for n, text in looking.items() if "Boolean.TRUE" not in text and n not in FROM_JSON] == []


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

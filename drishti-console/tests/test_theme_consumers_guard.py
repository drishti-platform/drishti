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
"""Every shipped consumer of the theme list carries exactly the themes of ``drishti-themes.json`` (Drishti Elements' generated list, read from
the pinned tree): the console's swatches and renderer sheet, the per-theme sheets of the pinned tree, the server's jar resource, and, when the
sibling repositories are checked out beside this one, the GenUI sample's vendored copy and an application repository named by DRISHTI_APP_HOME (which keeps no copy of the list). A consumer
that was re-vendored from another Elements version, or that grew a list of its own, fails here with the ids that differ."""
import json
import os
import re
from pathlib import Path

import pytest

from core import elements_pin, themes

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it

REPO = Path(__file__).resolve().parents[2]
IDS = set(themes.IDS)


def _sheet_ids(folder: Path) -> set[str]:
    return {m.group(1) for p in folder.glob("drishti-theme-*.css") if (m := re.fullmatch(r"drishti-theme-(.+)\.css", p.name))}


def test_the_pinned_tree_ships_one_sheet_per_theme():
    assert _sheet_ids(elements_pin.ROOT / "themes") == IDS


def test_the_console_look_and_the_renderer_name_every_theme():
    css = (REPO / "drishti-console" / "web" / "static" / "css" / "drishti_theme.css").read_text(encoding="utf-8")
    render = (REPO / "drishti-console" / "web" / "static" / "render" / elements_pin.VERSION / "drishti-render.css").read_text(encoding="utf-8")
    assert {t for t in IDS if f".swatch-{t} " not in css} == set()
    assert {t for t in IDS if f'data-theme="{t}"' not in render and f"[data-theme={t}]" not in render} == set()


def test_the_server_reads_the_same_file():
    pom = (REPO / "kernel" / "drishti-server" / "pom.xml").read_text(encoding="utf-8")
    assert "vendor/drishti-elements/${drishti.elements.version}/themes" in pom and "<include>drishti-themes.json</include>" in pom


def _sibling(name: str) -> Path:
    path = REPO.parent / name
    if not path.is_dir():
        pytest.skip(f"{name} is not checked out beside this repository")
    return path


def test_the_genui_sample_carries_the_same_list():
    vendored = sorted((_sibling("drishti-genui-sample") / "vendor" / "drishti-elements").glob("*/themes/drishti-themes.json"))
    assert len(vendored) == 1, vendored
    raw = json.loads(vendored[0].read_text(encoding="utf-8"))
    assert [t["id"] for t in raw["themes"]] == list(themes.IDS), "the GenUI sample vendors another Elements list: re-vendor it"
    assert _sheet_ids(vendored[0].parent) == IDS


def test_an_application_keeps_no_copy_of_the_list():
    home = os.environ.get("DRISHTI_APP_HOME")
    if not home or not Path(home).is_dir():
        pytest.skip("NEED DRISHTI_APP_HOME: an application checkout is not named")
    assert not list(Path(home).rglob("drishti-themes.json")), "an application reads the list from the framework's pinned Elements"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

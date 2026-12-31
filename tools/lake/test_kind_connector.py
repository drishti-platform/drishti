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

"""A kind loads into the table of the connector that serves it (jurisdiction: civic/jurisdiction), not the pack's first Delta connector (macro-store)."""
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path[:0] = [str(ROOT / "tools"), str(ROOT / "tools" / "lake")]
import build  # noqa: E402

from resolved import pack_dir  # noqa: E402  (where a pack is: the Java resolver's answer)
import pytest

pytestmark = pytest.mark.needs_jar

PACK = pack_dir("world-economy")


def test_each_kind_goes_to_its_own_connectors_domain():
    assert build.pack_defaults(PACK, "economy")["lake_domain"] == "macro"
    for kind in ("jurisdiction", "party"):
        assert build.pack_defaults(PACK, kind)["lake_domain"] == "civic", kind


def test_the_demo_lake_file_has_the_entries_those_tables_need():
    text = (ROOT / "config" / "lakes" / "demo.yaml").read_text(encoding="utf-8")
    assert "civic.jurisdiction:" in text and "civic.party:" in text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

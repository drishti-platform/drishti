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

"""A browser test's Sutra never takes over the shipped pages of the lane's common server.

Every browser file runs on the lane's one server (wb_live.lane_stack, TEST_HARNESS.md 3.32), so a Sutra a test makes live there (a design
approved, test_ship_browser.py) is the Sutra of every other file's pages of that kind from then on. A test Sutra that matches a whole kind at
a priority of the shipped Sutras (10 and up) once won every trade page after it: the deep-trade and provenance pages showed its one empty
panel instead of the ENDUR swap's legs, depending only on the order the files ran in. The rule, read from the source (never by running it):
an inline Sutra of a browser test that names its kind at priority 10 or more has a ``where`` that keeps it to its own samples."""
from __future__ import annotations

import re
from pathlib import Path

HERE = Path(__file__).resolve().parent
#: the lowest priority a shipped Sutra matches at (the packs' record pages): a test Sutra at or above it can win their pages
SHIPPED = 10
#: a Sutra's match block written as YAML in a test's string (a triple-quoted text or "\n"-joined lines)
MATCH = re.compile(r"match:\s*\{\s*kind:\s*[\w-]+[^}\n]*\}")
PRIORITY = re.compile(r"priority:\s*(\d+)")


def wide_matches(text: str) -> list[str]:
    """The match blocks of ``text`` that name a kind at a shipped priority or above with no ``where``."""
    out = []
    for m in MATCH.finditer(text):
        block = m.group(0)
        p = PRIORITY.search(block)
        if p and int(p.group(1)) >= SHIPPED and "where:" not in block:
            out.append(block)
    return out


def test_the_rule_finds_a_whole_kind_match_and_passes_a_scoped_one():
    assert wide_matches('match: { kind: trade, priority: 100 }\n') == ["match: { kind: trade, priority: 100 }"]
    assert wide_matches('"version: 1\\nmatch: { kind: trade, priority: 10 }\\ntitle"') == ["match: { kind: trade, priority: 10 }"]
    assert not wide_matches('match: { kind: trade, where: "nonblank($.tradeId)", priority: 100 }\n')
    assert not wide_matches("match: { kind: trade }\n") and not wide_matches("match: { kind: trade, priority: 1 }\n")


def test_no_browser_test_sutra_takes_over_a_kind_of_the_common_server():
    found = {p.name: wide_matches(p.read_text(encoding="utf-8")) for p in sorted(HERE.glob("test_*_browser.py"))}
    found = {k: v for k, v in found.items() if v}
    assert not found, ("a browser test's Sutra matches a whole kind at a shipped priority on the lane's common server: give it a where that "
                       f"keeps it to its own samples (e.g. where: \"nonblank($.tradeId)\"): {found}")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

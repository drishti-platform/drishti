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


"""The ratchets and the pure parts of the shadow-render harness (i9d lane D1); a quick file check (no server, no browser)."""
from __future__ import annotations

import json
import os

import pytest

import page_capture as CAP
import page_compare as C
import page_families as F
import page_shadow as S

pytestmark = pytest.mark.static


def test_every_family_has_a_status():
    assert set(S.STATUS) == set(F.FAMILIES)
    assert set(S.STATUS.values()) <= {S.SHADOWED, S.PENDING, S.OUT}
    assert [f for f, s in S.STATUS.items() if s == S.OUT] == ["mail"]


def test_every_shadowed_family_has_a_shadow_function():
    assert {f for f, s in S.STATUS.items() if s == S.SHADOWED} == set(S.SHADOWS)


def test_gap_files_name_shadowed_families_and_hold_sorted_lists():
    for f in C.GAPS.glob("*/*.json"):
        assert S.STATUS.get(f.parent.name) == S.SHADOWED, f"{f}: a gap list of a family with no shadow"
        gaps = json.loads(f.read_text(encoding="utf-8"))
        assert gaps == sorted(set(gaps)) and gaps, f"{f}: a list is sorted, without repeats, and never empty (an empty set is no file)"


def test_accepted_gaps_are_listed_and_carry_a_date_and_a_reason():
    for a in C.accepted():
        assert {"family", "page", "gap", "date", "reason"} <= set(a) and a["reason"].strip() and a["date"].strip(), a
        assert a["gap"] in C.known(a["family"], a["page"]), f"accepted but not a listed gap (remove it): {a}"


@pytest.mark.skipif(not os.environ.get("DRISHTI_TEST_DRILL_GATE"), reason="the drill's gate sets DRISHTI_TEST_DRILL_GATE=1")
def test_the_drill_is_refused_while_a_gap_is_open():
    assert not C.open_gaps(), "gaps not accepted by the owner:\n" + "\n".join(C.open_gaps())


def test_captures_are_one_per_template_and_name_a_classified_template():
    for name in CAP.captured():
        assert f"web/{name}" in F.OF or f"banking/{name}" in F.OF, f"a capture of a template with no family: {name}"


def _page(**kw):
    base = {"title": "", "texts": [], "links": [], "controls": [], "actions": [], "states": [], "a11y": {"landmarks": [], "headings": []}}
    return {**base, **kw}


def test_diff_is_empty_when_the_shadow_shows_everything():
    j = _page(title="Trade IRS-1", texts=["Trade IRS-1", "Notional", "5 ▸", "?"], links=[["/v/trade/IRS-1", "", ""]],
              actions=[["Share", False, ""]], a11y={"landmarks": [["main", ""]], "headings": [[1, "Trade IRS-1"]]})
    s = _page(title="Trade IRS-1", texts=["Trade IRS-1 notional 5"], links=[["/v/trade/IRS-1", "", ""]], actions=[["Share", False, ""]],
              a11y={"landmarks": [["main", ""]], "headings": [[1, "Trade IRS-1"]]})
    assert C.diff(j, s) == []


def test_diff_names_each_part_that_is_missing():
    j = _page(title="Trade", texts=["Trade", "Only here"], links=[["/v/a", "_blank", "noopener"]], controls=[["input:text", "Name", True, False, False, ""]],
              actions=[["Delete", True, "Sure?"]], states=[["alert", "Not allowed"]], a11y={"landmarks": [["navigation", "Crumb"]], "headings": [[2, "Part"]]})
    s = _page(title="Trade", texts=["Trade"])
    gaps = C.diff(j, s)
    for part in ("texts:", "links:", "controls:", "actions:", "states:", "a11y-landmark:", "a11y-heading:"):
        assert any(g.startswith(part) for g in gaps), (part, gaps)
    assert gaps == sorted(gaps)


def test_a_state_in_the_text_but_not_in_a_status_region_is_a_role_gap():
    j = _page(states=[["alert", "Not allowed"]])
    s = _page(texts=["Not allowed"])
    assert C.diff(j, s) == ["states-role:alert | Not allowed"]


def test_safe_drops_the_request_and_callables_and_depth():
    v = CAP.safe({"request": 1, "a": {"b": [1, 2, {"c": lambda: 1}]}, "s": {3, 1}})
    assert v == {"a": {"b": [1, 2, {}]}, "s": [1, 3]}

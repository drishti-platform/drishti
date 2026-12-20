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
        assert F.family_of_capture(name), f"a capture of a template with no family: {name}"


def test_the_committed_captures_stay_small_and_hold_one_or_two_pages_of_a_family():
    """The committed set is a few representative pages (the full recording stays local): under 3 MB, and each page of a shadowed family has its shadow."""
    import page_capture_pack as P
    files = list(CAP.FIXTURES.glob("*.json.gz"))
    assert sum(f.stat().st_size for f in files) < P.BUDGET_BYTES, "the committed captures exceed their budget: keep one or two pages a family"
    assert not list(CAP.FIXTURES.glob("*.json")), "committed captures are gzipped (*.json.gz)"
    have = CAP.captured()
    per_family: dict[str, int] = {}
    for name in have:
        fam = F.family_of_capture(name)
        per_family[fam] = per_family.get(fam, 0) + 1
    assert all(n <= 3 for n in per_family.values()), per_family     # two representatives, and a chrome page that may belong to the family too
    assert set(have) == {t for ts in P.COMMITTED.values() for t in ts if t in have} | set(P.SHELL_PAGES) & set(have), "the committed set is the packer's set"
    shadows = S.page_shadows()
    for fam, names in P.COMMITTED.items():
        for name in names:
            if name in have:
                assert name in shadows.get(fam, {}), f"{name}: a committed capture of the {fam} family with no shadow"
    for name in P.SHELL_PAGES:
        assert name not in have or name in shadows.get("shell", {}), f"{name}: a committed capture of the chrome with no shell shadow"


def test_every_shadow_names_a_template_of_its_family_and_every_gap_file_a_committed_page():
    for fam, pages in S.page_shadows().items():
        for name in pages:
            assert F.family_of_capture(name) == fam or fam == "shell", f"{name} is shadowed under {fam}"
    have = {C._file(fam, name).name for fam, name in S.family_pages()}
    for f in C.GAPS.glob("*/*.json"):
        if f.parent.name != "entity-view":
            assert f.name in have, f"{f}: a gap file of a page with no committed capture (or no shadow)"


def test_every_shadow_builds_a_viewmodel_from_its_capture():
    """Pure Python (no browser): each committed capture's shadow is a ViewModel of the contract's shape."""
    import shadow_sutra
    if not shadow_sutra.available():   # the section shadows compile their Sutras through the Rachana checkout's runtime (DRISHTI_TEST_RACHANA_HOME, else the sibling drishti-rachana)
        pytest.skip(f"no Rachana runtime bundle at {shadow_sutra.home()}: set DRISHTI_TEST_RACHANA_HOME to a built drishti-rachana checkout")
    caps = CAP.captured()
    for fam, name in S.family_pages():
        vm = S.SHADOWS[fam](caps[name])
        assert {"ref", "title", "strip", "panels", "contract"} <= set(vm), (fam, name)
        assert all({"id", "kind", "data"} <= set(p) for p in vm["panels"]), (fam, name)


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


def test_the_hook_records_a_page_of_any_environment_with_the_page_it_drew(tmp_path):
    """The hook wraps the class every environment is made from, so a page drawn by an environment of its own (a module part's) is recorded with its HTML."""
    from starlette.requests import Request
    from starlette.templating import Jinja2Templates
    (tmp_path / "t").mkdir()
    (tmp_path / "t" / "hello.html").write_text("<h1>Hello {{ who }}</h1>", encoding="utf-8")
    original = Jinja2Templates.TemplateResponse
    try:
        rec = CAP.Recorder(tmp_path / "out")
        rec.install()
        other = Jinja2Templates(directory=str(tmp_path / "t"))           # an environment the console's app does not own
        other.TemplateResponse(Request({"type": "http", "method": "GET", "path": "/", "headers": [], "query_string": b""}), "hello.html", {"who": "world", "secret_fn": lambda: 1})
        got = json.loads((tmp_path / "out" / "hello.html.json").read_text(encoding="utf-8"))
        assert got["template"] == "hello.html" and got["context"]["who"] == "world" and "secret_fn" not in got["context"]
        assert "<h1>Hello world</h1>" in got["html"]
    finally:
        Jinja2Templates.TemplateResponse = original


def test_the_zoom_percent_joined_states_and_drill_links_are_normalised_but_real_differences_stay():
    a11y = {"landmarks": [], "headings": []}
    j = _page(texts=["6 · 5 · 67%"], states=[["status", "6 nodes · 5 edges drawnlayout layered in 3 msframe 1 ms"]], links=[["?dr.drill=0", "", ""]], a11y=a11y)
    s = _page(texts=["6 · 5 · 72%", "6 nodes · 5 edges drawn", "layout layered in 9 ms", "frame 2 ms"],
              states=[["status", "6 nodes · 5 edges drawnlayout layered in 9 msframe 2 ms"]], a11y=a11y)
    assert C.diff(j, s) == []
    other = _page(texts=["7 · 5 · 72%", "6 nodes · 4 edges drawn", "layout layered in 9 ms", "frame 2 ms"], a11y=a11y)
    gaps = C.diff(j, other)
    assert any(g.startswith("texts:6 · 5") for g in gaps) and any(g.startswith("states:") for g in gaps), gaps
    assert any(g.startswith("links:/x") for g in C.diff(_page(links=[["/x", "", ""]], a11y=a11y), s))



TICKS = ["−1.17m", "−1.03m", "−895k", "−760k", "−625k", "−490k", "−354k"]


def _chart(ticks, marks=7, values="[[0,1],[1,4],[2,9]]", more=()):
    """A page of one bar chart: its axis labels, the marks it drew, its values, and other texts it shows (a value label)."""
    return _page(texts=[*ticks, *more], charts=[{"axes": [list(ticks)], "series": [["series.bar", marks, values]]}])


def test_axis_labels_thinned_at_one_step_are_no_gap_and_anything_else_of_the_chart_is():
    wide = _chart(TICKS)
    assert C.diff(wide, _chart(TICKS[::3])) == [] and C.diff(wide, _chart(TICKS[::2])) == []
    left_out = sorted(f"texts:{t}" for t in TICKS if t not in TICKS[::3])
    assert C.diff(wide, _chart(TICKS[::3], marks=6)) == left_out                                             # a lost bar
    assert C.diff(wide, _chart(TICKS[::3], values="[[0,1],[1,5],[2,9]]")) == left_out                        # a changed value
    assert C.diff(wide, _page(texts=TICKS[::3])) == left_out                                                 # no chart at all
    assert C.diff(_chart(TICKS, more=["+1,250"]), _chart(TICKS[::3])) == ["texts:+1,250"]                    # a lost value label
    assert C.diff(_chart(TICKS, more=["−1.03m"]), _chart(TICKS[::3])) == ["texts:−1.03m"]                    # a lost value label that reads like a tick
    one_missing = [t for t in TICKS[::2] if t != TICKS[2]]
    assert f"texts:{TICKS[2]}" in C.diff(wide, _chart(one_missing))                                          # a tick missing in between
    assert f"texts:{TICKS[6]}" in C.diff(wide, _chart(TICKS[::2][:-1]))                                      # ... at the end
    assert f"texts:{TICKS[0]}" in C.diff(wide, _chart(TICKS[1::2]))                                          # ... at the start


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

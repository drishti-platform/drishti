# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL.
"""tools/drillkit/known_checks.py: the gate accepts a failed tools file of quick checks only for listed tests with the accepted figures."""
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import known_checks as kc  # noqa: E402

pytestmark = pytest.mark.static

F = "tools/test_domain_boundary.py"
A = f"{F}::test_g20_tier1_shipped_is_zero_apart_from_the_named_allow_list"
B = f"{F}::test_the_tree_holds_no_more_identity_or_measure_words_than_the_ceilings"
KNOWN = f"""# s13
{A} | old red, accepted 2026-12-28
{B} | old red, accepted 2026-12-28
must {F} | NEW: G20.tier1.shipped is 14,
must {F} | NEW: G20.tier2.other is 2446,
"""
OUT = f"""E   NEW: G20.tier1.shipped is 14, its ceiling is 0
E   NEW: G20.tier2.other is 2446, its ceiling is 2437
FAILED {A} - AssertionError: x
FAILED {B} - AssertionError: y
2 failed, 10 passed in 65.29s
"""


def test_listed_failures_with_the_accepted_figures_are_known():
    ok, lines = kc.judge(OUT, F, KNOWN)
    assert ok and len(lines) == 2 and all(line.startswith("drill: KNOWN") for line in lines)


def test_a_failure_not_listed_is_not_known():
    ok, lines = kc.judge(OUT + f"FAILED {F}::test_other - x\n", F, KNOWN)
    assert not ok and "drill: NOT KNOWN: " + f"{F}::test_other" in lines


def test_a_figure_that_grew_is_a_new_red():
    ok, lines = kc.judge(OUT.replace("shipped is 14,", "shipped is 15,"), F, KNOWN)
    assert not ok and any("figure moved" in line for line in lines)


def test_no_failed_test_named_is_not_known():
    assert not kc.judge("Timeout\n", F, KNOWN)[0]
    assert not kc.judge("ERROR collecting tools/x.py\n", "tools/x.py", KNOWN)[0]


def test_an_erroring_test_must_be_listed_too():
    assert not kc.judge(OUT + f"ERROR {F}::test_setup - boom\n", F, KNOWN)[0]


def test_another_file_s_listed_ids_do_not_cover_it():
    ok, _ = kc.judge("FAILED tools/test_x.py::test_y - z\n", "tools/test_x.py", KNOWN)
    assert not ok


def test_the_command_line(tmp_path):
    (tmp_path / "out.txt").write_text(OUT, encoding="utf-8")
    (tmp_path / "known.txt").write_text(KNOWN, encoding="utf-8")
    run = ["known_checks.py", str(tmp_path / "out.txt"), F]
    assert kc.main([*run, str(tmp_path / "known.txt")]) == 0
    assert kc.main([*run, str(tmp_path / "missing.txt")]) == 1


def test_the_gate_asks_it_and_names_the_variable():
    text = (Path(__file__).resolve().parents[1] / "drill.sh").read_text(encoding="utf-8")
    assert "DRILL_KNOWN_CHECKS" in text and "known_checks.py" in text and "-rfEs" in text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

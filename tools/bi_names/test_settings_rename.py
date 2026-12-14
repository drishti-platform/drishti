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
"""Tests of `drishti.py settings rename` (settings_rename.py)."""
import io
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import settings_rename as sr  # noqa: E402


def test_a_settings_file_is_printed_renamed_and_notes_what_needs_a_hand(tmp_path, capsys):
    f = tmp_path / "base.ini"
    f.write_text("drishti.bi.dir=/x\ndrishti.bi.query.store-dir=/y\nDRISHTI_BI_NODE=n\ndrishti.bi.ai.model=m\nbi:\n  dir: z\ndrishti.bi.enabled=false\n", encoding="utf-8")
    out = io.StringIO()
    assert sr.run(str(f), out=out) == 1
    assert out.getvalue() == ("drishti.items.dir=/x\ndrishti.analytics.query.store-dir=/y\nDRISHTI_ANALYTICS_NODE=n\ndrishti.rupaka.ai.model=m\nbi:\n  dir: z\ndrishti.bi.enabled=false\n")
    err = capsys.readouterr().err
    assert "line 5: a nested `bi:` block" in err and "line 7: drishti.bi.enabled is retired" in err
    assert f.read_text(encoding="utf-8").startswith("drishti.bi.dir=/x")           # a dry run changes nothing


def test_write_keeps_the_old_file_and_a_second_run_changes_nothing(tmp_path):
    f = tmp_path / "base.ini"
    f.write_text("drishti.bi.dir=/x\n", encoding="utf-8")
    assert sr.run(str(f), write=True) == 0
    assert f.read_text(encoding="utf-8") == "drishti.items.dir=/x\n" and (tmp_path / "base.ini.before-rename").read_text(encoding="utf-8") == "drishti.bi.dir=/x\n"
    assert sr.run(str(f), write=True) == 0 and f.read_text(encoding="utf-8") == "drishti.items.dir=/x\n"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

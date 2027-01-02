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

"""tools/repo_checks.py on a stand-in repository and release kit: what runs, what does not apply, and what stops the push."""
import repo_checks

OK = "import sys\nsys.exit(0)\n"
NO = "import sys\nprint('a test file has no tag')\nsys.exit(1)\n"


def _tree(tmp_path, tags=OK, kit=True):
    repo = tmp_path / "repo"
    (repo / "tools").mkdir(parents=True)
    (repo / "tools" / "test_tags.py").write_text(tags)
    if kit:
        home = tmp_path / "drishti-platform"
        for rel in ("drill/gate0.py", "tools/hygiene.py"):
            (home / rel).parent.mkdir(parents=True, exist_ok=True)
            (home / rel).write_text(OK)
    return repo


def _run(repo, monkeypatch, *more):
    monkeypatch.delenv("DRISHTI_PLATFORM_HOME", raising=False)
    monkeypatch.setattr(repo_checks, "ROOT", repo)
    return repo_checks.main(["--repo", str(repo), "--base", "HEAD", *more])


def test_a_green_tree_passes_and_checks_it_lacks_do_not_apply(tmp_path, monkeypatch, capsys):
    assert _run(_tree(tmp_path), monkeypatch) == 0
    out = capsys.readouterr().out
    assert "OK   format: does not apply" in out and "repo-checks: passed" in out


def test_one_red_check_stops_the_push_and_says_why(tmp_path, monkeypatch, capsys):
    assert _run(_tree(tmp_path, tags=NO), monkeypatch) == 1
    out = capsys.readouterr().out
    assert "a test file has no tag" in out and "repo-checks: STOP: tags" in out


def test_without_the_release_kit_nothing_passes(tmp_path, monkeypatch, capsys):
    assert _run(_tree(tmp_path, kit=False), monkeypatch) == 1
    assert "repo-checks: STOP: kit, hygiene" in capsys.readouterr().out


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

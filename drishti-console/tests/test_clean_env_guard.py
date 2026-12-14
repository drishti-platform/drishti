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
"""E6 guard: the one environment scrub (tools/testenv.py). The caller's DRISHTI_* never reach the servers and consoles the tests start, and no
test file hand-copies ``dict(os.environ ...)`` for a child (it passes the caller's whole environment on)."""
import os
import re
from pathlib import Path

import testenv

TESTS = Path(__file__).resolve().parent
COPY = re.compile(r"(?<!patch\.)dict\(os\.environ|os\.environ\.copy\(\)|\{\*\*os\.environ")


def test_scrub_removes_product_settings_and_keeps_harness_variables():
    env = {"DRISHTI_DATA_DIR": "/x", "DRISHTI_PORT": "18480", "DRISHTI_PACKS": "trading", "DRISHTI_VAR_ROUTE": "engine", "DRISHTI_TOKEN": "t",
           "DRISHTI_PYTHON": "/py", "DRISHTI_LAKE_CACHE": "/c", "DRISHTI_RUPAKA_REPORT_SERVER_PORT": "1", "DRISHTI_SHOTS": "1", "DRISHTI_DRILL_TMP": "/t",
           "HOME": "/h", "PATH": "/bin"}
    gone = testenv.scrub(env)
    assert sorted(gone) == ["DRISHTI_DATA_DIR", "DRISHTI_PACKS", "DRISHTI_PORT", "DRISHTI_TOKEN", "DRISHTI_VAR_ROUTE"]
    assert set(env) == {"DRISHTI_PYTHON", "DRISHTI_LAKE_CACHE", "DRISHTI_RUPAKA_REPORT_SERVER_PORT", "DRISHTI_SHOTS", "DRISHTI_DRILL_TMP", "HOME", "PATH"}


def test_this_run_was_scrubbed_and_clean_env_adds_only_its_own():
    assert os.environ.get(testenv.SCRUBBED) == "1"
    env = testenv.clean_env(DRISHTI_PORT="1234")
    assert env["DRISHTI_PORT"] == "1234"
    assert "DRISHTI_TOKEN" not in env and "DRISHTI_PACKS" not in env
    assert env["DRISHTI_DATA_DIR"] == os.environ["DRISHTI_DATA_DIR"]       # the harness's own folder, not the caller's


def test_no_test_file_copies_the_whole_environment_by_hand():
    bad = []
    for f in sorted(TESTS.glob("*.py")):
        if f.name == Path(__file__).name:
            continue
        for n, line in enumerate(f.read_text(errors="ignore").splitlines(), 1):
            if COPY.search(line) and "env-copy-ok" not in line:
                bad.append(f"{f.name}:{n}")
    assert not bad, f"use testenv.clean_env(...) for a child's environment: {bad}"


def test_install_env_keeps_only_the_drills_interpreter_and_caches(monkeypatch, tmp_path):
    monkeypatch.setenv("DRISHTI_PACKS", "x")
    monkeypatch.setenv("DRISHTI_PYTHON", "/py")
    env = testenv.install_env(tmp_path / "home", DRISHTI_PORT="1")
    assert "DRISHTI_PACKS" not in env and "DRISHTI_DATA_DIR" not in env
    assert env["DRISHTI_PYTHON"] == "/py" and env["DRISHTI_PORT"] == "1"
    assert env["HOME"] == str(tmp_path / "home") and (tmp_path / "home").is_dir() and "PYTHONUSERBASE" in env


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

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


"""The live failure hook (live_traces.py) proven in a pytest of its own, never in this suite's run: a subprocess runs a file with a test
that fails on purpose and a test that passes; the live file holds exactly the failed one, written as it failed."""
from __future__ import annotations

import subprocess
import sys
from pathlib import Path

import testenv

HERE = Path(__file__).resolve().parent


def test_a_failed_test_is_written_to_the_live_file_at_once(tmp_path):
    inner = tmp_path / "inner"
    inner.mkdir()
    (inner / "test_inner.py").write_text(
        "import live_traces\n"
        "def test_ok():\n    assert True\n"
        "def test_boom():\n    live_traces.register_server_log(__file__.replace('test_inner.py', 'server.log'))\n    assert 1 == 2, 'deliberate'\n",
        encoding="utf-8")
    (inner / "server.log").write_text("".join(f"line {i}\n" for i in range(500)), encoding="utf-8")
    live = tmp_path / "out" / "live-failures.log"
    # the inner run's own live file and failures folder: never the drill's (DRILL_FAILURES_DIR is the drill's, and an inherited one would take the inner failure into it)
    env = testenv.clean_env(DRILL_LIVE_FAILURES=str(live), DRILL_FAILURES_DIR=str(tmp_path / "out" / "failures"), PYTHONPATH=str(HERE))
    env.pop("PYTEST_XDIST_WORKER", None)
    r = subprocess.run([sys.executable, "-m", "pytest", "-p", "live_traces", "-p", "no:cacheprovider", "-q", "--rootdir", str(inner), str(inner)],
                       cwd=inner, env=env, capture_output=True, text=True, timeout=120)
    assert r.returncode == 1, r.stdout + r.stderr          # the inner run failed, as meant
    text = live.read_text(encoding="utf-8")
    assert text.count("FAILED ") == 1 and "test_inner.py::test_boom main " in text and "deliberate" in text, text
    folder = tmp_path / "out" / "failures"
    tails = list(folder.glob("*/server-1-last200.log"))
    assert len(tails) == 1 and "line 499" in tails[0].read_text() and "line 299" not in tails[0].read_text()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

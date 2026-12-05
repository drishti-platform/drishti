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

"""The memory ceiling per test file (drill_memory.py): the list's rules, and a file above its ceiling fails at its last teardown."""
from __future__ import annotations

import json
import os
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))
import drill_memory as dm  # noqa: E402

CAP_GB = 4.0


def test_every_ceiling_has_its_reason_its_file_and_is_at_most_the_cap():
    for f, (gb, reason) in dm.ceilings().items():
        assert (ROOT / f).is_file(), f"{f}: no such test file (remove its line)"
        assert reason, f"{f}: a ceiling without its reason"
        assert gb <= CAP_GB, f"{f}: {gb} GB is above the cap of {CAP_GB} GB"
        assert gb != dm.DEFAULT_GB, f"{f}: the default needs no line"


def test_the_drill_lanes_load_the_plugin():
    text = (ROOT / "tools" / "drill.sh").read_text(encoding="utf-8")
    assert text.count("-p drill_memory") >= 3, "the tools lanes and the console lanes run with -p drill_memory"


def test_a_file_above_its_ceiling_fails_and_is_recorded(tmp_path):
    (tmp_path / "test_big.py").write_text("def test_holds():\n    global B\n    B = bytearray(300 * 1024 * 1024)\n    B[::4096] = b'x' * len(B[::4096])\n\n"
                                          "def test_after():\n    pass\n", encoding="utf-8")
    (tmp_path / "test_small.py").write_text("def test_tiny():\n    pass\n", encoding="utf-8")       # after the big one: not charged its leftovers
    out = tmp_path / "mem.jsonl"
    env = {**os.environ, "PYTHONPATH": str(HERE), "DRILL_MEMORY_OUT": str(out)}
    env.pop("PYTEST_ADDOPTS", None)
    code = f"import drill_memory as d; d.DEFAULT_GB = 0.25; import pytest, sys; sys.exit(pytest.main(['-q', '-p', 'no:cacheprovider', '-p', 'drill_memory', '{tmp_path}']))"
    r = subprocess.run([sys.executable, "-c", code], cwd=tmp_path, env=env, capture_output=True, text=True, timeout=120)
    rows = {json.loads(x)["file"]: json.loads(x) for x in out.read_text().splitlines()}
    assert rows["test_big.py"]["peak_gb"] > 0.25, rows
    assert rows["test_small.py"]["peak_gb"] < 0.25 < rows["test_small.py"]["start_gb"], rows
    assert "test_big.py: peak resident memory" in r.stdout and "above its ceiling" in r.stdout, r.stdout
    assert "1 failed" in r.stdout or "1 error" in r.stdout, r.stdout


def test_an_audit_run_records_without_failing(tmp_path):
    (tmp_path / "test_big.py").write_text("def test_holds():\n    b = bytearray(300 * 1024 * 1024)\n    b[::4096] = b'x' * len(b[::4096])\n", encoding="utf-8")
    env = {**os.environ, "PYTHONPATH": str(HERE), "DRILL_MEMORY_ENFORCE": "0"}
    code = f"import drill_memory as d; d.DEFAULT_GB = 0.25; import pytest, sys; sys.exit(pytest.main(['-q', '-p', 'no:cacheprovider', '-p', 'drill_memory', '{tmp_path}']))"
    r = subprocess.run([sys.executable, "-c", code], cwd=tmp_path, env=env, capture_output=True, text=True, timeout=120)
    assert r.returncode == 0, r.stdout


def _gb(v: str) -> float:
    v = v.strip().lower()
    return float(v[:-1]) / (1024 if v.endswith("m") else 1) if v[-1] in "gm" else float(v) / 1024 ** 3


def test_every_jvm_a_python_test_starts_has_a_modest_heap():
    """java_cmd's default heap (a JVM whose arguments name none) is at most 4 GB; the one test-started JVM above it is the drill's common
    server (tools/lane_profile.py HEAP, 8g: the whole browser lane's users on one server, TEST_HARNESS 3.32, to be lowered
    from its measured heap after collection). Neither may grow."""
    sys.path.insert(0, str(ROOT / "tools"))
    import javacmd
    import lane_profile
    assert _gb(javacmd.DEFAULT_HEAP) <= CAP_GB
    default = lane_profile.HEAP if not (os.environ.get("DRILL_TEST_SERVER_HEAP") or os.environ.get("DRISHTI_LANE_HEAP")) else "8g"
    assert _gb(default) <= 8, "the common server's heap only shrinks"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

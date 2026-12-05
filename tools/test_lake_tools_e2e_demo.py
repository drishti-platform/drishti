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

"""The lake tools run for real: lake demo (the parallel loader end to end, a tiny lake: --only core, one loader JVM with one writer:
DRISHTI_LAKE_BUILD_THREADS=1 from tools/conftest.py) and mr_run's sample day, each loaded, read back and deleted (split from
test_lake_tools_e2e.py, whose helpers and fixtures these are, so the drill's workers run the parts side by side)."""
from __future__ import annotations

import subprocess
import sys

from test_lake_tools_e2e import TOOLS, cli, jar, laketables, work  # noqa: F401 - jar and work are fixtures

# ---- lake demo (the parallel loader) -------------------------------------------------------------------------------------------------

def test_lake_demo_builds_the_demo_lake_and_its_dates_delete(work, jar):
    lake = work.dir / "demo-lake"
    cli(work, "lake", "demo", "--lake", lake, "--data-dir", work.dir / "data", "--connectors-dir", work.dir / "connectors", "--engine", "java", "--jar", jar, "--only", "core", "--no-signal",
        "--as-of", "data", "-q", timeout=1800)
    tables = [t for t in lake.glob("*/*") if t.is_dir() and not t.parent.name.startswith("_") and not t.name.startswith("_")]
    assert tables, f"no tables under {lake}"
    t = next(x for x in tables if (laketables.summary(x).get("rows") or 0) > 0)
    dom = t.parent.name
    assert (laketables.summary(t).get("rows") or 0) > 0
    cli(work, "lake", "delete", "--lake", lake, "--table", f"{dom}/{t.name}", "--from", "1990-01-01", "--to", "2999-12-31", "--yes", "--no-signal", "--jar", jar)
    assert (laketables.summary(t).get("rows") or 0) == 0


# ---- mr_run: the sample day, loaded, and its delete plan run -------------------------------------------------------------------------

def test_mr_run_sample_day_loads_and_its_delete_plan_removes_it(work, jar):
    from loaders.mrloader import mr_gen
    day = "2026-11-18"
    src = work.dir / "src"
    mr_gen.generate(src, day)
    mr_gen.generate_pvf(src, day)
    lake = work.dir / "e2elake"                                   # a name that is no lake file is a folder under the working folder
    dayfile = TOOLS / "loaders" / "mrloader" / "days" / "sample.yaml"
    base = [sys.executable, str(TOOLS / "loaders" / "mrloader" / "mr_run.py"), "--date", day, "--from", str(src), "--day", str(dayfile), "--lake", "e2elake"]
    env = {**work.env, "DRISHTI_JAR": jar}
    r = subprocess.run(base + ["--out", str(work.dir / "out"), "--load"], env=env, cwd=str(work.dir), capture_output=True, text=True, timeout=1800)
    assert r.returncode == 0, r.stdout[-2500:] + r.stderr[-2500:]
    tables = [t for t in lake.glob("*/*") if t.is_dir() and not t.parent.name.startswith("_") and not t.name.startswith("_")]
    loaded = {t: (laketables.summary(t).get("rows") or 0) for t in tables}
    assert loaded and all(n > 0 for n in loaded.values()), loaded
    plan = subprocess.run(base + ["--delete-plan"], env=env, cwd=str(work.dir), capture_output=True, text=True, timeout=300)
    assert plan.returncode == 0, plan.stderr
    lines = [x.strip() for x in plan.stdout.splitlines() if "lake delete" in x]
    assert lines
    for line in lines:
        words = line.split()
        i = words.index("delete")
        cmd = [x for x in words[i + 1:] if x != "--dry-run"] + ["--yes", "--no-signal", "--jar", jar]
        if "--lake" in cmd:
            cmd[cmd.index("--lake") + 1] = str(lake)
        else:
            cmd += ["--lake", str(lake)]
        cli(work, "lake", "delete", *cmd, ok=True)
    left = {t: (laketables.summary(t).get("rows") or 0) for t in tables}
    assert all(n == 0 for n in left.values()), left


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

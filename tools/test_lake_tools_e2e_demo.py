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
DRISHTI_LAKE_BUILD_THREADS=1 from tools/conftest.py), loaded, read back and deleted (split from
test_lake_tools_e2e.py, whose helpers and fixtures these are, so the drill's workers run the parts side by side)."""
from __future__ import annotations

from test_lake_tools_e2e import TOOLS, cli, jar, laketables, work  # noqa: F401 - jar and work are fixtures
import pytest

pytestmark = pytest.mark.needs_jar

# ---- lake demo (the parallel loader) -------------------------------------------------------------------------------------------------

@pytest.mark.slow_test(seconds=240, reason="lake demo: the parallel Java loader builds the core demo lake, then a date is deleted (measured 79 s on a loaded machine)")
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


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

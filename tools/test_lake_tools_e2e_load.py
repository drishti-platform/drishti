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

"""The lake tools run for real: data load of the demo data of the installed (stock) modules into every store, read back and deleted (split from test_lake_tools_e2e.py, whose
helpers and fixtures these are, so the drill's workers run the parts side by side; lake demo is test_lake_tools_e2e_demo.py)."""
from __future__ import annotations

import pytest

from test_lake_tools_e2e import cli, jar, laketables, work  # noqa: F401 - jar and work are fixtures

pytestmark = pytest.mark.needs_jar

# ---- data load: the demo data into every store ---------------------------------------------------------------------------------------

@pytest.mark.slow_test(seconds=800, reason="data load of the whole demo data into a store through the Java loader; the Iceberg store is the slow one (measured 203 s alone at load 8 to 16 and 218 s on another loaded run; over 600 s at load 31 in the i9f drill)")
@pytest.mark.parametrize("store", ["delta", "iceberg", "files", "duckdb"])
def test_data_load_puts_the_demo_data_into_the_store(store, work, jar):
    target = work.dir / f"store-{store}"
    a = ["data", "load", "--store", store, "--jar", jar]
    a += [str(target / "demo.duckdb")] if store == "duckdb" else [str(target)]
    cli(work, *a, timeout=1200)
    if store == "duckdb":
        duckdb = pytest.importorskip("duckdb", reason="NEED duckdb: not installed in this Python (the test interpreter is DRISHTI_PYTHON)")
        con = duckdb.connect(str(target / "demo.duckdb"), read_only=True)
        tables = [f"{r[0]}.{r[1]}" for r in con.execute("select table_schema, table_name from information_schema.tables").fetchall()]
        assert tables and sum(con.execute(f"select count(*) from {t}").fetchone()[0] for t in tables) > 0
        con.close()
        return
    found = [p for p in (target.glob("*/*") if store != "files" else target.glob("*/*/*.jsonl"))]
    assert found, f"nothing under {target}"
    if store == "files":
        before = len(found)
        for f in found[:3]:
            f.unlink()
        assert len(list(target.glob("*/*/*.jsonl"))) == before - 3
        return
    tables = [t for t in target.glob("*/*") if t.is_dir() and not t.parent.name.startswith("_") and not t.name.startswith("_")]
    assert tables
    t = tables[0]
    s = laketables.summary(t)
    assert (s.get("rows") or 0) > 0, s
    dom = t.parent.name
    cli(work, "lake", "delete", "--lake", target, "--table", f"{dom}/{t.name}", "--format", store, "--from", "1990-01-01", "--to", "2999-12-31", "--yes",
        "--no-signal", "--jar", jar)
    assert (laketables.summary(t).get("rows") or 0) == 0


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

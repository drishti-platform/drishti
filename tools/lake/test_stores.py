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
"""tools/lake/stores.py (the native store values, the Iceberg root) and build_demo_lakes.py --store: the one way, all=<format>."""
import pathlib
import sys

import pytest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import stores  # noqa: E402
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import build_demo_lakes as BDL  # noqa: E402


def test_where_the_iceberg_tables_go(tmp_path, monkeypatch):
    monkeypatch.delenv("DRISHTI_ICEBERG_ROOT", raising=False)
    assert stores.iceberg_root(tmp_path / "data" / "delta") == tmp_path / "data" / "iceberg"
    assert stores.iceberg_root(tmp_path / "data" / "delta" / "demo") == tmp_path / "data" / "iceberg"     # every lake's own folder
    monkeypatch.setenv("DRISHTI_ICEBERG_ROOT", str(tmp_path / "ice"))
    assert stores.iceberg_root(tmp_path / "data" / "delta") == (tmp_path / "ice").resolve()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_native_store_values_system_then_domain_then_all():
    named = stores.parse_native(["all=iceberg", "endur=delta", "risk=delta"])
    assert stores.native_format(named, "trading", "trade_endur") == "delta"
    assert stores.native_format(named, "trading", "trade_calypso") == "iceberg"
    assert stores.native_format(named, "risk", "var_vectors") == "delta"
    assert stores.native_format(named, "core", "counterparty") == "iceberg"
    assert stores.native_format({}, "core", "counterparty") == "delta"
    with pytest.raises(ValueError, match="--store endur=parquet"):
        stores.parse_native(["endur=parquet"])


def _demo_all(tmp_path, capsys, *argv):
    lake = tmp_path / "data" / "delta" / "demo"
    code = BDL.main([*argv, "--dry-run", "--lake", str(lake), "--connectors-dir", str(tmp_path / "connectors")])
    return code, capsys.readouterr().out


def test_demo_all_states_the_lake_format_once(tmp_path, capsys, monkeypatch):
    """--store all=iceberg goes to lake demo as the one format (the build writes every table and connector file in it); no copy step, no
    per-system switch: the closing line names the store and its folder."""
    monkeypatch.delenv("LAKE_FORMAT", raising=False)
    code, out = _demo_all(tmp_path, capsys, "--store", "all=iceberg")
    assert code == 0 and "--store all=iceberg" in out and "stores.py" not in out
    assert "Store: iceberg" in out and str(tmp_path / "data" / "iceberg" / "trading") in out
    code, out = _demo_all(tmp_path, capsys)
    command = next(x for x in out.splitlines() if x.startswith("  $ "))
    assert "--store" not in command and "Store: delta" in out
    monkeypatch.setenv("LAKE_FORMAT", "iceberg")                      # no --store: the lake's own format variable decides
    out = _demo_all(tmp_path, capsys)[1]
    assert "Store: iceberg" in out and "--store all=iceberg" in out


def test_demo_all_loads_your_files_in_the_lake_format(tmp_path, capsys, monkeypatch):
    """Your files go straight into the lake's format by lake build (--format iceberg into the Iceberg root); a Delta lake takes none."""
    monkeypatch.delenv("LAKE_FORMAT", raising=False)
    monkeypatch.setattr(BDL, "system_pack", lambda system: tmp_path / "pack" / system)       # where a source module's pack is: not what is tested
    src = tmp_path / "src"
    src.mkdir()
    (src / "trade_calypso.2026-10-16.jsonl").write_text("{}\n", encoding="utf-8")
    base = ("--source-dir", str(src), "--system", "calypso", "--files-only")
    out = _demo_all(tmp_path, capsys, *base, "--store", "all=iceberg")[1]
    assert "--format iceberg" in out and "--lake-root " + str(tmp_path / "data" / "iceberg") in out and "into " + str(tmp_path / "data" / "iceberg" / "trading" / "trade_calypso") in out
    out = _demo_all(tmp_path, capsys, *base)[1]
    assert "--format iceberg" not in out and "--lake-root " + str(tmp_path / "data" / "delta" / "demo") in out


def test_demo_all_hands_the_settings_files_down_to_every_child_command(tmp_path, capsys, monkeypatch):
    """``drishti.py --settings X lake demo-all``: lake demo and every lake build read X (never the default ~/drishti-envs/dev.ini)."""
    import javacmd
    monkeypatch.delenv("LAKE_FORMAT", raising=False)
    monkeypatch.setattr(BDL, "system_pack", lambda system: tmp_path / "pack" / system)
    ini = tmp_path / "envs" / "stack.ini"
    was = javacmd.settings()
    javacmd.set_settings(str(ini), {"drishti.data.dir": str(tmp_path / "data")})
    try:
        src = tmp_path / "src"
        src.mkdir()
        (src / "trade_calypso.2026-10-16.jsonl").write_text("{}\n", encoding="utf-8")
        out = _demo_all(tmp_path, capsys, "--source-dir", str(src), "--system", "calypso")[1]
        children = [x for x in out.splitlines() if x.startswith("  $ ")]
        assert len(children) == 2 and all(f"--settings {ini}" in c for c in children), children
        assert " lake demo " in children[0] and " lake build " in children[1]
        javacmd.set_settings(None)
        out = _demo_all(tmp_path, capsys)[1]
        assert "--settings" not in next(x for x in out.splitlines() if x.startswith("  $ "))
    finally:
        javacmd.set_settings(was[0] or None, was[1])


def test_as_of_today_is_the_fixed_business_today_when_one_is_set(monkeypatch):
    """``lake demo --as-of today`` (and demo-all's default) ends on DRISHTI_BUSINESS_TODAY, else the settings' drishti.business-date.today,
    as the server reads them; neither set: the clock's."""
    import datetime
    import demo
    assert demo.fixed_today({"DRISHTI_BUSINESS_TODAY": "2026-12-24"}, {}) == datetime.date(2026, 12, 24)
    assert demo.fixed_today({}, {"drishti.business-date.today": "2026-11-06"}) == datetime.date(2026, 11, 6)
    assert demo.fixed_today({"DRISHTI_BUSINESS_TODAY": "2026-12-24"}, {"drishti.business-date.today": "2026-11-06"}) == datetime.date(2026, 12, 24)
    assert demo.fixed_today({"DRISHTI_BUSINESS_TODAY": " "}, {}) is None
    with pytest.raises(SystemExit, match="yyyy-MM-dd"):
        demo.fixed_today({"DRISHTI_BUSINESS_TODAY": "24 Dec"}, {})

    class M:
        dates = ["2026-09-28", "2026-09-29", "2026-09-30"]
    b = demo.DemoLake.__new__(demo.DemoLake)
    b.manifest = M()
    monkeypatch.setenv("DRISHTI_BUSINESS_TODAY", "2026-12-26")         # a Saturday: the lake ends on the Thursday before (Friday 12-25 is a holiday)
    assert b.target_dates("today") == ["2026-12-22", "2026-12-23", "2026-12-24"]
    assert b.target_dates("2026-12-23")[-1] == "2026-12-23"


@pytest.mark.parametrize("bad", ["calypso=iceberg", "risk=iceberg", "endur=delta", "all=parquet", "calypso", "=delta"])
def test_demo_all_refuses_every_store_but_all(tmp_path, capsys, bad):
    """The per-system and per-domain forms of the older way are gone: the format is the lake's, stated once."""
    with pytest.raises(SystemExit) as e:
        _demo_all(tmp_path, capsys, "--store", bad)
    assert e.value.code == 2
    err = capsys.readouterr().err
    assert "--store" in err and ("all=<delta|iceberg>" in err or "give <system|domain|all>=<format>" in err)


# --- a column null on every row is still a column (the native path; replaces the copy's null-column test) ---

def _null_column_docs():
    return [{"SPV_ID": f"SPV-{i}", "TRADE_ID": f"P{i}", "POSITION_ID": None, "BASE_PV": 1000.0 + i, "BUSINESS_DATE": "2026-09-30"} for i in range(5)]


@pytest.mark.needs_jar
@pytest.mark.parametrize("fmt", ["delta", "iceberg"])
def test_a_column_null_on_every_row_is_still_a_column_in_both_formats(tmp_path, fmt, monkeypatch):
    """The scenario PVs' POSITION_ID is null on every trade-grain row: lake build (the one writer of demo tables) still makes it a column of the
    table, in Delta and in Iceberg, so the layout check finds every column the pack declares (risk-store reported 'scenario-pv (30 of 32 columns)')."""
    import json
    import build
    monkeypatch.setenv("DRISHTI_ITEMS_STORE", str(tmp_path / "bi-store"))
    if fmt == "iceberg":
        try:
            stores.loader_command(tmp_path, main="com.ash.drishtiplatform.framework.lakehost.DrishtiLakeCli")
        except SystemExit:
            pytest.skip("needs Java and the server's exec jar (or LAKE_CLASSPATH)")
    else:
        pytest.importorskip("deltalake")
    src = tmp_path / "scenario-pv.2026-09-30.jsonl"
    src.write_text("\n".join(json.dumps(d) for d in _null_column_docs()) + "\n", encoding="utf-8")
    lake = tmp_path / "lake"
    a = build.build_parser().parse_args(["--from", str(src), "--lake", str(lake), "--domain", "risk", "--kind", "scenario-pv", "--key", "SPV_ID",
                                         "--promote", "TRADE_ID,POSITION_ID,BASE_PV", "--format", fmt, "-q", "--no-stamp"])
    code, summary = build.run(a, say=lambda *x, **k: None)
    assert code == 0, summary
    table = lake / "risk" / "scenario-pv"
    if fmt == "delta":
        from deltalake import DeltaTable
        t = DeltaTable(str(table)).to_pyarrow_table()
    else:
        import pyarrow.parquet as pq
        t = pq.ParquetDataset(sorted(str(f) for f in (table / "data").rglob("*.parquet")), partitioning=None).read()
    assert {"TRADE_ID", "POSITION_ID", "BASE_PV"} <= set(t.schema.names)
    rows = t.to_pylist()
    assert len(rows) == 5 and all(r["POSITION_ID"] is None for r in rows) and sorted(r["BASE_PV"] for r in rows)[0] == 1000.0

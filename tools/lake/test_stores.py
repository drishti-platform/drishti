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
"""tools/lake/stores.py: --store values, the store each connector file reads, and the switch of trade-<system>.yaml."""
import pathlib
import sys

import pytest
import yaml

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import stores  # noqa: E402
R = stores.R                                                         # the Java resolver's answer (tools/resolved.py)


def test_store_values_all_first_then_each_system():
    assert stores.parse(None) == {}
    assert stores.parse(["calypso=iceberg"]) == {"calypso": "iceberg"}
    assert stores.parse(["all=iceberg", "endur=delta"]) == {"endur": "delta", "calypso": "iceberg", "murex": "iceberg"}
    assert stores.parse(["endur=delta", "ALL=Iceberg"]) == {"endur": "delta", "calypso": "iceberg", "murex": "iceberg"}
    for bad in ("calypso", "calypso=parquet", "summit=iceberg", "=delta"):
        with pytest.raises(ValueError, match="--store"):
            stores.parse([bad])


def test_where_the_iceberg_tables_go(tmp_path, monkeypatch):
    monkeypatch.delenv("DRISHTI_ICEBERG_ROOT", raising=False)
    assert stores.iceberg_root(tmp_path / "data" / "delta") == tmp_path / "data" / "iceberg"
    assert stores.iceberg_root(tmp_path / "data" / "delta" / "demo") == tmp_path / "data" / "iceberg"     # every lake's own folder
    monkeypatch.setenv("DRISHTI_ICEBERG_ROOT", str(tmp_path / "ice"))
    assert stores.iceberg_root(tmp_path / "data" / "delta") == (tmp_path / "ice").resolve()


def test_a_copy_into_iceberg_leaves_a_build_record(tmp_path):
    """A table copied into Iceberg (--store risk=iceberg) is Drishti's to maintain, as one lake build --format iceberg wrote: its build
    record under the Iceberg root carries the Delta table's pack and kind (Admin -> Lakes does not show it read only)."""
    import ownership
    delta, ice = tmp_path / "delta", tmp_path / "iceberg"
    (delta / "risk" / "pnl-vector").mkdir(parents=True)
    ownership.record(delta, {"table": str(delta / "risk" / "pnl-vector"), "pack": "market-risk", "kind": "pnl-vector",
                             "finishedAt": "2026-10-28T06:00:00Z", "run": "r1"})
    (ice / "risk" / "pnl-vector").mkdir(parents=True)
    stores.record_build(delta / "risk" / "pnl-vector", ice, "pnl-vector", "risk", 12)
    got = ownership.owner(ice, "risk/pnl-vector")
    assert got and got["pack"] == "market-risk" and got["kind"] == "pnl-vector" and got["run"].startswith("stores-copy-")
    (ice / "trading" / "trade_calypso").mkdir(parents=True)
    stores.record_build(delta / "trading" / "trade_calypso", ice, "trade_calypso", "trading", 3)   # no Delta record: the table's name
    assert ownership.owner(ice, "trading/trade_calypso")["kind"] == "trade_calypso"


def test_a_column_null_on_every_row_is_still_copied(tmp_path):
    """The scenario PVs' POSITION_ID and TRADE_IDS are null on every trade-grain row: the copy still sends them (null), so the Iceberg
    table has every column the pack declares, as the Delta table does (risk-store reported 'scenario-pv (30 of 32 columns)')."""
    import datetime as dt
    import json as js
    import pyarrow as pa
    from deltalake import write_deltalake
    t = tmp_path / "risk" / "scenario-pv"
    write_deltalake(str(t), pa.table({"id": ["SPV-1"], "doc": ["{}"], "business_date": [dt.date(2026, 9, 30)], "TRADE_ID": ["P1"],
                                      "POSITION_ID": pa.array([None], pa.string()), "BASE_PV": [1000.0]}))
    lines = [js.loads(x) for x in stores.rows(t, "scenario-pv", [], "risk")]
    assert lines[0]["columns"] == {"TRADE_ID": "P1", "POSITION_ID": None, "BASE_PV": 1000.0}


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

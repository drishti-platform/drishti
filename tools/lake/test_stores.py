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


def test_switching_a_system_writes_a_partial_override_and_back_to_delta_removes_it(tmp_path, monkeypatch):
    monkeypatch.delenv("DRISHTI_ICEBERG_ROOT", raising=False)
    monkeypatch.delenv("DRISHTI_DELTA_ROOT", raising=False)
    folder, data = tmp_path / "connectors", tmp_path / "data"
    lake, ice = data / "delta" / "demo", data / "iceberg"
    assert stores.current(folder) == {"endur": "delta", "calypso": "delta", "murex": "delta"}     # no files: the packs' Delta templates
    assert "reads delta already" in stores.switch(folder, "calypso", "delta", lake, ice, data, dry=False)
    assert not folder.exists()                                                                     # nothing written for an unchanged store
    assert "would read iceberg" in stores.switch(folder, "calypso", "iceberg", lake, ice, data, dry=True) and not folder.exists()

    assert "now reads iceberg, was delta" in stores.switch(folder, "calypso", "iceberg", lake, ice, data, dry=False)
    doc = yaml.safe_load((folder / "trade-calypso.yaml").read_text(encoding="utf-8"))
    # a partial override (KERNEL_AND_MODULES.md 18.5): only the keys that differ from the source module's template, which it names
    assert doc == {"template": "pack calypso", "plugin": "iceberg", "settings": {"lake": stores.ICEBERG_LAKE}}
    s = R.repository(connectors=folder).connectors.find("trade-calypso").settings     # as the Java resolver merges them
    # the lake form (docs/guides/DATA_LAKE_GUIDE.md): the connector names the lake demo-iceberg; its file, beside the connector folder, holds
    # the table (the pack's entry, the partition field kept as a promoted column) and the root
    assert s["lake"] == stores.ICEBERG_LAKE and s["lake-tables"] == "trading.trade_calypso"
    assert s["union"] == "true" and s["source-name"] == "trade-calypso" and "root" not in s
    lf = yaml.safe_load((tmp_path / "lakes" / "demo-iceberg.yaml").read_text(encoding="utf-8"))
    assert lf["format"] == "iceberg" and lf["root"] == stores.ICEBERG_DEFAULT  # the default data folder: the portable form the server resolves
    entry = lf["tables"]["trading.trade_calypso"]
    assert entry["kind"] == "trade" and "partition-by" not in entry and "PRODUCT_TYPE" in entry["promote"] and "TRADE_ID" in entry["promote"]
    assert stores.current(folder)["calypso"] == "iceberg" and stores.current(folder)["endur"] == "delta"

    assert "now reads delta, was iceberg" in stores.switch(folder, "calypso", "delta", lake, ice, data, dry=False)
    assert not (folder / "trade-calypso.yaml").exists()                 # the template says it all: no file
    assert stores.current(folder)["calypso"] == "delta" and not (data / "connectors" / "history").exists()


def test_a_lake_elsewhere_is_named_in_full(tmp_path, monkeypatch):
    monkeypatch.delenv("DRISHTI_ICEBERG_ROOT", raising=False)
    body, _ = stores.connector_text("murex", "iceberg", tmp_path / "x" / "delta", tmp_path / "x" / "iceberg", tmp_path / "data")
    assert body["settings"]["root"] == str(tmp_path / "x" / "iceberg") and body["plugin"] == "iceberg"


def test_the_risk_domain_switches_its_connector_file_and_back(tmp_path, monkeypatch):
    monkeypatch.delenv("DRISHTI_ICEBERG_ROOT", raising=False)
    monkeypatch.delenv("DRISHTI_DELTA_ROOT", raising=False)
    assert stores.split_domains(["calypso=iceberg", "risk=iceberg"]) == (["calypso=iceberg"], {"risk": "iceberg"})
    with pytest.raises(ValueError, match="risk=delta or risk=iceberg"):
        stores.split_domains(["risk=parquet"])
    folder, data = tmp_path / "connectors", tmp_path / "data"
    lake, ice = data / "delta" / "demo", data / "iceberg"
    assert stores.current_domain(folder, "risk") == "delta"
    assert "now reads iceberg, was delta" in stores.switch_domain(folder, "risk", "iceberg", lake, ice, data, dry=False)
    doc = yaml.safe_load((folder / "risk-store.yaml").read_text(encoding="utf-8"))
    assert doc["plugin"] == "iceberg" and doc["settings"]["lake"] == stores.ICEBERG_LAKE
    assert "kinds" not in doc and "lake-tables" not in doc["settings"] and doc["template"] == "pack market-risk"   # inherited
    lf = yaml.safe_load((tmp_path / "lakes" / "demo-iceberg.yaml").read_text(encoding="utf-8"))
    assert lf["tables"]["risk.pnl-vector"]["vectors"]                  # the vector columns go with the lake entry
    ex = yaml.safe_load((folder / "exposure-store.yaml").read_text(encoding="utf-8"))   # the CCR paths of the domain switch with it
    assert ex["plugin"] == "iceberg" and "kinds" not in ex and lf["tables"] is not None
    assert yaml.safe_load((tmp_path / "lakes" / "demo-iceberg.yaml").read_text(encoding="utf-8"))["tables"]["risk.exposure-path"]["vectors"]
    assert "reads iceberg already" in stores.switch_domain(folder, "risk", "iceberg", lake, ice, data, dry=False)
    assert "now reads delta, was iceberg" in stores.switch_domain(folder, "risk", "delta", lake, ice, data, dry=False)
    assert not (folder / "risk-store.yaml").exists()                     # the pack's own Delta connector serves again
    assert not (folder / "exposure-store.yaml").exists()
    assert not (data / "connectors" / "history").exists()               # no history copies: the overrides are the tool's own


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
_TAGGED = ['module', 'module_trading_systems']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

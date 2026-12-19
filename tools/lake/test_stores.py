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


@pytest.mark.parametrize("bad", ["calypso=iceberg", "risk=iceberg", "endur=delta", "all=parquet", "calypso", "=delta"])
def test_demo_all_refuses_every_store_but_all(tmp_path, capsys, bad):
    """The per-system and per-domain forms of the older way are gone: the format is the lake's, stated once."""
    with pytest.raises(SystemExit) as e:
        _demo_all(tmp_path, capsys, "--store", bad)
    assert e.value.code == 2
    err = capsys.readouterr().err
    assert "--store" in err and ("all=<delta|iceberg>" in err or "give <system|domain|all>=<format>" in err)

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

"""The Python side of the lake files (tools/lake/lakeconfig.py): the one Java reader's JSON for a table, the refusal of a kind the lake
file lacks, lake build refusing a --partition-by that contradicts the lake file, and the shipped demo lake read whole. Skipped where
no Java reader can be found (no exec jar, no compiled drishti-lakeio). Every file is written under a temporary folder."""
from __future__ import annotations

import argparse
import json
import pathlib
import sys

import pytest

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import lakeconfig  # noqa: E402

pytestmark = pytest.mark.needs_jar


def _reader() -> bool:
    try:
        lakeconfig.command()
        return True
    except lakeconfig.LakeConfigError:
        return False


pytestmark = pytest.mark.skipif(not _reader(), reason="no Java lake reader (build Drishti Lake (lake-config) or the server jar)")

LAKE = """lake: main
root: {root}
tables:
  trading.trade_endur:
    kind: trade
    partition-by: [PRODUCT_TYPE]
    promote: [TRADE_ID, PRODUCT_TYPE]
    id: TRADE_ID
"""


def _folder(tmp_path: pathlib.Path) -> pathlib.Path:
    d = tmp_path / "lakes"
    d.mkdir()
    (d / "main.yaml").write_text(LAKE.format(root=tmp_path / "lake"), encoding="utf-8")
    return d


def test_a_table_comes_from_the_one_reader(tmp_path):
    t = lakeconfig.table("main", "trade", folder=_folder(tmp_path))
    assert t["partition-columns"] == ["business_date", "PRODUCT_TYPE"]
    assert t["location"].endswith("/trading/trade_endur")
    assert t["id"] == "TRADE_ID"


def test_a_kind_the_lake_lacks_is_refused(tmp_path):
    with pytest.raises(lakeconfig.LakeConfigError, match="has no table"):
        lakeconfig.table("main", "pnl-vector", folder=_folder(tmp_path))


def test_lake_build_refuses_a_partition_the_lake_file_does_not_say(tmp_path, monkeypatch):
    monkeypatch.setenv("LAKE_LAKES_DIR", str(_folder(tmp_path)))
    import build
    a = build.add_arguments(argparse.ArgumentParser()).parse_args(
        ["--from", str(tmp_path), "--kind", "trade", "--table", "trade_endur", "--domain", "trading", "--as-of", "2026-10-28",
         "--lake", "main", "--partition-by", "DESK"])
    with pytest.raises(build.BuildError, match="PRODUCT_TYPE"):
        build.plan(a)
    ok = build.add_arguments(argparse.ArgumentParser()).parse_args(
        ["--from", str(tmp_path), "--kind", "trade", "--table", "trade_endur", "--domain", "trading", "--as-of", "2026-10-28",
         "--lake", "main", "--lake-root", str(tmp_path / "scratch")])
    p = build.plan(ok)
    assert p["partition_by"] == ["PRODUCT_TYPE"] and ok.lake == str(tmp_path / "scratch")


def test_the_shipped_demo_lake_reads_whole():
    out = lakeconfig.dump(lakeconfig.ROOT / "config" / "lakes")
    demo = next(x for x in out["lakes"] if x["lake"] == "demo")
    trades = [t for t in demo["tables"] if t["kind"] == "trade"]
    assert {t["path"] for t in trades} == {"trading/trade_endur", "trading/trade_calypso", "trading/trade_murex", "trading/trade_wss",
                                           "trading/trade_swapone", "trading/trade_ici"}      # one table a trading system, always
    # Endur by PRODUCT_TYPE, Calypso and Murex by PRODUCT_GROUP (the owner's layout of the demo lake: DATA_LAKE_GUIDE.md)
    assert {t["path"]: t["partition-by"] for t in trades} == {"trading/trade_endur": ["PRODUCT_TYPE"],
                                                           "trading/trade_calypso": ["PRODUCT_GROUP"],
                                                           "trading/trade_murex": ["PRODUCT_GROUP"],
                                                           "trading/trade_wss": [], "trading/trade_swapone": [], "trading/trade_ici": []}


def _files(d: pathlib.Path) -> list[str]:
    return sorted(str(p.relative_to(d)) for p in d.rglob("*") if p.is_file()) if d.is_dir() else []


@pytest.mark.parametrize("kind, partition, home", [("trade", "DESK", "lake"), ("pnl-vector", None, "data/lakes/main")])
def test_a_refused_build_writes_nothing_outside_the_lake_or_the_data_folder(tmp_path, monkeypatch, kind, partition, home):
    """No root litter: ``--lake NAME`` is a lake's name, never a folder of the current directory. A run refused by the lake file (a
    --partition-by that contradicts it: the summary in that lake's folder, as a successful run's; a kind it has no entry for: under
    <data>/lakes/<name>) writes nothing where it was started."""
    monkeypatch.setenv("LAKE_LAKES_DIR", str(_folder(tmp_path)))
    monkeypatch.setenv("DRISHTI_DATA_DIR", str(tmp_path / "data"))
    cwd = tmp_path / "cwd"
    src = tmp_path / "in"
    cwd.mkdir()
    src.mkdir()
    (src / "trade_2026-10-28.jsonl").write_text('{"TRADE_ID": "T-1", "PRODUCT_TYPE": "IRS"}\n', encoding="utf-8")
    monkeypatch.chdir(cwd)
    import build
    args = ["--from", str(src), "--kind", kind, "--as-of", "2026-10-28", "--lake", "main", "--quiet"]
    if partition:
        args += ["--partition-by", partition]
    a = build.add_arguments(argparse.ArgumentParser()).parse_args(args)
    code, summary = build.run(a, say=lambda *_x, **_k: None)
    assert code == build.EXIT_FAILED and summary["status"] == "failed", summary
    assert _files(cwd) == [], _files(cwd)                                 # nothing where it was started
    state = tmp_path / home / build.STATE
    assert (state / "last-run.json").is_file() and (state / "runs.log").is_file()
    assert summary["summaryFile"].startswith(str(state))
    outside = [f for f in _files(tmp_path) if not f.startswith(("lakes/", "in/", home + "/"))]
    assert outside == [], outside


def test_a_refused_build_with_a_lake_root_keeps_its_summary_there(tmp_path, monkeypatch):
    """lake demo's builds (--lake demo --lake-root DIR): refused before the entry is read (here a lake name whose reader fails), the
    summary goes to DIR's _drishti-lake, never ./demo of the current directory."""
    monkeypatch.setenv("LAKE_LAKES_DIR", str(_folder(tmp_path)))
    monkeypatch.setenv("DRISHTI_DATA_DIR", str(tmp_path / "data"))
    cwd = tmp_path / "cwd"
    cwd.mkdir()
    monkeypatch.chdir(cwd)
    import build

    def broken(*_a, **_k):
        raise lakeconfig.LakeConfigError("the lake reader said: no")
    monkeypatch.setattr(lakeconfig, "table", broken)
    a = build.add_arguments(argparse.ArgumentParser()).parse_args(
        ["--from", str(tmp_path / "lakes"), "--kind", "trade", "--as-of", "2026-10-28", "--lake", "main", "--lake-root",
         str(tmp_path / "scratch"), "--quiet"])
    code, summary = build.run(a, say=lambda *_x, **_k: None)
    assert code == build.EXIT_FAILED and "the lake reader said" in summary["error"]
    assert _files(cwd) == []
    assert (tmp_path / "scratch" / build.STATE / "last-run.json").is_file()


def test_lake_check_runs_against_a_tiny_lake(tmp_path, monkeypatch, capsys):
    """``lake check`` runs Lake's LakeCheck (its own entry, not LakesCli): a tiny lake with no table yet is checked with no error (exit 0)."""
    monkeypatch.setenv("DRISHTI_DATA_DIR", str(tmp_path / "data"))
    conns = tmp_path / "connectors"
    conns.mkdir()
    a = argparse.Namespace(dir=str(_folder(tmp_path)), connectors_dir=str(conns), json=False)
    assert lakeconfig.cmd_check(a) == 0
    said = capsys.readouterr().out                    # the tiny lake plus the shipped ones, no table on disk yet: notes only
    assert "main/trading.trade_endur: no table yet" in said or "no table yet" in said
    assert said.rstrip().endswith(", 0 errors")


def test_the_answer_is_the_json_after_log_lines_on_the_same_stream():
    assert json.loads(lakeconfig._answer("14:36:12 [main] INFO io.delta.kernel -- Loading\n{\n  \"errors\": 0\n}\n")) == {"errors": 0}
    assert lakeconfig._answer("") == "{}" and lakeconfig._answer('{"a": 1}') == '{"a": 1}'


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


# ---- module lakes: the lake commands resolve lakes as the server does (site folder, then the modules' files) --------------------------------

def test_a_module_lake_is_found_by_name(tmp_path, monkeypatch):
    site = tmp_path / "site"
    site.mkdir()
    mod = tmp_path / "modules" / "m" / "lakes"
    mod.mkdir(parents=True)
    (mod / "modlake.yaml").write_text(LAKE.format(root=tmp_path / "ml").replace("lake: main", "lake: modlake"), encoding="utf-8")
    monkeypatch.setenv("LAKE_LAKES_DIR", str(site))
    monkeypatch.setattr(lakeconfig, "module_lake_files", lambda: [str(mod / "modlake.yaml")])
    assert lakeconfig.is_lake_name("modlake") and not lakeconfig.is_lake_name("nolake")
    assert not lakeconfig.is_lake_name("modlake", site)             # an explicit folder is that folder alone
    seen = {}
    monkeypatch.setattr(lakeconfig, "command", lambda *a, **k: ["x"])
    monkeypatch.setattr(lakeconfig.subprocess, "run", lambda argv, **k: seen.update(argv=argv) or type("P", (), {"stdout": "{}", "stderr": "", "returncode": 0})())
    lakeconfig.run(["dump"])
    assert seen["argv"][-2:] == ["--files", str(mod / "modlake.yaml")]
    lakeconfig.run(["dump"], site)
    assert "--files" not in seen["argv"]


def test_a_module_lake_is_read_by_the_one_reader(tmp_path, monkeypatch):
    site = _folder(tmp_path)
    (tmp_path / "m").mkdir()
    mod = tmp_path / "m" / "modlake.yaml"
    mod.write_text(LAKE.format(root=tmp_path / "ml").replace("lake: main", "lake: modlake"), encoding="utf-8")
    monkeypatch.setenv("LAKE_LAKES_DIR", str(site))
    monkeypatch.setattr(lakeconfig, "module_lake_files", lambda: [str(mod)])
    assert {x["lake"] for x in lakeconfig.dump()["lakes"]} >= {"main", "modlake"}
    assert lakeconfig.root("modlake") == str(tmp_path / "ml")
    # the server's rule: one name in the site folder and in a module is refused, not shadowed
    (tmp_path / "d").mkdir()
    dup = tmp_path / "d" / "main.yaml"
    dup.write_text(LAKE.format(root=tmp_path / "other"), encoding="utf-8")
    monkeypatch.setattr(lakeconfig, "module_lake_files", lambda: [str(dup)])
    with pytest.raises(lakeconfig.LakeConfigError, match="defined twice"):
        lakeconfig.dump()


def test_a_database_lake_gets_no_folder_and_a_folder_lake_does(tmp_path, monkeypatch):
    """A build of a database lake (postgres, aerospike) is not given ``--lake-root``: the lake file's database block is its root (i12 storage T11)."""
    (tmp_path / "pg.yaml").write_text("lake: pg\nformat: postgres\ndatabase: {url: 'jdbc:postgresql://h:5432/db', schema: s, user: u, password-env: PW}\ntables: {}\n", encoding="utf-8")
    (tmp_path / "dir.yaml").write_text("lake: dir\nformat: delta\nroot: /somewhere\ntables: {}\n", encoding="utf-8")
    monkeypatch.setenv("LAKE_LAKES_DIR", str(tmp_path))
    assert lakeconfig.is_database_lake("pg") and not lakeconfig.is_database_lake("dir") and not lakeconfig.is_database_lake("nothere")
    assert lakeconfig.root_words("pg", tmp_path / "x") == []
    assert lakeconfig.root_words("dir", tmp_path / "x") == ["--lake-root", str(tmp_path / "x")]

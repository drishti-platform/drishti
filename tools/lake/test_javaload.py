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

"""lake build --engine java (javaload.py): the build's options as the parallel loader's configuration, when --engine auto picks the loader,
and secrets kept out of the configuration file. The loads themselves are tested in Drishti Lake (lake-load) (PythonPathEqualityTest runs lake build
both ways and compares the tables)."""
import gzip
import json
import pathlib
import sys
from datetime import date

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import build  # noqa: E402
import javaload  # noqa: E402


def args(**kw):
    a = build.build_parser().parse_args([])
    for k, v in kw.items():
        setattr(a, k, v)
    return a


def test_the_options_become_the_loaders_configuration(tmp_path):
    a = args(src=["/data/pv"], recursive=True, format="iceberg", iceberg_set=["s3.region=eu-west-2", "token=s3cr3t"])
    p = {"key": "POSITION_ID", "date": "BUSINESS_DATE", "domain": "risk", "kind": "scenario-pv", "table": None, "promote": ["DESK", "LEGAL_ENTITY"],
         "partition_by": ["LEGAL_ENTITY"], "vectors": ["SCENARIO_PV"], "flatten": {"NOTIONAL": "LEGS[0].NOTIONAL"}}
    env = {}
    c = javaload.config(a, p, None, "/lake", True, tmp_path, env)
    assert c["source"] == {"files": ["/data/pv"], "recursive": True, "id": "POSITION_ID", "date": "BUSINESS_DATE",
                           "promote": ["LEGAL_ENTITY", "DESK"], "vectors": ["SCENARIO_PV"], "flatten": {"NOTIONAL": "LEGS[0].NOTIONAL"},
                           "partition-by": [], "latest-by": "", "date-from": "auto"}   # Iceberg keeps the partition field as a column, as lake build's Iceberg path does
    assert javaload.config(a, {**p, "latest_by": "COMPUTED_AT"}, None, "/lake", True, tmp_path, {})["source"]["latest-by"] == "COMPUTED_AT"
    assert c["target"]["format"] == "iceberg" and c["target"]["path"] == "/lake/risk/scenario-pv" and c["target"]["kind"] == "scenario-pv"
    assert "lake" not in c["target"]                # a folder goes as the table's path, never as target.lake (a lake's name)
    assert c["target"]["iceberg"]["s3.region"] == "eu-west-2"
    assert c["target"]["iceberg"]["token"] == "${DRISHTI_LOADER_SECRET_1}" and env["DRISHTI_LOADER_SECRET_1"] == "s3cr3t"
    assert "s3cr3t" not in json.dumps(c)
    assert c["memory"]["spill-dir"] == str(tmp_path / "spill")

    d = javaload.config(args(src=["x.jsonl"]), {**p, "table": "pv_endur"}, date(2026, 10, 28), "/lake", False, tmp_path, {})
    assert d["source"]["as-of"] == "2026-10-28" and d["source"]["date"] == "BUSINESS_DATE"     # a row's own date: only counted
    assert javaload.config(args(src=["x.jsonl"]), {**p, "date_from": "field"}, None, "/lake", False, tmp_path, {})["source"]["date-from"] == "field"
    assert d["source"]["partition-by"] == ["LEGAL_ENTITY"] and d["target"]["table"] == "pv_endur"
    assert d["target"]["path"] == "/lake/risk/pv_endur"

    named = javaload.config(args(src=["x.jsonl"]), {**p, "table": "pv_endur", "lake_name": "demo"}, None, "/lake", False, tmp_path, {})
    assert named["target"]["lake"] == "demo" and named["target"]["kind"] == "scenario-pv" and named["target"]["table"] == "pv_endur"
    assert "partition-by" not in named["source"] and "promote" not in named["source"]   # the lake file decides


def test_auto_picks_the_loader_by_default(tmp_path, monkeypatch):
    small = tmp_path / "small.jsonl.gz"
    with gzip.open(small, "wt", encoding="utf-8") as fh:
        fh.write('{"id": 1}\n')
    arr = tmp_path / "array.json"
    arr.write_text('[{"id": 1}]', encoding="utf-8")
    monkeypatch.setattr(javaload, "command", lambda jar, java: ("java", ["-cp", "x", javaload.LOADER_MAIN]))
    assert javaload.wanted(args(), [small], None, None)[0]                 # the default, however small
    use, why = javaload.wanted(args(), [small, arr], None, None)
    assert not use and "not JSON Lines" in why
    assert javaload.wanted(args(mode="overwrite-partitions"), [small], None, None)[0]     # the loader writes it too
    use, why = javaload.wanted(args(mode="replace"), [small], None, None)
    assert not use and "replace" in why
    assert javaload.wanted(args(mode="append"), [small], None, None)[0]
    assert javaload.is_jsonl(small) and not javaload.is_jsonl(arr)


def test_missing_jar_names_the_jar_and_the_fallback(tmp_path, monkeypatch):
    small = tmp_path / "small.jsonl"
    small.write_text('{"id": 1}\n', encoding="utf-8")
    monkeypatch.setattr(javaload, "command", lambda jar, java: None)
    import writers
    monkeypatch.setattr(writers, "choose", lambda engine, jar=None, java=None: ("deltalake", "x"))
    use, why = javaload.wanted(args(), [small], None, None)
    assert not use and "looked for" in why and "drishti-server-" in why and "fell back to the deltalake engine" in why
    use, why = javaload.wanted(args(), [small], str(tmp_path / "x.jar"), None)
    assert "x.jar" in why and "no such file" in why


def test_s3_input_needs_the_loader(tmp_path):
    code, s = build.run(args(src=["s3://bucket/pv/"], lake=str(tmp_path / "lake"), domain="risk", kind="pv", date="BUSINESS_DATE", quiet=True),
                        say=lambda *x: None)
    assert code == build.EXIT_FAILED and "--engine java" in s["error"]


def test_key_goes_to_the_loader_for_a_lake_of_config_lakes(tmp_path):
    """lake build --engine java --key into a lake of config/lakes/ (DATA_LAKE_GUIDE.md section 3.4): the key reaches the loader as source.id
    (it was dropped, and a lake entry without id: rejected every row); without one the lake file's id: (or the pack's key) decides."""
    p = {"key": "TRADE_ID", "date": None, "domain": "trading", "kind": "trade", "table": "trade_endur", "promote": [], "partition_by": [],
         "lake_name": "pushlake"}
    c = javaload.config(args(src=["x.jsonl"]), p, None, "/lake", False, tmp_path, {})
    assert c["target"]["lake"] == "pushlake" and c["source"]["id"] == "TRADE_ID"
    none = javaload.config(args(src=["x.jsonl"]), {**p, "key": "id"}, None, "/lake", False, tmp_path, {})
    assert "id" not in none["source"]


def test_one_worker_serves_many_loads_and_a_dead_jvm_is_replaced(tmp_path):
    """The worker protocol: a job is a JSON line, its answer a JSON line; a JVM that dies answers -1 and the next job starts another."""
    import sys
    echo = ["-c", "import sys,json\nfor l in sys.stdin:\n a=json.loads(l)\n print('noise')\n print(json.dumps({'exit': 0 if a[0]!='bad' else 3, 'out': ' '.join(a)}), flush=True)"]
    (tmp_path / "t").mkdir()
    w = javaload.Worker([sys.executable, *echo], dict(__import__("os").environ), tmp_path / "t")
    try:
        assert w.job(["one", "x"]) == (0, "one x")
        assert w.job(["bad"]) == (3, "bad")
        assert w.proc.pid and w.alive()
    finally:
        w.close()
    assert not w.alive()
    assert w.job(["x"])[0] == -1


def test_a_worker_whose_temp_folder_was_removed_is_replaced(tmp_path):
    """A JVM whose temp folder vanished (a test's data folder, a cleaned base) cannot unpack a native library it loads later (zstd-jni): it is not reused."""
    echo = ["-c", "import sys\nfor l in sys.stdin: pass"]
    t = tmp_path / "t"
    t.mkdir()
    w = javaload.Worker([sys.executable, *echo], dict(__import__("os").environ), t)
    try:
        assert w.alive()
        t.rmdir()
        assert not w.alive()
    finally:
        w.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_every_store_but_delta_is_loaded_in_its_own_format_by_the_loader(tmp_path):
    """The loader's target names the store the build's format names (i12 storage T11: files, postgres and aerospike were loaded as Delta)."""
    p = {"key": "ID", "date": "BUSINESS_DATE", "domain": "core", "kind": "desk", "table": None, "promote": ["DESK"], "partition_by": [], "vectors": []}
    for fmt in ("iceberg", "files", "postgres", "aerospike"):
        a = args(src=["/d"], format=fmt)
        assert javaload.config(a, p, None, "/lake", True, tmp_path, {})["target"]["format"] == fmt
        assert "properties" not in javaload.config(a, p, None, "/lake", True, tmp_path, {})["target"]      # Delta's retention properties are Delta's
    assert javaload.config(args(src=["/d"]), p, None, "/lake", False, tmp_path, {})["target"]["format"] == "delta"


def test_the_build_accepts_the_format_of_every_store():
    for fmt in ("delta", "iceberg", "files", "postgres", "aerospike"):
        assert args(format=fmt).format == fmt
        assert build.build_parser().parse_args(["--format", fmt]).format == fmt

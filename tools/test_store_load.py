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

"""drishti.py data load (tools/storeload.py): the demo data into any of the nine stores, in Python on every system. The command lines it
builds are checked with javacmd's version probe stubbed (no Java runs); a run is checked with the steps faked. The demo data of every installed module is ONE input (each business day written once); QA2-21: every loader's heap is DRISHTI_LOADER_HEAP and its
input lives under the data folder and is removed after the load; QA3B-12: a failed load ends with the loader's line and one of ours.
The sample feed lake demo writes beside the lake (tools/lake/samplefeed.py) keeps its own checks here too.

    python3 -m pytest -q tools/test_store_load.py
"""
from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
import javacmd  # noqa: E402
import storeload as SL  # noqa: E402

DATA = Path("/srv/drishti/data")
JAR = "/srv/drishti/lib/drishti-server-9.9.9-exec.jar"


@pytest.fixture(autouse=True)
def no_java_probe(monkeypatch):
    """java_cmd asks the binary's version once; the tests only build command lines."""
    monkeypatch.setattr(javacmd, "java_version", lambda java: 21)


def plan(store, given=(), trades=None, days=None, extra=(), env=None, cwd=Path("/work")):
    return SL.plan(store, list(given), trades, days, list(extra), data=DATA, env=env or {}, cwd=cwd, java="/jdk/bin/java", jar=JAR)


def javas(steps):
    return [s for s in steps if s[0] == "/jdk/bin/java"]


def loader_args(step):
    """What follows ``-jar <jar>``: the loader's own arguments."""
    return step[step.index(JAR) + 1:]


def test_every_loader_is_a_main_class_of_the_server_jar_through_javacmd():
    for store, s in SL.STORES.items():
        if store in ("delta", "iceberg", "postgres", "aerospike"):      # written by Python and Drishti Lake's one loader (test below)
            continue
        _, steps = plan(store, trades=5, env={"DRISHTI_LOADER_HEAP": "3g"})
        for j in javas(steps):
            assert j[1].startswith("-Djava.io.tmpdir="), store                 # javacmd: never the system /tmp
            assert "-Djdk.nio.maxCachedBufferSize=262144" in j
            assert "-Xmx3g" in j and f"-Dloader.main={s.main}" in j and j[j.index("-jar") + 1] == JAR
        assert not any("-Xmx4g" in j for j in javas(steps)), "DRISHTI_LOADER_HEAP wins"


def test_the_heap_defaults_to_4g():
    _, steps = plan("mongodb")
    assert "-Xmx4g" in javas(steps)[0]


def gen_name(step):
    return step[1].rsplit("/", 1)[-1]


def test_every_store_loads_one_demo_tar_of_the_installed_modules_in_one_run():
    for store in SL.STORES:
        if store in ("delta", "iceberg", "postgres", "aerospike"):
            continue
        rows, steps = plan(store, trades=3, days=2)
        assert rows == DATA / "build" / "loader-rows"
        assert [gen_name(steps[0])] == ["demo_rows.py"] and len(steps) == 2 and len(javas(steps)) == 1, store
        assert steps[0][2:] == ["--out", str(rows / "demo.tar"), "--days", "2", "--trades", "3", "--columns"], store
        assert loader_args(javas(steps)[0])[0] == str(rows / "demo.tar")
        _, alone = plan(store)
        assert alone[0][2:] == ["--out", str(rows / "demo.tar"), "--columns"], store      # no --days, no --trades: the generator's own defaults


def test_no_framework_tool_names_an_application():
    text = Path(SL.__file__).read_text(encoding="utf-8")
    assert "make_data" not in text and "bulk_trades" not in text and "banking" not in text


def test_iceberg_is_written_by_the_one_loader_from_the_one_tar():
    rows, steps = plan("iceberg", trades=3, days=1)
    assert [gen_name(s) for s in steps] == ["demo_rows.py", "load_rows.py"]
    load = steps[1]
    assert not javas(steps)                                                   # no loader class of its own: load_rows starts the one loader
    assert load[load.index("--format") + 1] == "iceberg" and load[load.index("--root") + 1] == str(DATA / "iceberg")
    assert [load[i + 1] for i, w in enumerate(load) if w == "--rows"] == [str(rows / "demo.tar")]
    assert "--columns" not in steps[0]
    assert load[load.index("--work") + 1] == str(DATA / "build" / "iceberg-work")
    assert load[load.index("--jar") + 1] == JAR and load[load.index("--java") + 1] == "/jdk/bin/java"


def test_iceberg_options_are_the_loaders_settings():
    _, steps = plan("iceberg", extra=["--catalog", "rest", "--uri=https://glue/iceberg", "--set", "s3.region=eu-west-2"])
    load = steps[1]
    assert [load[i + 1] for i, w in enumerate(load) if w == "--iceberg-set"] == ["catalog=rest", "uri=https://glue/iceberg", "s3.region=eu-west-2"]
    with pytest.raises(SL.LoadError, match="unknown option --keep-days for --store iceberg"):
        plan("iceberg", extra=["--keep-days", "3"])


def test_duckdb_recreates_its_tables():
    _, steps = plan("duckdb", extra=["--keep-days", "4", "--force-drop"])
    args = loader_args(javas(steps)[0])
    assert args[2] == "--recreate" and args[-1] == "--force-drop"


def test_postgres_is_written_by_the_one_loader_into_a_lake_schema():
    rows, steps = plan("postgres", ["postgresql://pg:5433/risk/demo"], trades=3, days=1,
                       extra=["--user", "loader", "--password-env=PG_PASS", "--set", "tls.enabled=true"])
    assert [gen_name(s) for s in steps] == ["demo_rows.py", "load_rows.py"] and not javas(steps)
    load = steps[1]
    assert load[load.index("--format") + 1] == "postgres" and load[load.index("--root") + 1] == "postgresql://pg:5433/risk/demo"
    assert [load[i + 1] for i, w in enumerate(load) if w == "--iceberg-set"] == ["user=loader", "password-env=PG_PASS", "tls.enabled=true"]
    assert load[load.index("--work") + 1] == str(DATA / "build" / "postgres-work")
    with pytest.raises(SL.LoadError, match="unknown option --keep-months for --store postgres"):
        plan("postgres", extra=["--keep-months", "4"])
    with pytest.raises(SL.LoadError, match="takes the lake's root postgresql://"):
        SL.targets("postgres", ["jdbc:postgresql://h/d"], DATA, {}, Path("/"))


def test_aerospike_is_written_by_the_one_loader_into_a_lake_namespace():
    rows, steps = plan("aerospike", ["aerospike://as:3100/risk"], trades=3, days=1,
                       extra=["--user", "loader", "--password-env=AS_PASS", "--set", "tls.enabled=true", "--set", "accept-ap-risk=true"])
    assert [gen_name(s) for s in steps] == ["demo_rows.py", "load_rows.py"] and not javas(steps)
    load = steps[1]
    assert load[load.index("--format") + 1] == "aerospike" and load[load.index("--root") + 1] == "aerospike://as:3100/risk"
    assert [load[i + 1] for i, w in enumerate(load) if w == "--iceberg-set"] == ["user=loader", "password-env=AS_PASS", "tls.enabled=true", "accept-ap-risk=true"]
    assert load[load.index("--work") + 1] == str(DATA / "build" / "aerospike-work")
    with pytest.raises(SL.LoadError, match="unknown option --ttl-days for --store aerospike"):
        plan("aerospike", extra=["--ttl-days", "4"])           # a record never expires: retention is the one way a row leaves
    with pytest.raises(SL.LoadError, match="takes the lake's root aerospike://"):
        SL.targets("aerospike", ["localhost:3000"], DATA, {}, Path("/"))


def test_the_targets_and_their_defaults():
    def targets(store, given=(), env=None):
        _, steps = plan(store, given, env=env)
        if store in ("iceberg", "postgres", "aerospike"):
            return [steps[-1][steps[-1].index("--root") + 1]]
        return loader_args(javas(steps)[0])[1:1 + len(SL.STORES[store].targets)]
    assert targets("files") == [str(DATA / "files")]
    assert targets("iceberg") == [str(DATA / "iceberg")]
    assert targets("duckdb") == [str(DATA / "duckdb" / "drishti.duckdb")]
    assert targets("duckdb", env={"DRISHTI_DUCKDB_PATH": "/db/x.duckdb"}) == ["/db/x.duckdb"]
    assert targets("postgres") == ["postgresql://localhost:5432/drishti/demo"]
    assert targets("postgres", env={"DRISHTI_PG_ROOT": "postgresql://pg:5433/d/s"}) == ["postgresql://pg:5433/d/s"]
    assert targets("mongodb") == ["mongodb://localhost:27017", "drishti"]
    assert targets("mongodb", ["mongodb://m:1"]) == ["mongodb://m:1", "drishti"]
    assert targets("redis") == ["redis://localhost:6379"]
    assert targets("aerospike") == ["aerospike://localhost:3000/test"]
    assert targets("aerospike", env={"DRISHTI_AEROSPIKE_ROOT": "aerospike://as:3100/risk"}) == ["aerospike://as:3100/risk"]
    assert targets("cassandra") == ["localhost:9042", "datacenter1"]


def test_a_typed_relative_path_means_where_the_command_was_typed():
    _, steps = plan("files", ["out/files"], cwd=Path("/home/me"))
    assert loader_args(javas(steps)[0])[1] == "/home/me/out/files"
    _, steps = plan("iceberg", ["s3a://lake/iceberg"])
    assert steps[-1][steps[-1].index("--root") + 1] == "s3a://lake/iceberg"
    _, steps = plan("postgres", ["postgresql://h/d/s"])                       # not a path: never touched
    assert steps[-1][steps[-1].index("--root") + 1] == "postgresql://h/d/s"


def test_delta_needs_no_java():
    rows, steps = plan("delta", trades=7, days=2, env={"DRISHTI_DELTA_ROOT": "/lakes/demo"})
    assert rows is None and not javas(steps)
    assert steps[0][1:] == [str(SL.DEMO_ROWS), "--out", "/lakes/build/lake-rows/demo.tar", "--days", "2", "--trades", "7"]
    assert steps[1][1:] == [str(SL.LOAD_ROWS), "--root", "/lakes/demo", "--rows", "/lakes/build/lake-rows/demo.tar"]
    _, steps = plan("delta")
    assert len(steps) == 2 and steps[1][3] == str(DATA / "delta" / "demo")


def test_options_are_checked_against_the_store():
    assert SL.options("cassandra", ["--create", "--setting", "tls.enabled=true", "--buckets=trade=64"]) == \
        ["--create", "--setting", "tls.enabled=true", "--buckets=trade=64"]
    for store, extra, words in (("aerospike", ["--create"], "unknown option --create for --store aerospike"),
                                ("delta", ["--zone", "UTC"], "it takes the root, --trades and --days only"),
                                ("files", ["--zone"], "--zone needs a value")):
        with pytest.raises(SL.LoadError, match=words):
            SL.options(store, extra)
    with pytest.raises(SL.LoadError, match="at most 2 target"):
        plan("mongodb", ["a", "b", "c"])


def test_the_date_and_retention_guards_reach_every_java_loader():
    for store, s in SL.STORES.items():
        if store not in ("delta", "iceberg", "postgres", "aerospike"):   # iceberg, postgres: Drishti Lake's loader keeps its own date rule
            assert {"--future-days", "--zone"} <= set(s.valued), store
            if store not in ("files", "aerospike"):
                assert "--max-drop-share" in s.valued and "--force-drop" in s.flags, store


class _Ran:
    def __init__(self, fail_on=None):
        self.calls, self.fail_on = [], fail_on

    def __call__(self, cmd, cwd=None, env=None):
        self.calls.append((cmd, env))
        rows = Path(env["DRISHTI_DATA_DIR"]) / "build" / "loader-rows"
        assert rows.is_dir()                                                     # made before the first step
        code = 1 if self.fail_on and self.fail_on in " ".join(cmd) else 0
        if code:
            print("iceberg: the bucket 'warehouse' does not exist at http://localhost:9000", file=sys.stderr)
        return subprocess.CompletedProcess(cmd, code)


@pytest.fixture
def ran(monkeypatch, tmp_path):
    monkeypatch.setenv("DRISHTI_DATA_DIR", str(tmp_path / "data"))
    monkeypatch.setattr(javacmd, "find_java", lambda explicit=None, required=True: "/jdk/bin/java")
    monkeypatch.setattr(javacmd, "server_jar", lambda explicit=None: Path(JAR))
    fake = _Ran()
    monkeypatch.setattr(SL.subprocess, "run", fake)
    return fake, tmp_path / "data"


def test_a_run_uses_one_data_folder_and_removes_its_input(ran):
    fake, data = ran
    assert SL.run("mongodb", [], 3, 1, ["--ttl-days", "30"]) == 0
    assert len(fake.calls) == 2
    assert all(env["DRISHTI_DATA_DIR"] == str(data) for _, env in fake.calls)
    assert not (data / "build" / "loader-rows").exists()
    assert fake.calls[1][0][-2:] == ["--ttl-days", "30"]


def test_a_failed_load_ends_with_the_loaders_line_then_ours(ran, capsys):
    fake, data = ran
    fake.fail_on = "load_rows.py"
    assert SL.run("postgres", [], None, None, []) == 1
    err = capsys.readouterr().err.strip().splitlines()
    assert err == ["iceberg: the bucket 'warehouse' does not exist at http://localhost:9000",
                   "data load postgres: the load did not finish: see the line above"]
    assert not (data / "build" / "loader-rows").exists()


def test_a_usage_error_runs_nothing(ran, capsys):
    fake, _ = ran
    assert SL.run("redis", [], None, None, ["--keyspace", "k"]) == 2
    assert not fake.calls and "unknown option --keyspace for --store redis" in capsys.readouterr().err


def test_no_shell_loaders_remain():
    assert not list((ROOT / "tools").glob("load-*.sh")) and not list((ROOT / "tools").glob("load-*.ps1"))


def test_calc_install_unpacks_only_the_wanted_closure_and_refuses_another_hash(tmp_path, monkeypatch):
    """drishti.py calc install (tools/calcruntime.py): the hash is checked first; the lock file lists only what was unpacked."""
    import io
    import tarfile
    import calcruntime as CR
    lock = {"packages": {"numpy": {"file_name": "numpy.whl", "depends": []}, "pandas": {"file_name": "pandas.whl", "depends": ["numpy"]},
                         "extra": {"file_name": "extra.whl", "depends": []}}}
    tarball = tmp_path / "p.tar.bz2"
    with tarfile.open(tarball, "w:bz2") as tar:
        for name, data in [("pyodide/pyodide-lock.json", json.dumps(lock).encode()), *[(f"pyodide/{n}", b"x") for n in
                           ("numpy.whl", "pandas.whl", "extra.whl", *sorted(CR.CORE))]]:
            info = tarfile.TarInfo(name)
            info.size = len(data)
            tar.addfile(info, io.BytesIO(data))
    dest = tmp_path / "pyodide"
    assert CR.install(dest, tarball, say=lambda *a, **k: None) == 1                       # not the pinned hash: refused
    assert not dest.exists()
    monkeypatch.setattr(CR, "SHA256", CR.sha256(tarball))
    kept = CR.unpack(tarball, tmp_path / "out", ("pandas",))
    assert kept == ["numpy", "pandas"] and not (tmp_path / "out" / "extra.whl").exists()
    assert sorted(json.loads((tmp_path / "out" / "pyodide-lock.json").read_text())["packages"]) == ["numpy", "pandas"]
    said = []
    dest.mkdir()
    (dest / CR.STAMP).write_text(f"version={CR.VERSION}\nsha256={CR.SHA256}\npackages=numpy scipy\n")
    assert not CR.installed(dest), "a folder without Calc's packages (drishti-python's profile) is not Calc's runtime"
    (dest / CR.STAMP).write_text(f"version={CR.VERSION}\nsha256={CR.SHA256}\npackages={' '.join(CR.PACKAGES)}\n")
    assert CR.install(dest, tarball, say=lambda *a, **k: said.append(a[0])) == 0 and "already installed" in said[-1]


class SampleFeed(unittest.TestCase):
    """The file connector's sample feed (tools/lake/samplefeed.py), which lake demo writes beside the lake."""

    def test_the_feed_goes_under_drishti_data_dir(self):
        """QA2-21: the feed went to data/feeds in the repository even with DRISHTI_DATA_DIR set."""
        with tempfile.TemporaryDirectory() as tmp:
            code = ("import sys; sys.path.insert(0, 'tools/lake'); import samplefeed as m; "
                    "print(m.data_dir()); print(m.write_feeds(m.data_dir() / 'feeds'))")
            r = subprocess.run([sys.executable, "-c", code], cwd=ROOT, env={**os.environ, "DRISHTI_DATA_DIR": tmp},
                               capture_output=True, text=True, timeout=120)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertEqual(r.stdout.split("\n")[0], tmp)
            self.assertTrue((Path(tmp) / "feeds" / "fixing.jsonl").is_file())
        text = (ROOT / "tools" / "lake" / "samplefeed.py").read_text()
        self.assertNotIn("ROOT / 'data' / 'feeds'", text)

    def test_the_feed_is_jsonl_and_replaces_the_old_csv(self):
        """2.9.4: the sample feed is fixing.jsonl (one series a line, FIX SOFR-HISTORY); the unchanged CSV of earlier releases goes, and
        a loader's run (rewrite=False) leaves an existing feed alone."""
        sys.path.insert(0, str(ROOT / "tools" / "lake"))
        import samplefeed as m
        with tempfile.TemporaryDirectory() as tmp:
            old = Path(tmp) / "fixing" / "SOFR-HISTORY.csv"
            old.parent.mkdir()
            old.write_text(m.OLD_FEED_CSV, encoding="utf-8")
            f = m.write_feeds(Path(tmp))
            line = json.loads(f.read_text(encoding="utf-8"))
            self.assertEqual((line["id"], len(line["rows"]), line["rows"][0]), ("SOFR-HISTORY", 22, {"date": "2026-09-01", "rate": 3.95, "volume_bn": 1910}))
            self.assertFalse(old.parent.exists())
            f.write_text("{}\n", encoding="utf-8")
            m.write_feeds(Path(tmp), rewrite=False)
            self.assertEqual(f.read_text(encoding="utf-8"), "{}\n")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

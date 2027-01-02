# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository for the full terms.
"""Unit tests of the store-stack harness (i12 storage T5): the lake files of a store, the lake's name and hash covering the store, the compare logic,
the pytest summary, the refused ports. No server, no container, no build."""
from __future__ import annotations

import json
import sys
from pathlib import Path

import pytest
import yaml

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(ROOT / "tools" / "lake"))
sys.path.insert(0, str(ROOT / "tools"))

import lake_cache  # noqa: E402
import storelakes  # noqa: E402
import store_stack  # noqa: E402

DEMO = yaml.safe_load((ROOT / "config" / "lakes" / "demo.yaml").read_text(encoding="utf-8"))


@pytest.mark.parametrize("store", ["iceberg"])
def test_a_folder_store_makes_every_table_and_the_lake_that_store_and_keeps_the_root(store, tmp_path):
    lakes = storelakes.prepare(tmp_path / "lakes", store)
    doc = yaml.safe_load((lakes / "demo.yaml").read_text(encoding="utf-8"))
    assert doc["format"] == store and doc["root"] == DEMO["root"]
    assert {t["format"] for t in doc["tables"].values()} == {store}
    assert all(t["uri"] == DEMO["tables"][n]["uri"] for n, t in doc["tables"].items())
    assert storelakes.stores_of(lakes) == {store: len(DEMO["tables"])}


def test_delta_is_the_lake_files_as_they_are(tmp_path):
    lakes = storelakes.prepare(tmp_path / "lakes", "delta")
    assert (lakes / "demo.yaml").read_bytes() == (ROOT / "config" / "lakes" / "demo.yaml").read_bytes()


def test_the_other_lake_files_are_not_rewritten(tmp_path):
    lakes = storelakes.prepare(tmp_path / "lakes", "iceberg")
    for f in (ROOT / "config" / "lakes").glob("*.yaml"):
        if f.name != "demo.yaml":
            assert (lakes / f.name).read_bytes() == f.read_bytes()


def test_a_postgres_lake_has_a_database_block_no_root_and_no_table_uri_and_never_holds_the_password(tmp_path):
    conn = {"url": "jdbc:postgresql://127.0.0.1:5999/lake", "schema": "stack", "user": "lake"}
    lakes = storelakes.prepare(tmp_path / "lakes", "postgres", conn)
    text = (lakes / "demo.yaml").read_text(encoding="utf-8")
    doc = yaml.safe_load(text)
    assert doc["format"] == "postgres" and "root" not in doc
    assert doc["database"] == {**conn, "password-env": "LAKE_PG_PASSWORD"}
    assert all("uri" not in t and t["format"] == "postgres" for t in doc["tables"].values())
    assert "password:" not in text
    assert text.startswith("# Project Drishti")           # the licence header stays


def test_an_aerospike_lake_names_hosts_and_namespace(tmp_path):
    lakes = storelakes.prepare(tmp_path / "lakes", "aerospike", {"hosts": "127.0.0.1:3999", "namespace": "test"})
    doc = yaml.safe_load((lakes / "demo.yaml").read_text(encoding="utf-8"))
    assert doc["format"] == "aerospike" and doc["database"] == {"hosts": "127.0.0.1:3999", "namespace": "test"}


@pytest.mark.parametrize("store,missing", [("postgres", "url"), ("aerospike", "hosts")])
def test_a_database_lake_without_its_connection_is_refused_in_words(store, missing, tmp_path):
    with pytest.raises(ValueError, match=missing):
        storelakes.prepare(tmp_path / "lakes", store, {})


def test_an_unknown_store_is_refused_naming_the_stores():
    with pytest.raises(ValueError, match="delta, iceberg, postgres, aerospike"):
        storelakes.check("sqlite")


def test_plain_files_is_no_store_of_a_stack():
    """A lake file cannot say ``format: files`` (docs/guides/stores/files.md), so no stack runs on it."""
    with pytest.raises(ValueError, match="is not one a stack runs on"):
        storelakes.check("files")


def test_the_hash_and_name_of_the_lake_cover_the_store(monkeypatch):
    sys.path.insert(0, str(ROOT / "tools"))
    monkeypatch.delenv(lake_cache.STORE_ENV, raising=False)
    delta = lake_cache.shared_name()
    names = {}
    for store in storelakes.STORES:
        monkeypatch.setenv(lake_cache.STORE_ENV, store)
        names[store] = lake_cache.shared_name()
    assert names["delta"] == delta                            # the reference store keeps the name every cached lake has
    assert len(set(names.values())) == len(storelakes.STORES)
    assert all(f"store={s}" in n for s, n in names.items() if s != "delta")
    assert lake_cache._safe(names["iceberg"]) != lake_cache._safe(delta)    # another folder in the cache


def _sums(**days):
    return {t: {d: [rows, digest] for d, (rows, digest) in v.items()} for t, v in days.items()}


def test_equal_checksums_compare_equal_and_the_first_difference_names_table_date_and_both_sides():
    a = _sums(**{"core/desk": {"2026-11-06": (10, "aa" * 32)}, "market/fx": {"2026-11-05": (3, "bb" * 32), "2026-11-06": (3, "cc" * 32)}})
    assert store_stack.compare_checksums(a, json.loads(json.dumps(a))) is None
    b = json.loads(json.dumps(a))
    b["market/fx"]["2026-11-06"] = [3, "dd" * 32]
    words = store_stack.compare_checksums(a, b, "ref | iceberg: ")
    assert words.startswith("ref | iceberg: market/fx 2026-11-06: 3 rows cccccccc") and "dddddddd" in words
    b["market/fx"]["2026-11-06"] = [4, "cc" * 32]
    assert "3 rows" in store_stack.compare_checksums(a, b) and "4 rows" in store_stack.compare_checksums(a, b)     # one row more is a difference


def test_a_missing_table_or_date_is_a_difference_never_ignored():
    a = _sums(**{"core/desk": {"2026-11-06": (10, "aa")}})
    assert "table core/book is only in the second" in store_stack.compare_checksums(a, {**a, "core/book": {"2026-11-06": [1, "x"]}})
    assert "2026-11-05 is only in the first" in store_stack.compare_checksums(_sums(**{"core/desk": {"2026-11-05": (1, "a"), "2026-11-06": (10, "aa")}}), a)
    assert store_stack.compare_checksums({}, {}) is None


def test_totals_count_tables_dates_and_rows():
    assert store_stack.totals(_sums(a={"d1": (2, "x"), "d2": (3, "y")}, b={"d1": (5, "z")})) == {"tables": 2, "table_dates": 3, "rows": 10}


def test_the_pytest_summary_line_is_read():
    out = "....\n=== 3 failed, 40 passed, 2 skipped, 5 deselected in 12.30s ===\n"
    assert store_stack.parse_pytest(out) == {"failed": 3, "passed": 40, "skipped": 2, "deselected": 5}
    assert store_stack.parse_pytest("no summary here") == {}
    assert store_stack.parse_pytest("1 passed in 0.01s\n2 errors in 3.00s\n") == {"error": 2}      # the last summary wins


@pytest.mark.parametrize("port", sorted(store_stack.FORBIDDEN))
def test_the_owners_ports_are_refused(port):
    with pytest.raises(SystemExit, match="owner"):
        store_stack.check_port(port)
    store_stack.check_port(18900)


def test_the_environment_carries_the_store_the_cache_and_a_postgres_connection_but_not_the_owners_scrubbed_variables(monkeypatch, tmp_path):
    monkeypatch.setenv("DRISHTI_PORT__X", "1")
    class Fake(store_stack.Container):
        def __init__(self):                                    # no docker: the connection only
            self.store, self.hostport = "postgres", "127.0.0.1:5999"
    env = store_stack.stack_env("postgres", tmp_path, Fake())
    assert env["APP_TEST_LANE_STORE"] == "postgres" and env["DRISHTI_LAKE_CACHE"] == str(tmp_path / "cache")
    assert json.loads(env["APP_TEST_LANE_STORE_CONNECTION"])["url"] == "jdbc:postgresql://127.0.0.1:5999/lake"
    assert "DRISHTI_PORT__X" not in env


def test_a_folder_store_has_no_container():
    with pytest.raises(ValueError, match="no container"):
        store_stack.Container("iceberg")


def test_the_contract_list_names_test_files_that_exist_and_the_plugin_marks_them():
    sys.path.insert(0, str(ROOT / "drishti-console" / "tests"))
    import harness_plugin
    names = harness_plugin.store_stack_files()
    assert names, "the store-stack contract is empty"
    tests = ROOT / "drishti-console" / "tests"
    assert [n for n in sorted(names) if not (tests / n).is_file()] == []

    class Item:
        def __init__(self, f):
            self.fspath, self.marks = f, []

        def add_marker(self, m):
            self.marks.append(m.name)
    items = [Item(tests / sorted(names)[0]), Item(tests / "conftest.py")]
    harness_plugin.mark_store_stack(items)
    assert items[0].marks == ["store_stack"] and items[1].marks == []


def _args(tmp_path, store="iceberg", compare=None, no_pytest=True):
    import argparse
    return argparse.Namespace(store=store, work=str(tmp_path / "w"), compare=compare, port=18900, heap="1g", modules=None, jar=None,
                              no_pytest=no_pytest, pytest_arg=[], clean=False)


def _stub(monkeypatch, tmp_path, sums, lake_files=None):
    lake = tmp_path / "cache" / "delta"
    (lake.parent / "lakes").mkdir(parents=True)
    storelakes.prepare(lake.parent / "lakes", "iceberg")
    monkeypatch.setattr(store_stack, "build_lake", lambda env, work: lake)
    monkeypatch.setattr(store_stack, "server_checksums", lambda *a, **k: sums)


def test_a_run_whose_server_answers_no_table_fails_in_words_never_passes_vacuously(monkeypatch, tmp_path, capsys):
    _stub(monkeypatch, tmp_path, {})
    assert store_stack.run(_args(tmp_path)) == 1
    assert "answered no table" in capsys.readouterr().out


def test_a_run_equal_to_the_reference_passes_and_one_differing_row_fails(monkeypatch, tmp_path, capsys):
    ref = tmp_path / "ref"
    ref.mkdir()
    sums = _sums(**{"core/desk": {"2026-11-06": (10, "aa")}})
    (ref / "checksums.json").write_text(json.dumps(sums))
    _stub(monkeypatch, tmp_path, sums)
    assert store_stack.run(_args(tmp_path, compare=str(ref))) == 0
    summary = json.loads((tmp_path / "w" / "summary.json").read_text())
    assert summary["compare"] == "equal" and summary["checksums"] == {"tables": 1, "table_dates": 1, "rows": 10} and summary["lake_files"] == {"iceberg": len(DEMO["tables"])}
    _stub(monkeypatch, tmp_path / "again", _sums(**{"core/desk": {"2026-11-06": (11, "aa")}}))
    assert store_stack.run(_args(tmp_path / "again", compare=str(ref))) == 1
    assert "checksums differ, first: reference | iceberg: core/desk 2026-11-06" in capsys.readouterr().out


def test_a_table_without_a_row_on_both_stores_is_equal_and_still_fails(monkeypatch, tmp_path, capsys):
    ref = tmp_path / "ref"
    ref.mkdir()
    sums = _sums(**{"core/desk": {"2026-11-06": (10, "aa")}, "oecd-country": {"current": (0, "bb")}})
    (ref / "checksums.json").write_text(json.dumps(sums))
    _stub(monkeypatch, tmp_path, sums)
    assert store_stack.run(_args(tmp_path, compare=str(ref))) == 1
    assert "1 tables answered without a row: oecd-country" in capsys.readouterr().out
    monkeypatch.setitem(store_stack.EMPTY_TABLES, "oecd-country", "named with its reason")
    assert store_stack.run(_args(tmp_path, compare=str(ref))) == 0


def test_every_server_of_the_lane_reads_the_lake_files_of_the_store(tmp_path, monkeypatch):
    """The lane's common server and a file's own (var_stack.var_server) take the setting from one place; a Delta lake needs none."""
    import lane_profile
    for v in ("LAKE_PG_PASSWORD", "LAKE_AS_PASSWORD"):
        monkeypatch.delenv(v, raising=False)
    lake = tmp_path / "delta"
    assert lane_profile.store_lakes(lake) == {}
    storelakes.prepare(tmp_path / "lakes", "iceberg")
    assert lane_profile.store_lakes(lake) == {"LAKE_LAKES_DIR": str(tmp_path / "lakes")}
    assert lane_profile.env("auth", tmp_path / "work", lake)["LAKE_LAKES_DIR"] == str(tmp_path / "lakes")
    assert "lane_profile.store_lakes(lake)" in (ROOT / "drishti-console" / "tests" / "var_stack.py").read_text(encoding="utf-8")
    assert lane_profile.profile_of(lane_profile.store_lakes(lake)) == "auth"


def test_a_store_whose_lake_files_name_none_of_its_tables_fails(monkeypatch, tmp_path, capsys):
    _stub(monkeypatch, tmp_path, _sums(**{"core/desk": {"2026-11-06": (10, "aa")}}))
    storelakes.prepare(tmp_path / "cache" / "lakes", "delta")                       # the lake files say Delta: nothing ran on Iceberg
    assert store_stack.run(_args(tmp_path)) == 1
    assert "name no iceberg table" in capsys.readouterr().out


def test_the_server_reads_the_lake_files_the_build_prepared_for_the_store(tmp_path, monkeypatch):
    """Without LAKE_LAKES_DIR the server reads config/lakes (Delta) and answers no row of any other store."""
    import os
    import stack_parity
    seen = {}

    class Server:
        def __init__(self, work, name, *a):
            seen["dir"] = os.environ.get("LAKE_LAKES_DIR")

        def stop(self):
            pass

    monkeypatch.setattr(stack_parity, "Server", Server)
    monkeypatch.setattr(stack_parity, "checksums", lambda server: {})
    monkeypatch.delenv("LAKE_LAKES_DIR", raising=False)
    for built, with_files in (("iceberg", True), ("delta", False)):
        lake = tmp_path / built / "cache" / "delta"
        lake.mkdir(parents=True)
        if with_files:
            (lake.parent / "lakes").mkdir()
        (lake.parent / "data").mkdir()
        (lake.parent / "worldlake" / "oecd").mkdir(parents=True)                       # a lake beside the demo lake: its tables are compared too
        store_stack.server_checksums({}, tmp_path / built, lake, 18900, "1g", None, None)
        assert seen["dir"] == (str(tmp_path / built / "server" / "lakes") if with_files else None)
        assert "LAKE_LAKES_DIR" not in os.environ
        assert (tmp_path / built / "server" / "data" / "delta" / "worldlake" / "oecd").is_dir()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

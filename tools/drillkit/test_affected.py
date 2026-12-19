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
"""The affected-tests selection, the cached demo lake and the screenshot map."""
from __future__ import annotations

import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools" / "drillkit"))
sys.path.insert(0, str(ROOT / "tools" / "docs"))
import affected  # noqa: E402
import lake_cache  # noqa: E402
import shots_affected  # noqa: E402


def test_shared_infrastructure_selects_everything():
    for f in ("pom.xml", "tools/drill.sh", "drishti-console/tests/conftest.py", "kernel/drishti-common/src/main/java/X.java"):
        assert affected.classify([f]).everything, f


def test_a_file_it_cannot_place_selects_everything():
    assert affected.classify(["somewhere/new/thing.bin"]).everything


def test_java_reaches_its_users_and_the_mapped_console_tests():
    plan = affected.classify(["compute/drishti-rachana/src/main/java/com/ash/drishtiplatform/X.java"])
    assert {"compute/drishti-rachana", "capabilities/drishti-cap-analytics-host", "packaging/dist"} <= plan.modules
    assert "net/drishti-net" not in plan.modules
    assert any("test_pivot" in c for c in plan.console) and not any("test_funds" in c for c in plan.console)
    assert not plan.all_console and not plan.everything


def test_java_the_map_does_not_narrow_selects_every_console_test():
    assert affected.classify(["net/drishti-net/src/main/java/X.java"]).all_console


def test_a_module_file_without_maven_runs_the_modules_tests_on_the_packages():
    plan = affected.classify(["modules/external_data/packs/world-economy/pack.yaml"])
    assert {"testing/drishti-modules-it", "packaging/dist"} <= plan.modules and not plan.everything
    assert plan.all_console and plan.all_tools


def test_a_modules_java_reaches_the_distribution():
    plan = affected.classify(["modules/market_data/java/market-data-service/src/main/java/com/ash/drishtiplatform/X.java"])
    assert {"modules/market_data/java/market-data-service", "packaging/dist"} <= plan.modules


def test_a_java_test_stays_in_its_module():
    plan = affected.classify(["modules/market_data/java/market-data-service/src/test/java/com/ash/drishtiplatform/XTest.java"])
    assert plan.modules == {"modules/market_data/java/market-data-service"} and not plan.console and not plan.all_console


def test_a_console_test_runs_alone_and_docs_run_the_docs_tests():
    assert affected.classify(["drishti-console/tests/test_rupaka_browser.py"]).console == {"drishti-console/tests/test_rupaka_browser.py"}
    plan = affected.classify(["docs/admin/BENCHMARK.md"])
    assert plan.console and all("test_docs" in c or "test_help" in c or "test_tools_guide" in c for c in plan.console)
    assert not plan.modules and not plan.everything


def test_a_tool_runs_its_tests_and_one_no_test_names_runs_them_all():
    plan = affected.classify(["tools/lake/demo.py"])
    assert "tools/lake/test_demo.py" in plan.tools and not plan.all_tools
    assert affected.classify(["tools/no_test_names_" + "this_xyz.py"]).all_tools


def test_commands_build_before_the_console():
    plan = affected.Plan(modules={"compute/drishti-rachana"}, console={"drishti-console/tests/test_rupaka_browser.py"})
    cmds = affected.commands(plan)
    assert [c[0] for c in cmds] == ["maven", "console"]
    assert any("compute/drishti-rachana" in a for a in cmds[0][1]) and any(a.startswith("-Dtest=") and "DocumentedSutrasTest" in a for a in cmds[0][1])
    assert "--dist" in cmds[1][1] and cmds[1][1][cmds[1][1].index("-n") + 1] == str(affected.CONSOLE_WORKERS)


def test_downstream_follows_the_graph():
    mods = {"a": {"artifact": "a", "deps": set()}, "b": {"artifact": "b", "deps": {"a"}}, "c": {"artifact": "c", "deps": {"b"}}, "d": {"artifact": "d", "deps": set()}}
    assert affected.downstream({"a"}, mods) == {"a", "b", "c"}


def _repo(tmp_path: Path) -> Path:
    r = tmp_path / "r"
    (r / "data/testdata").mkdir(parents=True)
    (r / "data/testdata/a.jsonl").write_text("1\n")
    for c in (["init", "-q"], ["add", "."], ["-c", "user.name=x", "-c", "user.email=x@x", "commit", "-qm", "c"]):
        subprocess.run(["git", *c], cwd=r, check=True)
    return r


def test_the_cache_builds_once_per_hash(tmp_path, monkeypatch):
    r = _repo(tmp_path)
    monkeypatch.delenv("DRISHTI_LAKE_HASH", raising=False)
    monkeypatch.setenv("DRISHTI_LAKE_CACHE", str(tmp_path / "cache"))
    built = []

    def build(work: Path) -> None:
        built.append(work)
        (work / "x").write_text("1")

    a = lake_cache.cached("n", build, r)
    b = lake_cache.cached("n", build, r)
    assert a == b and len(built) == 1 and (a / "x").is_file() and (a / lake_cache.DONE).is_file()
    (r / "data/testdata/a.jsonl").write_text("2\n")           # an edit of the test data: a new hash
    c = lake_cache.cached("n", build, r)
    assert c != a and len(built) == 2


def test_a_failed_build_leaves_nothing(tmp_path, monkeypatch):
    r = _repo(tmp_path)
    monkeypatch.setenv("DRISHTI_LAKE_CACHE", str(tmp_path / "cache"))

    def fail(work: Path) -> None:
        raise RuntimeError("no")

    try:
        lake_cache.cached("n", fail, r)
    except RuntimeError:
        pass
    base = lake_cache.cache_root(r) / lake_cache.source_hash(r)
    assert not [d for d in base.iterdir() if d.is_dir()]


def test_an_in_place_build_runs_in_the_final_folder_and_a_failure_leaves_nothing(tmp_path, monkeypatch):
    """An Iceberg lake names its files by absolute path: it is built where it stays, never in <name>.building renamed afterwards."""
    r = _repo(tmp_path)
    monkeypatch.setenv("DRISHTI_LAKE_CACHE", str(tmp_path / "cache"))
    seen = []

    def build(work: Path) -> None:
        seen.append(work)
        (work / "x").write_text(str(work))

    a = lake_cache.cached("n", build, r, in_place=True)
    assert seen == [a] and not a.name.endswith(".building") and (a / "x").read_text() == str(a) and (a / lake_cache.DONE).is_file()
    assert lake_cache.cached("n", build, r, in_place=True) == a and len(seen) == 1

    def fail(work: Path) -> None:
        (work / "half").write_text("1")
        raise RuntimeError("no")

    try:
        lake_cache.cached("m", fail, r, in_place=True)
    except RuntimeError:
        pass
    base = lake_cache.cache_root(r) / lake_cache.source_hash(r)
    assert [d.name for d in base.iterdir() if d.is_dir()] == [a.name]


def test_prune_keeps_the_newest(tmp_path, monkeypatch):
    monkeypatch.setenv("DRISHTI_LAKE_CACHE", str(tmp_path / "c"))
    for i, n in enumerate(("a", "b", "c", "d")):
        d = tmp_path / "c" / n
        d.mkdir(parents=True)
        import os
        os.utime(d, (1000 + i, 1000 + i))
    assert sorted(lake_cache.prune(2)) == ["a", "b"]


def test_the_page_map_finds_a_page_and_when_unsure_retakes_all():
    pages = shots_affected.page_map()
    assert "about" in pages and pages["about"]
    guides, _ = shots_affected.select(["drishti-console/web/static/js/drishti_about.js"], pages)
    assert guides and len(guides) < len(pages)
    assert shots_affected.select(["drishti-console/web/templates/base.html"], pages)[0] == sorted(pages)
    assert shots_affected.select(["drishti-console/web/static/js/drishti_zzzz_never.js"], pages)[0] == sorted(pages)
    assert shots_affected.select(["docs/x.md"], pages)[0] == []


def test_the_java25_list_names_real_modules_and_tests():
    for raw in (ROOT / "tools/drill-java25.txt").read_text(encoding="utf-8").splitlines():
        line = raw.split("#", 1)[0].strip()
        if line.startswith("@"):
            assert any(ROOT.glob(f"**/src/test/java/**/{line[1:]}.java")), line
        elif line:
            assert (ROOT / line / "src/test/java").is_dir(), line


def test_the_key_changes_with_the_loader(tmp_path, monkeypatch):
    """F10: a Lake re-pin, a changed pin or wheel, and a development loader classpath each make a new cache hash."""
    import zipfile
    r = _repo(tmp_path)
    monkeypatch.delenv("LAKE_CLASSPATH", raising=False)
    monkeypatch.delenv("DRISHTI_LAKE_HASH", raising=False)       # the drill exports it (a copy has no .git): these tests compute the hash
    (r / "pom.xml").write_text("<p><drishti.lake.version>0.9.0</drishti.lake.version></p>")
    (r / "lib" / "wheels").mkdir(parents=True)
    (r / "lib" / "lake-wheel.pin").write_text("ref=v0.9.0\nversion=0.9.0\nsha256=x\n")
    seen = {lake_cache.source_hash(r)}

    def new() -> None:
        h = lake_cache.source_hash(r)
        assert h not in seen
        seen.add(h)

    (r / "pom.xml").write_text("<p><drishti.lake.version>0.9.1</drishti.lake.version></p>")
    new()                                                                   # the pinned Lake version
    (r / "lib" / "wheels" / "drishti_lake-0.9.0-py3-none-any.whl").write_bytes(b"one")
    new()                                                                   # the wheel in use
    (r / "lib" / "wheels" / "drishti_lake-0.9.0-py3-none-any.whl").write_bytes(b"two")
    new()
    (r / "lib" / "lake-wheel.pin").write_text("ref=v0.9.1\nversion=0.9.0\nsha256=y\n")
    new()                                                                   # the pin
    jar = r / "lib" / "drishti-server-1-exec.jar"                           # a built jar's bytes are never part of the key (two builds of one commit differ)
    before = lake_cache.source_hash(r)
    with zipfile.ZipFile(jar, "w") as z:
        z.writestr("BOOT-INF/lib/lake-load-0.9.1-SNAPSHOT.jar", b"loader one")
    assert lake_cache.source_hash(r) == before
    dev = tmp_path / "lake-classes"                                          # a development LAKE_CLASSPATH: its files' names and sizes
    dev.mkdir()
    (dev / "Loader.class").write_bytes(b"one")
    monkeypatch.setenv("LAKE_CLASSPATH", str(dev))
    new()
    (dev / "Loader.class").write_bytes(b"longer")
    new()
    assert lake_cache.source_hash(r) == lake_cache.source_hash(r)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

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


"""N-java in two shards (release process R7): every class of the old part in exactly one shard, by its simple name alone; each shard's Maven runs
keep the other's classes out; the name N-java still selects both; the plan has room for the second shard."""
import collections
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import drill_lanes as L  # noqa: E402
import drill_parts as D  # noqa: E402
import drill_plan as P  # noqa: E402


def _write(root: Path, rel: str, text: str) -> None:
    (root / rel).parent.mkdir(parents=True, exist_ok=True)
    (root / rel).write_text(text, encoding="utf-8")


def test_a_class_has_one_shard_by_its_name_and_namesakes_share_it():
    names = [f"Some{i}Test" for i in range(400)]
    got = collections.Counter(D.n_java_shard(n) for n in names)
    assert set(got) == set(D.SHARDS["N-java"]) and min(got.values()) > 150          # about half each
    assert all(D.n_java_shard(n) == D.n_java_shard(n) for n in names)                # no state: the same name, the same shard


def test_the_shards_keep_each_other_out_and_together_run_what_n_java_ran(tmp_path):
    _write(tmp_path, "pom.xml", "<project><modules><module>kernel/a</module><module>kernel/b</module></modules></project>")
    for m in ("a", "b"):
        _write(tmp_path, f"kernel/{m}/pom.xml", "<project></project>")
    names = [f"C{i}Test" for i in range(12)]
    for i, n in enumerate(names):
        _write(tmp_path, f"kernel/{'ab'[i % 2]}/src/test/java/{n}.java", f"class {n} {{}}")
    _write(tmp_path, "kernel/b/src/test/java/C0Test.java", "class C0Test {}")              # a namesake in another module
    units = D.java_units(tmp_path)
    runs = {s: D.java_runs(s, units, tmp_path) for s in D.SHARDS["N-java"]}
    for me, other in (D.SHARDS["N-java"], D.SHARDS["N-java"][::-1]):
        (pl, tests, excl), = runs[me]
        assert pl == "!testing/drishti-modules-it,!testing/drishti-it" and tests == "-"
        out = set(excl.split(",")) - {"-"}
        assert out == {n for n in names if D.n_java_shard(n) == other}                   # the other's classes, by simple name (both C0Test go together)
    assert {u.segments["main"] for u in units} <= set(D.SHARDS["N-java"])


def test_the_name_n_java_selects_both_shards_and_the_shards_are_java_core():
    assert L.select_parts(["N-java"]) == list(D.SHARDS["N-java"])
    assert set(D.SHARDS["N-java"]) <= set(L.select_parts(["java-core"]))
    assert all(D.BY_NAME[s].lane == "java-core" and s in D._ALL_BUT_T for s in D.SHARDS["N-java"])


def test_the_second_shard_fits_its_window():
    rows = {r["window"]: r for r in P.window_budget([D.part(p.name) for p in D.PARTS if p.admitted], P.OWNER_FLOOR)}
    assert "N-java-2" in rows["W3"]["parts"] and "N-java-1" in rows["W1"]["parts"]
    assert rows["W3"]["threads"] <= P.MAX_THREADS and rows["W3"]["jvms"] <= rows["W3"]["jvm_limit"]

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

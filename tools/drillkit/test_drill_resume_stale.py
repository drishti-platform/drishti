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

"""A resume at a new commit reruns every test of what the changed main sources reach (drill lessons 2.9.11: ApiSurfaceTest stayed red)."""
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import drill_journal as dj  # noqa: E402

POM = '<project xmlns="http://maven.apache.org/POM/4.0.0"><modelVersion>4.0.0</modelVersion><artifactId>{a}</artifactId><dependencies>{d}</dependencies></project>'


def _git(root: Path, *a: str) -> str:
    return subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@t", *a], cwd=root, capture_output=True, text=True, check=True).stdout.strip()


def _repo(tmp: Path) -> Path:
    (tmp / "pom.xml").write_text('<project xmlns="http://maven.apache.org/POM/4.0.0"><modelVersion>4.0.0</modelVersion><artifactId>root</artifactId>'
                                 '<modules><module>kernel/api</module><module>kernel/user</module><module>kernel/other</module></modules></project>')
    for name, deps in (("api", ""), ("user", "<dependency><artifactId>api</artifactId></dependency>"), ("other", "")):
        d = tmp / "kernel" / name
        (d / "src/main/java").mkdir(parents=True)
        (d / "pom.xml").write_text(POM.format(a=name, d=deps))
        (d / "src/main/java/X.java").write_text("class X {}")
    (tmp / "tools/drillkit").mkdir(parents=True)
    (tmp / "tools/drillkit/affected-map.txt").write_text("# none\n")
    (tmp / "drishti-console/tests").mkdir(parents=True)
    (tmp / "drishti-console/tests/test_x.py").write_text("")
    (tmp / "drishti-console/tests/test_y.py").write_text("")
    _git(tmp, "init", "-q")
    _git(tmp, "add", "-A")
    _git(tmp, "commit", "-qm", "c1")
    return tmp


def _line(commit, id_, module="", outcome="passed"):
    return {"lane": "l", "id": id_, "outcome": outcome, "commit": commit, "key": "k", "module": module}


def test_changed_main_of_a_module_reruns_its_tests_and_its_users_but_not_others(tmp_path):
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    for m in ("kernel/api", "kernel/user", "kernel/other"):
        dj.append(j, _line(c1, f"p.{m[-3:]}Test#t", m))
    (root / "kernel/api/src/main/java/X.java").write_text("class X { int a; }")   # main changed, its test did not
    _git(root, "commit", "-qam", "c2")
    c2 = _git(root, "rev-parse", "HEAD")
    assert dj.rebase(j, c2, root) == (1, 2)
    assert [r["module"] for r in dj.passed(j, "l", c2)] == ["kernel/other"]   # expected: only the untouched module carries over


def test_failed_lines_and_unknown_stamped_commits_are_never_carried(tmp_path):
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    dj.append(j, _line(c1, "p.OtherTest#t", "kernel/other", "failed"))
    (root / "kernel/other/src/main/java/X.java").write_text("class X { }")
    _git(root, "commit", "-qam", "c2")
    c2 = _git(root, "rev-parse", "HEAD")
    assert dj.rebase(j, c2, root) == (0, 1)
    dj.append(j, _line("0" * 40, "p.OtherTest#t", "kernel/other"))
    assert dj.rebase(j, c2, root) == (0, 1)       # the stamped commit is not in git: nothing is trusted


def test_a_console_file_the_changes_do_not_reach_is_kept(tmp_path):
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    dj.append(j, _line(c1, "drishti-console/tests/test_x.py::t"))
    (root / "tools/note.txt").write_text("x")   # a test-free, non-shared tools file: reaches the tools tests only
    _git(root, "add", "-A")
    _git(root, "commit", "-qm", "c2")
    c2 = _git(root, "rev-parse", "HEAD")
    assert dj.rebase(j, c2, root) == (1, 0)


def test_shared_infrastructure_drops_everything(tmp_path):
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    dj.append(j, _line(c1, "drishti-console/tests/test_x.py::t"))
    (root / "pom.xml").write_text((root / "pom.xml").read_text() + "\n")
    _git(root, "commit", "-qam", "c2")
    assert dj.rebase(j, _git(root, "rev-parse", "HEAD"), root) == (0, 1)


def test_a_changed_test_file_alone_does_not_drop_lines_its_key_does(tmp_path):
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    dj.append(j, _line(c1, "p.OtherTest#t", "kernel/other"))
    (root / "kernel/other/src/test/java").mkdir(parents=True)
    (root / "kernel/other/src/test/java/OtherTest.java").write_text("class OtherTest {}")
    _git(root, "add", "-A")
    _git(root, "commit", "-qm", "c2")
    assert dj.rebase(j, _git(root, "rev-parse", "HEAD"), root) == (1, 0)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

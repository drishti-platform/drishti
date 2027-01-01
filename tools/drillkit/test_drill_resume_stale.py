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

import pytest as _tag_pytest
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


def test_a_java_main_change_reruns_every_test(tmp_path):
    """Sample diff 1: any change to Java main sources reruns every part: no module graph decides, a green kept across it could be false."""
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    for m in ("kernel/api", "kernel/user", "kernel/other"):
        dj.append(j, _line(c1, f"p.{m[-3:]}Test#t", m))
    dj.append(j, _line(c1, "drishti-console/tests/test_x.py::t"))
    (root / "kernel/other/src/main/java/X.java").write_text("class X { int a; }")   # main changed in a module nothing depends on
    _git(root, "commit", "-qam", "c2")
    c2 = _git(root, "rev-parse", "HEAD")
    assert dj.rebase(j, c2, root) == (0, 4)
    assert dj.passed(j, "l", c2) == []


def test_a_console_only_change_keeps_the_java_lines_and_reruns_the_console_tests_that_name_it(tmp_path):
    """Sample diff 2: console code: the console test files that name it run again, every Java line is kept."""
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    (root / "drishti-console/tests/test_y.py").write_text("import widgetry\n")
    _git(root, "commit", "-qam", "c1b")
    c1 = _git(root, "rev-parse", "HEAD")
    dj.append(j, _line(c1, "p.apiTest#t", "kernel/api"))
    dj.append(j, _line(c1, "drishti-console/tests/test_x.py::t"))
    dj.append(j, _line(c1, "drishti-console/tests/test_y.py::t"))
    (root / "drishti-console/widgetry.py").write_text("x = 1\n")
    _git(root, "add", "-A")
    _git(root, "commit", "-qm", "c2")
    c2 = _git(root, "rev-parse", "HEAD")
    assert dj.rebase(j, c2, root) == (2, 1)
    assert sorted(r["id"] for r in dj.passed(j, "l", c2)) == ["drishti-console/tests/test_x.py::t", "p.apiTest#t"]


def test_a_documents_only_change_keeps_the_java_lines_and_reruns_the_docs_tests(tmp_path):
    """Sample diff 3: a document: the docs and help tests run again, nothing else."""
    root = _repo(tmp_path)
    (root / "drishti-console/tests/test_docs_links.py").write_text("")
    _git(root, "add", "-A")
    _git(root, "commit", "-qm", "c1b")
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    dj.append(j, _line(c1, "p.apiTest#t", "kernel/api"))
    dj.append(j, _line(c1, "drishti-console/tests/test_docs_links.py::t"))
    (root / "docs").mkdir()
    (root / "docs/guide.md").write_text("# guide\n")
    _git(root, "add", "-A")
    _git(root, "commit", "-qm", "c2")
    c2 = _git(root, "rev-parse", "HEAD")
    assert dj.rebase(j, c2, root) == (1, 1)
    assert [r["id"] for r in dj.passed(j, "l", c2)] == ["p.apiTest#t"]


def test_a_document_among_java_resources_is_java_main(tmp_path):
    """A .md under src/main is packed into a jar: it is Java main, every test runs again."""
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    dj.append(j, _line(c1, "p.otherTest#t", "kernel/other"))
    (root / "kernel/api/src/main/resources").mkdir(parents=True)
    (root / "kernel/api/src/main/resources/help.md").write_text("x\n")
    _git(root, "add", "-A")
    _git(root, "commit", "-qm", "c2")
    assert dj.rebase(j, _git(root, "rev-parse", "HEAD"), root) == (0, 1)


def test_a_seeded_red_is_never_carried_so_the_resume_runs_it_again(tmp_path):
    """The seeded red: a test that failed at the stamped commit is dropped by the rebase whatever changed (here only a document), so the resume
    does not list it as done and runs it; the passed test beside it is carried."""
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    dj.append(j, _line(c1, "p.otherTest#t", "kernel/other", "failed"))
    dj.append(j, _line(c1, "p.apiTest#t", "kernel/api"))
    (root / "NOTES.md").write_text("x\n")
    _git(root, "add", "-A")
    _git(root, "commit", "-qm", "c2")
    c2 = _git(root, "rev-parse", "HEAD")
    assert dj.rebase(j, c2, root) == (1, 1)
    assert [r["id"] for r in dj.passed(j, "l", c2)] == ["p.apiTest#t"]
    assert dj.red_lanes(j, c2, set()) == {}                        # the red is not carried as a red either: it is simply not done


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


def test_a_changed_java_test_source_reruns_its_module_only(tmp_path):
    """A Java test source (a helper class or a resource under src/test reaches every test of its module, which a class key alone would not see):
    that module's lines go, the other modules' stay."""
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    dj.append(j, _line(c1, "p.OtherTest#t", "kernel/other"))
    dj.append(j, _line(c1, "p.ApiTest#t", "kernel/api"))
    (root / "kernel/other/src/test/java").mkdir(parents=True)
    (root / "kernel/other/src/test/java/Helper.java").write_text("class Helper {}")
    _git(root, "add", "-A")
    _git(root, "commit", "-qm", "c2")
    c2 = _git(root, "rev-parse", "HEAD")
    assert dj.rebase(j, c2, root) == (1, 1)
    assert [r["id"] for r in dj.passed(j, "l", c2)] == ["p.ApiTest#t"]


@_tag_pytest.mark.parametrize("judge", ["tools/drill.sh", "tools/drillkit/drill_journal.py", "tools/drillkit/sub/helper.py"])
def test_a_change_to_the_drill_itself_reruns_everything(tmp_path, judge):
    """The drill and its kit judge every part: a change to them carries no green over (affected.SHARED), though they sit under tools/."""
    root = _repo(tmp_path)
    c1 = _git(root, "rev-parse", "HEAD")
    j = str(tmp_path.parent / (tmp_path.name + "-j.jsonl"))
    dj.append(j, _line(c1, "p.apiTest#t", "kernel/api"))
    dj.append(j, _line(c1, "drishti-console/tests/test_x.py::t"))
    (root / judge).parent.mkdir(parents=True, exist_ok=True)
    (root / judge).write_text("# changed\n")
    _git(root, "add", "-A")
    _git(root, "commit", "-qm", "c2")
    assert dj.rebase(j, _git(root, "rev-parse", "HEAD"), root) == (0, 2)

def test_the_caller_may_keep_the_journal_outside_the_data_folder():
    """The release proof keeps one journal per release beside its evidence (a fresh clone or an emptied data folder loses <data>/drill)."""
    sh = (Path(dj.__file__).parents[1] / "drill.sh").read_text(encoding="utf-8")
    assert 'export DRILL_JOURNAL="${DRILL_JOURNAL:-$LOGS/journal.jsonl}"' in sh

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

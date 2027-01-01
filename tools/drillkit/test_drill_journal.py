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

"""The drill's journal (drill_journal.py): the lines, the resume list, the Java classes that count as done and a Java part's verdict."""
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import drill_journal as dj  # noqa: E402


def _xml(tree: Path, cls: str, failed: bool) -> None:
    d = tree / "m" / "x" / "target" / "surefire-reports"
    d.mkdir(parents=True, exist_ok=True)
    body = '<failure message="x"/>' if failed else ""
    (d / f"TEST-{cls}.xml").write_text(f'<testsuite name="{cls}"><testcase classname="{cls}" name="t" time="1">{body}</testcase></testsuite>')


def test_java_done_does_not_count_a_class_with_a_skipped_test(tmp_path):
    j = str(tmp_path / "j.jsonl")
    d = tmp_path / "m" / "x" / "target" / "surefire-reports"
    d.mkdir(parents=True)
    (d / "TEST-p.S.xml").write_text('<testsuite name="p.S"><testcase classname="p.S" name="t" time="1"><skipped message="no input"/></testcase></testsuite>')
    dj.scan(tmp_path, "java", "c1", j, {})
    assert dj.java_done_classes(j, "java", "c1", tmp_path) == []


def test_java_done_excludes_only_fully_passed_classes_at_the_same_commit(tmp_path):
    j = str(tmp_path / "j.jsonl")
    _xml(tmp_path, "p.A", False)
    _xml(tmp_path, "p.B", True)
    dj.scan(tmp_path, "java", "c1", j, {})
    assert dj.java_done_classes(j, "java", "c1", tmp_path) == ["p.A"]
    assert dj.java_done_classes(j, "java", "c2", tmp_path) == []          # another commit: nothing is done
    (tmp_path / "m" / "x" / "src" / "test" / "java" / "p").mkdir(parents=True)
    (tmp_path / "m" / "x" / "src" / "test" / "java" / "p" / "A.java").write_text("class A {}")
    assert dj.java_done_classes(j, "java", "c1", tmp_path) == []          # the test's own file changed: its key no longer matches


def test_lines_survive_a_torn_last_line(tmp_path):
    j = str(tmp_path / "j.jsonl")
    dj.append(j, {"lane": "l", "id": "a", "outcome": "passed", "commit": "c", "key": "k"})
    Path(j).write_text(Path(j).read_text() + '{"lane": "l", "id"')
    assert [r["id"] for r in dj.read(j)] == ["a"]


def test_a_class_level_failure_is_superseded_by_the_classes_later_tests(tmp_path):
    """A forked JVM that died wrote 'p.A#' (failed); the class ran again and its tests passed: the class is done, the stale line is not a failure."""
    j = str(tmp_path / "j.jsonl")
    _xml(tmp_path, "p.A", False)
    dj.append(j, {"lane": "java", "id": "p.A#", "outcome": "failed", "commit": "c1", "key": "stale", "module": "m/x"})
    assert dj.java_done_classes(j, "java", "c1", tmp_path) == []          # failed, nothing after it: it runs again
    dj.scan(tmp_path, "java", "c1", j, {})
    assert dj.java_done_classes(j, "java", "c1", tmp_path) == ["p.A"]     # its tests ran after the dead fork: done
    assert [r["id"] for r in dj.passed(j, "java", "c1")] == ["p.A#t"]
    dj.append(j, {"lane": "java", "id": "p.A#", "outcome": "failed", "commit": "c1", "key": "stale", "module": "m/x"})
    assert dj.java_done_classes(j, "java", "c1", tmp_path) == []          # a later death counts again



def _report(tree: Path, module: str, cls: str, body: str) -> None:
    d = tree / module / "target" / "surefire-reports"
    d.mkdir(parents=True, exist_ok=True)
    (d / f"TEST-{cls}.xml").write_text(f'<testsuite name="{cls}"><testcase classname="{cls}" name="t" time="1">{body}</testcase></testsuite>')


def _red(tree: Path, *extra: str) -> subprocess.CompletedProcess:
    return subprocess.run([sys.executable, str(Path(dj.__file__)), "java-red", "--root", str(tree), *extra], capture_output=True, text=True)


def test_a_java_part_is_red_on_a_failed_test_in_its_reports_though_maven_ended_0(tmp_path):
    """The Java parts run with maven.test.failure.ignore (a red module never skips its dependants' tests): Maven then ends 0 over red tests, so the
    verdict is the reports'. A test that failed once and passed on its rerun (<flakyFailure>) is green; one that failed twice is red."""
    _report(tmp_path, "kernel/a", "p.Green", "")
    _report(tmp_path, "kernel/a", "p.Flaky", '<flakyFailure message="x"/>')
    _report(tmp_path, "kernel/b", "p.Red", '<failure message="x"/><rerunFailure message="x"/>')
    _report(tmp_path, "kernel/b", "p.Broken", '<error message="x"/>')
    failed, n = dj.java_red(tmp_path)
    assert sorted(failed) == ["p.Broken#t", "p.Red#t"] and n == 4
    r = _red(tmp_path)
    assert r.returncode == 1 and set(r.stdout.split()) == {"p.Red#t", "p.Broken#t"}
    for f in (tmp_path / "kernel/b/target/surefire-reports").iterdir():
        f.unlink()
    assert _red(tmp_path).returncode == 0


def test_a_java_part_that_wrote_no_report_is_red(tmp_path):
    """Maven ended 0 and no report exists: no test ran, which is never a green part."""
    (tmp_path / "kernel/a/target").mkdir(parents=True)
    r = _red(tmp_path)
    assert r.returncode == 1 and "no Surefire report" in r.stdout


def test_a_fork_timeout_is_red_though_its_class_left_no_report(tmp_path):
    """With maven.test.failure.ignore Surefire only logs a fork it killed at forkedProcessTimeoutInSeconds: Maven's output is read for it."""
    _report(tmp_path, "kernel/a", "p.Green", "")
    log = tmp_path / "maven.log"
    log.write_text("[ERROR] There was a timeout in the fork\n")
    assert _red(tmp_path, "--maven-log", str(log)).returncode == 1
    log.write_text("")
    assert _red(tmp_path, "--maven-log", str(log)).returncode == 0


def test_the_reports_of_a_module_at_any_depth_reach_the_journal_and_the_verdict(tmp_path):
    """modules/market_data/java/market-data-service is a reactor module four folders down: its tests were in no journal and no verdict."""
    j = str(tmp_path / "j.jsonl")
    _report(tmp_path, "modules/market_data/java/market-data-service", "p.Deep", '<failure message="x"/>')
    _report(tmp_path, "capabilities", "p.Top", "")
    assert dj.scan(tmp_path, "java", "c1", j, {}) == 2
    assert {r["id"]: r["module"] for r in dj.read(j)} == {"p.Deep#t": "modules/market_data/java/market-data-service", "p.Top#t": "capabilities"}
    assert dj.java_red(tmp_path)[0] == ["p.Deep#t"]


def test_every_java_test_run_of_the_drill_ignores_test_failures_and_is_judged_by_the_reports():
    """tools/drill.sh copy_verify: each Maven run that runs tests goes on past a red module, and the part's verdict is java-red's."""
    body = (Path(dj.__file__).parents[1] / "drill.sh").read_text(encoding="utf-8").split("copy_verify() {", 1)[1].split("\n}\n", 1)[0]
    runs = [x for x in body.split("./mvnw")[1:] if "-DskipTests" not in x.split("\n", 1)[0]]
    assert len(runs) == 2 and all("-Dmaven.test.failure.ignore=true" in x.split("|| rc=$?", 1)[0] for x in runs)
    assert 'java-red --root "$copy" --maven-log "$mlog"' in body and body.index("java-red") < body.index("(( rc == 0 )) || return $rc")

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

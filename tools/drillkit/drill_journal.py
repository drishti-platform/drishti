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

"""The drill's journal (tools/drill.sh): one line per finished test, so a killed drill resumes instead of starting over.

``<data>/drill/journal.jsonl`` (DRILL_JOURNAL), one line per test as it finishes:
``{"lane", "id", "outcome", "seconds", "commit", "key", "module"}``. id is a pytest node id or a Java ``class#method``; key is a hash of the
test's own files (a pytest test: its file and the conftest.py files above it; a Java class: its source file and its module's pom.xml), so a
test that changed never counts as done. Lines are appended with O_APPEND in one write each, safe for many writers.

Commands: ``rebase`` (a resume at a new commit: carry over the lines the changed main sources do not reach), ``prune`` (drop the lines of other commits), ``snapshot`` (the passed tests of a lane at a commit whose key still matches, for
the pytest plugin's --deselect), ``java-watch`` / ``java-scan`` (Surefire's TEST-*.xml of a tree into the journal as classes finish),
``java-red`` (a Java part's verdict from its Surefire reports, never Maven's exit code), ``java-done`` (the classes whose every method passed: the exclusion file, or a -Dtest list less those classes), ``status`` (the run's
first line: whether it skips anything or is effectively a full run; the journal keeps 0 lines for a first run, a missing file, or when the rebase
drops them all), ``summary``.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]   # the repository: tools/drillkit/drill_journal.py


def append(path: str, rec: dict) -> None:
    """One line, one write, O_APPEND: lines of concurrent writers never interleave."""
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    fd = os.open(path, os.O_WRONLY | os.O_APPEND | os.O_CREAT, 0o644)
    try:
        os.write(fd, (json.dumps(rec, separators=(",", ":")) + "\n").encode("utf-8"))
    finally:
        os.close(fd)


def read(path: str) -> list[dict]:
    out = []
    try:
        for line in Path(path).read_text(encoding="utf-8").splitlines():
            try:
                out.append(json.loads(line))
            except ValueError:
                pass   # a torn last line of a killed run
    except OSError:
        pass
    return out


def hash_files(paths) -> str:
    h = hashlib.sha1()
    for p in paths:
        try:
            h.update(Path(p).read_bytes())
        except OSError:
            h.update(b"-")
    return h.hexdigest()[:16]


def py_key(root: Path, nodeid: str) -> str:
    """The test file and the conftest.py files from its folder up to the root."""
    f = (root / nodeid.split("::", 1)[0]).resolve()
    files = [f]
    d = f.parent
    while True:
        files.append(d / "conftest.py")
        if d == root.resolve() or d == d.parent:
            break
        d = d.parent
    return hash_files(files)


def top_class(classname: str) -> str:
    return classname.split("$", 1)[0]


def java_key(tree: Path, module: str, classname: str) -> str:
    top = top_class(classname)
    src = tree / module / "src" / "test" / "java" / (top.replace(".", "/") + ".java")
    return hash_files([src, tree / module / "pom.xml"])


def java_records(tree: Path, lane: str, commit: str, xml: Path):
    try:
        root = ET.parse(xml).getroot()
    except (ET.ParseError, OSError):
        return None   # being written: the next scan
    module = str(xml.parent.parent.parent.relative_to(tree))
    for tc in root.iter("testcase"):
        cls = tc.get("classname") or root.get("name") or xml.stem
        bad = any(tc.find(t) is not None for t in ("failure", "error"))
        skipped = tc.find("skipped") is not None
        yield {"lane": lane, "id": f"{cls}#{tc.get('name')}", "outcome": "failed" if bad else "skipped" if skipped else "passed",
               "seconds": round(float(tc.get("time") or 0), 2), "commit": commit,
               "key": java_key(tree, module, cls), "module": module}


def reports(tree: Path):
    """Every Surefire report under the tree, a module at any depth (modules/market_data/java/market-data-service as much as kernel/drishti-server)."""
    for folder, dirs, files in os.walk(tree):
        dirs[:] = [d for d in dirs if d not in (".git", "node_modules", "data", "src")]
        if os.path.basename(folder) == "surefire-reports" and os.path.basename(os.path.dirname(folder)) == "target":
            yield from (Path(folder, f) for f in sorted(files) if f.startswith("TEST-") and f.endswith(".xml"))


#: Surefire's words for a fork it killed at forkedProcessTimeoutInSeconds: with maven.test.failure.ignore that timeout is only logged (Maven ends 0)
#: and the killed class may leave no report, so Maven's output is read for it
FORK_TIMEOUT = "There was a timeout in the fork"


def java_red(tree: Path, maven_log: str = "") -> tuple[list[str], int]:
    """(the tests that failed, the number of reports): a Java part's verdict read from the reports Surefire wrote, never from Maven's exit code
    (the parts run with -Dmaven.test.failure.ignore=true, so a red module never hides its dependants' tests and Maven ends 0 over red tests).
    A test that failed once and passed on its rerun is a <flakyFailure>, not a failure: it counts as passed."""
    failed, n = [], 0
    try:
        if maven_log and FORK_TIMEOUT in Path(maven_log).read_text(encoding="utf-8", errors="replace"):
            failed.append(f"{FORK_TIMEOUT} (Maven's output, {maven_log}): the killed tests have no report")
    except OSError:
        pass
    for xml in reports(tree):
        recs = java_records(tree, "", "", xml)
        if recs is None:
            failed.append(f"{xml.name}: the report cannot be read")
            continue
        n += 1
        failed += [r["id"] for r in recs if r["outcome"] == "failed"]
    return failed, n


def scan(tree: Path, lane: str, commit: str, journal: str, seen: dict) -> int:
    n = 0
    for xml in reports(tree):
        try:
            m = xml.stat().st_mtime
        except OSError:
            continue
        if seen.get(xml) == m:
            continue
        recs = java_records(tree, lane, commit, xml)
        if recs is None:
            continue
        seen[xml] = m
        for r in recs:
            append(journal, r)
            n += 1
    return n


def passed(journal: str, lane: str, commit: str) -> list[dict]:
    """The latest line of each test of the lane at the commit."""
    last: dict[str, dict] = {}
    for r in read(journal):
        if r.get("lane") == lane and r.get("commit") == commit:
            i = r["id"]
            if not i.endswith("#"):   # a test of the class ran after a class-level line (a fork that died, run again): that line is stale
                last.pop(i.split("#", 1)[0] + "#", None)
            last[i] = r
    return list(last.values())


def java_done_classes(journal: str, lane: str, commit: str, tree: Path) -> list[str]:
    """Top-level classes (fully qualified) with at least one line, every line passed, every key still current. A class with a skipped test is not
    done: it runs again on a resume, once the input it lacked is supplied."""
    by: dict[str, list[dict]] = {}
    for r in passed(journal, lane, commit):
        by.setdefault(top_class(r["id"].split("#", 1)[0]), []).append(r)
    return sorted(c for c, rs in by.items()
                  if all(r["outcome"] == "passed" and r["key"] == java_key(tree, r["module"], c) for r in rs))


def red_lanes(journal: str, commit: str, exclude: set[str]) -> dict[str, int]:
    """{lane: failed tests} at the commit, for the lanes not in ``exclude``: what a ``--parts`` run did not run and the journal still shows red."""
    out: dict[str, int] = {}
    for lane in sorted({r.get("lane", "") for r in read(journal) if r.get("commit") == commit} - exclude - {""}):
        bad = sum(1 for r in passed(journal, lane, commit) if r["outcome"] == "failed")
        if bad:
            out[lane] = bad
    return out


def is_test_source(path: str) -> bool:
    """A pytest test file: its own key reruns it. A Java test source is not left out: a helper class or a resource under src/test reaches every
    test of its module, which the class key alone would not see."""
    return path.startswith(("drishti-console/tests/", "tools/")) and Path(path).name.startswith("test_")


def fine(path: str) -> bool:
    """A change the journal may select finely: console code, tools, documents, a test source. Anything else (Java main sources and resources, a
    pom, the build, a module's files, configuration, test data) reruns every test: a green kept across it could be false."""
    import affected
    return "/src/main/" not in path and (bool(affected.DOCS_RE.search(path)) or path.startswith(("drishti-console/", "tools/")) or "/src/test/" in path)


def stale(rec: dict, plan) -> bool:
    """Whether a journal line is for a test that the changed main sources (an affected.Plan) reach: a Java line by its module, a pytest line
    by its file (affected-map.txt decides the console files; a plan that reaches all of an area reaches every file of it)."""
    if plan.everything:
        return True
    if rec.get("module"):
        return rec["module"] in plan.modules
    f = rec["id"].split("::", 1)[0]
    if f.startswith("drishti-console/"):
        return plan.all_console or f in plan.console
    return plan.all_tools or f in plan.tools


def changed_since(root: Path, stamped: str, commit: str) -> list[str] | None:
    """The files that differ between the stamped commit and this one; None when git does not know the stamped commit (rewritten history)."""
    r = subprocess.run(["git", "diff", "--name-only", stamped, commit], cwd=root, capture_output=True, text=True)
    return None if r.returncode else [x for x in r.stdout.splitlines() if x]


def rebase(journal: str, commit: str, root: Path) -> tuple[int, int]:
    """A resume at a new commit: the lines of the journal's stamped commit (the newest line not of this commit) are kept, re-stamped to this
    commit, only when every change since then is console code, tools, documents or a test source, and then unless that change reaches their
    test (affected.classify: every mapped console or tools file, the docs tests, a Java test source's module). Any other change (Java main
    sources above all) drops every line: every part runs again. The failed lines always go. Returns (kept, dropped)."""
    import affected   # the one module graph and map (tools/drillkit/affected.py)
    recs = read(journal)
    others = [r for r in recs if r.get("commit") != commit]
    if not others:
        return (0, 0)
    stamped = others[-1]["commit"]
    files = changed_since(root, stamped, commit)
    plan = None
    if files is not None:
        coarse = [f for f in files if not fine(f)]
        plan = affected.Plan(everything=True, reasons=[f"{coarse[0]}: not console, tools, documents or a test: every test"]) if coarse \
            else affected.classify([f for f in files if not is_test_source(f)], root)
    kept, dropped, out = 0, 0, [r for r in recs if r.get("commit") == commit]
    for r in others:
        if r.get("commit") != stamped:
            continue
        if plan is None or r.get("outcome") == "failed" or stale(r, plan):
            dropped += 1
        else:
            kept += 1
            out.append({**r, "commit": commit})
    Path(journal).write_text("".join(json.dumps(r, separators=(",", ":")) + "\n" for r in out), encoding="utf-8")
    return kept, dropped


def status_line(recs: list[dict], commit: str, resume: bool) -> str:
    """One line for the start of a run: how many finished tests the journal holds for this commit, and what that means. A journal of 0 lines
    (a first run, a fresh data folder, every line dropped by the rebase because failed or reached by changed main sources, or a --resume
    after the journal was deleted) makes the run a FULL run: no test is skipped, whatever the flags say."""
    passed_n = sum(1 for r in recs if r.get("commit") == commit and r.get("outcome") == "passed")
    if passed_n == 0:
        return ("drill: journal: 0 passed tests at this commit: EFFECTIVELY A FULL RUN, every test runs"
                + ("" if not resume else " (--resume found nothing to skip: first run, journal missing, or every line dropped)"))
    if not resume:
        return (f"drill: journal: {passed_n} passed tests at this commit, but this run is not --resume: nothing is skipped, "
                "EFFECTIVELY A FULL RUN (a part shed during the run resumes from these lines)")
    return f"drill: journal: {passed_n} passed tests at this commit are skipped: this is a RESUME, not a full run"


def main() -> int:
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    for name in ("prune", "rebase", "snapshot", "java-watch", "java-scan", "java-red", "java-done", "summary", "resumed", "skipped", "status", "red"):
        p = sub.add_parser(name)
        p.add_argument("--journal", default=os.environ.get("DRILL_JOURNAL", str(ROOT / "data" / "drill" / "journal.jsonl")))
        p.add_argument("--commit", default=os.environ.get("DRILL_COMMIT", ""))
        p.add_argument("--lane", default="")
        p.add_argument("--out", default="")
        p.add_argument("--root", default=str(ROOT))
        p.add_argument("--list", default="", help="java-done: a comma list of simple class names to filter")
        p.add_argument("--count", type=int, default=0)
        p.add_argument("--maven-log", default="", help="java-red: Maven's output of the part (a fork timeout is said only there)")
        p.add_argument("--resume", action="store_true", help="status: the drill was started with --resume")
        p.add_argument("--exclude", default="", help="red: a comma list of the lanes this run was asked to run")
        p.add_argument("--resumed-file", default=os.environ.get("DRILL_RESUMED", ""))
    a = ap.parse_args()
    if a.cmd == "rebase":   # --resume at a new commit: carry over what the changed main sources do not reach (then prune drops the rest)
        kept, dropped = rebase(a.journal, a.commit, Path(a.root).resolve())
        print(f"drill: journal carried from the stamped commit: {kept} lines kept, {dropped} dropped (failed, or reached by main sources that changed)")
    elif a.cmd == "prune":
        keep = [r for r in read(a.journal) if r.get("commit") == a.commit]
        Path(a.journal).parent.mkdir(parents=True, exist_ok=True)
        Path(a.journal).write_text("".join(json.dumps(r, separators=(",", ":")) + "\n" for r in keep), encoding="utf-8")
    elif a.cmd == "snapshot":   # pytest: the passed ids (keys compared by the plugin against the files as they are now)
        recs = [r for r in passed(a.journal, a.lane, a.commit) if r["outcome"] == "passed"]
        Path(a.out).write_text("".join(json.dumps({"id": r["id"], "key": r["key"]}) + "\n" for r in recs), encoding="utf-8")
        print(len(recs))
    elif a.cmd == "java-scan":
        print(scan(Path(a.root).resolve(), a.lane, a.commit, a.journal, {}))
    elif a.cmd == "java-red":   # a Java part's verdict from its reports: rc 1 on a failed test, or when no report was written at all
        failed, n = java_red(Path(a.root).resolve(), a.maven_log)
        for t in failed:
            print(t)
        if not n:
            print(f"no Surefire report under {a.root}: no test ran")
        return 1 if failed or not n else 0
    elif a.cmd == "java-watch":
        tree, seen = Path(a.root).resolve(), {}
        while tree.exists():
            scan(tree, a.lane, a.commit, a.journal, seen)
            time.sleep(10)
    elif a.cmd == "java-done":
        done = java_done_classes(a.journal, a.lane, a.commit, Path(a.root).resolve())
        if a.list:   # the -Dtest list without the finished classes (prints nothing when every class is done)
            names = {c.rsplit(".", 1)[-1] for c in done}
            print(",".join(x for x in a.list.split(",") if x and x not in names))
        else:
            Path(a.out).write_text("".join("**/" + c.replace(".", "/") + ".java\n" for c in done), encoding="utf-8")
            print(len(done), file=sys.stderr)
    elif a.cmd == "resumed":   # shell side: note how many tests/classes a lane skipped
        append(a.resumed_file, {"lane": a.lane, "count": a.count})
    elif a.cmd == "skipped":   # the number of skipped tests of a lane at the commit (the drill fails a lane that skipped too many)
        print(sum(1 for r in passed(a.journal, a.lane, a.commit) if r["outcome"] == "skipped"))
    elif a.cmd == "status":    # right after prune/rebase: what this run skips, and whether it is effectively a full run
        print(status_line(read(a.journal), a.commit, a.resume))
    elif a.cmd == "red":   # a --parts run: the other lanes the journal still shows red (reported; never makes this run red)
        red = red_lanes(a.journal, a.commit, {x for x in a.exclude.split(",") if x})
        print(", ".join(f"{lane} ({n} failed)" for lane, n in red.items()))
    elif a.cmd == "summary":
        lanes: dict[str, dict] = {}
        for r in read(a.journal):
            if r.get("commit") == a.commit:
                d = lanes.setdefault(r["lane"], {"passed": 0, "failed": 0, "skipped": 0})
                d[r["outcome"]] = d.get(r["outcome"], 0) + 1
        res: dict[str, int] = {}
        for r in read(a.resumed_file) if a.resumed_file else []:
            res[r["lane"]] = res.get(r["lane"], 0) + r["count"]
        print(f"drill: journal ({a.journal}), commit {a.commit[:9]}:")
        for lane in sorted(set(lanes) | set(res)):
            d = lanes.get(lane, {})
            print(f"  {lane:<16} {d.get('passed', 0)} passed, {d.get('failed', 0)} failed, {d.get('skipped', 0)} skipped; "
                  f"{res.get(lane, 0)} resumed (passed earlier at this commit, not run again)")
    return 0


if __name__ == "__main__":
    sys.exit(main())

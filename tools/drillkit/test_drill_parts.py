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
"""The drill's parts and admission (tools/drillkit/drill_parts.py, drill_admit.py, admission.sh, drill_plan.py windows, drill_monitor.py
guard; docs/architecture/TEST_HARNESS.md, "Parts and admission"). The first test is the guard: every test of the repository in exactly one
part. Standard library only; a quick file check (no server, no browser)."""
from __future__ import annotations

import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import drill_admit as A  # noqa: E402
import drill_lanes as L  # noqa: E402
import drill_monitor as M  # noqa: E402
import drill_parts as D  # noqa: E402
import drill_plan as P  # noqa: E402
import drill_timings as T  # noqa: E402

pytestmark = pytest.mark.static
ROOT = Path(__file__).resolve().parents[2]


class EveryTestInOnePart(unittest.TestCase):
    """THE guard: a tracked test source in no part, or in two units, fails; so does a segment in an unknown part or a stale ratchet entry."""

    def test_every_test_of_the_repository_is_in_exactly_one_part(self):
        units = D.all_units()
        self.assertEqual([], D.problems(units), "a test in no part or in two: give it a mark, a ratchet entry or a profile")
        seen = D.part_of(units)
        self.assertTrue(all(len(v) == 1 for v in seen.values()))
        self.assertGreater(len(units), 1000)

    def test_coverage_names_none_and_two(self):
        units = [D.Unit("tools/a/tests", "tools", {"main": "N-tools"}), D.Unit("tools/a/tests/test_x.py", "tools", {"main": "L-tools"}),
                 D.Unit("tools/test_y.py", "tools", {"main": "N-tools"})]
        got = D.coverage(units, ["tools/a/tests/test_x.py", "tools/test_y.py", "tools/test_z.py"])
        self.assertEqual(2, len(got))
        self.assertIn("two units", got[0])
        self.assertIn("tools/test_z.py: in no part", got[1])

    def test_a_unit_without_a_part_fails(self):
        with tempfile.TemporaryDirectory() as root:
            bad = D.problems([D.Unit("x/test_a.py", "tools", {}), D.Unit("x/test_b.py", "tools", {"main": "Q"})], Path(root), tracked=[])
        self.assertEqual(2, len(bad))


class Parts(unittest.TestCase):
    def test_the_data_holds_together(self):
        names = set(D.BY_NAME)
        for p in D.PARTS:
            self.assertTrue(set(p.after) <= names, p.name)
            self.assertTrue(set(p.windows) <= set(D.WINDOWS), p.name)
            self.assertIn(p.lane, set(L.LANES) | {"gate"}, p.name)
            self.assertIn(p.letter, set(D.LETTERS) | {"G", "C", "J25"}, p.name)
            self.assertTrue(set(p.servers) <= {"S1", "S2", "own"}, p.name)
        self.assertEqual(set(D.LETTERS) - {p.letter for p in D.PARTS}, set())

    def test_the_order_of_the_design(self):
        t = D.BY_NAME["T-java"]
        self.assertTrue(t.exclusive)
        self.assertEqual(set(t.after), {p.name for p in D.PARTS if p.admitted and p.name != "T-java"})
        x = D.BY_NAME["X-console"]
        self.assertEqual(set(x.after), {p.name for p in D.PARTS if "S1" in p.servers and p.name != "X-console"})
        v = D.BY_NAME["V-console"]
        self.assertEqual(set(v.after), {p.name for p in D.PARTS if "S2" in p.servers and p.name != "V-console"})
        self.assertIn("E-pristine", D.BY_NAME["E-console"].after)
        for p in D.PARTS:   # the shipped-config window: no S1 client but the pristine part starts before it ends (S1 holds nothing a test saved)
            if "S1" in p.servers and p.name != "E-pristine":
                self.assertIn("E-pristine", p.after, p.name)
        for p in D.PARTS:   # fillers never E/P/O
            if p.filler:
                self.assertNotIn(p.letter, ("E", "E-pristine", "P", "X", "V"), p.name)

    def test_overrides_scale_by_workers(self):
        with mock.patch.dict(os.environ, {"DRILL_PART_E_CONSOLE_WORKERS": "3", "DRILL_PART_N_JAVA_GB": "7.5"}):
            e, n = D.part("E-console"), D.part("N-java")
        self.assertEqual((e.workers, e.threads, e.gb), (3, 3.0, 3.0))
        self.assertEqual(n.gb, 7.5)


def _write(root: Path, rel: str, text: str = "") -> None:
    p = root / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(text, encoding="utf-8")


class Membership(unittest.TestCase):
    """Derived from the tests' own marks, ratchets and profiles, on a small tree of its own."""

    def setUp(self):
        self.root = Path(tempfile.mkdtemp(prefix="drill-parts-"))
        self.addCleanup(lambda: __import__("shutil").rmtree(self.root, ignore_errors=True))

    def test_console(self):
        t = "drishti-console/tests/"
        _write(self.root, t + "own-browser-servers.txt", "ceiling: 1\ntest_own_browser.py own: a start-time setting\n")
        files = {
            "test_docs_x.py": "def test_a(): pass\n",
            "test_quick.py": "import pytest\npytestmark = pytest.mark.static\ndef test_a(): pass\n",
            "test_own_browser.py": "import playwright\n",
            "test_snap_browser.py": "from snapshot_pages import run_group\n",
            "test_marked.py": "import pytest\npytestmark = pytest.mark.pristine\n",
            "test_varall_browser.py": "s = lane_stack(f, profile=\"var-all\")\n",
            "test_pair_browser.py": "s = lane_stack(f, profile=\"in-tree\")\n",
            "test_e_browser.py": "import pytest\nfrom playwright.sync_api import Page\n@pytest.mark.serial\ndef test_b(): pass\n@pytest.mark.static\ndef test_c(): pass\n",
            "test_plain.py": "def test_a(): pass\n",
            "test_release_from_other_folder.py": "def test_a(): pass\n",
        }
        for n, text in files.items():
            _write(self.root, t + n, text)
        got = {Path(u.path).name: u.segments for u in D.console_units(self.root)}
        self.assertEqual(got["test_docs_x.py"], {"main": "G"})
        self.assertEqual(got["test_quick.py"], {"static": "G"})
        self.assertEqual(got["test_own_browser.py"], {"main": "O-console"})
        self.assertEqual(got["test_snap_browser.py"], {"main": "E-pristine"})
        self.assertEqual(got["test_marked.py"], {"main": "E-pristine"})
        self.assertEqual(got["test_varall_browser.py"], {"main": "V-console"})
        self.assertEqual(got["test_pair_browser.py"], {"main": "P-console"})
        self.assertEqual(got["test_e_browser.py"], {"static": "G", "main": "E-console", "serial": "X-console"})
        self.assertEqual(got["test_plain.py"], {"main": "N-console"})
        self.assertEqual(got["test_release_from_other_folder.py"], {"main": "O-anywhere"})

    def test_tools(self):
        _write(self.root, "tools/test_own_tool_servers.py", 'OWN = {"test_launch.py": "the start is the test"}\nCEILING = 1\n')
        _write(self.root, "tools/drillkit/lake-writers.txt", "# x\ntools/lake/test_build.py a build\ntools/loaders/tests a load\n")
        _write(self.root, "tools/test_launch.py")
        _write(self.root, "tools/lake/test_build.py")
        _write(self.root, "tools/loaders/tests/test_feeds.py")
        _write(self.root, "tools/test_cli.py")
        _write(self.root, "tools/.venv/lib/test_vendored.py")
        _write(self.root, "compute/drishti-compute/src/test/python/test_sdk.py")
        got = {u.path: u.segments for u in D.tools_units(self.root)}
        self.assertEqual(got["tools/test_own_tool_servers.py"], {"main": "N-tools"})
        self.assertEqual(got["tools/test_launch.py"], {"main": "O-tools"})
        self.assertEqual(got["tools/lake/test_build.py"], {"main": "L-tools"})
        self.assertEqual(got["tools/loaders/tests"], {"main": "L-tools"})
        self.assertEqual(got["tools/test_cli.py"], {"main": "N-tools"})
        self.assertEqual(got["compute/drishti-compute/src/test/python"], {"main": "N-tools"})
        self.assertNotIn("tools/loaders/tests/test_feeds.py", got)
        self.assertFalse(any(".venv" in p for p in got))
        _write(self.root, "tools/drillkit/lake-writers.txt", "tools/gone/test_x.py stale\n")
        self.assertTrue(any("stale" in b for b in D.problems(D.tools_units(self.root), self.root, tracked=[])))

    def test_java(self):
        _write(self.root, "pom.xml", "<modules><module>kernel/a</module><module>testing/drishti-it</module><module>testing/drishti-modules-it</module></modules>")
        for m in ("kernel/a", "testing/drishti-it", "testing/drishti-modules-it"):
            _write(self.root, f"{m}/pom.xml", "<project/>")
        _write(self.root, "testing/drishti-it/src/test/resources/own-test-servers.txt",
               "x/OwnTest.java  start-time setting: one\nx/SlowTest.java  timing: measures alone\n")
        it = "testing/drishti-modules-it/src/test/java/it/"
        _write(self.root, "kernel/a/src/test/java/AUnitTest.java", "class AUnitTest {}")
        _write(self.root, "kernel/a/src/test/java/HitTest.java", "class HitTest {\n @org.junit.jupiter.api.Tag(\"timing\") void t() {}\n}")
        _write(self.root, "kernel/a/src/test/java/TokenScopeGuardTest.java", "class TokenScopeGuardTest {}")
        _write(self.root, "kernel/a/src/test/java/KafkaTest.java", "import org.testcontainers.Container;\nclass KafkaTest {}")
        _write(self.root, "testing/drishti-it/src/test/java/RuleTest.java", "class RuleTest {}")
        _write(self.root, it + "SideBySide.java", "class SideBySide { Object s = shared(Profile.IN_TREE); Object o = shared(Profile.OPEN); }")
        _write(self.root, it + "PairTest.java", "class PairTest { SideBySide s; }")
        _write(self.root, it + "GoldenTest.java", "class GoldenTest { Object o = shared(Profile.OPEN); }")
        _write(self.root, it + "OwnTest.java", "class OwnTest {}")
        _write(self.root, it + "SlowTest.java", "@org.junit.jupiter.api.Tag(\"timing\")\nclass SlowTest {}")
        _write(self.root, it + "RulesOnlyTest.java", "class RulesOnlyTest {}")
        got = {Path(u.path).stem: u.segments for u in D.java_units(self.root)}
        self.assertEqual(got["AUnitTest"], {"main": "N-java"})
        self.assertEqual(got["HitTest"], {"timing": "T-java", "main": "N-java"})
        self.assertEqual(got["TokenScopeGuardTest"], {"main": "G"})
        self.assertEqual(got["KafkaTest"], {"main": "C-containers"})
        self.assertEqual(got["RuleTest"], {"main": "G"})
        self.assertEqual(got["PairTest"], {"main": "P-java"})
        self.assertEqual(got["GoldenTest"], {"main": "E-java"})
        self.assertEqual(got["OwnTest"], {"main": "O-java"})
        self.assertEqual(got["SlowTest"], {"timing": "T-java"})
        self.assertEqual(got["RulesOnlyTest"], {"main": "N-java"})
        units = D.java_units(self.root)
        self.assertEqual(D.java_runs("N-java", units, self.root),
                         [("!testing/drishti-modules-it,!testing/drishti-it", "-", "KafkaTest,TokenScopeGuardTest"),
                          ("testing/drishti-modules-it", "RulesOnlyTest", "-")])
        self.assertEqual(D.java_runs("T-java", units, self.root), [("!testing/drishti-modules-it", "-", "-"), ("testing/drishti-modules-it", "SlowTest", "-")])
        self.assertEqual(D.java_runs("P-java", units, self.root), [("testing/drishti-modules-it", "PairTest", "-")])


def _parts(*names):
    return {n: D.BY_NAME[n] for n in names}


class Admission(unittest.TestCase):
    OWNER = (2.0, 8.0)

    def decide(self, status, monitor=None, cap=(22.0, 40.0)):
        return A.decide(_parts(*status), status, monitor or {}, self.OWNER, cap, list(status))

    def test_ready_parts_start_by_priority_while_they_fit(self):
        st = {"E-pristine": "pending", "E-console": "pending", "P-java": "pending", "N-java": "pending", "N-console": "pending"}
        got = self.decide(st)
        starts = [w for a, w in got if a == "start"]
        self.assertEqual(starts[0], "E-pristine")
        self.assertNotIn("E-console", starts)           # after E-pristine
        self.assertNotIn("N-console", starts)           # a filler leaves the room E-console will need

    def test_a_filler_starts_once_no_eop_part_waits(self):
        st = {"E-console": "ended", "E-pristine": "ended", "N-console": "pending"}
        self.assertEqual(self.decide(st), [("start", "N-console")])

    def test_a_filler_never_takes_the_room_of_a_waiting_part(self):
        st = {"E-pristine": "running", "E-console": "pending", "N-console": "pending"}
        self.assertEqual("wait", self.decide(st, cap=(17.0, 40.0))[0][0])

    def test_a_lower_part_leaves_room_for_a_higher_blocked_one(self):
        st = {"N-java": "running", "E-console": "pending", "O-anywhere": "pending"}
        # E-console (6) does not fit beside N-java in 16 threads; O-anywhere (2) would, but takes room E-console waits for
        self.assertEqual("wait", self.decide(st, cap=(16.0, 40.0))[0][0])

    def test_the_exclusive_part_runs_alone_and_last(self):
        self.assertEqual("wait", self.decide({"T-java": "pending", "N-java": "running"})[0][0])
        self.assertEqual([("start", "T-java")], self.decide({"T-java": "pending", "N-java": "ended"}))

    def test_closed_admission_and_the_free_floor(self):
        self.assertEqual("wait", self.decide({"N-java": "pending"}, {"admit": False, "reason": "load"})[0][0])
        self.assertEqual("wait", self.decide({"N-java": "pending"}, {"avail_gb": 13.0})[0][0])
        self.assertEqual([("start", "N-java")], self.decide({"N-java": "pending"}, {"avail_gb": 30.0}))

    def test_shed_stops_the_lowest_never_the_only_part(self):
        st = {"E-console": "running", "N-console": "running", "P-java": "running"}
        self.assertEqual([("shed", "N-console")], self.decide(st, {"shed": True}))
        self.assertEqual("wait", self.decide({"E-console": "running"}, {"shed": True, "admit": False})[0][0])

    def test_done(self):
        self.assertEqual([("done", "")], self.decide({"N-java": "ended", "T-java": "ended"}))

    def test_servers_are_held_while_a_part_needs_them(self):
        self.assertEqual(A.held_servers(_parts("E-console", "V-console"), {"E-console": "ended", "V-console": "pending"}), ["S2"])
        self.assertEqual(A.held_servers(_parts("O-java"), {"O-java": "ended"}), [])

    def test_the_loop_runs_dry(self):
        d = Path(tempfile.mkdtemp(prefix="drill-dry-"))
        self.addCleanup(lambda: __import__("shutil").rmtree(d, ignore_errors=True))
        r = subprocess.run(["bash", "tools/drillkit/admission.sh", "--dry", "--parts", "O-tools,L-tools", "--scale", "900", "--dir", str(d),
                            "--ignore-load"], cwd=ROOT, capture_output=True, text=True, timeout=120, env={**os.environ, "ADMIT_EVERY": "1"})
        self.assertEqual(0, r.returncode, r.stdout + r.stderr)
        self.assertIn("L-tools started", r.stdout)
        self.assertIn("O-tools ended: 0", r.stdout)
        self.assertEqual("0", (d / "L-tools.rc").read_text().strip())

    def test_drill_dry_run_prints_the_pre_check_verdicts_and_finishes_in_seconds(self):
        import time
        t = time.time()
        r = subprocess.run(["bash", "tools/drill.sh", "--dry-run", "--lanes=tools"], cwd=ROOT, capture_output=True, text=True, timeout=120,
                           env={**os.environ, "DRILL_DRY_SCALE": "3000"})
        self.assertEqual(0, r.returncode, r.stdout + r.stderr)
        for what in ("maven.config revision", "maven repository", "lake cache", "wheel on PYTHONPATH", "risk home"):
            self.assertIn("dry pre-check: " + what, r.stdout)
        self.assertLess(time.time() - t, 60)


class Budget(unittest.TestCase):
    def test_the_design_plan_fits_and_an_over_plan_is_refused(self):
        ps = [p for p in D.parts() if p.admitted and p.name not in ("P-console", "V-console")]
        for row in P.window_budget(ps, P.OWNER_FLOOR):
            self.assertLessEqual(row["threads"], P.MAX_THREADS, row)
            self.assertLessEqual(row["gb"], P.MAX_GB, row)
        w4 = P.window_budget(ps, P.OWNER_FLOOR)[-1]
        self.assertEqual((w4["parts"], w4["servers"]), (["T-java"], []))
        with mock.patch.dict(os.environ, {"DRILL_MAX_GB": "20"}), mock.patch.object(P, "owner_cost", return_value=(2.0, 8.0, 5.0)):
            self.assertEqual(1, P.cmd_windows(type("A", (), {"parts": ",".join(p.name for p in ps)})()))

    def test_the_owner_is_counted_at_least_at_its_floor(self):
        self.assertEqual(P.owner_cost(3.0)[:2], (2.0, 8.0))
        self.assertEqual(P.owner_cost(9.6)[:2], (2.0, 10))


class Monitor(unittest.TestCase):
    def test_stop_rules(self):
        calm = [(t, 10.0, 30.0) for t in range(0, 400, 5)]
        self.assertEqual(M.stop_rules(calm)["admit"], True)
        busy = [(t, 27.0, 30.0) for t in range(0, 200, 5)]
        self.assertFalse(M.stop_rules(busy)["admit"])
        self.assertFalse(M.stop_rules(busy)["shed"])
        self.assertTrue(M.stop_rules([(t, 27.0, 30.0) for t in range(0, 100, 5)])["admit"])     # not 3 minutes yet
        self.assertTrue(M.stop_rules([(t, 33.0, 30.0) for t in range(0, 320, 5)])["shed"])
        self.assertTrue(M.stop_rules([(0, 1.0, 7.0)])["shed"])
        self.assertFalse(M.stop_rules([(0, 1.0, 11.0)])["admit"])

    def test_the_jvm_rule_names_the_part_that_started_the_extra(self):
        # pid: (ppid, args, rss, pgid, ticks, start)
        jar = "java -jar drishti-server-exec.jar"
        procs = {10: (1, "bash", 0, 10, 0, 1), 11: (10, "pytest", 0, 10, 0, 2), 20: (1, "bash", 0, 20, 0, 1)}
        jvms = []
        for i, (ppid, start) in enumerate(((1, 3), (1, 4), (1, 5), (1, 6), (1, 7), (11, 8)), start=100):
            procs[i] = (ppid, jar, 0, i, 0, start)
            jvms.append(i)
        self.assertEqual(M.jvm_rule(procs, jvms, {10: "O-console", 20: "E-console"}), {"O-console": 105})
        self.assertEqual(M.jvm_rule(procs, jvms[:5], {10: "O-console"}), {})

    def test_a_sample_has_load_and_cpu(self):
        ticks = {}
        M.sample(os.getpid(), ticks=ticks)
        row = M.sample(os.getpid(), ticks=ticks)
        self.assertIn("load1", row)
        self.assertIn("pytest_cpu", row)


class OrphanLaneServers(unittest.TestCase):
    """Item 24: the drill monitor reaps a lane server whose registry folder is gone."""

    def test_idle_watched_servers_are_found_and_reaped(self):
        """Item 34: a watched server whose registry folder exists is handed to ``reap_idle`` (it decides: no attached process, starter gone)."""
        d = Path(tempfile.mkdtemp(prefix="idle-lane-"))
        procs = {1: (0, f"python lane_servers.py watch {d}", 0, 1, 0, 0), 2: (0, "python lane_servers.py watch /no/such/dir", 0, 2, 0, 0)}
        try:
            self.assertEqual(M.idle_lane_server_dirs(procs), [d])
            self.assertEqual(M.reap_idle_servers(procs, reap=lambda p: p == d), [d])
            self.assertEqual(M.reap_idle_servers(procs, reap=lambda p: False), [])
        finally:
            d.rmdir()

    def test_reaped_when_the_registry_folder_is_gone(self):
        import shutil
        import time
        root = Path(tempfile.mkdtemp(prefix="orphan-lane-"))
        self.addCleanup(lambda: shutil.rmtree(root, ignore_errors=True))
        work, other = root / "servers" / "k" / "work-0", root / "kept" / "work-0"
        work.mkdir(parents=True)
        other.mkdir(parents=True)
        gone = subprocess.Popen(["sleep", "300"], cwd=work, start_new_session=True)
        kept = subprocess.Popen(["sleep", "300"], cwd=other, start_new_session=True)
        self.addCleanup(lambda: [p.kill() for p in (gone, kept)])
        shutil.rmtree(root / "servers")
        procs = M.processes_full()
        self.assertEqual([p for p in M.orphan_lane_servers(procs) if p in (gone.pid, kept.pid)], [gone.pid])
        self.assertEqual([p for p in M.reap_orphans(procs) if p in (gone.pid, kept.pid)], [gone.pid])
        self.assertIsNotNone(gone.wait(timeout=10))
        time.sleep(0.2)   # wait-ok: a beat for the kept one to show it was not touched
        self.assertIsNone(kept.poll())


class SetupStreak(unittest.TestCase):
    def test_three_setup_errors_in_a_row_write_the_abort(self):
        d = Path(tempfile.mkdtemp(prefix="drill-streak-"))
        self.addCleanup(lambda: __import__("shutil").rmtree(d, ignore_errors=True))
        rep = lambda when, outcome, n="t.py::a": type("R", (), {"when": when, "outcome": outcome, "nodeid": n})()   # noqa: E731
        with mock.patch.dict(os.environ, {"DRILL_SETUP_ERRORS_MAX": "3", "DRILL_ABORT_FILE": str(d / "x.abort")}), \
                mock.patch.dict(T._streak, {"n": 0, "tripped": False}):
            self.assertFalse(T.setup_streak(rep("setup", "failed")))
            self.assertFalse(T.setup_streak(rep("setup", "failed")))
            self.assertFalse(T.setup_streak(rep("call", "passed")))           # a test that ran resets the count
            for _ in range(2):
                self.assertFalse(T.setup_streak(rep("setup", "failed")))
            self.assertTrue(T.setup_streak(rep("setup", "failed", "t.py::z")))
        self.assertIn("t.py::z", (d / "x.abort").read_text())


class Lanes(unittest.TestCase):
    def test_parts_by_name_or_lane(self):
        self.assertEqual(L.select_parts(["java21"]), [p.name for p in D.parts() if p.admitted and p.lane in ("java-core", "java-it")])
        self.assertEqual(L.select_parts(["N-tools", "other"]), ["N-console", "N-tools"])
        with self.assertRaises(ValueError):
            L.select_parts(["nope"])

    def test_a_fix_reaches_a_part_through_its_lane(self):
        names = tuple(p.name for p in D.parts() if p.admitted)
        state = {n: {"passed_at": "a" * 40} for n in names}
        got = L.fix_lanes(state, diff=lambda b, h: ["drishti-console/tests/test_x_browser.py"], ancestor=lambda c, h: True,
                          reach=lambda b, h: None, units=names, lane_of=L.part_lane)
        self.assertEqual(set(got), {p.name for p in D.parts() if p.admitted and p.lane in ("browser", "other")})

    def test_pins_name_what_changed(self):
        self.assertEqual(D.pin_changes({"head": "a" * 40, "jar": "b", "lake": "c"}, {"head": "a" * 40, "jar": "x", "lake": "c"}), ["jar b -> x"])


class DrillScript(unittest.TestCase):
    def test_drill_sh_runs_the_parts_through_the_admission(self):
        s = (ROOT / "tools" / "drill.sh").read_text(encoding="utf-8")
        for needle in (". tools/drillkit/admission.sh", "admit_parts \"$PARTS_DIR\"", "drill_monitor.py guard", "pins write",
                       "warm_server auth", "REFUSED at the gate: part", "windows --parts", "fix --parts"):
            self.assertIn(needle, s)
        self.assertEqual(0, subprocess.run(["bash", "-n", "tools/drill.sh"], cwd=ROOT).returncode)
        self.assertEqual(0, subprocess.run(["bash", "-n", "tools/drillkit/admission.sh"], cwd=ROOT).returncode)


if __name__ == "__main__":
    unittest.main()

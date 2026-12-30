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


"""The drill's pre-flight (drill_preflight.py): refusals name what they found, cleaning takes only what it should, the sizing refuses."""
import fcntl
import os
import subprocess
import sys
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).parent))
for k in [k for k in os.environ if k.startswith("DRILL_")]:   # tooling tests never read the operator's run overrides
    os.environ.pop(k)
import drill_admit as A  # noqa: E402
import drill_journal as J  # noqa: E402
import drill_parts as D  # noqa: E402
import drill_plan as P  # noqa: E402
import drill_preflight as F  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
JAVA = "/usr/lib/jvm/java-25/bin/java -Xmx1g -jar some-lane-build.jar"


def proc(args, ppid=1):
    return (ppid, args, 0, 1, 0, 1)


class Refusals(unittest.TestCase):
    def test_a_foreign_jvm_is_named_but_not_the_owners_stack_nor_the_drills_own_tree(self):
        procs = {100: proc(JAVA), 101: proc(JAVA), 102: proc(JAVA), 103: proc("bash"), 104: proc("java -jar /x/idea/lib/app.jar")}
        with mock.patch.object(F, "in_container", return_value=False):
            self.assertEqual([p for p, _ in F.foreign_jvms(procs, owner={101}, mine={102})], [100])
            msg = F.check_jvms(procs, {101}, {102})
        self.assertEqual(len(msg), 1)
        self.assertIn("pid 100", msg[0])
        self.assertIn("exact PID", msg[0])
        self.assertEqual(F.check_jvms(procs, {100, 101, 102}, set()), [])

    def test_container_jvms_are_not_foreign(self):
        with mock.patch.object(F, "in_container", return_value=True):
            self.assertEqual(F.foreign_jvms({100: proc(JAVA)}, set(), set()), [])

    def test_the_launcher_and_its_ancestors_and_children_are_its_own(self):
        procs = {10: proc("bash", 1), 20: proc("bash drill.sh", 10), 30: proc(JAVA, 20), 40: proc(JAVA, 1)}
        self.assertEqual(F.own_tree(procs, 20), {10, 20, 30})

    def test_a_held_heavy_slot_refuses_and_a_free_one_does_not(self):
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            for n in (1, 2):
                (Path(d) / f"heavy-{n}.lock").write_text("")
            self.assertEqual(F.check_heavy(d), [])
            with open(Path(d) / "heavy-2.lock", "a") as held:
                fcntl.flock(held, fcntl.LOCK_EX)
                msg = F.check_heavy(d)
            self.assertEqual(len(msg), 1)
            self.assertIn("heavy-2", msg[0])
            self.assertEqual(F.check_heavy(d), [])

    def test_a_slot_held_by_an_ancestor_of_the_drill_is_not_foreign(self):
        # B03: drill.sh started inside a heavy.sh job refused itself ("a heavy.sh job holds heavy-1")
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            (Path(d) / "heavy-1.lock").write_text("")
            (Path(d) / "heavy-1.owner").write_text("10 1797333550 bash drill.sh\n")
            with open(Path(d) / "heavy-1.lock", "a") as held:
                fcntl.flock(held, fcntl.LOCK_EX)
                self.assertEqual(F.check_heavy(d, own={5, 10, 20}), [])
                self.assertEqual(len(F.check_heavy(d, own={5, 20})), 1)
                self.assertEqual(len(F.check_heavy(d)), 1)

    def test_a_slot_held_by_a_sibling_in_the_drills_own_unit_is_not_foreign(self):
        # i11 drill red 1: a heavy.sh job of the same drill unit (not an ancestor) held a slot and the pre-flight refused its own drill
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            proc = Path(d) / "proc"
            for pid, cg in ((10, "i11-drill.service"), (11, "i11-drill.service"), (12, "other.service"), (13, "session-3.scope"), (14, "session-3.scope")):
                (proc / str(pid)).mkdir(parents=True)
                (proc / str(pid) / "cgroup").write_text(f"0::/user.slice/user-1000.slice/user@1000.service/app.slice/{cg}\n")
            self.assertEqual(F.unit_pids(10, str(proc)), {10, 11})
            self.assertEqual(F.unit_pids(13, str(proc)), {13})         # a login session is every lane, not one drill
            locks = Path(d) / "locks"
            locks.mkdir()
            (locks / "heavy-1.lock").write_text("")
            (locks / "heavy-1.owner").write_text("11 1797333550 bash heavy job\n")
            with open(locks / "heavy-1.lock", "a") as held:
                fcntl.flock(held, fcntl.LOCK_EX)
                self.assertEqual(F.check_heavy(str(locks), own={10} | F.unit_pids(10, str(proc))), [])
                self.assertEqual(len(F.check_heavy(str(locks), own={10})), 1)      # an ancestor-only set still refuses (the old behaviour)

    def test_the_indexer_must_be_masked_and_not_running(self):
        def ctl(enabled, active):
            return lambda *a: (0, enabled if a[0] == "is-enabled" else active)
        self.assertEqual(F.check_indexer(False, ctl=ctl("masked-runtime", "inactive")), [])
        self.assertEqual(F.check_indexer(False, ctl=ctl("masked", "inactive")), [])
        for enabled, active in (("enabled", "active"), ("static", "inactive"), ("masked", "active")):
            msg = F.check_indexer(False, ctl=ctl(enabled, active))
            self.assertEqual(len(msg), 1, (enabled, active))
            self.assertIn("mask --runtime", msg[0])
            self.assertIn("DRILL_MASK_INDEXER=1", msg[0])
        self.assertEqual(F.check_indexer(True, ctl=ctl("enabled", "active")), [])       # the drill masks it itself
        self.assertEqual(F.check_indexer(False, ctl=ctl("", "inactive")), [])            # a machine without the indexer

    def test_masking_runs_the_runtime_mask_only_when_needed(self):
        calls = []

        def ctl(*a):
            calls.append(a)
            return 0, {"is-enabled": "enabled", "is-active": "active"}.get(a[0], "")
        self.assertTrue(F.mask_indexer(ctl=ctl))
        self.assertIn(("mask", "--runtime", "--now", F.INDEXER_UNIT), calls)
        calls.clear()
        self.assertFalse(F.mask_indexer(ctl=lambda *a: (0, "masked-runtime" if a[0] == "is-enabled" else "inactive")))


class Cleaning(unittest.TestCase):
    def setUp(self):
        import tempfile
        self._t = tempfile.TemporaryDirectory()
        self.addCleanup(self._t.cleanup)
        self.base = Path(self._t.name)

    def test_part_scratch_folders_in_data_tmp_are_removed_and_the_rest_kept(self):
        tmp = self.base / "tree" / "data" / "tmp"
        for n in ("dropin-ab12", "anywhere-x9", "lake-cache", "maven", "drill", "stale-1"):
            (tmp / n).mkdir(parents=True)
        (tmp / "dropin-file").write_text("x")
        self.assertEqual([p.name for p in F.leftover_tmp(tmp)], ["anywhere-x9", "dropin-ab12"])
        lines = F.clean(self.base / "tree", {})
        self.assertEqual(len(lines), 2)
        self.assertEqual(sorted(p.name for p in tmp.iterdir()), ["drill", "dropin-file", "lake-cache", "maven", "stale-1"])

    def test_the_lane_tmp_of_this_tree_goes_when_no_process_uses_it_and_other_trees_stay(self):
        tree = self.base / "i9f-tools"
        tree.mkdir()
        mine, other = self.base / "drishti-test-tmp-i9f-tools", self.base / "drishti-test-tmp-i9a-c20"
        for d in (mine, other):
            (d / "x").mkdir(parents=True)
        self.assertEqual(F.lane_tmp(tree, {})[1], [])
        busy = {5: proc(f"java -Djava.io.tmpdir={mine}/x -jar a.jar")}
        self.assertEqual(F.lane_tmp(tree, busy), ([], [mine]))
        F.clean(tree, {})
        self.assertFalse(mine.exists())
        self.assertTrue(other.exists())

    def test_untracked_dev_leftovers_go_and_tracked_ones_stay(self):
        tree = self.base / "t"
        v = tree / "vendor/drishti-elements"
        for n in ("3.6.0", "3.7.0-dev"):
            (v / n).mkdir(parents=True)
            (v / n / "f.js").write_text("x")
        env = {**os.environ, "GIT_CONFIG_GLOBAL": "/dev/null"}
        for c in (["init", "-q"], ["add", "vendor/drishti-elements/3.6.0"],
                  ["-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "x"]):
            subprocess.run(["git", "-C", str(tree), *c], check=True, env=env, capture_output=True)
        self.assertEqual([p.name for p in F.vendored_leftovers(tree)], ["3.7.0-dev"])
        (v / "3.8.0-dev").mkdir()
        subprocess.run(["git", "-C", str(tree), "add", "-f", str(v / "3.6.0")], env=env, capture_output=True)
        F.clean(tree, {})
        self.assertEqual(sorted(p.name for p in v.iterdir()), ["3.6.0"])

    def test_a_tree_without_git_judges_no_vendored_folder(self):
        tree = self.base / "copy"
        (tree / "drishti-console/web/static/render/3.6.0-dev").mkdir(parents=True)
        self.assertEqual(F.vendored_leftovers(tree), [])

    def test_a_dry_run_removes_nothing(self):
        tmp = self.base / "tree" / "data" / "tmp" / "dropin-1"
        tmp.mkdir(parents=True)
        self.assertTrue(F.clean(self.base / "tree", {}, dry=True)[0].startswith("would remove"))
        self.assertTrue(tmp.exists())

    def test_run_cleans_nothing_while_it_refuses(self):
        tmp = self.base / "tree" / "data" / "tmp" / "dropin-1"
        tmp.mkdir(parents=True)
        with mock.patch.object(F, "in_container", return_value=False):
            bad = F.run(self.base / "tree", 999999, False, False, procs={100: proc(JAVA)}, owner=set())
        self.assertTrue(bad)
        self.assertTrue(tmp.exists())


class Wiring(unittest.TestCase):
    def test_drill_sh_runs_the_preflight_and_unmasks_at_exit(self):
        sh = (ROOT / "tools" / "drill.sh").read_text()
        self.assertIn("drill_preflight.py run --drill-pid", sh)
        self.assertIn("drill_preflight.py unmask", sh)
        self.assertIn("--mask-indexer", sh)
        self.assertIn("drill_journal.py\" status", sh.replace("$JOURNAL_PY", "drill_journal.py"))

    def test_a_guard_reads_only_tracked_files(self):
        guard = (ROOT / "kernel/drishti-server/src/test/java/com/ash/drishtiplatform/framework/server/TestPathsGuardTest.java").read_text()
        self.assertIn("TrackedFiles.withSuffix", guard)
        self.assertNotIn("Files.walk(REPO)", guard)


class Sizing(unittest.TestCase):
    def test_the_caps_are_the_measured_ones(self):
        self.assertEqual((P.MAX_THREADS, P.MAX_JVMS_BROWSER, P.MAX_JVMS), (20.0, 5, 6))

    def test_a_browser_window_over_five_server_jvms_is_refused(self):
        ps = [p for p in D.parts() if p.admitted and p.name in ("E-console", "O-console", "P-java")]
        row = [r for r in P.window_budget(ps, P.OWNER_FLOOR) if r["window"] == "W2"][0]
        self.assertEqual((row["jvms"], row["jvm_limit"], row["browser"]), (5, 5, True))
        with mock.patch.dict(P.JVMS, {"own": 4}):
            row = [r for r in P.window_budget(ps, P.OWNER_FLOOR) if r["window"] == "W2"][0]
        self.assertGreater(row["jvms"], row["jvm_limit"])
        with mock.patch.dict(P.JVMS, {"own": 4}), mock.patch.object(P, "owner_cost", return_value=(2.0, 8.0, 5.0)):
            self.assertEqual(1, P.cmd_windows(type("A", (), {"parts": "E-console,O-console,P-java"})()))

    def test_a_window_without_browser_parts_may_hold_six(self):
        self.assertEqual(P.jvm_limit(False), 6)
        self.assertEqual(P.jvm_limit(True), 5)

    def test_the_default_plan_fits(self):
        ps = [p for p in D.parts() if p.admitted and p.name not in ("P-console", "V-console")]   # the two with no members
        for row in P.window_budget(ps, P.OWNER_FLOOR):
            self.assertLessEqual(row["jvms"], row["jvm_limit"], row)
            self.assertLessEqual(row["threads"], P.MAX_THREADS, row)


class ShedRetry(unittest.TestCase):
    def test_a_shed_part_waits_behind_the_parts_not_shed(self):
        names = ("E-console", "N-java-1")
        parts = {n: D.BY_NAME[n] for n in names}
        status = {n: "pending" for n in names}
        big = (20.0, 40.0)
        plain = A.decide(parts, status, {}, (2.0, 8.0), big, None)
        shed = A.decide(parts, status, {}, (2.0, 8.0), big, None, {"E-console": 1})
        self.assertEqual([w for _, w in plain], ["E-console", "N-java-1"])     # priority first
        self.assertEqual([w for _, w in shed], ["N-java-1", "E-console"])      # the shed one after the others
        again = A.decide(parts, {"E-console": "pending", "N-java-1": "ended"}, {}, (2.0, 8.0), big, None, {"E-console": 1})
        self.assertEqual(again, [("start", "E-console")])

    def test_sheds_are_read_from_the_parts_folder(self):
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            (Path(d) / "E-console.shed").write_text("2\n")
            self.assertEqual(A.read_sheds(Path(d)), {"E-console": 2})

    def test_admission_gives_up_only_after_the_maximum(self):
        sh = (ROOT / "tools/drillkit/admission.sh").read_text()
        self.assertIn("ADMIT_SHED_MAX:-3", sh)
        self.assertNotIn("n >= 2", sh)


class JournalStatus(unittest.TestCase):
    def test_zero_lines_is_a_full_run_whatever_the_flag(self):
        for resume in (False, True):
            self.assertIn("EFFECTIVELY A FULL RUN", J.status_line([], "abc", resume))
        other = [{"commit": "old", "outcome": "passed"}]
        self.assertIn("EFFECTIVELY A FULL RUN", J.status_line(other, "abc", True))

    def test_lines_without_resume_skip_nothing_and_with_resume_skip_them(self):
        recs = [{"commit": "abc", "outcome": "passed"}, {"commit": "abc", "outcome": "failed"}]
        self.assertIn("nothing is skipped", J.status_line(recs, "abc", False))
        self.assertIn("1 passed tests at this commit are skipped: this is a RESUME", J.status_line(recs, "abc", True))


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

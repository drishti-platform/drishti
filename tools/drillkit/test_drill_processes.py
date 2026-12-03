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
"""The drill's scripts and the drill monitor's reaping of a lane server whose registry folder is gone, with real child processes (tools/drillkit/drill_monitor.py). Not a
quick file check: it starts processes, so it is not marked static and runs in the tools lane (TEST_HARNESS.md, rule 11)."""
from __future__ import annotations

import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import drill_monitor as M  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]


class OrphanLaneServersWithProcesses(unittest.TestCase):
    """Item 24: the drill monitor reaps a lane server whose registry folder is gone."""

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


class AdmissionLoop(unittest.TestCase):
    """The admission loop and the drill's dry run, through bash."""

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


class DrillScript(unittest.TestCase):
    def test_drill_sh_runs_the_parts_through_the_admission(self):
        s = (ROOT / "tools" / "drill.sh").read_text(encoding="utf-8")
        for needle in (". tools/drillkit/admission.sh", "admit_parts \"$PARTS_DIR\"", "drill_monitor.py guard", "pins write",
                       "warm_server auth", "REFUSED at the gate: part", "windows --parts", "fix --parts"):
            self.assertIn(needle, s)
        self.assertEqual(0, subprocess.run(["bash", "-n", "tools/drill.sh"], cwd=ROOT).returncode)
        self.assertEqual(0, subprocess.run(["bash", "-n", "tools/drillkit/admission.sh"], cwd=ROOT).returncode)

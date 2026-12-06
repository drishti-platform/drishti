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
import threading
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
        d = Path(tempfile.mkdtemp(prefix="drill-dry-env-"))
        self.addCleanup(lambda: __import__("shutil").rmtree(d, ignore_errors=True))
        # the drill takes every folder from the environment only (tools/drill-i9b.env names none): give it folders of its own
        env = {"DRISHTI_RISK_HOME": "risk", "DRISHTI_ENGINES_HOME": "engines", "DRISHTI_LOCAL_MAVEN_REPO": "m2", "DRISHTI_TOOLS_HOME": "tools",
               "DRISHTI_ENGINE_REPO": "engine", "DRISHTI_LAKE_CACHE": "lakecache", "PLAYWRIGHT_BROWSERS_PATH": "browsers", "DRILL_PYOVERLAY": "pyoverlay"}
        for k, v in env.items():
            (d / v).mkdir()
            env[k] = str(d / v)
        r = subprocess.run(["bash", "tools/drill.sh", "--dry-run", "--lanes=tools"], cwd=ROOT, capture_output=True, text=True, timeout=120,
                           env={**os.environ, **env, "DRILL_PORT_LOCK": str(d / "port.lock"), "DRILL_DRY_SCALE": "3000"})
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


class StopRulesKeepTheirFolder(unittest.TestCase):
    """T1: reaping an idle lane server must not move monitor.json out of the parts folder."""

    def test_monitor_json_stays_in_the_parts_folder_after_a_reap(self):
        import argparse
        import shutil
        d = Path(tempfile.mkdtemp(prefix="guard-"))
        server = d / "servers" / "k"
        self.addCleanup(lambda: shutil.rmtree(d, ignore_errors=True))
        drill = subprocess.Popen(["sleep", "60"])
        self.addCleanup(drill.kill)
        saved = (M.reap_idle_servers, M.reap_orphans, M.time.sleep)
        self.addCleanup(lambda: (setattr(M, "reap_idle_servers", saved[0]), setattr(M, "reap_orphans", saved[1]), setattr(M.time, "sleep", saved[2])))
        M.reap_idle_servers = lambda procs, reap=None: [server]
        M.reap_orphans = lambda procs: []
        me = threading.get_ident()   # M.time is the process-wide time module: under xdist other threads sleep too, and must not end the fake drill early

        def nap(s):
            if threading.get_ident() == me:
                drill.kill()
                drill.wait()
            else:
                saved[2](s)
        M.time.sleep = nap
        a = argparse.Namespace(dir=str(d / "parts"), out=str(d / "m.csv"), drill_pid=drill.pid, roots="", every=0.01, jvm_limit=10,
                               owner_ports="1")
        M.cmd_guard(a)
        self.assertTrue((d / "parts" / "monitor.json").is_file())
        self.assertFalse(server.exists() and (server / "monitor.json").exists())


class StopGroupReachesTimeoutChild(unittest.TestCase):
    """T2: admit_stop_group stops the groups of descendants (GNU timeout runs its child in a group of its own)."""

    def test_a_part_running_under_timeout_is_stopped(self):
        import time
        d = Path(tempfile.mkdtemp(prefix="stopgroup-"))
        self.addCleanup(lambda: __import__("shutil").rmtree(d, ignore_errors=True))
        marker = f"drill-stop-test-{os.getpid()}"
        script = (f". tools/drillkit/admission.sh; set -m; "
                  f"( exec -a part bash -c 'timeout 60 sleep 61.{os.getpid() % 1000}' ) & g=$!; set +m; sleep 1; "
                  f"admit_stop_group $g; echo done")
        r = subprocess.run(["bash", "-c", script], cwd=ROOT, capture_output=True, text=True, timeout=60)
        self.assertIn("done", r.stdout, r.stdout + r.stderr)
        time.sleep(0.3)   # wait-ok: a beat for the kernel to reap
        left = subprocess.run(["pgrep", "-f", f"sleep 61.{os.getpid() % 1000}"], capture_output=True, text=True).stdout.split()
        for p in left:
            os.kill(int(p), 9)
        self.assertEqual([], left)


class OnlyTheServerIsAServerJvm(unittest.TestCase):
    """Loader, reader and CLI JVMs run from the same exec jar; the one-server-per-lane guard must not count them."""
    JAR = "kernel/drishti-server/target/drishti-server-2.9.11-exec.jar"
    JAVA = "/usr/lib/jvm/java-21/bin/java"

    def kind(self, tail: str) -> str:
        return M.classify(f"{self.JAVA} {tail}")

    def test_a_real_server_counts(self):
        self.assertEqual("server_jvm", self.kind(f"-Xmx768m -jar {self.JAR} --server.port=18480 --drishti.data.dir=/x"))
        self.assertEqual("server_jvm", self.kind(f"-jar {self.JAR}"))

    def test_a_loader_jvm_does_not(self):
        self.assertEqual("other_jvm", self.kind(f"-Xmx4g -Dloader.main=io.x.DrishtiLakeCli -jar {self.JAR} load"))

    def test_a_reader_jvm_does_not(self):
        self.assertEqual("other_jvm", self.kind(f"-Dloader.path=/c -Dloader.main=DeltaInteropRead -jar {self.JAR} /t"))

    def test_a_cli_jvm_does_not(self):
        for sub in ("sutra gen /x", "module verify /x.dmod", "tables list", "resolve --json"):
            self.assertEqual("other_jvm", self.kind(f"-jar {self.JAR} {sub}"), sub)

    def test_the_rule_blames_only_servers(self):
        procs = {1: (0, "x", 0, 7, 0, 1), 2: (0, "x", 0, 7, 0, 2)}
        self.assertEqual({"P": 2}, M.jvm_rule(procs, [1, 2], {7: "P"}, limit=1))


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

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
"""The drill's reused gate, staged lanes and machine-sized workers. ``python3 -m unittest tools/drillkit/test_drill_staging.py``."""
from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import drill_lanes as L  # noqa: E402
import drill_plan as P  # noqa: E402
import gate_marker as G  # noqa: E402

SHA = "a" * 40


class Workers(unittest.TestCase):
    def test_sized_by_the_machine(self):
        self.assertEqual(P.sized_workers(24), (8, 6, 4))
        self.assertEqual(P.sized_workers(8), (2, 2, 2))
        self.assertEqual(P.sized_workers(2), (2, 2, 2))
        self.assertEqual(P.sized_workers(48), (12, 12, 8))


class Staged(unittest.TestCase):
    def test_all_at_once_by_default(self):
        self.assertEqual(L.stage_groups(["java21", "browser", "other"], False), [["browser", "other", "java21"]])

    def test_staged_runs_three_groups(self):
        self.assertEqual(L.stage_groups(["java25", "other", "dropin", "browser", "tools-a", "java21", "containers"], True),
                         [["browser"], ["other", "tools-a", "containers", "dropin"], ["java21", "java25"]])

    def test_staged_leaves_out_an_empty_group(self):
        self.assertEqual(L.stage_groups(["other", "java21"], True), [["other"], ["java21"]])
        self.assertEqual(L.stage_groups(["browser"], True), [["browser"]])
        self.assertEqual(L.stage_groups(["java21", "java25"], True), [["java21", "java25"]])
        self.assertEqual(L.stage_groups([], True), [])


class GateMarker(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix="gate-marker-drill-"))
        self.addCleanup(lambda: __import__("shutil").rmtree(self.tmp, ignore_errors=True))
        self.marker = self.tmp / "drill" / "gate-passed.json"
        (self.tmp / "lib").mkdir()
        (self.tmp / "lib" / "drishti-server-1-exec.jar").write_text("x")
        (self.tmp / "modules").mkdir()
        (self.tmp / "modules" / "a.dmod").write_text("x")

    def check(self, commit=SHA, dirty=()):
        return G.reusable(self.marker, commit, self.tmp, dirty=lambda root: list(dirty))

    def test_no_marker_runs_the_gate(self):
        self.assertFalse(self.check()[0])

    def test_the_same_commit_and_a_clean_tree_skips_the_gate(self):
        G.write(self.marker, SHA)
        ok, why = self.check()
        self.assertTrue(ok, why)
        self.assertIn("passed at", why)

    def test_another_commit_a_dirty_tree_or_a_lost_jar_runs_the_gate(self):
        G.write(self.marker, SHA)
        self.assertFalse(self.check("b" * 40)[0])
        self.assertFalse(self.check(dirty=["pom.xml"])[0])
        (self.tmp / "lib" / "drishti-server-1-exec.jar").unlink()
        self.assertFalse(self.check()[0])
        (self.tmp / "lib" / "drishti-server-1-exec.jar").write_text("x")
        self.assertTrue(self.check()[0])
        (self.tmp / "modules" / "a.dmod").unlink()
        self.assertFalse(self.check()[0])


if __name__ == "__main__":
    unittest.main()

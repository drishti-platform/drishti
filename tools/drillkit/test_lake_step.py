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
"""The one shared lake as a gate step: the CPU budget of a build, no second build, lanes never build. ``python3 -m unittest tools/drillkit/test_lake_step.py``."""
from __future__ import annotations

import os
import sys
import tempfile
import types
import unittest
from pathlib import Path
from unittest import mock

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(ROOT / "tools" / "lake"))
import lake_cache  # noqa: E402

try:
    import demo
except ImportError:      # the lake tools need deltalake/pyarrow: the drill's tools lanes have them
    demo = None


@unittest.skipIf(demo is None, "tools/lake/demo.py needs the lake tools' packages")
class BuildBudget(unittest.TestCase):
    def test_budget_from_the_environment(self):
        with mock.patch.dict(os.environ, {"DRISHTI_LAKE_BUILD_THREADS": "8"}):
            self.assertEqual(demo.DemoLake.cpu_budget(), 8)
            self.assertEqual(demo.DemoLake.default_jobs(), 4)
        with mock.patch.dict(os.environ, {"DRISHTI_LAKE_BUILD_THREADS": "6"}):
            self.assertEqual(demo.DemoLake.default_jobs(), 3)     # six threads are three jobs, not one (the lane of 2026-12-01 built one table at a time)
        with mock.patch.dict(os.environ, {"DRISHTI_LAKE_BUILD_THREADS": "24"}):
            self.assertEqual(demo.DemoLake.default_jobs(), 6)

    def test_default_is_the_machine_when_unset_or_bad(self):
        for v in (None, "", "x", "0", "-3"):
            env = {k: x for k, x in os.environ.items() if k != "DRISHTI_LAKE_BUILD_THREADS"}
            if v is not None:
                env["DRISHTI_LAKE_BUILD_THREADS"] = v
            with mock.patch.dict(os.environ, env, clear=True):
                self.assertEqual(demo.DemoLake.cpu_budget(), os.cpu_count() or 4)

    def test_jobs_times_writers_stay_in_the_budget(self):
        for budget in (4, 8, 16, 24):
            with mock.patch.dict(os.environ, {"DRISHTI_LAKE_BUILD_THREADS": str(budget)}):
                d = demo.DemoLake.__new__(demo.DemoLake)
                d.jobs, d.engine, d.a = demo.DemoLake.default_jobs(), "java", types.SimpleNamespace()
                writers = int(d.engine_args()[3].split("=")[1])
                self.assertLessEqual(d.jobs * writers, budget)


class HashIsReproducible(unittest.TestCase):
    """The lake's hash covers what shapes the lake, never the bytes of a built jar (rebuilding one commit must not rebuild the lake)."""

    def test_a_rebuilt_exec_jar_does_not_change_the_loader_key(self):
        with tempfile.TemporaryDirectory(prefix="lake-key-") as d:
            root = Path(d)
            (root / "lib").mkdir()
            (root / "pom.xml").write_text("<drishti.lake.version>0.9.4</drishti.lake.version>", encoding="utf-8")
            jar = root / "lib" / "drishti-server-1-exec.jar"
            jar.write_bytes(b"one")
            first = lake_cache.loader_key(root)
            jar.write_bytes(b"another build of the same commit")
            self.assertEqual(lake_cache.loader_key(root), first)
            (root / "pom.xml").write_text("<drishti.lake.version>0.9.4</drishti.lake.version>", encoding="utf-8")
            self.assertNotEqual(lake_cache.loader_key(root), first)


class NoSecondBuild(unittest.TestCase):
    def test_container_smoke_reads_the_shared_lake(self):
        text = (HERE / "container_smoke.py").read_text(encoding="utf-8")
        self.assertIn("shared_cache_folder", text)
        self.assertNotIn("demo_lake(", text)

    def test_the_subset_was_the_shared_lakes_date_and_options(self):
        sys.path.insert(0, str(ROOT / "tools"))
        import lane_profile as lp
        self.assertEqual((lp.AS_OF, lp.EXTRA), ("2026-11-06", ("--exposure", "committed")))


class CopyWithoutGit(unittest.TestCase):
    def test_the_env_hash_wins_and_a_copy_without_git_works(self):
        with tempfile.TemporaryDirectory(prefix="lake-copy-") as d, mock.patch.dict(os.environ, {"GIT_CEILING_DIRECTORIES": str(Path(d).parent)}):
            os.environ.pop(lake_cache.HASH_ENV, None)
            with self.assertRaisesRegex(RuntimeError, lake_cache.HASH_ENV):
                lake_cache.source_hash(Path(d))
            os.environ[lake_cache.HASH_ENV] = "abc123"
            self.assertEqual(lake_cache.source_hash(Path(d)), "abc123")


class LanesNeverBuild(unittest.TestCase):
    def test_a_missing_lake_fails_loudly_under_no_build(self):
        with tempfile.TemporaryDirectory(prefix="lake-step-") as d, mock.patch.dict(os.environ, {"DRISHTI_LAKE_CACHE": d, lake_cache.NO_BUILD: "1"}):
            with mock.patch.object(lake_cache, "source_hash", return_value="h"), mock.patch.object(lake_cache.subprocess, "run") as run:
                with self.assertRaisesRegex(RuntimeError, "not built"):
                    lake_cache.demo_lake("", "2026-11-06", ("--exposure", "committed"))
                run.assert_not_called()

    def test_a_built_lake_is_found_under_no_build(self):
        with tempfile.TemporaryDirectory(prefix="lake-step-") as d, mock.patch.dict(os.environ, {"DRISHTI_LAKE_CACHE": d, lake_cache.NO_BUILD: "1"}):
            with mock.patch.object(lake_cache, "source_hash", return_value="h"):
                name = "|".join(("", "2026-11-06", "--exposure", "committed"))
                folder = Path(d) / "h" / lake_cache._safe(name)
                folder.mkdir(parents=True)
                (folder / lake_cache.DONE).write_text("x")
                self.assertEqual(lake_cache.demo_lake("", "2026-11-06", ("--exposure", "committed")), folder)

    def test_shared_name_is_the_name_var_stack_builds(self):
        self.assertEqual(lake_cache.shared_name(), "|".join(("", "2026-11-06", "--exposure", "committed")))


class DrillScript(unittest.TestCase):
    def test_gate_lake_step_precedes_the_parts_and_sets_the_budget(self):
        s = (ROOT / "tools" / "drill.sh").read_text(encoding="utf-8")
        step = s.index("lake_cache.py shared")
        self.assertLess(step, s.index("admit_parts \"$PARTS_DIR\""))
        self.assertIn("REFUSED at the gate: the shared lake", s)     # verified, never built in a drill unless DRILL_BUILD_LAKE=1
        self.assertIn("DRISHTI_LAKE_BUILD_THREADS=", s)
        self.assertIn("DRISHTI_LAKE_NO_BUILD=1", s)
        self.assertIn("lake_cache.py check", s)


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]

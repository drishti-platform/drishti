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
"""A drill copy has no .git: the lake hash (DRISHTI_LAKE_HASH) must survive testenv's scrub, and a dry run must stay out of the live drill's folder."""
from __future__ import annotations

import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


class DrillCopyEnv(unittest.TestCase):
    @unittest.skipUnless(sys.platform.startswith("linux"), "bash")
    def test_dry_run_writes_only_to_its_own_folder(self) -> None:
        with tempfile.TemporaryDirectory(prefix="drill-dry-test-") as t:
            live = Path(t) / "data" / "drill"
            live.mkdir(parents=True)
            (live / "part-E-java.log").write_text("live")
            env = {**os.environ, "ADMIT_LOGS": str(live), "TMPDIR": t}   # the live drill's variable inherited, as it was on 12-02
            r = subprocess.run(["bash", str(ROOT / "tools/drillkit/admission.sh"), "--dry", "--scale", "100000", "--parts", "E-java", "--ignore-load"],
                               cwd=ROOT, env=env, capture_output=True, text=True, timeout=120)
            self.assertEqual((live / "part-E-java.log").read_text(), "live", r.stdout + r.stderr)
            self.assertEqual(sorted(p.name for p in live.iterdir()), ["part-E-java.log"])


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


class GoldenModulesNamed(unittest.TestCase):
    """Review S15 R2 G1: the drill and the gate name both golden module folders and keep them through the scrub; GenUiGoldenAppTest fails without them."""

    def test_the_drill_names_both_and_the_scrub_keeps_them(self) -> None:
        text = (ROOT / "tools/drill.sh").read_text(encoding="utf-8")
        for v in ("DRISHTI_GOLDEN_REQUIRED=1", "DRISHTI_BANKING_MODULE=", "DRISHTI_LARGE_EXPOSURES_MODULE="):
            self.assertIn("export " + v, text)
        self.assertLess(text.index("for v in $removed; do unset"), text.index("export DRISHTI_GOLDEN_REQUIRED=1"), "named after the scrub")
        self.assertIn('pre_fail "$v: no golden applications', text)
        sys.path.insert(0, str(ROOT / "tools"))
        import testenv
        for v in ("DRISHTI_BANKING_MODULE", "DRISHTI_LARGE_EXPOSURES_MODULE", "DRISHTI_GOLDEN_REQUIRED", "DRISHTI_ELEMENTS_KINDS"):
            self.assertTrue(testenv.is_harness(v), v)

